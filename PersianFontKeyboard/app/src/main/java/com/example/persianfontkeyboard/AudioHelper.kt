package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/** پخش تلفظ: فایل صوتی (audioUrl، فقط https) یا موتور گفتار گوشی برای آوانگاری لاتین (تلفظ تقریبی). */
class AudioHelper(private val ctx: Context) {
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: String? = null

    fun playUrl(url: String, onError: (String) -> Unit) {
        if (!url.startsWith("https://")) {
            onError("فقط نشانی امن (https) پخش می‌شود.")
            return
        }
        stopPlayer()
        try {
            player = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .setUsage(AudioAttributes.USAGE_MEDIA).build()
                )
                setDataSource(url)
                setOnPreparedListener { it.start() }
                setOnCompletionListener { stopPlayer() }
                setOnErrorListener { _, _, _ ->
                    stopPlayer()
                    onError("فایل صوتی پخش نشد.")
                    true
                }
                prepareAsync()
            }
        } catch (e: Exception) {
            stopPlayer()
            onError("فایل صوتی پخش نشد.")
        }
    }

    fun speak(text: String, onError: (String) -> Unit) {
        val engine = tts
        if (engine == null) {
            pendingSpeech = text
            tts = TextToSpeech(ctx.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.language = Locale.ENGLISH
                    pendingSpeech?.let { tts?.speak(it, TextToSpeech.QUEUE_FLUSH, null, "word") }
                    pendingSpeech = null
                } else {
                    onError("موتور گفتار گوشی در دسترس نیست.")
                }
            }
        } else if (ttsReady) {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "word")
        }
    }

    private fun stopPlayer() {
        try {
            player?.release()
        } catch (_: Exception) {
        }
        player = null
    }

    fun release() {
        stopPlayer()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    companion object {
        /** دریافت تصویر (فقط https، حداکثر ۳ مگابایت) و کوچک‌کردن آن. */
        suspend fun loadBitmap(url: String): Bitmap? = withContext(Dispatchers.IO) {
            if (!url.startsWith("https://")) return@withContext null
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 10000
                conn.readTimeout = 15000
                try {
                    if (conn.responseCode != 200) return@withContext null
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    conn.inputStream.use { input ->
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            if (out.size() > 3 * 1024 * 1024) return@withContext null
                        }
                    }
                    val bytes = out.toByteArray()
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 1200 || bounds.outHeight / sample > 1200) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                null
            }
        }
    }
}
