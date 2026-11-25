package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import com.example.persianfontkeyboard.AppLang

/**
 * گیرندهٔ «باز کردن با…» و «اشتراک‌گذاری»: فایل JSON/CSV/Excel/Word/SQLite دیکشنری که از اپ دیگر (یا از دوستان) می‌رسد
 * مستقیم به پیش‌نمایش ورود در «دیکشنری‌های من» می‌رود. بدون UI است.
 */
class ImportReceiverActivity : Activity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.data
        if (link != null && link.scheme.equals(DictionaryLink.SCHEME, ignoreCase = true)) {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_IMPORT_LINK)
                    .putExtra(MyDictionariesActivity.EXTRA_LINK, link.toString())
            )
            finish()
            return
        }
        val uri: Uri? = if (intent.action == Intent.ACTION_SEND) {
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } else {
            intent.data
        }
        if (uri == null) {
            Toast.makeText(this, AppLang.t("فایلی دریافت نشد.", "No file was received."), Toast.LENGTH_LONG).show()
        } else {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .setData(uri)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_IMPORT_URI)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        }
        finish()
    }
}
