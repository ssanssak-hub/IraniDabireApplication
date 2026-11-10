package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * مشخصات «سه‌بعدی‌سازی» یک ضربه؛ همراه ضربه در پروژه ذخیره می‌شود.
 */
data class ReliefSpec(
    /** قدرت برجستگی (باد‌شدگی) خط؛ ۰ = بدون سایه‌روشن. */
    val inflatePct: Int = 60,
    /** گردی/نرمی برجستگی؛ بیشتر = لولهٔ گردتر و پهن‌تر. */
    val roundPct: Int = 50,
    /** ضخامت (اکسترود) پشت خط. */
    val depthPct: Int = 35,
    /** جهت نور (درجه)؛ ۰ = راست، ۹۰ = بالا، ۱۳۵ = بالا-چپ. */
    val lightDeg: Int = 135,
    /** براقی (انعکاس نور). */
    val glossPct: Int = 40,
    /** پررنگی سایهٔ زمین. */
    val shadowPct: Int = 40
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("inf", inflatePct); put("rd", roundPct); put("dp", depthPct)
        put("li", lightDeg); put("gl", glossPct); put("sd", shadowPct)
    }

    companion object {
        fun fromJson(o: JSONObject): ReliefSpec = ReliefSpec(
            inflatePct = o.optInt("inf", 60).coerceIn(0, 100),
            roundPct = o.optInt("rd", 50).coerceIn(0, 100),
            depthPct = o.optInt("dp", 35).coerceIn(0, 100),
            lightDeg = o.optInt("li", 135).coerceIn(0, 359),
            glossPct = o.optInt("gl", 40).coerceIn(0, 100),
            shadowPct = o.optInt("sd", 40).coerceIn(0, 100)
        )
    }
}

class ReliefSettings(val enabled: Boolean, val spec: ReliefSpec)

/**
 * «سه‌بعدی‌سازی» همهٔ قلم‌ها (ثابت، متحرک و سه‌بعدی) بدون دست‌زدن به کد خود قلم‌ها.
 *
 * خودِ قلم عادی کشیده می‌شود (با متریال هم سازگار است) و سپس روی خروجی‌اش سه کار انجام می‌شود:
 *  ۱) برجستگی (Inflate): از شفافیت خط یک نقشهٔ ارتفاع نرم می‌سازیم و با نور، سایه‌روشن و برق‌انداز می‌دهیم.
 *  ۲) ضخامت (Extrude): چند کپی تیره‌تر پشت خط برای عمق، و سایهٔ زمین.
 *  ۳) چرخش ورق: کل خط مثل یک ورق با همان ماتریس ۳×۳ ابزار چرخش لمسی ([FreeDesign3DRotate])
 *     و همان پرسپکتیو [Mini3D] می‌چرخد.
 *
 * این توهم سه‌بعدی است نه هندسهٔ واقعی؛ هزینهٔ رندر برای خطوط متحرک و طولانی با سقف کیفیت محدود شده است.
 */
object FreeDesignRelief {

    private const val PREFS = "free_design_relief"

    /** بلندترین ضلع تصویر کاری (پیکسل) برای ضربه‌های ثابت و برای متحرک/زنده/هنگام چرخاندن. */
    private const val CAP_HIGH = 1400
    private const val CAP_LOW = 560
    private const val POOL_MAX_PX = 700_000
    private const val PERSP = 0.16f // همان ضریب پرسپکتیو Mini3D

    // ======================= تنظیمات =======================

    fun loadSettings(ctx: Context): ReliefSettings {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = ReliefSpec()
        val spec = ReliefSpec(
            inflatePct = p.getInt("inflate", d.inflatePct),
            roundPct = p.getInt("round", d.roundPct),
            depthPct = p.getInt("depth", d.depthPct),
            lightDeg = p.getInt("light", d.lightDeg),
            glossPct = p.getInt("gloss", d.glossPct),
            shadowPct = p.getInt("shadow", d.shadowPct)
        )
        return ReliefSettings(p.getBoolean("enabled", false), spec)
    }

    fun saveSettings(ctx: Context, enabled: Boolean, s: ReliefSpec) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled)
            .putInt("inflate", s.inflatePct).putInt("round", s.roundPct)
            .putInt("depth", s.depthPct).putInt("light", s.lightDeg)
            .putInt("gloss", s.glossPct).putInt("shadow", s.shadowPct).apply()
    }

    // ======================= حافظهٔ کاری =======================
    //
    // نکتهٔ مهم: بوم اصلی صفحه سخت‌افزاری است و drawBitmap فقط به بیت‌مپ «ارجاع» می‌دهد.
    // پس بیت‌مپ خروجی (out) هرگز دوباره استفاده یا recycle نمی‌شود؛ فقط تصویر کاری (layer)
    // و آرایه‌ها که پس از پایان کار دیگر لازم نیستند در حافظهٔ مشترک نگه داشته می‌شوند.

    private var layerBmp: Bitmap? = null
    private var fA: FloatArray? = null
    private var fT: FloatArray? = null
    private var iA: IntArray? = null
    private var iB: IntArray? = null

    private fun layerBitmap(w: Int, h: Int): Bitmap {
        val cur = layerBmp
        if (cur != null && !cur.isRecycled && cur.isMutable && cur.allocationByteCount >= w * h * 4) {
            cur.reconfigure(w, h, Bitmap.Config.ARGB_8888)
            return cur
        }
        cur?.recycle()
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { layerBmp = it }
    }

    private fun floats(old: FloatArray?, n: Int): FloatArray = if (old != null && old.size >= n) old else FloatArray(n)
    private fun ints(old: IntArray?, n: Int): IntArray = if (old != null && old.size >= n) old else IntArray(n)

    private fun releasePools() {
        layerBmp?.recycle(); layerBmp = null
        fA = null; fT = null; iA = null; iB = null
    }

    // ======================= کش نتیجه =======================

    /** نتیجهٔ پخته‌شدهٔ یک ضربه؛ چرخش ورق بعداً روی آن اعمال می‌شود پس تغییر چرخش دوباره‌سازی نمی‌خواهد. */
    private class Baked(val bmp: Bitmap, val b: RectF, val w: Int, val h: Int) {
        val bytes: Long get() = bmp.allocationByteCount.toLong()
    }

    private data class BakeKey(val k: Any, val sheet: Boolean, val low: Boolean, val dev: Int, val spec: ReliefSpec)

    private const val CACHE_MAX_BYTES = 40L * 1024 * 1024
    private val cache = LinkedHashMap<BakeKey, Baked>(16, 0.75f, true)
    private var cacheBytes = 0L

    private fun cachePut(key: BakeKey, v: Baked) {
        cache.put(key, v)?.let { cacheBytes -= it.bytes }
        cacheBytes += v.bytes
        val it = cache.entries.iterator()
        while (cacheBytes > CACHE_MAX_BYTES && cache.size > 1 && it.hasNext()) {
            val e = it.next()
            if (e.value === v) continue
            cacheBytes -= e.value.bytes
            it.remove() // بیت‌مپ recycle نمی‌شود؛ ممکن است هنوز در صف رسم صفحه باشد
        }
    }

    /** پاک‌کردن کش (مثلاً هنگام خروج از صفحه). */
    @Synchronized
    fun clearCache() {
        cache.clear(); cacheBytes = 0L
        releasePools()
    }

    // ======================= رندر =======================

    /**
     * ضربه را با برجستگی و ضخامت می‌کشد. [render] خودِ قلم (و متریال) را روی بوم داده‌شده می‌کشد.
     * [rot] اگر نال نباشد ماتریس چرخش ورق است (فقط برای قلم‌های غیرسه‌بعدی؛ قلم سه‌بعدی چرخش را در Mini3D می‌گیرد).
     * [cacheKey] برای ضربه‌های ثابت یک کلید یکتا بدهید تا نتیجه کش شود؛ برای قلم متحرک null بدهید.
     * اگر false برگردد (کمبود حافظه و…) صدازننده قلم را عادی می‌کشد.
     */
    @Synchronized
    fun draw(
        canvas: Canvas,
        cw: Int,
        ch: Int,
        pts: List<StrokePoint>,
        size: Float,
        spec: ReliefSpec,
        rot: FloatArray?,
        lowQuality: Boolean,
        cacheKey: Any?,
        render: (Canvas) -> Unit
    ): Boolean {
        if (pts.isEmpty()) return true
        var big = false
        try {
            val dev = deviceScale(canvas)
            val key = cacheKey?.let { BakeKey(it, rot != null, lowQuality, (dev * 10f).roundToInt(), spec) }
            var baked = key?.let { cache[it] }
            if (baked == null) {
                val r = bake(cw, ch, pts, size, spec, rot != null, lowQuality, dev, render)
                    ?: return true // بیرون از بوم؛ چیزی برای کشیدن نیست
                big = r.w * r.h > POOL_MAX_PX
                baked = r
                if (key != null) cachePut(key, r)
            }
            blit(canvas, baked, rot)
            return true
        } catch (_: Throwable) {
            big = true
            return false
        } finally {
            if (big) releasePools()
        }
    }

    /** بزرگ‌نمایی واقعی بوم مقصد (مثلاً خروجی ۲×)؛ بوم سخت‌افزاری ماتریس قابل‌اعتماد ندارد و ۱ برمی‌گرداند. */
    private fun deviceScale(canvas: Canvas): Float = try {
        if (canvas.isHardwareAccelerated) 1f else {
            val v = FloatArray(9)
            val mt = Matrix()
            @Suppress("DEPRECATION")
            canvas.getMatrix(mt)
            mt.getValues(v)
            kotlin.math.hypot(v[0], v[3]).coerceIn(1f, 3f)
        }
    } catch (_: Throwable) { 1f }

    private fun bake(
        cw: Int, ch: Int, pts: List<StrokePoint>, size: Float, spec: ReliefSpec,
        sheet: Boolean, lowQuality: Boolean, dev: Float, render: (Canvas) -> Unit
    ): Baked? {
            var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE
            var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (p in pts) {
                if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x
                if (p.y < y0) y0 = p.y; if (p.y > y1) y1 = p.y
            }
            val m = size * 6f + 48f
            val b = RectF(x0 - m, y0 - m, x1 + m, y1 + m)
            // با چرخش ورق، بخش بیرون بوم هم ممکن است به صفحه بیاید؛ پس برش فقط بدون چرخش
            if (!sheet && !b.intersect(0f, 0f, cw.toFloat(), ch.toFloat())) return null
            val bw = b.width(); val bh = b.height()
            if (bw < 2f || bh < 2f) return null

            val cap = if (lowQuality) CAP_LOW else CAP_HIGH
            val s = min(dev, cap / max(bw, bh))
            val w = max(2, ceil(bw * s).toInt())
            val h = max(2, ceil(bh * s).toInt())
            val n = w * h
            val sx = w / bw
            val sy = h / bh
            val sizePx = size * sx

            // ---- ۱) خود قلم روی تصویر کاری ----
            val layer = layerBitmap(w, h)
            layer.eraseColor(0)
            val lc = Canvas(layer)
            lc.scale(sx, sy)
            lc.translate(-b.left, -b.top)
            render(lc)

            val px = ints(iA, n).also { iA = it }
            layer.getPixels(px, 0, w, 0, 0, w, h)

            // ---- ۲) نقشهٔ ارتفاع از شفافیت ----
            val a = floats(fA, n).also { fA = it }
            val t = floats(fT, n).also { fT = it }
            for (i in 0 until n) a[i] = (px[i] ushr 24) / 255f

            val rpx = max(1.5f, sizePx * 0.5f * (0.35f + spec.roundPct / 100f * 1.1f))
            val r = max(1, (rpx * 0.8f).roundToInt())
            val colSum = FloatArray(w)
            repeat(3) { blurH(a, t, w, h, r); blurV(t, a, w, h, r, colSum) }

            var peak = 0f
            for (i in 0 until n) if (a[i] > peak) peak = a[i]
            val invPeak = 1f / max(peak, 0.25f)
            for (i in 0 until n) t[i] = sqrt(min(1f, a[i] * invPeak)) // پروفیل گرد (لوله)

            // ---- ۳) نورپردازی ----
            val ang = spec.lightDeg * PI / 180.0
            val l2x = cos(ang).toFloat()
            val l2y = -sin(ang).toFloat() // مختصات صفحه: بالا منفی است
            val lzRaw = 0.75f
            val ll = sqrt(l2x * l2x + l2y * l2y + lzRaw * lzRaw)
            val lx = l2x / ll; val ly = l2y / ll; val lz = lzRaw / ll
            var hx = lx; var hy = ly; var hz = lz + 1f
            val hl = sqrt(hx * hx + hy * hy + hz * hz)
            hx /= hl; hy /= hl; hz /= hl

            val inf = spec.inflatePct / 100f
            val k = inf * 2.2f * rpx * 0.5f
            val gain = 1.35f * (0.35f + 0.65f * inf)
            val gloss = spec.glossPct / 100f * 0.9f

            if (inf > 0f) {
                for (y in 1 until h - 1) {
                    var i = y * w + 1
                    for (x in 1 until w - 1) {
                        val c = px[i]
                        val al = c ushr 24
                        if (al != 0) {
                            val nx = -(t[i + 1] - t[i - 1]) * k
                            val ny = -(t[i + w] - t[i - w]) * k
                            val inv = 1f / sqrt(nx * nx + ny * ny + 1f)
                            val nxn = nx * inv; val nyn = ny * inv; val nzn = inv
                            val diff = nxn * lx + nyn * ly + nzn * lz
                            val mul = (1f + (diff - lz) * gain) * (0.86f + 0.14f * t[i])

                            var rr = (c shr 16) and 255
                            var gg = (c shr 8) and 255
                            var bb = c and 255
                            if (mul >= 1f) {
                                val f = min(1f, (mul - 1f) * 0.55f)
                                rr += ((255 - rr) * f).toInt(); gg += ((255 - gg) * f).toInt(); bb += ((255 - bb) * f).toInt()
                            } else {
                                rr = (rr * mul).toInt(); gg = (gg * mul).toInt(); bb = (bb * mul).toInt()
                            }
                            if (gloss > 0f) {
                                val sp = nxn * hx + nyn * hy + nzn * hz
                                if (sp > 0.7f) {
                                    val s2 = sp * sp; val s4 = s2 * s2; val s8 = s4 * s4; val s16 = s8 * s8
                                    val add = (255f * s16 * s16 * gloss).toInt()
                                    rr += add; gg += add; bb += add
                                }
                            }
                            px[i] = (al shl 24) or (rr.coerceIn(0, 255) shl 16) or (gg.coerceIn(0, 255) shl 8) or bb.coerceIn(0, 255)
                        }
                        i++
                    }
                }
            }

            // ---- ۴) سایهٔ زمین + ضخامت + روی خط ----
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val oc = Canvas(out)

            val depthPx = spec.depthPct / 100f * sizePx * 0.45f
            val maxSteps = if (lowQuality) 6 else 18
            val steps = min(depthPx.toInt(), maxSteps)
            val stepLen = if (steps > 0) depthPx / steps else 0f
            // پشت خط در جهت مخالف نور
            val ex = -l2x
            val ey = -l2y

            if (spec.shadowPct > 0) {
                val dist = depthPx * 0.6f + sizePx * 0.35f * spec.shadowPct / 100f
                val ox = (ex * dist).roundToInt()
                val oy = (ey * dist).roundToInt()
                val sh = ints(iB, n).also { iB = it }
                java.util.Arrays.fill(sh, 0, n, 0)
                val op = spec.shadowPct / 100f * 0.55f * 255f
                for (y in 0 until h) {
                    val ty = y + oy
                    if (ty < 0 || ty >= h) continue
                    for (x in 0 until w) {
                        val tx = x + ox
                        if (tx < 0 || tx >= w) continue
                        val v = a[y * w + x] * 1.5f
                        if (v > 0.02f) sh[ty * w + tx] = ((min(1f, v) * op).toInt() shl 24)
                    }
                }
                out.setPixels(sh, 0, w, 0, 0, w, h)
            }

            if (steps > 0) {
                // دیوارهٔ ضخامت از «پشت‌ترین» به جلو؛ لایه هنوز بدون سایه‌روشن است
                for (i in steps downTo 1) {
                    val f = 0.70f - 0.38f * (i.toFloat() / steps)
                    val cm = ColorMatrix(floatArrayOf(
                        f, 0f, 0f, 0f, 0f,
                        0f, f, 0f, 0f, 0f,
                        0f, 0f, f, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    ))
                    val pw = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
                    oc.drawBitmap(layer, ex * stepLen * i, ey * stepLen * i, pw)
                }
            }

            layer.setPixels(px, 0, w, 0, 0, w, h)
            oc.drawBitmap(layer, 0f, 0f, null)

            return Baked(out, b, w, h)
    }

    /** نتیجهٔ پخته‌شده را روی بوم می‌گذارد؛ با چرخش ورق اگر [rot] داده شده باشد. */
    private fun blit(canvas: Canvas, k: Baked, rot: FloatArray?) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        if (rot == null) {
            canvas.save()
            canvas.translate(k.b.left, k.b.top)
            canvas.scale(k.b.width() / k.w, k.b.height() / k.h)
            canvas.drawBitmap(k.bmp, 0f, 0f, paint)
            canvas.restore()
        } else {
            val mtx = sheetMatrix(rot, k.b, k.w, k.h) ?: return
            if (rot[8] < 0f) {
                // پشت ورق کمی تیره‌تر دیده شود
                val cm = ColorMatrix(floatArrayOf(
                    0.78f, 0f, 0f, 0f, 0f,
                    0f, 0.78f, 0f, 0f, 0f,
                    0f, 0f, 0.78f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                ))
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
            canvas.drawBitmap(k.bmp, mtx, paint)
        }
    }

    /**
     * ماتریسی که تصویر کاری را مثل یک ورقِ چرخیده با همان فرمول Mini3D (محور Y بالا، Z به سمت بیننده،
     * پرسپکتیو ۰٫۱۶) روی بوم می‌نشاند. چرخش حول مرکز کادر ضربه است.
     */
    private fun sheetMatrix(r: FloatArray, b: RectF, w: Int, h: Int): Matrix? {
        val hw = b.width() / 2f
        val hh = b.height() / 2f
        val unit = max(hw, hh)
        val cx = b.centerX(); val cy = b.centerY()
        val us = floatArrayOf(-hw, hw, hw, -hw)
        val vs = floatArrayOf(-hh, -hh, hh, hh)
        val dst = FloatArray(8)
        for (i in 0..3) {
            val x = us[i] / unit
            val y = -vs[i] / unit
            val fx = r[0] * x + r[1] * y
            val fy = r[3] * x + r[4] * y
            val fz = r[6] * x + r[7] * y
            val persp = 1f / (1f - fz * PERSP).coerceAtLeast(0.35f)
            dst[i * 2] = cx + fx * unit * persp
            dst[i * 2 + 1] = cy - fy * unit * persp
        }
        val src = floatArrayOf(0f, 0f, w.toFloat(), 0f, w.toFloat(), h.toFloat(), 0f, h.toFloat())
        val mtx = Matrix()
        return if (mtx.setPolyToPoly(src, 0, dst, 0, 4)) mtx else null
    }

    // ======================= محو سریع (جعبه‌ای) =======================

    private fun blurH(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int) {
        val inv = 1f / (2 * r + 1)
        for (y in 0 until h) {
            val o = y * w
            var sum = 0f
            for (x in 0..min(r, w - 1)) sum += src[o + x]
            for (x in 0 until w) {
                dst[o + x] = sum * inv
                val add = x + r + 1
                if (add < w) sum += src[o + add]
                val rem = x - r
                if (rem >= 0) sum -= src[o + rem]
            }
        }
    }

    /** محو عمودی ردیف‌به‌ردیف (سازگار با کش پردازنده). */
    private fun blurV(src: FloatArray, dst: FloatArray, w: Int, h: Int, r: Int, col: FloatArray) {
        val inv = 1f / (2 * r + 1)
        java.util.Arrays.fill(col, 0, w, 0f)
        for (y in 0..min(r, h - 1)) {
            val o = y * w
            for (x in 0 until w) col[x] += src[o + x]
        }
        for (y in 0 until h) {
            val o = y * w
            for (x in 0 until w) dst[o + x] = col[x] * inv
            val add = y + r + 1
            if (add < h) { val ao = add * w; for (x in 0 until w) col[x] += src[ao + x] }
            val rem = y - r
            if (rem >= 0) { val ro = rem * w; for (x in 0 until w) col[x] -= src[ro + x] }
        }
    }
}
