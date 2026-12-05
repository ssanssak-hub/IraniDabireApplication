package com.example.persianfontkeyboard

import android.graphics.Path
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * «متن روی مسیر»: متن (چه عادی چه با قلم) روی یک مسیر آماده خم می‌شود.
 * مسیرها بر حسب طول کمان ساخته می‌شوند، پس عرض حروف حفظ می‌شود (نه کشیده شود نه فشرده).
 * مبدأ مسیر همیشه (-طول/۲، ۰) است؛ بعد از خم‌شدن، هندسه دور مرکزِ جعبه‌اش قرار می‌گیرد.
 */
object TextPathPresets {

    val ids = listOf("wave", "scurve", "zigzag", "hill", "rise", "circle", "spiral")

    fun title(id: String): String = when (id) {
        "wave" -> AppLang.t("موج", "Wave")
        "scurve" -> AppLang.t("S شکل", "S-curve")
        "zigzag" -> AppLang.t("زیگزاگ", "Zigzag")
        "hill" -> AppLang.t("تپه (برآمدگی)", "Hill")
        "rise" -> AppLang.t("شیب رو به بالا", "Rising slope")
        "circle" -> AppLang.t("دایره", "Circle")
        "spiral" -> AppLang.t("مارپیچ", "Spiral")
        else -> AppLang.t("بدون مسیر", "No path")
    }

    private fun smooth(t: Float) = t * t * (3f - 2f * t)

    private fun tri(t: Float): Float {
        val f = t - kotlin.math.floor(t)
        return if (f < 0.5f) 4f * f - 1f else 3f - 4f * f
    }

    /** مسیر خام: نقطه‌های (x,y) به‌صورت آرایهٔ متوالی [x0,y0,x1,y1,…]؛ [length] طول کمانِ تقریبیِ لازم برای متن. */
    fun build(id: String, length: Float, amp: Float): FloatArray {
        val l = length.coerceAtLeast(1f)
        val n = 160
        val pts = FloatArray((n + 1) * 2)
        fun put(i: Int, x: Float, y: Float) { pts[i * 2] = x; pts[i * 2 + 1] = y }
        when (id) {
            "wave" -> for (i in 0..n) { val t = i / n.toFloat(); put(i, -l / 2 + t * l, amp * sin(2.0 * PI * 1.5 * t).toFloat()) }
            "scurve" -> for (i in 0..n) { val t = i / n.toFloat(); put(i, -l / 2 + t * l, amp * (1f - 2f * smooth(t))) }
            "zigzag" -> for (i in 0..n) { val t = i / n.toFloat(); put(i, -l / 2 + t * l, amp * tri(4f * t)) }
            "hill" -> for (i in 0..n) { val t = i / n.toFloat(); put(i, -l / 2 + t * l, -amp * sin(PI * t).toFloat()) }
            "rise" -> for (i in 0..n) { val t = i / n.toFloat(); put(i, -l / 2 + t * l, amp * (0.5f - t) * 1.6f) }
            "circle" -> {
                val r = l / (2f * PI.toFloat())
                for (i in 0..n) {
                    val a = 2.0 * PI * (i / n.toFloat() - 0.5)
                    put(i, (r * sin(a)).toFloat(), (-r * cos(a)).toFloat() + r)
                }
            }
            "spiral" -> {
                val turns = 1.6
                val r1 = 1.0; val r2 = 0.35
                var len = 0.0
                val raw = DoubleArray((n + 1) * 2)
                for (i in 0..n) {
                    val t = i / n.toDouble()
                    val a = 2.0 * PI * turns * (t - 0.5)
                    val r = r1 - (r1 - r2) * t
                    raw[i * 2] = r * sin(a); raw[i * 2 + 1] = -r * cos(a)
                    if (i > 0) len += hypot(raw[i * 2] - raw[i * 2 - 2], raw[i * 2 + 1] - raw[i * 2 - 1])
                }
                val k = (l / len.coerceAtLeast(1e-6)).toFloat()
                for (i in 0..n) put(i, raw[i * 2].toFloat() * k, raw[i * 2 + 1].toFloat() * k)
            }
            else -> for (i in 0..n) { val t = i / n.toFloat(); put(i, -l / 2 + t * l, 0f) }
        }
        return pts
    }

    /** اندازهٔ جعبهٔ دربرگیرندهٔ مسیر (پهنا، بلندی). */
    fun extent(id: String, length: Float, amp: Float): Pair<Float, Float> {
        val p = build(id, length, amp)
        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (i in 0 until p.size / 2) {
            x0 = min(x0, p[i * 2]); x1 = max(x1, p[i * 2]); y0 = min(y0, p[i * 2 + 1]); y1 = max(y1, p[i * 2 + 1])
        }
        return (x1 - x0) to (y1 - y0)
    }

    /** مسیر اندروید (برای متن عادی با drawTextOnPath). */
    fun androidPath(id: String, length: Float, amp: Float): Path {
        val p = build(id, length, amp)
        val path = Path()
        path.moveTo(p[0], p[1])
        for (i in 1 until p.size / 2) path.lineTo(p[i * 2], p[i * 2 + 1])
        return path
    }
}

/** نقشهٔ «طول کمان ← نقطه و جهت» روی یک مسیر چندپاره. */
class TextPathMap(private val pts: FloatArray) {
    private val n = pts.size / 2
    private val cum = FloatArray(n)
    val total: Float

    init {
        for (i in 1 until n) cum[i] = cum[i - 1] + hypot(pts[i * 2] - pts[i * 2 - 2], pts[i * 2 + 1] - pts[i * 2 - 1])
        total = cum[n - 1]
    }

    /** خروجی: [x, y, زاویهٔ مماس بر حسب رادیان]. بیرون از مسیر، در امتداد انتها ادامه می‌یابد. */
    fun at(s: Float, out: FloatArray) {
        var i = 1
        if (s <= 0f) i = 1
        else if (s >= total) i = n - 1
        else {
            var lo = 1; var hi = n - 1
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (cum[mid] >= s) hi = mid else lo = mid + 1 }
            i = lo
        }
        val x0 = pts[i * 2 - 2]; val y0 = pts[i * 2 - 1]; val x1 = pts[i * 2]; val y1 = pts[i * 2 + 1]
        val seg = (cum[i] - cum[i - 1]).coerceAtLeast(1e-6f)
        val t = (s - cum[i - 1]) / seg
        out[0] = x0 + (x1 - x0) * t
        out[1] = y0 + (y1 - y0) * t
        out[2] = atan2(y1 - y0, x1 - x0)
    }
}

private val pathCache = WeakHashMap<BrushGeometry, HashMap<String, BrushGeometry>>()

/**
 * هندسهٔ متنِ قلم را روی مسیر آماده می‌گذارد: x هر نقطه = فاصلهٔ روی مسیر، y = فاصله از مسیر (عمود).
 * نتیجه دور مرکز جعبه‌اش قرار می‌گیرد و برای هر (مسیر، دامنه) کش می‌شود.
 */
fun BrushGeometry.alongPath(kind: String, amp: Float): BrushGeometry {
    if (kind.isEmpty() || layoutW <= 1f || strokes.isEmpty()) return this
    val key = kind + "|" + (amp * 100f).toInt()
    synchronized(pathCache) { pathCache[this]?.get(key)?.let { return it } }
    val ampPx = amp * max(layoutH, strokeW * 4f)
    val map = TextPathMap(TextPathPresets.build(kind, layoutW, ampPx))
    val tmp = FloatArray(3)
    var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
    val mapped = ArrayList<List<StrokePoint>>(strokes.size)
    for (s in strokes) {
        val np = ArrayList<StrokePoint>(s.size)
        for (p in s) {
            map.at(p.x + layoutW / 2f, tmp)
            // عمود بر مسیر (y رو به پایین مثبت است)
            val nx = tmp[0] - sin(tmp[2]) * p.y
            val ny = tmp[1] + cos(tmp[2]) * p.y
            if (nx < x0) x0 = nx; if (nx > x1) x1 = nx
            if (ny < y0) y0 = ny; if (ny > y1) y1 = ny
            np.add(StrokePoint(nx, ny, p.t, p.pressure))
        }
        mapped.add(np)
    }
    val cx = (x0 + x1) / 2f
    val cy = (y0 + y1) / 2f
    val centered = mapped.map { s -> s.map { StrokePoint(it.x - cx, it.y - cy, it.t, it.pressure) } }
    val g = BrushGeometry(centered, layoutW, layoutH, strokeW, x0 - cx, y0 - cy, x1 - cx, y1 - cy)
    synchronized(pathCache) { pathCache.getOrPut(this) { HashMap() }[key] = g }
    return g
}

/** پنجرهٔ انتخاب مسیر و دامنهٔ آن؛ هر تغییر همان لحظه به [onChange] می‌رسد. */
object TextPathDialog {
    fun show(activity: AppCompatActivity, kind: String, amp: Float, onChange: (String, Float) -> Unit) {
        var curKind = kind
        var curAmp = amp.coerceIn(0.2f, 3f)
        val d = activity.resources.displayMetrics.density
        val label = TextView(activity).apply { textSize = 12f }
        fun refreshLabel() {
            label.text = AppLang.t("دامنهٔ مسیر: ${(curAmp * 100).toInt()}٪", "Path amplitude: ${(curAmp * 100).toInt()}%")
        }
        refreshLabel()
        val bar = SeekBar(activity).apply {
            max = 280
            progress = ((curAmp * 100f).toInt() - 20).coerceIn(0, 280)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    curAmp = (p + 20) / 100f
                    refreshLabel()
                    if (fromUser && curKind.isNotEmpty()) onChange(curKind, curAmp)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        val all = listOf("") + TextPathPresets.ids
        val group = android.widget.RadioGroup(activity)
        all.forEachIndexed { i, id ->
            group.addView(android.widget.RadioButton(activity).apply {
                this.id = 1000 + i
                text = TextPathPresets.title(id)
                isChecked = id == kind
            })
        }
        group.setOnCheckedChangeListener { _, checkedId ->
            curKind = all[(checkedId - 1000).coerceIn(0, all.lastIndex)]
            onChange(curKind, curAmp)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((12 * d).toInt(), (4 * d).toInt(), (12 * d).toInt(), 0)
            addView(android.widget.ScrollView(activity).apply { addView(group) },
                LinearLayout.LayoutParams(-1, (activity.resources.displayMetrics.heightPixels * 0.38f).toInt()))
            addView(label)
            addView(bar)
        }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("متن روی مسیر", "Text on a path"))
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "OK"), null)
            .show()
    }
}
