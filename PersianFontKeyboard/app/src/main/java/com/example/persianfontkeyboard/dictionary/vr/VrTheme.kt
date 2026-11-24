package com.example.persianfontkeyboard.dictionary.vr

import kotlin.math.floor
import kotlin.math.sin

/** مولفهٔ i (۰=قرمز، ۱=سبز، ۲=آبی) از رنگ ۰xRRGGBB در بازهٔ ۰..۱. */
internal fun rgbF(c: Int, i: Int): Float = ((c shr (16 - 8 * i)) and 0xFF) / 255f

/** سبک بافت دیوار. */
enum class VrWallStyle { BRICK, MARBLE, ROCK, SAND, ASHLAR }

/** سقف: چوبی، یا آسمان (شب ستاره‌ای / روز). */
enum class VrCeiling { WOOD, SKY }

/** نوع ذره‌های شناور در فضای تالار. */
enum class VrParticleKind { DUST, FIREFLY, STAR, PETAL, CRYSTAL }

/**
 * «تم» تالار VR: رنگ و بافت دیوار، نور، مه، سقف، فرش، پرچم‌ها، ذره‌های شناور و رنگ لوح و کارت.
 * همهٔ رنگ‌ها ۰xRRGGBB هستند (بدون آلفا؛ آلفا هنگام نقاشی اضافه می‌شود).
 * چیدمان تالار (لوح‌ها، ستون‌ها، دایره‌های کف) در همهٔ تم‌ها یکی است؛ فقط ظاهر و فضا عوض می‌شود.
 */
enum class VrTheme(
    val key: String,
    val titleFa: String, val titleEn: String,
    val descFa: String, val descEn: String,
    // دیوار و چوب
    val wallStyle: VrWallStyle, val wall: Int, val joint: Int, val vein: Int, val wood: Int,
    // نور و مه
    val ambient: Int, val lightColor: Int, val lightGain: Float, val fog: Int, val fogDist: Float,
    val flameCore: Int, val flame: Int,
    // سقف
    val ceiling: VrCeiling, val skyTop: Int, val skyBottom: Int,
    // تزئینات
    val columnSegments: Int, val carpet: Int, val carpetTrim: Int, val banner: Int, val bannerTrim: Int,
    // ذره‌ها و بلور
    val particle: VrParticleKind, val particleColor: Int, val particleCount: Int, val orb: Int,
    // لوح و کارت
    val slabTop: Int, val slabBottom: Int, val slabInk: Int, val slabEmboss: Int, val slabAccent: Int, val accent: Int,
    val cardTop: Int, val cardBottom: Int, val cardOriginal: Int, val cardSecondary: Int, val cardMuted: Int
) {
    CLASSIC(
        "classic", "کتابخانهٔ باستانی", "Ancient library",
        "سنگ گرم، مشعل‌های نارنجی و فرش سرخ؛ همان تالار همیشگی.",
        "Warm stone, orange torches and a crimson carpet; the classic hall.",
        VrWallStyle.BRICK, 0xB8A27E, 0x6F5E44, 0x000000, 0x624228,
        0x2B2421, 0xFFA357, 1.7f, 0x0D0908, 34f,
        0xFFF3C0, 0xFFA83C,
        VrCeiling.WOOD, 0x000000, 0x000000,
        14, 0x6B1214, 0xC79933, 0x7A1A1E, 0xC79933,
        VrParticleKind.DUST, 0xFFD9A0, 50, 0xFFC44D,
        0xB9A07A, 0x8C744F, 0x2A1B10, 0xFFFFFF, 0x402818, 0xC9A24B,
        0x271B12, 0x140D08, 0xFFE9B0, 0xD7C7A6, 0x9E8F72
    ),
    MARBLE(
        "marble", "کاخ مرمرین", "Marble palace",
        "مرمر روشن با رگه‌های آبی، فرش شاهانه و گرد و غبار زرین.",
        "Pale marble with blue veins, a royal carpet and drifting gold dust.",
        VrWallStyle.MARBLE, 0xE9E5DC, 0xB8B2A6, 0x8A94A8, 0x8B6B45,
        0x4D4D57, 0xFFEDCC, 1.5f, 0x1C2030, 40f,
        0xFFF6DC, 0xFFD27A,
        VrCeiling.WOOD, 0x000000, 0x000000,
        24, 0x1F3A7A, 0xD9B755, 0x1F3A7A, 0xD9B755,
        VrParticleKind.DUST, 0xFFE7A8, 60, 0x7FB5FF,
        0xEFEBE2, 0xD2CDC0, 0x1B2A4B, 0xFFFFFF, 0x6B7DA8, 0xC9A24B,
        0x1B2540, 0x0E1426, 0xFFF2C9, 0xC9D3EA, 0x8E9AB8
    ),
    NIGHT(
        "night", "معبد شب‌ستاره", "Starry night temple",
        "سقف باز با آسمان پرستاره، فانوس‌های آبی و فرش نیلی.",
        "An open roof under a starry sky, blue lanterns and an indigo carpet.",
        VrWallStyle.BRICK, 0x3A4560, 0x1B2133, 0x000000, 0x2B2F45,
        0x121729, 0x8CBFFF, 1.9f, 0x050816, 30f,
        0xE4F1FF, 0x7FB2FF,
        VrCeiling.SKY, 0x040A24, 0x0E1B48,
        8, 0x2A2F78, 0xB8C4FF, 0x2B3A8C, 0xB8C4FF,
        VrParticleKind.STAR, 0xDCE8FF, 70, 0x9AD0FF,
        0x4A5675, 0x333C57, 0xEAF0FF, 0x000000, 0x9AB0E8, 0xB8C4FF,
        0x0F1530, 0x070A1B, 0xE4EEFF, 0xB5C4E6, 0x7D8AAD
    ),
    CRYSTAL(
        "crystal", "غار بلورین", "Crystal cave",
        "سنگ بنفش، رگه‌های بلورین، نور سرخابی و جرقه‌های شناور.",
        "Violet rock, crystal veins, magenta light and floating sparkles.",
        VrWallStyle.ROCK, 0x3A2A52, 0x1B1230, 0xC57CFF, 0x3B2A4E,
        0x1C122B, 0xD973FF, 1.8f, 0x0A0514, 28f,
        0xFFEBFF, 0xE08CFF,
        VrCeiling.SKY, 0x120826, 0x2A1050,
        6, 0x0F6B73, 0xE08CFF, 0x6B1F8C, 0x7FFFE6,
        VrParticleKind.CRYSTAL, 0xB9F2FF, 50, 0xFF7AE0,
        0x5B4180, 0x3D2A5C, 0xF4EAFF, 0x000000, 0xC57CFF, 0x7FFFE6,
        0x241338, 0x120A20, 0xF6E8FF, 0xD3BEEA, 0x9C86B5
    ),
    GARDEN(
        "garden", "باغ‌تالار بهاری", "Spring garden hall",
        "روز روشن و آسمان آبی، فرش سبز و گلبرگ‌های در حال ریزش.",
        "Bright daylight, a blue sky, a green carpet and falling petals.",
        VrWallStyle.SAND, 0xD6C49A, 0x9C8A62, 0x7F9A55, 0x7A5A36,
        0x6B705C, 0xFFF2CC, 1.2f, 0xBFD8E8, 46f,
        0xFFFBE8, 0xFFE9A0,
        VrCeiling.SKY, 0x6FB4F0, 0xCFE9FF,
        14, 0x2E6B3A, 0xE8D27A, 0xC24A74, 0xF2E3A0,
        VrParticleKind.PETAL, 0xFFB7D0, 40, 0xFF9ACB,
        0xDCCFA4, 0xB8A878, 0x2A3A1F, 0xFFFFFF, 0x6B8A4A, 0xB8923A,
        0x1F2D1B, 0x0F170D, 0xFFF3C4, 0xD3E2B8, 0x9DB07F
    ),
    PERSEPOLIS(
        "persepolis", "تالار تخت جمشید", "Persepolis hall",
        "سنگ خاکستری‌کاهی، ستون‌های بلند با سرستون گاو، قرص بالدار بر دیوار و ردیف سربازان نقش‌برجسته.",
        "Grey-buff stone, tall columns with bull capitals, a winged disc on the wall and a relief procession of soldiers.",
        VrWallStyle.ASHLAR, 0xB9AF9C, 0x6F6757, 0x756D5E, 0x6B4A2F,
        0x3A352D, 0xFFD9A3, 1.6f, 0x14110D, 36f,
        0xFFF1C8, 0xFFB347,
        VrCeiling.WOOD, 0x000000, 0x000000,
        20, 0x2A3F85, 0xD4AF37, 0x5B2A86, 0xD4AF37,
        VrParticleKind.DUST, 0xFFE2A0, 56, 0xE6C15A,
        0xBDB19A, 0x93896F, 0x2A241A, 0xFFFFFF, 0x6B5E44, 0xD4AF37,
        0x2A2418, 0x15110B, 0xFFEFC2, 0xD8CBA8, 0xA09474
    );

    val title: String get() = com.example.persianfontkeyboard.AppLang.t(titleFa, titleEn)
    val description: String get() = com.example.persianfontkeyboard.AppLang.t(descFa, descEn)

    /** تم بعدی در چرخه (برای بلور تم داخل تالار). */
    fun next(): VrTheme {
        val all = values()
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        fun fromKey(key: String?): VrTheme = values().firstOrNull { it.key == key } ?: CLASSIC
    }
}

/** ذره‌های شناور تالار؛ موقعیت و شفافیت هر ذره فقط تابعی از شمارهٔ ذره و زمان است (بدون حافظه، قابل آزمون). */
internal object VrParticles {
    const val FLOATS = 5          // x, y, z, اندازه، شفافیت
    const val MAX = 96

    private const val TWO_PI = 6.2831853f

    internal fun hash(i: Int, k: Int): Float {
        var x = i * 374761393 + k * 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return (x and 0xFFFF) / 65535f
    }

    private fun fract(v: Float): Float = v - floor(v)

    private fun edge(k: Float, w: Float): Float = minOf(1f, k / w, (1f - k) / w).coerceAtLeast(0f)

    fun fill(kind: VrParticleKind, count: Int, t: Float, out: FloatArray) {
        val n = minOf(count, MAX, out.size / FLOATS)
        for (i in 0 until n) {
            val h1 = hash(i, 1); val h2 = hash(i, 2); val h3 = hash(i, 3); val h4 = hash(i, 4)
            var x = 0f; var y = 0f; var z = 0f; var size = 0f; var alpha = 0f
            when (kind) {
                VrParticleKind.DUST -> {
                    x = (h1 * 2f - 1f) * 7f + 0.5f * sin(t * 0.15f + h4 * TWO_PI)
                    y = 0.4f + h2 * 5f + 0.25f * sin(t * 0.4f + h3 * TWO_PI)
                    z = (h3 * 2f - 1f) * 12.5f + 0.5f * kotlin.math.cos(t * 0.13f + h1 * TWO_PI)
                    size = 0.08f + 0.08f * h4
                    alpha = 0.25f + 0.25f * (0.5f + 0.5f * sin(t * (0.6f + h2) + h1 * TWO_PI))
                }
                VrParticleKind.FIREFLY -> {
                    val rad = 0.6f + h4
                    val a = t * (0.3f + 0.3f * h1) + h3 * TWO_PI
                    x = (h1 * 2f - 1f) * 6.5f + kotlin.math.cos(a) * rad
                    z = (h2 * 2f - 1f) * 12f + sin(a) * rad
                    y = 0.5f + h2 * 2.2f + 0.3f * sin(t * 0.9f + h1 * TWO_PI)
                    size = 0.12f + 0.1f * h4
                    val blink = 0.5f + 0.5f * sin(t * (1.2f + h2) + h3 * TWO_PI)
                    alpha = 0.15f + 0.85f * blink * blink
                }
                VrParticleKind.STAR -> {
                    x = (h1 * 2f - 1f) * 7.6f
                    z = (h2 * 2f - 1f) * 13.4f
                    y = VrHallLayout.HEIGHT - 0.08f
                    size = 0.12f + 0.22f * h3 * h3
                    alpha = 0.3f + 0.7f * (0.5f + 0.5f * sin(t * (0.8f + 2f * h4) + h1 * TWO_PI))
                }
                VrParticleKind.PETAL -> {
                    val fall = fract(t * (0.04f + 0.03f * h4) + h3)
                    y = (VrHallLayout.HEIGHT - 0.2f) - fall * (VrHallLayout.HEIGHT - 0.3f)
                    x = (h1 * 2f - 1f) * 6.5f + 0.9f * sin(t * 0.5f + h2 * TWO_PI + fall * 6f)
                    z = (h2 * 2f - 1f) * 12f + 0.6f * kotlin.math.cos(t * 0.4f + h1 * TWO_PI)
                    size = 0.1f + 0.06f * h4
                    alpha = 0.8f * edge(fall, 0.1f)
                }
                VrParticleKind.CRYSTAL -> {
                    val rise = fract(t * (0.03f + 0.03f * h4) + h3)
                    y = 0.2f + rise * 4.8f
                    x = (h1 * 2f - 1f) * 7f + 0.3f * sin(t * 0.7f + h2 * TWO_PI)
                    z = (h2 * 2f - 1f) * 12.5f
                    size = 0.08f + 0.14f * (0.5f + 0.5f * sin(t * 2f + h2 * TWO_PI))
                    alpha = 0.7f * edge(rise, 0.16f)
                }
            }
            val o = i * FLOATS
            out[o] = x; out[o + 1] = y; out[o + 2] = z; out[o + 3] = size; out[o + 4] = alpha.coerceIn(0f, 1f)
        }
    }
}
