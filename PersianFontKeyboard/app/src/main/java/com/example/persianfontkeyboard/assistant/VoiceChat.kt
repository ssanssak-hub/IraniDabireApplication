package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.SpeechQuick
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.*
import android.widget.Toast

/** گفت‌وگوی صوتی: گوش می‌دهد، پاسخ را می‌خواند و دوباره گوش می‌دهد. */
class VoiceChat(private val act: Activity, private val heard: (String) -> Unit) {
    var on = false
        private set
    var lang = "fa-IR"
    private var mic: SpeechRecognizer? = null
    fun toggle() {
        if (on) { stop(); toast("گفت‌وگوی صوتی خاموش شد"); return }
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41); return
        }
        on = true
        listen()
    }

    private fun listen() {
        if (!on) return
        mic?.destroy()
        mic = SpeechRecognizer.createSpeechRecognizer(act).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle) {
                    val said = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (said != null) heard(said) else stop()
                }
                override fun onError(error: Int) { stop(); toast("چیزی نشنیدم؛ گفت‌وگوی صوتی خاموش شد") }
                override fun onReadyForSpeech(p: Bundle?) { toast("بفرمایید…") }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(b: Bundle?) {}
                override fun onEvent(type: Int, b: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang))
        }
    }

    /** با موتور گفتار خود برنامه می‌خواند. [force] برای پاسخِ پیام صوتی است. */
    fun answered(text: String, force: Boolean = false) {
        if (!on && !force) return
        SpeechQuick.speakHighlighted(act, text.substringBefore("منابع:").take(3500), {}) { act.runOnUiThread { listen() } }
    }

    fun stop() { on = false; mic?.destroy(); mic = null; SpeechQuick.stop() }
    fun release() = stop()
    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_SHORT).show()
}
