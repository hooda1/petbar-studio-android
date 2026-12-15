package com.bharatapplabs.petbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

class PetOverlayService : Service() {
    companion object {
        const val CHANNEL_ID = "petbar_overlay_channel"
        const val ACTION_REFRESH = "com.bharatapplabs.petbar.REFRESH"
        const val ACTION_TOGGLE_PAUSE = "com.bharatapplabs.petbar.TOGGLE_PAUSE"
        const val ACTION_TOGGLE_GHOST = "com.bharatapplabs.petbar.TOGGLE_GHOST"
        var isRunning = false
        var isPaused = false
        var latestLevel = 85
        var latestCharging = false
        var latestTempC = 30.0f
    }

    private lateinit var wm: WindowManager
    private var barView: StatusBarOverlayView? = null
    private var quickMenuView: View? = null
    private var dismissZoneView: DismissZoneView? = null
    private val petViews = mutableListOf<FloatingPetView>()

    private var batteryLevel = 85
    private var isCharging = false
    private var lastChargingState: Boolean? = null
    private var alarmFiredForCycle = false
    private var overheatWarnedAt = 0L
    private var nextCompanionPopAt = 0L

    private var animPhase = 0f
    private var globalSpeech: String? = null
    private var globalSpeechUntil = 0L

    private val handler = Handler(Looper.getMainLooper())

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    isCharging = true; latestCharging = true; alarmFiredForCycle = false
                    triggerReaction("Yum! ⚡")
                    forceRedraw()
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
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
        petViews.forEach { it.invalidate() }
    }

    private val ticker = object : Runnable {
        override fun run() {
            animPhase += 0.20f
            val now = System.currentTimeMillis()

            // Pomodoro completion check
            val pomoEnd = PetConfig.getPomodoroEnd(this@PetOverlayService)
            if (pomoEnd > 0L && now >= pomoEnd) {
                PetConfig.setPomodoroEnd(this@PetOverlayService, 0L)
                PetConfig.addXp(this@PetOverlayService, 25)
                triggerReaction("Focus Done! +25XP 🎉", 5000L)
                playChime()
            }

            // Age & Interest-adaptive Companion Check-In Pop-up
            val freq = PetConfig.getCompanionFreq(this@PetOverlayService)
            if (!isPaused && freq > 0 && petViews.isNotEmpty() && now > nextCompanionPopAt && now > globalSpeechUntil) {
                val intervalMs = if (freq == 2) 38_000L else 120_000L
                if (nextCompanionPopAt == 0L) {
                    nextCompanionPopAt = now + 20_000L
                } else {
                    nextCompanionPopAt = now + intervalMs
                    triggerReaction(PetConfig.nextCompanionQuip(this@PetOverlayService), 4200L)
                    petViews.firstOrNull()?.triggerRandomAntic()
                }
            }

            if (!isPaused) {
                barView?.invalidate()
                petViews.forEach {
                    it.stepPhysics()
                    it.invalidate()
                }
            }
            val delay = if (PetConfig.isFpsSaver(this@PetOverlayService)) 42L else 20L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        isPaused = false
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundCompat()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(batteryReceiver, filter)
        attachOverlays()
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REFRESH -> {
                dismissQuickMenu()
                detachOverlays()
                if (!isPaused) attachOverlays()
                startForegroundCompat()
            }
            ACTION_TOGGLE_PAUSE -> {
                dismissQuickMenu()
                isPaused = !isPaused
                if (isPaused) detachOverlays() else attachOverlays()
                startForegroundCompat()
            }
            ACTION_TOGGLE_GHOST -> {
                PetConfig.setGhostMode(this, !PetConfig.isGhostMode(this))
                dismissQuickMenu()
                detachOverlays()
                if (!isPaused) attachOverlays()
                startForegroundCompat()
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
            .setContentText("Drag pet to ✕ to hide pet • Hold pet for Quick Menu")
            .setSmallIcon(R.drawable.ic_petbar_notif)
            .setContentIntent(openPi)
            .addAction(0, hideLabel, togglePi)
            .addAction(0, ghostLabel, ghostPi)
            .setOngoing(true)
            .build()
        startForeground(101, notif)
    }

    // Bottom-center Drag-to-Dismiss X Circle (Closes ONLY Floating Pet!)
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
        val cx = screenW / 2f
        val cy = screenH - 84 * dp
        return hypot((rawX - cx).toDouble(), (rawY - cy).toDouble()) < (76 * dp)
    }

    private fun closeFloatingPetsOnly() {
        dismissQuickMenu()
        hideDismissZone()
        PetConfig.setShowFloatingPet(this, false)
        petViews.forEach { runCatching { wm.removeView(it) } }
        petViews.clear()
        Toast.makeText(this, "Floating pet closed (Status bar pet stays active!)", Toast.LENGTH_SHORT).show()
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
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00FFA3"))
            setPadding(d(4), 0, d(4), d(8))
        }
        card.addView(header)

        fun chip(label: String, bgHex: String = "#232B3E", onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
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

        // Row 1: Size -, Size +, Swap Pet, Trick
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
                dismissQuickMenu()
                petViews.forEach { it.triggerRandomAntic(forceSpin = true) }
            }
        ))

        // Row 2: Companion Assist, Walk, Ghost Mode, Party Count
        val walkLabel = if (PetConfig.isAutoWalk(this)) "⏸ Stay" else "🚶 Walk"
        val nextCount = (PetConfig.getPetCount(this) % 4) + 1
        addRow(listOf(
            chip("✨ Assist", "#0F766E") {
                dismissQuickMenu()
                showCompanionSheet(anchorX, anchorY)
            },
            chip(walkLabel) {
                PetConfig.setAutoWalk(this, !PetConfig.isAutoWalk(this))
                dismissQuickMenu()
            },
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

        // Row 3: Close Pet Only, Close All, Open Full App
        addRow(listOf(
            chip("✕ Close Pet Only", "#7C2D12") { closeFloatingPetsOnly() },
            chip("⏹ Close All", "#881337") {
                dismissQuickMenu()
                stopSelf()
            },
            chip("⚙️ App", "#1D4ED8") {
                dismissQuickMenu()
                startActivity(Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            }
        ))

        val closeBtn = TextView(this).apply {
            text = "Close Menu ✕"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, d(2), 0, 0)
            setOnClickListener { dismissQuickMenu() }
        }
        card.addView(closeBtn)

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

    // Floating Agentic Companion Mini-Sheet (Reminders, Timers, Calendar, Pomodoro, Quick Note!)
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

        val title = TextView(this).apply {
            text = "✨ Pet Companion Assistant"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            setPadding(0, 0, 0, d(8))
        }
        card.addView(title)

        fun actionBtn(label: String, bgHex: String, onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(d(12), d(9), d(12), d(9))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = d(12).toFloat()
            }
            setOnClickListener { onClick() }
        }

        val btnLp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = d(7)
        }

        val pomoActive = PetConfig.getPomodoroEnd(this) > System.currentTimeMillis()
        card.addView(actionBtn(if (pomoActive) "⏹ Stop Focus Pomodoro" else "🍅 Start 25-Min Focus Pomodoro", "#0F766E") {
            if (pomoActive) {
                PetConfig.setPomodoroEnd(this, 0L)
                triggerReaction("Focus paused!", 2200L)
            } else {
                PetConfig.setPomodoroEnd(this, System.currentTimeMillis() + 25 * 60_000L)
                triggerReaction("25m Focus ON! 🍅", 3000L)
            }
            dismissQuickMenu()
        }, btnLp)

        card.addView(actionBtn("⏰ Set 15-Min Quick Timer", "#1E40AF") {
            dismissQuickMenu()
            runCatching {
                startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, 15 * 60)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "PetBar Reminder")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }.onFailure { Toast.makeText(this, "Open Clock app to set timer", Toast.LENGTH_SHORT).show() }
        }, btnLp)

        card.addView(actionBtn("📅 Schedule Calendar Reminder", "#6D28D9") {
            dismissQuickMenu()
            runCatching {
                startActivity(Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, "PetBar Reminder")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
            }.onFailure { Toast.makeText(this, "No Calendar app found", Toast.LENGTH_SHORT).show() }
        }, btnLp)

        val curNote = PetConfig.getQuickNote(this)
        val noteInput = EditText(this).apply {
            hint = "Quick sticky note..."
            setText(curNote)
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#94A3B8"))
            textSize = 12.5f
            setPadding(d(10), d(8), d(10), d(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1E293B"))
                cornerRadius = d(10).toFloat()
            }
        }
        card.addView(noteInput, btnLp)

        card.addView(actionBtn("📝 Save Sticky Note", "#BE185D") {
            val txt = noteInput.text.toString().trim()
            PetConfig.setQuickNote(this, txt)
            triggerReaction(if (txt.isNotEmpty()) "Saved: $txt" else "Note cleared!", 3000L)
            dismissQuickMenu()
        }, btnLp)

        val closeTv = TextView(this).apply {
            text = "Close ✕"
            textSize = 11.5f
            gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#94A3B8"))
            setOnClickListener { dismissQuickMenu() }
        }
        card.addView(closeTv)

        val screenW = resources.displayMetrics.widthPixels
        val mlp = WindowManager.LayoutParams(
            d(275),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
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

    private fun attachOverlays() {
        val dp = resources.displayMetrics.density
        val scale = PetConfig.getBarScalePct(this) / 100f
        val barH = (36 * dp * scale).toInt()
        val barLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            barH,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (PetConfig.getBarOffsetX(this@PetOverlayService) * dp).toInt()
            y = (PetConfig.getBarOffsetY(this@PetOverlayService) * dp).toInt()
        }
        barView = StatusBarOverlayView(this)
        wm.addView(barView, barLp)

        if (PetConfig.isShowFloatingPet(this)) {
            val count = PetConfig.getPetCount(this)
            val mainId = PetConfig.getSelectedPet(this)
            val mainIdx = PetConfig.PETS.indexOfFirst { it.id == mainId }.coerceAtLeast(0)
            val sizeDp = PetConfig.getPetSizeDp(this)
            val pSize = ((sizeDp + 44) * dp).toInt()
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val ghost = PetConfig.isGhostMode(this)
            val flags = if (ghost) {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            } else {
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }

            for (i in 0 until count) {
                val petStyle = PetConfig.PETS[(mainIdx + i) % PetConfig.PETS.size]
                val lp = WindowManager.LayoutParams(
                    pSize, pSize,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    flags,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = ((24 + i * 74) * dp).toInt().coerceIn(0, (screenW - pSize).coerceAtLeast(0))
                    y = ((240 + i * 95) * dp).toInt().coerceIn(80, (screenH - pSize - 100).coerceAtLeast(80))
                }
                val pv = FloatingPetView(this, petStyle, lp, i * 1.7f)
                petViews.add(pv)
                wm.addView(pv, lp)
            }
        }
    }

    private fun detachOverlays() {
        hideDismissZone()
        barView?.let { runCatching { wm.removeView(it) } }
        barView = null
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
        var hovered = false
            set(value) {
                if (field != value) { field = value; invalidate() }
            }
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val r = if (hovered) 38 * dp else 30 * dp
            bg.color = if (hovered) Color.parseColor("#E6EF4444") else Color.parseColor("#D91E293B")
            ring.color = if (hovered) Color.WHITE else Color.parseColor("#FF6B6B")
            ring.strokeWidth = 2.5f * dp
            canvas.drawCircle(width / 2f, height / 2f, r, bg)
            canvas.drawCircle(width / 2f, height / 2f, r, ring)
            txt.textSize = if (hovered) 24 * dp else 20 * dp
            canvas.drawText("✕", width / 2f, height / 2f + 8 * dp, txt)
        }
    }

    inner class StatusBarOverlayView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E4161A26") }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; isFakeBoldText = true }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val dp = resources.displayMetrics.density
            val s = PetConfig.getBarScalePct(context) / 100f
            val w = if (PetConfig.isShowSignalPet(context)) (152 * dp * s).toInt() else (112 * dp * s).toInt()
            setMeasuredDimension(w, (36 * dp * s).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val s = PetConfig.getBarScalePct(context) / 100f
            val troll = PetConfig.getTrollMode(context)
            val shownLevel = if (troll > 0) troll else batteryLevel
            val override = PetConfig.getMoodOverride(context)
            val mood = if (troll == 1) "PANIC" else if (troll == 999) "CHARGING" else PetCanvasRenderer.moodFor(batteryLevel, isCharging, override)

            val rect = RectF(1f, 1f, width - 1f, height - 1f)
            canvas.drawRoundRect(rect, height / 2f, height / 2f, bgPaint)
            borderPaint.strokeWidth = 1.2f * dp
            borderPaint.color = when (mood) {
                "CHARGING" -> Color.parseColor("#AA00FFA3")
                "PANIC", "CRITICAL" -> Color.parseColor("#AAFF5252")
                else -> Color.parseColor("#38FFFFFF")
            }
            canvas.drawRoundRect(rect, height / 2f, height / 2f, borderPaint)

            val mainPet = PetConfig.byId(PetConfig.getSelectedPet(context))
            var curX = 20 * dp * s
            if (PetConfig.isShowSignalPet(context)) {
                PetCanvasRenderer.drawMascot(canvas, curX, height / 2f, 26 * dp * s, PetConfig.byId("cheeky_mouse"), mood, animPhase + 1.1f, showFx = false)
                curX += 32 * dp * s
            }
            PetCanvasRenderer.drawMascot(canvas, curX, height / 2f, 28 * dp * s, mainPet, mood, animPhase, showFx = true)
            txtPaint.textSize = 12.5f * dp * s
            txtPaint.color = when (mood) {
                "PANIC", "CRITICAL" -> Color.parseColor("#FF7675")
                "CHARGING" -> Color.parseColor("#00FFA3")
                "TIRED" -> Color.parseColor("#93C5FD")
                else -> Color.WHITE
            }
            val bolt = if (mood == "CHARGING") "⚡" else ""
            canvas.drawText("$shownLevel%$bolt", curX + 18 * dp * s, height / 2f + 4.5f * dp * s, txtPaint)
        }
    }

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
        private var longPressFired = false
        private var lastTapTime = 0L
        private var vx = if (Random.nextBoolean()) 2.6f else -2.6f
        private var vy = 0f
        private var loveUntil = 0L
        private var localSpeech: String? = null
        private var localSpeechUntil = 0L

        // Spontaneous Naughty / Cheerful Antics!
        private var activeAntic = ""
        private var anticUntil = 0L
        private var spinDeg = 0f

        private val loveQuotes = listOf("Purr! ♥", "Hehe! ♥", "Bestie!", "So cozy!", "+5 XP ♥")

        private val longPressRunnable = Runnable {
            if (dragging && !moved) {
                longPressFired = true
                hideDismissZone()
                showQuickMenu(lp.x, lp.y)
            }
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
            if (spinDeg > 0f) {
                spinDeg = (spinDeg - 24f).coerceAtLeast(0f)
            }
            if (dragging) return

            // Spontaneous naughty/cheerful antic every ~16 seconds
            if (Random.nextInt(420) == 0 && now > anticUntil && now > loveUntil) {
                triggerRandomAntic()
            }

            if (!PetConfig.isAutoWalk(context)) return
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels
            val maxX = (screenW - lp.width).coerceAtLeast(0)
            val maxY = (screenH - lp.height - 60).coerceAtLeast(60)

            var nx = lp.x + vx.toInt()
            var ny = lp.y + vy.toInt()

            if (nx <= 0) { nx = 0; vx = abs(vx) }
            else if (nx >= maxX) { nx = maxX; vx = -abs(vx) }

            if (ny <= 60) { ny = 60; vy = abs(vy) * 0.6f }
            else if (ny >= maxY) { ny = maxY; vy = -abs(vy) * 0.5f }

            vy *= 0.92f
            if (abs(vx) > 3.2f) vx *= 0.95f
            if (Random.nextInt(170) == 0) vy = -12f

            if (nx != lp.x || ny != lp.y) {
                lp.x = nx
                lp.y = ny
                runCatching { wm.updateViewLayout(this, lp) }
            }
        }

        override fun onDraw(canvas: Canvas) {
            val now = System.currentTimeMillis()
            val override = PetConfig.getMoodOverride(context)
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
            val petDrawSize = PetConfig.getPetSizeDp(context) * dp
            PetCanvasRenderer.drawMascot(
                canvas,
                width / 2f,
                height * 0.60f,
                petDrawSize,
                petStyle,
                mood,
                animPhase + phaseOffset,
                showFx = true,
                loveProgress = loveProg,
                speech = speech,
                hat = PetConfig.getHat(context),
                antic = activeAntic,
                spinDeg = spinDeg
            )
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    moved = false
                    longPressFired = false
                    startX = lp.x; startY = lp.y
                    touchX = event.rawX; touchY = event.rawY
                    handler.removeCallbacks(longPressRunnable)
                    handler.postDelayed(longPressRunnable, 460L)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        if (!moved) showDismissZone()
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (moved && !longPressFired) {
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        lp.x = (startX + dx).coerceIn(0, (screenW - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).coerceIn(40, (screenH - lp.height - 20).coerceAtLeast(40))
                        runCatching { wm.updateViewLayout(this, lp) }
                        dismissZoneView?.hovered = isOverDismissZone(event.rawX, event.rawY)
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    handler.removeCallbacks(longPressRunnable)
                    val dropClose = moved && isOverDismissZone(event.rawX, event.rawY)
                    hideDismissZone()
                    if (dropClose) {
                        closeFloatingPetsOnly()
                        return true
                    }
                    if (!moved && !longPressFired) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime < 340L) {
                            localSpeech = "$batteryLevel% • ${latestTempC}°C"
                            localSpeechUntil = now + 2800L
                        } else {
                            PetConfig.addXp(context, 5)
                            loveUntil = now + 2200L
                            localSpeech = loveQuotes[Random.nextInt(loveQuotes.size)]
                            localSpeechUntil = now + 2200L
                        }
                        lastTapTime = now
                        invalidate()
                    }
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}
