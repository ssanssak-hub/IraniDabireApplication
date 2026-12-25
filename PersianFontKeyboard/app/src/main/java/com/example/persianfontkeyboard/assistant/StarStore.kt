package com.example.persianfontkeyboard.assistant

import android.content.Context
import org.json.JSONArray
import java.io.File

/** دستورهای شخصی ✨ و تاریخچهٔ تغییرها؛ فقط روی گوشی. */
object StarStore {
    class Change(val before: String, val after: String, val time: Long)

    fun commands(c: Context): List<Pair<String, String>> = read(c, "commands")

    fun saveCommands(c: Context, list: List<Pair<String, String>>) = keeping(c) { write(c, "commands", list) }

    /** زنجیره‌ها: مرحله‌ها با [KeyboardAi.STEP] از هم جدا می‌شوند. */
    fun chains(c: Context): List<Pair<String, String>> = read(c, "chains")

    fun saveChains(c: Context, list: List<Pair<String, String>>) = keeping(c) { write(c, "chains", list) }

    private fun read(c: Context, key: String): List<Pair<String, String>> = runCatching {
        val all = JSONArray(ChatSettings.text(c, key).ifEmpty { "[]" })
        (0 until all.length()).map { all.getJSONArray(it).getString(0) to all.getJSONArray(it).getString(1) }
    }.getOrDefault(emptyList())

    private fun write(c: Context, key: String, list: List<Pair<String, String>>) =
        ChatSettings.set(c, key, JSONArray(list.map { JSONArray().put(it.first).put(it.second) }).toString())

    /** شمارهٔ دستورها با افزودن و حذف جابه‌جا می‌شود؛ انتخاب‌های کاربر روی همان دستور می‌ماند. */
    private fun keeping(c: Context, change: () -> Unit) {
        val before = all(c)
        val keys = listOf("starDefault") + KeyboardAi.SWIPES.map { it.second }
        val chosen = keys.filter { ChatSettings.prefs(c).contains(it) }
            .associateWith { before.getOrNull(ChatSettings.int(c, it, -1))?.second }
        change()
        val after = all(c)
        chosen.forEach { (key, order) -> ChatSettings.set(c, key, after.indexOfFirst { it.second == order }) }
    }

    /** دستورهای آماده، شخصی و سپس زنجیره‌ها. */
    fun all(c: Context) = KeyboardAi.ORDERS + commands(c) + chains(c)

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
