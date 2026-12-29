package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.AppLang
import java.io.File
import java.io.FileOutputStream

/** گیف‌های ذخیره‌شدهٔ کاربر (files/talar_gifs) و پنل «گیف» کنار استیکرها. */
object GifStore {
    private const val DIR = "talar_gifs"
    private const val MAX_BYTES = 32L * 1024 * 1024

    private fun dir(c: Context) = File(c.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun list(c: Context): List<File> =
        dir(c).listFiles()?.filter { it.name.endsWith(".gif") }?.sortedByDescending { it.lastModified() }.orEmpty()

    /** فقط GIF واقعی و حداکثر ۳۲ مگابایت؛ گیف تکراری دوباره ذخیره نمی‌شود. روی نخ پس‌زمینه صدا بزنید. */
    fun save(c: Context, uri: Uri): Boolean = try {
        c.contentResolver.openInputStream(uri)?.use { write(c, it) } ?: false
    } catch (_: Exception) {
        false
    }

    fun save(c: Context, file: File): Boolean = try {
        file.inputStream().use { write(c, it) }
    } catch (_: Exception) {
        false
    }

    private fun write(c: Context, input: java.io.InputStream): Boolean {
        val tmp = File(dir(c), "tmp_${System.nanoTime()}.part")
        val digest = java.security.MessageDigest.getInstance("SHA-1")
        var total = 0L
        FileOutputStream(tmp).use { out ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                total += n
                if (total > MAX_BYTES) break
                digest.update(buf, 0, n)
                out.write(buf, 0, n)
            }
        }
        val header = ByteArray(4)
        tmp.inputStream().use { it.read(header) }
        if (total > MAX_BYTES || String(header, Charsets.US_ASCII) != "GIF8") {
            tmp.delete()
            return false
        }
        val name = digest.digest().joinToString("") { "%02x".format(it) } + ".gif"
        val dst = File(dir(c), name)
        if (dst.exists()) tmp.delete() else if (!tmp.renameTo(dst)) { tmp.delete(); return false }
        dst.setLastModified(System.currentTimeMillis())
        return true
    }

    /** نمایش متحرک (اندروید ۹ به بالا) یا فریم اول (قدیمی‌تر). */
    fun show(iv: ImageView, file: File) {
        iv.tag = file.absolutePath
        val main = Handler(Looper.getMainLooper())
        OfflineTalarMedia.io.execute {
            try {
                if (Build.VERSION.SDK_INT >= 28) {
                    val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { dec, info, _ ->
                        val sample = maxOf(info.size.width, info.size.height) / 480
                        if (sample > 1) dec.setTargetSampleSize(sample)
                    }
                    main.post {
                        if (iv.tag == file.absolutePath) {
                            iv.setImageDrawable(d)
                            (d as? AnimatedImageDrawable)?.start()
                        }
                    }
                } else {
                    val b = BitmapFactory.decodeFile(file.absolutePath)
                    main.post { if (iv.tag == file.absolutePath) iv.setImageBitmap(b) }
                }
            } catch (_: Throwable) {
            }
        }
    }

    /** صفحهٔ «گیف» در پنل ایموجی: لمس = ارسال، نگه‌داشتن = حذف یا اشتراک. */
    fun panel(act: Activity, onPick: (File) -> Unit): View {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()

        var files = list(act)
        val empty = TextView(act).apply {
            text = AppLang.t("هنوز گیفی ذخیره نکرده‌اید.", "No saved GIFs yet.")
            gravity = Gravity.CENTER
            textSize = 13f
        }
        val grid = GridView(act).apply {
            numColumns = 3
            horizontalSpacing = dp(4)
            verticalSpacing = dp(4)
        }
        val adapter = object : BaseAdapter() {
            override fun getCount() = files.size
            override fun getItem(position: Int) = files[position]
            override fun getItemId(position: Int) = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val iv = (convertView as? ImageView) ?: ImageView(act).apply {
                    layoutParams = AbsListView.LayoutParams(-1, dp(100))
                    scaleType = ImageView.ScaleType.CENTER_CROP
                }
                val f = files[position]
                if (iv.tag != f.absolutePath) {
                    iv.setImageDrawable(null)
                    show(iv, f)
                }
                return iv
            }
        }
        grid.adapter = adapter
        fun refresh() {
            files = list(act)
            empty.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
            adapter.notifyDataSetChanged()
        }
        grid.setOnItemClickListener { _, _, i, _ -> files.getOrNull(i)?.let(onPick) }
        grid.setOnItemLongClickListener { _, _, i, _ ->
            val f = files.getOrNull(i) ?: return@setOnItemLongClickListener true
            AlertDialog.Builder(act)
                .setItems(arrayOf(AppLang.t("🗑 حذف گیف", "🗑 Delete GIF"), AppLang.t("↗ اشتراک", "↗ Share"))) { _, w ->
                    if (w == 0) {
                        f.delete()
                        refresh()
                    } else {
                        try {
                            val cache = File(act.cacheDir, "talar_cam").apply { mkdirs() }
                            val copy = f.copyTo(File(cache, f.name), overwrite = true)
                            val u = FileProvider.getUriForFile(act, act.packageName + ".fileprovider", copy)
                            act.startActivity(
                                android.content.Intent.createChooser(
                                    android.content.Intent(android.content.Intent.ACTION_SEND)
                                        .setType("image/gif")
                                        .putExtra(android.content.Intent.EXTRA_STREAM, u)
                                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    null
                                )
                            )
                        } catch (_: Throwable) {
                            toast(AppLang.t("اشتراک ناموفق بود.", "Sharing failed."))
                        }
                    }
                }
                .show()
            true
        }
        val add = Button(act).apply {
            text = AppLang.t("➕ ذخیرهٔ گیف از گوشی", "➕ Save a GIF from the phone")
            isAllCaps = false
            setOnClickListener {
                val host = act as? ComponentActivity ?: return@setOnClickListener
                var launcher: ActivityResultLauncher<Array<String>>? = null
                launcher = host.activityResultRegistry.register(
                    "talar_gif_${System.nanoTime()}", ActivityResultContracts.OpenMultipleDocuments()
                ) { uris ->
                    launcher?.unregister()
                    if (uris.isNotEmpty()) {
                        val main = Handler(Looper.getMainLooper())
                        OfflineTalarMedia.io.execute {
                            val ok = uris.count { save(act.applicationContext, it) }
                            main.post {
                                refresh()
                                toast(
                                    if (ok == uris.size) AppLang.t("ذخیره شد.", "Saved.")
                                    else AppLang.t("بعضی فایل‌ها گیف نبودند یا بیش از ۳۲ مگابایت بودند.", "Some files weren't GIFs or were over 32 MB.")
                                )
                            }
                        }
                    }
                }
                launcher?.launch(arrayOf("image/gif"))
            }
        }
        val box = android.widget.FrameLayout(act).apply {
            addView(grid, android.widget.FrameLayout.LayoutParams(-1, -1))
            addView(empty, android.widget.FrameLayout.LayoutParams(-1, -1))
        }
        refresh()
        return LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(add, LinearLayout.LayoutParams(-1, -2))
            addView(box, LinearLayout.LayoutParams(-1, 0, 1f))
        }
    }

    /** گیف ذخیره‌شده ← پیوست تالار آفلاین (بدون فشرده‌سازی تا متحرک بماند). */
    fun toAttach(c: Context, gif: File): OfflineAttach? = try {
        val app = c.applicationContext
        val fid = OfflineTalarProtocol.newFileId()
        val dst = OfflineTalarFiles.copyIn(app, fid, gif.inputStream(), OfflineTalarProtocol.MAX_FILE_BYTES)
        dst?.let { OfflineTalarMedia.describe(app, it, fid, "animation.gif", "image/gif", AttachKind.IMAGE, true).att }
    } catch (_: Exception) {
        null
    }
}
