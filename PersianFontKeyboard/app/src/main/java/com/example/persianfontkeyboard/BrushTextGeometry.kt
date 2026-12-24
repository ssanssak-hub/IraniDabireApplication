package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * مشخصات «قلمِ روی متن»: کدام قلم، روی خط مرکزی حروف یا دورِ آن‌ها، و ضریب ضخامت.
 * رنگ و آلفا از خود متن (شیء مستقل یا اسپن ویرایشگر اصلی) می‌آید.
 */
data class BrushTextSpec(
    val penId: String,
    val mode: Int = MODE_CENTER,
    val widthMul: Float = 1f,
    /** true = خودِ متن (با افکتش) زیر قلم هم کشیده می‌شود. */
    val under: Boolean = false,
    /** متریالِ اعمال‌شده روی قلم (مثل ضربه‌های طراحی آزاد)؛ null = بدون متریال. */
    val material: MaterialSpec? = null,
    /** سه‌بعدی‌سازی (برجستگی/ضخامت) روی قلم؛ null = بدون آن. */
    val relief: ReliefSpec? = null,
    /**
     * چرخش سه‌بعدیِ کل متن (ماتریس ۳×۳ ردیف‌به‌ردیف) برای قلم‌های سه‌بعدی (ثابت و متحرک)؛ null = بدون چرخش.
     * به‌صورت List نگه داشته می‌شود تا مقایسه/هشِ data class بر اساس محتوا باشد (کش و کلید بازرسم درست کار کند).
     */
    val rot3d: List<Float>? = null,
    /** شناسهٔ قلمی که صدایش برای این متن پخش شود (null = صدای خودِ قلم). */
    val soundPen: String? = null
) {
    /** ماتریس چرخش به‌صورت آرایه؛ فقط وقتی ۹ درایه دارد. */
    fun rotArray(): FloatArray? = rot3d?.takeIf { it.size == 9 }?.toFloatArray()

    fun toJson(): JSONObject {
        val o = JSONObject().put("pen", penId).put("mode", mode).put("wm", widthMul.toDouble())
        if (under) o.put("under", true)
        material?.let { o.put("mat", it.toJson()) }
        relief?.let { o.put("rl", it.toJson()) }
        rot3d?.takeIf { it.size == 9 }?.let { r ->
            val a = JSONArray()
            for (v in r) a.put(v.toDouble())
            o.put("rot", a)
        }
        soundPen?.let { o.put("snd", it) }
        return o
    }

    companion object {
        const val MODE_CENTER = 0
        const val MODE_OUTLINE = 1

        fun fromJson(o: JSONObject?): BrushTextSpec? {
            if (o == null) return null
            val id = o.optString("pen", "")
            if (id.isEmpty()) return null
            return BrushTextSpec(
                id,
                if (o.optInt("mode", 0) == MODE_OUTLINE) MODE_OUTLINE else MODE_CENTER,
                o.optDouble("wm", 1.0).toFloat().coerceIn(0.2f, 4f),
                o.optBoolean("under", false),
                o.optJSONObject("mat")?.let { MaterialSpec.fromJson(it) },
                o.optJSONObject("rl")?.let { ReliefSpec.fromJson(it) },
                o.optJSONArray("rot")?.let { a ->
                    if (a.length() == 9) List(9) { i -> a.optDouble(i, 0.0).toFloat() } else null
                },
                o.optString("snd", "").takeIf { it.isNotEmpty() && it.length <= 80 }
            )
        }
    }
}

/**
 * هندسهٔ آمادهٔ یک متن: چند مسیر (ضربه) با مختصات نسبت به مرکز چیدمان متن، به پیکسلِ بوم (بدون مقیاس شیء).
 * [strokeW] ضخامت معمولِ خطِ حروف است و اندازهٔ خودکار قلم از آن به دست می‌آید.
 */
class BrushGeometry(
    val strokes: List<List<StrokePoint>>,
    val layoutW: Float,
    val layoutH: Float,
    val strokeW: Float,
    val minX: Float, val minY: Float, val maxX: Float, val maxY: Float
) {
    private val bentCache = HashMap<Int, BrushGeometry>()
    private var shiftedKey: Long = Long.MIN_VALUE
    private var shiftedVal: List<List<StrokePoint>> = emptyList()

    /**
     * متن منحنی: هندسه روی کمان خم می‌شود (مثبت = قوس بالا، منفی = قوس پایین؛ مثل متن منحنیِ طراحی آزاد).
     * نتیجه برای هر زاویه کش می‌شود.
     */
    fun bent(angleDeg: Float): BrushGeometry {
        if (kotlin.math.abs(angleDeg) <= 0.5f || layoutW <= 1f || strokes.isEmpty()) return this
        val key = (angleDeg * 10f).toInt()
        synchronized(bentCache) { bentCache[key]?.let { return it } }
        val ang = Math.toRadians(angleDeg.toDouble()).toFloat()
        val up = ang > 0f
        val radius = (layoutW / kotlin.math.abs(ang)).coerceAtLeast(strokeW * 3f)
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        val out = ArrayList<List<StrokePoint>>(strokes.size)
        for (s in strokes) {
            val np = ArrayList<StrokePoint>(s.size)
            for (p in s) {
                val th = p.x / radius
                val nx: Float
                val ny: Float
                if (up) {
                    val r = radius - p.y
                    nx = r * kotlin.math.sin(th); ny = radius - r * kotlin.math.cos(th)
                } else {
                    val r = radius + p.y
                    nx = r * kotlin.math.sin(th); ny = -radius + r * kotlin.math.cos(th)
                }
                if (nx < x0) x0 = nx
                if (nx > x1) x1 = nx
                if (ny < y0) y0 = ny
                if (ny > y1) y1 = ny
                np.add(StrokePoint(nx, ny, p.t, p.pressure))
            }
            out.add(np)
        }
        val g = BrushGeometry(out, layoutW, layoutH, strokeW, x0, y0, x1, y1)
        synchronized(bentCache) { bentCache[key] = g }
        return g
    }

    /** نقطه‌ها با جابه‌جایی (dx,dy)؛ برای متریال/سه‌بعدی‌سازی که مختصات مثبتِ داخل بوم می‌خواهند. */
    @Synchronized
    fun shifted(dx: Float, dy: Float): List<List<StrokePoint>> {
        val k = (java.lang.Float.floatToIntBits(dx).toLong() shl 32) or (java.lang.Float.floatToIntBits(dy).toLong() and 0xFFFFFFFFL)
        if (k == shiftedKey) return shiftedVal
        val v = strokes.map { s -> s.map { StrokePoint(it.x + dx, it.y + dy, it.t, it.pressure) } }
        shiftedKey = k; shiftedVal = v
        return v
    }

    companion object {
        val EMPTY = BrushGeometry(emptyList(), 0f, 0f, 6f, 0f, 0f, 0f, 0f)
    }
}

/**
 * تبدیل متنِ تایپ‌شده به مسیرهای قابل رسم با قلم (Text → Path):
 *  ۱) متن با همان StaticLayoutِ طراحی آزاد (شکل‌دهی عربی، جهت، شکستن خط) روی ماسک رسم می‌شود،
 *  ۲) حالت «خط مرکزی»: ماسک با Zhang–Suen نازک می‌شود و اسکلت به مسیر تبدیل می‌شود؛
 *     حالت «دورِ حروف»: مرز ماسک ردیابی می‌شود،
 *  ۳) مسیرها ساده، نرم و یکنواخت نمونه‌برداری می‌شوند و زمان‌بندی نوشتن می‌گیرند.
 * ساخت روی ترد پس‌زمینه است و نتیجه کش می‌شود؛ تا آماده شدن، متن عادی نشان داده می‌شود.
 */
object BrushTextGeometry {

    private val cache = LruCache<String, BrushGeometry>(64)
    private val pending = HashSet<String>()
    private val waiters = HashMap<String, MutableList<() -> Unit>>()
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** جهت متن از اولین نویسهٔ جهت‌دار (مثل جعبهٔ ورودی)؛ بدون نویسهٔ جهت‌دار = [default]. */
    fun isRtl(text: String, default: Boolean): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            if (cp in BookPahlavi.PRIVATE_RANGE) return true
            when (Character.getDirectionality(cp).toInt()) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt() -> return true
                Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt() -> return false
            }
        }
        return default
    }

    /** آیا هیچ هندسه‌ای در حال ساخت نیست؟ (خروجی‌گیری قبل از رسم فریم‌ها منتظر همین می‌ماند) */
    fun isIdle(): Boolean = synchronized(this) { pending.isEmpty() }

    /** هندسه را برمی‌گرداند؛ اگر آماده نبود null و پس از ساخت [onReady] روی ترد اصلی صدا زده می‌شود. */
    fun get(
        text: String, typeface: Typeface, sizePx: Float, maxWidthPx: Int,
        rtl: Boolean, mode: Int, onReady: () -> Unit
    ): BrushGeometry? {
        val key = "${text}|${System.identityHashCode(typeface)}|${(sizePx * 2).toInt()}|$maxWidthPx|$rtl|$mode"
        synchronized(this) {
            cache.get(key)?.let { return it }
            waiters.getOrPut(key) { ArrayList() }.add(onReady)
            if (!pending.add(key)) return null
        }
        executor.execute {
            val g = try {
                build(text, typeface, sizePx, maxWidthPx, rtl, mode)
            } catch (_: Throwable) {
                BrushGeometry.EMPTY
            }
            main.post {
                val list: List<() -> Unit>
                synchronized(this) {
                    cache.put(key, g)
                    pending.remove(key)
                    list = waiters.remove(key) ?: emptyList()
                }
                for (cb in list) runCatching { cb() }
            }
        }
        return null
    }

    // ------------------------------------------------------------------ ساخت

    private const val PAD = 6

    private fun makeLayout(text: String, tf: Typeface, size: Float, width: Int, rtl: Boolean): StaticLayout {
        val paint = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf
            textSize = size
            color = Color.WHITE
        }
        return StaticLayout.Builder.obtain(text, 0, text.length, paint, width.coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setIncludePad(false)
            .build()
    }

    /**
     * حاشیهٔ لازمِ ماسک تا هیچ بخشی از حروف بریده نشود: بیرون‌زدگیِ واقعیِ جوهرِ هر سطر از جعبهٔ چیدمان.
     * حاشیه دو طرف یکسان است تا مرکز ماسک همان مرکز چیدمان بماند.
     */
    private fun inkPadding(layout: StaticLayout, width: Int): Pair<Int, Int> {
        val paint = layout.paint
        val text = layout.text.toString()
        val r = android.graphics.Rect()
        var overX = 0f
        var overY = 0f
        for (i in 0 until layout.lineCount) {
            val start = layout.getLineStart(i)
            val end = layout.getLineVisibleEnd(i)
            if (end <= start) continue
            paint.getTextBounds(text, start, end, r)
            val base = layout.getLineBaseline(i).toFloat()
            val left = layout.getLineLeft(i)
            overY = maxOf(overY, -(base + r.top), base + r.bottom - layout.height)
            overX = maxOf(overX, -(left + r.left), left + r.right - width)
        }
        // اندکی حاشیهٔ اضافه برای اثر ضخیم/کج و گردکردن‌ها
        val extra = ceil(paint.textSize * 0.15f).toInt()
        return Pair(PAD + extra + ceil(overX).toInt(), PAD + extra + ceil(overY).toInt())
    }

    private fun build(text: String, tf: Typeface, sizePx: Float, maxW: Int, rtl: Boolean, mode: Int): BrushGeometry {
        if (text.isBlank() || sizePx < 1f) return BrushGeometry.EMPTY
        // اندازهٔ اولیه (مقیاس ۱) برای تعیین مقیاس کاری
        val probe = TextPaint().apply { typeface = tf; textSize = sizePx }
        val desired = ceil(Layout.getDesiredWidth(text, probe).toDouble()).toInt() + 4
        val width1 = min(maxW.coerceAtLeast(8), desired)
        val l1 = makeLayout(text, tf, sizePx, width1, rtl)
        val lw1 = width1.toFloat()
        val lh1 = l1.height.toFloat().coerceAtLeast(1f)
        var s = (900f / max(lw1, lh1)).coerceIn(0.5f, 2f)
        while (s > 0.2f && (lw1 * s + 2 * PAD) * (lh1 * s + 2 * PAD) > 1_300_000f) s *= 0.85f
        val wSc = ceil((lw1 * s).toDouble()).toInt().coerceAtLeast(2)
        val layout = makeLayout(text, tf, sizePx * s, wSc, rtl)
        // برخی حرف‌ها (در دبیره ایرانی e q j l K E و …) از مرز ascent/descent فونت یا پهنای خود بیرون می‌زنند؛
        // اگر حاشیهٔ ماسک کم باشد بریده می‌شوند و قلم روی آن‌ها نمی‌نشیند.
        val (padX, padY) = inkPadding(layout, wSc)
        val bw = wSc + 2 * padX
        val bh = layout.height.coerceAtLeast(2) + 2 * padY
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val px = IntArray(bw * bh)
        try {
            val c = Canvas(bmp)
            c.translate(padX.toFloat(), padY.toFloat())
            layout.draw(c)
            bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
        } finally {
            bmp.recycle()
        }
        val mask = ByteArray(bw * bh)
        for (i in px.indices) if ((px[i] ushr 24) >= 100) mask[i] = 1
        // حاشیهٔ دور ماسک همیشه صفر است (دست‌کم PAD)
        val strokeWork = estimateStrokeWidth(mask, bw, bh).coerceAtLeast(2f)

        val work: ByteArray = if (mode == BrushTextSpec.MODE_OUTLINE) {
            val b = ByteArray(bw * bh)
            for (y in 1 until bh - 1) for (x in 1 until bw - 1) {
                val i = y * bw + x
                if (mask[i].toInt() == 1 &&
                    (mask[i - 1].toInt() == 0 || mask[i + 1].toInt() == 0 ||
                        mask[i - bw].toInt() == 0 || mask[i + bw].toInt() == 0)
                ) b[i] = 1
            }
            b
        } else {
            thin(mask, bw, bh)
            unitWidth(mask, bw, bh)
            mask
        }

        removeCornerPixels(work, bw, bh)
        val spur = max(4f, strokeWork * 0.9f)
        val raw = trace(work, bw, bh, spur, mode == BrushTextSpec.MODE_CENTER)

        val strokeCanvas = strokeWork / s
        val spacing = max(3f, strokeCanvas * 0.22f)
        val polys = ArrayList<List<Pair<Float, Float>>>()
        for (path in raw) {
            val pts = ArrayList<Pair<Float, Float>>(path.size)
            for (idx in path) {
                val x = idx % bw
                val y = idx / bw
                pts.add(Pair((x + 0.5f - bw / 2f) / s, (y + 0.5f - bh / 2f) / s))
            }
            var q = douglasPeucker(pts, 1.0f / s)
            repeat(2) { q = chaikin(q) }
            q = resample(q, spacing)
            q = ensureLength(q, strokeCanvas)
            if (q.size >= 2) polys.add(orient(q, rtl))
        }
        // ترتیب نوشتن: راست‌به‌چپ برای متن راست‌به‌چپ، وگرنه چپ‌به‌راست
        polys.sortWith { a, b ->
            val ax = a.sumOf { it.first.toDouble() } / a.size
            val bx = b.sumOf { it.first.toDouble() } / b.size
            val c = if (rtl) bx.compareTo(ax) else ax.compareTo(bx)
            if (c != 0) c else {
                val ay = a.sumOf { it.second.toDouble() } / a.size
                val by = b.sumOf { it.second.toDouble() } / b.size
                ay.compareTo(by)
            }
        }
        val out = ArrayList<List<StrokePoint>>(polys.size)
        var t = 0L
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (poly in polys) {
            val sp = ArrayList<StrokePoint>(poly.size)
            var prev: Pair<Float, Float>? = null
            for (p in poly) {
                if (prev != null) {
                    t += (hypot((p.first - prev.first).toDouble(), (p.second - prev.second).toDouble()) / 0.5).toLong().coerceAtLeast(1L)
                }
                sp.add(StrokePoint(p.first, p.second, t, 1f))
                if (p.first < x0) x0 = p.first
                if (p.first > x1) x1 = p.first
                if (p.second < y0) y0 = p.second
                if (p.second > y1) y1 = p.second
                prev = p
            }
            out.add(sp)
            t += 150L
        }
        if (out.isEmpty()) return BrushGeometry.EMPTY
        return BrushGeometry(out, lw1, lh1, strokeCanvas, x0, y0, x1, y1)
    }

    /** ضخامت معمولِ خط: میانهٔ طول رانِ افقی و عمودی (کمینهٔ دو میانه). */
    private fun estimateStrokeWidth(m: ByteArray, w: Int, h: Int): Float {
        val hist = IntArray(256)
        fun median(h2: IntArray): Int {
            var total = 0
            for (v in h2) total += v
            if (total == 0) return 0
            var acc = 0
            for (i in h2.indices) { acc += h2[i]; if (acc * 2 >= total) return i }
            return 0
        }
        for (y in 0 until h) {
            var run = 0
            for (x in 0..w) {
                if (x < w && m[y * w + x].toInt() == 1) run++ else { if (run > 0) hist[min(run, 255)]++; run = 0 }
            }
        }
        val mh = median(hist)
        java.util.Arrays.fill(hist, 0)
        for (x in 0 until w) {
            var run = 0
            for (y in 0..h) {
                if (y < h && m[y * w + x].toInt() == 1) run++ else { if (run > 0) hist[min(run, 255)]++; run = 0 }
            }
        }
        val mv = median(hist)
        return min(mh, mv).toFloat()
    }

    /** نازک‌سازی Zhang–Suen با فهرست پیکسل‌ها (سریع‌تر از پیمایش کل تصویر). */
    private fun thin(m: ByteArray, w: Int, h: Int) {
        var n = 0
        val pix = IntArray(m.size)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (m[i].toInt() == 1) pix[n++] = i
        }
        val del = IntArray(n.coerceAtLeast(1))
        var changed = true
        var guard = 0
        while (changed && guard++ < 200) {
            changed = false
            for (step in 0..1) {
                var dn = 0
                for (k in 0 until n) {
                    val i = pix[k]
                    val p2 = m[i - w].toInt(); val p3 = m[i - w + 1].toInt()
                    val p4 = m[i + 1].toInt(); val p5 = m[i + w + 1].toInt()
                    val p6 = m[i + w].toInt(); val p7 = m[i + w - 1].toInt()
                    val p8 = m[i - 1].toInt(); val p9 = m[i - w - 1].toInt()
                    val b = p2 + p3 + p4 + p5 + p6 + p7 + p8 + p9
                    if (b < 2 || b > 6) continue
                    var a = 0
                    if (p2 == 0 && p3 == 1) a++
                    if (p3 == 0 && p4 == 1) a++
                    if (p4 == 0 && p5 == 1) a++
                    if (p5 == 0 && p6 == 1) a++
                    if (p6 == 0 && p7 == 1) a++
                    if (p7 == 0 && p8 == 1) a++
                    if (p8 == 0 && p9 == 1) a++
                    if (p9 == 0 && p2 == 1) a++
                    if (a != 1) continue
                    if (step == 0) {
                        if (p2 * p4 * p6 != 0) continue
                        if (p4 * p6 * p8 != 0) continue
                    } else {
                        if (p2 * p4 * p8 != 0) continue
                        if (p2 * p6 * p8 != 0) continue
                    }
                    del[dn++] = i
                }
                if (dn > 0) {
                    changed = true
                    for (j in 0 until dn) m[del[j]] = 0
                    var w2 = 0
                    for (k in 0 until n) { val i = pix[k]; if (m[i].toInt() == 1) pix[w2++] = i }
                    n = w2
                }
            }
        }
    }

    // حلقهٔ همسایگان: N, NE, E, SE, S, SW, W, NW
    private val RING_DX = intArrayOf(0, 1, 1, 1, 0, -1, -1, -1)
    private val RING_DY = intArrayOf(-1, -1, 0, 1, 1, 1, 0, -1)

    /** جدول تعداد مؤلفه‌های ۸-همبند بین همسایگان (برای هر ترکیب ۸ بیتی). */
    private val COMP8: IntArray by lazy {
        val t = IntArray(256)
        for (v in 0 until 256) {
            val seen = BooleanArray(8)
            var c = 0
            for (i in 0 until 8) {
                if ((v shr i) and 1 == 0 || seen[i]) continue
                c++
                val st = ArrayList<Int>()
                st.add(i); seen[i] = true
                while (st.isNotEmpty()) {
                    val a = st.removeAt(st.size - 1)
                    for (b in 0 until 8) {
                        if ((v shr b) and 1 == 0 || seen[b]) continue
                        val d = max(abs(RING_DX[a] - RING_DX[b]), abs(RING_DY[a] - RING_DY[b]))
                        if (d == 1) { seen[b] = true; st.add(b) }
                    }
                }
            }
            t[v] = c
        }
        t
    }

    /**
     * Zhang–Suen روی خط‌های قطری اسکلت «نردبانی» دو پیکسلی می‌گذارد که همهٔ پیکسل‌هایش گره حساب
     * می‌شد و trace() آن‌ها را دور می‌ریخت؛ نتیجه: قلم روی بعضی حروف (دبیرهٔ ایرانی، پهلوی کتابی و ...)
     * ساقه‌های کج را نمی‌کشید. این تابع پیکسل‌های «ساده» (حذفشان اتصال را تغییر نمی‌دهد) را برمی‌دارد.
     */
    private fun unitWidth(m: ByteArray, w: Int, h: Int) {
        var changed = true
        var guard = 0
        while (changed && guard < 20) {
            changed = false
            guard++
            for (y in 1 until h - 1) for (x in 1 until w - 1) {
                val i = y * w + x
                if (m[i].toInt() != 1) continue
                var v = 0
                var n = 0
                for (k in 0 until 8) {
                    if (m[(y + RING_DY[k]) * w + x + RING_DX[k]].toInt() == 1) { v = v or (1 shl k); n++ }
                }
                if (n < 2) continue
                if ((v and 0x55) == 0x55) continue // هر چهار همسایهٔ ۴-جهته پر است
                if (COMP8[v] == 1) { m[i] = 0; changed = true }
            }
        }
    }

    private val DX = intArrayOf(-1, 0, 1, -1, 1, -1, 0, 1)
    private val DY = intArrayOf(-1, -1, -1, 0, 0, 1, 1, 1)

    /** پیکسل‌های پلکانیِ گوشه (دو همسایهٔ به‌هم‌چسبیده) حذف می‌شوند تا انشعاب کاذب نسازند. */
    private fun removeCornerPixels(m: ByteArray, w: Int, h: Int) {
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (m[i].toInt() != 1) continue
            var cnt = 0
            var ax = 0; var ay = 0; var bx = 0; var by = 0
            for (d in 0 until 8) {
                if (m[(y + DY[d]) * w + x + DX[d]].toInt() == 1) {
                    if (cnt == 0) { ax = DX[d]; ay = DY[d] } else if (cnt == 1) { bx = DX[d]; by = DY[d] }
                    cnt++
                }
            }
            if (cnt == 2 && abs(ax - bx) <= 1 && abs(ay - by) <= 1) m[i] = 0
        }
    }

    private fun degree(m: ByteArray, w: Int, i: Int): Int {
        var c = 0
        for (d in 0 until 8) if (m[i + DY[d] * w + DX[d]].toInt() == 1) c++
        return c
    }

    /** اسکلت یا مرز را به مسیرهای پیکسلی (نمایهٔ پیکسل‌ها) تبدیل می‌کند. */
    private fun trace(m: ByteArray, w: Int, h: Int, spurLen: Float, pruneSpurs: Boolean): List<IntArray> {
        val deg = ByteArray(m.size)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (m[i].toInt() == 1) deg[i] = degree(m, w, i).toByte()
        }
        fun isNode(i: Int): Boolean { val d = deg[i].toInt(); return d == 1 || d >= 3 }
        val vis = ByteArray(m.size)
        val out = ArrayList<IntArray>()

        fun emit(path: ArrayList<Int>, startNode: Boolean, endNode: Boolean) {
            if (path.size < 2) return
            val first = path.first(); val last = path.last()
            var len = 0f
            for (k in 1 until path.size) {
                val a = path[k - 1]; val b = path[k]
                len += hypot(((a % w) - (b % w)).toDouble(), ((a / w) - (b / w)).toDouble()).toFloat()
            }
            val dFirst = deg[first].toInt(); val dLast = deg[last].toInt()
            val junctionAdjacent = (startNode && dFirst >= 3) || (endNode && dLast >= 3)
            if (junctionAdjacent && len < 2.5f) return
            if (pruneSpurs && len < spurLen) {
                val spurA = startNode && dFirst == 1 && endNode && dLast >= 3
                val spurB = endNode && dLast == 1 && startNode && dFirst >= 3
                if (spurA || spurB) return
            }
            out.add(path.toIntArray())
        }

        fun nextOf(cur: Int, prev: Int): Int {
            var best = -1
            for (d in 0 until 8) {
                val nb = cur + DY[d] * w + DX[d]
                if (m[nb].toInt() != 1 || nb == prev) continue
                if (!isNode(nb) && vis[nb].toInt() == 1) continue
                // همسایهٔ چهارجهته را ترجیح بده تا مسیر کم‌پیچ‌تر شود
                if (best == -1 || DX[d] == 0 || DY[d] == 0) best = nb
            }
            return best
        }

        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val s = y * w + x
            if (m[s].toInt() != 1) continue
            if (deg[s].toInt() == 0) {
                // نقطهٔ تنها (مثل نقطهٔ حروف عربی): یک خط کوتاه افقی
                out.add(intArrayOf(s - 1, s, s + 1)) // فقط برای مختصات؛ بعداً ensureLength طولش را درست می‌کند
                vis[s] = 1
                continue
            }
            if (!isNode(s)) continue
            for (d in 0 until 8) {
                val n0 = s + DY[d] * w + DX[d]
                if (m[n0].toInt() != 1) continue
                if (isNode(n0)) {
                    // دو پیکسلِ جدا از بقیه (نقطهٔ ریز)
                    if (deg[s].toInt() == 1 && deg[n0].toInt() == 1 && s < n0) out.add(intArrayOf(s, n0))
                    continue
                }
                if (vis[n0].toInt() == 1) continue
                val path = ArrayList<Int>()
                path.add(s)
                var prev = s
                var cur = n0
                var endNode = false
                var guard = 0
                while (guard++ < 200000) {
                    path.add(cur)
                    if (isNode(cur)) { endNode = true; break }
                    vis[cur] = 1
                    val nx = nextOf(cur, prev)
                    if (nx == -1) break
                    prev = cur
                    cur = nx
                }
                emit(path, true, endNode)
            }
        }
        // حلقه‌های بدون گره (مثل «و» و «ه»)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val s = y * w + x
            if (m[s].toInt() != 1 || vis[s].toInt() == 1 || isNode(s)) continue
            val path = ArrayList<Int>()
            var prev = -1
            var cur = s
            var guard = 0
            while (guard++ < 200000) {
                path.add(cur)
                vis[cur] = 1
                val nx = nextOf(cur, prev)
                if (nx == -1) break
                prev = cur
                cur = nx
            }
            if (path.size >= 3) path.add(s) // بستن حلقه
            emit(path, false, false)
        }
        return out
    }

    private fun douglasPeucker(p: List<Pair<Float, Float>>, eps: Float): List<Pair<Float, Float>> {
        if (p.size < 3) return p
        val keep = BooleanArray(p.size)
        keep[0] = true; keep[p.size - 1] = true
        val stack = ArrayDeque<IntArray>()
        stack.addLast(intArrayOf(0, p.size - 1))
        while (stack.isNotEmpty()) {
            val (a, b) = stack.removeLast().let { it[0] to it[1] }
            var maxD = 0f
            var idx = -1
            val ax = p[a].first; val ay = p[a].second
            val bx = p[b].first; val by = p[b].second
            val dx = bx - ax; val dy = by - ay
            val len = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            for (i in a + 1 until b) {
                val d = if (len < 1e-6f) hypot((p[i].first - ax).toDouble(), (p[i].second - ay).toDouble()).toFloat()
                else abs(dy * p[i].first - dx * p[i].second + bx * ay - by * ax) / len
                if (d > maxD) { maxD = d; idx = i }
            }
            if (idx != -1 && maxD > eps) {
                keep[idx] = true
                stack.addLast(intArrayOf(a, idx))
                stack.addLast(intArrayOf(idx, b))
            }
        }
        val out = ArrayList<Pair<Float, Float>>()
        for (i in p.indices) if (keep[i]) out.add(p[i])
        return out
    }

    private fun chaikin(p: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        if (p.size < 3) return p
        val out = ArrayList<Pair<Float, Float>>(p.size * 2)
        out.add(p.first())
        for (i in 0 until p.size - 1) {
            val a = p[i]; val b = p[i + 1]
            out.add(Pair(a.first * 0.75f + b.first * 0.25f, a.second * 0.75f + b.second * 0.25f))
            out.add(Pair(a.first * 0.25f + b.first * 0.75f, a.second * 0.25f + b.second * 0.75f))
        }
        out.add(p.last())
        return out
    }

    private fun resample(p: List<Pair<Float, Float>>, step: Float): List<Pair<Float, Float>> {
        if (p.size < 2) return p
        val out = ArrayList<Pair<Float, Float>>()
        out.add(p.first())
        var carry = 0f
        for (i in 1 until p.size) {
            var ax = p[i - 1].first; var ay = p[i - 1].second
            val bx = p[i].first; val by = p[i].second
            var segLen = hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
            while (carry + segLen >= step) {
                val need = step - carry
                val tt = need / segLen
                ax += (bx - ax) * tt; ay += (by - ay) * tt
                out.add(Pair(ax, ay))
                segLen -= need
                carry = 0f
            }
            carry += segLen
        }
        val last = p.last()
        val lo = out.last()
        if (hypot((last.first - lo.first).toDouble(), (last.second - lo.second).toDouble()) > step * 0.3) out.add(last)
        else if (out.size >= 2) out[out.size - 1] = last
        return out
    }

    /** ضربهٔ بسیار کوتاه (نقطه) به یک خط کوتاه تبدیل می‌شود تا قلم چیزی بکشد. */
    private fun ensureLength(p: List<Pair<Float, Float>>, strokeW: Float): List<Pair<Float, Float>> {
        if (p.isEmpty()) return p
        var len = 0f
        for (i in 1 until p.size) len += hypot((p[i].first - p[i - 1].first).toDouble(), (p[i].second - p[i - 1].second).toDouble()).toFloat()
        if (len >= strokeW * 0.5f && p.size >= 2) return p
        var cx = 0f; var cy = 0f
        for (q in p) { cx += q.first; cy += q.second }
        cx /= p.size; cy /= p.size
        val half = max(1.2f, strokeW * 0.22f)
        return listOf(Pair(cx - half, cy), Pair(cx, cy), Pair(cx + half, cy))
    }

    private fun orient(p: List<Pair<Float, Float>>, rtl: Boolean): List<Pair<Float, Float>> {
        if (p.size < 2) return p
        val a = p.first(); val b = p.last()
        val dx = b.first - a.first; val dy = b.second - a.second
        val closed = hypot(dx.toDouble(), dy.toDouble()) < 2.0
        if (closed) return p
        val reverse = if (abs(dx) > abs(dy)) (if (rtl) dx > 0 else dx < 0) else dy < 0
        return if (reverse) p.reversed() else p
    }
}
