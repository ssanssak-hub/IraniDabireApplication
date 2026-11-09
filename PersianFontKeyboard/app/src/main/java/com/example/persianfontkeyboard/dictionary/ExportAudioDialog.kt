package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.showStyled

/**
 * دیالوگ انتخاب یکی از سه حالت صدا هنگام خروجی.
 *
 * در این موارد اصلاً دیالوگ نشان داده نمی‌شود و بلافاصله NONE برگردانده می‌شود:
 *  - هیچ‌کدام از قالب‌های انتخابی از صدا پشتیبانی نکنند (مثلاً فقط PDF، CSV یا TXT)،
 *  - دیکشنری هیچ واژهٔ دارای صدایی نداشته باشد.
 */
object ExportAudioDialog {

    fun show(
        ctx: Context,
        formats: Collection<ExportFormat>,
        stats: AudioStats,
        onChosen: (AudioMode) -> Unit
    ) {
        if (!AudioSupport.anySupportsAudio(formats) || stats.wordsWithAudio == 0) {
            onChosen(AudioMode.NONE)
            return
        }
        val modes = AudioMode.values()
        val items = modes.map { "${it.title}\n${it.description}" }.toTypedArray()
        var selected = 0

        val mb = String.format(java.util.Locale.US, "%.1f", stats.totalBytes / (1024.0 * 1024.0))
        val message = buildString {
            append("${stats.wordsWithAudio} واژه صدا دارند (حدود $mb مگابایت).")
            if (stats.tooLargeToEmbed > 0) {
                append("\n${stats.tooLargeToEmbed} صدا بزرگ‌تر از ۱ مگابایت است و در حالت اول داخل فایل نمی‌آید.")
            }
            if (formats.any { !it.supportsAudio }) {
                append("\nقالب‌های بدون پشتیبانی از صدا (PDF، CSV، متن) همیشه بدون صدا ساخته می‌شوند.")
            }
        }

        // setMessage و فهرست انتخابی هم‌زمان در AlertDialog نمایش داده نمی‌شوند؛ پس پیام را در سربرگ می‌گذاریم.
        val pad = (16 * ctx.resources.displayMetrics.density).toInt()
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
            addView(TextView(ctx).apply {
                text = "صدای واژه‌ها در خروجی"
                textSize = 20f
                gravity = Gravity.START
            })
            addView(TextView(ctx).apply {
                text = message
                textSize = 13f
                setPadding(0, pad / 2, 0, 0)
            })
        }

        AlertDialog.Builder(ctx)
            .setCustomTitle(header)
            .setSingleChoiceItems(items, selected) { _, which -> selected = which }
            .setPositiveButton("ادامه") { _, _ -> onChosen(modes[selected]) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
