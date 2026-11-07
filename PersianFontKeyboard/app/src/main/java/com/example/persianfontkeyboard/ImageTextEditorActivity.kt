package com.example.persianfontkeyboard

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.Matrix
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.max
import kotlin.math.min

/**
 * استودیوی ویرایش عکس و نوشتن روی عکس.
 *
 *  - چند لایهٔ متن و تصویر (استیکر/لوگو/ایموجی)، جابه‌جایی با یک انگشت، بزرگ‌کردن و چرخاندن با دو انگشت.
 *  - استایل کامل متن: فونت، اندازه، رنگ، ضخیم/کج، حاشیه، سایه، جعبهٔ پس‌زمینه، شفافیت، چرخش، تراز و فاصلهٔ حروف.
 *  - ۴۳ فیلتر رنگی (همه با ماتریس درست)، تنظیم روشنایی/کنتراست/اشباع/گرمی، افکت‌های ویژه
 *    (محو، پیکسلی، درخشش، وینیت، دانهٔ فیلم)، برش با نسبت‌های آماده، چرخش و آینه.
 *  - Undo / Redo، قالب‌های آماده، استیکر شفاف ۵۱۲×۵۱۲ (WebP)، خروجی PNG یا JPG و ذخیره در گالری.
 * فونت‌های این صفحه همان لیست «افزودن و انتخاب فونت» است و فونت کل برنامه را عوض نمی‌کند.
 */
class ImageTextEditorActivity : AppCompatActivity() {

    private lateinit var overlay: ImageOverlayView
    private lateinit var undoBtn: ImageButton
    private lateinit var redoBtn: ImageButton
    private lateinit var quickBar: LinearLayout
    private lateinit var quickSize: SeekBar
    private lateinit var quickInfo: TextView

    // چیدمان پویای عمودی/افقی و دیالوگ‌های «زندهٔ» باز (برای تغییر اندازه با چرخش)
    private var splitController: LandscapeSplitController? = null
    private var liveDialog: AlertDialog? = null

    private var baseOriginal: Bitmap? = null
    private var baseKind = NO_BASE
    private var rot90 = 0
    private var flipH = false
    private var flipV = false
    private var cropIndex = 0

    private var defaultFontFile: String? = null
    private var filterId = "none"
    private var brightness = 0
    private var contrast = 100
    private var saturation = 100
    private var warmth = 0
    private var fxBlur = 0
    private var fxPixel = 0
    private var fxGlow = 0
    private var fxVignette = 0
    private var fxGrain = 0
    private var syncing = false
    /** آخرین افکت انتخاب‌شده؛ متن‌های تازه هم با همین افکت ساخته می‌شوند. */
    private var lastTextFx = SubtitleEffect.NONE

    companion object {
        private const val NO_BASE = -1
        private const val STICKER_MODE = -2
        private const val STICKER_SIZE = 512
        private const val MAX_DIM = 2560
        private val CROPS = listOf("اصلی (بدون برش)", "۱:۱ مربع", "۴:۵ پست اینستاگرام", "۳:۴", "۹:۱۶ استوری/ریلز", "۱۶:۹ افقی", "۲:۳", "۳:۲")
        private val CROP_RATIOS = floatArrayOf(0f, 1f, 4f / 5f, 3f / 4f, 9f / 16f, 16f / 9f, 2f / 3f, 3f / 2f)
        private val EMOJIS = listOf(
            "😀", "😍", "🥰", "😎", "🤩", "😂", "🥳", "😇", "🤗", "😴", "😢", "😡",
            "🙏", "👍", "👏", "💪", "❤️", "💛", "💚", "💙", "💜", "🧡", "🖤", "💔",
            "💯", "🔥", "✨", "⭐", "🌟", "🌙", "☀️", "🌈", "🌸", "🌹", "🌺", "🍀",
            "🎉", "🎁", "🎂", "🎈", "🎵", "🎶", "☕", "🍕", "🍉", "🍓", "🦋", "🐱",
            "🐶", "🌍", "✈️", "🏆", "👑", "💎", "📌", "✅", "❌", "⚡", "☁️", "🕌"
        )
        private val QUICK_COLORS = listOf(
            Color.WHITE, Color.BLACK, Color.parseColor("#E53935"), Color.parseColor("#D4AF37"),
            Color.parseColor("#1565C0"), Color.parseColor("#2E7D32"), Color.parseColor("#FF9800"), Color.parseColor("#E91E63")
        )
    }

    private val pickImageLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadPhoto(uri)
        else if (!overlay.hasImage()) finish()
    }
    private val pickLayerImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) addImageLayerFrom(uri)
    }

    // ---------------------------------------------------------------------------------
    // ساخت صفحه
    // ---------------------------------------------------------------------------------

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        defaultFontFile = FontManager.getSelectedDesignFontFile(this)
        TextEffectCatalog.sync(this) // فهرست افکت‌ها خودکار با فهرست مرکزی هماهنگ می‌شود
        buildUi()
        syncQuickBar()
        if (savedInstanceState == null) pickImageLauncher.launch("image/*")
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun attrColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(attrColor(R.attr.appBackground, Color.WHITE))
        }
        // نوار بالا
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            setBackgroundColor(attrColor(R.attr.appToolbar, Color.DKGRAY))
        }
        val barText = attrColor(R.attr.appToolbarText, Color.WHITE)
        fun iconButton(res: Int, desc: String, action: () -> Unit): ImageButton {
            val b = ImageButton(this).apply {
                setImageResource(res)
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = desc
                setOnClickListener { action() }
            }
            bar.addView(b, LinearLayout.LayoutParams(dp(40), dp(40)))
            return b
        }
        iconButton(android.R.drawable.ic_menu_close_clear_cancel, "بازگشت") { finish() }
        bar.addView(TextView(this).apply {
            text = "استودیوی ویرایش عکس"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(barText)
            setPadding(dp(6), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBtn = iconButton(android.R.drawable.ic_menu_revert, "واگرد") { overlay.undo(); refreshUndo() }
        redoBtn = iconButton(android.R.drawable.ic_media_ff, "جلو") { overlay.redo(); refreshUndo() }
        iconButton(android.R.drawable.ic_menu_gallery, "عکس‌های ساخته‌شده") { startActivity(Intent(this, ImageStudioLibraryActivity::class.java)) }
        bar.addView(Button(this).apply {
            text = "ذخیره"
            textSize = 12f
            setOnClickListener { saveImage() }
        })
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        overlay = ImageOverlayView(this)
        overlay.onSelectionChanged = { syncQuickBar() }
        overlay.onLayersChanged = { refreshUndo(); syncQuickBar() }
        outer.addView(overlay, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // نوار ابزار سریع لایهٔ انتخاب‌شده
        quickBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(4), dp(8), dp(2))
            setBackgroundColor(attrColor(R.attr.appSurface, Color.LTGRAY))
        }
        quickInfo = TextView(this).apply {
            textSize = 12f
            setTextColor(attrColor(R.attr.appSecondaryText, Color.GRAY))
            text = "برای ویرایش، روی یک متن یا تصویر در عکس بزنید"
        }
        quickBar.addView(quickInfo)
        val sizeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sizeRow.addView(TextView(this).apply { text = "اندازه"; textSize = 12f; setTextColor(attrColor(R.attr.appText, Color.BLACK)) })
        quickSize = SeekBar(this).apply { max = 150 }
        quickSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (syncing || !fromUser) return
                when (val l = overlay.selectedLayer()) {
                    is ImageOverlayView.TextLayer -> l.sizeSp = max(8, p).toFloat().coerceAtMost(150f)
                    is ImageOverlayView.ImageLayer -> l.widthFrac = max(3, p) / 100f
                    else -> {}
                }
                overlay.touch()
            }
            override fun onStartTrackingTouch(s: SeekBar?) { overlay.pushUndo() }
            override fun onStopTrackingTouch(s: SeekBar?) { refreshUndo() }
        })
        sizeRow.addView(quickSize, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quickBar.addView(sizeRow)
        val colorRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        QUICK_COLORS.forEach { c ->
            val sw = View(this).apply {
                background = GradientDrawable().apply { setColor(c); setStroke(2, Color.GRAY); cornerRadius = dp(6).toFloat() }
                setOnClickListener {
                    val t = this@ImageTextEditorActivity.overlay.selectedText() ?: return@setOnClickListener
                    this@ImageTextEditorActivity.overlay.pushUndo(); t.color = c; this@ImageTextEditorActivity.overlay.touch(); refreshUndo()
                }
            }
            colorRow.addView(sw, LinearLayout.LayoutParams(dp(28), dp(28)).apply { setMargins(dp(3), dp(2), dp(3), dp(2)) })
        }
        colorRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        colorRow.addView(Button(this).apply { text = "افکت"; textSize = 11f; minWidth = 0; minimumWidth = 0; setOnClickListener { showTextEffectDialog() } })
        colorRow.addView(Button(this).apply { text = "کپی"; textSize = 11f; minWidth = 0; minimumWidth = 0; setOnClickListener { this@ImageTextEditorActivity.overlay.duplicateSelected() } })
        colorRow.addView(Button(this).apply { text = "حذف"; textSize = 11f; minWidth = 0; minimumWidth = 0; setOnClickListener { this@ImageTextEditorActivity.overlay.removeSelected() } })
        quickBar.addView(colorRow)
        outer.addView(quickBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ردیف ابزارها (افقی و اسکرول‌شونده)
        val tools = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(2), dp(4), dp(2)) }
        fun tool(text: String, action: () -> Unit) {
            tools.addView(Button(this).apply {
                this.text = text
                textSize = 12f
                setOnClickListener { action() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        tool("عکس جدید") { pickImageLauncher.launch("image/*") }
        tool("متن +") { addTextLayer() }
        tool("ویرایش متن") { editSelectedText() }
        tool("استایل متن") { showTextStyleDialog() }
        tool("افزودن افکت") { showTextEffectDialog() }
        tool("فونت") { chooseFont() }
        tool("ایموجی") { showEmojiDialog() }
        tool("تصویر/لوگو +") { pickLayerImage.launch("image/*") }
        tool("لایه‌ها") { showLayersDialog() }
        tool("فیلتر رنگ") { showFilterDialog() }
        tool("تنظیم رنگ") { showAdjustDialog() }
        tool("افکت ویژه") { showEffectsDialog() }
        tool("برش و چرخش") { showCropDialog() }
        tool("قالب آماده") { showTemplatePicker() }
        tool("استیکر شفاف") { startTransparentSticker() }
        val toolScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tools) }
        outer.addView(toolScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // در حالت افقی عکس کنار نوار ابزار سریع می‌نشیند تا عکس به یک نوار باریک تبدیل نشود
        splitController = LandscapeSplitController(outer, overlay, listOf(quickBar), 0.38f).also { it.sync() }
        setContentView(outer)
        MainMenuApply.attach(this, MenuTarget.WRITE_ON_IMAGE)
        refreshUndo()
    }

    private fun refreshUndo() {
        if (!::undoBtn.isInitialized) return
        undoBtn.alpha = if (overlay.canUndo()) 1f else 0.35f
        redoBtn.alpha = if (overlay.canRedo()) 1f else 0.35f
    }

    private fun syncQuickBar() {
        if (!::quickBar.isInitialized) return
        syncing = true
        when (val l = overlay.selectedLayer()) {
            is ImageOverlayView.TextLayer -> {
                quickInfo.text = "متن: " + l.text.replace("\n", " ").take(28)
                quickSize.progress = l.sizeSp.toInt().coerceIn(0, 150)
            }
            is ImageOverlayView.ImageLayer -> {
                quickInfo.text = "تصویر/استیکر"
                quickSize.progress = (l.widthFrac * 100).toInt().coerceIn(0, 150)
            }
            else -> quickInfo.text = "برای ویرایش، روی یک متن یا تصویر در عکس بزنید (با دو انگشت بزرگ و بچرخانید)"
        }
        syncing = false
    }

    // ---------------------------------------------------------------------------------
    // بارگذاری عکس
    // ---------------------------------------------------------------------------------

    private fun loadPhoto(uri: Uri) {
        val bmp = loadScaledBitmap(uri)
        if (bmp == null) { toast("بارگذاری عکس ناموفق بود"); if (!overlay.hasImage()) finish(); return }
        baseKind = NO_BASE
        overlay.setShowChecker(false)
        baseOriginal = bmp
        rot90 = 0; flipH = false; flipV = false; cropIndex = 0
        rebuildSource()
    }

    /** برای جلوگیری از کمبود حافظه، عکس در اندازهٔ معقول (حداکثر ۲۵۶۰ پیکسل) خوانده می‌شود. */
    private fun loadScaledBitmap(uri: Uri): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / sample > MAX_DIM || bounds.outHeight / sample > MAX_DIM) sample *= 2
            var decoded: Bitmap? = null
            var tries = 0
            while (decoded == null && tries < 3) {
                try {
                    val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
                    decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                } catch (_: OutOfMemoryError) {
                    sample *= 2
                }
                tries++
            }
            if (decoded == null) null else normalizeExifOrientation(uri, decoded)
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeExifOrientation(uri: Uri, bitmap: Bitmap): Bitmap {
        val orientation = try {
            contentResolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        return try {
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated !== bitmap) bitmap.recycle()
            rotated
        } catch (_: OutOfMemoryError) {
            bitmap
        }
    }

    /** از عکس اصلی + چرخش/آینه/برش، عکس نمایشی را می‌سازد. لایه‌ها دست نمی‌خورند. */
    private fun rebuildSource() {
        val orig = baseOriginal ?: return
        try {
            var cur = orig
            if (rot90 != 0 || flipH || flipV) {
                val m = Matrix()
                if (flipH) m.postScale(-1f, 1f)
                if (flipV) m.postScale(1f, -1f)
                if (rot90 != 0) m.postRotate(rot90 * 90f)
                cur = Bitmap.createBitmap(cur, 0, 0, cur.width, cur.height, m, true)
            }
            val ratio = CROP_RATIOS[cropIndex.coerceIn(0, CROP_RATIOS.size - 1)]
            if (ratio > 0f) {
                val w = cur.width
                val h = cur.height
                var cw = w
                var ch = (w / ratio).toInt()
                if (ch > h) { ch = h; cw = (h * ratio).toInt() }
                cw = cw.coerceIn(1, w); ch = ch.coerceIn(1, h)
                val x = (w - cw) / 2
                val y = (h - ch) / 2
                val cropped = Bitmap.createBitmap(cur, x, y, cw, ch)
                cur = cropped
            }
            overlay.setImage(cur)
        } catch (_: OutOfMemoryError) {
            toast("حافظه کافی نیست؛ عکس کوچک‌تری انتخاب کنید")
        }
    }

    // ---------------------------------------------------------------------------------
    // لایه‌های متن و تصویر
    // ---------------------------------------------------------------------------------

    private fun newTextLayer(text: String): ImageOverlayView.TextLayer {
        val t = ImageOverlayView.TextLayer(text)
        t.fontFile = defaultFontFile
        t.typeface = FontManager.createTypeface(this, defaultFontFile)
        t.color = if (baseKind == STICKER_MODE) Color.BLACK else Color.WHITE
        t.fx = lastTextFx
        return t
    }

    private fun addTextLayer() {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        showTextInputDialog("") { text ->
            if (text.isNotBlank()) overlay.addLayer(newTextLayer(text))
        }
    }

    private fun editSelectedText() {
        val t = overlay.selectedText()
        if (t == null) { toast("ابتدا روی یک متن در عکس بزنید"); return }
        showTextInputDialog(t.text) { text ->
            if (text.isNotBlank()) {
                overlay.pushUndo()
                t.text = text
                overlay.touch()
                refreshUndo()
                syncQuickBar()
            }
        }
    }

    private fun addImageLayerFrom(uri: Uri) {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        val bmp = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var s = 1
            while (bounds.outWidth / s > 1024 || bounds.outHeight / s > 1024) s *= 2
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
        } catch (_: Throwable) {
            null
        }
        if (bmp == null) { toast("بارگذاری تصویر ناموفق بود"); return }
        overlay.addLayer(ImageOverlayView.ImageLayer(bmp))
    }

    private fun chooseFont() {
        FontManager.showFontPickerDialog(this) { chosen ->
            defaultFontFile = chosen
            val tf = FontManager.createTypeface(this, chosen)
            val t = overlay.selectedText()
            if (t != null) {
                overlay.pushUndo()
                t.fontFile = chosen
                t.typeface = tf
                overlay.touch()
                refreshUndo()
            }
            // اگر فونت حذف شده باشد، لایه‌هایی که از آن استفاده می‌کردند به فونت جایگزین می‌روند
            overlay.layers.forEach { l ->
                if (l is ImageOverlayView.TextLayer) {
                    val f = l.fontFile
                    if (f != null && f != chosen && !FontManager.listAvailableFonts(this).contains(f)) {
                        l.fontFile = chosen; l.typeface = tf
                    }
                }
            }
            overlay.touch()
            toast("فونت فقط برای نوشتن روی عکس و ساخت فیلم/زیرنویس اعمال می‌شود")
        }
    }

    private fun showEmojiDialog() {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        val grid = GridLayout(this).apply { columnCount = 6; setPadding(dp(8), dp(8), dp(8), dp(8)) }
        var dialog: AlertDialog? = null
        EMOJIS.forEach { e ->
            grid.addView(TextView(this).apply {
                text = e
                textSize = 28f
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(6), dp(6), dp(6))
                setOnClickListener {
                    val t = newTextLayer(e)
                    t.sizeSp = 72f
                    t.shadow = 0
                    t.fx = SubtitleEffect.NONE
                    this@ImageTextEditorActivity.overlay.addLayer(t)
                    dialog?.dismiss()
                }
            })
        }
        dialog = AlertDialog.Builder(this).setTitle("ایموجی و نماد")
            .setView(ScrollView(this).apply { addView(grid) })
            .setNegativeButton("بستن", null).show()
    }

    private fun showLayersDialog() {
        val ls = overlay.layers
        if (ls.isEmpty()) { toast("هنوز لایه‌ای نیست؛ با «متن +» شروع کنید"); return }
        val names = ls.mapIndexed { i, l ->
            val n = PersianDigits.toPersian((i + 1).toString())
            when (l) {
                is ImageOverlayView.TextLayer -> "$n. متن: " + l.text.replace("\n", " ").take(24)
                else -> "$n. تصویر"
            }
        }.reversed()
        AlertDialog.Builder(this).setTitle("لایه‌ها (بالاترین، اول)")
            .setItems(names.toTypedArray()) { _, which ->
                val index = ls.size - 1 - which
                overlay.select(index)
                val actions = arrayOf("انتخاب", "یک لایه به رو", "یک لایه به پایین", "کپی", "حذف")
                AlertDialog.Builder(this).setTitle(names[which]).setItems(actions) { _, a ->
                    when (a) {
                        1 -> overlay.moveSelected(1)
                        2 -> overlay.moveSelected(-1)
                        3 -> overlay.duplicateSelected()
                        4 -> overlay.removeSelected()
                    }
                }.show()
            }
            .setNeutralButton("پاک‌کردن همه") { _, _ -> overlay.clearLayers() }
            .setNegativeButton("بستن", null).show()
    }

    // ---------------------------------------------------------------------------------
    // دیالوگ‌ها: متن، استایل، رنگ
    // ---------------------------------------------------------------------------------

    private fun dialogBox(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(4))
    }

    private fun addLabel(box: LinearLayout, text: String): TextView {
        val tv = TextView(this).apply { this.text = text; textSize = 13f; setPadding(0, dp(8), 0, dp(2)) }
        box.addView(tv)
        return tv
    }

    private fun seekRow(box: LinearLayout, title: String, min: Int, max: Int, init: Int, unit: String = "", onChange: (Int) -> Unit): SeekBar {
        val l = addLabel(box, "$title: ${PersianDigits.toPersian(init.toString())}$unit")
        val sb = SeekBar(this).apply { this.max = max - min; progress = (init - min).coerceIn(0, max - min) }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + min
                l.text = "$title: ${PersianDigits.toPersian(v.toString())}$unit"
                onChange(v)
            }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(sb)
        return sb
    }

    /** دیالوگ «زنده»: پایین صفحه می‌نشیند و پس‌زمینه را تیره نمی‌کند تا اثر تغییر در عکس دیده شود. */
    private fun showLiveDialog(title: String, content: View, neutral: String? = null, onNeutral: (() -> Unit)? = null, onDone: (() -> Unit)? = null) {
        val b = AlertDialog.Builder(this).setTitle(title)
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("تمام") { _, _ -> onDone?.invoke() }
        if (neutral != null) b.setNeutralButton(neutral) { _, _ -> onNeutral?.invoke() }
        val d = b.create()
        d.show()
        trackLiveDialog(d)
    }

    /** دیالوگ «زنده» پایین صفحه با ارتفاع نسبی؛ با چرخش دوباره اندازه می‌گیرد. */
    private fun trackLiveDialog(d: AlertDialog) {
        liveDialog = d
        d.setOnDismissListener { if (liveDialog === d) liveDialog = null }
        sizeLiveDialog(d)
    }

    private fun sizeLiveDialog(d: AlertDialog) {
        d.window?.let { w ->
            w.setGravity(Gravity.BOTTOM)
            w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            val landscape = resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            val frac = if (landscape) 0.62f else 0.46f
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * frac).toInt())
        }
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        splitController?.sync(newConfig)
        liveDialog?.takeIf { it.isShowing }?.let { sizeLiveDialog(it) }
    }

    private fun showColorDialog(title: String, current: Int, onColor: (Int) -> Unit) {
        val names = listOf(
            "سفید" to Color.WHITE, "مشکی" to Color.BLACK, "قرمز" to Color.RED, "زرد" to Color.YELLOW,
            "سبز" to Color.GREEN, "آبی روشن" to Color.CYAN, "آبی" to Color.rgb(30, 100, 255),
            "نارنجی" to Color.rgb(255, 165, 0), "صورتی" to Color.MAGENTA, "طلایی" to Color.rgb(212, 175, 55),
            "خاکستری" to Color.GRAY, "قهوه‌ای" to Color.rgb(121, 85, 72)
        )
        val input = EditText(this).apply {
            hint = "#FFFFFF"
            setSingleLine(true)
            setText("#" + Integer.toHexString(current and 0xFFFFFF).uppercase(Locale.US).padStart(6, '0'))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(10)) }
        box.addView(input)
        AlertDialog.Builder(this).setTitle(title).setView(box)
            .setItems(names.map { it.first }.toTypedArray()) { _, which -> onColor(names[which].second) }
            .setPositiveButton("اعمال کد رنگ") { _, _ ->
                try { onColor(Color.parseColor(input.text.toString().trim())) } catch (_: Exception) { toast("کد رنگ معتبر نیست") }
            }
            .setNegativeButton("انصراف", null).show()
    }

    private fun showTextStyleDialog() {
        val t = overlay.selectedText()
        if (t == null) { toast("ابتدا روی یک متن در عکس بزنید یا «متن +» را بزنید"); return }
        overlay.pushUndo()
        val box = dialogBox()
        seekRow(box, "اندازه", 8, 150, t.sizeSp.toInt()) { t.sizeSp = it.toFloat(); overlay.touch() }
        seekRow(box, "چرخش (درجه)", -180, 180, t.rotation.toInt()) { t.rotation = it.toFloat(); overlay.touch() }
        seekRow(box, "شفافیت", 10, 100, t.opacity * 100 / 255, "٪") { t.opacity = it * 255 / 100; overlay.touch() }
        seekRow(box, "ضخامت حاشیهٔ دور حروف", 0, 12, t.outlineWidth) { t.outlineWidth = it; overlay.touch() }
        seekRow(box, "سایه", 0, 12, t.shadow) { t.shadow = it; overlay.touch() }
        seekRow(box, "فاصلهٔ حروف", 0, 30, t.letterSpacing) { t.letterSpacing = it; overlay.touch() }
        val bold = CheckBox(this).apply { text = "ضخیم (Bold)"; isChecked = t.bold }
        bold.setOnCheckedChangeListener { _, on -> t.bold = on; overlay.touch() }
        box.addView(bold)
        val italic = CheckBox(this).apply { text = "کج (Italic)"; isChecked = t.italic }
        italic.setOnCheckedChangeListener { _, on -> t.italic = on; overlay.touch() }
        box.addView(italic)
        val boxCheck = CheckBox(this).apply { text = "پس‌زمینهٔ جعبه‌ای پشت متن"; isChecked = t.boxEnabled }
        boxCheck.setOnCheckedChangeListener { _, on -> t.boxEnabled = on; overlay.touch() }
        box.addView(boxCheck)
        fun paint(b: Button, c: Int) {
            b.setBackgroundColor(c)
            b.setTextColor(if (Color.red(c) + Color.green(c) + Color.blue(c) > 380) Color.BLACK else Color.WHITE)
        }
        val colorBtn = Button(this).apply { text = "رنگ متن" }
        paint(colorBtn, t.color)
        colorBtn.setOnClickListener { showColorDialog("رنگ متن", t.color) { t.color = it; paint(colorBtn, it); overlay.touch() } }
        box.addView(colorBtn)
        val outBtn = Button(this).apply { text = "رنگ حاشیه" }
        paint(outBtn, t.outlineColor)
        outBtn.setOnClickListener { showColorDialog("رنگ حاشیه", t.outlineColor) { t.outlineColor = it; paint(outBtn, it); overlay.touch() } }
        box.addView(outBtn)
        val boxBtn = Button(this).apply { text = "رنگ جعبه" }
        paint(boxBtn, Color.rgb(Color.red(t.boxColor), Color.green(t.boxColor), Color.blue(t.boxColor)))
        boxBtn.setOnClickListener {
            showColorDialog("رنگ جعبه", Color.rgb(Color.red(t.boxColor), Color.green(t.boxColor), Color.blue(t.boxColor))) { c ->
                t.boxColor = Color.argb(Color.alpha(t.boxColor), Color.red(c), Color.green(c), Color.blue(c))
                paint(boxBtn, c); overlay.touch()
            }
        }
        box.addView(boxBtn)
        seekRow(box, "شفافیت جعبه", 0, 100, Color.alpha(t.boxColor) * 100 / 255, "٪") { p ->
            t.boxColor = Color.argb(p * 255 / 100, Color.red(t.boxColor), Color.green(t.boxColor), Color.blue(t.boxColor)); overlay.touch()
        }
        addLabel(box, "تراز متن چندخطی")
        val aligns = listOf("وسط", "ابتدای خط", "انتهای خط")
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, aligns)
        sp.setSelection(t.align.coerceIn(0, 2))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { t.align = position; overlay.touch() }
        }
        box.addView(sp)
        showLiveDialog("استایل متن", box, "فونت…", { chooseFont() }) { refreshUndo(); syncQuickBar() }
    }

    /** «افزودن افکت»: فهرست افکت‌ها خودکار از فهرست مرکزی؛ روی متن انتخاب‌شده (یا همهٔ متن‌ها) اعمال می‌شود. */
    private fun showTextEffectDialog() {
        val t = overlay.selectedText()
        if (t == null) { toast("ابتدا روی یک متن در عکس بزنید یا «متن +» را بزنید"); return }
        val many = overlay.layers.count { it is ImageOverlayView.TextLayer } > 1
        TextEffectPickerDialog.show(this, t.fx, t.text, t.typeface, t.color, many) { fx, all ->
            overlay.pushUndo()
            if (all) overlay.layers.forEach { (it as? ImageOverlayView.TextLayer)?.fx = fx } else t.fx = fx
            lastTextFx = fx
            overlay.touch()
            refreshUndo()
        }
    }

    private fun showTextInputDialog(initial: String, onOk: (String) -> Unit) {
        val inputTf = overlay.selectedText()?.typeface ?: FontManager.createTypeface(this, defaultFontFile)
        val input = EditText(this).apply {
            hint = "متن مورد نظر را بنویسید..."
            setText(initial)
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP or Gravity.END
            textDirection = View.TEXT_DIRECTION_RTL
            this.typeface = inputTf
            textSize = 20f
            showSoftInputOnFocus = false
        }
        val keyboard = CustomKeyboardView(this).apply {
            setFontTypeface(inputTf)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                resources.displayMetrics.heightPixels.coerceAtMost(360).let { (it * 0.34f).toInt().coerceAtLeast(180) }
            )
        }
        val keyboardInfo = TextView(this).apply { text = "کیبورد اختصاصی اپلیکیشن"; textSize = 12f; setPadding(0, 8, 0, 8) }
        val keyboardScroll = ScrollView(this).apply { isFillViewport = true; addView(keyboard) }
        val keyboardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.VISIBLE
            addView(keyboardInfo)
            addView(keyboardScroll)
        }
        val toggleKeyboard = Button(this)
        toggleKeyboard.text = "کیبورد اپلیکیشن: روشن"
        toggleKeyboard.setOnClickListener {
            val show = keyboardContainer.visibility != View.VISIBLE
            keyboardContainer.visibility = if (show) View.VISIBLE else View.GONE
            toggleKeyboard.text = if (show) "کیبورد اپلیکیشن: روشن" else "کیبورد اپلیکیشن: خاموش"
            input.showSoftInputOnFocus = !show
            if (show) {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
                input.requestFocus()
            }
        }
        val phoneKeyboard = Button(this)
        phoneKeyboard.text = "استفاده از کیبورد گوشی"
        phoneKeyboard.setOnClickListener {
            keyboardContainer.visibility = View.GONE
            toggleKeyboard.text = "کیبورد اپلیکیشن: خاموش"
            input.showSoftInputOnFocus = true
            input.requestFocus()
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 4)
            addView(input, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(toggleKeyboard)
            addView(phoneKeyboard)
            addView(keyboardContainer, LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        keyboard.setOnTouchListener { _, _ -> false }
        val fontFile = overlay.selectedText()?.fontFile ?: defaultFontFile
        Thread {
            val scripts = try {
                val bytes = FontManager.readFontBytes(this, fontFile ?: "irani_dAbirI.ttf")
                UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(bytes))
            } catch (_: Exception) {
                emptyList()
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                keyboard.setScripts(scripts)
                keyboard.listener = object : CustomKeyboardView.KeyboardListener {
                    override fun onCharacter(text: String) {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        val left = min(start, end)
                        input.text.replace(left, max(start, end), text)
                        input.setSelection((left + text.length).coerceAtMost(input.length()))
                    }
                    override fun onBackspace() {
                        val start = input.selectionStart.coerceAtLeast(0)
                        val end = input.selectionEnd.coerceAtLeast(0)
                        if (start != end) input.text.delete(min(start, end), max(start, end))
                        else if (start > 0) {
                            // پهلوی کتابی (بخش PUA) با RLO/PDF درج می‌شود؛ هر سه نویسه با هم حذف شوند
                            val book = BookPahlavi.deleteStart(input.text, start)
                            val prev = if (book >= 0) book else Character.offsetByCodePoints(input.text, start, -1)
                            input.text.delete(prev, start)
                        }
                    }
                    override fun onEnter() { input.text.insert(input.selectionStart.coerceAtLeast(0), "\n") }
                    override fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int) {
                        keyboardInfo.text = "کیبورد اختصاصی اپلیکیشن — خط: $scriptName (${scriptIndex + 1}/$totalScripts)"
                    }
                }
            }
        }.start()

        val dialog = AlertDialog.Builder(this)
            .setTitle("متن روی عکس")
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("تایید") { _, _ -> onOk(input.text.toString()) }
            .setNegativeButton("انصراف", null)
            .create()
        dialog.show()
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.94f).toInt(), (resources.displayMetrics.heightPixels * 0.84f).toInt())
    }

    // ---------------------------------------------------------------------------------
    // فیلتر، رنگ، افکت، برش
    // ---------------------------------------------------------------------------------

    private fun applyFilter() { overlay.setFilter(PhotoFilters.byId(filterId).toMatrix().takeIf { filterId != "none" }) }

    private fun applyAdjust() {
        val neutral = brightness == 0 && contrast == 100 && saturation == 100 && warmth == 0
        overlay.setAdjustments(if (neutral) null else PhotoFilters.adjustments(brightness, contrast, saturation, warmth))
    }

    private fun showFilterDialog() {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        val all = PhotoFilters.all
        val current = all.indexOfFirst { it.id == filterId }.coerceAtLeast(0)
        val d = AlertDialog.Builder(this).setTitle("فیلتر رنگ (${PersianDigits.toPersian(all.size.toString())} حالت)")
            .setSingleChoiceItems(all.map { it.title }.toTypedArray(), current) { _, which ->
                filterId = all[which].id
                applyFilter()
            }
            .setPositiveButton("تمام", null)
            .create()
        d.show()
        trackLiveDialog(d)
    }

    private fun showAdjustDialog() {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        val box = dialogBox()
        seekRow(box, "روشنایی", -100, 100, brightness) { brightness = it; applyAdjust() }
        seekRow(box, "کنتراست", 30, 220, contrast, "٪") { contrast = it; applyAdjust() }
        seekRow(box, "اشباع رنگ", 0, 300, saturation, "٪") { saturation = it; applyAdjust() }
        seekRow(box, "گرمی رنگ (سرد ↔ گرم)", -100, 100, warmth) { warmth = it; applyAdjust() }
        showLiveDialog("تنظیم رنگ", box, "بازنشانی", {
            brightness = 0; contrast = 100; saturation = 100; warmth = 0; applyAdjust()
        })
    }

    private fun showEffectsDialog() {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        val box = dialogBox()
        fun push() = overlay.setEffects(fxBlur, fxPixel, fxGlow, fxVignette, fxGrain)
        seekRow(box, "محو (Blur)", 0, 100, fxBlur) { fxBlur = it; push() }
        seekRow(box, "پیکسلی (Mosaic)", 0, 100, fxPixel) { fxPixel = it; push() }
        seekRow(box, "درخشش (Glow)", 0, 100, fxGlow) { fxGlow = it; push() }
        seekRow(box, "حاشیهٔ تیره (Vignette)", 0, 100, fxVignette) { fxVignette = it; push() }
        seekRow(box, "دانهٔ فیلم (Grain)", 0, 100, fxGrain) { fxGrain = it; push() }
        showLiveDialog("افکت‌های ویژه", box, "بازنشانی", {
            fxBlur = 0; fxPixel = 0; fxGlow = 0; fxVignette = 0; fxGrain = 0; push()
        })
    }

    private fun showCropDialog() {
        if (baseOriginal == null) { toast("ابتدا یک عکس انتخاب کنید"); return }
        if (baseKind != NO_BASE) { toast("برش و چرخش فقط برای عکس‌های انتخابی است، نه قالب و استیکر"); return }
        val actions = CROPS + listOf("چرخش ۹۰ درجه به راست", "چرخش ۹۰ درجه به چپ", "آینهٔ افقی", "آینهٔ عمودی", "بازنشانی چرخش و آینه")
        AlertDialog.Builder(this).setTitle("برش و چرخش")
            .setSingleChoiceItems(actions.toTypedArray(), cropIndex) { d, which ->
                when {
                    which < CROPS.size -> cropIndex = which
                    which == CROPS.size -> rot90 = (rot90 + 1) % 4
                    which == CROPS.size + 1 -> rot90 = (rot90 + 3) % 4
                    which == CROPS.size + 2 -> flipH = !flipH
                    which == CROPS.size + 3 -> flipV = !flipV
                    else -> { rot90 = 0; flipH = false; flipV = false }
                }
                rebuildSource()
                d.dismiss()
            }
            .setNegativeButton("بستن", null).show()
    }

    // ---------------------------------------------------------------------------------
    // قالب‌ها و استیکر شفاف
    // ---------------------------------------------------------------------------------

    private fun showTemplatePicker() {
        val templates = ImageTemplates.all
        AlertDialog.Builder(this).setTitle("قالب آماده")
            .setItems(templates.map { it.title }.toTypedArray()) { _, which -> applyTemplate(which) }
            .setNegativeButton("انصراف", null).show()
    }

    private fun applyTemplate(index: Int) {
        val template = ImageTemplates.all.getOrNull(index) ?: return
        baseKind = index
        overlay.setShowChecker(false)
        baseOriginal = ImageTemplates.render(template)
        rot90 = 0; flipH = false; flipV = false; cropIndex = 0
        rebuildSource()
        overlay.clearLayers()
        val t = newTextLayer(template.defaultText)
        t.color = template.textColor
        t.sizeSp = template.textSizeSp.toFloat()
        t.y = template.textRelY
        t.shadow = 3
        overlay.addLayer(t)
    }

    private fun startTransparentSticker() {
        baseKind = STICKER_MODE
        overlay.setShowChecker(true)
        baseOriginal = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888)
        rot90 = 0; flipH = false; flipV = false; cropIndex = 0
        rebuildSource()
        overlay.clearLayers()
        val t = newTextLayer("متن شما")
        t.color = Color.BLACK
        t.shadow = 0
        overlay.addLayer(t)
        toast("بوم شفاف ۵۱۲×۵۱۲؛ خروجی استیکر WebP با پس‌زمینهٔ شفاف ذخیره می‌شود")
    }

    // ---------------------------------------------------------------------------------
    // ذخیره
    // ---------------------------------------------------------------------------------

    private fun saveImage() {
        if (!overlay.hasImage()) { toast("ابتدا یک عکس انتخاب کنید"); return }
        overlay.select(-1)
        val motion = overlay.hasMotionText()
        if (baseKind == STICKER_MODE) {
            if (!motion) { doSave(0); return }
            AlertDialog.Builder(this).setTitle("قالب ذخیره")
                .setItems(arrayOf("استیکر ثابت (WebP)", "استیکر متحرک (WebP)")) { _, which ->
                    if (which == 0) doSave(0) else saveAnimated(FreeDesignExporter.AnimFormat.STICKER)
                }
                .setNegativeButton("انصراف", null).show()
            return
        }
        val items = if (motion)
            arrayOf("PNG (بدون افت کیفیت)", "JPG (حجم کمتر)", "گیف متحرک (GIF)", "فیلم MP4", "WebP متحرک")
        else arrayOf("PNG (بدون افت کیفیت)", "JPG (حجم کمتر)")
        AlertDialog.Builder(this).setTitle("قالب ذخیره")
            .setItems(items) { _, which ->
                when (which) {
                    0, 1 -> doSave(which)
                    2 -> saveAnimated(FreeDesignExporter.AnimFormat.GIF)
                    3 -> saveAnimated(FreeDesignExporter.AnimFormat.MP4)
                    else -> saveAnimated(FreeDesignExporter.AnimFormat.WEBP)
                }
            }
            .setNegativeButton("انصراف", null).show()
    }

    /** خروجی متحرک: فریم‌ها روی نخ اصلی ساخته می‌شوند (یکی‌یکی)، کدگذاری در پس‌زمینه. */
    private fun saveAnimated(kind: FreeDesignExporter.AnimFormat) {
        val duration = overlay.motionDurationMs().coerceAtLeast(1200L)
        val fps = 12
        val count = (duration / 1000f * fps).toInt().coerceIn(8, 60)
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val maxSide = if (sticker) STICKER_SIZE else 640
        val dialog = AlertDialog.Builder(this).setMessage("در حال ساخت فایل متحرک…").setCancelable(false).show()
        val handler = Handler(Looper.getMainLooper())
        val frames = ArrayList<Bitmap>(count)
        val wasLive = overlay.liveTextFx
        overlay.liveTextFx = false

        fun finishWithError(msg: String) {
            overlay.liveTextFx = wasLive
            overlay.invalidate()
            frames.forEach { if (!it.isRecycled) it.recycle() }
            dialog.dismiss()
            toast(msg)
        }

        fun encode() {
            thread {
                try {
                    val use = if (sticker) FreeDesignExporter.stickerFrames(frames) else frames
                    val dir = getExternalFilesDir(null) ?: filesDir
                    if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("پوشهٔ ذخیره‌سازی ساخته نشد")
                    val ext = when (kind) {
                        FreeDesignExporter.AnimFormat.MP4 -> "mp4"
                        FreeDesignExporter.AnimFormat.GIF -> "gif"
                        else -> "webp"
                    }
                    val mime = when (kind) {
                        FreeDesignExporter.AnimFormat.MP4 -> "video/mp4"
                        FreeDesignExporter.AnimFormat.GIF -> "image/gif"
                        else -> "image/webp"
                    }
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                    val file = File(dir, "image_text_anim_$stamp.$ext")
                    if (kind == FreeDesignExporter.AnimFormat.GIF) {
                        try {
                            FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, fps, file, kind)
                        } catch (_: Exception) {
                            FreeDesignExporter.saveAnimatedGif(use, fps, file)
                        }
                    } else {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, fps, file, kind)
                    }
                    if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
                    runOnUiThread {
                        overlay.liveTextFx = wasLive
                        overlay.invalidate()
                        frames.forEach { if (!it.isRecycled) it.recycle() }
                        dialog.dismiss()
                        showSavedDialog(file, mime, sticker)
                    }
                } catch (e: OutOfMemoryError) {
                    runOnUiThread { finishWithError("حافظه کافی نیست؛ متن یا عکس ساده‌تر را امتحان کنید") }
                } catch (e: Exception) {
                    runOnUiThread { finishWithError("ساخت فایل ناموفق بود: ${e.message}") }
                }
            }
        }

        fun step(i: Int) {
            if (i >= count) {
                // چند فریمِ پایانی برای مکثِ حالت نهایی
                frames.lastOrNull()?.let { last -> repeat(fps / 2) { frames.add(last) } }
                encode()
                return
            }
            val t = if (count == 1) duration else i * duration / (count - 1)
            val bmp = try { overlay.renderFrame(t, maxSide) } catch (_: OutOfMemoryError) { null }
            if (bmp == null) { finishWithError("حافظه کافی نیست"); return }
            frames.add(bmp)
            handler.post { step(i + 1) }
        }
        handler.post { step(0) }
    }

    private fun doSave(format: Int) {
        val finalBitmap = try { overlay.renderFinalBitmap() } catch (_: OutOfMemoryError) { null }
        if (finalBitmap == null) { toast("ساخت تصویر نهایی ممکن نشد (حافظه کم است)"); return }
        try {
            val isSticker = baseKind == STICKER_MODE
            val file: File
            val mime: String
            if (isSticker) {
                // StickerUtils روی همهٔ نسخه‌های اندروید درست کار می‌کند (WEBP_LOSSLESS فقط از اندروید ۱۱ هست)
                file = StickerUtils.saveSticker(this, finalBitmap)
                mime = StickerUtils.MIME
            } else {
                val dir = getExternalFilesDir(null) ?: filesDir
                if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException("پوشهٔ ذخیره‌سازی ساخته نشد")
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                val png = format == 0
                val ext = if (png) "png" else "jpg"
                mime = if (png) "image/png" else "image/jpeg"
                var f = File(dir, "image_text_$stamp.$ext")
                var counter = 1
                while (f.exists()) { f = File(dir, "image_text_${stamp}_$counter.$ext"); counter++ }
                val toWrite = if (png) finalBitmap else flattenOnWhite(finalBitmap)
                FileOutputStream(f).use { out ->
                    val ok = if (png) toWrite.compress(Bitmap.CompressFormat.PNG, 100, out) else toWrite.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    if (!ok) throw IllegalStateException("تبدیل فایل ناموفق بود")
                }
                file = f
            }
            showSavedDialog(file, mime, isSticker)
        } catch (e: Exception) {
            toast("خطا در ذخیرهٔ فایل: ${e.message}")
        }
    }

    /** JPG شفافیت ندارد؛ پس‌زمینهٔ شفاف روی سفید گذاشته می‌شود. */
    private fun flattenOnWhite(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return out
    }

    private fun showSavedDialog(file: File, mime: String, isSticker: Boolean) {
        val baseItems = if (isSticker) arrayOf("ارسال به عکس‌های دریافتی من", "اشتراک‌گذاری", "بستن")
        else arrayOf("ارسال به عکس‌های دریافتی من", "اشتراک‌گذاری", "ذخیره در گالری گوشی", "بستن")
        val items = if (mime.startsWith("image/") || mime.startsWith("video/")) baseItems.dropLast(1).toTypedArray() + arrayOf("چاپ", "بستن") else baseItems
        AlertDialog.Builder(this)
            .setTitle(if (isSticker) "استیکر ذخیره شد" else "عکس ذخیره شد")
            .setMessage(file.name)
            .setItems(items) { _, which ->
                when (items[which]) {
                    "ارسال به عکس‌های دریافتی من" -> sendToReceived(file)
                    "اشتراک‌گذاری" -> share(file, mime)
                    "چاپ" -> com.example.persianfontkeyboard.print.PrintHelper.onPrintFileClicked(this, file)
                    "ذخیره در گالری گوشی" -> saveToGallery(file, mime)
                }
            }.show()
    }

    private fun sendToReceived(file: File) {
        try {
            val receivedDir = ImageStudioLibraryActivity.receivedDir(this)
            if (!receivedDir.exists() && !receivedDir.mkdirs()) error("ساخت پوشه ناموفق بود")
            var target = File(receivedDir, file.name)
            var counter = 1
            while (target.exists()) { target = File(receivedDir, "${file.nameWithoutExtension}_$counter.${file.extension}"); counter++ }
            file.inputStream().use { input -> FileOutputStream(target).use { output -> input.copyTo(output) } }
            toast("به عکس‌های دریافتی من ارسال شد")
        } catch (e: Exception) {
            toast("ارسال ناموفق بود: ${e.message}")
        }
    }

    private fun share(file: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "اشتراک‌گذاری"))
        } catch (_: Exception) {
            toast("اشتراک‌گذاری انجام نشد")
        }
    }

    private fun saveToGallery(file: File, mime: String) {
        if (Build.VERSION.SDK_INT < 29) {
            toast("در این نسخهٔ اندروید از «اشتراک‌گذاری» برای ذخیره در گالری استفاده کنید")
            return
        }
        try {
            val isVideo = mime.startsWith("video/")
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, (if (isVideo) "Movies" else "Pictures") + "/PersianKeyboard")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val uri = contentResolver.insert(collection, values)
            if (uri == null) { toast("ذخیره ممکن نشد"); return }
            contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            toast("در گالری (Pictures/PersianKeyboard) ذخیره شد")
        } catch (_: Exception) {
            toast("ذخیره در گالری ناموفق بود")
        }
    }
}
