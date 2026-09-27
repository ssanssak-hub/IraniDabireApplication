package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class CustomKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    sealed class KeyModel {

        data class Character(
            val text: String,
            val displayLabel: String = text
        ) : KeyModel()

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

        fun onScriptChanged(
            scriptName: String,
            scriptIndex: Int,
            totalScripts: Int
        )
    }

    companion object {

        private const val COLUMNS = 8

        private val FRIENDLY_LABELS = mapOf(

            0x0000 to "NUL",
            0x0008 to "BS",
            0x0009 to "TAB",
            0x000A to "LF",
            0x000D to "CR",
            0x001B to "ESC",

            0x0020 to "␣",
            0x00A0 to "NBSP",
            0x00AD to "SHY",

            0x061C to "ALM",

            0x200B to "ZWSP",
            0x200C to "نیم‌فاصله",
            0x200D to "ZWJ",

            0x200E to "LRM",
            0x200F to "RLM",

            0x202A to "LRE",
            0x202B to "RLE",
            0x202C to "PDF",
            0x202D to "LRO",
            0x202E to "RLO",

            0x2060 to "WJ",
            0x2061 to "F1",
            0x2062 to "F2",
            0x2063 to "F3",
            0x2064 to "F4",

            0x2066 to "LRI",
            0x2067 to "RLI",
            0x2068 to "FSI",
            0x2069 to "PDI",

            0xFEFF to "BOM"
        )
    }

    var listener: KeyboardListener? = null

    private var fontTypeface: Typeface =
        Typeface.DEFAULT

    private var scripts: List<ScriptBlock> =
        emptyList()

    private var currentScriptIndex = 0

    private val density =
        resources.displayMetrics.density

    private val keyHeightPx =
        density * 46f

    private val keyPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.keyboard_key)
            style = Paint.Style.FILL
        }

    private val keyPressedPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.keyboard_pressed)
            style = Paint.Style.FILL
        }

    private val keyStrokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.keyboard_stroke)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

    private val charPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.keyboard_text)
            textAlign = Paint.Align.CENTER
        }

    private val controlPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = context.getColor(R.color.keyboard_control)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

    private data class KeyRect(
        val rect: RectF,
        val model: KeyModel
    )

    private val keyRects =
        mutableListOf<KeyRect>()

    private var pressedKey: KeyRect? = null

    init {
        isFocusable = true
        importantForAccessibility =
            IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun setFontTypeface(tf: Typeface) {

        fontTypeface = tf

        charPaint.typeface = tf

        invalidate()
    }

    fun setScripts(
        newScripts: List<ScriptBlock>,
        preferredScriptName: String? = null
    ) {

        scripts = newScripts

        currentScriptIndex =
            preferredScriptName
                ?.let { name ->
                    scripts.indexOfFirst {
                        it.name == name
                    }
                }
                ?.takeIf { it >= 0 }
                ?: 0

        requestLayout()
        layoutKeys()
        notifyScriptChanged()
    }

    private fun notifyScriptChanged() {

        if (scripts.isEmpty()) return

        listener?.onScriptChanged(
            scripts[currentScriptIndex].name,
            currentScriptIndex,
            scripts.size
        )
    }

    /**
     * دکمه‌های پیش‌فرض همیشه در ابتدای کیبورد هستند.
     *
     * بنابراین حتی اگر فونت چند هزار Unicode داشته باشد،
     * Backspace / Enter / Space / تغییر خط همیشه قابل دسترسی است.
     */
    private fun defaultControlRows(): List<List<KeyModel>> {

        val rows = mutableListOf<List<KeyModel>>()

        rows += listOf(
            KeyModel.SwitchScriptPrev,
            KeyModel.SwitchScriptNext,
            KeyModel.Space,
            KeyModel.Enter,
            KeyModel.Backspace
        )

        return rows
    }

    private fun unicodeRows(): List<List<KeyModel>> {

        if (scripts.isEmpty()) {
            return emptyList()
        }

        val codePoints =
            scripts[currentScriptIndex].codePoints

        val rows =
            mutableListOf<List<KeyModel>>()

        var index = 0

        while (index < codePoints.size) {

            val end =
                minOf(
                    index + COLUMNS,
                    codePoints.size
                )

            val row =
                codePoints
                    .subList(index, end)
                    .map { cp ->

                        val text =
                            String(
                                Character.toChars(cp)
                            )

                        KeyModel.Character(
                            text = text,
                            displayLabel = displayLabel(cp)
                        )
                    }

            rows += row

            index = end
        }

        return rows
    }

    private fun currentRows(): List<List<KeyModel>> {

        /*
         * اول دکمه‌های پیش‌فرض
         * بعد Unicodeهای فونت
         */
        return defaultControlRows() +
                unicodeRows()
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int
    ) {

        val width =
            MeasureSpec.getSize(widthMeasureSpec)

        val rowCount =
            currentRows().size.coerceAtLeast(1)

        /*
         * دیگر ارتفاع را به 8 برابر ارتفاع صفحه محدود نمی‌کنیم.
         *
         * ScrollView بیرونی مسئول اسکرول است.
         */
        val desiredHeight =
            (rowCount * keyHeightPx).toInt()

        setMeasuredDimension(
            width,
            desiredHeight
        )
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int
    ) {

        super.onSizeChanged(
            w,
            h,
            oldw,
            oldh
        )

        layoutKeys()
    }

    private fun layoutKeys() {

        keyRects.clear()

        val rows =
            currentRows()

        if (width <= 0 || rows.isEmpty()) {
            invalidate()
            return
        }

        val padding = 4f

        for (
            rowIndex in rows.indices
        ) {

            val row =
                rows[rowIndex]

            val columnCount =
                row.size

            val keyWidth =
                width.toFloat() /
                        columnCount

            val top =
                rowIndex *
                        keyHeightPx +
                        padding

            val bottom =
                (rowIndex + 1) *
                        keyHeightPx -
                        padding

            for (
                columnIndex in row.indices
            ) {

                val left =
                    columnIndex *
                            keyWidth +
                            padding

                val right =
                    (columnIndex + 1) *
                            keyWidth -
                            padding

                keyRects += KeyRect(
                    rect = RectF(
                        left,
                        top,
                        right,
                        bottom
                    ),
                    model = row[columnIndex]
                )
            }
        }

        charPaint.textSize =
            keyHeightPx * 0.42f

        controlPaint.textSize =
            keyHeightPx * 0.24f

        invalidate()
    }

    override fun onDraw(
        canvas: Canvas
    ) {

        super.onDraw(canvas)

        for (key in keyRects) {

            val bgPaint =
                if (key === pressedKey) {
                    keyPressedPaint
                } else {
                    keyPaint
                }

            canvas.drawRoundRect(
                key.rect,
                12f,
                12f,
                bgPaint
            )

            canvas.drawRoundRect(
                key.rect,
                12f,
                12f,
                keyStrokePaint
            )

            val (
                label,
                paint
            ) = labelAndPaintFor(
                key.model
            )

            if (label.isNotEmpty()) {

                val fm =
                    paint.fontMetrics

                val centerX =
                    key.rect.centerX()

                val centerY =
                    key.rect.centerY() -
                            (fm.ascent +
                                    fm.descent) / 2f

                canvas.drawText(
                    label,
                    centerX,
                    centerY,
                    paint
                )
            }
        }
    }

    /**
     * برچسب دکمه را با در نظر گرفتن این که فونت فعلی
     * واقعاً می‌تواند آن را رسم کند یا نه، می‌سازد.
     *
     * اگر فونت گلیف واقعی نداشته باشد، رشته‌ی خالی برگردانده
     * می‌شود تا به‌جای گلیف .notdef (که به شکل کاراکترهای عجیب
     * مثل «a۹۳+» دیده می‌شود)، دکمه خالی بماند؛ ولی ساختار
     * کیبورد و قابلیت لمس دکمه حفظ شود.
     */
    private fun displayLabel(
        codePoint: Int
    ): String {

        // ۱) لیبل‌های دوستانه از پیش تعریف‌شده
        FRIENDLY_LABELS[codePoint]?.let { friendly ->

            return if (canRender(friendly)) {
                friendly
            } else {
                ""
            }
        }

        // ۲) ساخت متن لیبل بر اساس نوع کاراکتر
        val label: String =
            when (Character.getType(codePoint)) {

                Character.CONTROL.toInt(),
                Character.FORMAT.toInt(),
                Character.SURROGATE.toInt(),
                Character.UNASSIGNED.toInt(),
                Character.SPACE_SEPARATOR.toInt(),
                Character.LINE_SEPARATOR.toInt(),
                Character.PARAGRAPH_SEPARATOR.toInt() -> {

                    "U+%04X".format(codePoint)
                }

                /*
                 * نشانه‌های ترکیبی (مثل اعراب فارسی/عربی یا نشانه‌های اوستایی)
                 * به‌تنهایی و بدون یک حرف پایه، در اکثر فونت‌ها نامرئی یا
                 * گنگ دیده می‌شوند. دایره‌ی نقطه‌چین (U+25CC) پایه‌ی استاندارد
                 * یونیکد برای نمایش مجزای این نشانه‌هاست، پس فقط برای برچسب
                 * روی دکمه اضافه می‌شود؛ متنی که هنگام لمس درج می‌شود بدون
                 * تغییر باقی می‌ماند (فقط خود نشانه).
                 */
                Character.NON_SPACING_MARK.toInt(),
                Character.COMBINING_SPACING_MARK.toInt(),
                Character.ENCLOSING_MARK.toInt() -> {

                    "\u25CC" + String(
                        Character.toChars(codePoint)
                    )
                }

                else -> {

                    String(
                        Character.toChars(codePoint)
                    )
                }
            }

        // ۳) اگر فونت نمی‌تواند این لیبل را رسم کند، خالی برگردان
        return if (canRender(label)) {
            label
        } else {
            ""
        }
    }

    /**
     * بررسی می‌کند که آیا فونت فعلی گلیف واقعی برای رشته‌ی
     * داده‌شده دارد یا فقط به .notdef اشاره می‌کند.
     *
     * Paint.hasGlyph از API 23 به بعد در دسترس است و
     * منبع حقیقت برای «قابل رسم بودن یا نبودن» یک کاراکتر
     * در فونت است.
     */
    private fun canRender(text: String): Boolean {

        if (text.isEmpty()) {
            return false
        }

        return try {
            charPaint.hasGlyph(text)
        } catch (e: Exception) {
            // در صورت بروز هر خطای غیرمنتظره، محافظه‌کارانه
            // فرض می‌کنیم قابل رسم نیست تا گلیف .notdef دیده نشود.
            false
        }
    }

    private fun labelAndPaintFor(
        model: KeyModel
    ): Pair<String, Paint> {

        return when (model) {

            is KeyModel.Character ->
                model.displayLabel to charPaint

            KeyModel.Space ->
                "فاصله" to controlPaint

            KeyModel.Backspace ->
                "⌫" to controlPaint

            KeyModel.Enter ->
                "⏎" to controlPaint

            KeyModel.SwitchScriptNext ->
                "خط ▶" to controlPaint

            KeyModel.SwitchScriptPrev ->
                "◀ خط" to controlPaint
        }
    }

    override fun onInitializeAccessibilityNodeInfo(
        info: android.view.accessibility.AccessibilityNodeInfo
    ) {

        super.onInitializeAccessibilityNodeInfo(info)

        info.className =
            "android.widget.Keyboard"

        info.contentDescription =
            if (scripts.isNotEmpty()) {

                "کیبورد Unicode، خط ${scripts[currentScriptIndex].name}. دکمه‌های عملیاتی در ابتدای کیبورد قرار دارند."

            } else {

                "کیبورد Unicode"
            }
    }

    override fun onTouchEvent(
        event: MotionEvent
    ): Boolean {

        val x = event.x
        val y = event.y

        when (event.action) {

            MotionEvent.ACTION_DOWN -> {

                pressedKey =
                    keyRects.firstOrNull {
                        it.rect.contains(x, y)
                    }

                invalidate()

                return true
            }

            MotionEvent.ACTION_MOVE -> {

                val current =
                    keyRects.firstOrNull {
                        it.rect.contains(x, y)
                    }

                if (current !== pressedKey) {

                    pressedKey = current

                    invalidate()
                }

                return true
            }

            MotionEvent.ACTION_UP -> {

                val target =
                    pressedKey

                pressedKey = null

                invalidate()

                if (target != null) {
                    handleKeyPress(
                        target.model
                    )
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

    private fun handleKeyPress(
        model: KeyModel
    ) {

        when (model) {

            is KeyModel.Character -> {

                listener?.onCharacter(
                    model.text
                )
            }

            KeyModel.Space -> {

                listener?.onCharacter(" ")
            }

            KeyModel.Backspace -> {

                listener?.onBackspace()
            }

            KeyModel.Enter -> {

                listener?.onEnter()
            }

            KeyModel.SwitchScriptNext -> {

                if (scripts.isNotEmpty()) {

                    currentScriptIndex =
                        (
                            currentScriptIndex + 1
                        ) % scripts.size

                    requestLayout()
                    layoutKeys()
                    notifyScriptChanged()
                }
            }

            KeyModel.SwitchScriptPrev -> {

                if (scripts.isNotEmpty()) {

                    currentScriptIndex =
                        (
                            currentScriptIndex - 1 +
                                    scripts.size
                        ) % scripts.size

                    requestLayout()
                    layoutKeys()
                    notifyScriptChanged()
                }
            }
        }
    }
}
