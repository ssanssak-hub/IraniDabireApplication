package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** متن آخرین کرش را روی خود گوشی نگه می‌دارد و دفعهٔ بعد برای کپی یا ارسال نشان می‌دهد. چیزی خودکار فرستاده نمی‌شود. */
object CrashReport {
    private const val LIMIT = 20_000

    private fun file(c: Context) = File(c.filesDir, "last_crash.txt")

    fun install(app: Application) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                file(app).writeText(("Android ${Build.VERSION.SDK_INT}, ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                    Log.getStackTraceString(error)).take(LIMIT))
            }
            previous?.uncaughtException(thread, error)
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var shown = false
            override fun onActivityResumed(activity: Activity) {
                if (shown || !file(app).exists()) return
                shown = true
                runCatching { show(activity) }
            }
            override fun onActivityCreated(a: Activity, state: Bundle?) {}
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, state: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private fun show(act: Activity) {
        val text = file(act).readText()
        val view = TextView(act).apply {
            this.text = text; textSize = 11f; setTextIsSelectable(true); setPadding(32, 16, 32, 16)
            textDirection = TextView.TEXT_DIRECTION_LTR
        }
        AlertDialog.Builder(act).setTitle("برنامه دفعهٔ پیش بسته شد")
            .setView(ScrollView(act).apply { addView(view) })
            .setPositiveButton("کپی") { _, _ ->
                (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .setPrimaryClip(ClipData.newPlainText("crash", text))
                Toast.makeText(act, "متن خطا کپی شد", Toast.LENGTH_SHORT).show()
                file(act).delete()
            }
            .setNeutralButton("ارسال") { _, _ ->
                // اول ایمیل پشتیبانی؛ اگر برنامهٔ ایمیل نبود، اشتراک‌گذاری عادی
                runCatching {
                    act.startActivity(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:"))
                        .putExtra(Intent.EXTRA_EMAIL, arrayOf("support@ssanssak.ir"))
                        .putExtra(Intent.EXTRA_SUBJECT, "Crash report")
                        .putExtra(Intent.EXTRA_TEXT, text))
                }.onFailure {
                    act.startActivity(Intent.createChooser(
                        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                }
                file(act).delete()
            }
            .setNegativeButton("پاک کن") { _, _ -> file(act).delete() }
            .show()
    }
}
