package com.example.persianfontkeyboard

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * نقطهٔ ورود برنامه. قبل از هر Activity اجرا می‌شود و موتور پخش را نصب می‌کند.
 *
 * (جایگزین StudioLifecycleInit که ContentProvider بود — الگوی استاندارد
 * استفاده از Application به‌جای ContentProvider برای init زودهنگام است.)
 */
/** @HiltAndroidApp: ریشهٔ تزریق وابستگی (Hilt) برای کتابخانهٔ PDF. */
@HiltAndroidApp
class StudioApp : Application() {
    override fun onCreate() {
        super.onCreate()
        StudioPlayback.install(this)
        // تور آموزشی اولیه (فایلش همراه برنامه است و بدون دانلود کار می‌کند)
        com.example.persianfontkeyboard.onboarding.OnboardingTour.install(this)
        // بروزرسانی خودکار فایل تور (فقط اگر کاربر «فقط اطلاع بده» یا «نصب خودکار» را روشن کرده باشد)
        com.example.persianfontkeyboard.onboarding.OnboardingUpdateScheduler.ensureScheduled(this)
        // بررسی دوره‌ایِ نسخهٔ جدید فونت‌ها (فقط اگر کاربر اعلان/دانلود خودکار را روشن کرده باشد)
        FontUpdateScheduler.ensureScheduled(this)
        // همگام‌سازی خودکار «پی‌دی‌اف‌های ذخیره‌شده» با «فایل‌های من» (فرهنگ واژگان)
        com.example.persianfontkeyboard.library.sync.PdfSync.start(this)
    }
}
