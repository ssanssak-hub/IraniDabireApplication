package com.example.persianfontkeyboard.translate

import android.content.Context
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AudioFxLibrary
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import com.example.persianfontkeyboard.mediatext.DubDuck
import com.example.persianfontkeyboard.mediatext.DubExport
import com.example.persianfontkeyboard.mediatext.TLine
import com.example.persianfontkeyboard.mediatext.VideoRef
import com.example.persianfontkeyboard.showStyled
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** «پنل صداها»: لیست گوینده‌های مرد و زنِ فیلم، با صدا و افکت هر گوینده و پیش‌شنوایی. */
object CastPanel {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density + 0.5f).toInt()

    fun show(
        act: AppCompatActivity,
        roster: CastRoster,
        lang: String,
        onChanged: () -> Unit,
        extra: List<Pair<String, () -> Unit>> = emptyList(),
        continueLabel: String? = null,
        onContinue: (() -> Unit)? = null
    ) {
        DubDuck.smart = CastSettings.smartDuck(act)
        val helper = AudioHelper(act.applicationContext)
        val planner = CastPlanner(act)
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 14), dp(act, 8), dp(act, 14), dp(act, 8))
        }
        val lp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(act, 4) } }
        fun tv(t: String, size: Float = 12.5f) = TextView(act).apply { text = t; textSize = size; layoutParams = lp() }
        fun btn(t: String, f: () -> Unit) = Button(act).apply { text = t; isAllCaps = false; textSize = 12f; setOnClickListener { f() } }
        lateinit var dlg: AlertDialog
        fun reopen() {
            try { dlg.dismiss() } catch (_: Throwable) { }
            show(act, roster, lang, onChanged, extra, continueLabel, onContinue)
        }
        fun changed() { onChanged(); reopen() }

        val members = roster.snapshot()
        box.addView(tv(AppLang.t(
            "صداهای فیلم تحلیل شده: برای همهٔ مردها مدل گفتار مردانه و برای همهٔ زنان مدل زنانه به کار می‌رود؛ هر گوینده افکتِ نزدیک به صدای خودش را دارد. هر چیز را دستی هم می‌شود عوض کرد.",
            "The movie's voices were analysed: all men use the male speech model, all women the female one; each speaker gets the effect closest to their own voice. You can change anything by hand."
        ), 11.5f))
        if (members.isEmpty()) box.addView(tv(AppLang.t("هنوز گوینده‌ای شناخته نشده است.", "No speaker has been detected yet.")))

        for (m in members) {
            val card = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6))
                setBackgroundColor(0x14808080)
                layoutParams = lp().apply { topMargin = dp(act, 10) }
            }
            val g = CastGender.icon(m.gender)
            card.addView(tv("$g ${m.displayName()}  ·  ${m.seconds.roundToInt()} s  ·  F0≈${m.f0.roundToInt()} Hz", 13f))
            val gender = if (m.gender == CastGender.UNKNOWN) CastGender.FEMALE else m.gender
            val voice = planner.voiceOf(m, lang)
            val fxShown = if (m.fx == CastFx.AUTO) {
                AudioFxLibrary.attach(act)
                val id = CastVoices.fxFor(act, m, voice, lang, gender)
                AppLang.t("خودکار: ", "Auto: ") + AudioFxLibrary.byId(id).title
            } else AudioFxLibrary.byId(m.fx).title
            val r1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            r1.addView(btn("$g ${CastGender.label(m.gender)}") {
                m.gender = when (m.gender) { CastGender.MALE -> CastGender.FEMALE; CastGender.FEMALE -> CastGender.UNKNOWN; else -> CastGender.MALE }
                m.genderLocked = true; m.voice = ""; m.autoFx = null
                changed()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            r1.addView(btn("✏ " + AppLang.t("نام", "Name")) {
                val et = EditText(act).apply { setText(m.displayName()); setSingleLine(true) }
                AlertDialog.Builder(act).setTitle(AppLang.t("نام گوینده", "Speaker name")).setView(et)
                    .setPositiveButton(AppLang.t("تأیید", "OK")) { _, _ -> m.name = et.text.toString().trim(); m.named = m.name.isNotEmpty(); changed() }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(r1)
            val r2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            r2.addView(btn("🗣 " + (if (m.voice.isBlank()) AppLang.t("صدا: خودکار", "Voice: auto") else m.voice.substringAfter(':'))) { pickVoice(act, m, lang) { changed() } },
                LinearLayout.LayoutParams(0, -2, 1f))
            r2.addView(btn("🎚 $fxShown") { pickFx(act, m) { changed() } }, LinearLayout.LayoutParams(0, -2, 1f))
            card.addView(r2)
            val r3 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            r3.addView(btn("▶ " + AppLang.t("پیش‌شنوایی", "Preview")) {
                val text = if (lang == "fa") "سلام، این صدای این گوینده در دوبله است." else "Hello, this is how this speaker sounds in the dub."
                helper.speakPlan(planner.plan(text, lang, m), { msg -> Toast.makeText(act, msg, Toast.LENGTH_LONG).show() }, false, null)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            r3.addView(btn("🔀 " + AppLang.t("ادغام", "Merge")) {
                val others = members.filter { it !== m }
                if (others.isNotEmpty()) {
                    AlertDialog.Builder(act).setTitle(AppLang.t("ادغام با کدام گوینده؟", "Merge into which speaker?"))
                        .setItems(others.map { CastGender.icon(it.gender) + " " + it.displayName() }.toTypedArray()) { _, w -> roster.merge(m.id, others[w].id); changed() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
            r3.addView(btn("🗑") { roster.remove(m.id); changed() }, LinearLayout.LayoutParams(-2, -2))
            card.addView(r3)
            box.addView(card)
        }

        box.addView(btn("🎚 " + AppLang.t("اندازه‌گیری صدای موتور و انتخاب دوبارهٔ افکت‌ها", "Measure the engine voice and re-pick effects")) {
            CastVoices.calibrateAll(act, roster, lang) { Toast.makeText(act, AppLang.t("انجام شد", "Done"), Toast.LENGTH_SHORT).show(); changed() }
        }.also { it.layoutParams = lp().apply { topMargin = dp(act, 12) } })
        box.addView(btn("⚙ " + AppLang.t("تنظیمات پنل صداها", "Voices panel settings")) { settings(act) { changed() } }.also { it.layoutParams = lp() })
        for ((label, f) in extra) box.addView(btn(label) { try { dlg.dismiss() } catch (_: Throwable) { }; f() }.also { it.layoutParams = lp() })

        val b = AlertDialog.Builder(act)
            .setTitle("🎭 " + AppLang.t("پنل صداهای مرد و زن", "Male and female voices panel"))
            .setView(ScrollView(act).apply { addView(box) })
            .setNegativeButton(AppLang.t("بستن", "Close")) { _, _ -> onChanged() }
        if (continueLabel != null && onContinue != null) b.setPositiveButton(continueLabel) { _, _ -> onContinue() }
        dlg = b.showStyled()
        dlg.setOnDismissListener { try { helper.release() } catch (_: Throwable) { } }
    }

    private fun pickVoice(act: AppCompatActivity, m: CastMember, lang: String, done: () -> Unit) {
        val items = ArrayList<String>()
        val vals = ArrayList<String>()
        items.add(AppLang.t("⚙ خودکار (بر پایهٔ جنسیت)", "⚙ Automatic (by gender)")); vals.add("")
        if (SpeechSettings.backend(act) == SpeechSettings.BACKEND_EDGE) {
            for ((id, title) in CastVoices.edgeChoices(lang)) { items.add(title); vals.add("edge:$id") }
        }
        items.add(AppLang.t("✏ نوشتن نام صدا یا گوینده…", "✏ Type a voice / speaker name…")); vals.add("custom")
        AlertDialog.Builder(act).setTitle(AppLang.t("صدای این گوینده", "This speaker's voice"))
            .setItems(items.toTypedArray()) { _, w ->
                if (w != items.size - 1) { m.voice = vals[w]; m.autoFx = null; done() }
                else {
                    val et = EditText(act).apply { setSingleLine(true) }
                    AlertDialog.Builder(act).setTitle(AppLang.t("نام صدا (موتور فعلی)", "Voice name (current engine)")).setView(et)
                        .setPositiveButton(AppLang.t("تأیید", "OK")) { _, _ ->
                            val n = et.text.toString().trim()
                            m.voice = if (n.isEmpty()) "" else CastVoices.prefixFor(SpeechSettings.backend(act)) + n
                            m.autoFx = null; done()
                        }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
                }
            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun pickFx(act: AppCompatActivity, m: CastMember, done: () -> Unit) {
        AudioFxLibrary.attach(act)
        val fx = AudioFxLibrary.all.filter { it.id != "none" }
        val items = listOf(AppLang.t("🤖 خودکار (نزدیک‌ترین به صدای بازیگر)", "🤖 Automatic (closest to the actor)"), AppLang.t("بدون افکت", "No effect")) + fx.map { it.title }
        AlertDialog.Builder(act).setTitle(AppLang.t("افکت صدا", "Voice effect"))
            .setItems(items.toTypedArray()) { _, w ->
                m.fx = when (w) { 0 -> CastFx.AUTO; 1 -> CastFx.NONE; else -> fx[w - 2].id }
                m.autoFx = null; done()
            }.setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    private fun settings(act: AppCompatActivity, done: () -> Unit) {
        val labels = arrayOf(
            AppLang.t("تشخیص گوینده (مرد/زن) فعال باشد", "Speaker (male/female) detection on"),
            AppLang.t("بلافاصله پس از دانلود فیلم، صداها تحلیل شوند", "Analyse voices right after a movie downloads"),
            AppLang.t("شروع دوبله را به آغاز واقعی گفتار بچسان (لب‌سینک)", "Snap dub start to the real speech onset (lip sync)"),
            AppLang.t("افکت هر گوینده را خودکار بیاب", "Pick each speaker's effect automatically"),
            AppLang.t("کاهش هوشمند صدای اصلی: فقط صدای گفتار پایین بیاید، ماشین و پرنده بماند (در حالت «صدای اصلی + دوبله»)", "Smart ducking: lower only the dialogue band so cars and birds stay (in 'original + dub' mode)")
        )
        val checked = booleanArrayOf(
            CastSettings.enabled(act), CastSettings.onDownload(act), CastSettings.snapOnset(act),
            CastSettings.autoFx(act), CastSettings.smartDuck(act)
        )
        AlertDialog.Builder(act).setTitle(AppLang.t("تنظیمات", "Settings"))
            .setMultiChoiceItems(labels, checked) { _, i, v -> checked[i] = v }
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                CastSettings.setEnabled(act, checked[0]); CastSettings.setOnDownload(act, checked[1])
                CastSettings.setSnapOnset(act, checked[2]); CastSettings.setAutoFx(act, checked[3])
                CastSettings.setSmartDuck(act, checked[4])
                val pol = arrayOf(
                    AppLang.t("صدای عمومی موتور گفتار", "General speech-engine voice"),
                    AppLang.t("همان گویندهٔ قبلی", "Same as the previous speaker"),
                    AppLang.t("همیشه زن", "Always female"), AppLang.t("همیشه مرد", "Always male")
                )
                AlertDialog.Builder(act).setTitle(AppLang.t("اگر جنسیت گوینده معلوم نشد؟", "If the speaker's gender is unknown?"))
                    .setSingleChoiceItems(pol, CastSettings.unknownPolicy(act)) { d, w -> CastSettings.setUnknownPolicy(act, w); d.dismiss(); done() }
                    .showStyled()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    /** پیش از ساخت دوبلهٔ استودیو: تحلیل صداها (اگر ذخیره نشده)، نمایش پنل، سپس ادامه. */
    fun beforeDub(act: AppCompatActivity, video: VideoRef?, durationMs: Long, cues: List<TLine>, lang: String, onReady: (CastRoster?) -> Unit) {
        val app = act.applicationContext
        DubDuck.smart = CastSettings.smartDuck(app)
        if (!CastSettings.enabled(app) || video == null) { onReady(null); return }
        val key = CastStore.keyOfPath(video.ref)
        fun open(r: CastRoster) {
            CastVoices.calibrateAll(act, r, lang) {
                show(act, r, lang, { CastStore.save(app, key, r) },
                    listOf(AppLang.t("🔄 تحلیل دوباره از روی فایل", "🔄 Re-analyse from the file") to { CastStore.delete(app, key); beforeDub(act, video, durationMs, cues, lang, onReady) }),
                    AppLang.t("✅ ادامه ← ساخت دوبله", "✅ Continue → build the dub")) { CastStore.save(app, key, r); onReady(r) }
            }
        }
        val cached = CastStore.load(app, key)
        if (cached != null && !cached.isEmpty()) { open(cached); return }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("تشخیص صداهای مرد و زن", "Detect male and female voices"))
            .setMessage(AppLang.t("صدای فیلم تحلیل می‌شود تا برای هر مرد و زن صدا و افکت مناسب انتخاب شود (چند دقیقه، یک‌بار).", "The movie audio is analysed so each man and woman gets a fitting voice and effect (a few minutes, once)."))
            .setPositiveButton(AppLang.t("تحلیل و ادامه", "Analyse and continue")) { _, _ ->
                val cancel = AtomicBoolean(false)
                val pd = DubExport.progressDialog(act, AppLang.t("تحلیل صداها", "Analysing voices")) { cancel.set(true) }
                Thread {
                    val r = CastAnalyzer.analyzeFile(app, video.ref, durationMs / 1000.0, { p ->
                        act.runOnUiThread { pd.update(p, AppLang.t("$p٪ انجام‌شده", "$p% done")) }
                    }, { cancel.get() })
                    act.runOnUiThread {
                        pd.close()
                        if (r == null || r.isEmpty()) {
                            if (!cancel.get()) {
                                Toast.makeText(act, AppLang.t("گوینده‌ای پیدا نشد؛ با صدای عمومی دوبله ساخته می‌شود.", "No speaker found; the dub uses the general voice."), Toast.LENGTH_LONG).show()
                                onReady(null)
                            }
                        } else { CastStore.save(app, key, r); open(r) }
                    }
                }.start()
            }
            .setNeutralButton(AppLang.t("بدون تشخیص صدا", "Skip detection")) { _, _ -> onReady(null) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }
}
