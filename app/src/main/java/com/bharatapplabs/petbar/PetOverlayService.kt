package com.bharatapplabs.petbar

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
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
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat

class PetOverlayService : Service() {
    companion object {
        const val CHANNEL_ID = "petbar_overlay_channel"
        const val ACTION_REFRESH = "com.bharatapplabs.petbar.REFRESH"
        var isRunning = false
    }

    private lateinit var wm: WindowManager
    private var barView: StatusBarOverlayView? = null
    private var petView: FloatingPetView? = null
    private var petParams: WindowManager.LayoutParams? = null

    private var batteryLevel = 85
    private var isCharging = false
    private var animPhase = 0f
    private val handler = Handler(Looper.getMainLooper())

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val lvl = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lvl >= 0 && scale > 0) batteryLevel = (lvl * 100) / scale
            val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            isCharging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        }
    }

    private val ticker = object : Runnable {
        override fun run() {
            animPhase += 0.22f
            barView?.invalidate()
            petView?.invalidate()
            val delay = if (PetConfig.isFpsSaver(this@PetOverlayService)) 42L else 16L
            handler.postDelayed(this, delay)
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startForegroundCompat()
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        attachOverlays()
        handler.post(ticker)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REFRESH) {
            detachOverlays()
            attachOverlays()
        }
        return START_STICKY
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "PetBar Studio Overlay", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("PetBar Studio is live")
            .setContentText("Zero ads • Live emoji battery & Shimeji pet active")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
        startForeground(101, notif)
    }

    private fun attachOverlays() {
        val dp = resources.displayMetrics.density
        val barLp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            (34 * dp).toInt(),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (10 * dp).toInt()
            y = (4 * dp).toInt()
        }
        barView = StatusBarOverlayView(this)
        wm.addView(barView, barLp)

        if (PetConfig.isShowFloatingPet(this)) {
            val pSize = (64 * dp).toInt()
            petParams = WindowManager.LayoutParams(
                pSize, pSize,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = (24 * dp).toInt()
                y = (220 * dp).toInt()
            }
            petView = FloatingPetView(this)
            wm.addView(petView, petParams)
        }
    }

    private fun detachOverlays() {
        barView?.let { runCatching { wm.removeView(it) } }
        petView?.let { runCatching { wm.removeView(it) } }
        barView = null
        petView = null
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(ticker)
        runCatching { unregisterReceiver(batteryReceiver) }
        detachOverlays()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    inner class StatusBarOverlayView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DE181825") }
        private val txtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 12f * resources.displayMetrics.density
            isFakeBoldText = true
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val dp = resources.displayMetrics.density
            val w = if (PetConfig.isShowSignalPet(context)) (132 * dp).toInt() else (98 * dp).toInt()
            setMeasuredDimension(w, (34 * dp).toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val dp = resources.displayMetrics.density
            val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
            canvas.drawRoundRect(rect, 17 * dp, 17 * dp, bgPaint)

            val mood = PetCanvasRenderer.moodFor(batteryLevel, isCharging)
            val mainPet = PetConfig.byId(PetConfig.getSelectedPet(context))
            var curX = 18 * dp

            if (PetConfig.isShowSignalPet(context)) {
                PetCanvasRenderer.drawMascot(canvas, curX, height / 2f, 24 * dp, PetConfig.byId("cheeky_mouse"), "FULL", animPhase + 1.2f)
                curX += 30 * dp
            }
            PetCanvasRenderer.drawMascot(canvas, curX, height / 2f, 26 * dp, mainPet, mood, animPhase)
            txtPaint.color = when (mood) {
                "PANIC", "CRITICAL" -> Color.parseColor("#FF7675")
                "CHARGING" -> Color.parseColor("#55EFC4")
                else -> Color.WHITE
            }
            val lbl = "$batteryLevel%${if (isCharging) "+" else ""}"
            canvas.drawText(lbl, curX + 16 * dp, height / 2f + 4.5f * dp, txtPaint)
        }
    }

    inner class FloatingPetView(ctx: Context) : View(ctx) {
        private var startX = 0
        private var startY = 0
        private var touchX = 0f
        private var touchY = 0f

        override fun onDraw(canvas: Canvas) {
            val mood = PetCanvasRenderer.moodFor(batteryLevel, isCharging)
            val pet = PetConfig.byId(PetConfig.getSelectedPet(context))
            PetCanvasRenderer.drawMascot(canvas, width / 2f, height / 2f, width * 0.9f, pet, mood, animPhase)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val lp = petParams ?: return false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = lp.x; startY = lp.y
                    touchX = event.rawX; touchY = event.rawY
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = startX + (event.rawX - touchX).toInt()
                    lp.y = startY + (event.rawY - touchY).toInt()
                    wm.updateViewLayout(this, lp)
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}
