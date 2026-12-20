package com.bharatapplabs.petbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.RingtoneManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import android.graphics.LinearGradient
import android.graphics.Shader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class PetOverlayService : Service() {
    companion object {
        const val CHANNEL_ID = "petbar_overlay_channel"
        const val ACTION_REFRESH = "com.bharatapplabs.petbar.REFRESH"
        const val ACTION_TOGGLE_PAUSE = "com.bharatapplabs.petbar.TOGGLE_PAUSE"
        const val ACTION_TOGGLE_GHOST = "com.bharatapplabs.petbar.TOGGLE_GHOST"
        const val ACTION_VOICE_REPLY = "com.bharatapplabs.petbar.VOICE_REPLY"
        const val ACTION_TOSS_YARN = "com.bharatapplabs.petbar.TOSS_YARN"
        const val ACTION_RUN_DEMO = "com.bharatapplabs.petbar.RUN_DEMO"
        var isRunning = false
        var isPaused = false
        var latestLevel = 85
        var latestCharging = false
        var latestTempC = 30.0f
    }

    private lateinit var wm: WindowManager
    private var barView: StatusBarOverlayView? = null
    private var barParams: WindowManager.LayoutParams? = null
    private var fullStatusBarView: FullStatusBarView? = null
    private var dynamicIslandView: DynamicIslandView? = null
    private var dynamicIslandParams: WindowManager.LayoutParams? = null
    private var yarnBallView: YarnBallView? = null
    private var yarnBallParams: WindowManager.LayoutParams? = null
    private var yarnActive = false
    private var yarnCenterX = 0f
    private var yarnCenterY = 0f
    private var quickMenuView: View? = null
    private var dismissZoneView: DismissZoneView? = null
    private val petViews = mutableListOf<FloatingPetView>()

    private var batteryLevel = 85
    private var isCharging = false
    private var lastChargingState: Boolean? = null
    private var alarmFiredForCycle = false
    private var overheatWarnedAt = 0L
    private var nextCompanionPopAt = 0L
    private var hiddenForLandscape = false
    private var screenOn = true

    private var animPhase = 0f
    private var globalSpeech: String? = null
    private var globalSpeechUntil = 0L
    private var pendingProactiveCmd: String? = null
    private var pendingProactiveUntil = 0L
    private var lastReminderCheckMs = 0L

    private val handler = Handler(Looper.getMainLooper())

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    PetConfig.setMoodOverride(this@PetOverlayService, "")
                    isCharging = true; latestCharging = true; alarmFiredForCycle = false
                    triggerReaction("Yum! ⚡")
                    forceRedraw()
                }
                Intent.ACTION_SCREEN_OFF -> { screenOn = false }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; forceRedraw() }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    PetConfig.setMoodOverride(this@PetOverlayService, "")
                    isCharging = false; latestCharging = false; alarmFiredForCycle = false
                    triggerReaction(if (batteryLevel < 20) "Feed me! 🪫" else "Let's play!")
                    forceRedraw()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (lvl >= 0 && scale > 0) {
                        batteryLevel = (lvl * 100) / scale
                        latestLevel = batteryLevel
                    }
                    latestTempC = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) / 10f
                    val now = System.currentTimeMillis()
                    if (latestTempC >= 42.0f && now - overheatWarnedAt > 300_000L) {
                        overheatWarnedAt = now
                        triggerReaction("Warm ${latestTempC}°C! 🌡️", 4500L)
                    }
                    val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
                    val nowCharging = plugged != 0 || st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                    if (lastChargingState != null && lastChargingState != nowCharging) {
                        triggerReaction(if (nowCharging) "Yum! ⚡" else if (batteryLevel < 20) "Feed me! 🪫" else "Unplugged!")
                    }
                    lastChargingState = nowCharging
                    isCharging = nowCharging
                    latestCharging = nowCharging

                    val alarmTarget = PetConfig.getChargeAlarmTarget(this@PetOverlayService)
                    if (alarmTarget > 0 && isCharging && batteryLevel >= alarmTarget && !alarmFiredForCycle) {
                        alarmFiredForCycle = true
                        triggerReaction("$alarmTarget% Ready! 🎉", 5000L)
                        playChime()
                        Toast.makeText(this@PetOverlayService, "PetBar: Battery reached $alarmTarget%!", Toast.LENGTH_LONG).show()
                    }
                    forceRedraw()
                }
            }
        }
    }

    private fun playChime() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(applicationContext, uri)?.play()
        }
    }

    private fun triggerReaction(text: String, durationMs: Long = 3400L) {
        globalSpeech = text
        globalSpeechUntil = System.currentTimeMillis() + durationMs
    }

    private fun forceRedraw() {
        barView?.invalidate()
        fullStatusBarView?.invalidate()
        dynamicIslandView?.invalidate()
        yarnBallView?.invalidate()
        petViews.forEach { it.invalidate() }
    }

    private val ticker = object : Runnable {
        override fun run() {
            animPhase += 0.20f
            val now = System.currentTimeMillis()

            val pomoEnd = PetConfig.getPomodoroEnd(this@PetOverlayService)
            if (pomoEnd > 0L && now >= pomoEnd) {
                PetConfig.setPomodoroEnd(this@PetOverlayService, 0L)
                PetConfig.addXp(this@PetOverlayService, 25)
                triggerReaction("Focus Done! +25XP 🎉", 5000L)
                playChime()
            }

            if (now - lastReminderCheckMs >= 1000L) {
                lastReminderCheckMs = now
                val dueList = PetConfig.popDueReminders(this@PetOverlayService, now)
                for (rem in dueList) {
                    triggerDueReminder(rem)
                }
            }

            val freq = PetConfig.getCompanionFreq(this@PetOverlayService)
            if (!isPaused && !hiddenForLandscape && freq > 0 && petViews.isNotEmpty() && now > nextCompanionPopAt && now > globalSpeechUntil) {
                val intervalMs = if (freq == 2) 38_000L else 120_000L
                if (nextCompanionPopAt == 0L) {
                    nextCompanionPopAt = now + 20_000L
                } else {
                    nextCompanionPopAt = now + intervalMs
                    val sug = PetConfig.nextProactiveSuggestion(this@PetOverlayService)
                    pendingProactiveCmd = sug.actionCommand
                    pendingProactiveUntil = now + 6000L
                    triggerReaction(sug.bubbleText, 5500L)
                    petViews.firstOrNull()?.triggerRandomAntic()
                }
            }

            if (screenOn && !isPaused && !hiddenForLandscape) {
                barView?.invalidate()
                fullStatusBarView?.invalidate()
                dynamicIslandView?.invalidate()
                yarnBallView?.stepBall()
                petViews.forEach {
                    it.stepPhysics()
                    it.invalidate()
                }
            }
            val delay = if (!screenOn) 500L else if (PetConfig.isFpsSaver(this@PetOverlayService)) 55L else 33L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        isPaused = false
        PetConfig.setMoodOverride(this, "")
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundCompat()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        registerReceiver(batteryReceiver, filter)
        checkLandscapeHide(resources.configuration)
        if (!hiddenForLandscape) attachOverlays()
        handler.post(ticker)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val wasHidden = hiddenForLandscape
        checkLandscapeHide(newConfig)
        if (hiddenForLandscape && !wasHidden) {
            dismissQuickMenu()
            detachOverlays()
        } else if (!hiddenForLandscape && wasHidden && !isPaused) {
            attachOverlays()
        }
    }

    private fun checkLandscapeHide(cfg: Configuration) {
        hiddenForLandscape = PetConfig.isAutoHideLandscape(this) && cfg.orientation == Configuration.ORIENTATION_LANDSCAPE
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REFRESH -> {
                dismissQuickMenu()
                detachOverlays()
                checkLandscapeHide(resources.configuration)
                if (!isPaused && !hiddenForLandscape) attachOverlays()
                startForegroundCompat()
            }
            ACTION_TOGGLE_PAUSE -> {
                dismissQuickMenu()
                isPaused = !isPaused
                if (isPaused) detachOverlays() else if (!hiddenForLandscape) attachOverlays()
                startForegroundCompat()
            }
            ACTION_TOGGLE_GHOST -> {
                PetConfig.setGhostMode(this, !PetConfig.isGhostMode(this))
                dismissQuickMenu()
                detachOverlays()
                if (!isPaused && !hiddenForLandscape) attachOverlays()
                startForegroundCompat()
            }
            ACTION_VOICE_REPLY -> {
                val bubble = intent.getStringExtra("bubble") ?: ""
                val doRefresh = intent.getBooleanExtra("refresh", false)
                if (doRefresh) {
                    dismissQuickMenu()
                    detachOverlays()
                    if (!isPaused && !hiddenForLandscape) attachOverlays()
                }
                if (bubble.isNotEmpty()) {
                    triggerReaction(bubble, 4400L)
                    forceRedraw()
                }
            }
            ACTION_TOSS_YARN -> {
                spawnYarnBall()
            }
            ACTION_RUN_DEMO -> {
                runLiveDemoSequence()
            }
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "PetBar Studio Overlay", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val togglePi = PendingIntent.getService(
            this, 1, Intent(this, PetOverlayService::class.java).apply { action = ACTION_TOGGLE_PAUSE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val ghostPi = PendingIntent.getService(
            this, 3, Intent(this, PetOverlayService::class.java).apply { action = ACTION_TOGGLE_GHOST },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openPi = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val hideLabel = if (isPaused) "Show All" else "Hide All"
        val ghostLabel = if (PetConfig.isGhostMode(this)) "Ghost: ON" else "Ghost: OFF"
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (isPaused) "PetBar Studio (Hidden)" else "PetBar Studio is live")
            .setContentText("Pinch 2 fingers to resize • Hold pet or pill for Menu")
            .setSmallIcon(R.drawable.ic_petbar_notif)
            .setContentIntent(openPi)
            .addAction(0, hideLabel, togglePi)
            .addAction(0, ghostLabel, ghostPi)
            .setOngoing(true)
            .build()
        startForeground(101, notif)
    }

    private fun triggerDueReminder(rem: PetReminder) {
        PetConfig.addXp(this, 10)
        triggerReaction("⏰ ${rem.title}", 6000L)
        playChime()
        petViews.forEach { it.triggerRandomAntic(forceSpin = true) }

        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val alertChId = "petbar_reminder_alerts"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(alertChId, "PetBar Reminders", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
        val openPi = PendingIntent.getActivity(
            this, 4, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, alertChId)
            .setContentTitle("⏰ PetBar Reminder")
            .setContentText(rem.title)
            .setSmallIcon(R.drawable.ic_petbar_notif)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), n)

        showReminderAlertCard(rem)
    }

    private fun showReminderAlertCard(rem: PetReminder) {
        dismissQuickMenu()
        val dp = resources.displayMetrics.density
        fun d(v: Int) = (v * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(16), d(14), d(16), d(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FA111827"))
                cornerRadius = d(20).toFloat()
                setStroke(d(2), Color.parseColor("#00FFA3"))
            }
        }
        card.addView(TextView(this).apply {
            text = "⏰ PetBar Reminder"
            textSize = 13f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00FFA3"))
        })
        card.addView(TextView(this).apply {
            text = rem.title
            textSize = 16f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(0, d(6), 0, d(12))
        })

        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun pillBtn(label: String, bgHex: String, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label; textSize = 12.5f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(d(12), d(9), d(12), d(9))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex)); cornerRadius = d(12).toFloat()
            }
            setOnClickListener { onClick() }
        }
        btnRow.addView(pillBtn("✓ Done", "#059669") {
            dismissQuickMenu()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = d(6) })
        btnRow.addView(pillBtn("💤 +10m Snooze", "#1D4ED8") {
            PetConfig.addReminder(this, rem.title, System.currentTimeMillis() + 10 * 60_000L, 0L)
            Toast.makeText(this, "Snoozed 10 minutes", Toast.LENGTH_SHORT).show()
            dismissQuickMenu()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(btnRow)

        val mlp = WindowManager.LayoutParams(
            d(280), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        card.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE) { dismissQuickMenu(); true } else false
        }
        quickMenuView = card
        wm.addView(card, mlp)
    }

    private fun showDismissZone() {
        if (dismissZoneView != null) return
        val dp = resources.displayMetrics.density
        val size = (94 * dp).toInt()
        val lp = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = (36 * dp).toInt()
        }
        dismissZoneView = DismissZoneView(this)
        runCatching { wm.addView(dismissZoneView, lp) }
    }

    private fun hideDismissZone() {
        dismissZoneView?.let { runCatching { wm.removeView(it) } }
        dismissZoneView = null
    }

    private fun isOverDismissZone(rawX: Float, rawY: Float): Boolean {
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val dp = resources.displayMetrics.density
        return hypot((rawX - screenW / 2f).toDouble(), (rawY - (screenH - 84 * dp)).toDouble()) < (76 * dp)
    }

    private fun closeFloatingPetsOnly() {
        dismissQuickMenu(); hideDismissZone()
        PetConfig.setShowFloatingPet(this, false)
        petViews.forEach { runCatching { wm.removeView(it) } }
        petViews.clear()
        Toast.makeText(this, "Floating pet closed (Battery pill stays active!)", Toast.LENGTH_SHORT).show()
    }

    private fun closeBatteryPillOnly() {
        dismissQuickMenu(); hideDismissZone()
        PetConfig.setShowBatteryPill(this, false)
        barView?.let { runCatching { wm.removeView(it) } }
        barView = null
        barParams = null
        Toast.makeText(this, "Battery pill closed (Floating pet stays active!)", Toast.LENGTH_SHORT).show()
    }

    // Long-Press Quick Menu for the Floating Battery Pill!
    private fun showPillQuickMenu(anchorX: Int, anchorY: Int) {
        dismissQuickMenu()
        val dp = resources.displayMetrics.density
        fun d(v: Int) = (v * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(12), d(10), d(12), d(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5121826"))
                cornerRadius = d(20).toFloat()
                setStroke(d(1), Color.parseColor("#BB00FFA3"))
            }
        }

        val header = TextView(this).apply {
            text = "Battery Pill Controls (Pinch 2 fingers to resize!)"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00FFA3"))
            setPadding(d(4), 0, d(4), d(8))
        }
        card.addView(header)

        fun chip(label: String, bgHex: String = "#232B3E", onClick: () -> Unit): TextView = TextView(this).apply {
            text = label; textSize = 11.5f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(d(9), d(8), d(9), d(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = d(11).toFloat()
            }
            setOnClickListener { onClick() }
        }

        fun addRow(items: List<TextView>) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEach { v ->
                row.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(d(3), 0, d(3), d(6))
                })
            }
            card.addView(row)
        }

        fun liveResizePill(delta: Int) {
            PetConfig.setBarScalePct(this, PetConfig.getBarScalePct(this) + delta)
            val bv = barView
            val blp = barParams
            if (bv != null && blp != null) {
                val (nw, nh) = calcBarDims()
                blp.width = nw; blp.height = nh
                runCatching { wm.updateViewLayout(bv, blp) }
                bv.invalidate()
            }
        }

        addRow(listOf(
            chip("− Small") { liveResizePill(-10) },
            chip("+ Big") { liveResizePill(10) },
            chip("🎨 Theme") {
                val next = PetConfig.cycleNextPillTheme(this)
                Toast.makeText(this, "Theme: ${next.second}", Toast.LENGTH_SHORT).show()
                forceRedraw()
            },
            chip("⬇ Pull Down", "#0284C7") {
                val sbRes = resources.getIdentifier("status_bar_height", "dimen", "android")
                val sbH = if (sbRes > 0) resources.getDimensionPixelSize(sbRes) else (28 * dp).toInt()
                val safeY = sbH + d(18)
                PetConfig.setBarPosY(this, safeY)
                PetConfig.setPillLocked(this, false)
                val bv = barView; val blp = barParams
                if (bv != null && blp != null) {
                    blp.y = safeY
                    runCatching { wm.updateViewLayout(bv, blp) }
                }
                Toast.makeText(this, "Pill moved below status bar — drag & pinch ready!", Toast.LENGTH_SHORT).show()
            }
        ))

        val lockLabel = if (PetConfig.isPillLocked(this)) "🔓 Unlock" else "🔒 Lock"
        val tempLabel = if (PetConfig.isPillShowTemp(this)) "🌡️ Hide °C" else "🌡️ Show °C"
        addRow(listOf(
            chip(lockLabel, "#0F766E") {
                val nv = !PetConfig.isPillLocked(this)
                PetConfig.setPillLocked(this, nv)
                Toast.makeText(this, if (nv) "Pill position locked" else "Pill unlocked", Toast.LENGTH_SHORT).show()
                dismissQuickMenu()
            },
            chip(tempLabel) {
                PetConfig.setPillShowTemp(this, !PetConfig.isPillShowTemp(this))
                liveResizePill(0)
            },
            chip("🐾 Pet") {
                PetConfig.cycleNextPet(this)
                forceRedraw()
            },
            chip("✨ Assist", "#1E40AF") {
                dismissQuickMenu()
                showCompanionSheet(anchorX, anchorY)
            }
        ))

        addRow(listOf(
            chip("✕ Close Pill Only", "#7C2D12") { closeBatteryPillOnly() },
            chip("⏹ Close All", "#881337") { dismissQuickMenu(); stopSelf() },
            chip("⚙️ App", "#1D4ED8") {
                dismissQuickMenu()
                startActivity(Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            }
        ))

        card.addView(TextView(this).apply {
            text = "Close Menu ✕"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8")); setPadding(0, d(2), 0, 0)
            setOnClickListener { dismissQuickMenu() }
        })

        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val mlp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = anchorX.coerceIn(d(10), (screenW - d(320)).coerceAtLeast(d(10)))
            y = (anchorY + d(46)).coerceIn(d(48), (screenH - d(250)).coerceAtLeast(d(48)))
        }
        card.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE) { dismissQuickMenu(); true } else false
        }
        quickMenuView = card
        wm.addView(card, mlp)
    }

    private fun showQuickMenu(anchorX: Int, anchorY: Int) {
        dismissQuickMenu()
        val dp = resources.displayMetrics.density
        fun d(v: Int) = (v * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(12), d(10), d(12), d(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F5121826"))
                cornerRadius = d(20).toFloat()
                setStroke(d(1), Color.parseColor("#BB00FFA3"))
            }
        }

        val header = TextView(this).apply {
            text = "Pet Quick Controls  •  Lv.${PetConfig.getLevel(this@PetOverlayService)}  •  $batteryLevel%"
            textSize = 11.5f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00FFA3")); setPadding(d(4), 0, d(4), d(8))
        }
        card.addView(header)

        fun chip(label: String, bgHex: String = "#232B3E", onClick: () -> Unit): TextView = TextView(this).apply {
            text = label; textSize = 11.5f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(d(9), d(8), d(9), d(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex)); cornerRadius = d(11).toFloat()
            }
            setOnClickListener { onClick() }
        }

        fun addRow(items: List<TextView>) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            items.forEach { v ->
                row.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(d(3), 0, d(3), d(6))
                })
            }
            card.addView(row)
        }

        addRow(listOf(
            chip("− Small") {
                PetConfig.setPetSizeDp(this, PetConfig.getPetSizeDp(this) - 16)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            },
            chip("+ Big") {
                PetConfig.setPetSizeDp(this, PetConfig.getPetSizeDp(this) + 16)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            },
            chip("🐾 Swap") {
                val next = PetConfig.cycleNextPet(this)
                triggerReaction(next.name, 2200L)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            },
            chip("😜 Trick") {
                dismissQuickMenu(); petViews.forEach { it.triggerRandomAntic(forceSpin = true) }
            }
        ))

        val walkLabel = if (PetConfig.isAutoWalk(this)) "⏸ Stay" else "🚶 Walk"
        val nextCount = (PetConfig.getPetCount(this) % 4) + 1
        addRow(listOf(
            chip("✨ Assist", "#0F766E") { dismissQuickMenu(); showCompanionSheet(anchorX, anchorY) },
            chip(walkLabel) { PetConfig.setAutoWalk(this, !PetConfig.isAutoWalk(this)); dismissQuickMenu() },
            chip("👻 Ghost") {
                PetConfig.setGhostMode(this, true)
                dismissQuickMenu(); detachOverlays(); attachOverlays(); startForegroundCompat()
                Toast.makeText(this, "Ghost Mode ON (turn off in notification)", Toast.LENGTH_SHORT).show()
            },
            chip("🎉 ${nextCount}P") {
                PetConfig.setPetCount(this, nextCount)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            }
        ))

        addRow(listOf(
            chip("🔋 Pill", "#0F766E") { dismissQuickMenu(); showPillQuickMenu(anchorX, anchorY) },
            chip("✕ Pet", "#7C2D12") { closeFloatingPetsOnly() },
            chip("⏹ All", "#881337") { dismissQuickMenu(); stopSelf() },
            chip("⚙️ App", "#1D4ED8") {
                dismissQuickMenu()
                startActivity(Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            }
        ))

        card.addView(TextView(this).apply {
            text = "Close Menu ✕"; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8")); setPadding(0, d(2), 0, 0)
            setOnClickListener { dismissQuickMenu() }
        })

        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val mlp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = anchorX.coerceIn(d(10), (screenW - d(320)).coerceAtLeast(d(10)))
            y = (anchorY - d(150)).coerceIn(d(60), (screenH - d(250)).coerceAtLeast(d(60)))
        }
        card.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE) { dismissQuickMenu(); true } else false
        }
        quickMenuView = card
        wm.addView(card, mlp)
    }

    private fun showCompanionSheet(anchorX: Int, anchorY: Int) {
        dismissQuickMenu()
        val dp = resources.displayMetrics.density
        fun d(v: Int) = (v * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(14), d(12), d(14), d(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F7111827"))
                cornerRadius = d(20).toFloat()
                setStroke(d(1), Color.parseColor("#BB38BDF8"))
            }
        }

        card.addView(TextView(this).apply {
            text = "✨ Pet Agent & Smart Reminders"; textSize = 14f
            setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 0, 0, d(6))
        })

        // Smart Natural-Language Command Bar
        val cmdRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val cmdInput = EditText(this).apply {
            hint = "e.g. water at 3:20 pm, in 15m stretch, 25*48"
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#94A3B8")); textSize = 12f
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
            setPadding(d(10), d(8), d(10), d(8))
            background = GradientDrawable().apply { setColor(Color.parseColor("#1E293B")); cornerRadius = d(10).toFloat() }
        }
        val runBtn = TextView(this).apply {
            text = "▶ Run"; textSize = 12f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#0F172A")); gravity = Gravity.CENTER
            setPadding(d(11), d(9), d(11), d(9))
            background = GradientDrawable().apply { setColor(Color.parseColor("#00FFA3")); cornerRadius = d(10).toFloat() }
        }
        cmdRow.addView(cmdInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = d(6) })
        cmdRow.addView(runBtn)
        card.addView(cmdRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = d(8) })

        val statusTv = TextView(this).apply {
            text = "Try: 'water at 3:20 pm' • 'water every 1h' • 'wifi' • '15% of 800'"
            textSize = 10.5f; setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 0, 0, d(8))
        }
        card.addView(statusTv)

        val remListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun rebuildRemindersList() {
            remListContainer.removeAllViews()
            val rems = PetConfig.getReminders(this)
            if (rems.isNotEmpty()) {
                remListContainer.addView(TextView(this).apply {
                    text = "Active Reminders (${rems.size}):"
                    textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#FDE047"))
                    setPadding(0, 0, 0, d(4))
                })
                for (r in rems.take(4)) {
                    val row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        setPadding(d(8), d(5), d(8), d(5))
                        background = GradientDrawable().apply { setColor(Color.parseColor("#1E293B")); cornerRadius = d(8).toFloat() }
                    }
                    val repTag = if (r.repeatMs > 0L) " 🔁" else ""
                    row.addView(TextView(this).apply {
                        text = "⏰ ${SmartAgentEngine.formatTime(r.triggerAtMs)} — ${r.title}$repTag"
                        textSize = 11.5f; setTextColor(Color.WHITE)
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    row.addView(TextView(this).apply {
                        text = "✕"; textSize = 12f; setTypeface(null, Typeface.BOLD)
                        setTextColor(Color.parseColor("#FB7185")); setPadding(d(8), d(2), d(4), d(2))
                        setOnClickListener {
                            PetConfig.removeReminder(this@PetOverlayService, r.id)
                            rebuildRemindersList()
                        }
                    })
                    remListContainer.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = d(4) })
                }
            }
        }
        rebuildRemindersList()
        card.addView(remListContainer)

        cmdInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE || actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_SEND) {
                runBtn.performClick()
                true
            } else false
        }

        runBtn.setOnClickListener {
            val txt = cmdInput.text.toString().trim()
            val res = SmartAgentEngine.execute(this, txt)
            statusTv.text = res.message
            statusTv.setTextColor(Color.parseColor("#00FFA3"))
            triggerReaction(res.petBubble, 3600L)
            if (res.refreshOverlay) {
                detachOverlays(); attachOverlays(); startForegroundCompat()
            }
            if (res.closeSheet) {
                dismissQuickMenu()
            } else {
                cmdInput.setText("")
                rebuildRemindersList()
            }
        }

        // Quick 1-Tap Agentic Chips
        fun chip(label: String, bgHex: String, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label; textSize = 11f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); gravity = Gravity.CENTER
            setPadding(d(8), d(7), d(8), d(7))
            background = GradientDrawable().apply { setColor(Color.parseColor(bgHex)); cornerRadius = d(10).toFloat() }
            setOnClickListener { onClick() }
        }
        val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipRow.addView(chip("💧 1h Water", "#0284C7") {
            val res = SmartAgentEngine.execute(this, "Drink water every 1 hour")
            statusTv.text = res.message; statusTv.setTextColor(Color.parseColor("#00FFA3"))
            triggerReaction(res.petBubble, 3000L); rebuildRemindersList()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = d(4) })
        chipRow.addView(chip("🍅 25m Focus", "#0F766E") {
            val res = SmartAgentEngine.execute(this, "focus 25m")
            triggerReaction(res.petBubble, 3000L); dismissQuickMenu()
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = d(4) })
        chipRow.addView(chip("📅 Calendar", "#6D28D9") {
            dismissQuickMenu()
            runCatching {
                startActivity(Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, "PetBar Reminder")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        card.addView(chipRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = d(4); bottomMargin = d(8) })

        // Daily Habits Checklist (+15 XP each, auto-resets daily)
        card.addView(TextView(this).apply {
            text = "Daily Habits (+15 XP each):"
            textSize = 11f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#00FFA3"))
            setPadding(0, d(2), 0, d(4))
        })
        val habRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((hid, hlabel) in PetConfig.DAILY_HABITS) {
            val doneInit = PetConfig.isHabitDone(this, hid)
            val hb = TextView(this).apply {
                text = if (doneInit) "✓ $hlabel" else hlabel
                textSize = 10f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
                setTextColor(Color.WHITE); setPadding(d(4), d(6), d(4), d(6))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (doneInit) "#059669" else "#1E293B")); cornerRadius = d(9).toFloat()
                }
                setOnClickListener { v ->
                    val nv = PetConfig.toggleHabit(this@PetOverlayService, hid)
                    (v as TextView).text = if (nv) "✓ $hlabel" else hlabel
                    v.background = GradientDrawable().apply {
                        setColor(Color.parseColor(if (nv) "#059669" else "#1E293B")); cornerRadius = d(9).toFloat()
                    }
                    if (nv) triggerReaction("+15 XP! $hlabel 🎉", 2400L)
                }
            }
            habRow.addView(hb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(d(2), 0, d(2), d(8)) })
        }
        card.addView(habRow)

        // 1-Tap Quick Copy Vault (UPI ID / Email / Frequent Reply)
        val vaultRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val vaultInput = EditText(this).apply {
            hint = "Quick Copy Vault (UPI / Email / Text)"
            setText(PetConfig.getQuickSnippet(this@PetOverlayService))
            setTextColor(Color.WHITE); setHintTextColor(Color.parseColor("#94A3B8")); textSize = 11f
            setSingleLine(true); setPadding(d(8), d(6), d(8), d(6))
            background = GradientDrawable().apply { setColor(Color.parseColor("#1E293B")); cornerRadius = d(8).toFloat() }
        }
        val copyBtn = TextView(this).apply {
            text = "📋 Copy"; textSize = 11f; setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(d(9), d(7), d(9), d(7))
            background = GradientDrawable().apply { setColor(Color.parseColor("#7C3AED")); cornerRadius = d(8).toFloat() }
            setOnClickListener {
                val txt = vaultInput.text.toString().trim()
                PetConfig.setQuickSnippet(this@PetOverlayService, txt)
                if (txt.isNotEmpty()) {
                    val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("PetBar Snippet", txt))
                    Toast.makeText(this@PetOverlayService, "Copied to clipboard!", Toast.LENGTH_SHORT).show()
                    triggerReaction("Copied! 📋", 2000L)
                    dismissQuickMenu()
                }
            }
        }
        vaultRow.addView(vaultInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = d(5) })
        vaultRow.addView(copyBtn)
        card.addView(vaultRow, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = d(8) })

        card.addView(TextView(this).apply {
            text = "Close ✕"; textSize = 11.5f; gravity = Gravity.CENTER; setTextColor(Color.parseColor("#94A3B8"))
            setOnClickListener { dismissQuickMenu() }
        })

        val mlp = WindowManager.LayoutParams(
            d(305), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.CENTER }
        card.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE) { dismissQuickMenu(); true } else false
        }
        quickMenuView = card
        wm.addView(card, mlp)
    }

    private fun dismissQuickMenu() {
        quickMenuView?.let { runCatching { wm.removeView(it) } }
        quickMenuView = null
    }

    private fun calcBarDims(): Pair<Int, Int> {
        val dp = resources.displayMetrics.density
        val s = PetConfig.getBarScalePct(this) / 100f
        var baseW = if (PetConfig.isShowSignalPet(this)) 176f else 136f
        if (PetConfig.isPillShowTemp(this)) baseW += 48f
        val pillH = 38f * dp * s
        val touchPadH = 24f * dp
        return (baseW * dp * s + 16f * dp).toInt() to (pillH + touchPadH).toInt()
    }

    private fun attachOverlays() {
        val dp = resources.displayMetrics.density
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val alphaVal = PetConfig.getOverlayAlphaPct(this) / 100f

        val sbRes = resources.getIdentifier("status_bar_height", "dimen", "android")
        val sysSbH = if (sbRes > 0) resources.getDimensionPixelSize(sbRes) else (28 * dp).toInt()

        if (PetConfig.isFullStatusBar(this)) {
            val sbH = (PetConfig.getStatusBarHeightDp(this) * dp).toInt()
            val flp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                sbH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
                alpha = alphaVal
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            fullStatusBarView = FullStatusBarView(this)
            runCatching { wm.addView(fullStatusBarView, flp) }
        }

        if (PetConfig.isDynamicIsland(this)) {
            val iw = (188 * dp).toInt()
            val ih = (62 * dp).toInt()
            val savedX = PetConfig.getBarPosX(this)
            val savedY = PetConfig.getBarPosY(this)
            val minIslandY = sysSbH + (6 * dp).toInt()
            val initX = if (savedX >= 0) savedX.coerceIn(0, (screenW - iw).coerceAtLeast(0)) else ((screenW - iw) / 2).coerceAtLeast(0)
            val initY = if (savedY > -9000) savedY.coerceIn(minIslandY, (screenH - ih - 60).coerceAtLeast(minIslandY)) else minIslandY
            val ilp = WindowManager.LayoutParams(
                iw, ih,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = initX
                y = initY
                alpha = alphaVal
            }
            dynamicIslandParams = ilp
            dynamicIslandView = DynamicIslandView(this, ilp, minIslandY)
            runCatching { wm.addView(dynamicIslandView, ilp) }
        } else if (PetConfig.isShowBatteryPill(this)) {
            val (bw, bh) = calcBarDims()
            val savedX = PetConfig.getBarPosX(this)
            val savedY = PetConfig.getBarPosY(this)
            val initX = if (savedX >= 0) savedX.coerceIn(0, (screenW - bw).coerceAtLeast(0)) else (screenW - bw - (96 * dp).toInt()).coerceAtLeast(0)
            val sbRes = resources.getIdentifier("status_bar_height", "dimen", "android")
            val sbH = if (sbRes > 0) resources.getDimensionPixelSize(sbRes) else (28 * dp).toInt()
            val minY = -(12 * dp).toInt()
            val initY = if (savedY > -9000) savedY.coerceIn(minY, (screenH - bh).coerceAtLeast(0)) else (sbH + (10 * dp).toInt())

            val blp = WindowManager.LayoutParams(
                bw, bh,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = initX
                y = initY
                alpha = alphaVal
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
            }
            barParams = blp
            barView = StatusBarOverlayView(this, blp)
            wm.addView(barView, blp)
        }

        if (PetConfig.isShowFloatingPet(this)) {
            val count = PetConfig.getPetCount(this)
            val mainId = PetConfig.getSelectedPet(this)
            val mainPet = PetConfig.byId(mainId)
            val illustratedPool = PetConfig.PETS.filter { PetSpriteBank.hasIllustratedArt(it.id) && it.id != mainId }
            val sizeDp = PetConfig.getPetSizeDp(this)
            val pSize = ((sizeDp + 44) * dp).toInt()
            val ghost = PetConfig.isGhostMode(this)
            val flags = if (ghost) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }

            for (i in 0 until count) {
                val petStyle = if (i == 0) {
                    mainPet
                } else {
                    illustratedPool[(i - 1) % illustratedPool.size]
                }
                val lp = WindowManager.LayoutParams(
                    pSize, pSize,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    flags,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = ((24 + i * 74) * dp).toInt().coerceIn(0, (screenW - pSize).coerceAtLeast(0))
                    y = ((240 + i * 95) * dp).toInt().coerceIn(80, (screenH - pSize - 100).coerceAtLeast(80))
                    alpha = alphaVal
                }
                val pv = FloatingPetView(this, petStyle, lp, i * 1.7f)
                petViews.add(pv)
                wm.addView(pv, lp)
            }
        }
    }

    private fun detachOverlays() {
        hideDismissZone()
        despawnYarnBall()
        fullStatusBarView?.let { runCatching { wm.removeView(it) } }
        fullStatusBarView = null
        dynamicIslandView?.let { runCatching { wm.removeView(it) } }
        dynamicIslandView = null
        dynamicIslandParams = null
        barView?.let { runCatching { wm.removeView(it) } }
        barView = null
        barParams = null
        petViews.forEach { runCatching { wm.removeView(it) } }
        petViews.clear()
    }

    override fun onDestroy() {
        isRunning = false
        isPaused = false
        handler.removeCallbacks(ticker)
        runCatching { unregisterReceiver(batteryReceiver) }
        dismissQuickMenu()
        detachOverlays()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    inner class DismissZoneView(ctx: Context) : View(ctx) {
        var isHot = false
            set(value) { if (field != value) { field = value; invalidate() } }
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; isFakeBoldText = true; textAlign = Paint.Align.CENTER
        }
        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val r = if (isHot) 38 * dp else 30 * dp
            bg.color = if (isHot) Color.parseColor("#E6EF4444") else Color.parseColor("#D91E293B")
            ring.color = if (isHot) Color.WHITE else Color.parseColor("#FF6B6B")
            ring.strokeWidth = 2.5f * dp
            canvas.drawCircle(width / 2f, height / 2f, r, bg)
            canvas.drawCircle(width / 2f, height / 2f, r, ring)
            txt.textSize = if (isHot) 24 * dp else 20 * dp
            canvas.drawText("✕", width / 2f, height / 2f + 8 * dp, txt)
        }
    }

    // Floating, Draggable, Zero-Deadzone Two-Finger Pinch-Resizable, Long-Press Battery Pill!
    inner class StatusBarOverlayView(ctx: Context, private val lp: WindowManager.LayoutParams) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }

        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f
        private var dragging = false
        private var moved = false
        private var scaling = false
        private var longPressFired = false
        private var pinchStartDist = 0f
        private var pinchStartScale = 105f

        private val longPressRunnable = Runnable {
            if (dragging && !moved && !scaling) {
                longPressFired = true
                hideDismissZone()
                showPillQuickMenu(lp.x, lp.y)
            }
        }

        private fun pointerDist(ev: MotionEvent): Float {
            if (ev.pointerCount < 2) return 0f
            return hypot((ev.getX(1) - ev.getX(0)).toDouble(), (ev.getY(1) - ev.getY(0)).toDouble()).toFloat()
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val s = PetConfig.getBarScalePct(context) / 100f
            val troll = PetConfig.getTrollMode(context)
            val shownLevel = if (troll > 0) troll else batteryLevel
            val override = PetConfig.getActiveMoodOverride(context)
            val mood = if (troll == 1) "PANIC" else if (troll == 999) "CHARGING" else PetCanvasRenderer.moodFor(batteryLevel, isCharging, override)
            val theme = PetConfig.getPillTheme(context)

            val padX = 8f * dp
            val pillH = 38f * dp * s
            val topY = (height - pillH) / 2f
            val botY = topY + pillH
            val midY = height / 2f

            val (bgHex, defaultTxtColor) = when (theme) {
                "FROST" -> "#D8F1F5F9" to Color.parseColor("#0F172A")
                "PINK" -> "#E8FCE7F3" to Color.parseColor("#831843")
                "GOLD" -> "#EC1C1917" to Color.parseColor("#FDE047")
                "CLEAR" -> "#00000000" to Color.WHITE
                "AMOLED" -> "#F5000000" to Color.WHITE
                else -> "#E6161A26" to Color.WHITE
            }
            bgPaint.color = Color.parseColor(bgHex)
            val rect = RectF(padX, topY, width - padX, botY)
            if (theme != "CLEAR") {
                canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, bgPaint)
                borderPaint.strokeWidth = 1.3f * dp
                borderPaint.color = when {
                    mood == "CHARGING" -> Color.parseColor("#CC00FFA3")
                    mood == "PANIC" || mood == "LOW" -> Color.parseColor("#CCFF5252")
                    mood == "TIRED" -> Color.parseColor("#CCFBBF24")
                    theme == "GOLD" -> Color.parseColor("#BBFACC15")
                    theme == "PINK" -> Color.parseColor("#BBF472B6")
                    theme == "FROST" -> Color.parseColor("#8894A3B8")
                    else -> Color.parseColor("#44FFFFFF")
                }
                canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, borderPaint)
            }

            val mainPet = PetConfig.byId(PetConfig.getSelectedPet(context))
            var curX = padX + 20 * dp * s
            if (PetConfig.isShowSignalPet(context)) {
                PetCanvasRenderer.drawMascot(canvas, curX, midY, 26 * dp * s, PetConfig.byId("cheeky_mouse"), mood, animPhase + 1.1f, showFx = false)
                curX += 32 * dp * s
            }
            PetCanvasRenderer.drawMascot(canvas, curX, midY, 28 * dp * s, mainPet, mood, animPhase, showFx = true)

            txtPaint.textSize = 12.2f * dp * s
            txtPaint.color = when {
                mood == "PANIC" || mood == "LOW" -> Color.parseColor("#EF4444")
                mood == "TIRED" && theme != "FROST" && theme != "PINK" -> Color.parseColor("#FBBF24")
                mood == "TIRED" -> Color.parseColor("#D97706")
                mood == "CHARGING" && theme != "FROST" && theme != "PINK" -> Color.parseColor("#00FFA3")
                mood == "CHARGING" -> Color.parseColor("#059669")
                else -> defaultTxtColor
            }
            // Mini animated battery capsule gauge
            val gx = curX + 16 * dp * s
            val gw = 20 * dp * s
            val gh = 11 * dp * s
            val gy = midY - gh / 2f
            val gaugeRect = RectF(gx, gy, gx + gw, gy + gh)
            borderPaint.strokeWidth = 1.2f * dp * s
            borderPaint.color = txtPaint.color
            canvas.drawRoundRect(gaugeRect, 3f * dp * s, 3f * dp * s, borderPaint)
            bgPaint.color = txtPaint.color
            canvas.drawRoundRect(RectF(gx + gw, midY - gh * 0.25f, gx + gw + 2.2f * dp * s, midY + gh * 0.25f), 1f * dp, 1f * dp, bgPaint)
            val fillFrac = (shownLevel.coerceIn(0, 100) / 100f)
            val fillW = ((gw - 3f * dp * s) * fillFrac).coerceAtLeast(2f * dp * s)
            canvas.drawRoundRect(RectF(gx + 1.5f * dp * s, gy + 1.5f * dp * s, gx + 1.5f * dp * s + fillW, gy + gh - 1.5f * dp * s), 1.8f * dp * s, 1.8f * dp * s, bgPaint)

            val bolt = if (mood == "CHARGING") "⚡" else ""
            val tempStr = if (PetConfig.isPillShowTemp(context)) " ${latestTempC.toInt()}°" else ""
            canvas.drawText("$shownLevel%$bolt$tempStr", gx + gw + 6 * dp * s, midY + 4.5f * dp * s, txtPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    moved = false
                    scaling = false
                    longPressFired = false
                    startX = lp.x; startY = lp.y
                    touchX = event.rawX; touchY = event.rawY
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, 450L)
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        scaling = true
                        handler.removeCallbacks(longPressRunnable)
                        hideDismissZone()
                        pinchStartDist = pointerDist(event).coerceAtLeast(12f)
                        pinchStartScale = PetConfig.getBarScalePct(context).toFloat()
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (scaling && event.pointerCount >= 2) {
                        val curDist = pointerDist(event)
                        if (curDist > 10f && pinchStartDist > 10f) {
                            val newScale = (pinchStartScale * (curDist / pinchStartDist)).coerceIn(70f, 160f).toInt()
                            if (newScale != PetConfig.getBarScalePct(context)) {
                                PetConfig.setBarScalePct(context, newScale)
                                val (nw, nh) = calcBarDims()
                                lp.width = nw
                                lp.height = nh
                                runCatching { wm.updateViewLayout(this, lp) }
                                invalidate()
                            }
                        }
                        return true
                    }
                    if (scaling) return true
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        handler.removeCallbacks(longPressRunnable)
                        if (!PetConfig.isPillLocked(context)) {
                            if (!moved) showDismissZone()
                            moved = true
                            val screenW = resources.displayMetrics.widthPixels
                            val screenH = resources.displayMetrics.heightPixels
                            lp.x = (startX + dx).coerceIn(0, (screenW - lp.width).coerceAtLeast(0))
                            lp.y = (startY + dy).coerceIn(-(12 * resources.displayMetrics.density).toInt(), (screenH - lp.height).coerceAtLeast(0))
                            runCatching { wm.updateViewLayout(this, lp) }
                            dismissZoneView?.isHot = isOverDismissZone(event.rawX, event.rawY)
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (scaling) {
                        Toast.makeText(context, "Battery Pill Size: ${PetConfig.getBarScalePct(context)}%", Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    handler.removeCallbacks(longPressRunnable)
                    val dropClose = moved && !scaling && isOverDismissZone(event.rawX, event.rawY)
                    hideDismissZone()
                    if (dropClose) {
                        closeBatteryPillOnly()
                        return true
                    }
                    if (moved && !scaling) {
                        PetConfig.setBarPosX(context, lp.x)
                        PetConfig.setBarPosY(context, lp.y)
                    } else if (!moved && !scaling && !longPressFired) {
                        Toast.makeText(context, "$batteryLevel% • ${latestTempC}°C (Hold for Menu • Pinch 2 fingers to Resize)", Toast.LENGTH_SHORT).show()
                    }
                    scaling = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    // Floating Pet with Drag-to-X, Zero-Deadzone Two-Finger Pinch-to-Resize, Long-Press Menu & Interactive Proactive Popups!
    inner class FloatingPetView(
        ctx: Context,
        private val petStyle: PetStyle,
        private val lp: WindowManager.LayoutParams,
        private val phaseOffset: Float
    ) : View(ctx) {
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f
        private var dragging = false
        private var moved = false
        private var scaling = false
        private var longPressFired = false
        private var lastTapTime = 0L
        private var vx = if (Random.nextBoolean()) 3.4f else -3.4f
        private var vy = 0f
        private var loveUntil = 0L
        private var localSpeech: String? = null
        private var localSpeechUntil = 0L
        private var activeAntic = ""
        private var anticUntil = 0L
        private var spinDeg = 0f
        private var facingLeft = false
        private var climbingEdge = 0
        private var climbUntil = 0L
        private var pinchStartDist = 0f
        private var pinchStartDp = 96f

        private val loveQuotes = listOf("Purr! ♥", "Hehe! ♥", "Bestie!", "So cozy!", "+5 XP ♥")

        private val longPressRunnable = Runnable {
            if (dragging && !moved && !scaling) {
                longPressFired = true
                hideDismissZone()
                showRadialWheel(lp.x + lp.width / 2, lp.y + lp.height / 2)
            }
        }

        private fun pointerDist(ev: MotionEvent): Float {
            if (ev.pointerCount < 2) return 0f
            return hypot((ev.getX(1) - ev.getX(0)).toDouble(), (ev.getY(1) - ev.getY(0)).toDouble()).toFloat()
        }

        fun triggerRandomAntic(forceSpin: Boolean = false) {
            val now = System.currentTimeMillis()
            val pick = if (forceSpin) 2 else Random.nextInt(4)
            when (pick) {
                0 -> { activeAntic = "WINK_TONGUE"; anticUntil = now + 2600L; localSpeech = "Hehe! 😜"; localSpeechUntil = now + 2400L }
                1 -> { activeAntic = "SIDE_EYE"; anticUntil = now + 2600L; localSpeech = "Whatcha doing? 👀"; localSpeechUntil = now + 2400L }
                2 -> { spinDeg = 360f; vy = -15f; localSpeech = "Wheee! ✨"; localSpeechUntil = now + 2200L }
                else -> { vx = if (vx >= 0) 9.5f else -9.5f; vy = -10f; localSpeech = "Zoomies! 💨"; localSpeechUntil = now + 2000L }
            }
        }

        fun stepPhysics() {
            val now = System.currentTimeMillis()
            if (now > anticUntil) activeAntic = ""
            if (spinDeg > 0f) spinDeg = (spinDeg - 24f).coerceAtLeast(0f)
            if (dragging || scaling) return

            val dp = resources.displayMetrics.density
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val maxX = (screenW - lp.width).coerceAtLeast(0)
            val maxY = (screenH - lp.height - 60).coerceAtLeast(60)

            // Chase active glowing Yarn Ball!
            if (yarnActive) {
                climbingEdge = 0
                val myCx = lp.x + lp.width / 2f
                val myCy = lp.y + lp.height / 2f
                val dx = yarnCenterX - myCx
                val dy = yarnCenterY - myCy
                val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
                if (dist < 52f * dp) {
                    despawnYarnBall()
                    PetConfig.addXp(context, 15)
                    loveUntil = now + 2400L
                    spinDeg = 360f
                    localSpeech = "Caught it! +15 XP 🧶"
                    localSpeechUntil = now + 3200L
                    playChime()
                    return
                }
                val speed = 11.5f * (dp / 2.5f).coerceAtLeast(1f)
                vx = (dx / dist.coerceAtLeast(1f)) * speed
                vy = (dy / dist.coerceAtLeast(1f)) * speed
                facingLeft = vx < 0f
                lp.x = (lp.x + vx.toInt()).coerceIn(0, maxX)
                lp.y = (lp.y + vy.toInt()).coerceIn(60, maxY)
                runCatching { wm.updateViewLayout(this, lp) }
                return
            }

            if (Random.nextInt(420) == 0 && now > anticUntil && now > loveUntil) triggerRandomAntic()
            if (!PetConfig.isAutoWalk(context)) return

            if (climbingEdge != 0) {
                if (now > climbUntil) {
                    climbingEdge = 0
                    vx = if (lp.x <= 4) 3.8f else -3.8f
                } else {
                    val ny = (lp.y - (2.4f * dp).toInt()).coerceIn(80, maxY)
                    if (ny != lp.y) {
                        lp.y = ny
                        runCatching { wm.updateViewLayout(this, lp) }
                    }
                    return
                }
            }

            var nx = lp.x + vx.toInt()
            var ny = lp.y + vy.toInt()

            if (nx <= 0) {
                nx = 0
                if (Random.nextInt(4) == 0) {
                    climbingEdge = -1
                    climbUntil = now + 2600L
                } else {
                    vx = abs(vx)
                }
            } else if (nx >= maxX) {
                nx = maxX
                if (Random.nextInt(4) == 0) {
                    climbingEdge = 1
                    climbUntil = now + 2600L
                } else {
                    vx = -abs(vx)
                }
            }

            if (ny <= 60) { ny = 60; vy = abs(vy) * 0.6f }
            else if (ny >= maxY) { ny = maxY; vy = -abs(vy) * 0.5f }

            vy *= 0.92f
            if (abs(vx) > 3.4f) vx *= 0.95f
            if (Random.nextInt(170) == 0) vy = -12f
            if (abs(vx) > 0.2f) facingLeft = vx < 0f

            if (abs(nx - lp.x) >= 2 || abs(ny - lp.y) >= 2) {
                lp.x = nx; lp.y = ny
                runCatching { wm.updateViewLayout(this, lp) }
            }
        }

        override fun onDraw(canvas: Canvas) {
            val now = System.currentTimeMillis()
            val override = PetConfig.getActiveMoodOverride(context)
            val mood = PetCanvasRenderer.moodFor(batteryLevel, isCharging, override)
            val loveProg = if (now < loveUntil) (loveUntil - now) / 2200f else 0f

            val pomoEnd = PetConfig.getPomodoroEnd(context)
            val pomoLabel = if (pomoEnd > now) {
                val remSec = (pomoEnd - now) / 1000L
                "🍅 ${remSec / 60}:${String.format("%02d", remSec % 60)}"
            } else null

            val speech = when {
                now < localSpeechUntil -> localSpeech
                now < globalSpeechUntil -> globalSpeech
                pomoLabel != null -> pomoLabel
                else -> null
            }
            val dp = resources.displayMetrics.density
            val bmp = PetSpriteBank.loadSprite(context, petStyle.id)
            if (bmp != null) {
                PetCanvasRenderer.drawIllustratedPet(
                    canvas, width / 2f, height * 0.58f, PetConfig.getPetSizeDp(context) * dp,
                    bmp, mood, animPhase + phaseOffset, showFx = true, loveProgress = loveProg,
                    speech = speech, hat = PetConfig.getHat(context), spinDeg = spinDeg,
                    facingLeft = facingLeft, evolutionStage = PetConfig.getEvolutionStage(context),
                    climbingEdge = climbingEdge
                )
            } else {
                PetCanvasRenderer.drawMascot(
                    canvas, width / 2f, height * 0.60f, PetConfig.getPetSizeDp(context) * dp,
                    petStyle, mood, animPhase + phaseOffset, showFx = true, loveProgress = loveProg,
                    speech = speech, hat = PetConfig.getHat(context), antic = activeAntic, spinDeg = spinDeg
                )
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true; moved = false; scaling = false; longPressFired = false
                    startX = lp.x; startY = lp.y
                    touchX = event.rawX; touchY = event.rawY
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, 460L)
                    return true
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (event.pointerCount >= 2) {
                        scaling = true
                        handler.removeCallbacks(longPressRunnable)
                        hideDismissZone()
                        pinchStartDist = pointerDist(event).coerceAtLeast(12f)
                        pinchStartDp = PetConfig.getPetSizeDp(context).toFloat()
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (scaling && event.pointerCount >= 2) {
                        val curDist = pointerDist(event)
                        if (curDist > 10f && pinchStartDist > 10f) {
                            val newDp = (pinchStartDp * (curDist / pinchStartDist)).coerceIn(48f, 160f).toInt()
                            if (newDp != PetConfig.getPetSizeDp(context)) {
                                PetConfig.setPetSizeDp(context, newDp)
                                val dp = resources.displayMetrics.density
                                val pSize = ((newDp + 44) * dp).toInt()
                                lp.width = pSize
                                lp.height = pSize
                                runCatching { wm.updateViewLayout(this, lp) }
                                invalidate()
                            }
                        }
                        return true
                    }
                    if (scaling) return true
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        if (!moved) showDismissZone()
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (moved && !longPressFired) {
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        lp.x = (startX + dx).coerceIn(0, (screenW - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).coerceIn(0, (screenH - lp.height).coerceAtLeast(0))
                        runCatching { wm.updateViewLayout(this, lp) }
                        dismissZoneView?.isHot = isOverDismissZone(event.rawX, event.rawY)
                    }
                    return true
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    if (scaling) {
                        Toast.makeText(context, "Pet Size: ${PetConfig.getPetSizeDp(context)}dp", Toast.LENGTH_SHORT).show()
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    handler.removeCallbacks(longPressRunnable)
                    val dropClose = moved && !scaling && isOverDismissZone(event.rawX, event.rawY)
                    hideDismissZone()
                    if (dropClose) {
                        closeFloatingPetsOnly()
                        return true
                    }
                    if (!moved && !scaling && !longPressFired) {
                        val now = System.currentTimeMillis()
                        val pCmd = pendingProactiveCmd
                        if (pCmd != null && now < pendingProactiveUntil) {
                            pendingProactiveCmd = null
                            pendingProactiveUntil = 0L
                            if (pCmd == "OPEN_ASSIST") {
                                showCompanionSheet(lp.x, lp.y)
                            } else {
                                val res = SmartAgentEngine.execute(context, pCmd)
                                triggerReaction(res.petBubble, 3400L)
                                Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                            }
                        } else if (now - lastTapTime < 340L) {
                            spawnYarnBall()
                            localSpeech = "Yarn time! 🧶"
                            localSpeechUntil = now + 2200L
                        } else {
                            PetConfig.addXp(context, 5)
                            loveUntil = now + 2200L
                            localSpeech = loveQuotes[Random.nextInt(loveQuotes.size)]
                            localSpeechUntil = now + 2200L
                        }
                        lastTapTime = now
                        invalidate()
                    }
                    scaling = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    inner class FullStatusBarView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val gradId = PetConfig.getStatusBarGradient(context)
            val cols = PetConfig.gradientColors(gradId)
            val lightBg = PetConfig.isLightGradient(gradId)
            val margin = PetConfig.getStatusBarMarginDp(context) * dp
            val rounded = PetConfig.isStatusBarRounded(context)
            val topPad = if (rounded) 2f * dp else 0f
            val rect = RectF(margin, topPad, width - margin, height - (if (rounded) 2f * dp else 0f))
            val radius = if (rounded) rect.height() * 0.5f else 0f

            bgPaint.shader = LinearGradient(rect.left, 0f, rect.right, 0f, cols[0], cols[1], Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
            bgPaint.shader = null

            val fg = if (lightBg) Color.parseColor("#0F172A") else Color.WHITE
            val cy = rect.centerY()

            // Left: live clock + mini pet icon
            textPaint.color = fg
            textPaint.textSize = (rect.height() * 0.46f).coerceIn(11f * dp, 15f * dp)
            textPaint.textAlign = Paint.Align.LEFT
            val timeStr = timeFmt.format(Date())
            val leftStart = rect.left + 12f * dp
            val fm = textPaint.fontMetrics
            canvas.drawText(timeStr, leftStart, cy - (fm.ascent + fm.descent) / 2f, textPaint)

            val petId = PetConfig.getSelectedPet(context)
            val bmp = PetSpriteBank.loadSprite(context, petId)
            val iconSize = (rect.height() * 0.72f).coerceIn(16f * dp, 24f * dp)
            val iconCx = leftStart + textPaint.measureText(timeStr) + 16f * dp
            if (bmp != null) {
                val dst = RectF(iconCx - iconSize / 2f, cy - iconSize / 2f, iconCx + iconSize / 2f, cy + iconSize / 2f)
                canvas.drawBitmap(bmp, null, dst, bmpPaint)
            } else {
                val style = PetConfig.byId(petId)
                val mood = PetCanvasRenderer.moodFor(batteryLevel, isCharging, PetConfig.getActiveMoodOverride(context))
                PetCanvasRenderer.drawMascot(canvas, iconCx, cy, iconSize, style, mood, animPhase, showFx = false)
            }

            // Right: battery % + liquid battery capsule + signal bars
            val displayLvl = when (PetConfig.getTrollMode(context)) {
                1 -> 1; 2 -> 999; else -> batteryLevel
            }
            val pctText = if (isCharging) "$displayLvl%⚡" else "$displayLvl%"
            textPaint.textAlign = Paint.Align.RIGHT
            val rightEdge = rect.right - 12f * dp
            canvas.drawText(pctText, rightEdge, cy - (fm.ascent + fm.descent) / 2f, textPaint)

            val pctW = textPaint.measureText(pctText)
            val batW = 24f * dp
            val batH = (rect.height() * 0.44f).coerceIn(10f * dp, 14f * dp)
            val batRight = rightEdge - pctW - 6f * dp
            val batLeft = batRight - batW
            val batRect = RectF(batLeft, cy - batH / 2f, batRight, cy + batH / 2f)
            strokePaint.color = fg
            strokePaint.strokeWidth = 1.5f * dp
            canvas.drawRoundRect(batRect, 3.5f * dp, 3.5f * dp, strokePaint)

            val fillFrac = (batteryLevel / 100f).coerceIn(0.08f, 1f)
            val fillColor = when {
                isCharging -> Color.parseColor("#00FFA3")
                batteryLevel < 20 -> Color.parseColor("#FF4757")
                batteryLevel < 40 -> Color.parseColor("#F59E0B")
                else -> if (lightBg) Color.parseColor("#059669") else Color.parseColor("#34D399")
            }
            barPaint.color = fillColor
            val pad = 2f * dp
            canvas.drawRoundRect(
                RectF(batRect.left + pad, batRect.top + pad, batRect.left + pad + (batW - 2 * pad) * fillFrac, batRect.bottom - pad),
                2f * dp, 2f * dp, barPaint
            )

            // Signal bars left of battery
            barPaint.color = fg
            val sigBaseX = batLeft - 18f * dp
            for (i in 0 until 4) {
                val bh = (4f + i * 2.3f) * dp
                val bx = sigBaseX + i * 3.6f * dp
                canvas.drawRoundRect(RectF(bx, cy + batH * 0.45f - bh, bx + 2.2f * dp, cy + batH * 0.45f), 1f * dp, 1f * dp, barPaint)
            }
        }
    }

    inner class DynamicIslandView(
        ctx: Context,
        private val lp: WindowManager.LayoutParams,
        private val minIslandY: Int
    ) : View(ctx) {
        private var expanded = false
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f
        private var moved = false
        private var dragging = false
        private var longPressFired = false

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val btnPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        private val actions = listOf(
            "🎙️" to "Voice",
            "🍅" to "25m",
            "💧" to "1h",
            "🧶" to "Play",
            "✨" to "Agent"
        )

        private val longPressRunnable = Runnable {
            if (dragging && !moved) {
                longPressFired = true
                hideDismissZone()
                showPillQuickMenu(lp.x, lp.y + lp.height)
            }
        }

        private fun toggleExpand() {
            val dp = resources.displayMetrics.density
            val screenW = resources.displayMetrics.widthPixels
            expanded = !expanded
            val targetW = if (expanded) (286 * dp).toInt() else (188 * dp).toInt()
            val targetH = if (expanded) (112 * dp).toInt() else (62 * dp).toInt()
            val centerX = lp.x + lp.width / 2
            lp.width = targetW
            lp.height = targetH
            lp.x = (centerX - targetW / 2).coerceIn(6, (screenW - targetW - 6).coerceAtLeast(6))
            runCatching { wm.updateViewLayout(this, lp) }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val headRoom = 22f * dp
            val pillRect = RectF(4f * dp, headRoom, width - 4f * dp, height - 4f * dp)
            val corner = if (expanded) 24f * dp else pillRect.height() / 2f

            bgPaint.color = Color.parseColor("#EC0B101B")
            canvas.drawRoundRect(pillRect, corner, corner, bgPaint)

            borderPaint.strokeWidth = 1.5f * dp
            borderPaint.color = when {
                isCharging -> Color.parseColor("#00FFA3")
                batteryLevel < 20 -> Color.parseColor("#FF4757")
                else -> Color.parseColor("#5538BDF8")
            }
            canvas.drawRoundRect(pillRect, corner, corner, borderPaint)

            // Peeking hero pet over top-left of Dynamic Island
            val petId = PetConfig.getSelectedPet(context)
            val bmp = PetSpriteBank.loadSprite(context, petId)
            val petSz = 38f * dp
            val petCx = pillRect.left + 26f * dp
            val petCy = headRoom + 6f * dp + sin(animPhase.toDouble()).toFloat() * 1.6f * dp
            if (bmp != null) {
                val dst = RectF(petCx - petSz / 2f, petCy - petSz / 2f, petCx + petSz / 2f, petCy + petSz / 2f)
                canvas.drawBitmap(bmp, null, dst, bmpPaint)
            } else {
                val mood = PetCanvasRenderer.moodFor(batteryLevel, isCharging, PetConfig.getActiveMoodOverride(context))
                PetCanvasRenderer.drawMascot(canvas, petCx, petCy, petSz * 0.85f, PetConfig.byId(petId), mood, animPhase, showFx = false)
            }

            // Status line inside top row
            val now = System.currentTimeMillis()
            val pomoEnd = PetConfig.getPomodoroEnd(context)
            val remCount = PetConfig.getReminders(context).size
            val statusText = when {
                pomoEnd > now -> {
                    val sec = (pomoEnd - now) / 1000L
                    "🍅 ${sec / 60}:${String.format("%02d", sec % 60)} • $batteryLevel%"
                }
                remCount > 0 -> "$batteryLevel% • ⏰ $remCount"
                isCharging -> "$batteryLevel% ⚡ Charging"
                else -> "$batteryLevel% • Lv.${PetConfig.getLevel(context)}"
            }
            textPaint.color = if (batteryLevel < 20 && !isCharging) Color.parseColor("#FF6B6B") else Color.parseColor("#F8FAFC")
            textPaint.textSize = 12.5f * dp
            textPaint.textAlign = Paint.Align.LEFT
            val topRowCy = headRoom + 18f * dp
            val fm = textPaint.fontMetrics
            canvas.drawText(statusText, pillRect.left + 50f * dp, topRowCy - (fm.ascent + fm.descent) / 2f, textPaint)

            // Expand chevron indicator
            subPaint.color = Color.parseColor("#94A3B8")
            subPaint.textSize = 11f * dp
            subPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText(if (expanded) "▲" else "▼", pillRect.right - 14f * dp, topRowCy + 4f * dp, subPaint)

            // Expanded 5-action Mini Control Center row
            if (expanded) {
                val btnTop = headRoom + 38f * dp
                val btnBottom = pillRect.bottom - 10f * dp
                val availW = pillRect.width() - 20f * dp
                val gap = 6f * dp
                val eachW = (availW - gap * (actions.size - 1)) / actions.size
                for (i in actions.indices) {
                    val bx = pillRect.left + 10f * dp + i * (eachW + gap)
                    val br = RectF(bx, btnTop, bx + eachW, btnBottom)
                    btnPaint.color = if (i == 0) Color.parseColor("#2400FFA3") else Color.parseColor("#1E293B")
                    canvas.drawRoundRect(br, 12f * dp, 12f * dp, btnPaint)

                    textPaint.textAlign = Paint.Align.CENTER
                    textPaint.textSize = 14f * dp
                    textPaint.color = Color.WHITE
                    canvas.drawText(actions[i].first, br.centerX(), br.centerY() - 2f * dp, textPaint)

                    subPaint.textAlign = Paint.Align.CENTER
                    subPaint.textSize = 9.5f * dp
                    subPaint.color = Color.parseColor("#CBD5E1")
                    canvas.drawText(actions[i].second, br.centerX(), br.bottom - 6f * dp, subPaint)
                }
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val dp = resources.displayMetrics.density
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true; moved = false; longPressFired = false
                    startX = lp.x; startY = lp.y
                    touchX = event.rawX; touchY = event.rawY
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, 520L)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        if (!moved) showDismissZone()
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (moved && !longPressFired && !PetConfig.isPillLocked(context)) {
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        lp.x = (startX + dx).coerceIn(0, (screenW - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).coerceIn(minIslandY, (screenH - lp.height - 40).coerceAtLeast(minIslandY))
                        runCatching { wm.updateViewLayout(this, lp) }
                        dismissZoneView?.isHot = isOverDismissZone(event.rawX, event.rawY)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    handler.removeCallbacks(longPressRunnable)
                    val dropClose = moved && isOverDismissZone(event.rawX, event.rawY)
                    hideDismissZone()
                    if (dropClose) {
                        closeBatteryPillOnly()
                        return true
                    }
                    if (moved) {
                        PetConfig.setBarPosX(context, lp.x)
                        PetConfig.setBarPosY(context, lp.y)
                        return true
                    }
                    if (!longPressFired) {
                        val headRoom = 22f * dp
                        if (expanded && event.y >= headRoom + 34f * dp) {
                            val pillLeft = 14f * dp
                            val availW = (width - 28f * dp).coerceAtLeast(1f)
                            val idx = (((event.x - pillLeft) / availW) * actions.size).toInt().coerceIn(0, actions.lastIndex)
                            toggleExpand()
                            when (idx) {
                                0 -> launchVoiceAgent()
                                1 -> {
                                    PetConfig.setPomodoroEnd(context, System.currentTimeMillis() + 25 * 60_000L)
                                    triggerReaction("25m Focus started! 🍅", 3200L)
                                }
                                2 -> {
                                    val res = SmartAgentEngine.execute(context, "water every 1 hour")
                                    triggerReaction(res.petBubble, 3200L)
                                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                }
                                3 -> spawnYarnBall()
                                4 -> showCompanionSheet(lp.x, lp.y + lp.height)
                            }
                        } else {
                            toggleExpand()
                        }
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }

    inner class RadialWheelView(
        ctx: Context,
        private val anchorX: Int,
        private val anchorY: Int
    ) : View(ctx) {
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            color = Color.WHITE
        }

        private val items = listOf(
            Triple("🍅", "Focus", Color.parseColor("#10B981")),
            Triple("✨", "Agent", Color.parseColor("#8B5CF6")),
            Triple("🧶", "Play", Color.parseColor("#EC4899")),
            Triple("⚙️", "Menu", Color.parseColor("#38BDF8")),
            Triple("🎙️", "Voice", Color.parseColor("#00FFA3"))
        )

        private fun orbCenters(): List<Pair<Float, Float>> {
            val dp = resources.displayMetrics.density
            val cx = width / 2f
            val cy = height / 2f
            val r = 84f * dp
            return items.indices.map { i ->
                val angle = Math.toRadians((-90.0 + i * 72.0))
                (cx + cos(angle).toFloat() * r) to (cy + sin(angle).toFloat() * r)
            }
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val cx = width / 2f
            val cy = height / 2f

            ringPaint.color = Color.parseColor("#5500FFA3")
            ringPaint.strokeWidth = 2f * dp
            canvas.drawCircle(cx, cy, 84f * dp, ringPaint)

            val centers = orbCenters()
            val orbR = 28f * dp
            for (i in items.indices) {
                val (ox, oy) = centers[i]
                val (emoji, label, accent) = items[i]
                orbPaint.color = Color.parseColor("#EA0B101B")
                canvas.drawCircle(ox, oy, orbR, orbPaint)

                strokePaint.color = accent
                strokePaint.strokeWidth = 2.2f * dp
                canvas.drawCircle(ox, oy, orbR, strokePaint)

                iconPaint.textSize = 18f * dp
                canvas.drawText(emoji, ox, oy + 2f * dp, iconPaint)

                labelPaint.textSize = 9.5f * dp
                canvas.drawText(label, ox, oy + 16f * dp, labelPaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                dismissQuickMenu()
                return true
            }
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                val dp = resources.displayMetrics.density
                val centers = orbCenters()
                var hit = -1
                for (i in centers.indices) {
                    val d = hypot((event.x - centers[i].first).toDouble(), (event.y - centers[i].second).toDouble()).toFloat()
                    if (d <= 36f * dp) { hit = i; break }
                }
                dismissQuickMenu()
                when (hit) {
                    0 -> {
                        PetConfig.setPomodoroEnd(context, System.currentTimeMillis() + 25 * 60_000L)
                        triggerReaction("25m Focus started! 🍅", 3200L)
                    }
                    1 -> showCompanionSheet(anchorX, anchorY)
                    2 -> spawnYarnBall()
                    3 -> showQuickMenu(anchorX, anchorY)
                    4 -> launchVoiceAgent()
                }
                return true
            }
            return true
        }
    }

    inner class YarnBallView(ctx: Context, private val lp: WindowManager.LayoutParams) : View(ctx) {
        private var vx = if (Random.nextBoolean()) 9.5f else -9.5f
        private var vy = 4.5f
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        fun stepBall() {
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val maxX = (screenW - lp.width).coerceAtLeast(0)
            val maxY = (screenH - lp.height - 90).coerceAtLeast(90)
            vy += 0.65f
            var nx = lp.x + vx.toInt()
            var ny = lp.y + vy.toInt()
            if (nx <= 0) { nx = 0; vx = abs(vx) * 0.92f }
            else if (nx >= maxX) { nx = maxX; vx = -abs(vx) * 0.92f }
            if (ny <= 80) { ny = 80; vy = abs(vy) * 0.8f }
            else if (ny >= maxY) { ny = maxY; vy = -abs(vy) * 0.82f; if (abs(vy) < 4f) vy = -11f }
            lp.x = nx
            lp.y = ny
            yarnCenterX = lp.x + lp.width / 2f
            yarnCenterY = lp.y + lp.height / 2f
            runCatching { wm.updateViewLayout(this, lp) }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val cx = width / 2f
            val cy = height / 2f
            val r = width * 0.34f
            glowPaint.color = Color.parseColor("#5500FFA3")
            canvas.drawCircle(cx, cy, r * 1.38f, glowPaint)
            ballPaint.color = Color.parseColor("#00FFA3")
            canvas.drawCircle(cx, cy, r, ballPaint)
            linePaint.color = Color.parseColor("#065F46")
            linePaint.strokeWidth = 2f * dp
            canvas.drawArc(RectF(cx - r * 0.8f, cy - r * 0.8f, cx + r * 0.8f, cy + r * 0.8f), 20f, 140f, false, linePaint)
            canvas.drawArc(RectF(cx - r * 0.7f, cy - r * 0.7f, cx + r * 0.7f, cy + r * 0.7f), 200f, 130f, false, linePaint)
        }
    }


    private fun launchVoiceAgent() {
        val i = Intent(this, VoiceAgentActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { startActivity(i) }
    }

    private fun despawnYarnBall() {
        yarnActive = false
        yarnBallView?.let { runCatching { wm.removeView(it) } }
        yarnBallView = null
        yarnBallParams = null
    }

    private fun spawnYarnBall() {
        despawnYarnBall()
        val dp = resources.displayMetrics.density
        val size = (44f * dp).toInt()
        val screenW = resources.displayMetrics.widthPixels
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            size,
            size,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screenW / 2 - size / 2).coerceAtLeast(0)
            y = (160f * dp).toInt()
        }
        val ball = YarnBallView(this, lp)
        yarnBallView = ball
        yarnBallParams = lp
        yarnCenterX = lp.x + size / 2f
        yarnCenterY = lp.y + size / 2f
        yarnActive = true
        runCatching { wm.addView(ball, lp) }
        handler.postDelayed({ if (yarnActive && yarnBallView === ball) despawnYarnBall() }, 9000L)
    }

    private fun showRadialWheel(anchorX: Int, anchorY: Int) {
        dismissQuickMenu()
        val dp = resources.displayMetrics.density
        val size = (240f * dp).toInt()
        val screenW = resources.displayMetrics.widthPixels
        val screenH = resources.displayMetrics.heightPixels
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            size,
            size,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (anchorX - size / 2).coerceIn(0, (screenW - size).coerceAtLeast(0))
            y = (anchorY - size / 2).coerceIn((48f * dp).toInt(), (screenH - size - (48f * dp).toInt()).coerceAtLeast(0))
        }
        val wheel = RadialWheelView(this, anchorX, anchorY)
        quickMenuView = wheel
        runCatching { wm.addView(wheel, lp) }
    }

    private fun runLiveDemoSequence() {
        val savedLevel = batteryLevel
        val savedCharging = isCharging
        // Phase 1: 1% Critical Panic (0s - 3.5s)
        batteryLevel = 1
        latestLevel = 1
        isCharging = false
        latestCharging = false
        PetConfig.setMoodOverride(this, "PANIC")
        triggerReaction("1% LEFT!! PLUG ME IN! 😱", 3400L)
        forceRedraw()

        // Phase 2: Fast Charging Celebration (3.5s - 6.8s)
        handler.postDelayed({
            batteryLevel = 88
            latestLevel = 88
            isCharging = true
            latestCharging = true
            PetConfig.setMoodOverride(this, "CHARGING")
            triggerReaction("CHARGING! INSTANT PEACE ⚡", 3200L)
            forceRedraw()
        }, 3500L)

        // Phase 3: Glowing Yarn Ball Play (6.8s - 10.5s)
        handler.postDelayed({
            PetConfig.setMoodOverride(this, "")
            spawnYarnBall()
            triggerReaction("YARN TIME! 🧶", 3200L)
            forceRedraw()
        }, 6800L)

        // Phase 4: Restore real battery state (11.0s)
        handler.postDelayed({
            batteryLevel = savedLevel
            latestLevel = savedLevel
            isCharging = savedCharging
            latestCharging = savedCharging
            PetConfig.setMoodOverride(this, "")
            forceRedraw()
        }, 11000L)
    }

}
