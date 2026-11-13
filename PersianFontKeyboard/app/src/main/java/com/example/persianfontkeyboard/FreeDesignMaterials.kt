package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * مشخصات متریالِ اعمال‌شده روی یک ضربه؛ همراه ضربه در پروژه ذخیره می‌شود.
 */
data class MaterialSpec(
    val id: String,
    /** اندازهٔ بافت (درصد)؛ ۱۰۰ = حدود ۳۰٪ پهنای بوم. */
    val scalePct: Int = 100,
    val angleDeg: Int = 0,
    /** چقدر از سایه‌روشنِ خود قلم (برجستگی ۳بعدی، سایه) روی متریال بماند. */
    val shadePct: Int = 60,
    /** ترکیب رنگ خود قلم با متریال. */
    val tintPct: Int = 0,
    /** true = عکس متریال روی هر خط کشیده می‌شود (به‌جای کاشی‌وار). */
    val stretch: Boolean = false,
    /** سرعت حرکت بافت در قلم‌های متحرک و سه‌بعدی؛ ۰ = ثابت. */
    val scrollPct: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("sc", scalePct); put("an", angleDeg); put("sh", shadePct)
        put("ti", tintPct); put("st", stretch); put("sp", scrollPct)
    }

    companion object {
        fun fromJson(o: JSONObject): MaterialSpec? {
            val id = o.optString("id", "")
            if (id.isEmpty()) return null
            return MaterialSpec(
                id = id,
                scalePct = o.optInt("sc", 100).coerceIn(10, 400),
                angleDeg = o.optInt("an", 0).coerceIn(0, 359),
                shadePct = o.optInt("sh", 60).coerceIn(0, 100),
                tintPct = o.optInt("ti", 0).coerceIn(0, 100),
                stretch = o.optBoolean("st", false),
                scrollPct = o.optInt("sp", 0).coerceIn(0, 100)
            )
        }
    }
}

data class DesignMaterial(val id: String, val title: String, val builtIn: Boolean)

class MaterialSettings(val enabled: Boolean, val spec: MaterialSpec)

/**
 * متریال‌های «طراحی آزاد»: چند متریال آماده (ساخته‌شده با کد، بدون افزایش حجم برنامه)،
 * متریال‌های کاربر (عکس/فایل از گوشی) و کشیدن ضربه با متریال برای همهٔ قلم‌ها
 * (ثابت، متحرک و سه‌بعدی) بدون دست‌زدن به کد خود قلم‌ها.
 */
object FreeDesignMaterials {

    private const val TILE = 256
    private const val DIR = "free_design_materials"
    private const val INDEX = "index.json"
    private const val PREFS = "free_design_material"
    private const val NEUTRAL = 0xFFBDBDBD.toInt()

    fun isBuiltIn(id: String) = id.startsWith("m_")

    // ======================= تنظیمات =======================

    fun loadSettings(ctx: Context): MaterialSettings {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val spec = MaterialSpec(
            id = p.getString("id", "m_gold") ?: "m_gold",
            scalePct = p.getInt("scale", 100),
            angleDeg = p.getInt("angle", 0),
            shadePct = p.getInt("shade", 60),
            tintPct = p.getInt("tint", 0),
            stretch = p.getBoolean("stretch", false),
            scrollPct = p.getInt("scroll", 0)
        )
        return MaterialSettings(p.getBoolean("enabled", false), spec)
    }

    fun saveSettings(ctx: Context, enabled: Boolean, s: MaterialSpec) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", enabled).putString("id", s.id)
            .putInt("scale", s.scalePct).putInt("angle", s.angleDeg)
            .putInt("shade", s.shadePct).putInt("tint", s.tintPct)
            .putBoolean("stretch", s.stretch).putInt("scroll", s.scrollPct).apply()
    }

    // ======================= فهرست =======================

    private class Builtin(val id: String, val title: String, val build: (TileGen) -> Bitmap)

    private val builtinDefs: List<Builtin> by lazy { makeBuiltins() }

    val builtIns: List<DesignMaterial> by lazy {
        builtinDefs.map { DesignMaterial(it.id, it.title, true) }
    }

    private fun dir(ctx: Context): File =
        File(ctx.applicationContext.filesDir, DIR).also { if (!it.exists()) it.mkdirs() }

    @Synchronized
    fun userMaterials(ctx: Context): List<DesignMaterial> {
        val f = File(dir(ctx), INDEX)
        if (!f.exists()) return emptyList()
        return try {
            val a = JSONArray(f.readText(Charsets.UTF_8))
            val out = ArrayList<DesignMaterial>()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                val id = o.getString("id")
                if (File(dir(ctx), "$id.img").exists()) out.add(DesignMaterial(id, o.optString("title", id), false))
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun writeIndex(ctx: Context, list: List<DesignMaterial>) {
        val a = JSONArray()
        for (m in list) a.put(JSONObject().apply { put("id", m.id); put("title", m.title) })
        File(dir(ctx), INDEX).writeText(a.toString(), Charsets.UTF_8)
    }

    fun titleOf(ctx: Context, id: String): String =
        builtIns.firstOrNull { it.id == id }?.title
            ?: userMaterials(ctx).firstOrNull { it.id == id }?.title ?: AppLang.t("متریال", "Material")

    // ======================= تصویر متریال =======================

    private val cache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean = size > 14
    }

    @Synchronized
    fun bitmapFor(ctx: Context, id: String): Bitmap? {
        cache[id]?.let { if (!it.isRecycled) return it }
        val bmp: Bitmap? = try {
            if (isBuiltIn(id)) {
                val def = builtinDefs.firstOrNull { it.id == id } ?: return null
                def.build(TileGen(TILE, id.hashCode().toLong()))
            } else {
                val f = File(dir(ctx), "$id.img")
                if (f.exists()) BitmapFactory.decodeFile(f.absolutePath) else null
            }
        } catch (_: Throwable) {
            null
        }
        if (bmp != null) cache[id] = bmp
        return bmp
    }

    /** پیش‌نمایش مربعی (برش از وسط). */
    fun thumbnail(ctx: Context, id: String, px: Int): Bitmap? {
        val src = bitmapFor(ctx, id) ?: return null
        val side = min(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        return Bitmap.createScaledBitmap(sq, px, px, true)
    }

    // ======================= افزودن از گوشی =======================

    private var counter = 0

    /** عکس/فایل تصویری را به‌عنوان متریال کاربر ذخیره می‌کند (بیشینه ۵۱۲ پیکسل). */
    fun importUri(ctx: Context, uri: Uri): DesignMaterial? {
        return try {
            val cr = ctx.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 1024) sample *= 2
            val raw = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val m = max(raw.width, raw.height)
            val bmp = if (m > 512) Bitmap.createScaledBitmap(raw, raw.width * 512 / m, raw.height * 512 / m, true) else raw
            val id = "u_" + System.currentTimeMillis().toString(36) + (counter++)
            FileOutputStream(File(dir(ctx), "$id.img")).use {
                bmp.compress(if (bmp.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, it)
            }
            var name = displayName(ctx, uri)?.substringBeforeLast('.')?.trim().orEmpty()
            if (name.isEmpty()) name = AppLang.t("متریال ${faCount(userMaterials(ctx).size + 1)}", "Material ${faCount(userMaterials(ctx).size + 1)}")
            val item = DesignMaterial(id, name.take(40), false)
            synchronized(this) { writeIndex(ctx, userMaterials(ctx) + item) }
            item
        } catch (_: Throwable) {
            null
        }
    }

    private fun displayName(ctx: Context, uri: Uri): String? = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    } catch (_: Exception) {
        null
    }

    fun rename(ctx: Context, id: String, title: String) {
        val clean = title.trim().take(40)
        if (clean.isEmpty() || isBuiltIn(id)) return
        writeIndex(ctx, userMaterials(ctx).map { if (it.id == id) it.copy(title = clean) else it })
    }

    fun delete(ctx: Context, id: String) {
        if (isBuiltIn(id)) return
        writeIndex(ctx, userMaterials(ctx).filter { it.id != id })
        File(dir(ctx), "$id.img").delete()
        synchronized(this) { cache.remove(id) }
    }

    // ======================= همراه پروژه =======================

    /** فایل متریال‌های کاربرِ به‌کاررفته را کنار پروژه می‌گذارد تا روی گوشی دیگر هم باز شود. */
    fun bundleInto(ctx: Context, projectDir: File, ids: Set<String>) {
        for (id in ids) {
            if (isBuiltIn(id)) continue
            try {
                val src = File(dir(ctx), "$id.img")
                val dst = File(projectDir, "mat_$id.img")
                if (src.exists() && !dst.exists()) src.copyTo(dst)
                File(projectDir, "mat_$id.txt").writeText(titleOf(ctx, id), Charsets.UTF_8)
            } catch (_: Exception) {
            }
        }
    }

    /** متریال‌هایی که همراه پروژه آمده و روی این گوشی نیست را به فهرست اضافه می‌کند. */
    fun restoreFrom(ctx: Context, projectDir: File) {
        val files = projectDir.listFiles { f -> f.name.startsWith("mat_") && f.name.endsWith(".img") } ?: return
        for (f in files) {
            try {
                val id = f.name.removePrefix("mat_").removeSuffix(".img")
                val dst = File(dir(ctx), "$id.img")
                if (dst.exists()) continue
                f.copyTo(dst)
                val title = File(projectDir, "mat_$id.txt").takeIf { it.exists() }?.readText(Charsets.UTF_8)
                    ?.trim().orEmpty().ifEmpty { AppLang.t("متریال واردشده", "Imported material") }
                synchronized(this) { writeIndex(ctx, userMaterials(ctx) + DesignMaterial(id, title, false)) }
            } catch (_: Exception) {
            }
        }
    }

    // ======================= کشیدن با متریال =======================

    /**
     * ضربه را با متریال می‌کشد. [render] خودِ قلم را روی بوم داده‌شده با سبک رنگ داده‌شده می‌کشد.
     * مراحل: ۱) قلم با رنگ خنثی (فقط شکل و شفافیت) ۲) متریال جای رنگ می‌نشیند
     * ۳) سایه‌روشن قلم ضرب می‌شود ۴) در صورت نیاز کمی رنگ قلم قاطی می‌شود.
     * اگر متریال در دسترس نباشد false برمی‌گردد تا قلم عادی کشیده شود.
     */
    fun drawWithMaterial(
        ctx: Context,
        canvas: Canvas,
        cw: Int,
        ch: Int,
        pts: List<StrokePoint>,
        size: Float,
        spec: MaterialSpec,
        clockMs: Long,
        penLook: PenColorStyle,
        render: (Canvas, PenColorStyle) -> Unit
    ): Boolean {
        val bmp = bitmapFor(ctx, spec.id) ?: return false
        if (pts.isEmpty()) return true

        var x0 = Float.MAX_VALUE; var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (p in pts) {
            if (p.x < x0) x0 = p.x; if (p.x > x1) x1 = p.x
            if (p.y < y0) y0 = p.y; if (p.y > y1) y1 = p.y
        }
        val m = size * 8f + 48f
        val b = RectF(x0 - m, y0 - m, x1 + m, y1 + m)
        if (!b.intersect(0f, 0f, cw.toFloat(), ch.toFloat())) return true

        val neutral = PenColorStyle.solid(NEUTRAL)
        val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            shader = shaderFor(bmp, spec, b, cw, clockMs, !isBuiltIn(spec.id))
            xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
        }

        val outer = canvas.saveLayer(b.left, b.top, b.right, b.bottom, null)
        try {
            render(canvas, neutral)
            canvas.drawRect(b, shaderPaint)

            if (spec.shadePct > 0) {
                val k = spec.shadePct / 100f * 1.3f
                val cm = ColorMatrix(floatArrayOf(
                    k * 0.299f, k * 0.587f, k * 0.114f, 0f, (1f - k) * 255f,
                    k * 0.299f, k * 0.587f, k * 0.114f, 0f, (1f - k) * 255f,
                    k * 0.299f, k * 0.587f, k * 0.114f, 0f, (1f - k) * 255f,
                    0f, 0f, 0f, 4f, 0f
                ))
                val sp = Paint().apply {
                    colorFilter = ColorMatrixColorFilter(cm)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
                }
                val l = canvas.saveLayer(b.left, b.top, b.right, b.bottom, sp)
                render(canvas, neutral)
                canvas.restoreToCount(l)
            }

            if (spec.tintPct > 0) {
                val tp = Paint().apply {
                    alpha = (spec.tintPct * 2.55f).toInt().coerceIn(0, 255)
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
                }
                val l = canvas.saveLayer(b.left, b.top, b.right, b.bottom, tp)
                render(canvas, penLook)
                canvas.restoreToCount(l)
            }
        } finally {
            canvas.restoreToCount(outer)
        }
        return true
    }

    private fun shaderFor(bmp: Bitmap, spec: MaterialSpec, b: RectF, cw: Int, clockMs: Long, mirror: Boolean): BitmapShader {
        val mode = when {
            spec.stretch -> Shader.TileMode.CLAMP
            mirror -> Shader.TileMode.MIRROR
            else -> Shader.TileMode.REPEAT
        }
        val sh = BitmapShader(bmp, mode, mode)
        val mx = Matrix()
        if (spec.stretch) {
            mx.setScale(b.width() / bmp.width, b.height() / bmp.height)
            mx.postTranslate(b.left, b.top)
            if (spec.angleDeg != 0) mx.postRotate(spec.angleDeg.toFloat(), b.centerX(), b.centerY())
        } else {
            val tile = cw * 0.30f * spec.scalePct / 100f
            val s = tile / max(bmp.width, bmp.height)
            mx.setScale(s, s)
            if (clockMs >= 0L && spec.scrollPct > 0) {
                val t = (clockMs % 600_000L) / 1000f
                val period = tile * if (mirror) 2f else 1f
                mx.postTranslate((t * tile * spec.scrollPct / 100f * 0.4f) % period, 0f)
            }
            if (spec.angleDeg != 0) mx.postRotate(spec.angleDeg.toFloat())
        }
        sh.setLocalMatrix(mx)
        return sh
    }

    // ======================= ساخت متریال‌های آماده =======================

    private class TileGen(val n: Int, seed: Long) {
        val rnd = Random(seed)

        fun smooth(t: Float) = t * t * (3f - 2f * t)

        /** نویز مقداری تکرارشونده (بدون درز). */
        fun noise(cx: Int, cy: Int): FloatArray {
            val g = FloatArray(cx * cy) { rnd.nextFloat() }
            val out = FloatArray(n * n)
            for (y in 0 until n) {
                val fy = y.toFloat() / n * cy
                val yi = floor(fy).toInt()
                val ty = smooth(fy - yi)
                val ya = yi % cy
                val yb = (yi + 1) % cy
                for (x in 0 until n) {
                    val fx = x.toFloat() / n * cx
                    val xi = floor(fx).toInt()
                    val tx = smooth(fx - xi)
                    val xa = xi % cx
                    val xb = (xi + 1) % cx
                    val a = g[ya * cx + xa] + (g[ya * cx + xb] - g[ya * cx + xa]) * tx
                    val c = g[yb * cx + xa] + (g[yb * cx + xb] - g[yb * cx + xa]) * tx
                    out[y * n + x] = a + (c - a) * ty
                }
            }
            return out
        }

        fun fbm(cx: Int, cy: Int, oct: Int, gain: Float = 0.5f): FloatArray {
            val out = FloatArray(n * n)
            var amp = 1f
            var tot = 0f
            for (o in 0 until oct) {
                val f = noise(cx shl o, cy shl o)
                for (i in out.indices) out[i] += f[i] * amp
                tot += amp
                amp *= gain
            }
            for (i in out.indices) out[i] /= tot
            return out
        }

        /** فاصلهٔ نزدیک‌ترین و دومین نقطه (سلولی/ورونوی) تکرارشونده. */
        fun worley(cells: Int): Pair<FloatArray, FloatArray> {
            val pts = FloatArray(cells * cells * 2) { rnd.nextFloat() }
            val f1 = FloatArray(n * n)
            val f2 = FloatArray(n * n)
            val cs = n.toFloat() / cells
            for (y in 0 until n) for (x in 0 until n) {
                val gx = (x / cs).toInt().coerceAtMost(cells - 1)
                val gy = (y / cs).toInt().coerceAtMost(cells - 1)
                var d1 = 9f
                var d2 = 9f
                for (dy in -1..1) for (dx in -1..1) {
                    val cx = gx + dx
                    val cy = gy + dy
                    val wx = ((cx % cells) + cells) % cells
                    val wy = ((cy % cells) + cells) % cells
                    val px = (cx + pts[(wy * cells + wx) * 2]) * cs
                    val py = (cy + pts[(wy * cells + wx) * 2 + 1]) * cs
                    val d = hypot(x - px, y - py) / cs
                    if (d < d1) { d2 = d1; d1 = d } else if (d < d2) d2 = d
                }
                f1[y * n + x] = d1
                f2[y * n + x] = d2
            }
            return f1 to f2
        }

        fun hash(x: Int, y: Int, s: Int): Float {
            var h = x * 374761393 + y * 668265263 + s * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0xFFFF) / 65535f
        }

        fun px(f: (Int, Int) -> Int): Bitmap {
            val a = IntArray(n * n)
            for (y in 0 until n) for (x in 0 until n) a[y * n + x] = f(x, y)
            return Bitmap.createBitmap(a, n, n, Bitmap.Config.ARGB_8888)
        }
    }

    private fun ramp(stops: IntArray, t: Float): Int {
        val k = t.coerceIn(0f, 1f) * (stops.size - 1)
        val i = k.toInt().coerceAtMost(stops.size - 2)
        return FreeDesignColors.blend(stops[i], stops[i + 1], k - i)
    }

    private fun ramp(t: Float, vararg c: Long) = ramp(IntArray(c.size) { c[it].toInt() }, t)

    private fun metal(g: TileGen, stops: IntArray): Bitmap {
        val n = g.n
        val streak = g.fbm(2, 40, 3)
        val noise = g.fbm(6, 6, 3)
        return g.px { x, y ->
            val sheen = sin((x + y).toFloat() / n * 2f * PI.toFloat() * 2f) * 0.5f + 0.5f
            ramp(stops, 0.5f * streak[y * n + x] + 0.35f * sheen + 0.15f * noise[y * n + x])
        }
    }

    private fun makeBuiltins(): List<Builtin> {
        val n = TILE
        val tau = (2.0 * PI).toFloat()
        val list = ArrayList<Builtin>()
        fun add(id: String, title: String, b: (TileGen) -> Bitmap) { list.add(Builtin("m_$id", title, b)) }

        add("gold", AppLang.t("طلا", "Gold")) { g -> metal(g, intArrayOf(0xFF6B4700.toInt(), 0xFFC8901A.toInt(), 0xFFFFD54F.toInt(), 0xFFFFF3B0.toInt(), 0xFFB8860B.toInt())) }
        add("silver", AppLang.t("نقره", "Silver")) { g -> metal(g, intArrayOf(0xFF5E636A.toInt(), 0xFFB5BBC2.toInt(), 0xFFF4F6F8.toInt(), 0xFF9AA1A9.toInt())) }
        add("copper", AppLang.t("مس", "Copper")) { g -> metal(g, intArrayOf(0xFF4A200F.toInt(), 0xFFB8683A.toInt(), 0xFFF0A878.toInt(), 0xFF8A4A28.toInt())) }
        add("bronze", AppLang.t("برنز", "Bronze")) { g -> metal(g, intArrayOf(0xFF3D2410.toInt(), 0xFF8C5A2B.toInt(), 0xFFCD9B5A.toInt(), 0xFF6E4520.toInt())) }
        add("chrome", AppLang.t("کروم", "Chrome")) { g ->
            val w = g.fbm(2, 2, 2)
            val stops = intArrayOf(0xFF2B3036.toInt(), 0xFF8C96A0.toInt(), 0xFFFFFFFF.toInt(), 0xFF5C6670.toInt(), 0xFFD6DEE6.toInt())
            g.px { x, y -> ramp(stops, sin(y.toFloat() / n * tau * 3f + w[y * n + x] * 3f) * 0.5f + 0.5f) }
        }
        add("wood", AppLang.t("چوب", "Wood")) { g ->
            val warp = g.fbm(3, 3, 3)
            val grain = g.fbm(2, 60, 2)
            val stops = intArrayOf(0xFF4A2A12.toInt(), 0xFF7A4A24.toInt(), 0xFFA9703A.toInt(), 0xFFC99A60.toInt())
            g.px { x, y ->
                val i = y * n + x
                val r = abs(sin(PI.toFloat() * (x.toFloat() / n * 6f + warp[i] * 2.2f)))
                ramp(stops, 0.65f * r + 0.35f * grain[i])
            }
        }
        add("marble", AppLang.t("مرمر", "Marble")) { g ->
            val t = g.fbm(3, 3, 5)
            val base = g.fbm(4, 4, 3)
            g.px { x, y ->
                val i = y * n + x
                val vein = abs(sin((x.toFloat() / n * 2f + y.toFloat() / n) * tau + t[i] * 6f))
                val v = (1f - vein).pow(7f)
                val bg = ramp(base[i], 0xFFE9E7E2, 0xFFF8F7F4, 0xFFFFFFFF)
                FreeDesignColors.blend(bg, 0xFF5A5F66.toInt(), v * 0.85f)
            }
        }
        add("granite", AppLang.t("گرانیت", "Granite")) { g ->
            val f = g.fbm(24, 24, 3)
            val stops = intArrayOf(0xFF3A3A3F.toInt(), 0xFF8E8A8A.toInt(), 0xFFC8C0C0.toInt(), 0xFFE8E2E2.toInt())
            g.px { x, y ->
                val sp = g.hash(x, y, 5)
                val v = f[y * n + x] * 0.8f + (if (sp > 0.93f) 0.35f else if (sp < 0.07f) -0.3f else 0f)
                ramp(stops, v)
            }
        }
        add("parchment", AppLang.t("کاغذ کهنه", "Old paper")) { g ->
            val f = g.fbm(4, 4, 5)
            val st = g.fbm(2, 2, 2)
            g.px { x, y ->
                val i = y * n + x
                val c = ramp(f[i], 0xFFC9A66B, 0xFFE6CF9C, 0xFFF3E4BD)
                FreeDesignColors.blend(c, 0xFF8A5A2B.toInt(), (st[i] - 0.5f).coerceAtLeast(0f) * 1.2f)
            }
        }
        add("leather", AppLang.t("چرم", "Leather")) { g ->
            val (f1, f2) = g.worley(12)
            val f = g.fbm(16, 16, 2)
            val stops = intArrayOf(0xFF2E170B.toInt(), 0xFF6B3A1E.toInt(), 0xFF8F552C.toInt())
            g.px { x, y ->
                val i = y * n + x
                val crease = ((f2[i] - f1[i]) * 6f).coerceIn(0f, 1f)
                ramp(stops, (0.35f + 0.4f * (1f - f1[i]) + 0.25f * f[i]) * (0.55f + 0.45f * crease))
            }
        }
        add("stone", AppLang.t("سنگ", "Stone")) { g ->
            val (f1, f2) = g.worley(6)
            val f = g.fbm(10, 10, 4)
            val stops = intArrayOf(0xFF4C4A47.toInt(), 0xFF84807A.toInt(), 0xFFB4AFA6.toInt())
            g.px { x, y ->
                val i = y * n + x
                val edge = ((f2[i] - f1[i]) * 5f).coerceIn(0f, 1f)
                ramp(stops, (0.55f * f[i] + 0.45f * f1[i]) * (0.6f + 0.4f * edge) + 0.1f)
            }
        }
        add("brick", AppLang.t("آجر", "Brick")) { g ->
            val f = g.fbm(32, 32, 3)
            val stops = intArrayOf(0xFF7A2E20.toInt(), 0xFFA64B32.toInt(), 0xFFC2704B.toInt())
            g.px { x, y ->
                val row = y / 32
                val xs = (x + if (row % 2 == 0) 0 else 32) % n
                val col = xs / 64
                val inX = xs % 64
                val inY = y % 32
                val i = y * n + x
                if (inX < 3 || inY < 3) {
                    FreeDesignColors.blend(0xFFB9B2A5.toInt(), 0xFF8A8478.toInt(), f[i])
                } else {
                    ramp(stops, 0.5f * f[i] + 0.5f * g.hash(row, col, 9))
                }
            }
        }
        add("carpet", AppLang.t("فرش ایرانی", "Persian carpet")) { g ->
            val wool = g.fbm(64, 64, 1)
            val red = 0xFFA3231F.toInt(); val navy = 0xFF1B2A5C.toInt()
            val cream = 0xFFE8D8B0.toInt(); val gold = 0xFFC9A227.toInt()
            g.px { x, y ->
                val u = (x % 64) / 64f
                val v = (y % 64) / 64f
                val d = abs(u - 0.5f) + abs(v - 0.5f)
                val edge = max(abs(u - 0.5f), abs(v - 0.5f))
                var c = when {
                    edge > 0.46f -> gold
                    d < 0.10f -> gold
                    d < 0.20f -> cream
                    d < 0.30f -> navy
                    d < 0.40f -> cream
                    else -> red
                }
                val k = 0.82f + 0.3f * wool[y * n + x]
                c = Color.rgb(
                    (Color.red(c) * k).toInt().coerceIn(0, 255),
                    (Color.green(c) * k).toInt().coerceIn(0, 255),
                    (Color.blue(c) * k).toInt().coerceIn(0, 255)
                )
                c
            }
        }
        add("tile", AppLang.t("کاشی فیروزه‌ای", "Turquoise tile")) { g ->
            val f = g.fbm(8, 8, 3)
            g.px { x, y ->
                val u = (x % 64) / 64f - 0.5f
                val v = (y % 64) / 64f - 0.5f
                val r = hypot(u, v)
                val a = atan2(v, u)
                val star = 0.27f + 0.11f * cos(8f * a)
                var c = FreeDesignColors.blend(0xFF139C95.toInt(), 0xFF3FD0C6.toInt(), f[y * n + x])
                if (abs(u) > 0.38f && abs(v) > 0.38f) c = 0xFF1A4F9C.toInt()
                if (r in 0.40f..0.44f) c = 0xFFD9B44A.toInt()
                if (r < star) c = if (r < star * 0.45f) 0xFF1A4F9C.toInt() else 0xFFF4F1E6.toInt()
                c
            }
        }
        add("linen", AppLang.t("کتان", "Linen")) { g ->
            val f = g.fbm(2, 128, 1)
            val stops = intArrayOf(0xFF9C8D74.toInt(), 0xFFD8CBB0.toInt(), 0xFFF1E8D3.toInt())
            g.px { x, y ->
                val a = sin(tau * x / 4f) * 0.5f + 0.5f
                val b = sin(tau * y / 4f) * 0.5f + 0.5f
                val v = if (((x / 4) + (y / 4)) % 2 == 0) a else b
                ramp(stops, 0.6f * v + 0.4f * f[y * n + x])
            }
        }
        add("denim", AppLang.t("جین", "Denim")) { g ->
            val f = g.fbm(4, 100, 2)
            val stops = intArrayOf(0xFF14264A.toInt(), 0xFF2C4A7E.toInt(), 0xFF5B7AAE.toInt())
            g.px { x, y ->
                val v = sin(tau * (x + y) / 4f) * 0.5f + 0.5f
                ramp(stops, 0.55f * v + 0.45f * f[y * n + x])
            }
        }
        add("carbon", AppLang.t("کربن فایبر", "Carbon fiber")) { g ->
            val stops = intArrayOf(0xFF0E0E12.toInt(), 0xFF2A2A30.toInt(), 0xFF5A5A64.toInt())
            g.px { x, y ->
                val v = if (((x / 8) + (y / 8)) % 2 == 0) sin(tau * (x + y) / 8f) * 0.5f + 0.5f
                else sin(tau * (x - y + n) / 8f) * 0.5f + 0.5f
                val gloss = (sin((x + y).toFloat() / n * tau) * 0.5f + 0.5f) * 0.25f
                ramp(stops, 0.55f * v + gloss)
            }
        }
        add("ice", AppLang.t("یخ", "Ice")) { g ->
            val (f1, f2) = g.worley(5)
            val f = g.fbm(4, 4, 4)
            val stops = intArrayOf(0xFFA9D8F0.toInt(), 0xFFDFF4FF.toInt(), 0xFFFFFFFF.toInt())
            g.px { x, y ->
                val i = y * n + x
                val crack = if (f2[i] - f1[i] < 0.05f) 0.35f else 0f
                ramp(stops, f[i] * 0.9f + crack)
            }
        }
        add("water", AppLang.t("آب", "Water")) { g ->
            val w1 = g.fbm(3, 3, 3)
            val w2 = g.fbm(3, 3, 3)
            val stops = intArrayOf(0xFF0B4F8F.toInt(), 0xFF1E90D0.toInt(), 0xFF8FE3FF.toInt(), 0xFFFFFFFF.toInt())
            g.px { x, y ->
                val i = y * n + x
                val a = sin(x.toFloat() / n * tau * 4f + w1[i] * 5f)
                val b = sin(y.toFloat() / n * tau * 4f + w2[i] * 5f)
                val c = 1f - abs(a * b)
                ramp(stops, c.pow(3f))
            }
        }
        add("lava", AppLang.t("گدازه", "Lava")) { g ->
            val (f1, f2) = g.worley(7)
            val f = g.fbm(8, 8, 4)
            val crust = intArrayOf(0xFF1A0A08.toInt(), 0xFF3A1A10.toInt(), 0xFF5A2A18.toInt())
            val glow = intArrayOf(0xFFFF3D00.toInt(), 0xFFFFB300.toInt(), 0xFFFFF176.toInt())
            g.px { x, y ->
                val i = y * n + x
                val e = f2[i] - f1[i]
                val gl = (1f - e / 0.22f).coerceIn(0f, 1f)
                FreeDesignColors.blend(ramp(crust, f[i]), ramp(glow, gl * (0.6f + 0.6f * f[i])), gl.pow(0.8f))
            }
        }
        add("grass", AppLang.t("چمن", "Grass")) { g ->
            val f = g.fbm(48, 3, 3)
            val stops = intArrayOf(0xFF1B5E20.toInt(), 0xFF43A047.toInt(), 0xFF9CCC65.toInt())
            g.px { x, y -> ramp(stops, f[y * n + x]) }
        }
        add("sand", AppLang.t("ماسه", "Sand")) { g ->
            val f = g.fbm(64, 64, 3)
            val w = g.fbm(3, 3, 2)
            val stops = intArrayOf(0xFFB98B54.toInt(), 0xFFD9B27C.toInt(), 0xFFF0D7A7.toInt())
            g.px { x, y ->
                val i = y * n + x
                val rip = sin((y.toFloat() / n * 8f + w[i] * 1.5f) * tau) * 0.5f + 0.5f
                ramp(stops, 0.55f * f[i] + 0.45f * rip)
            }
        }
        add("turquoise", AppLang.t("سنگ فیروزه", "Turquoise stone")) { g ->
            val f = g.fbm(5, 5, 4)
            val t = g.fbm(3, 3, 5)
            val stops = intArrayOf(0xFF138D90.toInt(), 0xFF28B5B0.toInt(), 0xFF7FE0D4.toInt())
            g.px { x, y ->
                val i = y * n + x
                val vein = abs(sin((x.toFloat() / n * 3f + y.toFloat() / n * 2f) * tau + t[i] * 7f))
                FreeDesignColors.blend(ramp(stops, f[i]), 0xFF5A3A22.toInt(), (1f - vein).pow(9f) * 0.8f)
            }
        }
        add("holo", AppLang.t("هولوگرام", "Hologram")) { g ->
            val f = g.fbm(4, 4, 3)
            g.px { x, y ->
                val i = y * n + x
                val h = ((x + y).toFloat() / n * 2f + f[i] * 0.5f) % 1f
                val c = Color.HSVToColor(floatArrayOf(h * 360f, 0.45f, 1f))
                if (g.hash(x, y, 3) > 0.995f) Color.WHITE else c
            }
        }
        add("galaxy", AppLang.t("کهکشان", "Galaxy")) { g ->
            val f = g.fbm(4, 4, 5)
            val stops = intArrayOf(0xFF05031A.toInt(), 0xFF2A1458.toInt(), 0xFF6A2FA8.toInt(), 0xFFC25CD0.toInt())
            g.px { x, y ->
                if (g.hash(x, y, 7) > 0.9975f) Color.WHITE else ramp(stops, f[y * n + x].pow(1.4f) * 1.4f)
            }
        }
        add("concrete", AppLang.t("بتن", "Concrete")) { g ->
            val f = g.fbm(8, 8, 4)
            val s = g.noise(128, 128)
            val stops = intArrayOf(0xFF6F6F6F.toInt(), 0xFF9A9A9A.toInt(), 0xFFBDBDBD.toInt())
            g.px { x, y -> ramp(stops, f[y * n + x] * 0.7f + s[y * n + x] * 0.3f) }
        }
        add("camo", AppLang.t("استتار", "Camouflage")) { g ->
            val f = g.fbm(3, 3, 3)
            g.px { x, y ->
                val v = f[y * n + x]
                when {
                    v < 0.42f -> 0xFF3A3A28.toInt()
                    v < 0.50f -> 0xFF4B5320.toInt()
                    v < 0.58f -> 0xFF6B7B3A.toInt()
                    else -> 0xFF8A7B50.toInt()
                }
            }
        }
        return list
    }
}
