package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * کیبورد سفارشی که به‌جای کیبورد سیستم نمایش داده می‌شود.
 * چیدمان کلیدها ثابت نیست: از لیست «خط»هایی (ScriptBlock) که از خود فایل فونت
 * استخراج شده‌اند ساخته می‌شود، پس با عوض شدن فونت خودش به‌روز می‌شود.
 * دو دکمه‌ی «◀ خط» و «خط ▶» بین خط‌های مختلف (عربی/فارسی، لاتین، سیریلیک و...) به ترتیب
 * به عقب و به جلو جابه‌جا می‌کنند.
 */
class CustomKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    sealed class KeyModel {
        data class Character(val text: String, val displayLabel: String = text) : KeyModel()
        object Space : KeyModel()
        object Backspace : KeyModel()
        object Enter : KeyModel()
        object SwitchScriptNext : KeyModel()
        object SwitchScriptPrev : KeyModel()
    }

    interface KeyboardListener {
        fun onCharacter(text: String)
        fun onBackspace()
        fun onEnter()
        fun onScriptChanged(scriptName: String, scriptIndex: Int, totalScripts: Int)
    }

    companion object {
        private const val COLUMNS = 8

        // چند کاراکتر نامرئی/فرمت‌دهنده که اگر داخل فونت باشند، به‌جای گلیف خالی،
        // یک برچسب خوانا نشونشون می‌ده (خود کاراکتر واقعی هنگام تایپ درج می‌شه)
        private val FRIENDLY_LABELS = mapOf(
            0x0000 to "NUL", 0x0008 to "BS", 0x0009 to "TAB", 0x000A to "LF",
            0x000D to "CR", 0x001B to "ESC", 0x0020 to "␣",
            0x00A0 to "NBSP", 0x00AD to "SHY",
            0x061C to "ALM", 0x200B to "ZWSP", 0x200C to "نیم‌فاصله",
            0x200D to "ZWJ", 0x200E to "LRM", 0x200F to "RLM",
            0x202A to "LRE", 0x202B to "RLE", 0x202C to "PDF",
            0x202D to "LRO", 0x202E to "RLO", 0x2060 to "WJ",
            0x2061 to "F1", 0x2062 to "F2", 0x2063 to "F3", 0x2064 to "F4",
            0x2066 to "LRI", 0x2067 to "RLI", 0x2068 to "FSI", 0x2069 to "PDI",
            0xFEFF to "BOM"
        )
    }

    var listener: KeyboardListener? = null
    private var fontTypeface: Typeface = Typeface.DEFAULT
    private var scripts: List<ScriptBlock> = emptyList()
    private var currentScriptIndex: Int = 0

    private val keyHeightPx: Float by lazy { resources.displayMetrics.density * 46f }

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_key)
        style = Paint.Style.FILL
    }
    private val keyPressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_pressed)
        style = Paint.Style.FILL
    }
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_stroke)
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val charPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_text)
        textAlign = Paint.Align.CENTER
    }
    private val controlPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.keyboard_control)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    private data class KeyRect(val rect: RectF, val model: KeyModel)
    private val keyRects = mutableListOf<KeyRect>()
    private var pressedKey: KeyRect? = null

    init {
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun setFontTypeface(tf: Typeface) {
        fontTypeface = tf
        charPaint.typeface = tf
        invalidate()
    }

    /** بعد از خواندن فونت و پیدا کردن یونیکدهای پشتیبانی‌شده فراخوانی می‌شود.
     *  اگر preferredScriptName داده شود و در فونت جدید هم موجود باشد، همان
     *  خط انتخاب می‌شود (برای به‌خاطر سپردن آخرین خط بین اجراهای برنامه). */
    fun setScripts(newScripts: List<ScriptBlock>, preferredScriptName: String? = null) {
        scripts = newScripts
        currentScriptIndex = preferredScriptName
            ?.let { name -> scripts.indexOfFirst { it.name == name } }
            ?.takeIf { it >= 0 }
            ?: 0
        requestLayout()
        layoutKeys()
        notifyScriptChanged()
    }

    private fun notifyScriptChanged() {
        if (scripts.isNotEmpty()) {
            listener?.onScriptChanged(scripts[currentScriptIndex].name, currentScriptIndex, scripts.size)
        }
    }

    private fun currentRows(): List<List<KeyModel>> {
        val rows = mutableListOf<List<KeyModel>>()
        if (scripts.isNotEmpty()) {
            val codePoints = scripts[currentScriptIndex].codePoints
            var i = 0
            while (i < codePoints.size) {
                val chunk = codePoints.subList(i, minOf(i + COLUMNS, codePoints.size))
                rows.add(chunk.map { cp ->
                    val text = String(Character.toChars(cp))
                    KeyModel.Character(text, displayLabel(cp))
                })
                i += COLUMNS
            }
        }
        // ردیف کنترلی همیشه در پایین است: خط قبلی/بعدی، فاصله، اینتر، بک‌اسپیس
        rows.add(
            listOf(
                KeyModel.SwitchScriptPrev,
                KeyModel.SwitchScriptNext,
                KeyModel.Space,
                KeyModel.Enter,
                KeyModel.Backspace
            )
        )
        return rows
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val rowCount = currentRows().size.coerceAtLeast(1)
        // ScrollView بیرونی مسئول اسکرول است؛ اینجا فقط ارتفاع واقعی محتوا را می‌سازیم.
        val desiredHeight = (rowCount * keyHeightPx).toInt().coerceAtMost((resources.displayMetrics.heightPixels * 8f).toInt())
        setMeasuredDimension(width, desiredHeight)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys()
    }

    private fun layoutKeys() {
        keyRects.clear()
        val rows = currentRows()
        if (width == 0 || rows.isEmpty()) {
            invalidate()
            return
        }
        val padding = 4f

        for ((rowIndex, row) in rows.withIndex()) {
            val colCount = row.size
            val keyWidth = width.toFloat() / colCount
            val top = rowIndex * keyHeightPx + padding
            val bottom = (rowIndex + 1) * keyHeightPx - padding
            for ((colIndex, model) in row.withIndex()) {
                val left = colIndex * keyWidth + padding
                val right = (colIndex + 1) * keyWidth - padding
                keyRects.add(KeyRect(RectF(left, top, right, bottom), model))
            }
        }
        charPaint.textSize = keyHeightPx * 0.42f
        controlPaint.textSize = keyHeightPx * 0.24f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (key in keyRects) {
            val bgPaint = if (key === pressedKey) keyPressedPaint else keyPaint
            canvas.drawRoundRect(key.rect, 12f, 12f, bgPaint)
            canvas.drawRoundRect(key.rect, 12f, 12f, keyStrokePaint)

            val (label, paintToUse) = labelAndPaintFor(key.model)
            if (label.isNotEmpty()) {
                val fm = paintToUse.fontMetrics
                val cx = key.rect.centerX()
                val cy = key.rect.centerY() - (fm.ascent + fm.descent) / 2f
                canvas.drawText(label, cx, cy, paintToUse)
            }
        }
    }

    private fun displayLabel(codePoint: Int): String {
        FRIENDLY_LABELS[codePoint]?.let { return it }
        val type = Character.getType(codePoint)
        return when (type) {
            Character.CONTROL.toInt(),
            Character.FORMAT.toInt(),
            Character.SURROGATE.toInt(),
            Character.UNASSIGNED.toInt() -> "U+%04X".format(codePoint)
            Character.SPACE_SEPARATOR.toInt(),
            Character.LINE_SEPARATOR.toInt(),
            Character.PARAGRAPH_SEPARATOR.toInt() -> "U+%04X".format(codePoint)
            else -> String(Character.toChars(codePoint))
        }
    }

    private fun labelAndPaintFor(model: KeyModel): Pair<String, Paint> = when (model) {
        is KeyModel.Character -> model.displayLabel to charPaint
        KeyModel.Space -> "فاصله" to controlPaint
        KeyModel.Backspace -> "⌫" to controlPaint
        KeyModel.Enter -> "⏎" to controlPaint
        KeyModel.SwitchScriptNext -> "خط ▶" to controlPaint
        KeyModel.SwitchScriptPrev -> "◀ خط" to controlPaint
    }

    override fun onInitializeAccessibilityNodeInfo(info: android.view.accessibility.AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.Keyboard"
        info.contentDescription = if (scripts.isNotEmpty()) {
            "کیبورد سفارشی، خط ${scripts[currentScriptIndex].name}. برای درج نویسه‌ها کلیدهای صفحه را لمس کنید."
        } else {
            "کیبورد سفارشی"
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                pressedKey = keyRects.firstOrNull { it.rect.contains(x, y) }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val current = keyRects.firstOrNull { it.rect.contains(x, y) }
                if (current !== pressedKey) {
                    pressedKey = current
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val target = pressedKey
                pressedKey = null
                invalidate()
                if (target != null) handleKeyPress(target.model)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedKey = null
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleKeyPress(model: KeyModel) {
        when (model) {
            is KeyModel.Character -> listener?.onCharacter(model.text)
            KeyModel.Space -> listener?.onCharacter(" ")
            KeyModel.Backspace -> listener?.onBackspace()
            KeyModel.Enter -> listener?.onEnter()
            KeyModel.SwitchScriptNext -> {
                if (scripts.isNotEmpty()) {
                    currentScriptIndex = (currentScriptIndex + 1) % scripts.size
                    requestLayout()
                    layoutKeys()
                    notifyScriptChanged()
                }
            }
            KeyModel.SwitchScriptPrev -> {
                if (scripts.isNotEmpty()) {
                    currentScriptIndex = (currentScriptIndex - 1 + scripts.size) % scripts.size
                    requestLayout()
                    layoutKeys()
                    notifyScriptChanged()
                }
            }
        }
    }
}
