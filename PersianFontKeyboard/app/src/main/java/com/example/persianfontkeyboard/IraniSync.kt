package com.example.persianfontkeyboard

import android.content.Context

/**
 * «دبیره ایرانی (سینک)» = حالت دیجیتالی هفت‌قطعه‌ای (seven segments) دبیره ایرانی.
 *
 * نشانه‌های این حالت در فونت پایهٔ برنامه (irani_dAbirI.ttf) روی بلوک «Georgian Supplement»
 * (U+2D00 تا U+2D27) ساخته شده‌اند و ارقامش همان ارقام دیجیتالی U+2000 تا U+2009 است.
 *
 * تبدیل: متن فارسی/لاتین ابتدا با [IraniDabireh.convert] به دبیره ایرانی می‌رود و سپس هر کاراکتر آن
 * با جدول [MAP] به نشانهٔ سینک برگردانده می‌شود (پس قواعد تبدیل فقط یک‌جا نگه داشته می‌شوند).
 * سینک حروف کمتری از دبیره ایرانی دارد؛ پس چند کاراکتر ایرانی روی یک نشانهٔ سینک می‌نشینند.
 */
object IraniSync {

    private const val A = 0x2D00      // ɑ a ā آ ا َ أ
    private const val B = 0x2D01
    private const val G = 0x2D02
    private const val D = 0x2D03
    private const val I = 0x2D04      // i e ē ī ایـ یـ إ ِ
    private const val V = 0x2D05      // v w و
    private const val Z = 0x2D06      // ذ ز ض ظ
    private const val T = 0x2D07      // ت ط
    private const val U = 0x2D08      // u ū o ō اُ او ُ
    private const val K = 0x2D09
    private const val L = 0x2D0A
    private const val M = 0x2D0B
    private const val N = 0x2D0C
    private const val HAMZA = 0x2D0D  // ' ئ ء
    private const val P = 0x2D0E
    private const val ZH = 0x2D0F
    private const val R = 0x2D10
    private const val S = 0x2D11      // ص ث س
    private const val F = 0x2D14
    private const val KH = 0x2D15
    private const val GH = 0x2D16
    private const val Q = 0x2D17
    private const val SH = 0x2D18
    private const val CH = 0x2D19
    private const val J = 0x2D1B
    private const val H = 0x2D24      // ح ه
    private const val Y = 0x2D27

    /** کلید کاراکتر دبیره ایرانی (همان کلیدهای [IraniDabireh.entries]) ← نشانه(های) سینک. */
    private val MAP: Map<String, IntArray> = HashMap<String, IntArray>().apply {
        fun m(cp: Int, vararg keys: String) { for (k in keys) put(k, intArrayOf(cp)) }
        m(A, "A", "a", "Q", "@", "\u0131")   // ı (آ کوتاه) همان آ
        m(B, "b")
        m(G, "g", "G")
        m(D, "d")
        m(I, "I", "i", "F", "W", "X", "\\", "Ϊ", "Κ")
        m(V, "V", "v", "B")
        m(Z, "z", "Z", "\u028A", "#", "D")   // ʊ = ض
        m(T, "t", "T")
        m(U, "u", "U", "\u028B", "O", "ω", "^", "C")
        m(K, "k", "K")
        m(L, "l", "L")
        m(M, "m")
        m(N, "n", "N")
        m(HAMZA, "P", "*")
        m(P, "p")
        m(ZH, "e")
        m(R, "r", "R")
        m(S, "s", "S")
        m(F, "f")
        m(KH, "x")
        m(GH, "w")
        m(Q, "q")
        m(SH, "o")
        m(CH, "c", "\u0237")   // ȷ (چ دیگر) همان چ
        m(J, "j", "\u1FD7")   // ῗ (ج دیگر) همان ج
        m(H, "h", "H")
        m(Y, "y", "Y", "&")
        // مصوت‌های مرکبِ تک‌کاراکتریِ دبیره ایرانی در سینک دو نشانه می‌شوند
        put("E", intArrayOf(I, Y))      // ei / ey
        put("J", intArrayOf(A, Y))      // ai / ay
        put("ν", intArrayOf(A, V))      // aw
        put("M", intArrayOf(I, V))      // əw
    }

    /** اولین کدپوینت ارقام دیجیتالی هفت‌قطعهٔ فونت پایه (U+2000 = ۰). */
    private const val DIGIT_BASE = 0x2000

    /** متن دبیره ایرانی (کاراکترهای معمولی فونت پایه) ← متن دبیره ایرانی (سینک). */
    fun toSync(iraniText: String): String {
        if (iraniText.isEmpty()) return ""
        val out = StringBuilder(iraniText.length)
        var i = 0
        while (i < iraniText.length) {
            val cp = iraniText.codePointAt(i)
            val len = Character.charCount(cp)
            val key = iraniText.substring(i, i + len)
            val mapped = MAP[key]
            when {
                mapped != null -> for (m in mapped) out.appendCodePoint(m)
                cp in '0'.code..'9'.code -> out.appendCodePoint(DIGIT_BASE + (cp - '0'.code))
                else -> out.append(key)   // فاصله، نشانه‌گذاری، خط تازه و …
            }
            i += len
        }
        return out.toString()
    }

    /** ردیف‌های جدول آموزشی: (کدپوینت، لاتین، عربی/فارسی). */
    val TABLE: List<Triple<Int, String, String>> = listOf(
        Triple(A, "ɑ, a, ā, ɑ̄", "آ، ا، َ، اَ، أ"),
        Triple(B, "b", "ب"),
        Triple(G, "g", "گ"),
        Triple(D, "d", "د"),
        Triple(I, "i, e, ē, ī", "ایـ، یـ، ي، إ، اِ، ِ"),
        Triple(V, "v, w", "و"),
        Triple(Z, "z", "ذ، ز، ض، ظ"),
        Triple(T, "t", "ت، ط"),
        Triple(U, "u, ū, o, ō", "اُ، او، و، ُ"),
        Triple(K, "k", "ک"),
        Triple(L, "l", "ل"),
        Triple(M, "m", "م"),
        Triple(N, "n", "ن"),
        Triple(HAMZA, "'", "ئ، ء"),
        Triple(P, "p", "پ"),
        Triple(ZH, "zh, ž", "ژ"),
        Triple(R, "r", "ر"),
        Triple(S, "s", "ص، ث، س"),
        Triple(F, "f", "ف"),
        Triple(KH, "x, kh", "خ"),
        Triple(GH, "gh, ğ", "غ"),
        Triple(Q, "q", "ق"),
        Triple(SH, "sh, š", "ش"),
        Triple(CH, "ch, č", "چ"),
        Triple(J, "j, ǰ", "ج"),
        Triple(H, "h", "ح، ه"),
        Triple(Y, "y", "ی")
    )
}

/** تنظیمات نمایش «دبیره ایرانی (سینک)». */
data class IraniSyncSettings(
    /** گزینهٔ «نمایش با دبیره ایرانی (سینک)» روشن است؟ */
    val enabled: Boolean = false,
    /** true = «استفاده از تنظیمات پیش‌فرض» (همان ظاهر عادی برنامه و تنظیمات منو اصلی)؛ false = «تنظیم سفارشی». */
    val useDefault: Boolean = true,
    // ---------- فقط در تنظیم سفارشی ----------
    /** رنگ؛ همان روش‌های رنگ آیتم‌ها در «تنظیمات منو اصلی». */
    val colorMode: MenuColorMode = MenuColorMode.THEME_SYNC,
    val solidColor: Int = MainMenuSettings.DEFAULT_SOLID_COLOR,
    val paletteId: String = MainMenuSettings.DEFAULT_PALETTE_ID,
    /** افکت خاموش و روشن (مثل ارقام دیجیتالی یخچال)؛ پیش‌فرض روشن. */
    val blink: Boolean = true,
    /** مدت روشن‌ماندن و مدت خاموش‌ماندن (ثانیه)؛ پیش‌فرض ۳. */
    val blinkSeconds: Float = DEFAULT_BLINK_SECONDS,
    /** افکت متن آیتم‌های منو اصلی ("tx:…" یا "sub:…")؛ none = بدون افکت اضافه. */
    val textEffectId: String = MainMenuSettings.EFFECT_NONE
) {
    companion object {
        const val DEFAULT_BLINK_SECONDS = 3f
        const val MIN_BLINK_SECONDS = 0.5f
        const val MAX_BLINK_SECONDS = 30f
    }
}

object IraniSyncStore {

    private const val PREFS = "irani_sync_prefs"

    fun load(c: Context): IraniSyncSettings {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val mode = MenuColorMode.values().firstOrNull { it.key == p.getString("color_mode", null) }
            ?: MenuColorMode.THEME_SYNC
        return IraniSyncSettings(
            enabled = p.getBoolean("enabled", false),
            useDefault = p.getBoolean("use_default", true),
            colorMode = mode,
            solidColor = p.getInt("solid_color", MainMenuSettings.DEFAULT_SOLID_COLOR),
            paletteId = p.getString("palette", MainMenuSettings.DEFAULT_PALETTE_ID)
                ?: MainMenuSettings.DEFAULT_PALETTE_ID,
            blink = p.getBoolean("blink", true),
            blinkSeconds = p.getFloat("blink_seconds", IraniSyncSettings.DEFAULT_BLINK_SECONDS)
                .coerceIn(IraniSyncSettings.MIN_BLINK_SECONDS, IraniSyncSettings.MAX_BLINK_SECONDS),
            // افکتی که از فهرست مرکزی حذف شده باشد خودکار به «بدون افکت» برمی‌گردد
            textEffectId = MainMenuEffects.sanitize(
                p.getString("text_effect", MainMenuSettings.EFFECT_NONE) ?: MainMenuSettings.EFFECT_NONE
            )
        )
    }

    fun save(c: Context, s: IraniSyncSettings) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", s.enabled)
            .putBoolean("use_default", s.useDefault)
            .putString("color_mode", s.colorMode.key)
            .putInt("solid_color", s.solidColor)
            .putString("palette", s.paletteId)
            .putBoolean("blink", s.blink)
            .putFloat(
                "blink_seconds",
                s.blinkSeconds.coerceIn(IraniSyncSettings.MIN_BLINK_SECONDS, IraniSyncSettings.MAX_BLINK_SECONDS)
            )
            .putString("text_effect", s.textEffectId)
            .apply()
    }
}
