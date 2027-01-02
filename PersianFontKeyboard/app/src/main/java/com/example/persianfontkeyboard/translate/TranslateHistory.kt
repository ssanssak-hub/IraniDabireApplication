package com.example.persianfontkeyboard.translate

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * تاریخچه، علاقه‌مندی‌ها و اصلاح‌های کاربر «موتور ترجمه».
 * ترجمه‌هایی که قبلاً انجام شده‌اند دوباره از اینجا خوانده می‌شوند (سریع و آفلاین)،
 * و اگر کاربر ترجمه‌ای را اصلاح کند، دفعهٔ بعد همان اصلاح اعمال می‌شود.
 */
object TranslateHistory {

    class Entry(
        val src: String,
        val out: String,
        val from: String,
        val to: String,
        val engine: String,
        val ts: Long,
        var fav: Boolean = false,
        /** true = ترجمه را خود کاربر اصلاح یا نوشته است */
        val user: Boolean = false
    )

    private const val FILE = "translate_history.json"
    private const val MAX = 400
    private val lock = Any()
    private var cache: MutableList<Entry>? = null

    private fun key(t: String): String = t.trim().replace(Regex("\\s+"), " ").lowercase()

    private fun same(a: Entry, src: String, from: String, to: String): Boolean =
        a.from == from && a.to == to && key(a.src) == key(src)

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE)

    private fun load(ctx: Context): MutableList<Entry> {
        cache?.let { return it }
        val list = ArrayList<Entry>()
        try {
            val f = file(ctx)
            if (f.exists()) {
                val arr = JSONArray(f.readText(Charsets.UTF_8))
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    list.add(
                        Entry(
                            o.optString("s"), o.optString("r"), o.optString("f"), o.optString("t"),
                            o.optString("e"), o.optLong("ts"), o.optBoolean("fav"), o.optBoolean("u")
                        )
                    )
                }
            }
        } catch (_: Exception) {
        }
        cache = list
        return list
    }

    private fun save(ctx: Context) {
        try {
            val list = cache ?: return
            val arr = JSONArray()
            for (e in list) {
                arr.put(
                    JSONObject().put("s", e.src).put("r", e.out).put("f", e.from).put("t", e.to)
                        .put("e", e.engine).put("ts", e.ts).put("fav", e.fav).put("u", e.user)
                )
            }
            // اول فایل موقت، بعد جایگزینی؛ تا بسته‌شدن ناگهانی برنامه تاریخچه را خالی نکند
            val tmp = File(file(ctx).path + ".tmp")
            tmp.writeText(arr.toString(), Charsets.UTF_8)
            tmp.renameTo(file(ctx))
        } catch (_: Exception) {
        }
    }

    /** ترجمهٔ قبلی همین متن (اصلاح کاربر اولویت دارد). */
    fun find(ctx: Context, src: String, from: String, to: String): Entry? = synchronized(lock) {
        load(ctx).filter { same(it, src, from, to) }.maxWithOrNull(compareBy<Entry>({ it.user }, { it.ts }))
    }

    fun add(ctx: Context, src: String, out: String, from: String, to: String, engine: String, user: Boolean = false) {
        if (src.isBlank() || out.isBlank()) return
        synchronized(lock) {
            val list = load(ctx)
            val old = list.firstOrNull { same(it, src, from, to) }
            val fav = old?.fav ?: false
            // اصلاح کاربر را ترجمهٔ ماشینی بعدی از بین نمی‌برد
            if (old != null && old.user && !user) return
            list.removeAll { same(it, src, from, to) }
            list.add(0, Entry(src.trim(), out.trim(), from, to, engine, System.currentTimeMillis(), fav, user))
            while (list.size > MAX) {
                val idx = list.indexOfLast { !it.fav && !it.user }
                if (idx < 0) list.removeAt(list.size - 1) else list.removeAt(idx)
            }
            save(ctx)
        }
    }

    fun all(ctx: Context): List<Entry> = synchronized(lock) { load(ctx).toList() }

    fun count(ctx: Context): Int = synchronized(lock) { load(ctx).size }

    fun setFav(ctx: Context, e: Entry, fav: Boolean) = synchronized(lock) {
        e.fav = fav
        save(ctx)
    }

    /** وضعیت ستارهٔ یک ترجمه (برای نمایش دکمهٔ ⭐). */
    fun isFav(ctx: Context, src: String, from: String, to: String): Boolean = synchronized(lock) {
        load(ctx).any { same(it, src, from, to) && it.fav }
    }

    fun toggleFav(ctx: Context, src: String, from: String, to: String): Boolean = synchronized(lock) {
        val e = load(ctx).firstOrNull { same(it, src, from, to) } ?: return false
        e.fav = !e.fav
        save(ctx)
        e.fav
    }

    fun remove(ctx: Context, e: Entry) = synchronized(lock) {
        load(ctx).remove(e)
        save(ctx)
    }

    /** پاک‌کردن تاریخچه؛ علاقه‌مندی‌ها و اصلاح‌های کاربر در صورت [keepImportant] می‌مانند. */
    fun clear(ctx: Context, keepImportant: Boolean) = synchronized(lock) {
        val list = load(ctx)
        if (keepImportant) list.removeAll { !it.fav && !it.user } else list.clear()
        save(ctx)
    }
}
