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

        /** تغییر آیکون لانچر پیش از ری‌استارت: نام کامل alias مقصد + فهرست همهٔ aliasها. */
        const val EXTRA_ICON_TARGET = "lang_restart_icon_target"
        const val EXTRA_ICON_ALL = "lang_restart_icon_all"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // اگر برای تغییر آیکون آمده‌ایم، alias را همین‌جا (فرایند جدا) عوض می‌کنیم تا بسته‌شدن برنامهٔ اصلی جلوی بازشدن دوباره را نگیرد
        intent.getStringExtra(EXTRA_ICON_TARGET)?.let { target ->
            try {
                AppIcons.applyComponents(applicationContext, target, intent.getStringArrayListExtra(EXTRA_ICON_ALL).orEmpty())
            } catch (_: Throwable) {
            }
        }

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
