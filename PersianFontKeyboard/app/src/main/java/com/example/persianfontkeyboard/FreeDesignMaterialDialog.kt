package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * پنجرهٔ «متریال» در طراحی آزاد:
 *  - کلید روشن/خاموش (خاموش = همان رنگ و تنظیمات فعلی قلم)
 *  - متریال‌های آماده + متریال‌های من (افزودن عکس/فایل از گوشی، تغییر نام، حذف)
 *  - تنظیم اندازه، چرخش، سایه‌روشن، ترکیب رنگ، حرکت بافت و حالت کشیده
 *  - پیش‌نمایش زنده با قلم فعلی (ثابت، متحرک یا سه‌بعدی)
 */
class FreeDesignMaterialDialog(
    private val activity: AppCompatActivity,
    private val canvas: FreeDesignCanvasView,
    private val requestPick: () -> Unit,
    private val onApplied: () -> Unit
) {
    private var enabled = false
    private var spec = MaterialSpec("m_gold")
    private var dialog: AlertDialog? = null

    private lateinit var preview: ImageView
    private lateinit var userGrid: GridLayout
    private val cells = HashMap<String, View>()
    private var previewBmp: Bitmap? = null

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density + 0.5f).toInt()
    private fun txt() = ThemeManager.themeColor(activity, R.attr.appText)
    private fun sub() = ThemeManager.themeColor(activity, R.attr.appSecondaryText)

    fun show() {
        cells.clear()
        val st = FreeDesignMaterials.loadSettings(activity)
        enabled = st.enabled
        spec = st.spec
        if (FreeDesignMaterials.bitmapFor(activity, spec.id) == null) spec = spec.copy(id = "m_gold")

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        // کلید روشن/خاموش
        root.addView(SwitchCompat(activity).apply {
            text = AppLang.t("استفاده از متریال روی قلم‌ها", "Use material on pens")
            textSize = 15f
            setTextColor(txt())
            isChecked = enabled
            setOnCheckedChangeListener { _, on -> enabled = on; renderPreview() }
        })
        root.addView(TextView(activity).apply {
            text = AppLang.t("روشن: ضربه‌های تازه با متریال انتخابی کشیده می‌شوند (قلم ثابت، متحرک و سه‌بعدی).\n", "On: new strokes are drawn with the chosen material (fixed, animated and 3D pens).\n") +
                AppLang.t("خاموش: همان رنگ و تنظیمات فعلی قلم. ضربه‌های قبلی تغییر نمی‌کنند.", "Off: the pen's current color and settings. Earlier strokes don't change.")
            textSize = 11f
            setTextColor(sub())
            setPadding(0, dp(2), 0, dp(8))
        })

        preview = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0xFF2B2F36.toInt()) }
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(96)))

        root.addView(section(AppLang.t("متریال‌های آماده", "Ready materials")))
        val builtGrid = newGrid()
        root.addView(builtGrid)
        root.addView(section(AppLang.t("متریال‌های من", "My materials")))
        userGrid = newGrid()
        root.addView(userGrid)

        root.addView(section(AppLang.t("تنظیم متریال", "Material settings")))
        slider(root, AppLang.t("اندازهٔ بافت", "Texture size"), 10, 400, spec.scalePct, { AppLang.t("${faCount(it)}٪", "${faCount(it)}%") }) { spec = spec.copy(scalePct = it) }
        slider(root, AppLang.t("چرخش بافت", "Texture rotation"), 0, 359, spec.angleDeg, { "${faCount(it)}°" }) { spec = spec.copy(angleDeg = it) }
        slider(root, AppLang.t("حفظ سایه‌روشن و برجستگی قلم", "Keep the pen's shading and relief"), 0, 100, spec.shadePct, { AppLang.t("${faCount(it)}٪", "${faCount(it)}%") }) { spec = spec.copy(shadePct = it) }
        slider(root, AppLang.t("ترکیب با رنگ قلم", "Blend with the pen color"), 0, 100, spec.tintPct, { AppLang.t("${faCount(it)}٪", "${faCount(it)}%") }) { spec = spec.copy(tintPct = it) }
        slider(root, AppLang.t("حرکت بافت (قلم متحرک و سه‌بعدی)", "Texture motion (animated and 3D pen)"), 0, 100, spec.scrollPct, { if (it == 0) AppLang.t("ثابت", "Static") else AppLang.t("${faCount(it)}٪", "${faCount(it)}%") }) { spec = spec.copy(scrollPct = it) }
        root.addView(SwitchCompat(activity).apply {
            text = AppLang.t("کشیدن عکس روی هر خط (به‌جای کاشی‌وار)", "Stretch a photo over each line (instead of tiling)")
            textSize = 13f
            setTextColor(txt())
            isChecked = spec.stretch
            setOnCheckedChangeListener { _, on -> spec = spec.copy(stretch = on); renderPreview() }
        })

        val d = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("متریال قلم", "Pen material"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                FreeDesignMaterials.saveSettings(activity, enabled, spec)
                canvas.materialEnabled = enabled
                canvas.materialSpec = spec
                onApplied()
            }
            .setNeutralButton(AppLang.t("تنظیم مجدد", "Reset"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dialog = d
        d.showStyled()
        // «تنظیم مجدد» بدون بستن پنجره
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            spec = MaterialSpec(spec.id)
            d.dismiss()
            FreeDesignMaterials.saveSettings(activity, enabled, spec)
            canvas.materialEnabled = enabled
            canvas.materialSpec = spec
            onApplied()
            show()
        }

        fillBuiltIns(builtGrid)
        rebuildUserGrid()
        renderPreview()
        startPreviewLoop()
    }

    // ---------- ساخت اجزا ----------

    private fun section(t: String) = TextView(activity).apply {
        text = t
        textSize = 13f
        setTextColor(txt())
        setPadding(0, dp(12), 0, dp(4))
    }

    private fun newGrid() = GridLayout(activity).apply { columnCount = 4 }

    private fun slider(
        root: LinearLayout, label: String, min: Int, max: Int, value: Int,
        fmt: (Int) -> String, onChange: (Int) -> Unit
    ) {
        val tv = TextView(activity).apply {
            text = "$label: ${fmt(value)}"
            textSize = 12f
            setTextColor(sub())
            setPadding(0, dp(6), 0, 0)
        }
        val bar = SeekBar(activity).apply {
            this.max = max - min
            progress = value - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    tv.text = "$label: ${fmt(p + min)}"
                    if (fromUser) { onChange(p + min); renderPreview() }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        root.addView(tv)
        root.addView(bar)
    }

    private fun cell(m: DesignMaterial?, label: String, onClick: () -> Unit, onLong: (() -> Unit)?): Pair<LinearLayout, ImageView> {
        val img = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0x22000000)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(3), dp(3), dp(3), dp(3))
            isClickable = true
            setOnClickListener { onClick() }
            if (onLong != null) setOnLongClickListener { onLong(); true }
        }
        box.addView(img, LinearLayout.LayoutParams(dp(62), dp(62)))
        box.addView(TextView(activity).apply {
            text = label
            textSize = 10f
            gravity = Gravity.CENTER
            maxLines = 1
            setTextColor(sub())
        }, LinearLayout.LayoutParams(dp(66), -2))
        return box to img
    }

    private fun addCell(grid: GridLayout, v: View) {
        grid.addView(v, GridLayout.LayoutParams().apply {
            width = 0
            height = GridLayout.LayoutParams.WRAP_CONTENT
            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            setMargins(dp(2), dp(2), dp(2), dp(2))
        })
    }

    private fun fillBuiltIns(grid: GridLayout) {
        val pending = ArrayList<Pair<String, ImageView>>()
        for (m in FreeDesignMaterials.builtIns) {
            val (box, img) = cell(m, m.title, { select(m.id) }, null)
            cells[m.id] = box
            addCell(grid, box)
            pending.add(m.id to img)
        }
        loadThumbs(pending)
        refreshSelection()
    }

    private fun rebuildUserGrid() {
        cells.keys.filter { !FreeDesignMaterials.isBuiltIn(it) }.forEach { cells.remove(it) }
        userGrid.removeAllViews()
        // دکمهٔ افزودن
        val (addBox, addImg) = cell(null, AppLang.t("افزودن", "Add"), { requestPick() }, null)
        addImg.setImageDrawable(FreeDesignIcons.icon(activity, FreeDesignIcons.Icon.MATERIAL, txt(), sizeDp = 28))
        addImg.scaleType = ImageView.ScaleType.CENTER
        addCell(userGrid, addBox)

        val pending = ArrayList<Pair<String, ImageView>>()
        for (m in FreeDesignMaterials.userMaterials(activity)) {
            val (box, img) = cell(m, m.title, { select(m.id) }, { userMenu(m) })
            cells[m.id] = box
            addCell(userGrid, box)
            pending.add(m.id to img)
        }
        loadThumbs(pending)
        refreshSelection()
    }

    private fun loadThumbs(items: List<Pair<String, ImageView>>) {
        val px = dp(62)
        thread {
            for ((id, img) in items) {
                val bmp = FreeDesignMaterials.thumbnail(activity, id, px) ?: continue
                img.post { if (dialog?.isShowing == true) img.setImageBitmap(bmp) }
            }
        }
    }

    private fun userMenu(m: DesignMaterial) {
        AlertDialog.Builder(activity)
            .setTitle(m.title)
            .setItems(arrayOf(AppLang.t("تغییر نام", "Rename"), AppLang.t("حذف", "Delete"))) { _, which ->
                if (which == 0) renameDialog(m) else {
                    AlertDialog.Builder(activity)
                        .setMessage(AppLang.t("متریال «${m.title}» حذف شود؟ ضربه‌هایی که قبلاً با آن کشیده‌اید در پروژه می‌مانند.", "Delete the material “${m.title}”? Strokes you drew with it stay in the project."))
                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                            FreeDesignMaterials.delete(activity, m.id)
                            if (spec.id == m.id) spec = spec.copy(id = "m_gold")
                            rebuildUserGrid()
                            renderPreview()
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showStyled()
                }
            }
            .showStyled()
    }

    private fun renameDialog(m: DesignMaterial) {
        val et = android.widget.EditText(activity).apply { setText(m.title); setSelection(text.length) }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("نام متریال", "Material name"))
            .setView(et)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                FreeDesignMaterials.rename(activity, m.id, et.text.toString())
                rebuildUserGrid()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun select(id: String) {
        spec = spec.copy(id = id)
        enabled = true
        refreshSelection()
        renderPreview()
    }

    private fun refreshSelection() {
        for ((id, v) in cells) {
            v.background = if (id == spec.id) GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(2), 0xFF29B6F6.toInt())
            } else null
        }
    }

    /** نتیجهٔ انتخاب فایل/عکس از گوشی. */
    fun onPicked(uris: List<Uri>) {
        thread {
            var last: DesignMaterial? = null
            var count = 0
            for (u in uris) {
                val m = FreeDesignMaterials.importUri(activity, u)
                if (m != null) { last = m; count++ }
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (count == 0) {
                    Toast.makeText(activity, AppLang.t("خواندن عکس ممکن نشد", "Reading the photo wasn't possible"), Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                Toast.makeText(activity, AppLang.t("${faCount(count)} متریال اضافه شد", "${faCount(count)} materials were added"), Toast.LENGTH_SHORT).show()
                if (dialog?.isShowing == true) {
                    last?.let { spec = spec.copy(id = it.id); enabled = true }
                    rebuildUserGrid()
                    renderPreview()
                }
            }
        }
    }

    // ---------- پیش‌نمایش ----------

    private fun currentPen(): DesignPen =
        if (canvas.pen.kind == PenKind.ERASER) FreeDesignPens.default else canvas.pen

    private fun renderPreview() {
        val w = dp(300)
        val h = dp(96)
        var bmp = previewBmp
        if (bmp == null) { bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); previewBmp = bmp }
        val c = Canvas(bmp)
        c.drawColor(0xFF2B2F36.toInt())

        val pen = currentPen()
        val pts = ArrayList<StrokePoint>()
        for (i in 0..40) {
            val f = i / 40f
            pts.add(StrokePoint(w * (0.08f + 0.84f * f), h / 2f + sin(f * 2f * PI.toFloat() * 1.2f) * h * 0.2f, i * 16L, 1f))
        }
        val size = h * 0.24f
        val animated = pen.id.startsWith("anim_")
        val clock = if (animated) SystemClock.uptimeMillis() else -1L
        val look = if (canvas.useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else canvas.penStyle
        val draw = { cc: Canvas, style: PenColorStyle ->
            FreeDesignPens.animClockMs = clock
            try {
                FreeDesignPens.drawStyled(cc, pts, pen, style, size, 255, Random(11))
            } finally {
                FreeDesignPens.animClockMs = -1L
            }
        }
        try {
            val ok = enabled && FreeDesignMaterials.drawWithMaterial(activity, c, w, h, pts, size, spec, clock, look, draw)
            if (!ok) draw(c, look)
        } catch (_: Throwable) {
        }
        preview.setImageBitmap(bmp)
        preview.invalidate()
    }

    private fun startPreviewLoop() {
        if (!currentPen().id.startsWith("anim_")) return
        val loop = object : Runnable {
            override fun run() {
                if (dialog?.isShowing != true) return
                renderPreview()
                preview.postDelayed(this, 80L)
            }
        }
        preview.postDelayed(loop, 80L)
    }
}
