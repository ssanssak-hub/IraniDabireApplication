package com.example.persianfontkeyboard.assistant

import android.content.Context
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.persianfontkeyboard.dictionary.PiperLocal
import java.io.File

/** خواندن پاسخ: اول صدای فارسیِ دانلودشدهٔ «موتور گفتار» (Piper)، اگر نبود یا خطا داد موتور گوشی. */
class AssistantSpeaker(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var turn = 0
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var done: (() -> Unit)? = null

    private fun finish(id: Int) = main.post {
        if (id == turn) done?.also { done = null }?.invoke()
    }

    /** [onDone] همیشه یک بار صدا زده می‌شود، مگر [stop] شده باشد. */
    fun speak(text: String, onDone: () -> Unit) {
        stop()
        val id = turn
        done = onDone
        if (worker.isShutdown) { finish(id); return }
        worker.execute {
            val file = File(app.cacheDir, "assistant_reply.wav")
            val offline = runCatching {
                PiperLocal.ensureBundled(app)
                PiperLocal.ready(app) && PiperLocal.current(app)?.onnx?.name?.startsWith("fa") == true &&
                    PiperLocal.synth(app, text, 1f, file) == null
            }.getOrDefault(false)
            main.post { if (id == turn) { if (offline) play(file, text, id) else system(text, id) } }
        }
    }

    private fun play(file: File, text: String, id: Int) {
        try {
            player = MediaPlayer().apply {
                setDataSource(file.path)
                setOnCompletionListener { finish(id) }
                setOnErrorListener { _, _, _ -> finish(id); true }
                prepare()
                start()
            }
        } catch (_: Exception) {
            system(text, id)
        }
    }

    private fun system(text: String, id: Int) {
        fun say() {
            val t = tts
            if (!ttsReady || t == null || t.speak(text, TextToSpeech.QUEUE_FLUSH, null, id.toString()) != TextToSpeech.SUCCESS) finish(id)
        }
        if (tts != null) { say(); return }
        tts = TextToSpeech(app) { status ->
            main.post {
                val t = tts
                ttsReady = status == TextToSpeech.SUCCESS && t != null &&
                    t.setLanguage(java.util.Locale("fa", "IR")) >= TextToSpeech.LANG_AVAILABLE
                t?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(u: String?) {}
                    override fun onDone(u: String?) { u?.toIntOrNull()?.let { finish(it) } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(u: String?) { u?.toIntOrNull()?.let { finish(it) } }
                })
                if (id == turn) say()
            }
        }
    }

    fun stop() {
        turn++
        done = null
        runCatching { player?.release() }
        player = null
        tts?.stop()
    }

    fun release() { stop(); worker.shutdown(); tts?.shutdown(); tts = null }
}
