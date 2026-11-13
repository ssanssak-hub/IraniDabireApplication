package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/**
 * ضبط گروهی صدا: واژه‌های بی‌صدای یک دیکشنری پشت‌سرهم نمایش داده می‌شوند و با «یک دکمه» هم ضبط
 * تمام می‌شود هم به واژهٔ بعدی می‌رویم. با گزینهٔ «ضبط خودکار پشت‌سرهم»، ضبط واژهٔ بعدی هم خودش
 * شروع می‌شود؛ یعنی برای هر واژه فقط یک لمس: صداگذاری ۱۰۰ واژه در حدود ده دقیقه.
 */
class BatchRecordActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_DICT_ID = "dict_id"
        private const val PREFS = "dictionary_prefs"
    }

    private lateinit var repo: DictionaryRepository
    private lateinit var area: LinearLayout
    private val recorder by lazy { VoiceRecorder(this) }
    private val audio by lazy { AudioHelper(this) }

    private var dicts: List<DictionaryEntity> = emptyList()
    private var dict: DictionaryEntity? = null
    private var queue: List<WordEntity> = emptyList()
    private var idx = 0
    private var done = 0
    private val recorded = HashSet<String>()
    private var autoNext = true
    private var statusLabel: TextView? = null

    private val ticker = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            if (recorder.isRecording) {
                updateStatus()
                ticker.postDelayed(this, 200)
            }
        }
    }

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startRecording() else toast(AppLang.t("بدون اجازهٔ میکروفون نمی‌توان صدا ضبط کرد.", "Recording isn't possible without microphone permission."))
        }

    override fun screenTitle(): String = AppLang.t("ضبط گروهی صدا", "Batch audio recording")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        repo = DictionaryRepository.get(this)
        autoNext = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("batch_auto_next", true)
        area = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(area, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        lifecycleScope.launch {
            repo.ensureSeeded()
            dicts = repo.editableDictionaries()
            showSetup()
        }
    }

    // ------------------------------------------------------------------ تنظیم اولیه

    private fun showSetup() {
        recorder.cancel()
        statusLabel = null
        area.removeAllViews()
        lifecycleScope.launch {
            val counts = dicts.map { repo.voiceCounts(it.id) }
            area.removeAllViews()
            if (dicts.isEmpty()) {
                area.addView(label(AppLang.t("دیکشنری قابل‌ویرایشی نیست.", "This dictionary isn't editable."), 13f, center = true))
                return@launch
            }
            area.addView(label(AppLang.t("دیکشنری", "Dictionary"), 11.5f, secondary = true))
            val sp: Spinner = spinner(dicts.mapIndexed { i, d ->
                val (have, total) = counts[i]
                AppLang.t("${d.name}  —  ${total - have} بی‌صدا از $total", "${d.name}  —  ${total - have} silent of $total")
            })
            val wanted = intent.getStringExtra(EXTRA_DICT_ID)
            val start = dicts.indexOfFirst { it.id == wanted }
            if (start >= 0) sp.setSelection(start)
            area.addView(sp, lp(3))

            val auto = CheckBox(this@BatchRecordActivity).apply {
                text = AppLang.t("ضبط خودکار پشت‌سرهم (پس از هر واژه، ضبط بعدی خودش شروع شود)", "Automatic back-to-back recording (after each word, the next recording starts by itself)")
                isChecked = autoNext
                textSize = 13f
                setTextColor(textColor())
            }
            area.addView(auto, lp(12))
            area.addView(
                label(
                    AppLang.t("روش کار: روی دکمهٔ بزرگ بزنید و واژه را بگویید؛ با لمس دوباره، صدا ذخیره می‌شود و واژهٔ بعدی می‌آید. ", "How it works: tap the big button and say the word; tapping again saves the audio and the next word comes. ") +
                        AppLang.t("هر ضبط حداکثر ۱۵ ثانیه است. فقط واژه‌هایی که صدا ندارند نشان داده می‌شوند.", "Each recording is at most 15 seconds. Only words without audio are shown."),
                    11f, secondary = true
                ),
                lp(8)
            )
            area.addView(
                button(AppLang.t("شروع ضبط", "Start recording")) {
                    val d = dicts[sp.selectedItemPosition]
                    autoNext = auto.isChecked
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("batch_auto_next", autoNext).apply()
                    begin(d)
                },
                lp(14)
            )
            area.addView(
                label(AppLang.t("برای دیکشنری رسمی یا دانلودشده، ابتدا از منوی آن «ساخت نسخهٔ کپی» بزنید.", "For an official or downloaded dictionary, first tap “Make a copy” from its menu."), 10.5f, secondary = true, center = true),
                lp(10)
            )
        }
    }

    private fun begin(d: DictionaryEntity) {
        lifecycleScope.launch {
            val words = repo.wordsWithoutVoice(d.id)
            if (words.isEmpty()) {
                toast(AppLang.t("همهٔ واژه‌های «${d.name}» صدا دارند. 🎉", "All the words of “${d.name}” have audio. 🎉"))
                return@launch
            }
            dict = d
            queue = words
            idx = 0
            done = 0
            recorded.clear()
            render()
        }
    }

    // ------------------------------------------------------------------ صفحهٔ ضبط

    private fun render() {
        area.removeAllViews()
        statusLabel = null
        if (idx >= queue.size) {
            renderDone()
            return
        }
        val w = queue[idx]
        area.addView(label(AppLang.t("${idx + 1} از ${queue.size}   ·   $done ضبط شد", "${idx + 1} of ${queue.size}   ·   $done recorded"), 12f, secondary = true, center = true))
        area.addView(
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = queue.size
                progress = idx
            },
            lp(6)
        )

        area.addView(
            TextView(this).apply {
                text = w.term
                typeface = FontResolver.forWord(this@BatchRecordActivity, w, dict?.defaultFont, glyphTypeface)
                textSize = 52f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                background = roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface))
                setPadding(dp(10), dp(22), dp(10), dp(22))
            },
            lp(12)
        )
        if (w.showIranian && w.iranianWriting.isNotBlank()) {
            area.addView(
                TextView(this).apply {
                    text = w.iranianWriting
                    typeface = glyphTypeface
                    textSize = 28f
                    setTextColor(textColor())
                    gravity = Gravity.CENTER
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
                },
                lp(8)
            )
        }
        if (w.phonetic.isNotBlank()) area.addView(label(w.phonetic, 17f, center = true, secondary = true), lp(8))
        if (w.farsi.isNotBlank()) area.addView(label(w.farsi, 18f, bold = true, center = true), lp(4))
        if (w.english.isNotBlank()) area.addView(label(w.english, 13f, center = true, secondary = true), lp(2))

        val status = label("", 12.5f, bold = true, center = true)
        statusLabel = status
        area.addView(status, lp(14))
        updateStatus()

        val main = button(
            when {
                recorder.isRecording -> AppLang.t("■  پایان ضبط و واژهٔ بعدی", "■  Finish recording and next word")
                recorded.contains(w.id) -> AppLang.t("●  ضبط دوباره", "●  Record again")
                else -> AppLang.t("●  شروع ضبط", "●  Start recording")
            }
        ) { onMain() }
        main.textSize = 18f
        main.minimumHeight = dp(72)
        area.addView(main, lp(6))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button(AppLang.t("⏮ قبلی", "⏮ Previous"), filled = false) { move(-1) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("▶ شنیدن", "▶ Listen"), filled = false) { playCurrent() }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button(AppLang.t("رد کردن ⏭", "Skip ⏭"), filled = false) { move(+1) }, LinearLayout.LayoutParams(0, -2, 1f))
        area.addView(row, lp(8))
        area.addView(button(AppLang.t("پایان و بازگشت", "Finish and go back"), filled = false) { showSetup() }, lp(8))
    }

    private fun renderDone() {
        area.addView(label(AppLang.t("ضبط گروهی تمام شد 🎉", "Batch recording is finished 🎉"), 18f, bold = true, center = true), lp(20))
        area.addView(label(AppLang.t("$done واژه صدا گرفت.", "$done words got audio."), 14f, center = true), lp(8))
        area.addView(button(AppLang.t("ضبط واژه‌های دیگر", "Record other words")) { showSetup() }, lp(18))
        area.addView(button(AppLang.t("بازگشت", "Back"), filled = false) { finish() }, lp(6))
    }

    private fun secs(ms: Long) = String.format(java.util.Locale.US, "%.1f", ms / 1000.0)

    private fun updateStatus() {
        val w = queue.getOrNull(idx)
        statusLabel?.text = when {
            recorder.isRecording -> AppLang.t("● در حال ضبط…  ${secs(recorder.elapsedMs())} از ${VoiceRecorder.MAX_MS / 1000} ثانیه", "● Recording…  ${secs(recorder.elapsedMs())} of ${VoiceRecorder.MAX_MS / 1000} seconds")
            w != null && recorded.contains(w.id) -> AppLang.t("✓ این واژه ضبط شده است", "✓ This word is recorded")
            else -> AppLang.t("آمادهٔ ضبط", "Ready to record")
        }
    }

    // ------------------------------------------------------------------ ضبط

    private fun onMain() {
        if (recorder.isRecording) finishTake() else startRecording()
    }

    private fun startRecording() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        audio.stop()
        try {
            recorder.onAutoStop = { finishTake() }
            recorder.start()
            ticker.post(tick)
            render()
        } catch (e: Exception) {
            toast(AppLang.t("ضبط شروع نشد؛ شاید برنامهٔ دیگری از میکروفون استفاده می‌کند.", "Recording didn't start; maybe another app is using the microphone."))
        }
    }

    /** ضبط را تمام می‌کند، در پس‌زمینه ذخیره می‌کند و فوراً واژهٔ بعدی را نشان می‌دهد. */
    private fun finishTake() {
        ticker.removeCallbacks(tick)
        val w = queue.getOrNull(idx)
        val f = recorder.stop()
        if (w == null) {
            f?.delete()
            render()
            return
        }
        if (f == null) {
            toast(AppLang.t("ضبط خیلی کوتاه بود؛ دوباره امتحان کنید.", "The recording was too short; try again."))
            render()
            return
        }
        if (recorded.add(w.id)) done++
        lifecycleScope.launch {
            runSafely { repo.attachVoice(w.id, f) }
                .onFailure { toast(AppLang.t("ذخیرهٔ صدای «${w.phonetic.ifBlank { w.farsi }}» ناموفق بود.", "Saving the audio of “${w.phonetic.ifBlank { w.farsi }}” failed.")) }
        }
        idx++
        render()
        if (autoNext && idx < queue.size) autoStartNext()
    }

    private fun autoStartNext() {
        val at = idx
        ticker.postDelayed({
            if (!isFinishing && !recorder.isRecording && idx == at && idx < queue.size) startRecording()
        }, 500)
    }

    private fun move(delta: Int) {
        val wasRecording = recorder.isRecording
        if (wasRecording) {
            ticker.removeCallbacks(tick)
            recorder.cancel()
        }
        idx = (idx + delta).coerceIn(0, queue.size)
        render()
        if (wasRecording && autoNext && idx < queue.size) autoStartNext()
    }

    private fun playCurrent() {
        val w = queue.getOrNull(idx) ?: return
        if (recorder.isRecording) {
            toast(AppLang.t("هنگام ضبط نمی‌توان پخش کرد.", "You can't play while recording."))
            return
        }
        lifecycleScope.launch {
            // نسخهٔ تازه از دیتابیس (اگر همین حالا صدا گرفته)، وگرنه تلفظ ماشینی تقریبی
            val fresh = repo.word(w.id) ?: w
            audio.playWord(fresh, { toast(it) })
        }
    }

    override fun onStop() {
        // خروج از صفحه وسط ضبط: ضبط ناقص ذخیره نمی‌شود
        if (recorder.isRecording) {
            ticker.removeCallbacks(tick)
            recorder.cancel()
            if (queue.isNotEmpty() && idx < queue.size) render()
        }
        super.onStop()
    }

    override fun onDestroy() {
        ticker.removeCallbacksAndMessages(null)
        recorder.cancel()
        audio.release()
        super.onDestroy()
    }
}
