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
    ROTATE("چرخش کوتاه")
}

object AssSubtitleBuilder {
    fun build(lines: List<SubtitleLine>, fontFamilyName: String, style: SubtitleStyle): String {
        val sb = StringBuilder()
        sb.append("[Script Info]\n")
        sb.append("ScriptType: v4.00+\nPlayResX: 1280\nPlayResY: 720\nScaledBorderAndShadow: yes\n\n")
        sb.append("[V4+ Styles]\n")
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        sb.append("Style: Default,${escapeStyleField(fontFamilyName)},${(style.fontSizeSp * 2.4f).toInt()},${style.textColor.toAssColor()},&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,3,1,${style.position.assAlignment},45,45,42,1\n\n")
        sb.append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")
        lines.sortedBy { it.startSeconds }.forEach { line ->
            when (style.effect) {
                SubtitleEffect.TYPEWRITER -> sb.append(buildTypewriterDialogues(line))
                else -> sb.append(buildSimpleDialogue(line, effectTag(style.effect)))
            }
        }
        return sb.toString()
    }

    private fun effectTag(effect: SubtitleEffect): String? = when (effect) {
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
        SubtitleEffect.TYPEWRITER -> null
    }

    private fun buildSimpleDialogue(line: SubtitleLine, overrideTag: String?): String {
        val prefix = if (overrideTag != null) "{$overrideTag}" else ""
        return "Dialogue: 0,${formatAssTime(line.startSeconds)},${formatAssTime(line.endSeconds)},Default,,0,0,0,,$prefix${line.text.replace("\n", "\\N")}\n"
    }

    private fun buildTypewriterDialogues(line: SubtitleLine): String {
        val fullText = line.text
        if (fullText.isEmpty()) return ""
        val sb = StringBuilder()
        val duration = (line.endSeconds - line.startSeconds).coerceAtLeast(0.05)
        val revealDuration = (fullText.length * 0.06).coerceAtMost(duration * 0.6)
        val per = revealDuration / fullText.length
        for (i in 1..fullText.length) {
            val s = line.startSeconds + (i - 1) * per
            val e = if (i == fullText.length) line.endSeconds else line.startSeconds + i * per
            sb.append("Dialogue: 0,${formatAssTime(s)},${formatAssTime(e)},Default,,0,0,0,,${fullText.substring(0, i).replace("\n", "\\N")}\n")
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
