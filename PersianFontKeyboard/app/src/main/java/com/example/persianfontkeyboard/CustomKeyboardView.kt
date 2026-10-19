package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import android.widget.Toast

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

        /** برچسب ابتدای ردیف «محبوب‌ها / اخیر»؛ قابل لمس نیست. */
        data class Marker(val label: String) : KeyModel()

        /** جای خالی برای پر کردن ردیف‌های میان‌بُر؛ نه کشیده می‌شود، نه لمس می‌شود. */
        object Blank : KeyModel()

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
            color = ThemeManager.themeColor(context, R.attr.keyboardKey)
            style = Paint.Style.FILL
        }

    private val keyPressedPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ThemeManager.themeColor(context, R.attr.keyboardPressed)
            style = Paint.Style.FILL
        }

    private val keyStrokePaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ThemeManager.themeColor(context, R.attr.keyboardStroke)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }

    private val charPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ThemeManager.themeColor(context, R.attr.keyboardText)
            textAlign = Paint.Align.CENTER
        }

    private val controlPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ThemeManager.themeColor(context, R.attr.keyboardControl)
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

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f

    /** اگر لمس طولانی کاراکتر را ستاره‌دار کرد، رها کردن انگشت نباید دوباره آن را درج کند. */
    private var longPressConsumed = false

    private val longPressRunnable = Runnable {
        val key = pressedKey ?: return@Runnable
        val model = key.model
        if (model is KeyModel.Character) {
            longPressConsumed = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            val nowFavorite = QuickCharsManager.toggleFavorite(context, model.text)
            Toast.makeText(
                context,
                if (nowFavorite) "به محبوب‌ها اضافه شد" else "از محبوب‌ها برداشته شد",
                Toast.LENGTH_SHORT
            ).show()
            refreshQuickRows()
        }
    }

    /** رفتن به خط بعدی (همان دکمهٔ «خط ▶»)؛ برای نوار میانبرها. */
    fun nextScript() = handleKeyPress(KeyModel.SwitchScriptNext)

    /** رفتن به خط قبلی (همان دکمهٔ «◀ خط»)؛ برای نوار میانبرها. */
    fun prevScript() = handleKeyPress(KeyModel.SwitchScriptPrev)

    /** ردیف‌های میان‌بُر عوض شده‌اند (مثلاً بعد از درج کاراکتر یا ستاره‌دار کردن). */
    fun refreshQuickRows() {
        requestLayout()
        layoutKeys()
    }

    init {
        isFocusable = false
        isFocusableInTouchMode = false
        importantForAccessibility =
            IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun setFontTypeface(tf: Typeface) {

        fontTypeface = tf

        charPaint.typeface = tf

        invalidate()
    }

    /** رنگ کاراکترهای قابل درج در کیبورد؛ دکمه‌های کنترلی رنگ مستقل خود را دارند. */
    fun setCharacterTextColor(color: Int) {
        baseCharColor = color
        charPaint.color = color
        invalidate()
    }

    /** ظاهر «تنظیمات منو اصلی» روی کلیدها (فونت، اندازه، ضخامت، رنگ، سایه). */
    class MenuLook(
        val face: Typeface?,
        val bold: Boolean,
        val solid: Int?,
        val gradient: IntArray?,
        val shadowRadius: Float,
        val sizeFactor: Float,
        /** فونت منو روی نویسه‌های کلیدها هم بنشیند (فقط وقتی کاربر «اعمال کامل» را زده)؛ وگرنه فقط روی برچسب‌های کنترلی. */
        val fontOnKeys: Boolean
    )

    private var menuLook: MenuLook? = null
    private var baseCharColor: Int = ThemeManager.themeColor(context, R.attr.keyboardText)
    private val baseControlColor: Int = ThemeManager.themeColor(context, R.attr.keyboardControl)
    private var lookShaderW = -1

    fun setMenuLook(look: MenuLook?) {
        menuLook = look
        lookShaderW = -1
        invalidate()
    }

    private fun applyLookToPaints() {
        val look = menuLook
        val charSize = keyHeightPx * 0.42f
        val ctlSize = keyHeightPx * 0.24f
        if (look == null) {
            charPaint.typeface = fontTypeface ?: charPaint.typeface
            charPaint.color = baseCharColor
            charPaint.shader = null
            charPaint.setShadowLayer(0f, 0f, 0f, 0)
            charPaint.textSize = charSize
            controlPaint.typeface = Typeface.DEFAULT_BOLD
            controlPaint.color = baseControlColor
            controlPaint.shader = null
            controlPaint.setShadowLayer(0f, 0f, 0f, 0)
            controlPaint.textSize = ctlSize
            return
        }
        val style = if (look.bold) Typeface.BOLD else Typeface.NORMAL
        val keyFace = if (look.fontOnKeys && look.face != null) look.face else fontTypeface
        charPaint.typeface = if (look.bold && keyFace != null) Typeface.create(keyFace, Typeface.BOLD) else keyFace
        controlPaint.typeface = Typeface.create(look.face ?: Typeface.DEFAULT, if (look.face == null || look.bold) Typeface.BOLD else style)
        charPaint.textSize = charSize * look.sizeFactor
        controlPaint.textSize = ctlSize * look.sizeFactor
        val color = look.solid ?: look.gradient?.firstOrNull()
        charPaint.color = color ?: baseCharColor
        controlPaint.color = color ?: baseControlColor
        if (look.gradient != null && width > 0) {
            if (lookShaderW != width) {
                lookShaderW = width
                val sh = android.graphics.LinearGradient(
                    0f, 0f, width.toFloat(), 0f, look.gradient, null, android.graphics.Shader.TileMode.MIRROR
                )
                charPaint.shader = sh
                controlPaint.shader = sh
            }
        } else {
            charPaint.shader = null
            controlPaint.shader = null
        }
        val r = look.shadowRadius
        charPaint.setShadowLayer(r, 0.6f * r, 0.6f * r, if (r > 0f) 0xCC000000.toInt() else 0)
        controlPaint.setShadowLayer(r, 0.6f * r, 0.6f * r, if (r > 0f) 0xCC000000.toInt() else 0)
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

    /** توضیح زیر نام خط فعلی (خالی اگر ندارد). */
    fun currentScriptNote(): String =
        scripts.getOrNull(currentScriptIndex)?.note.orEmpty()

    /** خط فعلی کیبورد، یا null اگر هنوز بارگذاری نشده. */
    fun currentScript(): ScriptBlock? =
        scripts.getOrNull(currentScriptIndex)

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

    private fun quickRow(marker: String, chars: List<String>): List<KeyModel>? {

        if (chars.isEmpty()) return null

        val row = mutableListOf<KeyModel>(KeyModel.Marker(marker))

        for (text in chars.take(COLUMNS - 1)) {
            row += KeyModel.Character(text = text, displayLabel = text)
        }

        while (row.size < COLUMNS) {
            row += KeyModel.Blank
        }

        return row
    }

    private fun quickRows(): List<List<KeyModel>> {

        val rows = mutableListOf<List<KeyModel>>()

        quickRow("★", QuickCharsManager.favorites(context))?.let { rows += it }
        quickRow("اخیر", QuickCharsManager.recents(context))?.let { rows += it }

        return rows
    }

    private fun currentRows(): List<List<KeyModel>> {

        /*
         * اول دکمه‌های پیش‌فرض
         * بعد Unicodeهای فونت
         * در آخر کاراکترهای محبوب و اخیر (اگر چیزی در آن‌ها باشد)
         */
        return defaultControlRows() +
                unicodeRows() +
                quickRows()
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

        applyLookToPaints()

        for (key in keyRects) {

            if (key.model is KeyModel.Blank) continue

            val bgPaint =
                if (key === pressedKey) {
                    keyPressedPaint
                } else {
                    keyPaint
                }

            if (key.model !is KeyModel.Marker) {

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
            }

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

        /*
         * همیشه خودِ کاراکتر واقعی نمایش داده می‌شود، بدون هیچ جایگزینی
         * (نه کد یونیکد، نه اسم اختصاری، نه دایره‌ی نقطه‌چین). اگر فونت برای
         * این کدپوینت گلیف قابل‌دیدنی نداشته باشد، دکمه طبیعتاً خالی دیده
         * می‌شود؛ همین رفتار عمداً خواسته شده است. متنی که با لمس دکمه درج
         * می‌شود (KeyModel.Character.text) از این تابع کاملاً مستقل است و
         * همیشه خودِ کاراکتر صحیح را درج می‌کند.
         */
        return String(
            Character.toChars(
                codePoint
            )
        )
    }

    private fun labelAndPaintFor(
        model: KeyModel
    ): Pair<String, Paint> {

        return when (model) {

            is KeyModel.Character ->
                model.displayLabel to charPaint

            is KeyModel.Marker ->
                model.label to controlPaint

            KeyModel.Blank ->
                "" to controlPaint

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

                removeCallbacks(longPressRunnable)
                longPressConsumed = false
                downX = x
                downY = y

                pressedKey =
                    keyRects.firstOrNull {
                        it.rect.contains(x, y)
                    }

                if (pressedKey?.model is KeyModel.Character) {
                    postDelayed(
                        longPressRunnable,
                        ViewConfiguration.getLongPressTimeout().toLong()
                    )
                }

                invalidate()

                return true
            }

            MotionEvent.ACTION_MOVE -> {

                // اگر انگشت کشیده شد، یعنی کاربر در حال اسکرول است؛ هیچ کاراکتری نباید درج شود.
                if (pressedKey != null &&
                    (Math.abs(x - downX) > touchSlop || Math.abs(y - downY) > touchSlop)
                ) {

                    removeCallbacks(longPressRunnable)

                    pressedKey = null

                    invalidate()
                }

                return true
            }

            MotionEvent.ACTION_UP -> {

                removeCallbacks(longPressRunnable)

                val target =
                    pressedKey

                pressedKey = null

                invalidate()

                if (longPressConsumed) {
                    longPressConsumed = false
                    return true
                }

                if (target != null) {
                    handleKeyPress(
                        target.model
                    )
                }

                return true
            }

            MotionEvent.ACTION_CANCEL -> {

                removeCallbacks(longPressRunnable)
                longPressConsumed = false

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

                // پهلوی کتابی راست‌به‌چپ است؛ نویسه‌های بخش دوم آن باید راست‌به‌چپ درج شوند
                listener?.onCharacter(
                    BookPahlavi.forInsert(model.text)
                )

                QuickCharsManager.addRecent(context, model.text)
                refreshQuickRows()
            }

            is KeyModel.Marker, KeyModel.Blank -> Unit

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
