package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.LruCache
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.dictionary.WordGlyphRow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/** باریک‌سازی (Zhang–Suen) یک ماسک دودویی تا اسکلت یک‌پیکسلی؛ بدون وابستگی به اندروید. */
object GridThinning {
    fun thin(m: BooleanArray, w: Int, h: Int) {
        val del = IntArray(w * h)
        var changed = true
        while (changed) {
            changed = false
            for (step in 0..1) {
                var n = 0
                for (y in 1 until h - 1) for (x in 1 until w - 1) {
                    val i = y * w + x
                    if (!m[i]) continue
                    val p2 = m[i - w]; val p3 = m[i - w + 1]; val p4 = m[i + 1]; val p5 = m[i + w + 1]
                    val p6 = m[i + w]; val p7 = m[i + w - 1]; val p8 = m[i - 1]; val p9 = m[i - w - 1]
                    var b = 0
                    if (p2) b++; if (p3) b++; if (p4) b++; if (p5) b++
                    if (p6) b++; if (p7) b++; if (p8) b++; if (p9) b++
                    if (b < 2 || b > 6) continue
                    var a = 0
                    if (!p2 && p3) a++; if (!p3 && p4) a++; if (!p4 && p5) a++; if (!p5 && p6) a++
                    if (!p6 && p7) a++; if (!p7 && p8) a++; if (!p8 && p9) a++; if (!p9 && p2) a++
                    if (a != 1) continue
                    if (step == 0) {
                        if (p2 && p4 && p6) continue
                        if (p4 && p6 && p8) continue
                    } else {
                        if (p2 && p4 && p8) continue
                        if (p2 && p6 && p8) continue
                    }
                    del[n++] = i
                }
                if (n > 0) {
                    for (k in 0 until n) m[del[k]] = false
                    changed = true
                }
            }
        }
    }
}

/** یک نتیجهٔ تطبیق شکل با نگارش واژه. */
class GlyphHit(val row: WordGlyphRow, val text: String, val score: Float)

/**
 * تطبیق دست‌خطِ نوشته‌شده با «نگارش» واژه‌های فرهنگ در همهٔ زبان‌ها و دبیره‌ها:
 * متن هر واژه (واژه، دبیرهٔ ایرانی، نگارش لاتین و عربی/فارسی) با فونت درستش رندر، اسکلت‌گیری و با دست‌خط مقایسه می‌شود.
 * دبیره‌های باستانی با فونت پایهٔ برنامه و بقیهٔ خط‌ها با فونت سیستم (و جایگزین‌های آن) کشیده می‌شوند.
 */
object GlyphMatcher {

    private const val GW = 160
    private const val GH = 64
    private const val SAMPLES = 96
    private const val PREFILTER = 350

    private class Entry(val sig: ShapeSig, val dens: FloatArray)

    private val cache = LruCache<String, Entry>(1200)
    private val lock = Any()
    private var bmp: Bitmap? = null
    private val px = IntArray(GW * GH)
    private val mask = BooleanArray(GW * GH)

    private class Cand(val row: WordGlyphRow, val text: String, val base: Boolean, val key: String)

    private fun clean(s: String): String = buildString {
        for (ch in s) if (ch !in '\u200E'..'\u200F' && ch !in '\u202A'..'\u202E' && ch != '\u2066' && ch != '\u2067' && ch != '\u2068' && ch != '\u2069') append(ch)
    }.trim()

    private fun hasAncient(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.codePointAt(i)
            if (AncientGlyphs.isAncient(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    private fun variantsOf(r: WordGlyphRow): List<Cand> {
        val out = ArrayList<Cand>(4)
        val seen = HashSet<String>()
        fun add(text: String, base: Boolean, tag: String) {
            val t = clean(text)
            if (t.isEmpty() || t.length > 40 || !seen.add(t)) return
            out.add(Cand(r, t, base, r.id + ":" + r.updatedAt + ":" + tag))
        }
        // دبیرهٔ ایرانی همیشه با فونت پایه؛ دبیره‌های باستانی (و دبیرهٔ ایرانی) واژه هم با فونت پایه
        val baseTerm = hasAncient(r.term) || r.script.contains("دبیره ایرانی") || r.language == "irani_dabireh"
        add(r.term, baseTerm, "t")
        add(r.iranianWriting, true, "i")
        add(r.latinWriting, false, "l")
        add(r.arabicWriting, false, "a")
        return out
    }

    private fun paintFor(tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = tf
        textSize = 120f
        color = Color.WHITE
    }

    /** نسبت پهنا به بلندیِ جوهرِ متن (ارزان؛ برای پیش‌گزینش). */
    private fun aspectOf(p: Paint, text: String, r: Rect): Float {
        p.getTextBounds(text, 0, text.length, r)
        return max(r.width(), 1).toFloat() / max(r.height(), 1)
    }

    /** متن را رندر، اسکلت‌گیری و به امضای نقطه‌ای + نقشهٔ تراکم تبدیل می‌کند. باید زیر قفل صدا زده شود. */
    private fun build(text: String, p: Paint, r: Rect): Entry? {
        p.getTextBounds(text, 0, text.length, r)
        if (r.width() < 2 || r.height() < 2) return null
        val b = bmp ?: Bitmap.createBitmap(GW, GH, Bitmap.Config.ARGB_8888).also { bmp = it }
        b.eraseColor(0)
        val c = Canvas(b)
        val sc = min((GW - 6f) / r.width(), (GH - 6f) / r.height())
        c.translate((GW - r.width() * sc) / 2f, (GH - r.height() * sc) / 2f)
        c.scale(sc, sc)
        c.translate(-r.left.toFloat(), -r.top.toFloat())
        c.drawText(text, 0f, 0f, p)
        b.getPixels(px, 0, GW, 0, 0, GW, GH)
        var any = false
        for (i in px.indices) {
            val on = (px[i] ushr 24) > 110
            mask[i] = on
            if (on) any = true
        }
        if (!any) return null
        // حاشیهٔ ۱ پیکسلی خالی بماند
        for (x in 0 until GW) { mask[x] = false; mask[(GH - 1) * GW + x] = false }
        for (y in 0 until GH) { mask[y * GW] = false; mask[y * GW + GW - 1] = false }
        GridThinning.thin(mask, GW, GH)
        // نقاط اسکلت به ترتیب ستون (x) و بعد y؛ نمونه‌برداری یکنواخت تا SAMPLES نقطه
        var cnt = 0
        for (x in 0 until GW) for (y in 0 until GH) if (mask[y * GW + x]) cnt++
        if (cnt < 2) return null
        val xs = FloatArray(cnt)
        val ys = FloatArray(cnt)
        var k = 0
        for (x in 0 until GW) for (y in 0 until GH) if (mask[y * GW + x]) { xs[k] = x.toFloat(); ys[k] = y.toFloat(); k++ }
        val n = min(cnt, SAMPLES)
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        for (i in 0 until n) {
            val idx = if (n == cnt) i else (i.toLong() * (cnt - 1) / (n - 1)).toInt()
            sx[i] = xs[idx]; sy[i] = ys[idx]
        }
        var minX = Float.MAX_VALUE; var maxX = -Float.MAX_VALUE
        var minY = Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var cx = 0f; var cy = 0f
        for (i in 0 until n) {
            minX = min(minX, sx[i]); maxX = max(maxX, sx[i])
            minY = min(minY, sy[i]); maxY = max(maxY, sy[i])
            cx += sx[i]; cy += sy[i]
        }
        cx /= n; cy /= n
        val w = maxX - minX + 1f
        val h = maxY - minY + 1f
        val s = 1f / max(w, h)
        val pts = FloatArray(n * 2)
        for (i in 0 until n) {
            pts[i * 2] = (sx[i] - cx) * s
            pts[i * 2 + 1] = (sy[i] - cy) * s
        }
        val sig = ShapeSig(pts, w / h, 1)
        return Entry(sig, ShapeMatcher.density(sig))
    }

    /**
     * [rows] را (حداکثر [PREFILTER] نامزدِ هم‌شکل‌تر از نظر نسبت پهنا به بلندی) با [query] می‌سنجد
     * و [top] واژهٔ برتر را برمی‌گرداند.
     */
    suspend fun rank(ctx: Context, query: ShapeSig, rows: List<WordGlyphRow>, top: Int): List<GlyphHit> =
        withContext(Dispatchers.Default) {
            if (rows.isEmpty()) return@withContext emptyList()
            val baseTf = AncientGlyphs.baseTypeface(ctx.applicationContext) ?: Typeface.DEFAULT
            val basePaint = paintFor(baseTf)
            val sysPaint = paintFor(Typeface.DEFAULT)
            val r = Rect()
            val qd = ShapeMatcher.density(query)

            // ۱) پیش‌گزینش ارزان با نسبت پهنا/بلندی
            class Scored(val c: Cand, val pen: Float)
            val pool = ArrayList<Scored>(rows.size * 2)
            for (row in rows) for (c in variantsOf(row)) {
                val a = aspectOf(if (c.base) basePaint else sysPaint, c.text, r)
                pool.add(Scored(c, abs(ln(a / query.aspect))))
            }
            pool.sortBy { it.pen }
            val short = if (pool.size > PREFILTER) pool.subList(0, PREFILTER) else pool

            // ۲) رندر + اسکلت + امتیاز
            val best = HashMap<String, GlyphHit>()
            for (sc in short) {
                val c = sc.c
                var e = cache.get(c.key)
                if (e == null) {
                    e = synchronized(lock) { build(c.text, if (c.base) basePaint else sysPaint, r) } ?: continue
                    cache.put(c.key, e)
                }
                val s = ShapeMatcher.glyphScore(query, qd, e.sig, e.dens)
                val old = best[c.row.id]
                if (old == null || old.score < s) best[c.row.id] = GlyphHit(c.row, c.text, s)
            }
            best.values.sortedByDescending { it.score }.take(top)
        }
}
