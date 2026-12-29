package com.example.persianfontkeyboard.assistant

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock

/** «ساعت ۹ یادم بنداز زنگ بزنم»: زنگ در برنامهٔ ساعت گوشی تنظیم می‌شود. */
object QuickReminder {
    class Alarm(val hour: Int, val minute: Int, val message: String)

    private const val TRIGGER = "(?:یادم (?:بنداز|بینداز)|یادآوری کن|(?:زنگ|آلارم|هشدار) (?:بذار|بزار|بگذار))"
    private val ASK = Regex(
        "^(?:لطفا )?(?:$TRIGGER(?: که)? )?(?:برای )?ساعت (\\d{1,2})(?:(?::| و )(\\d{1,2}|نیم|ربع)(?: دقیقه)?)?" +
            "(?: (صبح|ظهر|بعد از ظهر|عصر|شب))?(?: $TRIGGER)?(?: که)?(?: (.+))?$")

    fun parse(text: String): Alarm? {
        val plain = QuickCalc.digits(text).trimEnd('.', '!', ' ')
        if (!Regex(TRIGGER).containsMatchIn(plain)) return null
        val (h, m, part, message) = ASK.find(plain)?.destructured ?: return null
        var hour = h.toInt()
        val minute = when (m) { "" -> 0; "نیم" -> 30; "ربع" -> 15; else -> m.toInt() }
        when (part) {
            "عصر", "بعد از ظهر" -> if (hour < 12) hour += 12
            "شب" -> if (hour == 12) hour = 0 else if (hour in 5..11) hour += 12
            "ظهر" -> if (hour in 1..4) hour += 12
            "صبح" -> if (hour == 12) hour = 0
        }
        return if (hour in 0..23 && minute in 0..59) Alarm(hour, minute, message.ifBlank { "یادآوری" }) else null
    }

    /** null یعنی متن درخواست یادآوری نیست. پنجرهٔ ساعت باز می‌شود تا کاربر تأیید کند. */
    fun run(context: Context, text: String): String? {
        val a = parse(text) ?: return null
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, a.hour).putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
            .putExtra(AlarmClock.EXTRA_MESSAGE, a.message)
        return runCatching {
            context.startActivity(intent)
            "زنگ ساعت %d:%02d را در برنامهٔ ساعت باز کردم: «%s»".format(a.hour, a.minute, a.message)
        }.getOrDefault("برنامهٔ ساعتی برای تنظیم زنگ پیدا نشد")
    }
}
