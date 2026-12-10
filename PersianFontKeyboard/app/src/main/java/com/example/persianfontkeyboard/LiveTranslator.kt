package com.example.persianfontkeyboard

import android.content.Context
import com.example.persianfontkeyboard.dictionary.AppFeatures
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.SmartTranslateEngine
import com.example.persianfontkeyboard.dictionary.TranslationSource
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.translate.TEngineIds
import com.example.persianfontkeyboard.translate.TranslateDetect
import com.example.persianfontkeyboard.translate.TranslateEngine
import com.example.persianfontkeyboard.translate.TranslateHttp
import com.example.persianfontkeyboard.translate.TranslateSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.WeakHashMap

/**
 * «ترجمهٔ زنده» در صفحهٔ تبدیل متن به دبیره‌های باستانی.
 *
 * ۱) تشخیص خودکار خط: از روی بلوک Unicode نشانه‌ها (پارسی باستان، اوستایی، پارتی، پهلوی سنگ‌نبشته‌ای،
 *    پهلوی زبوری، مانوی، آرامی امپراتوری). پهلوی کتابی و دبیره ایرانی یونی‌کد اختصاصی ندارند (روی عبری/PUA
 *    و حروف لاتین ساخته شده‌اند)، پس برای آن‌ها تشخیص خودکار انجام نمی‌شود و همان دبیرهٔ مقصدِ انتخاب‌شده
 *    به‌کار می‌رود.
 * ۲) زبان از روی خط (و جدول زبان‌های برنامه) تعیین می‌شود.
 * ۳) ترجمه واژه‌به‌واژه است و برای هر واژه به این ترتیب پیش می‌رود (تا اولین موفقیت):
 *      ① دیکشنری‌های آفلاین برنامه (فرهنگ واژگان)           — [translate]، سریع و بدون اینترنت
 *      ② دیکشنری آنلاین (واژگان تأییدشدهٔ فرهنگ واژگان)     — [translateSmart]
 *      ③ موتور ترجمه (ML Kit / مایکروسافت / MyMemory / …)   — فقط برای متن فارسی/لاتینی که کاربر نوشته
 *      ④ هوش مصنوعی برنامه (با حافظهٔ یادگیرنده)           — برای هرچه تا این‌جا پیدا نشد
 *    واژه‌ای که هیچ‌کدام پیدایش نکنند به‌صورت آوانویسی داخل ‹ › می‌آید.
 *    ترجمهٔ مرحلهٔ ③ و ④ تقریبی است و با «*» علامت می‌خورد.
 *
 * مرحلهٔ ② تا ④ پس از ۱ ثانیه آرام‌ماندنِ تایپ و در پس‌زمینه اجرا می‌شوند و نتیجه از راه [Sink] به صفحه می‌رسد؛
 * پس تایپ هیچ‌وقت منتظر شبکه نمی‌ماند. «حالت» موتور ترجمه ([TranslateSettings.mode]) هم رعایت می‌شود:
 * در «فقط آفلاین» هیچ درخواست شبکه‌ای فرستاده نمی‌شود.
 */
object LiveTranslator {

    /** نتیجهٔ تشخیص خط و زبان. [auto] = true یعنی از روی کدپوینت‌های Unicode تشخیص داده شده است. */
    data class Detection(
        val script: AncientScript,
        val auto: Boolean,
        val languageName: String
    )

    /** منبعی که ترجمهٔ یک واژه از آن آمده است. */
    enum class Tier { OFFLINE, ONLINE_DICT, ENGINE, AI }

    data class Result(
        val detection: Detection,
        val persian: String,
        val english: String,
        /** تعداد واژه‌های متن */
        val total: Int,
        /** تعداد واژه‌هایی که معنی گرفتند (از هر منبعی) */
        val found: Int,
        /** اگر خطایی رخ داده باشد، پیام آن */
        val error: String? = null,
        /** شمار واژه‌های ترجمه‌شده به تفکیک منبع */
        val tiers: Map<Tier, Int> = emptyMap(),
        /** شمار واژه‌هایی که ترجمهٔ تقریبی دارند (موتور ترجمه یا هوش مصنوعی) */
        val approx: Int = 0,
        /** شمار واژه‌هایی که هنوز معنی ندارند */
        val unresolved: Int = 0,
        /** پیام خطای هوش مصنوعی (اگر فراخوانی شد و شکست خورد) */
        val aiError: String? = null
    )

    // ───────────────────────── گزینه‌های مرحلهٔ دوم ─────────────────────────

    /** کدام منبع‌های «پس از دیکشنری آفلاین» روشن‌اند. دیکشنری آفلاین همیشه روشن است. */
    class SmartOptions(val onlineDict: Boolean, val engine: Boolean, val ai: Boolean) {
        val any: Boolean get() = onlineDict || engine || ai
    }

    const val OPT_ONLINE_DICT = "online_dict"
    const val OPT_ENGINE = "engine"
    const val OPT_AI = "ai"
    private const val SMART_PREFS = "live_translate_smart"
    private const val SMART_DEBOUNCE_MS = 1000L
    private const val SMART_BUDGET_MS = 20_000L

    fun smartOptions(ctx: Context): SmartOptions {
        val p = ctx.applicationContext.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
        return SmartOptions(
            onlineDict = p.getBoolean(OPT_ONLINE_DICT, true),
            engine = p.getBoolean(OPT_ENGINE, true),
            ai = p.getBoolean(OPT_AI, true)
        )
    }

    fun setSmartOption(ctx: Context, key: String, on: Boolean) {
        ctx.applicationContext.getSharedPreferences(SMART_PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(key, on).apply()
    }

    /** گیرندهٔ نتیجهٔ مرحلهٔ دوم (روی نخ اصلی صدا زده می‌شود). */
    fun interface Sink {
        fun onSmartResult(result: Result)
    }

    private val sinks = WeakHashMap<Context, Sink>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var smartJob: Job? = null

    /** صفحه‌ای که با [translate] (و Context خودش) ترجمه می‌گیرد، نتیجهٔ مرحلهٔ دوم را از این راه می‌گیرد. */
    fun registerSink(ctx: Context, sink: Sink) {
        synchronized(sinks) { sinks[ctx] = sink }
    }

    fun unregisterSink(ctx: Context) {
        synchronized(sinks) { sinks.remove(ctx) }
        smartJob?.cancel()
    }

    // ───────────────────────── تشخیص خط ─────────────────────────

    // جداکنندهٔ واژه در پارسی باستان (U+103D0) هم مثل فاصله است
    private fun isSeparator(cp: Int): Boolean = Character.isWhitespace(cp) || cp == 0x103D0

    private val TRAIL = Regex("^(.*?)([.,;:!?،؛؟»)\\]]*)$")
    private val MEANING_SEP = Regex("[،,؛;/|\\n]+")

    /** دبیره‌ای که فقط از روی Unicode قابل تشخیص است؛ پهلوی کتابی و ایرانی عمداً نیستند. */
    private fun unicodeScriptOf(cp: Int): AncientScript? = when (cp) {
        in 0x103A0..0x103DF -> AncientScript.OLD_PERSIAN
        in 0x10B00..0x10B3F, 0xFBCE -> AncientScript.AVESTAN
        in 0x10B40..0x10B5F -> AncientScript.INSCR_PARTHIAN
        in 0x10B60..0x10B7F -> AncientScript.INSCR_PAHLAVI
        in 0x10B80..0x10BAF -> AncientScript.PSALTER_PAHLAVI
        in 0x10AC0..0x10AFF -> AncientScript.MANICHAEAN
        in 0x10840..0x1085F -> AncientScript.IMPERIAL_ARAMAIC
        in 0x10F00..0x10F2F -> AncientScript.OLD_SOGDIAN
        in 0x10F30..0x10F6F -> AncientScript.SOGDIAN
        in 0x10FB0..0x10FDF -> AncientScript.CHORASMIAN
        in 0x10FE0..0x10FFF -> AncientScript.ELYMAIC
        else -> null
    }

    fun languageNameOf(script: AncientScript): String = when (script) {
        AncientScript.OLD_PERSIAN -> AppLang.t("پارسی باستان", "Old Persian")
        AncientScript.AVESTAN -> AppLang.t("اوستایی", "Avestan")
        AncientScript.INSCR_PARTHIAN -> AppLang.t("پارتی (اشکانی)", "Parthian (Arsacid)")
        AncientScript.INSCR_PAHLAVI,
        AncientScript.PSALTER_PAHLAVI,
        AncientScript.BOOK_PAHLAVI -> AppLang.t("پارسی میانه (پهلوی)", "Middle Persian (Pahlavi)")
        AncientScript.MANICHAEAN -> AppLang.t(
            "ایرانی میانهٔ مانوی (پارسی میانه، پارتی یا سغدی)",
            "Manichaean Middle Iranian (Middle Persian, Parthian or Sogdian)"
        )
        AncientScript.IMPERIAL_ARAMAIC -> AppLang.t("آرامی", "Aramaic")
        AncientScript.OLD_SOGDIAN -> AppLang.t("سغدی باستان", "Old Sogdian")
        AncientScript.SOGDIAN -> AppLang.t("سغدی", "Sogdian")
        AncientScript.CHORASMIAN -> AppLang.t("خوارزمی", "Khwarezmian")
        AncientScript.ELYMAIC -> AppLang.t("الیمایی", "Elymaic")
        AncientScript.IRANI -> AppLang.t("فارسی و زبان‌های ایرانی (با دبیره ایرانی)", "Persian and Iranian languages (in Iranian script)")
    }

    /**
     * خط را از روی نشانه‌های متن تشخیص می‌دهد؛ دبیره‌ای که بیشترین نشانه را دارد برنده است.
     * اگر هیچ نشانهٔ قابل‌تشخیصی نبود (مثلاً پهلوی کتابی یا دبیره ایرانی)، [fallback] برمی‌گردد.
     */
    fun detect(text: String, fallback: AncientScript): Detection {
        val counts = HashMap<AncientScript, Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            unicodeScriptOf(cp)?.let { counts[it] = (counts[it] ?: 0) + 1 }
            i += Character.charCount(cp)
        }
        val best = counts.maxByOrNull { it.value }?.key
        return if (best != null) Detection(best, true, languageNameOf(best))
        else Detection(fallback, false, languageNameOf(fallback))
    }

    // ───────────────────────── ابزارهای واژه ─────────────────────────

    private class Piece(val text: String, val separator: Boolean)

    private fun pieces(text: String): List<Piece> {
        val out = ArrayList<Piece>()
        val sb = StringBuilder()
        var sepMode: Boolean? = null
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            val sep = isSeparator(cp)
            if (sepMode != null && sep != sepMode) {
                out.add(Piece(sb.toString(), sepMode))
                sb.setLength(0)
            }
            sepMode = sep
            sb.append(text, i, i + n)
            i += n
        }
        if (sepMode != null && sb.isNotEmpty()) out.add(Piece(sb.toString(), sepMode))
        return out
    }

    private fun firstMeaning(s: String): String =
        s.split(MEANING_SEP).map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    private fun translit(token: String, script: AncientScript, persian: Boolean): String = try {
        val r = ScriptReverse.reverse(token, script)
        if (persian) r.persian
        else if (script == AncientScript.IRANI) IraniDabireh.toPlainLatin(r.latin)
        else r.latin
    } catch (_: Exception) {
        token
    }

    private fun hasPersian(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' }

    /** واژهٔ فارسی/لاتینیِ ساده (بدون نشانهٔ باستانی، عبری یا PUA) که موتور ترجمه بتواند بفهمد. */
    private fun isPlainWord(s: String): Boolean {
        if (s.isEmpty() || s.length > 60) return false
        var letters = 0
        for (ch in s) {
            val c = ch.code
            if (c in 0x0590..0x05FF || c in 0xE000..0xF8FF || Character.isSurrogate(ch)) return false
            if (Character.isLetter(ch)) letters++
        }
        return letters > 0
    }

    /** پیراستن نشانه‌گذاری پایان واژه (نقطه، ویرگول …) */
    private fun cleanToken(s: String): String =
        TRAIL.matchEntire(s)?.groupValues?.get(1)?.ifEmpty { s } ?: s

    // ───────────────────────── هستهٔ ترجمه ─────────────────────────

    private class Slot(val text: String, val separator: Boolean) {
        var core: String = ""
        var tail: String = ""
        var src: String? = null
        var fa: String = ""
        var en: String = ""
        var tier: Tier? = null
        /** ستارهٔ «ترجمهٔ تقریبی» کنار معنی فارسی / انگلیسی */
        var faMark: Boolean = false
        var enMark: Boolean = false
        /** واژه در دیکشنری هست (حتی اگر معنی‌اش خالی باشد) یا از یک منبع معنی گرفته */
        var hit: Boolean = false
    }

    private fun resolved(s: Slot): Boolean = s.fa.isNotEmpty() || s.en.isNotEmpty()

    private fun fill(s: Slot, fa: String, en: String, tier: Tier, markFa: Boolean, markEn: Boolean) {
        val f = firstMeaning(fa)
        val e = firstMeaning(en)
        if (f.isEmpty() && e.isEmpty()) return
        s.fa = f
        s.en = e
        s.tier = tier
        s.faMark = markFa && f.isNotEmpty()
        s.enMark = markEn && e.isNotEmpty()
        s.hit = true
    }

    /**
     * فقط مرحلهٔ ① (دیکشنری آفلاین)؛ سریع است و برای هر بار تایپ صدا زده می‌شود.
     * اگر [ctx] یک صفحه باشد که با [registerSink] ثبت شده و واژهٔ نایافته داشته باشیم، مرحلهٔ ② تا ④ پس از
     * ۱ ثانیه در پس‌زمینه شروع می‌شود و نتیجه به [Sink] می‌رسد.
     *
     * @param text متن دبیرهٔ تبدیل‌شده (همان که در «نمایش متن به دبیره» دیده می‌شود)
     * @param source متن اولیه‌ای که کاربر نوشته (برای تطبیق با آوانگاری دیکشنری)؛ اگر متن مستقیم از
     *               ویرایشگر درج شده باشد null است.
     * @param fallbackScript دبیرهٔ مقصدِ انتخاب‌شده
     */
    suspend fun translate(
        ctx: Context,
        text: String,
        source: String?,
        fallbackScript: AncientScript
    ): Result {
        val sink = synchronized(sinks) { sinks[ctx] }
        if (sink != null) smartJob?.cancel()   // تایپ تازه، کار نیمه‌تمام قبلی را بی‌اعتبار می‌کند
        val app = ctx.applicationContext
        val r = runPipeline(app, text, source, fallbackScript, null)
        if (sink != null && r.error == null && r.unresolved > 0) {
            val opts = smartOptions(app)
            if (opts.any) {
                smartJob = scope.launch {
                    delay(SMART_DEBOUNCE_MS)
                    val full = runPipeline(app, text, source, fallbackScript, opts)
                    withContext(Dispatchers.Main) { sink.onSmartResult(full) }
                }
            }
        }
        return r
    }

    /** مرحلهٔ ① تا ④ با هم (برای جاهایی که خودشان منتظر نتیجه می‌مانند). */
    suspend fun translateSmart(
        ctx: Context,
        text: String,
        source: String?,
        fallbackScript: AncientScript,
        options: SmartOptions = smartOptions(ctx)
    ): Result = runPipeline(ctx.applicationContext, text, source, fallbackScript, options)

    private suspend fun runPipeline(
        app: Context,
        text: String,
        source: String?,
        fallbackScript: AncientScript,
        smart: SmartOptions?
    ): Result {
        val detection = detect(text, fallbackScript)
        if (text.isBlank()) return Result(detection, "", "", 0, 0)
        val script = detection.script
        return try {
            val repo = DictionaryRepository.get(app)
            repo.ensureSeeded()

            val parts = pieces(text)
            // اگر شمار واژه‌های متن اولیه و دبیره برابر باشد، هر واژه با واژهٔ اولیهٔ خودش هم جستجو می‌شود
            val srcTokens = source?.split(Regex("\\s+"))?.filter { it.isNotEmpty() }.orEmpty()
            val wordCount = parts.count { !it.separator }
            val useSource = srcTokens.size == wordCount

            // ① دیکشنری‌های آفلاین
            val slots = ArrayList<Slot>(parts.size)
            var index = 0
            for (p in parts) {
                val s = Slot(p.text, p.separator)
                slots.add(s)
                if (p.separator) continue
                val m = TRAIL.matchEntire(p.text)
                s.core = m?.groupValues?.get(1)?.ifEmpty { p.text } ?: p.text
                s.tail = if (m != null && m.groupValues[1].isNotEmpty()) m.groupValues[2] else ""
                val srcToken = if (useSource) srcTokens[index] else null
                s.src = srcToken
                index++

                var hit: WordEntity? = repo.lookupToken(s.core, script)
                if (hit == null && srcToken != null) hit = repo.lookupToken(srcToken, script)
                if (hit != null) {
                    s.hit = true
                    s.fa = firstMeaning(hit.farsi)
                    s.en = firstMeaning(hit.english)
                    if (resolved(s)) s.tier = Tier.OFFLINE
                }
            }
            // ① (ادامه) دیکشنری‌های برنامه برای خودِ واژهٔ فارسی/انگلیسی که کاربر نوشته (فارسی ⇄ انگلیسی)
            for (s in slots) {
                if (s.separator || resolved(s)) continue
                val q = plainSource(s) ?: continue
                val t = viaEngine(app, listOf(TEngineIds.DICT), q, Long.MAX_VALUE) ?: continue
                fill(s, t.fa, t.en, Tier.OFFLINE, false, false)
            }

            var aiError: String? = null
            if (smart != null && smart.any && slots.any { !it.separator && !resolved(it) }) {
                aiError = enhance(app, slots, script, smart)
            }
            build(slots, detection, script, aiError)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result(detection, "", "", 0, 0, e.message ?: AppLang.t("خطای نامشخص", "Unknown error"))
        }
    }

    private fun plainSource(s: Slot): String? {
        val raw = s.src ?: return null
        val c = cleanToken(raw)
        return c.takeIf { isPlainWord(it) }
    }

    private fun build(slots: List<Slot>, detection: Detection, script: AncientScript, aiError: String?): Result {
        val fa = StringBuilder()
        val en = StringBuilder()
        val tiers = HashMap<Tier, Int>()
        var total = 0
        var found = 0
        var approx = 0
        for (s in slots) {
            if (s.separator) {
                // جداکنندهٔ پارسی باستان در فونت گوشی دیده نمی‌شود؛ فاصلهٔ معمولی می‌گذاریم
                val sepText = if (s.text.contains("\uD800\uDFD0")) " " else s.text
                fa.append(sepText)
                en.append(sepText)
                continue
            }
            total++
            if (resolved(s)) {
                found++
                s.tier?.let { tiers[it] = (tiers[it] ?: 0) + 1 }
                if (s.faMark || s.enMark) approx++
            }
            fa.append(
                when {
                    s.fa.isNotEmpty() -> s.fa + (if (s.faMark) "*" else "")
                    s.hit -> "—"
                    else -> "‹" + translit(s.core, script, true) + "›"
                }
            ).append(s.tail)
            en.append(
                when {
                    s.en.isNotEmpty() -> s.en + (if (s.enMark) "*" else "")
                    s.hit -> "—"
                    else -> "‹" + translit(s.core, script, false) + "›"
                }
            ).append(s.tail)
        }
        return Result(
            detection, fa.toString(), en.toString(), total, found, null,
            tiers, approx, total - found, aiError
        )
    }

    // ───────────────────────── مرحلهٔ ② تا ④ ─────────────────────────

    /** برمی‌گرداند پیام خطای هوش مصنوعی (اگر شکست خورد)، وگرنه null. */
    private suspend fun enhance(app: Context, slots: List<Slot>, script: AncientScript, o: SmartOptions): String? {
        val mode = TranslateSettings.mode(app)
        val deadline = System.currentTimeMillis() + SMART_BUDGET_MS
        val online = try { TranslateHttp.isOnline(app) } catch (_: Throwable) { false }
        fun pending(): List<Slot> = slots.filter { !it.separator && !resolved(it) }
        var aiError: String? = null

        // ② دیکشنری آنلاین
        val onlineDictOk = o.onlineDict && online &&
            mode != TranslateSettings.MODE_OFFLINE_ONLY && mode != TranslateSettings.MODE_AI_ONLY
        if (onlineDictOk) {
            val todo = pending()
            if (todo.isNotEmpty()) {
                val toks = todo.map { SmartTranslateEngine.TokenInput(it.core, it.src ?: translit(it.core, script, false)) }
                val out = try {
                    SmartTranslateEngine.translate(app, toks, script, "", TranslationSource.ONLINE, false, script.title)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
                if (out != null && out.words.size == todo.size) {
                    todo.forEachIndexed { i, s ->
                        val g = out.words[i]
                        if (g.origin == SmartTranslateEngine.Origin.NONE) return@forEachIndexed
                        // اگر فارسیِ واژه خالی بوده، دیکشنری انگلیسی را جای آن گذاشته؛ در کادر فارسی نشانش نمی‌دهیم
                        val fa = if (hasPersian(g.fa)) g.fa else ""
                        val tier = if (g.origin == SmartTranslateEngine.Origin.ONLINE) Tier.ONLINE_DICT else Tier.OFFLINE
                        fill(s, fa, g.en, tier, false, false)
                    }
                }
            }
        }

        // ③ موتور ترجمه (فقط برای واژهٔ فارسی/لاتینی که کاربر نوشته؛ موتور ماشینی خطوط باستانی را نمی‌فهمد)
        if (o.engine && mode != TranslateSettings.MODE_AI_ONLY) {
            val ids = engineIds(app, mode, online)
            if (ids.isNotEmpty()) {
                var calls = 0
                for (s in pending()) {
                    if (calls >= 12 || System.currentTimeMillis() > deadline) break
                    val q = plainSource(s) ?: continue
                    calls++
                    val t = viaEngine(app, ids, q, deadline) ?: continue
                    // فقط سمتی که ماشین ترجمه کرده ستاره می‌گیرد؛ سمتِ خودِ واژهٔ کاربر همان است که نوشته
                    fill(s, t.fa, t.en, Tier.ENGINE, t.faTranslated, t.enTranslated)
                }
            }
        }

        // ④ هوش مصنوعی برنامه (برای هرچه پیدا نشد)؛ نتیجه در حافظهٔ یادگیرنده می‌ماند
        val aiOk = o.ai && online &&
            mode != TranslateSettings.MODE_OFFLINE_ONLY &&
            AuthRepository.isSignedIn() && AppFeatures.translateAiEnabled()
        if (aiOk && System.currentTimeMillis() < deadline) {
            val todo = pending()
            if (todo.isNotEmpty()) {
                val toks = todo.map { SmartTranslateEngine.TokenInput(it.core, it.src ?: translit(it.core, script, false)) }
                val out = try {
                    SmartTranslateEngine.translate(app, toks, script, "", TranslationSource.AI, true, script.title)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    aiError = e.message
                    null
                }
                if (out != null) {
                    aiError = out.aiError
                    if (out.words.size == todo.size) {
                        todo.forEachIndexed { i, s ->
                            val g = out.words[i]
                            if (g.origin == SmartTranslateEngine.Origin.NONE) return@forEachIndexed
                            val fa = if (hasPersian(g.fa)) g.fa else ""
                            // حافظهٔ یادگیرنده ممکن است نتیجهٔ هوش مصنوعیِ دفعات قبل باشد؛ پس آن هم تقریبی علامت می‌خورد
                            val tier = if (g.origin == SmartTranslateEngine.Origin.MEMORY) Tier.OFFLINE else Tier.AI
                            fill(s, fa, g.en, tier, true, true)
                        }
                    }
                }
            }
        }
        return aiError
    }

    /** موتورهای ترجمهٔ غیرهوش‌مصنوعی طبق ترتیب و روشن/خاموشِ صفحهٔ «موتور ترجمه» و «حالت» آن. */
    private fun engineIds(app: Context, mode: Int, online: Boolean): List<String> {
        var ids = TranslateSettings.order(app).filter {
            TranslateSettings.enabled(app, it) && !TEngineIds.isAi(it) && it != TEngineIds.DICT
        }
        ids = when (mode) {
            TranslateSettings.MODE_OFFLINE_ONLY -> ids.filter { TEngineIds.isOffline(it) }
            TranslateSettings.MODE_ONLINE_ONLY -> ids.filter { !TEngineIds.isOffline(it) }
            TranslateSettings.MODE_ONLINE_FIRST ->
                ids.filter { !TEngineIds.isOffline(it) } + ids.filter { TEngineIds.isOffline(it) }
            else -> ids
        }
        return if (online) ids else ids.filter { TEngineIds.isOffline(it) }
    }

    private class Trans(val fa: String, val en: String, val faTranslated: Boolean, val enTranslated: Boolean)

    // کلید کش شامل فهرست موتورها هم هست تا ترجمهٔ تقریبیِ یک موتور، جای پاسخ دقیق دیکشنری ننشیند
    private val engineCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 200
    }

    private suspend fun detectLang(app: Context, q: String): String? = try {
        TranslateDetect.detect(app, q).takeIf { it.isNotBlank() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        null
    }

    /**
     * واژهٔ فارسی/لاتینیِ [q] را با موتورهای [ids] به فارسی و انگلیسی برمی‌گرداند.
     * null اگر هیچ ترجمهٔ تازه‌ای به‌دست نیامد.
     */
    private suspend fun viaEngine(app: Context, ids: List<String>, q: String, deadline: Long): Trans? {
        val from = detectLang(app, q) ?: return null
        var fa = if (from == "fa") q else ""
        var en = if (from == "en") q else ""
        var faT = false
        var enT = false
        if (from != "fa") {
            val t = engineText(app, ids, q, from, "fa", deadline)
            if (t != null) { fa = t; faT = true }
        }
        if (from != "en") {
            val t = engineText(app, ids, q, from, "en", deadline)
            if (t != null) { en = t; enT = true }
        }
        return if (faT || enT) Trans(fa, en, faT, enT) else null
    }

    private suspend fun engineText(
        app: Context, ids: List<String>, q: String, from: String, to: String, deadline: Long
    ): String? {
        val key = ids.joinToString(",") + "|" + from + ">" + to + "|" + q
        synchronized(engineCache) { engineCache[key] }?.let { return it }
        for (id in ids) {
            if (System.currentTimeMillis() > deadline) return null
            val r = try {
                withTimeoutOrNull(8_000L) {
                    TranslateEngine.translate(app, q, from, to, only = id, useHistory = false, record = false)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
            val t = r?.text?.trim().orEmpty()
            // ترجمه‌ای که با خودِ واژه یکی باشد ترجمه نیست (مثلاً آوانگاری ناشناخته)
            if (t.isNotEmpty() && !t.equals(q, ignoreCase = true)) {
                synchronized(engineCache) { engineCache[key] = t }
                return t
            }
        }
        return null
    }

    // ───────────────────────── متن راهنمای زیر ترجمه ─────────────────────────

    /** متن راهنمای زیر کادر ترجمه، با شمارش واژه‌ها به تفکیک منبع. */
    fun describe(r: Result): String {
        if (r.error != null) return AppLang.t("ترجمه انجام نشد: ${r.error}", "Translation failed: ${r.error}")
        if (r.total == 0) return ""
        val sb = StringBuilder()
        if (r.found == 0) {
            sb.append(AppLang.t(
                "هیچ‌یک از واژه‌ها پیدا نشد؛ آوانویسی آن‌ها داخل ‹ › آمده است. ",
                "None of the words were found; their transcription is shown inside ‹ ›. "
            ))
            sb.append(AppLang.t(
                "با «ثبت این واژه در فرهنگ واژگان» می‌توانید واژه را اضافه کنید.",
                "With “Add this word to the dictionary” you can add the word."
            ))
        } else {
            val parts = ArrayList<String>()
            (r.tiers[Tier.OFFLINE] ?: 0).takeIf { it > 0 }?.let { parts.add(AppLang.t("$it از دیکشنری آفلاین", "$it from the offline dictionary")) }
            (r.tiers[Tier.ONLINE_DICT] ?: 0).takeIf { it > 0 }?.let { parts.add(AppLang.t("$it از دیکشنری آنلاین", "$it from the online dictionary")) }
            (r.tiers[Tier.ENGINE] ?: 0).takeIf { it > 0 }?.let { parts.add(AppLang.t("$it از موتور ترجمه", "$it from the translation engine")) }
            (r.tiers[Tier.AI] ?: 0).takeIf { it > 0 }?.let { parts.add(AppLang.t("$it از هوش مصنوعی", "$it from AI")) }
            sb.append(AppLang.t("${r.found} از ${r.total} واژه ترجمه شد", "${r.found} of ${r.total} words were translated"))
            if (parts.isNotEmpty()) sb.append(" (").append(parts.joinToString(AppLang.t("، ", ", "))).append(")")
            sb.append(". ")
            sb.append(AppLang.t(
                "ترتیب جستجو: دیکشنری آفلاین ← دیکشنری آنلاین ← موتور ترجمه ← هوش مصنوعی. ",
                "Search order: offline dictionary → online dictionary → translation engine → AI. "
            ))
            if (r.approx > 0) {
                sb.append(AppLang.t(
                    "معنی‌های دارای «*» ترجمهٔ تقریبیِ موتور ترجمه یا هوش مصنوعی‌اند و ممکن است غلط باشند؛ با «ثبت این واژه در فرهنگ واژگان» می‌توانید معنی درست را ذخیره کنید. ",
                    "Meanings marked with “*” are approximate translations from the translation engine or AI and may be wrong; with “Add this word to the dictionary” you can save the correct meaning. "
                ))
            }
            if (r.unresolved > 0) {
                sb.append(AppLang.t(
                    "واژه‌های نایافته به‌صورت آوانویسی داخل ‹ › آمده‌اند.",
                    "Words not found are shown as transcription inside ‹ ›."
                ))
            }
        }
        r.aiError?.takeIf { it.isNotBlank() }?.let {
            sb.append("\n").append(AppLang.t("هوش مصنوعی: $it", "AI: $it"))
        }
        return sb.toString().trim()
    }
}
