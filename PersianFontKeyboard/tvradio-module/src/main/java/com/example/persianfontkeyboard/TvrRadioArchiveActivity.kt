package com.example.persianfontkeyboard

import android.content.Context
import android.media.MediaPlayer
import android.os.Bundle
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.mediatext.MediaTranscriber
import java.io.File
import kotlin.concurrent.thread

/** تبدیل صدای رادیو به متن با موتور گفتارِ خود برنامه (روی گوشی، بدون سرور). */
object RadioStt {
    /** موتور فایل موقت مشترک دارد؛ هر بار فقط یک تبدیل */
    @Synchronized
    fun lines(ctx: Context, file: File, cancelled: () -> Boolean): List<SubtitleLine> =
        MediaTranscriber.transcribe(ctx.applicationContext, file.absolutePath, "fa", true, 120, { _, _ -> }, cancelled).lines

    fun words(c: Context): List<String> =
        RadioStore.prefs(c).getString("words", "").orEmpty().split(',', '،').map { it.trim() }.filter { it.length > 1 }
}

/** آرشیو ضبط‌های رادیو: متن، جستجو، پخش از همان لحظه؛ و کلمه‌های «گوش به زنگ». */
class TvrRadioArchiveActivity : AppCompatActivity() {
    private lateinit var results: LinearLayout
    private lateinit var status: TextView
    private var media: MediaPlayer? = null
    @Volatile private var closed = false
    private var busy = false
    private var query = ""

    private fun recordings() = MovieStore.dir(this).listFiles().orEmpty()
        .filter { it.name.startsWith("rec_") && (it.extension == "mp4" || it.extension == "ts") }
        .sortedByDescending { it.lastModified() }

    private fun index(f: File) = File(filesDir, "radio_text_" + f.name + ".txt")

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 48) }
        fun label(s: String) = TextView(this).apply { text = s; textSize = 15f }.also { root.addView(it) }
        fun button(s: String, click: () -> Unit) = root.addView(Button(this).apply { text = s; isAllCaps = false; setOnClickListener { click() } })
        fun field(h: String, value: String) = EditText(this).apply { hint = h; setText(value); setSingleLine(true) }.also { root.addView(it) }

        label("🔔 " + AppLang.t("گوش به زنگ: کلمه‌ها با ویرگول. هنگام پخش در رادیو پلاس خبر می‌دهد (مصرف باتری بیشتر).",
            "Keyword alert: comma-separated words, checked while Radio plus plays (uses more battery)."))
        val words = field(AppLang.t("مثلاً: تعطیلی، تبریز", "e.g. holiday, Tabriz"), RadioStore.prefs(this).getString("words", "").orEmpty())
        button(AppLang.t("ذخیرهٔ کلمه‌ها", "Save words")) {
            RadioStore.prefs(this).edit().putString("words", words.text.toString()).apply()
            status.text = AppLang.t("ذخیره شد", "Saved")
        }
        status = label("")
        button("📝 " + AppLang.t("تبدیل ضبط‌های تازه به متن", "Transcribe new recordings")) { transcribeNew() }
        val search = field("🔎 " + AppLang.t("جستجو در متن ضبط‌ها", "Search the recordings' text"), "")
        button(AppLang.t("جستجو", "Search")) { query = search.text.toString(); show() }
        button("■ " + AppLang.t("توقف پخش", "Stop playback")) { stopMedia() }
        results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(results)
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(root, ViewGroup.LayoutParams(-1, -2)) })
        show()
    }

    private fun show() {
        results.removeAllViews()
        val q = StreamClassifier.norm(query)
        var count = 0
        fun row(s: String, f: File, second: Int) = results.addView(Button(this).apply {
            text = s
            isAllCaps = false
            setOnClickListener { play(f, second) }
        })
        for (f in recordings()) {
            if (q.isEmpty()) {
                row((if (index(f).exists()) "✓ " else "… ") + f.nameWithoutExtension.removePrefix("rec_"), f, 0)
                continue
            }
            if (!index(f).exists()) continue
            for (line in index(f).readLines()) {
                val second = line.substringBefore('\t').toIntOrNull() ?: continue
                val words = line.substringAfter('\t')
                if (count < 100 && StreamClassifier.norm(words).contains(q)) {
                    count++
                    row("%d:%02d  ".format(second / 60, second % 60) + words, f, second)
                }
            }
        }
        if (results.childCount == 0) results.addView(TextView(this).apply {
            text = if (q.isEmpty()) AppLang.t("هنوز ضبطی ندارید.", "No recordings yet.") else AppLang.t("چیزی پیدا نشد.", "Nothing found.")
        })
    }

    private fun transcribeNew() {
        if (busy) return
        val todo = recordings().filter { !index(it).exists() }
        if (todo.isEmpty()) { status.text = AppLang.t("ضبط تازه‌ای نیست", "Nothing new"); return }
        busy = true
        thread {
            var message = AppLang.t("تمام شد", "Done")
            try {
                todo.forEachIndexed { i, f ->
                    runOnUiThread { status.text = AppLang.t("در حال تبدیل ${i + 1} از ${todo.size}…", "Transcribing ${i + 1} of ${todo.size}…") }
                    val lines = RadioStt.lines(this, f) { closed }
                    index(f).writeText(lines.joinToString("\n") { "${it.startSeconds.toInt()}\t${it.text.replace('\n', ' ')}" })
                }
            } catch (e: Exception) {
                message = e.message ?: AppLang.t("تبدیل ناموفق بود", "Transcription failed")
            }
            runOnUiThread { busy = false; status.text = message; if (!closed) show() }
        }
    }

    private fun play(f: File, second: Int) {
        stopMedia()
        try {
            media = MediaPlayer().apply {
                setDataSource(f.absolutePath)
                prepare()
                seekTo(second * 1000)
                start()
            }
        } catch (_: Exception) {
            status.text = AppLang.t("پخش این فایل ممکن نشد", "Couldn't play this file")
        }
    }

    private fun stopMedia() {
        media?.release()
        media = null
    }

    override fun onDestroy() {
        closed = true
        stopMedia()
        super.onDestroy()
    }
}
