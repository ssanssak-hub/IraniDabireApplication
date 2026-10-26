package com.example.persianfontkeyboard.wordgame.ui

import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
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
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt

/**
 * صفحهٔ مهره‌ها (شبکه). هر مهره با لمس انتخاب می‌شود یا (در حالت «وصل‌کردن») انگشت از روی مهره‌ها
 * به‌ترتیب کشیده می‌شود و خطی آن‌ها را به هم وصل می‌کند. شمارهٔ ترتیب روی مهرهٔ انتخاب‌شده می‌نشیند.
 * با TalkBack هر مهره جداگانه خوانده و فعال می‌شود.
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
    private var tf: Typeface = Typeface.DEFAULT

    private var cFill = 0
    private var cText = 0
    private var cAccent = 0
    private var cOnAccent = 0
    private var cLocked = 0
    private var cGold = 0
    private var cStroke = 0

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
    private var moved = false
    private var fx = 0f
    private var fy = 0f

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
            node.contentDescription = t.label + if (pos >= 0) "، انتخاب‌شده، شمارهٔ ${pos + 1}" else ""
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

    fun setColors(fillC: Int, textC: Int, accent: Int, onAccent: Int, lockedC: Int, gold: Int, strokeC: Int) {
        cFill = fillC; cText = textC; cAccent = accent; cOnAccent = onAccent
        cLocked = lockedC; cGold = gold; cStroke = strokeC
    }

    fun bind(
        tiles: List<Tile>, chosen: List<Int>, highlightId: Int?, locked: Int,
        typeface: Typeface, connectMode: Boolean, scalePercent: Int
    ) {
        val sizeChanged = tiles.size != this.tiles.size
        this.tiles = tiles
        this.chosen = chosen
        this.highlightId = highlightId
        this.locked = locked
        this.tf = typeface
        this.connect = connectMode
        this.scale = scalePercent / 100f
        if (sizeChanged) requestLayout()
        computeRects(width)
        helper.invalidateRoot()
        invalidate()
    }

    fun shake() {
        ObjectAnimator.ofFloat(this, "translationX", 0f, 20f, -20f, 14f, -14f, 6f, 0f).apply { duration = 380 }.start()
    }

    private fun cols(n: Int): Int = if (n <= 0) 1 else maxOf(2, ceil(sqrt(n.toDouble())).toInt()).coerceAtMost(5)

    private fun computeRects(w: Int) {
        rects.clear()
        if (w <= 0 || tiles.isEmpty()) return
        val c = cols(tiles.size)
        cell = min(w / c.toFloat(), dp(92))
        val rows = ceil(tiles.size / c.toFloat()).toInt()
        val gridW = cell * c
        val left = (w - gridW) / 2f
        val gap = dp(5)
        for (i in tiles.indices) {
            val r = i / c
            val col = i % c
            val x = left + col * cell
            val y = r * cell
            rects.add(RectF(x + gap, y + gap, x + cell - gap, y + cell - gap))
        }
        if (rows < 0) return
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val c = cols(tiles.size)
        val cellSize = min(w / c.toFloat(), dp(92))
        val rows = if (tiles.isEmpty()) 1 else ceil(tiles.size / c.toFloat()).toInt()
        setMeasuredDimension(w, (rows * cellSize).toInt() + 1)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        computeRects(w)
        helper.invalidateRoot()
    }

    private fun center(i: Int): Pair<Float, Float> = rects[i].centerX() to rects[i].centerY()

    private fun indexOfId(id: Int) = tiles.indexOfFirst { it.id == id }

    override fun onDraw(canvas: Canvas) {
        if (rects.size != tiles.size) return
        // خط اتصال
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
        for (i in tiles.indices) {
            val t = tiles[i]
            val r = rects[i]
            val pos = chosen.indexOf(t.id)
            val inDrag = drag.contains(i)
            val isChosen = pos >= 0 || inDrag
            fill.color = when {
                pos in 0 until locked -> cLocked
                isChosen -> cAccent
                else -> cFill
            }
            canvas.drawRoundRect(r, radius, radius, fill)
            val hl = highlightId == t.id && !isChosen
            stroke.color = if (hl) cGold else cStroke
            stroke.strokeWidth = if (hl) dp(4) else dp(1)
            canvas.drawRoundRect(r, radius, radius, stroke)

            textPaint.typeface = tf
            textPaint.color = if (isChosen) cOnAccent else cText
            var size = r.width() * 0.5f * scale
            textPaint.textSize = size
            val maxW = r.width() * 0.82f
            val w = textPaint.measureText(t.label)
            if (w > maxW) { size *= maxW / w; textPaint.textSize = size }
            val fm = textPaint.fontMetrics
            canvas.drawText(t.label, r.centerX(), r.centerY() - (fm.ascent + fm.descent) / 2f, textPaint)

            if (pos >= 0) {
                val br = dp(9)
                val bx = r.right - br - dp(2)
                val by = r.top + br + dp(2)
                badge.color = cOnAccent
                canvas.drawCircle(bx, by, br, badge)
                textPaint.typeface = Typeface.DEFAULT_BOLD
                textPaint.color = cAccent
                textPaint.textSize = dp(11)
                val f2 = textPaint.fontMetrics
                canvas.drawText((pos + 1).toString(), bx, by - (f2.ascent + f2.descent) / 2f, textPaint)
            }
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
        if (rects.size != tiles.size) return false
        fx = e.x; fy = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downIndex = hit(e.x, e.y, false)
                if (downIndex < 0) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                drag.clear()
                moved = false
                if (connect) drag.add(downIndex)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!connect || drag.isEmpty()) return true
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
                drag.clear(); downIndex = -1; invalidate()
                return true
            }
        }
        return super.onTouchEvent(e)
    }
}
