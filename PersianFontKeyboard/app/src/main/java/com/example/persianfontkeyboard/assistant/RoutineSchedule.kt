package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle

/** اجرای زمان‌دار: سرِ ساعت اعلان می‌آید و با لمس آن دستورالعمل اجرا می‌شود (بدون مجوز زنگ دقیق؛ ممکن است کمی دیر برسد). */
object RoutineSchedule {
    private const val NAME = "routine"

    private fun alarm(c: Context, name: String): PendingIntent = PendingIntent.getBroadcast(c, 0,
        Intent(c, RoutineAlarmReceiver::class.java).setData(Uri.fromParts(NAME, name, null)),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun manager(c: Context) = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun cancel(c: Context, name: String) = manager(c).cancel(alarm(c, name))

    fun sync(c: Context, list: List<Routine> = RoutineStore.all(c)) = list.forEach { r ->
        if (r.time < 0) cancel(c, r.name) else {
            val at = java.util.Calendar.getInstance().apply {
                set(java.util.Calendar.HOUR_OF_DAY, r.time / 60)
                set(java.util.Calendar.MINUTE, r.time % 60)
                set(java.util.Calendar.SECOND, 0)
                if (timeInMillis <= System.currentTimeMillis()) add(java.util.Calendar.DAY_OF_MONTH, 1)
            }.timeInMillis
            manager(c).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarm(c, r.name))
        }
    }

    fun notify(c: Context, name: String) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(
            NotificationChannel(NAME, "دستورالعمل‌های زمان‌دار", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(c, 0,
            Intent(c, RoutineTriggerActivity::class.java).setData(Uri.fromParts(NAME, name, null)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(c, NAME) else Notification.Builder(c)
        // بدون مجوز اعلان، سیستم بی‌صدا نادیده می‌گیرد
        runCatching {
            nm.notify(name.hashCode(), builder.setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle("وقت «$name» است").setContentText("برای اجرا لمس کنید")
                .setContentIntent(open).setAutoCancel(true).build())
        }
    }
}

/** سرِ ساعت اعلان می‌دهد؛ پس از روشن‌شدن گوشی یا به‌روزرسانی برنامه زمان‌ها را دوباره می‌چیند. */
class RoutineAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.data?.schemeSpecificPart
        if (name != null && intent.data?.scheme == "routine") {
            if (RoutineStore.all(context).any { it.name == name && it.time >= 0 }) RoutineSchedule.notify(context, name)
        }
        RoutineSchedule.sync(context)
    }
}

/** واسط شفافِ لمس اعلان. */
class RoutineTriggerActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AssistantHost.scheduled = intent.data?.schemeSpecificPart
        startActivity(Intent().setClassName(this, "com.example.persianfontkeyboard.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }
}
