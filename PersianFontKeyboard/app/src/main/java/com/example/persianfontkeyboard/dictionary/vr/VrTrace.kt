package com.example.persianfontkeyboard.dictionary.vr

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.MotionEvent
import android.view.View
import com.example.persianfontkeyboard.AppLang

/** نشانه‌های یک کتیبه و امتیاز مشق. منطق خالص و آزمون‌پذیر. */
internal object VrSigns {
    /** نشانهٔ روز: برای یک روز ثابت است و هر روز به نشانهٔ بعدی می‌رود. */
    fun ofDay(signs: List<String>, day: Long): String? =
        if (signs.isEmpty()) null else signs.distinct().sorted().let { it[Math.floorMod(day, it.size.toLong()).toInt()] }

    /** اول نشانه‌های تمرین‌نشده، بعد ضعیف‌ترها؛ هر نشانه یک بار. */
    fun weakFirst(signs: List<String>, best: Map<String, Int>): List<String> = signs.distinct().sortedBy { best[it] ?: -1 }

    /** بازهٔ هر نشانه در متن؛ فاصله و جداکنندهٔ واژه (میخی) نشانه نیستند. */
    fun ranges(text: CharSequence): List<IntRange> {
        val out = ArrayList<IntRange>()
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val n = Character.charCount(cp)
            if (!Character.isWhitespace(cp) && cp != 0x103D0 && Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) out.add(i until i + n)
            i += n
        }
        return out
    }

    /**
     * امتیاز ۰..۱۰۰ از دو نقشهٔ [size]×[size]: چه سهمی از نشانه پوشانده شده و چه سهمی از قلم روی نشانه است.
     * [tol] لغزشِ مجاز بر حسب خانه.
     */
    fun score(sign: BooleanArray, ink: BooleanArray, size: Int, tol: Int = 5): Int {
        fun near(a: BooleanArray, i: Int): Boolean {
            val x = i % size; val y = i / size
            for (v in maxOf(0, y - tol)..minOf(size - 1, y + tol)) for (u in maxOf(0, x - tol)..minOf(size - 1, x + tol))
                if (a[v * size + u]) return true
            return false
        }
        fun share(from: BooleanArray, to: BooleanArray): Float {
            var all = 0; var hit = 0
            for (i in from.indices) if (from[i]) { all++; if (near(to, i)) hit++ }
            return if (all == 0) 0f else hit / all.toFloat()
        }
        val covered = share(sign, ink); val precise = share(ink, sign)
        return if (covered + precise == 0f) 0 else Math.round(200f * covered * precise / (covered + precise))
    }
}

/** مشق: نشانه خودکار از روی قلم کشیده می‌شود (کم‌رنگ) و کاربر با انگشت روی آن می‌نویسد. */
internal object VrTrace {
    private const val N = 160
    private fun book(c: Context) = c.getSharedPreferences("vr_trace", Context.MODE_PRIVATE)

    /** شمار نشانه‌هایی که تا حالا سنجیده شده‌اند. */
    fun practised(c: Context): Int = book(c).all.size

    /** دفترچهٔ مشق: بهترین امتیاز هر نشانه و تمرین دوبارهٔ ضعیف‌ها (زیر ۷۰). */
    fun notebook(act: Activity, tf: Typeface, style: (String) -> CharSequence) {
        val best = book(act).all.mapNotNull { (k, v) -> (v as? Int)?.let { k to it } }.toMap()
        val order = VrSigns.weakFirst(best.keys.toList(), best)
        val d = AlertDialog.Builder(act).setTitle(AppLang.t("دفترچهٔ مشق", "Tracing notebook"))
        if (order.isEmpty()) d.setMessage(AppLang.t("هنوز نشانه‌ای نسنجیده‌اید. دکمهٔ مشق روی کارت لوح را بزنید.", "Nothing checked yet. Use the trace button on a plaque card."))
        else d.setMessage(style(order.joinToString("\n") { "$it   ${best[it]}%" }))
        val weak = order.filter { (best[it] ?: 0) < 70 }
        if (weak.isNotEmpty()) d.setPositiveButton(AppLang.t("تمرین ضعیف‌ها", "Practice weak ones")) { _, _ ->
            show(act, style(weak.joinToString(" ")), tf)
        }
        d.setNegativeButton(AppLang.t("بستن", "Close"), null).show()
    }

    fun show(act: Activity, text: CharSequence, tf: Typeface) {
        val signs = VrSigns.ranges(text)
        if (signs.isEmpty()) return
        val pad = Pad(act, tf)
        var at = 0
        pad.sign = text.subSequence(signs[0].first, signs[0].last + 1)
        fun title() = AppLang.t("مشق نشانهٔ ${at + 1} از ${signs.size}", "Trace sign ${at + 1} of ${signs.size}")
        val d = AlertDialog.Builder(act).setTitle(title()).setView(pad)
            .setPositiveButton(AppLang.t("سنجیدن", "Check"), null)
            .setNeutralButton(AppLang.t("پاک کردن", "Clear"), null)
            .setNegativeButton(AppLang.t("بعدی", "Next"), null)
            .create()
        d.show()
        d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val s = pad.score()
            val key = pad.sign.toString()
            val best = maxOf(s, book(act).getInt(key, 0))
            book(act).edit().putInt(key, best).apply()
            d.setTitle(AppLang.t("شباهت: $s٪ (بهترین $best٪)", "Match: $s% (best $best%)"))
        }
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener { pad.clear(); d.setTitle(title()) }
        d.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            at = (at + 1) % signs.size
            pad.sign = text.subSequence(signs[at].first, signs[at].last + 1)
            pad.clear(); d.setTitle(title())
        }
    }

    private class Pad(context: Context, private val tf: Typeface) : View(context) {
        var sign: CharSequence = ""
        private val strokes = Path()
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xFF7A3E1A.toInt()
        }

        override fun onMeasure(w: Int, h: Int) {
            val side = minOf(MeasureSpec.getSize(w), (resources.displayMetrics.heightPixels * 0.55f).toInt())
            setMeasuredDimension(MeasureSpec.getSize(w), side)
        }

        private fun box(): RectF {
            val s = minOf(width, height).toFloat()
            return RectF((width - s) / 2f, 0f, (width + s) / 2f, s)
        }

        private fun drawSign(c: Canvas, side: Float, color: Int) {
            val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tf; textSize = side * 0.6f; this.color = color }
            val l = StaticLayout.Builder.obtain(sign, 0, sign.length, p, side.toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            c.save(); c.translate(0f, (side - l.height) / 2f); l.draw(c); c.restore()
        }

        override fun onDraw(canvas: Canvas) {
            val b = box()
            canvas.drawColor(0xFFE6D3A8.toInt())
            canvas.save(); canvas.translate(b.left, b.top); drawSign(canvas, b.width(), 0x55000000); canvas.restore()
            brush.strokeWidth = b.width() * 0.045f
            canvas.drawPath(strokes, brush)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { parent?.requestDisallowInterceptTouchEvent(true); strokes.moveTo(e.x, e.y); strokes.lineTo(e.x + 0.5f, e.y) }
                MotionEvent.ACTION_MOVE -> strokes.lineTo(e.x, e.y)
            }
            invalidate()
            return true
        }

        fun clear() { strokes.reset(); invalidate() }

        fun score(): Int {
            val b = box()
            if (b.width() <= 0f) return 0
            fun mask(draw: (Canvas) -> Unit): BooleanArray {
                val bmp = Bitmap.createBitmap(N, N, Bitmap.Config.ARGB_8888)
                draw(Canvas(bmp))
                val px = IntArray(N * N)
                bmp.getPixels(px, 0, N, 0, 0, N, N)
                bmp.recycle()
                return BooleanArray(px.size) { (px[it] ushr 24) > 96 }
            }
            val sign = mask { drawSign(it, N.toFloat(), 0xFF000000.toInt()) }
            val ink = mask { c ->
                c.scale(N / b.width(), N / b.width()); c.translate(-b.left, -b.top)
                brush.strokeWidth = b.width() * 0.045f
                c.drawPath(strokes, brush)
            }
            return VrSigns.score(sign, ink, N)
        }
    }
}
