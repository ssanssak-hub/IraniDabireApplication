package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import com.example.persianfontkeyboard.handwriting.ShapeMatcher
import com.example.persianfontkeyboard.handwriting.ShapeSig
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File

/**
 * حافظهٔ «شکل اسکن ← واژه»: وقتی کاربر یکی از پیشنهادهای «شباهت شکل» را برمی‌گزیند، شکل اسکن همراه آن واژه
 * ذخیره می‌شود تا دفعهٔ بعد برای شکل مشابه آن واژه بالای فهرست بیاید. فقط روی گوشی می‌ماند.
 */
object ShapeWordMemory {

    class Sample(val wordId: String, val text: String, val pts: FloatArray, val aspect: Float, var count: Int)

    private const val FILE = "shape_word_memory.json"
    private const val MAX_PER_SCRIPT = 300
    private const val MERGE_SIM = 0.85f
    private const val RECALL_MIN = 0.50f

    private val gson = Gson()
    private val lock = Any()
    private var loaded = false
    private val data = HashMap<String, MutableList<Sample>>()
    private val entries = java.util.IdentityHashMap<Sample, GlyphCompare.Entry>()

    private fun ensure(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = File(ctx.applicationContext.filesDir, FILE)
            if (!f.isFile) return
            val m: Map<String, List<Sample>>? = gson.fromJson(f.readText(), object : TypeToken<Map<String, List<Sample>>>() {}.type)
            m?.forEach { (k, v) -> data[k] = v.filter { it.pts.size >= 4 && it.pts.size % 2 == 0 && it.wordId.isNotEmpty() }.toMutableList() }
        } catch (_: Throwable) { data.clear() }
    }

    private fun persist(ctx: Context) {
        val snap = gson.toJson(data)
        val f = File(ctx.applicationContext.filesDir, FILE)
        Thread { try { f.writeText(snap) } catch (_: Throwable) { } }.start()
    }

    private fun entryOf(s: Sample): GlyphCompare.Entry = entries.getOrPut(s) {
        val sig = ShapeSig(s.pts, s.aspect, 1)
        GlyphCompare.Entry(sig, ShapeMatcher.density(sig))
    }

    /** نمونه‌های یادگرفته‌شده‌ای که به شکل [q] شبیه‌اند: (واژه، امتیاز). */
    fun recall(ctx: Context, scriptId: String, q: GlyphCompare.Entry): List<Pair<Sample, Float>> = synchronized(lock) {
        ensure(ctx)
        (data[scriptId] ?: return emptyList())
            .map { it to GlyphCompare.score(q, entryOf(it)) }
            .filter { it.second >= RECALL_MIN }
            .sortedByDescending { it.second }
    }

    fun learn(ctx: Context, scriptId: String, q: GlyphCompare.Entry, wordId: String, text: String) = synchronized(lock) {
        ensure(ctx)
        if (wordId.isEmpty()) return@synchronized
        val list = data.getOrPut(scriptId) { ArrayList() }
        val same = list.filter { it.wordId == wordId }
        val near = same.firstOrNull { GlyphCompare.score(q, entryOf(it)) >= MERGE_SIM }
        if (near != null) near.count += 1
        else {
            list.add(Sample(wordId, text, q.sig.pts.copyOf(), q.sig.aspect, 1))
            while (list.size > MAX_PER_SCRIPT) {
                val drop = list.minByOrNull { it.count } ?: break
                list.remove(drop); entries.remove(drop)
            }
        }
        persist(ctx)
    }

    fun reset(ctx: Context) = synchronized(lock) {
        ensure(ctx); data.clear(); entries.clear(); persist(ctx)
    }
}
