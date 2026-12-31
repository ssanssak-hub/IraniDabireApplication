package com.example.persianfontkeyboard.glyphrender

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Context
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.handwriting.HandwritingRender
import com.example.persianfontkeyboard.handwriting.HandwritingShape
import com.example.persianfontkeyboard.handwriting.HandwritingView
import kotlinx.coroutines.launch

/** حرف‌های یک خط برای تمرین، کالیبره و برگهٔ PDF. */
object GlyphLetters {
    private const val LATIN = "abcdefghijklmnopqrstuvwxyz"
    private const val PA = "ابپتثجچحخدذرزژسشصضطظعغفقکگلمنوهی"

    fun of(script: RenderScript): List<String> {
        val a = script.ancient
        if (a != null) return ScriptConverter.alphabet(a).filter { it.show == null }.map { it.text }.distinct().take(200)
        return if (script.isLatin) LATIN.map { it.toString() } else PA.map { it.toString() }
    }
}

private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

private fun frameBg(c: Context) = GradientDrawable().apply {
    setColor(ThemeManager.themeColor(c, R.attr.appSurface))
    cornerRadius = dp(c, 12).toFloat()
    setStroke(dp(c, 1), ThemeManager.themeColor(c, R.attr.appSecondaryText))
}

// ───────────────────────── ۱) کالیبره ─────────────────────────

object CalibrationUi {
    private const val ROUNDS = 6

    /**
     * ۶ حرف تصادفی می‌کشید؛ هر نقاشی هم با حرف درست (نمونهٔ «شبیه») و هم با حرفی دیگر (نمونهٔ «متفاوت»)
     * سنجیده می‌شود و مرز «شبیه/متفاوت» برای دست و دوربین شما ساخته می‌شود.
     */
    fun show(act: AppCompatActivity, script: RenderScript) {
        val pool = GlyphLetters.of(script)
        if (pool.size < 4) {
            Toast.makeText(act, AppLang.t("برای کالیبره دست‌کم ۴ حرف لازم است.", "Calibration needs at least 4 letters."), Toast.LENGTH_LONG).show()
            return
        }
        val order = pool.shuffled().take(ROUNDS)
        val pos = ArrayList<Float>()
        val neg = ArrayList<Float>()
        var idx = 0
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 4)) }
        val info = TextView(act).apply { textSize = 13f; setTextColor(ThemeManager.themeColor(act, R.attr.appText)) }
        col.addView(info)
        val cv = PracticeCanvas(act).apply { background = frameBg(act) }
        col.addView(cv, LinearLayout.LayoutParams(-1, dp(act, 210)).apply { topMargin = dp(act, 6) })
        val msg = TextView(act).apply { textSize = 12.5f; setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText)) }
        col.addView(msg)
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(row)
        val cur = ThemeManager.themeColor(act, R.attr.appText)

        fun load() {
            val t = order[idx]
            cv.guide = GlyphRenderEngine.render(act, t, script)
            cv.clear()
            info.text = AppLang.t("نمونهٔ ${idx + 1} از $ROUNDS — بکشید: $t", "Sample ${idx + 1} of $ROUNDS — draw: $t")
            info.setTextColor(cur)
        }
        fun finish() {
            val th = CalibrationMath.derive(pos, neg)
            row.removeAllViews()
            if (th == null) {
                info.text = AppLang.t("کالیبره قابل‌اعتماد نبود", "Calibration wasn't reliable")
                msg.text = AppLang.t("شباهت حرف درست و نادرست آن‌قدر فرق نداشت. دقیق‌تر و بزرگ‌تر بکشید و دوباره امتحان کنید؛ آستانه‌های پیش‌فرض می‌مانند.", "Correct and wrong letters scored too similarly. Draw larger and more carefully and try again; the defaults stay.")
            } else {
                ScoreCalibration.save(act, th)
                info.text = AppLang.t("کالیبره ذخیره شد ✔", "Calibration saved ✔")
                msg.text = AppLang.t(
                    "میانگین حرف درست ٪${MaskOps.percent(pos.average().toFloat())}، حرف نادرست ٪${MaskOps.percent(neg.average().toFloat())}\n" +
                        "عالی ≥ ٪${MaskOps.percent(th.excellent)} · خوب ≥ ٪${MaskOps.percent(th.good)} · نزدیک ≥ ٪${MaskOps.percent(th.close)}\n" +
                        "اسکن: قرمز زیر ٪${MaskOps.percent(th.scanWeak)} · پیشنهاد اصلاح زیر ٪${MaskOps.percent(th.scanSuggest)}",
                    "Right letters avg ${MaskOps.percent(pos.average().toFloat())}%, wrong ${MaskOps.percent(neg.average().toFloat())}%\n" +
                        "Excellent ≥ ${MaskOps.percent(th.excellent)}% · Good ≥ ${MaskOps.percent(th.good)}% · Close ≥ ${MaskOps.percent(th.close)}%\n" +
                        "Scan: red below ${MaskOps.percent(th.scanWeak)}% · suggestions below ${MaskOps.percent(th.scanSuggest)}%"
                )
            }
        }
        row.addView(Button(act).apply {
            text = AppLang.t("ثبت و بعدی", "Save & next"); isAllCaps = false
            setOnClickListener {
                val target = GlyphRenderEngine.render(act, order[idx], script)
                val s = if (target != null) GlyphPractice.scoreOf(cv, target) else null
                if (s == null) { Toast.makeText(act, AppLang.t("اول حرف را بکشید.", "Draw the letter first."), Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val other = pool.filter { it != order[idx] }.random()
                val ot = GlyphRenderEngine.render(act, other, script)
                val sn = if (ot != null) GlyphPractice.scoreOf(cv, ot) else null
                pos.add(s)
                if (sn != null) neg.add(sn)
                idx++
                if (idx >= ROUNDS) finish() else load()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Button(act).apply { text = AppLang.t("🧽 پاک", "🧽 Clear"); isAllCaps = false; setOnClickListener { cv.clear() } }, LinearLayout.LayoutParams(0, -2, 1f))
        load()
        AlertDialog.Builder(act).setTitle(AppLang.t("کالیبره درصدها — ", "Calibrate percentages — ") + script.title)
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("بازنشانی به پیش‌فرض", "Reset to defaults")) { _, _ -> ScoreCalibration.reset(act) }
            .showPersian()
    }
}

// ───────────────────────── ۴) مرور فاصله‌دار ─────────────────────────

object ReviewUi {

    fun dueCount(ctx: Context): Int = ReviewQueue.due(ctx).size

    /** مرور حرف‌های سررسیدشده؛ اگر نبود خلاصهٔ صف را نشان می‌دهد. */
    fun start(act: AppCompatActivity) {
        val due = ReviewQueue.due(act)
        if (due.isEmpty()) { showSummary(act); return }
        val first = due.first()
        val rs = RenderScript.byId(first.scriptId)
        if (rs == null) { ReviewQueue.clear(act); return }
        val pool = due.filter { it.scriptId == first.scriptId }.map { it.text }
        GlyphPractice.show(act, rs, pool.first(), pool, review = true)
    }

    fun showSummary(act: AppCompatActivity) {
        val all = ReviewQueue.all(act)
        val now = System.currentTimeMillis()
        val msg = if (all.isEmpty()) {
            AppLang.t("صف مرور خالی است. حرف‌هایی که در تمرین یا مقایسهٔ اسکن ضعیف باشند خودکار اینجا می‌آیند.", "The review queue is empty. Letters that are weak in practice or scan comparison are added automatically.")
        } else {
            val byBox = (1..Leitner.MAX_BOX).joinToString("\n") { b -> AppLang.t("جعبهٔ $b: ${all.count { it.item.box == b }} حرف", "Box $b: ${all.count { it.item.box == b }} letters") }
            val next = all.minOf { it.item.due }
            val inH = ((next - now) / 3_600_000L).coerceAtLeast(0)
            AppLang.t("همه: ${all.size} حرف\n$byBox\n\nمرور بعدی تا حدود $inH ساعت دیگر.", "Total: ${all.size} letters\n$byBox\n\nNext review in about $inH hours.")
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("🧠 مرور فاصله‌دار", "🧠 Spaced review")).setMessage(msg)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .apply {
                if (all.isNotEmpty()) setNeutralButton(AppLang.t("خالی کردن صف", "Empty the queue")) { _, _ -> ReviewQueue.clear(act) }
            }.showPersian()
    }
}

// ───────────────────────── ۷) برگهٔ تمرین PDF ─────────────────────────

object PracticeSheetUi {
    /** [textHint] متن یا حرفی که اکنون روی صفحه است (اختیاری). */
    fun show(act: AppCompatActivity, script: RenderScript, textHint: String? = null) {
        val items = ArrayList<Pair<String, () -> List<String>>>()
        items.add(AppLang.t("همهٔ حروف این خط", "All letters of this script") to { GlyphLetters.of(script) })
        val hint = GlyphClusters.clean(textHint.orEmpty())
        if (hint.isNotEmpty()) items.add(AppLang.t("حروف متن «$hint»", "Letters of “$hint”") to { GlyphClusters.split(hint).map { it.text }.distinct() })
        val weak = ReviewQueue.all(act).filter { it.scriptId == script.id }.map { it.text }
        if (weak.isNotEmpty()) items.add(AppLang.t("حروف ضعیف من (${weak.size})", "My weak letters (${weak.size})") to { weak })
        AlertDialog.Builder(act).setTitle(AppLang.t("📄 برگهٔ تمرین PDF — ", "📄 PDF practice sheet — ") + script.title)
            .setItems(items.map { it.first }.toTypedArray()) { _, i ->
                Toast.makeText(act, AppLang.t("در حال ساخت برگه…", "Building the sheet…"), Toast.LENGTH_SHORT).show()
                PracticeSheetPdf.buildAndShare(act, script, items[i].second())
            }.setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
    }
}

// ───────────────────────── ۵) مقایسهٔ دو دست‌خط ─────────────────────────

/** دو دست‌خط را با دو رنگ روی هم می‌اندازد. */
class HandOverlayView(ctx: Context) : View(ctx) {
    private var a: HandwritingShape? = null
    private var b: HandwritingShape? = null
    private val pad = 6f * resources.displayMetrics.density
    fun set(x: HandwritingShape?, y: HandwritingShape?) { a = x; b = y; invalidate() }
    override fun onDraw(canvas: android.graphics.Canvas) {
        val box = RectF(pad, pad, width - pad, height - pad)
        a?.let { HandwritingRender.draw(canvas, it, box, (OverlayView.C_AUTO and 0x00FFFFFF) or 0xA5000000.toInt()) }
        b?.let { HandwritingRender.draw(canvas, it, box, (OverlayView.C_HAND and 0x00FFFFFF) or 0xA5000000.toInt()) }
    }
}

object HandwritingCompareUi {

    /** دو واژه را وارد کنید؛ دست‌خط ذخیره‌شدهٔ هرکدام کنار هم، روی هم و با درصد شباهت دیده می‌شود. */
    fun show(act: AppCompatActivity) {
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(act, 16), dp(act, 8), dp(act, 16), dp(act, 4)) }
        fun field(hint: String) = EditText(act).apply {
            this.hint = hint; setSingleLine(true); textSize = 15f
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
        }
        val fa = field(AppLang.t("واژهٔ اول (دارای دست‌خط)", "First word (with handwriting)"))
        val fb = field(AppLang.t("واژهٔ دوم (خالی = همان واژهٔ اول)", "Second word (empty = same as the first)"))
        col.addView(fa); col.addView(fb)
        val out = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val go = Button(act).apply { text = AppLang.t("⚖ مقایسه", "⚖ Compare"); isAllCaps = false }
        col.addView(go); col.addView(out)

        go.setOnClickListener {
            val ta = fa.text.toString().trim()
            val tb = fb.text.toString().trim().ifEmpty { ta }
            if (ta.isEmpty()) return@setOnClickListener
            out.removeAllViews()
            act.lifecycleScope.launch {
                val ha = GlyphCompare.handwritingFor(act, ta)
                val hb = GlyphCompare.handwritingFor(act, tb)
                if (ha == null || hb == null) {
                    out.addView(TextView(act).apply {
                        text = AppLang.t("برای ${if (ha == null) "«$ta»" else "«$tb»"} دست‌خطی ذخیره نشده (یا نمایش دست‌خط خاموش است).", "No handwriting is saved for ${if (ha == null) "“$ta”" else "“$tb”"} (or handwriting display is off).")
                        textSize = 13f; setTextColor(ThemeManager.themeColor(act, R.attr.appText))
                    })
                    return@launch
                }
                val ea = GlyphCompare.maskOfHandwriting(ha, 160, 64)?.let { GlyphCompare.entryOfMask(it, 160, 64) }
                val eb = GlyphCompare.maskOfHandwriting(hb, 160, 64)?.let { GlyphCompare.entryOfMask(it, 160, 64) }
                val sc = if (ea != null && eb != null) GlyphCompare.score(ea, eb) else null
                fun hv(s: HandwritingShape) = HandwritingView(act).apply {
                    useOriginalColors = com.example.persianfontkeyboard.handwriting.HandwritingSettings.originalColors(act)
                    setShape(s); setOnClickListener { play() }
                }
                val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(hv(ha), LinearLayout.LayoutParams(0, dp(act, 80), 1f).apply { marginEnd = dp(act, 4) })
                row.addView(hv(hb), LinearLayout.LayoutParams(0, dp(act, 80), 1f).apply { marginStart = dp(act, 4) })
                out.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 8) })
                val ov = HandOverlayView(act).apply { set(ha, hb); background = frameBg(act) }
                out.addView(ov, LinearLayout.LayoutParams(-1, dp(act, 100)).apply { topMargin = dp(act, 6) })
                out.addView(TextView(act).apply {
                    text = AppLang.t("همپوشانی: آبی = اول، سبز = دوم\nشباهت شکل: ", "Overlay: blue = first, green = second\nShape similarity: ") + (sc?.let { "٪" + MaskOps.percent(it) } ?: "—")
                    textSize = 13f; setTextColor(ThemeManager.themeColor(act, R.attr.appText))
                })
                out.addView(Button(act).apply {
                    text = AppLang.t("✍ با دست‌خط تازه روی «$ta» بنویس", "✍ Write over “$ta” with new handwriting"); isAllCaps = false
                    setOnClickListener { GlyphPractice.showAgainstHandwriting(act, ta, ha) }
                })
            }
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("⚖ مقایسهٔ دو دست‌خط", "⚖ Compare two handwritings"))
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null).showPersian()
    }
}
