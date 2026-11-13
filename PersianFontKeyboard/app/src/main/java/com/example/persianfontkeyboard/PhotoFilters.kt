package com.example.persianfontkeyboard

import android.graphics.ColorMatrix

/**
 * فیلتر رنگی عکس: یک ماتریس رنگ ۴×۵ (دقیقاً ۲۰ عدد). همهٔ ماتریس‌ها ساخته و بررسی شده‌اند
 * (در نسخهٔ قبل چند ماتریس ۱۹ عنصر داشتند و هنگام انتخاب افکت برنامه کرش می‌کرد).
 */
class PhotoFilter(val id: String, val title: String, val values: FloatArray) {
    init {
        require(values.size == 20) { "ColorMatrix must have 20 values" }
    }

    fun toMatrix(): ColorMatrix = ColorMatrix(values.copyOf())
}

object PhotoFilters {
    val all: List<PhotoFilter> = listOf(
        PhotoFilter("none", AppLang.t("بدون افکت", "No effect"), floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("bw", AppLang.t("سیاه‌وسفید", "Black and white"), floatArrayOf(0.2126f, 0.7152f, 0.0722f, 0f, 0f, 0.2126f, 0.7152f, 0.0722f, 0f, 0f, 0.2126f, 0.7152f, 0.0722f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("sepia", AppLang.t("سپیا", "Sepia"), floatArrayOf(0.393f, 0.769f, 0.189f, 0f, 0f, 0.349f, 0.686f, 0.168f, 0f, 0f, 0.272f, 0.534f, 0.131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("warm", AppLang.t("گرم", "Warm"), floatArrayOf(1.12f, 0f, 0f, 0f, 0f, 0f, 1.02f, 0f, 0f, 0f, 0f, 0f, 0.86f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("cool", AppLang.t("سرد", "Cool"), floatArrayOf(0.88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1.15f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("contrast_hi", AppLang.t("کنتراست بالا", "High contrast"), floatArrayOf(1.4f, 0f, 0f, 0f, -51f, 0f, 1.4f, 0f, 0f, -51f, 0f, 0f, 1.4f, 0f, -51f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("contrast_lo", AppLang.t("کنتراست کم", "Low contrast"), floatArrayOf(0.7f, 0f, 0f, 0f, 38.25f, 0f, 0.7f, 0f, 0f, 38.25f, 0f, 0f, 0.7f, 0f, 38.25f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("vivid", AppLang.t("اشباع زیاد", "High saturation"), floatArrayOf(1.6299f, -0.5722f, -0.0578f, 0f, 0f, -0.1701f, 1.2278f, -0.0578f, 0f, 0f, -0.1701f, -0.5722f, 1.7422f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("muted", AppLang.t("اشباع کم", "Low saturation"), floatArrayOf(0.5669f, 0.3934f, 0.0397f, 0f, 0f, 0.1169f, 0.8434f, 0.0397f, 0f, 0f, 0.1169f, 0.3934f, 0.4897f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("nostalgia", AppLang.t("نوستالژی", "Nostalgia"), floatArrayOf(0.3679f, 0.4968f, 0.1221f, 0f, 43.5f, 0.2468f, 0.6099f, 0.1188f, 0f, 43.5f, 0.1665f, 0.3268f, 0.1882f, 0f, 43.5f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("cinematic", AppLang.t("سینمایی", "Cinematic"), floatArrayOf(1.1958f, 0.0827f, 0.009f, 0f, -16.4616f, 0.0276f, 1.1235f, 0.009f, 0f, -22.8336f, 0.0276f, 0.0827f, 1.1348f, 0f, -27.0816f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("matte", AppLang.t("مات", "Matte"), floatArrayOf(0.7231f, 0.088f, 0.0089f, 0f, 44.95f, 0.0261f, 0.785f, 0.0089f, 0f, 44.95f, 0.0261f, 0.088f, 0.7059f, 0f, 44.95f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("dramatic", AppLang.t("دراماتیک", "Dramatic"), floatArrayOf(1.7354f, -0.2593f, -0.0262f, 0f, -69.375f, -0.0771f, 1.5532f, -0.0262f, 0f, -69.375f, -0.0771f, -0.2593f, 1.7863f, 0f, -69.375f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("bright", AppLang.t("روشن", "Bright"), floatArrayOf(1f, 0f, 0f, 0f, 38f, 0f, 1f, 0f, 0f, 38f, 0f, 0f, 1f, 0f, 38f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("dark", AppLang.t("تیره", "Dark"), floatArrayOf(1f, 0f, 0f, 0f, -38f, 0f, 1f, 0f, 0f, -38f, 0f, 0f, 1f, 0f, -38f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("golden", AppLang.t("طلایی", "Golden"), floatArrayOf(1.4961f, -0.1931f, -0.0112f, 0f, 6f, -0.0664f, 1.1569f, -0.0112f, 0f, 6f, -0.0664f, -0.1931f, 0.7638f, 0f, 6f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("blue", AppLang.t("آبی", "Blue"), floatArrayOf(0.82f, 0f, 0f, 0f, 0f, 0f, 0.95f, 0f, 0f, 0f, 0f, 0f, 1.3f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("green", AppLang.t("سبز", "Green"), floatArrayOf(0.9f, 0f, 0f, 0f, 0f, 0f, 1.2f, 0f, 0f, 0f, 0f, 0f, 0.9f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("pink", AppLang.t("صورتی", "Pink"), floatArrayOf(1.15f, 0f, 0f, 0f, 0f, 0f, 0.9f, 0f, 0f, 0f, 0f, 0f, 1.1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("purple", AppLang.t("بنفش", "Purple"), floatArrayOf(1.1f, 0f, 0f, 0f, 0f, 0f, 0.82f, 0f, 0f, 0f, 0f, 0f, 1.22f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("red", AppLang.t("قرمز", "Red"), floatArrayOf(1.32f, 0f, 0f, 0f, 0f, 0f, 0.82f, 0f, 0f, 0f, 0f, 0f, 0.82f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("invert", AppLang.t("معکوس رنگ", "Invert colors"), floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("soft_gray", AppLang.t("خاکستری نرم", "Soft gray"), floatArrayOf(0.4051f, 0.5857f, 0.0591f, 0f, -6.375f, 0.1741f, 0.8167f, 0.0591f, 0f, -6.375f, 0.1741f, 0.5857f, 0.2901f, 0f, -6.375f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("portrait", AppLang.t("پرتره لطیف", "Soft portrait"), floatArrayOf(0.9674f, 0.0343f, 0.0032f, 0f, 15.875f, 0.0107f, 0.9458f, 0.0032f, 0f, 15.875f, 0.0107f, 0.0343f, 0.8516f, 0f, 15.875f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("vintage", AppLang.t("وینتیج", "Vintage"), floatArrayOf(0.6129f, 0.3384f, 0.0832f, 0f, 29.3f, 0.1536f, 0.7418f, 0.0739f, 0f, 29.3f, 0.1197f, 0.235f, 0.4976f, 0f, 29.3f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("fade", AppLang.t("فید", "Fade"), floatArrayOf(0.4491f, 0.1552f, 0.0157f, 0f, 96.45f, 0.0461f, 0.5582f, 0.0157f, 0f, 96.45f, 0.0461f, 0.1552f, 0.4187f, 0f, 96.45f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("polaroid", AppLang.t("پولاروید", "Polaroid"), floatArrayOf(1.21f, 0f, 0f, 0f, -4.025f, 0f, 1.1f, 0f, 0f, -2.75f, 0f, 0f, 0.99f, 0f, -1.475f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("paper", AppLang.t("کاغذی", "Paper"), floatArrayOf(0.5862f, 0.4471f, 0.0881f, 0f, 18f, 0.1848f, 0.8155f, 0.0826f, 0f, 18f, 0.1648f, 0.386f, 0.463f, 0f, 18f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("night", AppLang.t("شب", "Night"), floatArrayOf(0.72f, 0f, 0f, 0f, -22f, 0f, 0.82f, 0f, 0f, -22f, 0f, 0f, 1.2f, 0f, -22f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("sunset", AppLang.t("غروب", "Sunset"), floatArrayOf(1.4468f, -0.1359f, -0.0104f, 0f, 0f, -0.0531f, 1.0041f, -0.0104f, 0f, 0f, -0.0531f, -0.1359f, 0.8536f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("minimal", AppLang.t("مینیمال", "Minimal"), floatArrayOf(0.8096f, 0.2274f, 0.023f, 0f, 0.35f, 0.0676f, 0.9694f, 0.023f, 0f, 0.35f, 0.0676f, 0.2274f, 0.765f, 0f, 0.35f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("natural", AppLang.t("طبیعی", "Natural"), floatArrayOf(1.1602f, -0.091f, -0.0092f, 0f, -7.65f, -0.027f, 1.0962f, -0.0092f, 0f, -7.65f, -0.027f, -0.091f, 1.178f, 0f, -7.65f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("duo_blue", AppLang.t("دوتُن آبی", "Blue duotone"), floatArrayOf(0.0744f, 0.2503f, 0.0253f, 0f, 0f, 0.1488f, 0.5006f, 0.0505f, 0f, 0f, 0.2658f, 0.894f, 0.0902f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("duo_pink", AppLang.t("دوتُن صورتی", "Pink duotone"), floatArrayOf(0.2658f, 0.894f, 0.0902f, 0f, 0f, 0.1169f, 0.3934f, 0.0397f, 0f, 0f, 0.1913f, 0.6437f, 0.065f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("duo_green", AppLang.t("دوتُن سبز", "Green duotone"), floatArrayOf(0.1063f, 0.3576f, 0.0361f, 0f, 0f, 0.2445f, 0.8225f, 0.083f, 0f, 0f, 0.1276f, 0.4291f, 0.0433f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("cyanotype", AppLang.t("سیانوتایپ", "Cyanotype"), floatArrayOf(0.034f, 0.1144f, 0.0116f, 0f, -7.65f, 0.1701f, 0.5722f, 0.0578f, 0f, -38.25f, 0.3061f, 1.0299f, 0.104f, 0f, -43.85f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("swap_rb", AppLang.t("مادون‌قرمز", "Infrared"), floatArrayOf(0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("swap_gb", AppLang.t("جابه‌جایی سبز و آبی", "Green-blue swap"), floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("bw_hard", AppLang.t("سیاه‌وسفید سخت", "Hard black and white"), floatArrayOf(0.4252f, 1.4304f, 0.1444f, 0f, -127.5f, 0.4252f, 1.4304f, 0.1444f, 0f, -127.5f, 0.4252f, 1.4304f, 0.1444f, 0f, -127.5f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("bw_fade", AppLang.t("سیاه‌وسفید فید", "Faded black and white"), floatArrayOf(0.1701f, 0.5722f, 0.0578f, 0f, 55.5f, 0.1701f, 0.5722f, 0.0578f, 0f, 55.5f, 0.1701f, 0.5722f, 0.0578f, 0f, 55.5f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("cross", AppLang.t("کراس‌پراسس", "Cross process"), floatArrayOf(1.4f, 0f, 0f, 0f, -26.5f, 0f, 1.12f, 0f, 0f, -15.3f, 0f, 0f, 0.896f, 0f, 12.7f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("lomo", AppLang.t("لومو", "Lomo"), floatArrayOf(1.7949f, -0.3905f, -0.0394f, 0f, -40.1625f, -0.1106f, 1.4481f, -0.0375f, 0f, -38.25f, -0.1017f, -0.3422f, 1.6399f, 0f, -35.19f, 0f, 0f, 0f, 1f, 0f)),
        PhotoFilter("sky", AppLang.t("آسمانی", "Sky"), floatArrayOf(0.9709f, -0.0744f, -0.0085f, 0f, 8f, -0.0191f, 1.0696f, -0.0085f, 0f, 8f, -0.0191f, -0.0744f, 1.2895f, 0f, 8f, 0f, 0f, 0f, 1f, 0f))
    )

    fun byId(id: String?): PhotoFilter = all.firstOrNull { it.id == id } ?: all[0]

    /** روشنایی (-۱۰۰..۱۰۰)، کنتراست و اشباع (درصد) و گرمی رنگ (-۱۰۰..۱۰۰) را به یک ماتریس تبدیل می‌کند. */
    fun adjustments(brightness: Int, contrast: Int, saturation: Int, warmth: Int): ColorMatrix {
        val m = ColorMatrix()
        m.setSaturation(saturation.coerceIn(0, 300) / 100f)
        val c = contrast.coerceIn(30, 220) / 100f
        val offset = (-0.5f * c + 0.5f) * 255f + brightness.coerceIn(-100, 100) * 1.6f
        val w = warmth.coerceIn(-100, 100) / 100f
        val r = 1f + 0.18f * w
        val b = 1f - 0.18f * w
        m.postConcat(ColorMatrix(floatArrayOf(
            c * r, 0f, 0f, 0f, offset,
            0f, c, 0f, 0f, offset,
            0f, 0f, c * b, 0f, offset,
            0f, 0f, 0f, 1f, 0f
        )))
        return m
    }
}
