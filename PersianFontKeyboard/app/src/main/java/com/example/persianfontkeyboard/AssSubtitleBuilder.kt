package com.example.persianfontkeyboard

import java.io.File
import java.util.Locale

data class SubtitleLine(
    var text: String,
    var startSeconds: Double,
    var endSeconds: Double
)

/**
 * فایل .ass می‌سازد که در آن نام فونت دقیقاً همان نام داخلی فونت انتخابی
 * کاربر است، تا وقتی FFmpeg/libass زیرنویس را روی ویدیو می‌چسباند، شکل
 * صحیح فونت (نه یک جایگزین پیش‌فرض) استفاده شود.
 */
object AssSubtitleBuilder {

    fun build(lines: List<SubtitleLine>, fontFamilyName: String, fontSizePx: Int = 52): String {
        val sb = StringBuilder()
        sb.append("[Script Info]\n")
        sb.append("ScriptType: v4.00+\n")
        sb.append("PlayResX: 1280\n")
        sb.append("PlayResY: 720\n")
        sb.append("ScaledBorderAndShadow: yes\n")
        sb.append("\n")
        sb.append("[V4+ Styles]\n")
        sb.append("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n")
        sb.append(
            "Style: Default,${escapeStyleField(fontFamilyName)},$fontSizePx,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,3,1,2,30,30,40,1\n"
        )
        sb.append("\n")
        sb.append("[Events]\n")
        sb.append("Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n")

        for (line in lines.sortedBy { it.startSeconds }) {
            val start = formatAssTime(line.startSeconds)
            val end = formatAssTime(line.endSeconds)
            val text = line.text.replace("\n", "\\N")
            sb.append("Dialogue: 0,$start,$end,Default,,0,0,0,,$text\n")
        }

        return sb.toString()
    }

    fun writeToFile(content: String, file: File) {
        file.writeText(content, Charsets.UTF_8)
    }

    private fun escapeStyleField(value: String): String = value.replace(",", " ")

    fun formatAssTime(totalSeconds: Double): String {
        val clamped = totalSeconds.coerceAtLeast(0.0)
        val hours = (clamped / 3600).toInt()
        val minutes = ((clamped % 3600) / 60).toInt()
        val seconds = (clamped % 60)
        return String.format(Locale.US, "%d:%02d:%05.2f", hours, minutes, seconds)
    }

    /** ورودی‌هایی مثل "83"، "1:23"، "1:23.5" یا "0:01:23" را می‌پذیرد */
    fun parseTimeInput(input: String): Double? {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) return null

        val parts = trimmed.split(":")
        return try {
            when (parts.size) {
                1 -> parts[0].toDouble()
                2 -> parts[0].toDouble() * 60 + parts[1].toDouble()
                3 -> parts[0].toDouble() * 3600 + parts[1].toDouble() * 60 + parts[2].toDouble()
                else -> null
            }
        } catch (e: NumberFormatException) {
            null
        }
    }

    fun formatForDisplay(totalSeconds: Double): String {
        val clamped = totalSeconds.coerceAtLeast(0.0)
        val minutes = (clamped / 60).toInt()
        val seconds = clamped % 60
        return String.format(Locale.US, "%d:%05.2f", minutes, seconds)
    }
}
