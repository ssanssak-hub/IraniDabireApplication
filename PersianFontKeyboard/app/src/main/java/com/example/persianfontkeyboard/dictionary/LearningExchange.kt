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

/**
 * ذخیره و بارگذاری «یادگیری» به‌صورت یک فایل JSON، تا کاربر بتواند یادگیری خودش را نگه دارد/بدهد
 * و از فایل دیگران برای بهتر شدن سیستم خودش استفاده کند.
 *
 * محتوای فایل:
 *  • ترجمه‌ها و اصلاح‌های دستی ([TranslationMemory])
 *  • اصلاح‌های متن تشخیص‌داده‌شده (OCR)
 *  • نمونه‌های شکل نشانه‌های کتیبه ([GlyphLearning])
 * هیچ اطلاعات شخصی (نام، حساب، شناسهٔ واژه‌های دیکشنری) در فایل نیست.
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

    class ImportResult(val translations: Int, val ocrFixes: Int, val glyphs: Int) {
        val total: Int get() = translations + ocrFixes + glyphs
    }

    fun suggestedFileName(): String =
        "dabireh-learning-" + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".json"

    /** همهٔ یادگیری فعلی را به متن JSON درمی‌آورد. */
    fun buildJson(ctx: Context): String {
        val tm = TranslationMemory.snapshot(ctx)
        val glyphs = GlyphLearning.snapshot(ctx)

        val root = JsonObject()
        root.addProperty("format", FORMAT)
        root.addProperty("version", VERSION)
        root.addProperty("createdAt", System.currentTimeMillis())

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
        return GsonBuilder().create().toJson(root)
    }

    /**
     * محتوای یک فایل یادگیری را با یادگیری فعلی ادغام می‌کند.
     * اگر فایل معتبر نباشد IllegalArgumentException با پیام فارسی می‌دهد.
     */
    fun importJson(ctx: Context, json: String): ImportResult {
        val root = try {
            JsonParser.parseString(json).asJsonObject
        } catch (_: Throwable) {
            throw IllegalArgumentException("این فایل خوانده نشد؛ فایل یادگیری معتبر نیست.")
        }
        val fmt = try { root.get("format").asString } catch (_: Throwable) { "" }
        if (fmt != FORMAT) {
            throw IllegalArgumentException("این فایل، فایل یادگیری «دبیره ایرانی» نیست.")
        }
        val version = try { root.get("version").asInt } catch (_: Throwable) { 0 }
        if (version < 1 || version > VERSION) {
            throw IllegalArgumentException("نسخهٔ این فایل با برنامهٔ شما سازگار نیست؛ برنامه را به‌روز کنید.")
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

        // اصلاح‌های OCR
        val fixes = LinkedHashMap<String, String>()
        try {
            val fo = root.getAsJsonObject("ocrFixes")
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

        val (t, f) = TranslationMemory.merge(ctx, entries, fixes)
        val g = GlyphLearning.merge(ctx, glyphs)
        SmartTranslateEngine.invalidate()
        return ImportResult(t, f, g)
    }
}
