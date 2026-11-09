package com.example.persianfontkeyboard.onboarding

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/**
 * زمان‌بندی بروزرسانی خودکار فایل تور آموزشی (روزانه یا هفتگی، طبق انتخاب کاربر).
 *
 * فقط وقتی کاری در پس‌زمینه ثبت می‌شود که کاربر «بروزرسانی خودکار تور» را روی «فقط اطلاع بده» یا
 * «نصب خودکار» گذاشته باشد؛ اگر خاموش باشد هیچ کاری اجرا نمی‌شود و هیچ درخواستی به شبکه نمی‌رود.
 * با «فقط وای‌فای» (پیش‌فرض)، کار روی اینترنت همراه اجرا نمی‌شود.
 */
object OnboardingUpdateScheduler {

    private const val WORK_PERIODIC = "onboarding_update_periodic"
    private const val WORK_NOW = "onboarding_update_now"

    /** با هر بار اجرای برنامه صدا زده می‌شود تا زمان‌بندی از بین نرفته باشد. */
    fun ensureScheduled(c: Context) {
        try {
            if (OnboardingSettings.autoMode(c) != OnboardingSettings.AUTO_OFF) {
                schedule(c, checkNow = false, replace = false)
            } else {
                cancel(c)
            }
        } catch (_: Exception) {
        }
    }

    /** بعد از هر تغییر در تنظیمات بروزرسانی خودکار؛ اگر فعال شد همین حالا هم یک بار بررسی می‌کند. */
    fun onSettingsChanged(c: Context) {
        try {
            if (OnboardingSettings.autoMode(c) != OnboardingSettings.AUTO_OFF) {
                schedule(c, checkNow = true, replace = true)
            } else {
                cancel(c)
            }
        } catch (_: Exception) {
        }
    }

    private fun schedule(c: Context, checkNow: Boolean, replace: Boolean) {
        val app = c.applicationContext
        val network = if (OnboardingSettings.wifiOnly(app)) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder().setRequiredNetworkType(network).build()
        val wm = WorkManager.getInstance(app)
        val hours = OnboardingSettings.intervalDays(app) * 24L
        wm.enqueueUniquePeriodicWork(
            WORK_PERIODIC,
            // با تغییر فاصله یا شرط شبکه، زمان‌بندی قبلی بروز می‌شود؛ در اجرای عادی دست نمی‌خورد
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<OnboardingUpdateWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
        )
        if (checkNow) {
            wm.enqueueUniqueWork(
                WORK_NOW,
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<OnboardingUpdateWorker>().setConstraints(constraints).build()
            )
        }
    }

    private fun cancel(c: Context) {
        val wm = WorkManager.getInstance(c.applicationContext)
        wm.cancelUniqueWork(WORK_PERIODIC)
        wm.cancelUniqueWork(WORK_NOW)
    }
}

/** کارگر پس‌زمینهٔ بررسی/نصب نسخهٔ جدید تور؛ بی‌صدا و بدون اعلان کار می‌کند. */
class OnboardingUpdateWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        try {
            OnboardingRemote.runAuto(applicationContext)
        } catch (_: Exception) {
            // خطای شبکه و مانند آن؛ دورهٔ بعد دوباره تلاش می‌شود
        }
        return Result.success()
    }
}
