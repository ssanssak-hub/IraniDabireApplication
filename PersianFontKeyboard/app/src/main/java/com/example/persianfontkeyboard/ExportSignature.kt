package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.view.Gravity
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * «امضا» (برند / واترمارک) اختیاریِ همهٔ خروجی‌ها: نام یا لوگوی کاربر در یکی از چهار گوشه.
 *
 * مشترک بین ویرایشگر اصلی، طراحی آزاد و رندر خودکار. تنظیمات یک‌بار ذخیره می‌شود و روی هر خروجیِ
 * تصویری و متحرک اعمال می‌شود. اگر خاموش یا خالی باشد هیچ کاری نمی‌کند.
 */
object ExportSignature {

    private const val PREFS = "export_signature"
    private const val LOGO_FILE = "export_signature_logo.png"
    private const val LOGO_MAX_SIDE = 512

    enum class Corner(val id: String) {
        BOTTOM_RIGHT("br"), BOTTOM_LEFT("bl"), TOP_RIGHT("tr"), TOP_LEFT("tl");

        companion object {
            fun byId(id: String?): Corner = values().firstOrNull { it.id == id } ?: BOTTOM_RIGHT
        }
    }

    /** اندازهٔ امضا: درصدی از ضلع کوتاه‌ترِ تصویر (ارتفاع نوشته). */
    val SIZE_CHOICES = intArrayOf(3, 5, 8)

    data class Config(
        val enabled: Boolean,
        val text: String,
        val corner: Corner,
        val sizePct: Int,
        /** امضا فقط در پایان انیمیشن آرام ظاهر می‌شود (برای خروجی‌های متحرک). */
        val animated: Boolean = false
    )

    @Volatile private var appCtx: Context? = null
    @Volatile private var logoCache: Bitmap? = null
    @Volatile private var logoStamp: Long = -1L

    fun attach(ctx: Context) { if (appCtx == null) appCtx = ctx.applicationContext }

    // ------------------------------------------------------------------ تنظیمات

    fun load(ctx: Context): Config {
        val p = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val size = p.getInt("size_pct", 5).let { if (it in SIZE_CHOICES) it else 5 }
        return Config(
            enabled = p.getBoolean("enabled", false),
            text = p.getString("text", "") ?: "",
            corner = Corner.byId(p.getString("corner", null)),
            sizePct = size,
            animated = p.getBoolean("animated", false)
        )
    }

    fun save(ctx: Context, c: Config) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", c.enabled)
            .putString("text", c.text.take(60))
            .putString("corner", c.corner.id)
            .putInt("size_pct", c.sizePct)
            .putBoolean("animated", c.animated)
            .apply()
    }

    private fun logoFile(ctx: Context) = File(ctx.applicationContext.filesDir, LOGO_FILE)

    fun hasLogo(ctx: Context): Boolean = logoFile(ctx).exists()

    fun removeLogo(ctx: Context) {
        logoFile(ctx).delete()
        logoCache = null
        logoStamp = -1L
    }

    private fun loadLogo(ctx: Context): Bitmap? {
        val f = logoFile(ctx)
        if (!f.exists()) return null
        val stamp = f.lastModified()
        logoCache?.let { if (stamp == logoStamp && !it.isRecycled) return it }
        val b = try { BitmapFactory.decodeFile(f.absolutePath) } catch (_: Throwable) { null }
        logoCache = b
        logoStamp = stamp
        return b
    }

    /** لوگو را از [uri] می‌خواند، کوچک می‌کند و ذخیره می‌کند. */
    fun saveLogoFrom(ctx: Context, uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= LOGO_MAX_SIDE) sample *= 2
            val src = ctx.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return false
            val k = min(1f, LOGO_MAX_SIDE / max(src.width, src.height).toFloat())
            val out = if (k < 1f) Bitmap.createScaledBitmap(src, max(1, (src.width * k).toInt()), max(1, (src.height * k).toInt()), true) else src
            logoFile(ctx).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (out !== src) out.recycle()
            src.recycle()
            logoCache = null
            logoStamp = -1L
            true
        } catch (_: Throwable) {
            false
        }
    }

    // ------------------------------------------------------------------ منطق خالص (قابل آزمون)

    /** ارتفاع نوشتهٔ امضا برای تصویری به اندازهٔ [w]×[h]. */
    fun sizeFor(w: Int, h: Int, sizePct: Int): Float = (min(w, h) * sizePct / 100f).coerceAtLeast(10f)

    /** گوشهٔ بالا-چپِ جعبهٔ امضا برای قرارگرفتن در [corner]. */
    fun anchor(corner: Corner, w: Float, h: Float, itemW: Float, itemH: Float, margin: Float): Pair<Float, Float> {
        val x = if (corner == Corner.BOTTOM_LEFT || corner == Corner.TOP_LEFT) margin else w - margin - itemW
        val y = if (corner == Corner.TOP_LEFT || corner == Corner.TOP_RIGHT) margin else h - margin - itemH
        return x to y
    }

    /** ضریب شفافیت (۰..۱): با [animated] در ۳۰٪ پایانی انیمیشن آرام ظاهر می‌شود؛ وگرنه همیشه ۱. */
    fun fadeFactor(progress: Float, animated: Boolean): Float {
        if (!animated) return 1f
        val x = ((progress - 0.7f) / 0.3f).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    // ------------------------------------------------------------------ رسم

    /** امضای ذخیره‌شده را (اگر روشن باشد) روی [canvas] به اندازهٔ [w]×[h] می‌کشد. */
    fun draw(ctx: Context?, canvas: Canvas, w: Int, h: Int, progress: Float = 1f) {
        val c = ctx?.applicationContext ?: appCtx ?: return
        attach(c)
        val cfg = load(c)
        if (!cfg.enabled) return
        render(canvas, w, h, cfg, loadLogo(c), fadeFactor(progress, cfg.animated))
    }

    /** روی یک بیت‌مپ قابل‌نوشتن (برای فریم‌ها و خروجی‌های آماده). بیت‌مپ تغییرناپذیر نادیده گرفته می‌شود. */
    fun drawOnBitmap(ctx: Context?, bmp: Bitmap, progress: Float = 1f) {
        if (!bmp.isMutable || bmp.isRecycled) return
        draw(ctx, Canvas(bmp), bmp.width, bmp.height, progress)
    }

    private class Measured(val size: Float, val textW: Float, val logoW: Float, val logoH: Float, val gap: Float, val itemW: Float, val itemH: Float)

    private fun measure(paint: Paint, text: String, logo: Bitmap?, size: Float): Measured {
        paint.textSize = size
        val textW = if (text.isNotEmpty()) paint.measureText(text) else 0f
        val logoH = if (logo != null) size * 1.5f else 0f
        val logoW = if (logo != null) logo.width * logoH / max(1, logo.height) else 0f
        val gap = if (logo != null && text.isNotEmpty()) size * 0.4f else 0f
        return Measured(size, textW, logoW, logoH, gap, logoW + gap + textW, max(logoH, size * 1.25f))
    }

    private fun render(canvas: Canvas, w: Int, h: Int, cfg: Config, logo: Bitmap?, factor: Float = 1f) {
        val text = cfg.text.trim()
        if (text.isEmpty() && logo == null) return
        if (factor <= 0f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            color = Color.WHITE
        }
        var m = measure(paint, text, logo, sizeFor(w, h, cfg.sizePct))
        val room = w - 2f * m.size * 0.9f
        if (m.itemW > room && room > 10f) m = measure(paint, text, logo, m.size * room / m.itemW)
        val margin = m.size * 0.9f
        val (x, y) = anchor(cfg.corner, w.toFloat(), h.toFloat(), m.itemW, m.itemH, margin)
        val alpha = (215 * factor).toInt().coerceIn(0, 255)
        paint.alpha = alpha
        paint.setShadowLayer(m.size * 0.14f, 0f, m.size * 0.05f, Color.argb((170 * factor).toInt().coerceIn(0, 255), 0, 0, 0))
        var cx = x
        if (logo != null) {
            val lp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha }
            val top = y + (m.itemH - m.logoH) / 2f
            canvas.drawBitmap(logo, null, RectF(cx, top, cx + m.logoW, top + m.logoH), lp)
            cx += m.logoW + m.gap
        }
        if (text.isNotEmpty()) {
            val fm = paint.fontMetrics
            canvas.drawText(text, cx, y + m.itemH / 2f - (fm.ascent + fm.descent) / 2f, paint)
        }
    }

    // ------------------------------------------------------------------ پنجرهٔ تنظیمات

    /** پنجرهٔ تنظیم امضا؛ پس از «ذخیره» [onDone] صدا زده می‌شود. */
    fun showSettings(activity: Activity, onDone: () -> Unit = {}) {
        attach(activity)
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val cur = load(activity)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        fun label(t: String) = TextView(activity).apply { text = t; textSize = 13f; setPadding(0, dp(10), 0, dp(2)) }

        val preview = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setBackgroundColor(0xFF7A7F87.toInt())
        }
        val enabledCb = CheckBox(activity).apply {
            text = AppLang.t("امضا روی همهٔ خروجی‌ها (عکس، PDF، متحرک)", "Signature on every output (image, PDF, animated)")
            isChecked = cur.enabled
        }
        val animCb = CheckBox(activity).apply {
            text = AppLang.t("در خروجی متحرک فقط در پایان، آرام ظاهر شود", "In animated output, fade in only at the end")
            textSize = 12f
            isChecked = cur.animated
        }
        val nameEt = EditText(activity).apply {
            hint = AppLang.t("نام یا متن امضا (مثلاً @username)", "Name or signature text (e.g. @username)")
            setText(cur.text)
            setSingleLine()
            gravity = Gravity.CENTER
        }
        val cornerGroup = RadioGroup(activity).apply { orientation = RadioGroup.VERTICAL }
        val cornerLabels = mapOf(
            Corner.BOTTOM_RIGHT to AppLang.t("پایین راست", "Bottom right"),
            Corner.BOTTOM_LEFT to AppLang.t("پایین چپ", "Bottom left"),
            Corner.TOP_RIGHT to AppLang.t("بالا راست", "Top right"),
            Corner.TOP_LEFT to AppLang.t("بالا چپ", "Top left")
        )
        val cornerIds = ArrayList<Pair<Int, Corner>>()
        for (c in Corner.values()) {
            val rb = RadioButton(activity).apply {
                text = cornerLabels[c]; textSize = 13f; id = android.view.View.generateViewId()
                isChecked = c == cur.corner
            }
            cornerIds.add(rb.id to c); cornerGroup.addView(rb)
        }
        val sizeGroup = RadioGroup(activity).apply { orientation = RadioGroup.HORIZONTAL }
        val sizeLabels = listOf(AppLang.t("کوچک", "Small"), AppLang.t("متوسط", "Medium"), AppLang.t("بزرگ", "Large"))
        val sizeIds = ArrayList<Int>()
        for ((i, p) in SIZE_CHOICES.withIndex()) {
            val rb = RadioButton(activity).apply {
                text = sizeLabels[i]; textSize = 13f; id = android.view.View.generateViewId()
                isChecked = p == cur.sizePct
            }
            sizeIds.add(rb.id); sizeGroup.addView(rb)
        }
        val logoInfo = TextView(activity).apply { textSize = 12f }

        fun readConfig(): Config = Config(
            enabled = enabledCb.isChecked,
            text = nameEt.text.toString(),
            corner = cornerIds.firstOrNull { it.first == cornerGroup.checkedRadioButtonId }?.second ?: Corner.BOTTOM_RIGHT,
            sizePct = SIZE_CHOICES[sizeIds.indexOf(sizeGroup.checkedRadioButtonId).let { if (it < 0) 1 else it }],
            animated = animCb.isChecked
        )

        fun refresh() {
            logoInfo.text = if (hasLogo(activity)) AppLang.t("لوگو: انتخاب شده ✓", "Logo: selected ✓") else AppLang.t("لوگو: ندارد", "Logo: none")
            val b = Bitmap.createBitmap(480, 270, Bitmap.Config.ARGB_8888)
            val cv = Canvas(b)
            cv.drawColor(0xFF7A7F87.toInt())
            // پیش‌نمایش همیشه نشان داده می‌شود، حتی اگر هنوز روشن نشده باشد
            render(cv, 480, 270, readConfig().copy(enabled = true), loadLogo(activity))
            preview.setImageBitmap(b)
        }

        val watcher = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) { refresh() }
            override fun afterTextChanged(s: android.text.Editable?) {}
        }
        nameEt.addTextChangedListener(watcher)
        cornerGroup.setOnCheckedChangeListener { _, _ -> refresh() }
        sizeGroup.setOnCheckedChangeListener { _, _ -> refresh() }

        val pickBtn = Button(activity).apply {
            text = AppLang.t("انتخاب لوگو…", "Choose logo…")
            setOnClickListener {
                pickLogo(activity) { ok ->
                    if (!ok) Toast.makeText(activity, AppLang.t("تصویر خوانده نشد", "Couldn't read the image"), Toast.LENGTH_SHORT).show()
                    refresh()
                }
            }
        }
        val clearBtn = Button(activity).apply {
            text = AppLang.t("حذف لوگو", "Remove logo")
            setOnClickListener { removeLogo(activity); refresh() }
        }
        val logoRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(pickBtn, LinearLayout.LayoutParams(0, -2, 1f))
            addView(clearBtn, LinearLayout.LayoutParams(0, -2, 1f))
        }

        root.addView(preview, LinearLayout.LayoutParams(-1, dp(140)))
        root.addView(enabledCb)
        root.addView(nameEt)
        root.addView(logoInfo)
        root.addView(logoRow)
        root.addView(label(AppLang.t("گوشه", "Corner")))
        root.addView(cornerGroup)
        root.addView(label(AppLang.t("اندازه", "Size")))
        root.addView(sizeGroup)
        root.addView(animCb)
        refresh()

        androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(AppLang.t("امضا / برند خروجی", "Output signature / brand"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                save(activity, readConfig())
                onDone()
            }
            .setNegativeButton(AppLang.t("لغو", "Cancel"), null)
            .showStyled()
    }

    private fun pickLogo(activity: Activity, onResult: (Boolean) -> Unit) {
        val owner = activity as? ComponentActivity
        if (owner == null) {
            Toast.makeText(activity, AppLang.t("انتخاب لوگو در این صفحه ممکن نیست", "Choosing a logo isn't possible on this screen"), Toast.LENGTH_SHORT).show()
            return
        }
        val key = "export_signature_logo_" + System.nanoTime()
        var launcher: ActivityResultLauncher<String>? = null
        launcher = owner.activityResultRegistry.register(key, ActivityResultContracts.GetContent()) { uri ->
            launcher?.unregister()
            if (uri == null) return@register
            Thread {
                val ok = saveLogoFrom(activity, uri)
                activity.runOnUiThread { onResult(ok) }
            }.start()
        }
        launcher.launch("image/*")
    }
}
