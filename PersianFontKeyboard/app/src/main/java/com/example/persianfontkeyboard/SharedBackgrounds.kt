package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.LruCache
import android.view.Gravity
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

/**
 * کتابخانهٔ مشترکِ پس‌زمینه‌ها بین «ویرایشگر اصلی (خروجی عکس/PDF/متحرک)»، «طراحی آزاد» و «رندر خودکار».
 *
 * - عکس‌های کاربر در یک پوشه نگه داشته می‌شود؛ هر عکسی که در یکی اضافه شود در بقیه هم هست.
 * - ۱۰۰ طرح آمادهٔ طراحی آزاد برای خروجی ویرایشگر اصلی هم قابل انتخاب است و
 *   طرح‌های خروجی ویرایشگر اصلی ([ExportBg]) هم در طراحی آزاد.
 */
object SharedBackgrounds {

    private const val DIR = "shared_backgrounds"
    private const val PREFS = "shared_backgrounds_prefs"
    private const val MAX_SIDE = 1800

    private val bitmapCache = LruCache<String, Bitmap>(3)
    private val worker = Executors.newSingleThreadExecutor()

    @Volatile private var appCtx: Context? = null
    @Volatile private var baseCache: Int? = null

    fun attach(ctx: Context) { if (appCtx == null) appCtx = ctx.applicationContext }

    // ------------------------------------------------------------------ ذخیره‌سازی

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun list(ctx: Context): List<File> =
        dir(ctx).listFiles { f -> f.isFile && f.name.endsWith(".jpg") }
            ?.sortedByDescending { it.lastModified() } ?: emptyList()

    private fun sha1(b: ByteArray): String =
        MessageDigest.getInstance("SHA-1").digest(b).joinToString("") { "%02x".format(it) }

    /** بیت‌مپ را (کوچک‌شده و روی سفید) ذخیره می‌کند؛ عکس تکراری دوباره ذخیره نمی‌شود. */
    fun addBitmap(ctx: Context, src: Bitmap): File? {
        attach(ctx)
        return try {
            val k = min(1f, MAX_SIDE / max(src.width, src.height).toFloat())
            val w = max(1, (src.width * k).toInt())
            val h = max(1, (src.height * k).toInt())
            val flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(flat)
            c.drawColor(Color.WHITE)
            c.drawBitmap(src, null, Rect(0, 0, w, h), null)
            val bos = ByteArrayOutputStream()
            flat.compress(Bitmap.CompressFormat.JPEG, 92, bos)
            flat.recycle()
            val bytes = bos.toByteArray()
            val f = File(dir(ctx), "bg_${sha1(bytes).take(14)}.jpg")
            if (f.exists()) f.setLastModified(System.currentTimeMillis()) else f.writeBytes(bytes)
            f
        } catch (_: Throwable) {
            null
        }
    }

    fun addUri(ctx: Context, uri: Uri): File? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
            var rotated = bmp
            try {
                val deg = ctx.contentResolver.openInputStream(uri)?.use { s ->
                    when (android.media.ExifInterface(s).getAttributeInt(
                        android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL
                    )) {
                        android.media.ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        android.media.ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        android.media.ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
                if (deg != 0f) rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(deg) }, true)
            } catch (_: Throwable) {}
            val f = addBitmap(ctx, rotated)
            if (rotated !== bmp) rotated.recycle()
            bmp.recycle()
            f
        } catch (_: Throwable) {
            null
        }
    }

    fun addFile(ctx: Context, file: File): File? {
        return try {
            val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return null
            val f = addBitmap(ctx, bmp)
            bmp.recycle()
            f
        } catch (_: Throwable) {
            null
        }
    }

    fun delete(ctx: Context, f: File) {
        f.delete()
        bitmapCache.remove(f.absolutePath)
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString("export_kind", "") == "img" && p.getString("export_id", "") == f.name) {
            p.edit().remove("export_kind").remove("export_id").apply()
            baseCache = null
        }
    }

    fun decode(f: File, maxSide: Int = MAX_SIDE): Bitmap? {
        val key = f.absolutePath + "|" + f.lastModified() + "|" + maxSide
        bitmapCache.get(key)?.let { if (!it.isRecycled) return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val b = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            if (b != null) bitmapCache.put(key, b)
            b
        } catch (_: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ انتخابِ خروجی ویرایشگر اصلی

    fun selectExportImage(ctx: Context, f: File) {
        attach(ctx)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("export_kind", "img").putString("export_id", f.name).apply()
        baseCache = null
    }

    fun selectExportPreset(ctx: Context, id: String) {
        attach(ctx)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("export_kind", "preset").putString("export_id", id).apply()
        baseCache = null
    }

    private fun drawCover(canvas: Canvas, bmp: Bitmap, w: Int, h: Int) {
        val s = max(w / bmp.width.toFloat(), h / bmp.height.toFloat())
        val dw = bmp.width * s
        val dh = bmp.height * s
        canvas.drawBitmap(bmp, null, RectF((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f), null)
    }

    /** پس‌زمینهٔ انتخاب‌شدهٔ مشترک را روی [canvas] می‌کشد؛ اگر چیزی انتخاب نشده باشد سفید. */
    fun drawSelected(ctx: Context?, canvas: Canvas, w: Int, h: Int) {
        canvas.drawColor(Color.WHITE)
        val c = ctx?.applicationContext ?: appCtx ?: return
        attach(c)
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = p.getString("export_id", null) ?: return
        when (p.getString("export_kind", "")) {
            "img" -> {
                val f = File(dir(c), id)
                if (f.exists()) decode(f)?.let { drawCover(canvas, it, w, h) }
            }
            "preset" -> FreeDesignBackgroundPresets.draw(canvas, w, h, id, 255)
        }
    }

    /** رنگ میانگینِ پس‌زمینهٔ انتخاب‌شده (برای سنجش خوانایی مرکب). */
    fun baseColor(): Int {
        baseCache?.let { return it }
        val c = appCtx ?: return Color.WHITE
        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
        drawSelected(c, Canvas(bmp), 32, 32)
        var r = 0L; var g = 0L; var b = 0L
        for (y in 0 until 32) for (x in 0 until 32) {
            val px = bmp.getPixel(x, y)
            r += Color.red(px); g += Color.green(px); b += Color.blue(px)
        }
        bmp.recycle()
        val col = Color.rgb((r / 1024).toInt(), (g / 1024).toInt(), (b / 1024).toInt())
        baseCache = col
        return col
    }

    /** مرکبِ پیش‌فرض روی پس‌زمینهٔ مشترک: تیره روی روشن و روشن روی تیره. */
    fun inkColor(): Int {
        val c = baseColor()
        val l = (0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)) / 255.0
        return if (l > 0.55) Color.rgb(24, 20, 16) else Color.rgb(250, 246, 235)
    }

    // ------------------------------------------------------------------ پنجرهٔ انتخاب

    class Config(
        val title: String,
        val showImages: Boolean = true,
        val showPresets: Boolean = false,
        val showExportDesigns: Boolean = false,
        val onImage: ((File) -> Unit)? = null,
        val onPreset: ((String, String) -> Unit)? = null,
        val onExportDesign: ((ExportBg) -> Unit)? = null
    )

    /** انتخاب عکس از گالری و افزودن به کتابخانهٔ مشترک. */
    fun pickFromGallery(activity: Activity, onAdded: (File) -> Unit) {
        val owner = activity as? ComponentActivity
        if (owner == null) {
            Toast.makeText(activity, AppLang.t("افزودن عکس در این صفحه ممکن نیست", "Adding a photo isn't possible on this screen"), Toast.LENGTH_SHORT).show()
            return
        }
        val key = "shared_bg_pick_" + System.nanoTime()
        var launcher: ActivityResultLauncher<String>? = null
        launcher = owner.activityResultRegistry.register(key, ActivityResultContracts.GetContent()) { uri ->
            launcher?.unregister()
            if (uri == null) return@register
            Thread {
                val f = addUri(activity, uri)
                activity.runOnUiThread {
                    if (f == null) Toast.makeText(activity, AppLang.t("عکس خوانده نشد", "Couldn't read the image"), Toast.LENGTH_SHORT).show()
                    else {
                        Toast.makeText(activity, AppLang.t("به پس‌زمینه‌های مشترک اضافه شد", "Added to shared backgrounds"), Toast.LENGTH_SHORT).show()
                        onAdded(f)
                    }
                }
            }.start()
        }
        launcher.launch("image/*")
    }

    fun showPicker(activity: Activity, cfg: Config) {
        attach(activity)
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)

        val content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val scroll = ScrollView(activity).apply { addView(content) }
        var dialog: AlertDialog? = null

        fun header(t: String) = TextView(activity).apply {
            text = t; textSize = 14f; setTextColor(textColor)
            setPadding(dp(6), dp(12), dp(6), dp(4))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        fun card(title: String, loader: () -> Bitmap?, click: () -> Unit, longClick: (() -> Unit)? = null): LinearLayout {
            val iv = ImageView(activity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(-1, dp(80))
            }
            worker.execute {
                val b = try { loader() } catch (_: Throwable) { null }
                if (b != null) iv.post { iv.setImageBitmap(b) }
            }
            return LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(5), dp(5), dp(5), dp(5))
                background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0x16000000) }
                isClickable = true
                isFocusable = true
                setOnClickListener { click() }
                if (longClick != null) setOnLongClickListener { longClick(); true }
                addView(iv)
                addView(TextView(activity).apply {
                    text = title; textSize = 11f; gravity = Gravity.CENTER
                    setTextColor(textColor); maxLines = 1
                    setPadding(0, dp(4), 0, dp(2))
                })
            }
        }

        fun grid(): GridLayout = GridLayout(activity).apply { columnCount = 3 }
        fun GridLayout.put(v: android.view.View) {
            addView(v, GridLayout.LayoutParams().apply {
                width = 0; height = GridLayout.LayoutParams.WRAP_CONTENT
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }

        lateinit var rebuild: () -> Unit
        rebuild = {
            content.removeAllViews()
            if (cfg.showImages) {
                content.addView(header(AppLang.t("تصاویر من (مشترک بین ویرایشگر اصلی، طراحی آزاد و رندر خودکار)", "My images (shared by the main editor, Free design and Auto render)")))
                content.addView(TextView(activity).apply {
                    text = AppLang.t("＋ افزودن عکس از گالری", "＋ Add a photo from gallery")
                    textSize = 14f; gravity = Gravity.CENTER; setTextColor(textColor)
                    setPadding(dp(8), dp(12), dp(8), dp(12))
                    background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0x26888888) }
                    setOnClickListener { pickFromGallery(activity) { rebuild() } }
                }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
                val g = grid()
                val files = list(activity)
                if (files.isEmpty()) {
                    content.addView(TextView(activity).apply {
                        text = AppLang.t("هنوز عکسی اضافه نشده است.", "No images yet.")
                        textSize = 12f; setTextColor(textColor); setPadding(dp(8), dp(4), dp(8), dp(4))
                    })
                }
                for (f in files) {
                    g.put(card(
                        AppLang.t("عکس", "Image"),
                        { decode(f, 320)?.let { Bitmap.createScaledBitmap(it, 240, (240f * it.height / it.width).toInt().coerceAtLeast(1), true) } },
                        { dialog?.dismiss(); cfg.onImage?.invoke(f) },
                        {
                            AlertDialog.Builder(activity)
                                .setMessage(AppLang.t("این عکس از کتابخانهٔ مشترک حذف شود؟ (از همه‌جا حذف می‌شود)", "Delete this image from the shared library? (removed everywhere)"))
                                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> delete(activity, f); rebuild() }
                                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                                .showStyled()
                        }
                    ))
                }
                content.addView(g)
            }
            if (cfg.showExportDesigns) {
                content.addView(header(AppLang.t("طرح‌های خروجی ویرایشگر اصلی", "Main editor export designs")))
                val g = grid()
                for (bg in ExportBg.values()) {
                    if (bg == ExportBg.SHARED) continue
                    g.put(card(
                        bg.title,
                        { ExportBackgrounds.thumbnail(activity, bg, 240, 150) },
                        { dialog?.dismiss(); cfg.onExportDesign?.invoke(bg) }
                    ))
                }
                content.addView(g)
            }
            if (cfg.showPresets) {
                content.addView(header(AppLang.t(
                    "پس‌زمینه‌های آمادهٔ طراحی آزاد (${FreeDesignBackgroundPresets.all.size})",
                    "Free design ready backgrounds (${FreeDesignBackgroundPresets.all.size})"
                )))
                val g = grid()
                for (p in FreeDesignBackgroundPresets.all) {
                    g.put(card(
                        p.title,
                        {
                            val b = Bitmap.createBitmap(240, 150, Bitmap.Config.ARGB_8888)
                            FreeDesignBackgroundPresets.draw(Canvas(b), 240, 150, p.id, 255)
                            b
                        },
                        { dialog?.dismiss(); cfg.onPreset?.invoke(p.id, p.title) }
                    ))
                }
                content.addView(g)
            }
        }
        rebuild()

        dialog = AlertDialog.Builder(activity)
            .setTitle(cfg.title)
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
