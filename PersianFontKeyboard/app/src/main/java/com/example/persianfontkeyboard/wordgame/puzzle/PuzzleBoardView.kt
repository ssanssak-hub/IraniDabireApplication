package com.example.persianfontkeyboard.wordgame.puzzle

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import com.example.persianfontkeyboard.AppLang
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.sin

/**
 * صفحهٔ جورچین نگاره: تصویر مربعی به n×n تکه بریده و درهم‌ریخته می‌شود.
 * جابه‌جایی: تکه را بکشید و روی تکهٔ دیگر رها کنید، یا دو تکه را پشت‌سرهم لمس کنید.
 * (هر جابه‌جایی دو تکه یک «حرکت» است؛ هر درهم‌ریختگی با جابه‌جایی حل‌شدنی است.)
 *
 * جلوه‌ها (با [animate] خاموش می‌شوند): لغزیدن نرم تکه‌ها، چسبیدن تکهٔ درست (درخشش سبز و جهش کوچک)،
 * لرزش و سرخی برای جابه‌جایی بی‌نتیجه یا دورشدن تکهٔ درست، و بسته‌شدن درزها با نور عبوری هنگام پیروزی.
 * رویدادها را از طریق [onEvent] می‌دهد تا صدا و لرزش در بیرون پخش شود.
 */
class PuzzleBoardView(ctx: Context) : View(ctx) {

    var n = 3
        private set
    var moves = 0
        private set
    var solved = false
        private set
    var locked = false
    var animate = true

    /** هر بار که دو تکه جابه‌جا شد. */
    var onMove: (() -> Unit)? = null

    /** لحظهٔ تمام‌شدنِ جورچین (برای ایستادن زمان‌سنج). */
    var onSolving: (() -> Unit)? = null

    /** کمی بعد از [onSolving]، وقتی انیمیشن پیروزی دیده شد (برای کارت نتیجه). */
    var onSolved: (() -> Unit)? = null

    var onEvent: ((PuzzleEvent) -> Unit)? = null

    /** دور تکه‌هایی که در جای درست‌اند خط سبز می‌کشد. */
    var showHints = false
        set(v) { field = v; invalidate() }

    /** تصویر کامل را (نیمه‌شفاف) روی صفحه نشان می‌دهد. */
    var showPreview = false
        set(v) { field = v; invalidate() }

    /** شمارهٔ جای درست هر تکه را گوشهٔ آن می‌نویسد. */
    var showNumbers = false
        set(v) { field = v; invalidate() }

    var boardColor: Int = Color.DKGRAY
    var hintColor: Int = Color.GREEN
    var selectColor: Int = Color.YELLOW
    var correctColor: Int = Color.GREEN
    var wrongColor: Int = Color.RED

    private var bmp: Bitmap? = null
    private var perm = IntArray(0)          // perm[جا] = شمارهٔ تکه‌ای که اکنون آن‌جاست
    private var selected = -1
    private var dragFrom = -1
    private var dragging = false
    private var dragX = 0f
    private var dragY = 0f
    private var downX = 0f
    private var downY = 0f
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop

    // وضعیت انیمیشن‌ها
    private var offX = FloatArray(0)
    private var offY = FloatArray(0)
    private var fxKind = IntArray(0)         // ۰ هیچ، ۱ درست، ۲ غلط
    private var fxLight = false
    private var slideT = 1f
    private var fxT = 1f
    private var winT = 1f
    private var slideAnim: ValueAnimator? = null
    private var fxAnim: ValueAnimator? = null
    private var winAnim: ValueAnimator? = null

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 }
    private val overlay = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweep = Paint(Paint.ANTI_ALIAS_FLAG)
    private val numPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; isFakeBoldText = true }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xAA000000.toInt() }
    private val src = Rect()
    private val dst = RectF()

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    // ───────── شروع و بازیابی ─────────

    fun start(b: Bitmap, size: Int) {
        val k = size.coerceAtLeast(2)
        val total = k * k
        val rnd = java.util.Random()
        var p: IntArray
        do {
            p = IntArray(total) { it }
            for (i in total - 1 downTo 1) {
                val j = rnd.nextInt(i + 1)
                val t = p[i]; p[i] = p[j]; p[j] = t
            }
        } while (p.indices.count { p[it] == it } > total / 3)   // حداکثر یک‌سوم تکه‌ها از اول درست باشند
        setup(b, k, p, 0)
    }

    /** بازی نیمه‌کاره را برمی‌گرداند؛ اگر داده نامعتبر یا همین حالا حل‌شده بود false. */
    fun restore(b: Bitmap, size: Int, p: IntArray, mv: Int): Boolean {
        val total = size * size
        if (size < 2 || p.size != total) return false
        val seen = BooleanArray(total)
        for (v in p) {
            if (v < 0 || v >= total || seen[v]) return false
            seen[v] = true
        }
        if (p.indices.all { p[it] == it }) return false
        setup(b, size, p.copyOf(), mv.coerceAtLeast(0))
        return true
    }

    private fun setup(b: Bitmap, size: Int, p: IntArray, mv: Int) {
        stopAnims()
        bmp = b
        n = size
        perm = p
        offX = FloatArray(p.size)
        offY = FloatArray(p.size)
        fxKind = IntArray(p.size)
        moves = mv
        selected = -1
        dragFrom = -1
        dragging = false
        solved = false
        showHints = false
        showPreview = false
        slideT = 1f
        fxT = 1f
        winT = 1f
        updateDesc()
        invalidate()
    }

    fun exportPerm(): IntArray = perm.copyOf()

    fun correctCount(): Int = perm.indices.count { perm[it] == it }

    private fun updateDesc() {
        contentDescription = AppLang.t(
            "جورچین ${n}×$n؛ ${correctCount()} تکه از ${n * n} در جای درست است",
            "Puzzle ${n}x$n; ${correctCount()} of ${n * n} pieces are in place"
        )
    }

    // ───────── اندازه و مختصات ─────────

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec).let { if (it <= 0) dp(300f).toInt() else it }
        setMeasuredDimension(w, w)
    }

    private fun cellAt(x: Float, y: Float): Int {
        if (x < 0f || y < 0f || x >= width || y >= height) return -1
        val cell = width / n.toFloat()
        val c = (x / cell).toInt().coerceIn(0, n - 1)
        val r = (y / cell).toInt().coerceIn(0, n - 1)
        return r * n + c
    }

    // ───────── رسم ─────────

    private fun drawPiece(canvas: Canvas, b: Bitmap, piece: Int, left: Float, top: Float, size: Float, scale: Float, gap: Float) {
        val side = minOf(b.width, b.height)
        val pr = piece / n
        val pc = piece % n
        src.set(pc * side / n, pr * side / n, (pc + 1) * side / n, (pr + 1) * side / n)
        val cx = left + size / 2f
        val cy = top + size / 2f
        val half = size * scale / 2f
        dst.set(cx - half + gap, cy - half + gap, cx + half - gap, cy + half - gap)
        canvas.drawBitmap(b, src, dst, paint)
    }

    private fun drawDecor(canvas: Canvas, pos: Int, piece: Int) {
        if (pos >= 0 && showHints && piece == pos) {
            stroke.color = hintColor
            stroke.strokeWidth = dp(3f)
            canvas.drawRect(dst, stroke)
        }
        if (pos >= 0 && pos == selected) {
            stroke.color = selectColor
            stroke.strokeWidth = dp(4f)
            canvas.drawRect(dst, stroke)
        }
        if (showNumbers) {
            val s = (piece + 1).toString()
            numPaint.textSize = (dst.width() * 0.26f).coerceIn(dp(9f), dp(16f))
            val pad = dp(2.5f)
            val tw = numPaint.measureText(s)
            val l = dst.left + dp(3f)
            val t = dst.top + dp(3f)
            canvas.drawRoundRect(l, t, l + tw + pad * 2, t + numPaint.textSize + pad, dp(4f), dp(4f), pill)
            canvas.drawText(s, l + pad, t + numPaint.textSize * 0.85f, numPaint)
        }
    }

    private fun animating(pos: Int): Boolean =
        (slideT < 1f && (offX[pos] != 0f || offY[pos] != 0f)) || fxKind[pos] != 0

    override fun onDraw(canvas: Canvas) {
        val b = bmp ?: return
        val w = width.toFloat()
        if (solved && winT >= 1f) {
            dst.set(0f, 0f, w, w)
            canvas.drawBitmap(b, null, dst, paint)
            return
        }
        canvas.drawColor(boardColor)
        val cell = w / n
        val gap = dp(1.5f) * (if (solved) (1f - winT) else 1f)

        // نخست تکه‌های بی‌حرکت، بعد تکه‌های درحال‌انیمیشن (روی بقیه)
        for (pos in perm.indices) {
            if (dragging && pos == dragFrom) continue
            if (animating(pos)) continue
            drawPiece(canvas, b, perm[pos], (pos % n) * cell, (pos / n) * cell, cell, 1f, gap)
            drawDecor(canvas, pos, perm[pos])
        }
        for (pos in perm.indices) {
            if (dragging && pos == dragFrom) continue
            if (!animating(pos)) continue
            val k = 1f - slideT
            var scale = 1f
            var shake = 0f
            if (fxKind[pos] == 1) scale = 1f + 0.10f * sin(PI * fxT).toFloat()
            if (fxKind[pos] == 2) shake = sin(fxT * PI * 6.0).toFloat() * (1f - fxT) * dp(if (fxLight) 2.5f else 5f)
            drawPiece(canvas, b, perm[pos], (pos % n) * cell + offX[pos] * k + shake, (pos / n) * cell + offY[pos] * k, cell, scale, gap)
            if (fxKind[pos] != 0) {
                val a = (1f - fxT).coerceIn(0f, 1f)
                overlay.color = if (fxKind[pos] == 1) correctColor else wrongColor
                overlay.alpha = (a * (if (fxKind[pos] == 1) 150f else if (fxLight) 70f else 130f)).toInt()
                canvas.drawRect(dst, overlay)
                stroke.color = if (fxKind[pos] == 1) correctColor else wrongColor
                stroke.alpha = (a * 255f).toInt()
                stroke.strokeWidth = dp(3.5f)
                canvas.drawRect(dst, stroke)
                stroke.alpha = 255
            }
            drawDecor(canvas, pos, perm[pos])
        }

        if (dragging && dragFrom >= 0) {
            // خانهٔ مقصد را پررنگ می‌کند
            val to = cellAt(dragX, dragY)
            if (to >= 0) {
                stroke.color = selectColor
                stroke.strokeWidth = dp(4f)
                val l = (to % n) * cell
                val t = (to / n) * cell
                canvas.drawRect(l + dp(2f), t + dp(2f), l + cell - dp(2f), t + cell - dp(2f), stroke)
            }
            val size = cell * 1.06f
            val l = dragX - size / 2f
            val t = dragY - size / 2f
            canvas.drawRect(l + dp(4f), t + dp(4f), l + size + dp(4f), t + size + dp(4f), shadow)
            drawPiece(canvas, b, perm[dragFrom], l, t, size, 1f, gap)
            drawDecor(canvas, -1, perm[dragFrom])
        }

        if (solved) {
            // نور عبوری روی تصویر کامل‌شده
            val x = (winT * 1.6f - 0.3f) * w
            sweep.shader = LinearGradient(
                x, 0f, x + w * 0.25f, w * 0.25f,
                intArrayOf(0x00FFFFFF, 0x99FFFFFF.toInt(), 0x00FFFFFF), null, Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, w, w, sweep)
        }

        if (showPreview) {
            paint.alpha = 215
            dst.set(0f, 0f, w, w)
            canvas.drawBitmap(b, null, dst, paint)
            paint.alpha = 255
        }
    }

    // ───────── لمس ─────────

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (bmp == null || solved || locked) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                downX = e.x
                downY = e.y
                dragFrom = cellAt(e.x, e.y)
                dragging = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragFrom >= 0) {
                    if (!dragging && hypot(e.x - downX, e.y - downY) > slop) {
                        dragging = true
                        selected = -1
                        onEvent?.invoke(PuzzleEvent.PICK)
                    }
                    if (dragging) {
                        dragX = e.x
                        dragY = e.y
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val from = dragFrom
                if (from >= 0) {
                    if (dragging) {
                        val to = cellAt(e.x, e.y)
                        val size = (width / n.toFloat()) * 1.06f
                        val left = dragX - size / 2f
                        val top = dragY - size / 2f
                        dragging = false
                        dragFrom = -1
                        if (to >= 0 && to != from) swap(from, to, left, top) else slideBack(from, left, top)
                    } else {
                        dragFrom = -1
                        tap(from)
                    }
                }
                performClick()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                dragFrom = -1
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(e)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun tap(pos: Int) {
        when {
            selected < 0 -> {
                selected = pos
                onEvent?.invoke(PuzzleEvent.SELECT)
                invalidate()
            }
            selected == pos -> {
                selected = -1
                invalidate()
            }
            else -> {
                val a = selected
                selected = -1
                swap(a, pos, Float.NaN, Float.NaN)
            }
        }
    }

    // ───────── جابه‌جایی ─────────

    private fun slideBack(from: Int, left: Float, top: Float) {
        stopSlideFx()
        if (!animate) { invalidate(); return }
        val cell = width / n.toFloat()
        offX[from] = left - (from % n) * cell
        offY[from] = top - (from / n) * cell
        startSlide()
    }

    private fun swap(a: Int, b: Int, dragLeft: Float, dragTop: Float) {
        val cell = width / n.toFloat()
        val wasA = perm[a] == a
        val wasB = perm[b] == b
        val t = perm[a]; perm[a] = perm[b]; perm[b] = t
        moves++
        val okA = perm[a] == a
        val okB = perm[b] == b
        val gained = (okA && !wasA) || (okB && !wasB)
        val lost = (wasA && !okA) || (wasB && !okB)
        val done = perm.indices.all { perm[it] == it }

        stopSlideFx()
        val la = (a % n) * cell
        val ta = (a / n) * cell
        val lb = (b % n) * cell
        val tb = (b / n) * cell
        // تکه‌ای که به جای b آمده از a (یا از زیر انگشت) آمده، و برعکس
        if (dragLeft.isNaN()) { offX[b] = la - lb; offY[b] = ta - tb } else { offX[b] = dragLeft - lb; offY[b] = dragTop - tb }
        offX[a] = lb - la
        offY[a] = tb - ta
        if (gained) {
            if (okA && !wasA) fxKind[a] = 1
            if (okB && !wasB) fxKind[b] = 1
            fxLight = false
        } else {
            fxKind[a] = 2
            fxKind[b] = 2
            fxLight = !lost
        }
        if (animate) {
            startSlide()
            startFx()
        }
        updateDesc()
        invalidate()
        onMove?.invoke()

        if (done) {
            solved = true
            showHints = false
            showPreview = false
            onEvent?.invoke(PuzzleEvent.SNAP)
            onSolving?.invoke()
            if (animate) startWin() else winT = 1f
            postDelayed({
                onEvent?.invoke(PuzzleEvent.WIN)
                onSolved?.invoke()
            }, if (animate) 380L else 0L)
        } else {
            onEvent?.invoke(if (gained) PuzzleEvent.SNAP else if (lost) PuzzleEvent.WRONG else PuzzleEvent.DROP)
        }
    }

    // ───────── انیمیشن‌ها ─────────

    private fun startSlide() {
        slideT = 0f
        slideAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200L
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { slideT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    private fun startFx() {
        fxT = 0f
        fxAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 480L
            addUpdateListener { fxT = it.animatedValue as Float; invalidate() }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    java.util.Arrays.fill(fxKind, 0)
                    fxT = 1f
                    invalidate()
                }
            })
            start()
        }
    }

    private fun startWin() {
        winT = 0f
        winAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            startDelay = 200L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener { winT = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** انیمیشن لغزش و جلوهٔ رنگی را متوقف و پاک می‌کند. */
    private fun stopSlideFx() {
        slideAnim?.cancel()
        fxAnim?.cancel()
        slideAnim = null
        fxAnim = null
        java.util.Arrays.fill(offX, 0f)
        java.util.Arrays.fill(offY, 0f)
        java.util.Arrays.fill(fxKind, 0)
        slideT = 1f
        fxT = 1f
    }

    private fun stopAnims() {
        stopSlideFx()
        winAnim?.cancel()
        winAnim = null
        winT = 1f
        removeCallbacks(null)
    }

    override fun onDetachedFromWindow() {
        slideAnim?.cancel()
        fxAnim?.cancel()
        winAnim?.cancel()
        super.onDetachedFromWindow()
    }
}
