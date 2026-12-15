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
    private val hatBtns = mutableMapOf<String, Button>()
    private val themeBtns = mutableMapOf<String, Button>()
    private val ageBtns = mutableMapOf<String, Button>()
    private val freqBtns = mutableMapOf<Int, Button>()
    private val interestBtns = mutableMapOf<String, Button>()
    private val partyBtns = mutableMapOf<Int, Button>()
    private val alarmBtns = mutableMapOf<Int, Button>()
    private val trollBtns = mutableMapOf<Int, Button>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10)
        }
        buildUi()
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
        val scroll = ScrollView(this).apply { setBackgroundColor(Color.parseColor("#FFF8FC")) }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(22), dp(18), dp(36))
        }

        root.addView(TextView(this).apply {
            text = "PetBar Studio v${BuildConfig.VERSION_NAME}"
            textSize = 26f; setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#181C2E"))
        })
        root.addView(TextView(this).apply {
            text = "100% Free & Offline • Drag Pill or Pet • Pinch 2 Fingers to Resize"
            textSize = 12.5f; setTextColor(Color.parseColor("#0D9488"))
            setTypeface(null, Typeface.BOLD); setPadding(0, dp(2), 0, dp(10))
        })

        batteryHealthTv = TextView(this).apply {
            textSize = 13f; setTextColor(Color.parseColor("#1E293B"))
            background = cardBg("#EFFDF8", "#99F6E4", 14, 1); setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        root.addView(batteryHealthTv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        toggleBtn = Button(this).apply {
            textSize = 15.5f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    showTrustPermissionGuide(); return@setOnClickListener
                }
                if (PetOverlayService.isRunning) {
                    stopService(Intent(this@MainActivity, PetOverlayService::class.java))
                } else {
                    PetConfig.setShowBatteryPill(this@MainActivity, true)
                    PetConfig.setShowFloatingPet(this@MainActivity, true)
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, PetOverlayService::class.java))
                }
                window.decorView.postDelayed({ refreshButtonState() }, 250)
            }
        }
        root.addView(toggleBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        // Quick Gestures Tip Banner
        root.addView(TextView(this).apply {
            text = "Gestures:  Drag to ✕ = Close item  •  Pinch 2 fingers = Resize  •  Hold = Quick Menu  •  Tap = ♥  •  Double-Tap = Temp"
            textSize = 11.5f; setTextColor(Color.parseColor("#475569"))
            background = cardBg("#F1F5F9", "#CBD5E1", 12, 1); setPadding(dp(12), dp(8), dp(12), dp(8))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // Live Mood Tester
        root.addView(sectionHeader("Test Live Pet Expressions (10s Preview):"))
        val moodRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((code, label) in listOf("" to "Auto", "CHARGING" to "⚡Charge", "HAPPY" to "😊Happy", "TIRED" to "😴Tired", "PANIC" to "🪫1%")) {
            val b = Button(this).apply {
                text = label; textSize = 11f; isAllCaps = false; setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener { PetConfig.setMoodOverrideTimed(this@MainActivity, code, 10_000L); highlightMoodButtons(); refreshOverlay(); if (code.isNotEmpty()) Toast.makeText(this@MainActivity, "10s live preview (auto-returns to real battery)", Toast.LENGTH_SHORT).show() }
            }
            moodBtns[code] = b
            moodRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), dp(12)) })
        }
        root.addView(moodRow); highlightMoodButtons()

        // Battery Pill Themes (6 Styles!)
        root.addView(sectionHeader("Floating Battery Pill Theme:"))
        val themeGrid = GridLayout(this).apply { columnCount = 3 }
        for ((id, label) in PetConfig.PILL_THEMES) {
            val b = Button(this).apply {
                text = label; textSize = 11.5f; isAllCaps = false
                setOnClickListener { PetConfig.setPillTheme(this@MainActivity, id); highlightThemeButtons(); refreshOverlay() }
            }
            themeBtns[id] = b
            themeGrid.addView(b, GridLayout.LayoutParams().apply {
                width = 0; height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        root.addView(themeGrid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        highlightThemeButtons()

        // Wearable Hats
        root.addView(sectionHeader("Pet Accessories & Hats (All Free):"))
        val hatGrid = GridLayout(this).apply { columnCount = 3 }
        for ((id, label) in PetConfig.HATS) {
            val b = Button(this).apply {
                text = label; textSize = 11.5f; isAllCaps = false
                setOnClickListener { PetConfig.setHat(this@MainActivity, id); highlightHatButtons(); refreshOverlay() }
            }
            hatBtns[id] = b
            hatGrid.addView(b, GridLayout.LayoutParams().apply {
                width = 0; height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        root.addView(hatGrid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })
        highlightHatButtons()

        // Companion Personality Card
        val compCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#FFFFFF", "#E2E8F0", 16, 1); setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        compCard.addView(sectionHeader("Companion Personality & Age Vibe:"))
        val ageRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((code, label) in PetConfig.AGE_MODES) {
            val b = Button(this).apply {
                text = label; textSize = 11f; isAllCaps = false; setPadding(dp(4), dp(6), dp(4), dp(6))
                setOnClickListener { PetConfig.setAgeMode(this@MainActivity, code); highlightAgeButtons() }
            }
            ageBtns[code] = b
            ageRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(2), 0, dp(2), dp(8)) })
        }
        compCard.addView(ageRow); highlightAgeButtons()

        compCard.addView(sectionHeader("Your Interests (Tailors Pet Check-Ins — 100% Private):"))
        val intGrid = GridLayout(this).apply { columnCount = 4 }
        for (item in PetConfig.INTEREST_OPTIONS) {
            val b = Button(this).apply {
                text = item; textSize = 10f; isAllCaps = false; setPadding(dp(2), dp(4), dp(2), dp(4))
                setOnClickListener { PetConfig.toggleInterest(this@MainActivity, item); highlightInterestButtons() }
            }
            interestBtns[item] = b
            intGrid.addView(b, GridLayout.LayoutParams().apply {
                width = 0; height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        compCard.addView(intGrid); highlightInterestButtons()

        compCard.addView(sectionHeader("Helpful Check-In Pop-Ups (Never Intrusive):"))
        val freqRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((code, label) in listOf(0 to "Off (Quiet)", 1 to "Gentle", 2 to "Playful")) {
            val b = Button(this).apply {
                text = label; textSize = 11.5f; isAllCaps = false
                setOnClickListener { PetConfig.setCompanionFreq(this@MainActivity, code); highlightFreqButtons() }
            }
            freqBtns[code] = b
            freqRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), dp(4)) })
        }
        compCard.addView(freqRow); highlightFreqButtons()
        root.addView(compCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // Size & Opacity Sliders Card
        val sliderCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg("#FFFFFF", "#E2E8F0", 16, 1); setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        addSlider(sliderCard, "Floating Pet Size (or pinch 2 fingers)", 48, 160, PetConfig.getPetSizeDp(this), "dp") { PetConfig.setPetSizeDp(this, it); refreshOverlay() }
        addSlider(sliderCard, "Battery Pill Size (or pinch 2 fingers)", 70, 160, PetConfig.getBarScalePct(this), "%") { PetConfig.setBarScalePct(this, it); refreshOverlay() }
        addSlider(sliderCard, "Overlay Opacity (Transparency)", 40, 100, PetConfig.getOverlayAlphaPct(this), "%") { PetConfig.setOverlayAlphaPct(this, it); refreshOverlay() }
        sliderCard.addView(Button(this).apply {
            text = "Reset Battery Pill to Safe Position"
            textSize = 11.5f; isAllCaps = false; setTextColor(Color.parseColor("#0F172A"))
            background = cardBg("#E2E8F0", "#CBD5E1", 10, 1)
            setOnClickListener {
                PetConfig.setBarPosX(this@MainActivity, -1)
                PetConfig.setBarPosY(this@MainActivity, -9999)
                PetConfig.setPillLocked(this@MainActivity, false)
                refreshOverlay()
                Toast.makeText(this@MainActivity, "Battery pill centered below status bar!", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        root.addView(sliderCard, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(12) })

        // Multi-Pet Party Mode
        root.addView(sectionHeader("Multi-Pet Party Mode (1–4 Pets on Screen):"))
        val partyRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (cnt in 1..4) {
            val b = Button(this).apply {
                text = if (cnt == 1) "1 Pet" else "$cnt Pets"; textSize = 12f; isAllCaps = false
                setOnClickListener { PetConfig.setPetCount(this@MainActivity, cnt); highlightPartyButtons(); refreshOverlay() }
            }
            partyBtns[cnt] = b
            partyRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), dp(12)) })
        }
        root.addView(partyRow); highlightPartyButtons()

        // Charge Alarm & Prank
        root.addView(sectionHeader("Battery Health Charge Alarm:"))
        val alarmRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((target, label) in listOf(0 to "Off", 80 to "80% Longevity", 100 to "100% Full")) {
            val b = Button(this).apply {
                text = label; textSize = 12f; isAllCaps = false
                setOnClickListener { PetConfig.setChargeAlarmTarget(this@MainActivity, target); highlightAlarmButtons() }
            }
            alarmBtns[target] = b
            alarmRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), dp(12)) })
        }
        root.addView(alarmRow); highlightAlarmButtons()

        root.addView(sectionHeader("Fun Battery Prank Display (Visual Only):"))
        val trollRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((mode, label) in listOf(0 to "Real %", 1 to "Fake 1% 😈", 999 to "Fake 999% ⚡")) {
            val b = Button(this).apply {
                text = label; textSize = 11.5f; isAllCaps = false
                setOnClickListener { PetConfig.setTrollMode(this@MainActivity, mode); highlightTrollButtons(); refreshOverlay() }
            }
            trollBtns[mode] = b
            trollRow.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(3), 0, dp(3), dp(12)) })
        }
        root.addView(trollRow); highlightTrollButtons()

        // Smart Toggles
        val toggles = listOf(
            Triple("Show Floating Emoji Battery Pill", PetConfig.isShowBatteryPill(this), { v: Boolean -> PetConfig.setShowBatteryPill(this, v) }),
            Triple("Lock Battery Pill Position (Prevent Accidental Drag)", PetConfig.isPillLocked(this), { v: Boolean -> PetConfig.setPillLocked(this, v) }),
            Triple("Show Live Temperature (°C) Inside Battery Pill", PetConfig.isPillShowTemp(this), { v: Boolean -> PetConfig.setPillShowTemp(this, v) }),
            Triple("Signal Pet Companion (Cheeky Mouse)", PetConfig.isShowSignalPet(this), { v: Boolean -> PetConfig.setShowSignalPet(this, v) }),
            Triple("Show Floating Interactive Shimeji Pets", PetConfig.isShowFloatingPet(this), { v: Boolean -> PetConfig.setShowFloatingPet(this, v) }),
            Triple("Autonomous Walking, Hopping & Tricks", PetConfig.isAutoWalk(this), { v: Boolean -> PetConfig.setAutoWalk(this, v) }),
            Triple("Auto-Hide in Fullscreen Landscape (Videos & Games)", PetConfig.isAutoHideLandscape(this), { v: Boolean -> PetConfig.setAutoHideLandscape(this, v) }),
            Triple("Ghost Mode (Touch Pass-Through for Gaming)", PetConfig.isGhostMode(this), { v: Boolean -> PetConfig.setGhostMode(this, v) }),
            Triple("Battery Saver Mode (24 FPS)", PetConfig.isFpsSaver(this), { v: Boolean -> PetConfig.setFpsSaver(this, v) })
        )
        for ((label, checked, setter) in toggles) {
            root.addView(CheckBox(this).apply {
                text = label; isChecked = checked; setTextColor(Color.parseColor("#1E293B"))
                setOnCheckedChangeListener { _, isChecked -> setter(isChecked); refreshOverlay() }
            })
        }

        // 18 Free Pets Grid
        root.addView(sectionHeader("Choose Your Live Pet (All 18 Free Forever):"))
        val grid = GridLayout(this).apply { columnCount = 3; useDefaultMargins = true }
        for (pet in PetConfig.PETS) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(6), dp(10), dp(6), dp(10))
                setOnClickListener {
                    PetConfig.setSelectedPet(this@MainActivity, pet.id)
                    highlightPetCards(); refreshOverlay()
                    Toast.makeText(this@MainActivity, "Active pet: ${pet.name}", Toast.LENGTH_SHORT).show()
                }
            }
            card.addView(PetPreviewView(this, pet), LinearLayout.LayoutParams(dp(74), dp(74)))
            card.addView(TextView(this).apply {
                text = pet.name; textSize = 11f; gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD); setTextColor(Color.parseColor("#1E293B"))
            })
            petCards[pet.id] = card
            grid.addView(card, GridLayout.LayoutParams().apply {
                width = 0; height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        root.addView(grid, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(16) })
        highlightPetCards()

        root.addView(Button(this).apply {
            text = "Share PetBar Studio With Friends (100% Free)"
            isAllCaps = false; setTextColor(Color.WHITE); background = cardBg("#FF4D88", "#FF4D88", 12, 0)
            setOnClickListener {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Get 18 free animated screen pets, floating pinch-to-resize emoji battery & companion assistant with ZERO forced ads! ${PetConfig.WEB_URL}")
                }, "Share PetBar Studio"))
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        root.addView(Button(this).apply {
            text = "Fix Background Freeze (Set Battery → No Restrictions)"
            isAllCaps = false; setTextColor(Color.parseColor("#92400E")); background = cardBg("#FEF3C7", "#F59E0B", 12, 1)
            setOnClickListener {
                Toast.makeText(this@MainActivity, "Tap Battery → No restrictions so HyperOS/Android never freezes your pet!", Toast.LENGTH_LONG).show()
                runCatching {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                }
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })

        root.addView(Button(this).apply {
            text = "How Screen Overlay Works (100% Offline & Private)"
            isAllCaps = false; setTextColor(Color.parseColor("#0F766E")); background = cardBg("#CCFBF1", "#5EEAD4", 12, 1)
            setOnClickListener { showTrustPermissionGuide(infoOnly = true) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun sectionHeader(text: String): TextView = TextView(this).apply {
        this.text = text; textSize = 13.5f; setTypeface(null, Typeface.BOLD)
        setTextColor(Color.parseColor("#1E293B")); setPadding(0, dp(8), 0, dp(6))
    }

    private fun addSlider(parent: LinearLayout, label: String, minVal: Int, maxVal: Int, currentVal: Int, unit: String, onChange: (Int) -> Unit) {
        val tv = TextView(this).apply { text = "$label: $currentVal$unit"; textSize = 12.5f; setTextColor(Color.parseColor("#334155")) }
        val sb = SeekBar(this).apply {
            max = maxVal - minVal; progress = (currentVal - minVal).coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val v = minVal + progress; tv.text = "$label: $v$unit"; if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        parent.addView(tv); parent.addView(sb)
    }

    private fun showTrustPermissionGuide(infoOnly: Boolean = false) {
        val lines = listOf(
            "PetBar Studio needs Android's 'Display over other apps' switch so your live battery pill and screen pet stay visible.",
            "",
            "Quick 5-Second Setup:",
            "1. Tap 'Open Settings' below",
            "2. Scroll to PetBar Studio (our smiling blue cat icon)",
            "3. Turn ON 'Allow display over other apps' & tap Back",
            "",
            "Privacy Promise:",
            "• 100% offline — ZERO internet permission",
            "• Does NOT ask for invasive Accessibility permission",
            "• Zero forced ads — free forever"
        )
        val builder = AlertDialog.Builder(this).setTitle("Safe 5-Second Setup").setMessage(lines.joinToString(System.lineSeparator()))
        if (infoOnly) builder.setPositiveButton("Got It", null)
        else {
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
        val status = if (plugged != 0) "⚡ Charging" else "🔋 Battery"
        batteryHealthTv.text = "Live: $pct% ($status • ${tempC}°C)  |  Pet Lv.${PetConfig.getLevel(this)} (${PetConfig.getXp(this)} XP)"
    }

    private fun refreshButtonState() {
        if (PetOverlayService.isRunning) {
            toggleBtn.text = "STOP ALL PETBAR OVERLAYS"
            toggleBtn.background = cardBg("#FF4D88", "#FF4D88", 14, 0)
        } else {
            toggleBtn.text = "START LIVE PETBAR COMPANION ✨"
            toggleBtn.background = cardBg("#00C885", "#00C885", 14, 0)
        }
    }

    private fun highlightPetCards() {
        val sel = PetConfig.getSelectedPet(this)
        for ((id, card) in petCards) card.background = if (id == sel) cardBg("#FFEBF4", "#FF4D88", 16, 2) else cardBg("#FFFFFF", "#E2E8F0", 16, 1)
    }
    private fun highlightMoodButtons() {
        val cur = PetConfig.getMoodOverride(this)
        for ((code, btn) in moodBtns) {
            val a = code == cur
            btn.background = if (a) cardBg("#181C2E", "#00FFA3", 10, 2) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightThemeButtons() {
        val cur = PetConfig.getPillTheme(this)
        for ((id, btn) in themeBtns) {
            val a = id == cur
            btn.background = if (a) cardBg("#0F172A", "#00FFA3", 10, 2) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightHatButtons() {
        val cur = PetConfig.getHat(this)
        for ((id, btn) in hatBtns) {
            val a = id == cur
            btn.background = if (a) cardBg("#7C3AED", "#7C3AED", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightAgeButtons() {
        val cur = PetConfig.getAgeMode(this)
        for ((id, btn) in ageBtns) {
            val a = id == cur
            btn.background = if (a) cardBg("#0F766E", "#0F766E", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightInterestButtons() {
        val sel = PetConfig.getInterests(this)
        for ((item, btn) in interestBtns) {
            val a = sel.contains(item)
            btn.background = if (a) cardBg("#FF4D88", "#FF4D88", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightFreqButtons() {
        val cur = PetConfig.getCompanionFreq(this)
        for ((id, btn) in freqBtns) {
            val a = id == cur
            btn.background = if (a) cardBg("#181C2E", "#38BDF8", 10, 2) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightPartyButtons() {
        val cur = PetConfig.getPetCount(this)
        for ((cnt, btn) in partyBtns) {
            val a = cnt == cur
            btn.background = if (a) cardBg("#FF4D88", "#FF4D88", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightAlarmButtons() {
        val cur = PetConfig.getChargeAlarmTarget(this)
        for ((t, btn) in alarmBtns) {
            val a = t == cur
            btn.background = if (a) cardBg("#0D9488", "#0D9488", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }
    private fun highlightTrollButtons() {
        val cur = PetConfig.getTrollMode(this)
        for ((t, btn) in trollBtns) {
            val a = t == cur
            btn.background = if (a) cardBg("#D97706", "#D97706", 10, 0) else cardBg("#F1F5F9", "#CBD5E1", 10, 1)
            btn.setTextColor(if (a) Color.WHITE else Color.parseColor("#334155"))
        }
    }

    private fun refreshOverlay() {
        if (PetOverlayService.isRunning) {
            startService(Intent(this, PetOverlayService::class.java).apply { action = PetOverlayService.ACTION_REFRESH })
        }
    }

    inner class PetPreviewView(ctx: Context, private val pet: PetStyle) : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            PetCanvasRenderer.drawMascot(canvas, width / 2f, height * 0.56f, width * 0.84f, pet, "HAPPY", 0f, showFx = false)
        }
    }
}
