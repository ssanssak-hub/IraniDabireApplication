package com.example.persianfontkeyboard

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.Toast

class CustomKeyboardView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    sealed class KeyModel {

        data class Character(
            val text: String,
            val displayLabel: String = text,
            /** این کلید از کجا آمده: ردیف عادی، ردیف محبوب‌ها یا ردیف اخیر. */
            val origin: Origin = Origin.NORMAL
        ) : KeyModel() {
            enum class Origin { NORMAL, FAVORITE, RECENT }
        }

        /** برچسب ابتدای ردیف «محبوب‌ها / اخیر»؛ قابل لمس نیست. */
        data class Marker(val label: String) : KeyModel()

        /** جای خالی برای پر کردن ردیف‌های میان‌بُر؛ نه کشیده می‌شود، نه لمس می‌شود. */
        object Blank : KeyModel()

        object Space : KeyModel()
        object Backspace : KeyModel()
        object Enter : KeyModel()

        object SwitchScriptNext : KeyModel()
        object SwitchScriptPrev : KeyModel()

        /** موتور تبدیل صدا به متن: گفتن تا خود کیبورد بنویسد. */
        object Listen : KeyModel()

        /** موتور گفتار: خواندن متن کادر (انتخاب‌شده، وگرنه همهٔ متن). */
        object Speak : KeyModel()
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

        // چیدمان خودکار (autoFit): کمینهٔ پهنای هر کلید، بازهٔ تعداد ستون‌ها و بازهٔ ارتفاع کلید.
        // با عرض کامل یک گوشی معمولی (۳۶۰dp) دقیقاً همان ۸ ستون و حدود ۴۶dp ارتفاع پیش‌فرض به دست می‌آید.
        private const val AUTO_MIN_KEY_DP = 44f
        private const val AUTO_MIN_COLUMNS = 3
        private const val AUTO_MAX_COLUMNS = 14
        private const val AUTO_KEY_ASPECT = 1.05f
        private const val AUTO_MIN_KEY_HEIGHT_DP = 34f
        private const val AUTO_MAX_KEY_HEIGHT_DP = 58f
    }

    var listener: KeyboardListener? = null

    // ورودی صوتی کلید 🎤؛ فقط یک‌بار ساخته می‌شود
    private var speechInput: com.example.persianfontkeyboard.dictionary.SttDialog? = null

    // ---------------------------------------------------------------- دسترسی‌پذیری (TalkBack)

    /**
     * کیبورد با Canvas کشیده می‌شود، پس TalkBack به‌تنهایی کلیدها را نمی‌بیند. این کمک‌کننده هر کلید را
     * یک «نمای مجازی» می‌کند: با کشیدن انگشت، نام کلید خوانده می‌شود و با دو بار ضربه کلید زده می‌شود.
     * وقتی TalkBack خاموش است هیچ اثری ندارد.
     */
    private val a11y = object : ExploreByTouchHelper(this) {

        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val i = keyRects.indexOfFirst { it.model !is KeyModel.Blank && it.rect.contains(x, y) }
            return if (i >= 0) i else ExploreByTouchHelper.INVALID_ID
        }

        override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
            val vis = Rect()
            if (!getLocalVisibleRect(vis)) return
            for ((i, k) in keyRects.withIndex()) {
                if (k.model is KeyModel.Blank) continue
                if (k.rect.bottom < vis.top || k.rect.top > vis.bottom) continue
                virtualViewIds.add(i)
            }
        }

        override fun onPopulateNodeForVirtualView(
            virtualViewId: Int,
            node: AccessibilityNodeInfoCompat
        ) {
            val key = keyRects.getOrNull(virtualViewId)
            if (key == null) {
                node.contentDescription = ""
                node.setBoundsInParent(Rect(0, 0, 1, 1))
                return
            }
            node.contentDescription = SpeakingApp.describeKey(key.model)
            node.className = "android.widget.Button"
            val r = Rect()
            key.rect.roundOut(r)
            if (r.isEmpty) r.set(0, 0, 1, 1)
            node.setBoundsInParent(r)
            if (key.model !is KeyModel.Marker) {
                node.isClickable = true
                node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
            }
        }

        override fun onPerformActionForVirtualView(
            virtualViewId: Int,
            action: Int,
            arguments: android.os.Bundle?
        ): Boolean {
            if (action != AccessibilityNodeInfoCompat.ACTION_CLICK) return false
            val key = keyRects.getOrNull(virtualViewId) ?: return false
            if (key.model is KeyModel.Marker || key.model is KeyModel.Blank) return false
            handleKeyPress(key.model)
            return true
        }
    }

    init {
        ViewCompat.setAccessibilityDelegate(this, a11y)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        a11y.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    // ---------------------------------------------------------------- تایپ کشیدنی (Swipe / Glide)

    /** بعد از هر کشیدن موفق، فهرست واژه‌های پیشنهادی (بهترین اول) را می‌دهد؛ نوار پیشنهاد از آن استفاده می‌کند. */
    var onGlideAlternatives: ((List<String>) -> Unit)? = null

    /**
     * خاموش‌کردن تایپ کشیدنی فقط برای همین کیبورد (مثلاً در حالت املای بازی واژگان، چون تایپ کشیدنی
     * خودش واژه را از دیکشنری می‌نویسد). تنظیم همگانیِ تایپ کشیدنی را عوض نمی‌کند.
     */
    var glideTypingAllowed: Boolean = true

    private var glideCandidate = false
    private var glideActive = false
    private var glideX = FloatArray(256)
    private var glideY = FloatArray(256)
    private var glideCount = 0
    private var lastGlideLen = 0
    private var lastGlideToastAt = 0L
    private val glidePath = Path()
    private val glideTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = 7f * resources.displayMetrics.density
        color = 0xAA1E88E5.toInt()
    }

    private fun addGlidePoint(x: Float, y: Float) {
        if (glideCount == glideX.size) {
            glideX = glideX.copyOf(glideCount * 2)
            glideY = glideY.copyOf(glideCount * 2)
        }
        glideX[glideCount] = x
        glideY[glideCount] = y
        glideCount++
    }

    private fun resetGlide() {
        glideCandidate = false
        glideActive = false
        glideCount = 0
        glidePath.reset()
    }

    /** نگاشت نویسه ← مرکز کلید برای کیبورد فعلی (نخستین کلید هر نویسه، یعنی ردیف اصلی). */
    private fun glideKeys(): Triple<Map<String, SwipeEngine.Key>, Float, Float> {
        val map = LinkedHashMap<String, SwipeEngine.Key>()
        var w = 0f
        var h = 0f
        for (k in keyRects) {
            val m = k.model as? KeyModel.Character ?: continue
            if (!map.containsKey(m.text)) map[m.text] = SwipeEngine.Key(m.text, k.rect.centerX(), k.rect.centerY())
            if (w == 0f) {
                w = k.rect.width()
                h = k.rect.height()
            }
        }
        return Triple(map, w, h)
    }

    // شناسهٔ واژهٔ سریعی که از آخرین کشیدن ساخته شد (اگر کاربر پیشنهاد دیگری برگزیند، این یکی حذف می‌شود)
    private var lastGlideSavedId: String? = null
    private val glideIoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun finishGlide() {
        val (keys, kw, kh) = glideKeys()
        // منبع تایپ کشیدنی: دیکشنری‌ها / حالت آزاد / واژگان سریع / همه
        val src = GlideSettings.source(context)
        val words = ArrayList<String>()
        if (src != GlideSettings.SRC_FREE) {
            words.addAll(SwipeEngine.match(glideX, glideY, glideCount, keys, kw, kh, source = src))
        }
        if (src == GlideSettings.SRC_FREE || src == GlideSettings.SRC_ALL) {
            val free = SwipeEngine.freeText(glideX, glideY, glideCount, keys, kw, kh)
            if (free.isNotBlank() && free !in words) words.add(free)
        }
        glidePath.reset()
        invalidate()
        if (words.isEmpty()) {
            val now = SystemClock.uptimeMillis()
            if (now - lastGlideToastAt > 4000L) {
                lastGlideToastAt = now
                val msg = when {
                    src == GlideSettings.SRC_FREE -> AppLang.t("حرفی روی مسیر پیدا نشد؛ انگشت را روی حرف‌ها بکشید.", "No letter was found on the path; drag your finger over the letters.")
                    !SwipeLexicon.isReady() -> AppLang.t("واژگان تایپ کشیدنی در حال آماده‌شدن است…", "Swipe-typing words are being prepared…")
                    else -> AppLang.t("واژه‌ای با این مسیر در منبع تایپ کشیدنی پیدا نشد؛ دقیق‌تر از روی حرف‌ها بکشید یا حرف‌به‌حرف بنویسید.", "No word matching this path was found in the swipe typing source; swipe over the letters more precisely or type letter by letter.")
                }
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            }
            return
        }
        insertGlideWord(words[0])
        lastGlideSavedId = null
        saveQuick(words[0], null)
        onGlideAlternatives?.invoke(words)
    }

    /** اگر «ذخیره‌سازی سریع» روشن باشد، واژه با خط فعلی کیبورد در واژگان سریع ذخیره می‌شود. */
    private fun saveQuick(word: String, previousId: String?) {
        val app = context.applicationContext
        val enabled = GlideSettings.quickSave(app)
        val scriptName = currentScript()?.name.orEmpty()
        glideIoScope.launch {
            if (previousId != null) {
                runCatching { com.example.persianfontkeyboard.dictionary.QuickWords.delete(app, previousId) }
            }
            if (!enabled) return@launch
            val id = runCatching {
                com.example.persianfontkeyboard.dictionary.QuickWords.saveFromKeyboard(app, word, scriptName)
            }.getOrNull()
            lastGlideSavedId = id
        }
    }

    /** واژه را نویسه‌به‌نویسه (مثل لمس کلیدها) و با یک فاصله درج می‌کند. */
    private fun insertGlideWord(word: String) {
        var i = 0
        var count = 0
        while (i < word.length) {
            val cp = word.codePointAt(i)
            val ch = String(Character.toChars(cp))
            listener?.onCharacter(BookPahlavi.forInsert(ch))
            QuickCharsManager.addRecent(context, ch)
            i += Character.charCount(cp)
            count++
        }
        listener?.onCharacter(" ")
        onTyped?.invoke()
        lastGlideLen = count + 1
        refreshQuickRows()
    }

    /** پیشنهاد دیگری از فهرست تایپ کشیدنی را جای واژهٔ درج‌شدهٔ قبلی می‌گذارد. */
    fun replaceLastGlide(word: String) {
        val n = lastGlideLen
        if (n <= 0) return
        repeat(n) { listener?.onBackspace() }
        insertGlideWord(word)
        val prev = lastGlideSavedId
        lastGlideSavedId = null
        saveQuick(word, prev)
    }

    /** بعد از هر کلیدِ نوشتاری (نویسه، فاصله، پاک‌کردن، اینتر) صدا زده می‌شود؛ برای نوار پیشنهاد واژه. */
    var onTyped: (() -> Unit)? = null

    private var fontTypeface: Typeface =
        Typeface.DEFAULT

    private var scripts: List<ScriptBlock> =
        emptyList()

    private var currentScriptIndex = 0

    // ---- ابعاد و چیدمان خودکار (از صفحهٔ اصلی با setSizing تنظیم می‌شود) ----
    // این سه ویژگی باید پیش از keyHeightPx تعریف شوند، چون مقدار اولیهٔ آن از آن‌ها می‌خواند.

    /** چیدمان خودکار: تعداد ستون و ارتفاع کلید از روی عرض واقعی کیبورد محاسبه می‌شود. */
    private var autoFit = false

    /** ضریب اندازهٔ کلید که کاربر تعیین می‌کند (۱ = پیش‌فرض). */
    private var userKeyScale = 1f

    /** تعداد ستون‌های فعلی؛ در حالت عادی همیشه ۸ است. */
    private var columns = COLUMNS

    private val density =
        resources.displayMetrics.density

    // در حالت افقی ارتفاع صفحه کم است؛ دکمه‌ها کمی کوتاه‌تر می‌شوند تا سطرهای بیشتری
    // دیده شود (به‌جای اینکه کیبورد فقط دو سه سطر را نشان بدهد).
    private fun computeKeyHeightPx(): Float =
        density * (
            if (resources.configuration.orientation ==
                android.content.res.Configuration.ORIENTATION_LANDSCAPE
            ) 40f else 46f
        ) * userKeyScale

    private var keyHeightPx =
        computeKeyHeightPx()

    /**
     * صفحه‌هایی که چرخش را خودشان مدیریت می‌کنند (configChanges) دوباره ساخته نمی‌شوند؛
     * پس خود View باید با تغییر جهت، ارتفاع دکمه‌ها را به‌روز کند.
     */
    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (autoFit) {
            // در حالت خودکار ارتفاع و ستون‌ها در onMeasure از روی عرض محاسبه می‌شوند
            requestLayout()
            invalidate()
            return
        }
        val h = computeKeyHeightPx()
        if (h != keyHeightPx) {
            keyHeightPx = h
            requestLayout()
            invalidate()
        }
    }

    /**
     * ابعاد کیبورد را از بیرون (صفحهٔ اصلی) تنظیم می‌کند.
     *
     * @param auto  چیدمان خودکار: تعداد ستون‌ها و ارتفاع کلیدها بر پایهٔ عرض واقعیِ کیبورد محاسبه می‌شود،
     *              پس با باریک یا پهن‌شدن کیبورد، کلیدها همیشه قابل‌لمس و قشنگ می‌مانند.
     * @param scale ضریب اندازهٔ کلیدها (۰٫۶ تا ۱٫۶؛ ۱ = پیش‌فرض)
     */
    fun setSizing(auto: Boolean, scale: Float) {
        val s = scale.coerceIn(0.6f, 1.6f)
        if (auto == autoFit && s == userKeyScale) return
        autoFit = auto
        userKeyScale = s
        if (!auto) keyHeightPx = computeKeyHeightPx()
        applyAutoFit(width)
        requestLayout()
        layoutKeys()
    }

    /** در حالت خودکار تعداد ستون‌ها و ارتفاع کلید را از روی عرض [w] (پیکسل) تعیین می‌کند. */
    private fun applyAutoFit(w: Int) {
        if (!autoFit) {
            columns = COLUMNS
            return
        }
        if (w <= 0) return
        val minKeyPx = AUTO_MIN_KEY_DP * density * userKeyScale
        val cols = (w / minKeyPx).toInt().coerceIn(AUTO_MIN_COLUMNS, AUTO_MAX_COLUMNS)
        columns = cols
        val keyW = w / cols.toFloat()
        val landscape = resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val aspect = if (landscape) AUTO_KEY_ASPECT * 0.9f else AUTO_KEY_ASPECT
        keyHeightPx = (keyW * aspect).coerceIn(
            AUTO_MIN_KEY_HEIGHT_DP * density,
            AUTO_MAX_KEY_HEIGHT_DP * density
        )
    }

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
        if (model !is KeyModel.Character) return@Runnable

        when (model.origin) {
            // نگه داشتن ۳ ثانیه‌ای روی کاراکتر ردیف «اخیر» آن را از تاریخچه حذف می‌کند.
            KeyModel.Character.Origin.RECENT -> {
                longPressConsumed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                QuickCharsManager.removeRecents(context, listOf(model.text))
                pressedKey = null
                Toast.makeText(context, AppLang.t("از تاریخچه کاراکترها حذف شد", "Removed from character history"), Toast.LENGTH_SHORT).show()
                refreshQuickRows()
            }

            // ردیف محبوب‌ها: نگه داشتن، کاراکتر را از محبوب‌ها برمی‌دارد.
            // کلید عادی: نگه داشتن، کاراکتر را به محبوب‌ها اضافه می‌کند (اگر محبوب‌ها روشن باشد).
            else -> {
                if (!QuickCharsManager.favoritesEnabled(context)) return@Runnable
                longPressConsumed = true
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                if (!QuickCharsManager.isRecordable(model.text)) return@Runnable
                if (QuickCharsManager.favoritesFull(context, model.text)) {
                    Toast.makeText(context, AppLang.t("محبوب‌ها پر است؛ اول یکی را بردارید", "Favorites are full; remove one first"), Toast.LENGTH_SHORT).show()
                    return@Runnable
                }
                val nowFavorite = QuickCharsManager.toggleFavorite(context, model.text)
                if (model.origin == KeyModel.Character.Origin.FAVORITE) pressedKey = null
                Toast.makeText(
                    context,
                    if (nowFavorite) AppLang.t("به محبوب‌ها اضافه شد", "Added to favorites") else AppLang.t("از محبوب‌ها برداشته شد", "Removed from favorites"),
                    Toast.LENGTH_SHORT
                ).show()
                refreshQuickRows()
            }
        }
    }

    /** رفتن به خط بعدی (همان دکمهٔ «خط ▶»)؛ برای نوار میانبرها. */
    fun nextScript() = handleKeyPress(KeyModel.SwitchScriptNext)

    /** رفتن به خط قبلی (همان دکمهٔ «◀ خط»)؛ برای نوار میانبرها. */
    fun prevScript() = handleKeyPress(KeyModel.SwitchScriptPrev)

    /** ردیف‌های میان‌بُر عوض شده‌اند (مثلاً بعد از درج کاراکتر یا ستاره‌دار کردن). */
    fun refreshQuickRows() {
        // چیدمان دوبارهٔ کل صفحه فقط وقتی لازم است که ارتفاع کیبورد واقعاً عوض شده باشد
        if (desiredHeight() != measuredHeight) requestLayout()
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

        // گلیف‌های خالی به فونت بستگی دارند
        rebuildForGlyphs()
    }

    /** رنگ کاراکترهای قابل درج در کیبورد؛ دکمه‌های کنترلی رنگ مستقل خود را دارند. */
    fun setCharacterTextColor(color: Int) {
        baseCharColor = color
        charPaint.color = color
        invalidate()
    }

    /**
     * ظاهر «تنظیمات منو اصلی» روی کلیدها.
     *
     * ▪ همیشه (بدون نیاز به دکمه): فونت برچسب‌های کنترلی، اندازه، ضخامت، رنگ، گرادیان، سایه و
     *   افکت‌های متنیِ ثابت (درخشش، نئون، برجسته، زیرخط، حروف بازتر)، جعبهٔ پشت حروف و قلم زیر کلیدها.
     * ▪ فقط در «منو اصلی متحرک» و با زدن دکمهٔ «اعمال ظاهر منو روی متن»: حرکت رنگ‌ها، قلم متحرک و
     *   افکت ورود (افکت‌های زیرنویس) روی نویسه‌های کلیدها، به‌تعداد دفعاتی که کاربر در تنظیمات منو
     *   تعیین کرده (یا همیشه) — [playLookMotion] / [stopLookMotion].
     */
    class MenuLook(
        val face: Typeface?,
        val bold: Boolean,
        val solid: Int?,
        val gradient: IntArray?,
        val shadowRadius: Float,
        val sizeFactor: Float,
        /** فونت منو روی نویسه‌های کلیدها هم بنشیند (فقط وقتی کاربر «اعمال کامل» را زده)؛ وگرنه فقط روی برچسب‌های کنترلی. */
        val fontOnKeys: Boolean,
        val shadowDx: Float = shadowRadius * 0.6f,
        val shadowDy: Float = shadowRadius * 0.6f,
        val shadowColor: Int = 0xCC000000.toInt(),
        /** جلوهٔ «زیرخط» و «حروف بازتر» از افکت‌های متنی منو. */
        val underline: Boolean = false,
        val spaced: Boolean = false,
        /** رنگ جعبهٔ پشت حروف؛ صفر یعنی بدون جعبه. */
        val boxColor: Int = 0,
        /** قلم زیر نویسهٔ هر کلید و رنگ آن؛ null یعنی بدون قلم. */
        val pen: DesignPen? = null,
        val penColor: Int = 0,
        /** افکت ورود روی نویسه‌ها (فقط منو متحرک). */
        val keyEffect: SubtitleEffect? = null,
        val animated: Boolean = false,
        val speedPercent: Int = 100
    ) {
        val penAnimated: Boolean get() = pen != null && animated && pen.id.startsWith("anim_")

        /** آیا این ظاهر چیزی دارد که با دکمهٔ «اعمال» حرکت کند؟ */
        val hasMotion: Boolean get() = animated && (gradient != null || penAnimated || keyEffect != null)

        /** طول یک دور (یک بار اعمال) بر حسب میلی‌ثانیه؛ با سرعت منو هماهنگ است. */
        val cycleMs: Long get() = (4000L * 100L / speedPercent.coerceAtLeast(1)).coerceIn(1500L, 16000L)
    }

    private var menuLook: MenuLook? = null
    private var baseCharColor: Int = ThemeManager.themeColor(context, R.attr.keyboardText)
    private val baseControlColor: Int = ThemeManager.themeColor(context, R.attr.keyboardControl)
    private var lookShaderW = -1
    private var lookShader: LinearGradient? = null
    private val shaderMatrix = Matrix()
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val boxRect = RectF()
    private val fxOut = FloatArray(6)

    // ---- حرکت (با دکمهٔ اعمال) ----
    private var motionAnim: ValueAnimator? = null
    private var motionStartMs = 0L
    private var motionTotalMs = 0L
    /** زمان سپری‌شدهٔ حرکت؛ منفی یعنی حرکتی در حال اجرا نیست. */
    private var motionClock = -1L
    private var motionWanted = false
    private var motionTimes = 1

    fun setMenuLook(look: MenuLook?) {
        menuLook = look
        lookShaderW = -1
        lookShader = null
        if (look == null || !look.hasMotion) haltMotion()
        invalidate()
    }

    /**
     * حرکت ظاهر منو را روی کلیدها اجرا می‌کند: [times] بار پشت‌سرهم، یا تا وقتی [stopLookMotion] صدا زده
     * نشده اگر [times] صفر ("همیشه") باشد. اگر ظاهر فعلی حرکتی نداشته باشد کاری نمی‌کند.
     */
    fun playLookMotion(times: Int) {
        motionWanted = true
        motionTimes = times
        startMotion()
    }

    /** حرکت را متوقف می‌کند (کلیدها به ظاهر ثابتِ نهایی برمی‌گردند). */
    fun stopLookMotion() {
        motionWanted = false
        haltMotion()
    }

    private fun startMotion() {
        haltMotion()
        val look = menuLook ?: return
        if (!look.hasMotion) return
        val cycle = look.cycleMs
        motionTotalMs = if (motionTimes <= 0) Long.MAX_VALUE else cycle * motionTimes
        motionStartMs = SystemClock.uptimeMillis()
        motionClock = 0L
        // قلم‌های متحرک سنگین‌ترند؛ پس کمی کم‌قاب‌تر کشیده می‌شوند
        val frameGap = if (look.penAnimated) 66L else 33L
        var lastFrame = -frameGap
        motionAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val el = SystemClock.uptimeMillis() - motionStartMs
                if (el >= motionTotalMs) {
                    // تعداد دفعات تمام شد؛ دیگر با باز و بسته‌شدن کیبورد دوباره اجرا نمی‌شود
                    if (motionTimes > 0) motionWanted = false
                    haltMotion()
                } else {
                    motionClock = el
                    if (el - lastFrame >= frameGap) {
                        lastFrame = el
                        invalidate()
                    }
                }
            }
            start()
        }
        invalidate()
    }

    private fun haltMotion() {
        val a = motionAnim
        motionAnim = null
        a?.cancel()
        if (motionClock >= 0L) {
            motionClock = -1L
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(redrawOnScroll)
        if (motionWanted && motionAnim == null) startMotion()
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(redrawOnScroll)
        haltMotion()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && motionWanted && motionAnim == null) {
            post { if (isShown && motionWanted && motionAnim == null) startMotion() }
        }
    }

    private fun applyLookToPaints() {
        val look = menuLook
        val charSize = keyHeightPx * 0.42f
        val ctlSize = keyHeightPx * 0.24f
        if (look == null) {
            charPaint.typeface = fontTypeface
            charPaint.color = baseCharColor
            charPaint.shader = null
            charPaint.setShadowLayer(0f, 0f, 0f, 0)
            charPaint.textSize = charSize
            charPaint.isUnderlineText = false
            charPaint.letterSpacing = 0f
            controlPaint.typeface = Typeface.DEFAULT_BOLD
            controlPaint.color = baseControlColor
            controlPaint.shader = null
            controlPaint.setShadowLayer(0f, 0f, 0f, 0)
            controlPaint.textSize = ctlSize
            controlPaint.isUnderlineText = false
            controlPaint.letterSpacing = 0f
            return
        }
        val style = if (look.bold) Typeface.BOLD else Typeface.NORMAL
        val keyFace = if (look.fontOnKeys && look.face != null) look.face else fontTypeface
        charPaint.typeface = if (look.bold) Typeface.create(keyFace, Typeface.BOLD) else keyFace
        controlPaint.typeface = Typeface.create(look.face ?: Typeface.DEFAULT, if (look.face == null || look.bold) Typeface.BOLD else style)
        charPaint.textSize = charSize * look.sizeFactor
        controlPaint.textSize = ctlSize * look.sizeFactor
        val color = look.solid ?: look.gradient?.firstOrNull()
        charPaint.color = color ?: baseCharColor
        controlPaint.color = color ?: baseControlColor
        if (look.gradient != null && width > 0) {
            if (lookShaderW != width || lookShader == null) {
                lookShaderW = width
                lookShader = LinearGradient(
                    0f, 0f, width.toFloat(), 0f, look.gradient, null, Shader.TileMode.MIRROR
                )
            }
            val sh = lookShader
            if (sh != null) {
                // حرکت رنگ‌ها: هر دور، گرادیان به‌اندازهٔ دو برابر عرض می‌لغزد و بدون پرش تکرار می‌شود
                if (look.animated && motionClock >= 0L) {
                    val cycle = look.cycleMs
                    shaderMatrix.setTranslate(width * 2f * ((motionClock % cycle).toFloat() / cycle), 0f)
                } else {
                    shaderMatrix.reset()
                }
                sh.setLocalMatrix(shaderMatrix)
            }
            charPaint.shader = sh
            controlPaint.shader = sh
        } else {
            lookShader = null
            charPaint.shader = null
            controlPaint.shader = null
        }
        val r = look.shadowRadius
        if (r > 0f) {
            charPaint.setShadowLayer(r, look.shadowDx, look.shadowDy, look.shadowColor)
            controlPaint.setShadowLayer(r, look.shadowDx, look.shadowDy, look.shadowColor)
        } else {
            charPaint.setShadowLayer(0f, 0f, 0f, 0)
            controlPaint.setShadowLayer(0f, 0f, 0f, 0)
        }
        charPaint.isUnderlineText = look.underline
        controlPaint.isUnderlineText = look.underline
        val spacing = if (look.spaced) 0.12f else 0f
        charPaint.letterSpacing = spacing
        controlPaint.letterSpacing = spacing
    }

    // ------------------------------------------------------------------
    // افکت ورود روی نویسهٔ کلیدها (همان افکت‌های زیرنویسِ منو)
    // ------------------------------------------------------------------

    /** پیشرفت (۰ تا ۱) افکت برای کلید شمارهٔ [index] در لحظهٔ [clock]؛ کلیدها پشت‌سرهم وارد می‌شوند. */
    private fun keyProgress(look: MenuLook, fx: SubtitleEffect, clock: Long, index: Int): Float {
        val speed = look.speedPercent.coerceAtLeast(1)
        val inCycle = clock % look.cycleMs
        val (staggerUnit, order, dur) = when (fx) {
            SubtitleEffect.TYPEWRITER -> Triple(30L, index % 40, 140L)
            SubtitleEffect.WORD_BY_WORD -> Triple(90L, (index / 8) % 12, 220L)
            SubtitleEffect.KARAOKE -> Triple(30L, index % 40, 260L)
            else -> Triple(28L, index % 24, 1000L)
        }
        val delay = order * staggerUnit * 100L / speed
        val length = (dur * 100L / speed).coerceAtLeast(120L)
        return ((inCycle - delay).toFloat() / length).coerceIn(0f, 1f)
    }

    /**
     * [out] = شفافیت، مقیاس X، مقیاس Y، جابه‌جایی X، جابه‌جایی Y، چرخش. در پایان (kp=1) همه خنثی‌اند.
     * جدول حرکت همهٔ افکت‌ها در [TextFxMotion] است (مشترک با نوشتن روی عکس و طراحی آزاد)؛
     * پس افکتِ تازه‌ای که به [SubtitleEffect] اضافه شود اینجا هم خودکار حرکت می‌کند.
     */
    private fun keyEffectTransform(fx: SubtitleEffect, kp: Float, index: Int, clock: Long, out: FloatArray) {
        TextFxMotion.transform(fx, kp, index, clock, 24f * density, density, out)
    }

    /** نویسهٔ یک کلید را با همهٔ جلوه‌های منو (جعبه، قلم، افکت ورود) می‌کشد. */
    private fun drawKeyLabel(
        canvas: Canvas, key: KeyRect, index: Int, label: String, paint: Paint, cx: Float, cy: Float
    ) {
        val look = menuLook
        if (look == null) {
            canvas.drawText(label, cx, cy, paint)
            return
        }
        val rect = key.rect
        val running = motionClock >= 0L
        val fx = look.keyEffect
        val saved = canvas.save()
        val oldAlpha = paint.alpha
        if (running && fx != null) {
            val kp = keyProgress(look, fx, motionClock, index)
            keyEffectTransform(fx, kp, index, motionClock, fxOut)
            canvas.translate(fxOut[3], fxOut[4])
            canvas.rotate(fxOut[5], rect.centerX(), rect.centerY())
            canvas.scale(fxOut[1], fxOut[2], rect.centerX(), rect.centerY())
            paint.alpha = (oldAlpha * fxOut[0]).toInt().coerceIn(0, 255)
            if (fx == SubtitleEffect.WIPE_RIGHT) {
                canvas.clipRect(rect.right - rect.width() * kp, rect.top, rect.right, rect.bottom)
            } else if (fx == SubtitleEffect.REVEAL_CENTER) {
                val half = rect.width() * kp / 2f
                canvas.clipRect(rect.centerX() - half, rect.top, rect.centerX() + half, rect.bottom)
            }
        }

        // جعبهٔ پشت حروف (مثل جعبهٔ زیرنویس)
        if (look.boxColor != 0) {
            val w = paint.measureText(label)
            val fm = paint.fontMetrics
            val padH = 5f * density
            val padV = 2f * density
            boxRect.set(cx - w / 2f - padH, cy + fm.ascent - padV, cx + w / 2f + padH, cy + fm.descent + padV)
            boxRect.intersect(rect)
            boxPaint.color = look.boxColor
            canvas.drawRoundRect(boxRect, 6f * density, 6f * density, boxPaint)
        }

        canvas.drawText(label, cx, cy, paint)

        // قلم زیر هر کلید (قلم متحرک با ساعت حرکت هماهنگ است)
        val pen = look.pen
        if (pen != null) {
            val clock = if (look.penAnimated && running) motionClock * look.speedPercent / 100L else -1L
            MainMenuEffects.drawPenUnderline(
                canvas, pen, look.penColor,
                rect.left + 6f * density, rect.right - 6f * density, rect.bottom - 5f * density,
                1.8f * density, index * 31 + 7, clock
            )
        }

        paint.alpha = oldAlpha
        canvas.restoreToCount(saved)
    }

    fun setScripts(
        newScripts: List<ScriptBlock>,
        preferredScriptName: String? = null
    ) {

        scripts = newScripts
        scriptsVersion++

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

    /** خط را با نام انتخاب می‌کند (برای همگام‌سازی کیبوردهای اپ). اگر چنین خطی نبود false. */
    fun selectScriptByName(name: String): Boolean {
        val i = scripts.indexOfFirst { it.name == name }
        if (i < 0) return false
        if (i == currentScriptIndex) return true
        currentScriptIndex = i
        requestLayout()
        layoutKeys()
        notifyScriptChanged()
        return true
    }

    /** همهٔ خط‌های کیبورد (برای جستجو و فهرست افقی). */
    fun scriptList(): List<ScriptBlock> = scripts

    /** فونتی که حروف کیبورد با آن کشیده می‌شوند. */
    fun currentTypeface(): Typeface = fontTypeface

    // تنظیم «گلیف‌های خالی» که کیبورد آخرین بار با آن چیده شده
    private var glyphVersion = GlyphFilter.version

    private fun rebuildForGlyphs() {
        glyphVersion = GlyphFilter.version
        scriptsVersion++
        requestLayout()
        layoutKeys()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && glyphVersion != GlyphFilter.version) rebuildForGlyphs()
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
     *
     * اگر کیبورد آن‌قدر باریک شود که هفت دکمه در یک ردیف جا نشوند (چیدمان خودکار)،
     * دکمه‌ها به چند ردیف شکسته می‌شوند تا همچنان قابل‌لمس بمانند.
     */
    private fun defaultControlRows(): List<List<KeyModel>> {

        val controls = listOf<KeyModel>(
            KeyModel.Listen,
            KeyModel.Speak,
            KeyModel.SwitchScriptPrev,
            KeyModel.SwitchScriptNext,
            KeyModel.Space,
            KeyModel.Enter,
            KeyModel.Backspace
        )

        if (columns >= controls.size) {
            return listOf(controls)
        }

        val perRow = columns.coerceAtLeast(1)
        return controls.chunked(perRow)
    }

    // ردیف‌های یونیکد (گاهی هزاران کلید) فقط وقتی دبیره یا تعداد ستون عوض شود دوباره ساخته می‌شوند
    private var scriptsVersion = 0
    private var rowsCache: List<List<KeyModel>> = emptyList()
    private var rowsCacheVersion = -1
    private var rowsCacheIndex = -1
    private var rowsCacheColumns = -1

    private fun unicodeRows(): List<List<KeyModel>> {
        if (rowsCacheVersion != scriptsVersion || rowsCacheIndex != currentScriptIndex ||
            rowsCacheColumns != columns
        ) {
            rowsCache = buildUnicodeRows()
            rowsCacheVersion = scriptsVersion
            rowsCacheIndex = currentScriptIndex
            rowsCacheColumns = columns
        }
        return rowsCache
    }

    private fun buildUnicodeRows(): List<List<KeyModel>> {

        if (scripts.isEmpty()) {
            return emptyList()
        }

        val all =
            scripts[currentScriptIndex].codePoints

        // حالت «حذف»: اگر همه خالی باشند، برای اینکه کیبورد تهی نشود همه می‌مانند
        val codePoints =
            if (GlyphFilter.mode(context) == GlyphFilter.HIDE) {
                all.filterNot { GlyphFilter.isBlank(fontTypeface, it) }.ifEmpty { all }
            } else all

        val rows =
            mutableListOf<List<KeyModel>>()

        var index = 0

        while (index < codePoints.size) {

            val end =
                minOf(
                    index + columns,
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

    /** اگر موارد در یک ردیف جا نشوند، در ردیف‌های بعدی ادامه می‌یابند. */
    private fun quickRow(
        marker: String,
        chars: List<String>,
        origin: KeyModel.Character.Origin
    ): List<List<KeyModel>> =
        chars.chunked((columns - 1).coerceAtLeast(1)).mapIndexed { index, part ->
            val row = mutableListOf<KeyModel>(KeyModel.Marker(if (index == 0) marker else ""))
            for (text in part) {
                row += KeyModel.Character(text = text, displayLabel = text, origin = origin)
            }
            while (row.size < columns) {
                row += KeyModel.Blank
            }
            row
        }

    private fun quickRows(): List<List<KeyModel>> {

        val rows = mutableListOf<List<KeyModel>>()

        QuickCharsManager.script = currentScript()?.name
        rows += quickRow("★", QuickCharsManager.visibleFavorites(context), KeyModel.Character.Origin.FAVORITE)
        rows += quickRow(AppLang.t("اخیر", "Recent"), QuickCharsManager.visibleRecents(context), KeyModel.Character.Origin.RECENT)
        rows += quickRow(AppLang.t("پرتکرار", "Top"), QuickCharsManager.visibleFrequent(context), KeyModel.Character.Origin.NORMAL)

        return rows
    }

    /** ارتفاع کیبورد بدون ساختن کلیدها (فقط شمارش ردیف‌ها). */
    private fun desiredHeight(): Int {
        val chars = scripts.getOrNull(currentScriptIndex)?.codePoints?.size ?: 0
        val rowCount = defaultControlRows().size +
            (chars + columns - 1) / columns +
            quickRows().size
        return (rowCount.coerceAtLeast(1) * keyHeightPx).toInt()
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int
    ) {

        val width =
            MeasureSpec.getSize(widthMeasureSpec)

        // چیدمان خودکار: ستون‌ها و ارتفاع کلید از روی عرض واقعی (پیش از ساخت ردیف‌ها)
        applyAutoFit(width)

        /*
         * دیگر ارتفاع را به 8 برابر ارتفاع صفحه محدود نمی‌کنیم.
         *
         * ScrollView بیرونی مسئول اسکرول است.
         */
        setMeasuredDimension(
            width,
            desiredHeight()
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

    // وضعیت آخرین چیدمان؛ تا وقتی عوض نشده کلیدهای اصلی دوباره ساخته نمی‌شوند
    private var builtVersion = -1
    private var builtIndex = -1
    private var builtColumns = -1
    private var builtWidth = -1
    private var builtKeyHeight = 0f
    private var baseKeyCount = 0
    private var baseRowCount = 0
    private var builtQuick: List<List<KeyModel>> = emptyList()

    private fun layoutKeys() {

        if (width <= 0) {
            keyRects.clear()
            builtWidth = -1
            invalidate()
            return
        }

        val quick = quickRows()

        val sameBase = builtWidth == width && builtKeyHeight == keyHeightPx &&
            builtColumns == columns && builtIndex == currentScriptIndex &&
            builtVersion == scriptsVersion

        if (!sameBase || quick != builtQuick) {
            if (!sameBase) {
                keyRects.clear()
                val base = defaultControlRows() + unicodeRows()
                addKeyRects(base, 0)
                baseRowCount = base.size
                baseKeyCount = keyRects.size
                builtWidth = width
                builtKeyHeight = keyHeightPx
                builtColumns = columns
                builtIndex = currentScriptIndex
                builtVersion = scriptsVersion
            } else {
                // فقط ردیف‌های «محبوب‌ها / اخیر» (انتهای کیبورد) عوض شده‌اند
                while (keyRects.size > baseKeyCount) keyRects.removeAt(keyRects.lastIndex)
            }
            addKeyRects(quick, baseRowCount)
            builtQuick = quick
            a11y.invalidateRoot()
        }

        charPaint.textSize =
            keyHeightPx * 0.42f

        controlPaint.textSize =
            keyHeightPx * 0.24f

        invalidate()
    }

    private fun addKeyRects(rows: List<List<KeyModel>>, firstRowIndex: Int) {
        val padding = 4f
        for (i in rows.indices) {
            val row = rows[i]
            val rowIndex = firstRowIndex + i
            val keyWidth = width.toFloat() / row.size
            val top = rowIndex * keyHeightPx + padding
            val bottom = (rowIndex + 1) * keyHeightPx - padding
            for (column in row.indices) {
                keyRects += KeyRect(
                    rect = RectF(
                        column * keyWidth + padding,
                        top,
                        (column + 1) * keyWidth - padding,
                        bottom
                    ),
                    model = row[column]
                )
            }
        }
    }

    // ---- رسم فقط بخش دیده‌شده ----
    // در رسم سخت‌افزاری clipBounds کل View است، پس بدون این کار با هر لمس همهٔ کلیدها دوباره کشیده می‌شدند.
    private val visibleRect = Rect()
    private val scrollCheckRect = Rect()
    private var drawnTop = Int.MIN_VALUE
    private var drawnBottom = Int.MAX_VALUE
    private val charMetrics = Paint.FontMetrics()
    private val controlMetrics = Paint.FontMetrics()

    /** اگر اسکرول به ناحیه‌ای رسید که هنوز کشیده نشده، پیش از همان فریم دوباره رسم می‌شود. */
    private val redrawOnScroll = android.view.ViewTreeObserver.OnPreDrawListener {
        if ((drawnTop != Int.MIN_VALUE || drawnBottom != Int.MAX_VALUE) &&
            getLocalVisibleRect(scrollCheckRect) &&
            (scrollCheckRect.top < drawnTop || scrollCheckRect.bottom > drawnBottom)
        ) {
            drawnTop = Int.MIN_VALUE
            drawnBottom = Int.MAX_VALUE
            invalidate()
        }
        true
    }

    /** اندیس نخستین کلیدی که پایینش از [top] رد شده (کلیدها به ترتیب ردیف‌اند). */
    private fun firstKeyFrom(top: Float): Int {
        var low = 0
        var high = keyRects.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (keyRects[mid].rect.bottom < top) low = mid + 1 else high = mid
        }
        return low
    }

    override fun onDraw(
        canvas: Canvas
    ) {

        super.onDraw(canvas)

        applyLookToPaints()

        val top: Int
        val bottom: Int
        if (canvas.isHardwareAccelerated && getLocalVisibleRect(visibleRect)) {
            // یک صفحهٔ اضافه بالا و پایین، تا هنگام اسکرول کمتر دوباره‌کشی لازم شود
            val margin = visibleRect.height()
            top = visibleRect.top - margin
            bottom = visibleRect.bottom + margin
            drawnTop = top
            drawnBottom = bottom
        } else {
            // رسم روی Bitmap (مثلاً عکس از صفحه): همهٔ ناحیهٔ خواسته‌شده کشیده می‌شود
            if (!canvas.getClipBounds(visibleRect)) visibleRect.set(0, 0, width, height)
            top = visibleRect.top
            bottom = visibleRect.bottom
            if (canvas.isHardwareAccelerated) {
                drawnTop = Int.MIN_VALUE
                drawnBottom = Int.MAX_VALUE
            }
        }

        charPaint.getFontMetrics(charMetrics)
        controlPaint.getFontMetrics(controlMetrics)

        var index = firstKeyFrom(top.toFloat())
        while (index < keyRects.size) {
            val key = keyRects[index]
            if (key.rect.top > bottom) break
            if (key.model !is KeyModel.Blank) drawKey(canvas, key, index)
            index++
        }

        if (glideActive && glideCount > 1) canvas.drawPath(glidePath, glideTrailPaint)
    }

    private val blankStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val blankHint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    private fun drawKey(canvas: Canvas, key: KeyRect, index: Int) {

        val character = key.model as? KeyModel.Character
        if (character != null && key !== pressedKey && GlyphFilter.mode(context) == GlyphFilter.DIM &&
            character.text.isNotEmpty() && GlyphFilter.isBlank(fontTypeface, character.text.codePointAt(0))
        ) {
            // کلید خالی: فقط قاب کم‌رنگ و کد نویسه
            blankStroke.color = baseCharColor
            blankStroke.alpha = 45
            canvas.drawRoundRect(key.rect, 12f, 12f, blankStroke)
            blankHint.color = baseCharColor
            blankHint.alpha = 70
            blankHint.textSize = key.rect.height() * 0.18f
            canvas.drawText(
                "%04X".format(character.text.codePointAt(0)),
                key.rect.centerX(),
                key.rect.centerY() + blankHint.textSize / 3f,
                blankHint
            )
            return
        }

        if (key.model !is KeyModel.Marker) {

            canvas.drawRoundRect(
                key.rect,
                12f,
                12f,
                if (key === pressedKey) keyPressedPaint else keyPaint
            )

            canvas.drawRoundRect(
                key.rect,
                12f,
                12f,
                keyStrokePaint
            )
        }

        val label = labelFor(key.model)
        if (label.isEmpty()) return

        val isChar = key.model is KeyModel.Character
        val fm = if (isChar) charMetrics else controlMetrics

        drawKeyLabel(
            canvas,
            key,
            index,
            label,
            if (isChar) charPaint else controlPaint,
            key.rect.centerX(),
            key.rect.centerY() - (fm.ascent + fm.descent) / 2f
        )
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

    private fun labelFor(
        model: KeyModel
    ): String {

        return when (model) {

            is KeyModel.Character ->
                model.displayLabel

            is KeyModel.Marker ->
                model.label

            KeyModel.Blank ->
                ""

            KeyModel.Space ->
                AppLang.t("فاصله", "Space")

            KeyModel.Backspace ->
                "⌫"

            KeyModel.Enter ->
                "⏎"

            KeyModel.SwitchScriptNext ->
                AppLang.t("خط ▶", "Script ▶")

            KeyModel.SwitchScriptPrev ->
                AppLang.t("◀ خط", "◀ Script")

            KeyModel.Listen ->
                "🎤"

            KeyModel.Speak ->
                "🔊"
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

                AppLang.t("کیبورد Unicode، خط ${scripts[currentScriptIndex].name}. دکمه‌های عملیاتی در ابتدای کیبورد قرار دارند.", "Unicode keyboard, script ${scripts[currentScriptIndex].name}. The action buttons are at the start of the keyboard.")

            } else {

                AppLang.t("کیبورد Unicode", "Unicode keyboard")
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
                resetGlide()

                pressedKey =
                    keyRects.firstOrNull {
                        it.rect.contains(x, y)
                    }

                // تایپ کشیدنی: شروع از یک کلید نویسه (نه از حاشیهٔ راست که برای اسکرول کیبورد است)
                if (pressedKey?.model is KeyModel.Character &&
                    glideTypingAllowed &&
                    GlideSettings.enabled(context) &&
                    x < width - 24f * resources.displayMetrics.density
                ) {
                    glideCandidate = true
                    // فقط بار نخست؛ تازه‌سازی واژه‌ها وقتی انجام می‌شود که کشیدن واقعاً شروع شود
                    if (!SwipeLexicon.isReady()) SwipeLexicon.ensureLoaded(context)
                    addGlidePoint(x, y)
                    parent?.requestDisallowInterceptTouchEvent(true)
                }

                (pressedKey?.model as? KeyModel.Character)?.let { ch ->
                    val delay =
                        if (ch.origin == KeyModel.Character.Origin.RECENT)
                            QuickCharsManager.RECENT_REMOVE_HOLD_MS
                        else
                            ViewConfiguration.getLongPressTimeout().toLong()
                    postDelayed(longPressRunnable, delay)
                }

                invalidate()

                return true
            }

            MotionEvent.ACTION_MOVE -> {

                if (glideCandidate) {
                    addGlidePoint(x, y)
                    if (!glideActive &&
                        (Math.abs(x - downX) > touchSlop || Math.abs(y - downY) > touchSlop)
                    ) {
                        glideActive = true
                        SwipeLexicon.ensureLoaded(context)
                        removeCallbacks(longPressRunnable)
                        pressedKey = null
                    }
                    if (glideActive) {
                        glidePath.reset()
                        glidePath.moveTo(glideX[0], glideY[0])
                        for (i in 1 until glideCount) glidePath.lineTo(glideX[i], glideY[i])
                        invalidate()
                        return true
                    }
                }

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

                if (glideActive) {
                    finishGlide()
                    resetGlide()
                    pressedKey = null
                    return true
                }
                resetGlide()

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
                resetGlide()
                glidePath.reset()

                pressedKey = null

                invalidate()

                return true
            }
        }

        return super.onTouchEvent(event)
    }

    private fun handleKeyPress(model: KeyModel) {
        lastGlideLen = 0
        handleKeyPressInner(model)
        // سخنگو: نتیجهٔ کلید با TalkBack اعلام می‌شود (فقط اگر TalkBack روشن باشد)
        if (model is KeyModel.SwitchScriptNext || model is KeyModel.SwitchScriptPrev) {
            val sc = scripts.getOrNull(currentScriptIndex)
            if (sc != null) SpeakingApp.onScriptChanged(this, sc.name, currentScriptIndex, scripts.size)
        } else {
            SpeakingApp.onKey(this, model)
        }
        if (model !is KeyModel.SwitchScriptNext && model !is KeyModel.SwitchScriptPrev &&
            model !is KeyModel.Listen && model !is KeyModel.Speak
        ) onTyped?.invoke()
    }

    private fun handleKeyPressInner(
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

            KeyModel.Listen -> {

                // موتور تبدیل صدا به متن: متن گفته‌شده با همان مسیر تایپ در کادر فعال نوشته می‌شود
                val act = SpeechQuick.activityOf(context) as? androidx.activity.ComponentActivity
                if (act != null && speechInput == null) {
                    speechInput = com.example.persianfontkeyboard.dictionary.SttDialog(act)
                }
                SpeechQuick.listen(context, speechInput) { spoken ->
                    listener?.onCharacter(BookPahlavi.forInsert(spoken))
                    onTyped?.invoke()
                }
            }

            KeyModel.Speak -> {

                // موتور گفتار: متن انتخاب‌شده یا همهٔ متن کادری که فوکوس دارد
                val edit = SpeechQuick.activityOf(context)?.currentFocus as? android.widget.EditText
                SpeechQuick.speak(context, SpeechQuick.textOf(edit))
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
