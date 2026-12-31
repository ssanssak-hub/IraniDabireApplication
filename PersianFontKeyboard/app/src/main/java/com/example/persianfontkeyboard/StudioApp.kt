package com.example.persianfontkeyboard

import android.app.Application
import android.content.Context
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

    override fun attachBaseContext(base: Context) {
        // زبان ذخیره‌شده را پیش از هر چیز می‌خوانیم تا همهٔ متن‌های ثابت با همان زبان ساخته شوند،
        // و Context برنامه هم (حتی در اندروید ۱۲ به پایین) منابع را به زبان انتخابی بدهد.
        AppLang.preload(base)
        super.attachBaseContext(AppLang.wrap(base))
        // ماژول دانلودی تلویزیون و رادیو (اگر نصب است) پیش از هر Activity/Receiver بارگذاری می‌شود
        com.example.persianfontkeyboard.tvradio.TvRadioModule.init(this)
    }

    override fun onCreate() {
        super.onCreate()
        // پیش از همه، تا کرشِ هنگام شروع هم ثبت شود
        CrashReport.install(this)
        registerActivityLifecycleCallbacks(com.example.persianfontkeyboard.assistant.AssistantHost)
        // موتور بومی Vosk جداشدنی است (اگر دانلود شده باشد پیدایش می‌کند)؛ فقط Context را نگه می‌دارد
        VoskRuntime.attach(this)
        // امضای خروجی‌ها (برند) برای رسم در همهٔ خروجی‌ها
        ExportSignature.attach(this)
        // فرایند کمکیِ ری‌استارت زبان (:lang_restart) فقط چند لحظه زنده است؛ کار سنگینی نکند
        if (isLangRestartProcess()) return
        // زبان اپلیکیشن (فارسی/English) باید پیش از هر چیز دیگری اعمال شود
        AppLang.init(this)
        AppIcons.ensureLauncher(this)
        Thread { try { IconShortcuts.repair(applicationContext) } catch (_: Throwable) {} }.start()
        // سامانه امنیتی (قفل برنامه): پیش‌فرض غیرفعال؛ فقط وقتی کاربر روشن کند اثر دارد
        com.example.persianfontkeyboard.security.AppLock.install(this)
        StudioPlayback.install(this)
        // فهرست مشترک افکت‌های صدا (تنظیم آهنگ + موتور گفتار)
        AudioFxLibrary.attach(this)
        // فهرست مشترک مدل‌های تشخیص گفتار (نسخه‌های ذخیره‌شدهٔ Vosk و Whisper؛ بدون اینترنت)
        SpeechModels.attach(this)
        // کیبورد و ماوس فیزیکی (بلوتوثی، بی‌سیمی، USB OTG): چیدمان فارسی، میانبر زبان، پنهان شدن کیبورد روی صفحه
        com.example.persianfontkeyboard.physical.PhysicalInputHook.install(this)
        // ابعاد کیبورد اپلیکیشن در صفحهٔ اصلی: تغییر عرض/ارتفاع، چیدمان خودکار، چپ/وسط/راست و قفل ابعاد
        KeyboardSizeHook.install(this)
        // صفحهٔ «تبدیل متن به دبیره‌های باستانی»: 𝐱 برای x، مخفی/آشکار توضیحات دبیره و منبع‌های ترجمهٔ زنده
        ConverterHook.install(this)
        // تور آموزشی اولیه (فایلش همراه برنامه است و بدون دانلود کار می‌کند)
        com.example.persianfontkeyboard.onboarding.OnboardingTour.install(this)
        // زمان‌بندی کارهای پس‌زمینه (WorkManager) برای نمایش اولین صفحه لازم نیست؛ خارج از نخ اصلی انجام می‌شود
        Thread({
            // بروزرسانی خودکار فایل تور (فقط اگر کاربر «فقط اطلاع بده» یا «نصب خودکار» را روشن کرده باشد)
            com.example.persianfontkeyboard.onboarding.OnboardingUpdateScheduler.ensureScheduled(this)
            // بررسی دوره‌ایِ نسخهٔ جدید فونت‌ها (فقط اگر کاربر اعلان/دانلود خودکار را روشن کرده باشد)
            FontUpdateScheduler.ensureScheduled(this)
            // به‌روزرسانی روزانهٔ لینک‌های «پخش زنده شبکه‌های تلویزیونی و رادیویی» (فقط اگر کاربر آن بخش را پذیرفته و خاموشش نکرده)
            com.example.persianfontkeyboard.tvradio.TvRadioModule.onAppStart(this)
        }, "startup-scheduling").start()
        // همگام‌سازی خودکار «پی‌دی‌اف‌های ذخیره‌شده» با «فایل‌های من» (فرهنگ واژگان)
        com.example.persianfontkeyboard.library.sync.PdfSync.start(this)
    }

    private fun isLangRestartProcess(): Boolean = try {
        val name = if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName() else null
        name != null && name.endsWith(":lang_restart")
    } catch (_: Exception) {
        false
    }
}
