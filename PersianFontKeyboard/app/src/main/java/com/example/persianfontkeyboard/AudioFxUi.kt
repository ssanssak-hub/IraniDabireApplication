package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlin.math.max
import kotlin.math.pow

/**
 * رابط مشترک «افکت صدا» برای دو جا:
 *  ۱) «تنظیم آهنگ ← افکت صدا»
 *  ۲) «فرهنگ واژگان ← موتور گفتار ← افکت صدا»
 *
 * هر دو از [AudioFxLibrary] می‌خوانند؛ بنابراین افکتی که در یکی ساخته یا حذف شود
 * خودکار در دیگری هم هست (همگام).
 */
object AudioFxUi {

    private fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()

    /**
     * فهرست افکت‌ها (دسته‌بندی‌شده) به‌همراه «افزودن افکت جدید» و «حذف افکت‌های من».
     * [onPick] با افکت انتخاب‌شده (یا افکت تازه‌ساخته) صدا زده می‌شود؛
     * [onDeleted] با شناسهٔ افکت حذف‌شده.
     */
    fun pick(ctx: Context, currentId: String, onPick: (AudioFx) -> Unit, onDeleted: (String) -> Unit = {}) {
        AudioFxLibrary.attach(ctx)
        val all = AudioFxLibrary.all
        val labels = ArrayList<String>()
        var lastCat = "#"
        for (f in all) {
            labels.add((if (f.category != lastCat && f.category.isNotEmpty()) "【${f.category}】  " else "") + f.title)
            if (f.category.isNotEmpty()) lastCat = f.category
        }
        val addIdx = labels.size
        labels.add(AppLang.t("➕ افزودن افکت جدید…", "➕ Add a new effect…"))
        val hasCustom = AudioFxLibrary.customEffects.isNotEmpty()
        val delIdx = if (hasCustom) labels.size else -1
        if (hasCustom) labels.add(AppLang.t("🗑 حذف افکتی که ساخته‌ام…", "🗑 Delete an effect I made…"))
        val current = all.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
        AlertDialog.Builder(ctx)
            .setTitle(AppLang.t("انتخاب افکت", "Choose effect"))
            .setSingleChoiceItems(labels.toTypedArray(), current) { d, which ->
                d.dismiss()
                when {
                    which == addIdx -> showCreate(ctx, onPick)
                    which == delIdx -> showDelete(ctx) { id ->
                        onDeleted(id)
                        pick(ctx, if (id == currentId) "none" else currentId, onPick, onDeleted)
                    }
                    which in all.indices -> onPick(all[which])
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    /** از کاربر یک نام می‌گیرد (برای «ذخیرهٔ تنظیمات فعلی به‌عنوان افکت»). */
    fun askName(ctx: Context, onName: (String) -> Unit) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 20), dp(ctx, 8), dp(ctx, 20), 0)
        }
        val name = EditText(ctx).apply {
            hint = AppLang.t("نام افکت", "Effect name")
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        box.addView(name)
        AlertDialog.Builder(ctx)
            .setTitle(AppLang.t("ذخیره به‌عنوان افکت", "Save as an effect"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val t = name.text.toString().trim()
                if (t.isEmpty()) toast(ctx, AppLang.t("نام افکت را بنویس.", "Write a name for the effect."))
                else onName(t)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    /** پنجرهٔ ساخت افکت تازه. پس از ذخیره، [onCreated] با افکت جدید صدا زده می‌شود. */
    fun showCreate(ctx: Context, onCreated: (AudioFx) -> Unit) {
        AudioFxLibrary.attach(ctx)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 18), dp(ctx, 8), dp(ctx, 18), dp(ctx, 4))
        }

        fun lab(t: String): TextView = TextView(ctx).apply {
            text = t
            textSize = 13f
            setPadding(0, dp(ctx, 10), 0, dp(ctx, 2))
        }

        fun seek(maxV: Int, init: Int, label: TextView, fmt: (Int) -> String): SeekBar {
            label.text = fmt(init)
            return SeekBar(ctx).apply {
                max = maxV
                progress = init
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { label.text = fmt(p) }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }
        }

        val name = EditText(ctx).apply {
            hint = AppLang.t("نام افکت", "Effect name")
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        box.addView(lab(AppLang.t("نام افکت", "Effect name")))
        box.addView(name)

        val bases = AudioFxLibrary.all
        val baseSp = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, bases.map { it.title })
        }
        box.addView(lab(AppLang.t("بر پایهٔ این افکت", "Based on this effect")))
        box.addView(baseSp)

        val pitchLab = lab("")
        val pitchSeek = seek(24, 12, pitchLab) { AppLang.t("گام: ", "Pitch: ") + (it - 12) + AppLang.t(" نیم‌پرده", " semitones") }
        box.addView(pitchLab); box.addView(pitchSeek)

        val speedLab = lab("")
        val speedSeek = seek(150, 50, speedLab) { AppLang.t("سرعت (بدون تغییر گام): ", "Speed (pitch unchanged): ") + (50 + it) + "%" }
        box.addView(speedLab); box.addView(speedSeek)

        val bassLab = lab("")
        val bassSeek = seek(100, 0, bassLab) { AppLang.t("بیس: ", "Bass: ") + it + "%" }
        box.addView(bassLab); box.addView(bassSeek)

        val virtLab = lab("")
        val virtSeek = seek(100, 0, virtLab) { AppLang.t("فضای استریو: ", "Stereo space: ") + it + "%" }
        box.addView(virtLab); box.addView(virtSeek)

        box.addView(lab(AppLang.t("ریورب (پژواک فضا)", "Reverb (room echo)")))
        val revSp = Spinner(ctx).apply {
            adapter = ArrayAdapter(ctx, android.R.layout.simple_spinner_dropdown_item, AudioFxLibrary.reverbNames)
        }
        box.addView(revSp)

        box.addView(lab(AppLang.t("فیلتر FFmpeg دلخواه (اختیاری، برای پیشرفته‌ها)", "Custom FFmpeg filter (optional, advanced)")))
        val adv = EditText(ctx).apply {
            hint = "aecho=0.8:0.9:500:0.3"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        box.addView(adv)

        val scroll = ScrollView(ctx)
        scroll.addView(box)

        val dlg = AlertDialog.Builder(ctx)
            .setTitle(AppLang.t("افزودن افکت جدید", "Add a new effect"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dlg.showPersian()
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { btn ->
            val title = name.text.toString().trim()
            if (title.isEmpty()) {
                toast(ctx, AppLang.t("نام افکت را بنویس.", "Write a name for the effect."))
                return@setOnClickListener
            }
            val base = bases[baseSp.selectedItemPosition.coerceIn(0, bases.size - 1)]
            val semis = pitchSeek.progress - 12
            val tempo = (50 + speedSeek.progress) / 100.0
            val bass = bassSeek.progress * 10
            val virt = virtSeek.progress * 10
            val rev = revSp.selectedItemPosition.coerceIn(0, 6)
            val extra = adv.text.toString().trim()

            fun finish() {
                val chain = AudioFxLibrary.buildChain(base, semis, tempo, bass, virt, rev, extra)
                val fx = AudioFxLibrary.makeCustom(
                    title = title,
                    pitch = (base.pitch * 2.0.pow(semis / 12.0)).toFloat(),
                    speed = (base.speed * tempo).toFloat(),
                    bass = max(base.bass, bass),
                    virt = max(base.virt, virt),
                    reverb = if (rev > 0) rev else base.reverb,
                    eq = base.eq,
                    ff = chain
                )
                AudioFxLibrary.addCustom(ctx, fx)
                dlg.dismiss()
                toast(
                    ctx,
                    AppLang.t(
                        "افکت «$title» ساخته شد و در «تنظیم آهنگ» و «موتور گفتار» هر دو هست.",
                        "The effect “$title” was created and is available in both the audio studio and the speech engine."
                    )
                )
                onCreated(fx)
            }

            if (extra.isEmpty()) {
                finish()
            } else {
                btn.isEnabled = false
                validateChain(extra) { ok ->
                    btn.isEnabled = true
                    if (ok) finish()
                    else toast(ctx, AppLang.t("فیلتر FFmpeg نامعتبر است.", "The FFmpeg filter is not valid."))
                }
            }
        }
    }

    /** پنجرهٔ حذف افکت‌های ساخته‌شدهٔ کاربر (از هر دو بخش حذف می‌شود). */
    fun showDelete(ctx: Context, onDeleted: (String) -> Unit) {
        AudioFxLibrary.attach(ctx)
        val list = AudioFxLibrary.customEffects
        if (list.isEmpty()) {
            toast(ctx, AppLang.t("افکتی که ساخته باشی وجود ندارد.", "You haven't made any effect yet."))
            return
        }
        AlertDialog.Builder(ctx)
            .setTitle(AppLang.t("حذف افکت", "Delete effect"))
            .setItems(list.map { it.title }.toTypedArray()) { _, i ->
                val f = list[i]
                AlertDialog.Builder(ctx)
                    .setMessage(
                        AppLang.t(
                            "افکت «${f.title}» از «تنظیم آهنگ» و «موتور گفتار» حذف شود؟",
                            "Delete the effect “${f.title}” from both the audio studio and the speech engine?"
                        )
                    )
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                        AudioFxLibrary.removeCustom(ctx, f.id)
                        onDeleted(f.id)
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showPersian()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    /** زنجیرهٔ فیلتر را روی یک صدای آزمایشی کوتاه اجرا می‌کند تا معلوم شود معتبر است. */
    private fun validateChain(chain: String, cb: (Boolean) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val ok = try {
                val q = "'" + chain.replace("'", "'\\''") + "'"
                val s = FFmpegKit.execute("-y -f lavfi -i anullsrc=r=44100:cl=stereo -t 0.2 -af $q -f null -")
                ReturnCode.isSuccess(s.returnCode)
            } catch (_: Throwable) {
                false
            }
            main.post { cb(ok) }
        }.start()
    }

    private fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()
}
