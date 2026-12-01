package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings

/**
 * راهنمای صوتی تالار با موتور گفتار خود گوشی (بدون مجوز و بدون اینترنت اضافه).
 * اگر زبان فارسی روی گوشی نصب نباشد، متن فارسی بی‌صدا رد می‌شود و آوانگاری انگلیسی همچنان خوانده می‌شود.
 */
class VrVoice(context: Context) {
    private val app: Context = context.applicationContext
    private var fxHelper: AudioHelper? = null
    private val fxQueue = ArrayDeque<SpeechSettings.Plan>()
    private var fxBusy = false
    @Volatile var enabled = true

    private var engine: TextToSpeech? = null
    private var ready = false
    private var faOk = false
    private var enOk = false

    init {
        var created: TextToSpeech? = null
        created = TextToSpeech(context.applicationContext) { status ->
            val t = created
            if (status == TextToSpeech.SUCCESS && t != null) {
                try {
                    enOk = t.isLanguageAvailable(Locale.ENGLISH) >= TextToSpeech.LANG_AVAILABLE
                    faOk = t.isLanguageAvailable(Locale("fa", "IR")) >= TextToSpeech.LANG_AVAILABLE
                    ready = true
                } catch (_: Throwable) {
                }
            }
        }
        engine = created
    }

    /** [persian] = true: زبان فارسی؛ وگرنه انگلیسی. [append] = true: بعد از گفتهٔ قبلی، نه جای آن. */
    fun say(text: String, persian: Boolean, append: Boolean = false) {
        if (enabled && text.isNotBlank() && useFx()) {
            sayWithFx(text, persian, append)
            return
        }
        val t = engine ?: return
        if (!enabled || !ready || text.isBlank()) return
        if (persian && !faOk) return
        if (!persian && !enOk) return
        try {
            t.setLanguage(if (persian) Locale("fa", "IR") else Locale.ENGLISH)
            t.speak(text, if (append) TextToSpeech.QUEUE_ADD else TextToSpeech.QUEUE_FLUSH, null, "vr")
        } catch (_: Throwable) {
        }
    }

    /** افکت موتور گفتار فقط وقتی روی راهنمای تالار اعمال می‌شود که کاربر در «موتور گفتار» خواسته باشد. */
    private fun useFx(): Boolean {
        val fx = SpeechSettings.fx(app)
        return fx.id != "none" && fx.ff != "anull" && SpeechSettings.fxOnVr(app)
    }

    private fun sayWithFx(text: String, persian: Boolean, append: Boolean) {
        val h = fxHelper ?: AudioHelper(app).also { fxHelper = it }
        if (!append) fxQueue.clear()
        fxQueue.addLast(SpeechSettings.Plan(text.trim(), if (persian) "fa" else "en", persian))
        if (!fxBusy || !append) nextFx(h)
    }

    private fun nextFx(h: AudioHelper) {
        val plan = fxQueue.removeFirstOrNull()
        if (plan == null) {
            fxBusy = false
            return
        }
        fxBusy = true
        h.speakPlan(plan, onError = { }, onDone = { nextFx(h) })
    }

    fun stop() {
        try { engine?.stop() } catch (_: Throwable) {}
        fxQueue.clear()
        fxBusy = false
        try { fxHelper?.stop() } catch (_: Throwable) {}
    }

    fun shutdown() {
        try { engine?.stop(); engine?.shutdown() } catch (_: Throwable) {}
        fxQueue.clear()
        fxBusy = false
        try { fxHelper?.release() } catch (_: Throwable) {}
        fxHelper = null
        engine = null
        ready = false
    }
}
