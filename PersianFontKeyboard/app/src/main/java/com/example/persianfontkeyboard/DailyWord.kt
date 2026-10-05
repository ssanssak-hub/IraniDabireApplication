package com.example.persianfontkeyboard

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.Log
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/**
 * «واژهٔ روز»: هر روز یک واژه از واژگان کاربردی همهٔ دبیره‌ها (به‌نوبت) انتخاب می‌شود.
 * انتخاب فقط به شمارهٔ روز بستگی دارد؛ پس صفحهٔ واژهٔ روز، اعلان و ویجت همیشه یک واژه را نشان می‌دهند.
 */
object DailyWord {

    private const val PREFS = "daily_word_prefs"
    private const val KEY_NOTIFY = "notify_enabled"
    private const val WORK_NAME = "daily_word_notification"
    const val CHANNEL_ID = "daily_word"
    const val NOTIFICATION_ID = 4202

    /** شمارهٔ روز به وقت محلی دستگاه. */
    fun dayNumber(now: Long = System.currentTimeMillis()): Long {
        val offset = TimeZone.getDefault().getOffset(now)
        return Math.floorDiv(now + offset, 24L * 60 * 60 * 1000)
    }

    fun wordFor(day: Long): CommonWord {
        val scripts = AncientScript.values()
        val n = scripts.size
        var shift = 0L
        while (true) {
            val d = day + shift
            val script = scripts[Math.floorMod(d, n.toLong()).toInt()]
            val list = CommonWords.forScript(script)
            if (list.isNotEmpty()) {
                val word = list[Math.floorMod(Math.floorDiv(d, n.toLong()), list.size.toLong()).toInt()]
                if (word.converted().isNotBlank() || shift > 20) return word
            }
            shift++
            if (shift > 40) return CommonWords.forScript(AncientScript.OLD_PERSIAN).first()
        }
    }

    fun today(): CommonWord = wordFor(dayNumber())

    // ---------------------------------------------------------------------------------
    // نقاشی واژه روی بیت‌مپ (برای اعلان و ویجت: آن‌ها فونت دلخواه نمی‌پذیرند)
    // ---------------------------------------------------------------------------------

    fun renderBitmap(
        context: Context,
        glyph: String,
        rtl: Boolean,
        width: Int,
        height: Int,
        textColor: Int,
        backgroundColor: Int? = null
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (backgroundColor != null) canvas.drawColor(backgroundColor)
        val typeface = AncientGlyphs.baseTypeface(context) ?: Typeface.DEFAULT
        val text = if (glyph.isBlank()) " " else glyph
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            this.typeface = typeface
        }
        val maxW = (width * 0.9f).toInt()
        val maxH = (height * 0.85f).toInt()
        var size = height * 0.62f
        fun layoutOf(): StaticLayout {
            paint.textSize = size
            return StaticLayout.Builder.obtain(text, 0, text.length, paint, maxW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                .setIncludePad(false)
                .build()
        }
        var layout = layoutOf()
        while (size > 14f && (layout.height > maxH || layout.lineCount > 2)) {
            size -= 6f
            layout = layoutOf()
        }
        canvas.save()
        canvas.translate((width - maxW) / 2f, (height - layout.height) / 2f)
        layout.draw(canvas)
        canvas.restore()
        return bmp
    }

    // ---------------------------------------------------------------------------------
    // اعلان روزانه
    // ---------------------------------------------------------------------------------

    fun isNotifyEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NOTIFY, false)

    fun setNotifyEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_NOTIFY, enabled).apply()
        if (enabled) scheduleNotification(context) else cancelNotification(context)
    }

    /** فاصله تا ساعت ۹ صبح بعدی (به وقت محلی). */
    private fun delayUntilMorning(): Long {
        val now = Calendar.getInstance()
        val next = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 9)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (!after(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return next.timeInMillis - now.timeInMillis
    }

    private fun scheduleNotification(context: Context) {
        try {
            val request = PeriodicWorkRequestBuilder<DailyWordWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(delayUntilMorning(), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        } catch (e: Exception) {
            Log.e("DailyWord", "Cannot schedule daily word", e)
        }
    }

    private fun cancelNotification(context: Context) {
        try {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
        } catch (e: Exception) {
            Log.e("DailyWord", "Cannot cancel daily word", e)
        }
    }

    fun openIntent(context: Context): Intent =
        Intent(context, DailyWordActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }

    /** اعلان واژهٔ امروز را نشان می‌دهد؛ اگر اجازه یا کانال نبود false برمی‌گرداند. */
    fun showNotification(context: Context): Boolean {
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "واژهٔ روز", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }

        val word = today()
        val glyph = word.converted()
        val picture = renderBitmap(
            context, glyph, word.script.rtl, 1024, 400,
            Color.parseColor("#2B2B2B"), Color.parseColor("#F5F1E6")
        )
        val pending = PendingIntent.getActivity(
            context, 0, openIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val line = "${word.latin} — ${word.meaning}"
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle("واژهٔ روز · ${word.script.title}")
            .setContentText(line)
            .setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).setSummaryText(line))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            manager.notify(NOTIFICATION_ID, notification)
            true
        } catch (e: SecurityException) {
            Log.e("DailyWord", "Notification permission missing", e)
            false
        }
    }
}

/** کارگر روزانه: واژهٔ امروز را اعلان می‌کند و ویجت را تازه می‌کند. */
class DailyWordWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        try {
            DailyWordWidget.refreshAll(ctx)
            if (DailyWord.isNotifyEnabled(ctx)) DailyWord.showNotification(ctx)
        } catch (e: Exception) {
            Log.e("DailyWord", "Daily word worker failed", e)
        }
        return Result.success()
    }
}

/** ویجت صفحهٔ خانه: واژهٔ روز با شکل دبیره، آوانویسی و معنی. */
class DailyWordWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) update(context, appWidgetManager, id)
    }

    companion object {
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, DailyWordWidget::class.java))
            for (id in ids) update(context, manager, id)
        }

        private fun update(context: Context, manager: AppWidgetManager, id: Int) {
            try {
                val word = DailyWord.today()
                val views = RemoteViews(context.packageName, R.layout.widget_daily_word)
                val bitmap = DailyWord.renderBitmap(
                    context, word.converted(), word.script.rtl, 480, 190, Color.parseColor("#2B2B2B")
                )
                views.setImageViewBitmap(R.id.widgetGlyph, bitmap)
                views.setTextViewText(R.id.widgetLatin, word.latin)
                views.setTextViewText(R.id.widgetMeaning, "${word.meaning}  ·  ${word.script.title}")
                val pending = PendingIntent.getActivity(
                    context, 1, DailyWord.openIntent(context),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widgetRoot, pending)
                manager.updateAppWidget(id, views)
            } catch (e: Exception) {
                Log.e("DailyWord", "Widget update failed", e)
            }
        }
    }
}
