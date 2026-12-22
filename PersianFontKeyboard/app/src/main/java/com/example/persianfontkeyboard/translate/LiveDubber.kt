package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings

/**
 * «دوبلهٔ ترجمه»: ترجمهٔ هر خط را با «موتور گفتار» برنامه (همان تنظیمات صدا، سرعت و موتور عصبی/گوشی در صفحهٔ
 * موتور گفتار) می‌خواند و هنگام خواندن، صدای اصلی فیلم را کم می‌کند و بعد برمی‌گرداند.
 *
 * اگر خواندن از فیلم عقب بماند، خط‌های میانی کنار گذاشته می‌شوند و فقط تازه‌ترین خط خوانده می‌شود
 * (همیشه روی نخ اصلی صدا بزنید).
 */
class LiveDubber(
    ctx: Context,
    /** تنظیم بلندی صدای فیلم (۰ تا ۱). */
    private val setMovieVolume: (Float) -> Unit,
    /** بلندی صدای فیلم هنگام خواندن ترجمه. */
    private val duckLevel: () -> Float
) {
    private val app = ctx.applicationContext
    private var audio: AudioHelper? = null
    private var speaking = false
    private var pending: Pair<String, String>? = null
    private var token = 0

    val isSpeaking: Boolean get() = speaking

    /** [lang] زبان خواندن (کد زبان مقصد). */
    fun speak(text: String, lang: String) {
        val clean = text.replace('\n', ' ').replace('♪', ' ').trim()
        if (clean.isEmpty()) return
        if (speaking) {
            pending = clean to lang        // فقط تازه‌ترین خط در صف می‌ماند
            return
        }
        begin(clean, lang)
    }

    private fun begin(text: String, lang: String) {
        val helper = audio ?: AudioHelper(app).also { audio = it }
        speaking = true
        val mine = ++token
        setMovieVolume(duckLevel())
        helper.speakPlan(
            SpeechSettings.Plan(text, lang, lang == "fa"),
            { _ -> },
            false,
            onDone = { _ ->
                if (mine == token) {      // وگرنه بین‌راهی قطع شده است
                    speaking = false
                    val next = pending
                    pending = null
                    if (next != null) begin(next.first, next.second) else setMovieVolume(1f)
                }
            }
        )
    }

    fun stop() {
        token++
        pending = null
        speaking = false
        try {
            audio?.stop()
        } catch (_: Exception) {
        }
        setMovieVolume(1f)
    }

    fun release() {
        stop()
        try {
            audio?.release()
        } catch (_: Exception) {
        }
        audio = null
    }
}
