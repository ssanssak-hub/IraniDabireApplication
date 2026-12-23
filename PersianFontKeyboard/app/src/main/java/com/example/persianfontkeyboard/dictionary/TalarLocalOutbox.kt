package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import java.io.File

/**
 * «تالار گفتگو» (آنلاین) فقط پیام متنی به سرور می‌فرستد.
 * عکس، فیلم، فایل، وویس، گیف و… فقط روی همین گوشی می‌مانند و فقط خود کاربر آن‌ها را می‌بیند.
 * این کلاس هیچ ارتباطی با شبکه ندارد.
 */
object TalarLocalOutbox {
    private const val FILE = "talar_online_local.jsonl"
    private const val PREFS = "talar_online_local"
    private const val MAX_KEEP = 100

    fun notice(): String = AppLang.t(
        "⛔ این قابلیت توسط ادمین رد شده؛ برای کاربران دیگر ارسال نشد و فقط شما می‌بینید.",
        "⛔ This feature was rejected by the admin; it was not sent to other users and only you can see it."
    )

    private fun file(c: Context) = File(c.applicationContext.filesDir, FILE)

    @Synchronized
    fun all(c: Context): List<OfflineMsg> = try {
        val f = file(c)
        if (!f.exists()) emptyList() else {
            val now = System.currentTimeMillis()
            f.readLines(Charsets.UTF_8).mapNotNull { OfflineTalarProtocol.decode(it.toByteArray(Charsets.UTF_8), now) }
        }
    } catch (_: Exception) {
        emptyList()
    }

    @Synchronized
    private fun write(c: Context, list: List<OfflineMsg>) {
        try {
            file(c).writeText(list.joinToString("") { String(OfflineTalarProtocol.encode(it), Charsets.UTF_8) + "\n" }, Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun add(c: Context, senderId: String, nick: String, text: String, att: OfflineAttach): Boolean {
        val m = OfflineTalarProtocol.newMessage(senderId, nick, text, System.currentTimeMillis(), att = att) ?: return false
        write(c, (all(c) + m).takeLast(MAX_KEEP))
        return true
    }

    @Synchronized
    fun remove(c: Context, id: String) = write(c, all(c).filter { it.id != id })

    fun referencedFileIds(c: Context): Set<String> =
        all(c).mapNotNull { m -> m.att?.fid?.takeIf { it.isNotEmpty() } }.toSet()

    // ─── مسدودکردن شخصی (فقط پنهان‌کردن روی همین گوشی) ───
    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun hidden(c: Context): Set<String> = prefs(c).getStringSet("hidden", emptySet()).orEmpty()
    fun hide(c: Context, uid: String) = prefs(c).edit().putStringSet("hidden", hidden(c) + uid).apply()
    fun unhideAll(c: Context) = prefs(c).edit().remove("hidden").apply()
}
