package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * پنجرهٔ «سه‌بعدی‌سازی قلم‌ها» در طراحی آزاد:
 *  - کلید روشن/خاموش (خاموش = همان حالت فعلی قلم‌ها)
 *  - برجستگی، گردی، ضخامت، جهت نور، براقی و سایهٔ زمین
 *  - پیش‌نمایش زنده با قلم فعلی (ثابت، متحرک یا سه‌بعدی) که آرام مثل ورق می‌چرخد
 *  - اعمال یا برداشتن روی همهٔ ضربه‌های موجود
 */
class FreeDesignReliefDialog(
    private val activity: AppCompatActivity,
    private val canvas: FreeDesignCanvasView,
    private val onApplied: () -> Unit
) {
    private var enabled = false
    private var spec = ReliefSpec()
    private var dialog: AlertDialog? = null

    private lateinit var preview: ImageView
    private var previewBmp: Bitmap? = null

    private fun dp(v: Int) = (v * activity.resources.displayMetrics.density + 0.5f).toInt()
    private fun txt() = ThemeManager.themeColor(activity, R.attr.appText)
    private fun sub() = ThemeManager.themeColor(activity, R.attr.appSecondaryText)

    fun show() {
        val st = FreeDesignRelief.loadSettings(activity)
        enabled = st.enabled
        spec = st.spec

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }

        root.addView(SwitchCompat(activity).apply {
            text = "سه‌بعدی‌کردن قلم‌ها"
            textSize = 15f
            setTextColor(txt())
            isChecked = enabled
            setOnCheckedChangeListener { _, on -> enabled = on; renderPreview() }
        })
        root.addView(TextView(activity).apply {
            text = "روشن: ضربه‌های تازه با برجستگی و ضخامت کشیده می‌شوند و مثل یک ورق با ابزار چرخش لمسی می‌چرخند " +
                "(قلم ثابت، متحرک و سه‌بعدی). خاموش: همان حالت فعلی قلم‌ها. ضربه‌های قبلی تغییر نمی‌کنند، مگر با دکمه‌های پایین."
            textSize = 11f
            setTextColor(sub())
            setPadding(0, dp(2), 0, dp(8))
        })

        preview = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0xFF2B2F36.toInt()) }
        }
        root.addView(preview, LinearLayout.LayoutParams(-1, dp(110)))

        root.addView(section("برجستگی و ضخامت"))
        slider(root, "برجستگی (باد‌شدگی)", 0, 100, spec.inflatePct, { "${faCount(it)}٪" }) { spec = spec.copy(inflatePct = it) }
        slider(root, "گردی و نرمی", 0, 100, spec.roundPct, { "${faCount(it)}٪" }) { spec = spec.copy(roundPct = it) }
        slider(root, "ضخامت", 0, 100, spec.depthPct, { if (it == 0) "بدون ضخامت" else "${faCount(it)}٪" }) { spec = spec.copy(depthPct = it) }

        root.addView(section("نور و سایه"))
        slider(root, "جهت نور", 0, 359, spec.lightDeg, { "${faCount(it)}°" }) { spec = spec.copy(lightDeg = it) }
        slider(root, "براقی", 0, 100, spec.glossPct, { "${faCount(it)}٪" }) { spec = spec.copy(glossPct = it) }
        slider(root, "سایهٔ زمین", 0, 100, spec.shadowPct, { if (it == 0) "بدون سایه" else "${faCount(it)}٪" }) { spec = spec.copy(shadowPct = it) }

        root.addView(section("روی ضربه‌های موجود"))
        root.addView(Button(activity).apply {
            text = "اعمال روی همهٔ ضربه‌های موجود"
            setOnClickListener {
                canvas.applyReliefToAll(spec)
                Toast.makeText(activity, "روی همهٔ ضربه‌ها اعمال شد", Toast.LENGTH_SHORT).show()
                onApplied()
            }
        })
        root.addView(Button(activity).apply {
            text = "برداشتن از همهٔ ضربه‌ها (برگشت به حالت قبل)"
            setOnClickListener {
                canvas.applyReliefToAll(null)
                Toast.makeText(activity, "سه‌بعدی‌سازی از همهٔ ضربه‌ها برداشته شد", Toast.LENGTH_SHORT).show()
                onApplied()
            }
        })
        root.addView(TextView(activity).apply {
            text = "محدودیت: این توهم سه‌بعدی است، نه هندسهٔ واقعی؛ با چرخش زیاد، خط مثل یک ورق دیده می‌شود. " +
                "روی قلم‌های متحرک و طولانی رندر سنگین‌تر است و کیفیت خودکار محدود می‌شود. " +
                "قلم‌های سه‌بعدیِ مش‌دار چرخش را همان‌طور که بودند حفظ می‌کنند و فقط برجستگی و ضخامت می‌گیرند."
            textSize = 11f
            setTextColor(sub())
            setPadding(0, dp(8), 0, 0)
        })

        val d = AlertDialog.Builder(activity)
            .setTitle("سه‌بعدی‌سازی قلم‌ها")
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton("اعمال") { _, _ -> commit() }
            .setNeutralButton("تنظیم مجدد", null)
            .setNegativeButton("انصراف", null)
            .create()
        dialog = d
        d.showStyled()
        // «تنظیم مجدد» بدون بستن پنجره‌ی اصلی: مقدارها پیش‌فرض می‌شوند و پنجره دوباره باز می‌شود
        d.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            spec = ReliefSpec()
            d.dismiss()
            commit()
            show()
        }

        renderPreview()
        startPreviewLoop()
    }

    private fun commit() {
        FreeDesignRelief.saveSettings(activity, enabled, spec)
        canvas.reliefEnabled = enabled
        canvas.reliefSpec = spec
        onApplied()
    }

    // ---------- اجزا ----------

    private fun section(t: String) = TextView(activity).apply {
        text = t
        textSize = 13f
        setTextColor(txt())
        setPadding(0, dp(12), 0, dp(4))
    }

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

    // ---------- پیش‌نمایش ----------

    private fun currentPen(): DesignPen =
        if (canvas.pen.kind == PenKind.ERASER) FreeDesignPens.default else canvas.pen

    private fun renderPreview() {
        val w = dp(300)
        val h = dp(110)
        var bmp = previewBmp
        if (bmp == null) { bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); previewBmp = bmp }
        val c = Canvas(bmp)
        c.drawColor(0xFF2B2F36.toInt())

        val pen = currentPen()
        val pts = ArrayList<StrokePoint>()
        for (i in 0..40) {
            val f = i / 40f
            pts.add(StrokePoint(w * (0.1f + 0.8f * f), h / 2f + sin(f * 2f * PI.toFloat() * 1.2f) * h * 0.18f, i * 16L, 1f))
        }
        val size = h * 0.22f
        val animated = pen.id.startsWith("anim_")
        val clock = if (animated) SystemClock.uptimeMillis() else -1L
        val look = if (canvas.useDefaultPenStyle) FreeDesignColors.defaultFor(pen) else canvas.penStyle
        val render = { cc: Canvas ->
            FreeDesignPens.animClockMs = clock
            try {
                FreeDesignPens.drawStyled(cc, pts, pen, look, size, 255, Random(11))
            } finally {
                FreeDesignPens.animClockMs = -1L
            }
        }
        try {
            // ورق به‌آرامی حول محور عمودی و کمی افقی تاب می‌خورد تا حالت سه‌بعدی دیده شود
            val rot = if (FreeDesign3DRotate.is3D(pen)) null else {
                val t = SystemClock.uptimeMillis() / 1000.0
                FreeDesign3DRotate.rotated(null, (sin(t * 1.3) * 0.5).toFloat(), (sin(t * 0.9) * 0.18).toFloat(), 0f)
            }
            val ok = enabled && FreeDesignRelief.draw(c, w, h, pts, size, spec, rot, true, null, render)
            if (!ok) render(c)
        } catch (_: Throwable) {
        }
        preview.setImageBitmap(bmp)
        preview.invalidate()
    }

    private fun startPreviewLoop() {
        val loop = object : Runnable {
            override fun run() {
                if (dialog?.isShowing != true) return
                if (enabled) renderPreview()
                preview.postDelayed(this, 70L)
            }
        }
        preview.postDelayed(loop, 70L)
    }
}
