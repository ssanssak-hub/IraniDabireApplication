package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.GlyphLearning
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/**
 * ذخیره و بارگذاری «یادگیری» به‌صورت یک فایل JSON، تا کاربر بتواند یادگیری خودش را نگه دارد/بدهد
 * و از فایل دیگران برای بهتر شدن سیستم خودش استفاده کند.
 *
 * محتوای فایل:
 *  • ترجمه‌ها و اصلاح‌های دستی ([TranslationMemory])
 *  • اصلاح‌های متن تشخیص‌داده‌شده (OCR)
 *  • نمونه‌های شکل نشانه‌های کتیبه ([GlyphLearning])
 *  • ماتریس اشتباه حروف «خوانده شد X ولی Y بود» (فقط شمارشِ جفت حرف‌ها؛ به شخص وصل نیست)
 *  • «progress»: جلسه‌های داشبورد یادگیری. فقط وقتی نوشته می‌شود که خود کاربر «ذخیره در فایل» را زده؛
 *    با «فرستادن به دیگران» و آپلود عمومی همراه نمی‌رود. فقط وقتی دفترچهٔ این دستگاه خالی است بازیابی می‌شود.
 * هیچ اطلاعات شخصی (نام، حساب، شناسهٔ واژه‌های دیکشنری) در فایل نیست.
 *
 * کلیدهای «confusions» و «progress» افزودنی‌اند و VERSION تغییر نکرده؛ نسخه‌های قدیمی برنامه آن‌ها را نادیده می‌گیرند.
 * آپلود عمومی از راه Worker روی Cloudflare انجام می‌شود؛ validateContent در آن کلیدهای ناشناختهٔ سطح بالا را رد نمی‌کند،
 * پس «confusions» در فایل عمومی هم می‌آید. اما Worker محتوای آن را اعتبارسنجی نمی‌کند؛ اعتبارسنجی هنگام
 * ورود در خود برنامه انجام می‌شود ([LearningJson]).
 */
object LearningExchange {

    const val FORMAT = "dabireh-learning"
    const val VERSION = 1

    /** سقف اندازهٔ فایلِ قابل بارگذاری (بایت). */
    const val MAX_BYTES = 8 * 1024 * 1024

    private const val MAX_TRANSLATIONS = 4000
    private const val MAX_FIXES = 4000
    private const val MAX_GLYPHS_PER_SCRIPT = 2000
    private const val MAX_TEXT = 300

    class ImportResult(
        val translations: Int, val ocrFixes: Int, val glyphs: Int, val batchId: String = "",
        val confusions: Int = 0, val progress: Int = 0
    ) {
        val total: Int get() = translations + ocrFixes + glyphs + confusions + progress
    }

    fun suggestedFileName(): String =
        "dabireh-learning-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".json"

    /** یک «دامنه» از یادگیری: نام خط (AncientScript.name) یا «lang:شناسهٔ زبان» + شمار داده‌هایش. */
    class ScopeInfo(val scope: String, val translations: Int, val glyphs: Int) {
        val label: String get() = scopeLabel(scope)
    }

    /** نام خوانای یک دامنه برای نمایش به کاربر. */
    fun scopeLabel(scope: String): String =
        if (scope.startsWith("lang:")) LanguageCatalog.byId(scope.removePrefix("lang:"))?.fa ?: scope.removePrefix("lang:")
        else try { com.example.persianfontkeyboard.AncientScript.valueOf(scope).title } catch (_: Throwable) { scope }

    /** دامنه‌هایی که الان داده دارند (برای انتخاب هنگام آپلود در مخزن عمومی). */
    fun scopes(ctx: Context): List<ScopeInfo> {
        val t = TranslationMemory.snapshot(ctx).entries.groupingBy { it.key.substringBefore('|', "") }.eachCount()
        val g = GlyphLearning.snapshot(ctx).mapValues { it.value.size }
        return (t.keys + g.keys).filter { it.isNotEmpty() }.distinct().sorted()
            .map { ScopeInfo(it, t[it] ?: 0, g[it] ?: 0) }
    }

    /**
     * همهٔ یادگیری فعلی را به متن JSON درمی‌آورد.
     * با [scope]: فقط ترجمه‌ها و نمونه‌های شکلِ همان دامنه (برای فایل عمومی)؛ اصلاح‌های OCR چون به دامنه وابسته نیستند
     * در فایل عمومی نمی‌آیند. [lang] زبانِ برچسب‌خورده برای فایل است.
     * [includeProgress]: آمار جلسه‌های داشبورد هم در فایل بیاید (فقط برای «ذخیره یادگیری من»؛ با [scope] همیشه نادیده گرفته می‌شود).
     * [includeConfusions]: ماتریس اشتباه حروف هم بیاید (پیش‌فرض روشن؛ Worker آپلود عمومی این کلید را رد نمی‌کند).
     */
    fun buildJson(
        ctx: Context, scope: String? = null, lang: String? = null,
        includeProgress: Boolean = false, includeConfusions: Boolean = true
    ): String {
        val tm0 = TranslationMemory.snapshot(ctx)
        val glyphs0 = GlyphLearning.snapshot(ctx)
        val tm = if (scope == null) tm0 else TranslationMemory.Snapshot(
            tm0.entries.filter { it.key.substringBefore('|', "") == scope }, emptyMap()
        )
        val glyphs = if (scope == null) glyphs0 else glyphs0.filterKeys { it == scope }

        val root = JsonObject()
        root.addProperty("format", FORMAT)
        root.addProperty("version", VERSION)
        root.addProperty("createdAt", System.currentTimeMillis())
        if (scope != null) {
            root.addProperty("scope", scope)
            root.addProperty("lang", lang ?: "any")
        }

        val translations = JsonArray()
        for (e in tm.entries) {
            translations.add(JsonObject().apply {
                addProperty("key", e.key)
                addProperty("text", e.text)
                addProperty("fa", e.fa)
                addProperty("en", e.en)
                addProperty("phonetic", e.phonetic)
                addProperty("corrected", e.corrected)
                addProperty("uses", e.uses)
            })
        }
        root.add("translations", translations)

        val fixes = JsonObject()
        for ((w, r) in tm.ocrFixes) fixes.addProperty(w, r)
        root.add("ocrFixes", fixes)

        val g = JsonObject()
        for ((script, list) in glyphs) {
            val arr = JsonArray()
            for (s in list) {
                arr.add(JsonObject().apply {
                    addProperty("key", s.key)
                    add("grid", JsonArray().also { a -> s.grid.forEach { v -> a.add((Math.round(v * 1000f) / 1000f)) } })
                    addProperty("aspect", s.aspect)
                    addProperty("count", s.count)
                })
            }
            g.add(script, arr)
        }
        root.add("glyphs", g)

        // ماتریس اشتباه حروف: فقط اشتباه‌های خودتان (نه واردشده‌ها)، با [scope] فقط همان دبیره
        if (includeConfusions) {
            val confs = LearningCore.parseConf(LearningLog.ownConfusions(ctx)).filter { scope == null || it.script == scope }
            root.add("confusions", LearningJson.confusionsToJson(confs))
        }

        if (includeProgress && scope == null) root.add("progress", LearningJson.progressToJson(LearningLog.events(ctx)))
        return GsonBuilder().create().toJson(root)
    }

    /**
     * محتوای یک فایل یادگیری را با یادگیری فعلی ادغام می‌کند و مبدأ آن را ([label]) برای بازگردانی ثبت می‌کند.
     * با [expectScope] (فایل عمومی): فایل باید دقیقاً مال همان خط باشد، وگرنه کامل رد می‌شود؛ اصلاح‌های OCR و پیشرفت هم نادیده گرفته می‌شود.
     * اگر فایل معتبر نباشد IllegalArgumentException با پیام فارسی می‌دهد.
     */
    fun importJson(ctx: Context, json: String, label: String = AppLang.t("فایل محلی", "Local file"), expectScope: String? = null): ImportResult {
        val batchId = "b" + System.currentTimeMillis()
        val root = try {
            JsonParser.parseString(json).asJsonObject
        } catch (_: Throwable) {
            throw IllegalArgumentException(AppLang.t("این فایل خوانده نشد؛ فایل یادگیری معتبر نیست.", "This file couldn't be read; it isn't a valid learning file."))
        }
        val fmt = try { root.get("format").asString } catch (_: Throwable) { "" }
        if (fmt != FORMAT) {
            throw IllegalArgumentException(AppLang.t("این فایل، فایل یادگیری «دبیره ایرانی» نیست.", "This file isn't an “Iranian Script” learning file."))
        }
        val version = try { root.get("version").asInt } catch (_: Throwable) { 0 }
        if (version < 1 || version > VERSION) {
            throw IllegalArgumentException(AppLang.t("نسخهٔ این فایل با برنامهٔ شما سازگار نیست؛ برنامه را به‌روز کنید.", "This file's version isn't compatible with your app; update the app."))
        }

        if (expectScope != null) {
            val sc = try { root.get("scope").asString } catch (_: Throwable) { "" }
            if (sc != expectScope) throw IllegalArgumentException(AppLang.t("خطِ داخل فایل با خطِ ثبت‌شده نمی‌خواهد؛ فایل رد شد.", "The script inside the file doesn't match the recorded script; the file was rejected."))
        }

        fun str(o: JsonObject, k: String): String = try {
            o.get(k)?.takeIf { !it.isJsonNull }?.asString.orEmpty().take(MAX_TEXT)
        } catch (_: Throwable) { "" }

        // ترجمه‌ها
        val entries = ArrayList<TranslationMemory.Entry>()
        try {
            for (el in root.getAsJsonArray("translations") ?: JsonArray()) {
                if (entries.size >= MAX_TRANSLATIONS) break
                val o = el.asJsonObject
                entries.add(
                    TranslationMemory.Entry(
                        key = str(o, "key"), text = str(o, "text"), fa = str(o, "fa"), en = str(o, "en"),
                        phonetic = str(o, "phonetic"), wordId = "", origin = "MEMORY",
                        uses = try { o.get("uses").asInt } catch (_: Throwable) { 1 },
                        corrected = try { o.get("corrected").asBoolean } catch (_: Throwable) { false },
                        updatedAt = 0L
                    )
                )
            }
        } catch (_: Throwable) {
        }

        if (expectScope != null && entries.any { !it.key.startsWith("$expectScope|") }) {
            throw IllegalArgumentException(AppLang.t("فایل ترجمه‌ای از خط دیگری دارد؛ رد شد.", "The translation file belongs to another script; rejected."))
        }

        // اصلاح‌های OCR (از فایل عمومی گرفته نمی‌شود)
        val fixes = LinkedHashMap<String, String>()
        try {
            val fo = if (expectScope == null) root.getAsJsonObject("ocrFixes") else null
            if (fo != null) {
                for ((w, r) in fo.entrySet()) {
                    if (fixes.size >= MAX_FIXES) break
                    fixes[w.take(MAX_TEXT)] = try { r.asString.take(MAX_TEXT) } catch (_: Throwable) { "" }
                }
            }
        } catch (_: Throwable) {
        }

        // نمونه‌های شکل نشانه
        val glyphs = LinkedHashMap<String, List<GlyphLearning.Sample>>()
        try {
            val go = root.getAsJsonObject("glyphs")
            if (go != null) {
                for ((script, arrEl) in go.entrySet()) {
                    val list = ArrayList<GlyphLearning.Sample>()
                    for (el in arrEl.asJsonArray) {
                        if (list.size >= MAX_GLYPHS_PER_SCRIPT) break
                        try {
                            val o = el.asJsonObject
                            val gridArr = o.getAsJsonArray("grid")
                            if (gridArr.size() != 100) continue
                            val grid = FloatArray(100) { gridArr[it].asFloat }
                            list.add(
                                GlyphLearning.Sample(
                                    str(o, "key"), grid, o.get("aspect").asFloat,
                                    try { o.get("count").asInt } catch (_: Throwable) { 1 }
                                )
                            )
                        } catch (_: Throwable) {
                        }
                    }
                    glyphs[script] = list
                }
            }
        } catch (_: Throwable) {
        }

        if (expectScope != null && glyphs.keys.any { it != expectScope }) {
            throw IllegalArgumentException(AppLang.t("فایل نمونهٔ شکلِ خط دیگری دارد؛ رد شد.", "The sign-shape sample file belongs to another script; rejected."))
        }

        // ماتریس اشتباه حروف (از فایل عمومی فقط مال همان خط) و پیشرفت (فقط از فایل محلی)
        val validScripts = com.example.persianfontkeyboard.AncientScript.values().map { it.name }.toSet()
        var confs = LearningJson.confusionsFromJson(root.get("confusions"), validScripts)
        if (expectScope != null) confs = confs.filter { it.script == expectScope }
        val progress = if (expectScope == null) LearningJson.progressFromJson(root.get("progress")) else emptyList()

        val g = GlyphLearning.mergeTagged(ctx, glyphs, batchId)
        val c = LearningLog.mergeConfusions(ctx, confs, batchId)
        // اشتباه‌های حروف در شمارندهٔ «نمونه‌های شکل»ِ سابقهٔ ادغام هم می‌آیند تا ادغامِ فقط-اشتباه هم ثبت و قابل بازگردانی باشد
        val (t, f) = TranslationMemory.mergeBatch(ctx, batchId, label, entries, fixes, g + c)
        val p = LearningLog.restoreProgressIfEmpty(ctx, progress)
        SmartTranslateEngine.invalidate()
        return ImportResult(t, f, g, batchId, c, p)
    }

    class BatchView(val id: String, val label: String, val at: Long, val translations: Int, val ocrFixes: Int, val glyphs: Int)

    /** ادغام‌هایی که می‌شود بازگرداند (تازه‌ترین اول). */
    fun batches(ctx: Context): List<BatchView> =
        TranslationMemory.batches(ctx).map { BatchView(it.id, it.label, it.at, it.translations, it.ocrFixes, it.glyphs) }

    /** یک ادغام را کامل برمی‌گرداند (ترجمه‌ها، اصلاح‌های OCR، نمونه‌های شکل و اشتباه‌های حروف). */
    fun rollback(ctx: Context, batchId: String): ImportResult {
        val (t, f) = TranslationMemory.rollbackBatch(ctx, batchId)
        val g = GlyphLearning.removeBatch(ctx, batchId)
        val c = LearningLog.removeConfusionBatch(ctx, batchId)
        SmartTranslateEngine.invalidate()
        return ImportResult(t, f, g, batchId, c, 0)
    }
}
