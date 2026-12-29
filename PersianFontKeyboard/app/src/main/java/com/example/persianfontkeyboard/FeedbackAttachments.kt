package com.example.persianfontkeyboard

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/** پیوست تصویر و پیام صوتی برای بازخورد. */
class FeedbackAttachments(private val act: Activity) {
    private val dir = File(act.cacheDir, "feedback").apply {
        mkdirs()
        // پیوست‌های قدیمی‌تر از یک روز پاک می‌شوند تا حافظهٔ موقت پر نشود
        listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
    }
    private var image: File? = null
    private var voice: File? = null
    private var recorder: MediaRecorder? = null

    fun addTo(column: LinearLayout) {
        val host = act as? ComponentActivity ?: return
        val imageButton = button(AppLang.t("🖼 پیوست تصویر", "🖼 Attach an image"))
        val voiceButton = button(AppLang.t("⏺ ضبط پیام صوتی", "⏺ Record a voice message"))
        imageButton.setOnClickListener {
            host.activityResultRegistry.register("feedback_image", ActivityResultContracts.GetContent()) { uri ->
                if (uri != null) runCatching {
                    val file = File(dir, "image_${System.currentTimeMillis()}.jpg")
                    act.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
                    image = file
                    imageButton.text = AppLang.t("🖼 تصویر پیوست شد ✓", "🖼 Image attached ✓")
                }.onFailure { toast(AppLang.t("خواندن تصویر ممکن نشد", "Couldn't read the image")) }
            }.launch("image/*")
        }
        fun stop() {
            val r = recorder ?: return
            recorder = null
            if (runCatching { r.stop() }.isFailure) voice = null
            r.release()
            voiceButton.text = if (voice != null) AppLang.t("🎤 صدا پیوست شد ✓ (ضبط دوباره)", "🎤 Voice attached ✓ (record again)")
                else AppLang.t("⏺ ضبط پیام صوتی", "⏺ Record a voice message")
        }
        fun start() {
            val file = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            @Suppress("DEPRECATION")
            val r = MediaRecorder()
            runCatching {
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setOutputFile(file.absolutePath)
                r.prepare()
                r.start()
                recorder = r
                voice = file
                voiceButton.text = AppLang.t("⏹ پایان ضبط", "⏹ Stop recording")
            }.onFailure { r.release(); toast(AppLang.t("ضبط صدا ممکن نشد", "Couldn't record audio")) }
        }
        voiceButton.setOnClickListener {
            when {
                recorder != null -> stop()
                ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> start()
                else -> host.activityResultRegistry.register("feedback_mic", ActivityResultContracts.RequestPermission()) {
                    if (it) start()
                }.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
        // با بسته‌شدن پنجره، میکروفون آزاد شود
        column.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = stop()
        })
        column.addView(imageButton)
        column.addView(voiceButton)
    }

    fun isEmpty(): Boolean = recorder == null && image == null && voice == null

    /** نیت ارسال همراه پیوست‌ها (ضبطِ در حال اجرا فرستاده نمی‌شود). */
    fun intent(): Intent {
        val files = listOfNotNull(image, voice.takeIf { recorder == null })
        if (files.isEmpty()) return Intent(Intent.ACTION_SEND).setType("text/plain")
        val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", it) })
        return Intent(Intent.ACTION_SEND_MULTIPLE).setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply {
                clipData = ClipData.newRawUri("", uris[0]).also { c -> uris.drop(1).forEach { c.addItem(ClipData.Item(it)) } }
            }
    }

    private fun button(t: String) = Button(act).apply { text = t; isAllCaps = false }
    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_SHORT).show()
}
