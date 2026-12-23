package com.example.persianfontkeyboard.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import java.util.Locale

/** گفت‌وگوی صوتی: گوش می‌دهد، پاسخ را می‌خواند و دوباره گوش می‌دهد. */
class VoiceChat(private val act: Activity, private val heard: (String) -> Unit) {
    var on = false
        private set
    private var mic: SpeechRecognizer? = null
    private val tts: TextToSpeech = TextToSpeech(act.applicationContext) {}

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { act.runOnUiThread { listen() } }
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) { act.runOnUiThread { listen() } }
        })
    }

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
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR"))
        }
    }

    fun answered(text: String) {
        if (!on) return
        tts.language = Locale("fa", "IR")
        if (tts.speak(text.substringBefore("منابع:").take(3500), TextToSpeech.QUEUE_FLUSH, null, "chat") != TextToSpeech.SUCCESS) listen()
    }

    fun stop() { on = false; mic?.destroy(); mic = null; tts.stop() }
    fun release() { stop(); tts.shutdown() }
    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_SHORT).show()
}
