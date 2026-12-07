package com.example.persianfontkeyboard.translate

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.annotation.OptIn
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.FileProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AutoSubtitleActivity
import com.example.persianfontkeyboard.SpeechModels
import com.example.persianfontkeyboard.SubtitleLine
import com.example.persianfontkeyboard.SubtitleSegmenter
import com.example.persianfontkeyboard.WhisperNative
import com.example.persianfontkeyboard.dictionary.WordSearchActivity
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File

/**
 * رابط میان «موتور ترجمه» (بخش فرهنگ واژگان) و پلیر آنلاین فیلم.
 *
 * سه کار می‌کند که هر کدام جدا روشن/خاموش می‌شوند:
 *  ۱) ترجمهٔ فایل زیرنویسِ بارگذاری‌شده، خط‌به‌خط و هم‌زمان با پخش ([LiveSubtitleTranslator])
 *  ۲) شنیدن صدای خودِ فیلم، ساختن زیرنویس لحظه‌ای و ترجمهٔ آن ([LiveCaptionEngine])
 *  ۳) دوبلهٔ صوتی: خواندن ترجمه با موتور گفتار برنامه و کم‌کردن صدای اصلی ([LiveDubber])
 *
 * پلیر فقط چند تابع کوچک این کلاس را صدا می‌زند؛ همهٔ منطق و پنجره‌ها این‌جاست.
 */
@OptIn(UnstableApi::class)
class LiveTranslateController(
    private val act: AppCompatActivity,
    private val player: () -> ExoPlayer?,
    /** خط‌های زیرنویسِ فعلی پلیر (مرتب بر پایهٔ زمان). */
    private val subtitleLines: () -> List<SubtitleLine>,
    private val subtitleDelaySec: () -> Double,
    /** شناسهٔ کوتاه فیلم برای نام فایل‌های ذخیره‌شده. */
    private val keyHash: () -> String,
    /** یک فایل SRT را به‌عنوان زیرنویس فعلی پلیر بارگذاری می‌کند. */
    private val useSrt: (ByteArray, String) -> Unit,
    private val toast: (String) -> Unit
) {
    private val app: Context = act.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tap = LiveAudioTap()
    private val translator = LiveSubtitleTranslator(app, scope)
    private var engine: LiveCaptionEngine? = null
    private var dubber: LiveDubber? = null
    private var lastDubFileIdx = -1
    private var lastDubCueId = -1L
    private var statusView: TextView? = null

    // ───────────── اتصال به پلیر ─────────────

    /** جای `DefaultRenderersFactory(this)` در ساختن ExoPlayer. */
    fun renderersFactory(ctx: Context): DefaultRenderersFactory = LiveRenderersFactory(ctx, tap)

    /** پس از ساخته‌شدن پلیر: حالت‌های روشنِ دفعهٔ قبل دوباره برقرار می‌شوند. */
    fun onPlayerReady() {
        if (!LiveTranslateSettings.placeEnabled(app)) return
        if (LiveTranslateSettings.audioEnabled(app)) startAudio(silent = true)
    }

    /** هر بار که زیرنویسِ پلیر عوض شد (بارگذاری، حذف، فیلم بعدی). */
    fun onSubtitleChanged(lines: List<SubtitleLine>) {
        translator.stop()
        lastDubFileIdx = -1
        if (lines.isNotEmpty() && LiveTranslateSettings.fileEnabled(app) && LiveTranslateSettings.placeEnabled(app)) startFile(lines)
    }

    /** فیلم عوض شد: ترک زندهٔ قبلی دیگر به این فیلم تعلق ندارد. */
    fun onSourceChanged() {
        engine?.clearTrack()
        lastDubCueId = -1L
        lastDubFileIdx = -1
        dubber?.stop()
    }

    /** از ضرباهنگ ۲۰۰ میلی‌ثانیه‌ای پلیر. */
    fun onTick(posSec: Double) {
        val t = posSec - subtitleDelaySec()
        translator.setPlayPosition(t)
        engine?.playheadSec = posSec
        dubTick(posSec, t)
    }

    /** متن نمایشی برای خط [idx] زیرنویس فایل؛ اگر ترجمه خاموش یا هنوز آماده نباشد همان متن اصلی. */
    fun composeFileCue(idx: Int, original: String): CharSequence {
        if (!LiveTranslateSettings.fileEnabled(app) || !LiveTranslateSettings.placeEnabled(app)) return original
        if (translator.total != subtitleLines().size) return original
        return build(CaptionMix.mix(original, translator.translated(idx), LiveTranslateSettings.display(app)))
    }

    /** زیرنویسِ ساخته‌شده از صدای فیلم در لحظهٔ [posSec]، یا null. */
    fun liveCaptionAt(posSec: Double): CharSequence? {
        val e = engine ?: return null
        val cue = e.track.cueAt(posSec)
        if (cue != null) return build(CaptionMix.mix(cue.original, cue.translated, LiveTranslateSettings.display(app)))
        val p = e.partial
        if (p.isNotBlank()) {
            val s = SpannableString("🎙 $p")
            s.setSpan(ForegroundColorSpan(0xAAFFFFFF.toInt()), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            s.setSpan(StyleSpan(Typeface.ITALIC), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return s
        }
        return null
    }

    fun release() {
        try {
            tap.listener = null
            engine?.stop()
            translator.stop()
            dubber?.release()
        } catch (_: Throwable) {
        }
        scope.cancel()
    }

    // ───────────── ساختن متن ─────────────

    private fun build(c: CaptionText): CharSequence {
        val second = c.secondary ?: return c.primary
        val sb = SpannableStringBuilder(c.primary)
        val from = sb.length
        sb.append('\n').append(second)
        sb.setSpan(RelativeSizeSpan(0.78f), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(ForegroundColorSpan(0xCCFFFFFF.toInt()), from, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    // ───────────── ترجمهٔ فایل زیرنویس ─────────────

    private fun cacheFile(target: String): File =
        File(File(app.filesDir, "live_subs").apply { mkdirs() }, "${keyHash()}.$target.tr.srt")

    private fun startFile(lines: List<SubtitleLine>) {
        val target = LiveTranslateSettings.target(app)
        translator.onProgress = { p -> statusView?.text = statusText(p) }
        translator.start(lines, LiveTranslateSettings.fileFrom(app), target, cacheFile(target))
    }

    // ───────────── ترجمهٔ صدای فیلم ─────────────

    private fun installedModels(): List<SpeechModels.Model> =
        SpeechModels.all.filter {
            SpeechModels.isInstalled(app, it) && (it.engine != SpeechModels.Engine.WHISPER || WhisperNative.available)
        }

    private fun pickModel(): SpeechModels.Model? {
        val installed = installedModels()
        if (installed.isEmpty()) return null
        SpeechModels.byId(LiveTranslateSettings.modelId(app))?.let { if (it in installed) return it }
        val lang = LiveTranslateSettings.speechLang(app)
        return installed.firstOrNull { it.engine == SpeechModels.Engine.VOSK && lang != "auto" && it.id.contains("-$lang") }
            ?: installed.firstOrNull { it.engine == SpeechModels.Engine.VOSK }
            ?: installed.first()
    }

    private fun startAudio(silent: Boolean): Boolean {
        val model = pickModel()
        if (model == null) {
            if (!silent) toast(AppLang.t("برای تشخیص صدا باید یک مدل گفتار نصب باشد.", "A speech model must be installed for speech recognition."))
            return false
        }
        val e = engine ?: LiveCaptionEngine(app, scope) { player()?.currentPosition ?: 0L }.also {
            engine = it
            it.onStatus = { statusView?.text = statusText(translator.progress()) }
        }
        val err = e.start(tap, LiveCaptionEngine.Config(model, LiveTranslateSettings.speechLang(app), LiveTranslateSettings.target(app)))
        if (err != null) {
            if (!silent) toast(err)
            return false
        }
        return true
    }

    private fun stopAudio() {
        tap.listener = null
        engine?.stop()
    }

    // ───────────── دوبله ─────────────

    private fun dub(text: String) {
        val d = dubber ?: LiveDubber(app, { v -> player()?.volume = v }, { LiveTranslateSettings.duck(app) }).also { dubber = it }
        d.speak(text, LiveTranslateSettings.target(app))
    }

    private fun dubTick(posSec: Double, t: Double) {
        if (!LiveTranslateSettings.dubEnabled(app) || !LiveTranslateSettings.placeEnabled(app)) return
        val p = player() ?: return
        if (!p.isPlaying) return
        var fileCueActive = false
        if (LiveTranslateSettings.fileEnabled(app)) {
            val ls = subtitleLines()
            val idx = SubtitleLookup.cueIndexAt(ls, t)
            if (idx < 0) {
                lastDubFileIdx = -1
            } else {
                fileCueActive = true
                if (idx != lastDubFileIdx && translator.total == ls.size) {
                    val tr = translator.translated(idx)
                    if (tr != null) {
                        lastDubFileIdx = idx
                        if (tr.trim() != ls[idx].text.trim()) dub(tr)
                    }
                }
            }
        }
        if (fileCueActive) return
        val cue = engine?.track?.cueAt(posSec) ?: return
        if (cue.id == lastDubCueId) return
        val tr = cue.translated ?: return
        lastDubCueId = cue.id
        if (cue.start >= posSec - 8.0 && tr.trim() != cue.original.trim()) dub(tr)
    }

    // ───────────── پنجرهٔ «ترجمهٔ زنده» ─────────────

    private fun statusText(p: LiveSubtitleTranslator.Progress): String {
        val parts = ArrayList<String>()
        if (LiveTranslateSettings.fileEnabled(app) && p.total > 0) parts.add(LiveSubtitleTranslator.describe(p))
        engine?.takeIf { LiveTranslateSettings.audioEnabled(app) }?.let { if (it.statusText.isNotBlank()) parts.add(it.statusText) }
        return parts.joinToString("\n").ifBlank { AppLang.t("هیچ ترجمهٔ زنده‌ای روشن نیست.", "No live translation is on.") }
    }

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float = 12.5f, bold: Boolean = false, top: Int = 12): TextView =
        TextView(act).apply {
            this.text = text
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(top) }
        }

    private fun spinner(items: List<String>, selected: Int): Spinner =
        Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_item, items)
                .also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(selected.coerceIn(0, (items.size - 1).coerceAtLeast(0)))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {}
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }

    private fun switch(text: String, on: Boolean): SwitchCompat =
        SwitchCompat(act).apply {
            this.text = text
            isChecked = on
            textSize = 13f
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(10) }
        }

    private fun button(text: String, onClick: () -> Unit): Button =
        Button(act).apply {
            this.text = text
            textSize = 12.5f
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
        }

    fun showDialog() {
        if (act.isFinishing) return
        val placeOn = LiveTranslateSettings.placeEnabled(app)
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
        if (!placeOn) {
            box.addView(label(
                AppLang.t(
                    "ترجمهٔ این بخش در صفحهٔ «موتور ترجمه» خاموش است. آن‌جا «پخش زنده فیلم» را روشن کنید.",
                    "Translation for this part is off in the “Translation engine” page. Turn on “Live movie player” there."
                ), 12.5f, top = 0
            ))
        }

        box.addView(label(
            AppLang.t(
                "ترجمه با «موتور ترجمه» برنامه انجام می‌شود (ترتیب موتورها، حالت آفلاین/آنلاین/هوش مصنوعی، واژه‌نامه و اصلاح‌های شما همان‌جا تنظیم می‌شود).",
                "Translation uses the app's “Translation engine” (engine order, offline/online/AI mode, glossary and your corrections are set there)."
            ), 11.5f, top = 0
        ))

        val swFile = switch(AppLang.t("ترجمهٔ زیرنویسِ بارگذاری‌شده (خط‌به‌خط، هم‌زمان با پخش)", "Translate the loaded subtitle (line by line, while playing)"), LiveTranslateSettings.fileEnabled(app))
        val swAudio = switch(AppLang.t("شنیدن صدای فیلم و ترجمهٔ لحظه‌ای (بدون فایل زیرنویس)", "Listen to the movie's audio and translate instantly (no subtitle file)"), LiveTranslateSettings.audioEnabled(app))
        val swDub = switch(AppLang.t("دوبلهٔ صوتی: خواندن ترجمه با موتور گفتار", "Voice dubbing: read the translation with the speech engine"), LiveTranslateSettings.dubEnabled(app))
        box.addView(swFile)
        box.addView(swAudio)
        box.addView(swDub)

        val targets = TranslateLangs.targetCodes()
        box.addView(label(AppLang.t("زبان مقصد (ترجمه به)", "Target language (translate to)"), bold = true))
        val spTarget = spinner(targets.map { TranslateLangs.nameOf(it) }, targets.indexOf(LiveTranslateSettings.target(app)).coerceAtLeast(0))
        box.addView(spTarget)

        val sources = TranslateLangs.sourceCodes()
        box.addView(label(AppLang.t("زبان زیرنویسِ فایل", "Subtitle file language"), bold = true))
        val spFrom = spinner(sources.map { TranslateLangs.nameOf(it) }, sources.indexOf(LiveTranslateSettings.fileFrom(app)).coerceAtLeast(0))
        box.addView(spFrom)

        val speechLangs = listOf("auto", "fa", "en", "ar", "tr", "ru", "de", "fr", "es", "it", "pt", "zh", "ja", "ko", "hi", "ur", "nl", "pl", "uk", "el")
        box.addView(label(AppLang.t("زبان گفتار فیلم (برای مدل‌های Whisper)", "Movie speech language (for Whisper models)"), bold = true))
        val spSpeech = spinner(speechLangs.map { TranslateLangs.nameOf(it) }, speechLangs.indexOf(LiveTranslateSettings.speechLang(app)).coerceAtLeast(0))
        box.addView(spSpeech)

        val models = installedModels()
        box.addView(label(AppLang.t("مدل تشخیص گفتار", "Speech recognition model"), bold = true))
        val spModel: Spinner? = if (models.isNotEmpty()) {
            val cur = pickModel()
            spinner(models.map { it.title }, models.indexOfFirst { it.id == cur?.id }.coerceAtLeast(0)).also { box.addView(it) }
        } else {
            box.addView(label(
                AppLang.t(
                    "هیچ مدل گفتاری نصب نیست. یک مدل (مثلاً Vosk فارسی یا Whisper) را یک‌بار دانلود کنید؛ بعد از آن تشخیص صدا بدون اینترنت کار می‌کند (فقط خودِ ترجمه اگر آنلاین باشد اینترنت می‌خواهد).",
                    "No speech model is installed. Download a model (e.g. Persian Vosk or Whisper) once; after that recognition works offline (only the translation needs internet if you use an online engine)."
                ), 11.5f, top = 4
            ))
            box.addView(button(AppLang.t("⬇ دانلود مدل گفتار", "⬇ Download a speech model")) {
                act.startActivity(Intent(act, AutoSubtitleActivity::class.java))
            })
            null
        }

        box.addView(label(AppLang.t("نمایش", "Display"), bold = true))
        val spDisplay = spinner(
            listOf(
                AppLang.t("فقط ترجمه", "Translation only"),
                AppLang.t("دوزبانه (ترجمه + متن اصلی)", "Bilingual (translation + original)"),
                AppLang.t("فقط متن اصلی", "Original only")
            ),
            LiveTranslateSettings.display(app)
        )
        box.addView(spDisplay)

        val status = label(statusText(translator.progress()), 11.5f, top = 12)
        statusView = status
        box.addView(status)

        box.addView(button(AppLang.t("💾 ذخیره یا استفاده از زیرنویس ساخته‌شده…", "💾 Save or use the generated subtitle…")) { showExportDialog() })
        box.addView(button(AppLang.t("📖 واژه‌های این زیرنویس در فرهنگ واژگان…", "📖 Words of this subtitle in the dictionary…")) { showWordsDialog() })
        box.addView(button(AppLang.t("⚙ تنظیمات «موتور ترجمه»", "⚙ “Translation engine” settings")) {
            act.startActivity(Intent(act, TranslateEngineActivity::class.java))
        })

        val scroll = ScrollView(act).apply { addView(box) }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🌐 ترجمهٔ زنده", "🌐 Live translation"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                LiveTranslateSettings.setTarget(app, targets[spTarget.selectedItemPosition.coerceIn(0, targets.size - 1)])
                LiveTranslateSettings.setFileFrom(app, sources[spFrom.selectedItemPosition.coerceIn(0, sources.size - 1)])
                LiveTranslateSettings.setSpeechLang(app, speechLangs[spSpeech.selectedItemPosition.coerceIn(0, speechLangs.size - 1)])
                LiveTranslateSettings.setDisplay(app, spDisplay.selectedItemPosition)
                spModel?.let { LiveTranslateSettings.setModelId(app, models[it.selectedItemPosition.coerceIn(0, models.size - 1)].id) }
                LiveTranslateSettings.setFileEnabled(app, swFile.isChecked)
                LiveTranslateSettings.setAudioEnabled(app, swAudio.isChecked)
                LiveTranslateSettings.setDubEnabled(app, swDub.isChecked)
                applyState()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
            .setOnDismissListener { statusView = null }
    }

    /** تنظیمات ذخیره‌شده را روی کارها اعمال می‌کند. */
    private fun applyState() {
        if (!LiveTranslateSettings.placeEnabled(app)) {
            translator.stop()
            stopAudio()
            dubber?.stop()
            toast(AppLang.t("ترجمهٔ «پخش زنده فیلم» در موتور ترجمه خاموش است.", "“Live movie player” translation is off in the Translation engine."))
            return
        }
        val lines = subtitleLines()
        if (LiveTranslateSettings.fileEnabled(app)) {
            if (lines.isEmpty()) {
                toast(AppLang.t("برای ترجمهٔ فایل، ابتدا یک زیرنویس بارگذاری کنید (منوی زیرنویس).", "To translate a file, load a subtitle first (Subtitles menu)."))
            } else {
                lastDubFileIdx = -1
                startFile(lines)
            }
        } else {
            translator.stop()
        }
        if (LiveTranslateSettings.audioEnabled(app)) {
            engine?.stop()
            if (!startAudio(silent = false)) LiveTranslateSettings.setAudioEnabled(app, false)
        } else {
            stopAudio()
        }
        if (!LiveTranslateSettings.dubEnabled(app)) dubber?.stop()
        lastDubCueId = -1L
    }

    // ───────────── ذخیره، استفاده و اشتراک زیرنویس ─────────────

    private fun showExportDialog() {
        val items = ArrayList<String>()
        val sources = ArrayList<() -> List<SubtitleLine>>()
        val names = ArrayList<String>()
        fun add(title: String, name: String, src: () -> List<SubtitleLine>) {
            items.add(title); names.add(name); sources.add(src)
        }
        val e = engine
        if (translator.total > 0 && translator.progress().done > 0) {
            add(AppLang.t("زیرنویس فایل ← ترجمه‌شده", "Subtitle file → translated"), "translated") { translator.exportLines(false) }
            add(AppLang.t("زیرنویس فایل ← دوزبانه", "Subtitle file → bilingual"), "bilingual") { translator.exportLines(true) }
        }
        if (e != null && e.track.size > 0) {
            add(AppLang.t("صدای فیلم ← متن اصلی (تا اینجا)", "Movie audio → original text (so far)"), "speech") { e.exportLines(translated = false, bilingual = false) }
            add(AppLang.t("صدای فیلم ← ترجمه‌شده (تا اینجا)", "Movie audio → translated (so far)"), "speech.translated") { e.exportLines(translated = true, bilingual = false) }
            add(AppLang.t("صدای فیلم ← دوزبانه (تا اینجا)", "Movie audio → bilingual (so far)"), "speech.bilingual") { e.exportLines(translated = true, bilingual = true) }
        }
        if (items.isEmpty()) {
            toast(AppLang.t("هنوز زیرنویسی ساخته یا ترجمه نشده است.", "No subtitle has been generated or translated yet."))
            return
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("کدام زیرنویس؟", "Which subtitle?"))
            .setItems(items.toTypedArray()) { _, which ->
                val lines = sources[which]()
                if (lines.isEmpty()) {
                    toast(AppLang.t("خطی برای ذخیره نیست.", "There are no lines to save."))
                } else {
                    askUseOrShare(lines, names[which])
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun askUseOrShare(lines: List<SubtitleLine>, kind: String) {
        val bytes = SubtitleSegmenter.toSrt(lines).toByteArray(Charsets.UTF_8)
        val name = "${keyHash()}.$kind.srt"
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("${lines.size} خط آماده است", "${lines.size} lines are ready"))
            .setItems(
                arrayOf(
                    AppLang.t("▶ استفاده در همین پلیر", "▶ Use in this player"),
                    AppLang.t("📤 ذخیره و اشتراک‌گذاری فایل SRT", "📤 Save and share the SRT file")
                )
            ) { _, which ->
                if (which == 0) {
                    // فایل ساخته‌شده خودش زیرنویس نهایی است؛ دیگر نباید دوباره ترجمه شود
                    LiveTranslateSettings.setFileEnabled(app, false)
                    translator.stop()
                    useSrt(bytes, name)
                } else {
                    shareSrt(bytes, name)
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun shareSrt(bytes: ByteArray, name: String) {
        try {
            val dir = File(app.cacheDir, "live_export").apply { mkdirs() }
            val f = File(dir, name)
            f.writeBytes(bytes)
            val uri = FileProvider.getUriForFile(act, "${app.packageName}.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-subrip"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری فایل SRT", "Share the SRT file")))
        } catch (e: Exception) {
            toast(AppLang.t("اشتراک‌گذاری ناموفق بود: ${e.message}", "Sharing failed: ${e.message}"))
        }
    }

    // ───────────── واژه‌های خط فعلی ← فرهنگ واژگان ─────────────

    /** متن اصلیِ خطی که الان روی صفحه است. */
    private fun currentOriginal(): String {
        val pos = (player()?.currentPosition ?: 0L) / 1000.0
        val ls = subtitleLines()
        val idx = SubtitleLookup.cueIndexAt(ls, pos - subtitleDelaySec())
        if (idx >= 0) return ls[idx].text
        engine?.track?.cueAt(pos)?.let { return it.original }
        return engine?.partial.orEmpty()
    }

    private fun showWordsDialog() {
        val text = currentOriginal()
        val words = Regex("[\\p{L}\\p{N}’'\\-]{2,}").findAll(text).map { it.value.trim('-', '\'', '’') }
            .filter { it.length >= 2 }.distinct().toList()
        if (words.isEmpty()) {
            toast(AppLang.t("همین الان زیرنویسی روی صفحه نیست؛ پخش را روی یک خط نگه دارید و دوباره امتحان کنید.", "There's no subtitle on screen right now; pause on a line and try again."))
            return
        }
        player()?.pause()
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("یک واژه را انتخاب کنید", "Choose a word"))
            .setItems(words.toTypedArray()) { _, which -> wordActions(words[which]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun wordActions(word: String) {
        AlertDialog.Builder(act)
            .setTitle(word)
            .setItems(
                arrayOf(
                    AppLang.t("📖 جست‌وجو در فرهنگ واژگان", "📖 Search the dictionary"),
                    AppLang.t("🌐 ترجمهٔ سریع با موتور ترجمه", "🌐 Quick translation with the Translation engine")
                )
            ) { _, which ->
                if (which == 0) {
                    act.startActivity(Intent(act, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_QUERY, word))
                } else {
                    TranslateQuick.translateText(act, word, LiveTranslateSettings.PLACE)
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
