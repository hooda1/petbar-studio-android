package com.bharatapplabs.petbar

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val dp = resources.displayMetrics.density
        val pad = (20 * dp).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (42 * dp).toInt(), pad, pad)
            setBackgroundColor(Color.parseColor("#FFF9FB"))
        }

        val title = TextView(this).apply {
            text = "PetBar Studio v${BuildConfig.VERSION_NAME}"
            textSize = 24f
            setTextColor(Color.parseColor("#1E1B2E"))
            paint.isFakeBoldText = true
        }
        val subtitle = TextView(this).apply {
            text = "Zero forced ads • Live emoji battery & Shimeji pets"
            textSize = 13f
            setTextColor(Color.parseColor("#64748B"))
            setPadding(0, (4 * dp).toInt(), 0, (18 * dp).toInt())
        }
        root.addView(title)
        root.addView(subtitle)

        val btnToggle = Button(this).apply {
            text = if (PetOverlayService.isRunning) "Stop Live PetBar Overlay" else "Start Live PetBar Overlay"
            setBackgroundColor(Color.parseColor("#FF5F9E"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    Toast.makeText(this@MainActivity, "Enable 'Display over other apps' for PetBar Studio", Toast.LENGTH_LONG).show()
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    return@setOnClickListener
                }
                if (PetOverlayService.isRunning) {
                    stopService(Intent(this@MainActivity, PetOverlayService::class.java))
                    text = "Start Live PetBar Overlay"
                } else {
                    ContextCompat.startForegroundService(this@MainActivity, Intent(this@MainActivity, PetOverlayService::class.java))
                    text = "Stop Live PetBar Overlay"
                }
            }
        }
        root.addView(btnToggle)

        val cbSignal = CheckBox(this).apply {
            text = "Signal Pet Companion (Cheeky Mouse)"
            isChecked = PetConfig.isShowSignalPet(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                PetConfig.setShowSignalPet(this@MainActivity, checked)
                refreshOverlay()
            }
        }
        val cbFloat = CheckBox(this).apply {
            text = "Floating Draggable Shimeji Pet"
            isChecked = PetConfig.isShowFloatingPet(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                PetConfig.setShowFloatingPet(this@MainActivity, checked)
                refreshOverlay()
            }
        }
        val cbFps = CheckBox(this).apply {
            text = "24 FPS Battery Saver Mode"
            isChecked = PetConfig.isFpsSaver(this@MainActivity)
            setOnCheckedChangeListener { _, checked ->
                PetConfig.setFpsSaver(this@MainActivity, checked)
            }
        }
        root.addView(cbSignal)
        root.addView(cbFloat)
        root.addView(cbFps)

        val petHeader = TextView(this).apply {
            text = "Choose Your Live Battery Pet (All 9 Free):"
            textSize = 15f
            paint.isFakeBoldText = true
            setTextColor(Color.parseColor("#1E1B2E"))
            setPadding(0, (16 * dp).toInt(), 0, (8 * dp).toInt())
        }
        root.addView(petHeader)

        for (pet in PetConfig.PETS) {
            val b = Button(this).apply {
                text = pet.name
                setOnClickListener {
                    PetConfig.setSelectedPet(this@MainActivity, pet.id)
                    Toast.makeText(this@MainActivity, "Active pet: ${pet.name}", Toast.LENGTH_SHORT).show()
                    refreshOverlay()
                }
            }
            root.addView(b)
        }

        val btnUpdate = Button(this).apply {
            text = "Check for App Updates (Auto-Sync)"
            setBackgroundColor(Color.parseColor("#1E293B"))
            setTextColor(Color.WHITE)
            setOnClickListener { UpdateChecker.check(this@MainActivity, silentIfCurrent = false) }
        }
        root.addView(btnUpdate)

        val scroll = ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        UpdateChecker.check(this, silentIfCurrent = true)
    }

    private fun refreshOverlay() {
        if (PetOverlayService.isRunning) {
            val i = Intent(this, PetOverlayService::class.java).apply { action = PetOverlayService.ACTION_REFRESH }
            ContextCompat.startForegroundService(this, i)
        }
    }
}
