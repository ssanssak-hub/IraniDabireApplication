package com.example.persianfontkeyboard.mediatext

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.MediaExport
import com.example.persianfontkeyboard.MovieStore
import com.example.persianfontkeyboard.showStyled
import java.io.File

/** فیلمی که الان در پلیر است: [ref] مسیر فایل، نشانی content:// یا لینک. */
class VideoRef(val ref: String, val name: String)

/**
 * پنجرهٔ «صدای دوبله / صدای افزوده» در «پخش زنده فیلم»:
 *  ▪ افزودن صدا از فایل یا لینک مستقیم (مثلاً دوبلهٔ دانلودشده)
 *  ▪ حالت: فقط دوبله (صدای اصلی بی‌صدا) | هر دو | فقط صدای اصلی
 *  ▪ بلندی جدا برای صدای اصلی (۰–۱۰۰٪) و دوبله (۰–۲۰۰٪)، و تأخیر/تقدم دوبله
 *  ▪ «ساخت فیلم با این صدا»: فایل جدید با حذف کامل صدای اصلی یا ترکیب دو صدا
 *  ▪ «دوبلهٔ ساخته‌شده از ترجمه ← خروجی»: صدای دوبلهٔ ترجمهٔ زنده را به فایل صوتی یا فیلم تبدیل می‌کند
 */
@UnstableApi
class DubUi(
    private val act: androidx.appcompat.app.AppCompatActivity,
    private val mixer: ExtraAudioMixer,
    private val pickFile: () -> Unit,
    private val video: () -> VideoRef?,
    private val durationMs: () -> Long,
    private val keyHash: () -> String,
    /** ترجمه‌های آمادهٔ فیلم و زبان مقصد، یا null */
    private val dubSource: () -> Pair<List<TLine>, String>?
) {
    private var dialog: AlertDialog? = null

    fun onPicked(uri: Uri, name: String) {
        try { act.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Throwable) { }
        mixer.setSource(uri.toString(), name)
        show()
    }

    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    fun show() {
        dialog?.dismiss()
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        fun tv(t: String, small: Boolean = false) = TextView(act).apply { text = t; textSize = if (small) 11.5f else 13f; alpha = if (small) 0.75f else 1f; setPadding(0, dp(8), 0, dp(2)) }
        fun btn(t: String, f: () -> Unit) = Button(act).apply { text = t; isAllCaps = false; textSize = 12.5f; setOnClickListener { f() } }

        val has = mixer.s.source != null
        box.addView(tv(if (has) AppLang.t("صدای افزوده: ", "Added audio: ") + mixer.s.name else AppLang.t("هنوز صدایی اضافه نشده.", "No audio has been added yet.")))
        val r1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        r1.addView(btn(AppLang.t("📂 فایل صدا/دوبله", "📂 Audio/dub file")) { pickFile() }, LinearLayout.LayoutParams(0, -2, 1f))
        r1.addView(btn(AppLang.t("🔗 لینک مستقیم", "🔗 Direct link")) { askUrl() }, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(r1)
        if (has) box.addView(btn(AppLang.t("🗑 برداشتن صدای افزوده", "🗑 Remove the added audio")) { mixer.setSource(null, ""); show() })

        if (has) {
            box.addView(tv(AppLang.t("کدام صدا پخش شود؟", "Which audio plays?"), true))
            val rg = RadioGroup(act)
            val modes = listOf(
                DubMode.DUB_ONLY to AppLang.t("فقط صدای دوبله (صدای اصلی بی‌صدا)", "Dub only (original muted)"),
                DubMode.BOTH to AppLang.t("هر دو صدا با هم", "Both together"),
                DubMode.ORIGINAL_ONLY to AppLang.t("فقط صدای اصلی فیلم", "Original only")
            )
            for ((i, m) in modes.withIndex()) rg.addView(RadioButton(act).apply { id = 1000 + i; text = m.second; textSize = 13f; isChecked = mixer.s.mode == m.first })
            rg.setOnCheckedChangeListener { _, id -> mixer.setMode(modes[(id - 1000).coerceIn(0, 2)].first) }
            box.addView(rg)

            val lbO = tv("")
            val lbD = tv("")
            fun upd() {
                lbO.text = AppLang.t("بلندی صدای اصلی: ", "Original volume: ") + mixer.s.origPercent + "%"
                lbD.text = AppLang.t("بلندی صدای دوبله: ", "Dub volume: ") + mixer.s.dubPercent + "%"
            }
            upd()
            box.addView(lbO)
            box.addView(SeekBar(act).apply {
                max = 100; progress = mixer.s.origPercent
                setOnSeekBarChangeListener(listener { mixer.setOrigPercent(it); upd() })
            })
            box.addView(lbD)
            box.addView(SeekBar(act).apply {
                max = 200; progress = mixer.s.dubPercent
                setOnSeekBarChangeListener(listener { mixer.setDubPercent(it); upd() })
            })
            box.addView(tv(AppLang.t("اگر صدای اصلی خاموش باشد (حالت «فقط دوبله»)، اسلایدر صدای اصلی اثری ندارد.", "In “Dub only” mode the original-volume slider has no effect."), true))

            val lbT = tv("")
            fun updT() { lbT.text = AppLang.t("همگام‌سازی دوبله: ", "Dub sync: ") + DubMath.offsetLabel(mixer.s.offsetMs) + AppLang.t("  (مثبت = دوبله دیرتر)", "  (positive = dub later)") }
            updT()
            box.addView(lbT)
            val r2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            for ((t, d) in listOf("−0.5" to -500L, "−0.1" to -100L, "۰" to 0L, "+0.1" to 100L, "+0.5" to 500L)) {
                r2.addView(btn(t) { mixer.setOffset(if (d == 0L) 0L else mixer.s.offsetMs + d); updT() }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            box.addView(r2)

            box.addView(tv(AppLang.t("خروجی", "Output"), true))
            box.addView(btn(AppLang.t("🎬 ساخت فیلم با این صدا", "🎬 Make a movie with this audio")) {
                val v = video()
                val src = mixer.s.source
                if (v == null || src == null) toast(AppLang.t("فیلم یا صدا در دسترس نیست.", "The movie or audio isn't available."))
                else DubExport.mergeDialog(act, v, src, mixer.s.name, mixer.s.mode == DubMode.BOTH, mixer.s.origPercent, mixer.s.dubPercent, mixer.s.offsetMs, durationMs())
            })
        }

        box.addView(tv(AppLang.t("دوبلهٔ ساخته‌شده از ترجمهٔ زنده", "Dub built from the live translation"), true))
        box.addView(btn(AppLang.t("🎙 ساخت دوبله از ترجمه و خروجی گرفتن", "🎙 Build a dub from the translation and export")) { buildTtsDub() })

        val sv = ScrollView(act).apply { addView(box) }
        dialog = AlertDialog.Builder(act)
            .setTitle(AppLang.t("🎙 صدای دوبله / صدای افزوده", "🎙 Dub / extra audio"))
            .setView(sv)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun listener(f: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) f(p) }
        override fun onStartTrackingTouch(s: SeekBar?) {}
        override fun onStopTrackingTouch(s: SeekBar?) {}
    }

    private fun askUrl() {
        val et = EditText(act).apply { hint = "https://…/dub.mp3"; setSingleLine(true) }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("لینک مستقیم صدا (mp3، m4a، mka، mp4 …)", "Direct audio link (mp3, m4a, mka, mp4 …)"))
            .setView(et)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                val u = et.text.toString().trim()
                if (u.startsWith("http://") || u.startsWith("https://")) { mixer.setSource(u, u.substringAfterLast('/').take(60)); show() }
                else toast(AppLang.t("لینک باید با http یا https شروع شود.", "The link must start with http or https."))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ───────────── دوبلهٔ ساخته‌شده از ترجمه ─────────────

    private var renderer: DubRenderer? = null

    private fun buildTtsDub() {
        val src = dubSource()
        if (src == null) {
            toast(AppLang.t("هنوز ترجمه‌ای ساخته نشده؛ در «ترجمهٔ زنده» یک زبان مقصد انتخاب کنید و بگذارید زیرنویس ترجمه شود.", "No translation yet; pick a target language in Live translation and let the subtitles translate."))
            return
        }
        val (cues, lang) = src
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("ساخت دوبله", "Build the dub"))
            .setMessage(
                AppLang.t(
                    "${cues.size} جمله با «موتور گفتار» (${lang}) خوانده و سر زمان گفتار اصلی چیده می‌شود. برای فیلم‌های طولانی چند دقیقه طول می‌کشد و تا آخر کار باید این صفحه باز بماند.",
                    "${cues.size} sentences are read with the Speech engine ($lang) and placed at the original speech times. Long movies take several minutes and this screen must stay open."
                )
            )
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ -> runRender(cues, lang) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runRender(cues: List<TLine>, lang: String) {
        val r = DubRenderer(act).also { renderer = it }
        val pd = DubExport.progressDialog(act, AppLang.t("ساخت دوبله", "Building the dub")) { r.cancel() }
        r.start(cues, lang, { done, total ->
            val p = if (total > 0) done * 100 / total else 0
            pd.update(p, AppLang.t("جملهٔ $done از $total · $p٪ انجام‌شده، ${100 - p}٪ باقی‌مانده", "Sentence $done of $total · $p% done, ${100 - p}% left"))
        }) { file, err ->
            pd.close()
            if (file == null) { toast(AppLang.t("ساخت دوبله ناموفق بود: ", "Building the dub failed: ") + (err ?: "")); return@start }
            afterRender(file)
        }
    }

    private fun afterRender(file: File) {
        val items = arrayOf(
            AppLang.t("🎬 ساخت فیلم با این دوبله", "🎬 Make a movie with this dub"),
            AppLang.t("🔊 ذخیره/اشتراک فایل صوتی دوبله", "🔊 Save/share the dub audio file"),
            AppLang.t("▶ استفاده در همین پلیر", "▶ Use in this player")
        )
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("دوبله آماده است ✓", "The dub is ready ✓"))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val v = video()
                        if (v == null) toast(AppLang.t("فیلم در دسترس نیست.", "The movie isn't available."))
                        else DubExport.mergeDialog(act, v, file.absolutePath, "dub", false, mixer.s.origPercent, 100, 0L, durationMs())
                    }
                    1 -> DubExport.audioDialog(act, file, v0 = video()?.name ?: "dub")
                    else -> {
                        val keep = File(File(act.filesDir, "live_dub_audio").apply { mkdirs() }, keyHash() + ".wav")
                        file.copyTo(keep, overwrite = true)
                        mixer.setSource(keep.absolutePath, AppLang.t("دوبلهٔ ساخته‌شده از ترجمه", "Dub built from the translation"))
                        mixer.setMode(DubMode.DUB_ONLY)
                        show()
                    }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}

/** ساخت فیلم/فایل صوتی دوبله با FFmpeg و ذخیره و اشتراک آن. */
object DubExport {

    class Progress(private val d: AlertDialog, private val bar: ProgressBar, private val text: TextView) {
        fun update(p: Int, msg: String) { bar.isIndeterminate = false; bar.progress = p.coerceIn(0, 100); text.text = msg }
        fun close() { try { d.dismiss() } catch (_: Throwable) { } }
    }

    fun progressDialog(act: Activity, title: String, onCancel: () -> Unit): Progress {
        val dp = act.resources.displayMetrics.density
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding((20 * dp).toInt(), (12 * dp).toInt(), (20 * dp).toInt(), 0) }
        val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; isIndeterminate = true }
        val tv = TextView(act).apply { textSize = 12.5f; setPadding(0, (8 * dp).toInt(), 0, 0) }
        box.addView(bar); box.addView(tv)
        val d = AlertDialog.Builder(act).setTitle(title).setView(box).setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> onCancel() }.showStyled()
        return Progress(d, bar, tv)
    }

    private fun input(ctx: Context, ref: String): String? =
        if (ref.startsWith("content://")) try { FFmpegKitConfig.getSafParameterForRead(ctx, Uri.parse(ref)) } catch (_: Throwable) { null } else ref

    private fun hasAudio(ctx: Context, ref: String): Boolean {
        if (ref.startsWith("http")) return true
        return try {
            val r = MediaMetadataRetriever()
            try {
                if (ref.startsWith("content://")) r.setDataSource(ctx, Uri.parse(ref)) else r.setDataSource(ref)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            } finally { r.release() }
        } catch (_: Throwable) { true }
    }

    fun mergeDialog(
        act: androidx.appcompat.app.AppCompatActivity, video: VideoRef, dubRef: String, dubName: String,
        keepBoth: Boolean, origPercent: Int, dubPercent: Int, offsetMs: Long, durationMs: Long
    ) {
        val dp = act.resources.displayMetrics.density
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), 0) }
        box.addView(TextView(act).apply {
            text = AppLang.t("با صدای اصلی فیلم چه شود؟", "What should happen to the movie's original audio?")
            textSize = 13f
        })
        val rg = RadioGroup(act)
        rg.addView(RadioButton(act).apply { id = 2001; text = AppLang.t("حذف کامل صدای اصلی (فقط دوبله در فایل می‌ماند)", "Remove the original audio completely (only the dub stays)"); textSize = 13f; isChecked = !keepBoth })
        rg.addView(RadioButton(act).apply { id = 2002; text = AppLang.t("ترکیب هر دو (با بلندی ${origPercent}٪ و ${dubPercent}٪)", "Mix both (volumes ${origPercent}% and ${dubPercent}%)"); textSize = 13f; isChecked = keepBoth })
        box.addView(rg)
        box.addView(TextView(act).apply {
            text = AppLang.t("تصویر دوباره فشرده نمی‌شود، پس کیفیتش دست‌نخورده می‌ماند. فیلم اصلی هم تغییر نمی‌کند؛ یک فایل جدید ساخته می‌شود.", "The picture isn't re-encoded, so its quality is untouched. The original movie isn't changed; a new file is made.")
            textSize = 11.5f; alpha = 0.75f; setPadding(0, (8 * dp).toInt(), 0, 0)
        })
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("ساخت فیلم با صدای دوبله", "Make a movie with the dub"))
            .setView(box)
            .setPositiveButton(AppLang.t("ساخت", "Make")) { _, _ ->
                runMerge(act, video, dubRef, dubName, rg.checkedRadioButtonId == 2002, origPercent, dubPercent, offsetMs, durationMs)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runMerge(
        act: androidx.appcompat.app.AppCompatActivity, video: VideoRef, dubRef: String, dubName: String,
        keepOriginal: Boolean, origPercent: Int, dubPercent: Int, offsetMs: Long, durationMs: Long
    ) {
        val ext = DubCommand.outputExt(video.name)
        val dir = try { MovieStore.dirs(act).first() } catch (_: Throwable) { File(act.filesDir, "downloaded_movies").apply { mkdirs() } }
        val base = TranscriptFormats.fileName(video.name, OutFormat.TXT).substringBeforeLast('.')
        val out = File(dir, "$base.dub.$ext")
        var sessionId = 0L
        val pd = progressDialog(act, AppLang.t("ساخت فیلم با صدای دوبله", "Making the movie with the dub")) {
            if (sessionId != 0L) FFmpegKit.cancel(sessionId) else FFmpegKit.cancel()
        }
        Thread {
            val v = input(act, video.ref)
            val d = input(act, dubRef)
            if (v == null || d == null) {
                act.runOnUiThread { pd.close(); Toast.makeText(act, AppLang.t("به فایل دسترسی نیست؛ دوباره انتخاب کنید.", "The file isn't accessible; choose it again."), Toast.LENGTH_LONG).show() }
                return@Thread
            }
            val cmd = DubCommand.merge(v, d, out.absolutePath, keepOriginal, hasAudio(act, video.ref), origPercent, dubPercent, offsetMs, ext == "mp4")
            val s = FFmpegKit.executeAsync(cmd, { session ->
                val ok = ReturnCode.isSuccess(session.returnCode) && out.length() > 0
                if (!ok) try { out.delete() } catch (_: Throwable) { }
                act.runOnUiThread {
                    pd.close()
                    if (ok) done(act, out)
                    else if (!ReturnCode.isCancel(session.returnCode)) {
                        Toast.makeText(act, AppLang.t("ساخت فیلم ناموفق بود. ", "Making the movie failed. ") + (session.failStackTrace ?: session.allLogsAsString?.takeLast(200) ?: ""), Toast.LENGTH_LONG).show()
                    }
                }
            }, { }, { st ->
                if (durationMs > 0) {
                    val p = (st.time * 100 / durationMs).toInt().coerceIn(0, 99)
                    act.runOnUiThread { pd.update(p, AppLang.t("$p٪ انجام‌شده · ${100 - p}٪ باقی‌مانده", "$p% done · ${100 - p}% left")) }
                }
            })
            sessionId = s.sessionId
        }.start()
    }

    private fun done(act: androidx.appcompat.app.AppCompatActivity, f: File) {
        val items = arrayOf(
            AppLang.t("🖼 ذخیره در گالری", "🖼 Save to the gallery"),
            AppLang.t("📤 اشتراک‌گذاری", "📤 Share")
        )
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("فیلم ساخته شد ✓", "The movie is ready ✓"))
            .setMessage(AppLang.t("این فایل در «فیلم‌های دانلودشده» هم هست: ", "It's also in “Downloaded movies”: ") + f.name)
            .setItems(items) { _, which ->
                val mime = if (f.extension == "mp4") "video/mp4" else "video/x-matroska"
                if (which == 0) {
                    val ok = try { MediaExport.isSupported() && MediaExport.saveVideoToGallery(act, f, mime) } catch (_: Throwable) { false }
                    Toast.makeText(act, if (ok) AppLang.t("در گالری ذخیره شد", "Saved to the gallery") else AppLang.t("ذخیره ممکن نشد؛ اشتراک‌گذاری را امتحان کنید", "Couldn't save; try sharing"), Toast.LENGTH_LONG).show()
                } else share(act, f, mime)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    fun share(act: Activity, f: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
            act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }, AppLang.t("اشتراک‌گذاری", "Share")))
        } catch (e: Exception) {
            Toast.makeText(act, e.message ?: "", Toast.LENGTH_LONG).show()
        }
    }

    /** ذخیره یا اشتراک فایل صوتی دوبله با قالب دلخواه (MP3، M4A، WAV). */
    fun audioDialog(act: androidx.appcompat.app.AppCompatActivity, wav: File, v0: String) {
        val names = arrayOf("MP3", "M4A (AAC)", "WAV")
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("قالب فایل صوتی", "Audio format"))
            .setItems(names) { _, which ->
                val ext = arrayOf("mp3", "m4a", "wav")[which]
                val mime = arrayOf("audio/mpeg", "audio/mp4", "audio/wav")[which]
                Thread {
                    val base = TranscriptFormats.fileName(v0, OutFormat.TXT).substringBeforeLast('.')
                    val out = File(wav.parentFile, "$base.dub.$ext")
                    var ok = true
                    if (ext == "wav") wav.copyTo(out, overwrite = true)
                    else {
                        val codec = if (ext == "mp3") "-c:a libmp3lame -q:a 2" else "-c:a aac -b:a 160k"
                        val r = FFmpegKit.execute("-y -i \"${wav.absolutePath}\" $codec \"${out.absolutePath}\"")
                        ok = ReturnCode.isSuccess(r.returnCode) && out.length() > 0
                    }
                    act.runOnUiThread {
                        if (!ok) { Toast.makeText(act, AppLang.t("تبدیل ناموفق بود", "Conversion failed"), Toast.LENGTH_LONG).show(); return@runOnUiThread }
                        AlertDialog.Builder(act)
                            .setTitle(out.name)
                            .setItems(arrayOf(AppLang.t("💾 ذخیره در دانلودها", "💾 Save to Downloads"), AppLang.t("📤 اشتراک‌گذاری", "📤 Share"))) { _, w ->
                                if (w == 0) {
                                    val saved = try { MediaExport.isSupported() && MediaExport.saveToDownloads(act, out, mime, "Dub") } catch (_: Throwable) { false }
                                    Toast.makeText(act, if (saved) AppLang.t("ذخیره شد: دانلودها ← DabireIrani ← Dub", "Saved: Downloads → DabireIrani → Dub") else AppLang.t("ذخیره ممکن نشد؛ اشتراک را امتحان کنید", "Couldn't save; try sharing"), Toast.LENGTH_LONG).show()
                                } else share(act, out, mime)
                            }
                            .setNegativeButton(AppLang.t("بستن", "Close"), null)
                            .showStyled()
                    }
                }.start()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
