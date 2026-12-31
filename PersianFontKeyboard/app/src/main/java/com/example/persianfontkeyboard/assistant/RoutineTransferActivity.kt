package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.widget.EditText
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter

/** پشتیبان و اشتراک دستورالعمل‌ها: فایل، متن یا QR. */
class RoutineTransferActivity : ComponentActivity() {
    private val save = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) report {
            contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json().toByteArray()) }
            "ذخیره شد"
        }
        finish()
    }
    private val open = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) report { read(uri) }
        finish()
    }

    private fun json() = RoutineStore.encode(RoutineStore.all(this)
        .filter { intent.getStringExtra(ONLY).let { only -> only == null || it.name == only } })

    private fun report(run: () -> String) = Toast.makeText(this,
        runCatching(run).getOrElse { "انجام نشد؛ فایل یا متن درست نیست" }, Toast.LENGTH_LONG).show()

    private fun imported(text: String) = "${RoutineStore.import(this, text)} دستورالعمل وارد شد (اجرای خودکار و زمان‌دار خاموش است)"

    /** فایل JSON یا عکس QR. */
    private fun read(uri: Uri): String {
        if (contentResolver.getType(uri)?.startsWith("image/") != true) {
            val bytes = contentResolver.openInputStream(uri)!!.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (out.size() <= 500_000) { val n = input.read(buffer); if (n < 0) break; out.write(buffer, 0, n) }
                out.toByteArray()
            }
            check(bytes.size <= 500_000)
            return imported(String(bytes))
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
        val small = BitmapFactory.Options().apply { inSampleSize = maxOf(1, maxOf(bounds.outWidth, bounds.outHeight) / 1200) }
        val image = contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, small) }!!
        val pixels = IntArray(image.width * image.height)
        image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
        val code = MultiFormatReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(image.width, image.height, pixels))))
        return imported(code.text)
    }

    private fun showQr() {
        val size = 800
        val bits = runCatching {
            QRCodeWriter().encode(json(), BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        }.getOrNull()
        if (bits == null) { report { "برای QR بزرگ است؛ تکی یا با فایل بفرستید" }; finish(); return }
        val image = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        for (x in 0 until size) for (y in 0 until size) image.setPixel(x, y, if (bits.get(x, y)) Color.BLACK else Color.WHITE)
        AlertDialog.Builder(this).setView(ImageView(this).apply { setImageBitmap(image); adjustViewBounds = true })
            .setPositiveButton("بستن", null).setOnDismissListener { finish() }.showPersian()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        when (intent.getStringExtra(MODE)) {
            "save" -> save.launch("routines.json")
            "open" -> open.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "image/*"))
            "qr" -> showQr()
            "share" -> {
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, json()), null))
                finish()
            }
            else -> {
                val input = EditText(this).apply { hint = "متن پشتیبان را اینجا بچسبانید" }
                AlertDialog.Builder(this).setView(input)
                    .setPositiveButton("وارد کردن") { _, _ -> report { imported(input.text.toString()) } }
                    .setNegativeButton("لغو", null).setOnDismissListener { finish() }.showPersian()
            }
        }
    }

    companion object {
        private const val MODE = "mode"
        private const val ONLY = "only"
        fun menu(c: Context, only: String? = null) {
            val items = buildList {
                add("💾 ذخیره در فایل" to "save"); add("🔳 نمایش QR" to "qr"); add("📤 فرستادن متن" to "share")
                if (only == null) { add("📂 ورود از فایل یا عکس QR" to "open"); add("📋 ورود از متن" to "paste") }
            }
            AlertDialog.Builder(c).setTitle("پشتیبان و اشتراک").setItems(items.map { it.first }.toTypedArray()) { _, i ->
                c.startActivity(Intent(c, RoutineTransferActivity::class.java).putExtra(MODE, items[i].second).putExtra(ONLY, only))
            }.showPersian()
        }
    }
}
