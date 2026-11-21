package com.example.persianfontkeyboard.dictionary

/**
 * لینک اختصاصی هر پیام تالار: dabire://talar/{شناسهٔ پیام}
 *
 * شناسهٔ پیام همان شناسهٔ سند Firestore است (۲۰ نویسهٔ حرف/رقم). منطق خالص و بدون وابستگی به اندروید
 * تا بشود آن را آزمون واحد کرد. باز شدن لینک در [TalarActivity] به پیام می‌پرد.
 */
object TalarLinks {
    const val SCHEME = "dabire"
    const val HOST = "talar"

    private val ID = "[A-Za-z0-9]{10,40}"
    private val ID_RE = Regex("^$ID$")
    private val FIND_RE = Regex("$SCHEME://$HOST/($ID)")

    fun isValidId(id: String?): Boolean = id != null && ID_RE.matches(id)

    fun build(messageId: String): String = "$SCHEME://$HOST/$messageId"

    /** اولین لینک پیام داخل یک متن (مثلاً وقتی کاربری لینک را در تالار چسبانده) یا null. */
    fun extractId(text: String): String? = FIND_RE.find(text)?.groupValues?.get(1)

    /** از اجزای یک Uri اندروید؛ فقط شکل دقیق dabire://talar/{id} پذیرفته می‌شود. */
    fun idFromUriParts(scheme: String?, host: String?, path: String?): String? {
        if (scheme != SCHEME || host != HOST) return null
        val id = path?.trim('/') ?: return null
        return id.takeIf { isValidId(it) }
    }
}

/** نوع واکنش‌هایی که در پنجرهٔ واکنش سریع نشان داده می‌شود (انتخاب کاربر). */
enum class ReactionKind(val key: String) {
    STATIC_EMOJI("static_emoji"),
    ANIMATED_EMOJI("animated_emoji"),
    STATIC_STICKER("static_sticker"),
    ANIMATED_STICKER("animated_sticker");

    companion object {
        fun fromKey(k: String?): ReactionKind = values().firstOrNull { it.key == k } ?: STATIC_EMOJI
    }
}
