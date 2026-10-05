package com.example.persianfontkeyboard

import java.io.File
import java.util.Locale

data class SubtitleLine(
    var text: String,
    var startSeconds: Double,
    var endSeconds: Double
)

enum class SubtitleEffect(val displayName: String) {
    NONE("بدون افکت"),
    FADE("محو شدن"),
    TYPEWRITER("تایپ‌رایتر"),
    ZOOM_IN("بزرگ شدن"),
    SLIDE_UP("ورود از پایین"),
    SLIDE_DOWN("ورود از بالا"),
    SLIDE_LEFT("ورود از چپ"),
    SLIDE_RIGHT("ورود از راست"),
    POP("Pop / جهش"),
    BOUNCE("Bounce / پرش"),
    ROTATE("چرخش کوتاه"),
    SHAKE("لرزش"),
    FLASH("فلاش / درخشش"),
    BLUR_IN("محو به واضح (بلور)"),
    WAVE("موج"),
    ELASTIC("کشسان / فنری"),
    NEON_GLOW("درخشش نئونی"),
    ZOOM_OUT("کوچک شدن از بزرگ"),
    SPIN_IN("چرخش کامل"),
    FLIP("ورق زدن (Flip)"),
    WIPE_RIGHT("پرده از راست (Wipe)"),
    GLITCH("گلیچ"),
    RAINBOW("رنگین‌کمان"),
    DROP_SHADOW("فرود با سایه"),
    HEARTBEAT("ضربان"),
    WORD_BY_WORD("کلمه به کلمه")
}

object AssSubtitleBuilder {
    /**
     * ancientFontFamily: نام خانوادهٔ فونت پایهٔ برنامه (که نشانه‌های دبیره‌های باستانی را دارد)؛
     * فقط وقتی style.secondScript پر است لازم است. اگر null باشد خط دوم ساخته نمی‌شود.
     */
    fun build(lines: List<SubtitleLine>, fontFamilyName: String, style: SubtitleStyle, ancientFontFamily: String? = null): String {
        val second = style.secondScript?.takeIf { ancientFontFamily != null }
        val sb = StringBuilder()
        sb.append("[Script Info]\n")
        sb.append("ScriptType: v4.00+\nPlayResX: 1280\nPlayResY: 720\nScaledBorderAndShadow: yes\n\n")
        sb.append("[V4+ Styles]\n")
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        sb.append("Style: Default,${escapeStyleField(fontFamilyName)},${(style.fontSizeSp * 2.4f).toInt()},${style.textColor.toAssColor()},&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,3,1,${style.position.assAlignment},45,45,42,1\n")
        if (second != null) {
            // سبک «Anc»: همان اندازه و رنگ، با فونت پایه که نشانه‌های دبیره‌های باستانی را دارد
            sb.append("Style: Anc,${escapeStyleField(ancientFontFamily!!)},${(style.fontSizeSp * 2.4f).toInt()},${style.textColor.toAssColor()},&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,3,1,${style.position.assAlignment},45,45,42,1\n")
        }
        sb.append("\n")
        sb.append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        lines.sortedBy { it.startSeconds }.forEach { line ->
            val suffix = secondSuffix(line, second)
            when (style.effect) {
                SubtitleEffect.TYPEWRITER -> sb.append(buildTypewriterDialogues(line, suffix))
                SubtitleEffect.WORD_BY_WORD -> sb.append(buildWordByWordDialogues(line, suffix))
                else -> sb.append(buildSimpleDialogue(line, effectTag(style.effect, style.textColor), suffix))
            }
        }
        return sb.toString()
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
        return "\\N{\\rAnc}" + converted.replace("\n", "\\N")
    }

    /** رنگ در قالب تگ ASS (بدون آلفا): &HBBGGRR& */
    private fun assTagColor(c: Int): String =
        String.format(Locale.US, "&H%02X%02X%02X&", android.graphics.Color.blue(c), android.graphics.Color.green(c), android.graphics.Color.red(c))

    private fun effectTag(effect: SubtitleEffect, textColor: Int): String? = when (effect) {
        SubtitleEffect.NONE -> null
        SubtitleEffect.FADE -> "\\fad(300,300)"
        SubtitleEffect.ZOOM_IN -> "\\fscx10\\fscy10\\t(0,280,\\fscx100\\fscy100)"
        SubtitleEffect.SLIDE_UP -> "\\move(640,790,640,660,0,420)"
        SubtitleEffect.SLIDE_DOWN -> "\\move(640,-70,640,60,0,420)"
        SubtitleEffect.SLIDE_LEFT -> "\\move(-160,650,640,650,0,420)"
        SubtitleEffect.SLIDE_RIGHT -> "\\move(1440,650,640,650,0,420)"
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
        SubtitleEffect.WIPE_RIGHT -> "\\clip(1280,0,1280,720)\\t(0,420,\\clip(0,0,1280,720))"
        SubtitleEffect.GLITCH -> "\\t(0,60,\\frz2\\3c&H0000FF&)\\t(60,120,\\frz-2\\3c&HFFFF00&)\\t(120,180,\\frz1\\3c&HFF00FF&)\\t(180,240,\\frz0\\3c&H000000&)"
        SubtitleEffect.RAINBOW -> "\\t(0,250,\\1c&H00FFFF&)\\t(250,500,\\1c&H00FF00&)\\t(500,750,\\1c&HFFFF00&)\\t(750,1000,\\1c&HFF00FF&)\\t(1000,1250,\\1c${assTagColor(textColor)})"
        SubtitleEffect.DROP_SHADOW -> "\\shad14\\fscx112\\fscy112\\t(0,350,\\shad1\\fscx100\\fscy100)"
        SubtitleEffect.HEARTBEAT -> "\\t(0,200,\\fscx112\\fscy112)\\t(200,400,\\fscx100\\fscy100)\\t(400,600,\\fscx112\\fscy112)\\t(600,800,\\fscx100\\fscy100)"
        SubtitleEffect.TYPEWRITER, SubtitleEffect.WORD_BY_WORD -> null
    }

    private fun buildSimpleDialogue(line: SubtitleLine, overrideTag: String?, suffix: String = ""): String {
        val prefix = if (overrideTag != null) "{$overrideTag}" else ""
        return "Dialogue: 0,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,,$prefix${line.text.replace("\n", "\\N")}$suffix\n"
    }

    private fun buildTypewriterDialogues(line: SubtitleLine, suffix: String = ""): String {
        val fullText = line.text
        if (fullText.isEmpty()) return ""
        val sb = StringBuilder()
        val duration = (line.endSeconds - line.startSeconds).coerceAtLeast(0.05)
        val revealDuration = (fullText.length * 0.06).coerceAtMost(duration * 0.6)
        val per = revealDuration / fullText.length
        for (i in 1..fullText.length) {
            val s = line.startSeconds + (i - 1) * per
            val e = if (i == fullText.length) line.endSeconds else line.startSeconds + i * per
            sb.append("Dialogue: 0,${formatAssTime(s)},${formatAssTime(e)},Default,,0,0,0,,${fullText.substring(0, i).replace("\n", "\\N")}$suffix\n")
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

    fun formatAssTime(totalSeconds: Double): String {
        val c = totalSeconds.coerceAtLeast(0.0)
        val h = (c / 3600).toInt(); val m = ((c % 3600) / 60).toInt(); val s = c % 60
        return String.format(Locale.US, "%d:%02d:%05.2f", h, m, s)
    }

    fun parseTimeInput(input: String): Double? {
        val p = input.trim().split(":")
        return try { when (p.size) { 1 -> p[0].toDouble(); 2 -> p[0].toDouble()*60+p[1].toDouble(); 3 -> p[0].toDouble()*3600+p[1].toDouble()*60+p[2].toDouble(); else -> null } } catch (_: Exception) { null }
    }

    fun formatForDisplay(totalSeconds: Double): String {
        val c=totalSeconds.coerceAtLeast(0.0); val m=(c/60).toInt(); val s=c%60
        return PersianDigits.toPersian(String.format(Locale.US, "%d:%05.2f",m,s))
    }
}
