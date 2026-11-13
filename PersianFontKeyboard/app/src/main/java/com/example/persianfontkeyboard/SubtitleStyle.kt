package com.example.persianfontkeyboard

import android.graphics.Color

data class SubtitleStyle(
    var fontSizeSp: Int = 32,
    var textColor: Int = Color.WHITE,
    var position: SubtitlePosition = SubtitlePosition.BOTTOM_CENTER,
    var effect: SubtitleEffect = SubtitleEffect.NONE,
    /** زیرنویس دوزبانه: اگر پر باشد، زیر هر خط، همان متن به این دبیره‌ی باستانی هم نشان داده می‌شود. */
    var secondScript: AncientScript? = null,
    /** ضخیم‌کردن متن */
    var bold: Boolean = false,
    /** رنگ و ضخامت حاشیهٔ دور حروف (ضخامت ۰ تا ۱۰) */
    var outlineColor: Int = Color.BLACK,
    var outlineSize: Int = 3,
    /** اندازهٔ سایه (۰ تا ۸) */
    var shadowSize: Int = 1,
    /** پس‌زمینهٔ جعبه‌ای پشت متن (با رنگ و شفافیت دلخواه) */
    var boxEnabled: Boolean = false,
    var boxColor: Int = Color.argb(170, 0, 0, 0),
    /** فاصلهٔ متن از لبهٔ بالا/پایین به‌صورت درصد ارتفاع فیلم (۰ تا ۳۰) */
    var marginPercent: Int = 6
)

enum class SubtitlePosition(val displayName: String, val assAlignment: Int) {
    TOP_LEFT(AppLang.t("بالا - چپ", "Top - left"), 7),
    TOP_CENTER(AppLang.t("بالا - وسط", "Top - center"), 8),
    TOP_RIGHT(AppLang.t("بالا - راست", "Top - right"), 9),
    MIDDLE_LEFT(AppLang.t("وسط - چپ", "Middle - left"), 4),
    CENTER(AppLang.t("وسط", "Middle"), 5),
    MIDDLE_RIGHT(AppLang.t("وسط - راست", "Middle - right"), 6),
    BOTTOM_LEFT(AppLang.t("پایین - چپ", "Bottom - left"), 1),
    BOTTOM_CENTER(AppLang.t("پایین - وسط", "Bottom - center"), 2),
    BOTTOM_RIGHT(AppLang.t("پایین - راست", "Bottom - right"), 3)
}

object PersianDigits {
    private const val PERSIAN = "۰۱۲۳۴۵۶۷۸۹"
    fun toPersian(value: String): String = value.map { c ->
        if (c in '0'..'9') PERSIAN[c - '0'] else c
    }.joinToString("")
}

fun Int.toAssColor(): String {
    val a = 255 - Color.alpha(this)
    return String.format(java.util.Locale.US, "&H%02X%02X%02X%02X", a, Color.blue(this), Color.green(this), Color.red(this))
}
