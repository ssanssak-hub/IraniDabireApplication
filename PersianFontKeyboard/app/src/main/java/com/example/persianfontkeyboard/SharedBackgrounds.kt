package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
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
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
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

    /** فهرست عکس‌ها؛ با [tag] فقط عکس‌های دارای همان برچسب (null = همه). */
    fun list(ctx: Context, tag: String?): List<File> {
        val all = list(ctx)
        if (tag.isNullOrEmpty()) return all
        val tags = tagMap(ctx)
        return all.filter { tags[it.name] == tag }
    }

    // ------------------------------------------------------------------ برچسب (پوشه‌بندی سبک)

    private fun tagMap(ctx: Context): Map<String, String> =
        BgTagCodec.decode(ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("tags", null))

    private fun saveTagMap(ctx: Context, m: Map<String, String>) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("tags", BgTagCodec.encode(m)).apply()
    }

    fun tagOf(ctx: Context, f: File): String = tagMap(ctx)[f.name] ?: ""

    /** برچسب عکس را می‌گذارد؛ [tag] خالی = برداشتن برچسب. */
    fun setTag(ctx: Context, f: File, tag: String) {
        val m = LinkedHashMap(tagMap(ctx))
        val t = BgTagCodec.clean(tag)
        if (t.isEmpty()) m.remove(f.name) else m[f.name] = t
        saveTagMap(ctx, m)
    }

    /** برچسب‌های یکتای عکس‌های موجود. */
    fun allTags(ctx: Context): List<String> =
        BgTagCodec.distinctTags(tagMap(ctx), list(ctx).map { it.name })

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
        setTag(ctx, f, "")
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

    // ------------------------------------------------------------------ خوانایی روی عکس (تیرگی و تاری)

    private const val BLUR_WORK_SIDE = 360

    /** تیرگی (۰..۸۰٪) و تاریِ (۰..۱۰۰٪) عکسِ پس‌زمینهٔ خروجی. */
    fun exportDim(ctx: Context): Int =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("export_dim", 0).coerceIn(0, BoxBlur.MAX_DIM_PCT)

    fun exportBlur(ctx: Context): Int =
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("export_blur", 0).coerceIn(0, BoxBlur.MAX_BLUR_PCT)

    fun setReadability(ctx: Context, dimPct: Int, blurPct: Int) {
        attach(ctx)
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("export_dim", dimPct.coerceIn(0, BoxBlur.MAX_DIM_PCT))
            .putInt("export_blur", blurPct.coerceIn(0, BoxBlur.MAX_BLUR_PCT)).apply()
        baseCache = null   // رنگ میانگین (و در نتیجه رنگ مرکب) با تیرگی عوض می‌شود
    }

    /** پوشش کامل با تاری: روی نسخهٔ کوچک‌شده تار می‌شود (سریع و بدون وابستگی به RenderScript). */
    private fun drawCoverBlurred(canvas: Canvas, bmp: Bitmap, w: Int, h: Int, blurPct: Int) {
        val k = min(1f, BLUR_WORK_SIDE / max(w, h).toFloat())
        val tw = max(1, (w * k).toInt())
        val th = max(1, (h * k).toInt())
        val small = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
        try {
            drawCover(Canvas(small), bmp, tw, th)
            val px = IntArray(tw * th)
            small.getPixels(px, 0, tw, 0, 0, tw, th)
            val out = BoxBlur.blurArgb(px, tw, th, BoxBlur.radiusFor(blurPct, min(tw, th)))
            small.setPixels(out, 0, tw, 0, 0, tw, th)
            canvas.drawBitmap(small, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        } finally {
            small.recycle()
        }
    }

    /** انتخاب فعلیِ پس‌زمینهٔ خروجی (نوع، شناسه)؛ برای برگرداندن پس از خروجی گروهی و ذخیره در قالب. */
    fun exportSelection(ctx: Context): Pair<String, String>? {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val k = p.getString("export_kind", null) ?: return null
        val id = p.getString("export_id", null) ?: return null
        return k to id
    }

    fun restoreExportSelection(ctx: Context, sel: Pair<String, String>?) {
        attach(ctx)
        val e = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (sel == null) e.remove("export_kind").remove("export_id") else e.putString("export_kind", sel.first).putString("export_id", sel.second)
        e.apply()
        baseCache = null
    }

    /** کلیدی که با تغییر پس‌زمینهٔ انتخابی یا تیرگی/تاری عوض می‌شود (برای کش پیش‌نمایش). */
    fun readabilityKey(ctx: Context): String {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return listOf(p.getString("export_kind", ""), p.getString("export_id", ""), p.getInt("export_dim", 0), p.getInt("export_blur", 0)).joinToString("|")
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
                if (f.exists()) decode(f)?.let {
                    val blur = p.getInt("export_blur", 0).coerceIn(0, BoxBlur.MAX_BLUR_PCT)
                    val dim = p.getInt("export_dim", 0).coerceIn(0, BoxBlur.MAX_DIM_PCT)
                    if (blur > 0) drawCoverBlurred(canvas, it, w, h, blur) else drawCover(canvas, it, w, h)
                    if (dim > 0) canvas.drawColor(Color.argb(BoxBlur.dimAlpha(dim), 0, 0, 0))
                }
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

    // ------------------------------------------------------------------ ZIP کل کتابخانه

    class ImportResult(val added: Int, val skipped: Int)

    /** همهٔ عکس‌ها (و برچسب‌ها) را در یک ZIP می‌گذارد؛ null = کتابخانه خالی است. */
    fun exportZip(ctx: Context): File? {
        val files = list(ctx)
        if (files.isEmpty()) return null
        val outDir = File(ctx.cacheDir, "shared_bg_export").apply { mkdirs() }
        outDir.listFiles()?.forEach { it.delete() }
        val out = File(outDir, "shared_backgrounds_${System.currentTimeMillis()}.zip")
        val names = files.map { it.name }.toHashSet()
        ZipOutputStream(java.io.BufferedOutputStream(java.io.FileOutputStream(out))).use { z ->
            for (f in files) {
                z.putNextEntry(ZipEntry(f.name))
                f.inputStream().use { it.copyTo(z) }
                z.closeEntry()
            }
            val tags = BgTagCodec.encode(tagMap(ctx).filterKeys { it in names })
            if (tags.isNotEmpty()) {
                z.putNextEntry(ZipEntry(BgArchiveRules.META))
                z.write(tags.toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
        return out
    }

    private fun readLimited(zin: ZipInputStream, limit: Long): ByteArray? {
        val bo = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var n = 0L
        while (true) {
            val r = zin.read(buf)
            if (r < 0) break
            n += r
            if (n > limit) return null
            bo.write(buf, 0, r)
        }
        return bo.toByteArray()
    }

    /**
     * عکس‌های یک ZIP (ساختهٔ [exportZip]) را به کتابخانه اضافه می‌کند. فقط مدخل‌هایی با نام و قالب خودِ
     * کتابخانه، با اندازهٔ محدود و قابل‌خواندن پذیرفته می‌شوند؛ مسیرها بریده می‌شود (ایمن در برابر Zip-Slip).
     */
    fun importZip(ctx: Context, uri: Uri): ImportResult {
        attach(ctx)
        var added = 0
        var skipped = 0
        var entries = 0
        var total = 0L
        val tags = LinkedHashMap<String, String>()
        val imported = HashSet<String>()
        ctx.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(raw.buffered()).use { zin ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    if (e.isDirectory) continue
                    if (++entries > BgArchiveRules.MAX_ENTRIES) break
                    val name = BgArchiveRules.baseName(e.name)
                    if (name == BgArchiveRules.META) {
                        readLimited(zin, BgArchiveRules.MAX_META_BYTES.toLong())?.let { tags.putAll(BgTagCodec.decode(String(it, Charsets.UTF_8))) }
                        continue
                    }
                    if (!BgArchiveRules.isSafeImageName(name)) { skipped++; continue }
                    val bytes = readLimited(zin, BgArchiveRules.MAX_ENTRY_BYTES)
                    if (bytes == null) { skipped++; continue }
                    total += bytes.size
                    if (total > BgArchiveRules.MAX_TOTAL_BYTES) break
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || max(bounds.outWidth, bounds.outHeight) > 8000) { skipped++; continue }
                    val f = File(dir(ctx), name)
                    if (f.exists()) f.setLastModified(System.currentTimeMillis()) else f.writeBytes(bytes)
                    imported.add(name)
                    added++
                }
            }
        }
        if (tags.isNotEmpty()) {
            val m = LinkedHashMap(tagMap(ctx))
            for ((k, v) in tags) if (k in imported) m[k] = v
            saveTagMap(ctx, m)
        }
        return ImportResult(added, skipped)
    }

    private fun shareZip(activity: Activity, f: File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", f)
            val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            activity.startActivity(android.content.Intent.createChooser(send, AppLang.t("ذخیرهٔ پس‌زمینه‌های مشترک", "Save the shared backgrounds")))
        } catch (e: Throwable) {
            Toast.makeText(activity, e.message ?: AppLang.t("ZIP ساخته نشد", "Couldn't create the ZIP"), Toast.LENGTH_LONG).show()
        }
    }

    /** ساخت ZIP کل کتابخانه روی نخ پس‌زمینه و اشتراک‌گذاری آن. */
    fun exportZipAndShare(activity: Activity) {
        Thread {
            val f = try { exportZip(activity) } catch (_: Throwable) { null }
            activity.runOnUiThread {
                if (f == null) Toast.makeText(activity, AppLang.t("کتابخانه خالی است یا ZIP ساخته نشد", "The library is empty or the ZIP couldn't be created"), Toast.LENGTH_SHORT).show()
                else shareZip(activity, f)
            }
        }.start()
    }

    /** انتخاب فایل ZIP و ورود آن به کتابخانه. */
    fun pickZipAndImport(activity: Activity, onDone: () -> Unit) {
        val owner = activity as? ComponentActivity
        if (owner == null) {
            Toast.makeText(activity, AppLang.t("ورود ZIP در این صفحه ممکن نیست", "Importing a ZIP isn't possible on this screen"), Toast.LENGTH_SHORT).show()
            return
        }
        val key = "shared_bg_zip_" + System.nanoTime()
        var launcher: ActivityResultLauncher<String>? = null
        launcher = owner.activityResultRegistry.register(key, ActivityResultContracts.GetContent()) { uri ->
            launcher?.unregister()
            if (uri == null) return@register
            Thread {
                val r = try { importZip(activity, uri) } catch (_: Throwable) { null }
                activity.runOnUiThread {
                    if (r == null) Toast.makeText(activity, AppLang.t("ZIP خوانده نشد", "Couldn't read the ZIP"), Toast.LENGTH_SHORT).show()
                    else Toast.makeText(activity, AppLang.t(
                        "${r.added} عکس وارد شد" + if (r.skipped > 0) " (${r.skipped} مورد نامعتبر رد شد)" else "",
                        "${r.added} image(s) imported" + if (r.skipped > 0) " (${r.skipped} invalid skipped)" else ""
                    ), Toast.LENGTH_LONG).show()
                    onDone()
                }
            }.start()
        }
        launcher.launch("*/*")
    }

    // ------------------------------------------------------------------ پنجرهٔ تیرگی و تاری

    private fun imageSelected(ctx: Context): Boolean {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString("export_kind", "") == "img" && File(dir(ctx), p.getString("export_id", "") ?: "").exists()
    }

    /**
     * تنظیم تیرگی و تاری عکس پس‌زمینهٔ خروجی (برای خوانایی متن روی عکس شلوغ) با پیش‌نمایش زنده.
     * با «لغو» به مقدارهای قبلی برمی‌گردد.
     */
    fun showReadability(activity: Activity, onDone: () -> Unit = {}) {
        attach(activity)
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val startDim = exportDim(activity)
        val startBlur = exportBlur(activity)
        var saved = false

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val preview = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0x22888888)
        }
        val dimLabel = TextView(activity).apply { textSize = 13f; setPadding(0, dp(10), 0, 0) }
        val blurLabel = TextView(activity).apply { textSize = 13f; setPadding(0, dp(10), 0, 0) }
        val dimSb = android.widget.SeekBar(activity).apply { max = BoxBlur.MAX_DIM_PCT; progress = startDim }
        val blurSb = android.widget.SeekBar(activity).apply { max = BoxBlur.MAX_BLUR_PCT; progress = startBlur }

        fun refresh() {
            dimLabel.text = AppLang.t("تیرگی: ${dimSb.progress}٪", "Darkening: ${dimSb.progress}%")
            blurLabel.text = AppLang.t("تاری: ${blurSb.progress}٪", "Blur: ${blurSb.progress}%")
            setReadability(activity, dimSb.progress, blurSb.progress)
            preview.setImageBitmap(ExportBackgrounds.thumbnail(activity, ExportBg.SHARED, 480, 300))
        }
        val listener = object : android.widget.SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: android.widget.SeekBar?, p: Int, fromUser: Boolean) { if (fromUser) refresh() }
            override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
            override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
        }
        dimSb.setOnSeekBarChangeListener(listener)
        blurSb.setOnSeekBarChangeListener(listener)

        root.addView(preview, LinearLayout.LayoutParams(-1, dp(160)))
        if (!imageSelected(activity)) {
            root.addView(TextView(activity).apply {
                text = AppLang.t(
                    "این تنظیم فقط روی عکس‌های شما اثر دارد؛ برای دیدن اثر، یک عکس را به‌عنوان پس‌زمینه انتخاب کنید.",
                    "This only affects your photos; choose a photo as the background to see the effect."
                )
                textSize = 12f; setPadding(0, dp(8), 0, 0)
            })
        }
        root.addView(dimLabel); root.addView(dimSb)
        root.addView(blurLabel); root.addView(blurSb)
        refresh()

        val dlg = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تیرگی و تاری عکس پس‌زمینه", "Background photo darkening & blur"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ -> saved = true; onDone() }
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .showStyled()
        dlg.setOnDismissListener { if (!saved) setReadability(activity, startDim, startBlur) }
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

        var filter: String? = null

        fun askTag(f: File, after: () -> Unit) {
            val et = android.widget.EditText(activity).apply {
                setSingleLine()
                setText(tagOf(activity, f))
                hint = AppLang.t("برچسب (مثلاً طبیعت)", "Label (e.g. nature)")
            }
            val holder = LinearLayout(activity).apply { setPadding(dp(20), dp(12), dp(20), dp(4)); addView(et, LinearLayout.LayoutParams(-1, -2)) }
            val existing = allTags(activity)
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("برچسب عکس", "Photo label") + if (existing.isNotEmpty()) " (" + existing.joinToString("، ") + ")" else "")
                .setView(holder)
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ -> setTag(activity, f, et.text.toString()); after() }
                .setNeutralButton(AppLang.t("بدون برچسب", "No label")) { _, _ -> setTag(activity, f, ""); after() }
                .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
                .showStyled()
        }

        lateinit var rebuild: () -> Unit
        rebuild = {
            content.removeAllViews()
            if (filter != null && filter !in allTags(activity)) filter = null
            if (cfg.showImages) {
                content.addView(header(AppLang.t("تصاویر من (مشترک بین ویرایشگر اصلی، طراحی آزاد و رندر خودکار)", "My images (shared by the main editor, Free design and Auto render)")))
                content.addView(TextView(activity).apply {
                    text = AppLang.t("＋ افزودن عکس از گالری", "＋ Add a photo from gallery")
                    textSize = 14f; gravity = Gravity.CENTER; setTextColor(textColor)
                    setPadding(dp(8), dp(12), dp(8), dp(12))
                    background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0x26888888) }
                    setOnClickListener { pickFromGallery(activity) { f -> filter?.let { setTag(activity, f, it) }; rebuild() } }
                }, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
                // ZIP کل کتابخانه (خروجی و ورودی)
                val zipRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                fun zipBtn(t: String, click: () -> Unit) = TextView(activity).apply {
                    text = t; textSize = 12f; gravity = Gravity.CENTER; setTextColor(textColor)
                    setPadding(dp(6), dp(10), dp(6), dp(10))
                    background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0x1A888888) }
                    setOnClickListener { click() }
                }
                zipRow.addView(zipBtn(AppLang.t("📦 خروجی ZIP کتابخانه", "📦 Export library ZIP")) { exportZipAndShare(activity) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) })
                zipRow.addView(zipBtn(AppLang.t("📥 ورودی ZIP", "📥 Import ZIP")) { pickZipAndImport(activity) { rebuild() } },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) })
                content.addView(zipRow)
                // برچسب‌ها
                val tags = allTags(activity)
                if (tags.isNotEmpty()) {
                    val hs = android.widget.HorizontalScrollView(activity).apply { isHorizontalScrollBarEnabled = false }
                    val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(2), dp(6), dp(2), dp(2)) }
                    fun chip(label: String, value: String?) = TextView(activity).apply {
                        text = (if (filter == value) "✓ " else "") + label
                        textSize = 12f; setTextColor(textColor)
                        setPadding(dp(12), dp(6), dp(12), dp(6))
                        background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(if (filter == value) 0x40888888 else 0x16000000) }
                        setOnClickListener { filter = value; rebuild() }
                    }
                    row.addView(chip(AppLang.t("همه", "All"), null), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
                    for (t in tags) row.addView(chip(t, t), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
                    hs.addView(row)
                    content.addView(hs)
                }
                val g = grid()
                val files = list(activity, filter)
                if (files.isEmpty()) {
                    content.addView(TextView(activity).apply {
                        text = AppLang.t("هنوز عکسی اضافه نشده است.", "No images yet.")
                        textSize = 12f; setTextColor(textColor); setPadding(dp(8), dp(4), dp(8), dp(4))
                    })
                }
                for (f in files) {
                    g.put(card(
                        tagOf(activity, f).ifEmpty { AppLang.t("عکس", "Image") },
                        { decode(f, 320)?.let { Bitmap.createScaledBitmap(it, 240, (240f * it.height / it.width).toInt().coerceAtLeast(1), true) } },
                        { dialog?.dismiss(); cfg.onImage?.invoke(f) },
                        {
                            AlertDialog.Builder(activity)
                                .setItems(arrayOf(AppLang.t("برچسب…", "Label…"), AppLang.t("حذف", "Delete"))) { _, which ->
                                    if (which == 0) askTag(f) { rebuild() }
                                    else AlertDialog.Builder(activity)
                                        .setMessage(AppLang.t("این عکس از کتابخانهٔ مشترک حذف شود؟ (از همه‌جا حذف می‌شود)", "Delete this image from the shared library? (removed everywhere)"))
                                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> delete(activity, f); rebuild() }
                                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                                        .showStyled()
                                }
                                .setNegativeButton(AppLang.t("بستن", "Close"), null)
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
