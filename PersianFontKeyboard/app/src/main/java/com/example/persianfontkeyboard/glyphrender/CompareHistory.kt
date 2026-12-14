package com.example.persianfontkeyboard.glyphrender

import android.content.Context

/**
 * تاریخچهٔ درصدهای مقایسه و تمرین برای هر واژه/حرف، تا پیشرفت کاربر در دست‌خط و خوانش کتیبه‌ها دیده شود.
 * فقط روی همین گوشی در SharedPreferences نگه داشته می‌شود (برای هر واژه حداکثر ۳۰ ثبت و حداکثر ۳۰۰ واژه).
 */
object CompareHistory {

    private const val PREFS = "glyph_compare_history"
    private const val MAX_WORDS = 300
    private const val SEP = '\u0001'

    class WordHistory(val scriptId: String, val text: String, val entries: List<HistoryCodec.Entry>) {
        val last: HistoryCodec.Entry? get() = entries.lastOrNull()
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(scriptId: String, text: String) = scriptId + SEP + GlyphClusters.clean(text)

    @Synchronized
    fun record(ctx: Context, text: String, script: RenderScript, kind: String, a: Float?, b: Float?, c: Float?) {
        if (GlyphClusters.clean(text).isEmpty() || (a == null && b == null && c == null)) return
        val p = prefs(ctx)
        val k = key(script.id, text)
        val list = HistoryCodec.decodeAll(p.getString(k, null))
        val now = HistoryCodec.append(list, HistoryCodec.Entry(System.currentTimeMillis(), kind, a, b, c))
        val ed = p.edit().putString(k, HistoryCodec.encodeAll(now))
        // سقف شمار واژه‌ها: قدیمی‌ترین‌ها (بر پایهٔ آخرین ثبت) حذف می‌شوند
        val all = p.all.keys
        if (all.size >= MAX_WORDS && k !in all) {
            all.map { it to (HistoryCodec.decodeAll(p.getString(it, null)).lastOrNull()?.ts ?: 0L) }
                .sortedBy { it.second }.take(all.size - MAX_WORDS + 1).forEach { ed.remove(it.first) }
        }
        ed.apply()
    }

    fun forWord(ctx: Context, text: String, script: RenderScript): List<HistoryCodec.Entry> =
        HistoryCodec.decodeAll(prefs(ctx).getString(key(script.id, text), null))

    /** همهٔ واژه‌ها؛ تازه‌ترین ثبت اول. */
    fun all(ctx: Context): List<WordHistory> {
        val out = ArrayList<WordHistory>()
        for ((k, v) in prefs(ctx).all) {
            val i = k.indexOf(SEP)
            if (i <= 0 || v !is String) continue
            val es = HistoryCodec.decodeAll(v)
            if (es.isNotEmpty()) out.add(WordHistory(k.substring(0, i), k.substring(i + 1), es))
        }
        return out.sortedByDescending { it.last?.ts ?: 0L }
    }

    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()
    fun clearWord(ctx: Context, text: String, script: RenderScript) = prefs(ctx).edit().remove(key(script.id, text)).apply()
}
