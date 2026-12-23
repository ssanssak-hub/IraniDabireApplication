package com.example.persianfontkeyboard

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

/** تنظیمات ویدیوی شعر: اندازهٔ استوری، عکس پس‌زمینه و ضبط دکلمه. */
class PoemVideoActivity : ComponentActivity() {
    class Job(val poem: String, val notes: List<Note>, val script: AncientScript)
    companion object { var job: Job? = null }

    private var photo: Uri? = null
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var voice: File? = null
    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { photo = it ?: photo }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val work = job ?: return finish()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; fitsSystemWindows = true; setPadding(32, 32, 32, 32) }
        setContentView(box)
        val story = CheckBox(this).apply { text = "اندازهٔ عمودی (استوری)" }
        box.addView(story)
        fun button(label: String, action: Button.() -> Unit) = box.addView(Button(this).apply { text = label; setOnClickListener { action() } })
        button("عکس پس‌زمینه") { pick.launch("image/*") }
        button("🎙 ضبط دکلمه (با هدفون)") {
            if (recorder != null) { stopRecording(); text = "🎙 ضبط دوباره" }
            else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 42)
            else runCatching {
                val melody = File(cacheDir, "guide.wav")
                ComposerEngine().apply { addNotes(work.notes) }.exportWav(melody)
                val file = File(cacheDir, "voice.m4a")
                recorder = MediaRecorder().apply {
                    setAudioSource(MediaRecorder.AudioSource.MIC)
                    setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                    setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                    setOutputFile(file.path)
                    prepare()
                    start()
                }
                voice = file
                player = MediaPlayer().apply { setDataSource(melody.path); prepare(); start() }
                text = "■ پایان ضبط"
            }.onFailure { stopRecording(); Toast.makeText(context, "ضبط ممکن نشد", Toast.LENGTH_SHORT).show() }
        }
        button("ساخت ویدیو") {
            stopRecording()
            val wide = story.isChecked
            Thread { // عکس بزرگ صفحه را قفل نکند
            val background = photo?.let { uri ->
                runCatching { contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) } }.getOrNull()
            }
            runOnUiThread { if (!isDestroyed) PoemVideo.make(this@PoemVideoActivity, work.poem, work.notes, work.script, if (wide) 1280 else 720, background, voice) }
            }.start()
        }
    }

    private fun stopRecording() {
        // توقفِ خیلی زود خطا می‌دهد و فایل ناقص می‌ماند
        recorder?.let { if (runCatching { it.stop() }.isFailure) voice = null; it.release() }
        recorder = null
        player?.release()
        player = null
    }

    override fun onStop() { stopRecording(); super.onStop() }
}
