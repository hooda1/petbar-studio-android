package com.bharatapplabs.petbar

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private var activeTab = 0
    private lateinit var contentHolder: FrameLayout
    private lateinit var navRow: LinearLayout
    private var previewView: StudioPreviewView? = null

    private val pickPhotoLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val ok = PetSpriteBank.saveCustomPhotoFromUri(this, uri)
            if (ok) {
                PetConfig.setSelectedPet(this, PetConfig.CUSTOM_PET_ID)
                refreshOverlayIfRunning()
                renderAll()
                Toast.makeText(this, "📸 Custom Photo Pet is LIVE!", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Could not load that image — try a PNG or JPG", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val colBg = Color.parseColor("#0B101B")
    private val colCard = Color.parseColor("#141B2D")
    private val colCardStroke = Color.parseColor("#243047")
    private val colMint = Color.parseColor("#00FFA3")
    private val colViolet = Color.parseColor("#8B5CF6")
    private val colSky = Color.parseColor("#38BDF8")
    private val colRose = Color.parseColor("#F43F5E")
    private val colText = Color.parseColor("#F8FAFC")
    private val colSub = Color.parseColor("#94A3B8")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = colBg
        window.navigationBarColor = colBg
        supportActionBar?.hide()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(colBg)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        contentHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(contentHolder)

        navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0F1626"))
            setPadding(dp(8), dp(8), dp(8), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(navRow)

        setContentView(root)
        renderAll()
    }

    override fun onResume() {
        super.onResume()
        renderAll()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun cardBg(fill: Int = colCard, stroke: Int = colCardStroke, radiusDp: Int = 18): GradientDrawable {
        return GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            setStroke(dp(1), stroke)
        }
    }

    private fun makeCard(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg()
            setPadding(dp(14), dp(14), dp(14), dp(14))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
    }

    private fun sectionTitle(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 14.5f
            setTextColor(colText)
            paint.isFakeBoldText = true
            setPadding(0, 0, 0, dp(8))
        }
    }

    private fun subLabel(text: String): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 12f
            setTextColor(colSub)
            setPadding(0, 0, 0, dp(8))
        }
    }

    private fun pillButton(label: String, selected: Boolean, accent: Int = colMint, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            paint.isFakeBoldText = true
            setTextColor(if (selected && accent == colMint) Color.parseColor("#06131F") else colText)
            background = GradientDrawable().apply {
                setColor(if (selected) accent else Color.parseColor("#1B253B"))
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), if (selected) accent else Color.parseColor("#2B3852"))
            }
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { onClick() }
        }
    }

    private fun refreshOverlayIfRunning() {
        previewView?.invalidate()
        if (PetOverlayService.isRunning) {
            val i = Intent(this, PetOverlayService::class.java)
            i.action = PetOverlayService.ACTION_REFRESH
            startService(i)
        }
    }

    private fun startOrStopOverlays() {
        if (PetOverlayService.isRunning) {
            stopService(Intent(this, PetOverlayService::class.java))
            Toast.makeText(this, "PetBar Studio overlays stopped", Toast.LENGTH_SHORT).show()
            renderAll()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow 'Display over other apps' for PetBar Studio", Toast.LENGTH_LONG).show()
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
            return
        }
        val svc = Intent(this, PetOverlayService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svc)
        } else {
            startService(svc)
        }
        Toast.makeText(this, "PetBar Studio 2.0 Launched! ✨", Toast.LENGTH_SHORT).show()
        renderAll()
    }

    private fun renderAll() {
        renderBottomNav()
        contentHolder.removeAllViews()
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
        }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(22))
        }

        // Top studio header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(2), 0, dp(2), dp(12))
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleCol.addView(TextView(this).apply {
            text = "PetBar Studio 2.0"
            textSize = 21f
            setTextColor(colText)
            paint.isFakeBoldText = true
        })
        titleCol.addView(TextView(this).apply {
            text = "v4.1.0 • ${PetConfig.getEvolutionTitle(this@MainActivity)} • Lv.${PetConfig.getLevel(this@MainActivity)}"
            textSize = 11.5f
            setTextColor(colMint)
        })
        header.addView(titleCol)
        header.addView(pillButton("🎙️ Voice", true, colViolet) {
            startActivity(Intent(this, VoiceAgentActivity::class.java))
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(38))
        })
        body.addView(header)

        when (activeTab) {
            0 -> buildStudioTab(body)
            1 -> buildStatusBarTab(body)
            2 -> buildPetsTab(body)
            else -> buildAgentTab(body)
        }

        scroll.addView(body)
        contentHolder.addView(scroll)
    }

    private fun renderBottomNav() {
        navRow.removeAllViews()
        val tabs = listOf("🖌️\nStudio", "🎚️\nStatus Bar", "🐾\nPets", "🤖\nAgent")
        tabs.forEachIndexed { idx, label ->
            val selected = idx == activeTab
            val btn = TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 11.5f
                paint.isFakeBoldText = selected
                setTextColor(if (selected) colMint else colSub)
                background = if (selected) cardBg(Color.parseColor("#18253A"), colMint, 14) else null
                setPadding(dp(4), dp(8), dp(4), dp(8))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(4); marginEnd = dp(4)
                }
                setOnClickListener {
                    if (activeTab != idx) {
                        activeTab = idx
                        renderAll()
                    }
                }
            }
            navRow.addView(btn)
        }
    }

    private fun buildStudioTab(body: LinearLayout) {
        // Live Interactive Status Bar + Dynamic Island + Pet Preview
        val previewCard = makeCard()
        previewCard.addView(sectionTitle("Live Studio Preview"))
        val pv = StudioPreviewView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(128))
        }
        previewView = pv
        previewCard.addView(pv)
        body.addView(previewCard)

        // Master Launch / Stop Button
        val running = PetOverlayService.isRunning
        val masterBtn = Button(this).apply {
            text = if (running) "🛑  STOP PETBAR STUDIO OVERLAYS" else "🚀  LAUNCH PETBAR STUDIO 2.0"
            isAllCaps = false
            textSize = 14.5f
            paint.isFakeBoldText = true
            setTextColor(if (running) Color.WHITE else Color.parseColor("#04121C"))
            background = GradientDrawable().apply {
                setColor(if (running) colRose else colMint)
                cornerRadius = dp(16).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(52)).apply {
                bottomMargin = dp(12)
            }
            setOnClickListener { startOrStopOverlays() }
        }
        body.addView(masterBtn)

        val demoBtn = Button(this).apply {
            text = "🎬  1-TAP LIVE DEMO (1% PANIC → CHARGE → YARN)"
            isAllCaps = false
            textSize = 13f
            paint.isFakeBoldText = true
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#18253A"))
                setStroke(dp(1), colViolet)
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply {
                bottomMargin = dp(12)
            }
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Enable Overlay Permission first", Toast.LENGTH_SHORT).show()
                    startOrStopOverlays()
                    return@setOnClickListener
                }
                val svcIntent = Intent(this@MainActivity, PetOverlayService::class.java).apply {
                    action = PetOverlayService.ACTION_RUN_DEMO
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svcIntent)
                } else {
                    startService(svcIntent)
                }
                Toast.makeText(this@MainActivity, "🎬 10s Live Demo started! Go to Home screen to watch/record", Toast.LENGTH_LONG).show()
            }
        }
        body.addView(demoBtn)

        // 1-Tap Theme Presets
        val presetCard = makeCard()
        presetCard.addView(sectionTitle("1-Tap Aesthetic Presets"))
        presetCard.addView(subLabel("Instantly coordinates your Status Bar, Dynamic Island, Pet & Hat"))
        val presets = listOf(
            Triple("PASTEL_KAWAII", "🌸 Pastel Kawaii", Color.parseColor("#EC4899")),
            Triple("CYBER_AMOLED", "⚡ Cyber AMOLED", colViolet),
            Triple("GLASS_FROST", "🧊 Glass Frost", colSky),
            Triple("COZY_STUDY", "📚 Cozy Study", Color.parseColor("#10B981"))
        )
        for (rowIdx in 0..1) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }
            for (c in 0..1) {
                val (id, label, accent) = presets[rowIdx * 2 + c]
                row.addView(pillButton(label, true, accent) {
                    PetConfig.applyThemePreset(this, id)
                    refreshOverlayIfRunning()
                    Toast.makeText(this, "Applied $label!", Toast.LENGTH_SHORT).show()
                    renderAll()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        if (c == 0) marginEnd = dp(6) else marginStart = dp(6)
                    }
                })
            }
            presetCard.addView(row)
        }
        body.addView(presetCard)

        // Quick Actions + Mood Tester
        val actionCard = makeCard()
        actionCard.addView(sectionTitle("Live Playground & Mood Tester"))
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }
        quickRow.addView(pillButton("🧶 Toss Yarn Ball (+15 XP)", true, colMint) {
            if (PetOverlayService.isRunning) {
                val i = Intent(this, PetOverlayService::class.java)
                i.action = PetOverlayService.ACTION_TOSS_YARN
                startService(i)
            } else {
                Toast.makeText(this, "Launch overlays first to play Yarn Ball!", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) }
        })
        quickRow.addView(pillButton("🔋 No-Freeze Setup", false, colSky) {
            runCatching {
                val i = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
                startActivity(i)
                Toast.makeText(this, "Tap Battery -> No restrictions for 24/7 smooth pets", Toast.LENGTH_LONG).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginStart = dp(6) }
        })
        actionCard.addView(quickRow)

        val curMood = PetConfig.getActiveMoodOverride(this)
        val moods = listOf("" to "Auto", "CHARGING" to "⚡ Charge", "HAPPY" to "😊 Happy", "TIRED" to "😴 Tired", "PANIC" to "🪫 1%")
        val moodRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        moods.forEach { (mId, mLabel) ->
            moodRow.addView(pillButton(mLabel, curMood == mId, colViolet) {
                PetConfig.setMoodOverrideTimed(this, mId, 10_000L)
                refreshOverlayIfRunning()
                renderAll()
            }.apply {
                textSize = 10.5f
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(3) }
            })
        }
        actionCard.addView(moodRow)
        body.addView(actionCard)

        // Gestures Cheat Sheet
        val tipCard = makeCard()
        tipCard.addView(sectionTitle("Zero-Conflict Gestures"))
        tipCard.addView(subLabel(
            "• Pull down top bar normally — Status Bar Skin never blocks Android/HyperOS shade!\n" +
            "• Single-tap Dynamic Pet Island → Expand Mini Control Center\n" +
            "• Long-press Floating Pet → Glowing 5-Icon Radial Wheel\n" +
            "• Double-tap Floating Pet → Toss Glowing Yarn Ball (+15 XP)\n" +
            "• Pinch 2 fingers on Pet → Resize live • Drag to ✕ → Hide"
        ))
        body.addView(tipCard)
    }

    private fun buildStatusBarTab(body: LinearLayout) {
        val toggleCard = makeCard()
        toggleCard.addView(sectionTitle("Dual Top Bar Architecture"))
        toggleCard.addView(makeSwitchRow("Full-Width Status Bar Skin (y=0, pass-through)", PetConfig.isFullStatusBar(this)) {
            PetConfig.setFullStatusBar(this, it); refreshOverlayIfRunning()
        })
        toggleCard.addView(makeSwitchRow("Interactive Dynamic Pet Island (below bar)", PetConfig.isDynamicIsland(this)) {
            PetConfig.setDynamicIsland(this, it); refreshOverlayIfRunning()
        })
        toggleCard.addView(makeSwitchRow("Rounded Pill Status Bar Corners", PetConfig.isStatusBarRounded(this)) {
            PetConfig.setStatusBarRounded(this, it); refreshOverlayIfRunning()
        })
        toggleCard.addView(makeSwitchRow("Lock Dynamic Island Position", PetConfig.isPillLocked(this)) {
            PetConfig.setPillLocked(this, it)
        })
        body.addView(toggleCard)

        // 6 Gradient Swatches
        val gradCard = makeCard()
        gradCard.addView(sectionTitle("Status Bar Gradient Skins"))
        val curGrad = PetConfig.getStatusBarGradient(this)
        for (r in 0 until 3) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }
            for (c in 0..1) {
                val (gId, gName, cols) = PetConfig.STATUS_GRADIENTS[r * 2 + c]
                val sel = gId == curGrad
                val btn = Button(this).apply {
                    text = if (sel) "✓ $gName" else gName
                    isAllCaps = false
                    textSize = 12f
                    paint.isFakeBoldText = true
                    setTextColor(if (PetConfig.isLightGradient(gId)) Color.parseColor("#0F172A") else Color.WHITE)
                    background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, cols).apply {
                        cornerRadius = dp(12).toFloat()
                        if (sel) setStroke(dp(2), colMint)
                    }
                    layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                        if (c == 0) marginEnd = dp(6) else marginStart = dp(6)
                    }
                    setOnClickListener {
                        PetConfig.setStatusBarGradient(this@MainActivity, gId)
                        refreshOverlayIfRunning()
                        renderAll()
                    }
                }
                row.addView(btn)
            }
            gradCard.addView(row)
        }
        body.addView(gradCard)

        // Geometry Sliders
        val dimCard = makeCard()
        dimCard.addView(sectionTitle("Status Bar Dimensions"))
        dimCard.addView(makeSliderRow("Status Bar Height", PetConfig.getStatusBarHeightDp(this), 24, 44, "dp") {
            PetConfig.setStatusBarHeightDp(this, it); refreshOverlayIfRunning()
        })
        dimCard.addView(makeSliderRow("Side Margins", PetConfig.getStatusBarMarginDp(this), 0, 24, "dp") {
            PetConfig.setStatusBarMarginDp(this, it); refreshOverlayIfRunning()
        })
        body.addView(dimCard)

        // Charge Alarm & Battery Prank
        val batCard = makeCard()
        batCard.addView(sectionTitle("Charge Alarm & Fun Prank"))
        val curAlarm = PetConfig.getChargeAlarmTarget(this)
        val alarmRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(10)
            }
        }
        listOf(0 to "Off", 80 to "80%", 90 to "90%", 100 to "100%").forEach { (v, lbl) ->
            alarmRow.addView(pillButton(lbl, curAlarm == v, colMint) {
                PetConfig.setChargeAlarmTarget(this, v); renderAll()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
            })
        }
        batCard.addView(alarmRow)

        val curTroll = PetConfig.getTrollMode(this)
        val trollRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(0 to "Real %", 1 to "1% Prank", 2 to "999% God").forEach { (v, lbl) ->
            trollRow.addView(pillButton(lbl, curTroll == v, colViolet) {
                PetConfig.setTrollMode(this, v); refreshOverlayIfRunning(); renderAll()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
            })
        }
        batCard.addView(trollRow)
        body.addView(batCard)
    }

    private fun buildPetsTab(body: LinearLayout) {
        // Evolution Progress Card
        val evoCard = makeCard()
        val xp = PetConfig.getXp(this)
        val lv = PetConfig.getLevel(this)
        val stage = PetConfig.getEvolutionStage(this)
        evoCard.addView(sectionTitle("Pet Evolution • ${PetConfig.getEvolutionTitle(this)}"))
        evoCard.addView(subLabel("Level $lv ($xp XP) • Stage 2 at Lv.5 • Stage 3 Mythic Aura + Crown at Lv.12"))
        val barWrap = FrameLayout(this).apply {
            background = cardBg(Color.parseColor("#0B101B"), colCardStroke, 8)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(12))
        }
        val fillFrac = ((xp % 50) / 50f).coerceIn(0.08f, 1f)
        barWrap.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(colMint, colViolet)).apply {
                cornerRadius = dp(8).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams((resources.displayMetrics.widthPixels * 0.78f * fillFrac).toInt(), ViewGroup.LayoutParams.MATCH_PARENT)
        })
        evoCard.addView(barWrap)
        if (stage == 3) {
            evoCard.addView(subLabel("✨ Mythic Legend unlocked! Golden aura active on your pet."))
        }
        body.addView(evoCard)

        val curPet = PetConfig.getSelectedPet(this)

        // Custom Photo / PNG Pet Upload Card
        val customCard = makeCard()
        customCard.addView(sectionTitle("📸 Custom Photo / PNG Pet"))
        customCard.addView(subLabel("Upload any real pet photo, selfie, or transparent PNG sticker — it floats & bounces live!"))
        val hasCustom = PetSpriteBank.hasCustomPetPhoto(this)
        val customRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val customBmp = if (hasCustom) PetSpriteBank.loadSprite(this, PetConfig.CUSTOM_PET_ID) else null
        if (customBmp != null) {
            customRow.addView(ImageView(this).apply {
                setImageBitmap(customBmp)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = LinearLayout.LayoutParams(dp(64), dp(64)).apply { marginEnd = dp(10) }
            })
        }
        val customBtns = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        customBtns.addView(pillButton(if (hasCustom) "📤 Change Photo / PNG" else "📤 Upload Photo / PNG", true, colSky) {
            runCatching { pickPhotoLauncher.launch(arrayOf("image/*")) }.onFailure {
                Toast.makeText(this, "No photo picker available on device", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)).apply {
                if (hasCustom) bottomMargin = dp(6)
            }
        })
        if (hasCustom) {
            val subRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val isCustomActive = curPet == PetConfig.CUSTOM_PET_ID
            subRow.addView(pillButton(if (isCustomActive) "✓ Active Pet" else "Use My Photo", isCustomActive, colMint) {
                PetConfig.setSelectedPet(this, PetConfig.CUSTOM_PET_ID)
                refreshOverlayIfRunning()
                renderAll()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(36), 1f).apply { marginEnd = dp(6) }
            })
            subRow.addView(pillButton("🗑️ Remove", false, colRose) {
                PetSpriteBank.deleteCustomPhoto(this)
                if (PetConfig.getSelectedPet(this) == PetConfig.CUSTOM_PET_ID) {
                    PetConfig.setSelectedPet(this, "blue_cat")
                }
                refreshOverlayIfRunning()
                renderAll()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(36))
            })
            customBtns.addView(subRow)
        }
        customRow.addView(customBtns)
        customCard.addView(customRow)
        body.addView(customCard)

        // 12 Featured Illustrated Hero Pets
        val heroCard = makeCard()
        heroCard.addView(sectionTitle("Featured Illustrated Hero Pets (12 Free)"))
        val heroList = PetConfig.PETS.filter { PetSpriteBank.hasIllustratedArt(it.id) }
        for (r in 0 until (heroList.size + 1) / 2) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(8)
                }
            }
            for (c in 0..1) {
                val idx = r * 2 + c
                if (idx >= heroList.size) continue
                val pet = heroList[idx]
                val sel = pet.id == curPet
                val tile = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = cardBg(Color.parseColor("#182236"), if (sel) colMint else colCardStroke, 14)
                    setPadding(dp(8), dp(10), dp(8), dp(10))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (c == 0) marginEnd = dp(6) else marginStart = dp(6)
                    }
                    setOnClickListener {
                        PetConfig.setSelectedPet(this@MainActivity, pet.id)
                        refreshOverlayIfRunning()
                        renderAll()
                    }
                }
                val bmp = PetSpriteBank.loadSprite(this, pet.id)
                if (bmp != null) {
                    tile.addView(ImageView(this).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
                    })
                }
                tile.addView(TextView(this).apply {
                    text = if (sel) "✓ ${pet.name}" else pet.name
                    textSize = 12f
                    paint.isFakeBoldText = true
                    setTextColor(if (sel) colMint else colText)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                })
                row.addView(tile)
            }
            heroCard.addView(row)
        }
        body.addView(heroCard)

        // 12 Classic Vector Pets
        val classicCard = makeCard()
        classicCard.addView(sectionTitle("6 Classic Chibi Pets (All Free)"))
        val classics = PetConfig.PETS.filterNot { PetSpriteBank.hasIllustratedArt(it.id) }
        for (r in 0 until (classics.size + 2) / 3) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            for (c in 0..2) {
                val idx = r * 3 + c
                if (idx >= classics.size) continue
                val pet = classics[idx]
                row.addView(pillButton(pet.name, pet.id == curPet, colMint) {
                    PetConfig.setSelectedPet(this, pet.id)
                    refreshOverlayIfRunning()
                    renderAll()
                }.apply {
                    textSize = 10.5f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
                })
            }
            classicCard.addView(row)
        }
        body.addView(classicCard)

        // Hats & Behavior
        val gearCard = makeCard()
        gearCard.addView(sectionTitle("Hats, Swarm & Physics"))
        val curHat = PetConfig.getHat(this)
        for (r in 0..1) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            for (c in 0..2) {
                val (hId, hLbl) = PetConfig.HATS[r * 3 + c]
                row.addView(pillButton(hLbl, curHat == hId, colViolet) {
                    PetConfig.setHat(this, hId); refreshOverlayIfRunning(); renderAll()
                }.apply {
                    textSize = 11f
                    layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
                })
            }
            gearCard.addView(row)
        }

        val swarmRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(6); bottomMargin = dp(8)
            }
        }
        val curCnt = PetConfig.getPetCount(this)
        for (n in 1..4) {
            swarmRow.addView(pillButton("$n Pet${if (n > 1) "s" else ""}", curCnt == n, colMint) {
                PetConfig.setPetCount(this, n); refreshOverlayIfRunning(); renderAll()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(4) }
            })
        }
        gearCard.addView(swarmRow)

        gearCard.addView(makeSliderRow("Floating Pet Size", PetConfig.getPetSizeDp(this), 48, 160, "dp") {
            PetConfig.setPetSizeDp(this, it); refreshOverlayIfRunning()
        })
        gearCard.addView(makeSliderRow("Overlay Opacity", PetConfig.getOverlayAlphaPct(this), 40, 100, "%") {
            PetConfig.setOverlayAlphaPct(this, it); refreshOverlayIfRunning()
        })
        gearCard.addView(makeSwitchRow("Show Floating Pets", PetConfig.isShowFloatingPet(this)) {
            PetConfig.setShowFloatingPet(this, it); refreshOverlayIfRunning()
        })
        gearCard.addView(makeSwitchRow("Living Physics (Auto-Walk & Edge Climb)", PetConfig.isAutoWalk(this)) {
            PetConfig.setAutoWalk(this, it)
        })
        gearCard.addView(makeSwitchRow("Ghost Mode (Touch Pass-Through for Games)", PetConfig.isGhostMode(this)) {
            PetConfig.setGhostMode(this, it); refreshOverlayIfRunning()
        })
        gearCard.addView(makeSwitchRow("Auto-Hide in Landscape Videos", PetConfig.isAutoHideLandscape(this)) {
            PetConfig.setAutoHideLandscape(this, it)
        })
        body.addView(gearCard)
    }

    private fun buildAgentTab(body: LinearLayout) {
        // Voice + Text Command Agent Card
        val agentCard = makeCard()
        agentCard.addView(sectionTitle("Offline Pocket Voice & Text Agent"))
        agentCard.addView(subLabel("100% private & offline — reminders, recurring habits, math, % & app launch"))

        agentCard.addView(Button(this).apply {
            text = "🎙️  SPEAK TO YOUR PET NOW"
            isAllCaps = false
            textSize = 14f
            paint.isFakeBoldText = true
            setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(colViolet, colSky)).apply {
                cornerRadius = dp(14).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)).apply {
                bottomMargin = dp(10)
            }
            setOnClickListener { startActivity(Intent(this@MainActivity, VoiceAgentActivity::class.java)) }
        })

        val cmdInput = EditText(this).apply {
            hint = "Try: remind me water at 5pm • 15% of 800 • open whatsapp"
            setHintTextColor(colSub)
            setTextColor(colText)
            textSize = 13f
            background = cardBg(Color.parseColor("#0B101B"), colCardStroke, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        agentCard.addView(cmdInput)

        agentCard.addView(pillButton("✨ Run Agent Command", true, colMint) {
            val q = cmdInput.text.toString().trim()
            if (q.isNotEmpty()) {
                val res = SmartAgentEngine.execute(this, q)
                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                cmdInput.setText("")
                if (PetOverlayService.isRunning) {
                    val i = Intent(this, PetOverlayService::class.java)
                    i.action = PetOverlayService.ACTION_VOICE_REPLY
                    i.putExtra("bubble", res.petBubble)
                    i.putExtra("refresh", res.refreshOverlay)
                    startService(i)
                }
                renderAll()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42))
        })
        body.addView(agentCard)

        // Active Reminders
        val remCard = makeCard()
        val rems = PetConfig.getReminders(this)
        remCard.addView(sectionTitle("Active Reminders (${rems.size})"))
        if (rems.isEmpty()) {
            remCard.addView(subLabel("No pending reminders. Say 'Remind me water at 4 PM' or 'water every 1h'."))
        } else {
            val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
            rems.forEach { r ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = cardBg(Color.parseColor("#0B101B"), colCardStroke, 10)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(6)
                    }
                }
                row.addView(TextView(this).apply {
                    val rep = if (r.repeatMs > 0) " 🔁" else ""
                    text = "⏰ ${r.title}$rep • ${fmt.format(Date(r.triggerAtMs))}"
                    textSize = 12.5f
                    setTextColor(colText)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                row.addView(pillButton("✕", false, colRose) {
                    PetConfig.removeReminder(this, r.id); renderAll()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(dp(40), dp(34))
                })
                remCard.addView(row)
            }
        }
        body.addView(remCard)

        // Daily Habits (+15 XP)
        val habCard = makeCard()
        habCard.addView(sectionTitle("Daily Habits (+15 XP Each)"))
        val habRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        PetConfig.DAILY_HABITS.forEach { (hId, hLbl) ->
            val done = PetConfig.isHabitDone(this, hId)
            habRow.addView(pillButton(if (done) "✓ $hLbl" else hLbl, done, colMint) {
                PetConfig.toggleHabit(this, hId); renderAll()
            }.apply {
                textSize = 11f
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(4) }
            })
        }
        habCard.addView(habRow)
        body.addView(habCard)

        // Quick Copy Vault
        val vaultCard = makeCard()
        vaultCard.addView(sectionTitle("1-Tap Quick Copy Vault"))
        val vaultEdit = EditText(this).apply {
            setText(PetConfig.getQuickSnippet(this@MainActivity))
            hint = "Save UPI ID, email, or address for 1-tap copy..."
            setHintTextColor(colSub)
            setTextColor(colText)
            textSize = 13f
            background = cardBg(Color.parseColor("#0B101B"), colCardStroke, 12)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(8)
            }
        }
        vaultCard.addView(vaultEdit)
        val vRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        vRow.addView(pillButton("💾 Save", true, colViolet) {
            PetConfig.setQuickSnippet(this, vaultEdit.text.toString().trim())
            Toast.makeText(this, "Saved to Vault!", Toast.LENGTH_SHORT).show()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) }
        })
        vRow.addView(pillButton("📋 Copy Now", true, colMint) {
            val txt = vaultEdit.text.toString().trim()
            if (txt.isNotEmpty()) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("PetBar Vault", txt))
                Toast.makeText(this, "Copied to clipboard!", Toast.LENGTH_SHORT).show()
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginStart = dp(6) }
        })
        vaultCard.addView(vRow)
        body.addView(vaultCard)
    }

    private fun makeSwitchRow(label: String, checked: Boolean, onToggle: (Boolean) -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(4))
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 12.5f
                setTextColor(colText)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Switch(this@MainActivity).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, isChecked -> onToggle(isChecked) }
            })
        }
    }

    private fun makeSliderRow(label: String, current: Int, min: Int, max: Int, suffix: String, onChange: (Int) -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(6))
        }
        val tv = TextView(this).apply {
            text = "$label: $current$suffix"
            textSize = 12.5f
            setTextColor(colSub)
        }
        wrap.addView(tv)
        wrap.addView(SeekBar(this).apply {
            this.max = (max - min).coerceAtLeast(1)
            progress = (current - min).coerceIn(0, this.max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = min + p
                    tv.text = "$label: $v$suffix"
                    if (fromUser) onChange(v)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        return wrap
    }

    inner class StudioPreviewView(ctx: Context) : View(ctx) {
        private val bgP = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val txtP = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFakeBoldText = true }
        private val bmpP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            // Mini phone bezel preview
            val frame = RectF(2f * d, 2f * d, width - 2f * d, height - 2f * d)
            bgP.color = Color.parseColor("#080C15")
            canvas.drawRoundRect(frame, 18f * d, 18f * d, bgP)
            strokeP.color = Color.parseColor("#243047")
            strokeP.strokeWidth = 1.5f * d
            canvas.drawRoundRect(frame, 18f * d, 18f * d, strokeP)

            // Status Bar Skin preview
            val gradId = PetConfig.getStatusBarGradient(context)
            val cols = PetConfig.gradientColors(gradId)
            val light = PetConfig.isLightGradient(gradId)
            val sbM = (PetConfig.getStatusBarMarginDp(context) * 0.6f + 8f) * d
            val sbH = (PetConfig.getStatusBarHeightDp(context) * 0.78f) * d
            val sbRect = RectF(sbM, 10f * d, width - sbM, 10f * d + sbH)
            bgP.shader = LinearGradient(sbRect.left, 0f, sbRect.right, 0f, cols[0], cols[1], Shader.TileMode.CLAMP)
            val sbR = if (PetConfig.isStatusBarRounded(context)) sbH / 2f else 4f * d
            canvas.drawRoundRect(sbRect, sbR, sbR, bgP)
            bgP.shader = null

            txtP.color = if (light) Color.parseColor("#0F172A") else Color.WHITE
            txtP.textSize = 10.5f * d
            txtP.textAlign = Paint.Align.LEFT
            canvas.drawText("12:45", sbRect.left + 10f * d, sbRect.centerY() + 4f * d, txtP)
            txtP.textAlign = Paint.Align.RIGHT
            canvas.drawText("${PetOverlayService.latestLevel}%⚡", sbRect.right - 10f * d, sbRect.centerY() + 4f * d, txtP)

            // Dynamic Pet Island preview below status bar
            val islW = 166f * d
            val islH = 34f * d
            val islL = (width - islW) / 2f
            val islT = sbRect.bottom + 14f * d
            val islR = RectF(islL, islT, islL + islW, islT + islH)
            bgP.color = Color.parseColor("#F00B101B")
            canvas.drawRoundRect(islR, islH / 2f, islH / 2f, bgP)
            strokeP.color = colMint
            strokeP.strokeWidth = 1.4f * d
            canvas.drawRoundRect(islR, islH / 2f, islH / 2f, strokeP)

            val petId = PetConfig.getSelectedPet(context)
            val bmp = PetSpriteBank.loadSprite(context, petId)
            if (bmp != null) {
                val sz = 36f * d
                val dst = RectF(islR.left + 6f * d, islR.top - 10f * d, islR.left + 6f * d + sz, islR.top - 10f * d + sz)
                canvas.drawBitmap(bmp, null, dst, bmpP)
            } else {
                PetCanvasRenderer.drawMascot(
                    canvas, islR.left + 22f * d, islR.centerY(), 26f * d,
                    PetConfig.byId(petId), "HAPPY", 0f, showFx = false
                )
            }

            txtP.color = Color.WHITE
            txtP.textSize = 11f * d
            txtP.textAlign = Paint.Align.LEFT
            canvas.drawText("${PetOverlayService.latestLevel}% • Dynamic Island", islR.left + 46f * d, islR.centerY() + 4f * d, txtP)

            // Bottom subtle caption
            txtP.color = colSub
            txtP.textSize = 10f * d
            txtP.textAlign = Paint.Align.CENTER
            canvas.drawText("Zero status-bar touch conflict • Pull-down always works", width / 2f, height - 10f * d, txtP)
        }
    }
}
