package com.example.persianfontkeyboard.dictionary

import android.content.Context

/** «بی‌سیم»: وویس‌های کوتاهی که نامشان با ptt_ شروع می‌شود، روی صفحهٔ باز تالار خودکار پخش می‌شوند. */
class TalarPtt(private val c: Context) {
    companion object {
        const val PREFIX = "ptt_"
        private const val PREFS = "talar_ptt"
        fun autoPlay(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("auto", true)
        fun setAutoPlay(c: Context, on: Boolean) =
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("auto", on).apply()
    }

    private val waiting = ArrayList<Pair<String, Long>>()

    fun onMessage(m: OfflineMsg, myId: String) {
        val a = m.att ?: return
        if (m.senderId == myId || a.kind != AttachKind.VOICE || !a.name.startsWith(PREFIX)) return
        if (!autoPlay(c) || System.currentTimeMillis() - m.ts > 60_000L) return
        waiting.add(a.fid to System.currentTimeMillis())
        playNext()
    }

    /** با رسیدن فایل یا تمام‌شدن پخش قبلی صدا زده می‌شود. */
    fun playNext() {
        waiting.removeAll { System.currentTimeMillis() - it.second > 120_000L }
        if (TalarAudio.playing) return
        val item = waiting.firstOrNull { OfflineTalarFiles.get(c, it.first) != null } ?: return
        waiting.remove(item)
        val f = OfflineTalarFiles.get(c, item.first) ?: return
        TalarAudio.toggle(f, item.first) { playNext() }
    }

    fun clear() = waiting.clear()
}
