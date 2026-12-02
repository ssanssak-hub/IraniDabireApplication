package com.example.persianfontkeyboard.library.reader

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.library.presentation.ExternalPdfActivity
import java.io.File

/**
 * اشتراک‌گذاری، «باز کردن با…» و ذخیره در گوشی برای هر PDF کتابخانه (حتی کتاب داخلی اپلیکیشن).
 * از FileProvider برنامه استفاده می‌شود؛ فایل رمزدار همان‌طور رمزدار می‌ماند.
 */
object PdfShare {

    fun uriFor(ctx: Context, file: File): Uri =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)

    /** نام پیشنهادی برای ذخیره (با پسوند .pdf). */
    fun suggestedFileName(name: String): String {
        val clean = name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]+"), "_").trim().ifBlank { "PDF" }
        return if (clean.endsWith(".pdf", ignoreCase = true)) clean else "$clean.pdf"
    }

    /** برگهٔ اشتراک‌گذاری سیستم (تلگرام، ایمیل، بلوتوث، …). */
    fun share(ctx: Context, file: File, title: String) {
        if (!file.exists()) {
            toast(ctx, AppLang.t("فایل پیدا نشد.", "The file wasn't found."))
            return
        }
        try {
            val uri = uriFor(ctx, file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TITLE, title)
                clipData = ClipData.newRawUri(title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            start(ctx, Intent.createChooser(send, AppLang.t("اشتراک‌گذاری PDF", "Share PDF")))
        } catch (e: Exception) {
            toast(ctx, AppLang.t("اشتراک‌گذاری ممکن نشد.", "Sharing wasn't possible."))
        }
    }

    /** «باز کردن با…»: برنامه‌های PDF‌خوان گوشی را نشان می‌دهد (خود این برنامه از فهرست کنار گذاشته می‌شود). */
    fun openWith(ctx: Context, file: File, title: String) {
        if (!file.exists()) {
            toast(ctx, AppLang.t("فایل پیدا نشد.", "The file wasn't found."))
            return
        }
        try {
            val uri = uriFor(ctx, file)
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                clipData = ClipData.newRawUri(title, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(view, AppLang.t("باز کردن با…", "Open with…")).apply {
                putExtra(
                    Intent.EXTRA_EXCLUDE_COMPONENTS,
                    arrayOf(ComponentName(ctx.packageName, ExternalPdfActivity::class.java.name))
                )
            }
            start(ctx, chooser)
        } catch (e: Exception) {
            toast(ctx, AppLang.t("برنامه‌ای برای باز کردن PDF پیدا نشد.", "No app was found to open the PDF."))
        }
    }

    /** کپی فایل در مقصدی که کاربر با «ذخیره در…» (CreateDocument) انتخاب کرده است. */
    fun copyTo(ctx: Context, src: File, dest: Uri): Boolean = try {
        ctx.contentResolver.openOutputStream(dest, "w")?.use { out ->
            src.inputStream().use { it.copyTo(out) }
        } != null
    } catch (e: Exception) {
        false
    }

    private fun start(ctx: Context, intent: Intent) {
        if (ctx !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(intent)
    }

    private fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
}
