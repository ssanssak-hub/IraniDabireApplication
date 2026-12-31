package com.example.persianfontkeyboard.glyphrender

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AlphabetTableActivity
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ScriptReverse
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.WrapLayout
import com.example.persianfontkeyboard.handwriting.HandwritingSettings
import com.example.persianfontkeyboard.handwriting.HandwritingView
import kotlinx.coroutines.launch
import android.widget.Toast
import kotlin.math.min

/** نمایش شکل‌های برداریِ رندر خودکار؛ کل واژه یا حرف‌به‌حرف (یکی‌درمیان دو رنگ). */
class AutoRenderView(ctx: Context) : View(ctx) {

    var word: RenderedWord? = null
        private set
    var lettersMode: Boolean = true
        private set
    private var highlight: Set<Int> = emptySet()
    var inkA: Int = ThemeManager.themeColor(ctx, R.attr.appText)
    var inkB: Int = ThemeManager.themeColor(ctx, R.attr.appAccent)
    var warn: Int = 0xFFE53935.toInt()
    var onLetterClick: ((RenderedGlyph) -> Unit)? = null
    private val pad = 6f * resources.displayMetrics.density

    fun set(w: RenderedWord?, letters: Boolean, highlightIdx: Set<Int> = emptySet()) {
        word = w
        lettersMode = letters
        highlight = highlightIdx
        invalidate()
    }

    private fun box() = RectF(pad, pad, width - pad, height - pad)

    override fun onDraw(canvas: Canvas) {
        val w = word ?: return
        if (lettersMode) GlyphRenderEngine.drawLetters(canvas, w, box(), inkA, inkB, highlight, warn)
        else GlyphRenderEngine.drawWord(canvas, w, box(), inkA)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) return true
        if (ev.action == MotionEvent.ACTION_UP) {
            val w = word
            val cb = onLetterClick
            if (w != null && cb != null && lettersMode) {
                val hit = GlyphRenderEngine.lettersLayout(w, box()).cells.firstOrNull { ev.x >= it.second.left && ev.x <= it.second.right }
                if (hit != null) { cb(hit.first); return true }
            }
            performClick()
            return true
        }
        return super.onTouchEvent(ev)
    }

    override fun performClick(): Boolean = super.performClick()
}

/** شکل اسکن‌شده (ماسک سفید روی شفاف) با رنگ جوهر؛ یک تصویر یا چند حرف کنار هم. */
class ScanShapeView(ctx: Context) : View(ctx) {
    private var images: List<Bitmap?> = emptyList()
    private var rtl = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(ThemeManager.themeColor(ctx, R.attr.appText), PorterDuff.Mode.SRC_IN)
    }
    private val pad = 6f * resources.displayMetrics.density

    fun set(list: List<Bitmap?>, rtlOrder: Boolean) {
        images = list
        rtl = rtlOrder
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val list = (if (rtl) images.reversed() else images).filterNotNull()
        if (list.isEmpty()) return
        val cw = (width - 2 * pad) / list.size
        val ch = height - 2 * pad
        for ((i, b) in list.withIndex()) {
            val s = min((cw - pad / 2) / b.width, ch / b.height)
            val w = b.width * s
            val h = b.height * s
            val x = pad + cw * i + (cw - w) / 2f
            val y = pad + (ch - h) / 2f
            canvas.drawBitmap(b, null, RectF(x, y, x + w, y + h), paint)
        }
    }
}

object GlyphRenderUi {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    private fun bg(c: Context, radiusDp: Int = 12) = GradientDrawable().apply {
        setColor(ThemeManager.themeColor(c, R.attr.appSurface))
        cornerRadius = dp(c, radiusDp).toFloat()
        setStroke(dp(c, 1), ThemeManager.themeColor(c, R.attr.appSecondaryText))
    }

    private fun small(c: Context, text: CharSequence, bold: Boolean = false, secondary: Boolean = true) = TextView(c).apply {
        this.text = text
        textSize = 11.5f
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setTextColor(ThemeManager.themeColor(c, if (secondary) R.attr.appSecondaryText else R.attr.appText))
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
    }

    /** برچسب لاتین یک حرف (برای دبیره‌های باستانی)؛ برای خط‌های دیگر خودِ حرف. */
    fun latinOf(letter: String, script: RenderScript): String {
        val a = script.ancient ?: return letter
        return try { ScriptReverse.readingsOf(letter, a)?.first?.firstOrNull().orEmpty() } catch (_: Throwable) { "" }
    }

    // ───────────────────────── کارت رندر خودکار ─────────────────────────

    /** کارت «رندر خودکار» برای یک واژهٔ رندرشده؛ با لمس بین «حرف‌به‌حرف» و «کل واژه» عوض می‌شود. */
    fun autoCard(ctx: Context, word: RenderedWord, heightDp: Int = 110, title: String = AppLang.t("🔤 رندر خودکار", "🔤 Auto render")): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(ctx)
            setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 8))
        }
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        head.addView(small(ctx, title), LinearLayout.LayoutParams(0, -2, 1f))
        val actions = ArrayList<Pair<String, () -> Unit>>()
        actions.add("⬇" to { GlyphExport.showDialog(ctx, word) })
        if (ctx is AppCompatActivity) {
            actions.add("✍" to { GlyphPractice.show(ctx, word.script, word.text) })
        }
        for ((label, fn) in actions) {
            head.addView(TextView(ctx).apply {
                text = label
                textSize = 16f
                setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 2))
                setOnClickListener { fn() }
            })
        }
        box.addView(head)
        val v = AutoRenderView(ctx)
        v.set(word, HandwritingSettings.autoRenderLetters(ctx))
        v.onLetterClick = { g -> showLetterDialog(ctx, word.script, g) }
        v.setOnClickListener { v.set(word, !v.lettersMode) }
        box.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, heightDp)))
        box.addView(small(ctx, word.script.title))
        return box
    }

    fun showLetterDialog(ctx: Context, script: RenderScript, g: RenderedGlyph) {
        val iso = GlyphRenderEngine.renderIsolated(ctx, g.text, script)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 20), dp(ctx, 8), dp(ctx, 20), dp(ctx, 4))
        }
        val big = AutoRenderView(ctx)
        val w = GlyphRenderEngine.render(ctx, g.text, script)
        big.set(w, false)
        col.addView(big, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 160)))
        val lat = latinOf(g.text, script)
        // حرف و معادلش با فونت پیش‌فرض اپلیکیشن؛ فقط برچسب توضیحی با فونت عادی
        val letterLine = android.text.SpannableStringBuilder(AppLang.t("حرف: ", "Letter: ")).append(RenderFont.style(ctx, g.text))
        if (lat.isNotBlank() && lat != g.text) letterLine.append("   ·   ").append(RenderFont.style(ctx, lat))
        col.addView(small(ctx, letterLine, secondary = false))
        if (iso == null) col.addView(small(ctx, AppLang.t("شکل جداافتاده ساخته نشد.", "The isolated shape couldn't be built.")))
        col.addView(android.widget.Button(ctx).apply {
            text = AppLang.t("▶ ترتیب کشیدن (تقریبی)", "▶ Stroke order (approximate)")
            isAllCaps = false; textSize = 12f
            setOnClickListener { GlyphPractice.showStrokeOrder(ctx, script, g.text) }
        })
        if (ctx is AppCompatActivity) {
            col.addView(android.widget.Button(ctx).apply {
                text = AppLang.t("✍ تمرین کشیدن این حرف", "✍ Practice drawing this letter")
                isAllCaps = false; textSize = 12f
                setOnClickListener { GlyphPractice.show(ctx, script, g.text) }
            })
        }
        AlertDialog.Builder(ctx).setTitle(AppLang.t("شکل رندرشدهٔ حرف", "Rendered letter shape")).setView(col)
            .setPositiveButton(AppLang.t("بستن", "Close"), null).showPersian()
    }

    // ───────────────────────── کارت مقایسه ─────────────────────────

    private fun pct(f: Float?): String = if (f == null) "—" else "٪" + MaskOps.percent(f)

    /**
     * کارت «رندر و مقایسهٔ شکل حروف» برای یک واژهٔ اسکن‌شده: اسکن، رندر خودکار و (اگر باشد) دست‌خط شخصی کنار هم،
     * با درصد شباهت. نتیجه ناهمگام می‌آید؛ تا آن موقع «در حال رندر…» نشان داده می‌شود.
     */
    fun compareCard(
        act: AppCompatActivity, input: ScanWordInput,
        onTable: ((RenderScript, String) -> Unit)? = null,
        /** جایگزینی حرف اسکن‌شده با حرف پیشنهادی: (شمارهٔ حرف در ورودی، متن حرف تازه). */
        onReplace: ((Int, String) -> Unit)? = null
    ): View {
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(act)
            setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 10))
        }
        col.addView(TextView(act).apply {
            text = input.text
            textSize = 20f
            typeface = input.script.typeface(act, input.typeface)
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
            textDirection = if (input.script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        })
        val status = small(act, AppLang.t("در حال رندر و مقایسه…", "Rendering and comparing…"))
        col.addView(status)
        act.lifecycleScope.launch {
            val r = try { GlyphCompare.compare(act, input) } catch (_: Throwable) { null }
            if (act.isFinishing || act.isDestroyed) return@launch
            if (r == null || r.auto == null) {
                status.text = AppLang.t("برای این متن شکلی رندر نشد (فونت گلیف ندارد).", "No shape could be rendered for this text (the font has no glyph).")
                return@launch
            }
            col.removeView(status)
            fill(act, col, r, input, onTable, onReplace)
        }
        return col
    }

    private fun row(act: Context, titleText: String, content: View, heightDp: Int): View {
        val r = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        r.addView(small(act, titleText))
        r.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(act, heightDp)))
        return r.also { it.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 6) } }
    }

    private fun fill(act: AppCompatActivity, col: LinearLayout, r: CompareResult, input: ScanWordInput, onTable: ((RenderScript, String) -> Unit)?, onReplace: ((Int, String) -> Unit)?) {
        val auto = r.auto ?: return
        val sameCount = auto.glyphs.size == (input.letters?.size ?: -1)
        val cal = ScoreCalibration.get(act)
        val weak = if (sameCount) r.letters.filter { it.score < cal.scanWeak }.map { it.index }.toSet() else emptySet()
        // حرف‌های ضعیف وارد صف مرور فاصله‌دار می‌شوند
        if (input.script.isAncient) for (l in r.letters) if (l.score < cal.scanWeak) ReviewQueue.add(act, input.script, l.text)
        // رندر خودکار حرف‌به‌حرف؛ حرف‌های کم‌شباهت به اسکن قرمز می‌شوند
        val av = AutoRenderView(act)
        // شمارهٔ حرف در رندر ← همان شمارهٔ حرف اسکن‌شده (هر دو به ترتیب نوشتن)
        av.set(auto, true, weak)
        av.onLetterClick = { g -> showLetterDialog(act, input.script, g) }

        if (r.scanWordMask != null || r.scanLetterMasks.isNotEmpty()) {
            val sv = ScanShapeView(act)
            if (r.scanLetterMasks.isNotEmpty()) sv.set(r.scanLetterMasks, input.script.rtl && input.script.isAncient)
            else sv.set(listOf(r.scanWordMask), false)
            col.addView(row(act, AppLang.t("📷 شکل اسکن‌شده", "📷 Scanned shape"), sv, 64))
        }
        col.addView(row(act, AppLang.t("🔤 رندر خودکار (لمس حرف = بزرگ‌نمایی)", "🔤 Auto render (tap a letter to enlarge)"), av, 72))
        // همپوشانی: رندر خودکار (آبی) روی شکل اسکن‌شده (نارنجی) و دست‌خط (سبز)
        if (r.scanWordMask != null) {
            val ov = OverlayView(act)
            ov.set(auto, r.scanWordMask, r.handMask)
            val legend = android.text.SpannableString(AppLang.t("■ رندر خودکار   ■ اسکن   ■ دست‌خط", "■ auto render   ■ scan   ■ handwriting"))
            var from = -1
            for (c in listOf(OverlayView.C_AUTO, OverlayView.C_SCAN, OverlayView.C_HAND)) {
                from = legend.indexOf('■', from + 1)
                if (from >= 0) legend.setSpan(android.text.style.ForegroundColorSpan(c), from, from + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            val ovBox = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            ovBox.addView(small(act, AppLang.t("🔀 همپوشانی (هر شکل با نسبت واقعی خودش)", "🔀 Overlay (each shape keeps its own proportions)")))
            ovBox.addView(ov, LinearLayout.LayoutParams(-1, dp(act, 84)))
            ovBox.addView(TextView(act).apply { text = legend; textSize = 11.5f })
            col.addView(ovBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 6) })
        }
        val hand = r.hand
        if (hand != null) {
            val hv = HandwritingView(act).apply {
                useOriginalColors = HandwritingSettings.originalColors(act)
                setShape(hand)
                setOnClickListener { play() }
            }
            col.addView(row(act, AppLang.t("✍ دست‌خط من", "✍ My handwriting"), hv, 72))
            col.addView(android.widget.Button(act).apply {
                text = AppLang.t("✍ نوشتن با دست‌خط تازه روی این", "✍ Write over it with new handwriting")
                isAllCaps = false; textSize = 11.5f
                setOnClickListener { GlyphPractice.showAgainstHandwriting(act, r.text, hand) }
            })
        }
        // درصد حفظ می‌شود و کنارش برچسب اطمینان (قوی / متوسط / ضعیف) می‌آید
        val sb = android.text.SpannableStringBuilder()
        sb.append(AppLang.t("شباهت اسکن با رندر خودکار: ", "Scan vs auto render: ")).append(pct(r.scanVsAuto)).append(Confidence.span(act, r.scanVsAuto))
        if (hand != null) {
            sb.append('\n').append(AppLang.t("شباهت اسکن با دست‌خط من: ", "Scan vs my handwriting: ")).append(pct(r.scanVsHand)).append(Confidence.span(act, r.scanVsHand))
            sb.append('\n').append(AppLang.t("شباهت رندر خودکار با دست‌خط من: ", "Auto render vs my handwriting: ")).append(pct(r.autoVsHand)).append(Confidence.span(act, r.autoVsHand))
        } else {
            sb.append('\n').append(AppLang.t("برای این واژه دست‌خطی ثبت نکرده‌اید؛ مقایسه با دست‌خط ندارد.", "You haven't saved handwriting for this word; no handwriting comparison."))
        }
        col.addView(small(act, sb, secondary = false).apply { setPadding(0, dp(act, 6), 0, 0) })
        if (r.letters.isNotEmpty()) {
            val flow = WrapLayout(act).apply { hSpacing = dp(act, 6); vSpacing = dp(act, 4) }
            for (l in r.letters) {
                flow.addView(TextView(act).apply {
                    // حرف با فونت پیش‌فرض اپلیکیشن، درصد با فونت عادی (تا رقم‌ها خراب نشوند)
                    text = android.text.SpannableStringBuilder(RenderFont.style(act, l.text)).append(" ${pct(l.score)}").append(Confidence.span(act, l.score))
                    textSize = 12.5f
                    setTextColor(if (l.score < cal.scanWeak) 0xFFE53935.toInt() else ThemeManager.themeColor(act, R.attr.appText))
                    background = bg(act, 8)
                    setPadding(dp(act, 8), dp(act, 2), dp(act, 8), dp(act, 2))
                })
            }
            col.addView(flow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 6) })
            col.addView(small(act, AppLang.t("حرف‌های قرمز با شکل رندر خودکار کم‌شباهت‌اند؛ شاید خوانده‌شان درست نباشد. (درصدها تقریبی‌اند)", "Red letters differ from the auto-rendered shape; they may be misread. (Percentages are approximate)")))
        }
        // پیشنهاد اصلاح خوانش برای حرف‌های کم‌شباهت
        val withSug = r.letters.filter { it.suggestions.isNotEmpty() }
        if (withSug.isNotEmpty()) {
            col.addView(small(act, AppLang.t("💡 شاید این حرف‌ها را اشتباه خوانده‌ام:", "💡 These letters may have been misread:"), bold = true, secondary = false).apply { setPadding(0, dp(act, 8), 0, 0) })
            for (l in withSug) {
                val rowFlow = WrapLayout(act).apply { hSpacing = dp(act, 6); vSpacing = dp(act, 4) }
                rowFlow.addView(TextView(act).apply {
                    // متنِ داخل «» با فونت پیش‌فرض اپلیکیشن
                    text = android.text.SpannableStringBuilder()
                        .append(AppLang.t("حرف ${l.index + 1} «", "Letter ${l.index + 1} “"))
                        .append(RenderFont.style(act, l.text))
                        .append(AppLang.t("» ${pct(l.score)}", "” ${pct(l.score)}")).append(Confidence.span(act, l.score)).append(AppLang.t(" ←", " →"))
                    textSize = 12.5f
                    setTextColor(ThemeManager.themeColor(act, R.attr.appText))
                })
                for (sg in l.suggestions) {
                    val lat = latinOf(sg.text, input.script)
                    rowFlow.addView(android.widget.Button(act).apply {
                        text = android.text.SpannableStringBuilder(RenderFont.style(act, sg.text))
                            .append(if (lat.isNotBlank() && lat != sg.text) " (" else "")
                            .append(if (lat.isNotBlank() && lat != sg.text) RenderFont.style(act, lat) else "")
                            .append(if (lat.isNotBlank() && lat != sg.text) ")" else "")
                            .append(" ${pct(sg.score)}")
                        isAllCaps = false; textSize = 12.5f
                        minWidth = 0; minimumWidth = 0
                        setOnClickListener {
                            if (onReplace != null) onReplace(l.index, sg.text)
                            else Toast.makeText(act, AppLang.t("برای تغییر، حرف را در بالای صفحه اصلاح کنید.", "To change it, correct the letter at the top of the page."), Toast.LENGTH_LONG).show()
                        }
                    })
                }
                col.addView(rowFlow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 2) })
            }
        }
        // ثبت در تاریخچه (فقط وقتی اسکن مقایسه شده)
        if (r.scanVsAuto != null) {
            CompareHistory.record(act, r.text, input.script, "scan", r.scanVsAuto, r.scanVsHand, r.autoVsHand)
        }
        val tools = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        fun tool(t: String, fn: () -> Unit) = android.widget.Button(act).apply {
            text = t; isAllCaps = false; textSize = 11.5f; minWidth = 0; minimumWidth = 0
            setOnClickListener { fn() }
        }
        tools.addView(tool(AppLang.t("✍ تمرین", "✍ Practice")) { GlyphPractice.show(act, input.script, r.text) }, LinearLayout.LayoutParams(0, -2, 1f))
        tools.addView(tool(AppLang.t("📈 تاریخچه", "📈 History")) { CompareHistoryUi.showWord(act, r.text, input.script) }, LinearLayout.LayoutParams(0, -2, 1f))
        tools.addView(tool(AppLang.t("⬇ ذخیره", "⬇ Save")) { GlyphExport.showDialog(act, auto) }, LinearLayout.LayoutParams(0, -2, 1f))
        tools.addView(tool(AppLang.t("📦 گروهی", "📦 Batch")) { GlyphMediaExport.showBatchDialog(act, input.script, r.text) }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(tools, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 6) })
        if (onTable != null) {
            col.addView(android.widget.Button(act).apply {
                text = AppLang.t("📖 جدول آموزشی دبیره", "📖 Script learning table")
                isAllCaps = false
                textSize = 12f
                setOnClickListener { onTable(input.script, input.text) }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 6) })
        }
    }

    // ───────────────────────── جدول آموزشی ─────────────────────────

    /** جدول آموزشی دبیره‌ها را باز می‌کند؛ [text] در بخش رندر خودکار جدول گذاشته و حرف‌هایش پررنگ می‌شود. */
    fun openTable(ctx: Context, script: RenderScript, text: String) {
        val i = Intent(ctx, AlphabetTableActivity::class.java)
        script.ancient?.let { i.putExtra(AlphabetTableActivity.EXTRA_SCRIPT_INDEX, AncientScript.values().indexOf(it)) }
        i.putExtra(AlphabetTableActivity.EXTRA_RENDER_SCRIPT, script.id)
        i.putExtra(AlphabetTableActivity.EXTRA_RENDER_TEXT, text)
        if (ctx !is android.app.Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /** ناظر متنِ پنل پیشین هر کادر؛ هنگام ساخت دوبارهٔ پنل برداشته می‌شود تا ناظر تکراری نماند. */
    private val panelWatchers = java.util.WeakHashMap<android.widget.EditText, android.text.TextWatcher>()

    private fun detach(v: View) { (v.parent as? ViewGroup)?.removeView(v) }

    /**
     * پنل «رندر خودکار» برای بالای جدول آموزشی: نوشتن متن و دیدن شکل حروفش در خطِ انتخابی.
     * کادر متن با فونت پیش‌فرض اپلیکیشن نوشته می‌شود و کیبورد اپلیکیشن و کیبورد گوشی به آن وصل است.
     */
    fun tablePanel(act: AppCompatActivity, initialScript: RenderScript, initialText: String): View {
        var script = initialScript
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(act)
            setPadding(dp(act, 10), dp(act, 8), dp(act, 10), dp(act, 8))
        }
        col.addView(small(act, AppLang.t("🔬 رندر خودکار حروف: متنی بنویسید تا شکل حرف‌هایش ساخته شود", "🔬 Auto letter render: type text to build its letter shapes"), bold = true, secondary = false))
        // کادر پایدار: با عوض‌شدن دبیره دوباره ساخته نمی‌شود، پس کیبوردها همچنان به آن وصل می‌مانند
        val box = RenderFont.renderBox(act)
        detach(box)
        box.apply {
            if (text.isNullOrEmpty()) setText(initialText)
            setSingleLine(true)
            textSize = 15f
            typeface = RenderFont.app(act)
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        col.addView(box, LinearLayout.LayoutParams(-1, -2))
        // انتخاب کیبورد اپلیکیشن / کیبورد گوشی
        val keyboards = RenderFont.keyboards(act, box)
        keyboards?.selector()?.let { sel ->
            detach(sel)
            col.addView(sel, LinearLayout.LayoutParams(-1, -2))
        }
        val btn = android.widget.Button(act).apply { isAllCaps = false; textSize = 12f }
        col.addView(btn, LinearLayout.LayoutParams(-1, -2))
        val view = AutoRenderView(act)
        col.addView(view, LinearLayout.LayoutParams(-1, dp(act, 96)))
        val toolRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        fun tbtn(t: String, fn: () -> Unit) = android.widget.Button(act).apply {
            text = t; isAllCaps = false; textSize = 11.5f; minWidth = 0; minimumWidth = 0
            setOnClickListener { fn() }
        }
        toolRow.addView(tbtn(AppLang.t("✍ تمرین", "✍ Practice")) {
            val t = GlyphClusters.clean(box.text.toString()).ifEmpty { "" }
            val first = GlyphClusters.split(t).firstOrNull()?.text
            if (first == null) Toast.makeText(act, AppLang.t("اول متنی بنویسید.", "Type some text first."), Toast.LENGTH_SHORT).show()
            else GlyphPractice.show(act, script, if (GlyphClusters.split(t).size <= 6) t else first, GlyphClusters.split(t).map { it.text }.distinct())
        }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow.addView(tbtn(AppLang.t("▶ ترتیب", "▶ Order")) {
            val t = GlyphClusters.clean(box.text.toString())
            if (t.isNotEmpty()) GlyphPractice.showStrokeOrder(act, script, GlyphClusters.split(t).firstOrNull()?.text ?: t)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow.addView(tbtn(AppLang.t("⬇ ذخیره", "⬇ Save")) {
            val w = GlyphRenderEngine.render(act, box.text.toString(), script)
            if (w != null) GlyphExport.showDialog(act, w)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow.addView(tbtn(AppLang.t("📈", "📈")) { CompareHistoryUi.showAll(act) }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(toolRow)
        val toolRow2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        toolRow2.addView(tbtn(AppLang.t("🧠 مرور (${ReviewQueue.due(act).size})", "🧠 Review (${ReviewQueue.due(act).size})")) { ReviewUi.start(act) }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow2.addView(tbtn(AppLang.t("🎚 کالیبره", "🎚 Calibrate")) { CalibrationUi.show(act, script) }, LinearLayout.LayoutParams(0, -2, 1f))
        toolRow2.addView(tbtn(AppLang.t("📄 برگهٔ PDF", "📄 PDF sheet")) { PracticeSheetUi.show(act, script, box.text.toString()) }, LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(toolRow2)
        fun refresh() {
            btn.text = AppLang.t("خط رندر: ", "Render script: ") + script.title
            val w = GlyphRenderEngine.render(act, box.text.toString(), script)
            view.set(w, true)
            view.onLetterClick = { g -> showLetterDialog(act, script, g) }
            // کیبورد اپلیکیشن روی گروهِ خطِ انتخاب‌شده باز شود
            keyboards?.preferScript(script.title)
        }
        btn.setOnClickListener {
            val all = RenderScript.all()
            AlertDialog.Builder(act).setTitle(AppLang.t("خط رندر", "Render script"))
                .setItems(all.map { it.title }.toTypedArray()) { _, i -> script = all[i]; refresh() }.showPersian()
        }
        panelWatchers.remove(box)?.let { box.removeTextChangedListener(it) }
        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) { refresh() }
        }
        panelWatchers[box] = watcher
        box.addTextChangedListener(watcher)
        refresh()
        return col
    }

    /** پنجرهٔ شکل رندرشدهٔ همهٔ حروف یک دبیره (از جدول). */
    fun showAllLetters(act: AppCompatActivity, script: RenderScript, letters: List<String>) {
        val flow = WrapLayout(act).apply { hSpacing = dp(act, 8); vSpacing = dp(act, 8); setPadding(dp(act, 12), dp(act, 8), dp(act, 12), dp(act, 8)) }
        for (l in letters) {
            val g = GlyphRenderEngine.render(act, l, script) ?: continue
            val cell = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER_HORIZONTAL }
            val v = AutoRenderView(act)
            v.set(g, false)
            v.setOnClickListener { g.glyphs.firstOrNull()?.let { gl -> showLetterDialog(act, script, gl) } }
            cell.addView(v, LinearLayout.LayoutParams(dp(act, 56), dp(act, 56)))
            val lat = latinOf(l, script)
            // زیرنویس هر حرف با فونت پیش‌فرض اپلیکیشن
            cell.addView(small(act, RenderFont.style(act, if (lat.isNotBlank()) lat else l)).apply { gravity = android.view.Gravity.CENTER })
            flow.addView(cell)
        }
        AlertDialog.Builder(act).setTitle(AppLang.t("شکل رندرشدهٔ حروف — ", "Rendered letters — ") + script.title)
            .setView(android.widget.ScrollView(act).apply { addView(flow) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null).showPersian()
    }
}
