package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * «اعمال قلم روی متن»: دستهٔ قلم (ثابت / متحرک / سه‌بعدی متحرک / سه‌بعدی ثابت)، قلم، حالت (خط مرکزی یا دورِ حروف)
 * و ضخامت. هر تغییر همان لحظه روی متن دیده می‌شود. اگر قلمی به کاتالوگ اضافه یا از آن حذف شود فهرست
 * همین‌جا خودکار تازه می‌شود و متن با قلم جدید دوباره رندر می‌شود.
 */
object BrushTextPenDialog {

    private enum class Cat { FIXED, ANIMATED, ANIM3D, STATIC3D }

    private fun pensOf(cat: Cat): List<DesignPen> = FreeDesignPens.all.filter { p ->
        if (p.kind == PenKind.ERASER) return@filter false
        when (cat) {
            Cat.FIXED -> !p.id.startsWith("anim_") && !FreeDesignPens3DStatic.has(p.id)
            Cat.ANIMATED -> p.id.startsWith("anim_") && !p.id.startsWith("anim_3d_")
            Cat.ANIM3D -> p.id.startsWith("anim_3d_")
            Cat.STATIC3D -> FreeDesignPens3DStatic.has(p.id)
        }
    }

    private fun catOf(id: String): Cat = when {
        FreeDesignPens3DStatic.has(id) -> Cat.STATIC3D
        id.startsWith("anim_3d_") -> Cat.ANIM3D
        id.startsWith("anim_") -> Cat.ANIMATED
        else -> Cat.FIXED
    }

    /** منحنی و افکت متن؛ فقط وقتی داده شود (ویرایشگر اصلی) پنجره این دو کنترل را هم نشان می‌دهد. */
    class Extras(var curve: Float, var fxName: String, val onChange: (curve: Float, fxName: String) -> Unit) {
        /** مسیرِ «متن روی مسیر» (خالی = بدون مسیر) و دامنهٔ آن؛ [onPath] هر تغییر را می‌گیرد. */
        var path: String = ""
        var pathAmp: Float = 1f
        var onPath: ((String, Float) -> Unit)? = null
        /** خوانش متن (صدای کاربر یا موتور گفتار)؛ [onNarration] هر تغییر را می‌گیرد. null = دکمهٔ خوانش نشان داده نمی‌شود. */
        var narration: TextNarration? = null
        var textProvider: (() -> String)? = null
        var onNarration: ((TextNarration?) -> Unit)? = null
    }

    /** ذخیره و اعمال «سبک‌های ذخیره‌شده»؛ [pick] تابعِ بستن پنجره را می‌گیرد (بعد از اعمال سبک، پنجره بسته می‌شود). */
    class StyleHooks(val save: () -> Unit, val pick: (dismiss: () -> Unit) -> Unit)

    /**
     * پیش‌نمایش ساده و مستقل از صفحه: یک خط موجی با همان قلم (برای جاهایی که نوار قلم طراحی آزاد نیست).
     * قلم‌های متحرک با ساعتِ همین لحظه کشیده می‌شوند؛ پنجره هر چند ده میلی‌ثانیه دوباره صدایش می‌زند تا زنده دیده شوند.
     */
    fun simplePreview(activity: AppCompatActivity, pen: DesignPen): Bitmap {
        val d = activity.resources.displayMetrics.density
        val w = (84 * d).toInt()
        val h = (44 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        val pts = ArrayList<StrokePoint>()
        val n = 28
        for (i in 0..n) {
            val t = i / n.toFloat()
            pts.add(StrokePoint(w * (0.1f + 0.8f * t), h * (0.5f + 0.28f * Math.sin(t * 6.28).toFloat()), (t * 600).toLong(), 1f))
        }
        val col = ThemeManager.themeColor(activity, R.attr.appText)
        val animated = pen.id.startsWith("anim_")
        val now = SystemClock.uptimeMillis()
        FreeDesignPens.animClockMs = if (animated) now else -1L
        val seed = if (animated) ((now / FreeDesignPens.animSeedStep(pen)).toInt() xor pen.id.hashCode()) else 7
        try {
            FreeDesignPens.drawStyled(c, pts, pen, PenColorStyle.solid(col), 5f * d, 255, kotlin.random.Random(seed))
        } catch (_: Throwable) {
        } finally {
            FreeDesignPens.animClockMs = -1L
        }
        return bmp
    }

    /**
     * @param current مشخصات فعلیِ متن (null = بدون قلم)
     * @param preview پیش‌نمایش هر قلم (همان تصویرهای نوار قلم)
     * @param onChange هر تغییر؛ null یعنی قلم برداشته شد
     */
    fun show(
        activity: AppCompatActivity,
        current: BrushTextSpec?,
        preview: (DesignPen) -> Bitmap,
        currentMaterial: MaterialSpec?,
        currentRelief: ReliefSpec?,
        extras: Extras? = null,
        hooks: StyleHooks? = null,
        onChange: (BrushTextSpec?) -> Unit
    ) {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density + 0.5f).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        val subColor = ThemeManager.themeColor(activity, R.attr.appSecondaryText)

        var spec: BrushTextSpec? = current
        // حالت اولِ متن برای دکمهٔ «مقایسه با قبل»
        val origSpec: BrushTextSpec? = current
        val origCurve = extras?.curve ?: 0f
        val origFx = extras?.fxName ?: "NONE"
        val origPath = extras?.path ?: ""
        val origPathAmp = extras?.pathAmp ?: 1f
        var dlgRef: AlertDialog? = null
        var cat = current?.let { catOf(it.penId) } ?: Cat.ANIMATED

        val title = TextView(activity).apply {
            textSize = 12f
            setTextColor(subColor)
            setPadding(0, dp(4), 0, dp(4))
        }
        val grid = GridLayout(activity).apply { columnCount = 3 }
        val scroll = ScrollView(activity)
        scroll.addView(grid)
        val catRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val catButtons = HashMap<Cat, Button>()
        val modeRow = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        val widthBar = SeekBar(activity).apply { max = 280 }
        val widthLabel = TextView(activity).apply { textSize = 12f; setTextColor(subColor) }

        fun emit(s: BrushTextSpec?) { spec = s; onChange(s) }

        // ---- پیش‌نمایشِ زندهٔ قلم‌های متحرک (دو‌بعدی و سه‌بعدی): تصویرِ سلول‌های دیده‌شده مدام تازه می‌شود
        val liveCells = ArrayList<Pair<DesignPen, ImageView>>()
        val tickHandler = Handler(Looper.getMainLooper())
        val visRect = Rect()
        var ticking = false
        val ticker = object : Runnable {
            override fun run() {
                if (activity.isFinishing || activity.isDestroyed) { ticking = false; return }
                for ((pen, img) in liveCells) {
                    // سلولی که در نمای اسکرول دیده نمی‌شود دوباره رسم نمی‌شود (سبک ماندن)
                    if (!img.isShown || !img.getGlobalVisibleRect(visRect)) continue
                    val b = try { preview(pen) } catch (_: Throwable) { null }
                    if (b != null && !b.isRecycled) img.setImageBitmap(b)
                }
                if (liveCells.isNotEmpty()) tickHandler.postDelayed(this, 70L) else ticking = false
            }
        }
        fun startTicker() {
            if (!ticking && liveCells.isNotEmpty()) { ticking = true; tickHandler.post(ticker) }
        }

        fun refreshGrid() {
            grid.removeAllViews()
            liveCells.clear()
            val pens = pensOf(cat)
            title.text = AppLang.t("${pens.size} قلم", "${pens.size} pens")
            for ((k, b) in catButtons) b.alpha = if (k == cat) 1f else 0.55f
            for (pen in pens) {
                val cell = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(4), dp(4), dp(4))
                    val sel = spec?.penId == pen.id
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setColor(if (sel) 0x3342A5F5 else Color.TRANSPARENT)
                        if (sel) setStroke(dp(2), 0xFF42A5F5.toInt())
                    }
                }
                // قلم متحرک: خودِ تصویرِ زنده نگه داشته می‌شود (کپی ثابت نمی‌شود)؛ بقیه یک بار کپی می‌شوند
                val live = pen.id.startsWith("anim_")
                val bmp = try {
                    val raw = preview(pen)
                    if (live) raw else raw.copy(Bitmap.Config.ARGB_8888, false)
                } catch (_: Throwable) { null }
                if (bmp != null) {
                    val img = ImageView(activity).apply { setImageBitmap(bmp) }
                    cell.addView(img, LinearLayout.LayoutParams(dp(84), dp(44)))
                    if (live) liveCells.add(pen to img)
                }
                cell.addView(TextView(activity).apply {
                    text = pen.title.substringAfter(": ", pen.title).ifBlank { pen.title } +
                        (if (PenSoundStore.isActive(activity, pen.id)) " 🔊" else "")
                    textSize = 9f
                    maxLines = 2
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                }, LinearLayout.LayoutParams(dp(84), -2))
                cell.setOnClickListener {
                    val base = spec ?: BrushTextSpec(pen.id)
                    // چرخش (آیکون چرخش سه‌بعدی) برای قلم سه‌بعدی و دوبعدی هر دو کار می‌کند؛ با عوض‌کردن قلم حفظ می‌شود
                    emit(base.copy(penId = pen.id, rot3d = base.rot3d))
                    // صدای قلم (اگر وویس گذاشته باشید) هنگام انتخاب پیش‌شنیده می‌شود
                    PenSoundPlayer.playOnce(activity, pen.id)
                    refreshGrid()
                }
                // نگه‌داشتن روی قلم: ضبط/انتخاب صدا برای همین قلم
                // hold = preview the sound without selecting; keep holding = sound settings
                PenSoundPreview.attach(activity, cell, { pen.id }) {
                    PenSoundDialog.showForPen(activity, pen.id, pen.title) { refreshGrid() }
                }
                grid.addView(cell, GridLayout.LayoutParams().apply {
                    width = dp(92); height = GridLayout.LayoutParams.WRAP_CONTENT
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                })
            }
            startTicker()
        }

        fun cb(c: Cat, fa: String, en: String) {
            val b = Button(activity).apply {
                text = AppLang.t(fa, en)
                isAllCaps = false
                textSize = 10f
                setOnClickListener { cat = c; refreshGrid() }
            }
            catButtons[c] = b
            catRow.addView(b, LinearLayout.LayoutParams(0, -2, 1f))
        }
        cb(Cat.FIXED, "قلم ثابت", "Fixed")
        cb(Cat.ANIMATED, "قلم متحرک", "Animated")
        cb(Cat.ANIM3D, "سه‌بعدی متحرک", "Animated 3D")
        cb(Cat.STATIC3D, "سه‌بعدی ثابت", "Fixed 3D")

        fun refreshMode() {
            val m = spec?.mode ?: BrushTextSpec.MODE_CENTER
            for (i in 0 until modeRow.childCount) modeRow.getChildAt(i).alpha = if (i == m) 1f else 0.55f
        }
        fun mb(mode: Int, fa: String, en: String) {
            modeRow.addView(Button(activity).apply {
                text = AppLang.t(fa, en)
                isAllCaps = false
                textSize = 11f
                setOnClickListener {
                    val s = spec
                    if (s != null) emit(s.copy(mode = mode)) else emit(BrushTextSpec(pensOf(cat).firstOrNull()?.id ?: "marker", mode))
                    refreshMode()
                }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        mb(BrushTextSpec.MODE_CENTER, "روی خط مرکزی حروف", "Along letter centerline")
        mb(BrushTextSpec.MODE_OUTLINE, "دورِ حروف", "Around letter outline")

        fun refreshWidth() {
            val wm = spec?.widthMul ?: 1f
            widthBar.progress = ((wm * 100f).toInt() - 20).coerceIn(0, 280)
            widthLabel.text = AppLang.t("ضخامت قلم: ${(wm * 100).toInt()}٪", "Pen width: ${(wm * 100).toInt()}%")
        }
        widthBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                val wm = (p + 20) / 100f
                widthLabel.text = AppLang.t("ضخامت قلم: ${(wm * 100).toInt()}٪", "Pen width: ${(wm * 100).toInt()}%")
                if (fromUser) spec?.let { emit(it.copy(widthMul = wm)) }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        fun ensure(): BrushTextSpec =
            spec ?: BrushTextSpec(pensOf(cat).firstOrNull()?.id ?: "marker")

        fun check(fa: String, en: String, initial: Boolean, apply: (Boolean) -> Boolean): android.widget.CheckBox {
            var reverting = false
            return android.widget.CheckBox(activity).apply {
                text = AppLang.t(fa, en)
                textSize = 12f
                setTextColor(textColor)
                isChecked = initial
                setOnCheckedChangeListener { btn, on ->
                    if (reverting) return@setOnCheckedChangeListener
                    // apply == false: امکانش نبود (مثلاً متریال روشن نیست)؛ تیک برمی‌گردد
                    if (!apply(on)) {
                        reverting = true
                        btn.isChecked = !on
                        reverting = false
                    }
                }
            }
        }

        val underBox = check("نمایش خودِ متن (و افکتش) زیر قلم", "Show the text itself (with its effect) under the pen", spec?.under == true) { on ->
            emit(ensure().copy(under = on)); true
        }
        val matBox = check("اعمال متریالِ روشن‌شده", "Apply the active material", spec?.material != null) { on ->
            if (on && currentMaterial == null) {
                android.widget.Toast.makeText(activity, AppLang.t("ابتدا متریال را در ابزارش روشن کنید", "Turn on a material in its tool first"), android.widget.Toast.LENGTH_SHORT).show()
                false
            } else {
                emit(ensure().copy(material = if (on) currentMaterial else null))
                if (on && extras != null && currentMaterial != null) {
                    // در ویرایشگر اصلی ابزار متریال نیست؛ همین‌جا می‌شود متریال را انتخاب کرد
                    val mats = FreeDesignMaterials.builtIns + FreeDesignMaterials.userMaterials(activity)
                    AlertDialog.Builder(activity)
                        .setTitle(AppLang.t("انتخاب متریال", "Choose a material"))
                        .setItems(mats.map { it.title }.toTypedArray()) { _, i ->
                            emit(ensure().copy(material = currentMaterial.copy(id = mats[i].id)))
                        }
                        .setNegativeButton(AppLang.t("همین متریال", "Keep this one"), null)
                        .show()
                }
                true
            }
        }
        val reliefBox = check("اعمال سه‌بعدی‌سازیِ روشن‌شده", "Apply the active 3D relief", spec?.relief != null) { on ->
            if (on && currentRelief == null) {
                android.widget.Toast.makeText(activity, AppLang.t("ابتدا سه‌بعدی‌سازی را در ابزارش روشن کنید", "Turn on 3D relief in its tool first"), android.widget.Toast.LENGTH_SHORT).show()
                false
            } else { emit(ensure().copy(relief = if (on) currentRelief else null)); true }
        }

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(4))
            // نگه‌داشتن این دکمه حالت اولِ متن را نشان می‌دهد و با رها کردن، تغییرات برمی‌گردند
            addView(Button(activity).apply {
                text = AppLang.t("👁 نگه دارید: نمایش قبل از تغییر", "👁 Hold to see the original")
                isAllCaps = false
                textSize = 11f
                setOnTouchListener { v, ev ->
                    when (ev.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            onChange(origSpec)
                            extras?.let { ex ->
                                ex.onChange(origCurve, origFx)
                                ex.onPath?.invoke(origPath, origPathAmp)
                            }
                            true
                        }
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                            onChange(spec)
                            extras?.let { ex ->
                                ex.onChange(ex.curve, ex.fxName)
                                ex.onPath?.invoke(ex.path, ex.pathAmp)
                            }
                            true
                        }
                        else -> true
                    }
                }
            }, LinearLayout.LayoutParams(-1, -2))
            addView(catRow, LinearLayout.LayoutParams(-1, -2))
            addView(title)
            addView(scroll, LinearLayout.LayoutParams(-1, (activity.resources.displayMetrics.heightPixels * 0.40f).toInt()))
            addView(modeRow, LinearLayout.LayoutParams(-1, -2))
            addView(widthLabel)
            addView(widthBar, LinearLayout.LayoutParams(-1, -2))
            addView(underBox)
            addView(matBox)
            addView(reliefBox)
            addView(Button(activity).apply {
                text = AppLang.t("🎚 صدای مخصوص این متن", "🎚 Sound for this text only")
                isAllCaps = false; textSize = 11f
                setOnClickListener {
                    val cur = spec
                    if (cur == null) {
                        android.widget.Toast.makeText(activity, AppLang.t("ابتدا یک قلم انتخاب کنید", "Select a pen first"), android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        PenSoundTools.pickSoundSource(activity, AppLang.t("صدای مخصوص این متن", "Sound for this text only")) { id ->
                            emit(cur.copy(soundPen = id))
                        }
                    }
                }
            }, LinearLayout.LayoutParams(-1, -2))
            addView(Button(activity).apply {
                text = AppLang.t("🔊 صدای قلم انتخاب‌شده", "🔊 Sound of the selected pen")
                isAllCaps = false; textSize = 11f
                setOnClickListener {
                    val id = spec?.penId
                    if (id == null) {
                        android.widget.Toast.makeText(activity, AppLang.t("ابتدا یک قلم انتخاب کنید", "Select a pen first"), android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        PenSoundDialog.showForPen(activity, id) { refreshGrid() }
                    }
                }
            }, LinearLayout.LayoutParams(-1, -2))
            addView(Button(activity).apply {
                text = AppLang.t("⏯ قطع/ادامهٔ صدای زمینه", "⏯ Pause/resume ambient sound")
                isAllCaps = false; textSize = 11f
                setOnClickListener { PenSoundDialog.toggleAmbient(activity) }
            }, LinearLayout.LayoutParams(-1, -2))
            if (hooks != null) {
                val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(Button(activity).apply {
                    text = AppLang.t("💾 ذخیرهٔ این سبک", "💾 Save this style")
                    isAllCaps = false; textSize = 11f
                    setOnClickListener { hooks.save() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(Button(activity).apply {
                    text = AppLang.t("📂 سبک‌های ذخیره‌شده", "📂 Saved styles")
                    isAllCaps = false; textSize = 11f
                    setOnClickListener { hooks.pick { dlgRef?.dismiss() } }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(row, LinearLayout.LayoutParams(-1, -2))
            }
            if (extras != null) {
                val curveLabel = TextView(activity).apply { textSize = 12f; setTextColor(subColor) }
                fun curveText(a: Float) {
                    curveLabel.text = AppLang.t("انحنای متن: ${a.toInt()}°", "Text curve: ${a.toInt()}°")
                }
                curveText(extras.curve)
                val curveBar = SeekBar(activity).apply {
                    max = 360
                    progress = (extras.curve + 180f).toInt().coerceIn(0, 360)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                            val a = (p - 180).toFloat()
                            curveText(a)
                            if (fromUser) { extras.curve = a; extras.onChange(a, extras.fxName) }
                        }
                        override fun onStartTrackingTouch(sb: SeekBar?) {}
                        override fun onStopTrackingTouch(sb: SeekBar?) {}
                    })
                }
                val fxBtn = Button(activity).apply {
                    isAllCaps = false
                    textSize = 12f
                    fun refreshLabel() {
                        text = AppLang.t("افکت متن: ", "Text effect: ") + TextEffectCatalog.fromName(extras.fxName).displayName
                    }
                    refreshLabel()
                    setOnClickListener {
                        val list = BrushTextEditor.effectChoices()
                        AlertDialog.Builder(activity)
                            .setTitle(AppLang.t("افکت متن", "Text effect"))
                            .setItems(list.map { it.displayName }.toTypedArray()) { _, i ->
                                extras.fxName = list[i].name
                                extras.onChange(extras.curve, extras.fxName)
                                refreshLabel()
                            }
                            .show()
                    }
                }
                val pathBtn = Button(activity).apply {
                    isAllCaps = false
                    textSize = 12f
                    fun refreshLabel() {
                        text = AppLang.t("متن روی مسیر: ", "Text on a path: ") + TextPathPresets.title(extras.path)
                    }
                    refreshLabel()
                    setOnClickListener {
                        TextPathDialog.show(activity, extras.path, extras.pathAmp) { k, a ->
                            extras.path = k; extras.pathAmp = a
                            extras.onPath?.invoke(k, a)
                            refreshLabel()
                        }
                    }
                }
                addView(curveLabel)
                addView(curveBar, LinearLayout.LayoutParams(-1, -2))
                addView(pathBtn, LinearLayout.LayoutParams(-1, -2))
                addView(fxBtn, LinearLayout.LayoutParams(-1, -2))
                if (extras.onNarration != null) {
                    val narrBtn = Button(activity).apply {
                        isAllCaps = false
                        textSize = 12f
                        fun refreshLabel() {
                            text = AppLang.t("🗣 خوانش متن: ", "🗣 Text narration: ") +
                                (if (extras.narration != null) AppLang.t("دارد", "on") else AppLang.t("ندارد", "off"))
                        }
                        refreshLabel()
                        setOnClickListener {
                            TextNarrationDialog.show(activity, extras.textProvider?.invoke().orEmpty(), extras.narration) { n ->
                                extras.narration = n
                                extras.onNarration?.invoke(n)
                                refreshLabel()
                            }
                        }
                    }
                    addView(narrBtn, LinearLayout.LayoutParams(-1, -2))
                }
            }
        }

        val listener: () -> Unit = {
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                // اگر قلم انتخابی حذف شده باشد، متن خودکار با قلم پیش‌فرض رسم می‌شود؛ فهرست هم تازه می‌شود
                refreshGrid()
            }
        }
        FreeDesignPens.addCatalogListener(listener)

        val dlg = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("اعمال قلم روی متن", "Apply a pen to the text"))
            .setView(root)
            .setPositiveButton(AppLang.t("تأیید", "OK"), null)
            .setNeutralButton(AppLang.t("برداشتن قلم از متن", "Remove pen from text")) { _, _ -> emit(null) }
            .create()
        dlg.setOnDismissListener {
            FreeDesignPens.removeCatalogListener(listener)
            tickHandler.removeCallbacks(ticker)
            ticking = false
            liveCells.clear()
        }
        dlgRef = dlg
        refreshGrid(); refreshMode(); refreshWidth()
        dlg.show()
    }
}
