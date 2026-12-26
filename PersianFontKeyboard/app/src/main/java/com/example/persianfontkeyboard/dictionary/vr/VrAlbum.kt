package com.example.persianfontkeyboard.dictionary.vr

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.File

/** آلبوم عکس‌های تالار (عکس‌های «حالت عکاسی» و «تالار من»): دیدن، ذخیره در گوشی و ارسال. */
internal class VrAlbum(private val act: Activity, private val extras: VrExtras) {
    private var pending: File? = null

    private fun files(): List<File> = listOf("vr_gallery", "vr_myhall")
        .flatMap { File(act.filesDir, it).listFiles()?.toList() ?: emptyList() }
        .sortedByDescending { it.lastModified() }

    fun show() {
        val list = files()
        if (list.isEmpty()) {
            extras.info("آلبوم عکس", "آلبوم خالی است. از «✨ امکانات ← 📷 حالت عکاسی» عکس بگیرید.")
            return
        }
        val d = act.resources.displayMetrics.density
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            val p = (12 * d).toInt(); setPadding(p, p, p, p)
        }
        for (f in list) {
            val bmp = decode(f) ?: continue
            col.addView(ImageView(act).apply { setImageBitmap(bmp); adjustViewBounds = true; maxHeight = (220 * d).toInt() },
                LinearLayout.LayoutParams(-1, -2))
            col.addView(LinearLayout(act).apply {
                addView(Button(act).apply { text = "💾 ذخیره در گوشی"; setOnClickListener { save(f) } }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Button(act).apply { text = "📤 ارسال"; setOnClickListener { decode(f)?.let { extras.share(it) } } },
                    LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        if (col.childCount == 0) col.addView(TextView(act).apply { text = "عکس‌ها خوانده نشدند." })
        AlertDialog.Builder(act).setTitle("آلبوم عکس (${list.size})").setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton("بستن", null).show()
    }

    private fun decode(f: File): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        o.inSampleSize = maxOf(1, maxOf(o.outWidth, o.outHeight) / 1200)
        o.inJustDecodeBounds = false
        return BitmapFactory.decodeFile(f.path, o)
    }

    private fun save(f: File) {
        val name = "talar_" + f.nameWithoutExtension + ".jpg"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/IraniDabire")
            }
            val uri = runCatching { act.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull()
            val ok = uri != null && copy(f, uri)
            if (!ok && uri != null) runCatching { act.contentResolver.delete(uri, null, null) }
            toast(if (ok) "در گالری گوشی، پوشهٔ IraniDabire ذخیره شد." else "ذخیره نشد.")
        } else {   // اندروید ۷ تا ۹: خود کاربر جای ذخیره را انتخاب می‌کند (بدون مجوز حافظه)
            pending = f
            act.startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/jpeg").putExtra(Intent.EXTRA_TITLE, name), SAVE)
        }
    }

    fun onSaveTarget(uri: Uri) {
        val f = pending ?: return
        pending = null
        toast(if (copy(f, uri)) "ذخیره شد." else "ذخیره نشد.")
    }

    private fun copy(f: File, uri: Uri): Boolean = runCatching {
        act.contentResolver.openOutputStream(uri)!!.use { out -> f.inputStream().use { it.copyTo(out) } }
    }.isSuccess

    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()

    companion object { const val SAVE = 7412 }
}
