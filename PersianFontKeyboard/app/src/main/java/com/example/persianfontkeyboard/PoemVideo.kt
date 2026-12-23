package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Intent
import android.graphics.*
import android.text.*
import android.text.style.ForegroundColorSpan
import android.widget.Toast
import androidx.core.content.FileProvider
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

/** ویدیوی شعر: واژهٔ در حال خواندن رنگی می‌شود و زیرش دبیرهٔ باستانی می‌آید. */
object PoemVideo {
    private const val SIZE = 720
    private const val SR = 44100.0

    fun make(act: Activity, poem: String, notes: List<Note>, script: AncientScript,
             height: Int = SIZE, background: Bitmap? = null, voice: File? = null) {
        Toast.makeText(act, "در حال ساخت ویدیو…", Toast.LENGTH_LONG).show()
        Thread {
            val dir = File(act.cacheDir, "poem_video").apply { deleteRecursively(); mkdirs() }
            val out = File(act.cacheDir, "poem_${System.currentTimeMillis()}.mp4")
            val ok = runCatching {
                // موتور جدا، تا فقط ملودی شعر در ویدیو باشد نه پروژهٔ کاربر
                val wav = File(dir, "a.wav")
                ComposerEngine().apply { addNotes(notes) }.exportWav(wav)
                val list = StringBuilder()
                var note = 0
                var shownUntil = 0.0
                var index = 0
                var last = ""
                fun add(name: String, seconds: Double) {
                    last = "file '$name'\n"
                    list.append(last).append("duration ${maxOf(0.04, seconds)}\n")
                }
                val lines = poem.lines().filter { it.isNotBlank() }
                for (line in lines) {
                    var from = 0
                    for (word in line.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
                        val count = PoemMelody.syllables(word).size
                        if (count == 0) continue
                        val at = line.indexOf(word, from)
                        from = at + word.length
                        val next = notes.getOrNull(note + count)?.frame?.div(SR)
                            ?: (notes.last().frame / SR + 2.0)
                        note += count
                        val name = "${index++}.png"
                        frame(File(dir, name), line, at, from, ScriptConverter.convert(line, script), height, background)
                        add(name, next - shownUntil)
                        shownUntil = next
                    }
                }
                // قالب concat مدت آخرین تصویر را فقط با تکرار آن رعایت می‌کند
                list.append(last)
                val frames = File(dir, "frames.txt").apply { writeText(list.toString()) }
                val mix = if (voice == null) "" else
                    "-i \"${voice.path}\" -filter_complex \"[1:a]volume=0.4[m];[m][2:a]amix=inputs=2:duration=longest[a]\" -map 0:v -map \"[a]\" "
                val session = FFmpegKit.execute("-y -f concat -safe 0 -i \"${frames.path}\" -i \"${wav.path}\" " +
                    mix + "-r 25 -pix_fmt yuv420p -c:v mpeg4 -q:v 4 -c:a aac -b:a 160k -shortest \"${out.path}\"")
                ReturnCode.isSuccess(session.returnCode)
            }.getOrDefault(false)
            dir.deleteRecursively()
            act.runOnUiThread {
                if (act.isDestroyed) return@runOnUiThread
                if (!ok) { Toast.makeText(act, "ساخت ویدیو ممکن نشد", Toast.LENGTH_LONG).show(); return@runOnUiThread }
                val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", out)
                act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("video/mp4")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "ویدیوی شعر"))
            }
        }.start()
    }

    private fun frame(file: File, line: String, start: Int, end: Int, ancient: String, height: Int, background: Bitmap?) {
        val bitmap = Bitmap.createBitmap(SIZE, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(22, 30, 54))
        if (background != null) {
            // برش از مرکز و کمی تیره، تا نوشته خوانا بماند
            val scale = maxOf(SIZE.toFloat() / background.width, height.toFloat() / background.height)
            val w = background.width * scale
            val h = background.height * scale
            canvas.drawBitmap(background, null, RectF((SIZE - w) / 2, (height - h) / 2, (SIZE + w) / 2, (height + h) / 2), Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.drawColor(Color.argb(130, 0, 0, 0))
        }
        fun draw(text: CharSequence, size: Float, y: Float) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = Color.WHITE }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, SIZE - 80)
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            canvas.save()
            canvas.translate(40f, y - layout.height / 2f)
            layout.draw(canvas)
            canvas.restore()
        }
        val marked = SpannableString(line).apply { setSpan(ForegroundColorSpan(Color.rgb(255, 200, 60)), start, end, 0) }
        draw(marked, 52f, height * 0.38f)
        draw(ancient, 44f, height * 0.68f)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
    }
}
