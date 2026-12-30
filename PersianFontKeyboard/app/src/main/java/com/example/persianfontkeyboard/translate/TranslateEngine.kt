package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.LiveTranslator
import com.example.persianfontkeyboard.dictionary.AppFeatures
import com.example.persianfontkeyboard.dictionary.AuthRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * مغز «موتور ترجمه». همهٔ بخش‌های برنامه (آیکون‌های ترجمه و صفحهٔ موتور ترجمه) فقط از همین‌جا ترجمه می‌گیرند.
 *
 * روند: ۱) تشخیص زبان مبدأ  ۲) ترجمه‌های قبلی/اصلاح‌های کاربر  ۳) اگر متن به خط باستانی بود، دیکشنری‌های دبیره‌ها
 * ۴) موتورها به ترتیب و طبق «حالت» تنظیم‌شده (آفلاین، آنلاین، هوش مصنوعی) تا اولین موفقیت.
 */
object TranslateEngine {

    class Result(
        val text: String,
        val from: String,
        val to: String,
        val engineId: String,
        val engineTitle: String,
        val offline: Boolean,
        val ms: Long,
        val cached: Boolean
    )

    class Failure(message: String, val details: List<String>) : Exception(message)

    private val engines: Map<String, TEngine> = listOf(
        DictEngine, UserPackEngine, TinyTranslateEngine, MlKitEngine, MicrosoftEngine, MyMemoryEngine, LibreEngine, AiLocalEngine, AiCustomEngine, AiAppEngine
    ).associateBy { it.id }

    fun engine(id: String): TEngine? = engines[id]

    private class Plan(val list: List<TEngine>, val notes: List<String>)

    private suspend fun plan(ctx: Context, from: String, to: String, only: String?, live: Boolean = false): Plan {
        val notes = ArrayList<String>()
        val online = TranslateHttp.isOnline(ctx)
        var ids: List<String> = if (only != null) listOf(only) else
            TranslateSettings.order(ctx).filter { TranslateSettings.enabled(ctx, it) }
        if (only == null) {
            ids = when (TranslateSettings.mode(ctx)) {
                TranslateSettings.MODE_OFFLINE_ONLY -> ids.filter { TEngineIds.isOffline(it) }
                TranslateSettings.MODE_ONLINE_ONLY -> ids.filter { !TEngineIds.isOffline(it) }
                TranslateSettings.MODE_AI_ONLY -> ids.filter { TEngineIds.isAi(it) }
                TranslateSettings.MODE_ONLINE_FIRST ->
                    ids.filter { !TEngineIds.isOffline(it) } + ids.filter { TEngineIds.isOffline(it) }
                else -> ids
            }
        }
        // پخش زنده باید همگام بماند: مدل گوشی اگر انتخاب اول کاربر نیست، آخرین چاره است
        if (live && only == null && ids.firstOrNull() != TEngineIds.AI_LOCAL && TEngineIds.AI_LOCAL in ids) {
            ids = ids - TEngineIds.AI_LOCAL + TEngineIds.AI_LOCAL
        }
        val out = ArrayList<TEngine>()
        for (id in ids) {
            val e = engines[id] ?: continue
            if (!TEngineIds.isOffline(id) && !online) {
                notes.add(TEngineIds.title(id) + ": " + AppLang.t("اینترنت وصل نیست", "no internet connection"))
                continue
            }
            if (only == null && EngineHealth.cooling(id)) {
                notes.add(TEngineIds.title(id) + ": " + AppLang.t("چند دقیقه کنار گذاشته شد (سقف یا کلید نامعتبر)", "paused for a few minutes (limit or invalid key)"))
                continue
            }
            if (!e.available(ctx, from, to)) {
                if (id == TEngineIds.AI_APP && from != to && AuthRepository.isSignedIn() && !AppFeatures.translateAiEnabled()) {
                    notes.add(TEngineIds.title(id) + ": " + AppLang.t("توسط ادمین اصلی برای همه خاموش شده است", "turned off for everyone by the main admin"))
                }
                continue
            }
            out.add(e)
        }
        return Plan(out, notes)
    }

    /**
     * @param fromReq کد زبان مبدأ یا [TranslateLangs.AUTO]
     * @param only اگر داده شود فقط همین موتور استفاده می‌شود (برای آزمایش و مقایسه)
     * @param useHistory ترجمه‌های قبلی/اصلاح‌های کاربر استفاده شوند؟
     * @param record نتیجه در تاریخچه ذخیره شود؟ (به شرط روشن‌بودن «ذخیرهٔ تاریخچه»)
     */
    suspend fun translate(
        ctx: Context,
        text: String,
        fromReq: String,
        toReq: String,
        only: String? = null,
        useHistory: Boolean = true,
        record: Boolean = true,
        live: Boolean = false
    ): Result {
        val app = ctx.applicationContext
        val t = text.trim()
        if (t.isEmpty()) throw Failure(AppLang.t("متنی برای ترجمه نیست.", "There is no text to translate."), emptyList())
        val started = System.currentTimeMillis()
        val from = if (fromReq == TranslateLangs.AUTO) TranslateDetect.detect(app, t) else fromReq

        if (from == toReq) {
            return Result(
                t, from, toReq, "same",
                AppLang.t("متن از پیش به همین زبان است", "The text is already in this language"),
                true, 0, false
            )
        }

        if (useHistory && only == null && TranslateSettings.reuseHistory(app)) {
            TranslateHistory.find(app, t, from, toReq)?.takeIf {
                // پس از تغییر لحن/کیفیت، ترجمهٔ ماشینی قدیمی tinytranslate دوباره ساخته می‌شود (اصلاح کاربر می‌ماند)
                it.user || it.engine != TEngineIds.TINY || it.ts >= TinyTranslateEngine.styleChangedAt(app)
            }?.let {
                return Result(
                    it.out, from, toReq, if (it.user) "user" else it.engine,
                    if (it.user) AppLang.t("اصلاح یا انتخاب شما (ذخیره‌شده)", "Your correction or pick (saved)")
                    else AppLang.t("ترجمهٔ قبلی (ذخیره‌شده)", "Previous translation (saved)"),
                    true, System.currentTimeMillis() - started, true
                )
            }
        }

        if (from == TranslateLangs.ANCIENT) return translateAncient(app, t, toReq, started, record)

        // تصحیح‌های تأییدشدهٔ جامعه (به‌جز حالت «فقط آفلاین»)
        if (only == null && useHistory && TranslateSettings.mode(app) != TranslateSettings.MODE_OFFLINE_ONLY && CommunityFixes.available(app)) {
            CommunityFixes.lookup(t, from, toReq)?.let { fix ->
                if (record && TranslateSettings.saveHistory(app)) TranslateHistory.add(app, t, fix, from, toReq, "community")
                return Result(
                    fix, from, toReq, "community",
                    AppLang.t("تصحیح تأییدشدهٔ جامعه", "Community-approved correction"),
                    false, System.currentTimeMillis() - started, true
                )
            }
        }

        // واژه‌نامهٔ اصطلاحات: اصطلاح‌هایی که در متن هستند
        val terms = TranslateGlossary.matches(app, t, toReq)
        terms.firstOrNull { it.src.equals(t, ignoreCase = true) }?.let {
            return Result(
                it.dst, from, toReq, "glossary", AppLang.t("واژه‌نامهٔ اصطلاحات شما", "Your glossary"),
                true, System.currentTimeMillis() - started, true
            )
        }
        TranslateGlossary.hint = TranslateGlossary.hintFor(terms)

        val plan = plan(app, from, toReq, only, live)
        val failures = ArrayList<String>(plan.notes)
        if (plan.list.isEmpty()) {
            throw Failure(
                AppLang.t(
                    "هیچ موتور فعالی برای ترجمهٔ ${TranslateLangs.nameOf(from)} به ${TranslateLangs.nameOf(toReq)} با تنظیمات و اتصال فعلی نیست.",
                    "No active engine can translate ${TranslateLangs.nameOf(from)} to ${TranslateLangs.nameOf(toReq)} with the current settings and connection."
                ),
                failures
            )
        }

        val sink = currentCoroutineContext()[PartialSink]
        for (e in plan.list) {
            try {
                val chunks = TranslateChunker.split(t, e.maxChunk)
                val outs = ArrayList<String>(chunks.size)
                val protect = terms.isNotEmpty() && !TEngineIds.isAi(e.id) && e.id != TEngineIds.DICT
                val keepVars = !TEngineIds.isAi(e.id) && e.id != TEngineIds.DICT && e.id != TEngineIds.USERPACK
                val isLast = e === plan.list.last()
                for (c in chunks) {
                    // متغیرها (%s، {name}، تگ‌ها …) پیش از ارسال نشانک می‌خورند و بعد برمی‌گردند
                    val ph = if (keepVars) Placeholders.protect(c.text) else null
                    val base = ph?.text ?: c.text
                    val input = if (protect) TranslateGlossary.protect(base, terms) else base
                    // در پخش زنده، مدل کند بعد از ۳۰ ثانیه جای خود را به موتور بعدی می‌دهد
                    var extra: CoroutineContext = EmptyCoroutineContext
                    if (live) extra += LiveMode
                    // نمایش تدریجی: تکه‌های قبلی + تکهٔ در حال ترجمه (وقتی متن نشانک ندارد)
                    if (sink != null && !protect && (ph == null || ph.items.isEmpty())) {
                        val before = outs.toList()
                        extra += PartialSink { part -> sink.onText(TranslateChunker.join(chunks.take(before.size + 1), before + part)) }
                    } else if (sink != null) {
                        extra += PartialSink { }
                    }
                    val raw = withContext(extra) {
                        if (live && e.id == TEngineIds.AI_LOCAL && !isLast)
                            kotlinx.coroutines.withTimeoutOrNull(30_000) { e.translate(app, input, from, toReq) }
                                ?: throw java.io.IOException("AI: too slow for live")
                        else e.translate(app, input, from, toReq)
                    }.trim()
                    var o = if (protect) TranslateGlossary.restore(raw, terms) else raw
                    if (ph != null && ph.items.isNotEmpty()) {
                        val r = Placeholders.restore(o, ph.items)
                        o = r.text
                        if (!r.complete && !isLast) throw IllegalStateException(AppLang.t("موتور متغیرهای متن را خراب کرد", "The engine broke the text variables"))
                    }
                    outs.add(o)
                }
                val joined = TranslateChunker.join(chunks, outs)
                if (joined.isBlank()) throw IllegalStateException(AppLang.t("پاسخ خالی بود", "The reply was empty"))
                EngineHealth.ok(e.id)
                if (!TEngineIds.isOffline(e.id)) TranslateUsage.add(app, e.id, t.length)
                if (record && TranslateSettings.saveHistory(app)) TranslateHistory.add(app, t, joined, from, toReq, e.id)
                return Result(
                    joined, from, toReq, e.id, TEngineIds.title(e.id), TEngineIds.isOffline(e.id),
                    System.currentTimeMillis() - started, false
                )
            } catch (ex: NoSuchElementException) {
                // دیکشنری/بسته واژه را نداشت؛ بی‌صدا به موتور بعدی (فقط در آزمایش تک‌موتور دلیل نشان داده می‌شود)
                if (only != null) failures.add(TEngineIds.title(e.id) + ": " + AppLang.t("این متن در داده‌های این موتور پیدا نشد", "this text isn't in this engine's data"))
            } catch (ex: TimeoutCancellationException) {
                failures.add(TEngineIds.title(e.id) + ": " + AppLang.t("زمان انتظار تمام شد", "timed out"))
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Throwable) {
                EngineHealth.fail(e.id, ex.message)
                failures.add(TEngineIds.title(e.id) + ": " + (ex.message ?: ex.javaClass.simpleName))
            }
        }
        throw Failure(
            AppLang.t("ترجمه انجام نشد.", "The translation failed."),
            failures
        )
    }

    private suspend fun translateAncient(app: Context, t: String, to: String, started: Long, record: Boolean): Result {
        val r = LiveTranslator.translate(app, t, null, AncientScript.OLD_PERSIAN)
        r.error?.let { throw Failure(it, emptyList()) }
        if (r.found == 0) {
            throw Failure(
                AppLang.t(
                    "هیچ‌کدام از واژه‌های این متن باستانی در دیکشنری‌های برنامه پیدا نشد.",
                    "None of the words of this ancient text were found in the app's dictionaries."
                ),
                emptyList()
            )
        }
        val title = AppLang.t("دیکشنری‌های دبیره‌ها (${r.found}/${r.total} واژه)", "Script dictionaries (${r.found}/${r.total} words)")
        if (to == "fa" || to == "en") {
            val out = if (to == "fa") r.persian else r.english
            return Result(out, TranslateLangs.ANCIENT, to, "anc", title, true, System.currentTimeMillis() - started, false)
        }
        // برای زبان‌های دیگر: اول انگلیسی، بعد انگلیسی به مقصد
        val next = translate(app, r.english, "en", to, useHistory = false, record = record)
        return Result(
            next.text, TranslateLangs.ANCIENT, to, "anc+" + next.engineId, title + " → " + next.engineTitle,
            next.offline, System.currentTimeMillis() - started, false
        )
    }

    /** همهٔ موتورهای فعال را هم‌زمان اجرا می‌کند تا کاربر ترجمه‌ها را کنار هم ببیند. */
    class Comparison(val results: List<Result>, val failures: List<String>)

    suspend fun compare(ctx: Context, text: String, fromReq: String, toReq: String): Comparison = coroutineScope {
        val app = ctx.applicationContext
        val t = text.trim()
        val from = if (fromReq == TranslateLangs.AUTO) TranslateDetect.detect(app, t) else fromReq
        if (from == TranslateLangs.ANCIENT) {
            val one = translate(app, t, from, toReq, useHistory = false, record = false)
            return@coroutineScope Comparison(listOf(one), emptyList())
        }
        val ids = TEngineIds.ALL.filter { TranslateSettings.enabled(app, it) }
        val jobs = ids.map { id ->
            async {
                try {
                    Pair<Result?, String?>(translate(app, t, from, toReq, only = id, useHistory = false, record = false), null)
                } catch (ce: TimeoutCancellationException) {
                    Pair<Result?, String?>(null, TEngineIds.title(id) + ": " + AppLang.t("زمان انتظار تمام شد", "timed out"))
                } catch (ce: CancellationException) {
                    throw ce
                } catch (ex: Failure) {
                    Pair<Result?, String?>(null, TEngineIds.title(id) + ": " + (ex.details.firstOrNull() ?: ex.message))
                } catch (ex: Throwable) {
                    Pair<Result?, String?>(null, TEngineIds.title(id) + ": " + (ex.message ?: ex.javaClass.simpleName))
                }
            }
        }
        val done = jobs.awaitAll()
        Comparison(done.mapNotNull { it.first }, done.mapNotNull { it.second })
    }

    /** ترجمه را کاربر انتخاب یا اصلاح کرده؛ از این به بعد همین ترجمه برای همین متن استفاده می‌شود. */
    fun remember(ctx: Context, src: String, out: String, from: String, to: String) {
        TranslateHistory.add(ctx.applicationContext, src, out, from, to, "user", user = true)
    }

    /** آزمایش یک موتور با یک جملهٔ ساده؛ نتیجه یا Failure. */
    suspend fun test(ctx: Context, id: String): Result =
        if (id == TEngineIds.DICT) {
            translate(ctx, "water", "en", "fa", only = id, useHistory = false, record = false)
        } else if (id == TEngineIds.USERPACK) {
            val s = withContext(Dispatchers.IO) { TranslatePacks.anySample(ctx.applicationContext) }
                ?: throw Failure(AppLang.t("هنوز بسته‌ای اضافه نشده یا همه خاموش‌اند.", "No pack has been added yet, or all are off."), emptyList())
            translate(ctx, s.first, s.second, s.third, only = id, useHistory = false, record = false)
        } else {
            translate(ctx, "Hello, how are you?", "en", "fa", only = id, useHistory = false, record = false)
        }
}
