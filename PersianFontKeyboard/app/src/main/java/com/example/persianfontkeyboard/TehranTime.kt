package com.example.persianfontkeyboard

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * نمایش زمان به «وقت تهران» و «تاریخ هجری شمسی».
 *
 * منطقهٔ زمانی Asia/Tehran از پایگاه‌دادهٔ خود اندروید خوانده می‌شود؛ بنابراین
 * ساعت تابستانی سال‌های قبل از ۱۴۰۱ هم درست حساب می‌شود، نه فقط +۰۳:۳۰ ثابت.
 */
object TehranTime {

    private val TEHRAN: TimeZone get() = TimeZone.getTimeZone("Asia/Tehran")

    private val MONTHS = arrayOf(
        AppLang.t("فروردین", "Farvardin"), AppLang.t("اردیبهشت", "Ordibehesht"), AppLang.t("خرداد", "Khordad"), AppLang.t("تیر", "Tir"), AppLang.t("مرداد", "Mordad"), AppLang.t("شهریور", "Shahrivar"),
        AppLang.t("مهر", "Mehr"), AppLang.t("آبان", "Aban"), AppLang.t("آذر", "Azar"), AppLang.t("دی", "Dey"), AppLang.t("بهمن", "Bahman"), AppLang.t("اسفند", "Esfand")
    )

    // Calendar.SUNDAY = 1 … Calendar.SATURDAY = 7
    private val WEEKDAYS = arrayOf(
        AppLang.t("یکشنبه", "Sunday"), AppLang.t("دوشنبه", "Monday"), AppLang.t("سه‌شنبه", "Tuesday"), AppLang.t("چهارشنبه", "Wednesday"), AppLang.t("پنجشنبه", "Thursday"), AppLang.t("جمعه", "Friday"), AppLang.t("شنبه", "Saturday")
    )

    /** تبدیل ارقام لاتین به ارقام فارسی. */
    fun faDigits(s: String): String {
        // در حالت انگلیسی ارقام لاتین می‌مانند
        if (AppLang.isEnglish) return s
        val sb = StringBuilder(s.length)
        for (ch in s) sb.append(if (ch in '0'..'9') ('۰' + (ch - '0')) else ch)
        return sb.toString()
    }

    /** تاریخ میلادی ← شمسی؛ خروجی (سال، ماه ۱..۱۲، روز). */
    fun gregorianToJalali(gy: Int, gm: Int, gd: Int): Triple<Int, Int, Int> {
        val gdm = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
        val gy2 = if (gm > 2) gy + 1 else gy
        var days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + gdm[gm - 1]
        var jy = -1595 + 33 * (days / 12053)
        days %= 12053
        jy += 4 * (days / 1461)
        days %= 1461
        if (days > 365) {
            jy += (days - 1) / 365
            days = (days - 1) % 365
        }
        val jm: Int
        val jd: Int
        if (days < 186) {
            jm = 1 + days / 31
            jd = 1 + days % 31
        } else {
            jm = 7 + (days - 186) / 30
            jd = 1 + (days - 186) % 30
        }
        return Triple(jy, jm, jd)
    }

    private fun calendarOf(millis: Long): Calendar =
        Calendar.getInstance(TEHRAN, Locale.US).apply { timeInMillis = millis }

    /** فقط تاریخ شمسی؛ مثال: ۱۴۰۵/۰۷/۲۵ */
    fun jalaliDate(millis: Long): String {
        val c = calendarOf(millis)
        val (y, m, d) = gregorianToJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        return faDigits(String.format(Locale.US, "%04d/%02d/%02d", y, m, d))
    }

    /** فقط ساعت به وقت تهران؛ مثال: ۱۴:۳۰ */
    fun time(millis: Long): String {
        val c = calendarOf(millis)
        return faDigits(String.format(Locale.US, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)))
    }

    /** تاریخ و ساعت کامل؛ مثال: شنبه ۲۵ مهر ۱۴۰۵ — ساعت ۱۴:۳۰ (وقت تهران) */
    fun full(millis: Long): String {
        if (millis <= 0L) return AppLang.t("نامشخص", "Unknown")
        val c = calendarOf(millis)
        val (y, m, d) = gregorianToJalali(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        val weekday = WEEKDAYS[c.get(Calendar.DAY_OF_WEEK) - 1]
        return faDigits("$weekday $d ${MONTHS[m - 1]} $y") + AppLang.t(" — ساعت ", " — time ") + time(millis) + AppLang.t(" (وقت تهران)", " (Tehran time)")
    }

    /** نسخهٔ کوتاه؛ مثال: ۱۴۰۵/۰۷/۲۵ - ۱۴:۳۰ */
    fun short(millis: Long): String =
        if (millis <= 0L) AppLang.t("نامشخص", "Unknown") else "${jalaliDate(millis)} - ${time(millis)}"
}
