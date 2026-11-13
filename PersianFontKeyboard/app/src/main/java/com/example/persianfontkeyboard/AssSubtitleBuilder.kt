package com.example.persianfontkeyboard

import android.graphics.Color
import java.io.File
import java.util.Locale

data class SubtitleLine(
    var text: String,
    var startSeconds: Double,
    var endSeconds: Double
)

/**
 * نوع افکت:
 *  - [MOTION]: افکتی که با زمان تغییر می‌کند (ورود، لرزش، چکیدن، …).
 *  - [STYLE]: جلوهٔ ثابت روی خود حروف (سایه، درخشش، برجسته، …).
 */
enum class FxKind { MOTION, STYLE }

/**
 * ★ تنها منبع حقیقتِ افکت‌های متن و زیرنویس در کل برنامه ★
 *
 * فهرست افکت‌ها در همهٔ بخش‌ها از همین enum ساخته می‌شود (با [TextEffectCatalog]):
 * زیرنویس فیلم، نوشتن روی عکس، طراحی آزاد، افکت متن منوی اصلی (ثابت و متحرک)،
 * پیام خوش‌آمدگویی و نام من. یک مورد به این فهرست اضافه یا از آن کم شود، همه‌جا خودکار اعمال می‌شود.
 *
 * @param legacyId شناسهٔ قدیمی ذخیره‌شده در تنظیمات منو (برای جلوه‌های [FxKind.STYLE])
 */
enum class SubtitleEffect(
    val displayName: String,
    val kind: FxKind = FxKind.MOTION,
    val legacyId: String? = null
) {
    NONE(AppLang.t("بدون افکت", "No effect")),
    FADE(AppLang.t("محو شدن", "Fade")),
    TYPEWRITER(AppLang.t("تایپ‌رایتر", "Typewriter")),
    ZOOM_IN(AppLang.t("بزرگ شدن", "Grow")),
    SLIDE_UP(AppLang.t("ورود از پایین", "Enter from bottom")),
    SLIDE_DOWN(AppLang.t("ورود از بالا", "Enter from top")),
    SLIDE_LEFT(AppLang.t("ورود از چپ", "Enter from left")),
    SLIDE_RIGHT(AppLang.t("ورود از راست", "Enter from right")),
    POP(AppLang.t("Pop / جهش", "Pop")),
    BOUNCE(AppLang.t("Bounce / پرش", "Bounce")),
    ROTATE(AppLang.t("چرخش کوتاه", "Short spin")),
    SHAKE(AppLang.t("لرزش", "Shake")),
    FLASH(AppLang.t("فلاش / درخشش", "Flash / glow")),
    BLUR_IN(AppLang.t("محو به واضح (بلور)", "Blur to sharp")),
    WAVE(AppLang.t("موج", "Wave")),
    ELASTIC(AppLang.t("کشسان / فنری", "Elastic / spring")),
    NEON_GLOW(AppLang.t("درخشش نئونی", "Neon glow")),
    ZOOM_OUT(AppLang.t("کوچک شدن از بزرگ", "Shrink from large")),
    SPIN_IN(AppLang.t("چرخش کامل", "Full spin")),
    FLIP(AppLang.t("ورق زدن (Flip)", "Flip")),
    WIPE_RIGHT(AppLang.t("پرده از راست (Wipe)", "Wipe from the right")),
    GLITCH(AppLang.t("گلیچ", "Glitch")),
    RAINBOW(AppLang.t("رنگین‌کمان", "Rainbow")),
    DROP_SHADOW(AppLang.t("فرود با سایه", "Drop with shadow")),
    HEARTBEAT(AppLang.t("ضربان", "Pulse")),
    WORD_BY_WORD(AppLang.t("کلمه به کلمه", "Word by word")),
    KARAOKE(AppLang.t("کارائوکه (پرشدن رنگ با گفتار)", "Karaoke (color fills with speech)")),

    // ---------- افکت‌های حرفه‌ای تازه ----------
    BLOOD_DRIP(AppLang.t("چکیدن خون 🩸", "Dripping blood 🩸")),
    FIRE(AppLang.t("آتش‌گرفتن 🔥", "Catching fire 🔥")),
    ICE_FROST(AppLang.t("یخ‌زده ❄️", "Frozen ❄️")),
    CINEMATIC_SPACING(AppLang.t("بازشدن سینمایی حروف", "Cinematic letter reveal")),
    GOLD_SHINE(AppLang.t("طلای درخشان ✨", "Shiny gold ✨")),
    RGB_SPLIT(AppLang.t("جدایی رنگ RGB", "RGB color split")),
    ELECTRIC(AppLang.t("برق و الکتریسیته ⚡", "Lightning and electricity ⚡")),
    NEON_FLICKER(AppLang.t("نئون سوسوزن", "Flickering neon")),
    LIGHT_SWEEP(AppLang.t("برق عبوری (Shine)", "Passing shine")),
    MELT(AppLang.t("ذوب‌شدن و نشستن", "Melt and settle")),
    HORROR_FLICKER(AppLang.t("سوسوی ترسناک", "Creepy flicker")),
    SMOKE_FADE(AppLang.t("محو دودی", "Smoky fade")),
    STAMP(AppLang.t("مهر کوبیدن", "Stamp")),

    // ---------- افکت‌های متحرک تازه (نسخهٔ دوم) ----------
    SWING(AppLang.t("تاب خوردن (آونگ)", "Swing (pendulum)")),
    JELLO(AppLang.t("ژله‌ای 🍮", "Jelly 🍮")),
    BREATHE(AppLang.t("تنفس / نبض نرم", "Breathing / soft pulse")),
    WARP_SPEED(AppLang.t("پرتاب سریع 🚀", "Fast launch 🚀")),
    REVEAL_CENTER(AppLang.t("باز شدن از وسط", "Open from the middle")),
    OUTLINE_REVEAL(AppLang.t("ترسیم خط دور و پر شدن", "Outline drawing then fill")),
    TILT_3D(AppLang.t("کج‌شدن سه‌بعدی", "3D tilt")),
    SPARKLE(AppLang.t("ستاره‌باران ✨", "Star shower ✨")),

    // ---------- جلوه‌های ثابت روی حروف (همان «جلوه‌های متنی» منوی اصلی) ----------
    STYLE_SHADOW(AppLang.t("سایهٔ ساده", "Simple shadow"), FxKind.STYLE, "tx:shadow"),
    STYLE_SOFT_SHADOW(AppLang.t("سایهٔ نرم", "Soft shadow"), FxKind.STYLE, "tx:soft_shadow"),
    STYLE_GLOW(AppLang.t("درخشش ملایم", "Gentle glow"), FxKind.STYLE, "tx:glow"),
    STYLE_NEON(AppLang.t("نئون ثابت", "Steady neon"), FxKind.STYLE, "tx:neon"),
    STYLE_EMBOSS(AppLang.t("برجسته", "Embossed"), FxKind.STYLE, "tx:emboss"),
    STYLE_SPACED(AppLang.t("حروف بازتر", "Wider letters"), FxKind.STYLE, "tx:spaced"),
    STYLE_UNDERLINE(AppLang.t("زیرخط", "Underline"), FxKind.STYLE, "tx:underline");

    /** افکتی که لحظه‌ای/متحرک است (نه جلوهٔ ثابت). */
    val isMotion: Boolean get() = kind == FxKind.MOTION
}

object AssSubtitleBuilder {
    /**
     * ancientFontFamily: نام خانوادهٔ فونت پایهٔ برنامه (که نشانه‌های دبیره‌های باستانی را دارد)؛
     * فقط وقتی style.secondScript پر است لازم است. اگر null باشد خط دوم ساخته نمی‌شود.
     *
     * width / height: اندازهٔ واقعی خروجی فیلم. فایل ASS با همین اندازه ساخته می‌شود تا اندازهٔ متن،
     * حاشیه و جای افکت‌ها روی فیلم‌های عمودی و افقی یکسان و درست دیده شود.
     */
    fun build(
        lines: List<SubtitleLine>,
        fontFamilyName: String,
        style: SubtitleStyle,
        ancientFontFamily: String? = null,
        width: Int = 1280,
        height: Int = 720,
        /** اندازه‌گیری پهنای متن (متن، اندازهٔ فونت به پیکسل ASS) برای افکت‌هایی مثل چکیدن خون؛ اختیاری. */
        measure: ((String, Int) -> Double)? = null
    ): String {
        val w = width.coerceAtLeast(2)
        val h = height.coerceAtLeast(2)
        val scale = minOf(w, h) / 720.0
        val second = style.secondScript?.takeIf { ancientFontFamily != null }
        val fontPx = (style.fontSizeSp * 2.4 * scale).toInt().coerceAtLeast(8)
        val marginV = (h * style.marginPercent.coerceIn(0, 30) / 100.0).toInt()
        val marginLR = (w * 0.04).toInt()
        val bold = if (style.bold) -1 else 0
        val borderStyle = if (style.boxEnabled) 3 else 1
        // در حالت جعبه، رنگ «OutlineColour» همان رنگ جعبه است و ضخامت حاشیه، فاصلهٔ داخلی جعبه را می‌دهد.
        val outlineColor = if (style.boxEnabled) style.boxColor.toAssColor() else style.outlineColor.toAssColor()
        val outline = if (style.boxEnabled) (8.0 * scale).toInt().coerceAtLeast(4) else (style.outlineSize.coerceIn(0, 10) * scale).toInt()
        val shadow = if (style.boxEnabled) 0 else (style.shadowSize.coerceIn(0, 8) * scale).toInt()
        val unsung = mixColors(style.textColor, Color.rgb(128, 128, 128), 0.55f).toAssColor()

        val sb = StringBuilder()
        sb.append("[Script Info]\n")
        sb.append("ScriptType: v4.00+\nPlayResX: $w\nPlayResY: $h\nScaledBorderAndShadow: yes\nWrapStyle: 0\n\n")
        sb.append("[V4+ Styles]\n")
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        val backColour = "&H80000000"
        sb.append("Style: Default,${escapeStyleField(fontFamilyName)},$fontPx,${style.textColor.toAssColor()},$unsung,$outlineColor,$backColour,$bold,0,0,0,100,100,0,0,$borderStyle,$outline,$shadow,${style.position.assAlignment},$marginLR,$marginLR,$marginV,1\n")
        if (second != null) {
            // سبک «Anc»: همان اندازه و رنگ، با فونت پایه که نشانه‌های دبیره‌های باستانی را دارد
            sb.append("Style: Anc,${escapeStyleField(ancientFontFamily!!)},$fontPx,${style.textColor.toAssColor()},$unsung,$outlineColor,$backColour,$bold,0,0,0,100,100,0,0,$borderStyle,$outline,$shadow,${style.position.assAlignment},$marginLR,$marginLR,$marginV,1\n")
        }
        sb.append("\n")
        sb.append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        val anchor = anchorPoint(style.position, w, h, marginLR, marginV)
        lines.sortedBy { it.startSeconds }.forEachIndexed { index, raw ->
            val line = SubtitleLine(sanitize(raw.text), raw.startSeconds, raw.endSeconds)
            val suffix = secondSuffix(raw, second)
            val box = TextBox.of(line.text, style, w, h, fontPx, marginLR, marginV, measure)
            // لایه‌های کمکی افکت‌های چندلایه (چکیدن خون زیر متن؛ برق عبوری روی متن)
            if (style.effect == SubtitleEffect.BLOOD_DRIP) sb.append(bloodDripLayers(line, fontPx, box, index))
            val durMs = ((line.endSeconds - line.startSeconds).coerceAtLeast(0.05) * 1000.0).toInt()
            when (style.effect) {
                SubtitleEffect.TYPEWRITER -> sb.append(buildTypewriterDialogues(line, suffix))
                SubtitleEffect.WORD_BY_WORD -> sb.append(buildWordByWordDialogues(line, suffix))
                SubtitleEffect.KARAOKE -> sb.append(buildKaraokeDialogue(line, suffix))
                else -> sb.append(buildSimpleDialogue(line, effectTag(style.effect, style, w, h, anchor, box, durMs), suffix))
            }
            if (style.effect == SubtitleEffect.LIGHT_SWEEP && !style.boxEnabled) {
                sb.append(lightSweepLayer(line, suffix, fontPx, box, h))
            }
            // ستاره‌های چشمک‌زن روی متن (لایهٔ بالاتر از متن)
            if (style.effect == SubtitleEffect.SPARKLE) sb.append(sparkleLayers(line, fontPx, box, index))
        }
        return sb.toString()
    }

    /** آکولادها در ASS «تگ» حساب می‌شوند؛ برای این‌که متن کاربر خراب نشود به پرانتز تبدیل می‌شوند. */
    private fun sanitize(text: String): String = text.replace("{", "(").replace("}", ")")

    private fun mixColors(a: Int, b: Int, t: Float): Int {
        fun m(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
        return Color.argb(255, m(Color.red(a), Color.red(b)), m(Color.green(a), Color.green(b)), m(Color.blue(a), Color.blue(b)))
    }

    /** نقطهٔ لنگر متن (برای افکت‌های حرکتی) بر اساس جای زیرنویس. */
    private fun anchorPoint(pos: SubtitlePosition, w: Int, h: Int, marginLR: Int, marginV: Int): Pair<Int, Int> {
        val a = pos.assAlignment - 1
        val col = a % 3
        val row = a / 3 // 0 پایین، 1 وسط، 2 بالا
        val x = when (col) { 0 -> marginLR; 1 -> w / 2; else -> w - marginLR }
        val y = when (row) { 2 -> marginV; 1 -> h / 2; else -> h - marginV }
        return Pair(x, y)
    }

    /** خط دوم دوزبانه: «\N» + رفتن به سبک Anc + متن تبدیل‌شده؛ بدون خط دوم رشتهٔ خالی. */
    private fun secondSuffix(line: SubtitleLine, script: AncientScript?): String {
        if (script == null) return ""
        val converted = try {
            ScriptConverter.convert(line.text, script)
        } catch (_: Exception) {
            ""
        }.replace("\r", "").trim()
        if (converted.isEmpty()) return ""
        return "\\N{\\rAnc}" + sanitize(converted).replace("\n", "\\N")
    }

    /** رنگ در قالب تگ ASS (بدون آلفا): &HBBGGRR& */
    private fun assTagColor(c: Int): String =
        String.format(Locale.US, "&H%02X%02X%02X&", Color.blue(c), Color.green(c), Color.red(c))

    private fun effectTag(
        effect: SubtitleEffect, style: SubtitleStyle, w: Int, h: Int, anchor: Pair<Int, Int>,
        box: TextBox? = null, durMs: Int = 0
    ): String? {
        val tag = rawEffectTag(effect, style, w, h, anchor, box, durMs) ?: return null
        // در حالت «جعبه»، رنگ حاشیه همان رنگ جعبه است؛ تغییر آن جعبه را رنگی می‌کرد
        return if (style.boxEnabled) tag.replace(Regex("\\\\3c&H[0-9A-Fa-f]{6}&"), "") else tag
    }

    private fun rawEffectTag(
        effect: SubtitleEffect, style: SubtitleStyle, w: Int, h: Int, anchor: Pair<Int, Int>,
        box: TextBox?, durMs: Int
    ): String? {
        val an = "\\an${style.position.assAlignment}"
        val x = anchor.first
        val y = anchor.second
        val dy = (h * 0.14).toInt()
        val dx = (w * 0.30).toInt()
        return when (effect) {
            SubtitleEffect.NONE -> null
            SubtitleEffect.FADE -> "\\fad(300,300)"
            SubtitleEffect.ZOOM_IN -> "\\fscx10\\fscy10\\t(0,280,\\fscx100\\fscy100)"
            SubtitleEffect.SLIDE_UP -> "$an\\move($x,${y + dy},$x,$y,0,420)"
            SubtitleEffect.SLIDE_DOWN -> "$an\\move($x,${y - dy},$x,$y,0,420)"
            SubtitleEffect.SLIDE_LEFT -> "$an\\move(${x - dx},$y,$x,$y,0,420)"
            SubtitleEffect.SLIDE_RIGHT -> "$an\\move(${x + dx},$y,$x,$y,0,420)"
            SubtitleEffect.POP -> "\\fscx65\\fscy65\\t(0,180,\\fscx115\\fscy115)\\t(180,320,\\fscx100\\fscy100)"
            SubtitleEffect.BOUNCE -> "\\fry20\\t(0,180,\\fry-10)\\t(180,360,\\fry0)"
            SubtitleEffect.ROTATE -> "\\frz-12\\t(0,350,\\frz0)"
            SubtitleEffect.SHAKE -> "\\t(0,60,\\frz3)\\t(60,120,\\frz-3)\\t(120,180,\\frz2)\\t(180,240,\\frz-2)\\t(240,300,\\frz0)"
            SubtitleEffect.FLASH -> "\\t(0,90,1,\\alpha&H00&)\\t(90,180,1,\\alpha&HA0&)\\t(180,260,1,\\alpha&H00&)"
            SubtitleEffect.BLUR_IN -> "\\blur6\\t(0,320,\\blur0)\\fad(280,0)"
            SubtitleEffect.WAVE -> "\\t(0,150,\\fry8)\\t(150,300,\\fry-8)\\t(300,450,\\fry4)\\t(450,600,\\fry0)"
            SubtitleEffect.ELASTIC -> "\\fscx130\\fscy130\\t(0,150,\\fscx85\\fscy85)\\t(150,260,\\fscx108\\fscy108)\\t(260,340,\\fscx100\\fscy100)"
            SubtitleEffect.NEON_GLOW -> "\\t(0,260,\\bord1\\3c&HFF00FF&)\\t(260,520,\\bord4\\3c&H00FFFF&)\\t(520,780,\\bord1\\3c&HFF00FF&)"
            SubtitleEffect.ZOOM_OUT -> "\\fscx240\\fscy240\\fad(200,0)\\t(0,320,\\fscx100\\fscy100)"
            SubtitleEffect.SPIN_IN -> "\\frz360\\fscx30\\fscy30\\t(0,450,\\frz0\\fscx100\\fscy100)"
            SubtitleEffect.FLIP -> "\\frx90\\t(0,350,\\frx0)"
            SubtitleEffect.WIPE_RIGHT -> "\\clip($w,0,$w,$h)\\t(0,420,\\clip(0,0,$w,$h))"
            SubtitleEffect.GLITCH -> "\\t(0,60,\\frz2\\3c&H0000FF&)\\t(60,120,\\frz-2\\3c&HFFFF00&)\\t(120,180,\\frz1\\3c&HFF00FF&)\\t(180,240,\\frz0\\3c&H000000&)"
            SubtitleEffect.RAINBOW -> "\\t(0,250,\\1c&H00FFFF&)\\t(250,500,\\1c&H00FF00&)\\t(500,750,\\1c&HFFFF00&)\\t(750,1000,\\1c&HFF00FF&)\\t(1000,1250,\\1c${assTagColor(style.textColor)})"
            SubtitleEffect.DROP_SHADOW -> "\\shad14\\fscx112\\fscy112\\t(0,350,\\shad1\\fscx100\\fscy100)"
            SubtitleEffect.HEARTBEAT -> "\\t(0,200,\\fscx112\\fscy112)\\t(200,400,\\fscx100\\fscy100)\\t(400,600,\\fscx112\\fscy112)\\t(600,800,\\fscx100\\fscy100)"
            SubtitleEffect.TYPEWRITER, SubtitleEffect.WORD_BY_WORD, SubtitleEffect.KARAOKE -> null

            // ---------- افکت‌های حرفه‌ای تازه ----------
            SubtitleEffect.BLOOD_DRIP -> "\\1c&H1414C8&\\3c&H00002E&\\blur0.8\\fad(120,0)"
            SubtitleEffect.FIRE -> "\\1c&H00F0FF&\\3c&H0050FF&\\blur2\\fad(150,0)" +
                "\\t(0,500,\\1c&H00A5FF&\\3c&H0000D0&\\blur1)\\t(500,1000,\\1c&H0045FF&\\3c&H00008B&)" +
                "\\t(0,120,\\fscy104)\\t(120,240,\\fscy98)\\t(240,360,\\fscy103)\\t(360,480,\\fscy100)"
            SubtitleEffect.ICE_FROST -> "\\1c&HFFF0C8&\\3c&HE0A030&\\blur4\\fscx106\\fscy106\\fad(250,0)" +
                "\\t(0,420,\\blur0.6\\fscx100\\fscy100)"
            SubtitleEffect.CINEMATIC_SPACING -> "\\fsp34\\blur3\\alpha&HFF&\\t(0,1000,\\fsp0\\blur0\\alpha&H00&)"
            SubtitleEffect.GOLD_SHINE -> "\\1c&H37AFD4&\\3c&H0A5A8B&\\fad(200,0)" +
                "\\t(0,350,\\1c&H7FE6FF&)\\t(350,700,\\1c&H37AFD4&)\\t(700,1050,\\1c&H8CEBFF&)\\t(1050,1400,\\1c&H37AFD4&)"
            SubtitleEffect.RGB_SPLIT -> "\\bord2\\3c&H0000FF&\\xshad7\\yshad0\\4c&HFF8800&\\4a&H30&" +
                "\\t(0,260,\\xshad-5)\\t(260,520,\\xshad3)\\t(520,760,\\xshad0\\bord1)"
            SubtitleEffect.ELECTRIC -> "\\1c&HFFFFFF&\\3c&HFFE000&\\bord3\\blur2" +
                "\\t(0,60,\\alpha&H80&)\\t(60,120,\\alpha&H00&)\\t(120,200,\\alpha&H90&)\\t(200,260,\\alpha&H00&)" +
                "\\t(0,120,\\frz1.5)\\t(120,240,\\frz-1.5)\\t(240,420,\\frz0\\3c&HFF9000&\\blur1)"
            SubtitleEffect.NEON_FLICKER -> "\\1c&HFFFFFF&\\3c&HC828FF&\\bord4\\blur3\\alpha&HFF&" +
                "\\t(0,80,\\alpha&H00&)\\t(80,160,\\alpha&HFF&)\\t(160,240,\\alpha&H00&)\\t(240,300,\\alpha&H70&)\\t(300,380,\\alpha&H00&)"
            SubtitleEffect.LIGHT_SWEEP -> "\\fad(150,0)"
            SubtitleEffect.MELT -> "\\fscy165\\fscx94\\blur3\\alpha&H80&\\t(0,650,\\fscy100\\fscx100\\blur0\\alpha&H00&)"
            SubtitleEffect.HORROR_FLICKER -> "\\1c&HC0C0C0&\\3c&H000000&\\blur1.5\\frz1" +
                "\\t(0,70,\\alpha&HFF&)\\t(70,140,\\alpha&H00&)\\t(140,250,\\alpha&HFF&)\\t(250,330,\\alpha&H00&)" +
                "\\t(330,420,\\alpha&H80&)\\t(420,520,\\alpha&H00&)\\t(0,520,\\frz-1)"
            SubtitleEffect.SMOKE_FADE -> "\\blur12\\alpha&HFF&\\fscx120\\fscy120\\t(0,750,\\blur0\\alpha&H00&\\fscx100\\fscy100)"
            SubtitleEffect.STAMP -> "\\fscx300\\fscy300\\alpha&HFF&\\frz-8" +
                "\\t(0,160,\\fscx92\\fscy92\\alpha&H00&)\\t(160,260,\\fscx100\\fscy100\\frz0)"

            // ---------- افکت‌های متحرک تازه (نسخهٔ دوم) ----------
            SubtitleEffect.SWING -> {
                // آونگ: چرخش میرا حولِ نقطه‌ای بالای متن
                val ox = box?.let { (it.left + it.width / 2.0).toInt() } ?: x
                val oy = box?.let { it.top.toInt() } ?: (y - (h * 0.05).toInt())
                "\\org($ox,$oy)\\frz-12\\fad(120,0)" +
                    "\\t(0,280,\\frz10)\\t(280,600,\\frz-7)\\t(600,880,\\frz4)\\t(880,1120,\\frz-2)\\t(1120,1350,\\frz0)"
            }
            SubtitleEffect.JELLO ->
                "\\fscx55\\fscy150\\fad(100,0)" +
                    "\\t(0,120,\\fscx128\\fscy78)\\t(120,240,\\fscx86\\fscy116)\\t(240,360,\\fscx110\\fscy93)" +
                    "\\t(360,480,\\fscx96\\fscy105)\\t(480,600,\\fscx100\\fscy100)"
            SubtitleEffect.BREATHE -> {
                // تنفس نرم: بزرگ و کوچک شدن تکراری تا پایان خط
                val sb = StringBuilder("\\fad(250,0)")
                val period = 1400
                val cycles = (durMs / period).coerceIn(1, 40)
                for (i in 0 until cycles) {
                    val t0 = i * period
                    sb.append("\\t($t0,${t0 + period / 2},\\fscx106\\fscy106)")
                    sb.append("\\t(${t0 + period / 2},${t0 + period},\\fscx100\\fscy100)")
                }
                sb.toString()
            }
            SubtitleEffect.WARP_SPEED ->
                "$an\\move(${x + dx * 2},$y,$x,$y,0,320)\\blur9\\fscx160\\fad(60,0)\\t(0,320,\\blur0\\fscx100)"
            SubtitleEffect.REVEAL_CENTER -> {
                val pad = (w * 0.03).toInt()
                val l = box?.let { (it.left - pad).toInt().coerceAtLeast(0) } ?: 0
                val r = box?.let { (it.left + it.width + pad).toInt().coerceAtMost(w) } ?: w
                val c = (l + r) / 2
                "\\clip($c,0,$c,$h)\\t(0,480,\\clip($l,0,$r,$h))"
            }
            SubtitleEffect.OUTLINE_REVEAL -> {
                val sc = minOf(w, h) / 720.0
                val endBord = if (style.boxEnabled) (8.0 * sc).toInt().coerceAtLeast(4)
                else (style.outlineSize.coerceIn(0, 10) * sc).toInt()
                val startBord = if (style.boxEnabled) endBord else (5.0 * sc).toInt().coerceAtLeast(2)
                "\\1a&HFF&\\3c${assTagColor(style.textColor)}\\bord$startBord" +
                    "\\t(300,850,\\1a&H00&)\\t(850,1200,\\3c${assTagColor(style.outlineColor)}\\bord$endBord)"
            }
            SubtitleEffect.TILT_3D -> "\\frx58\\fry-34\\fad(180,0)\\t(0,600,\\frx0\\fry0)"
            SubtitleEffect.SPARKLE ->
                "\\fad(220,0)\\t(0,260,\\1c&HFFFFFF&)\\t(260,620,\\1c${assTagColor(style.textColor)})" +
                    "\\t(900,1050,\\1c&HFFFFFF&)\\t(1050,1300,\\1c${assTagColor(style.textColor)})"

            // ---------- جلوه‌های ثابت روی حروف ----------
            SubtitleEffect.STYLE_SHADOW -> "\\shad4\\4c&H000000&\\4a&H55&"
            SubtitleEffect.STYLE_SOFT_SHADOW -> "\\shad6\\blur2\\4c&H000000&\\4a&H88&"
            SubtitleEffect.STYLE_GLOW -> "\\3c${assTagColor(style.textColor)}\\bord5\\blur5\\3a&H60&"
            SubtitleEffect.STYLE_NEON -> "\\3c&HFFFF00&\\bord6\\blur6\\3a&H30&"
            SubtitleEffect.STYLE_EMBOSS -> "\\shad2\\4c&HFFFFFF&\\4a&H40&\\bord1"
            SubtitleEffect.STYLE_SPACED -> "\\fsp8"
            SubtitleEffect.STYLE_UNDERLINE -> "\\u1"

            // افکتی که در آینده به enum اضافه شود و اینجا تگ نداشته باشد، بدون خطا بدون تگ اجرا می‌شود
            else -> null
        }
    }

    // ------------------------------------------------------------------
    // افکت‌های چندلایه: چکیدن خون و برق عبوری
    // ------------------------------------------------------------------

    /** جعبهٔ تقریبیِ متن روی فیلم (برای جای قطره‌های خون و مسیر برق عبوری). */
    private class TextBox(val left: Double, val width: Double, val top: Double, val bottom: Double) {
        companion object {
            fun of(
                text: String, style: SubtitleStyle, w: Int, h: Int, fontPx: Int,
                marginLR: Int, marginV: Int, measure: ((String, Int) -> Double)?
            ): TextBox {
                val rows = text.split("\n")
                val longest = rows.maxByOrNull { it.length } ?: ""
                val est = longest.length * fontPx * 0.52
                val tw = (try { measure?.invoke(longest, fontPx) } catch (_: Exception) { null } ?: est)
                    .coerceIn(fontPx.toDouble(), w * 0.96)
                val th = fontPx * 1.2 * rows.size.coerceAtLeast(1)
                val a = style.position.assAlignment - 1
                val col = a % 3
                val row = a / 3
                val left = when (col) { 0 -> marginLR.toDouble(); 1 -> (w - tw) / 2.0; else -> w - marginLR - tw }
                val bottom = when (row) { 2 -> marginV + th; 1 -> h / 2.0 + th / 2.0; else -> (h - marginV).toDouble() }
                return TextBox(left, tw, bottom - th, bottom)
            }
        }
    }

    /** نقشهٔ برداری یک قطره: ستون باریک + سر گرد (جهت ساعت‌گرد تا با قاعدهٔ non-zero یکی شوند). */
    private fun dripPath(dw: Int, len: Int): String {
        val r = dw * 0.95
        val cx = dw / 2.0
        val cy = len.toDouble()
        val k = r * 0.5523
        fun f(v: Double) = Math.round(v).toString()
        return "m 0 0 l $dw 0 l $dw $len l 0 $len " +
            "m ${f(cx)} ${f(cy - r)} " +
            "b ${f(cx + k)} ${f(cy - r)} ${f(cx + r)} ${f(cy - k)} ${f(cx + r)} ${f(cy)} " +
            "b ${f(cx + r)} ${f(cy + k)} ${f(cx + k)} ${f(cy + r)} ${f(cx)} ${f(cy + r)} " +
            "b ${f(cx - k)} ${f(cy + r)} ${f(cx - r)} ${f(cy + k)} ${f(cx - r)} ${f(cy)} " +
            "b ${f(cx - r)} ${f(cy - k)} ${f(cx - k)} ${f(cy - r)} ${f(cx)} ${f(cy - r)}"
    }

    /** قطره‌های خون که از پایین حروف آهسته پایین می‌خزند؛ هر قطره یک لایهٔ برداری جدا (\\p1). */
    private fun bloodDripLayers(line: SubtitleLine, fontPx: Int, box: TextBox, index: Int): String {
        val dur = ((line.endSeconds - line.startSeconds).coerceAtLeast(0.2) * 1000.0).toInt()
        val rnd = java.util.Random(line.text.hashCode().toLong() * 31L + index)
        val n = (box.width / (fontPx * 0.8)).toInt().coerceIn(3, 10)
        val sb = StringBuilder()
        for (i in 0 until n) {
            val x = box.left + box.width * (i + 0.2 + 0.6 * rnd.nextDouble()) / n
            val dw = (fontPx * (0.07 + 0.06 * rnd.nextDouble())).toInt().coerceAtLeast(3)
            val len = (fontPx * (0.5 + 1.7 * rnd.nextDouble())).toInt().coerceAtLeast(8)
            var delay = (rnd.nextDouble() * 500.0).toInt()
            var grow = (700 + len * 9).coerceAtMost(1900)
            if (delay + grow > dur) { // خط کوتاه است؛ زمان‌ها فشرده می‌شوند
                val f = dur.toDouble() / (delay + grow)
                delay = (delay * f).toInt(); grow = (grow * f).toInt().coerceAtLeast(60)
            }
            val y = (box.bottom - fontPx * 0.28).toInt()
            sb.append("Dialogue: 0,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,,")
            sb.append("{\\an7\\pos(${x.toInt()},$y)\\bord0\\shad0\\blur0.6\\1c&H1010B8&\\fscy4")
            sb.append("\\t($delay,${delay + grow},\\fscy100)\\fad(0,150)\\p1}")
            sb.append(dripPath(dw, len)).append("{\\p0}\n")
        }
        return sb.toString()
    }

    /** نقشهٔ برداری یک ستارهٔ چهارپر؛ همهٔ مختصات مثبت‌اند و گوشهٔ بالا-چپ (۰،۰) است. */
    private fun starPath(r: Int): String {
        val k = (r * 0.24).toInt().coerceAtLeast(1)
        val c = r
        val d = r * 2
        return "m $c 0 l ${c + k} ${c - k} l $d $c l ${c + k} ${c + k} l $c $d " +
            "l ${c - k} ${c + k} l 0 $c l ${c - k} ${c - k}"
    }

    /** ستاره‌های چشمک‌زن اطراف متن؛ هر ستاره یک لایهٔ برداری با چند چشمک در طول خط (\\p1). */
    private fun sparkleLayers(line: SubtitleLine, fontPx: Int, box: TextBox, index: Int): String {
        val dur = ((line.endSeconds - line.startSeconds).coerceAtLeast(0.2) * 1000.0).toInt()
        val rnd = java.util.Random(line.text.hashCode().toLong() * 17L + index + 5L)
        val n = (box.width / (fontPx * 1.1)).toInt().coerceIn(4, 12)
        val sb = StringBuilder()
        for (i in 0 until n) {
            val r = (fontPx * (0.1 + 0.16 * rnd.nextDouble())).toInt().coerceAtLeast(4)
            val cx = box.left - fontPx * 0.2 + (box.width + fontPx * 0.4) * rnd.nextDouble()
            val cy = box.top - fontPx * 0.3 + ((box.bottom - box.top) + fontPx * 0.5) * rnd.nextDouble()
            val col = if (rnd.nextBoolean()) "&HFFFFFF&" else "&H5AD6FF&"
            val tags = StringBuilder()
            tags.append("{\\an7\\pos(${(cx - r).toInt()},${(cy - r).toInt()})\\bord0\\shad0\\blur0.7\\1c$col\\alpha&HFF&")
            val twinkles = if (dur > 1800) 3 else 2
            for (k in 0 until twinkles) {
                val room = (dur - 500).coerceAtLeast(60)
                val t0 = ((room.toDouble() / twinkles) * (k + rnd.nextDouble() * 0.85)).toInt()
                tags.append("\\t($t0,${t0 + 130},\\alpha&H00&)\\t(${t0 + 130},${t0 + 360},\\alpha&HFF&)")
            }
            tags.append("\\p1}")
            sb.append("Dialogue: 2,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,,")
            sb.append(tags).append(starPath(r)).append("{\\p0}\n")
        }
        return sb.toString()
    }

    /** لایهٔ سفیدِ باریکی که روی حروف از چپ به راست می‌گذرد (Shine). */
    private fun lightSweepLayer(line: SubtitleLine, suffix: String, fontPx: Int, box: TextBox, h: Int): String {
        val dur = ((line.endSeconds - line.startSeconds).coerceAtLeast(0.2) * 1000.0).toInt()
        val bw = (fontPx * 1.2).toInt()
        val x0 = (box.left - bw).toInt()
        val x1 = (box.left + box.width).toInt()
        val delay = 200.coerceAtMost(dur / 3)
        val sweep = 900.coerceAtMost((dur * 0.6).toInt()).coerceAtLeast(150)
        return "Dialogue: 1,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,," +
            "{\\1c&HFFFFFF&\\bord0\\shad0\\blur2\\clip($x0,0,${x0 + bw},$h)" +
            "\\t($delay,${delay + sweep},\\clip($x1,0,${x1 + bw},$h))}" +
            "${line.text.replace("\n", "\\N")}$suffix\n"
    }

    private fun buildSimpleDialogue(line: SubtitleLine, overrideTag: String?, suffix: String = ""): String {
        val prefix = if (overrideTag != null) "{$overrideTag}" else ""
        return "Dialogue: 0,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,,$prefix${line.text.replace("\n", "\\N")}$suffix\n"
    }

    /** افکت کارائوکه: هر کلمه به نسبت طولش با «\kf» از رنگ کم‌رنگ به رنگ اصلی پر می‌شود. */
    private fun buildKaraokeDialogue(line: SubtitleLine, suffix: String = ""): String {
        val words = line.text.split(" ").filter { it.isNotEmpty() }
        if (words.isEmpty()) return ""
        val duration = (line.endSeconds - line.startSeconds).coerceAtLeast(0.1)
        val totalCs = (duration * 100.0 * 0.85).toInt().coerceAtLeast(words.size)
        val weights = words.map { it.length.coerceAtLeast(1) }
        val weightSum = weights.sum().toDouble()
        val text = StringBuilder()
        for (i in words.indices) {
            val cs = (totalCs * weights[i] / weightSum).toInt().coerceAtLeast(1)
            text.append("{\\kf").append(cs).append("}").append(words[i].replace("\n", "\\N"))
            if (i < words.size - 1) text.append(" ")
        }
        return "Dialogue: 0,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,,$text$suffix\n"
    }

    private fun buildTypewriterDialogues(line: SubtitleLine, suffix: String = ""): String {
        val fullText = line.text
        if (fullText.isEmpty()) return ""
        // با «نقطه‌کد» کار می‌کنیم نه «Char»: نویسه‌های دبیره‌های باستانی (میخی، پهلوی، ...) دو واحد UTF-16 هستند
        // و برش وسط آن‌ها در هر فریم یک مربع خراب نشان می‌داد.
        val ends = ArrayList<Int>()
        var idx = 0
        while (idx < fullText.length) {
            idx += Character.charCount(fullText.codePointAt(idx))
            ends.add(idx)
        }
        val n = ends.size
        val sb = StringBuilder()
        val duration = (line.endSeconds - line.startSeconds).coerceAtLeast(0.05)
        val revealDuration = (n * 0.06).coerceAtMost(duration * 0.6)
        val per = revealDuration / n
        for (i in 1..n) {
            val s = line.startSeconds + (i - 1) * per
            val e = if (i == n) line.endSeconds else line.startSeconds + i * per
            sb.append("Dialogue: 0,${formatAssTime(s)},${formatAssTime(e)},Default,,0,0,0,,${fullText.substring(0, ends[i - 1]).replace("\n", "\\N")}$suffix\n")
        }
        return sb.toString()
    }

    // ---------- افکت «کلمه به کلمه» ----------
    // زمان‌بندی بین خروجی نهایی و پیش‌نمایش مشترک است تا هر دو یکسان دیده شوند.
    fun wordsOf(text: String): List<String> = text.split(" ").filter { it.isNotEmpty() }

    private fun wordTiming(line: SubtitleLine, n: Int): Double {
        val duration = (line.endSeconds - line.startSeconds).coerceAtLeast(0.05)
        return minOf(n * 0.28, duration * 0.6) / n
    }

    /** کلمه‌های قابل‌نمایش در لحظهٔ [sec] (برای پیش‌نمایش) */
    fun wordsVisibleAt(line: SubtitleLine, sec: Double): List<String> {
        val words = wordsOf(line.text)
        if (words.size <= 1) return words
        val per = wordTiming(line, words.size)
        val count = (((sec - line.startSeconds) / per).toInt() + 1).coerceIn(1, words.size)
        return words.take(count)
    }

    /** تعداد کلمه‌هایی که در لحظهٔ [sec] در افکت کارائوکه پر شده‌اند (برای پیش‌نمایش). */
    fun karaokeWordsDone(line: SubtitleLine, sec: Double): Int {
        val words = wordsOf(line.text)
        if (words.isEmpty()) return 0
        val duration = (line.endSeconds - line.startSeconds).coerceAtLeast(0.1)
        val weights = words.map { it.length.coerceAtLeast(1) }
        val sum = weights.sum().toDouble()
        val progress = ((sec - line.startSeconds) / (duration * 0.85)).coerceIn(0.0, 1.0)
        var acc = 0.0
        var done = 0
        for (i in words.indices) {
            acc += weights[i] / sum
            if (progress >= acc - 1e-6) done = i + 1
        }
        return done
    }

    private fun buildWordByWordDialogues(line: SubtitleLine, suffix: String = ""): String {
        val words = wordsOf(line.text)
        if (words.size <= 1) return buildSimpleDialogue(line, null, suffix)
        val per = wordTiming(line, words.size)
        val sb = StringBuilder()
        for (i in 1..words.size) {
            val s = line.startSeconds + (i - 1) * per
            val e = if (i == words.size) line.endSeconds else line.startSeconds + i * per
            sb.append("Dialogue: 0,${formatAssTime(s)},${formatAssTime(e)},Default,,0,0,0,,${words.take(i).joinToString(" ").replace("\n", "\\N")}$suffix\n")
        }
        return sb.toString()
    }

    fun writeToFile(content: String, file: File) = file.writeText(content, Charsets.UTF_8)
    private fun escapeStyleField(value: String) = value.replace(",", " ")

    /** زمان ASS به شکل H:MM:SS.CC؛ ابتدا به صدم ثانیه گرد می‌شود تا هرگز «۶۰.۰۰» ثانیه نشان داده نشود. */
    fun formatAssTime(totalSeconds: Double): String {
        val cs = Math.round(totalSeconds.coerceAtLeast(0.0) * 100.0)
        val h = cs / 360000L
        val m = (cs % 360000L) / 6000L
        val s = (cs % 6000L) / 100L
        val c = cs % 100L
        return String.format(Locale.US, "%d:%02d:%02d.%02d", h, m, s, c)
    }

    /** ارقام فارسی/عربی را لاتین و جداکنندهٔ اعشار فارسی/ویرگول را نقطه می‌کند. */
    private fun normalizeDigits(s: String): String {
        val sb = StringBuilder(s.length)
        for (ch in s) {
            sb.append(
                when (ch) {
                    in '۰'..'۹' -> '0' + (ch - '۰')
                    in '٠'..'٩' -> '0' + (ch - '٠')
                    '٫', '،', ',' -> '.'
                    else -> ch
                }
            )
        }
        return sb.toString()
    }

    /** زمان را به ثانیه می‌خواند: «۶۵٫۵»، «۱:۰۵٫۵» یا «۰:۰۱:۰۵٫۵». ارقام فارسی هم پذیرفته می‌شود؛ منفی و نامعتبر = null. */
    fun parseTimeInput(input: String): Double? {
        val p = normalizeDigits(input.trim()).split(":").map { it.trim() }
        val v = try {
            when (p.size) {
                1 -> p[0].toDouble()
                2 -> p[0].toDouble() * 60 + p[1].toDouble()
                3 -> p[0].toDouble() * 3600 + p[1].toDouble() * 60 + p[2].toDouble()
                else -> return null
            }
        } catch (_: NumberFormatException) {
            return null
        }
        return if (v.isNaN() || v.isInfinite() || v < 0.0) null else v
    }

    fun formatForDisplay(totalSeconds: Double): String {
        val cs = Math.round(totalSeconds.coerceAtLeast(0.0) * 100.0)
        val m = cs / 6000L
        val s = (cs % 6000L) / 100L
        val c = cs % 100L
        return PersianDigits.toPersian(String.format(Locale.US, "%d:%02d.%02d", m, s, c))
    }

    /** زمان SRT: 00:00:03,500 */
    fun formatSrtTime(totalSeconds: Double): String {
        val ms = Math.round(totalSeconds.coerceAtLeast(0.0) * 1000.0)
        val h = ms / 3_600_000L
        val m = (ms % 3_600_000L) / 60_000L
        val s = (ms % 60_000L) / 1000L
        val r = ms % 1000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", h, m, s, r)
    }

    /** خروجی فایل SRT از فهرست خط‌ها. */
    fun toSrt(lines: List<SubtitleLine>): String {
        val sb = StringBuilder()
        lines.sortedBy { it.startSeconds }.forEachIndexed { i, l ->
            sb.append(i + 1).append('\n')
            sb.append(formatSrtTime(l.startSeconds)).append(" --> ").append(formatSrtTime(l.endSeconds)).append('\n')
            sb.append(l.text.trim()).append("\n\n")
        }
        return sb.toString()
    }
}
