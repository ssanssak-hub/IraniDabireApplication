package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process

/**
 * فعالیت کمکیِ «ری‌استارت پس از تغییر زبان».
 *
 * در یک فرایند جدا (`:lang_restart`) اجرا می‌شود؛ فرایند اصلی برنامه را می‌بندد،
 * سپس برنامه را دوباره باز می‌کند تا همهٔ متن‌ها و جهت صفحه با زبان تازه ساخته شوند.
 * (همان الگوی شناخته‌شدهٔ ProcessPhoenix)
 *
 * Helper trampoline that runs in a separate process: it kills the main process and relaunches the app
 * so every string/direction is rebuilt with the new language.
 */
class LanguageRestartActivity : Activity() {

    companion object {
        const val EXTRA_NEXT = "lang_restart_next_intent"
        const val EXTRA_PID = "lang_restart_main_pid"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pid = intent.getIntExtra(EXTRA_PID, -1)
        if (pid > 0 && pid != Process.myPid()) {
            Process.killProcess(pid)
        }

        val next: Intent? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(EXTRA_NEXT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_NEXT)
        }
        if (next != null) {
            try {
                startActivity(next)
            } catch (_: Exception) {
            }
        }

        finish()
        overridePendingTransition(0, 0)
        Runtime.getRuntime().exit(0)
    }
}
