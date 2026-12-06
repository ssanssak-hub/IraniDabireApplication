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
     * فهرست فایل‌ها زنده خوانده می‌شود و فقط قالب‌هایی که برنامه می‌فهمد (TSV، CSV، JSON، TMX، PO …) نشان داده می‌شوند.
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
