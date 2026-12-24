package com.example.persianfontkeyboard.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** ذخیرهٔ دستورالعمل‌ها فقط روی گوشی. */
object RoutineStore {
    private fun p(c: Context) = c.getSharedPreferences("voice_routines", Context.MODE_PRIVATE)

    private fun strings(x: JSONArray?) = (0 until (x?.length() ?: 0)).map { x!!.getString(it) }

    fun decode(json: String): List<Routine> {
        val a = JSONArray(json)
        return (0 until minOf(a.length(), 200)).map { i ->
            val o = a.getJSONObject(i)
            Routine(o.getString("name"), strings(o.optJSONArray("aliases")), o.optString("page"),
                strings(o.optJSONArray("steps")), o.optBoolean("onOpen"), o.optInt("time", -1))
        }
    }

    fun encode(list: List<Routine>): String {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("name", it.name).put("aliases", JSONArray(it.aliases)).put("page", it.page)
                .put("steps", JSONArray(it.steps)).put("onOpen", it.onOpen).put("time", it.time))
        }
        return a.toString()
    }

    fun all(c: Context): List<Routine> = runCatching { decode(p(c).getString("all", "[]").orEmpty()) }.getOrDefault(emptyList())

    private fun save(c: Context, list: List<Routine>) {
        val gone = all(c).map { it.name } - list.map { it.name }.toSet()
        p(c).edit().putString("all", encode(list)).apply()
        gone.forEach { RoutineSchedule.cancel(c, it) }
        RoutineSchedule.sync(c, list)
    }

    fun put(c: Context, r: Routine, replacing: String = r.name) =
        save(c, all(c).filter { it.name != replacing && it.name != r.name } + r)

    fun remove(c: Context, name: String) = save(c, all(c).filter { it.name != name })

    /** ورود پشتیبان؛ اجرای خودکار و زمان‌دار خاموش می‌ماند تا خود کاربر روشنش کند. تعداد واردشده. */
    fun import(c: Context, json: String): Int {
        val new = decode(json.trim()).filter { it.name.isNotBlank() && it.steps.isNotEmpty() }
            .map { it.copy(onOpen = false, time = -1) }
        val names = new.map { it.name }.toSet()
        save(c, all(c).filter { it.name !in names } + new)
        return new.size
    }
}
