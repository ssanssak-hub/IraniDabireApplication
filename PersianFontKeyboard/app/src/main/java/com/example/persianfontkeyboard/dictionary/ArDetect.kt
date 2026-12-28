package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.showStyled
import kotlin.math.abs

/** تنظیمات تشخیص در «ترجمه AR» و جستجو با عکس کتیبه. */
object ArDetect {
    private const val PREFS = "ar_detect"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun auto(c: Context) = p(c).getBoolean("auto", true)
    private fun level(c: Context) = p(c).getInt("strict", 1).coerceIn(0, 2)
    private fun stability(c: Context) = p(c).getInt("stable", 1).coerceIn(0, 2)
    private fun box(c: Context) = p(c).getInt("box", 1).coerceIn(0, 3)
    fun minLetters(c: Context) = p(c).getInt("letters", 2).coerceIn(1, 4)
    fun qualityGate(c: Context) = p(c).getBoolean("quality", true)
    fun vibrate(c: Context) = p(c).getBoolean("vibrate", true)
    /** حذف لکه‌ها، خط‌کشی‌ها و لکه‌های توپر پیش از مقایسه با حروف. */
    fun cleanShapes(c: Context) = p(c).getBoolean("clean", true)
    fun setCleanShapes(c: Context, on: Boolean) = p(c).edit().putBoolean("clean", on).apply()

    /** حداقل شباهت یک نشانهٔ باستانی؛ [oneShot] (دکمهٔ تشخیص) کمی آسان‌گیرتر است. */
    fun minGlyph(c: Context, oneShot: Boolean): Float = floatArrayOf(0.50f, 0.60f, 0.68f)[level(c)] - if (oneShot) 0.05f else 0f

    /** حداقل اطمینان یک سطر لاتین (ML Kit). */
    fun minLatin(c: Context, oneShot: Boolean): Float = floatArrayOf(0.40f, 0.55f, 0.70f)[level(c)] - if (oneShot) 0.10f else 0f

    /** چند فریمِ هم‌خوان لازم است تا نتیجه پذیرفته شود. */
    fun votes(c: Context): Int = stability(c) + 1

    /** کادر نشانه‌گیری روی تصویر w×h. */
    fun roi(c: Context, w: Int, h: Int): Rect {
        val f = when (box(c)) {
            0 -> floatArrayOf(0.15f, 0.40f, 0.85f, 0.60f)
            2 -> floatArrayOf(0.03f, 0.15f, 0.97f, 0.85f)
            3 -> floatArrayOf(0f, 0f, 1f, 1f)
            else -> floatArrayOf(0.06f, 0.30f, 0.94f, 0.70f)
        }
        return Rect((w * f[0]).toInt(), (h * f[1]).toInt(), (w * f[2]).toInt(), (h * f[3]).toInt())
    }

    /** آیا این متنِ لاتین واقعاً شبیه نوشته است (نه نقش و خط‌خطی)؟ */
    fun looksLikeText(text: String, minLetters: Int): Boolean {
        val solid = text.filterNot { it.isWhitespace() }
        if (solid.isEmpty()) return false
        val letters = solid.count { it.isLetter() }
        if (letters < minLetters || letters < solid.length * 0.6f) return false
        // تکرار یک نویسه (|||||، llll) معمولاً نرده، راه‌راه یا بافت است
        return letters < 3 || solid.lowercase().toSet().size > 1
    }

    // ───────────────────────── کیفیت فریم ─────────────────────────

    enum class Problem { NONE, DARK, FLAT, BLURRY, MOVING }

    class Quality(val problem: Problem, val sharpness: Float)

    /** روشنایی، کنتراست، تیزی و لرزش ناحیهٔ کادر را می‌سنجد (روی نمونهٔ کوچک، سریع). */
    class FrameGate {
        private var previous: IntArray? = null

        fun check(bmp: Bitmap, roi: Rect): Quality {
            if (roi.width() < 20 || roi.height() < 20) return Quality(Problem.NONE, 0f)
            val w = 160
            val h = (w * roi.height() / roi.width()).coerceIn(20, 240)
            val crop = Bitmap.createBitmap(bmp, roi.left, roi.top, roi.width(), roi.height())
            val small = Bitmap.createScaledBitmap(crop, w, h, true)
            val px = IntArray(w * h)
            small.getPixels(px, 0, w, 0, 0, w, h)
            val g = IntArray(px.size) { i ->
                (Color.red(px[i]) * 30 + Color.green(px[i]) * 59 + Color.blue(px[i]) * 11) / 100
            }
            val mean = g.average()
            var variance = 0.0
            for (v in g) variance += (v - mean) * (v - mean)
            variance /= g.size
            var lap = 0.0
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                val l = 4 * g[i] - g[i - 1] - g[i + 1] - g[i - w] - g[i + w]
                lap += (l * l).toDouble()
            }
            val sharp = (lap / ((w - 2) * (h - 2))).toFloat()
            val old = previous
            previous = g
            var motion = 0.0
            if (old != null && old.size == g.size) {
                for (i in g.indices) motion += abs(g[i] - old[i])
                motion /= g.size
            }
            val problem = when {
                mean < 35 -> Problem.DARK
                variance < 14 * 14 -> Problem.FLAT
                motion > 24 -> Problem.MOVING
                sharp < 70f -> Problem.BLURRY
                else -> Problem.NONE
            }
            return Quality(problem, sharp)
        }
    }

    fun message(problem: Problem): String = when (problem) {
        Problem.DARK -> AppLang.t("تصویر تاریک است؛ چراغ را روشن کنید.", "The picture is dark; turn on the light.")
        Problem.FLAT -> AppLang.t("نوشته‌ای در کادر نیست؛ کادر را روی متن ببرید.", "No writing in the box; move the box onto text.")
        Problem.BLURRY -> AppLang.t("تصویر تار است؛ روی صفحه بزنید تا فوکوس شود.", "The picture is blurry; tap the screen to focus.")
        Problem.MOVING -> AppLang.t("گوشی را ثابت نگه دارید…", "Hold the phone still…")
        Problem.NONE -> ""
    }

    // ───────────────────────── پایدارسازی نتیجه ─────────────────────────

    enum class Step { ACCEPT, PENDING, KEEP, CLEAR }

    /** نتیجه وقتی پذیرفته می‌شود که در چند فریم اخیر تقریباً یکسان خوانده شود؛ یک فریم خالی آن را پاک نمی‌کند. */
    class Stabilizer {
        private val history = ArrayDeque<String>()
        private var empties = 0
        var count = 0
            private set

        fun reset() {
            history.clear(); empties = 0; count = 0
        }

        fun offer(text: String, votes: Int): Step {
            if (text.isBlank()) {
                count = 0
                if (++empties < 5) return Step.KEEP
                history.clear()
                return Step.CLEAR
            }
            empties = 0
            history.addLast(text)
            while (history.size > votes + 2) history.removeFirst()
            count = history.count { similarity(it, text) >= 0.7f }
            return if (count >= votes) Step.ACCEPT else Step.PENDING
        }

        companion object {
            fun similarity(a: String, b: String): Float {
                if (a == b) return 1f
                val x = a.take(120)
                val y = b.take(120)
                if (x.isEmpty() || y.isEmpty()) return 0f
                var prev = IntArray(y.length + 1) { it }
                var cur = IntArray(y.length + 1)
                for (i in 1..x.length) {
                    cur[0] = i
                    for (j in 1..y.length) {
                        cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (x[i - 1] == y[j - 1]) 0 else 1)
                    }
                    val t = prev; prev = cur; cur = t
                }
                return 1f - prev[y.length].toFloat() / maxOf(x.length, y.length)
            }
        }
    }

    // ───────────────────────── پنجرهٔ تنظیمات ─────────────────────────

    fun showSettings(c: Context, changed: () -> Unit) {
        val d = c.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val col = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        fun title(t: String) = col.addView(TextView(c).apply {
            text = t; textSize = 14f; setPadding(0, dp(12), 0, dp(2))
        })
        fun choice(head: String, names: List<String>, current: Int, save: (Int) -> Unit) {
            title(head)
            val group = RadioGroup(c)
            names.forEachIndexed { i, n ->
                group.addView(RadioButton(c).apply { id = i + 1; text = n })
            }
            group.check(current + 1)
            group.setOnCheckedChangeListener { _, id -> save(id - 1); changed() }
            col.addView(group)
        }
        fun check(t: String, on: Boolean, save: (Boolean) -> Unit) = col.addView(CheckBox(c).apply {
            text = t; isChecked = on
            setOnCheckedChangeListener { _, v -> save(v); changed() }
        })
        fun put(key: String, v: Int) = p(c).edit().putInt(key, v).apply()

        choice(
            AppLang.t("حالت تشخیص", "Detection mode"),
            listOf(AppLang.t("خودکار (پیوسته)", "Automatic (continuous)"), AppLang.t("دستی (فقط با دکمهٔ تشخیص)", "Manual (only with the Detect button)")),
            if (auto(c)) 0 else 1
        ) { p(c).edit().putBoolean("auto", it == 0).apply() }
        choice(
            AppLang.t("سخت‌گیری (چه چیزی حرف حساب شود)", "Strictness (what counts as a letter)"),
            listOf(AppLang.t("آسان‌گیر (کتیبهٔ فرسوده)", "Lenient (worn inscriptions)"), AppLang.t("متعادل", "Balanced"), AppLang.t("سخت‌گیر (فقط حروف واضح)", "Strict (clear letters only)")),
            level(c)
        ) { put("strict", it) }
        choice(
            AppLang.t("پایداری پیش از نمایش", "Stability before showing"),
            listOf(AppLang.t("سریع", "Fast"), AppLang.t("متعادل", "Balanced"), AppLang.t("دقیق", "Careful")),
            stability(c)
        ) { put("stable", it) }
        choice(
            AppLang.t("اندازهٔ کادر تشخیص", "Detection box size"),
            listOf(AppLang.t("کوچک (یک سطر)", "Small (one line)"), AppLang.t("متوسط", "Medium"), AppLang.t("بزرگ", "Large"), AppLang.t("کل تصویر", "Whole picture")),
            box(c)
        ) { put("box", it) }
        choice(
            AppLang.t("کمترین تعداد حرف", "Minimum number of letters"),
            listOf("1", "2", "3", "4"), minLetters(c) - 1
        ) { put("letters", it + 1) }
        check(AppLang.t("تصویر تاریک، تار یا لرزان را نخوان", "Skip dark, blurry or shaky frames"), qualityGate(c)) {
            p(c).edit().putBoolean("quality", it).apply()
        }
        check(AppLang.t("لکه‌ها و شکل‌های غیرحرف را نادیده بگیر", "Ignore specks and non-letter shapes"), cleanShapes(c)) { setCleanShapes(c, it) }
        check(AppLang.t("لرزش کوتاه هنگام تشخیص", "Short vibration on detection"), vibrate(c)) {
            p(c).edit().putBoolean("vibrate", it).apply()
        }

        AlertDialog.Builder(c)
            .setTitle(AppLang.t("تنظیمات تشخیص", "Detection settings"))
            .setView(ScrollView(c).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("پیش‌فرض‌ها", "Defaults")) { _, _ -> p(c).edit().clear().apply(); changed() }
            .showStyled()
    }
}
