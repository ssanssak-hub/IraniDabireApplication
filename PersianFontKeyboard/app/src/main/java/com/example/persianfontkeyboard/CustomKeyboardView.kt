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
 * کیبورد سفارشی که به‌جای کیبورد پیش‌فرض سیستم نمایش داده می‌شود.
 * هر کلید با فونت دلخواه (fontTypeface) رسم می‌شود، نه با فونت سیستم.
 */
class CustomKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    companion object {
        const val KEY_BACKSPACE = "⌫"
        const val KEY_SPACE = "␣"
        const val KEY_ENTER = "⏎"
        const val KEY_SHIFT_NUMBERS = "۱۲۳"
        const val KEY_SHIFT_LETTERS = "الف"
    }

    interface KeyboardListener {
        fun onCharacter(text: String)
        fun onBackspace()
        fun onEnter()
    }

    var listener: KeyboardListener? = null
    private var fontTypeface: Typeface? = null

    // چیدمان الفبایی ساده (به ترتیب حروف الفبای فارسی)
    private val lettersRows = listOf(
        listOf("ا", "ب", "پ", "ت", "ث", "ج", "چ", "ح"),
        listOf("خ", "د", "ذ", "ر", "ز", "ژ", "س", "ش"),
        listOf("ص", "ض", "ط", "ظ", "ع", "غ", "ف", "ق"),
        listOf("ک", "گ", "ل", "م", "ن", "و", "ه", "ی"),
        listOf(KEY_SHIFT_NUMBERS, "آ", "،", "؟", KEY_SPACE, KEY_SPACE, "!", ".", KEY_BACKSPACE)
    )

    private val numbersRows = listOf(
        listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹", "۰"),
        listOf("(", ")", "-", "_", "/", ":", ";", "\"", "'", "@"),
        listOf(KEY_SHIFT_LETTERS, "،", "؟", KEY_SPACE, KEY_SPACE, "!", ".", KEY_BACKSPACE)
    )

    private var showingNumbers = false
    private fun currentRows(): List<List<String>> = if (showingNumbers) numbersRows else lettersRows

    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val keyPressedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C9D3FF")
        style = Paint.Style.FILL
    }
    private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#D0D3DC")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#1C2536")
        textAlign = Paint.Align.CENTER
    }

    // مستطیل هر کلید برای تشخیص لمس، به همراه متن آن کلید
    private data class KeyRect(val rect: RectF, val label: String)

    private var keyRects = mutableListOf<KeyRect>()
    private var pressedKey: KeyRect? = null

    fun setFontTypeface(tf: Typeface) {
        fontTypeface = tf
        textPaint.typeface = tf
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutKeys()
    }

    private fun layoutKeys() {
        keyRects.clear()
        val rows = currentRows()
        val rowCount = rows.size
        if (width == 0 || height == 0 || rowCount == 0) return
        val rowHeight = height.toFloat() / rowCount
        val padding = 4f

        for ((rowIndex, row) in rows.withIndex()) {
            val colCount = row.size
            val keyWidth = width.toFloat() / colCount
            val top = rowIndex * rowHeight + padding
            val bottom = (rowIndex + 1) * rowHeight - padding
            for ((colIndex, label) in row.withIndex()) {
                val left = colIndex * keyWidth + padding
                val right = (colIndex + 1) * keyWidth - padding
                keyRects.add(KeyRect(RectF(left, top, right, bottom), label))
            }
        }
        // اندازه‌ی متن متناسب با ارتفاع ردیف
        textPaint.textSize = rowHeight * 0.42f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        for (key in keyRects) {
            val paint = if (key == pressedKey) keyPressedPaint else keyPaint
            canvas.drawRoundRect(key.rect, 12f, 12f, paint)
            canvas.drawRoundRect(key.rect, 12f, 12f, keyStrokePaint)

            val displayLabel = when (key.label) {
                KEY_SPACE -> ""
                else -> key.label
            }
            if (displayLabel.isNotEmpty()) {
                val fm = textPaint.fontMetrics
                val cx = key.rect.centerX()
                val cy = key.rect.centerY() - (fm.ascent + fm.descent) / 2f
                canvas.drawText(displayLabel, cx, cy, textPaint)
            }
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
                if (current != pressedKey) {
                    pressedKey = current
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val target = pressedKey
                pressedKey = null
                invalidate()
                if (target != null) {
                    handleKeyPress(target.label)
                }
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

    private fun handleKeyPress(label: String) {
        when (label) {
            KEY_BACKSPACE -> listener?.onBackspace()
            KEY_ENTER -> listener?.onEnter()
            KEY_SPACE -> listener?.onCharacter(" ")
            KEY_SHIFT_NUMBERS -> {
                showingNumbers = true
                layoutKeys()
            }
            KEY_SHIFT_LETTERS -> {
                showingNumbers = false
                layoutKeys()
            }
            else -> listener?.onCharacter(label)
        }
    }
}
