package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.stylus.InkPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import kotlin.math.max
import kotlin.math.min

/**
 * «دست‌خط‌های سریع ذخیره‌شده»: هر واژه‌ای که کاربر با دست‌خط می‌نویسد (ویرایشگر اصلی، تبدیل متن به دبیره‌های
 * باستانی، قلم نوری، کادر جستجوی واژگان، واژه با دست‌خط) خودکار همین‌جا نگه داشته می‌شود.
 *
 * این دست‌خط‌ها منبع‌اند، نه نمایش: به واژه‌های دیکشنری‌ها هنگام ساخت و ویرایش واژه وصل می‌شوند و
 * کنار دست‌خط‌های موجود در دیکشنری‌ها برای پیشنهاد واژه در کادر نوشتن و قلم نوری به کار می‌روند.
 */
object HandwritingQuick {

    const val SRC_PAD = "pad"
    const val SRC_EDITOR = "editor"
    const val SRC_CONVERTER = "converter"
    const val SRC_SEARCH = "search"
    const val SRC_KEYBOARD = "keyboard"
    const val SRC_STYLUS = "stylus"
    const val SRC_WORD_HW = "word_hw"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun sourceLabel(src: String): String = when (src) {
        SRC_EDITOR -> AppLang.t("ویرایشگر اصلی", "Main editor")
        SRC_CONVERTER -> AppLang.t("تبدیل متن به دبیره‌ها", "Text to scripts converter")
        SRC_SEARCH -> AppLang.t("جستجوی واژگان", "Word search")
        SRC_KEYBOARD -> AppLang.t("کیبورد اپلیکیشن", "App keyboard")
        SRC_STYLUS -> AppLang.t("قلم نوری", "Stylus")
        SRC_WORD_HW -> AppLang.t("واژه با دست‌خط", "Word in handwriting")
        else -> AppLang.t("کادر دست‌خط", "Handwriting pad")
    }

    fun guessScript(t: String): String = when {
        WordForms.hasArabicScript(t) -> WordForms.SCRIPT_PERSIAN_ARABIC
        WordForms.hasLatin(t) -> WordForms.SCRIPT_LATIN
        else -> WordForms.SCRIPT_OTHER
    }

    // ------------------------------------------------------------------ ذخیره

    /** شکل برداری آمادهٔ ذخیره را برای [term] به‌عنوان دست‌خط سریع نگه می‌دارد. */
    suspend fun saveData(ctx: Context, term: String, data: String, source: String): HandwritingEntity? =
        runSafely { HandwritingRepository.get(ctx).saveQuick(term, data, source) }.getOrNull()

    /**
     * متنی که کاربر نوشته [text] و ضربه‌های آن [strokes] را ذخیره می‌کند.
     * اگر چند واژه بود و ضربه‌ها روی صفحه از هم جدا بودند، برای هر واژه یک دست‌خط جدا ساخته می‌شود؛
     * وگرنه کل عبارت یک دست‌خط می‌شود. خروجی: شناسهٔ ورودی‌های ذخیره‌شده (برای [replaceIds] در ذخیرهٔ بعدی).
     */
    suspend fun saveWritten(
        ctx: Context,
        text: String,
        strokes: List<List<InkPoint>>,
        widthPx: Float,
        color: Int,
        source: String,
        replaceIds: List<String> = emptyList()
    ): List<String> {
        val clean = text.trim()
        if (clean.isEmpty() || clean.length > 80 || strokes.none { it.isNotEmpty() }) return emptyList()
        val repo = HandwritingRepository.get(ctx)
        val words = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val rtl = clean.any {
            val d = Character.getDirectionality(it)
            d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
        }
        val parts: List<Pair<String, List<List<InkPoint>>>> =
            if (words.size > 1) {
                val groups = splitByWords(strokes, words.size, rtl)
                if (groups != null) words.zip(groups) else listOf(clean to strokes)
            } else listOf(clean to strokes)

        val ids = ArrayList<String>()
        var first = true
        for ((w, g) in parts) {
            val shape = HandwritingCodec.fromInk(g, widthPx, color) ?: continue
            val saved = runSafely {
                repo.saveQuick(w, HandwritingCodec.encode(shape), source, if (first) replaceIds else emptyList())
            }.getOrNull()
            first = false
            if (saved != null) ids.add(saved.id)
        }
        // اگر هیچ‌چیزی ذخیره نشد ولی قرار بود جایگزین شود، قدیمی‌ها دست نخورده می‌مانند
        return ids
    }

    /** نسخهٔ «بفرست و فراموش کن» برای جاهایی که منتظر نتیجه نیستند (قلم نوری، تشخیص در واژه با دست‌خط). */
    fun saveWrittenAsync(
        ctx: Context,
        text: String,
        strokes: List<List<InkPoint>>,
        widthPx: Float,
        color: Int,
        source: String
    ) {
        val app = ctx.applicationContext
        scope.launch {
            try {
                saveWritten(app, text, strokes, widthPx, color, source)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * ضربه‌های یک خط نوشته را بر اساس فاصلهٔ افقی به [n] واژه تقسیم می‌کند؛ اگر جداسازی روشن نبود null.
     * برای زبان‌های راست‌به‌چپ ([rtl]) واژهٔ اول سمت راست است.
     */
    private fun splitByWords(strokes: List<List<InkPoint>>, n: Int, rtl: Boolean): List<List<List<InkPoint>>>? {
        class B(val minX: Float, val maxX: Float, val s: List<InkPoint>)
        val boxes = strokes.filter { it.isNotEmpty() }.map { s ->
            var lo = Float.MAX_VALUE
            var hi = -Float.MAX_VALUE
            for (p in s) { lo = min(lo, p.x); hi = max(hi, p.x) }
            B(lo, hi, s)
        }.sortedBy { it.minX }
        if (boxes.isEmpty()) return null

        // ستون‌ها: ضربه‌هایی که در راستای افقی روی هم می‌افتند در یک ستون‌اند
        val cols = ArrayList<ArrayList<B>>()
        var curMax = -Float.MAX_VALUE
        for (b in boxes) {
            if (cols.isEmpty() || b.minX > curMax) {
                cols.add(arrayListOf(b))
                curMax = b.maxX
            } else {
                cols.last().add(b)
                curMax = max(curMax, b.maxX)
            }
        }
        if (cols.size < n) return null
        val colMin = cols.map { c -> c.minOf { it.minX } }
        val colMax = cols.map { c -> c.maxOf { it.maxX } }
        val gaps = (0 until cols.size - 1).map { colMin[it + 1] - colMax[it] }
        // n-1 بزرگ‌ترین فاصله، جداکنندهٔ واژه‌ها
        val order = gaps.indices.sortedByDescending { gaps[it] }
        val cuts = order.take(n - 1).sorted()
        val chosenMin = cuts.minOfOrNull { gaps[it] } ?: Float.MAX_VALUE
        val restMax = order.drop(n - 1).maxOfOrNull { gaps[it] }
        // جدایی باید روشن باشد: کوچک‌ترین فاصلهٔ انتخابی از بزرگ‌ترین فاصلهٔ درون‌واژه‌ای بیشتر باشد
        if (restMax != null && chosenMin < restMax * 1.2f) return null

        val out = ArrayList<List<List<InkPoint>>>()
        var start = 0
        for (cut in cuts + listOf(cols.size - 1)) {
            val g = ArrayList<List<InkPoint>>()
            for (ci in start..cut) for (b in cols[ci]) g.add(b.s)
            out.add(g)
            start = cut + 1
        }
        if (out.size != n) return null
        return if (rtl) out.reversed() else out
    }

    // ------------------------------------------------------------------ ثبت در فرهنگ

    /**
     * دست‌خط را برای [term] در فرهنگ واژگان ثبت می‌کند: اگر واژه هست دست‌خط به آن وصل می‌شود، وگرنه واژهٔ تازه
     * در دیکشنری «واژه‌های با دست‌خط» ساخته می‌شود. خروجی: واژه، یا null در صورت خطا.
     */
    suspend fun addToDictionary(ctx: Context, term: String, data: String, scriptHint: String = "", wordHint: WordEntity? = null): WordEntity? {
        val repo = HandwritingRepository.get(ctx)
        val hint = wordHint?.script?.takeIf { it.isNotBlank() } ?: scriptHint.ifBlank { guessScript(term) }
        val info = runSafely { WordForms.resolve(ctx, term, hint, "", wordHint) }.getOrNull() ?: return null
        val h = runSafely { repo.saveMine(null, info, data, "") }.getOrNull() ?: return null
        return runSafely { repo.registerInDictionary(h, info, "", null) }.getOrNull()
    }

    // ------------------------------------------------------------------ انتخاب از دست‌خط‌های سریع

    private class MiniView(ctx: Context, private val shape: HandwritingShape?, private val color: Int) : View(ctx) {
        override fun onDraw(c: Canvas) {
            val s = shape ?: return
            val m = 4f * resources.displayMetrics.density
            HandwritingRender.draw(c, s, RectF(m, m, width - m, height - m), color)
        }
    }

    /**
     * پنجرهٔ انتخاب یک دست‌خط سریع (برای ساخت/ویرایش واژه). دست‌خط‌های هم‌واژه با [preferTerm] اول می‌آیند.
     * [onPick] شکل دست‌خط انتخاب‌شده و ورودی آن را می‌دهد.
     */
    fun showPicker(act: AppCompatActivity, preferTerm: String, onPick: (HandwritingShape, HandwritingEntity) -> Unit) {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val surface = ThemeManager.themeColor(act, R.attr.appSurface)
        val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)
        val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        val textCol = TextColorManager.getColor(act)
        val glyphTf: Typeface = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT
        val df = DateFormat.getDateInstance(DateFormat.SHORT)
        val repo = HandwritingRepository.get(act)
        val preferKey = WordForms.termKey(preferTerm)

        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val search = EditText(act).apply {
            hint = AppLang.t("جستجو در دست‌خط‌های سریع…", "Search quick handwritings…")
            setSingleLine()
        }
        val wrap = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
            addView(search)
            addView(ScrollView(act).apply { addView(list) }, LinearLayout.LayoutParams(-1, dp(360)))
        }
        lateinit var dialog: AlertDialog
        var all: List<HandwritingEntity> = emptyList()

        fun render() {
            list.removeAllViews()
            val q = search.text.toString().trim()
            val shown = all.filter { q.isEmpty() || it.term.contains(q, true) }
                .sortedWith(compareByDescending<HandwritingEntity> { it.termKey == preferKey && preferKey.isNotEmpty() }.thenByDescending { it.updatedAt })
                .take(80)
            if (shown.isEmpty()) {
                list.addView(TextView(act).apply {
                    text = AppLang.t("هنوز دست‌خط سریعی ذخیره نشده است.", "No quick handwriting has been saved yet.")
                    setTextColor(secondary)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(24), 0, dp(24))
                })
                return
            }
            for (h in shown) {
                val row = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(8), dp(6), dp(8), dp(6))
                    background = GradientDrawable().apply {
                        setColor(surface)
                        cornerRadius = dp(10).toFloat()
                        setStroke(dp(if (h.termKey == preferKey && preferKey.isNotEmpty()) 2 else 1), if (h.termKey == preferKey && preferKey.isNotEmpty()) accent else secondary)
                    }
                }
                val shape = HandwritingCodec.decode(h.data)
                row.addView(MiniView(act, shape, textCol), LinearLayout.LayoutParams(dp(96), dp(52)).apply { marginEnd = dp(8) })
                val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
                col.addView(TextView(act).apply {
                    text = h.term
                    textSize = 18f
                    setTextColor(textCol)
                    typeface = if (WordForms.hasLatin(h.term) || WordForms.hasArabicScript(h.term)) Typeface.DEFAULT else glyphTf
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                })
                col.addView(TextView(act).apply {
                    text = sourceLabel(h.dictionaryName) + " • " + df.format(Date(h.updatedAt))
                    textSize = 11f
                    setTextColor(secondary)
                })
                row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                row.setOnClickListener {
                    if (shape != null) {
                        dialog.dismiss()
                        onPick(shape, h)
                    }
                }
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            }
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = render()
        })
        dialog = AlertDialog.Builder(act)
            .setTitle("⚡ " + AppLang.t("دست‌خط‌های سریع ذخیره‌شده", "Saved quick handwritings"))
            .setView(wrap)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog.showStyled()
        act.lifecycleScope.launch {
            val off = HandwritingQuickPrefs.disabledIds(act)
            all = runSafely { repo.quick() }.getOrNull().orEmpty().filter { it.id !in off }
            render()
        }
    }
}
