package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sqrt

/**
 * رتبه‌بندی شخصی‌شدهٔ نتایج جستجو با یادگیری روی دستگاه: رگرسیون لجستیک آنلاین (SGD).
 * هر بار که روی یک نتیجه می‌زنید، همان واژه نمونهٔ مثبت و چند نتیجهٔ بالاتر از آن نمونهٔ منفی می‌شوند
 * و وزن ویژگی‌ها (تطابق دقیق، پیشوند، علاقه‌مندی، سابقهٔ کلیک، زبان مورد علاقه…) به‌روز می‌شود.
 * هیچ داده‌ای از گوشی بیرون نمی‌رود و مدل از پیش آموزش‌دیده‌ای هم استفاده نمی‌شود.
 */
class SearchRanker private constructor(private val app: Context) {
    private val prefs = app.getSharedPreferences("dictionary_ranker", Context.MODE_PRIVATE)
    private val gson = Gson()
    private val mapType = object : TypeToken<Map<String, Int>>() {}.type

    private val defaults = doubleArrayOf(0.0, 2.0, 1.5, 1.0, 0.5, 0.8, 0.8, 0.8)
    private var w: DoubleArray = loadWeights()
    private val clicks: MutableMap<String, Int> = loadMap("clicks")
    private val langClicks: MutableMap<String, Int> = loadMap("lang_clicks")

    companion object {
        @Volatile
        private var instance: SearchRanker? = null

        fun get(c: Context): SearchRanker =
            instance ?: synchronized(this) { instance ?: SearchRanker(c.applicationContext).also { instance = it } }
    }

    private fun loadWeights(): DoubleArray {
        val parts = prefs.getString("w", null)?.split(',')?.mapNotNull { it.toDoubleOrNull() }
        return if (parts != null && parts.size == defaults.size) parts.toDoubleArray() else defaults.copyOf()
    }

    private fun loadMap(key: String): MutableMap<String, Int> = try {
        gson.fromJson<Map<String, Int>>(prefs.getString(key, "{}"), mapType)?.toMutableMap() ?: HashMap()
    } catch (e: Exception) {
        HashMap()
    }

    private fun save() {
        // فقط پرکلیک‌ترین‌ها را نگه می‌داریم تا حافظه بزرگ نشود
        if (clicks.size > 400) {
            val keep = clicks.entries.sortedByDescending { it.value }.take(300).associate { it.key to it.value }
            clicks.clear(); clicks.putAll(keep)
        }
        prefs.edit()
            .putString("w", w.joinToString(","))
            .putString("clicks", gson.toJson(clicks))
            .putString("lang_clicks", gson.toJson(langClicks))
            .apply()
    }

    private fun sigmoid(z: Double) = 1.0 / (1.0 + exp(-z))

    fun features(q: String, x: WordEntity, fav: Boolean): DoubleArray {
        val ph = TextNormalizer.normalize(x.phonetic)
        val fa = TextNormalizer.normalize(x.farsi)
        val en = TextNormalizer.normalize(x.english)
        val fields = listOf(ph, fa, en, x.termKey)
        val totalLang = langClicks.values.sum().coerceAtLeast(1)
        return doubleArrayOf(
            1.0,
            if (ph == q) 1.0 else 0.0,
            if (fa == q || en == q || x.termKey == q) 1.0 else 0.0,
            if (fields.any { it.startsWith(q) }) 1.0 else 0.0,
            if (x.termKey.contains(q)) 1.0 else 0.0,
            if (fav) 1.0 else 0.0,
            (ln(1.0 + (clicks[x.id] ?: 0)) / ln(21.0)).coerceAtMost(1.0),
            (langClicks[x.language] ?: 0).toDouble() / totalLang
        )
    }

    private fun score(f: DoubleArray): Double {
        var s = 0.0
        for (i in f.indices) s += w[i] * f[i]
        return sigmoid(s)
    }

    /** ترتیب پایدار: بیشترین امتیاز اول؛ برابرها به ترتیب اصلی می‌مانند. */
    fun rank(q: String, rows: List<WordEntity>, favIds: Set<String>): List<WordEntity> =
        rows.withIndex().sortedWith(
            compareByDescending<IndexedValue<WordEntity>> { score(features(q, it.value, it.value.id in favIds)) }
                .thenBy { it.index }
        ).map { it.value }

    /** یک کلیک روی نتیجهٔ شمارهٔ clicked از فهرست نمایش‌داده‌شده. */
    @Synchronized
    fun learn(q: String, shown: List<WordEntity>, clicked: Int, favIds: Set<String>) {
        val qn = TextNormalizer.normalize(q)
        if (qn.isEmpty() || clicked !in shown.indices) return
        val lr = 0.15
        val l2 = 0.001
        fun update(x: WordEntity, y: Double) {
            val f = features(qn, x, x.id in favIds)
            val err = y - score(f)
            for (i in w.indices) w[i] += lr * (err * f[i] - l2 * w[i])
        }
        update(shown[clicked], 1.0)
        for (i in maxOf(0, clicked - 5) until clicked) update(shown[i], 0.0)
        val c = shown[clicked]
        clicks[c.id] = (clicks[c.id] ?: 0) + 1
        langClicks[c.language] = (langClicks[c.language] ?: 0) + 1
        save()
    }

    fun reset() {
        w = defaults.copyOf()
        clicks.clear()
        langClicks.clear()
        save()
    }
}

/**
 * واژه‌های مشابه با بردار TF-IDF روی سه‌نویسه‌ای‌ها (char trigram) و شباهت کسینوسی؛
 * روی آوانگاری، معنی فارسی و انگلیسی کار می‌کند و به غلط‌های املایی هم مقاوم است.
 */
object SimilarWords {
    private fun grams(text: String): Map<String, Int> {
        val t = "  " + TextNormalizer.normalize(text) + "  "
        val out = HashMap<String, Int>()
        for (i in 0..t.length - 3) {
            val g = t.substring(i, i + 3)
            out[g] = (out[g] ?: 0) + 1
        }
        return out
    }

    private fun textOf(w: WordEntity) = listOf(w.phonetic, w.farsi, w.english, w.tags.joinToString(" ")).joinToString(" ")

    suspend fun find(repo: DictionaryRepository, target: WordEntity, k: Int = 6): List<WordEntity> =
        withContext(Dispatchers.Default) {
            val pool = repo.search("", target.language, "", "", 1500, 0)
                .filter { it.id != target.id && it.termKey != target.termKey }
            if (pool.isEmpty()) return@withContext emptyList()
            val docs = pool.map { grams(textOf(it)) }
            val tg = grams(textOf(target))
            val n = docs.size + 1
            val df = HashMap<String, Int>()
            for (d in docs) for (g in d.keys) df[g] = (df[g] ?: 0) + 1
            for (g in tg.keys) df[g] = (df[g] ?: 0) + 1
            fun idf(g: String) = ln((n + 1.0) / ((df[g] ?: 0) + 1.0)) + 1.0
            fun vec(m: Map<String, Int>) = m.mapValues { (g, c) -> (1.0 + ln(c.toDouble())) * idf(g) }
            val tv = vec(tg)
            val tn = sqrt(tv.values.sumOf { it * it })
            if (tn == 0.0) return@withContext emptyList()
            pool.indices.map { i ->
                val dv = vec(docs[i])
                val dn = sqrt(dv.values.sumOf { it * it })
                var dot = 0.0
                for ((g, x) in tv) dot += x * (dv[g] ?: 0.0)
                i to (if (dn == 0.0) 0.0 else dot / (tn * dn))
            }.filter { it.second >= 0.25 }
                .sortedByDescending { it.second }
                .take(k)
                .map { pool[it.first] }
        }
}
