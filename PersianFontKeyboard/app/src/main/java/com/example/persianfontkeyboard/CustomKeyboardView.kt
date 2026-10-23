package com.example.persianfontkeyboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.Toast
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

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
        if (motionWanted && motionAnim == null) startMotion()
    }

    override fun onDetachedFromWindow() {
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
            charPaint.typeface = fontTypeface ?: charPaint.typeface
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
        charPaint.typeface = if (look.bold && keyFace != null) Typeface.create(keyFace, Typeface.BOLD) else keyFace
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

    private fun bounceOut(t0: Float): Float {
        var t = t0
        return when {
            t < 1f / 2.75f -> 7.5625f * t * t
            t < 2f / 2.75f -> { t -= 1.5f / 2.75f; 7.5625f * t * t + 0.75f }
            t < 2.5f / 2.75f -> { t -= 2.25f / 2.75f; 7.5625f * t * t + 0.9375f }
            else -> { t -= 2.625f / 2.75f; 7.5625f * t * t + 0.984375f }
        }
    }

    /** [out] = شفافیت، مقیاس X، مقیاس Y، جابه‌جایی X، جابه‌جایی Y، چرخش. در پایان (kp=1) همه خنثی‌اند. */
    private fun keyEffectTransform(fx: SubtitleEffect, kp: Float, index: Int, clock: Long, out: FloatArray) {
        out[0] = 1f; out[1] = 1f; out[2] = 1f; out[3] = 0f; out[4] = 0f; out[5] = 0f
        val d = 24f * density
        val inv = 1f - kp
        val e = 1f - inv * inv
        when (fx) {
            SubtitleEffect.FADE, SubtitleEffect.TYPEWRITER, SubtitleEffect.WORD_BY_WORD, SubtitleEffect.RAINBOW ->
                out[0] = kp
            SubtitleEffect.KARAOKE -> out[0] = 0.27f + 0.73f * kp
            SubtitleEffect.BLUR_IN -> { out[0] = kp; out[1] = 1.25f - 0.25f * e; out[2] = out[1] }
            SubtitleEffect.ZOOM_IN -> { out[0] = kp; out[1] = 0.3f + 0.7f * e; out[2] = out[1] }
            SubtitleEffect.ZOOM_OUT -> { out[0] = kp; out[1] = 2f - e; out[2] = out[1] }
            SubtitleEffect.SLIDE_UP -> { out[0] = kp; out[4] = d * (1f - e) }
            SubtitleEffect.SLIDE_DOWN -> { out[0] = kp; out[4] = -d * (1f - e) }
            SubtitleEffect.SLIDE_LEFT -> { out[0] = kp; out[3] = -d * (1f - e) }
            SubtitleEffect.SLIDE_RIGHT -> { out[0] = kp; out[3] = d * (1f - e) }
            SubtitleEffect.POP -> {
                val t = kp - 1f
                val s = (t * t * (3.6f * t + 2.6f) + 1f).coerceAtLeast(0f)
                out[0] = (kp * 3f).coerceAtMost(1f); out[1] = s; out[2] = s
            }
            SubtitleEffect.BOUNCE, SubtitleEffect.DROP_SHADOW -> {
                out[0] = (kp * 4f).coerceAtMost(1f); out[4] = -d * (1f - bounceOut(kp))
            }
            SubtitleEffect.ROTATE -> out[5] = when {
                kp < 0.25f -> -18f * (kp / 0.25f)
                kp < 0.65f -> -18f + 36f * ((kp - 0.25f) / 0.4f)
                else -> 18f * (1f - (kp - 0.65f) / 0.35f)
            }
            SubtitleEffect.SHAKE -> out[3] = 5f * density * sin(2.0 * PI * 5.0 * kp).toFloat()
            SubtitleEffect.FLASH -> out[0] = 1f - 0.75f * abs(sin(3.0 * PI * kp).toFloat())
            SubtitleEffect.WAVE -> {
                out[4] = 6f * density * sin(4.0 * PI * kp).toFloat() * inv
                out[5] = 6f * sin(4.0 * PI * kp + PI / 2).toFloat() * inv
            }
            SubtitleEffect.ELASTIC -> {
                val s = 1f - 0.6f * inv * kotlin.math.cos(6.0 * PI * kp).toFloat()
                out[1] = s; out[2] = s; out[0] = (kp * 3f).coerceAtMost(1f)
            }
            SubtitleEffect.NEON_GLOW -> out[0] = 0.35f + 0.65f * kp
            SubtitleEffect.SPIN_IN -> { out[0] = kp; out[5] = 360f * (1f - e); out[1] = e; out[2] = e }
            SubtitleEffect.FLIP -> { out[0] = kp; out[1] = e }
            SubtitleEffect.GLITCH -> {
                out[0] = 0.4f + 0.6f * kp
                out[3] = sin(index * 12.9898 + clock / 60.0).toFloat() * 4f * density * inv
            }
            SubtitleEffect.HEARTBEAT -> {
                val s = 1f + 0.28f * abs(sin(4.0 * PI * kp).toFloat()) * inv
                out[1] = s; out[2] = s
            }
            // ---------- افکت‌های حرفه‌ای تازه ----------
            SubtitleEffect.BLOOD_DRIP -> {
                out[0] = (kp * 3f).coerceAtMost(1f)
                out[4] = 4f * density * sin(PI * kp).toFloat()
                out[2] = 1f + 0.12f * sin(PI * kp).toFloat()
            }
            SubtitleEffect.FIRE -> {
                out[0] = 0.55f + 0.45f * kp
                out[2] = 1f + 0.10f * sin(kp * 38.0).toFloat() * inv
            }
            SubtitleEffect.ICE_FROST, SubtitleEffect.SMOKE_FADE -> {
                out[0] = kp; out[1] = 1.2f - 0.2f * e; out[2] = out[1]
            }
            SubtitleEffect.CINEMATIC_SPACING -> { out[0] = kp; out[1] = 1.5f - 0.5f * e }
            SubtitleEffect.GOLD_SHINE, SubtitleEffect.LIGHT_SWEEP ->
                out[0] = 0.6f + 0.4f * abs(sin(3.0 * PI * kp).toFloat()).coerceAtLeast(kp)
            SubtitleEffect.RGB_SPLIT -> {
                out[0] = 0.5f + 0.5f * kp
                out[3] = 5f * density * sin(kp * 36.0).toFloat() * inv
            }
            SubtitleEffect.ELECTRIC -> {
                out[0] = if (kp > 0.5f || (kp * 24f).toInt() % 2 == 0) 1f else 0.35f
                out[3] = 3f * density * sin(kp * 90.0).toFloat() * inv
            }
            SubtitleEffect.NEON_FLICKER, SubtitleEffect.HORROR_FLICKER ->
                out[0] = if (kp >= 0.6f) 1f else if (((kp * 16f).toInt()) % 2 == 0) 1f else 0.12f
            SubtitleEffect.MELT -> { out[0] = 0.15f + 0.85f * kp; out[2] = 1.7f - 0.7f * e; out[1] = 0.92f + 0.08f * e }
            SubtitleEffect.STAMP -> {
                val s = when {
                    kp < 0.45f -> 2.8f - 1.9f * (kp / 0.45f)
                    kp < 0.7f -> 0.9f + 0.15f * ((kp - 0.45f) / 0.25f)
                    else -> 1.05f - 0.05f * ((kp - 0.7f) / 0.3f)
                }
                out[0] = (kp * 5f).coerceAtMost(1f); out[1] = s; out[2] = s; out[5] = -8f * (1f - kp)
            }
            SubtitleEffect.WIPE_RIGHT -> {} // با برش در drawKeyLabel انجام می‌شود
            // افکتی که در آینده اضافه شود و اینجا حرکت ویژه نداشته باشد: ورود محو (همیشه اثر دیده می‌شود)
            else -> out[0] = 0.25f + 0.75f * kp
        }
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

        val clip = canvas.clipBounds

        for ((index, key) in keyRects.withIndex()) {

            if (key.model is KeyModel.Blank) continue

            // کلیدهایی که بیرون از ناحیهٔ دیده‌شده‌اند کشیده نمی‌شوند (کیبورد دبیره‌ها هزاران کلید دارد)
            if (key.rect.bottom < clip.top || key.rect.top > clip.bottom) continue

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

                drawKeyLabel(
                    canvas,
                    key,
                    index,
                    label,
                    paint,
                    centerX,
                    centerY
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
