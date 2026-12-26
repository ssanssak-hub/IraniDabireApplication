package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import androidx.work.WorkManager
import com.example.persianfontkeyboard.tvradio.TvRadioPlugin

/** نقطهٔ ورود ماژول دانلودی؛ برنامه آن را با نام بارگذاری می‌کند. */
class TvrEntry : TvRadioPlugin {
    override fun onStart(context: Context) {
        val c = context.applicationContext
        TvrUpdateScheduler.ensureScheduled(c)
        // زنگ‌ها و یادآورهایی که پیش از نصب ماژول ثبت شده‌اند دوباره زمان‌بندی می‌شوند
        try {
            RadioStore.schedule(c)
            RadioStore.scheduleRecording(c)
            RadioStore.scheduleReminders(c)
            TvrReminders.list(c).forEach { TvrReminders.add(c, it) }
            RadioWidget.update(c)
        } catch (_: Exception) {
        }
    }

    override fun onRemove(context: Context) {
        val c = context.applicationContext
        WorkManager.getInstance(c).cancelAllWorkByTag(TvRadioTag)
        WorkManager.getInstance(c).cancelUniqueWork("tvradio_auto_update_daily")
        c.stopService(Intent(c, TvrRadioService::class.java))
    }

    override fun runLinkUpdate(context: Context, isStopped: () -> Boolean) {
        val app = context.applicationContext
        if (!TvrUpdateSettings.autoEnabled(app) || !TvrStore.noticeAccepted(app)) return
        TvrUpdater.run(app, auto = true, background = true, plan = TvrUpdater.BACKGROUND, cancelled = isStopped)
        TvrUpdateSettings.setLastBackground(app, System.currentTimeMillis())
    }

    override fun runReminder(context: Context, id: String) = TvrReminders.fire(context.applicationContext, id)

    private companion object {
        const val TvRadioTag = "com.example.persianfontkeyboard.tvradio.TvRadioReminderWorker"
    }
}
