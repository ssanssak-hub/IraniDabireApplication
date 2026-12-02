package com.example.persianfontkeyboard.library.presentation

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.IntentCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.library.domain.usecase.ImportPdfFromUriUseCase
import com.example.persianfontkeyboard.library.reader.PdfReaderActivity
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * «باز کردن با…» از بیرون برنامه: وقتی کاربر در مدیر فایل، تلگرام، مرورگر و… روی یک PDF می‌زند
 * و این برنامه را انتخاب می‌کند (یا PDF را به برنامه «اشتراک» می‌گذارد)، فایل در کتابخانه ثبت
 * (اگر قبلاً بوده، همان) و مستقیم در خوانندهٔ برنامه باز می‌شود.
 * این صفحه شفاف است و فقط کپی و هدایت می‌کند؛ PDF رمزدار هم پذیرفته می‌شود و رمزش در خواننده پرسیده می‌شود.
 */
@AndroidEntryPoint
class ExternalPdfActivity : ComponentActivity() {

    @Inject
    lateinit var importPdf: ImportPdfFromUriUseCase

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(com.example.persianfontkeyboard.AppLang.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = extractUri(intent)
        if (uri == null) {
            Toast.makeText(this, AppLang.t("فایلی برای باز کردن پیدا نشد.", "No file was found to open."), Toast.LENGTH_LONG).show()
            finish()
            return
        }
        lifecycleScope.launch {
            importPdf(uri.toString()).fold(
                onSuccess = { pdf ->
                    startActivity(
                        Intent(this@ExternalPdfActivity, PdfReaderActivity::class.java)
                            .putExtra(PdfReaderActivity.EXTRA_PDF_ID, pdf.id)
                    )
                    finish()
                },
                onFailure = {
                    Toast.makeText(
                        this@ExternalPdfActivity,
                        it.message ?: AppLang.t("باز کردن PDF ممکن نشد.", "Opening the PDF wasn't possible."),
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                }
            )
        }
    }

    private fun extractUri(i: Intent?): Uri? {
        if (i == null) return null
        return when (i.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)
            else -> i.data
        }
    }
}
