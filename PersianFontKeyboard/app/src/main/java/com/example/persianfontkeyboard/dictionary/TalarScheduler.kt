package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.PendingIntent
import android.app.TimePickerDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.EditText
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

/** «پیام زمان‌بندی‌شده» برای هر سه گفتگو (فقط متن). */
object TalarScheduler {
    private const val PREFS = "talar_schedule"
    /** پیامی که بیش از یک روز دیر شده خودکار فرستاده نمی‌شود (تبریکِ دیرهنگام). */
    private const val STALE_MS = 24 * 60 * 60_000L

    class Item(val id: String, val hall: TalarHall, val text: String, val at: Long, val repeat: Long = 0L)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(c: Context): List<Item> = try {
        val arr = JSONArray(prefs(c).getString("items", "[]"))
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val hall = TalarHall.fromKey(o.optString("hall")) ?: return@mapNotNull null
            Item(o.getString("id"), hall, o.getString("text"), o.getLong("at"), o.optLong("repeat", 0L))
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    private fun write(c: Context, list: List<Item>) {
        val arr = JSONArray()
        for (i in list) arr.put(JSONObject().put("id", i.id).put("hall", i.hall.key).put("text", i.text).put("at", i.at).put("repeat", i.repeat))
        prefs(c).edit().putString("items", arr.toString()).commit()
    }

    @Synchronized
    private fun add(c: Context, item: Item) = write(c, all(c) + item)

    /** برداشتن پیش از ارسال، تا دو مسیر هم‌زمان یک پیام را دوبار نفرستند. */
    @Synchronized
    private fun take(c: Context, id: String): Item? {
        val list = all(c)
        val item = list.firstOrNull { it.id == id } ?: return null
        write(c, list.filter { it.id != id })
        return item
    }

    private fun alarmIntent(c: Context, id: String): PendingIntent = PendingIntent.getBroadcast(
        c, id.hashCode(), Intent(c, TalarScheduleReceiver::class.java).putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun arm(c: Context, item: Item) {
        try {
            val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, item.at, alarmIntent(c, item.id))
        } catch (_: Exception) {
        }
    }

    /** پیام‌های سررسیدشده را می‌فرستد. اگر [notifyFailure] باشد، نفرستادن با اعلان خبر داده می‌شود. */
    suspend fun fireDue(c: Context, notifyFailure: Boolean = false) {
        val app = c.applicationContext
        val now = System.currentTimeMillis()
        // پیام تکرارشونده‌ای که بیش از یک روز عقب افتاده، به نوبت بعدی می‌رود تا تکرار متوقف نشود
        for (old in all(app).filter { it.repeat > 0L && now - it.at >= STALE_MS }) {
            val item = take(app, old.id) ?: continue
            val next = item.at + ((now - item.at) / item.repeat + 1) * item.repeat
            val moved = Item(item.id, item.hall, item.text, next, item.repeat)
            add(app, moved)
            arm(app, moved)
        }
        for (due in all(app).filter { it.at <= now && now - it.at < STALE_MS }) {
            val item = take(app, due.id) ?: continue
            if (!TalarNotifier.trySend(app, item.hall, item.text)) {
                add(app, item)
                if (notifyFailure) warn(app, item)
            } else if (item.repeat > 0L) {
                var next = item.at + item.repeat
                while (next <= System.currentTimeMillis()) next += item.repeat
                val again = Item(UUID.randomUUID().toString(), item.hall, item.text, next, item.repeat)
                add(app, again)
                arm(app, again)
            }
        }
    }

    private fun warn(c: Context, item: Item) {
        try {
            TalarNotifier.ensureChannels(c)
            val channel = if (item.hall == TalarHall.ONLINE) TalarNotifier.CHANNEL_ONLINE else TalarNotifier.CHANNEL_OFFLINE
            val n = NotificationCompat.Builder(c, channel)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(AppLang.t("پیام زمان‌بندی‌شده فرستاده نشد", "Scheduled message not sent"))
                .setContentText(AppLang.t("تالار را باز کنید تا ارسال شود.", "Open the hall to send it."))
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(c).notify(7310, n)
        } catch (_: Exception) {
        }
    }

    private fun stamp(at: Long) = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(at))

    private const val DAY = 24 * 60 * 60_000L

    /**
     * پنجرهٔ زمان‌بندی مثل تلگرام (از نگه‌داشتن دکمهٔ ارسال). اگر [initial] خالی باشد اول متن پرسیده می‌شود.
     * [onScheduled] پس از ثبت صدا زده می‌شود (برای خالی‌کردن کادر). [prepare] متن ذخیره‌شونده را می‌سازد (مثلاً رمز).
     */
    fun show(
        act: Context, hall: TalarHall, initial: String,
        prepare: (String) -> String? = { it }, onScheduled: () -> Unit = {}
    ) {
        val text = initial.trim()
        if (text.isNotEmpty()) {
            chooseTime(act, hall, text.take(1000), prepare, onScheduled)
            return
        }
        val input = EditText(act).apply {
            hint = AppLang.t("متن پیام (مثلاً تبریک)", "Message text (e.g. a greeting)")
            maxLines = 5
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⏰ پیام زمان‌بندی‌شده", "⏰ Scheduled message"))
            .setView(input)
            .setPositiveButton(AppLang.t("انتخاب زمان", "Pick time")) { _, _ ->
                val t = input.text.toString().trim().take(1000)
                if (t.isNotEmpty()) chooseTime(act, hall, t, prepare, onScheduled)
            }
            .setNeutralButton(AppLang.t("در صف", "Queued")) { _, _ -> showQueue(act, hall) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    /** ساعت [hour] امروز، یا اگر گذشته باشد فردا. */
    private fun nextAt(hour: Int): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_MONTH, 1)
    }.timeInMillis

    private fun chooseTime(act: Context, hall: TalarHall, text: String, prepare: (String) -> String?, done: () -> Unit) {
        val now = System.currentTimeMillis()
        val options = listOf<Pair<String, Long>>(
            AppLang.t("۱۰ دقیقهٔ دیگر", "In 10 minutes") to now + 10 * 60_000L,
            AppLang.t("۱ ساعت دیگر", "In 1 hour") to now + 60 * 60_000L,
            AppLang.t("ساعت ۲۱ (امشب/فردا)", "At 21:00") to nextAt(21),
            AppLang.t("ساعت ۹ صبح", "At 09:00") to nextAt(9),
            AppLang.t("📅 انتخاب تاریخ و ساعت…", "📅 Pick date and time…") to 0L
        )
        val labels = options.map { it.first } + AppLang.t("🗂 پیام‌های در صف", "🗂 Queued messages")
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⏰ ارسال زمان‌بندی‌شده", "⏰ Schedule message"))
            .setItems(labels.toTypedArray()) { _, i ->
                when {
                    i == options.size -> showQueue(act, hall)
                    options[i].second > 0L -> chooseRepeat(act, hall, text, options[i].second, prepare, done)
                    else -> pickTime(act) { at -> chooseRepeat(act, hall, text, at, prepare, done) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun chooseRepeat(act: Context, hall: TalarHall, text: String, at: Long, prepare: (String) -> String?, done: () -> Unit) {
        val labels = arrayOf(
            AppLang.t("فقط یک بار", "Once"),
            AppLang.t("🔁 هر روز", "🔁 Every day"),
            AppLang.t("🔁 هر هفته", "🔁 Every week")
        )
        val repeats = longArrayOf(0L, DAY, 7 * DAY)
        AlertDialog.Builder(act)
            .setTitle(stamp(at))
            .setItems(labels) { _, i ->
                val body = prepare(text) ?: return@setItems
                val item = Item(UUID.randomUUID().toString(), hall, body, at, repeats[i])
                add(act, item)
                arm(act.applicationContext, item)
                done()
                Toast.makeText(act, AppLang.t("زمان‌بندی شد: ", "Scheduled: ") + stamp(at), Toast.LENGTH_LONG).show()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun pickTime(act: Context, onPicked: (Long) -> Unit) {
        val cal = Calendar.getInstance()
        DatePickerDialog(act, { _, y, mo, d ->
            TimePickerDialog(act, { _, h, mi ->
                cal.set(y, mo, d, h, mi, 0)
                if (cal.timeInMillis <= System.currentTimeMillis()) {
                    Toast.makeText(act, AppLang.t("زمان باید در آینده باشد.", "The time must be in the future."), Toast.LENGTH_LONG).show()
                } else onPicked(cal.timeInMillis)
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    fun showQueue(act: Context, hall: TalarHall) {
        val list = all(act).filter { it.hall == hall }.sortedBy { it.at }
        if (list.isEmpty()) {
            Toast.makeText(act, AppLang.t("پیامی در صف نیست.", "Nothing queued."), Toast.LENGTH_SHORT).show()
            return
        }
        val labels = list.map {
            stamp(it.at) + (if (it.repeat > 0L) " 🔁" else "") + "\n" +
                (if (TalarSecret.isSecret(it.text)) "🔒" else it.text.take(60))
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🗂 پیام‌های در صف", "🗂 Queued messages"))
            .setItems(labels.toTypedArray()) { _, i ->
                val item = list[i]
                AlertDialog.Builder(act)
                    .setMessage(labels[i])
                    .setPositiveButton(AppLang.t("همین الان بفرست", "Send now")) { _, _ ->
                        val app = act.applicationContext
                        CoroutineScope(Dispatchers.Main).launch {
                            val taken = take(app, item.id) ?: return@launch
                            if (!TalarNotifier.trySend(app, taken.hall, taken.text)) {
                                add(app, taken)
                                Toast.makeText(app, AppLang.t("فرستاده نشد؛ در صف ماند.", "Not sent; still queued."), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    .setNegativeButton(AppLang.t("حذف از صف", "Remove")) { _, _ -> take(act, item.id) }
                    .setNeutralButton(AppLang.t("بستن", "Close"), null)
                    .showPersian()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    fun receive(c: Context, pending: BroadcastReceiver.PendingResult) {
        CoroutineScope(Dispatchers.Default).launch {
            try {
                fireDue(c, notifyFailure = true)
            } finally {
                pending.finish()
            }
        }
    }
}

class TalarScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TalarScheduler.receive(context.applicationContext, goAsync())
    }
}
