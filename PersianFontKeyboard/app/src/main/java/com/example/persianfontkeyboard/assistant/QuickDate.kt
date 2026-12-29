package com.example.persianfontkeyboard.assistant

import android.icu.text.SimpleDateFormat
import android.icu.util.Calendar
import android.icu.util.ULocale

/** «۱۵ مهر چند شنبه است؟» و تبدیل شمسی، میلادی و قمری؛ بدون اینترنت. */
object QuickDate {
    private val ASK = Regex("""^(?:تاریخ )?(\d{1,2}) ([^\d؟?]+?)(?: ماه)?(?: (\d{4}))? (?:به (?:تاریخ )?(شمسی|میلادی|قمری)(?: .*)?|چه ?روزی.*|چند ?شنبه.*)$""")

    private val CALENDARS = mapOf("شمسی" to "persian", "میلادی" to "gregorian", "قمری" to "islamic-civil")

    private fun names(vararg n: String) = n.mapIndexed { i, s -> s.split('/').map { it to i } }.flatten().toMap()

    private val MONTHS = listOf(
        "persian" to names("فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور", "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"),
        "gregorian" to names("ژانویه", "فوریه", "مارس", "آوریل/آپریل", "مه/می", "ژوئن/جون", "ژوئیه/جولای", "اوت/آگوست",
            "سپتامبر", "اکتبر", "نوامبر", "دسامبر"),
        "islamic-civil" to names("محرم", "صفر", "ربیعالاول", "ربیعالثانی", "جمادیالاول", "جمادیالثانی", "رجب", "شعبان",
            "رمضان", "شوال", "ذیالقعده", "ذیالحجه"),
    )

    fun answer(text: String): String? {
        val plain = QuickCalc.digits(text).replace('\u200C', ' ').trimEnd('؟', '?', '.', ' ')
        if (plain.length > 80) return null
        val (day, name, year, target) = ASK.find(plain)?.destructured ?: return null
        val month = name.replace(" ", "")
        val (source, months) = MONTHS.firstOrNull { month in it.second } ?: return null
        fun calendar(type: String) = Calendar.getInstance(ULocale("fa_IR@calendar=$type"))
        val date = calendar(source)
        val y = year.toIntOrNull() ?: date.get(Calendar.YEAR)
        date.clear()
        date.set(y, months.getValue(month), 1, 12, 0)
        if (day.toInt() !in 1..date.getActualMaximum(Calendar.DAY_OF_MONTH)) return "این ماه چنین روزی ندارد"
        date.set(Calendar.DAY_OF_MONTH, day.toInt())
        val type = CALENDARS[target] ?: source
        val out = SimpleDateFormat("EEEE d MMMM y", ULocale("fa_IR@calendar=$type")).format(date.time)
        val note = if (type == "islamic-civil" || source == "islamic-civil") "\n(تاریخ قمری ممکن است یک روز با تقویم رسمی فرق داشته باشد)" else ""
        return out + note
    }
}
