package com.example.persianfontkeyboard

import android.graphics.Color

data class SubtitleStyle(
    var fontSizeSp: Int = 32,
    var textColor: Int = Color.WHITE,
    var position: SubtitlePosition = SubtitlePosition.BOTTOM_CENTER,
    var effect: SubtitleEffect = SubtitleEffect.NONE,
    /** زیرنویس دوزبانه: اگر پر باشد، زیر هر خط، همان متن به این دبیره‌ی باستانی هم نشان داده می‌شود. */
    var secondScript: AncientScript? = null
)

enum class SubtitlePosition(val displayName: String, val assAlignment: Int) {
    TOP_LEFT("بالا - چپ", 7),
    TOP_CENTER("بالا - وسط", 8),
    TOP_RIGHT("بالا - راست", 9),
    MIDDLE_LEFT("وسط - چپ", 4),
    CENTER("وسط", 5),
    MIDDLE_RIGHT("وسط - راست", 6),
    BOTTOM_LEFT("پایین - چپ", 1),
    BOTTOM_CENTER("پایین - وسط", 2),
    BOTTOM_RIGHT("پایین - راست", 3)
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
