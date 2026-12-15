package com.romeo.hayat

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.io.File

/** Saves the error of a crash and shows it (and copies it) the next time the app starts. */
class HayatApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val file = File(filesDir, "crash.txt")
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val lines = e.stackTraceToString().lines()
                val mine = lines.filter { it.contains("com.romeo.hayat") }.take(5)
                val cause = generateSequence(e) { it.cause }.last()
                file.writeText(
                    (listOf("HAYAT crash:", e.toString(), "Wajah: $cause") + mine).joinToString("\n").take(1500)
                )
            } catch (x: Exception) {
                // Nothing more we can do.
            }
            old?.uncaughtException(thread, e)
        }
        try {
            if (file.exists()) {
                val text = file.readText()
                file.delete()
                val clip = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("HAYAT crash", text))
                Handler(Looper.getMainLooper()).post {
                    Toast.makeText(this, "Pichli bar crash hui. Error copy ho gaya, Claude ko paste karein.\n" + text.take(250), Toast.LENGTH_LONG).show()
                }
            }
        } catch (x: Exception) {
            // Ignore.
        }
    }
}
