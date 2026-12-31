package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Layout
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.LeadingMarginSpan
import android.text.style.LineHeightSpan
import android.text.style.MetricAffectingSpan
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

/**
 * تنظیمات مشترک متن در ویرایشگر اصلی، تبدیل دبیره و طراحی آزاد.
 *
 * نکته: [effect] فقط «ضخیم/ایتالیک» را نگه می‌دارد (۰ تا ۳)؛ زیرخط و خط‌خورده در [decoration]
 * جدا و قابل‌ترکیب‌اند. مقدارهای قدیمی ۴ (زیرخط) و ۵ (خط‌خورده) در [normalized] به آن تبدیل می‌شوند.
 */
data class TextSettings(
    val alignment: Int = 0, // 0 راست/خودکار، 1 وسط، 2 چپ، 3 دوطرفه
    val lineSpacing: Float = 0f, // فاصلهٔ اضافهٔ بین خطوط، بر حسب dp
    val lineNumbering: Boolean = false,
    val lineLettering: Boolean = false, // نمایش حروف کنار ابتدای هر بند
    val lineLetterMode: Int = 0, // 0 = الفبای خودکار، 1 = حرف سفارشی
    val lineLetterCustom: String = "a", // حرف انتخابی/سفارشی
    val lineLabelOrder: Int = 0, // 0 = عدد سپس حرف، 1 = حرف سپس عدد
    val effect: Int = 0, // 0 معمولی، 1 ضخیم، 2 ایتالیک، 3 ضخیم + ایتالیک
    val shadow: Boolean = false,
    val shadowRadius: Float = 5f,
    val shadowDx: Float = 2f,
    val shadowDy: Float = 2f,
    val shadowColor: Int = Color.DKGRAY,
    val fancyScale: Int = 0, // اندازهٔ فانتزی حروف؛ نام‌ها در fancyLabels
    // ---- گزینه‌های تازه ----
    val lineSpacingMult: Float = 1f, // ضریب ارتفاع خط
    val letterSpacing: Float = 0f, // فاصلهٔ بین حروف بر حسب em
    val decoration: Int = 0, // بیت ۱ = زیرخط، بیت ۲ = خط‌خورده
    val colorEffect: Int = 0, // افکت رنگ؛ نام‌ها در colorEffectLabels
    val colorA: Int = 0xFFD32F2F.toInt(),
    val colorB: Int = 0xFF1565C0.toInt(),
    val colorC: Int = 0xFFFFC107.toInt(),
    /** رنگ پایهٔ «تک‌رنگ»؛ صفر یعنی رنگ فعلی برنامه حفظ شود. */
    val textColor: Int = 0,
    val highlight: Boolean = false,
    val highlightColor: Int = 0x80FFEB3B.toInt(),
    // ---- گزینه‌های نسخهٔ دوم ----
    val outlineWidth: Float = 0f, // ضخامت دورخط حروف (dp)؛ فقط در طراحی آزاد دیده می‌شود
    val outlineColor: Int = 0xFF000000.toInt(),
    val wordSpacing: Float = 0f, // فاصلهٔ اضافهٔ بین کلمه‌ها (dp)؛ اندروید ۱۰ به بالا
    val indentFirst: Float = 0f, // تورفتگی خط اول هر بند (dp)
    val indentRest: Float = 0f, // تورفتگی کل بند (dp)
    val paragraphGap: Float = 0f, // فاصلهٔ بین بندها (dp)
    val textAlpha: Int = 100, // شفافیت متن به درصد (۱۰ تا ۱۰۰)
    val gradientAngle: Int = 0, // زاویهٔ گرادیان پیوسته (۰ تا ۱۸۰ درجه)
    /**
     * اندازهٔ فونت بر حسب sp — همان مقدار TextSizeManager صفحهٔ اصلی.
     * با تغییر در تنظیمات متن یا اسلایدر صفحهٔ اصلی هر دو همیشه یکی می‌مانند.
     */
    val textSizeSp: Float = TextSizeManager.DEFAULT_SP,
    /** سبک‌های اضافه (بیتی): ۱ توخالی، ۲ خیلی ضخیم، ۴ کشیده، ۸ فشرده، ۱۶ مایل به چپ. */
    val styleExtra: Int = 0
) {
    val underline: Boolean get() = decoration and 1 != 0
    val strike: Boolean get() = decoration and 2 != 0
    val bold: Boolean get() = effect == 1 || effect == 3
    val italic: Boolean get() = effect == 2 || effect == 3

    /** مقدارهای قدیمی را به قالب تازه می‌برد و مقدارهای بیرون از بازه را اصلاح می‌کند. */
    fun normalized(): TextSettings {
        var e = effect
        var d = decoration
        if (e == 4) { e = 0; d = d or 1 }
        if (e == 5) { e = 0; d = d or 2 }
        return copy(
            effect = e.coerceIn(0, 3),
            lineLetterMode = lineLetterMode.coerceIn(0, 1),
            lineLetterCustom = normalizeLineLetter(lineLetterCustom),
            lineLabelOrder = lineLabelOrder.coerceIn(0, 1),
            decoration = d and 3,
            styleExtra = styleExtra and 31,
            alignment = alignment.coerceIn(0, 3),
            lineSpacing = lineSpacing.coerceIn(0f, 40f),
            lineSpacingMult = lineSpacingMult.coerceIn(0.6f, 3f),
            letterSpacing = letterSpacing.coerceIn(0f, 0.6f),
            shadowRadius = shadowRadius.coerceIn(0f, 40f),
            shadowDx = shadowDx.coerceIn(-30f, 30f),
            shadowDy = shadowDy.coerceIn(-30f, 30f),
            fancyScale = fancyScale.coerceIn(0, fancyLabels.size - 1),
            colorEffect = colorEffect.coerceIn(0, colorEffectLabels.size - 1),
            textColor = textColor,
            outlineWidth = outlineWidth.coerceIn(0f, 8f),
            wordSpacing = wordSpacing.coerceIn(0f, 24f),
            indentFirst = indentFirst.coerceIn(0f, 60f),
            indentRest = indentRest.coerceIn(0f, 60f),
            paragraphGap = paragraphGap.coerceIn(0f, 40f),
            textAlpha = textAlpha.coerceIn(10, 100),
            gradientAngle = gradientAngle.coerceIn(0, 180),
            textSizeSp = textSizeSp.coerceIn(TextSizeManager.MIN_SP, 60f)
        )
    }

    companion object {
        private const val PREFS = "text_settings"
        private const val A = "alignment"
        private const val LS = "line_spacing"
        private const val LN = "line_numbering"
        private const val LL = "line_lettering"
        private const val LLM = "line_letter_mode"
        private const val LLC = "line_letter_custom"
        private const val LLO = "line_label_order"
        private const val EF = "effect"
        private const val SH = "shadow"
        private const val SR = "shadow_radius"
        private const val DX = "shadow_dx"
        private const val DY = "shadow_dy"
        private const val SC = "shadow_color"
        private const val FS = "fancy_scale"
        private const val LM = "line_spacing_mult"
        private const val LT = "letter_spacing"
        private const val DC = "decoration"
        private const val CE = "color_effect"
        private const val CA = "color_a"
        private const val CB = "color_b"
        private const val CC = "color_c"
        private const val TC = "text_color"
        private const val HL = "highlight"
        private const val HC = "highlight_color"
        private const val OW = "outline_width"
        private const val OC = "outline_color"
        private const val WS = "word_spacing"
        private const val IF = "indent_first"
        private const val IR = "indent_rest"
        private const val PG = "paragraph_gap"
        private const val TA = "text_alpha"
        private const val GA = "gradient_angle"
        private const val TS = "text_size_sp"
        private const val SX = "style_extra"
        private const val USER_PRESETS = "user_presets"
        private const val MAX_USER_PRESETS = 20

        val fancyLabels = listOf(
            AppLang.t("معمولی", "Normal"), AppLang.t("وسط کلمه بزرگ‌تر", "Larger middle of word"), AppLang.t("وسط کلمه کوچک‌تر", "Smaller middle of word"), AppLang.t("موجی", "Wavy"), AppLang.t("تاج کلاسیک", "Classic crown"),
            AppLang.t("حرف اول بزرگ", "Large first letter"), AppLang.t("حرف آخر بزرگ", "Large last letter"), AppLang.t("کلمه‌های متناوب (بزرگ/کوچک)", "Alternating words (large/small)"),
            AppLang.t("پلکانی صعودی", "Rising steps"), AppLang.t("پلکانی نزولی", "Falling steps"), AppLang.t("کلمهٔ اول بزرگ", "Large first word"),
            AppLang.t("زیگزاگ", "Zigzag"), AppLang.t("موج نرم", "Soft wave"), AppLang.t("حروف تصادفی‌اندازه", "Random letter sizes"),
            AppLang.t("دو سر کلمه بزرگ", "Large word ends"), AppLang.t("کوه (وسط بلند)", "Mountain (tall middle)"),
            AppLang.t("دره (وسط کوتاه)", "Valley (short middle)"), AppLang.t("سرآغاز (نخستین حرف بسیار بزرگ)", "Drop capital (very large first letter)"),
            AppLang.t("خط اول بزرگ (عنوان)", "Large first line (title)"), AppLang.t("کلمهٔ آخر بزرگ", "Large last word")
        )

        val colorEffectLabels = listOf(
            AppLang.t("تک‌رنگ", "Solid color"), AppLang.t("کلمه‌های دورنگ متناوب", "Alternating two-color words"), AppLang.t("رنگین‌کمان کلمه‌ها", "Word rainbow"),
            AppLang.t("رنگین‌کمان حروف", "Letter rainbow"), AppLang.t("گرادیان دورنگ", "Two-color gradient"), AppLang.t("حروف دورنگ متناوب", "Alternating two-color letters"),
            AppLang.t("گرادیان پیوسته", "Continuous gradient"), AppLang.t("گرادیان سه‌رنگ", "Three-color gradient"), AppLang.t("رنگین‌کمان پاستلی", "Pastel rainbow"),
            AppLang.t("آتش", "Fire"), AppLang.t("اقیانوس", "Ocean"), AppLang.t("نئون سه‌رنگ", "Three-color neon"),
            AppLang.t("غروب", "Sunset"), AppLang.t("یخ", "Ice"), AppLang.t("طلایی درخشان", "Shiny gold"),
            AppLang.t("جنگل", "Forest"), AppLang.t("انار", "Pomegranate"), AppLang.t("فیروزه", "Turquoise"),
            AppLang.t("نقره‌ای", "Silver"), AppLang.t("شفق", "Aurora"), AppLang.t("کهکشان", "Galaxy"), AppLang.t("زعفران", "Saffron")
        )

        val alignLabels = listOf(AppLang.t("راست", "Right"), AppLang.t("وسط", "Center"), AppLang.t("چپ", "Left"), AppLang.t("دوطرفه", "Justify"))

        private fun normalizeLineLetter(value: String): String {
            val trimmed = value.trim()
            if (trimmed.isEmpty()) return "a"
            val cp = trimmed.codePointAt(0)
            return String(Character.toChars(cp))
        }

        /** بررسی سبک برای مسیرهای پرتکرار (اسکرول و تایپ): آیا شماره یا حرف سطر روشن است؟ */
        fun hasLineLabels(context: Context): Boolean {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return p.getBoolean(LN, false) || p.getBoolean(LL, false)
        }

        fun load(context: Context): TextSettings {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return TextSettings(
                alignment = p.getInt(A, 0), lineSpacing = p.getFloat(LS, 0f),
                lineNumbering = p.getBoolean(LN, false),
                lineLettering = p.getBoolean(LL, false),
                lineLetterMode = p.getInt(LLM, 0),
                lineLetterCustom = p.getString(LLC, "a") ?: "a",
                lineLabelOrder = p.getInt(LLO, 0),
                effect = p.getInt(EF, 0),
                shadow = p.getBoolean(SH, false), shadowRadius = p.getFloat(SR, 5f),
                shadowDx = p.getFloat(DX, 2f), shadowDy = p.getFloat(DY, 2f),
                shadowColor = p.getInt(SC, Color.DKGRAY), fancyScale = p.getInt(FS, 0),
                lineSpacingMult = p.getFloat(LM, 1f), letterSpacing = p.getFloat(LT, 0f),
                decoration = p.getInt(DC, 0), colorEffect = p.getInt(CE, 0),
                colorA = p.getInt(CA, 0xFFD32F2F.toInt()), colorB = p.getInt(CB, 0xFF1565C0.toInt()),
                colorC = p.getInt(CC, 0xFFFFC107.toInt()), // منبع اصلی رنگ TextColorManager است (مثل اندازه)؛ مقدار ذخیره‌شده ممکن است قدیمی باشد
                textColor = TextColorManager.customColor(context)
                    ?: if (p.getInt(TC, 1) == 0) 0 else TextColorManager.getColor(context),
                highlight = p.getBoolean(HL, false), highlightColor = p.getInt(HC, 0x80FFEB3B.toInt()),
                outlineWidth = p.getFloat(OW, 0f), outlineColor = p.getInt(OC, 0xFF000000.toInt()),
                wordSpacing = p.getFloat(WS, 0f), indentFirst = p.getFloat(IF, 0f),
                indentRest = p.getFloat(IR, 0f), paragraphGap = p.getFloat(PG, 0f),
                textAlpha = p.getInt(TA, 100), gradientAngle = p.getInt(GA, 0),
                textSizeSp = TextSizeManager.get(context),
                styleExtra = p.getInt(SX, 0)
            ).normalized()
        }

        fun save(context: Context, s: TextSettings) {
            val n = s.normalized()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(A, n.alignment).putFloat(LS, n.lineSpacing)
                .putBoolean(LN, n.lineNumbering)
                .putBoolean(LL, n.lineLettering)
                .putInt(LLM, n.lineLetterMode)
                .putString(LLC, n.lineLetterCustom)
                .putInt(LLO, n.lineLabelOrder)
                .putInt(EF, n.effect)
                .putBoolean(SH, n.shadow).putFloat(SR, n.shadowRadius)
                .putFloat(DX, n.shadowDx).putFloat(DY, n.shadowDy)
                .putInt(SC, n.shadowColor).putInt(FS, n.fancyScale)
                .putFloat(LM, n.lineSpacingMult).putFloat(LT, n.letterSpacing)
                .putInt(DC, n.decoration).putInt(CE, n.colorEffect)
                .putInt(CA, n.colorA).putInt(CB, n.colorB).putInt(CC, n.colorC).putInt(TC, n.textColor)
                .putBoolean(HL, n.highlight).putInt(HC, n.highlightColor)
                .putFloat(OW, n.outlineWidth).putInt(OC, n.outlineColor)
                .putFloat(WS, n.wordSpacing).putFloat(IF, n.indentFirst)
                .putFloat(IR, n.indentRest).putFloat(PG, n.paragraphGap)
                .putInt(TA, n.textAlpha).putInt(GA, n.gradientAngle)
                .putFloat(TS, n.textSizeSp).putInt(SX, n.styleExtra).apply()
            // همان منبع واحد صفحهٔ اصلی
            TextSizeManager.set(context, n.textSizeSp)
        }

        /** فقط «تراز» را ذخیره می‌کند (برای میانبر «تراز متن»)؛ بقیهٔ تنظیمات متن دست‌نخورده می‌مانند. */
        fun saveAlignment(context: Context, alignment: Int) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(A, alignment.coerceIn(0, 3)).apply()
        }

        // ---------- پیش‌تنظیم‌های شخصی ----------

        fun toJson(s: TextSettings): JSONObject = JSONObject().apply {
            put(A, s.alignment); put(LS, s.lineSpacing.toDouble()); put(LN, s.lineNumbering)
            put(LL, s.lineLettering); put(LLM, s.lineLetterMode); put(LLC, s.lineLetterCustom); put(LLO, s.lineLabelOrder)
            put(EF, s.effect); put(SH, s.shadow); put(SR, s.shadowRadius.toDouble())
            put(DX, s.shadowDx.toDouble()); put(DY, s.shadowDy.toDouble()); put(SC, s.shadowColor)
            put(FS, s.fancyScale); put(LM, s.lineSpacingMult.toDouble()); put(LT, s.letterSpacing.toDouble())
            put(DC, s.decoration); put(CE, s.colorEffect); put(CA, s.colorA); put(CB, s.colorB); put(CC, s.colorC); put(TC, s.textColor)
            put(HL, s.highlight); put(HC, s.highlightColor); put(OW, s.outlineWidth.toDouble())
            put(OC, s.outlineColor); put(WS, s.wordSpacing.toDouble()); put(IF, s.indentFirst.toDouble())
            put(IR, s.indentRest.toDouble()); put(PG, s.paragraphGap.toDouble()); put(TA, s.textAlpha)
            put(GA, s.gradientAngle); put(TS, s.textSizeSp.toDouble()); put(SX, s.styleExtra)
        }

        fun fromJson(o: JSONObject): TextSettings = TextSettings(
            alignment = o.optInt(A, 0), lineSpacing = o.optDouble(LS, 0.0).toFloat(),
            lineNumbering = o.optBoolean(LN, false),
            lineLettering = o.optBoolean(LL, false),
            lineLetterMode = o.optInt(LLM, 0),
            lineLetterCustom = o.optString(LLC, "a"),
            lineLabelOrder = o.optInt(LLO, 0),
            effect = o.optInt(EF, 0),
            shadow = o.optBoolean(SH, false), shadowRadius = o.optDouble(SR, 5.0).toFloat(),
            shadowDx = o.optDouble(DX, 2.0).toFloat(), shadowDy = o.optDouble(DY, 2.0).toFloat(),
            shadowColor = o.optInt(SC, Color.DKGRAY), fancyScale = o.optInt(FS, 0),
            lineSpacingMult = o.optDouble(LM, 1.0).toFloat(), letterSpacing = o.optDouble(LT, 0.0).toFloat(),
            decoration = o.optInt(DC, 0), colorEffect = o.optInt(CE, 0),
            colorA = o.optInt(CA, 0xFFD32F2F.toInt()), colorB = o.optInt(CB, 0xFF1565C0.toInt()),
            colorC = o.optInt(CC, 0xFFFFC107.toInt()), textColor = o.optInt(TC, 0),
            highlight = o.optBoolean(HL, false), highlightColor = o.optInt(HC, 0x80FFEB3B.toInt()),
            outlineWidth = o.optDouble(OW, 0.0).toFloat(), outlineColor = o.optInt(OC, 0xFF000000.toInt()),
            wordSpacing = o.optDouble(WS, 0.0).toFloat(), indentFirst = o.optDouble(IF, 0.0).toFloat(),
            indentRest = o.optDouble(IR, 0.0).toFloat(), paragraphGap = o.optDouble(PG, 0.0).toFloat(),
            textAlpha = o.optInt(TA, 100), gradientAngle = o.optInt(GA, 0),
            textSizeSp = o.optDouble(TS, TextSizeManager.DEFAULT_SP.toDouble()).toFloat(),
            styleExtra = o.optInt(SX, 0)
        ).normalized()

        fun userPresets(context: Context): List<Pair<String, TextSettings>> {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(USER_PRESETS, null)
                ?: return emptyList()
            return try {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    val name = o.optString("name")
                    val data = o.optJSONObject("s") ?: return@mapNotNull null
                    if (name.isBlank()) null else name to fromJson(data)
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        private fun writeUserPresets(context: Context, list: List<Pair<String, TextSettings>>) {
            val arr = JSONArray()
            for ((name, s) in list) arr.put(JSONObject().put("name", name).put("s", toJson(s)))
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(USER_PRESETS, arr.toString()).apply()
        }

        /** اگر نامی تکراری باشد، همان پیش‌تنظیم جایگزین می‌شود. false یعنی ظرفیت پر است. */
        fun addUserPreset(context: Context, name: String, s: TextSettings): Boolean {
            val list = userPresets(context).filter { it.first != name }.toMutableList()
            if (list.size >= MAX_USER_PRESETS) return false
            list.add(name to s.normalized())
            writeUserPresets(context, list)
            return true
        }

        fun deleteUserPreset(context: Context, name: String) {
            writeUserPresets(context, userPresets(context).filter { it.first != name })
        }

        fun alignmentGravity(s: TextSettings): Int = when (s.alignment) {
            1 -> Gravity.CENTER_HORIZONTAL
            2 -> Gravity.START
            3 -> Gravity.FILL_HORIZONTAL
            else -> Gravity.END
        }

        fun alignmentLabel(s: TextSettings) = alignLabels.getOrElse(s.alignment) { AppLang.t("راست", "Right") }

        fun effectLabel(s: TextSettings): String {
            val parts = ArrayList<String>()
            if (s.bold) parts.add(AppLang.t("ضخیم", "Bold"))
            if (s.italic) parts.add(AppLang.t("ایتالیک", "Italic"))
            if (s.underline) parts.add(AppLang.t("زیرخط", "Underline"))
            if (s.strike) parts.add(AppLang.t("خط‌خورده", "Strikethrough"))
            return if (parts.isEmpty()) AppLang.t("معمولی", "Normal") else parts.joinToString(" + ")
        }

        fun fancyLabel(s: TextSettings) = fancyLabels.getOrElse(s.fancyScale) { AppLang.t("معمولی", "Normal") }
    }
}

// نشانگرهای span؛ فقط همین‌ها پاک و دوباره ساخته می‌شوند تا spanهای کیبورد/IME خراب نشوند.
private class TsFancySpan(scale: Float) : RelativeSizeSpan(scale)
private class TsColorSpan(color: Int) : ForegroundColorSpan(color)
private class TsBgSpan(color: Int) : BackgroundColorSpan(color)
private class TsUnderlineSpan : UnderlineSpan()
private class TsStrikeSpan : StrikethroughSpan()
private class TsIndentSpan(first: Int, rest: Int) : LeadingMarginSpan.Standard(first, rest)

/** افزودن فاصله پس از آخرین سطرِ هر بند (فقط بندهایی که با خط جدید تمام می‌شوند). */
private class TsGapSpan(private val gap: Int) : LineHeightSpan {
    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: Paint.FontMetricsInt) {
        val sp = text as? Spanned ?: return
        if (end >= sp.getSpanEnd(this)) {
            fm.descent += gap
            fm.bottom += gap
        }
    }
}

private class TsWordSpacingSpan(private val px: Float) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) = set(tp)
    override fun updateMeasureState(tp: TextPaint) = set(tp)
    private fun set(tp: TextPaint) {
        if (Build.VERSION.SDK_INT >= 29) tp.wordSpacing = px
    }
}

/** شفافیت کلی متن؛ باید آخرین span رنگ باشد تا روی رنگ‌های دیگر هم اثر بگذارد. */
private class TsStyleSpan(private val bits: Int) : MetricAffectingSpan() {
    override fun updateDrawState(tp: TextPaint) {
        shape(tp)
        if (bits and 3 != 0) {
            val hollow = bits and 1 != 0
            tp.style = if (hollow) Paint.Style.STROKE else Paint.Style.FILL_AND_STROKE
            tp.strokeWidth = tp.textSize * (if (hollow) 0.025f else 0.045f)
        }
    }
    override fun updateMeasureState(tp: TextPaint) = shape(tp)
    private fun shape(tp: TextPaint) {
        if (bits and 4 != 0) tp.textScaleX = tp.textScaleX * 1.3f
        if (bits and 8 != 0) tp.textScaleX = tp.textScaleX * 0.75f
        if (bits and 16 != 0) tp.textSkewX = 0.25f
    }
}
private class TsAlphaSpan(private val percent: Int) : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint) {
        tp.alpha = tp.alpha * percent / 100
    }
}

/** گرادیان پیوسته روی کل متن با زاویهٔ دلخواه. */
private class TsGradient3Span(a: Int, b: Int, c: Int, angle: Int, w: Float, h: Float) : CharacterStyle() {
    private val shader: Shader
    init {
        val rad = Math.toRadians(angle.toDouble())
        val dx = (cos(rad) * w.coerceAtLeast(1f)).toFloat()
        val dy = (sin(rad) * h.coerceAtLeast(1f)).toFloat()
        shader = LinearGradient(
            0f, 0f, if (dx == 0f && dy == 0f) 1f else dx, dy,
            intArrayOf(a, b, c), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP
        )
    }
    override fun updateDrawState(tp: TextPaint) { tp.shader = shader }
}

private class TsGradientSpan(a: Int, b: Int, angle: Int, w: Float, h: Float) : CharacterStyle() {
    private val shader: Shader
    init {
        val rad = Math.toRadians(angle.toDouble())
        val dx = (cos(rad) * w.coerceAtLeast(1f)).toFloat()
        val dy = (sin(rad) * h.coerceAtLeast(1f)).toFloat()
        shader = LinearGradient(0f, 0f, if (dx == 0f && dy == 0f) 1f else dx, dy, a, b, Shader.TileMode.CLAMP)
    }
    override fun updateDrawState(tp: TextPaint) {
        tp.shader = shader
    }
}

object TextSettingsApplier {

    /** برای هر View: (فونت پایه، فونت ساخته‌شده، سبک)؛ تا ضخیم/ایتالیک بعد از خاموش‌شدن واقعاً برگردد. */
    private val faceCache = java.util.WeakHashMap<TextView, Triple<Typeface, Typeface?, Int>>()

    /** حد حروف برای افکت‌های حرف‌به‌حرف؛ برای متن‌های بلند کلمه‌به‌کلمه اعمال می‌شود. */
    private const val LETTER_LEVEL_LIMIT = 1500

    fun apply(view: TextView, settings: TextSettings) {
        val s = settings.normalized()
        val density = view.resources.displayMetrics.density
        // اندازهٔ فونت مشترک با اسلایدر صفحهٔ اصلی (TextSizeManager)
        // textSize به پیکسل است؛ مقایسه با آستانه برای جلوگیری از ست مکرر
        val currentSp = view.textSize / density
        if (!MainMenuApply.ownsSize(view) && kotlin.math.abs(currentSp - s.textSizeSp) > 0.15f) {
            view.textSize = s.textSizeSp
        }
        // ویرایشگر اصلی: «راست/خودکار» در خط چپ‌به‌راست از چپ می‌ماند تا با نوشتن اولین حرف مکان‌نما به راست نپرد
        val autoLtr = view.id == R.id.textDisplay && s.alignment == 0 && view.textDirection == View.TEXT_DIRECTION_LTR
        view.gravity = view.gravity and Gravity.VERTICAL_GRAVITY_MASK or
            if (autoLtr) Gravity.START else TextSettings.alignmentGravity(s)
        view.setLineSpacing(s.lineSpacing * density, s.lineSpacingMult)
        if (view.letterSpacing != s.letterSpacing) view.letterSpacing = s.letterSpacing
        if (Build.VERSION.SDK_INT >= 26) {
            // setJustificationMode حتی با مقدار تکراری کل چیدمان متن را از نو می‌سازد؛ فقط هنگام تغییر
            val justify =
                if (s.alignment == 3) Layout.JUSTIFICATION_MODE_INTER_WORD else Layout.JUSTIFICATION_MODE_NONE
            if (view.justificationMode != justify) view.justificationMode = justify
        }
        view.setShadowLayer(
            if (s.shadow) s.shadowRadius.coerceAtLeast(0.01f) else 0f,
            if (s.shadow) s.shadowDx else 0f,
            if (s.shadow) s.shadowDy else 0f,
            s.shadowColor
        )
        applyTypeface(view, s)
        applySpans(view, s)
    }

    private fun gradientWidth(view: TextView): Float {
        val w = view.width - view.paddingLeft - view.paddingRight
        return (if (w > 0) w else view.resources.displayMetrics.widthPixels).toFloat()
    }

    private fun applyTypeface(view: TextView, s: TextSettings) {
        val style = when (s.effect) {
            1 -> Typeface.BOLD
            2 -> Typeface.ITALIC
            3 -> Typeface.BOLD_ITALIC
            else -> Typeface.NORMAL
        }
        val cached = faceCache[view]
        val current = view.typeface
        // اگر فونتِ فعلی همان است که خودمان ساخته‌ایم، پایهٔ اصلی را از کش برمی‌داریم (نه نسخهٔ ضخیم‌شده)
        val base = if (cached != null && current === cached.second) cached.first else (current ?: Typeface.DEFAULT)
        if (cached != null && cached.first === base && cached.third == style && current === cached.second) return
        view.setTypeface(base, style)
        faceCache[view] = Triple(base, view.typeface, style)
    }

    /**
     * @param scale تبدیل dp به پیکسلِ همان سطحِ رسم (در بوم طراحی آزاد بزرگ‌تر از صفحه است)
     * @param width عرض و ارتفاع تقریبی متن، فقط برای گرادیان پیوسته
     */
    fun applySpansTo(
        text: Spannable, settings: TextSettings, alpha: Int = 255,
        scale: Float = 1f, width: Float = 0f, height: Float = 0f
    ) {
        applySpansInternal(text, settings.normalized(), alpha, scale, width, height)
    }

    private fun applySpans(view: TextView, settings: TextSettings) {
        val e: Spannable = when (val value = view.text) {
            is Spannable -> value
            else -> android.text.SpannableStringBuilder(value)
        }
        if (view.text !is Spannable) view.text = e
        val density = view.resources.displayMetrics.density
        val h = (view.layout?.height ?: view.height).toFloat()
        applySpansInternal(e, settings, 255, density, gradientWidth(view), h)
    }

    private const val FLAGS = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE

    private fun withAlpha(color: Int, alpha: Int): Int {
        if (alpha >= 255) return color
        val a = (Color.alpha(color) * alpha.coerceIn(0, 255) / 255)
        return (color and 0x00FFFFFF) or (a shl 24)
    }

    private fun applySpansInternal(e: Spannable, s: TextSettings, alpha: Int, scale: Float, gw: Float, gh: Float) {
        e.getSpans(0, e.length, TsFancySpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsColorSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsBgSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsUnderlineSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsStrikeSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsIndentSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsGapSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsWordSpacingSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsAlphaSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsStyleSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsGradientSpan::class.java).forEach { e.removeSpan(it) }
        e.getSpans(0, e.length, TsGradient3Span::class.java).forEach { e.removeSpan(it) }
        if (e.isEmpty()) return
        val text = e.toString()
        if (s.highlight) e.setSpan(TsBgSpan(withAlpha(s.highlightColor, alpha)), 0, e.length, FLAGS)
        if (s.underline) e.setSpan(TsUnderlineSpan(), 0, e.length, FLAGS)
        if (s.strike) e.setSpan(TsStrikeSpan(), 0, e.length, FLAGS)
        when (s.colorEffect) {
            6 -> e.setSpan(
                TsGradientSpan(withAlpha(s.colorA, alpha), withAlpha(s.colorB, alpha), s.gradientAngle, gw, gh),
                0, e.length, FLAGS
            )
            7 -> e.setSpan(
                TsGradient3Span(withAlpha(s.colorA, alpha), withAlpha(s.colorB, alpha), withAlpha(s.colorC, alpha), s.gradientAngle, gw, gh),
                0, e.length, FLAGS
            )
            else -> applyColorEffect(e, text, s, alpha)
        }
        applyParagraphs(e, text, s, scale)
        if (s.wordSpacing > 0f && Build.VERSION.SDK_INT >= 29) {
            e.setSpan(TsWordSpacingSpan(s.wordSpacing * scale), 0, e.length, FLAGS)
        }
        applyFancy(e, text, s)
        if (s.styleExtra != 0) e.setSpan(TsStyleSpan(s.styleExtra), 0, e.length, FLAGS)
        if (s.textAlpha < 100) e.setSpan(TsAlphaSpan(s.textAlpha), 0, e.length, FLAGS)
    }

    /** تورفتگی و فاصلهٔ بندها؛ spanهای بند باید دقیقاً از ابتدای بند تا انتهای آن (با خط جدید) باشند. */
    private fun applyParagraphs(e: Spannable, text: String, s: TextSettings, scale: Float) {
        val first = (s.indentFirst * scale).toInt()
        val rest = (s.indentRest * scale).toInt()
        val gap = (s.paragraphGap * scale).toInt()
        if (first == 0 && rest == 0 && gap == 0) return
        var start = 0
        while (start < text.length) {
            val nl = text.indexOf('\n', start)
            val end = if (nl < 0) text.length else nl + 1
            if (first != 0 || rest != 0) {
                e.setSpan(TsIndentSpan(rest + first, rest), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            if (gap > 0 && nl >= 0) e.setSpan(TsGapSpan(gap), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            start = end
        }
    }

    // ---------- افکت رنگ ----------

    private fun hue(deg: Float): Int =
        Color.HSVToColor(floatArrayOf(((deg % 360f) + 360f) % 360f, 0.82f, 0.95f))

    private fun blend(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        return Color.argb(
            (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * k).toInt(),
            (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        )
    }

    private fun isMark(cp: Int): Boolean {
        val t = Character.getType(cp)
        return t == Character.NON_SPACING_MARK.toInt() || t == Character.ENCLOSING_MARK.toInt() ||
            t == Character.COMBINING_SPACING_MARK.toInt() || cp == 0x200C || cp == 0x200D || cp == 0xFE0F
    }

    /** بازه‌های [شروع، پایان) هر کلمه یا (در حالت letterLevel) هر حرف همراه نشانه‌های ترکیبی‌اش. */
    private fun tokens(text: String, letterLevel: Boolean): List<IntArray> {
        val out = ArrayList<IntArray>()
        var i = 0
        if (letterLevel) {
            while (i < text.length) {
                val cp = text.codePointAt(i)
                val n = Character.charCount(cp)
                when {
                    Character.isWhitespace(cp) -> {}
                    isMark(cp) && out.isNotEmpty() && out.last()[1] == i -> out.last()[1] = i + n
                    else -> out.add(intArrayOf(i, i + n))
                }
                i += n
            }
        } else {
            while (i < text.length) {
                while (i < text.length && text[i].isWhitespace()) i++
                if (i >= text.length) break
                var j = i
                while (j < text.length && !text[j].isWhitespace()) j++
                out.add(intArrayOf(i, j))
                i = j
            }
        }
        return out
    }

    /** افکت‌های رنگ ثابت (از «جنگل» به بعد)، هر کدام سه رنگ پشت سر هم. */
    private const val FIRST_FIXED_EFFECT = 15
    private val fixedGradients = listOf(
        intArrayOf(0xFF1B5E20.toInt(), 0xFF43A047.toInt(), 0xFF827717.toInt()), // جنگل
        intArrayOf(0xFF880E4F.toInt(), 0xFFD50000.toInt(), 0xFFFF6E40.toInt()), // انار
        intArrayOf(0xFF006064.toInt(), 0xFF00ACC1.toInt(), 0xFF1DE9B6.toInt()), // فیروزه
        intArrayOf(0xFF546E7A.toInt(), 0xFFB0BEC5.toInt(), 0xFF607D8B.toInt()), // نقره‌ای
        intArrayOf(0xFF00C853.toInt(), 0xFF00B0FF.toInt(), 0xFFAA00FF.toInt()), // شفق
        intArrayOf(0xFF311B92.toInt(), 0xFF7C4DFF.toInt(), 0xFFF50057.toInt()), // کهکشان
        intArrayOf(0xFFBF360C.toInt(), 0xFFFF8F00.toInt(), 0xFFFFC400.toInt())  // زعفران
    )

    private fun applyColorEffect(e: Spannable, text: String, s: TextSettings, alpha: Int) {
        val letterLevel = (s.colorEffect in 3..5 || s.colorEffect >= FIRST_FIXED_EFFECT) && text.length <= LETTER_LEVEL_LIMIT
        val list = tokens(text, letterLevel)
        val n = list.size
        if (n == 0) return
        if (s.colorEffect == 0) {
            val base = if (s.textColor != 0) s.textColor else null
            if (base != null) e.setSpan(TsColorSpan(withAlpha(base, alpha)), 0, e.length, FLAGS)
            return
        }
        for ((idx, r) in list.withIndex()) {
            val t = if (n <= 1) 0f else idx / (n - 1f)
            val color = when (s.colorEffect) {
                1, 5 -> if (idx % 2 == 0) s.colorA else s.colorB
                2 -> hue(idx * 47f)
                3 -> hue(idx * 29f)
                4 -> blend(s.colorA, s.colorB, t)
                7 -> blend(blend(s.colorA, s.colorB, (t * 2f).coerceAtMost(1f)), s.colorC, ((t - 0.5f) * 2f).coerceIn(0f, 1f))
                8 -> blend(hue(idx * 33f), Color.WHITE, 0.28f)
                9 -> {
                    val fireT = t
                    if (fireT < 0.5f) blend(s.colorA, s.colorB, fireT * 2f) else blend(s.colorB, s.colorC, (fireT - 0.5f) * 2f)
                }
                10 -> {
                    if (t < 0.5f) blend(s.colorA, s.colorB, t * 2f) else blend(s.colorB, s.colorC, (t - 0.5f) * 2f)
                }
                11 -> when (idx % 3) { 0 -> s.colorA; 1 -> s.colorB; else -> s.colorC }
                12 -> { // غروب
                    when {
                        t < 0.33f -> blend(0xFFFF6F00.toInt(), 0xFFE91E63.toInt(), t * 3f)
                        t < 0.66f -> blend(0xFFE91E63.toInt(), 0xFF7B1FA2.toInt(), (t - 0.33f) * 3f)
                        else -> blend(0xFF7B1FA2.toInt(), 0xFF1A237E.toInt(), (t - 0.66f) * 3f)
                    }
                }
                13 -> { // یخ
                    when {
                        t < 0.5f -> blend(0xFFE0F7FA.toInt(), 0xFF4DD0E1.toInt(), t * 2f)
                        else -> blend(0xFF4DD0E1.toInt(), 0xFF01579B.toInt(), (t - 0.5f) * 2f)
                    }
                }
                14 -> { // طلایی درخشان
                    val gold = blend(0xFFFFD700.toInt(), 0xFFFF8F00.toInt(), (kotlin.math.sin(idx * 1.7) * 0.5 + 0.5).toFloat())
                    blend(gold, 0xFFFFF8E1.toInt(), 0.25f)
                }
                else -> {
                    val stops = fixedGradients.getOrNull(s.colorEffect - FIRST_FIXED_EFFECT) ?: continue
                    if (t < 0.5f) blend(stops[0], stops[1], t * 2f) else blend(stops[1], stops[2], (t - 0.5f) * 2f)
                }
            }
            e.setSpan(TsColorSpan(withAlpha(color, alpha)), r[0], r[1], FLAGS)
        }
    }

    // ---------- اندازهٔ فانتزی ----------

    private fun applyFancy(e: Spannable, text: String, s: TextSettings) {
        if (s.fancyScale == 0) return
        if (s.fancyScale == 17) { // سرآغاز: نخستین حرف متن
            val first = text.indexOfFirst { !it.isWhitespace() }
            if (first >= 0) e.setSpan(TsFancySpan(2.0f), first, first + Character.charCount(text.codePointAt(first)), FLAGS)
            return
        }
        if (s.fancyScale == 18) { // خط اول بزرگ
            val end = text.indexOf('\n').let { if (it < 0) text.length else it }
            if (end > 0) e.setSpan(TsFancySpan(1.45f), 0, end, FLAGS)
            return
        }
        if (s.fancyScale == 19) { // کلمهٔ آخر بزرگ
            val last = tokens(text, false).lastOrNull() ?: return
            e.setSpan(TsFancySpan(1.5f), last[0], last[1], FLAGS)
            return
        }
        var start = 0
        var wordIndex = 0
        while (start < text.length) {
            while (start < text.length && text[start].isWhitespace()) start++
            if (start >= text.length) break
            var end = start
            while (end < text.length && !text[end].isWhitespace()) end++
            val len = end - start
            val mid = start + len / 2
            when (s.fancyScale) {
                1 -> if (len >= 2) e.setSpan(TsFancySpan(1.38f), (mid - 1).coerceAtLeast(start), (mid + 1).coerceAtMost(end), FLAGS)
                2 -> if (len >= 2) e.setSpan(TsFancySpan(0.72f), (mid - 1).coerceAtLeast(start), (mid + 1).coerceAtMost(end), FLAGS)
                3 -> if (len >= 2) {
                    e.setSpan(TsFancySpan(1.22f), start, start + 1, FLAGS)
                    if (len > 2) e.setSpan(TsFancySpan(1.38f), mid, mid + 1, FLAGS)
                    e.setSpan(TsFancySpan(1.22f), end - 1, end, FLAGS)
                }
                4 -> if (len >= 2) e.setSpan(TsFancySpan(1.55f), (mid - 1).coerceAtLeast(start), (mid + 1).coerceAtMost(end), FLAGS)
                5 -> if (len >= 2) e.setSpan(TsFancySpan(1.6f), start, start + Character.charCount(text.codePointAt(start)), FLAGS)
                6 -> if (len >= 2) e.setSpan(TsFancySpan(1.6f), end - Character.charCount(text.codePointBefore(end)), end, FLAGS)
                7 -> e.setSpan(TsFancySpan(if (wordIndex % 2 == 0) 1.25f else 0.85f), start, end, FLAGS)
                8, 9 -> if (len >= 2 && text.length <= LETTER_LEVEL_LIMIT) {
                    var k = 0
                    var i = start
                    val steps = (len - 1).coerceAtLeast(1)
                    while (i < end) {
                        val cp = text.codePointAt(i)
                        val n = Character.charCount(cp)
                        val t = k / steps.toFloat()
                        val scale = if (s.fancyScale == 8) 0.8f + 0.5f * t else 1.3f - 0.5f * t
                        e.setSpan(TsFancySpan(scale.coerceIn(0.6f, 1.6f)), i, i + n, FLAGS)
                        k += n
                        i += n
                    }
                }
                10 -> if (wordIndex == 0) e.setSpan(TsFancySpan(1.5f), start, end, FLAGS)
                11 -> if (len >= 2 && text.length <= LETTER_LEVEL_LIMIT) {
                    var k = 0
                    var i = start
                    while (i < end) {
                        val cp = text.codePointAt(i)
                        val n = Character.charCount(cp)
                        val scale = if (k % 2 == 0) 1.35f else 0.8f
                        e.setSpan(TsFancySpan(scale), i, i + n, FLAGS)
                        k++
                        i += n
                    }
                }
                12 -> if (len >= 2 && text.length <= LETTER_LEVEL_LIMIT) {
                    var k = 0
                    var i = start
                    val steps = (len - 1).coerceAtLeast(1)
                    while (i < end) {
                        val cp = text.codePointAt(i)
                        val n = Character.charCount(cp)
                        val t = k / steps.toFloat()
                        val scale = 1f + 0.35f * kotlin.math.sin(t * Math.PI * 2).toFloat()
                        e.setSpan(TsFancySpan(scale.coerceIn(0.7f, 1.45f)), i, i + n, FLAGS)
                        k += n
                        i += n
                    }
                }
                13 -> if (len >= 2 && text.length <= LETTER_LEVEL_LIMIT) {
                    var i = start
                    while (i < end) {
                        val cp = text.codePointAt(i)
                        val n = Character.charCount(cp)
                        val scale = 0.75f + ((cp * 17 + wordIndex * 31) % 50) / 100f
                        e.setSpan(TsFancySpan(scale.coerceIn(0.7f, 1.4f)), i, i + n, FLAGS)
                        i += n
                    }
                }
                14 -> if (len >= 2) {
                    e.setSpan(TsFancySpan(1.45f), start, start + Character.charCount(text.codePointAt(start)), FLAGS)
                    e.setSpan(TsFancySpan(1.45f), end - Character.charCount(text.codePointBefore(end)), end, FLAGS)
                }
                15, 16 -> if (len >= 2 && text.length <= LETTER_LEVEL_LIMIT) {
                    var i = start
                    while (i < end) {
                        val n = Character.charCount(text.codePointAt(i))
                        val arch = kotlin.math.sin((i - start) / (len - 1f) * Math.PI).toFloat().coerceIn(0f, 1f)
                        val scale = if (s.fancyScale == 15) 0.85f + 0.55f * arch else 1.35f - 0.55f * arch
                        e.setSpan(TsFancySpan(scale), i, i + n, FLAGS)
                        i += n
                    }
                }
            }
            wordIndex++
            start = end
        }
    }

    // ---------- پنجرهٔ تنظیمات ----------

    private class Preset(val title: String, val make: (TextSettings) -> TextSettings)

    private class ShadowPreset(val name: String, val radius: Float, val dx: Float, val dy: Float, val color: Int)

    private val presets = listOf(
        Preset(AppLang.t("ساده", "Plain")) { TextSettings(lineNumbering = it.lineNumbering) },
        Preset(AppLang.t("عنوان درخشان", "Glowing title")) {
            TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, shadow = true,
                shadowRadius = 14f, shadowDx = 0f, shadowDy = 0f, shadowColor = 0xFFFFC107.toInt())
        },
        Preset(AppLang.t("نئونی", "Neon")) {
            TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, shadow = true,
                shadowRadius = 20f, shadowDx = 0f, shadowDy = 0f, shadowColor = 0xFF00E5FF.toInt(),
                letterSpacing = 0.04f)
        },
        Preset(AppLang.t("برجسته", "Embossed")) {
            TextSettings(lineNumbering = it.lineNumbering, effect = 1, shadow = true,
                shadowRadius = 1f, shadowDx = 3f, shadowDy = 3f, shadowColor = 0xFF000000.toInt())
        },
        Preset(AppLang.t("شعر", "Poetry")) {
            TextSettings(lineNumbering = it.lineNumbering, alignment = 1, lineSpacing = 8f,
                lineSpacingMult = 1.25f, letterSpacing = 0.02f)
        },
        Preset(AppLang.t("رنگین", "Colorful")) {
            TextSettings(lineNumbering = it.lineNumbering, effect = 1, colorEffect = 3)
        },
        Preset(AppLang.t("طلایی", "Golden")) {
            TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 4,
                colorA = 0xFFFFD54F.toInt(), colorB = 0xFFB8860B.toInt(), shadow = true,
                shadowRadius = 6f, shadowDx = 1f, shadowDy = 2f, shadowColor = 0x99000000.toInt())
        },
        Preset(AppLang.t("هایلایت", "Highlight")) {
            TextSettings(lineNumbering = it.lineNumbering, highlight = true, highlightColor = 0x80FFEB3B.toInt())
        },
        Preset(AppLang.t("آتش", "Fire")) { TextSettings(lineNumbering = it.lineNumbering, effect = 1, colorEffect = 9, colorA = 0xFF7F0000.toInt(), colorB = 0xFFFF5722.toInt(), colorC = 0xFFFFD600.toInt(), shadow = true, shadowRadius = 8f, shadowColor = 0x99000000.toInt()) },
        Preset(AppLang.t("اقیانوس", "Ocean")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 10, colorA = 0xFF003C8F.toInt(), colorB = 0xFF00B8D4.toInt(), colorC = 0xFFB2EBF2.toInt()) },
        Preset(AppLang.t("نئون سه‌رنگ", "Three-color neon")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 11, colorA = 0xFFFF00E5.toInt(), colorB = 0xFF00E5FF.toInt(), colorC = 0xFF76FF03.toInt(), shadow = true, shadowRadius = 14f, shadowColor = 0xCC00E5FF.toInt()) },
        Preset(AppLang.t("طلوع", "Sunrise")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 7, colorA = 0xFF512DA8.toInt(), colorB = 0xFFFF4081.toInt(), colorC = 0xFFFFC107.toInt()) },
        Preset(AppLang.t("پاستلی", "Pastel")) { TextSettings(lineNumbering = it.lineNumbering, colorEffect = 8, effect = 1, letterSpacing = 0.02f) },
        Preset(AppLang.t("برچسب", "Label")) { TextSettings(lineNumbering = it.lineNumbering, effect = 1, highlight = true, highlightColor = 0x80FFF176.toInt(), outlineWidth = 2f, outlineColor = 0xFF212121.toInt()) },
        Preset(AppLang.t("مینیمال", "Minimal")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, letterSpacing = 0.03f, lineSpacingMult = 1.15f) },
        Preset(AppLang.t("کودکانه", "Playful")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 11, colorA = 0xFFFF4081.toInt(), colorB = 0xFF7C4DFF.toInt(), colorC = 0xFF00BFA5.toInt(), fancyScale = 3) },
        Preset(AppLang.t("کلاسیک", "Classic")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, textColor = 0xFF4E342E.toInt(), shadow = true, shadowRadius = 2f, shadowDx = 1f, shadowDy = 2f, shadowColor = 0x66000000.toInt()) },
        Preset(AppLang.t("غروب", "Sunset")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 12, shadow = true, shadowRadius = 12f, shadowDx = 0f, shadowDy = 0f, shadowColor = 0xAAFF6F00.toInt()) },
        Preset(AppLang.t("یخ", "Ice")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 13, shadow = true, shadowRadius = 10f, shadowColor = 0x884DD0E1.toInt()) },
        Preset(AppLang.t("طلایی درخشان", "Shiny gold")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 14, shadow = true, shadowRadius = 16f, shadowDx = 0f, shadowDy = 0f, shadowColor = 0xAAFFD700.toInt(), letterSpacing = 0.03f) },
        Preset(AppLang.t("زیگزاگ", "Zigzag")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, fancyScale = 11, colorEffect = 2) },
        Preset(AppLang.t("موج نرم", "Soft wave")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, fancyScale = 12, colorEffect = 6, colorA = 0xFF7C4DFF.toInt(), colorB = 0xFF00BFA5.toInt()) },
        Preset(AppLang.t("توخالی", "Hollow")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, styleExtra = 1) },
        Preset(AppLang.t("پوستر", "Poster")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, styleExtra = 2 or 8, fancyScale = 18, colorEffect = 16) },
        Preset(AppLang.t("سرآغاز", "Drop capital")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 3, fancyScale = 17, lineSpacingMult = 1.2f) },
        Preset(AppLang.t("انار", "Pomegranate")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 16) },
        Preset(AppLang.t("جنگل", "Forest")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 15) },
        Preset(AppLang.t("فیروزه", "Turquoise")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 17, fancyScale = 15) },
        Preset(AppLang.t("نقره‌ای", "Silver")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, styleExtra = 4, colorEffect = 18, shadow = true, shadowRadius = 3f, shadowColor = 0x99000000.toInt()) },
        Preset(AppLang.t("شفق", "Aurora")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 19, fancyScale = 12) },
        Preset(AppLang.t("کهکشان", "Galaxy")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 1, colorEffect = 20, shadow = true, shadowRadius = 14f, shadowDx = 0f, shadowDy = 0f, shadowColor = 0x997C4DFF.toInt()) },
        Preset(AppLang.t("زعفرانی", "Saffron")) { TextSettings(lineNumbering = it.lineNumbering, alignment = 1, effect = 3, colorEffect = 21, fancyScale = 14) }
    )

    private val palette = intArrayOf(
        0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF263238.toInt(), 0xFF455A64.toInt(),
        0xFF78909C.toInt(), 0xFFB0BEC5.toInt(), 0xFFD32F2F.toInt(), 0xFFE53935.toInt(),
        0xFFFF5252.toInt(), 0xFFC2185B.toInt(), 0xFFE91E63.toInt(), 0xFFF06292.toInt(),
        0xFF7B1FA2.toInt(), 0xFF9C27B0.toInt(), 0xFF512DA8.toInt(), 0xFF673AB7.toInt(),
        0xFF303F9F.toInt(), 0xFF3F51B5.toInt(), 0xFF1976D2.toInt(), 0xFF2196F3.toInt(),
        0xFF03A9F4.toInt(), 0xFF00BCD4.toInt(), 0xFF00ACC1.toInt(), 0xFF00BFA5.toInt(),
        0xFF009688.toInt(), 0xFF00796B.toInt(), 0xFF388E3C.toInt(), 0xFF4CAF50.toInt(),
        0xFF8BC34A.toInt(), 0xFFCDDC39.toInt(), 0xFFFBC02D.toInt(), 0xFFFFC107.toInt(),
        0xFFFFA000.toInt(), 0xFFFF9800.toInt(), 0xFFFF6D00.toInt(), 0xFFFF5722.toInt(),
        0xFF795548.toInt(), 0xFF8D6E63.toInt(), 0xFFB8860B.toInt(), 0xFFFFD54F.toInt(),
        0xFF880E4F.toInt(), 0xFF4A148C.toInt(), 0xFF1A237E.toInt(), 0xFF0D47A1.toInt(),
        0xFF006064.toInt(), 0xFF1DE9B6.toInt(), 0xFF1B5E20.toInt(), 0xFF827717.toInt(),
        0xFFBF360C.toInt(), 0xFF3E2723.toInt(), 0xFFFFAB91.toInt(), 0xFFF8BBD0.toInt(),
        0xFFD1C4E9.toInt(), 0xFFB3E5FC.toInt(), 0xFFC8E6C9.toInt(), 0xFFFFF9C4.toInt()
    )

    private val highlightPalette = intArrayOf(
        0x80FFEB3B.toInt(), 0x80FFC107.toInt(), 0x80FF9800.toInt(), 0x80FF5252.toInt(),
        0x80F48FB1.toInt(), 0x80B39DDB.toInt(), 0x8090CAF9.toInt(), 0x8080DEEA.toInt(),
        0x80A5D6A7.toInt(), 0x80C5E1A5.toInt(), 0x80FFFFFF.toInt(), 0x80000000.toInt()
    )

    private val SAMPLE: String get() = AppLang.t("نمونهٔ متن فارسی با حروف چسبان\nSample text 123 — پهلوی و میخی", "Sample text with joined letters: متن نمونهٔ فارسی\nSample text 123 — پهلوی و میخی")

    /** انتخاب سریع پیش‌تنظیم (میانبر «پیش‌تنظیم متن»)؛ پیش‌تنظیم‌های خود کاربر اول می‌آیند. */
    fun showPresetChooser(activity: AppCompatActivity, onApplied: (TextSettings) -> Unit) {
        val current = TextSettings.load(activity)
        val mine = TextSettings.userPresets(activity)
        val names = mine.map { "★ " + it.first } + presets.map { it.title }
        AlertDialog.Builder(activity).setTitle(AppLang.t("پیش‌تنظیم متن", "Text preset"))
            .setItems(names.toTypedArray()) { _, i ->
                val s = if (i < mine.size) mine[i].second
                else presets[i - mine.size].make(current).copy(textSizeSp = current.textSizeSp).normalized()
                TextSettings.save(activity, s)
                TextColorManager.setColor(activity, if (s.textColor != 0) s.textColor else null)
                onApplied(s)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.TEXT_SETTINGS)
    }

    fun showDialog(activity: AppCompatActivity, onApplied: (TextSettings) -> Unit) {
        var s = TextSettings.load(activity)
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density + 0.5f).toInt()
        fun themed(attr: Int): Int = ThemeManager.themeColor(activity, attr)
        val cText = themed(R.attr.appText)
        val cSub = themed(R.attr.appSecondaryText)
        val cAccent = themed(R.attr.appAccent)
        val cOnAccent = themed(R.attr.appOnAccent)
        val cBg = themed(R.attr.appBackground)

        val preview = TextView(activity).apply {
            typeface = FreeDesignTextDialog.appTypeface(activity)
            textSize = s.textSizeSp
            setTextColor(cText)
            textDirection = AppLang.textDirection
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setText(SAMPLE, TextView.BufferType.SPANNABLE)
        }

        MainMenuApply.skip(preview)

        fun refreshPreview() {
            apply(preview, s)
            preview.textSize = s.textSizeSp
        }

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(2), dp(2), dp(6))
        }
        lateinit var render: () -> Unit

        fun title(t: String, hint: String? = null): View {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(14), 0, dp(4))
            }
            box.addView(TextView(activity).apply {
                this.text = t
                textSize = 13f
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(cText)
            })
            if (hint != null) box.addView(TextView(activity).apply {
                this.text = hint
                textSize = 10.5f
                setTextColor(cSub)
            })
            return box
        }

        fun chip(label: String, selected: Boolean, onClick: () -> Unit): TextView = TextView(activity).apply {
            this.text = label
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 2
            setTextColor(if (selected) cOnAccent else cText)
            setPadding(dp(8), dp(7), dp(8), dp(7))
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(if (selected) cAccent else Color.TRANSPARENT)
                setStroke(dp(1), cAccent)
            }
            setOnClickListener { onClick() }
        }

        fun chipGrid(labels: List<String>, selected: Int, cols: Int, onSelect: (Int) -> Unit): View {
            val g = GridLayout(activity).apply { columnCount = cols }
            labels.forEachIndexed { i, label ->
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                g.addView(chip(label, i == selected) { onSelect(i) }, lp)
            }
            return g
        }

        fun toggleChip(label: String, on: Boolean, onChange: (Boolean) -> Unit): View =
            chip(label, on) { onChange(!on) }

        fun seek(label: String, max: Int, progress: Int, fmt: (Int) -> String, onChange: (Int) -> Unit): View {
            val box = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val tv = TextView(activity).apply {
                this.text = "$label: ${fmt(progress)}"
                textSize = 12f
                setTextColor(cSub)
                setPadding(0, dp(4), 0, 0)
            }
            val bar = SeekBar(activity).apply {
                this.max = max
                this.progress = progress.coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                        tv.text = "$label: ${fmt(p)}"
                        if (fromUser) {
                            onChange(p)
                            refreshPreview()
                        }
                    }
                    override fun onStartTrackingTouch(sb: SeekBar?) {}
                    override fun onStopTrackingTouch(sb: SeekBar?) {}
                })
            }
            box.addView(tv)
            box.addView(bar, LinearLayout.LayoutParams(-1, -2))
            return box
        }

        fun colorRow(list: IntArray, selected: Int, onPick: (Int) -> Unit): View {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in list) {
                val sw = View(activity).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(c)
                        setStroke(dp(if (c == selected) 3 else 1), if (c == selected) cAccent else 0x66888888)
                    }
                    setOnClickListener {
                        onPick(c)
                        render()
                    }
                }
                row.addView(sw, LinearLayout.LayoutParams(dp(32), dp(32)).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            return HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(row)
            }
        }

        render = {
            content.removeAllViews()

            content.addView(title(AppLang.t("پیش‌تنظیم‌ها", "Presets"), AppLang.t("یک نمونهٔ آماده را انتخاب کنید و بعد جزئیاتش را تغییر دهید.", "Choose a ready-made sample, then change its details.")))
            val presetRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            presets.forEach { p ->
                presetRow.addView(chip(p.title, false) {
                    s = p.make(s).copy(textSizeSp = s.textSizeSp).normalized() // اندازهٔ فونت کاربر حفظ می‌شود
                    render()
                }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(2), dp(2), dp(4), dp(2)) })
            }
            content.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(presetRow)
            })

            content.addView(title(AppLang.t("پیش‌تنظیم‌های من", "My presets"), AppLang.t("ترکیب فعلی را با یک نام ذخیره کنید؛ برای حذف، روی نامش نگه دارید.", "Save the current combination with a name; to delete one, long-press its name.")))
            val mineRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            TextSettings.userPresets(activity).forEach { (name, saved) ->
                mineRow.addView(chip(name, false) {
                    s = saved
                    render()
                }.apply {
                    setOnLongClickListener {
                        AlertDialog.Builder(activity)
                            .setTitle(AppLang.t("حذف پیش‌تنظیم", "Delete preset"))
                            .setMessage(AppLang.t("«$name» حذف شود؟", "Delete “$name”?"))
                            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                                TextSettings.deleteUserPreset(activity, name)
                                render()
                            }
                            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                            .showStyled(MenuTarget.TEXT_SETTINGS)
                        true
                    }
                }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(2), dp(2), dp(4), dp(2)) })
            }
            mineRow.addView(chip(AppLang.t("＋ ذخیرهٔ این ترکیب", "＋ Save this combination"), true) {
                val nameInput = EditText(activity).apply {
                    hint = AppLang.t("نام پیش‌تنظیم", "Preset name")
                    setSingleLine(true)
                    typeface = FreeDesignTextDialog.appTypeface(activity)
                }
                val holder = LinearLayout(activity).apply {
                    setPadding(dp(20), dp(8), dp(20), 0)
                    addView(nameInput, LinearLayout.LayoutParams(-1, -2))
                }
                val d = AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("ذخیرهٔ پیش‌تنظیم", "Save preset"))
                    .setView(holder)
                    .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .create()
                d.showStyled(MenuTarget.TEXT_SETTINGS)
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val name = nameInput.text.toString().trim()
                    if (name.isEmpty()) {
                        nameInput.error = AppLang.t("نام را بنویسید", "Write a name")
                        return@setOnClickListener
                    }
                    if (TextSettings.addUserPreset(activity, name, s)) {
                        d.dismiss()
                        render()
                    } else {
                        nameInput.error = AppLang.t("حداکثر ۲۰ پیش‌تنظیم؛ یکی را حذف کنید", "At most 20 presets; delete one")
                    }
                }
            }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(2), dp(2), dp(4), dp(2)) })
            content.addView(HorizontalScrollView(activity).apply {
                isHorizontalScrollBarEnabled = false
                addView(mineRow)
            })

            content.addView(title(AppLang.t("اندازهٔ فونت", "Font size"), AppLang.t("همان اسلایدر صفحهٔ اصلی؛ تغییر اینجا یا آنجا هر دو را با هم عوض می‌کند.", "The same slider as on the main screen; changing it here or there changes both.")))
            content.addView(seek(
                AppLang.t("سایز فونت", "Font size"),
                50,
                (s.textSizeSp - TextSizeManager.MIN_SP).toInt().coerceIn(0, 50),
                { "${(it + TextSizeManager.MIN_SP.toInt())} sp" }
            ) { v ->
                val size = (v + TextSizeManager.MIN_SP.toInt()).toFloat().coerceIn(TextSizeManager.MIN_SP, 60f)
                s = s.copy(textSizeSp = size)
                preview.textSize = size
            })

            content.addView(title(AppLang.t("تراز متن", "Text alignment"), AppLang.t("«دوطرفه» فاصلهٔ کلمه‌ها را کش می‌دهد تا دو سر خط هم‌تراز شود.", "“Justify” stretches the word spacing so both line ends align.")))
            content.addView(chipGrid(TextSettings.alignLabels, s.alignment, 4) { i ->
                s = s.copy(alignment = i)
                render()
            })

            content.addView(title(AppLang.t("فاصله‌ها", "Spacing")))
            content.addView(seek(AppLang.t("فاصلهٔ اضافهٔ بین خطوط", "Extra space between lines"), 48, (s.lineSpacing * 2f).toInt(),
                { "${"%.1f".format(it / 2f)} dp" }) { s = s.copy(lineSpacing = it / 2f) })
            content.addView(seek(AppLang.t("ضریب ارتفاع خط", "Line height factor"), 40, kotlin.math.round((s.lineSpacingMult - 0.8f) / 0.05f).toInt(),
                { "×${"%.2f".format(0.8f + it * 0.05f)}" }) { s = s.copy(lineSpacingMult = 0.8f + it * 0.05f) })
            content.addView(seek(AppLang.t("فاصلهٔ بین حروف", "Letter spacing"), 40, kotlin.math.round(s.letterSpacing * 100f).toInt(),
                { "${"%.2f".format(it / 100f)} em" }) { s = s.copy(letterSpacing = it / 100f) })
            content.addView(TextView(activity).apply {
                this.text = AppLang.t("برای فارسی و عربی، فاصلهٔ حروف زیاد ممکن است اتصال حروف را کمی ضعیف کند؛ در این حالت از «فاصلهٔ بین کلمه‌ها» استفاده کنید.", "For Persian and Arabic, large letter spacing may slightly weaken letter connections; in that case use “Word spacing”.")
                textSize = 10.5f
                setTextColor(cSub)
            })
            content.addView(seek(AppLang.t("فاصلهٔ بین کلمه‌ها", "Word spacing"), 48, (s.wordSpacing * 2f).toInt(),
                { "${"%.1f".format(it / 2f)} dp" }) { s = s.copy(wordSpacing = it / 2f) })
            content.addView(TextView(activity).apply {
                this.text = AppLang.t("فاصلهٔ کلمه‌ها روی اندروید ۱۰ و بالاتر اعمال می‌شود.", "Word spacing applies on Android 10 and above.")
                textSize = 10.5f
                setTextColor(cSub)
            })

            content.addView(title(AppLang.t("بندها", "Paragraphs"), AppLang.t("هر خط جدید (Enter) یک بند حساب می‌شود.", "Each new line (Enter) counts as a paragraph.")))
            content.addView(seek(AppLang.t("تورفتگی خط اول بند", "First-line indent"), 60, s.indentFirst.toInt(), { "$it dp" }) {
                s = s.copy(indentFirst = it.toFloat())
            })
            content.addView(seek(AppLang.t("تورفتگی کل بند", "Whole-paragraph indent"), 60, s.indentRest.toInt(), { "$it dp" }) {
                s = s.copy(indentRest = it.toFloat())
            })
            content.addView(seek(AppLang.t("فاصلهٔ بین بندها", "Space between paragraphs"), 40, s.paragraphGap.toInt(), { "$it dp" }) {
                s = s.copy(paragraphGap = it.toFloat())
            })

            content.addView(title(AppLang.t("شفافیت متن", "Text opacity")))
            content.addView(seek(AppLang.t("شفافیت", "Opacity"), 90, s.textAlpha - 10, { AppLang.t("${it + 10}٪", "${it + 10}%") }) {
                s = s.copy(textAlpha = it + 10)
            })

            content.addView(title(AppLang.t("سبک متن", "Text style"), AppLang.t("گزینه‌ها با هم ترکیب می‌شوند (کشیده و فشرده جای هم را می‌گیرند).", "Options can be combined (wide and narrow replace each other).")))
            val styleRow = GridLayout(activity).apply { columnCount = 4 }
            fun styleChip(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    height = GridLayout.LayoutParams.WRAP_CONTENT
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                styleRow.addView(toggleChip(label, on) { v -> onChange(v); render() }, lp)
            }
            styleChip(AppLang.t("ضخیم", "Bold"), s.bold) { on ->
                val italic = s.italic
                s = s.copy(effect = (if (on) 1 else 0) or (if (italic) 2 else 0))
            }
            styleChip(AppLang.t("ایتالیک", "Italic"), s.italic) { on ->
                val bold = s.bold
                s = s.copy(effect = (if (bold) 1 else 0) or (if (on) 2 else 0))
            }
            styleChip(AppLang.t("زیرخط", "Underline"), s.underline) { on ->
                s = s.copy(decoration = if (on) s.decoration or 1 else s.decoration and 1.inv())
            }
            styleChip(AppLang.t("خط‌خورده", "Strikethrough"), s.strike) { on ->
                s = s.copy(decoration = if (on) s.decoration or 2 else s.decoration and 2.inv())
            }
            fun extraChip(label: String, bit: Int, excludes: Int = 0) =
                styleChip(label, s.styleExtra and bit != 0) { on ->
                    s = s.copy(styleExtra = if (on) (s.styleExtra and excludes.inv()) or bit else s.styleExtra and bit.inv())
                }
            extraChip(AppLang.t("توخالی", "Hollow"), 1, 2)
            extraChip(AppLang.t("خیلی ضخیم", "Extra bold"), 2, 1)
            extraChip(AppLang.t("کشیده", "Wide"), 4, 8)
            extraChip(AppLang.t("فشرده", "Narrow"), 8, 4)
            extraChip(AppLang.t("مایل به چپ", "Back slant"), 16)
            content.addView(styleRow)

            content.addView(title(AppLang.t("اندازهٔ فانتزی حروف", "Fancy letter size"), AppLang.t("روی کلمه‌ها اعمال می‌شود؛ متن واقعی تغییر نمی‌کند.", "Applies to words; the actual text doesn't change.")))
            content.addView(chipGrid(TextSettings.fancyLabels, s.fancyScale, 2) { i ->
                s = s.copy(fancyScale = i)
                render()
            })

            content.addView(title(AppLang.t("رنگ متن و افکت‌ها", "Text color and effects"), AppLang.t("«تک‌رنگ» همان رنگ اصلی متن است؛ افکت‌های دیگر رنگ پایه را موقتاً با ترکیب رنگی انتخاب‌شده جایگزین می‌کنند.", "“Solid color” is the text's main color; the other effects temporarily replace the base color with the chosen color blend.")))
            content.addView(TextView(activity).apply {
                this.text = AppLang.t("تک‌رنگ", "Solid color")
                textSize = 11f
                setTextColor(cSub)
                setPadding(0, dp(4), 0, 0)
            })
            content.addView(chip(AppLang.t("پیش‌فرض", "Default"), s.textColor == 0 && s.colorEffect == 0) {
                s = s.copy(textColor = 0, colorEffect = 0)
                render()
            })
            content.addView(colorRow(palette, if (s.textColor != 0) s.textColor else TextColorManager.getColor(activity)) {
                s = s.copy(textColor = it, colorEffect = 0)
                render()
            })
            content.addView(chipGrid(TextSettings.colorEffectLabels, s.colorEffect, 2) { i ->
                s = s.copy(colorEffect = i)
                if (i == 0) {
                    val c = if (s.textColor != 0) s.textColor else TextColorManager.getColor(activity)
                    s = s.copy(textColor = c)
                }
                render()
            })
            if (s.colorEffect in 1 until FIRST_FIXED_EFFECT && s.colorEffect !in intArrayOf(2, 3, 8, 12, 13, 14)) {
                content.addView(TextView(activity).apply {
                    this.text = AppLang.t("رنگ اول", "First color")
                    textSize = 11f
                    setTextColor(cSub)
                    setPadding(0, dp(6), 0, 0)
                })
                content.addView(colorRow(palette, s.colorA) { s = s.copy(colorA = it) })
                content.addView(TextView(activity).apply {
                    this.text = AppLang.t("رنگ دوم", "Second color")
                    textSize = 11f
                    setTextColor(cSub)
                })
                content.addView(colorRow(palette, s.colorB) { s = s.copy(colorB = it) })
                if (s.colorEffect == 6 || s.colorEffect == 7) {
                    content.addView(seek(AppLang.t("زاویهٔ گرادیان", "Gradient angle"), 180, s.gradientAngle, { "$it°" }) {
                        s = s.copy(gradientAngle = it)
                    })
                }
                if (s.colorEffect == 7 || s.colorEffect == 9 || s.colorEffect == 10 || s.colorEffect == 11) {
                    content.addView(TextView(activity).apply {
                        this.text = AppLang.t("رنگ سوم", "Third color")
                        textSize = 11f
                        setTextColor(cSub)
                    })
                    content.addView(colorRow(palette, s.colorC) { s = s.copy(colorC = it) })
                }
            }

            content.addView(title(AppLang.t("دورخط حروف", "Letter outline"), AppLang.t("فقط روی بوم «طراحی آزاد» دیده می‌شود (ویرایشگر اصلی دورخط را نمایش نمی‌دهد).", "Only visible on the “Free Design” canvas (the main editor doesn't show outlines).")))
            content.addView(seek(AppLang.t("ضخامت دورخط", "Outline thickness"), 16, (s.outlineWidth * 2f).toInt(),
                { if (it == 0) AppLang.t("خاموش", "Off") else "${"%.1f".format(it / 2f)} dp" }) { s = s.copy(outlineWidth = it / 2f) })
            content.addView(TextView(activity).apply {
                this.text = AppLang.t("رنگ دورخط", "Outline color")
                textSize = 11f
                setTextColor(cSub)
                setPadding(0, dp(4), 0, 0)
            })
            content.addView(colorRow(palette, s.outlineColor) { s = s.copy(outlineColor = it) })

            content.addView(title(AppLang.t("هایلایت پشت متن", "Highlight behind text")))
            content.addView(toggleChip(if (s.highlight) AppLang.t("هایلایت: روشن", "Highlight: on") else AppLang.t("هایلایت: خاموش", "Highlight: off"), s.highlight) { on ->
                s = s.copy(highlight = on)
                render()
            })
            if (s.highlight) content.addView(colorRow(highlightPalette, s.highlightColor) { s = s.copy(highlightColor = it) })

            content.addView(title(AppLang.t("سایه", "Shadow")))
            content.addView(toggleChip(if (s.shadow) AppLang.t("سایه: روشن", "Shadow: on") else AppLang.t("سایه: خاموش", "Shadow: off"), s.shadow) { on ->
                s = s.copy(shadow = on)
                render()
            })
            if (s.shadow) {
                content.addView(TextView(activity).apply {
                    this.text = AppLang.t("طرح‌های آمادهٔ سایه", "Ready-made shadow designs")
                    textSize = 11f
                    setTextColor(cSub)
                    setPadding(0, dp(6), 0, dp(2))
                })
                val shadowPresets = listOf(
                    ShadowPreset(AppLang.t("نرم", "Soft"), 6f, 2f, 2f, 0x99000000.toInt()),
                    ShadowPreset(AppLang.t("سخت", "Hard"), 1f, 3f, 3f, 0xFF000000.toInt()),
                    ShadowPreset(AppLang.t("درخشش", "Glow"), 18f, 0f, 0f, 0xFF00E5FF.toInt()),
                    ShadowPreset(AppLang.t("زیر متن", "Under text"), 4f, 0f, 6f, 0x88000000.toInt()),
                    ShadowPreset(AppLang.t("چپ‌بالا", "Top left"), 2f, -3f, -3f, 0xFF455A64.toInt())
                )
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                shadowPresets.forEach { sp ->
                    row.addView(chip(sp.name, false) {
                        s = s.copy(shadowRadius = sp.radius, shadowDx = sp.dx, shadowDy = sp.dy, shadowColor = sp.color)
                        render()
                    }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(2), dp(2), dp(4), dp(2)) })
                }
                content.addView(HorizontalScrollView(activity).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(row)
                })
                content.addView(seek(AppLang.t("شعاع (محو شدن)", "Radius (blur)"), 40, s.shadowRadius.toInt(), { "$it px" }) {
                    s = s.copy(shadowRadius = it.toFloat())
                })
                content.addView(seek(AppLang.t("جابه‌جایی افقی", "Horizontal offset"), 60, (s.shadowDx + 30f).toInt(), { "${it - 30}" }) {
                    s = s.copy(shadowDx = (it - 30).toFloat())
                })
                content.addView(seek(AppLang.t("جابه‌جایی عمودی", "Vertical offset"), 60, (s.shadowDy + 30f).toInt(), { "${it - 30}" }) {
                    s = s.copy(shadowDy = (it - 30).toFloat())
                })
                content.addView(TextView(activity).apply {
                    this.text = AppLang.t("رنگ سایه", "Shadow color")
                    textSize = 11f
                    setTextColor(cSub)
                    setPadding(0, dp(6), 0, 0)
                })
                content.addView(colorRow(palette, s.shadowColor) { s = s.copy(shadowColor = it) })
            }

            content.addView(title(AppLang.t("شماره‌گذاری خطوط", "Line numbering"), AppLang.t("شمارهٔ هر بند کنار اولین سطرش می‌آید و با شکسته‌شدن سطرها جابه‌جا نمی‌شود.", "Each paragraph's number appears beside its first line and doesn't move when lines wrap.")))
            content.addView(toggleChip(if (s.lineNumbering) AppLang.t("شماره‌گذاری: روشن", "Numbering: on") else AppLang.t("شماره‌گذاری: خاموش", "Numbering: off"), s.lineNumbering) { on ->
                s = s.copy(lineNumbering = on)
                render()
            })

            content.addView(title(AppLang.t("حرف‌گذاری خطوط", "Line lettering"), AppLang.t("حرف کنار ابتدای هر بند نمایش داده می‌شود؛ می‌توانید حروف را خودکار یا یک حرف ثابت انتخاب کنید.", "A letter is shown beside the start of each paragraph; you can choose automatic letters or one fixed letter.")))
            content.addView(toggleChip(if (s.lineLettering) AppLang.t("حرف‌گذاری: روشن", "Lettering: on") else AppLang.t("حرف‌گذاری: خاموش", "Lettering: off"), s.lineLettering) { on ->
                s = s.copy(lineLettering = on)
                render()
            })
            if (s.lineLettering) {
                content.addView(TextView(activity).apply {
                    text = AppLang.t("نوع حروف", "Letter type")
                    textSize = 11f
                    setTextColor(cSub)
                    setPadding(0, dp(4), 0, dp(2))
                })
                val letterModes = listOf(AppLang.t("الفبای خودکار (a, b, c …)", "Automatic alphabet (a, b, c …)"), AppLang.t("حرف ثابت / سفارشی", "Fixed / custom letter"))
                content.addView(chipGrid(letterModes, s.lineLetterMode, 2) { i ->
                    s = s.copy(lineLetterMode = i)
                    render()
                })
                if (s.lineLetterMode == 1) {
                    val customInput = EditText(activity).apply {
                        setText(s.lineLetterCustom)
                        hint = AppLang.t("مثلاً f", "For example f")
                        setSingleLine(true)
                        textSize = 18f
                        gravity = Gravity.CENTER
                        setSelectAllOnFocus(true)
                    }
                    content.addView(customInput, LinearLayout.LayoutParams(-1, dp(48)).apply {
                        topMargin = dp(4)
                    })
                    content.addView(TextView(activity).apply {
                        text = AppLang.t("یا یکی از حروف را انتخاب کنید", "or choose one of the letters")
                        textSize = 11f
                        setTextColor(cSub)
                        setPadding(0, dp(4), 0, dp(2))
                    })
                    val letters = ('a'..'z').map { it.toString() }
                    content.addView(chipGrid(letters, letters.indexOf(s.lineLetterCustom.lowercase()).takeIf { it >= 0 } ?: -1, 6) { i ->
                        s = s.copy(lineLetterCustom = letters[i])
                        customInput.setText(letters[i])
                        customInput.setSelection(customInput.length())
                        render()
                    })
                    customInput.setOnFocusChangeListener { _, hasFocus ->
                        if (!hasFocus) {
                            val value = customInput.text.toString().trim()
                            if (value.isNotEmpty()) {
                                s = s.copy(lineLetterCustom = value)
                                render()
                            }
                        }
                    }
                    customInput.addTextChangedListener(object : android.text.TextWatcher {
                        override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) = Unit
                        override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                            val value = text?.toString()?.trim().orEmpty()
                            if (value.isNotEmpty()) {
                                val cp = value.codePointAt(0)
                                s = s.copy(lineLetterCustom = String(Character.toChars(cp)))
                            }
                        }
                        override fun afterTextChanged(editable: android.text.Editable?) = Unit
                    })
                }

                content.addView(TextView(activity).apply {
                    text = AppLang.t("ترتیب نمایش وقتی عدد و حرف هر دو روشن باشند", "Display order when both number and letter are on")
                    textSize = 11f
                    setTextColor(cSub)
                    setPadding(0, dp(6), 0, dp(2))
                })
                val orderLabels = listOf(AppLang.t("عدد سپس حرف (1a)", "Number then letter (1a)"), AppLang.t("حرف سپس عدد (a1)", "Letter then number (a1)"))
                content.addView(chipGrid(orderLabels, s.lineLabelOrder, 2) { i ->
                    s = s.copy(lineLabelOrder = i)
                    render()
                })
            }

            content.addView(title(AppLang.t("بازنشانی", "Reset")))
            content.addView(chip(AppLang.t("بازگرداندن همهٔ گزینه‌ها به حالت پیش‌فرض", "Restore all options to default"), false) {
                s = TextSettings().copy(textColor = 0, colorEffect = 0)
                render()
            })

            refreshPreview()
        }
        render()

        val screenH = activity.resources.displayMetrics.heightPixels
        val maxH = (screenH * 0.44f).toInt()
        val scroll = object : android.widget.ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val h = android.view.View.MeasureSpec.makeMeasureSpec(maxH, android.view.View.MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, h)
            }
        }.apply { addView(content) }
        // کادر پیش‌نمایش سقف ارتفاع دارد و خودش اسکرول می‌شود تا با فونت بزرگ گزینه‌ها را نپوشاند
        val previewMax = maxOf((screenH * 0.22f).toInt(), dp(72))
        preview.minHeight = minOf(dp(92), previewMax)
        val previewBox = object : android.widget.ScrollView(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val h = android.view.View.MeasureSpec.makeMeasureSpec(previewMax, android.view.View.MeasureSpec.AT_MOST)
                super.onMeasure(widthMeasureSpec, h)
            }
        }.apply {
            isScrollbarFadingEnabled = false
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(cBg)
                setStroke(dp(1), cAccent)
            }
            addView(preview)
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), 0)
            addView(previewBox, LinearLayout.LayoutParams(-1, -2))
            addView(scroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }

        AlertDialog.Builder(activity).setTitle(AppLang.t("تنظیمات متن", "Text settings")).setView(root)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                s = s.normalized()
                TextSettings.save(activity, s)
                TextColorManager.setColor(activity, if (s.textColor != 0) s.textColor else null)
                onApplied(s)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.TEXT_SETTINGS)
    }
}
