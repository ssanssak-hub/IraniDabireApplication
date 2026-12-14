package com.example.persianfontkeyboard.glyphrender

import android.content.Context

/**
 * صف مرور فاصله‌دار حرف‌ها (Leitner). حرفی که در تمرین یا مقایسهٔ اسکن ضعیف بوده وارد صف می‌شود؛
 * با هر تمرین موفق یک جعبه بالا می‌رود و فاصلهٔ مرورش بیشتر می‌شود، با شکست به جعبهٔ ۱ برمی‌گردد.
 */
object ReviewQueue {
    private const val PREFS = "glyph_review_queue"
    private const val SEP = '\u0001'

    class Entry(val scriptId: String, val text: String, val item: Leitner.Item)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun key(scriptId: String, text: String) = scriptId + SEP + GlyphClusters.clean(text)

    /** افزودن به صف (اگر نبود)؛ فوراً سررسید است. */
    @Synchronized
    fun add(ctx: Context, script: RenderScript, text: String) {
        val t = GlyphClusters.clean(text)
        if (t.isEmpty()) return
        val p = prefs(ctx)
        val k = key(script.id, t)
        if (p.contains(k)) return
        p.edit().putString(k, Leitner.encode(Leitner.start(System.currentTimeMillis()))).apply()
    }

    /**
     * ثبت نتیجهٔ یک تمرین. اگر حرف در صف است جعبه‌اش به‌روز می‌شود؛
     * اگر نیست و شکست خورده، وارد صف می‌شود.
     */
    @Synchronized
    fun report(ctx: Context, script: RenderScript, text: String, success: Boolean) {
        val t = GlyphClusters.clean(text)
        if (t.isEmpty()) return
        val p = prefs(ctx)
        val k = key(script.id, t)
        val cur = Leitner.decode(p.getString(k, null))
        if (cur == null) {
            if (!success) add(ctx, script, t)
            return
        }
        p.edit().putString(k, Leitner.encode(Leitner.next(cur, success, System.currentTimeMillis()))).apply()
    }

    fun all(ctx: Context): List<Entry> = prefs(ctx).all.mapNotNull { (k, v) ->
        val i = k.indexOf(SEP)
        val item = Leitner.decode(v as? String)
        if (i <= 0 || item == null) null else Entry(k.substring(0, i), k.substring(i + 1), item)
    }

    fun due(ctx: Context, now: Long = System.currentTimeMillis()): List<Entry> =
        all(ctx).filter { Leitner.isDue(it.item, now) }.sortedBy { it.item.due }

    fun remove(ctx: Context, script: RenderScript, text: String) = prefs(ctx).edit().remove(key(script.id, text)).apply()
    fun clear(ctx: Context) = prefs(ctx).edit().clear().apply()
}
