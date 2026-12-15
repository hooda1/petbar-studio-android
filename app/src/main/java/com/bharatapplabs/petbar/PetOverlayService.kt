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
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlin.math.abs
import kotlin.random.Random

class PetOverlayService : Service() {
    companion object {
        const val CHANNEL_ID = "petbar_overlay_channel"
        const val ACTION_REFRESH = "com.bharatapplabs.petbar.REFRESH"
        const val ACTION_TOGGLE_PAUSE = "com.bharatapplabs.petbar.TOGGLE_PAUSE"
        var isRunning = false
        var isPaused = false
        var latestLevel = 85
        var latestCharging = false
        var latestTempC = 30.0f
    }

    private lateinit var wm: WindowManager
    private var barView: StatusBarOverlayView? = null
    private var quickMenuView: View? = null
    private val petViews = mutableListOf<FloatingPetView>()

    private var batteryLevel = 85
    private var isCharging = false
    private var lastChargingState: Boolean? = null
    private var alarmFiredForCycle = false
    private var overheatWarnedAt = 0L

    private var animPhase = 0f
    private var globalSpeech: String? = null
    private var globalSpeechUntil = 0L

    private val handler = Handler(Looper.getMainLooper())

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_CONNECTED -> {
                    isCharging = true
                    latestCharging = true
                    alarmFiredForCycle = false
                    triggerReaction("Yum! ⚡")
                    forceRedraw()
                }
                Intent.ACTION_POWER_DISCONNECTED -> {
                    isCharging = false
                    latestCharging = false
                    alarmFiredForCycle = false
                    val msg = if (batteryLevel < 20) "Feed me! 🪫" else "Let's play!"
                    triggerReaction(msg)
                    forceRedraw()
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                    if (lvl >= 0 && scale > 0) {
                        batteryLevel = (lvl * 100) / scale
                        latestLevel = batteryLevel
                    }
                    val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300)
                    latestTempC = tempTenths / 10f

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
                        runCatching {
                            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                            RingtoneManager.getRingtone(applicationContext, uri)?.play()
                        }
                        Toast.makeText(this@PetOverlayService, "PetBar: Battery reached $alarmTarget%!", Toast.LENGTH_LONG).show()
                    }
                    forceRedraw()
                }
            }
        }
    }

    private fun triggerReaction(text: String, durationMs: Long = 3200L) {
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
            }
            ACTION_TOGGLE_PAUSE -> {
                dismissQuickMenu()
                isPaused = !isPaused
                if (isPaused) detachOverlays() else attachOverlays()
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
        val toggleIntent = Intent(this, PetOverlayService::class.java).apply { action = ACTION_TOGGLE_PAUSE }
        val togglePi = PendingIntent.getService(
            this, 1, toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val openIntent = Intent(this, MainActivity::class.java)
        val openPi = PendingIntent.getActivity(
            this, 2, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val actionLabel = if (isPaused) "Resume Pets" else "Hide Pets"
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(if (isPaused) "PetBar Studio (Hidden)" else "PetBar Studio is live")
            .setContentText("Hold any pet for Quick Menu • Tap '$actionLabel'")
            .setSmallIcon(R.drawable.ic_petbar_notif)
            .setContentIntent(openPi)
            .addAction(0, actionLabel, togglePi)
            .setOngoing(true)
            .build()
        startForeground(101, notif)
    }

    private fun showQuickMenu(anchorX: Int, anchorY: Int) {
        dismissQuickMenu()
        val dp = resources.displayMetrics.density
        fun d(v: Int) = (v * dp).toInt()

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(d(12), d(10), d(12), d(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#F2141926"))
                cornerRadius = d(20).toFloat()
                setStroke(d(1), Color.parseColor("#AA00FFA3"))
            }
        }

        val header = TextView(this).apply {
            text = "Pet Quick Controls  •  $batteryLevel% (${latestTempC}°C)"
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#00FFA3"))
            setPadding(d(4), 0, d(4), d(8))
        }
        card.addView(header)

        fun chip(label: String, bgHex: String = "#232B3E", onClick: () -> Unit): TextView = TextView(this).apply {
            text = label
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(d(10), d(8), d(10), d(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = d(12).toFloat()
            }
            setOnClickListener { onClick() }
        }

        // Row 1: Size -, Size +, Next Pet
        val row1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val r1Items = listOf(
            chip("− Smaller") {
                val next = (PetConfig.getPetSizeDp(this) - 16).coerceAtLeast(56)
                PetConfig.setPetSizeDp(this, next)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            },
            chip("+ Bigger") {
                val next = (PetConfig.getPetSizeDp(this) + 16).coerceAtMost(140)
                PetConfig.setPetSizeDp(this, next)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            },
            chip("🐾 Swap Pet") {
                val next = PetConfig.cycleNextPet(this)
                triggerReaction(next.name, 2200L)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            }
        )
        r1Items.forEach { v ->
            row1.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(d(3), 0, d(3), d(6))
            })
        }
        card.addView(row1)

        // Row 2: Walk toggle, Party count, Hide Pets, Open App
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val walkLabel = if (PetConfig.isAutoWalk(this)) "⏸ Stay" else "🚶 Walk"
        val curCount = PetConfig.getPetCount(this)
        val nextCount = (curCount % 4) + 1
        val r2Items = listOf(
            chip(walkLabel) {
                PetConfig.setAutoWalk(this, !PetConfig.isAutoWalk(this))
                dismissQuickMenu()
            },
            chip("🎉 ${nextCount} Pets") {
                PetConfig.setPetCount(this, nextCount)
                dismissQuickMenu(); detachOverlays(); attachOverlays()
            },
            chip("🙈 Hide", "#4C1D3D") {
                dismissQuickMenu()
                isPaused = true
                detachOverlays()
                startForegroundCompat()
                Toast.makeText(this, "Pets hidden — tap 'Resume Pets' in notification", Toast.LENGTH_SHORT).show()
            },
            chip("⚙️ App", "#0F766E") {
                dismissQuickMenu()
                startActivity(Intent(this, MainActivity::class.java).apply { flags = Intent.FLAG_ACTIVITY_NEW_TASK })
            }
        )
        r2Items.forEach { v ->
            row2.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                setMargins(d(3), 0, d(3), d(6))
            })
        }
        card.addView(row2)

        val closeBtn = TextView(this).apply {
            text = "Close Menu ✕"
            textSize = 11.5f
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
            x = anchorX.coerceIn(d(12), (screenW - d(300)).coerceAtLeast(d(12)))
            y = (anchorY - d(130)).coerceIn(d(60), (screenH - d(220)).coerceAtLeast(d(60)))
        }
        card.setOnTouchListener { _, ev ->
            if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                dismissQuickMenu()
                true
            } else false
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
            val pSize = ((sizeDp + 38) * dp).toInt()
            val screenW = resources.displayMetrics.widthPixels
            val screenH = resources.displayMetrics.heightPixels

            for (i in 0 until count) {
                val petStyle = PetConfig.PETS[(mainIdx + i) % PetConfig.PETS.size]
                val lp = WindowManager.LayoutParams(
                    pSize, pSize,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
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

    inner class StatusBarOverlayView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E4161A26") }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#44FFFFFF")
        }
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            isFakeBoldText = true
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val dp = resources.displayMetrics.density
            val s = PetConfig.getBarScalePct(context) / 100f
            val w = if (PetConfig.isShowSignalPet(context)) (148 * dp * s).toInt() else (108 * dp * s).toInt()
            setMeasuredDimension(w, (36 * dp * s).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val s = PetConfig.getBarScalePct(context) / 100f
            val override = PetConfig.getMoodOverride(context)
            val mood = PetCanvasRenderer.moodFor(batteryLevel, isCharging, override)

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
                PetCanvasRenderer.drawMascot(
                    canvas, curX, height / 2f, 26 * dp * s,
                    PetConfig.byId("cheeky_mouse"), mood, animPhase + 1.1f, showFx = false
                )
                curX += 32 * dp * s
            }
            PetCanvasRenderer.drawMascot(
                canvas, curX, height / 2f, 28 * dp * s,
                mainPet, mood, animPhase, showFx = true
            )
            txtPaint.textSize = 12.5f * dp * s
            txtPaint.color = when (mood) {
                "PANIC", "CRITICAL" -> Color.parseColor("#FF7675")
                "CHARGING" -> Color.parseColor("#00FFA3")
                "TIRED" -> Color.parseColor("#93C5FD")
                else -> Color.WHITE
            }
            val bolt = if (mood == "CHARGING") "⚡" else ""
            val lbl = "$batteryLevel%$bolt"
            canvas.drawText(lbl, curX + 18 * dp * s, height / 2f + 4.5f * dp * s, txtPaint)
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

        private val loveQuotes = listOf("Purr! ♥", "Hehe! ♥", "Bestie!", "So cozy!", "♡")

        private val longPressRunnable = Runnable {
            if (dragging && !moved) {
                longPressFired = true
                showQuickMenu(lp.x, lp.y)
            }
        }

        fun stepPhysics() {
            if (dragging || !PetConfig.isAutoWalk(context)) return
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
            if (abs(vx) > 3.2f) vx *= 0.94f
            if (Random.nextInt(180) == 0) vy = -11f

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
            val speech = when {
                now < localSpeechUntil -> localSpeech
                now < globalSpeechUntil -> globalSpeech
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
                speech = speech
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
                    handler.postDelayed(longPressRunnable, 480L)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - touchX).toInt()
                    val dy = (event.rawY - touchY).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) {
                        moved = true
                        handler.removeCallbacks(longPressRunnable)
                    }
                    if (moved && !longPressFired) {
                        val screenW = resources.displayMetrics.widthPixels
                        val screenH = resources.displayMetrics.heightPixels
                        lp.x = (startX + dx).coerceIn(0, (screenW - lp.width).coerceAtLeast(0))
                        lp.y = (startY + dy).coerceIn(40, (screenH - lp.height - 40).coerceAtLeast(40))
                        runCatching { wm.updateViewLayout(this, lp) }
                    }
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    dragging = false
                    handler.removeCallbacks(longPressRunnable)
                    if (!moved && !longPressFired) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime < 340L) {
                            // Double-Tap: Instant live battery & temperature bubble!
                            localSpeech = "$batteryLevel% • ${latestTempC}°C"
                            localSpeechUntil = now + 2800L
                        } else {
                            // Single-Tap: Petting hearts + happy hop!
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
