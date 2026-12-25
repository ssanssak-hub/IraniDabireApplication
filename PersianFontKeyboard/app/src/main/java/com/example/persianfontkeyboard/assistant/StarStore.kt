package com.example.persianfontkeyboard.assistant

import android.content.Context
import org.json.JSONArray
import java.io.File

/** دستورهای شخصی ✨ و تاریخچهٔ تغییرها؛ فقط روی گوشی. */
object StarStore {
    class Change(val before: String, val after: String, val time: Long)

    fun commands(c: Context): List<Pair<String, String>> = runCatching {
        val all = JSONArray(ChatSettings.text(c, "commands").ifEmpty { "[]" })
        (0 until all.length()).map { all.getJSONArray(it).getString(0) to all.getJSONArray(it).getString(1) }
    }.getOrDefault(emptyList())

    fun saveCommands(c: Context, list: List<Pair<String, String>>) =
        ChatSettings.set(c, "commands", JSONArray(list.map { JSONArray().put(it.first).put(it.second) }).toString())

    /** دستورهای آماده و سپس شخصی. */
    fun all(c: Context) = KeyboardAi.ORDERS + commands(c)

    private fun file(c: Context) = File(c.noBackupFilesDir, "assistant_star_history.json")

    fun history(c: Context): List<Change> = runCatching {
        val all = JSONArray(file(c).readText())
        (0 until all.length()).map { all.getJSONArray(it).run { Change(getString(0), getString(1), getLong(2)) } }
    }.getOrDefault(emptyList())

    /** تازه‌ترین اول؛ حداکثر ۳۰ مورد. */
    fun record(c: Context, before: String, after: String) {
        val all = listOf(Change(before, after, System.currentTimeMillis())) + history(c).take(29)
        runCatching { file(c).writeText(JSONArray(all.map { JSONArray().put(it.before).put(it.after).put(it.time) }).toString()) }
    }

    fun clear(c: Context) { file(c).delete() }
}
