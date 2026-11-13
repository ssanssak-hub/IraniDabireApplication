package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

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
            append(AppLang.t("${stats.wordsWithAudio} واژه صدا دارند (حدود $mb مگابایت).", "${stats.wordsWithAudio} words have audio (about $mb MB)."))
            if (stats.tooLargeToEmbed > 0) {
                append(AppLang.t("\n${stats.tooLargeToEmbed} صدا بزرگ‌تر از ۱ مگابایت است و در حالت اول داخل فایل نمی‌آید.", "\n${stats.tooLargeToEmbed} audio files are larger than 1 MB and don't go inside the file in the first mode."))
            }
            if (formats.any { !it.supportsAudio }) {
                append(AppLang.t("\nقالب‌های بدون پشتیبانی از صدا (PDF، CSV، متن) همیشه بدون صدا ساخته می‌شوند.", "\nFormats without audio support (PDF, CSV, text) are always made without audio."))
            }
        }

        // setMessage و فهرست انتخابی هم‌زمان در AlertDialog نمایش داده نمی‌شوند؛ پس پیام را در سربرگ می‌گذاریم.
        val pad = (16 * ctx.resources.displayMetrics.density).toInt()
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad / 2)
            addView(TextView(ctx).apply {
                text = AppLang.t("صدای واژه‌ها در خروجی", "Word audio in the output")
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
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ -> onChosen(modes[selected]) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
