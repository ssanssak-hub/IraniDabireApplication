package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/** نمایش QR و لینک مستقیم یک دیکشنری یا واژه؛ کپی لینک، ارسال لینک و ارسال تصویر QR. */
class DictionaryQrActivity : BaseDictActivity() {

    companion object {
        private const val EXTRA_TITLE = "title"
        private const val EXTRA_LINK = "link"
        private const val EXTRA_NOTE = "note"

        fun intent(c: Context, title: String, link: String, note: String = ""): Intent =
            Intent(c, DictionaryQrActivity::class.java)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_LINK, link)
                .putExtra(EXTRA_NOTE, note)
    }

    private var bitmap: Bitmap? = null

    override fun screenTitle(): String = "QR و لینک مستقیم"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        val link = intent.getStringExtra(EXTRA_LINK).orEmpty()
        val note = intent.getStringExtra(EXTRA_NOTE).orEmpty()

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(label(title, 16f, bold = true, center = true))

        val qr = try {
            DictionaryLink.qrBitmap(link)
        } catch (e: Exception) {
            null
        }
        bitmap = qr
        if (qr != null) {
            val side = minOf(resources.displayMetrics.widthPixels - dp(56), dp(360))
            val holder = LinearLayout(this).apply {
                gravity = Gravity.CENTER
                background = roundBg(0xFFFFFFFF.toInt(), 0, 12)
                setPadding(dp(10), dp(10), dp(10), dp(10))
            }
            holder.addView(
                ImageView(this).apply {
                    setImageBitmap(qr)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    contentDescription = "QR دیکشنری"
                },
                LinearLayout.LayoutParams(side, side)
            )
            content.addView(holder, lp(14).apply { gravity = Gravity.CENTER_HORIZONTAL })
        } else {
            content.addView(label("ساخت QR ممکن نشد؛ از لینک پایین استفاده کنید.", 13f, center = true), lp(14))
        }

        if (note.isNotBlank()) content.addView(label(note, 11.5f, secondary = true, center = true), lp(12))

        content.addView(label("لینک مستقیم", 11.5f, secondary = true), lp(16))
        content.addView(
            TextView(this).apply {
                text = link
                textSize = 11f
                setTextColor(textColor())
                setTextIsSelectable(true)
                textDirection = View.TEXT_DIRECTION_LTR
                background = roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface), 0, 10)
                setPadding(dp(10), dp(8), dp(10), dp(8))
                maxLines = 6
            },
            lp(3)
        )

        content.addView(button("کپی لینک") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("dictionary link", link))
            toast("لینک کپی شد")
        }, lp(12))
        content.addView(button("ارسال لینک", filled = false) {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "$title\n$link")
                    },
                    "ارسال لینک"
                )
            )
        }, lp(6))
        if (qr != null) {
            content.addView(button("ارسال تصویر QR", filled = false) { shareImage(qr, title, link) }, lp(6))
        }
        content.addView(
            label("برای گرفتن دیکشنری: «فرهنگ واژگان ← اسکن QR / ورود با لینک» را بزنید.", 10.5f, secondary = true, center = true),
            lp(14)
        )
    }

    private fun shareImage(bmp: Bitmap, title: String, link: String) {
        try {
            val dir = File(cacheDir, "shared").apply { mkdirs() }
            val f = File(dir, "dictionary_qr_${System.currentTimeMillis()}.png")
            FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "$title\n$link")
                clipData = ClipData.newRawUri("qr", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "ارسال QR"))
        } catch (e: Exception) {
            toast("ارسال تصویر ناموفق بود.")
        }
    }
}
