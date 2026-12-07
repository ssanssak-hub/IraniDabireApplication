package com.example.persianfontkeyboard

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.util.Locale
import kotlin.concurrent.thread

/**
 * پنجره‌های «صدای قلم‌ها»:
 *  - [showForPen]: ضبط وویس، انتخاب فایل یا صدای آماده برای یک قلم و تنظیم رفتار پخش.
 *  - [showManager]: فهرست همهٔ قلم‌ها (هر قلمِ تازه خودکار اضافه می‌شود) با جستجو و تنظیمات کلی.
 *
 * هر دو از هر صفحه‌ای (طراحی آزاد یا ویرایشگر اصلی) با یک [AppCompatActivity] صدا زده می‌شوند.
 */
object PenSoundDialog {

    private const val REQ_MIC = 7741
    private const val MAX_RECORD_SEC = 30

    // ------------------------------------------------------------ ابزار کوچک

    private fun dp(a: AppCompatActivity, v: Int): Int = (v * a.resources.displayMetrics.density + 0.5f).toInt()

    private fun toast(a: AppCompatActivity, fa: String, en: String) =
        Toast.makeText(a, AppLang.t(fa, en), Toast.LENGTH_SHORT).show()

    private fun textColor(a: AppCompatActivity) = ThemeManager.themeColor(a, R.attr.appText)
    private fun subColor(a: AppCompatActivity) = ThemeManager.themeColor(a, R.attr.appSecondaryText)

    private fun button(a: AppCompatActivity, fa: String, en: String, onClick: () -> Unit) = Button(a).apply {
        text = AppLang.t(fa, en)
        isAllCaps = false
        textSize = 12f
        setOnClickListener { onClick() }
    }

    private fun row(a: AppCompatActivity, vararg views: View): LinearLayout = LinearLayout(a).apply {
        orientation = LinearLayout.HORIZONTAL
        for (v in views) addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun label(a: AppCompatActivity, text: String, size: Float = 12f, sub: Boolean = true) = TextView(a).apply {
        this.text = text
        textSize = size
        setTextColor(if (sub) subColor(a) else textColor(a))
        setPadding(0, dp(a, 6), 0, dp(a, 2))
    }

    private fun seek(
        a: AppCompatActivity, parent: LinearLayout, title: (Int) -> String,
        max: Int, value: Int, commit: (Int) -> Unit
    ) {
        val lab = label(a, title(value))
        val bar = SeekBar(a).apply {
            this.max = max
            progress = value.coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) { lab.text = title(p) }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) { commit(sb?.progress ?: 0) }
            })
        }
        parent.addView(lab)
        parent.addView(bar, LinearLayout.LayoutParams(-1, -2))
    }

    fun penTitle(id: String): String =
        if (id == PenSoundStore.DEFAULT_ID) AppLang.t("همهٔ قلم‌ها (پیش‌فرض)", "All pens (default)")
        else FreeDesignPens.all.firstOrNull { it.id == id }?.title ?: id

    private fun modeName(m: PenSoundMode): String = when (m) {
        PenSoundMode.LOOP -> AppLang.t("تکرار تا برداشتن قلم", "Loop while drawing")
        PenSoundMode.ONCE -> AppLang.t("یک بار کامل", "Play once, fully")
        PenSoundMode.CUT -> AppLang.t("تا پایان ضربه", "Until the stroke ends")
        PenSoundMode.AMBIENT -> AppLang.t("زمینه: تا وقتی قلم هست (کاملاً پاک نشده)", "Ambient: while the pen is present (not fully erased)")
    }

    /** ارقام فارسی/عربی را لاتین می‌کند تا عدد تایپ‌شده درست خوانده شود. */
    private fun latinDigits(s: String): String {
        val sb = StringBuilder()
        for (ch in s) sb.append(when (ch) {
            in '۰'..'۹' -> '0' + (ch - '۰')
            in '٠'..'٩' -> '0' + (ch - '٠')
            '٫', '،', ',' -> '.'
            else -> ch
        })
        return sb.toString()
    }

    /** قطع/ادامهٔ موقتِ همهٔ صداهای زمینه؛ از طراحی آزاد و پنجرهٔ قلم ویرایشگر اصلی هم صدا زده می‌شود. */
    fun toggleAmbient(a: AppCompatActivity) {
        val pause = !PenSoundPlayer.isAmbientPaused()
        PenSoundPlayer.setAmbientPaused(pause)
        toast(a,
            if (pause) "صدای زمینه قطع شد؛ با زدن دوباره ادامه می‌یابد" else "صدای زمینه ادامه یافت",
            if (pause) "Ambient sound paused; tap again to resume" else "Ambient sound resumed")
    }

    private fun fmtDur(ms: Long): String {
        val s = ms / 1000.0
        return String.format(Locale.US, "%.1f", s) + AppLang.t(" ثانیه", " s")
    }

    // ------------------------------------------------------------ انتخاب فایل صوتی

    /** انتخاب فایل صوتی بدون نیاز به ثبت launcher پیش از شروع صفحه. */
    fun pickAudio(activity: AppCompatActivity, onUri: (Uri?) -> Unit) {
        val holder = arrayOfNulls<androidx.activity.result.ActivityResultLauncher<Array<String>>>(1)
        val launcher = activity.activityResultRegistry.register(
            "pen_sound_pick_${System.nanoTime()}", ActivityResultContracts.OpenDocument()
        ) { uri ->
            holder[0]?.unregister()
            onUri(uri)
        }
        holder[0] = launcher
        try {
            launcher.launch(arrayOf("audio/*"))
        } catch (_: Throwable) {
            launcher.unregister()
            toast(activity, "برنامه‌ای برای انتخاب فایل صوتی پیدا نشد", "No app found to pick an audio file")
        }
    }

    // ------------------------------------------------------------ ضبط وویس

    private class RecorderSession(private val activity: AppCompatActivity, val file: File) {
        private var rec: MediaRecorder? = null
        var running = false
            private set

        fun start(): Boolean {
            return try {
                val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(activity)
                else @Suppress("DEPRECATION") MediaRecorder()
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioEncodingBitRate(128_000)
                r.setAudioSamplingRate(44_100)
                r.setOutputFile(file.absolutePath)
                r.prepare()
                r.start()
                rec = r
                running = true
                true
            } catch (_: Throwable) {
                cancel()
                false
            }
        }

        /** true اگر ضبط درست بسته شد و فایل ساخته شد. */
        fun stop(): Boolean {
            val r = rec ?: return false
            rec = null
            running = false
            return try {
                r.stop()
                r.release()
                file.exists() && file.length() > 0L
            } catch (_: Throwable) {
                try { r.release() } catch (_: Throwable) {}
                false
            }
        }

        /** بلندی لحظه‌ای ورودی میکروفون (۰ تا ۳۲۷۶۷) برای نوار سطح صدا. */
        fun amplitude(): Int = try { rec?.maxAmplitude ?: 0 } catch (_: Throwable) { 0 }

        fun cancel() {
            val r = rec
            rec = null
            running = false
            if (r != null) {
                try { r.stop() } catch (_: Throwable) {}
                try { r.release() } catch (_: Throwable) {}
            }
        }
    }

    private fun record(activity: AppCompatActivity, penId: String, keep: PenSound?, onSaved: () -> Unit) {
        recordTo(activity, AppLang.t("🎙 ضبط وویس برای «${penTitle(penId)}»", "🎙 Record a voice for “${penTitle(penId)}”"),
            { f -> PenSoundStore.importFile(activity, penId, f, AppLang.t("وویس من", "My voice"), keep) != null }, onSaved)
    }

    /** ضبط وویس؛ [save] فایل ضبط‌شده را می‌گیرد و true برمی‌گرداند اگر ثبت شد. برای صدای قلم، شروع/پایان و خوانش متن. */
    fun recordTo(activity: AppCompatActivity, title: String, save: (File) -> Boolean, onSaved: () -> Unit) {
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(activity, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            toast(activity, "اجازهٔ میکروفون را بدهید و دوباره «ضبط» را بزنید", "Allow the microphone, then tap “Record” again")
            return
        }
        val file = File(activity.cacheDir, "pen_rec_${System.currentTimeMillis()}.m4a")
        val session = RecorderSession(activity, file)
        val handler = Handler(Looper.getMainLooper())
        var startMs = 0L
        var finish: () -> Unit = {}

        val timer = TextView(activity).apply {
            text = "00:00"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(textColor(activity))
        }
        val hint = label(activity, AppLang.t(
            "نزدیک میکروفون صحبت کنید یا صدا بسازید. حداکثر $MAX_RECORD_SEC ثانیه.",
            "Speak or make a sound near the microphone. Up to $MAX_RECORD_SEC seconds."
        )).apply { gravity = Gravity.CENTER }
        val meter = android.widget.ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        val tick = object : Runnable {
            override fun run() {
                if (!session.running) return
                val sec = (SystemClock.uptimeMillis() - startMs) / 1000L
                timer.text = String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)
                meter.progress = (session.amplitude() * 100 / 32767).coerceIn(0, 100)
                if (sec >= MAX_RECORD_SEC) finish() else handler.postDelayed(this, 120L)
            }
        }
        val btn = Button(activity).apply {
            isAllCaps = false
            text = AppLang.t("● شروع ضبط", "● Start recording")
        }
        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 16), dp(activity, 12), dp(activity, 16), dp(activity, 4))
            addView(timer, LinearLayout.LayoutParams(-1, -2))
            addView(meter, LinearLayout.LayoutParams(-1, -2))
            addView(hint, LinearLayout.LayoutParams(-1, -2))
            addView(btn, LinearLayout.LayoutParams(-1, -2))
        }
        val dlg = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(content)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dlg.setCanceledOnTouchOutside(false)
        dlg.setOnDismissListener {
            handler.removeCallbacks(tick)
            session.cancel()
            file.delete()
        }
        finish = {
            handler.removeCallbacks(tick)
            val ok = session.stop()
            val saved = ok && save(file)
            file.delete()
            dlg.dismiss()
            if (saved) {
                toast(activity, "صدا ذخیره شد", "The sound was saved")
                onSaved()
            } else {
                toast(activity, "ضبط معتبر نبود؛ دوباره امتحان کنید", "The recording wasn't valid; try again")
            }
        }
        btn.setOnClickListener {
            if (!session.running) {
                if (session.start()) {
                    startMs = SystemClock.uptimeMillis()
                    btn.text = AppLang.t("■ پایان و ذخیره", "■ Stop and save")
                    handler.post(tick)
                } else {
                    toast(activity, "شروع ضبط ممکن نشد", "Couldn't start recording")
                }
            } else {
                finish()
            }
        }
        dlg.showStyled()
    }

    // ------------------------------------------------------------ منبع صدای شروع/پایان/نمونه

    private fun slotTitle(slot: PenSoundSlot) = when (slot) {
        PenSoundSlot.START -> AppLang.t("صدای شروع ضربه (گذاشتن قلم)", "Start sound (pen down)")
        PenSoundSlot.END -> AppLang.t("صدای پایان ضربه (برداشتن قلم)", "End sound (pen up)")
        PenSoundSlot.VARIANT -> AppLang.t("نمونهٔ اضافه", "Extra sample")
    }

    private fun pickSlot(a: AppCompatActivity, penId: String, slot: PenSoundSlot, onDone: () -> Unit) {
        val hasOne = PenSoundStore.own(a, penId)?.let {
            (slot == PenSoundSlot.START && it.startCue != null) || (slot == PenSoundSlot.END && it.endCue != null)
        } == true
        val items = ArrayList<String>()
        items.add(AppLang.t("🎙 ضبط وویس", "🎙 Record"))
        items.add(AppLang.t("📁 فایل صوتی", "📁 Audio file"))
        items.add(AppLang.t("🎼 صدای آماده", "🎼 Preset"))
        if (hasOne) items.add(AppLang.t("🗑 برداشتن این صدا", "🗑 Remove this sound"))
        AlertDialog.Builder(a).setTitle(slotTitle(slot))
            .setItems(items.toTypedArray()) { _, w ->
                when (w) {
                    0 -> recordTo(a, slotTitle(slot), { f -> PenSoundStore.attachFile(a, penId, f, slot) }, onDone)
                    1 -> pickAudio(a) { uri ->
                        if (uri == null) return@pickAudio
                        val ctx = a.applicationContext
                        thread {
                            val ok = PenSoundStore.attachUri(ctx, penId, uri, slot)
                            a.runOnUiThread {
                                if (a.isFinishing || a.isDestroyed) return@runOnUiThread
                                if (ok) onDone() else toast(a, "فایل معتبر نبود، بزرگ بود یا ظرفیت پر است", "Invalid or too large file, or no room left")
                            }
                        }
                    }
                    2 -> {
                        val presets = PenSoundSynth.Preset.values()
                        AlertDialog.Builder(a).setTitle(slotTitle(slot))
                            .setItems(presets.map { AppLang.t(it.fa, it.en) }.toTypedArray()) { _, k ->
                                if (PenSoundSynth.attachPreset(a, presets[k], penId, slot)) onDone()
                                else toast(a, "ثبت صدا ممکن نشد", "Couldn't add the sound")
                            }
                            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
                    }
                    else -> { PenSoundStore.removeSlot(a, penId, slot); onDone() }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    // ------------------------------------------------------------ پنجرهٔ صدای یک قلم

    /**
     * @param penId شناسهٔ قلم؛ [PenSoundStore.DEFAULT_ID] برای «همهٔ قلم‌ها».
     * @param onChanged بعد از هر تغییر صدا زده می‌شود (مثلاً برای تازه‌کردن نشانهٔ 🔊 روی نوار قلم).
     */
    fun showForPen(
        activity: AppCompatActivity,
        penId: String,
        title: String = penTitle(penId),
        onChanged: () -> Unit = {}
    ) {
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 14), dp(activity, 8), dp(activity, 14), dp(activity, 4))
        }
        val scroll = ScrollView(activity).apply { addView(box) }
        val isDefault = penId == PenSoundStore.DEFAULT_ID

        fun changed() { onChanged() }

        // هر ویرایش: اگر قلم فقط از پیش‌فرض ارث می‌برد، اول یک نسخهٔ مستقل از آن ساخته می‌شود
        fun edit(change: (PenSound) -> PenSound) {
            PenSoundStore.materialize(activity, penId)
            PenSoundStore.update(activity, penId, change)
            changed()
        }

        fun render() {
            box.removeAllViews()
            val own = PenSoundStore.own(activity, penId)
            val inherited = if (own == null && !isDefault) PenSoundStore.own(activity, PenSoundStore.DEFAULT_ID) else null
            val eff = own ?: inherited

            box.addView(TextView(activity).apply {
                textSize = 13f
                setTextColor(textColor(activity))
                text = when {
                    own != null -> "🔊 ${own.label}  ·  ${fmtDur(own.durationMs)}"
                    inherited != null -> AppLang.t(
                        "↳ این قلم صدای پیش‌فرضِ همهٔ قلم‌ها را می‌گیرد: ${inherited.label}",
                        "↳ This pen uses the all-pens default: ${inherited.label}"
                    )
                    else -> AppLang.t("هنوز صدایی برای این قلم تنظیم نشده است.", "No sound is set for this pen yet.")
                }
            })

            box.addView(row(activity,
                button(activity, "🎙 ضبط وویس", "🎙 Record") {
                    record(activity, penId, PenSoundStore.own(activity, penId)) { changed(); render() }
                },
                button(activity, "📁 فایل صوتی", "📁 Audio file") {
                    pickAudio(activity) { uri ->
                        if (uri == null) return@pickAudio
                        val ctx = activity.applicationContext
                        thread {
                            val s = PenSoundStore.importUri(ctx, penId, uri, PenSoundStore.own(activity, penId))
                            activity.runOnUiThread {
                                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                                if (s == null) toast(activity, "فایل صوتی معتبر نبود یا بیش از ۲۵ مگابایت بود", "Invalid audio file, or larger than 25 MB")
                                else { changed(); render() }
                            }
                        }
                    }
                },
                button(activity, "🎼 صدای آماده", "🎼 Presets") {
                    val presets = PenSoundSynth.Preset.values()
                    AlertDialog.Builder(activity)
                        .setTitle(AppLang.t("صدای آماده", "Preset sounds"))
                        .setItems(presets.map { AppLang.t(it.fa, it.en) }.toTypedArray()) { _, w ->
                            val s = PenSoundSynth.create(activity, presets[w], penId, PenSoundStore.own(activity, penId))
                            if (s != null) { changed(); render(); PenSoundPlayer.playOnce(activity, penId) }
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                        .showStyled()
                }
            ))

            if (eff != null) {
                val buttons = ArrayList<View>()
                buttons.add(button(activity, "▶ پخش آزمایشی", "▶ Preview") { PenSoundPlayer.playOnce(activity, penId) })
                if (own != null) buttons.add(button(activity, "🗑 حذف صدا", "🗑 Remove") {
                    PenSoundStore.remove(activity, penId)
                    changed(); render()
                })
                box.addView(row(activity, *buttons.toTypedArray()))

                if (own != null) {
                    val tools = ArrayList<View>()
                    tools.add(button(activity, "✂ برش صدا", "✂ Trim") {
                        PenSoundTools.showTrim(activity, penId) { changed(); render() }
                    })
                    tools.add(button(activity, "🎛 افکت", "🎛 Effects") {
                        PenSoundTools.showFx(activity, penId) { changed(); render() }
                    })
                    if (own.orig != null) tools.add(button(activity, "↩ بازگردانی اصل", "↩ Restore original") {
                        if (PenSoundStore.revertOriginal(activity, penId)) { changed(); render() }
                        else toast(activity, "فایل اصلی دیگر در دسترس نیست", "The original file is no longer available")
                    })
                    box.addView(row(activity, *tools.toTypedArray()))
                }

                if (own != null) {
                    box.addView(CheckBox(activity).apply {
                        text = AppLang.t("صدای این قلم روشن باشد", "Sound is on for this pen")
                        setTextColor(textColor(activity))
                        isChecked = own.enabled
                        setOnCheckedChangeListener { _, on -> edit { it.copy(enabled = on) } }
                    })
                }

                // ---- صدای جداگانه برای شروع و پایان ضربه
                box.addView(label(activity, AppLang.t(
                    "صدای شروع و پایان ضربه: مثلاً «تق» ملایم هنگام گذاشتن قلم، صدای اصلی هنگام کشیدن و «تیک» هنگام برداشتن.",
                    "Start and end sounds: e.g. a soft “tap” when the pen lands, the main sound while drawing and a “tick” on lift."
                )))
                box.addView(row(activity,
                    button(activity, if (eff.startCue != null) "🔔 صدای شروع ✓" else "➕ صدای شروع",
                        if (eff.startCue != null) "🔔 Start sound ✓" else "➕ Start sound") {
                        pickSlot(activity, penId, PenSoundSlot.START) { changed(); render() }
                    },
                    button(activity, if (eff.endCue != null) "🔕 صدای پایان ✓" else "➕ صدای پایان",
                        if (eff.endCue != null) "🔕 End sound ✓" else "➕ End sound") {
                        pickSlot(activity, penId, PenSoundSlot.END) { changed(); render() }
                    }
                ))
                eff.startCue?.let { c ->
                    seek(activity, box, { AppLang.t("بلندی صدای شروع: $it٪", "Start sound volume: $it%") }, 100, (c.volume * 100).toInt()) { v ->
                        edit { it.copy(startCue = it.startCue?.copy(volume = v / 100f)) }
                    }
                }
                eff.endCue?.let { c ->
                    seek(activity, box, { AppLang.t("بلندی صدای پایان: $it٪", "End sound volume: $it%") }, 100, (c.volume * 100).toInt()) { v ->
                        edit { it.copy(endCue = it.endCue?.copy(volume = v / 100f)) }
                    }
                }
                box.addView(button(activity, "✨ ترکیب آماده: تق + خش‌خش + تیک", "✨ Ready combo: tap + scratch + tick") {
                    val s2 = PenSoundSynth.createCombo(activity, penId, PenSoundStore.own(activity, penId))
                    if (s2 != null) { changed(); render(); PenSoundPlayer.playOnce(activity, penId) }
                })

                // ---- نمونه‌های اضافه (تصادفی)
                box.addView(label(activity, AppLang.t(
                    "نمونه‌های اضافه: هر ضربه یکی از صدای اصلی و نمونه‌ها را برمی‌دارد؛ صدا طبیعی‌تر و کمتر تکراری می‌شود. (${eff.variants.size} از ${PenSoundStore.MAX_VARIANTS})",
                    "Extra samples: each stroke picks one of the main sound and the samples, so it feels more natural. (${eff.variants.size} of ${PenSoundStore.MAX_VARIANTS})"
                )))
                val varBtns = ArrayList<View>()
                varBtns.add(button(activity, "➕ افزودن نمونه", "➕ Add a sample") {
                    pickSlot(activity, penId, PenSoundSlot.VARIANT) { changed(); render() }
                })
                if (eff.variants.isNotEmpty()) varBtns.add(button(activity, "🗑 حذف نمونه…", "🗑 Remove a sample…") {
                    AlertDialog.Builder(activity)
                        .setTitle(AppLang.t("کدام نمونه حذف شود؟", "Remove which sample?"))
                        .setItems(eff.variants.mapIndexed { i, _ -> AppLang.t("نمونهٔ ${i + 1}", "Sample ${i + 1}") }.toTypedArray()) { _, w ->
                            PenSoundStore.removeSlot(activity, penId, PenSoundSlot.VARIANT, w)
                            changed(); render()
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null).showStyled()
                })
                box.addView(row(activity, *varBtns.toTypedArray()))
                if (eff.variants.isNotEmpty()) box.addView(CheckBox(activity).apply {
                    text = AppLang.t("نمونه‌ها به‌ترتیب پخش شوند (نه تصادفی)", "Play the samples in order (not random)")
                    setTextColor(textColor(activity))
                    isChecked = eff.variantOrder
                    setOnCheckedChangeListener { _, on -> edit { it.copy(variantOrder = on) } }
                })
                seek(activity, box, { AppLang.t("تغییر تصادفی زیر و بمی: ±$it٪", "Random pitch variation: ±$it%") }, 30, (eff.pitchJitter * 100).toInt()) { v ->
                    edit { it.copy(pitchJitter = v / 100f) }
                }

                seek(activity, box, { AppLang.t("بلندی صدا: $it٪", "Volume: $it%") }, 100, (eff.volume * 100).toInt()) { v ->
                    edit { it.copy(volume = v / 100f) }
                }

                box.addView(label(activity, AppLang.t("حالت پخش", "Playback mode")))
                val group = RadioGroup(activity).apply { orientation = RadioGroup.VERTICAL }
                for (m in PenSoundMode.values()) {
                    group.addView(RadioButton(activity).apply {
                        id = View.generateViewId()
                        text = modeName(m)
                        setTextColor(textColor(activity))
                        isChecked = eff.mode == m
                        setOnClickListener { edit { it.copy(mode = m) } }
                    })
                }
                box.addView(group)

                seek(activity, box, { AppLang.t("محوشدن در پایان: $it میلی‌ثانیه", "Fade-out: $it ms") }, 1000, eff.fadeOutMs) { v ->
                    edit { it.copy(fadeOutMs = v) }
                }
                if (eff.mode != PenSoundMode.AMBIENT) {
                    box.addView(label(activity, AppLang.t(
                        "پخش دلخواه (۰ = خودکار): مدت به ثانیه و تعداد دفعات در هر بار استفاده از قلم. اگر پر شود، با برداشتن قلم هم قطع نمی‌شود.",
                        "Custom playback (0 = automatic): seconds and number of plays per use of the pen. When set, lifting the pen doesn't cut it."
                    )))
                    val secEdit = EditText(activity).apply {
                        hint = AppLang.t("ثانیه", "Seconds")
                        inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                        setText(if (eff.playSeconds > 0f) eff.playSeconds.toString().removeSuffix(".0") else "")
                        textSize = 13f
                    }
                    val repEdit = EditText(activity).apply {
                        hint = AppLang.t("تعداد پخش", "Number of plays")
                        inputType = android.text.InputType.TYPE_CLASS_NUMBER
                        setText(if (eff.repeatCount > 0) eff.repeatCount.toString() else "")
                        textSize = 13f
                    }
                    secEdit.addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                        override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                        override fun afterTextChanged(e: android.text.Editable?) {
                            val v = latinDigits(e?.toString() ?: "").toFloatOrNull() ?: 0f
                            edit { it.copy(playSeconds = v.coerceIn(0f, 600f)) }
                        }
                    })
                    repEdit.addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                        override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                        override fun afterTextChanged(e: android.text.Editable?) {
                            val v = latinDigits(e?.toString() ?: "").toIntOrNull() ?: 0
                            edit { it.copy(repeatCount = v.coerceIn(0, 100)) }
                        }
                    })
                    box.addView(row(activity, secEdit, repEdit))
                }
                seek(activity, box, { AppLang.t("سرعت پخش: ${it + 50}٪", "Speed: ${it + 50}%") }, 150, (eff.rate * 100).toInt() - 50) { v ->
                    edit { it.copy(rate = (v + 50) / 100f) }
                }
                box.addView(CheckBox(activity).apply {
                    text = AppLang.t("بلندی صدا با سرعت کشیدن قلم تغییر کند", "Volume follows the drawing speed")
                    setTextColor(textColor(activity))
                    isChecked = eff.speedReactive
                    setOnCheckedChangeListener { _, on -> edit { it.copy(speedReactive = on) } }
                })
                box.addView(CheckBox(activity).apply {
                    text = AppLang.t("بلندی صدا با فشار قلم تغییر کند", "Volume follows the pen pressure")
                    setTextColor(textColor(activity))
                    isChecked = eff.pressureReactive
                    setOnCheckedChangeListener { _, on -> edit { it.copy(pressureReactive = on) } }
                })
            }

            if (!isDefault) {
                if (own != null) box.addView(button(activity, "🌐 همین صدا برای همهٔ قلم‌ها (پیش‌فرض)", "🌐 Use this sound for all pens (default)") {
                    PenSoundStore.copy(activity, penId, PenSoundStore.DEFAULT_ID)
                    toast(activity, "حالا قلم‌هایی که صدای خودشان را ندارند، این صدا را می‌گیرند", "Pens without their own sound now use this one")
                    changed(); render()
                })
                val others = PenSoundStore.all(activity).filter { it.penId != penId && it.penId != PenSoundStore.DEFAULT_ID }
                if (others.isNotEmpty()) box.addView(button(activity, "📋 کپی صدا از قلم دیگر…", "📋 Copy a sound from another pen…") {
                    AlertDialog.Builder(activity)
                        .setTitle(AppLang.t("کپی صدا از…", "Copy sound from…"))
                        .setItems(others.map { "${penTitle(it.penId)} — ${it.label}" }.toTypedArray()) { _, w ->
                            PenSoundStore.copy(activity, others[w].penId, penId)
                            changed(); render()
                        }
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                        .showStyled()
                })
            }
        }

        render()

        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("🔊 صدای قلم: $title", "🔊 Pen sound: $title"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("تأیید", "OK"), null)
            .showStyled()
            .setOnDismissListener { PenSoundPlayer.stopAll() }
    }

    // ------------------------------------------------------------ تنظیمات کلی

    fun showSettings(activity: AppCompatActivity) {
        var st = PenSoundStore.settings(activity)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 16), dp(activity, 8), dp(activity, 16), dp(activity, 4))
        }
        fun check(fa: String, en: String, value: Boolean, onChange: (Boolean) -> Unit) = CheckBox(activity).apply {
            text = AppLang.t(fa, en)
            setTextColor(textColor(activity))
            isChecked = value
            setOnCheckedChangeListener { _, on -> onChange(on) }
        }
        box.addView(check("صدای قلم‌ها روشن باشد", "Pen sounds are on", st.enabled) {
            st = st.copy(enabled = it); PenSoundStore.saveSettings(activity, st)
            if (!it) PenSoundPlayer.stopAll()
        })
        seek(activity, box, { AppLang.t("بلندی کلی: $it٪", "Master volume: $it%") }, 100, (st.volume * 100).toInt()) { v ->
            st = st.copy(volume = v / 100f); PenSoundStore.saveSettings(activity, st)
        }
        box.addView(check("صدای زمینه («تا وقتی قلم هست») کار کند", "Ambient sound (“while the pen is present”) is on", st.ambient) {
            st = st.copy(ambient = it); PenSoundStore.saveSettings(activity, st)
        })
        box.addView(check("صدا در خروجی ویدیو (MP4) هم باشد", "Include sound in MP4 video exports", st.inVideo) {
            st = st.copy(inVideo = it); PenSoundStore.saveSettings(activity, st)
        })
        box.addView(check(
            "هنگام فرستادن قلم/طراحی به ویرایشگر اصلی صدا پخش شود",
            "Play the sound when a pen/design is sent to the main editor", st.inEditor
        ) { st = st.copy(inEditor = it); PenSoundStore.saveSettings(activity, st) })
        box.addView(label(activity, AppLang.t(
            "خروجی‌های ثابت (PNG، PDF…) و GIF/WebP صدا ندارند. برای آن‌ها در «ذخیره متحرک» گزینهٔ «فقط صدا» هست. در ویدیو، صدای زمینه از اولین حضور قلم تا پایان می‌ماند.",
            "Static outputs (PNG, PDF…) and GIF/WebP can't carry sound. Use “Sound only” in “Save animated” for those."
        )))
        box.addView(button(activity, "↺ دوباره بپرس برای خروجی GIF/WebP", "↺ Ask again for GIF/WebP exports") {
            PenSoundStore.setAnimSoundChoice(activity, -1)
            toast(activity, "برای خروجی GIF/WebP دوباره پرسیده می‌شود", "You'll be asked again for GIF/WebP exports")
        })
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات صدای قلم‌ها", "Pen sound settings"))
            .setView(ScrollView(activity).apply { addView(box) })
            .setPositiveButton(AppLang.t("تأیید", "OK"), null)
            .showStyled()
    }

    // ------------------------------------------------------------ فهرست همهٔ قلم‌ها

    /**
     * @param currentPenId قلم فعلی بوم (برای دکمهٔ میان‌بر)؛ اختیاری.
     * @param onChanged بعد از هر تغییر صدا زده می‌شود.
     */
    fun showManager(activity: AppCompatActivity, currentPenId: String? = null, onChanged: () -> Unit = {}) {
        var query = ""
        var onlyWithSound = false
        var shown: List<DesignPen> = emptyList()

        val count = label(activity, "")
        val search = EditText(activity).apply {
            hint = AppLang.t("جستجوی قلم…", "Search pens…")
            setSingleLine()
            textSize = 13f
        }
        val only = CheckBox(activity).apply {
            text = AppLang.t("فقط قلم‌های دارای صدا", "Only pens with a sound")
            setTextColor(textColor(activity))
        }
        val list = ListView(activity)

        fun statusOf(p: DesignPen): String {
            val own = PenSoundStore.own(activity, p.id)
            if (own != null) {
                return if (own.enabled) "🔊 ${own.label} · ${modeName(own.mode)}"
                else "🔇 ${own.label} (" + AppLang.t("خاموش", "off") + ")"
            }
            val def = PenSoundStore.own(activity, PenSoundStore.DEFAULT_ID)
            return if (def != null && def.enabled) "↳ " + AppLang.t("پیش‌فرض: ", "Default: ") + def.label
            else AppLang.t("بدون صدا", "No sound")
        }

        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(position: Int) = shown[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val p = shown[position]
                val v = (convertView as? LinearLayout) ?: LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(activity, 10), dp(activity, 8), dp(activity, 10), dp(activity, 8))
                    addView(TextView(activity).apply { textSize = 14f; setTextColor(textColor(activity)) })
                    addView(TextView(activity).apply { textSize = 11f; setTextColor(subColor(activity)) })
                }
                (v.getChildAt(0) as TextView).text = p.title
                (v.getChildAt(1) as TextView).text = statusOf(p)
                return v
            }
        }
        list.adapter = adapter

        fun refresh() {
            val q = query.trim().lowercase(Locale.ROOT)
            shown = FreeDesignPens.all.filter { p ->
                (q.isEmpty() || p.title.lowercase(Locale.ROOT).contains(q) || p.id.lowercase(Locale.ROOT).contains(q)) &&
                    (!onlyWithSound || PenSoundStore.hasOwn(activity, p.id))
            }
            val withSound = FreeDesignPens.all.count { PenSoundStore.hasOwn(activity, it.id) }
            count.text = AppLang.t(
                "${shown.size} قلم نمایش داده می‌شود · $withSound قلم صدای مخصوص دارند",
                "${shown.size} pens shown · $withSound pens have their own sound"
            )
            adapter.notifyDataSetChanged()
        }

        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { query = e?.toString() ?: ""; refresh() }
        })
        only.setOnCheckedChangeListener { _, on -> onlyWithSound = on; refresh() }
        list.setOnItemClickListener { _, _, pos, _ ->
            val p = shown[pos]
            showForPen(activity, p.id, p.title) { refresh(); onChanged() }
        }

        val top = ArrayList<View>()
        top.add(button(activity, "⚙ تنظیمات کلی", "⚙ Settings") { showSettings(activity) })
        top.add(button(activity, "⏯ قطع/ادامهٔ زمینه", "⏯ Pause/resume ambient") { toggleAmbient(activity) })
        top.add(button(activity, "🌐 صدای همهٔ قلم‌ها", "🌐 All pens") {
            showForPen(activity, PenSoundStore.DEFAULT_ID) { refresh(); onChanged() }
        })
        top.add(button(activity, "📦 بسته‌های صدا", "📦 Packs") {
            PenSoundTools.showPacks(activity) { refresh(); onChanged() }
        })
        val topRow = row(activity, *top.toTypedArray())

        val cur = currentPenId?.let { id -> FreeDesignPens.all.firstOrNull { it.id == id } }
        val curBtn = if (cur != null) button(activity, "✏ قلم فعلی: ${cur.title}", "✏ Current pen: ${cur.title}") {
            showForPen(activity, cur.id, cur.title) { refresh(); onChanged() }
        } else null

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 12), dp(activity, 8), dp(activity, 12), dp(activity, 4))
            addView(topRow, LinearLayout.LayoutParams(-1, -2))
            if (curBtn != null) addView(curBtn, LinearLayout.LayoutParams(-1, -2))
            addView(search, LinearLayout.LayoutParams(-1, -2))
            addView(only, LinearLayout.LayoutParams(-1, -2))
            addView(count, LinearLayout.LayoutParams(-1, -2))
            addView(list, LinearLayout.LayoutParams(-1, (activity.resources.displayMetrics.heightPixels * 0.42f).toInt()))
        }

        // قلم‌هایی که بعداً به کاتالوگ اضافه یا از آن حذف می‌شوند و تغییر صداها، فهرست را خودکار تازه می‌کنند
        val catalogListener: () -> Unit = {
            activity.runOnUiThread { if (!activity.isFinishing && !activity.isDestroyed) refresh() }
        }
        FreeDesignPens.addCatalogListener(catalogListener)
        PenSoundStore.addListener(catalogListener)

        val dlg = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("🔊 صدای قلم‌ها", "🔊 Pen sounds"))
            .setView(root)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("حذف همهٔ صداها", "Remove all sounds")) { _, _ ->
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("حذف همهٔ صداها؟", "Remove all sounds?"))
                    .setMessage(AppLang.t("صدای همهٔ قلم‌ها (و صدای پیش‌فرض) پاک می‌شود.", "The sounds of all pens (and the default) will be deleted."))
                    .setPositiveButton(AppLang.t("حذف", "Remove")) { _, _ ->
                        PenSoundStore.removeAll(activity); onChanged()
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
            .create()
        dlg.setOnDismissListener {
            FreeDesignPens.removeCatalogListener(catalogListener)
            PenSoundStore.removeListener(catalogListener)
            PenSoundPlayer.stopAll()
        }
        refresh()
        dlg.showStyled()
    }
}
