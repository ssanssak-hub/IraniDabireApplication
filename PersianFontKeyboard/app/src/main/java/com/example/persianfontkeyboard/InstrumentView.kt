package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import kotlin.math.floor
import kotlin.math.roundToInt

/** شکل هر ساز با نام نت‌ها. کشیدن انگشت روی سیم‌ها یا کلیدها هم می‌نوازد (زخمه/گلیساندو). */
class InstrumentView(
    context: Context,
    private val inst: () -> Inst,
    private val steps: () -> List<Int>,   // گام بر حسب ربع‌پرده
    private val octave: () -> Int,
    private val play: (Inst, List<Float>, Float) -> Unit
) : View(context) {
    private class Key(val r: RectF, val pitches: List<Float>)
    private val keys = ArrayList<Key>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val d = resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private val touching = HashMap<Int, Key>()
    private val repeats = HashMap<Int, Runnable>()
    var riz = false
    /** تعداد کلید سفید در هر ردیف و اولین کلید (جابه‌جایی) */
    var whiteCount = 8
        set(v) { field = v; releaseAll() }
    var scroll = 0
        set(v) { field = v; releaseAll() }
    // بازی ریتم: (زمان به میلی‌ثانیه، نت)
    private var game = emptyList<Pair<Long, Float>>()
    private val done = HashSet<Int>()
    private var gameStart = 0L
    private var score = 0
    fun startGame(notes: List<Pair<Long, Float>>) {
        game = notes; done.clear(); score = 0; gameStart = System.currentTimeMillis() + 2000; invalidate()
    }
    private fun judge(pitches: List<Float>) {
        val t = System.currentTimeMillis() - gameStart
        val i = game.indices.firstOrNull { it !in done && game[it].second in pitches && kotlin.math.abs(game[it].first - t) < 350 } ?: return
        done.add(i); score += if (kotlin.math.abs(game[i].first - t) < 150) 100 else 50
    }
    /** حلقه‌ای که روی کلید جمع می‌شود؛ وقتی به مرکز رسید بزنید. */
    private fun drawGame(c: Canvas) {
        if (game.isEmpty()) return
        val t = System.currentTimeMillis() - gameStart
        game.forEachIndexed { i, (at, p) ->
            val left = at - t
            if (i in done || left !in -250L..1500L) return@forEachIndexed
            val key = keys.firstOrNull { it.pitches.size == 1 && it.pitches[0] == p } ?: return@forEachIndexed
            paint.style = Paint.Style.STROKE; paint.strokeWidth = 4 * d; paint.color = Color.CYAN
            c.drawCircle(key.r.centerX(), key.r.centerY(), 12 * d + left.coerceAtLeast(0) * 0.04f * d, paint)
            paint.style = Paint.Style.FILL
        }
        val over = t > game.last().first + 1000
        text(c, (if (over) "پایان! امتیاز: " else "امتیاز: ") + score + " از " + game.size * 100, width / 2f, 24 * d, Color.YELLOW, 18f)
        if (t > game.last().first + 5000) game = emptyList()
        postInvalidateOnAnimation()
    }
    /** کلیدهای رهاشده و زمان رهاشدن، برای محو شدن نرم */
    private val released = HashMap<RectF, Long>()
    /** ۱ = زیر انگشت، بین ۰ و ۱ = در حال برگشت */
    private fun press(r: RectF): Float {
        if (touching.values.any { it.r == r }) return 1f
        val t = released[r] ?: return 0f
        return (1f - (System.currentTimeMillis() - t) / 260f).coerceIn(0f, 1f)
    }
    private fun shade(c: Int, f: Float): Int {
        fun m(v: Int) = if (f > 0) (v + (255 - v) * f).toInt() else (v * (1 + f)).toInt()
        return Color.rgb(m(Color.red(c)), m(Color.green(c)), m(Color.blue(c)))
    }
    /** حالت آموزش: کلید این نت با حلقهٔ سبز روشن می‌شود. */
    var target: Float? = null
        set(value) { field = value; invalidate() }
    private val names = listOf("دو", "دو♯", "ر", "ر♯", "می", "فا", "فا♯", "سل", "سل♯", "لا", "لا♯", "سی")

    private fun name(p: Float) =
        if (p % 1f == 0f) names[p.toInt().mod(12)] else names[(floor(p).toInt() + 1).mod(12)] + " کرن"
    private fun inScale(p: Float) = ((p - 60) * 2).roundToInt().mod(24) in steps()
    private fun quarterMode() = steps().any { it % 2 != 0 }
    private fun base() = 60f + inst().shift + 12 * octave()
    private fun scaleNotes(n: Int) = steps().let { s -> (0 until n).map { base() + (s[it % s.size] + 24 * (it / s.size)) / 2f } }

    private fun box(c: Canvas, r: RectF, color: Int, radius: Float = 6 * d) {
        paint.style = Paint.Style.FILL; paint.color = color
        paint.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(shade(color, 0.22f), color, shade(color, -0.28f)), null, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, radius, radius, paint)
        paint.shader = null
    }
    private fun blend(a: Int, b: Int, t: Float) = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    private fun text(c: Canvas, s: String, x: Float, y: Float, color: Int, size: Float = 11f) {
        paint.color = color; paint.textSize = size * d
        c.drawText(s, x, y, paint)
    }
    private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, w: Float) {
        paint.color = color; paint.strokeWidth = w
        c.drawLine(x1, y1, x2, y2, paint)
    }

    override fun onDraw(c: Canvas) {
        keys.clear()
        val w = width.toFloat(); val h = height.toFloat()
        when (inst()) {
            Inst.PIANO, Inst.ELECTRIC, Inst.ORGAN, Inst.SYNTH, Inst.ACCORDION -> keyboard(c, w, h)
            Inst.GUITAR -> neck(c, w, h, listOf(40, 45, 50, 55, 59, 64))
            Inst.BASS -> neck(c, w, h, listOf(28, 33, 38, 43))
            Inst.BANJO -> neck(c, w, h, listOf(50, 55, 59, 62))
            Inst.TAR, Inst.SETAR -> neck(c, w, h, listOf(48, 55, 60))
            Inst.OUD -> neck(c, w, h, listOf(38, 43, 48, 53, 57, 62))
            Inst.VIOLIN, Inst.KAMANCHEH -> neck(c, w, h, listOf(55, 62, 69, 76))
            Inst.CELLO -> neck(c, w, h, listOf(36, 43, 50, 57))
            Inst.SANTUR, Inst.QANUN, Inst.HARP -> zither(c, w, h)
            Inst.XYLOPHONE -> bars(c, w, h)
            Inst.NEY, Inst.FLUTE, Inst.CLARINET, Inst.SAX, Inst.TRUMPET -> wind(c, w, h)
            Inst.DRUMS -> kit(c, w, h)
        }
        val isKeys = inst() in listOf(Inst.PIANO, Inst.ELECTRIC, Inst.ORGAN, Inst.SYNTH, Inst.ACCORDION)
        if (!isKeys) keys.forEach { pressEffect(c, it.r) }
        val now = System.currentTimeMillis()
        released.values.removeAll { now - it > 260 }
        if (released.isNotEmpty()) postInvalidateOnAnimation()
        if (touching.isNotEmpty()) postInvalidateDelayed(32) // لرزش سیم
        drawGame(c)
        target?.let { p ->
            keys.firstOrNull { it.pitches.size == 1 && it.pitches[0] == p }?.let { k ->
                paint.style = Paint.Style.STROKE; paint.strokeWidth = 5 * d; paint.color = Color.GREEN
                c.drawRoundRect(k.r, 12 * d, 12 * d, paint)
                paint.style = Paint.Style.FILL
            }
        }
    }

    /** سیم می‌لرزد، پد و سوراخ ساز موج می‌زند. */
    private fun pressEffect(c: Canvas, r: RectF) {
        val a = press(r)
        if (a == 0f) return
        val round = minOf(r.width(), r.height()) / 2
        paint.style = Paint.Style.FILL; paint.color = Color.argb((110 * a).toInt(), 255, 210, 90)
        c.drawRoundRect(r, round, round, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 3 * d; paint.color = Color.argb((230 * a).toInt(), 255, 245, 200)
        val vertical = inst().let { it == Inst.GUITAR || it == Inst.BASS || it == Inst.BANJO || it == Inst.TAR ||
            it == Inst.SETAR || it == Inst.OUD || it == Inst.VIOLIN || it == Inst.KAMANCHEH || it == Inst.CELLO }
        val zither = inst() == Inst.SANTUR || inst() == Inst.QANUN || inst() == Inst.HARP
        if (vertical || zither) {
            val phase = (System.currentTimeMillis() % 1000) / 18.0
            val path = Path()
            for (i in 0..24) {
                val t = i / 24f
                val wave = (kotlin.math.sin(phase + t * 18) * kotlin.math.sin(t * Math.PI) * 5 * d * a).toFloat()
                val x = if (vertical) r.centerX() + wave else r.left + r.width() * t
                val y = if (vertical) r.top + r.height() * t else r.centerY() + wave
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            c.drawPath(path, paint)
        } else c.drawCircle(r.centerX(), r.centerY(), round * (1.15f - 0.4f * a), paint)
        paint.style = Paint.Style.FILL
    }

    /** دو ردیف کلاویه؛ در دستگاه‌های ربع‌پرده، کلیدهای سبز «کرن» هم دارد. */
    private fun keyboard(c: Canvas, w: Float, h: Float) {
        box(c, RectF(0f, 0f, w, h), if (inst() == Inst.ORGAN) Color.rgb(90, 40, 20) else Color.rgb(25, 25, 28), 0f)
        val n = whiteCount; val kw = w / n; val rh = h / 2
        val degrees = listOf(0, 2, 4, 5, 7, 9, 11)
        fun white(i: Int) = degrees[(i + scroll).mod(7)] + 12 * Math.floorDiv(i + scroll, 7)
        for (row in 0..1) {
            val low = base() + if (row == 0) 12 else 0
            val top = row * rh + 10 * d; val bottom = (row + 1) * rh - 4 * d
            fun key(r: RectF, p: Float, color: Int, fg: Int) {
                val a = press(r)
                val down = RectF(r.left + a * d, r.top + a * 6 * d, r.right - a * d, r.bottom + a * 2 * d)
                if (a < 1f) box(c, RectF(r.left, r.top + 4 * d, r.right, r.bottom + 3 * d), Color.argb(255, 8, 8, 10))
                box(c, down, if (a == 0f) color else blend(color, Color.rgb(255, 176, 40), a * 0.7f))
                keys.add(Key(r, listOf(p)))
                text(c, name(p), r.centerX(), r.bottom - 8 * d, fg, 10f)
                if (quarterMode() && inScale(p)) { paint.color = Color.rgb(230, 120, 0); c.drawCircle(r.centerX(), r.bottom - 28 * d, 4 * d, paint) }
            }
            for (k in 0 until n) key(RectF(k * kw + 1, top, (k + 1) * kw - 1, bottom), low + white(k), Color.WHITE, Color.BLACK)
            for (k in 0 until n - 1) if (white(k + 1) - white(k) == 2) {
                val x = (k + 1) * kw
                key(RectF(x - kw * 0.3f, top, x + kw * 0.3f, top + (bottom - top) * 0.58f), low + white(k) + 1, Color.BLACK, Color.WHITE)
            }
            if (quarterMode()) for (k in 0 until n - 1) {
                val p = low + white(k) + 0.5f
                val q = if (inScale(p)) p else low + white(k + 1) - 0.5f
                if (inScale(q)) {
                    val x = (k + 1) * kw
                    key(RectF(x - kw * 0.32f, top + (bottom - top) * 0.6f, x + kw * 0.32f, top + (bottom - top) * 0.78f), q, Color.rgb(20, 130, 90), Color.WHITE)
                }
            }
        }
    }

    /** دسته‌ی ساز: سیم‌ها عمودی و پرده‌ها افقی؛ گیتار ردیف آکورد هم دارد. */
    private fun neck(c: Canvas, w: Float, h: Float, open: List<Int>) {
        val chordH = if (inst() == Inst.GUITAR) 56 * d else 0f
        val bowed = inst().kind == Kind.SUSTAIN
        val offsets = (0..12).map { it / 2f }.filter { o -> o % 1f == 0f || (quarterMode() && open.any { inScale(it + o) }) }
        val sw = w / open.size; val fh = (h - chordH) / offsets.size
        box(c, RectF(0f, 0f, w, h), Color.rgb(150, 95, 45), 0f)
        box(c, RectF(sw * 0.15f, 0f, w - sw * 0.15f, h - chordH), if (bowed) Color.rgb(30, 22, 18) else Color.rgb(75, 45, 25), 10 * d)
        offsets.indices.forEach { f -> if (!bowed) line(c, 0f, (f + 1) * fh, w, (f + 1) * fh, Color.rgb(215, 215, 200), if (f == 0) 6 * d else 2 * d) }
        open.forEachIndexed { s, o ->
            val x = (s + 0.5f) * sw
            line(c, x, 0f, x, h - chordH, Color.rgb(225, 205, 150), (1 + (open.size - s) * 0.4f) * d)
            offsets.forEachIndexed { f, off ->
                val p = o + off + 12 * octave()
                keys.add(Key(RectF(s * sw, f * fh, (s + 1) * sw, (f + 1) * fh), listOf(p)))
                val y = (f + 0.5f) * fh
                paint.style = Paint.Style.FILL
                paint.color = if (inScale(p)) Color.rgb(255, 205, 80) else Color.argb(150, 40, 25, 15)
                c.drawCircle(x, y, minOf(sw, fh) * 0.38f, paint)
                text(c, name(p), x, y + 4 * d, if (inScale(p)) Color.BLACK else Color.LTGRAY, 9f)
            }
        }
        if (chordH > 0f) listOf("C" to listOf(48, 52, 55, 60, 64), "G" to listOf(43, 47, 50, 55, 59, 67),
            "Am" to listOf(45, 52, 57, 60, 64), "F" to listOf(41, 48, 53, 57, 60)).forEachIndexed { i, chord ->
            val r = RectF(i * w / 4 + 3, h - chordH + 3, (i + 1) * w / 4 - 3, h - 3)
            box(c, r, Color.rgb(40, 40, 45))
            keys.add(Key(r, chord.second.map { it + 12f * octave() }))
            text(c, chord.first, r.centerX(), r.centerY() + 6 * d, Color.WHITE, 16f)
        }
    }

    /** سنتور، قانون، هارپ: بدنه‌ی ذوزنقه با سیم‌های افقی. */
    private fun zither(c: Canvas, w: Float, h: Float) {
        val notes = scaleNotes(18).reversed()
        paint.style = Paint.Style.FILL; paint.color = Color.rgb(120, 70, 30)
        c.drawPath(Path().apply { moveTo(w * 0.18f, 0f); lineTo(w * 0.82f, 0f); lineTo(w, h); lineTo(0f, h); close() }, paint)
        val rh = h / notes.size
        notes.forEachIndexed { i, p ->
            val y = (i + 0.5f) * rh; val inset = w * 0.16f * (1 - y / h) + 8 * d
            line(c, inset, y, w - inset, y, Color.rgb(235, 220, 170), 1.5f * d)
            paint.color = Color.rgb(240, 230, 200)
            c.drawCircle(if (i % 2 == 0) w * 0.35f else w * 0.65f, y, rh * 0.28f, paint) // خرک
            text(c, name(p), w / 2, y - 3 * d, Color.WHITE, 10f)
            keys.add(Key(RectF(0f, i * rh, w, (i + 1) * rh), listOf(p)))
        }
    }

    private fun bars(c: Canvas, w: Float, h: Float) {
        val notes = scaleNotes(10)
        box(c, RectF(0f, 0f, w, h), Color.rgb(35, 35, 40), 0f)
        val bw = w / notes.size
        notes.forEachIndexed { i, p ->
            val cut = h * 0.025f * i
            val r = RectF(i * bw + 3, cut + 8 * d, (i + 1) * bw - 3, h - cut - 8 * d)
            box(c, r, Color.HSVToColor(floatArrayOf(i * 32f, 0.65f, 0.85f)))
            text(c, name(p), r.centerX(), r.centerY(), Color.BLACK)
            keys.add(Key(r, listOf(p)))
        }
    }

    /** سازهای بادی: لوله‌ی ساز با سوراخ‌ها/کلیدها. */
    private fun wind(c: Canvas, w: Float, h: Float) {
        val color = when (inst()) {
            Inst.NEY -> Color.rgb(200, 165, 100); Inst.FLUTE -> Color.rgb(175, 180, 190)
            Inst.CLARINET -> Color.rgb(30, 30, 32); else -> Color.rgb(200, 155, 40)
        }
        box(c, RectF(w * 0.36f, 0f, w * 0.64f, h), color, w * 0.08f)
        if (inst() == Inst.SAX || inst() == Inst.TRUMPET) box(c, RectF(w * 0.22f, h * 0.9f, w * 0.78f, h), color, w * 0.2f)
        val notes = scaleNotes(10)
        val rh = h * 0.9f / notes.size
        notes.forEachIndexed { i, p ->
            val y = (i + 0.5f) * rh
            paint.style = Paint.Style.FILL; paint.color = Color.rgb(15, 10, 8)
            c.drawCircle(w / 2, y, rh * 0.36f, paint)
            text(c, name(p), w * 0.82f, y + 5 * d, Color.GRAY, 15f)
            keys.add(Key(RectF(0f, i * rh, w, (i + 1) * rh), listOf(p)))
        }
    }

    /** ست درام و سازهای کوبه‌ای به شکل دایره. */
    private fun kit(c: Canvas, w: Float, h: Float) {
        box(c, RectF(0f, 0f, w, h), Color.rgb(28, 28, 34), 0f)
        // نت، نام، x، y، شعاع (نسبت به اندازه‌ی صفحه)
        fun pad(p: Int, label: String, x: Float, y: Float, size: Float, color: Int) {
            val rad = minOf(w, h) * size
            paint.style = Paint.Style.FILL; paint.color = color; c.drawCircle(w * x, h * y, rad, paint)
            paint.color = Color.rgb(230, 225, 215); c.drawCircle(w * x, h * y, rad * 0.8f, paint)
            text(c, label, w * x, h * y + 4 * d, Color.BLACK)
            keys.add(Key(RectF(w * x - rad, h * y - rad, w * x + rad, h * y + rad), listOf(p.toFloat())))
        }
        val gold = Color.rgb(210, 170, 50); val red = Color.rgb(170, 35, 40); val wood = Color.rgb(130, 80, 40)
        pad(49, "سنج", 0.18f, 0.12f, 0.15f, gold); pad(46, "های‌هت باز", 0.82f, 0.12f, 0.15f, gold)
        pad(42, "های‌هت", 0.14f, 0.38f, 0.13f, gold); pad(45, "تام", 0.5f, 0.2f, 0.15f, red)
        pad(38, "اسنر", 0.45f, 0.43f, 0.16f, red); pad(39, "دست", 0.82f, 0.4f, 0.13f, Color.DKGRAY)
        pad(36, "کیک", 0.5f, 0.66f, 0.19f, red)
        pad(63, "تنبک تُم", 0.14f, 0.85f, 0.13f, wood); pad(64, "تنبک بَک", 0.38f, 0.89f, 0.1f, wood)
        pad(65, "دف دُم", 0.64f, 0.89f, 0.11f, wood); pad(66, "دف زنگ", 0.87f, 0.83f, 0.11f, wood)
    }

    /** هنگام پخش، کلید نتی که نواخته می‌شود لحظه‌ای فرو می‌رود. */
    fun flash(pitch: Float) {
        val key = keys.firstOrNull { it.pitches.size == 1 && it.pitches[0] == pitch } ?: return
        released[key.r] = System.currentTimeMillis() + 150
        invalidate()
    }

    fun releaseAll() { handler.removeCallbacksAndMessages(null); repeats.clear(); touching.clear(); released.clear(); invalidate() }

    private fun lift(id: Int) { touching.remove(id)?.let { released[it.r] = System.currentTimeMillis(); invalidate() }; repeats.remove(id)?.let { handler.removeCallbacks(it) } }

    private fun touch(id: Int, x: Float, y: Float) {
        val key = keys.lastOrNull { it.r.contains(x, y) }
        val old = touching[id]
        if (old != null && key != null && old.r == key.r) return
        lift(id)
        if (key == null) return
        touching[id] = key
        val who = inst()
        // هرچه پایین‌تر روی کلید بزنید، محکم‌تر
        val vel = 0.55f + 0.45f * ((y - key.r.top) / key.r.height()).coerceIn(0f, 1f)
        performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        invalidate()
        judge(key.pitches)
        play(who, key.pitches, vel)
        if (riz) {
            val repeat = object : Runnable {
                override fun run() { play(who, key.pitches, vel); handler.postDelayed(this, 85) }
            }
            repeats[id] = repeat
            handler.postDelayed(repeat, 85)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> touch(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_MOVE -> for (n in 0 until e.pointerCount) touch(e.getPointerId(n), e.getX(n), e.getY(n))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> lift(e.getPointerId(i))
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        return true
    }
}
