package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface

/**
 * تنظیمات «نام من و خوش‌آمدگویی».
 *
 * @property repeatCount تعداد دفعاتی که پیام هنگام ورود به برنامه نشان داده می‌شود؛ ۰ یعنی بی‌نهایت (همیشه).
 */
data class WelcomeConfig(
    val enabled: Boolean = WelcomeSettings.DEFAULT_ENABLED,
    val durationSec: Int = WelcomeSettings.DEFAULT_DURATION_SEC,
    val repeatCount: Int = WelcomeSettings.DEFAULT_REPEAT_COUNT,
    val fontSizeSp: Int = WelcomeSettings.DEFAULT_FONT_SIZE_SP,
    val namePersian: String = WelcomeSettings.DEFAULT_NAME_PERSIAN,
    val nameDabire: String = WelcomeSettings.DEFAULT_NAME_DABIRE,
    val nameLatin: String = WelcomeSettings.DEFAULT_NAME_LATIN,
    /** ایموجی کنار نام در پیام (خالی = بدون ایموجی). */
    val emoji: String = WelcomeSettings.DEFAULT_EMOJI,
    /** متن هر سه جمله؛ {name} = نام کاربر، {emoji} = ایموجی. */
    val textPersian: String = WelcomeSettings.DEFAULT_TEXT_PERSIAN,
    val textDabire: String = WelcomeSettings.DEFAULT_TEXT_DABIRE,
    val textLatin: String = WelcomeSettings.DEFAULT_TEXT_LATIN,
    /** آیا روی هر جمله افکت زیرنویسِ تصادفی اعمال شود؟ (false = بدون افکت) */
    val fxPersian: Boolean = WelcomeSettings.DEFAULT_LINE_FX,
    val fxDabire: Boolean = WelcomeSettings.DEFAULT_LINE_FX,
    val fxLatin: Boolean = WelcomeSettings.DEFAULT_LINE_FX
)

object WelcomeSettings {

    const val DEFAULT_ENABLED = true
    const val DEFAULT_DURATION_SEC = 5
    const val DEFAULT_REPEAT_COUNT = 0 // ۰ = بی‌نهایت
    const val DEFAULT_FONT_SIZE_SP = 14
    const val DEFAULT_NAME_PERSIAN = "دوست"
    const val DEFAULT_NAME_DABIRE = "dust"
    const val DEFAULT_NAME_LATIN = "friend"
    const val DEFAULT_EMOJI = "💫"

    const val TOKEN_NAME = "{name}"
    const val TOKEN_EMOJI = "{emoji}"
    const val DEFAULT_TEXT_PERSIAN = "درود {emoji} {name} ، به جهانکده دبیره‌های باستانی خوش آمدید."
    const val DEFAULT_TEXT_DABIRE = "dUrud {name} {emoji} , bI jAhanKAdIP dAbirIhayP bastani xUo amAdid."
    const val DEFAULT_TEXT_LATIN = "Hello {name} {emoji} , Welcome to the universe of ancient scripts."
    const val DEFAULT_LINE_FX = true
    const val MAX_EMOJI_LENGTH = 16
    const val MAX_TEXT_LENGTH = 300

    const val MIN_DURATION_SEC = 1
    const val MAX_DURATION_SEC = 60
    const val MIN_FONT_SIZE_SP = 8
    const val MAX_FONT_SIZE_SP = 48
    const val MAX_REPEAT_COUNT = 9999
    const val MAX_NAME_LENGTH = 40

    private const val PREFS = "welcome_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_DURATION = "duration_sec"
    private const val KEY_REPEAT = "repeat_count"
    private const val KEY_FONT_SIZE = "font_size_sp"
    private const val KEY_NAME_PERSIAN = "name_persian"
    private const val KEY_NAME_DABIRE = "name_dabire"
    private const val KEY_NAME_LATIN = "name_latin"
    private const val KEY_SHOWN_COUNT = "shown_count"
    private const val KEY_EMOJI = "emoji"
    private const val KEY_TEXT_PERSIAN = "text_persian"
    private const val KEY_TEXT_DABIRE = "text_dabire"
    private const val KEY_TEXT_LATIN = "text_latin"
    private const val KEY_FX_PERSIAN = "fx_persian"
    private const val KEY_FX_DABIRE = "fx_dabire"
    private const val KEY_FX_LATIN = "fx_latin"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): WelcomeConfig {
        val p = prefs(context)
        return WelcomeConfig(
            enabled = p.getBoolean(KEY_ENABLED, DEFAULT_ENABLED),
            durationSec = p.getInt(KEY_DURATION, DEFAULT_DURATION_SEC)
                .coerceIn(MIN_DURATION_SEC, MAX_DURATION_SEC),
            repeatCount = p.getInt(KEY_REPEAT, DEFAULT_REPEAT_COUNT)
                .coerceIn(0, MAX_REPEAT_COUNT),
            fontSizeSp = p.getInt(KEY_FONT_SIZE, DEFAULT_FONT_SIZE_SP)
                .coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP),
            namePersian = (p.getString(KEY_NAME_PERSIAN, null) ?: "").trim()
                .ifBlank { DEFAULT_NAME_PERSIAN },
            nameDabire = (p.getString(KEY_NAME_DABIRE, null) ?: "").trim()
                .ifBlank { DEFAULT_NAME_DABIRE },
            nameLatin = (p.getString(KEY_NAME_LATIN, null) ?: "").trim()
                .ifBlank { DEFAULT_NAME_LATIN },
            emoji = (p.getString(KEY_EMOJI, null) ?: DEFAULT_EMOJI).trim(),
            textPersian = (p.getString(KEY_TEXT_PERSIAN, null) ?: "").trim()
                .ifBlank { DEFAULT_TEXT_PERSIAN },
            textDabire = (p.getString(KEY_TEXT_DABIRE, null) ?: "").trim()
                .ifBlank { DEFAULT_TEXT_DABIRE },
            textLatin = (p.getString(KEY_TEXT_LATIN, null) ?: "").trim()
                .ifBlank { DEFAULT_TEXT_LATIN },
            fxPersian = p.getBoolean(KEY_FX_PERSIAN, DEFAULT_LINE_FX),
            fxDabire = p.getBoolean(KEY_FX_DABIRE, DEFAULT_LINE_FX),
            fxLatin = p.getBoolean(KEY_FX_LATIN, DEFAULT_LINE_FX)
        )
    }

    /**
     * ذخیرهٔ تنظیمات. اگر پیام تازه فعال شده یا «تعداد خوش‌آمدگویی» عوض شده باشد،
     * شمارندهٔ دفعات نمایش از نو شروع می‌شود تا تنظیم جدید فوراً اعمال شود.
     */
    fun save(context: Context, cfg: WelcomeConfig) {
        val old = load(context)
        val p = prefs(context)
        val e = p.edit()
            .putBoolean(KEY_ENABLED, cfg.enabled)
            .putInt(KEY_DURATION, cfg.durationSec.coerceIn(MIN_DURATION_SEC, MAX_DURATION_SEC))
            .putInt(KEY_REPEAT, cfg.repeatCount.coerceIn(0, MAX_REPEAT_COUNT))
            .putInt(KEY_FONT_SIZE, cfg.fontSizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP))
            .putString(KEY_NAME_PERSIAN, cfg.namePersian.trim().take(MAX_NAME_LENGTH))
            .putString(KEY_NAME_DABIRE, cfg.nameDabire.trim().take(MAX_NAME_LENGTH))
            .putString(KEY_NAME_LATIN, cfg.nameLatin.trim().take(MAX_NAME_LENGTH))
            .putString(KEY_EMOJI, cfg.emoji.trim().take(MAX_EMOJI_LENGTH))
            .putString(KEY_TEXT_PERSIAN, cfg.textPersian.trim().take(MAX_TEXT_LENGTH))
            .putString(KEY_TEXT_DABIRE, cfg.textDabire.trim().take(MAX_TEXT_LENGTH))
            .putString(KEY_TEXT_LATIN, cfg.textLatin.trim().take(MAX_TEXT_LENGTH))
            .putBoolean(KEY_FX_PERSIAN, cfg.fxPersian)
            .putBoolean(KEY_FX_DABIRE, cfg.fxDabire)
            .putBoolean(KEY_FX_LATIN, cfg.fxLatin)
        if ((!old.enabled && cfg.enabled) || old.repeatCount != cfg.repeatCount) {
            e.putInt(KEY_SHOWN_COUNT, 0)
        }
        e.apply()
    }

    /** فعال/غیرفعال کردن سریع (مثلاً از تیک «پیام را به من نشان نده»). */
    fun setEnabled(context: Context, enabled: Boolean) {
        val old = load(context)
        val e = prefs(context).edit().putBoolean(KEY_ENABLED, enabled)
        if (!old.enabled && enabled) e.putInt(KEY_SHOWN_COUNT, 0)
        e.apply()
    }

    fun shownCount(context: Context): Int = prefs(context).getInt(KEY_SHOWN_COUNT, 0)

    fun incrementShown(context: Context) {
        prefs(context).edit().putInt(KEY_SHOWN_COUNT, shownCount(context) + 1).apply()
    }

    /** آیا اکنون (ورود به برنامه) باید پیام نشان داده شود؟ */
    fun shouldShow(context: Context): Boolean {
        val cfg = load(context)
        if (!cfg.enabled) return false
        return cfg.repeatCount == 0 || shownCount(context) < cfg.repeatCount
    }

    /**
     * قالب یک جمله را با نام و ایموجی پر می‌کند ({name} و {emoji}).
     * اگر ایموجی خالی باشد، فاصله‌های اضافه جمع می‌شوند.
     */
    fun render(template: String, name: String, emoji: String): String =
        template.replace(TOKEN_NAME, name)
            .replace(TOKEN_EMOJI, emoji)
            .replace(Regex(" {2,}"), " ")
            .trim()

    /** تبدیل ارقام فارسی/عربی به ارقام لاتین برای خواندن عددهای واردشده توسط کاربر. */
    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            sb.append(
                when (ch) {
                    in '\u06F0'..'\u06F9' -> '0' + (ch - '\u06F0')
                    in '\u0660'..'\u0669' -> '0' + (ch - '\u0660')
                    else -> ch
                }
            )
        }
        return sb.toString().trim()
    }
}

/**
 * فونت‌های پیام خوش‌آمدگویی و نام‌ها:
 *  - نام عربی/فارسی و لاتین (و جملهٔ فارسی و انگلیسی): فونت سیستم گوشی، یا اگر کاربر در
 *    «افزودن و انتخاب فونت» فونتی افزوده/انتخاب کرده، همان فونت.
 *  - نام و جملهٔ دبیرهٔ ایرانی: همیشه فونت پیش‌فرض خود برنامه (irani_dAbirI).
 */
object WelcomeFonts {

    fun userTypeface(context: Context): Typeface {
        val file = FontManager.getSelectedDesignFontFile(context)
        return if (file != null && FontManager.isCustomFont(context, file)) {
            FontManager.createTypeface(context, file)
        } else {
            Typeface.DEFAULT
        }
    }

    fun dabireTypeface(context: Context): Typeface =
        FontManager.createTypeface(context, FontManager.getSelectedFontFile(context))
}
