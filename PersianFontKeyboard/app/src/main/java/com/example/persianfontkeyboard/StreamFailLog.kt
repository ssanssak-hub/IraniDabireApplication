package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONObject

/** آخرین شکستِ یک لینک: علت (کوتاه)، زمان و تعداد دفعات پشت‌سرهم با همان علت. */
data class StreamFail(val reason: String, val at: Long, val count: Int)

/** منطق خالص ذخیرهٔ «علت آخرین شکست» (بدون اندروید؛ با TvrFailLogTest آزموده می‌شود). */
object StreamFailLogCodec {
    const val MAX_ENTRIES = 200

    /** شکستِ قدیمی‌تر از این مدت دیگر نشان داده نمی‌شود (لینک‌ها ممکن است درست شده باشند). */
    const val FRESH_MS = 24L * 3600_000L

    /** کلید لینک: بدون قسمت پرس‌وجو و پاره (توکن‌ها هر بار عوض می‌شوند) و با حروف کوچک. */
    fun keyOf(url: String): String = url.trim().substringBefore('#').substringBefore('?').lowercase()

    fun shortReason(r: String, max: Int = 80): String {
        val one = r.replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        return if (one.length <= max) one else one.take(max - 1).trimEnd() + "…"
    }

    fun encode(m: Map<String, StreamFail>): String {
        val o = JSONObject()
        for ((k, f) in m) o.put(k, JSONObject().put("r", f.reason).put("t", f.at).put("c", f.count))
        return o.toString()
    }

    fun decode(text: String?): Map<String, StreamFail> {
        if (text.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, StreamFail>()
        try {
            val o = JSONObject(text)
            for (k in o.keys()) {
                val e = o.optJSONObject(k) ?: continue
                val r = e.optString("r")
                if (r.isBlank()) continue
                out[k] = StreamFail(r, e.optLong("t"), e.optInt("c", 1).coerceAtLeast(1))
            }
        } catch (_: Exception) {
        }
        return out
    }

    /** نتیجهٔ ثبت یک شکست: اگر علت همان قبلی باشد شمارنده بالا می‌رود؛ از [MAX_ENTRIES] بیشتر شد قدیمی‌ترین‌ها می‌افتند. */
    fun put(m: Map<String, StreamFail>, key: String, reason: String, now: Long): Map<String, StreamFail> {
        val out = LinkedHashMap(m)
        val old = out[key]
        val count = if (old != null && old.reason == reason) old.count + 1 else 1
        out.remove(key)
        out[key] = StreamFail(reason, now, count)
        while (out.size > MAX_ENTRIES) {
            val oldest = out.entries.minByOrNull { it.value.at } ?: break
            out.remove(oldest.key)
        }
        return out
    }

    fun isFresh(f: StreamFail, now: Long): Boolean = now - f.at in 0..FRESH_MS
}

/**
 * «علت آخرین شکست» هر کانال. ترجمهٔ زنده ([com.example.persianfontkeyboard.translate.LiveEdgeSession])،
 * پخش‌کننده و «بررسی این کانال» ([StreamDiagnose]) آن را می‌نویسند؛ فهرست کانال‌ها با [badge] کنار نام کانال نشان می‌دهد
 * (مثلاً «⚠ از این کانال صدایی نرسید»). با اولین موفقیت پاک می‌شود.
 *
 * نقشهٔ رمزگشایی‌شده در حافظه نگه داشته می‌شود (فهرست کانال‌ها برای هر ردیف [badge] را صدا می‌زند).
 */
object StreamFailLog {
    private const val PREFS = "sat_fail_log"
    private const val KEY = "map"
    private val lock = Any()
    private var cache: Map<String, StreamFail>? = null

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** فقط داخل synchronized(lock) صدا زده شود. */
    private fun load(c: Context): Map<String, StreamFail> {
        cache?.let { return it }
        val m = StreamFailLogCodec.decode(prefs(c).getString(KEY, null))
        cache = m
        return m
    }

    /** فقط داخل synchronized(lock) صدا زده شود. */
    private fun save(c: Context, m: Map<String, StreamFail>) {
        cache = m
        prefs(c).edit().putString(KEY, StreamFailLogCodec.encode(m)).apply()
    }

    fun record(c: Context, url: String, reason: String) {
        if (url.isBlank() || reason.isBlank()) return
        synchronized(lock) {
            val m = StreamFailLogCodec.put(load(c), StreamFailLogCodec.keyOf(url), StreamFailLogCodec.shortReason(reason, 160), System.currentTimeMillis())
            save(c, m)
        }
    }

    fun clear(c: Context, url: String) {
        if (url.isBlank()) return
        synchronized(lock) {
            val cur = load(c)
            val k = StreamFailLogCodec.keyOf(url)
            if (!cur.containsKey(k)) return
            val m = LinkedHashMap(cur)
            m.remove(k)
            save(c, m)
        }
    }

    /** آخرین شکستِ تازهٔ این لینک، یا null. */
    fun get(c: Context, url: String): StreamFail? {
        val f = synchronized(lock) { load(c)[StreamFailLogCodec.keyOf(url)] } ?: return null
        return if (StreamFailLogCodec.isFresh(f, System.currentTimeMillis())) f else null
    }

    /** کلید (StreamFailLogCodec.keyOf) لینک‌هایی از [urls] که شکستِ تازه دارند. */
    fun failedKeys(c: Context, urls: List<String>): Set<String> {
        val now = System.currentTimeMillis()
        val m = synchronized(lock) { load(c) }
        val out = HashSet<String>()
        for (u in urls) {
            val k = StreamFailLogCodec.keyOf(u)
            val f = m[k] ?: continue
            if (StreamFailLogCodec.isFresh(f, now)) out.add(k)
        }
        return out
    }

    /** نشان کنار نام کانال، مثل «⚠ از این کانال صدایی نرسید»؛ null اگر لینک اولِ کانال شکست تازه‌ای ندارد. */
    fun badge(c: Context, item: StreamItem): String? {
        val first = item.variants.firstOrNull() ?: return null
        val f = get(c, first.url) ?: return null
        return "⚠ " + StreamFailLogCodec.shortReason(f.reason, 60)
    }
}
