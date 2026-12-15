package com.bharatapplabs.petbar

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import java.util.Locale

class VoiceAgentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        speechIntent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
        speechIntent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to your PetBar companion...")
        runCatching {
            @Suppress("DEPRECATION")
            startActivityForResult(speechIntent, 707)
        }.onFailure {
            Toast.makeText(this, "Voice input unavailable on this device", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 707 && resultCode == RESULT_OK) {
            val spoken = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
            if (spoken.isNotEmpty()) {
                val reply = SmartAgentEngine.execute(this, spoken)
                Toast.makeText(this, reply.message, Toast.LENGTH_LONG).show()
                if (PetOverlayService.isRunning) {
                    val svc = Intent(this, PetOverlayService::class.java)
                    svc.action = PetOverlayService.ACTION_VOICE_REPLY
                    svc.putExtra("bubble", reply.petBubble)
                    svc.putExtra("refresh", reply.refreshOverlay)
                    startService(svc)
                }
            }
        }
        finish()
    }
}
