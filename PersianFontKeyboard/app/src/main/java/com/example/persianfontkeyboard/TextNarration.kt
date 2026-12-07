package com.example.persianfontkeyboard

import android.content.Context
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.PhoneticPrep
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import org.json.JSONObject
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/**
 * خوانشِ یک متن مستقل در طراحی آزاد: صدای خود کاربر (ضبط یا فایل) یا موتور گفتار (همان موتور و تنظیم‌های «فرهنگ واژگان»).
 * خوانش هم‌زمان با شروع انیمیشن متن روی خط زمانیِ پخش، GIF/MP4 و خروجی صدا می‌نشیند.
 */
data class TextNarration(
    /** نام فایل در [TextNarrationStore]. */
    val file: String,
    val durationMs: Long,
    /** ۰ = صدای کاربر (ضبط/فایل)، ۱ = موتور گفتار. */
    val source: Int,
    val volume: Float = 1f,
    /** تأخیر نسبت به شروع انیمیشن متن. */
    val offsetMs: Long = 0L
) {
    val endMs: Long get() = offsetMs + durationMs

    fun toJson(): JSONObject = JSONObject().put("f", file).put("d", durationMs).put("src", source)
        .put("v", volume.toDouble()).put("o", offsetMs)

    companion object {
        fun fromJson(o: JSONObject?): TextNarration? {
            if (o == null) return null
            val f = o.optString("f", "")
            if (!TextNarrationStore.isSafeName(f)) return null
            return TextNarration(
                f, o.optLong("d", 0L).coerceAtLeast(0L), o.optInt("src", 0),
                o.optDouble("v", 1.0).toFloat().coerceIn(0f, 1f), o.optLong("o", 0L).coerceIn(0L, 10_000L)
            )
        }
    }
}

object TextNarrationStore {
    private val SAFE = Regex("^[A-Za-z0-9._-]{1,120}$")
    private const val BUNDLE = "narration"

    fun isSafeName(n: String) = SAFE.matches(n) && !n.contains("..")

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, "text_narration").apply { mkdirs() }

    fun file(ctx: Context, name: String): File? {
        if (!isSafeName(name)) return null
        val f = File(dir(ctx), name)
        return if (f.exists()) f else null
    }

    /** فایل صوتی را داخل پوشهٔ خوانش کپی می‌کند؛ (نام، مدت) یا null اگر صدای معتبر نبود. */
    fun adopt(ctx: Context, src: File): Pair<String, Long>? {
        val ext = src.extension.lowercase(Locale.US).filter { it.isLetterOrDigit() }.take(5).ifEmpty { "m4a" }
        val dest = File(dir(ctx), "narr_${System.nanoTime()}.$ext")
        return try {
            src.copyTo(dest, overwrite = true)
            val d = PenSoundStore.durationOf(dest)
            if (d <= 0L) { dest.delete(); null } else dest.name to d
        } catch (_: Throwable) {
            dest.delete()
            null
        }
    }

    /** خوانش‌های استفاده‌شده را کنار پروژه می‌گذارد تا با اشتراک و پشتیبان همراه شوند. */
    fun bundleInto(ctx: Context, projectDir: File, names: Collection<String>) {
        val out = File(projectDir, BUNDLE)
        val used = names.filter { isSafeName(it) }.toSet()
        if (used.isEmpty()) { out.deleteRecursively(); return }
        out.mkdirs()
        for (n in used) {
            val src = file(ctx, n) ?: continue
            val dst = File(out, n)
            if (!dst.exists() || dst.length() != src.length()) runCatching { src.copyTo(dst, overwrite = true) }
        }
        out.listFiles()?.forEach { if (it.name !in used) it.delete() }
    }

    fun restoreFrom(ctx: Context, projectDir: File) {
        val b = File(projectDir, BUNDLE)
        b.listFiles()?.forEach { f ->
            if (!isSafeName(f.name)) return@forEach
            val local = File(dir(ctx), f.name)
            if (!local.exists()) runCatching { f.copyTo(local, overwrite = false) }
        }
    }
}

object TextNarrationDialog {

    private fun dp(a: AppCompatActivity, v: Int) = (v * a.resources.displayMetrics.density + 0.5f).toInt()

    fun show(a: AppCompatActivity, text: String, current: TextNarration?, onChange: (TextNarration?) -> Unit) {
        val items = ArrayList<String>()
        val acts = ArrayList<() -> Unit>()
        items.add(AppLang.t("🎙 ضبط صدای خودم", "🎙 Record my own voice"))
        acts.add {
            PenSoundDialog.recordTo(a, AppLang.t("🎙 خوانش متن با صدای من", "🎙 Read the text with my voice"), { f ->
                val r = TextNarrationStore.adopt(a, f)
                if (r != null) onChange(TextNarration(r.first, r.second, 0, current?.volume ?: 1f, current?.offsetMs ?: 0L))
                r != null
            }, {})
        }
        items.add(AppLang.t("📁 انتخاب فایل صوتی", "📁 Pick an audio file"))
        acts.add {
            PenSoundDialog.pickAudio(a) { uri ->
                if (uri == null) return@pickAudio
                val ctx = a.applicationContext
                thread {
                    val tmp = File(ctx.cacheDir, "narr_pick_${System.nanoTime()}")
                    var r: Pair<String, Long>? = null
                    try {
                        ctx.contentResolver.openInputStream(uri)?.use { ins ->
                            tmp.outputStream().use { o ->
                                val buf = ByteArray(32 * 1024)
                                var total = 0L
                                while (true) {
                                    val n = ins.read(buf)
                                    if (n <= 0) break
                                    total += n
                                    if (total > 25L * 1024 * 1024) throw IllegalStateException("big")
                                    o.write(buf, 0, n)
                                }
                            }
                        }
                        val named = File(tmp.parentFile, tmp.name + ".m4a")
                        tmp.renameTo(named)
                        r = TextNarrationStore.adopt(ctx, named)
                        named.delete()
                    } catch (_: Throwable) {}
                    tmp.delete()
                    a.runOnUiThread {
                        if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                        val rr = r
                        if (rr == null) Toast.makeText(a, AppLang.t("فایل صوتی معتبر نبود یا بیش از ۲۵ مگابایت بود", "Invalid audio file, or larger than 25 MB"), Toast.LENGTH_SHORT).show()
                        else onChange(TextNarration(rr.first, rr.second, 0, current?.volume ?: 1f, current?.offsetMs ?: 0L))
                    }
                }
            }
        }
        items.add(AppLang.t("🗣 خوانش خودکار با موتور گفتار", "🗣 Read aloud with the speech engine"))
        acts.add { synth(a, text, current, onChange) }
        if (current != null) {
            items.add(AppLang.t("▶ پخش آزمایشی", "▶ Preview"))
            acts.add {
                PenSoundPlayer.playTimeline(a, listOf(
                    PenSoundEvent(PenSoundStore.NARRATION_ID, 0L, current.durationMs, narration = current.file, volume = current.volume)
                ), 1f)
            }
            items.add(AppLang.t("⚙ بلندی و تأخیر شروع", "⚙ Volume and start delay"))
            acts.add { levels(a, current, onChange) }
            items.add(AppLang.t("🗑 حذف خوانش", "🗑 Remove narration"))
            acts.add { onChange(null) }
        }
        AlertDialog.Builder(a)
            .setTitle(AppLang.t("خوانش متن (هم‌زمان با انیمیشن متن)", "Text narration (in sync with the text animation)"))
            .setItems(items.toTypedArray()) { _, w -> acts[w]() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun synth(a: AppCompatActivity, text: String, current: TextNarration?, onChange: (TextNarration?) -> Unit) {
        val raw = text.replace(Regex("\\s*\\n+\\s*"), ". ").trim()
        if (raw.isEmpty()) {
            Toast.makeText(a, AppLang.t("متن خالی است", "The text is empty"), Toast.LENGTH_SHORT).show()
            return
        }
        val farsi = raw.any { it in '\u0600'..'\u06FF' }
        val spoken = if (farsi) PhoneticPrep.cleanFarsi(raw) else raw
        val plan = SpeechSettings.Plan(spoken, if (farsi) "fa" else "en", farsi)
        val helper = AudioHelper(a.applicationContext)
        val out = File(a.cacheDir, "narr_tts_${System.nanoTime()}.wav")
        val wait = AlertDialog.Builder(a).setMessage(AppLang.t("در حال ساخت صدای خوانش…", "Creating the narration…"))
            .setView(android.widget.ProgressBar(a).apply { isIndeterminate = true }).setCancelable(false).create().also { it.show() }
        helper.synthesizeToFile(plan, out, false) { ok, err ->
            helper.release()
            if (!ok) {
                out.delete()
                wait.dismiss()
                Toast.makeText(a, err ?: AppLang.t("ساخت صدا ناموفق بود", "Creating the audio failed"), Toast.LENGTH_LONG).show()
                return@synthesizeToFile
            }
            thread {
                val r = TextNarrationStore.adopt(a, out)
                out.delete()
                a.runOnUiThread {
                    wait.dismiss()
                    if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                    if (r == null) Toast.makeText(a, AppLang.t("ساخت صدا ناموفق بود", "Creating the audio failed"), Toast.LENGTH_LONG).show()
                    else onChange(TextNarration(r.first, r.second, 1, current?.volume ?: 1f, current?.offsetMs ?: 0L))
                }
            }
        }
    }

    private fun levels(a: AppCompatActivity, cur: TextNarration, onChange: (TextNarration?) -> Unit) {
        var vol = (cur.volume * 100).toInt()
        var delay = (cur.offsetMs / 50).toInt()
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(a, 16), dp(a, 8), dp(a, 16), dp(a, 4)) }
        fun bar(title: (Int) -> String, max: Int, value: Int, set: (Int) -> Unit) {
            val lab = TextView(a).apply { text = title(value); textSize = 12f }
            val sb = SeekBar(a).apply {
                this.max = max; progress = value
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { lab.text = title(p); set(p) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
            box.addView(lab); box.addView(sb)
        }
        bar({ AppLang.t("بلندی خوانش: $it٪", "Narration volume: $it%") }, 100, vol) { vol = it }
        bar({ AppLang.t("تأخیر شروع: ${it * 50} میلی‌ثانیه", "Start delay: ${it * 50} ms") }, 60, delay) { delay = it }
        AlertDialog.Builder(a).setTitle(AppLang.t("تنظیم خوانش", "Narration settings")).setView(box)
            .setPositiveButton(AppLang.t("تأیید", "OK")) { _, _ -> onChange(cur.copy(volume = vol / 100f, offsetMs = delay * 50L)) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }
}
