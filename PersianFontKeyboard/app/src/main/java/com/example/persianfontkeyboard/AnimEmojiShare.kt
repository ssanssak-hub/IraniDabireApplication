package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

/**
 * ارسال ایموجی سفارشی به برنامه‌های دیگر به‌صورت تصویر (چون ایموجی سفارشی فقط داخل همین برنامه متن است):
 * WebP / GIF / PNG / JPG همان فایل (با حرکت) فرستاده می‌شود؛ TGS و Lottie به تصویر PNG ثابتِ ۵۱۲×۵۱۲ شفاف تبدیل می‌شوند.
 */
object AnimEmojiShare {

    fun share(act: Activity, packId: String, index: Int) {
        val (pack, item) = AnimEmojiStore.find(act, packId, index) ?: return
        val dir = File(act.cacheDir, "shared_emoji").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
        val out: File
        val mime: String
        when (item.fmt) {
            "tgs", "lottie" -> {
                val bmp = AnimEmojiRender.renderBitmap(act, packId, index, 512)
                if (bmp == null) { Toast.makeText(act, AppLang.t("ساخت تصویر ممکن نشد", "Couldn't make the image"), Toast.LENGTH_SHORT).show(); return }
                out = File(dir, "${pack.id}_$index.png")
                out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                mime = "image/png"
            }
            else -> {
                out = File(dir, "${pack.id}_$index.${item.fmt}")
                AnimEmojiStore.fileOf(act, pack, item).copyTo(out, overwrite = true)
                mime = when (item.fmt) { "webp" -> "image/webp"; "gif" -> "image/gif"; "png" -> "image/png"; else -> "image/jpeg" }
            }
        }
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", out)
        val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        act.startActivity(Intent.createChooser(send, AppLang.t("ارسال ایموجی", "Send emoji")))
    }

    /** یک پک را ZIP می‌کند و برای اشتراک‌گذاری می‌فرستد (گیرنده با «افزودن از فایل‌ها» اضافه می‌کند). */
    fun sharePackZip(act: Activity, packId: String) {
        val pack = AnimEmojiStore.pack(act, packId) ?: return
        val dir = File(act.cacheDir, "shared_emoji").apply { mkdirs() }
        val zip = File(dir, "${pack.id}.zip")
        AnimEmojiImporter.exportZip(act, pack, zip)
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", zip)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        act.startActivity(Intent.createChooser(send, pack.title))
    }
}
