package com.bharatapplabs.petbar

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object UpdateChecker {
    fun check(activity: Activity, silentIfCurrent: Boolean = true) {
        thread {
            try {
                val conn = URL(PetConfig.VERSION_URL).openConnection() as HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                val body = conn.inputStream.bufferedReader().readText()
                val json = JSONObject(body)
                val remoteCode = json.optInt("versionCode", 0)
                val remoteName = json.optString("versionName", "")
                val apkUrl = json.optString("apkUrl", "")
                val notes = json.optString("notes", "New pets & improvements available!")

                activity.runOnUiThread {
                    if (remoteCode > BuildConfig.VERSION_CODE && apkUrl.startsWith("http")) {
                        AlertDialog.Builder(activity)
                            .setTitle("PetBar Studio v$remoteName Ready")
                            .setMessage(notes)
                            .setPositiveButton("Download Update") { _, _ ->
                                activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
                            }
                            .setNegativeButton("Later", null)
                            .show()
                    } else if (!silentIfCurrent) {
                        Toast.makeText(activity, "You're on the latest version (v${BuildConfig.VERSION_NAME})", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                if (!silentIfCurrent) {
                    activity.runOnUiThread {
                        Toast.makeText(activity, "Could not reach update server right now", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
}
