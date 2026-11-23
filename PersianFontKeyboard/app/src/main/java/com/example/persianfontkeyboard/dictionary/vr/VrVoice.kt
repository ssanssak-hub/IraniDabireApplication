package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * راهنمای صوتی تالار با موتور گفتار خود گوشی (بدون مجوز و بدون اینترنت اضافه).
 * اگر زبان فارسی روی گوشی نصب نباشد، متن فارسی بی‌صدا رد می‌شود و آوانگاری انگلیسی همچنان خوانده می‌شود.
 */
class VrVoice(context: Context) {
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

    fun stop() { try { engine?.stop() } catch (_: Throwable) {} }

    fun shutdown() {
        try { engine?.stop(); engine?.shutdown() } catch (_: Throwable) {}
        engine = null
        ready = false
    }
}
