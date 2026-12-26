package com.example.persianfontkeyboard

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** پنجره‌های «فهرست شخصی با QR»: نمایش QR (چند صفحه اگر فهرست بزرگ باشد) و افزودن فهرست اسکن‌شده. */
object TvrShareUi {

    fun qrBitmap(text: String, size: Int = 900): Bitmap? = try {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.L,
            EncodeHintType.CHARACTER_SET to "UTF-8",
            EncodeHintType.MARGIN to 2
        )
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
        val px = IntArray(size * size)
        for (y in 0 until size) for (x in 0 until size) px[y * size + x] = if (m.get(x, y)) Color.BLACK else Color.WHITE
        Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    } catch (_: Throwable) {
        null
    }

    /** QR فهرست شخصی؛ اگر چند تکه باشد با «قبلی/بعدی». */
    fun showQr(act: Activity, title: String, channels: List<StreamChannel>) {
        val entries = TvrShare.entriesOf(channels)
        if (entries.isEmpty()) {
            android.widget.Toast.makeText(act, AppLang.t("کانالی برای اشتراک نیست (فقط لینک‌های http/https).", "No channel to share (http/https links only)."), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val chunks = TvrShare.encode(entries)
        var idx = 0
        val dp = act.resources.displayMetrics.density
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding((16 * dp).toInt(), (8 * dp).toInt(), (16 * dp).toInt(), 0) }
        val img = ImageView(act).apply { adjustViewBounds = true }
        val info = TextView(act).apply { textSize = 12.5f; gravity = Gravity.CENTER }
        val nav = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun refresh() {
            img.setImageBitmap(qrBitmap(chunks[idx]))
            info.text = AppLang.t(
                "${entries.size} کانال · QR ${idx + 1} از ${chunks.size}" + if (chunks.size > 1) "\nهمهٔ QRها را به ترتیب (یا در هر ترتیبی) اسکن کنید." else "",
                "${entries.size} channels · QR ${idx + 1} of ${chunks.size}" + if (chunks.size > 1) "\nScan all of them (any order)." else ""
            )
        }
        val prev = Button(act).apply { text = "◀"; setOnClickListener { idx = (idx - 1 + chunks.size) % chunks.size; refresh() } }
        val next = Button(act).apply { text = "▶"; setOnClickListener { idx = (idx + 1) % chunks.size; refresh() } }
        if (chunks.size > 1) { nav.addView(prev); nav.addView(next) }
        box.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (300 * dp).toInt()))
        box.addView(info)
        box.addView(nav)
        box.addView(TextView(act).apply {
            textSize = 11f
            text = AppLang.t("نام کاربری، رمز و توکن اشتراک‌ها در QR نمی‌آید؛ فقط نام و لینک کانال‌ها.", "Usernames, passwords and tokens are never put in the QR; only channel names and links.")
        })
        refresh()
        AlertDialog.Builder(act).setTitle(title).setView(box).setPositiveButton(AppLang.t("بستن", "Close"), null).show()
    }

    /** فهرست اسکن‌شده را مثل فایل M3U واردشده ذخیره می‌کند؛ برمی‌گرداند چند کانال. */
    fun saveEntries(act: Activity, title: String, entries: List<TvrShare.Entry>): Int {
        val text = TvrShare.toM3u(entries)
        val parsed = StreamM3u.parse(text)
        if (parsed.channels.isEmpty()) return 0
        val id = TvrAccount.newId()
        val path = TvrRepo.saveLocalPlaylist(act.applicationContext, id, text)
        TvrStore.saveAccount(act.applicationContext, TvrAccount(id, title, "file", path))
        return parsed.channels.size
    }
}
