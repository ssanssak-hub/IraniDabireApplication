package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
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

    /**
     * کش: نتیجه‌ی «آیا فونت می‌تواند این codepoint را رسم کند؟»
     * کلید = codePoint، مقدار = true/false
     *
     * این کش با هر تغییر فونت پاک می‌شود.
     */
    private val renderableCache = HashMap<Int, Boolean>()

    /**
     * بیت‌مپ گلیف .notdef (کاراکتر ناموجود) به‌صورت پیکسل‌های خام.
     * با هر تغییر فونت دوباره محاسبه می‌شود.
     *
     * این تصویر مرجع برای تشخیص «گلیف ناموجود» استفاده می‌شود.
     */
    private var missingGlyphPixels: IntArray? = null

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

        // کش‌ها را پاک کن چون فونت عوض شده
        renderableCache.clear()
        missingGlyphPixels = null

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

    private fun displayLabel(
        codePoint: Int
    ): String {

        FRIENDLY_LABELS[codePoint]?.let { friendly ->

            return if (isRenderable(codePoint, friendly)) {
                friendly
            } else {
                ""
            }
        }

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

        return if (isRenderable(codePoint, label)) {
            label
        } else {
            ""
        }
    }

    /**
     * بررسی می‌کند که فونت فعلی واقعاً می‌تواند متن داده‌شده را رسم کند.
     *
     * استراتژی:
     *   ۱) اگر Paint.hasGlyph بگوید بله → قطعاً بله (سریع)
     *   ۲) اگر بگوید نه → با رندر واقعی مقایسه کن:
     *      الف) اگر شبیه گلیف .notdef بود → نه
     *      ب) اگر متفاوت بود → بله (hasGlyph اشتباه گفته)
     *
     * نتیجه در renderableCache کش می‌شود تا فقط یک‌بار
     * برای هر codePoint محاسبه شود.
     */
    private fun isRenderable(
        codePoint: Int,
        text: String
    ): Boolean {

        if (text.isEmpty()) return false

        renderableCache[codePoint]?.let {
            return it
        }

        val result = try {

            // مرحله ۱: سریع و مطمئن
            if (charPaint.hasGlyph(text)) {
                true
            } else {
                // مرحله ۲: hasGlyph گفت نه، ولی ممکن است اشتباه بگوید
                // با رندر واقعی بررسی کن
                !matchesMissingGlyph(text)
            }

        } catch (e: Exception) {
            false
        }

        renderableCache[codePoint] = result

        return result
    }

    /**
     * متن را به بیت‌مپ رندر می‌کند و با گلیف .notdef مقایسه می‌کند.
     *
     * اگر پیکسل‌های خروجی دقیقاً برابر گلیف .notdef بودند،
     * یعنی فونت این کاراکتر را ندارد.
     */
    private fun matchesMissingGlyph(
        text: String
    ): Boolean {

        return try {

            val targetPixels =
                renderTextToPixels(text)

            val missingPixels =
                getMissingGlyphPixels()

            targetPixels.contentEquals(
                missingPixels
            )

        } catch (e: Exception) {

            // در صورت هر خطا، فرض می‌کنیم گلیف ناموجود است
            // تا کاراکتر عجیب نمایش داده نشود
            false
        }
    }

    /**
     * یک رشته را روی یک بیت‌مپ کوچک رندر می‌کند و
     * پیکسل‌های خام آن را برمی‌گرداند.
     *
     * از Paint و Typeface یکسان با renderableCache استفاده
     * می‌کند تا مقایسه‌ها پایدار باشند.
     */
    private fun renderTextToPixels(
        text: String
    ): IntArray {

        val size = 32

        val bitmap =
            Bitmap.createBitmap(
                size,
                size,
                Bitmap.Config.ALPHA_8
            )

        val canvas = Canvas(bitmap)

        canvas.drawColor(0)

        val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = fontTypeface
                textSize = size * 0.7f
                color = 0xFF000000.toInt()
                textAlign = Paint.Align.CENTER
            }

        canvas.drawText(
            text,
            size / 2f,
            size * 0.75f,
            paint
        )

        val pixels = IntArray(size * size)

        bitmap.getPixels(
            pixels,
            0,
            size,
            0,
            0,
            size,
            size
        )

        bitmap.recycle()

        return pixels
    }

    /**
     * پیکسل‌های مرجع گلیف .notdef را برمی‌گرداند.
     *
     * U+10FFFF (آخرین codePoint مجاز یونیکد) تقریباً در هیچ فونتی
     * وجود ندارد، پس رندر آن معادل گلیف .notdef فونت است.
     *
     * نتیجه برای جلوگیری از محاسبه‌ی دوباره کش می‌شود.
     */
    private fun getMissingGlyphPixels(): IntArray {

        missingGlyphPixels?.let {
            return it
        }

        val text = "\uDBFF\uDFFF"

        val pixels = renderTextToPixels(text)

        missingGlyphPixels = pixels

        return pixels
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
