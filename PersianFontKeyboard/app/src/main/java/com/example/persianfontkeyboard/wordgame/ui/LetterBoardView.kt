package com.example.persianfontkeyboard.wordgame.ui

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper
import com.example.persianfontkeyboard.wordgame.domain.Tile
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

/**
 * صفحهٔ مهره‌ها. هر مهره با لمس انتخاب می‌شود یا (در حالت «وصل‌کردن») انگشت از روی مهره‌ها به‌ترتیب
 * کشیده می‌شود. ظاهر مهره‌ها «کلیدی» (سه‌بعدی) است و این جلوه‌ها را دارد:
 *  ▪ ورود فنری مهره‌ها هنگام شروع مرحله یا درهم‌ریختن؛ فشردن مهره هنگام لمس؛
 *  ▪ حلقهٔ طلاییِ ضرباندار برای راهنمای «حرف بعدی»؛
 *  ▪ چشمک قرمز برای تلاش غلط و موج سبز پشت‌سرهم برای حل‌شدن؛
 *  ▪ ردیف‌های مهره وسط‌چین و متعادل‌اند (مثلاً ۷ مهره = ۳+۲+۲).
 * جلوه‌ها با تنظیم «جلوه‌های تصویری» خاموش می‌شوند. با TalkBack هر مهره جداگانه خوانده و فعال می‌شود.
 */
class LetterBoardView(context: Context) : View(context) {

    var onTap: ((Int) -> Unit)? = null
    var onPath: ((List<Int>) -> Unit)? = null

    private var tiles: List<Tile> = emptyList()
    private var chosen: List<Int> = emptyList()
    private var highlightId: Int? = null
    private var locked = 0
    private var connect = false
    private var scale = 1f
    private var effects = true
    private var tf: Typeface = Typeface.DEFAULT

    private var cFill = 0
    private var cText = 0
    private var cAccent = 0
    private var cOnAccent = 0
    private var cLocked = 0
    private var cGold = 0
    private var cStroke = 0
    private var cWrong = 0xFFC62828.toInt()

    private val rects = ArrayList<RectF>()
    private var cell = 0f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val badge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val drag = ArrayList<Int>()
    private var downIndex = -1
    private var pressIndex = -1
    private var moved = false
    private var fx = 0f
    private var fy = 0f

    // ----- انیمیشن‌ها
    private var signature = ""
    private var appearT = 1f
    private var appearDur = 1f
    private var appearAnim: ValueAnimator? = null
    private var pulseT = 0f
    private var pulseAnim: ValueAnimator? = null
    private var flashIds: List<Int> = emptyList()
    private var flashColor = 0
    private var flashStagger = false
    private var flashT = 1f
    private var flashDur = 1f
    private var flashAnim: ValueAnimator? = null

    private fun dp(v: Int) = v * resources.displayMetrics.density

    private val helper = object : ExploreByTouchHelper(this@LetterBoardView) {
        override fun getVirtualViewAt(x: Float, y: Float): Int {
            val i = rects.indexOfFirst { it.contains(x, y) }
            return if (i < 0 || i >= tiles.size) INVALID_ID else i
        }

        override fun getVisibleVirtualViews(ids: MutableList<Int>) {
            if (rects.size == tiles.size) for (i in tiles.indices) ids.add(i)
        }

        override fun onPopulateNodeForVirtualView(id: Int, node: AccessibilityNodeInfoCompat) {
            val t = tiles.getOrNull(id)
            val r = rects.getOrNull(id)
            if (t == null || r == null) {
                node.contentDescription = ""
                node.setBoundsInParent(Rect(0, 0, 1, 1))
                return
            }
            val pos = chosen.indexOf(t.id)
            node.contentDescription = t.label + if (pos >= 0) AppLang.t("، انتخاب‌شده، شمارهٔ ${pos + 1}", ", selected, number ${pos + 1}") else ""
            node.setBoundsInParent(Rect(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt()))
            node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        }

        override fun onPerformActionForVirtualView(id: Int, action: Int, arguments: Bundle?): Boolean {
            if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
                tiles.getOrNull(id)?.let { onTap?.invoke(it.id) }
                return true
            }
            return false
        }
    }

    init {
        ViewCompat.setAccessibilityDelegate(this, helper)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean =
        helper.dispatchHoverEvent(event) || super.dispatchHoverEvent(event)

    fun setColors(fillC: Int, textC: Int, accent: Int, onAccent: Int, lockedC: Int, gold: Int, strokeC: Int, wrongC: Int = cWrong) {
        cFill = fillC; cText = textC; cAccent = accent; cOnAccent = onAccent
        cLocked = lockedC; cGold = gold; cStroke = strokeC; cWrong = wrongC
    }

    fun bind(
        tiles: List<Tile>, chosen: List<Int>, highlightId: Int?, locked: Int,
        typeface: Typeface, connectMode: Boolean, scalePercent: Int, effects: Boolean = true
    ) {
        val sizeChanged = tiles.size != this.tiles.size
        val sig = tiles.joinToString(",") { it.id.toString() }
        val newLayout = sig != signature
        this.tiles = tiles
        this.chosen = chosen
        this.highlightId = highlightId
        this.locked = locked
        this.tf = typeface
        this.connect = connectMode
        this.scale = scalePercent / 100f
        this.effects = effects
        if (sizeChanged) requestLayout()
        computeRects(width)
        helper.invalidateRoot()
        if (newLayout) {
            signature = sig
            startAppear()
        }
        updatePulse()
        invalidate()
    }

    // ------------------------------------------------------------------ انیمیشن

    private fun startAppear() {
        appearAnim?.cancel()
        if (!effects || tiles.isEmpty()) { appearT = 1f; return }
        appearDur = 260f + tiles.size * 45f
        appearT = 0f
        appearAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = appearDur.toLong()
            addUpdateListener { appearT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun updatePulse() {
        val need = effects && highlightId != null && isAttachedToWindow
        if (!need) {
            pulseAnim?.cancel()
            pulseAnim = null
            pulseT = 0f
            return
        }
        if (pulseAnim?.isRunning == true) return
        pulseAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 800L
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { pulseT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** چشمکِ مهره‌ها: [stagger] = موج پشت‌سرهم به ترتیب [ids] (برای جشن حل‌شدن). */
    fun flash(ids: List<Int>, color: Int, stagger: Boolean) {
        flashAnim?.cancel()
        if (!effects || ids.isEmpty()) return
        flashIds = ids
        flashColor = color
        flashStagger = stagger
        flashDur = if (stagger) 340f + 90f * ids.size else 520f
        flashT = 0f
        flashAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = flashDur.toLong()
            addUpdateListener { flashT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    fun shake() {
        ObjectAnimator.ofFloat(this, "translationX", 0f, 20f, -20f, 14f, -14f, 6f, 0f).apply { duration = 380 }.start()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updatePulse()
    }

    override fun onDetachedFromWindow() {
        appearAnim?.cancel()
        pulseAnim?.cancel()
        pulseAnim = null
        flashAnim?.cancel()
        super.onDetachedFromWindow()
    }

    private fun easeOutBack(x: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val t = x - 1f
        return 1f + c3 * t * t * t + c1 * t * t
    }

    private fun popScale(i: Int): Float {
        if (!effects || appearT >= 1f) return 1f
        val t = appearT * appearDur
        val local = ((t - i * 45f) / 260f).coerceIn(0f, 1f)
        return easeOutBack(local).coerceAtLeast(0f)
    }

    private fun flashIntensity(id: Int): Float {
        if (flashT >= 1f) return 0f
        val k = flashIds.indexOf(id)
        if (k < 0) return 0f
        val phase = if (flashStagger) ((flashT * flashDur - k * 90f) / 340f).coerceIn(0f, 1f) else flashT
        return sin(phase * PI).toFloat().coerceIn(0f, 1f)
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
        return Color.rgb(r, g, bl)
    }

    private fun darker(c: Int, f: Float): Int =
        Color.rgb((Color.red(c) * f).toInt(), (Color.green(c) * f).toInt(), (Color.blue(c) * f).toInt())

    // ------------------------------------------------------------------ چیدمان

    private fun cols(n: Int): Int = if (n <= 0) 1 else maxOf(2, ceil(sqrt(n.toDouble())).toInt()).coerceAtMost(5)

    /** تعداد مهره در هر ردیف: ردیف‌ها تا حد ممکن هم‌اندازه‌اند. */
    private fun rowCounts(n: Int): IntArray {
        if (n <= 0) return IntArray(0)
        val rows = ceil(n / cols(n).toFloat()).toInt()
        val base = n / rows
        val extra = n % rows
        return IntArray(rows) { if (it < extra) base + 1 else base }
    }

    private fun cellFor(w: Int, counts: IntArray): Float {
        val widest = counts.maxOrNull() ?: 1
        return min(w / widest.toFloat(), dp(92))
    }

    private fun computeRects(w: Int) {
        rects.clear()
        if (w <= 0 || tiles.isEmpty()) return
        val counts = rowCounts(tiles.size)
        cell = cellFor(w, counts)
        val gap = dp(6)
        var idx = 0
        for (r in counts.indices) {
            val rowW = cell * counts[r]
            val left = (w - rowW) / 2f
            for (c in 0 until counts[r]) {
                val x = left + c * cell
                val y = r * cell
                rects.add(RectF(x + gap, y + gap, x + cell - gap, y + cell - gap))
                idx++
            }
        }
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val counts = rowCounts(tiles.size)
        val cellSize = cellFor(w, counts)
        val rows = if (counts.isEmpty()) 1 else counts.size
        setMeasuredDimension(w, (rows * cellSize + dp(6)).toInt() + 1)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        computeRects(w)
        helper.invalidateRoot()
    }

    private fun center(i: Int): Pair<Float, Float> = rects[i].centerX() to rects[i].centerY()

    private fun indexOfId(id: Int) = tiles.indexOfFirst { it.id == id }

    // ------------------------------------------------------------------ رسم

    override fun onDraw(canvas: Canvas) {
        if (rects.size != tiles.size) return
        val pts = ArrayList<Pair<Float, Float>>()
        if (drag.isNotEmpty()) {
            drag.forEach { i -> pts.add(center(i)) }
            pts.add(fx to fy)
        } else if (connect && chosen.size > 1) {
            chosen.forEach { id -> val i = indexOfId(id); if (i >= 0) pts.add(center(i)) }
        }
        if (pts.size > 1) {
            line.color = (cAccent and 0x00FFFFFF) or 0x99000000.toInt()
            line.strokeWidth = dp(7)
            val p = Path()
            p.moveTo(pts[0].first, pts[0].second)
            for (k in 1 until pts.size) p.lineTo(pts[k].first, pts[k].second)
            canvas.drawPath(p, line)
        }
        val radius = dp(14)
        val depth = dp(3)
        for (i in tiles.indices) {
            val t = tiles[i]
            val r = rects[i]
            val pos = chosen.indexOf(t.id)
            val inDrag = drag.contains(i)
            val isChosen = pos >= 0 || inDrag
            val pressed = pressIndex == i && !isChosen
            val fl = flashIntensity(t.id)

            var face = when {
                pos in 0 until locked -> cLocked
                isChosen -> cAccent
                else -> cFill
            }
            if (fl > 0f) face = blend(face, flashColor, fl)

            var sc = popScale(i)
            if (pressed) sc *= 0.94f
            if (flashStagger && fl > 0f) sc *= 1f + 0.09f * fl

            canvas.save()
            canvas.scale(sc, sc, r.centerX(), r.centerY())

            // لبهٔ پایین (عمق کلید)
            val sink = if (pressed || isChosen) depth * 0.65f else 0f
            fill.color = darker(face, 0.70f)
            canvas.drawRoundRect(RectF(r.left, r.top + depth, r.right, r.bottom + depth), radius, radius, fill)

            // رویهٔ مهره
            val top = RectF(r.left, r.top + sink, r.right, r.bottom - depth + sink)
            fill.color = face
            canvas.drawRoundRect(top, radius, radius, fill)
            // جلای ملایم بالای مهره
            if (!isChosen) {
                fill.color = Color.argb(34, 255, 255, 255)
                canvas.drawRoundRect(RectF(top.left + dp(3), top.top + dp(2), top.right - dp(3), top.top + top.height() * 0.42f), radius, radius, fill)
            }
            val hl = highlightId == t.id && !isChosen
            stroke.color = if (hl) cGold else cStroke
            stroke.strokeWidth = if (hl) dp(3) + dp(2) * pulseT else dp(1)
            if (hl && effects) stroke.alpha = (180 + 75 * pulseT).toInt()
            canvas.drawRoundRect(top, radius, radius, stroke)
            stroke.alpha = 255

            textPaint.typeface = tf
            textPaint.color = if (isChosen) cOnAccent else cText
            var size = top.width() * 0.5f * scale
            textPaint.textSize = size
            val maxW = top.width() * 0.82f
            val w = textPaint.measureText(t.label)
            if (w > maxW) { size *= maxW / w; textPaint.textSize = size }
            val fm = textPaint.fontMetrics
            canvas.drawText(t.label, top.centerX(), top.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)

            if (pos >= 0) {
                val br = dp(9)
                val bx = top.right - br - dp(2)
                val by = top.top + br + dp(2)
                badge.color = cOnAccent
                canvas.drawCircle(bx, by, br, badge)
                textPaint.typeface = Typeface.DEFAULT_BOLD
                textPaint.color = if (pos < locked) cLocked else cAccent
                textPaint.textSize = dp(11)
                val f2 = textPaint.fontMetrics
                canvas.drawText((pos + 1).toString(), bx, by - (f2.ascent + f2.descent) / 2f, textPaint)
            }
            canvas.restore()
        }
    }

    private fun hit(x: Float, y: Float, strict: Boolean): Int {
        for (i in rects.indices) {
            val r = rects[i]
            if (!strict) { if (r.contains(x, y)) return i }
            else if (hypot(x - r.centerX(), y - r.centerY()) < r.width() * 0.42f) return i
        }
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!isEnabled || rects.size != tiles.size) return false
        fx = e.x; fy = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downIndex = hit(e.x, e.y, false)
                if (downIndex < 0) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                drag.clear()
                moved = false
                pressIndex = downIndex
                if (connect) drag.add(downIndex)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pressIndex >= 0 && hit(e.x, e.y, false) != pressIndex) pressIndex = -1
                if (!connect || drag.isEmpty()) { invalidate(); return true }
                val i = hit(e.x, e.y, true)
                if (i >= 0 && i != drag.last()) {
                    if (drag.size >= 2 && drag[drag.size - 2] == i) drag.removeAt(drag.size - 1)
                    else if (!drag.contains(i)) { drag.add(i); moved = true; performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK) }
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val up = hit(e.x, e.y, false)
                pressIndex = -1
                if (connect && moved && drag.size > 1) {
                    val ids = drag.map { tiles[it].id }
                    drag.clear(); invalidate()
                    onPath?.invoke(ids)
                } else {
                    drag.clear(); invalidate()
                    if (downIndex >= 0 && up == downIndex) onTap?.invoke(tiles[downIndex].id)
                }
                downIndex = -1
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                drag.clear(); downIndex = -1; pressIndex = -1; invalidate()
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
