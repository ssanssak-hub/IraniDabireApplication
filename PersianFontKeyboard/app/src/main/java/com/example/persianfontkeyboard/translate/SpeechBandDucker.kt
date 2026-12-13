package com.example.persianfontkeyboard.translate

import android.media.audiofx.Equalizer

/**
 * کاهش هوشمند صدای اصلی فیلم در ترجمهٔ زنده: به جای پایین آوردن کل صدا، فقط باندهای اکلایزر که محدودهٔ
 * گفتار (۱۵۰ تا ۳۰۰۰ هرتز) را پوشش می‌دهند به کمینه می‌روند؛ صداهای بم و تیز (ماشین، پرنده، موسیقی) می‌مانند.
 * شناسهٔ جلسهٔ صوتی پخش‌کننده با بازتاب گرفته می‌شود تا به نسخهٔ کتابخانهٔ پخش (media3/exoplayer2) وابسته نشود.
 */
class SpeechBandDucker {
    private var eq: Equalizer? = null
    private var session = -1
    private var bands: List<Int> = emptyList()
    private var minLevel: Short = -1500

    private fun sessionOf(player: Any?): Int = try {
        (player?.javaClass?.getMethod("getAudioSessionId")?.invoke(player) as? Int) ?: 0
    } catch (_: Throwable) {
        0
    }

    /**
     * @return true اگر کاهش در باند گفتار به کار رفته (بنابراین نیازی به پایین آوردن شدید کل صدا نیست)؛
     *         false یعنی دستگاه/پخش‌کننده پشتیبانی نمی‌کند و باید روش قدیمی (کل صدا) به کار برود.
     */
    fun set(player: Any?, on: Boolean): Boolean {
        try {
            val sid = sessionOf(player)
            if (sid <= 0) {
                if (!on) restore()
                return false
            }
            if (eq == null || sid != session) {
                release()
                val e = Equalizer(0, sid)
                minLevel = e.bandLevelRange[0]
                bands = (0 until e.numberOfBands.toInt()).filter { (e.getCenterFreq(it.toShort()) / 1000) in 150..3000 }
                eq = e
                session = sid
            }
            val e = eq ?: return false
            if (bands.isEmpty()) return false
            if (on) {
                for (b in bands) e.setBandLevel(b.toShort(), minLevel)
                e.enabled = true
            } else restore()
            return true
        } catch (_: Throwable) {
            release()
            return false
        }
    }

    private fun restore() {
        val e = eq ?: return
        try {
            for (b in bands) e.setBandLevel(b.toShort(), 0)
            e.enabled = false
        } catch (_: Throwable) {
        }
    }

    fun release() {
        try { eq?.release() } catch (_: Throwable) { }
        eq = null
        session = -1
    }
}
