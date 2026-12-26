package com.example.persianfontkeyboard.handwriting

import android.content.Context
import org.json.JSONObject
import java.io.File

/** آمار تشخیص و جفت‌واژه‌ها (برای گزارش تمرین و پیش‌بینی)؛ فقط روی همین گوشی. */
object ScreenInkData {

    private const val FILE = "screen_ink_data.json"
    private const val HITS = "hits"
    private const val MISSES = "misses"
    private const val NEXT = "next"

    private var cache: JSONObject? = null

    private fun root(c: Context): JSONObject = cache ?: read(c).also { cache = it }

    private fun read(c: Context): JSONObject = try {
        JSONObject(File(c.filesDir, FILE).readText())
    } catch (e: Exception) {
        JSONObject()
    }

    private fun part(o: JSONObject, key: String): JSONObject =
        o.optJSONObject(key) ?: JSONObject().also { o.put(key, it) }

    fun save(c: Context) {
        try {
            File(c.filesDir, FILE).writeText(root(c).toString())
        } catch (e: Exception) {
            // آمار فقط کمکی است
        }
    }

    private fun bump(o: JSONObject, key: String, by: Int) {
        o.put(key, (o.optInt(key) + by).coerceAtLeast(0))
    }

    private fun map(o: JSONObject?): Map<String, Int> {
        val out = HashMap<String, Int>()
        if (o != null) for (k in o.keys()) out[k] = o.optInt(k)
        return out
    }

    fun hit(c: Context, term: String, by: Int = 1) = bump(part(root(c), HITS), term, by)
    fun miss(c: Context, term: String) = bump(part(root(c), MISSES), term, 1)

    fun pair(c: Context, previous: String, next: String, by: Int = 1) {
        val all = part(root(c), NEXT)
        if (all.length() > 3000 && !all.has(previous)) return
        bump(part(all, previous), next, by)
    }

    fun nextOf(c: Context, previous: String): Map<String, Int> = map(root(c).optJSONObject(NEXT)?.optJSONObject(previous))
    fun hits(c: Context): Map<String, Int> = map(root(c).optJSONObject(HITS))
    fun misses(c: Context): Map<String, Int> = map(root(c).optJSONObject(MISSES)).filterValues { it > 0 }

    fun export(c: Context): JSONObject = JSONObject(root(c).toString())

    /** ادغام: برای هر شمارنده مقدار بزرگ‌تر می‌ماند (وارد کردن دوباره چیزی را دوبرابر نمی‌کند). */
    fun import(c: Context, from: JSONObject) {
        fun merge(into: JSONObject, add: JSONObject) {
            for (k in add.keys()) {
                val child = add.optJSONObject(k)
                if (child != null) merge(part(into, k), child)
                else into.put(k, maxOf(into.optInt(k), add.optInt(k)))
            }
        }
        merge(root(c), from)
        save(c)
    }

    fun clear(c: Context) {
        cache = JSONObject()
        save(c)
    }
}
