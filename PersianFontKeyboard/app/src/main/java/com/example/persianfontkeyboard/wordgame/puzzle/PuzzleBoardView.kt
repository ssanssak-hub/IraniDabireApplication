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
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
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
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * صفحهٔ جورچین نگاره: تصویر مربعی به تکه‌هایی به شکل [PuzzleModel] بریده و درهم‌ریخته می‌شود.
 * مدل‌های چرخشی: لمس کاشی آن را می‌چرخاند؛ حلقه‌ها را می‌توان با انگشت چرخاند.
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
    var model = PuzzleModel.SQUARE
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
    private val full = RectF()
    private val shape = Path()                // شکل آخرین تکهٔ رسم‌شده، در مختصات صفحه
    private val pieceMatrix = Matrix()
    private var cellPaths = arrayOfNulls<Path>(0)
    private var cellPathsWidth = 0
    private var offDeg = FloatArray(0)        // باقی‌ماندهٔ زاویه برای انیمیشن چرخش
    private var dragAngle = 0f
    private var lastAngle = 0f

    private val cols get() = model.cols(n)
    private val rows get() = model.rows(n)
    private val cellW get() = width / cols.toFloat()
    private val cellH get() = width / rows.toFloat()
    private val rectShaped get() = model == PuzzleModel.SQUARE || model == PuzzleModel.RECT || model == PuzzleModel.SPIN

    private fun dp(v: Float): Float = v * resources.displayMetrics.density

    // ───────── شروع و بازیابی ─────────

    fun start(b: Bitmap, size: Int, m: PuzzleModel = PuzzleModel.SQUARE) {
        val k = size.coerceAtLeast(2)
        setup(b, k, m, m.scramble(k), 0)
    }

    /** بازی نیمه‌کاره را برمی‌گرداند؛ اگر داده نامعتبر یا همین حالا حل‌شده بود false. */
    fun restore(b: Bitmap, size: Int, p: IntArray, mv: Int, m: PuzzleModel = PuzzleModel.SQUARE): Boolean {
        if (size < 2 || !m.isValid(size, p) || m.isSolved(p)) return false
        setup(b, size, m, p.copyOf(), mv.coerceAtLeast(0))
        return true
    }

    private fun setup(b: Bitmap, size: Int, m: PuzzleModel, p: IntArray, mv: Int) {
        stopAnims()
        bmp = b
        n = size
        model = m
        cellPathsWidth = 0
        offDeg = FloatArray(p.size)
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

    fun correctCount(): Int = perm.indices.count { model.isHome(perm, it) }

    fun pieceCount(): Int = perm.size

    private fun updateDesc() {
        contentDescription = AppLang.t(
            "جورچین ${model.fa}؛ ${correctCount()} تکه از ${perm.size} در جای درست است",
            "${model.en} puzzle; ${correctCount()} of ${perm.size} pieces are in place"
        )
    }

    // ───────── اندازه و مختصات ─────────

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec).let { if (it <= 0) dp(300f).toInt() else it }
        setMeasuredDimension(w, w)
    }

    private fun cellAt(x: Float, y: Float): Int {
        if (x < 0f || y < 0f || x >= width || y >= height) return -1
        if (model == PuzzleModel.RINGS) {
            val half = width / 2f
            val ring = (hypot(x - half, y - half) / (half / n)).toInt()
            return if (ring < n) ring else -1
        }
        val c = (x / cellW).toInt().coerceIn(0, cols - 1)
        val r = (y / cellH).toInt().coerceIn(0, rows - 1)
        return r * cols + c
    }

    // ───────── رسم ─────────

    /** شکل تکه نسبت به گوشهٔ خانهٔ خودش (با اندازهٔ کنونی صفحه). */
    private fun cellPath(piece: Int): Path {
        if (cellPathsWidth != width || cellPaths.size != perm.size) {
            cellPathsWidth = width
            cellPaths = arrayOfNulls(perm.size)
        }
        return cellPaths[piece] ?: Path().also { p ->
            val o = PuzzleShapes.outline(model, piece, n)
            p.moveTo(o[0] * cellW, o[1] * cellH)
            for (i in 2 until o.size step 2) p.lineTo(o[i] * cellW, o[i + 1] * cellH)
            p.close()
            cellPaths[piece] = p
        }
    }

    private fun angleAt(pos: Int): Float = perm[pos] * 360f / model.turns + offDeg[pos] * (1f - slideT)

    /** تکهٔ [piece] را طوری می‌کشد که خانه‌اش در (left, top) باشد؛ [shape] و [dst] برای تزیین‌ها پر می‌شوند. */
    private fun drawPiece(canvas: Canvas, b: Bitmap, piece: Int, left: Float, top: Float, scale: Float, gap: Float, degrees: Float = 0f) {
        val cw = cellW
        val ch = cellH
        val pr = piece / cols
        val pc = piece % cols
        val cx = left + cw / 2f
        val cy = top + ch / 2f
        dst.set(cx - cw * scale / 2f + gap, cy - ch * scale / 2f + gap, cx + cw * scale / 2f - gap, cy + ch * scale / 2f - gap)
        shape.rewind()
        if (rectShaped) {
            val side = minOf(b.width, b.height)
            src.set(pc * side / cols, pr * side / rows, (pc + 1) * side / cols, (pr + 1) * side / rows)
            shape.addRect(dst, Path.Direction.CW)
            canvas.save()
            canvas.rotate(degrees, cx, cy)
            canvas.drawBitmap(b, src, dst, paint)
            canvas.restore()
            return
        }
        pieceMatrix.setTranslate(left, top)
        pieceMatrix.postScale(scale, scale, cx, cy)
        cellPath(piece).transform(pieceMatrix, shape)
        val w = width.toFloat()
        full.set(left - pc * cw, top - pr * ch, left - pc * cw + w, top - pr * ch + w)
        canvas.save()
        canvas.clipPath(shape)
        canvas.scale(scale, scale, cx, cy)
        canvas.drawBitmap(b, null, full, paint)
        canvas.restore()
        // خط دور تکه (مرز شکل‌ها دیده شود و لبهٔ برش نرم شود)
        stroke.color = 0x99000000.toInt()
        stroke.strokeWidth = dp(1.2f)
        canvas.drawPath(shape, stroke)
    }

    private fun drawDecor(canvas: Canvas, pos: Int, piece: Int, degrees: Float = 0f) {
        if (pos >= 0 && showHints && model.isHome(perm, pos)) {
            stroke.color = hintColor
            stroke.strokeWidth = dp(3f)
            canvas.drawPath(shape, stroke)
        }
        if (pos >= 0 && pos == selected) {
            stroke.color = selectColor
            stroke.strokeWidth = dp(4f)
            canvas.drawPath(shape, stroke)
        }
        if (showNumbers) {
            // در مدل چرخشی به‌جای شماره، فلشی که وقتی تکه درست است رو به بالاست
            val s = if (model.rotates) "▲" else (piece + 1).toString()
            numPaint.textSize = (dst.width() * 0.26f).coerceIn(dp(7f), dp(16f))
            val pad = dp(2.5f)
            val tw = numPaint.measureText(s)
            val l = if (rectShaped) dst.left + dp(3f) else dst.centerX() - tw / 2f - pad
            val t = if (rectShaped) dst.top + dp(3f) else dst.centerY() - numPaint.textSize / 2f
            canvas.save()
            canvas.rotate(degrees, dst.centerX(), dst.centerY())
            canvas.drawRoundRect(l, t, l + tw + pad * 2, t + numPaint.textSize + pad, dp(4f), dp(4f), pill)
            canvas.drawText(s, l + pad, t + numPaint.textSize * 0.85f, numPaint)
            canvas.restore()
        }
    }

    private fun animating(pos: Int): Boolean =
        (slideT < 1f && (offX[pos] != 0f || offY[pos] != 0f || offDeg[pos] != 0f)) || fxKind[pos] != 0

    private fun drawFx(canvas: Canvas, pos: Int) {
        if (fxKind[pos] == 0) return
        val a = (1f - fxT).coerceIn(0f, 1f)
        overlay.color = if (fxKind[pos] == 1) correctColor else wrongColor
        overlay.alpha = (a * (if (fxKind[pos] == 1) 150f else if (fxLight) 70f else 130f)).toInt()
        canvas.drawPath(shape, overlay)
        stroke.color = if (fxKind[pos] == 1) correctColor else wrongColor
        stroke.alpha = (a * 255f).toInt()
        stroke.strokeWidth = dp(3.5f)
        canvas.drawPath(shape, stroke)
        stroke.alpha = 255
    }

    /** حلقه‌های هم‌مرکز؛ گوشه‌های بیرون از بزرگ‌ترین دایره ثابت و راهنما هستند. */
    private fun drawRings(canvas: Canvas, b: Bitmap) {
        val w = width.toFloat()
        val c = w / 2f
        val step = c / n
        full.set(0f, 0f, w, w)
        canvas.drawBitmap(b, null, full, paint)
        for (k in 0 until n) {
            shape.rewind()
            shape.fillType = Path.FillType.EVEN_ODD
            shape.addCircle(c, c, step * (k + 1), Path.Direction.CW)
            if (k > 0) shape.addCircle(c, c, step * k, Path.Direction.CW)
            var angle = angleAt(k)
            if (dragging && k == dragFrom) angle += dragAngle
            canvas.save()
            canvas.clipPath(shape)
            canvas.rotate(angle, c, c)
            canvas.drawBitmap(b, null, full, paint)
            canvas.restore()
            drawFx(canvas, k)
            val picked = dragging && k == dragFrom
            val hinted = showHints && model.isHome(perm, k)
            stroke.color = if (picked) selectColor else if (hinted) hintColor else 0xCC000000.toInt()
            stroke.strokeWidth = dp(if (picked || hinted) 3f else 1.5f)
            canvas.drawCircle(c, c, step * (k + 1), stroke)
            if (showNumbers) {
                val rad = Math.toRadians(angle - 90.0)
                val r = step * (k + 0.5f)
                canvas.drawCircle(c + (r * kotlin.math.cos(rad)).toFloat(), c + (r * sin(rad)).toFloat(), dp(3.5f), numPaint)
            }
        }
        shape.fillType = Path.FillType.WINDING
    }

    private fun drawBoard(canvas: Canvas, b: Bitmap) {
        canvas.drawColor(boardColor)
        val cw = cellW
        val ch = cellH
        // تکه‌های غیرمستطیلی باید دقیقاً کنار هم بنشینند، پس درز ندارند
        val gap = if (rectShaped) dp(1.5f) * (if (solved) (1f - winT) else 1f) else 0f

        // نخست تکه‌های بی‌حرکت، بعد تکه‌های درحال‌انیمیشن (روی بقیه)
        for (moving in booleanArrayOf(false, true)) {
            for (pos in perm.indices) {
                if (dragging && pos == dragFrom) continue
                if (animating(pos) != moving) continue
                val k = 1f - slideT
                var scale = 1f
                var shake = 0f
                if (fxKind[pos] == 1) scale = 1f + 0.10f * sin(PI * fxT).toFloat()
                if (fxKind[pos] == 2) shake = sin(fxT * PI * 6.0).toFloat() * (1f - fxT) * dp(if (fxLight) 2.5f else 5f)
                val piece = if (model.rotates) pos else perm[pos]
                val angle = if (model.rotates) angleAt(pos) else 0f
                drawPiece(canvas, b, piece, (pos % cols) * cw + offX[pos] * k + shake, (pos / cols) * ch + offY[pos] * k, scale, gap, angle)
                drawFx(canvas, pos)
                drawDecor(canvas, pos, piece, angle)
            }
        }

        if (dragging && dragFrom >= 0) {
            // خانهٔ مقصد را پررنگ می‌کند
            val to = cellAt(dragX, dragY)
            if (to >= 0) {
                stroke.color = selectColor
                stroke.strokeWidth = dp(4f)
                val l = (to % cols) * cw
                val t = (to / cols) * ch
                canvas.drawRect(l + dp(2f), t + dp(2f), l + cw - dp(2f), t + ch - dp(2f), stroke)
            }
            val l = dragX - cw / 2f
            val t = dragY - ch / 2f
            if (rectShaped) canvas.drawRect(l + dp(1f), t + dp(1f), l + cw * 1.03f + dp(4f), t + ch * 1.03f + dp(4f), shadow)
            drawPiece(canvas, b, perm[dragFrom], l, t, 1.06f, gap)
            drawDecor(canvas, -1, perm[dragFrom])
        }
    }

    override fun onDraw(canvas: Canvas) {
        val b = bmp ?: return
        val w = width.toFloat()
        if (solved && winT >= 1f) {
            full.set(0f, 0f, w, w)
            canvas.drawBitmap(b, null, full, paint)
            return
        }
        if (model == PuzzleModel.RINGS) drawRings(canvas, b) else drawBoard(canvas, b)

        if (solved) {
            full.set(0f, 0f, w, w)
            // در شکل‌های فاصله‌دار، تصویر کامل آرام پدیدار می‌شود
            if (!rectShaped) {
                paint.alpha = (winT * 255f).toInt()
                canvas.drawBitmap(b, null, full, paint)
                paint.alpha = 255
            }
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
            full.set(0f, 0f, w, w)
            canvas.drawBitmap(b, null, full, paint)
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
                dragAngle = 0f
                lastAngle = angleOf(e.x, e.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragFrom >= 0 && model != PuzzleModel.SPIN) {
                    if (model == PuzzleModel.RINGS) {
                        val now = angleOf(e.x, e.y)
                        var d = now - lastAngle
                        if (d > 180f) d -= 360f
                        if (d < -180f) d += 360f
                        dragAngle += d
                        lastAngle = now
                    }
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
                    if (model.rotates) {
                        val wasDrag = dragging
                        dragging = false
                        dragFrom = -1
                        if (wasDrag) {
                            val step = 360f / model.turns
                            val steps = (dragAngle / step).roundToInt()
                            turn(from, steps, dragAngle - steps * step)
                        } else if (cellAt(e.x, e.y) == from) {
                            turn(from, 1, -360f / model.turns)
                        }
                    } else if (dragging) {
                        val to = cellAt(e.x, e.y)
                        val left = dragX - cellW / 2f
                        val top = dragY - cellH / 2f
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

    private fun angleOf(x: Float, y: Float): Float =
        Math.toDegrees(atan2((y - height / 2f).toDouble(), (x - width / 2f).toDouble())).toFloat()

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
        offX[from] = left - (from % cols) * cellW
        offY[from] = top - (from / cols) * cellH
        startSlide()
    }

    private fun swap(a: Int, b: Int, dragLeft: Float, dragTop: Float) {
        val wasA = model.isHome(perm, a)
        val wasB = model.isHome(perm, b)
        val t = perm[a]; perm[a] = perm[b]; perm[b] = t
        val okA = model.isHome(perm, a)
        val okB = model.isHome(perm, b)
        val gained = (okA && !wasA) || (okB && !wasB)
        val lost = (wasA && !okA) || (wasB && !okB)

        stopSlideFx()
        val la = (a % cols) * cellW
        val ta = (a / cols) * cellH
        val lb = (b % cols) * cellW
        val tb = (b / cols) * cellH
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
        finishMove(gained, lost)
    }

    /** چرخاندن تکه یا حلقه به اندازهٔ [steps] گام؛ [from] زاویهٔ باقی‌مانده برای انیمیشن است. */
    private fun turn(pos: Int, steps: Int, from: Float) {
        stopSlideFx()
        offDeg[pos] = from
        if (steps % model.turns == 0) {
            if (animate) startSlide() else offDeg[pos] = 0f
            invalidate()
            return
        }
        val was = model.isHome(perm, pos)
        perm[pos] = Math.floorMod(perm[pos] + steps, model.turns)
        val ok = model.isHome(perm, pos)
        if (ok) fxKind[pos] = 1
        if (was) fxKind[pos] = 2
        fxLight = false
        finishMove(ok, was)
    }

    private fun finishMove(gained: Boolean, lost: Boolean) {
        moves++
        if (animate) {
            startSlide()
            startFx()
        } else {
            stopSlideFx()
        }
        updateDesc()
        invalidate()
        onMove?.invoke()

        if (model.isSolved(perm)) {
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
        java.util.Arrays.fill(offDeg, 0f)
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
