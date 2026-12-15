package com.bharatapplabs.petbar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var toggleBtn: Button
    private lateinit var batteryHealthTv: TextView
    private val petCards = mutableMapOf<String, LinearLayout>()
    private val moodBtns = mutableMapOf<String, Button>()
    private val partyBtns = mutableMapOf<Int, Button>()
    private val alarmBtns = mutableMapOf<Int, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
        }
        buildUi()
        UpdateChecker.check(this, silentIfCurrent = true)
    }

    override fun onResume() {
        super.onResume()
        refreshButtonState()
        refreshBatteryCard()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun cardBg(fillHex: String, strokeHex: String, radiusDp: Int = 18, strokeDp: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(Color.parseColor(fillHex))
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(strokeDp), Color.parseColor(strokeHex))
        }

    private fun buildUi() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#FFF8FC"))
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(36))
        }

        val title = TextView(this).apply {
            text = "PetBar Studio v${BuildConfig.VERSION_NAME}"
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#181C2E"))
        }
        val subtitle = TextView(this).apply {
            text = "100% Free • Zero Forced Ads • Hold any pet for Quick Controls"
            textSize = 13f
            setTextColor(Color.parseColor("#0D9488"))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(2), 0, dp(12))
        }
        root.addView(title)
        root.addView(subtitle)

        batteryHealthTv = TextView(this).apply {
            textSize = 13.5f
            setTextColor(Color.parseColor("#1E293B"))
            background = cardBg("#EFFDF8", "#99F6E4", 14, 1)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(batteryHealthTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })

        toggleBtn = Button(this).apply {
            textSize = 15.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    showTrustPermissionGuide()
                    return@setOnClickListener
                }
                if (PetOverlayService.isRunning) {
                    stopService(Intent(this@MainActivity, PetOverlayService::class.java))
                } else {
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, PetOverlayService::class.java))
                }
                window.decorView.postDelayed({ refreshButtonState() }, 250)
            }
        }
        root.addView(toggleBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })

        root.addView(sectionHeader("Test Live Pet Expressions (Tap to Preview):"))
        val moodRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val moods = listOf("" to "Auto", "CHARGING" to "⚡Charge", "HAPPY" to "😊Happy", "TIRED" to "😴Tired", "PANIC" to "🪫1%")
        for ((code, label) in moods) {
            val b = Button(this).apply {
                text = label
                textSize = 11f
                isAllCaps = false
                setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener {
                    PetConfig.setMoodOverride(this@MainActivity, code)
                    highlightMoodButtons()
                    refreshOverlay()
                }
            }
            moodBtns[code] = b
            moodRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(2), 0, dp(2), dp(12))
            })
        }
        root.addView(moodRow)
        highlightMoodButtons()

        val sliderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#FFFFFF", "#E2E8F0", 16, 1)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        addSlider(sliderCard, "Floating Pet Size", 56, 140, PetConfig.getPetSizeDp(this), "dp") {
            PetConfig.setPetSizeDp(this, it); refreshOverlay()
        }
        addSlider(sliderCard, "Status Bar Pill Size", 80, 140, PetConfig.getBarScalePct(this), "%") {
            PetConfig.setBarScalePct(this, it); refreshOverlay()
        }
        addSlider(sliderCard, "Status Bar Left/Right", 0, 320, PetConfig.getBarOffsetX(this), "dp") {
            PetConfig.setBarOffsetX(this, it); refreshOverlay()
        }
        addSlider(sliderCard, "Status Bar Up/Down", 0, 90, PetConfig.getBarOffsetY(this), "dp") {
            PetConfig.setBarOffsetY(this, it); refreshOverlay()
        }
        root.addView(sliderCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(12)
        })

        root.addView(sectionHeader("Multi-Pet Party Mode (Tap = ♥  |  Double-Tap = Temp  |  Hold = Menu):"))
        val partyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (cnt in 1..4) {
            val b = Button(this).apply {
                text = if (cnt == 1) "1 Pet" else "$cnt Pets"
                textSize = 12f
                isAllCaps = false
                setOnClickListener {
                    PetConfig.setPetCount(this@MainActivity, cnt)
                    highlightPartyButtons()
                    refreshOverlay()
                }
            }
            partyBtns[cnt] = b
            partyRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), dp(12))
            })
        }
        root.addView(partyRow)
        highlightPartyButtons()

        root.addView(sectionHeader("Battery Health Charge Alarm:"))
        val alarmRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((target, label) in listOf(0 to "Off", 80 to "80% Longevity", 100 to "100% Full")) {
            val b = Button(this).apply {
                text = label
                textSize = 12f
                isAllCaps = false
                setOnClickListener {
                    PetConfig.setChargeAlarmTarget(this@MainActivity, target)
                    highlightAlarmButtons()
                }
            }
            alarmBtns[target] = b
            alarmRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(dp(3), 0, dp(3), dp(12))
            })
        }
        root.addView(alarmRow)
        highlightAlarmButtons()

        val toggles = listOf(
            Triple("Signal Pet Companion (Cheeky Mouse)", PetConfig.isShowSignalPet(this), { v: Boolean -> PetConfig.setShowSignalPet(this, v) }),
            Triple("Floating Interactive Shimeji Pets", PetConfig.isShowFloatingPet(this), { v: Boolean -> PetConfig.setShowFloatingPet(this, v) }),
            Triple("Autonomous Walking & Hopping", PetConfig.isAutoWalk(this), { v: Boolean -> PetConfig.setAutoWalk(this, v) }),
            Triple("Auto-Start Pets After Phone Restart", PetConfig.isAutoStartBoot(this), { v: Boolean -> PetConfig.setAutoStartBoot(this, v) }),
            Triple("Battery Saver Mode (24 FPS)", PetConfig.isFpsSaver(this), { v: Boolean -> PetConfig.setFpsSaver(this, v) })
        )
        for ((label, checked, setter) in toggles) {
            val cb = CheckBox(this).apply {
                text = label
                isChecked = checked
                setTextColor(Color.parseColor("#1E293B"))
                setOnCheckedChangeListener { _, isChecked -> setter(isChecked); refreshOverlay() }
            }
            root.addView(cb)
        }

        root.addView(sectionHeader("Choose Your Live Pet (All 12 Free Forever):"))
        val grid = GridLayout(this).apply {
            columnCount = 3
            useDefaultMargins = true
        }
        for (pet in PetConfig.PETS) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                setOnClickListener {
                    PetConfig.setSelectedPet(this@MainActivity, pet.id)
                    highlightPetCards()
                    refreshOverlay()
                    Toast.makeText(this@MainActivity, "Active pet: ${pet.name}", Toast.LENGTH_SHORT).show()
                }
            }
            val preview = PetPreviewView(this, pet)
            card.addView(preview, LinearLayout.LayoutParams(dp(74), dp(74)))
            val nameTv = TextView(this).apply {
                text = pet.name
                textSize = 11.5f
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#1E293B"))
            }
            card.addView(nameTv)
            petCards[pet.id] = card

            val glp = GridLayout.LayoutParams().apply {
                width = 0
                height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            grid.addView(card, glp)
        }
        root.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(16)
        })
        highlightPetCards()

        val shareBtn = Button(this).apply {
            text = "Share PetBar Studio With Friends (100% Free)"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = cardBg("#FF4D88", "#FF4D88", 12, 0)
            setOnClickListener {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(
                        Intent.EXTRA_TEXT,
                        "Give your Android a live cute emoji battery + walking screen pets with zero forced ads! Download PetBar Studio free: ${PetConfig.WEB_URL}"
                    )
                }
                startActivity(Intent.createChooser(send, "Share PetBar Studio"))
            }
        }
        root.addView(shareBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        val guideBtn = Button(this).apply {
            text = "How Screen Overlay Works (100% Private)"
            isAllCaps = false
            setTextColor(Color.parseColor("#0F766E"))
            background = cardBg("#CCFBF1", "#5EEAD4", 12, 1)
            setOnClickListener { showTrustPermissionGuide(infoOnly = true) }
        }
        root.addView(guideBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })

        val updateBtn = Button(this).apply {
            text = "Check for App Updates (Auto-Sync)"
            setTextColor(Color.WHITE)
            background = cardBg("#181C2E", "#181C2E", 12, 0)
            setOnClickListener { UpdateChecker.check(this@MainActivity, silentIfCurrent = false) }
        }
        root.addView(updateBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionHeader(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 14f
        setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#1E293B"))
        setPadding(0, dp(8), 0, dp(6))
    }

    private fun addSlider(
        parent: LinearLayout,
        label: String,
        minVal: Int,
        maxVal: Int,
        currentVal: Int,
        unit: String,
        onChange: (Int) -> Unit
    ) {
        val tv = TextView(this).apply {
            text = "$label: $currentVal$unit"
            textSize = 12.5f
            setTextColor(Color.parseColor("#334155"))
        }
        val sb = SeekBar(this).apply {
            max = maxVal - minVal
            progress = (currentVal - minVal).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = minVal + progress
                    tv.text = "$label: $v$unit"
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        parent.addView(tv)
        parent.addView(sb)
    }

    private fun showTrustPermissionGuide(infoOnly: Boolean = false) {
        val lines = listOf(
            "PetBar Studio needs Android's 'Display over other apps' switch so your cute battery pet stays visible above your status bar.",
            "",
            "Quick 5-Second Setup:",
            "1. Tap 'Open Settings' below",
            "2. Scroll to PetBar Studio (our smiling blue cat icon)",
            "3. Turn ON 'Allow display over other apps' & tap Back",
            "",
            "Privacy Promise:",
            "• 100% offline — zero data collected or shared",
            "• Does NOT ask for invasive Accessibility permission",
            "• Zero forced ads — free forever"
        )
        val msg = lines.joinToString(System.lineSeparator())

        val builder = AlertDialog.Builder(this)
            .setTitle("Safe 5-Second Setup")
            .setMessage(msg)

        if (infoOnly) {
            builder.setPositiveButton("Got It", null)
        } else {
            builder.setPositiveButton("Open Settings →") { _, _ ->
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            builder.setNegativeButton("Cancel", null)
        }
        builder.show()
    }

    private fun refreshBatteryCard() {
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val lvl = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: PetOverlayService.latestLevel
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (lvl >= 0 && scale > 0) (lvl * 100) / scale else PetOverlayService.latestLevel
        val plugged = b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val tempC = (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 300) ?: 300) / 10f
        val status = if (plugged != 0) "⚡ Charging" else "🔋 On Battery"
        val healthCode = b?.getIntExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
        val health = when (healthCode) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Warm"
            else -> "Normal"
        }
        batteryHealthTv.text = "Live Battery: $pct%  •  $status  •  ${tempC}°C ($health)"
    }

    private fun refreshButtonState() {
        if (PetOverlayService.isRunning) {
            toggleBtn.text = "STOP LIVE PETBAR OVERLAY"
            toggleBtn.background = cardBg("#FF4D88", "#FF4D88", 14, 0)
        } else {
            toggleBtn.text = "START LIVE PETBAR OVERLAY ✨"
            toggleBtn.background = cardBg("#00C885", "#00C885", 14, 0)
        }
    }

    private fun highlightPetCards() {
        val sel = PetConfig.getSelectedPet(this)
        for ((id, card) in petCards) {
            card.background = if (id == sel) cardBg("#FFEBF4", "#FF4D88", 16, 2) else cardBg("#FFFFFF", "#E2E8F0", 16, 1)
        }
    }

    private fun highlightMoodButtons() {
        val cur = PetConfig.getMoodOverride(this)
        for ((code, btn) in moodBtns) {
            val active = code == cur
            btn.background = if (active) cardBg("#181C2E", "#00FFA3", 10, 2) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#334155"))
        }
    }

    private fun highlightPartyButtons() {
        val cur = PetConfig.getPetCount(this)
        for ((cnt, btn) in partyBtns) {
            val active = cnt == cur
            btn.background = if (active) cardBg("#FF4D88", "#FF4D88", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#334155"))
        }
    }

    private fun highlightAlarmButtons() {
        val cur = PetConfig.getChargeAlarmTarget(this)
        for ((t, btn) in alarmBtns) {
            val active = t == cur
            btn.background = if (active) cardBg("#0D9488", "#0D9488", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (active) Color.WHITE else Color.parseColor("#334155"))
        }
    }

    private fun refreshOverlay() {
        if (PetOverlayService.isRunning) {
            startService(Intent(this, PetOverlayService::class.java).apply {
                action = PetOverlayService.ACTION_REFRESH
            })
        }
    }

    inner class PetPreviewView(ctx: Context, private val pet: PetStyle) : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            PetCanvasRenderer.drawMascot(canvas, width / 2f, height * 0.56f, width * 0.86f, pet, "HAPPY", 0f, showFx = false)
        }
    }
}
