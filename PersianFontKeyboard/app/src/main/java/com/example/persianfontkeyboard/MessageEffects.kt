package com.example.persianfontkeyboard

/**
 * منطق خالصِ «افکت پیام» (مثل افکت متحرک تلگرام): فرستنده پیش از ارسال یک ایموجی انتخاب می‌کند؛
 * کنار ساعت پیام به‌صورت ثابت دیده می‌شود و با لمس آن (و یک‌بار هم هنگام رسیدن پیام تازه) انیمیشن تمام‌صفحه پخش می‌شود.
 *
 * افکت در سند پیام/نظر در فیلد «effect» ذخیره می‌شود: یک ایموجی استاندارد یا ایموجی سفارشی/متحرک
 * (قالب [AnimEmojiToken]). بدون وابستگی به اندروید تا بشود آن را آزمون واحد کرد.
 */
object MessageEffects {

    /** سقف طول (برابر سقف قوانین Firestore برای واکنش‌ها). */
    const val MAX_LEN = 120

    /** پیام‌های تازه‌تر از این مدت (میلی‌ثانیه) هنگام رسیدن خودکار پخش می‌شوند. */
    const val AUTO_WINDOW_MS = 60_000L

    /** ایموجی‌های سریع پنجرهٔ انتخاب افکت. */
    val PRESETS = listOf("🔥", "❤️", "👍", "👎", "🎉", "💩", "😂", "🤩", "😮", "🙏")

    /** سبک انیمیشن تمام‌صفحه. */
    enum class Style { FIRE, HEARTS, CONFETTI, DROP, BURST }

    private val HEARTS = setOf("❤", "💖", "💕", "💗", "💘", "💝", "💞", "😍", "🥰", "😘", "🧡", "💛", "💚", "💙", "💜")
    private val CONFETTI = setOf("🎉", "🎊", "🥳")

    /** افکتِ معتبر (دقیقاً یک ایموجی کامل، نه استیکر، در سقف طول) یا رشتهٔ خالی. */
    fun sanitize(raw: String?): String {
        val s = raw?.trim().orEmpty()
        if (s.isEmpty() || s.length > MAX_LEN) return ""
        val runs = EmojiText.segments(s)
        if (runs.size != 1 || !runs[0].emoji) return ""
        val ref = AnimEmojiToken.decode(s)
        if (ref != null && ref.sticker) return ""
        return s
    }

    /** ایموجی جایگزینِ قابل‌دیدن (نویسه‌های نامرئی Tag توکن ایموجی سفارشی حذف می‌شوند). */
    fun baseEmoji(effect: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < effect.length) {
            val cp = effect.codePointAt(i)
            i += Character.charCount(cp)
            if (cp in 0xE0000..0xE007F) continue
            sb.appendCodePoint(cp)
        }
        return sb.toString()
    }

    fun isCustom(effect: String): Boolean = AnimEmojiToken.decode(effect) != null

    fun styleFor(effect: String): Style {
        val base = baseEmoji(effect).replace("\uFE0F", "")
        return when {
            base == "🔥" -> Style.FIRE
            base in HEARTS -> Style.HEARTS
            base in CONFETTI -> Style.CONFETTI
            base == "💩" -> Style.DROP
            else -> Style.BURST
        }
    }

    /**
     * آیا افکت این پیام همین الان خودکار پخش شود؟ فقط برای پیامِ تازه‌ای که در همین نشست رسیده،
     * هنوز پخش نشده و بیش از یک دقیقه از آن نگذشته. [at] = 0 یعنی زمان سرور هنوز نیامده (ارسال در جریان).
     */
    fun shouldAutoPlay(effect: String, at: Long, now: Long, alreadyPlayed: Boolean, firstLoad: Boolean): Boolean {
        if (firstLoad || alreadyPlayed || effect.isEmpty()) return false
        return at <= 0L || (now - at) in -5_000L..AUTO_WINDOW_MS
    }
}
