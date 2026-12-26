package com.example.persianfontkeyboard.tvradio

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/* کارگرهای WorkManager باید داخل برنامه باشند؛ کار واقعی را ماژول انجام می‌دهد. */

class TvRadioLinkWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        try { TvRadioModule.plugin?.runLinkUpdate(applicationContext) { isStopped } } catch (_: Throwable) { }
        return Result.success()
    }
}

class TvRadioReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val id = inputData.getString("tvr_reminder_id") ?: return Result.success()
        try { TvRadioModule.plugin?.runReminder(applicationContext, id) } catch (_: Throwable) { }
        return Result.success()
    }
}

/** بررسی خودکار نسخهٔ جدید خود ماژول (و دانلود خودکار، اگر کاربر روشن کرده باشد). */
class TvRadioCheckWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        TvRadioUpdates.runBackground(applicationContext) { isStopped }
        Result.success()
    } catch (_: java.io.IOException) {
        Result.retry()
    } catch (_: Throwable) {
        Result.success()
    }
}
