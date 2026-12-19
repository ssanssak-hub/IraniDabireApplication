package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/**
 * مخزن‌های پیشنهادی + جستجوی زندهٔ GitHub و Hugging Face برای فایل‌های زبان (جفت‌های ترجمه / دیکشنری).
 * هر نتیجه با «spec» (مثل gh:کاربر/مخزن یا hfd:کاربر/دیتاست) به همان مرورگر فایل‌های [TranslateSources] داده می‌شود.
 * توکن‌های بخش «تنظیمات منبع‌ها» (مخزن‌های خصوصی) و آینهٔ Hugging Face هم اینجا اعمال می‌شوند.
 */
object TranslateRepoSearch {

    class Pick(val titleFa: String, val titleEn: String, val whyFa: String, val whyEn: String, val spec: String, val homeUrl: String)

    class Hit(val spec: String, val title: String, val desc: String, val stats: String)

    /**
     * انتخاب‌ها از جستجو در GitHub و Hugging Face: مخزن‌هایی با داده‌ٔ ترجمهٔ فارسی–انگلیسی.
     * فهرست فایل‌ها زنده خوانده می‌شود و فقط قالب‌هایی که برنامه می‌فهمد (TSV، CSV، JSON، TMX، PO، ZIP …) نشان داده می‌شوند.
     * توجه: فایل‌های parquet و مدل‌ها در مرورگر دیده نمی‌شوند؛ اگر یک مخزن Hugging Face فقط parquet یا اسکریپت دارد،
     * پوشه‌اش خالی دیده می‌شود (برای همین چند لینک مستقیم فایل هم در فهرست هست).
     */
    val PICKS: List<Pick> = listOf(
        Pick(
            "Hugging Face ← persiannlp/parsinlu_translation_fa_en",
            "Hugging Face ← persiannlp/parsinlu_translation_fa_en",
            "دیتاست جمله‌های ترجمهٔ فارسی↔انگلیسی با برچسب انسانی از پروژهٔ ParsiNLU. مجوز CC BY-NC-SA 4.0 است (فقط غیرتجاری).",
            "A human-labeled Persian↔English sentence translation dataset from the ParsiNLU project. Licensed CC BY-NC-SA 4.0 (non-commercial only).",
            "hfd:persiannlp/parsinlu_translation_fa_en",
            "https://huggingface.co/datasets/persiannlp/parsinlu_translation_fa_en"
        ),
        Pick(
            "GitHub ← persiannlp/parsinlu",
            "GitHub ← persiannlp/parsinlu",
            "مخزن اصلی ParsiNLU با داده‌های فارسی از جمله ترجمه؛ پوشه‌ها را بگردید و فایل‌های متنی/JSON را بگیرید.",
            "The main ParsiNLU repository with Persian data including translation; browse the folders and take the text/JSON files.",
            "gh:persiannlp/parsinlu",
            "https://github.com/persiannlp/parsinlu"
        ),
        Pick(
            "GitHub ← VahidN/EnglishToPersianDictionaries",
            "GitHub ← VahidN/EnglishToPersianDictionaries",
            "مجموعه‌ای از دیکشنری‌های انگلیسی به فارسی؛ اگر فایل‌هایش به قالب‌های پشتیبانی‌شده باشد در فهرست دیده می‌شوند.",
            "A collection of English-to-Persian dictionaries; files in a supported format will show in the list.",
            "gh:VahidN/EnglishToPersianDictionaries",
            "https://github.com/VahidN/EnglishToPersianDictionaries"
        ),
        Pick(
            "GitHub ← persiannlp/parsinlu (پوشهٔ translation)",
            "GitHub ← persiannlp/parsinlu (translation folder)",
            "مستقیم پوشهٔ دادهٔ ترجمهٔ ParsiNLU (فایل‌های TSV فارسی↔انگلیسی). فایل‌های dev و test کوچک‌اند؛ train بسیار بزرگ است و ممکن است از سقف حجم بگذرد. مجوز CC BY-NC-SA 4.0.",
            "Straight into the ParsiNLU translation data folder (Persian↔English TSV files). The dev and test files are small; train is very large and may exceed the size limit. Licensed CC BY-NC-SA 4.0.",
            "gh:persiannlp/parsinlu/data/translation",
            "https://github.com/persiannlp/parsinlu/tree/master/data/translation"
        ),
        Pick(
            "GitHub ← semnan-university-ai/English-Persian-Word-Database",
            "GitHub ← semnan-university-ai/English-Persian-Word-Database",
            "پایگاه واژگان انگلیسی↔فارسی (فایل JSON)؛ برای ترجمهٔ آفلاین واژه‌ها مناسب است.",
            "An English↔Persian word database (JSON file); good for offline word translation.",
            "gh:semnan-university-ai/English-Persian-Word-Database",
            "https://github.com/semnan-university-ai/English-Persian-Word-Database"
        ),
        Pick(
            "GitHub ← omidkashefi/Mizan",
            "GitHub ← omidkashefi/Mizan",
            "پیکرهٔ میزان: حدود یک میلیون جملهٔ موازی فارسی–انگلیسی از ادبیات، در دو فایل متنی که هر خطشان همتای یکدیگر است. هر دو فایل را با هم تیک بزنید؛ اگر فایلی بیش از ۸۰ مگابایت باشد رد می‌شود.",
            "The MIZAN corpus: about a million parallel Persian–English sentences from literature, as two text files whose lines match one to one. Tick both files together; a file over 80 MB is rejected.",
            "gh:omidkashefi/Mizan",
            "https://github.com/omidkashefi/Mizan"
        ),
        // ───────── افزوده‌های تازه ─────────
        Pick(
            "لینک مستقیم ← پیکرهٔ TEP (دانشگاه تهران، OPUS) — zip",
            "Direct link ← TEP corpus (University of Tehran, OPUS) — zip",
            "پیکرهٔ موازی انگلیسی–فارسی تهران با حدود ۶۰۰ هزار جمله، به‌صورت zip با دو فایل متنی هم‌خط (TEP.en-fa.en و TEP.en-fa.fa). پس از باز شدن آرشیو هر دو فایل را با هم تیک بزنید. حجم بالا ممکن است از سقف برنامه بگذرد. مجوز در منبع مشخص نشده؛ پیش از استفادهٔ تجاری بررسی کنید.",
            "The Tehran English–Persian parallel corpus with about 600k sentences, a zip with two line-aligned text files (TEP.en-fa.en and TEP.en-fa.fa). After the archive opens, tick both files together. The size may exceed the app's limit. The licence isn't stated at the source; check it before commercial use.",
            "https://object.pouta.csc.fi/OPUS-TEP/v1/moses/en-fa.txt.zip",
            "https://opus.nlpl.eu/legacy/TEP.php"
        ),
        Pick(
            "Hugging Face ← Helsinki-NLP/tep_en_fa_para",
            "Hugging Face ← Helsinki-NLP/tep_en_fa_para",
            "همان پیکرهٔ TEP روی Hugging Face. این مخزن بیشتر اسکریپت یا parquet دارد و ممکن است در مرورگر فایلی نشان ندهد؛ اگر خالی بود از «لینک مستقیم TEP» بالا استفاده کنید.",
            "The same TEP corpus on Hugging Face. This repository mostly holds a script or parquet and may show no files in the browser; if it's empty use the “TEP direct link” above.",
            "hfd:Helsinki-NLP/tep_en_fa_para",
            "https://huggingface.co/datasets/Helsinki-NLP/tep_en_fa_para"
        ),
        Pick(
            "Hugging Face ← mehr32/Persian_English_translation",
            "Hugging Face ← mehr32/Persian_English_translation",
            "حدود دو میلیون خط ترجمهٔ انگلیسی–فارسی (ساخته‌شده برای آموزش مدل LibreTranslate). مجوز GPL-3.0 است. فایل‌های قالب‌های پشتیبانی‌شده در فهرست دیده می‌شوند و فایل‌های بزرگ ممکن است از سقف حجم بگذرند.",
            "About two million English–Persian translation lines (made for training LibreTranslate models). Licensed GPL-3.0. Files in supported formats show in the list, and big ones may exceed the size limit.",
            "hfd:mehr32/Persian_English_translation",
            "https://huggingface.co/datasets/mehr32/Persian_English_translation"
        ),
        Pick(
            "Hugging Face ← persiannlp/parsinlu_translation_en_fa",
            "Hugging Face ← persiannlp/parsinlu_translation_en_fa",
            "جهت انگلیسی←فارسی ParsiNLU. این مخزن فقط اسکریپت بارگذاری دارد و داده‌اش در GitHub است؛ برای فایل واقعی «GitHub ← persiannlp/parsinlu (پوشهٔ translation)» را بزنید. مجوز CC BY-NC-SA 4.0.",
            "The English→Persian direction of ParsiNLU. This repository only holds a loading script and the data lives on GitHub; for the real files use “GitHub ← persiannlp/parsinlu (translation folder)”. Licensed CC BY-NC-SA 4.0.",
            "hfd:persiannlp/parsinlu_translation_en_fa",
            "https://huggingface.co/datasets/persiannlp/parsinlu_translation_en_fa"
        ),
        Pick(
            "GitHub ← acdh-oeaw/pes_eng_dict-data",
            "GitHub ← acdh-oeaw/pes_eng_dict-data",
            "«فرهنگ کوچک فارسی معاصر» (SFEID) از مؤسسهٔ ACDH-CH وین، با حدود ۱۶ هزار مدخل فارسی–انگلیسی در قالب TEI-XML. اگر برنامه قالب XML آن را نخواند، فایل را نادیده بگیرید.",
            "The “Small Dictionary of Contemporary Persian” (SFEID) from ACDH-CH Vienna, with about 16 thousand Persian–English entries in TEI-XML. If the app can't read its XML format, skip the file.",
            "gh:acdh-oeaw/pes_eng_dict-data",
            "https://github.com/acdh-oeaw/pes_eng_dict-data"
        )
    )

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun headers(ctx: Context, github: Boolean): Map<String, String> {
        val h = HashMap<String, String>()
        val tok = if (github) TranslateSettings.ghToken(ctx) else TranslateSettings.hfToken(ctx)
        if (tok.isNotBlank()) h["Authorization"] = "Bearer $tok"
        if (github) h["Accept"] = "application/vnd.github+json"
        return h
    }

    private fun fail(code: Int): IOException = IOException(
        when (code) {
            401 -> AppLang.t("دسترسی رد شد (۴۰۱): توکن را در «تنظیمات منبع‌ها» بدهید.", "Access denied (401): add your token in “Source settings”.")
            403, 429 -> AppLang.t("سرور موقتاً درخواست‌ها را محدود کرده است ($code). توکن بدهید یا کمی بعد دوباره امتحان کنید.", "The server is limiting requests ($code). Add a token or retry later.")
            else -> AppLang.t("پاسخ سرور: $code", "Server answered: $code")
        }
    )

    private fun compact(n: Long): String = when {
        n >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000L -> String.format(java.util.Locale.US, "%.1fk", n / 1_000.0)
        else -> n.toString()
    }

    /** جستجوی مخزن‌های GitHub، پرستاره‌ترین‌ها اول. */
    suspend fun searchGithub(ctx: Context, query: String): List<Hit> = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val url = "https://api.github.com/search/repositories?q=${enc(query)}&sort=stars&order=desc&per_page=25"
        val r = TranslateHttp.request(url, "GET", headers(app, true))
        if (r.code !in 200..299) throw fail(r.code)
        val items = JSONObject(r.body).optJSONArray("items") ?: JSONArray()
        val out = ArrayList<Hit>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: continue
            val name = o.optString("full_name")
            if (!name.contains('/')) continue
            val upd = o.optString("pushed_at").take(10)
            out.add(Hit("gh:$name", name, o.optString("description").takeIf { it != "null" } ?: "", "⭐ ${compact(o.optLong("stargazers_count"))}" + if (upd.isNotEmpty()) " · $upd" else ""))
        }
        out
    }

    /** جستجوی دیتاست‌های Hugging Face، پردانلودترین‌ها اول (با آینه/توکن تنظیم‌شده). */
    suspend fun searchHf(ctx: Context, query: String): List<Hit> = withContext(Dispatchers.IO) {
        val app = ctx.applicationContext
        val url = TranslateSettings.hfEndpoint(app).trimEnd('/') + "/api/datasets?search=${enc(query)}&sort=downloads&direction=-1&limit=25"
        val r = TranslateHttp.request(url, "GET", headers(app, false))
        if (r.code !in 200..299) throw fail(r.code)
        val arr = JSONArray(r.body)
        val out = ArrayList<Hit>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").ifBlank { o.optString("modelId") }
            if (id.isBlank()) continue
            // دیتاست‌های قدیمی بدون نویسنده (مثل tep_en_fa_para) با نشانی کامل داده می‌شوند
            val spec = if (id.contains('/')) "hfd:$id" else "https://huggingface.co/datasets/$id"
            out.add(Hit(spec, id, "", "⬇ ${compact(o.optLong("downloads"))} · ♥ ${compact(o.optLong("likes"))}"))
        }
        out
    }
}
