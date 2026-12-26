package com.example.persianfontkeyboard.handwriting

import android.content.Context
import com.example.persianfontkeyboard.stylus.InkPoint
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** حافظهٔ «این شکل یعنی این واژه»: از انتخاب‌های کاربر و تمرین دست‌خط؛ فقط روی همین گوشی. */
object ScreenInkMemory {

    private const val FILE = "screen_ink_memory.json"
    private const val CAP = 1200

    private class Entry(val lang: String, val term: String, val shape: List<FloatArray>)

    private var cache: MutableList<Entry>? = null
    private val io = Executors.newSingleThreadExecutor()

    fun featureOf(strokes: List<List<InkPoint>>): List<FloatArray> =
        ScreenInkGestures.feature(strokes.map { s ->
            FloatArray(s.size * 2) { if (it % 2 == 0) s[it / 2].x else s[it / 2].y }
        })

    private fun all(c: Context): MutableList<Entry> = cache ?: load(c).also { cache = it }

    private fun parse(arr: JSONArray): MutableList<Entry> = MutableList(arr.length()) { i ->
        val o = arr.getJSONObject(i)
        val strokes = o.getJSONArray("s")
        Entry(o.getString("l"), o.getString("t"), List(strokes.length()) { k ->
            val a = strokes.getJSONArray(k)
            FloatArray(a.length()) { a.getInt(it) / 1000f }
        })
    }

    private fun toJson(list: List<Entry>): JSONArray {
        val arr = JSONArray()
        for (e in list) {
            val strokes = JSONArray()
            for (s in e.shape) strokes.put(JSONArray().also { a -> for (v in s) a.put((v * 1000).roundToInt()) })
            arr.put(JSONObject().put("l", e.lang).put("t", e.term).put("s", strokes))
        }
        return arr
    }

    private fun load(c: Context): MutableList<Entry> = try {
        parse(JSONArray(File(c.filesDir, FILE).readText()))
    } catch (e: Exception) {
        ArrayList()
    }

    fun export(c: Context): JSONArray = toJson(all(c))

    /** نمونه‌های تازه افزوده می‌شوند؛ نمونه‌های تکراری نه. */
    fun import(c: Context, arr: JSONArray) {
        val list = all(c)
        for (n in parse(arr)) {
            if (list.none { it.lang == n.lang && it.term == n.term && ScreenInkGestures.distance(it.shape, n.shape) < 0.005f }) list.add(n)
        }
        while (list.size > CAP) list.removeAt(0)
        save(c)
    }

    private fun save(c: Context) {
        val list = all(c).toList()
        val file = File(c.applicationContext.filesDir, FILE)
        io.execute {
            try {
                file.writeText(toJson(list).toString())
            } catch (e: Exception) {
                // حافظه فقط کمکی است
            }
        }
    }

    fun find(c: Context, lang: String, shape: List<FloatArray>): String? {
        var best: String? = null
        var bestD = ScreenInkGestures.SAME_SHAPE
        // تازه‌ترین‌ها آخر فهرست‌اند و در برابری برنده‌اند
        for (e in all(c)) {
            if (e.lang != lang) continue
            val d = ScreenInkGestures.distance(e.shape, shape)
            if (d <= bestD) { best = e.term; bestD = d }
        }
        return best
    }

    fun add(c: Context, lang: String, shape: List<FloatArray>, term: String) {
        if (shape.isEmpty() || term.isBlank()) return
        val list = all(c)
        // انتخاب تازه جای برداشت قبلی از همین شکل را می‌گیرد
        list.removeAll { it.lang == lang && it.term != term && ScreenInkGestures.distance(it.shape, shape) < ScreenInkGestures.SAME_SHAPE / 2 }
        list.add(Entry(lang, term, shape))
        while (list.size > CAP) list.removeAt(0)
        save(c)
    }

    fun forget(c: Context, lang: String, shape: List<FloatArray>, term: String) {
        val removed = all(c).removeAll {
            it.lang == lang && it.term == term && ScreenInkGestures.distance(it.shape, shape) <= ScreenInkGestures.SAME_SHAPE
        }
        if (removed) save(c)
    }

    fun count(c: Context): Int = all(c).size

    fun countOf(c: Context, lang: String, term: String): Int = all(c).count { it.lang == lang && it.term == term }

    fun clear(c: Context) {
        all(c).clear()
        save(c)
    }
}
