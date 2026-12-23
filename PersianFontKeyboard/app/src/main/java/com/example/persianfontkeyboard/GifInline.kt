package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.Spannable
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.util.LruCache
import android.view.View
import android.widget.TextView
import java.io.File
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * گیف داخل متن: در متن به‌صورت «🎞 + نویسه‌های نامرئی» ذخیره می‌شود (پیش‌نویس و متن‌های ذخیره‌شده حفظش می‌کنند)
 * و با [GifSpan] متحرک رسم می‌شود. خروجی متحرک و عکس/PDF از همین Span استفاده می‌کنند.
 */
object GifInline {
    private const val DIR = "talar_gifs" // همان پوشهٔ GifStore
    private const val PREFIX = "gif:"
    private const val FRAME_MS = 70L
    private val NAME = Regex("[0-9a-f]{40}")

    fun token(name: String): String {
        val sb = StringBuilder("\uD83C\uDF9E")
        for (ch in PREFIX + name) sb.appendCodePoint(0xE0000 + ch.code)
        return sb.toString()
    }

    /** نام گیف اگر این بازه توکن گیف است؛ وگرنه null. */
    fun decode(run: CharSequence): String? {
        val sb = StringBuilder()
        var i = 0
        while (i < run.length) {
            val cp = Character.codePointAt(run, i)
            i += Character.charCount(cp)
            if (cp in 0xE0020..0xE007E) sb.append((cp - 0xE0000).toChar())
        }
        if (!sb.startsWith(PREFIX)) return null
        return sb.substring(PREFIX.length).takeIf { NAME.matches(it) }
    }

    private val movies = object : LruCache<String, Movie>(12) {}

    private fun movie(c: Context, name: String): Movie? {
        movies.get(name)?.let { return it }
        return try {
            val bytes = File(File(c.applicationContext.filesDir, DIR), "$name.gif").readBytes()
            Movie.decodeByteArray(bytes, 0, bytes.size)
                ?.takeIf { it.width() > 0 && it.height() > 0 }
                ?.also { movies.put(name, it) }
        } catch (_: Throwable) {
            null
        }
    }

    /** اگر فایل گیف پیدا نشود null برمی‌گردد و همان 🎞 دیده می‌شود. */
    fun spanFor(c: Context, name: String): GifSpan? {
        val m = movie(c, name) ?: return null
        val d = c.resources.displayMetrics
        return GifSpan(m, d.widthPixels * 0.7f)
    }

    // هر TextView فقط یک Ticker دارد؛ خود View آن را (از راه listener) نگه می‌دارد
    private val tickers = WeakHashMap<TextView, WeakReference<Ticker>>()

    private fun hasGif(tv: TextView): Boolean {
        val sp = tv.text as? Spanned ?: return false
        return sp.getSpans(0, sp.length, GifSpan::class.java).isNotEmpty()
    }

    /** گیف‌های داخل [tv] را تا وقتی روی صفحه است پخش می‌کند. */
    fun bind(tv: TextView) {
        if (!hasGif(tv)) return
        val ticker = tickers[tv]?.get() ?: Ticker(tv).also {
            tickers[tv] = WeakReference(it)
            tv.addOnAttachStateChangeListener(it)
        }
        tv.removeCallbacks(ticker)
        tv.post(ticker)
    }

    private class Ticker(private val tv: TextView) : Runnable, View.OnAttachStateChangeListener {
        override fun run() {
            val text = tv.text as? Spanned ?: return
            val spans = text.getSpans(0, text.length, GifSpan::class.java)
            if (spans.isEmpty()) return
            if (tv.isShown) {
                // در کادر نوشتن، invalidate تنها کافی نیست؛ Span دوباره گذاشته می‌شود تا خط از نو رسم شود
                (text as? Spannable)?.let { e ->
                    for (s in spans) e.setSpan(s, e.getSpanStart(s), e.getSpanEnd(s), e.getSpanFlags(s))
                }
                tv.invalidate()
            }
            tv.removeCallbacks(this)
            tv.postDelayed(this, FRAME_MS)
        }

        override fun onViewAttachedToWindow(v: View) {
            v.post(this)
        }

        override fun onViewDetachedFromWindow(v: View) {
            v.removeCallbacks(this)
        }
    }
}

class GifSpan(private val movie: Movie, private val maxWidth: Float) : ReplacementSpan() {

    /** null = پخش زنده؛ عدد منفی = فریم ثابت؛ غیرمنفی = لحظهٔ خروجی متحرک (میلی‌ثانیه). */
    var exportClock: Long? = null

    private var buffer: Bitmap? = null
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    fun durationMs(): Long = movie.duration().toLong()

    fun exportCopy(width: Int): GifSpan = GifSpan(movie, width.toFloat()).also { it.exportClock = -1L }

    private fun size(paint: Paint): Pair<Float, Float> {
        var h = paint.textSize * 6f
        var w = h * movie.width() / movie.height()
        if (w > maxWidth && maxWidth > 0f) {
            h *= maxWidth / w
            w = maxWidth
        }
        return w to h
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val (w, h) = size(paint)
        if (fm != null) {
            fm.ascent = -h.toInt()
            fm.top = fm.ascent
            fm.descent = (paint.textSize * 0.2f).toInt()
            fm.bottom = fm.descent
        }
        return w.toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val (w, h) = size(paint)
        val dur = movie.duration()
        val clock = exportClock
        val time = when {
            dur <= 0 -> 0
            clock == null -> (SystemClock.uptimeMillis() % dur).toInt()
            clock < 0L -> 0
            else -> (clock % dur).toInt()
        }
        // Movie روی بوم سخت‌افزاری مطمئن نیست؛ اول روی بیت‌مپ رسم می‌شود
        val bmp = buffer ?: Bitmap.createBitmap(movie.width(), movie.height(), Bitmap.Config.ARGB_8888).also { buffer = it }
        bmp.eraseColor(Color.TRANSPARENT)
        movie.setTime(time)
        movie.draw(Canvas(bmp), 0f, 0f)
        canvas.drawBitmap(bmp, null, RectF(x, y - h, x + w, y.toFloat()), bitmapPaint)
    }
}
