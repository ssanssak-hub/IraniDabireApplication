package com.example.persianfontkeyboard

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** یک یادآور برنامه: [startMs]/[stopMs] زمان برنامه از EPG؛ اعلان [leadMin] دقیقه پیش از شروع می‌آید. */
data class SatReminder(
    val id: String,
    val channelKey: String,
    val channelName: String,
    val title: String,
    val startMs: Long,
    val stopMs: Long,
    val leadMin: Int
)

/** محاسبه و ذخیره‌سازی خالص (بدون اندروید؛ با SatReminderTest آزموده می‌شود). */
object SatReminderMath {
    val leadChoices = intArrayOf(0, 5, 15, 30)

    fun idOf(channelKey: String, startMs: Long): String = Integer.toHexString((channelKey + "|" + startMs).hashCode())

    fun fireAt(startMs: Long, leadMin: Int): Long = startMs - leadMin.coerceAtLeast(0) * 60_000L

    /**
     * تأخیر تا اعلان به میلی‌ثانیه؛ اگر موعد گذشته ولی برنامه هنوز تمام نشده فوری (۰)،
     * و ‎-۱ اگر برنامه کاملاً تمام شده است (دیگر یادآوری نمی‌خواهد).
     */
    fun delayMs(nowMs: Long, startMs: Long, stopMs: Long, leadMin: Int): Long {
        val end = if (stopMs > startMs) stopMs else startMs + 60_000L
        if (nowMs >= end) return -1L
        return (fireAt(startMs, leadMin) - nowMs).coerceAtLeast(0L)
    }

    fun toJson(list: List<SatReminder>): String {
        val a = JSONArray()
        for (r in list) {
            a.put(
                JSONObject().put("id", r.id).put("k", r.channelKey).put("n", r.channelName).put("t", r.title)
                    .put("s", r.startMs).put("e", r.stopMs).put("l", r.leadMin)
            )
        }
        return a.toString()
    }

    fun fromJson(text: String?): List<SatReminder> {
        if (text.isNullOrBlank()) return emptyList()
        return try {
            val a = JSONArray(text)
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id")
                if (id.isBlank()) return@mapNotNull null
                SatReminder(id, o.optString("k"), o.optString("n"), o.optString("t"), o.optLong("s"), o.optLong("e"), o.optInt("l", 5))
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * یادآور برنامهٔ تلویزیونی: از «راهنمای برنامه (EPG)» برای یک برنامه یادآور می‌گذارید و کمی پیش از شروع (یا همان لحظه)
 * اعلان می‌آید؛ با لمس اعلان همان کانال باز می‌شود. زمان‌بندی با WorkManager است (بدون مجوز آلارم دقیق)، پس ممکن است
 * سیستم (حالت صرفه‌جویی/Doze) اعلان را چند دقیقه دیرتر برساند؛ به همین دلیل پیش‌فرض «۵ دقیقه قبل» است.
 */
object SatReminders {
    private const val PREFS = "sat_reminders"
    private const val KEY_LIST = "list"
    private const val CHANNEL_ID = "sat_reminder"
    private const val WORK_PREFIX = "sat_rem_"
    const val EXTRA_ID = "rem_id"
    private const val NOTIF_BASE = 5100

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun read(c: Context): List<SatReminder> = SatReminderMath.fromJson(prefs(c).getString(KEY_LIST, null))

    private fun write(c: Context, list: List<SatReminder>) {
        prefs(c).edit().putString(KEY_LIST, SatReminderMath.toJson(list)).apply()
    }

    /** یادآورهای فعال (تمام‌شده‌ها پاک می‌شوند)، به ترتیب زمان شروع. */
    fun list(c: Context): List<SatReminder> {
        val now = System.currentTimeMillis()
        val all = read(c)
        val alive = all.filter { SatReminderMath.delayMs(now, it.startMs, it.stopMs, it.leadMin) >= 0L }
        if (alive.size != all.size) write(c, alive)
        return alive.sortedBy { it.startMs }
    }

    fun has(c: Context, channelKey: String, startMs: Long): Boolean {
        val id = SatReminderMath.idOf(channelKey, startMs)
        return list(c).any { it.id == id }
    }

    /** یادآور را ذخیره و زمان‌بندی می‌کند. false = برنامه تمام شده و چیزی ثبت نشد. */
    fun add(c: Context, r: SatReminder): Boolean {
        val app = c.applicationContext
        val delay = SatReminderMath.delayMs(System.currentTimeMillis(), r.startMs, r.stopMs, r.leadMin)
        if (delay < 0L) return false
        write(app, read(app).filter { it.id != r.id } + r)
        try {
            val req = OneTimeWorkRequest.Builder(SatReminderWorker::class.java)
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .setInputData(Data.Builder().putString(EXTRA_ID, r.id).build())
                .build()
            WorkManager.getInstance(app).enqueueUniqueWork(WORK_PREFIX + r.id, ExistingWorkPolicy.REPLACE, req)
        } catch (_: Throwable) {
        }
        return true
    }

    fun remove(c: Context, id: String) {
        val app = c.applicationContext
        write(app, read(app).filter { it.id != id })
        try { WorkManager.getInstance(app).cancelUniqueWork(WORK_PREFIX + id) } catch (_: Throwable) { }
    }

    /** از کارگر صدا زده می‌شود: اعلان را نشان می‌دهد و یادآور را از فهرست برمی‌دارد. */
    fun fire(c: Context, id: String) {
        val app = c.applicationContext
        val r = read(app).firstOrNull { it.id == id } ?: return
        write(app, read(app).filter { it.id != id })
        val nm = NotificationManagerCompat.from(app)
        if (!nm.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            app.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL_ID, AppLang.t("یادآور برنامه‌های تلویزیون", "TV programme reminders"), NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = Intent(app, SatelliteTvActivity::class.java)
            .putExtra(SatelliteTvActivity.EXTRA_OPEN_KEY, r.channelKey)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(
            app, NOTIF_BASE + (r.id.hashCode() and 0xFFF), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val soon = r.startMs > System.currentTimeMillis()
        val time = SatEpg.hhmm(r.startMs)
        val n = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle(
                if (soon) AppLang.t("📺 به‌زودی: ${r.title}", "📺 Starting soon: ${r.title}")
                else AppLang.t("📺 شروع شد: ${r.title}", "📺 Now on: ${r.title}")
            )
            .setContentText(r.channelName + " • " + (if (AppLang.isEnglish) time else TehranTime.faDigits(time)))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        try {
            nm.notify(NOTIF_BASE + (r.id.hashCode() and 0xFFF), n)
        } catch (_: SecurityException) {
        }
    }

    // ------------------------------------------------------------------ پنجره‌ها

    private fun hm(ms: Long): String = SatEpg.hhmm(ms).let { if (AppLang.isEnglish) it else TehranTime.faDigits(it) }

    /** پرسیدن «چند دقیقه پیش از شروع؟» و ثبت یادآور برای [prog] از کانال [item]. */
    fun showAddDialog(act: AppCompatActivity, item: SatItem, prog: SatEpg.Prog) {
        val id = SatReminderMath.idOf(item.key, prog.start)
        if (list(act).any { it.id == id }) {
            AlertDialog.Builder(act)
                .setTitle(prog.title)
                .setMessage(AppLang.t("برای این برنامه یادآور گذاشته‌اید.", "A reminder is already set for this programme."))
                .setPositiveButton(AppLang.t("حذف یادآور", "Remove reminder")) { _, _ ->
                    remove(act, id)
                    android.widget.Toast.makeText(act, AppLang.t("یادآور حذف شد", "Reminder removed"), android.widget.Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
            return
        }
        val leads = SatReminderMath.leadChoices
        val labels = leads.map {
            if (it == 0) AppLang.t("🔔 همان لحظهٔ شروع", "🔔 When it starts")
            else AppLang.t("🔔 ${TehranTime.faDigits(it.toString())} دقیقه پیش از شروع", "🔔 $it minutes before")
        }.toTypedArray()
        val def = leads.indexOf(SatSmartSettings.reminderLeadMin(act)).let { if (it < 0) 1 else it }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("یادآور: ", "Remind me: ") + prog.title)
            .setSingleChoiceItems(labels, def) { d, which ->
                d.dismiss()
                val lead = leads[which]
                SatSmartSettings.setReminderLeadMin(act, lead)
                val ok = add(act, SatReminder(id, item.key, item.name, prog.title, prog.start, prog.stop, lead))
                if (!ok) {
                    android.widget.Toast.makeText(act, AppLang.t("این برنامه تمام شده است", "This programme has already ended"), android.widget.Toast.LENGTH_LONG).show()
                    return@setSingleChoiceItems
                }
                android.widget.Toast.makeText(
                    act,
                    AppLang.t(
                        "یادآور ثبت شد (${hm(prog.start)}). اگر گوشی در حالت صرفه‌جویی شدید باتری باشد ممکن است اعلان چند دقیقه دیرتر برسد.",
                        "Reminder set (${hm(prog.start)}). With aggressive battery saving the notification may arrive a few minutes late."
                    ),
                    android.widget.Toast.LENGTH_LONG
                ).show()
                if (Build.VERSION.SDK_INT >= 33 &&
                    act.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    act.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 5101)
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** فهرست یادآورها؛ با لمس هر مورد: باز کردن کانال یا حذف. [openChannel] کلید کانال را می‌گیرد. */
    fun showListDialog(act: AppCompatActivity, openChannel: (String) -> Unit) {
        val items = list(act)
        if (items.isEmpty()) {
            android.widget.Toast.makeText(
                act,
                AppLang.t("یادآوری ثبت نشده؛ در «راهنمای برنامه» روی یک برنامه بزنید.", "No reminders yet; tap a programme in the Guide."),
                android.widget.Toast.LENGTH_LONG
            ).show()
            return
        }
        val labels = items.map { hm(it.startMs) + "  " + it.title + "\n" + it.channelName }.toTypedArray()
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🔔 یادآورهای من", "🔔 My reminders"))
            .setItems(labels) { _, i ->
                val r = items[i]
                AlertDialog.Builder(act)
                    .setTitle(r.title)
                    .setMessage(r.channelName + " • " + hm(r.startMs))
                    .setPositiveButton(AppLang.t("باز کردن کانال", "Open channel")) { _, _ -> openChannel(r.channelKey) }
                    .setNeutralButton(AppLang.t("حذف یادآور", "Remove")) { _, _ -> remove(act, r.id) }
                    .setNegativeButton(AppLang.t("بستن", "Close"), null)
                    .showStyled()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}

/** کارگر زمان‌بندی‌شدهٔ یادآور. */
class SatReminderWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val id = inputData.getString(SatReminders.EXTRA_ID) ?: return Result.success()
        try {
            SatReminders.fire(applicationContext, id)
        } catch (_: Throwable) {
        }
        return Result.success()
    }
}
