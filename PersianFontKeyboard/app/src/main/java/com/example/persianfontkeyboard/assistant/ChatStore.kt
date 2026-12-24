package com.example.persianfontkeyboard.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** گفت‌وگوها و یادداشت‌های ماندگار؛ روی گوشی و بدون پشتیبان‌گیری ابری. */
object ChatStore {
    class Chat(val turns: ArrayList<Pair<String, String>> = ArrayList(), var file: String? = null, var image: String? = null) {
        var pinned = false
        /** فایل انتخاب‌شده‌ای که هنوز به گفت‌وگو ارسال نشده. */
        var pending = false
        /** نشانی فیلم یا صدای پیوست، برای پخش‌کنندهٔ استودیو. */
        var media: String? = null
        /** شمارهٔ نوبت ← "نام\nمسیر تصویر". */
        val files = HashMap<Int, String>()
        fun title() = turns.firstOrNull()?.first?.replace('\n', ' ')?.take(40) ?: "گفت‌وگوی تازه"
    }

    /** تازه‌ترین گفت‌وگو اول. */
    val chats = ArrayList<Chat>()
    var current = Chat()
        private set
    private var loaded = false

    private fun store(c: Context) = File(c.noBackupFilesDir, "assistant_chats.json")

    private fun read(json: JSONObject): Chat {
        val chat = Chat(file = json.optString("file").ifEmpty { null }, image = json.optString("image").ifEmpty { null })
        chat.pinned = json.optBoolean("pinned")
        chat.pending = json.optBoolean("pending")
        chat.media = json.optString("media").ifEmpty { null }
        json.optJSONObject("files")?.let { f -> f.keys().forEach { k -> chat.files[k.toInt()] = f.getString(k) } }
        val turns = json.getJSONArray("turns")
        for (i in 0 until turns.length()) chat.turns.add(turns.getJSONArray(i).getString(0) to turns.getJSONArray(i).getString(1))
        return chat
    }

    @Synchronized fun load(c: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val old = File(c.noBackupFilesDir, "assistant_chat.json")
            if (store(c).exists()) {
                val json = JSONObject(store(c).readText())
                val all = json.getJSONArray("chats")
                for (i in 0 until all.length()) chats.add(read(all.getJSONObject(i)))
                current = chats.getOrNull(json.optInt("current")) ?: Chat()
            } else if (old.exists()) {
                // گفت‌وگوی نسخهٔ قبلی برنامه
                current = read(JSONObject(old.readText()))
                chats.add(current)
                old.delete()
            }
        }
    }

    @Synchronized fun save(c: Context) {
        runCatching {
            if (current.turns.isNotEmpty() || current.file != null) if (current !in chats) chats.add(0, current)
            while (chats.size > 30) chats.removeAt(chats.lastIndex)
            val all = JSONArray()
            chats.forEach { chat ->
                val turns = JSONArray()
                chat.turns.takeLast(200).forEach { turns.put(JSONArray().put(it.first).put(it.second)) }
                val files = JSONObject()
                val cut = maxOf(0, chat.turns.size - 200)
                chat.files.forEach { (i, v) -> if (i >= cut) files.put((i - cut).toString(), v) }
                all.put(JSONObject().put("files", files).put("pending", chat.pending).put("media", chat.media.orEmpty()).put("turns", turns).put("file", chat.file.orEmpty()).put("image", chat.image.orEmpty()).put("pinned", chat.pinned))
            }
            val temp = File(c.noBackupFilesDir, "assistant_chats.tmp")
            temp.writeText(JSONObject().put("chats", all).put("current", chats.indexOf(current)).toString())
            temp.renameTo(store(c))
            val videos = (chats + current).flatMap { c -> (c.files.values + listOfNotNull(c.media)).flatMap { it.split('\n') } }
                .map { it.substringBefore('\t') }.toSet()
            File(c.noBackupFilesDir, "assistant_video").listFiles()?.forEach { if (it.path !in videos) it.delete() }
            // تصویرهایی که دیگر در هیچ گفت‌وگویی نیستند پاک می‌شوند
            val used = chats.mapNotNull { it.image }.toSet() + listOfNotNull(current.image) +
                (chats + current).flatMap { c -> c.files.values.map { it.substringAfter('\n', "").substringBefore('\n') } }
            File(c.noBackupFilesDir, "assistant_media").listFiles()?.forEach { if (it.path !in used) it.delete() }
        }
    }

    @Synchronized fun open(chat: Chat) { current = chat }
    @Synchronized fun new() { current = Chat() }
    @Synchronized fun delete(chat: Chat) {
        chats.remove(chat)
        if (current === chat) current = Chat()
    }

    private fun prefs(c: Context) = c.getSharedPreferences("voice_assistant", Context.MODE_PRIVATE)
    fun memory(c: Context) = prefs(c).getString("memory", "").orEmpty()
    fun setMemory(c: Context, text: String) = prefs(c).edit().putString("memory", text.takeLast(1500)).apply()
    fun remember(c: Context, note: String) = setMemory(c, (memory(c) + "\n" + note).trim())

    /** ۰ کم، ۱ متوسط، ۲ زیاد (پیش‌فرض). */
    fun memoryLevel(c: Context) = prefs(c).getInt("memoryLevel", 2)
    fun setMemoryLevel(c: Context, level: Int) = prefs(c).edit().putInt("memoryLevel", level).apply()
    /** ۰ کوتاه، ۱ معمولی، ۲ کامل. */
    fun style(c: Context) = prefs(c).getInt("style", 0)
    fun setStyle(c: Context, style: Int) = prefs(c).edit().putInt("style", style).apply()
}
