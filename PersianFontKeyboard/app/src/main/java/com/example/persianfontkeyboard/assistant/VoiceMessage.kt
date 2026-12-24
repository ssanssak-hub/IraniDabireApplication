package com.example.persianfontkeyboard.assistant

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.MediaRecorder
import com.example.persianfontkeyboard.dictionary.OfflineTalarMedia
import java.io.File

/** پیام صوتی: یک لمس ضبط، لمس دوم تبدیل به متن و ارسال. */
class VoiceMessage(private val act: Activity, private val status: (String) -> Unit, private val send: (String) -> Unit) {
    private var recorder: MediaRecorder? = null
    private val file = File(act.cacheDir, "assistant_voice.m4a")
    private var busy = false

    fun toggle() {
        if (busy) return
        if (recorder != null) { finish(); return }
        if (act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            act.requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 42); return
        }
        @Suppress("DEPRECATION")
        val r = MediaRecorder()
        runCatching {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(16_000)
            r.setMaxDuration(120_000)
            r.setOutputFile(file.path)
            r.prepare(); r.start()
            recorder = r
            status("در حال ضبط… برای ارسال دوباره «وویس» را بزنید")
        }.onFailure { r.release(); status("ضبط صدا ممکن نشد") }
    }

    private fun finish() {
        val r = recorder ?: return
        recorder = null
        val ok = runCatching { r.stop() }.isSuccess
        r.release()
        if (!ok) { file.delete(); status("صدایی ضبط نشد"); return }
        busy = true
        status("تبدیل گفتار به متن…")
        val app = act.applicationContext
        Thread {
            val said = runCatching { OfflineTalarMedia.transcribe(app, file, OfflineTalarMedia.SttCancel()) { _, _ -> } }.getOrDefault("").trim()
            file.delete()
            act.runOnUiThread {
                busy = false
                if (act.isDestroyed) return@runOnUiThread
                if (said.isEmpty()) status("گفتاری تشخیص داده نشد؛ موتور «تبدیل صدا به متن» را بررسی کنید")
                else { status(""); send(said) }
            }
        }.start()
    }

    fun cancel() {
        recorder?.let { runCatching { it.stop() }; it.release(); file.delete(); status("") }
        recorder = null
    }
}
