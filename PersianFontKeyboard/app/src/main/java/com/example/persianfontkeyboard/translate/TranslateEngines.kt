package com.example.persianfontkeyboard.translate

import android.content.Context
import android.text.Html
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.AiTranslateClient
import com.example.persianfontkeyboard.dictionary.AppFeatures
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.TextNormalizer
import android.os.StatFs
import com.google.mlkit.common.MlKitException
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** قرارداد مشترک همهٔ موتورهای ترجمه؛ موتور تازه را فقط کافی است اینجا پیاده و در [TranslateEngine] ثبت کنید. */
interface TEngine {
    val id: String

    /** سقف طول هر تکه که این موتور می‌پذیرد. */
    val maxChunk: Int

    /** آیا این موتور برای این جفت زبان (و با تنظیمات فعلی) می‌تواند کار کند؟ بدون شبکه. */
    suspend fun available(ctx: Context, from: String, to: String): Boolean

    /** ترجمه؛ در صورت شکست استثنا می‌اندازد تا موتور بعدی امتحان شود. */
    suspend fun translate(ctx: Context, text: String, from: String, to: String): String
}

/** ───────── ۱) دیکشنری‌های خود برنامه (واژه‌های کوتاه فارسی ⇄ انگلیسی) ───────── */
object DictEngine : TEngine {
    override val id = TEngineIds.DICT
    override val maxChunk = 200

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        (from == "fa" && to == "en") || (from == "en" && to == "fa")

    private fun parts(s: String): List<String> =
        s.split(Regex("[،,؛;/|\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String {
        val q = text.trim()
        if (q.isEmpty() || q.length > 60 || q.split(Regex("\\s+")).size > 4) {
            throw NoSuchElementException("dict: long text")
        }
        val repo = DictionaryRepository.get(ctx.applicationContext)
        repo.ensureSeeded()
        val rows = repo.search(q, "", "", "", 14, 0)
        val nq = TextNormalizer.normalize(q)
        for (w in rows) {
            val srcPart = parts(if (from == "en") w.english else w.farsi)
            if (srcPart.any { TextNormalizer.normalize(it) == nq }) {
                val dst = parts(if (to == "en") w.english else w.farsi).distinct().take(4)
                if (dst.isNotEmpty()) return dst.joinToString(if (to == "en") ", " else "، ")
            }
        }
        throw NoSuchElementException("dict: not found")
    }
}

/** ───────── ۲) ML Kit: ترجمهٔ عصبی روی خود گوشی (بستهٔ هر زبان فقط یک‌بار دانلود می‌شود) ───────── */
object MlKitEngine : TEngine {
    override val id = TEngineIds.MLKIT
    override val maxChunk = 1800

    private val mutex = Mutex()
    private val translators = LinkedHashMap<String, Translator>()

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        TranslateLangs.hasOfflinePack(from) && TranslateLangs.hasOfflinePack(to)

    /** زبان‌هایی که بستهٔ آنها روی گوشی نصب است. */
    suspend fun installed(): Set<String> = try {
        RemoteModelManager.getInstance()
            .getDownloadedModels(TranslateRemoteModel::class.java).await()
            .map { it.language }.toSet()
    } catch (_: Throwable) {
        emptySet()
    }

    /** دلیل خطای ML Kit به زبان کاربر (پیش‌تر خطا بی‌صدا قورت داده می‌شد و کاربر نمی‌دانست چرا دانلود نمی‌شود). */
    fun explain(t: Throwable): String {
        val msg = t.message ?: t.javaClass.simpleName
        val code = (t as? MlKitException)?.errorCode
        val hint = when {
            msg.contains("space", true) ->
                AppLang.t("فضای خالی گوشی کافی نیست.", "There isn't enough free space on the phone.")
            t is IOException || msg.contains("network", true) || msg.contains("unable to resolve", true) ||
                msg.contains("timeout", true) || msg.contains("timed out", true) ->
                AppLang.t(
                    "اتصال به سرور دانلود گوگل برقرار نشد (اینترنت قطع، فیلتر، یا نیاز به VPN).",
                    "Couldn't reach Google's model server (no internet, filtering, or a VPN is needed)."
                )
            else -> ""
        }
        return (if (hint.isNotEmpty()) hint + "\n" else "") + "ML Kit" + (if (code != null) " [$code]" else "") + ": " + msg
    }

    /** دانلود یک بسته؛ null = موفق، وگرنه دلیل شکست. */
    suspend fun downloadDetailed(code: String, wifiOnly: Boolean, timeoutMs: Long): String? = try {
        val cond = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        withTimeout(timeoutMs) {
            RemoteModelManager.getInstance().download(TranslateRemoteModel.Builder(code).build(), cond).await()
        }
        null
    } catch (_: TimeoutCancellationException) {
        AppLang.t(
            "زمان انتظار تمام شد؛ دانلود هیچ پیشرفتی نداشت (اگر «فقط Wi-Fi» روشن است و روی داده موبایل هستید، همین علت است).",
            "Timed out with no progress (if “Wi-Fi only” is on and you're on mobile data, that is the reason)."
        )
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        explain(t)
    }

    suspend fun download(code: String, wifiOnly: Boolean): Boolean = downloadDetailed(code, wifiOnly, 15 * 60_000L) == null

    class Preflight(val blockers: List<String>, val warnings: List<String>, val wifiBlocked: Boolean)

    private fun reachable(url: String): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 6_000
        c.readTimeout = 6_000
        c.requestMethod = "HEAD"
        c.responseCode
        c.disconnect()
        true
    } catch (_: Exception) {
        false
    }

    /** بررسی پیش از دانلود: اینترنت، Wi-Fi-only، فضای خالی و در دسترس بودن سرور گوگل. */
    suspend fun preflight(ctx: Context, wifiOnly: Boolean): Preflight = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val blockers = ArrayList<String>()
        val warnings = ArrayList<String>()
        var wifiBlocked = false
        if (!TranslateHttp.isOnline(app)) {
            blockers.add(AppLang.t("اینترنت وصل نیست.", "There is no internet connection."))
        } else {
            if (wifiOnly && !TranslateHttp.isUnmetered(app)) wifiBlocked = true
            if (!reachable("https://dl.google.com/")) {
                warnings.add(
                    AppLang.t(
                        "سرور دانلود گوگل (dl.google.com) از این شبکه در دسترس نیست؛ احتمالاً فیلتر یا تحریم است. با VPN امتحان کنید، یا از «بسته‌های ترجمهٔ من» (فایل از گوشی / GitHub / Hugging Face) استفاده کنید.",
                        "Google's download server (dl.google.com) isn't reachable from this network; likely filtering or sanctions. Try a VPN, or use “My translation packs” (file from the phone / GitHub / Hugging Face)."
                    )
                )
            }
        }
        val free = try { StatFs(app.filesDir.path).availableBytes } catch (_: Throwable) { Long.MAX_VALUE }
        if (free < 150L * 1024 * 1024) {
            blockers.add(AppLang.t("فضای خالی کمتر از ۱۵۰ مگابایت است.", "Free space is below 150 MB."))
        }
        Preflight(blockers, warnings, wifiBlocked)
    }

    suspend fun delete(code: String): Boolean = try {
        RemoteModelManager.getInstance()
            .deleteDownloadedModel(TranslateRemoteModel.Builder(code).build()).await()
        mutex.withLock { closeAll() }
        true
    } catch (_: Throwable) {
        false
    }

    private fun closeAll() {
        for (t in translators.values) try { t.close() } catch (_: Throwable) { }
        translators.clear()
    }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String {
        val needed = setOf(from, to)
        val have = installed() + "en"
        val ready = needed.all { it in have }
        if (!ready) {
            val online = TranslateHttp.isOnline(ctx)
            if (online && TranslateSettings.autoDownload(ctx) && TranslateSettings.wifiOnly(ctx) && !TranslateHttp.isUnmetered(ctx)) {
                throw IllegalStateException(
                    AppLang.t(
                        "بستهٔ زبان نصب نیست و «دانلود فقط با Wi-Fi» روشن است؛ به Wi-Fi وصل شوید یا آن گزینه را در صفحهٔ «موتور ترجمه» خاموش کنید.",
                        "The language pack isn't installed and “Download only on Wi-Fi” is on; connect to Wi-Fi or turn that option off in the “Translation engine” page."
                    )
                )
            }
            if (!TranslateSettings.autoDownload(ctx) || !online) {
                throw IllegalStateException(
                    AppLang.t(
                        "بستهٔ زبان آفلاین نصب نیست؛ از صفحهٔ «موتور ترجمه» دانلودش کنید.",
                        "The offline language pack isn't installed; download it from the “Translation engine” page."
                    )
                )
            }
        }
        val translator = mutex.withLock {
            val k = "$from>$to"
            translators.remove(k)?.also { translators[k] = it } ?: run {
                val t = Translation.getClient(
                    TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build()
                )
                translators[k] = t
                while (translators.size > 3) {
                    val first = translators.entries.first()
                    try { first.value.close() } catch (_: Throwable) { }
                    translators.remove(first.key)
                }
                t
            }
        }
        val cond = DownloadConditions.Builder().apply { if (TranslateSettings.wifiOnly(ctx)) requireWifi() }.build()
        try {
            withTimeout(if (ready) 20_000L else 120_000L) { translator.downloadModelIfNeeded(cond).await() }
        } catch (te: TimeoutCancellationException) {
            throw IllegalStateException(AppLang.t("زمان آماده‌سازی بستهٔ زبان تمام شد.", "Preparing the language pack timed out."))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            throw IllegalStateException(explain(t))
        }
        return translator.translate(text).await()
    }
}

/** ───────── ۳) MyMemory: سرویس آنلاین رایگان (کلید نمی‌خواهد) ───────── */
object MyMemoryEngine : TEngine {
    override val id = TEngineIds.MYMEMORY
    override val maxChunk = 450

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        from != TranslateLangs.AUTO && from != TranslateLangs.ANCIENT && from != to

    private fun mm(code: String): String = when (code) {
        "zh" -> "zh-CN"
        "he" -> "iw"
        "ckb" -> "ku"
        else -> code
    }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String =
        withContext(Dispatchers.IO) {
            // سقف MyMemory ۵۰۰ «بایت» است نه نویسه؛ فارسی هر نویسه ۲ بایت است
            val bytes = text.toByteArray(Charsets.UTF_8).size
            if (bytes > 500) {
                val parts = TranslateChunker.split(text, text.length * 480 / bytes)
                return@withContext TranslateChunker.join(parts, parts.map { translate(ctx, it.text, from, to) })
            }
            val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
            var url = "https://api.mymemory.translated.net/get?q=" + enc(text) +
                "&langpair=" + enc(mm(from) + "|" + mm(to))
            val mail = TranslateSettings.myMemoryEmail(ctx)
            if (mail.isNotBlank()) url += "&de=" + enc(mail)
            val r = TranslateHttp.request(url)
            val json = try { JSONObject(r.body) } catch (_: Exception) { null }
            val status = json?.optInt("responseStatus", r.code) ?: r.code
            if (json == null || status != 200) {
                val d = json?.optString("responseDetails").orEmpty()
                throw IOException(d.ifBlank { "MyMemory: HTTP ${r.code}" })
            }
            val raw = json.optJSONObject("responseData")?.optString("translatedText").orEmpty()
            val up = raw.uppercase()
            if (raw.isBlank() || up.contains("MYMEMORY WARNING") || up.startsWith("PLEASE SELECT")) {
                throw IOException(
                    AppLang.t("سقف روزانهٔ MyMemory تمام شده است (ایمیل بدهید تا بالاتر برود).", "The MyMemory daily limit is reached (add an email to raise it).")
                )
            }
            Html.fromHtml(raw, Html.FROM_HTML_MODE_LEGACY).toString().trim()
        }
}

/**
 * ───────── مایکروسافت ترنسلیتور (Azure AI Translator، نسخهٔ ۳) ─────────
 * دو حالت کار:
 *  • مستقیم: کلید (و در صورت نیاز ناحیه) منبع Azure را در تنظیمات بدهید؛ درخواست به api.cognitive.microsofttranslator.com می‌رود.
 *  • از راه ورکر کلودفلر: نشانی ورکر را بدهید؛ ورکر همان پروتکل را می‌پذیرد و کلید را خودش نگه می‌دارد، پس کلیدی در برنامه نمی‌ماند.
 */
object MicrosoftEngine : TEngine {
    override val id = TEngineIds.MICROSOFT
    override val maxChunk = 4500

    const val DEFAULT_BASE = "https://api.cognitive.microsofttranslator.com"

    /** کد زبان برنامه ← کد زبان مایکروسافت. */
    fun msCode(code: String): String = when (code) {
        "zh" -> "zh-Hans"
        "no" -> "nb"
        "tl" -> "fil"
        "ku" -> "kmr"
        "sr" -> "sr-Cyrl"
        "mn" -> "mn-Cyrl"
        else -> code
    }

    /** زبان‌هایی که مایکروسافت اصلاً ندارد؛ بی‌خود درخواست نمی‌فرستیم. */
    private val UNSUPPORTED = setOf("la", "jv", "eo")

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        (TranslateSettings.msKey(ctx).isNotBlank() || TranslateSettings.msUrl(ctx).isNotBlank()) &&
            from != to && from != TranslateLangs.AUTO && from != TranslateLangs.ANCIENT &&
            from !in UNSUPPORTED && to !in UNSUPPORTED

    /** نشانی کامل درخواست؛ [base] خالی = سرویس رسمی. */
    fun endpoint(base: String, from: String, to: String): String {
        val b = base.trim().ifBlank { DEFAULT_BASE }.trimEnd('/')
        val path = if (b.endsWith("/translate")) b else "$b/translate"
        val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
        val sep = if ('?' in path) "&" else "?"
        return path + sep + "api-version=3.0&textType=plain&from=" + enc(msCode(from)) + "&to=" + enc(msCode(to))
    }

    /** متن ترجمه از پاسخ JSON؛ در خطا استثنا می‌اندازد. */
    fun parse(code: Int, body: String): String {
        val trimmed = body.trim()
        if (code in 200..299) {
            val arr = try { JSONArray(trimmed) } catch (_: Exception) { null }
            val out = arr?.optJSONObject(0)?.optJSONArray("translations")?.optJSONObject(0)?.optString("text").orEmpty()
            if (out.isNotBlank()) return out.trim()
            throw IOException(AppLang.t("پاسخ مایکروسافت خالی بود.", "The Microsoft reply was empty."))
        }
        val err = try { JSONObject(trimmed).optJSONObject("error") } catch (_: Exception) { null }
        val msg = err?.optString("message").orEmpty()
        val hint = when (code) {
            401, 403 -> AppLang.t(" (کلید یا ناحیه درست نیست)", " (the key or region is wrong)")
            429 -> AppLang.t(" (سقف درخواست؛ کمی بعد دوباره)", " (rate limit; try again shortly)")
            else -> ""
        }
        throw IOException("Microsoft: " + msg.ifBlank { "HTTP $code" } + hint)
    }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String =
        withContext(Dispatchers.IO) {
            val base = TranslateSettings.msUrl(ctx)
            val url = endpoint(base, from, to)
            if (!url.startsWith("https://")) {
                throw IOException(AppLang.t("نشانی مایکروسافت / ورکر باید با https شروع شود.", "The Microsoft / worker address must start with https."))
            }
            val headers = HashMap<String, String>()
            headers["Content-Type"] = "application/json; charset=UTF-8"
            headers["Accept"] = "application/json"
            val key = TranslateSettings.msKey(ctx)
            if (key.isNotBlank()) headers["Ocp-Apim-Subscription-Key"] = key
            val region = TranslateSettings.msRegion(ctx)
            if (region.isNotBlank()) headers["Ocp-Apim-Subscription-Region"] = region
            val body = JSONArray().put(JSONObject().put("Text", text)).toString()
            val r = TranslateHttp.request(url, "POST", headers, body, 12_000, 45_000)
            parse(r.code, r.body)
        }
}

/** ───────── ۴) سرور LibreTranslate (یا هر سرور هم‌پروتکل؛ می‌توانید روی سرور خودتان نصب کنید) ───────── */
object LibreEngine : TEngine {
    override val id = TEngineIds.LIBRE
    override val maxChunk = 3000

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        TranslateSettings.libreUrl(ctx).isNotBlank() && from != to

    fun endpoint(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/translate")) b else "$b/translate"
    }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("q", text).put("source", from).put("target", to).put("format", "text")
            val key = TranslateSettings.libreKey(ctx)
            if (key.isNotBlank()) body.put("api_key", key)
            val r = TranslateHttp.request(
                endpoint(TranslateSettings.libreUrl(ctx)), "POST",
                mapOf("Content-Type" to "application/json; charset=utf-8", "Accept" to "application/json"),
                body.toString()
            )
            val json = try { JSONObject(r.body) } catch (_: Exception) { null }
            val out = json?.optString("translatedText").orEmpty()
            if (r.code !in 200..299 || out.isBlank()) {
                throw IOException(json?.optString("error")?.ifBlank { null } ?: "LibreTranslate: HTTP ${r.code}")
            }
            out.trim()
        }
}

/** دستور مشترک مترجم برای مدل‌های زبانی. */
internal fun aiSystemPrompt(from: String, to: String, extra: String): String {
    val src = if (from == TranslateLangs.AUTO) "the source language (detect it automatically)" else TranslateLangs.englishName(from)
    val dst = TranslateLangs.englishName(to)
    return "You are a professional translator. Translate the user's text from $src to $dst. " +
        "Output ONLY the translation: no explanations, no notes, no quotation marks added. " +
        "Keep line breaks, numbers, names, punctuation style and any markup unchanged. " +
        "If the text is already in $dst, return it unchanged." +
        (if (extra.isNotBlank()) " Extra instructions: $extra" else "")
}

/** ───────── ۵) هوش مصنوعی شخصی: هر سرویس سازگار با OpenAI (OpenAI، OpenRouter، DeepSeek، Gemini-compat، Ollama، LM Studio …) ───────── */
object AiCustomEngine : TEngine {
    override val id = TEngineIds.AI_CUSTOM
    override val maxChunk = 5000

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        TranslateSettings.aiUrl(ctx).isNotBlank() && TranslateSettings.aiModel(ctx).isNotBlank() && from != to

    fun endpoint(base: String): String {
        val b = base.trim().trimEnd('/')
        return if (b.endsWith("/chat/completions")) b else "$b/chat/completions"
    }

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String =
        withContext(Dispatchers.IO) {
            val msgs = JSONArray()
                .put(JSONObject().put("role", "system").put("content", aiSystemPrompt(from, to, (TranslateSettings.aiExtra(ctx) + " " + TranslateGlossary.hint).trim())))
                .put(JSONObject().put("role", "user").put("content", text))
            val body = JSONObject()
                .put("model", TranslateSettings.aiModel(ctx))
                .put("temperature", 0.2)
                .put("stream", false)
                .put("messages", msgs)
            val headers = HashMap<String, String>()
            headers["Content-Type"] = "application/json; charset=utf-8"
            val key = TranslateSettings.aiKey(ctx)
            if (key.isNotBlank()) headers["Authorization"] = "Bearer $key"
            val r = TranslateHttp.request(endpoint(TranslateSettings.aiUrl(ctx)), "POST", headers, body.toString(), 15_000, 90_000)
            val json = try { JSONObject(r.body) } catch (_: Exception) { null }
            val out = json?.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
            if (r.code !in 200..299 || out.isBlank()) {
                val err = json?.optJSONObject("error")?.optString("message")?.ifBlank { null }
                    ?: json?.optString("error")?.ifBlank { null }
                throw IOException(err ?: "AI: HTTP ${r.code}")
            }
            out.trim()
        }
}

/** ───────── ۶) هوش مصنوعی خود برنامه (همان سرور «ترجمهٔ هوش مصنوعی»؛ نیازمند ورود به حساب) ───────── */
object AiAppEngine : TEngine {
    override val id = TEngineIds.AI_APP
    override val maxChunk = 3500
    private const val URL_AI = "https://dabire-email-server.vercel.app/api/translate-ai"

    override suspend fun available(ctx: Context, from: String, to: String): Boolean =
        AuthRepository.isSignedIn() && from != to && AppFeatures.translateAiEnabled()

    override suspend fun translate(ctx: Context, text: String, from: String, to: String): String {
        if (!AppFeatures.translateAiEnabled()) {
            throw IllegalStateException(AppLang.t("ترجمهٔ هوش مصنوعی توسط ادمین اصلی برای همه خاموش شده است.", "AI translation has been turned off for everyone by the main admin."))
        }
        val user = AuthRepository.currentUser()
            ?: throw IllegalStateException(AppLang.t("برای هوش مصنوعی برنامه ابتدا وارد حساب شوید.", "Sign in first to use the app AI."))
        val token = user.getIdToken(false).await().token
            ?: throw IllegalStateException(AppLang.t("توکن ورود در دسترس نیست.", "The sign-in token isn't available."))
        val reply = withContext(Dispatchers.IO) {
            val body = JSONObject().put("mode", "translate").put("text", text).put("from", from).put("to", to)
                .put("extra", (TranslateSettings.aiExtra(ctx) + " " + TranslateGlossary.hint).trim())
            val r = TranslateHttp.request(
                URL_AI, "POST",
                mapOf("Content-Type" to "application/json; charset=utf-8", "Authorization" to "Bearer $token"),
                body.toString(), 15_000, 60_000
            )
            val json = try { JSONObject(r.body) } catch (_: Exception) { null }
            val out = json?.optString("translation").orEmpty()
            if (r.code in 200..299 && out.isNotBlank()) {
                AppReply(out.trim(), "")
            } else {
                AppReply(null, (json?.optString("error").orEmpty()).ifBlank { "HTTP ${r.code}" })
            }
        }
        reply.ok?.let { return it }
        // سرور هنوز حالت «translate» را نمی‌شناسد؛ برای مقصد فارسی از حالت قدیمی «متن» استفاده می‌کنیم
        if (to == "fa") {
            val old = AiTranslateClient.translateText(text, "", emptyList())
            if (old.translation.isNotBlank()) return old.translation.trim()
        }
        throw IOException(
            reply.err + AppLang.t(
                "\n(سرور باید حالت translate را پشتیبانی کند؛ راهنما: docs/TRANSLATE_AI_SERVER.md)",
                "\n(The server must support the translate mode; guide: docs/TRANSLATE_AI_SERVER.md)"
            )
        )
    }

    private class AppReply(val ok: String?, val err: String)
}
