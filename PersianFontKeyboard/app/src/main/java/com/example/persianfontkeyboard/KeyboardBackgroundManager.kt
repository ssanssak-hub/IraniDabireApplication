package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import java.io.File
import java.io.FileOutputStream
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * مدیریت پس‌زمینهٔ تصویری.
 *
 * تصویر فقط برای نمایش UI است و هیچ‌وقت به دادهٔ متن یا موتورهای خروجی
 * PDF/عکس/ویدئو اضافه نمی‌شود.
 */
object KeyboardBackgroundManager {

    enum class Mode(val title: String) {
        ORIGINAL(AppLang.t("اصلی", "Original")),
        BLURRED(AppLang.t("بلور", "Blur")),
        FADED(AppLang.t("محو", "Fade")),
        DARK(AppLang.t("تیره", "Dark")),
        LIGHT(AppLang.t("روشن", "Light")),
        GRAYSCALE(AppLang.t("سیاه‌وسفید", "Black and white"))
    }

    private const val FILE_NAME = "keyboard_background.jpg"
    private const val KEY_MODE = "keyboard_background_mode"
    private const val KEY_APPLY_APP = "keyboard_background_apply_app"
    private const val KEY_ALPHA = "main_editor_bg_alpha"
    private const val KEY_FX = "main_editor_bg_fx"
    private const val OVERLAY_TAG = "persian_keyboard_background_overlay"

    @Volatile
    private var lifecycleRegistered = false

    /** وقتی از طراحی آزاد پس‌زمینه‌ای برای ویرایشگر اصلی انتخاب (یا حذف) شد، MainActivity هنگام برگشت دوباره اعمالش می‌کند. */
    @Volatile
    private var mainEditorDirty = false

    /**
     * پس‌زمینهٔ اصلیِ هر View پیش از اعمال طرح؛ تا با «حذف پس‌زمینه» همان حالت اول برگردد
     * (پیش‌تر پس از حذف، طرح قبلی روی View می‌ماند).
     */
    private val originalBackgrounds = WeakHashMap<View, Drawable?>()

    /** ثبت طرح آماده به‌عنوان پس‌زمینهٔ ویرایشگر اصلی اپلیکیشن (کادر متن و کیبورد). */
    fun applyPresetToMainEditor(context: Context, presetId: String): Boolean {
        if (!savePreset(context, presetId)) return false
        mainEditorDirty = true
        return true
    }

    /**
     * حذف کاملِ پس‌زمینهٔ ویرایشگر اصلی (عکس یا طرح آماده + جلوه و غلظت).
     * اگر از جایی بیرون از صفحهٔ اصلی صدا زده شود، MainActivity هنگام برگشت آن را دوباره اعمال می‌کند.
     */
    fun removeMainEditorBackground(context: Context) {
        clear(context)
        mainEditorDirty = true
    }

    /** یک‌بار true برمی‌گرداند اگر پس‌زمینهٔ ویرایشگر اصلی عوض شده و باید دوباره اعمال شود. */
    fun consumeMainEditorDirty(): Boolean {
        val v = mainEditorDirty
        mainEditorDirty = false
        return v
    }

    fun saveSelectedImage(context: Context, source: Uri): Boolean {
        return try {
            val target = File(context.filesDir, FILE_NAME)
            context.contentResolver.openInputStream(source)?.use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output)
                }
            } ?: return false

            ThemeManager.setBackgroundPath(context, target.absolutePath)
            // نسخه‌ای هم در کتابخانهٔ مشترک پس‌زمینه‌ها (طراحی آزاد و خروجی‌ها) نگه داشته می‌شود
            val appCtx = context.applicationContext
            Thread { SharedBackgrounds.addFile(appCtx, target) }.start()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clear(context: Context) {
        ThemeManager.backgroundPath(context)?.let { path ->
            runCatching { File(path).delete() }
        }
        ThemeManager.clearBackground(context)
        // طرح آماده و جلوه و غلظت هم پاک شوند تا چیزی از پس‌زمینهٔ قبلی نماند
        ThemeManager.setBackgroundPresetId(context, null)
        setMainEditorLook(context, 1f, 0)
        setMode(context, Mode.ORIGINAL)
        setApplyToWholeApp(context, false)
        if (context is Activity) {
            clearAppOverlay(context)
        }
    }

    fun hasBackground(context: Context): Boolean =
        ThemeManager.backgroundPath(context) != null || ThemeManager.backgroundPresetId(context) != null

    fun savePreset(context: Context, presetId: String): Boolean {
        // شناسهٔ ترکیبی (طرح + جلوه) هم پذیرفته می‌شود؛ طرحِ پایه ذخیره می‌شود و جلوه جدا نگهداری می‌شود
        val baseId = FreeDesignBackgroundFx.baseId(presetId) ?: return false
        val exists = FreeDesignBackgroundPresets.all.any { it.id == baseId }
        if (!exists) return false
        // حذف فایل عکس قبلی در صورت وجود
        ThemeManager.backgroundPath(context)?.let { path ->
            runCatching { File(path).delete() }
        }
        ThemeManager.setBackgroundPresetId(context, baseId)
        return true
    }

    /**
     * دیالوگ انتخاب پس‌زمینه: عکس گالری یا طرح‌های آمادهٔ نمایش.
     * لیست طرح‌ها همیشه از FreeDesignBackgroundPresets.all خوانده می‌شود تا
     * با اضافه/حذف طرح در آن لیست، اینجا خودکار به‌روز شود.
     */
    fun showBackgroundChooser(
        activity: Activity,
        onPickImage: () -> Unit,
        onApplied: () -> Unit
    ) {
        val presets = FreeDesignBackgroundPresets.all
        val labels = mutableListOf(AppLang.t("انتخاب عکس از گالری", "Choose a photo from the gallery"))
        labels.addAll(presets.map { AppLang.t("طرح: ${it.title}", "Style: ${it.title}") })
        val currentPreset = ThemeManager.backgroundPresetId(activity)
        val checked = when {
            currentPreset != null -> {
                val i = presets.indexOfFirst { it.id == currentPreset }
                if (i >= 0) i + 1 else -1
            }
            else -> -1
        }

        androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(AppLang.t("پس‌زمینه نمایش", "Display background"))
            .setSingleChoiceItems(labels.toTypedArray(), checked) { dialog, which ->
                dialog.dismiss()
                if (which == 0) {
                    onPickImage()
                } else {
                    val preset = presets[which - 1]
                    if (savePreset(activity, preset.id)) {
                        showSettings(activity, onApplied)
                    }
                }
            }
            .setNeutralButton(AppLang.t("حذف پس‌زمینه", "Remove background")) { _, _ ->
                clear(activity)
                onApplied()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    fun mode(context: Context): Mode =
        runCatching {
            Mode.valueOf(
                context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    .getString(KEY_MODE, Mode.ORIGINAL.name)
                    ?: Mode.ORIGINAL.name
            )
        }.getOrDefault(Mode.ORIGINAL)

    fun setMode(context: Context, value: Mode) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, value.name)
            .apply()
    }

    fun isApplyToWholeApp(context: Context): Boolean =
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean(KEY_APPLY_APP, false)

    fun setApplyToWholeApp(context: Context, enabled: Boolean) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_APPLY_APP, enabled)
            .apply()

        if (enabled) {
            registerLifecycle(context.applicationContext)
            if (context is Activity) applyWholeApp(context)
        } else if (context is Activity) {
            clearAppOverlay(context)
        }
    }

    /**
     * این متد فقط Viewهای مربوط به نمایش کیبورد/متن را تغییر می‌دهد.
     * ExportUtils و توابع خروجی از این drawable استفاده نمی‌کنند.
     * اگر دیگر پس‌زمینه‌ای نباشد، پس‌زمینهٔ اصلی Viewها برمی‌گردد.
     */
    fun apply(context: Context, vararg views: View) {
        val drawable = createDrawable(context)
        if (drawable == null) {
            views.forEach { restoreOriginal(it) }
            return
        }
        FreeDesignNatureSettings.load(context)
        val fx = mainEditorFx(context)
        val alpha = (mainEditorAlpha(context) * 255f).toInt().coerceIn(30, 255)
        views.forEach { view ->
            rememberOriginal(view)
            val d: Drawable = if (fx != 0) NatureBackgroundDrawable(cloneDrawable(drawable), fx) else cloneDrawable(drawable)
            d.alpha = alpha
            view.background = d
        }
    }

    private fun rememberOriginal(view: View) {
        if (!originalBackgrounds.containsKey(view)) originalBackgrounds[view] = view.background
    }

    private fun restoreOriginal(view: View) {
        if (originalBackgrounds.containsKey(view)) {
            view.background = originalBackgrounds[view]
            originalBackgrounds.remove(view)
        }
    }

    /** شدت (غلظت) پس‌زمینهٔ ویرایشگر اصلی: ۰٫۲ تا ۱؛ مقدار کمتر = محوتر و متن خواناتر. */
    fun mainEditorAlpha(context: Context): Float =
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getFloat(KEY_ALPHA, 1f).coerceIn(0.2f, 1f)

    /** جلوهٔ متحرک پشت متن: ۰ هیچ؛ بقیه طبق فهرست [FreeDesignBackgroundFx.all]. */
    fun mainEditorFx(context: Context): Int =
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getInt(KEY_FX, 0)
            .coerceIn(0, max(0, FreeDesignBackgroundFx.count - 1))

    fun setMainEditorLook(context: Context, alpha: Float, fx: Int) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit()
            .putFloat(KEY_ALPHA, alpha.coerceIn(0.2f, 1f))
            .putInt(KEY_FX, fx.coerceIn(0, max(0, FreeDesignBackgroundFx.count - 1))).apply()
    }

    /**
     * پس‌زمینه را به کل رابط Activity به‌صورت لایهٔ نمایشی اضافه می‌کند.
     * این لایه در فایل‌های خروجی دخالت ندارد.
     */
    fun applyWholeApp(activity: Activity) {
        if (!isApplyToWholeApp(activity)) {
            clearAppOverlay(activity)
            return
        }

        val drawable = createDrawable(activity) ?: run {
            clearAppOverlay(activity)
            return
        }
        val decor = activity.window.decorView as? ViewGroup ?: return

        val overlay = findOverlay(decor)
            ?: ImageView(activity).apply {
                tag = OVERLAY_TAG
                scaleType = ImageView.ScaleType.CENTER_CROP
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                alpha = 0.22f
            }.also {
                val lp = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                decor.addView(it, lp)
            }

        overlay.background = null
        overlay.setImageDrawable(cloneDrawable(drawable))
        overlay.alpha = 0.22f
        overlay.bringToFront()
    }

    fun clearAppOverlay(activity: Activity) {
        val decor = activity.window.decorView as? ViewGroup ?: return
        findOverlay(decor)?.let { decor.removeView(it) }
    }

    /**
     * بعد از انتخاب تصویر، تنظیمات حالت نمایش و محدودهٔ اعمال را نشان می‌دهد.
     */
    fun showSettings(
        activity: Activity,
        onApplied: () -> Unit
    ) {
        val modes = Mode.values()
        var selectedMode = mode(activity)
        var applyApp = isApplyToWholeApp(activity)

        val labels = modes.map { it.title }.toTypedArray()
        val checked = modes.indexOf(selectedMode)

        androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیم پس‌زمینه", "Set background"))
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                selectedMode = modes[which]
                dialog.dismiss()
                showScopeDialog(activity, selectedMode, applyApp, onApplied)
            }
            .setNeutralButton(AppLang.t("حذف پس‌زمینه", "Remove background")) { _, _ ->
                clear(activity)
                onApplied()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    private fun showScopeDialog(
        activity: Activity,
        selectedMode: Mode,
        currentApplyApp: Boolean,
        onApplied: () -> Unit
    ) {
        var applyApp = currentApplyApp

        val check = android.widget.CheckBox(activity).apply {
            text = AppLang.t("اعمال تصویر به کل اپلیکیشن (منوها و صفحات)", "Apply the image to the whole app (menus and pages)")
            isChecked = applyApp
        }

        androidx.appcompat.app.AlertDialog.Builder(activity)
            .setTitle(AppLang.t("محل اعمال تصویر", "Where to apply the image"))
            .setView(check)
            .setMessage(
                AppLang.t("تصویر فقط برای نمایش است و در هیچ خروجی PDF، عکس یا فیلم قرار نمی‌گیرد.", "The image is only for display and isn't put in any PDF, photo or video output.")
            )
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                applyApp = check.isChecked
                setMode(activity, selectedMode)
                setApplyToWholeApp(activity, applyApp)
                onApplied()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    // آخرین عکس پردازش‌شده؛ تا هر بار باز شدن صفحه دوباره از فایل خوانده و محو/رنگی نشود
    private var cachedImageKey: String? = null
    private var cachedImage: Bitmap? = null

    private fun createDrawable(context: Context): Drawable? {
        val mode = mode(context)
        // فقط عکس کاربر کش می‌شود (طرح‌های آماده به تنظیمات دیگری هم وابسته‌اند)
        val key = ThemeManager.backgroundPath(context)?.let { File(it) }?.takeIf { it.exists() }
            ?.let { "${it.path}|${it.lastModified()}|${it.length()}|$mode" }
        val cached = cachedImage.takeIf { key != null && key == cachedImageKey }

        val transformed = cached ?: run {
            val bitmap = loadBackgroundBitmap(context) ?: return null
            when (mode) {
                Mode.ORIGINAL -> bitmap
                Mode.BLURRED -> boxBlur(bitmap, 6)
                Mode.FADED -> fade(bitmap, 0.48f)
                Mode.DARK -> tint(bitmap, 0x66000000)
                Mode.LIGHT -> tint(bitmap, 0x66FFFFFF)
                Mode.GRAYSCALE -> grayscale(bitmap)
            }
        }
        cachedImageKey = key
        cachedImage = if (key != null) transformed else null

        return BitmapDrawable(context.resources, transformed).apply {
            gravity = Gravity.FILL
        }
    }

    private fun loadBackgroundBitmap(context: Context): Bitmap? {
        // اولویت با عکس انتخابی کاربر است
        ThemeManager.backgroundPath(context)?.let { path ->
            val file = File(path)
            if (file.exists()) return decodeBitmap(file)
        }
        // در غیر این صورت طرح آماده (همیشه از لیست فعلی presets)
        val presetId = ThemeManager.backgroundPresetId(context) ?: return null
        if (FreeDesignBackgroundPresets.all.none { it.id == presetId }) {
            // طرح حذف‌شده از لیست؛ پاک‌سازی
            ThemeManager.setBackgroundPresetId(context, null)
            return null
        }
        val dm = context.resources.displayMetrics
        val w = (dm.widthPixels.coerceAtMost(900)).coerceAtLeast(320)
        val h = (dm.heightPixels.coerceAtMost(1600)).coerceAtLeast(480)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        if (!FreeDesignBackgroundPresets.draw(canvas, w, h, presetId, 255)) {
            bmp.recycle()
            return null
        }
        return bmp
    }

    private fun decodeBitmap(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val maxDimension = 900
        var sample = 1
        while (
            bounds.outWidth / sample > maxDimension ||
            bounds.outHeight / sample > maxDimension
        ) {
            sample *= 2
        }

        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        )
    }

    private fun fade(source: Bitmap, alpha: Float): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.alpha = (255 * alpha).toInt()
        }
        canvas.drawColor(0xFFFFFFFF.toInt(), PorterDuff.Mode.SRC_OVER)
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun tint(source: Bitmap, color: Int): Bitmap {
        val out = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_OVER)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    private fun grayscale(source: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(
            source.width,
            source.height,
            Bitmap.Config.ARGB_8888
        )
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        canvas.drawBitmap(source, 0f, 0f, paint)
        return out
    }

    /**
     * Blur تقریبی و سبک، بدون وابستگی به RenderScript؛ برای نسخه‌های قدیمی
     * اندروید هم کار می‌کند.
     */
    private fun boxBlur(source: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 12)
        val width = source.width
        val height = source.height
        val input = IntArray(width * height)
        val output = IntArray(width * height)
        source.getPixels(input, 0, width, 0, 0, width, height)

        // افقی
        val temp = IntArray(width * height)
        for (y in 0 until height) {
            var a = 0
            var rr = 0
            var gg = 0
            var bb = 0
            val window = 2 * r + 1
            for (i in -r..r) {
                val x = i.coerceIn(0, width - 1)
                val c = input[y * width + x]
                a += c ushr 24
                rr += (c shr 16) and 255
                gg += (c shr 8) and 255
                bb += c and 255
            }
            for (x in 0 until width) {
                temp[y * width + x] =
                    ((a / window) shl 24) or
                    ((rr / window) shl 16) or
                    ((gg / window) shl 8) or
                    (bb / window)
                val removeX = (x - r).coerceIn(0, width - 1)
                val addX = (x + r + 1).coerceIn(0, width - 1)
                val rem = input[y * width + removeX]
                val add = input[y * width + addX]
                a += (add ushr 24) - (rem ushr 24)
                rr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                gg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                bb += (add and 255) - (rem and 255)
            }
        }

        // عمودی
        for (x in 0 until width) {
            var a = 0
            var rr = 0
            var gg = 0
            var bb = 0
            val window = 2 * r + 1
            for (i in -r..r) {
                val y = i.coerceIn(0, height - 1)
                val c = temp[y * width + x]
                a += c ushr 24
                rr += (c shr 16) and 255
                gg += (c shr 8) and 255
                bb += c and 255
            }
            for (y in 0 until height) {
                output[y * width + x] =
                    ((a / window) shl 24) or
                    ((rr / window) shl 16) or
                    ((gg / window) shl 8) or
                    (bb / window)
                val removeY = (y - r).coerceIn(0, height - 1)
                val addY = (y + r + 1).coerceIn(0, height - 1)
                val rem = temp[removeY * width + x]
                val add = temp[addY * width + x]
                a += (add ushr 24) - (rem ushr 24)
                rr += ((add shr 16) and 255) - ((rem shr 16) and 255)
                gg += ((add shr 8) and 255) - ((rem shr 8) and 255)
                bb += (add and 255) - (rem and 255)
            }
        }

        return Bitmap.createBitmap(output, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun cloneDrawable(drawable: Drawable): Drawable =
        drawable.constantState?.newDrawable()?.mutate() ?: drawable

    private fun findOverlay(root: ViewGroup): ImageView? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is ImageView && child.tag == OVERLAY_TAG) return child
        }
        return null
    }

    /**
     * توسط ThemeManager برای همهٔ Activityهای برنامه ثبت می‌شود.
     * این باعث می‌شود گزینهٔ «کل اپلیکیشن» حتی در صفحاتی که بعداً باز می‌شوند
     * نیز نمایش داده شود. همین ثبت، جلوهٔ زندهٔ پس‌زمینهٔ بوم طراحی آزاد را هم راه می‌اندازد.
     */
    fun ensureLifecycle(context: Context) {
        registerLifecycle(context)
    }

    private fun registerLifecycle(context: Context) {
        if (lifecycleRegistered) return
        lifecycleRegistered = true

        (context.applicationContext as? Application)
            ?.registerActivityLifecycleCallbacks(
                object : Application.ActivityLifecycleCallbacks {
                    override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) {
                        if (isApplyToWholeApp(activity)) {
                            activity.window.decorView.post {
                                applyWholeApp(activity)
                            }
                        }
                    }

                    override fun onActivityResumed(activity: Activity) {
                        if (isApplyToWholeApp(activity)) applyWholeApp(activity)
                        FreeDesignBackgroundFxTicker.onResume(activity)
                    }

                    override fun onActivityPaused(activity: Activity) {
                        FreeDesignBackgroundFxTicker.onPause(activity)
                    }

                    override fun onActivityDestroyed(activity: Activity) {
                        clearAppOverlay(activity)
                    }

                    override fun onActivityStarted(activity: Activity) = Unit
                    override fun onActivityStopped(activity: Activity) = Unit
                    override fun onActivitySaveInstanceState(activity: Activity, outState: android.os.Bundle) = Unit
                }
            )
    }
}
