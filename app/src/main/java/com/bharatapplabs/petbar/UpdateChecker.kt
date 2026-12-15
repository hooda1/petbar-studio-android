package com.bharatapplabs.petbar

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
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
                            .setPositiveButton("Update Now") { _, _ -> downloadAndInstall(activity, apkUrl) }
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

    private fun downloadAndInstall(activity: Activity, apkUrl: String) {
        Toast.makeText(activity, "Downloading update...", Toast.LENGTH_SHORT).show()
        thread {
            try {
                val outFile = File(activity.cacheDir, "petbar-update.apk")
                val conn = URL(apkUrl).openConnection() as HttpURLConnection
                conn.instanceFollowRedirects = true
                conn.inputStream.use { input ->
                    outFile.outputStream().use { output -> input.copyTo(output) }
                }
                val uri: Uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", outFile)
                @Suppress("DEPRECATION")
                val intent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                    data = uri
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
                }
                activity.runOnUiThread { activity.startActivity(intent) }
            } catch (_: Exception) {
                activity.runOnUiThread {
                    Toast.makeText(activity, "Download failed — opening link in browser", Toast.LENGTH_SHORT).show()
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
                }
            }
        }
    }
}
