package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.content.Context
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject

/** آنچه دستیار شنید و کرد (۱۰۰ مورد آخر، فقط روی گوشی). */
object AssistantHistory {
    class Entry(val heard: String, val done: String, val id: String, val at: Long)

    private fun p(c: Context) = c.getSharedPreferences("voice_history", Context.MODE_PRIVATE)

    fun all(c: Context): List<Entry> = runCatching {
        val a = JSONArray(p(c).getString("log", "[]"))
        (0 until a.length()).map { a.getJSONObject(it) }.map { Entry(it.getString("h"), it.getString("d"), it.optString("i"), it.optLong("t")) }
    }.getOrDefault(emptyList())

    fun add(c: Context, heard: String, done: String, id: String) {
        if (!AssistantPrefs.flag(c, "history", true)) return
        val a = JSONArray()
        (listOf(Entry(heard.take(200), done.take(200), id, System.currentTimeMillis())) + all(c)).take(100).forEach {
            a.put(JSONObject().put("h", it.heard).put("d", it.done).put("i", it.id).put("t", it.at))
        }
        p(c).edit().putString("log", a.toString()).apply()
    }

    private fun bad(said: String, id: String) = "${AssistantCore.normalize(said)}|$id"
    fun rejected(c: Context, said: String, id: String) = bad(said, id) in p(c).getStringSet("bad", emptySet()).orEmpty()

    /** «این نبود»: آن برداشت دیگر تکرار نمی‌شود و اگر بشود برمی‌گردد. */
    fun wrong(act: Activity, e: Entry?, core: AssistantCore?): String {
        if (e == null || e.id.isEmpty()) return "کاری برای اصلاح نیست"
        p(act).edit().putStringSet("bad", p(act).getStringSet("bad", emptySet()).orEmpty() + bad(e.heard, e.id)).apply()
        PrefShortcuts(act, "voice_learned").remove(AssistantCore.normalize(e.heard))
        val undone = when {
            e.id.startsWith("go:") -> { @Suppress("DEPRECATION") act.onBackPressed(); "برگشتم" }
            // فقط متنی که همین صفحه نوشته برمی‌گردد
            core != null && e.done.startsWith("نوشتم") -> core.handle("برگردون").message
            else -> "این کار خودکار برنمی‌گردد"
        }
        return "یادم ماند؛ $undone"
    }

    fun show(act: Activity) {
        val items = all(act)
        val time = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US)
        val d = AlertDialog.Builder(act).setTitle("تاریخچه").setPositiveButton("بستن", null)
        if (items.isEmpty()) d.setMessage("خالی است")
        else d.setItems(items.map { "${time.format(java.util.Date(it.at))}  «${it.heard}»\n${it.done}" }.toTypedArray()) { _, i ->
            val e = items[i]
            AlertDialog.Builder(act).setTitle("«${e.heard}»").setMessage(e.done)
                .setPositiveButton("این نبود") { _, _ -> android.widget.Toast.makeText(act, wrong(act, e, null), android.widget.Toast.LENGTH_LONG).show() }
                .setNegativeButton("بستن", null).show()
        }.setNegativeButton("پاک کردن") { _, _ -> p(act).edit().clear().apply() }
        d.show()
    }
}
