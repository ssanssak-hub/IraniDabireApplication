package com.example.persianfontkeyboard.dictionary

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

/** «پیام زمان‌بندی‌شده» برای هر دو تالار (فقط متن). */
object TalarScheduler {
    private const val PREFS = "talar_schedule"
    /** پیامی که بیش از یک روز دیر شده خودکار فرستاده نمی‌شود (تبریکِ دیرهنگام). */
    private const val STALE_MS = 24 * 60 * 60_000L

    class Item(val id: String, val hall: TalarHall, val text: String, val at: Long)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun all(c: Context): List<Item> = try {
        val arr = JSONArray(prefs(c).getString("items", "[]"))
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val hall = TalarHall.fromKey(o.optString("hall")) ?: return@mapNotNull null
            Item(o.getString("id"), hall, o.getString("text"), o.getLong("at"))
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    private fun write(c: Context, list: List<Item>) {
        val arr = JSONArray()
        for (i in list) arr.put(JSONObject().put("id", i.id).put("hall", i.hall.key).put("text", i.text).put("at", i.at))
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
        for (due in all(app).filter { it.at <= now && now - it.at < STALE_MS }) {
            val item = take(app, due.id) ?: continue
            if (!TalarNotifier.trySend(app, item.hall, item.text)) {
                add(app, item)
                if (notifyFailure) warn(app, item)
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

    /** پنجرهٔ «نوشتن متن ← تاریخ ← ساعت» و فهرست پیام‌های در صف. */
    fun show(act: Context, hall: TalarHall, initial: String) {
        val input = EditText(act).apply {
            hint = AppLang.t("متن پیام (مثلاً تبریک)", "Message text (e.g. a greeting)")
            setText(initial)
            maxLines = 5
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⏰ پیام زمان‌بندی‌شده", "⏰ Scheduled message"))
            .setView(input)
            .setPositiveButton(AppLang.t("انتخاب زمان", "Pick time")) { _, _ ->
                val text = input.text.toString().trim().take(1000)
                if (text.isNotEmpty()) pickTime(act, hall, text)
            }
            .setNeutralButton(AppLang.t("در صف", "Queued")) { _, _ -> showQueue(act, hall) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }

    private fun pickTime(act: Context, hall: TalarHall, text: String) {
        val cal = Calendar.getInstance()
        DatePickerDialog(act, { _, y, mo, d ->
            TimePickerDialog(act, { _, h, mi ->
                cal.set(y, mo, d, h, mi, 0)
                if (cal.timeInMillis <= System.currentTimeMillis()) {
                    Toast.makeText(act, AppLang.t("زمان باید در آینده باشد.", "The time must be in the future."), Toast.LENGTH_LONG).show()
                } else {
                    val item = Item(UUID.randomUUID().toString(), hall, text, cal.timeInMillis)
                    add(act, item)
                    arm(act.applicationContext, item)
                    Toast.makeText(act, AppLang.t("زمان‌بندی شد: ", "Scheduled: ") + stamp(item.at), Toast.LENGTH_LONG).show()
                }
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun showQueue(act: Context, hall: TalarHall) {
        val list = all(act).filter { it.hall == hall }.sortedBy { it.at }
        if (list.isEmpty()) {
            Toast.makeText(act, AppLang.t("پیامی در صف نیست.", "Nothing queued."), Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("برای لغو، روی پیام بزنید", "Tap a message to cancel it"))
            .setItems(list.map { stamp(it.at) + " — " + it.text.take(40) }.toTypedArray()) { _, i ->
                take(act, list[i].id)
                Toast.makeText(act, AppLang.t("لغو شد.", "Cancelled."), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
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
