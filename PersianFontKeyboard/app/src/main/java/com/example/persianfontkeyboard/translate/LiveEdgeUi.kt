package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.TehranTime

/** متن و مقدارهای انتخابیِ تنظیمات «تأخیر عمدی + FFmpeg جدا»؛ هم صفحهٔ تنظیمات و هم پنجرهٔ داخل پلیر از همین استفاده می‌کنند. */
object LiveEdgeUi {
    val syncChoicesMs = listOf(-5000, -3000, -2000, -1000, -500, 0, 500, 1000, 2000, 3000, 5000)

    private fun n(i: Int): String = if (AppLang.isEnglish) i.toString() else TehranTime.faDigits(i.toString())

    fun delayValues(): List<Int> = listOf(LiveEdgeDelay.AUTO) + LiveEdgeDelay.FIXED_CHOICES

    fun delayLabels(): List<String> = delayValues().map {
        if (it == LiveEdgeDelay.AUTO) AppLang.t("خودکار (زیرنویس ۱۵ تا ۳۰ ثانیه، دوبله ۳۰ تا ۹۰ ثانیه)", "Auto (subtitles 15–30 s, dubbing 30–90 s)")
        else AppLang.t("${n(it)} ثانیه", "$it seconds")
    }

    fun delayIndex(v: Int): Int = delayValues().indexOf(v).let { if (it < 0) 0 else it }

    fun qualityLabels(): List<String> = listOf(
        AppLang.t("خودکار (بر پایهٔ سرعت اینترنت؛ با اینترنت سیم‌کارت کمترین)", "Auto (by your internet speed; lowest on mobile data)"),
        AppLang.t("کمترین (مصرف اینترنت کم‌تر)", "Lowest (least data)"),
        AppLang.t("متوسط", "Medium"),
        AppLang.t("بیشترین", "Highest")
    )

    fun syncLabels(): List<String> = syncChoicesMs.map {
        when {
            it == 0 -> AppLang.t("بدون جابه‌جایی", "No shift")
            it > 0 -> AppLang.t("${n(it / 100 / 10)}٫${n(it / 100 % 10)} ثانیه دیرتر", "${it / 1000.0} s later")
            else -> AppLang.t("${n(-it / 100 / 10)}٫${n(-it / 100 % 10)} ثانیه زودتر", "${-it / 1000.0} s earlier")
        }
    }

    fun syncIndex(ms: Int): Int = syncChoicesMs.indexOfFirst { it >= ms }.let { if (it < 0) syncChoicesMs.lastIndex else it }
}
