package com.example.persianfontkeyboard.print

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import android.os.Build
import android.widget.Toast
import android.print.PrintJob
import androidx.appcompat.app.AlertDialog
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TehranTime
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import com.example.persianfontkeyboard.AppLang

// =====================================================================================
//  پروفایل چاپگرها
// =====================================================================================

/**
 * هر «چاپگر» یک پروفایل است: نام + تنظیمات دوبعدی + تنظیمات برچسب.
 * وقتی چاپگری فعال است، هر تغییری در تنظیمات خودکار در همان پروفایل ذخیره می‌شود.
 * (اندروید اجازه نمی‌دهد برنامه چاپگر را خودکار انتخاب کند؛ چاپگر واقعی را در پنجرهٔ چاپ سیستم برمی‌گزینید.)
 */
object PrintProfiles {
    private const val PREFS = "print_profiles_prefs"
    private const val K_PROFILES = "profiles"
    private const val K_ACTIVE = "active"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun all(ctx: Context): JSONObject = try {
        JSONObject(prefs(ctx).getString(K_PROFILES, "{}") ?: "{}")
    } catch (_: Exception) {
        JSONObject()
    }

    private fun put(ctx: Context, o: JSONObject) {
        prefs(ctx).edit().putString(K_PROFILES, o.toString()).apply()
    }

    fun names(ctx: Context): List<String> {
        val o = all(ctx)
        val out = ArrayList<String>()
        val it = o.keys()
        while (it.hasNext()) out.add(it.next())
        out.sort()
        return out
    }

    fun active(ctx: Context): String? {
        val a = prefs(ctx).getString(K_ACTIVE, null)
        return if (a != null && all(ctx).has(a)) a else null
    }

    fun setActive(ctx: Context, name: String?) {
        val e = prefs(ctx).edit()
        if (name == null) e.remove(K_ACTIVE) else e.putString(K_ACTIVE, name)
        e.apply()
    }

    fun save(ctx: Context, name: String, s2d: PrintSettings, lbl: LabelSettings) {
        val o = all(ctx)
        val p = JSONObject()
        p.put("d2", PrintStore.gson.toJson(s2d))
        p.put("lb", PrintStore.gson.toJson(lbl))
        o.put(name, p)
        put(ctx, o)
    }

    fun load2D(ctx: Context, name: String): PrintSettings? = try {
        PrintStore.gson.fromJson(all(ctx).getJSONObject(name).getString("d2"), PrintSettings::class.java)
    } catch (_: Exception) {
        null
    }

    fun loadLabel(ctx: Context, name: String): LabelSettings? = try {
        PrintStore.gson.fromJson(all(ctx).getJSONObject(name).getString("lb"), LabelSettings::class.java)
    } catch (_: Exception) {
        null
    }

    fun updateActive(ctx: Context, s2d: PrintSettings, lbl: LabelSettings) {
        val a = active(ctx) ?: return
        save(ctx, a, s2d, lbl)
    }

    fun delete(ctx: Context, name: String) {
        val o = all(ctx)
        o.remove(name)
        put(ctx, o)
        if (prefs(ctx).getString(K_ACTIVE, null) == name) setActive(ctx, null)
    }

    fun rename(ctx: Context, old: String, new: String) {
        val o = all(ctx)
        if (!o.has(old) || new.isBlank() || o.has(new)) return
        val v = o.get(old)
        o.remove(old)
        o.put(new, v)
        put(ctx, o)
        if (prefs(ctx).getString(K_ACTIVE, null) == old) setActive(ctx, new)
    }
}

// =====================================================================================
//  صف کارهای چاپ (وضعیت زنده + تلاش دوباره + لغو)
// =====================================================================================

class TrackedJob(
    val title: String,
    val kind: PrintKind,
    val time: Long,
    val job: PrintJob?,
    val retry: ((Activity) -> Unit)?
)

object PrintJobTracker {
    private val jobs = ArrayList<TrackedJob>()

    fun track(job: PrintJob?, title: String, kind: PrintKind, retry: ((Activity) -> Unit)?) {
        synchronized(jobs) {
            jobs.add(0, TrackedJob(title, kind, System.currentTimeMillis(), job, retry))
            while (jobs.size > 25) jobs.removeAt(jobs.size - 1)
        }
    }

    private fun isActive(j: PrintJob): Boolean = try {
        j.isQueued || j.isStarted || j.isBlocked
    } catch (_: Exception) {
        false
    }

    fun status(t: TrackedJob): String {
        val j = t.job ?: return AppLang.t("نامشخص", "Unknown")
        return try {
            when {
                j.isCompleted -> AppLang.t("✔ تمام شد", "✔ Finished")
                j.isFailed -> AppLang.t("✘ ناموفق", "✘ Failed")
                j.isCancelled -> AppLang.t("⊘ لغو شد", "⊘ Canceled")
                j.isBlocked -> AppLang.t("⏸ مسدود (کاغذ، جوهر یا اتصال را بررسی کنید)", "⏸ Blocked (check paper, ink or connection)")
                j.isStarted -> AppLang.t("⏳ در حال چاپ", "⏳ Printing")
                j.isQueued -> AppLang.t("⏳ در صف", "⏳ Queued")
                else -> AppLang.t("… آماده‌سازی", "… Preparing")
            }
        } catch (_: Exception) {
            AppLang.t("نامشخص", "Unknown")
        }
    }

    private fun tools(activity: Activity) {
        val items = arrayOf(
            AppLang.t("پاک کردن کارهای موفق از صف", "Clear successful jobs"),
            AppLang.t("لغو همهٔ یادآورهای چاپ", "Cancel all print reminders")
        )
        AlertDialog.Builder(activity)
            .setItems(items) { _, i ->
                if (i == 0) {
                    synchronized(jobs) { jobs.removeAll { try { it.job?.isCompleted == true } catch (_: Exception) { false } } }
                    show(activity)
                } else {
                    PrintReminder.cancelAll(activity)
                    Toast.makeText(activity, AppLang.t("یادآورها لغو شدند", "Reminders canceled"), Toast.LENGTH_SHORT).show()
                }
            }
            .show()
    }

    fun show(activity: Activity) {
        val list: List<TrackedJob> = synchronized(jobs) { ArrayList(jobs) }
        if (list.isEmpty()) {
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("صف چاپ", "Print queue"))
                .setMessage(AppLang.t("در این نشست هنوز کاری چاپ نشده است. (وضعیت زنده فقط برای کارهای همین نشست نشان داده می‌شود؛ سابقهٔ قدیمی‌تر در «تاریخچه» است.)", "Nothing has been printed in this session yet. (Live status is only shown for jobs in this session; older records are in “History”.)"))
                .setPositiveButton(AppLang.t("بستن", "Close"), null)
                .setNeutralButton(AppLang.t("ابزارها", "Tools")) { _, _ -> tools(activity) }
                .show()
            return
        }
        val lines = list.map { "[${it.kind.short}] ${it.title}\n${TehranTime.time(it.time)} — ${status(it)}" }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("صف چاپ", "Print queue"))
            .setItems(lines.toTypedArray()) { _, i -> actions(activity, list[i]) }
            .setNeutralButton(AppLang.t("ابزارها", "Tools")) { _, _ -> tools(activity) }
            .setPositiveButton(AppLang.t("تازه‌سازی", "Refresh")) { _, _ -> show(activity) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }

    private fun actions(activity: Activity, t: TrackedJob) {
        val j = t.job
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        val failed = try { j != null && (j.isFailed || j.isCancelled) } catch (_: Exception) { false }
        if (failed && t.retry != null) {
            items.add(AppLang.t("تلاش دوباره", "Retry"))
            acts.add { t.retry.invoke(activity) }
        }
        if (j != null && isActive(j)) {
            items.add(AppLang.t("لغو چاپ", "Cancel print"))
            acts.add { try { j.cancel() } catch (_: Exception) {} }
        }
        if (items.isEmpty()) {
            items.add(AppLang.t("بستن", "Close")); acts.add { }
        }
        AlertDialog.Builder(activity)
            .setTitle(t.title)
            .setMessage(status(t))
            .setItems(items.toTypedArray()) { _, i -> acts[i]() }
            .setNegativeButton(AppLang.t("بازگشت", "Back")) { _, _ -> show(activity) }
            .show()
    }
}

// =====================================================================================
//  یادآور چاپ زمان‌بندی‌شده
// =====================================================================================

/**
 * اندروید اجازهٔ «چاپ بی‌صدا» را نمی‌دهد (پنجرهٔ چاپ باید باز شود)، پس زمان‌بندی یعنی:
 * در ساعت تعیین‌شده اعلانی می‌آید و با لمس آن، فایل آمادهٔ چاپ در سامانه باز می‌شود.
 */
object PrintReminder {
    const val CHANNEL_ID = "print_reminder"
    private const val TAG = "print_reminder"

    private fun dir(ctx: Context) = File(ctx.filesDir, "print_reminder")

    /**
     * فایل‌ها در حافظهٔ برنامه کپی می‌شوند، چون دسترسی به content:// برنامه‌های دیگر
     * ممکن است تا زمان یادآور از بین برود. روی نخ پس‌زمینه صدا زده شود.
     */
    fun schedule(ctx: Context, delayMs: Long, title: String, uris: List<String>, isPdf: Boolean): Boolean = try {
        val old = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(3)
        dir(ctx).listFiles()?.filter { it.lastModified() < old }?.forEach { it.delete() }
        dir(ctx).mkdirs()
        val stamp = System.currentTimeMillis()
        // سقف ۵۰ فایل: دادهٔ WorkManager حداکثر ۱۰ کیلوبایت است
        val copies = uris.take(50).mapIndexed { i, u ->
            val f = File(dir(ctx), "${stamp}_$i" + if (isPdf) ".pdf" else ".img")
            ctx.contentResolver.openInputStream(Uri.parse(u))!!.use { inp ->
                f.outputStream().use { inp.copyTo(it) }
            }
            Uri.fromFile(f).toString()
        }
        val data = Data.Builder()
            .putString("title", title)
            .putString("uri", copies.joinToString("\n"))
            .putBoolean("pdf", isPdf)
            .build()
        val req = OneTimeWorkRequestBuilder<PrintReminderWorker>()
            .setInitialDelay(delayMs.coerceAtLeast(1000L), TimeUnit.MILLISECONDS)
            .setInputData(data)
            .addTag(TAG)
            .build()
        WorkManager.getInstance(ctx.applicationContext).enqueue(req)
        true
    } catch (_: Exception) {
        false
    }

    fun cancelAll(ctx: Context) {
        WorkManager.getInstance(ctx.applicationContext).cancelAllWorkByTag(TAG)
        dir(ctx).listFiles()?.forEach { it.delete() }
    }
}

class PrintReminderWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        val title = inputData.getString("title") ?: AppLang.t("چاپ", "Print")
        val uri = inputData.getString("uri") ?: ""
        val pdf = inputData.getBoolean("pdf", true)
        val manager = NotificationManagerCompat.from(c)
        if (!manager.areNotificationsEnabled()) return Result.success()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(PrintReminder.CHANNEL_ID, AppLang.t("یادآور چاپ", "Print reminder"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val open = Intent(c, PrintSystemActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (uri.isNotEmpty()) {
                if (pdf) putExtra(PrintHelper.EXTRA_PDF, uri)
                else putStringArrayListExtra(PrintHelper.EXTRA_IMAGES, ArrayList(uri.split('\n')))
            }
            putExtra(PrintHelper.EXTRA_TITLE, title)
        }
        val id = (System.currentTimeMillis() % 100000).toInt()
        val pending = PendingIntent.getActivity(c, id, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, PrintReminder.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_print)
            .setContentTitle(AppLang.t("وقت چاپ رسید", "It's time to print"))
            .setContentText(AppLang.t("«$title» آمادهٔ چاپ است؛ برای باز کردن لمس کنید", "“$title” is ready to print; tap to open"))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            manager.notify(9000 + id % 1000, n)
        } catch (_: SecurityException) {
        }
        return Result.success()
    }
}
