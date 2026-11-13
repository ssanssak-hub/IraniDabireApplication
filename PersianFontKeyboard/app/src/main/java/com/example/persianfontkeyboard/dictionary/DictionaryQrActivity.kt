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
import com.example.persianfontkeyboard.AppLang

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

    override fun screenTitle(): String = AppLang.t("QR و لینک مستقیم", "QR and direct link")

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
                    contentDescription = AppLang.t("QR دیکشنری", "Dictionary QR")
                },
                LinearLayout.LayoutParams(side, side)
            )
            content.addView(holder, lp(14).apply { gravity = Gravity.CENTER_HORIZONTAL })
        } else {
            content.addView(label(AppLang.t("ساخت QR ممکن نشد؛ از لینک پایین استفاده کنید.", "Creating the QR wasn't possible; use the link below."), 13f, center = true), lp(14))
        }

        if (note.isNotBlank()) content.addView(label(note, 11.5f, secondary = true, center = true), lp(12))

        content.addView(label(AppLang.t("لینک مستقیم", "Direct link"), 11.5f, secondary = true), lp(16))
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

        content.addView(button(AppLang.t("کپی لینک", "Copy link")) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("dictionary link", link))
            toast(AppLang.t("لینک کپی شد", "Link copied"))
        }, lp(12))
        content.addView(button(AppLang.t("ارسال لینک", "Send link"), filled = false) {
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, "$title\n$link")
                    },
                    AppLang.t("ارسال لینک", "Send link")
                )
            )
        }, lp(6))
        if (qr != null) {
            content.addView(button(AppLang.t("ارسال تصویر QR", "Send QR image"), filled = false) { shareImage(qr, title, link) }, lp(6))
        }
        content.addView(
            label(AppLang.t("برای گرفتن دیکشنری: «فرهنگ واژگان ← اسکن QR / ورود با لینک» را بزنید.", "To get the dictionary: tap “Dictionary → Scan QR / Sign in with link”."), 10.5f, secondary = true, center = true),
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
            startActivity(Intent.createChooser(send, AppLang.t("ارسال QR", "Send QR")))
        } catch (e: Exception) {
            toast(AppLang.t("ارسال تصویر ناموفق بود.", "Sending the image failed."))
        }
    }
}
