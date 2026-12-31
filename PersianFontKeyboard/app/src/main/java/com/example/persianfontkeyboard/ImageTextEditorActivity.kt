package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.ClipboardManager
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
import android.view.InputDevice
import android.view.KeyEvent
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
import com.example.persianfontkeyboard.physical.EditorAction
import com.example.persianfontkeyboard.physical.EditorShortcuts
import com.example.persianfontkeyboard.physical.PhysicalInputHook
import com.example.persianfontkeyboard.physical.PhysicalInputManager
import com.example.persianfontkeyboard.physical.PhysicalInputPrefs
import com.example.persianfontkeyboard.physical.ShortcutHelp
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
    /** تغییرهای عکس و فیلتر (بیرون از لایه‌ها) و آخرین وضعیت ذخیره‌شده؛ برای هشدار هنگام خروج. */
    private var photoChanges = 0
    private var savedMark = 0
    private var exitDialog: AlertDialog? = null
    /** نام پروژهٔ باز؛ null = هنوز ذخیره نشده. */
    private var projectName: String? = null
    private var draftWritten = false
    /** آخرین افکت انتخاب‌شده؛ متن‌های تازه هم با همین افکت ساخته می‌شوند. */
    private var lastTextFx = SubtitleEffect.NONE

    companion object {
        /** نشانی (Uri) تصویری که به‌جای انتخاب از گالری مستقیم باز شود (مثلاً از «سامانه قلم نوری»). */
        const val EXTRA_IMAGE_URI = "image_editor_image_uri"
        private const val NO_BASE = -1
        private const val STICKER_MODE = -2
        private const val STICKER_SIZE = 512
        private const val MAX_DIM = 2560
        private val CROPS = listOf(AppLang.t("اصلی (بدون برش)", "Original (no crop)"), AppLang.t("۱:۱ مربع", "1:1 Square"), AppLang.t("۴:۵ پست اینستاگرام", "4:5 Instagram post"), AppLang.t("۳:۴", "3:4"), AppLang.t("۹:۱۶ استوری/ریلز", "9:16 Story/Reels"), AppLang.t("۱۶:۹ افقی", "16:9 Landscape"), AppLang.t("۲:۳", "2:3"), AppLang.t("۳:۲", "3:2"))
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
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { confirmExit() }
        })
        if (savedInstanceState == null) {
            val incoming = intent.getStringExtra(EXTRA_IMAGE_URI)
            if (incoming != null) loadPhoto(Uri.parse(incoming)) else chooseStart()
        } else {
            restoreState(savedInstanceState)
        }
    }

    // ---------------------------------------------------------------------------------
    // پروژه‌ها (ذخیره برای ویرایش دوباره) و پیش‌نویس خودکار
    // ---------------------------------------------------------------------------------

    private fun unsaved(): Boolean = overlay.hasImage() && workMark() != savedMark

    private fun captureProject(): ImageProject? {
        val base = baseOriginal ?: return null
        return ImageProject(
            base, baseKind, rot90, flipH, flipV, cropIndex, filterId,
            intArrayOf(brightness, contrast, saturation, warmth),
            intArrayOf(fxBlur, fxPixel, fxGlow, fxVignette, fxGrain),
            overlay.layers.map { it.copy() }
        )
    }

    private fun applyProject(p: ImageProject, name: String?) {
        baseKind = p.baseKind
        overlay.setShowChecker(baseKind == STICKER_MODE)
        baseOriginal = p.base
        rot90 = p.rot90; flipH = p.flipH; flipV = p.flipV; cropIndex = p.cropIndex
        filterId = p.filterId
        brightness = p.adjust[0]; contrast = p.adjust[1]; saturation = p.adjust[2]; warmth = p.adjust[3]
        fxBlur = p.effects[0]; fxPixel = p.effects[1]; fxGlow = p.effects[2]; fxVignette = p.effects[3]; fxGrain = p.effects[4]
        rebuildSource()
        applyFilter()
        applyAdjust()
        overlay.setEffects(fxBlur, fxPixel, fxGlow, fxVignette, fxGrain)
        overlay.replaceLayers(p.layers)
        projectName = name
        // پیش‌نویس هنوز «ذخیره‌نشده» است
        savedMark = if (name == null) -1 else workMark()
        refreshUndo()
        syncQuickBar()
    }

    private fun saveProjectDialog() {
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        val fallback = AppLang.t("پروژه ", "Project ") + SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(Date())
        val input = EditText(this).apply {
            setSingleLine(true)
            setText(projectName ?: fallback)
            setSelectAllOnFocus(true)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ذخیرهٔ پروژه", "Save project"))
            .setView(input)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val name = ImageProjectNames.sanitize(input.text.toString(), fallback)
                if (name != projectName && ImageProjectStore.file(this, name).exists()) {
                    AlertDialog.Builder(this)
                        .setMessage(AppLang.t("پروژه‌ای با این نام هست. جایگزین شود؟", "A project with this name exists. Replace it?"))
                        .setPositiveButton(AppLang.t("جایگزین شود", "Replace")) { _, _ -> writeProject(name) }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .show()
                } else writeProject(name)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun writeProject(name: String) {
        val project = captureProject() ?: return
        val mark = workMark()
        val app = applicationContext
        ImageProjectStore.io.execute {
            val ok = try {
                ImageProjectStore.save(app, name, project); true
            } catch (_: Exception) {
                false
            } catch (_: OutOfMemoryError) {
                false
            }
            runOnUiThread {
                if (ok) {
                    projectName = name
                    savedMark = mark
                    toast(AppLang.t("پروژه ذخیره شد: $name", "Project saved: $name"))
                } else toast(AppLang.t("ذخیرهٔ پروژه ناموفق بود", "Saving the project failed"))
            }
        }
    }

    private fun showProjects() {
        val files = ImageProjectStore.list(this)
        if (files.isEmpty()) {
            toast(AppLang.t("هنوز پروژه‌ای ذخیره نشده است", "No project has been saved yet"))
            if (!overlay.hasImage()) finish()
            return
        }
        val names = files.map { it.name.removeSuffix(ImageProjectNames.EXT) }
        val titles = names.map { if (it == ImageProjectNames.DRAFT) AppLang.t("پیش‌نویس خودکار", "Automatic draft") else it }
        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("پروژه‌ها (برای حذف، نگه دارید)", "Projects (long-press to delete)"))
            .setItems(titles.toTypedArray()) { _, i -> confirmOpen(files[i]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .setOnCancelListener { if (!overlay.hasImage()) finish() }
            .create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.setOnClickListener {
            dialog.dismiss()
            if (!overlay.hasImage()) finish()
        }
        dialog.listView?.setOnItemLongClickListener { _, _, i, _ ->
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("«${titles[i]}» حذف شود؟", "Delete “${titles[i]}”?"))
                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                    files[i].delete()
                    if (names[i] == projectName) projectName = null
                    dialog.dismiss()
                    showProjects()
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .show()
            true
        }
    }

    private fun confirmOpen(f: File) {
        if (!unsaved()) { openProject(f); return }
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("تغییرهای فعلی ذخیره نشده‌اند. پروژه باز شود؟", "Current changes aren't saved. Open the project anyway?"))
            .setPositiveButton(AppLang.t("باز شود", "Open")) { _, _ -> openProject(f) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    private fun openProject(f: File) {
        val name = f.name.removeSuffix(ImageProjectNames.EXT).takeIf { it != ImageProjectNames.DRAFT }
        // از همان صف نوشتن می‌خوانیم تا نوشتنِ در جریان تمام شده باشد
        val p = ImageProjectStore.io.submit<ImageProject?> { ImageProjectStore.load(applicationContext, f) }.get()
        if (p == null) {
            toast(AppLang.t("پروژه باز نشد", "Couldn't open the project"))
            if (!overlay.hasImage()) finish()
            return
        }
        applyProject(p, name)
    }

    private fun chooseStart() {
        if (ImageProjectStore.list(this).isEmpty()) { pickImageLauncher.launch("image/*"); return }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("استودیوی ویرایش عکس", "Image studio"))
            .setItems(arrayOf(AppLang.t("عکس تازه", "New photo"), AppLang.t("پروژه‌های ذخیره‌شده", "Saved projects"))) { _, i ->
                if (i == 0) pickImageLauncher.launch("image/*") else showProjects()
            }
            .setOnCancelListener { if (!overlay.hasImage()) finish() }
            .show()
    }

    private fun restoreState(state: Bundle) {
        draftWritten = state.getBoolean("draftWritten")
        val name = state.getString("project")
        val f = when {
            state.getBoolean("dirty") -> ImageProjectStore.file(this, ImageProjectNames.DRAFT)
            name != null -> ImageProjectStore.file(this, name)
            else -> null
        }
        // همگام، تا نتیجهٔ «انتخاب تصویر» که پس از این می‌رسد عکس پایه را ببیند
        val p = f?.let { file ->
            ImageProjectStore.io.submit<ImageProject?> { if (file.exists()) ImageProjectStore.load(applicationContext, file) else null }.get()
        }
        if (p != null) {
            applyProject(p, name)
            if (state.getBoolean("dirty")) savedMark = -1
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val dirty = unsaved()
        outState.putBoolean("dirty", dirty)
        outState.putBoolean("draftWritten", draftWritten || dirty)
        outState.putString("project", projectName)
    }

    override fun onStop() {
        super.onStop()
        if (isFinishing || !unsaved()) return
        val project = captureProject() ?: return
        draftWritten = true
        val app = applicationContext
        ImageProjectStore.io.execute {
            try {
                ImageProjectStore.save(app, ImageProjectNames.DRAFT, project)
            } catch (_: Exception) {
            } catch (_: OutOfMemoryError) {
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        // خروجِ خودِ کاربر: پیش‌نویسِ همین نشست دیگر لازم نیست
        if (isFinishing && draftWritten) {
            val f = ImageProjectStore.file(this, ImageProjectNames.DRAFT)
            ImageProjectStore.io.execute { f.delete() }
        }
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
                setColorFilter(barText)
                if (Build.VERSION.SDK_INT >= 26) tooltipText = desc
                setBackgroundColor(Color.TRANSPARENT)
                contentDescription = desc
                setOnClickListener { action() }
            }
            bar.addView(b, LinearLayout.LayoutParams(dp(40), dp(40)))
            return b
        }
        iconButton(android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("بازگشت", "Back")) { confirmExit() }
        bar.addView(TextView(this).apply {
            text = AppLang.t("استودیوی ویرایش عکس", "Advanced image studio")
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(barText)
            setPadding(dp(6), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        undoBtn = iconButton(R.drawable.ic_sc_undo, AppLang.t("واگرد", "Undo")) { overlay.undo(); refreshUndo() }
        redoBtn = iconButton(R.drawable.ic_sc_redo, AppLang.t("جلو", "Redo")) { overlay.redo(); refreshUndo() }
        iconButton(android.R.drawable.ic_menu_gallery, AppLang.t("عکس‌های ساخته‌شده", "Created images")) { startActivity(Intent(this, ImageStudioLibraryActivity::class.java)) }
        bar.addView(Button(this).apply {
            text = AppLang.t("ذخیره", "Save")
            textSize = 12f
            setOnClickListener { saveImage() }
        })
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        overlay = ImageOverlayView(this)
        overlay.onSelectionChanged = { syncQuickBar() }
        overlay.onContextRequest = { showContextMenu() }
        overlay.onTextDoubleTap = { editSelectedText() }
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
            text = AppLang.t("برای ویرایش، روی یک متن یا تصویر در عکس بزنید", "To edit, tap a text or image on the photo")
        }
        quickBar.addView(quickInfo)
        val sizeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sizeRow.addView(TextView(this).apply { text = AppLang.t("اندازه", "Size"); textSize = 12f; setTextColor(attrColor(R.attr.appText, Color.BLACK)) })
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
        colorRow.addView(Button(this).apply { text = AppLang.t("افکت", "Effect"); textSize = 11f; minWidth = 0; minimumWidth = 0; setOnClickListener { showTextEffectDialog() } })
        colorRow.addView(Button(this).apply { text = AppLang.t("کپی", "Copy"); textSize = 11f; minWidth = 0; minimumWidth = 0; setOnClickListener { this@ImageTextEditorActivity.overlay.duplicateSelected() } })
        colorRow.addView(Button(this).apply { text = AppLang.t("حذف", "Delete"); textSize = 11f; minWidth = 0; minimumWidth = 0; setOnClickListener { this@ImageTextEditorActivity.overlay.removeSelected() } })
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
        tool(AppLang.t("عکس جدید", "New photo")) { pickImageLauncher.launch("image/*") }
        tool(AppLang.t("متن +", "Text +")) { addTextLayer() }
        tool(AppLang.t("ویرایش متن", "Edit text")) { editSelectedText() }
        tool(AppLang.t("استایل متن", "Text style")) { showTextStyleDialog() }
        tool(AppLang.t("افزودن افکت", "Add effect")) { showTextEffectDialog() }
        tool(AppLang.t("فونت", "Font")) { chooseFont() }
        tool(AppLang.t("ایموجی", "Emoji")) { showEmojiDialog() }
        tool(AppLang.t("تصویر/لوگو +", "Image/Logo +")) { pickLayerImage.launch("image/*") }
        tool(AppLang.t("لایه‌ها", "Layers")) { showLayersDialog() }
        tool(AppLang.t("فیلتر رنگ", "Color filter")) { showFilterDialog() }
        tool(AppLang.t("تنظیم رنگ", "Color adjustment")) { showAdjustDialog() }
        tool(AppLang.t("افکت ویژه", "Special effect")) { showEffectsDialog() }
        tool(AppLang.t("برش و چرخش", "Crop and rotate")) { showCropDialog() }
        tool(AppLang.t("قالب آماده", "Ready-made template")) { showTemplatePicker() }
        tool(AppLang.t("استیکر شفاف", "Transparent sticker")) { startTransparentSticker() }
        tool(AppLang.t("چسباندن", "Paste")) { pasteFromClipboard() }
        tool(AppLang.t("ذخیرهٔ پروژه", "Save project")) { saveProjectDialog() }
        tool(AppLang.t("پروژه‌ها", "Projects")) { showProjects() }
        tool(AppLang.t("⌨ میان‌برها", "⌨ Shortcuts")) { ShortcutHelp.show(this, ShortcutHelp.studio()) }
        val toolScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(tools) }
        outer.addView(toolScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        // در حالت افقی عکس کنار نوار ابزار سریع می‌نشیند تا عکس به یک نوار باریک تبدیل نشود
        splitController = LandscapeSplitController(outer, overlay, listOf(quickBar), 0.38f).also { it.sync() }
        setContentView(outer)
        MainMenuApply.attach(this, MenuTarget.WRITE_ON_IMAGE)
        refreshUndo()
    }

    // ---------------------------------------------------------------------------------
    // خروج، کیبورد و ماوس فیزیکی، کلیپ‌بورد
    // ---------------------------------------------------------------------------------

    private fun workMark(): Int = overlay.changeCount + photoChanges

    private fun confirmExit() {
        if (!overlay.hasImage() || workMark() == savedMark) { finish(); return }
        if (exitDialog?.isShowing == true) return
        exitDialog = AlertDialog.Builder(this)
            .setMessage(AppLang.t("تغییرها ذخیره نشده‌اند. خارج می‌شوید؟", "Your changes aren't saved. Leave anyway?"))
            .setPositiveButton(AppLang.t("خروج بدون ذخیره", "Leave without saving")) { _, _ -> finish() }
            .setNeutralButton(AppLang.t("ذخیرهٔ پروژه", "Save project")) { _, _ -> saveProjectDialog() }
            .setNegativeButton(AppLang.t("ماندن", "Stay"), null)
            .showPersian()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // کلیک راست ماوس را اندروید به «بازگشت» تبدیل می‌کند؛ اینجا منوی لایه باز می‌شود
        if (event.keyCode == KeyEvent.KEYCODE_BACK && event.isFromSource(InputDevice.SOURCE_MOUSE)) {
            if (event.action == KeyEvent.ACTION_UP) overlay.requestContextAtPointer()
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN && handleShortcut(event)) return true
        return super.dispatchKeyEvent(event)
    }

    private fun handleShortcut(e: KeyEvent): Boolean {
        val action = EditorShortcuts.actionFor(e.keyCode, e.isCtrlPressed, e.isShiftPressed, e.isAltPressed) ?: return false
        val selected = overlay.selectedLayer() != null
        val step = if (e.isShiftPressed) 0.02f else 0.003f
        val once = e.repeatCount == 0
        when (action) {
            EditorAction.UNDO -> { overlay.undo(); refreshUndo() }
            EditorAction.REDO -> { overlay.redo(); refreshUndo() }
            EditorAction.SAVE -> if (once) saveImage()
            EditorAction.SAVE_PROJECT -> if (once) saveProjectDialog()
            EditorAction.OPEN -> if (once) pickImageLauncher.launch("image/*")
            EditorAction.ADD_TEXT -> if (once) addTextLayer()
            EditorAction.PASTE -> if (once) pasteFromClipboard()
            EditorAction.HELP -> if (once) ShortcutHelp.show(this, ShortcutHelp.studio())
            EditorAction.NEXT -> {
                if (overlay.layers.isEmpty()) return false
                overlay.select((overlay.selectedIndex + 1) % overlay.layers.size)
            }
            // بقیه فقط وقتی لایه‌ای انتخاب است؛ وگرنه کلید کار عادی خودش (جابه‌جایی فوکوس) را می‌کند
            else -> {
                if (!selected) return false
                when (action) {
                    EditorAction.DUPLICATE -> if (once) overlay.duplicateSelected()
                    EditorAction.DELETE -> if (once) overlay.removeSelected()
                    EditorAction.EDIT -> if (once) editSelectedText()
                    EditorAction.DESELECT -> overlay.select(-1)
                    EditorAction.MOVE_LEFT -> overlay.nudgeSelected(-step, 0f)
                    EditorAction.MOVE_RIGHT -> overlay.nudgeSelected(step, 0f)
                    EditorAction.MOVE_UP -> overlay.nudgeSelected(0f, -step)
                    EditorAction.MOVE_DOWN -> overlay.nudgeSelected(0f, step)
                    EditorAction.BIGGER -> overlay.resizeSelected(1.08f)
                    EditorAction.SMALLER -> overlay.resizeSelected(1f / 1.08f)
                    EditorAction.ROTATE_LEFT -> overlay.rotateSelected(-5f)
                    EditorAction.ROTATE_RIGHT -> overlay.rotateSelected(5f)
                    EditorAction.LAYER_UP -> overlay.moveSelected(1)
                    EditorAction.LAYER_DOWN -> overlay.moveSelected(-1)
                    else -> return false
                }
            }
        }
        refreshUndo()
        return true
    }

    private fun showContextMenu() {
        val l = overlay.selectedLayer()
        val items = ArrayList<Pair<String, () -> Unit>>()
        if (l is ImageOverlayView.TextLayer) {
            items += AppLang.t("ویرایش متن", "Edit text") to { editSelectedText() }
            items += AppLang.t("استایل متن", "Text style") to { showTextStyleDialog() }
        }
        if (l != null) {
            items += AppLang.t("کپی", "Duplicate") to { overlay.duplicateSelected() }
            items += AppLang.t("وسط‌چین افقی", "Center horizontally") to { overlay.centerSelected(true, false) }
            items += AppLang.t("وسط‌چین عمودی", "Center vertically") to { overlay.centerSelected(false, true) }
            items += AppLang.t("یک لایه به رو", "Move layer up") to { overlay.moveSelected(1) }
            items += AppLang.t("یک لایه به پایین", "Move layer down") to { overlay.moveSelected(-1) }
            items += AppLang.t("حذف", "Delete") to { overlay.removeSelected() }
        } else {
            items += AppLang.t("متن تازه", "New text") to { addTextLayer() }
            items += AppLang.t("چسباندن", "Paste") to { pasteFromClipboard() }
        }
        AlertDialog.Builder(this)
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second(); refreshUndo() }
            .showPersian()
    }

    /** تصویر کلیپ‌بورد به‌صورت لایهٔ تصویر (یا عکس پایه) و متن آن به‌صورت لایهٔ متن. */
    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val item = if (clip != null && clip.itemCount > 0) clip.getItemAt(0) else null
        val uri = item?.uri
        val isImage = uri != null && try {
            contentResolver.getType(uri)?.startsWith("image/") == true
        } catch (_: Exception) {
            false
        }
        if (uri != null && isImage) {
            if (overlay.hasImage()) addImageLayerFrom(uri) else loadPhoto(uri)
            return
        }
        val text = item?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) { toast(AppLang.t("در کلیپ‌بورد متن یا تصویری نیست", "There is no text or image on the clipboard")); return }
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        overlay.addLayer(newTextLayer(text.take(500)))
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
                quickInfo.text = AppLang.t("متن: ", "Text: ") + l.text.replace("\n", " ").take(28)
                quickSize.progress = l.sizeSp.toInt().coerceIn(0, 150)
            }
            is ImageOverlayView.ImageLayer -> {
                quickInfo.text = AppLang.t("تصویر/استیکر", "Image/Sticker")
                quickSize.progress = (l.widthFrac * 100).toInt().coerceIn(0, 150)
            }
            else -> quickInfo.text = AppLang.t("برای ویرایش، روی یک متن یا تصویر در عکس بزنید (با دو انگشت بزرگ و بچرخانید)", "To edit, tap a text or image on the photo (zoom and rotate with two fingers)")
        }
        syncing = false
    }

    // ---------------------------------------------------------------------------------
    // بارگذاری عکس
    // ---------------------------------------------------------------------------------

    private fun loadPhoto(uri: Uri) {
        val bmp = loadScaledBitmap(uri)
        if (bmp == null) { toast(AppLang.t("بارگذاری عکس ناموفق بود", "Loading the photo failed")); if (!overlay.hasImage()) finish(); return }
        baseKind = NO_BASE
        overlay.setShowChecker(false)
        baseOriginal = bmp
        projectName = null
        rot90 = 0; flipH = false; flipV = false; cropIndex = 0
        rebuildSource()
        // عکس تازه‌بازشده بدون لایه هنوز «تغییر ذخیره‌نشده» نیست
        if (overlay.layers.isEmpty()) savedMark = workMark()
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
            toast(AppLang.t("حافظه کافی نیست؛ عکس کوچک‌تری انتخاب کنید", "Not enough memory; choose a smaller photo"))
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
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        showTextInputDialog("") { text ->
            if (text.isNotBlank()) overlay.addLayer(newTextLayer(text))
        }
    }

    private fun editSelectedText() {
        val t = overlay.selectedText()
        if (t == null) { toast(AppLang.t("ابتدا روی یک متن در عکس بزنید", "First tap a text on the photo")); return }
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
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        val bmp = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var s = 1
            while (bounds.outWidth / s > 1024 || bounds.outHeight / s > 1024) s *= 2
            contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
                ?.let { normalizeExifOrientation(uri, it) }
        } catch (_: Throwable) {
            null
        }
        if (bmp == null) { toast(AppLang.t("بارگذاری تصویر ناموفق بود", "Loading the image failed")); return }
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
            toast(AppLang.t("فونت فقط برای نوشتن روی عکس و ساخت فیلم/زیرنویس اعمال می‌شود", "The font only applies to Write on Image and making video/subtitles"))
        }
    }

    private fun showEmojiDialog() {
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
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
        dialog = AlertDialog.Builder(this).setTitle(AppLang.t("ایموجی و نماد", "Emoji and symbols"))
            .setView(ScrollView(this).apply { addView(grid) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
    }

    private fun showLayersDialog() {
        val ls = overlay.layers
        if (ls.isEmpty()) { toast(AppLang.t("هنوز لایه‌ای نیست؛ با «متن +» شروع کنید", "There is no layer yet; start with “Text +”")); return }
        val names = ls.mapIndexed { i, l ->
            val n = TehranTime.faDigits((i + 1).toString())
            when (l) {
                is ImageOverlayView.TextLayer -> AppLang.t("$n. متن: ", "$n. Text: ") + l.text.replace("\n", " ").take(24)
                else -> AppLang.t("$n. تصویر", "$n. Image")
            }
        }.reversed()
        AlertDialog.Builder(this).setTitle(AppLang.t("لایه‌ها (بالاترین، اول)", "Layers (top first)"))
            .setItems(names.toTypedArray()) { _, which ->
                val index = ls.size - 1 - which
                overlay.select(index)
                val actions = arrayOf(AppLang.t("انتخاب", "Select"), AppLang.t("یک لایه به رو", "Move layer up"), AppLang.t("یک لایه به پایین", "Move layer down"), AppLang.t("کپی", "Copy"), AppLang.t("حذف", "Delete"))
                AlertDialog.Builder(this).setTitle(names[which]).setItems(actions) { _, a ->
                    when (a) {
                        1 -> overlay.moveSelected(1)
                        2 -> overlay.moveSelected(-1)
                        3 -> overlay.duplicateSelected()
                        4 -> overlay.removeSelected()
                    }
                }.showPersian()
            }
            .setNeutralButton(AppLang.t("پاک‌کردن همه", "Clear all")) { _, _ -> overlay.clearLayers() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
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
        val l = addLabel(box, "$title: ${TehranTime.faDigits(init.toString())}$unit")
        val sb = SeekBar(this).apply { this.max = max - min; progress = (init - min).coerceIn(0, max - min) }
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                val v = p + min
                l.text = "$title: ${TehranTime.faDigits(v.toString())}$unit"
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
            .setPositiveButton(AppLang.t("تمام", "Done")) { _, _ -> onDone?.invoke() }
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
            AppLang.t("سفید", "White") to Color.WHITE, AppLang.t("مشکی", "Black") to Color.BLACK, AppLang.t("قرمز", "Red") to Color.RED, AppLang.t("زرد", "Yellow") to Color.YELLOW,
            AppLang.t("سبز", "Green") to Color.GREEN, AppLang.t("آبی روشن", "Light blue") to Color.CYAN, AppLang.t("آبی", "Blue") to Color.rgb(30, 100, 255),
            AppLang.t("نارنجی", "Orange") to Color.rgb(255, 165, 0), AppLang.t("صورتی", "Pink") to Color.MAGENTA, AppLang.t("طلایی", "Gold") to Color.rgb(212, 175, 55),
            AppLang.t("خاکستری", "Gray") to Color.GRAY, AppLang.t("قهوه‌ای", "Brown") to Color.rgb(121, 85, 72)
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
            .setPositiveButton(AppLang.t("اعمال کد رنگ", "Apply color code")) { _, _ ->
                try { onColor(Color.parseColor(input.text.toString().trim())) } catch (_: Exception) { toast(AppLang.t("کد رنگ معتبر نیست", "The color code isn't valid")) }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    private fun showTextStyleDialog() {
        val t = overlay.selectedText()
        if (t == null) { toast(AppLang.t("ابتدا روی یک متن در عکس بزنید یا «متن +» را بزنید", "First tap a text on the photo or tap “Text +”")); return }
        overlay.pushUndo()
        val box = dialogBox()
        seekRow(box, AppLang.t("اندازه", "Size"), 8, 150, t.sizeSp.toInt()) { t.sizeSp = it.toFloat(); overlay.touch() }
        seekRow(box, AppLang.t("چرخش (درجه)", "Rotation (degrees)"), -180, 180, t.rotation.toInt()) { t.rotation = it.toFloat(); overlay.touch() }
        seekRow(box, AppLang.t("شفافیت", "Opacity"), 10, 100, t.opacity * 100 / 255, AppLang.t("٪", "%")) { t.opacity = it * 255 / 100; overlay.touch() }
        seekRow(box, AppLang.t("ضخامت حاشیهٔ دور حروف", "Outline thickness"), 0, 12, t.outlineWidth) { t.outlineWidth = it; overlay.touch() }
        seekRow(box, AppLang.t("سایه", "Shadow"), 0, 12, t.shadow) { t.shadow = it; overlay.touch() }
        seekRow(box, AppLang.t("فاصلهٔ حروف", "Letter spacing"), 0, 30, t.letterSpacing) { t.letterSpacing = it; overlay.touch() }
        val bold = CheckBox(this).apply { text = AppLang.t("ضخیم (Bold)", "Bold"); isChecked = t.bold }
        bold.setOnCheckedChangeListener { _, on -> t.bold = on; overlay.touch() }
        box.addView(bold)
        val italic = CheckBox(this).apply { text = AppLang.t("کج (Italic)", "Italic"); isChecked = t.italic }
        italic.setOnCheckedChangeListener { _, on -> t.italic = on; overlay.touch() }
        box.addView(italic)
        val boxCheck = CheckBox(this).apply { text = AppLang.t("پس‌زمینهٔ جعبه‌ای پشت متن", "Box background behind the text"); isChecked = t.boxEnabled }
        boxCheck.setOnCheckedChangeListener { _, on -> t.boxEnabled = on; overlay.touch() }
        box.addView(boxCheck)
        fun paint(b: Button, c: Int) {
            b.setBackgroundColor(c)
            b.setTextColor(if (Color.red(c) + Color.green(c) + Color.blue(c) > 380) Color.BLACK else Color.WHITE)
        }
        val colorBtn = Button(this).apply { text = AppLang.t("رنگ متن", "Text color") }
        paint(colorBtn, t.color)
        colorBtn.setOnClickListener { showColorDialog(AppLang.t("رنگ متن", "Text color"), t.color) { t.color = it; paint(colorBtn, it); overlay.touch() } }
        box.addView(colorBtn)
        val outBtn = Button(this).apply { text = AppLang.t("رنگ حاشیه", "Outline color") }
        paint(outBtn, t.outlineColor)
        outBtn.setOnClickListener { showColorDialog(AppLang.t("رنگ حاشیه", "Outline color"), t.outlineColor) { t.outlineColor = it; paint(outBtn, it); overlay.touch() } }
        box.addView(outBtn)
        val boxBtn = Button(this).apply { text = AppLang.t("رنگ جعبه", "Box color") }
        paint(boxBtn, Color.rgb(Color.red(t.boxColor), Color.green(t.boxColor), Color.blue(t.boxColor)))
        boxBtn.setOnClickListener {
            showColorDialog(AppLang.t("رنگ جعبه", "Box color"), Color.rgb(Color.red(t.boxColor), Color.green(t.boxColor), Color.blue(t.boxColor))) { c ->
                t.boxColor = Color.argb(Color.alpha(t.boxColor), Color.red(c), Color.green(c), Color.blue(c))
                paint(boxBtn, c); overlay.touch()
            }
        }
        box.addView(boxBtn)
        seekRow(box, AppLang.t("شفافیت جعبه", "Box opacity"), 0, 100, Color.alpha(t.boxColor) * 100 / 255, AppLang.t("٪", "%")) { p ->
            t.boxColor = Color.argb(p * 255 / 100, Color.red(t.boxColor), Color.green(t.boxColor), Color.blue(t.boxColor)); overlay.touch()
        }
        addLabel(box, AppLang.t("تراز متن چندخطی", "Multi-line text alignment"))
        val aligns = listOf(AppLang.t("وسط", "Center"), AppLang.t("ابتدای خط", "Start of line"), AppLang.t("انتهای خط", "End of line"))
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, aligns)
        sp.setSelection(t.align.coerceIn(0, 2))
        sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) {}
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { t.align = position; overlay.touch() }
        }
        box.addView(sp)
        showLiveDialog(AppLang.t("استایل متن", "Text style"), box, AppLang.t("فونت…", "Font…"), { chooseFont() }) { refreshUndo(); syncQuickBar() }
    }

    /** «افزودن افکت»: فهرست افکت‌ها خودکار از فهرست مرکزی؛ روی متن انتخاب‌شده (یا همهٔ متن‌ها) اعمال می‌شود. */
    private fun showTextEffectDialog() {
        val t = overlay.selectedText()
        if (t == null) { toast(AppLang.t("ابتدا روی یک متن در عکس بزنید یا «متن +» را بزنید", "First tap a text on the photo or tap “Text +”")); return }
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
            hint = AppLang.t("متن مورد نظر را بنویسید...", "Write the text you want...")
            setText(initial)
            minLines = 2
            maxLines = 5
            gravity = Gravity.TOP or Gravity.END
            textDirection = AppLang.textDirection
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
        val keyboardInfo = TextView(this).apply { text = AppLang.t("کیبورد اختصاصی اپلیکیشن", "The app's dedicated keyboard"); textSize = 12f; setPadding(0, 8, 0, 8) }
        val keyboardScroll = ScrollView(this).apply { isFillViewport = true; addView(keyboard) }
        val keyboardContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.VISIBLE
            addView(keyboardInfo)
            addView(keyboardScroll)
        }
        ScriptPickerBar.attach(keyboardInfo, keyboard)
        val toggleKeyboard = Button(this)
        toggleKeyboard.text = AppLang.t("کیبورد اپلیکیشن: روشن", "App keyboard: on")
        toggleKeyboard.setOnClickListener {
            val show = keyboardContainer.visibility != View.VISIBLE
            keyboardContainer.visibility = if (show) View.VISIBLE else View.GONE
            toggleKeyboard.text = if (show) AppLang.t("کیبورد اپلیکیشن: روشن", "App keyboard: on") else AppLang.t("کیبورد اپلیکیشن: خاموش", "App keyboard: off")
            input.showSoftInputOnFocus = !show
            if (show) {
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
                input.requestFocus()
            }
        }
        val phoneKeyboard = Button(this)
        phoneKeyboard.text = AppLang.t("استفاده از کیبورد گوشی", "Use the phone keyboard")
        phoneKeyboard.setOnClickListener {
            keyboardContainer.visibility = View.GONE
            toggleKeyboard.text = AppLang.t("کیبورد اپلیکیشن: خاموش", "App keyboard: off")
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
                        keyboardInfo.text = AppLang.t("کیبورد اختصاصی اپلیکیشن — خط: $scriptName (${scriptIndex + 1}/$totalScripts)", "The app's dedicated keyboard — Script: $scriptName (${scriptIndex + 1}/$totalScripts)")
                    }
                }
            }
        }.start()

        val dialog = AlertDialog.Builder(this)
            .setTitle(AppLang.t("متن روی عکس", "Text on photo"))
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton(AppLang.t("تایید", "OK")) { _, _ -> onOk(input.text.toString()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dialog.showPersian()
        PhysicalInputHook.attachDialog(dialog)
        if (PhysicalInputPrefs.enabled(this) && PhysicalInputPrefs.hideSoftKeyboards(this) && PhysicalInputManager.hasKeyboard(this)) {
            keyboardContainer.visibility = View.GONE
            toggleKeyboard.text = AppLang.t("کیبورد اپلیکیشن: خاموش", "App keyboard: off")
            input.requestFocus()
        }
        // Ctrl+Enter = تایید
        input.setOnKeyListener { _, code, ev ->
            if (code == KeyEvent.KEYCODE_ENTER && ev.isCtrlPressed) {
                if (ev.action == KeyEvent.ACTION_UP) dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.performClick()
                true
            } else false
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.94f).toInt(), (resources.displayMetrics.heightPixels * 0.84f).toInt())
    }

    // ---------------------------------------------------------------------------------
    // فیلتر، رنگ، افکت، برش
    // ---------------------------------------------------------------------------------

    private fun applyFilter() { overlay.setFilter(PhotoFilters.byId(filterId).toMatrix().takeIf { filterId != "none" }) }

    private fun applyAdjust() {
        photoChanges++
        val neutral = brightness == 0 && contrast == 100 && saturation == 100 && warmth == 0
        overlay.setAdjustments(if (neutral) null else PhotoFilters.adjustments(brightness, contrast, saturation, warmth))
    }

    private fun showFilterDialog() {
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        val all = PhotoFilters.all
        val current = all.indexOfFirst { it.id == filterId }.coerceAtLeast(0)
        val d = AlertDialog.Builder(this).setTitle(AppLang.t("فیلتر رنگ (${TehranTime.faDigits(all.size.toString())} حالت)", "Color filter (${TehranTime.faDigits(all.size.toString())} modes)"))
            .setSingleChoiceItems(all.map { it.title }.toTypedArray(), current) { _, which ->
                filterId = all[which].id
                applyFilter()
                photoChanges++
            }
            .setPositiveButton(AppLang.t("تمام", "Done"), null)
            .create()
        d.showPersian()
        trackLiveDialog(d)
    }

    private fun showAdjustDialog() {
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        val box = dialogBox()
        seekRow(box, AppLang.t("روشنایی", "Brightness"), -100, 100, brightness) { brightness = it; applyAdjust() }
        seekRow(box, AppLang.t("کنتراست", "Contrast"), 30, 220, contrast, AppLang.t("٪", "%")) { contrast = it; applyAdjust() }
        seekRow(box, AppLang.t("اشباع رنگ", "Saturation"), 0, 300, saturation, AppLang.t("٪", "%")) { saturation = it; applyAdjust() }
        seekRow(box, AppLang.t("گرمی رنگ (سرد ↔ گرم)", "Color warmth (cool ↔ warm)"), -100, 100, warmth) { warmth = it; applyAdjust() }
        showLiveDialog(AppLang.t("تنظیم رنگ", "Color adjustment"), box, AppLang.t("بازنشانی", "Reset"), {
            brightness = 0; contrast = 100; saturation = 100; warmth = 0; applyAdjust()
        })
    }

    private fun showEffectsDialog() {
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        val box = dialogBox()
        fun push() { photoChanges++; overlay.setEffects(fxBlur, fxPixel, fxGlow, fxVignette, fxGrain) }
        seekRow(box, AppLang.t("محو (Blur)", "Blur"), 0, 100, fxBlur) { fxBlur = it; push() }
        seekRow(box, AppLang.t("پیکسلی (Mosaic)", "Pixelate (Mosaic)"), 0, 100, fxPixel) { fxPixel = it; push() }
        seekRow(box, AppLang.t("درخشش (Glow)", "Glow"), 0, 100, fxGlow) { fxGlow = it; push() }
        seekRow(box, AppLang.t("حاشیهٔ تیره (Vignette)", "Vignette"), 0, 100, fxVignette) { fxVignette = it; push() }
        seekRow(box, AppLang.t("دانهٔ فیلم (Grain)", "Film grain"), 0, 100, fxGrain) { fxGrain = it; push() }
        showLiveDialog(AppLang.t("افکت‌های ویژه", "Special effects"), box, AppLang.t("بازنشانی", "Reset"), {
            fxBlur = 0; fxPixel = 0; fxGlow = 0; fxVignette = 0; fxGrain = 0; push()
        })
    }

    private fun showCropDialog() {
        if (baseOriginal == null) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        if (baseKind != NO_BASE) { toast(AppLang.t("برش و چرخش فقط برای عکس‌های انتخابی است، نه قالب و استیکر", "Crop and rotate are only for chosen photos, not templates and stickers")); return }
        val actions = CROPS + listOf(AppLang.t("چرخش ۹۰ درجه به راست", "Rotate 90° right"), AppLang.t("چرخش ۹۰ درجه به چپ", "Rotate 90° left"), AppLang.t("آینهٔ افقی", "Horizontal mirror"), AppLang.t("آینهٔ عمودی", "Vertical mirror"), AppLang.t("بازنشانی چرخش و آینه", "Reset rotation and mirror"))
        AlertDialog.Builder(this).setTitle(AppLang.t("برش و چرخش", "Crop and rotate"))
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
                photoChanges++
                d.dismiss()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null).showPersian()
    }

    // ---------------------------------------------------------------------------------
    // قالب‌ها و استیکر شفاف
    // ---------------------------------------------------------------------------------

    private fun showTemplatePicker() {
        val templates = ImageTemplates.all
        AlertDialog.Builder(this).setTitle(AppLang.t("قالب آماده", "Ready-made template"))
            .setItems(templates.map { it.title }.toTypedArray()) { _, which -> applyTemplate(which) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    private fun applyTemplate(index: Int) {
        val template = ImageTemplates.all.getOrNull(index) ?: return
        baseKind = index
        projectName = null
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
        projectName = null
        overlay.setShowChecker(true)
        baseOriginal = Bitmap.createBitmap(STICKER_SIZE, STICKER_SIZE, Bitmap.Config.ARGB_8888)
        rot90 = 0; flipH = false; flipV = false; cropIndex = 0
        rebuildSource()
        overlay.clearLayers()
        val t = newTextLayer(AppLang.t("متن شما", "Your text"))
        t.color = Color.BLACK
        t.shadow = 0
        overlay.addLayer(t)
        toast(AppLang.t("بوم شفاف ۵۱۲×۵۱۲؛ خروجی استیکر WebP با پس‌زمینهٔ شفاف ذخیره می‌شود", "Transparent 512×512 canvas; the output is saved as a WebP sticker with a transparent background"))
    }

    // ---------------------------------------------------------------------------------
    // ذخیره
    // ---------------------------------------------------------------------------------

    private fun saveImage() {
        if (!overlay.hasImage()) { toast(AppLang.t("ابتدا یک عکس انتخاب کنید", "First choose a photo")); return }
        overlay.select(-1)
        val motion = overlay.hasMotionText()
        if (baseKind == STICKER_MODE) {
            if (!motion) { doSave(0); return }
            AlertDialog.Builder(this).setTitle(AppLang.t("قالب ذخیره", "Save format"))
                .setItems(arrayOf(AppLang.t("استیکر ثابت (WebP)", "Static sticker (WebP)"), AppLang.t("استیکر متحرک (WebP)", "Animated sticker (WebP)"))) { _, which ->
                    if (which == 0) doSave(0) else saveAnimated(FreeDesignExporter.AnimFormat.STICKER)
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
            return
        }
        val items = if (motion)
            arrayOf(AppLang.t("PNG (بدون افت کیفیت)", "PNG (lossless)"), AppLang.t("JPG (حجم کمتر)", "JPG (smaller size)"), AppLang.t("گیف متحرک (GIF)", "Animated GIF"), AppLang.t("فیلم MP4", "MP4 video"), AppLang.t("WebP متحرک", "Animated WebP"), AppLang.t("APNG متحرک (بدون افت کیفیت)", "Animated APNG (lossless)"), AppLang.t("🎵 فیلم MP4 با موسیقی پس‌زمینه…", "🎵 MP4 video with background music…"))
        else arrayOf(AppLang.t("PNG (بدون افت کیفیت)", "PNG (lossless)"), AppLang.t("JPG (حجم کمتر)", "JPG (smaller size)"))
        AlertDialog.Builder(this).setTitle(AppLang.t("قالب ذخیره", "Save format"))
            .setItems(items) { _, which ->
                when (which) {
                    0, 1 -> doSave(which)
                    2 -> saveAnimated(FreeDesignExporter.AnimFormat.GIF)
                    3 -> saveAnimated(FreeDesignExporter.AnimFormat.MP4)
                    5 -> saveAnimated(FreeDesignExporter.AnimFormat.APNG)
                    6 -> PenSoundExportUi.showMusicDialog(this) { music -> saveAnimated(FreeDesignExporter.AnimFormat.MP4, music) }
                    else -> saveAnimated(FreeDesignExporter.AnimFormat.WEBP)
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showPersian()
    }

    /** خروجی متحرک: فریم‌ها روی نخ اصلی ساخته می‌شوند (یکی‌یکی)، کدگذاری در پس‌زمینه. */
    private fun saveAnimated(kind: FreeDesignExporter.AnimFormat, music: PenMusic? = null) {
        val duration = overlay.motionDurationMs().coerceAtLeast(1200L)
        val fps = 12
        val count = (duration / 1000f * fps).toInt().coerceIn(8, 60)
        val sticker = kind == FreeDesignExporter.AnimFormat.STICKER
        val maxSide = if (sticker) STICKER_SIZE else 640
        val dialog = AlertDialog.Builder(this).setMessage(AppLang.t("در حال ساخت فایل متحرک…", "Creating the animated file…")).setCancelable(false).showPersian()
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
                    if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException(AppLang.t("پوشهٔ ذخیره‌سازی ساخته نشد", "The storage folder couldn't be created"))
                    val ext = when (kind) {
                        FreeDesignExporter.AnimFormat.MP4 -> "mp4"
                        FreeDesignExporter.AnimFormat.GIF -> "gif"
                        FreeDesignExporter.AnimFormat.APNG -> "png"
                        else -> "webp"
                    }
                    val mime = when (kind) {
                        FreeDesignExporter.AnimFormat.MP4 -> "video/mp4"
                        FreeDesignExporter.AnimFormat.GIF -> "image/gif"
                        FreeDesignExporter.AnimFormat.APNG -> "image/png"
                        else -> "image/webp"
                    }
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
                    val file = File(dir, "image_text_anim_$stamp.$ext")
                    if (kind == FreeDesignExporter.AnimFormat.APNG) {
                        FreeDesignExporter.saveAnimatedApng(use, fps, file)
                    } else if (kind == FreeDesignExporter.AnimFormat.GIF) {
                        try {
                            FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, fps, file, kind)
                        } catch (_: Exception) {
                            FreeDesignExporter.saveAnimatedGif(use, fps, file)
                        }
                    } else {
                        FreeDesignExporter.saveAnimatedWithFfmpeg(this, use, fps, file, kind)
                    }
                    // موسیقی پس‌زمینه روی فیلم MP4
                    if (kind == FreeDesignExporter.AnimFormat.MP4 && music != null) {
                        try { PenSoundMixer.muxIntoVideo(this, file, emptyList(), use.size * 1000L / fps, music) } catch (_: Throwable) {}
                    }
                    if (use !== frames) use.forEach { if (!it.isRecycled) it.recycle() }
                    runOnUiThread {
                        overlay.liveTextFx = wasLive
                        overlay.invalidate()
                        frames.forEach { if (!it.isRecycled) it.recycle() }
                        dialog.dismiss()
                        savedMark = workMark()
                        showSavedDialog(file, mime, sticker)
                    }
                } catch (e: OutOfMemoryError) {
                    runOnUiThread { finishWithError(AppLang.t("حافظه کافی نیست؛ متن یا عکس ساده‌تر را امتحان کنید", "Not enough memory; try a simpler text or photo")) }
                } catch (e: Exception) {
                    runOnUiThread { finishWithError(AppLang.t("ساخت فایل ناموفق بود: ${e.message}", "Creating the file failed: ${e.message}")) }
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
            if (bmp == null) { finishWithError(AppLang.t("حافظه کافی نیست", "Not enough memory")); return }
            frames.add(bmp)
            handler.post { step(i + 1) }
        }
        handler.post { step(0) }
    }

    private fun doSave(format: Int) {
        val finalBitmap = try { overlay.renderFinalBitmap() } catch (_: OutOfMemoryError) { null }
        if (finalBitmap == null) { toast(AppLang.t("ساخت تصویر نهایی ممکن نشد (حافظه کم است)", "The final image couldn't be created (low memory)")); return }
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
                if (!dir.exists() && !dir.mkdirs()) throw IllegalStateException(AppLang.t("پوشهٔ ذخیره‌سازی ساخته نشد", "The storage folder couldn't be created"))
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
                    if (!ok) throw IllegalStateException(AppLang.t("تبدیل فایل ناموفق بود", "File conversion failed"))
                }
                file = f
            }
            savedMark = workMark()
            showSavedDialog(file, mime, isSticker)
        } catch (e: Exception) {
            toast(AppLang.t("خطا در ذخیرهٔ فایل: ${e.message}", "Error saving the file: ${e.message}"))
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
        val baseItems = if (isSticker) arrayOf(AppLang.t("ارسال به عکس‌های دریافتی من", "Send to my received images"), AppLang.t("اشتراک‌گذاری", "Share"), AppLang.t("بستن", "Close"))
        else arrayOf(AppLang.t("ارسال به عکس‌های دریافتی من", "Send to my received images"), AppLang.t("اشتراک‌گذاری", "Share"), AppLang.t("ذخیره در گالری گوشی", "Save to phone gallery"), AppLang.t("بستن", "Close"))
        val items = if (mime.startsWith("image/") || mime.startsWith("video/")) baseItems.dropLast(1).toTypedArray() + arrayOf(AppLang.t("چاپ", "Print"), AppLang.t("بستن", "Close")) else baseItems
        AlertDialog.Builder(this)
            .setTitle(if (isSticker) AppLang.t("استیکر ذخیره شد", "Sticker saved") else AppLang.t("عکس ذخیره شد", "Image saved"))
            .setMessage(file.name)
            .setItems(items) { _, which ->
                when (items[which]) {
                    AppLang.t("ارسال به عکس‌های دریافتی من", "Send to my received images") -> sendToReceived(file)
                    AppLang.t("اشتراک‌گذاری", "Share") -> share(file, mime)
                    AppLang.t("چاپ", "Print") -> com.example.persianfontkeyboard.print.PrintHelper.onPrintFileClicked(this, file)
                    AppLang.t("ذخیره در گالری گوشی", "Save to phone gallery") -> saveToGallery(file, mime)
                }
            }.showPersian()
    }

    private fun sendToReceived(file: File) {
        try {
            val receivedDir = ImageStudioLibraryActivity.receivedDir(this)
            if (!receivedDir.exists() && !receivedDir.mkdirs()) error(AppLang.t("ساخت پوشه ناموفق بود", "Creating the folder failed"))
            var target = File(receivedDir, file.name)
            var counter = 1
            while (target.exists()) { target = File(receivedDir, "${file.nameWithoutExtension}_$counter.${file.extension}"); counter++ }
            file.inputStream().use { input -> FileOutputStream(target).use { output -> input.copyTo(output) } }
            toast(AppLang.t("به عکس‌های دریافتی من ارسال شد", "Sent to my received images"))
        } catch (e: Exception) {
            toast(AppLang.t("ارسال ناموفق بود: ${e.message}", "Sending failed: ${e.message}"))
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
            startActivity(Intent.createChooser(send, AppLang.t("اشتراک‌گذاری", "Share")))
        } catch (_: Exception) {
            toast(AppLang.t("اشتراک‌گذاری انجام نشد", "Sharing wasn't possible"))
        }
    }

    private fun saveToGallery(file: File, mime: String) {
        if (Build.VERSION.SDK_INT < 29) {
            toast(AppLang.t("در این نسخهٔ اندروید از «اشتراک‌گذاری» برای ذخیره در گالری استفاده کنید", "On this Android version use “Share” to save to the gallery"))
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
            if (uri == null) { toast(AppLang.t("ذخیره ممکن نشد", "Saving wasn't possible")); return }
            try {
                val out = contentResolver.openOutputStream(uri) ?: error("no stream")
                out.use { o -> file.inputStream().use { it.copyTo(o) } }
            } catch (e: Exception) {
                contentResolver.delete(uri, null, null)
                throw e
            }
            contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            toast(AppLang.t("در گالری (Pictures/PersianKeyboard) ذخیره شد", "Saved to the gallery (Pictures/PersianKeyboard)"))
        } catch (_: Exception) {
            toast(AppLang.t("ذخیره در گالری ناموفق بود", "Saving to the gallery failed"))
        }
    }
}
