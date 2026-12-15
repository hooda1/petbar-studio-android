package com.bharatapplabs.petbar

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    private val cardViews = mutableMapOf<String, LinearLayout>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        val pad = (18 * dp).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (42 * dp).toInt(), pad, pad)
            setBackgroundColor(Color.parseColor("#FFF5F8"))
        }

        val title = TextView(this).apply {
            text = "PetBar & Shimeji v${BuildConfig.VERSION_NAME}"
            textSize = 24f
            setTextColor(Color.parseColor("#1E1B2E"))
            paint.isFakeBoldText = true
        }
        val subtitle = TextView(this).apply {
            text = "Zero forced ads • Live status-bar battery & walking screen pets"
            textSize = 13f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, (4 * dp).toInt(), 0, (16 * dp).toInt())
        }
        root.addView(title)
        root.addView(subtitle)

        val btnToggle = Button(this).apply {
            text = if (PetOverlayService.isRunning) "STOP LIVE PETBAR OVERLAY" else "START LIVE PETBAR OVERLAY"
            setTextColor(Color.WHITE)
            background = pillBg("#FF5F9E", 16 * dp)
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Enable 'Display over other apps' for PetBar Studio", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    return@setOnClickListener
                }
                if (PetOverlayService.isRunning) {
                    stopService(Intent(this@MainActivity, PetOverlayService::class.java))
                    text = "START LIVE PETBAR OVERLAY"
                } else {
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, PetOverlayService::class.java))
                    text = "STOP LIVE PETBAR OVERLAY"
                }
            }
        }
        root.addView(btnToggle)

        // Position Sliders Card
        val posCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg(false, dp)
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (14 * dp).toInt()
            }
        }
        val lblX = TextView(this).apply {
            text = "Status Bar Left/Right Position: ${PetConfig.getBarOffsetX(this@MainActivity)}dp"
            textSize = 12.5f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#334155"))
        }
        val seekX = SeekBar(this).apply {
            max = 320
            progress = PetConfig.getBarOffsetX(this@MainActivity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    lblX.text = "Status Bar Left/Right Position: ${p}dp"
                    PetConfig.setBarOffsetX(this@MainActivity, p)
                    refreshOverlay()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val lblY = TextView(this).apply {
            text = "Status Bar Up/Down Position: ${PetConfig.getBarOffsetY(this@MainActivity)}dp"
            textSize = 12.5f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#334155"))
            setPadding(0, (8 * dp).toInt(), 0, 0)
        }
        val seekY = SeekBar(this).apply {
            max = 60
            progress = PetConfig.getBarOffsetY(this@MainActivity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    lblY.text = "Status Bar Up/Down Position: ${p}dp"
                    PetConfig.setBarOffsetY(this@MainActivity, p)
                    refreshOverlay()
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        posCard.addView(lblX); posCard.addView(seekX); posCard.addView(lblY); posCard.addView(seekY)
        root.addView(posCard)

        // Toggles
        val toggles = listOf(
            Triple("Signal Pet Companion (Cheeky Mouse)", PetConfig.isShowSignalPet(this)) { v: Boolean -> PetConfig.setShowSignalPet(this, v); refreshOverlay() },
            Triple("Floating Walking Shimeji Pet", PetConfig.isShowFloatingPet(this)) { v: Boolean -> PetConfig.setShowFloatingPet(this, v); refreshOverlay() },
            Triple("Autonomous Walking & Hopping", PetConfig.isAutoWalk(this)) { v: Boolean -> PetConfig.setAutoWalk(this, v) },
            Triple("24 FPS Battery Saver Mode", PetConfig.isFpsSaver(this)) { v: Boolean -> PetConfig.setFpsSaver(this, v) }
        )
        for ((txt, init, cb) in toggles) {
            root.addView(CheckBox(this).apply {
                text = txt
                isChecked = init
                setTextColor(Color.parseColor("#1E1B2E"))
                setOnCheckedChangeListener { _, checked -> cb(checked) }
            })
        }

        // Kawaii 3-Column Pet Cards Grid
        val petHeader = TextView(this).apply {
            text = "Choose Your Live Pet (All 9 Free)"
            textSize = 15f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#1E1B2E"))
            setPadding(0, (14 * dp).toInt(), 0, (10 * dp).toInt())
        }
        root.addView(petHeader)

        val selected = PetConfig.getSelectedPet(this)
        for (rowPets in PetConfig.PETS.chunked(3)) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = (10 * dp).toInt()
                }
            }
            for (pet in rowPets) {
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    setPadding((8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt())
                    background = cardBg(pet.id == selected, dp)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = (4 * dp).toInt()
                        marginEnd = (4 * dp).toInt()
                    }
                    setOnClickListener {
                        PetConfig.setSelectedPet(this@MainActivity, pet.id)
                        cardViews.forEach { (id, v) -> v.background = cardBg(id == pet.id, dp) }
                        Toast.makeText(this@MainActivity, "Active pet: ${pet.name}", Toast.LENGTH_SHORT).show()
                        refreshOverlay()
                    }
                }
                card.addView(PetIconView(this, pet).apply {
                    layoutParams = LinearLayout.LayoutParams((52 * dp).toInt(), (52 * dp).toInt())
                })
                card.addView(TextView(this).apply {
                    text = pet.name
                    textSize = 11.5f
                    paint.isFakeBoldText = true
                    gravity = Gravity.CENTER
                    setTextColor(Color.parseColor("#1E1B2E"))
                })
                cardViews[pet.id] = card
                row.addView(card)
            }
            root.addView(row)
        }

        val btnUpdate = Button(this).apply {
            text = "CHECK FOR APP UPDATES (AUTO-SYNC)"
            setTextColor(Color.WHITE)
            background = pillBg("#1E293B", 16 * dp)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (8 * dp).toInt()
            }
            setOnClickListener { UpdateChecker.check(this@MainActivity, silentIfCurrent = false) }
        }
        root.addView(btnUpdate)

        setContentView(ScrollView(this).apply { addView(root) })

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        UpdateChecker.check(this, silentIfCurrent = true)
    }

    private fun pillBg(hex: String, radiusPx: Float) = GradientDrawable().apply {
        setColor(Color.parseColor(hex))
        cornerRadius = radiusPx
    }

    private fun cardBg(active: Boolean, dp: Float) = GradientDrawable().apply {
        setColor(if (active) Color.parseColor("#FFF0F6") else Color.WHITE)
        cornerRadius = 16 * dp
        setStroke((if (active) 2.5f else 1f * dp).toInt().coerceAtLeast(2), Color.parseColor(if (active) "#FF5F9E" else "#FBCFE8"))
    }

    private fun refreshOverlay() {
        if (PetOverlayService.isRunning) {
            val i = Intent(this, PetOverlayService::class.java).apply { action = PetOverlayService.ACTION_REFRESH }
            ContextCompat.startForegroundService(this, i)
        }
    }

    inner class PetIconView(ctx: Context, private val pet: PetStyle) : View(ctx) {
        override fun onDraw(canvas: Canvas) {
            PetCanvasRenderer.drawMascot(canvas, width / 2f, height / 2f, width * 0.9f, pet, "FULL", 0.5f)
        }
    }
}
