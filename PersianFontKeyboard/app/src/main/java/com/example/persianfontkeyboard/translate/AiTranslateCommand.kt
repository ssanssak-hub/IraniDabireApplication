package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.assistant.AiModel
import com.example.persianfontkeyboard.assistant.AiRuntime
import com.example.persianfontkeyboard.assistant.ChatLogic
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine

/** ترجمه با مدلِ فعالِ دستیار (دانلودی یا واردشده)، روی خود گوشی. */
object AiLocalEngine : TEngine {
    override val id = TEngineIds.AI_LOCAL
    override val maxChunk = 1200

    /** ترجمه‌های همین اجرا؛ متن تکراری بدون اجرای دوبارهٔ مدل برمی‌گردد. */
    private val cache = android.util.LruCache<String, String>(200)

    /** وقتی صفحهٔ ترجمه باز می‌شود صدا زده می‌شود؛ فقط اگر موتور روشن باشد. */
    fun warm(ctx: Context) {
        if (TranslateSettings.enabled(ctx, id)) AiRuntime.warm(ctx)
    }

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        from != to && AiModel.file(ctx).exists() && AiRuntime.unsupported(ctx) == null

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String =
        suspendCancellableCoroutine { cont ->
            val hint = TranslateGlossary.hint
            val key = "${AiModel.activeId(ctx)}|$from|$to|$hint|$text"
            cache.get(key)?.let { cont.resume(it); return@suspendCancellableCoroutine }
            AiRuntime.executor.execute {
                if (!cont.isActive) return@execute
                try {
                    // دستور کوتاه، چون مدلِ گوشی برای خواندن هر واژهٔ دستور هم وقت می‌گذارد
                    val prompt = "Translate into ${TranslateLangs.englishName(to)}. Reply with the translation only." +
                        if (hint.isNotBlank()) " $hint" else ""
                    // اگر مدل به پرگویی افتاد همان‌جا متوقف می‌شود
                    var runaway = false
                    val limit = text.length * 4 + 200
                    val out = ChatLogic.clean(AiRuntime.ask(ctx.applicationContext, prompt, text,
                        { runaway || !cont.isActive }, { runaway = ChatLogic.clean(it).length > limit }))
                    if (out.isEmpty() || runaway) throw java.io.IOException("AI: bad reply")
                    cache.put(key, out)
                    cont.resume(out)
                } catch (t: Throwable) { cont.resumeWithException(t) }
            }
        }
}

/** دستور گفتاری یا نوشتاری «ترجمه کن به انگلیسی …» برای دستیار. */
object AiTranslateCommand {
    class Request(val text: String, val to: String)

    private val LANGS = mapOf("انگلیسی" to "en", "فارسی" to "fa", "عربی" to "ar", "فرانسوی" to "fr",
        "آلمانی" to "de", "ترکی" to "tr", "روسی" to "ru", "اسپانیایی" to "es", "چینی" to "zh")
    private val names = LANGS.keys.joinToString("|")
    private val patterns = listOf(
        Regex("^ترجمه(?: کن)?(?: به ($names))?[\\s:،]+(.+)$", RegexOption.DOT_MATCHES_ALL),
        Regex("^این متن را به ($names) ترجمه کن[\\s:،]+(.+)$", RegexOption.DOT_MATCHES_ALL)
    )

    fun parse(said: String): Request? {
        val m = patterns.firstNotNullOfOrNull { it.find(said.trim()) } ?: return null
        val text = m.groupValues[2].trim().ifEmpty { return null }
        val to = LANGS[m.groupValues[1]] ?: if (text.any { it in '\u0600'..'\u06FF' }) "en" else "fa"
        return Request(text, to)
    }

    /** فقط از نخ پس‌زمینه (نه نخ مدل). اول مدل روی گوشی، اگر نشد موتورهای دیگر. */
    fun run(c: Context, r: Request): String = runBlocking {
        suspend fun go(only: String?) = TranslateEngine.translate(c, r.text, TranslateLangs.AUTO, r.to, only).text
        runCatching { go(TEngineIds.AI_LOCAL) }.recoverCatching { go(null) }.getOrElse { "ترجمه ممکن نشد: ${it.message}" }
    }
}
