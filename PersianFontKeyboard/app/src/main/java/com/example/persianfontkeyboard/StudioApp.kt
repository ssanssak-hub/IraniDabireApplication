package com.example.persianfontkeyboard

import android.app.Application

/**
 * نقطهٔ ورود برنامه. قبل از هر Activity اجرا می‌شود و موتور پخش را نصب می‌کند.
 *
 * (جایگزین StudioLifecycleInit که ContentProvider بود — الگوی استاندارد
 * استفاده از Application به‌جای ContentProvider برای init زودهنگام است.)
 */
class StudioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StudioPlayback.install(this)
    }
}
