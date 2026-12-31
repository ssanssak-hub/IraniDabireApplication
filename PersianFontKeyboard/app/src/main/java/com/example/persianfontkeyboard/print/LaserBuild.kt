package com.example.persianfontkeyboard.print

import com.example.persianfontkeyboard.AppLang
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.io.Writer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** تصویر خاکستری: روشنایی ۰ تا ۲۵۵ برای هر نقطه (پس‌زمینهٔ شفاف سفید حساب شده). */
class GrayImage(val w: Int, val h: Int, val lum: ByteArray)

/** ورودی‌های سنگین که لایهٔ Android آماده می‌کند. */
class LaserInput {
    var gray: GrayImage? = null
    var svgText: String? = null
    var dxfText: String? = null
    var mesh: Mesh? = null
    /** (متن، اندازهٔ فونت mm، تراز، فاصلهٔ خطوط) ← مسیرهای حروف با مبدأ بالا-چپ */
    var textBuilder: ((String, Float, LaserAlign, Float) -> List<LPath>)? = null
}

class LaserPreviewData(val xy: FloatArray, val type: ByteArray, val n: Int, val truncated: Boolean)

/** ضبط پاره‌خط‌ها برای پیش‌نمایش. نوع: ۰ حرکت بدون لیزر، ۱ برش، ۲ خط/نشان‌گذاری، ۳ پر کردن، ۴ تصویر. */
class PrevRec(private val cap: Int) {
    private val xy = FloatList(1 shl 14)
    private var types = ByteArray(1 shl 12)
    var n = 0
        private set
    var truncated = false

    fun add(x0: Float, y0: Float, x1: Float, y1: Float, t: Int) {
        if (n >= cap) { truncated = true; return }
        if (n == types.size) types = types.copyOf(n * 2)
        xy.add(x0); xy.add(y0); xy.add(x1); xy.add(y1)
        types[n] = t.toByte()
        n++
    }

    fun toData(): LaserPreviewData = LaserPreviewData(xy.toArray(), types.copyOf(n), n, truncated)
}

class LaserResult(
    val lines: Int,
    val seconds: Double,
    val cutMm: Double,
    val engraveMm: Double,
    val rapidMm: Double,
    /** کادر کار روی دستگاه: minX, minY, maxX, maxY */
    val bbox: FloatArray,
    val preview: LaserPreviewData,
    val warnings: List<String>,
    val file: File?
)

// =====================================================================================
//  تصویر ← شدت حکاکی (Raster)
// =====================================================================================

object LRaster {

    private fun rotate(src: ByteArray, w: Int, h: Int, deg: Int): Triple<ByteArray, Int, Int> {
        val r = ((deg % 360) + 360) % 360
        if (r == 0) return Triple(src, w, h)
        if (r == 180) {
            val o = ByteArray(src.size)
            for (i in src.indices) o[src.size - 1 - i] = src[i]
            return Triple(o, w, h)
        }
        val o = ByteArray(src.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (r == 90) o[x * h + (h - 1 - y)] = src[y * w + x]
                else o[(w - 1 - x) * h + y] = src[y * w + x]
            }
        }
        return Triple(o, h, w)
    }

    private fun mirrorX(src: ByteArray, w: Int, h: Int): ByteArray {
        val o = ByteArray(src.size)
        for (y in 0 until h) for (x in 0 until w) o[y * w + (w - 1 - x)] = src[y * w + x]
        return o
    }

    /** نمونه‌برداری با میانگین ناحیه ← FloatArray روشنایی ۰..۲۵۵ */
    fun resample(lum: ByteArray, w: Int, h: Int, cols: Int, rows: Int): FloatArray {
        val out = FloatArray(cols * rows)
        for (r in 0 until rows) {
            val y0 = (r.toLong() * h / rows).toInt()
            val y1 = max(y0 + 1, ((r + 1).toLong() * h / rows).toInt()).coerceAtMost(h)
            for (c in 0 until cols) {
                val x0 = (c.toLong() * w / cols).toInt()
                val x1 = max(x0 + 1, ((c + 1).toLong() * w / cols).toInt()).coerceAtMost(w)
                var sum = 0L
                var cnt = 0
                for (y in y0 until y1) {
                    val b = y * w
                    for (x in x0 until x1) { sum += (lum[b + x].toInt() and 0xFF); cnt++ }
                }
                out[r * cols + c] = if (cnt == 0) 255f else sum.toFloat() / cnt
            }
        }
        return out
    }

    /** ساخت تصویر حکاکی در مبدأ (۰،۰) فضای طراحی. */
    fun build(g: GrayImage, st: LaserSettings, warn: MutableList<String>): LaserRaster {
        var lum = g.lum
        var w = g.w
        var h = g.h
        val rot = rotate(lum, w, h, st.imageRotate)
        lum = rot.first; w = rot.second; h = rot.third
        if (st.imageMirror) lum = mirrorX(lum, w, h)
        val wMm = st.imageWmm.coerceIn(1f, 2000f)
        val hMm = wMm * h / w
        var interval = st.lineIntervalMm.coerceIn(0.02f, 2f)
        var cols = Math.round(wMm / interval).coerceAtLeast(1)
        var rows = Math.round(hMm / interval).coerceAtLeast(1)
        while (cols.toLong() * rows > 4_000_000L) {
            interval *= 1.25f
            cols = Math.round(wMm / interval).coerceAtLeast(1)
            rows = Math.round(hMm / interval).coerceAtLeast(1)
            warn.add(AppLang.t("برای کم‌کردن حجم، فاصلهٔ خطوط به ${String.format(Locale.US, "%.2f", interval)} mm افزایش یافت.", "To reduce the size, the line interval was raised to ${String.format(Locale.US, "%.2f", interval)} mm."))
        }
        val v = resample(lum, w, h, cols, rows)
        // اصلاح تصویر ← تیرگی d بین ۰ (سفید) و ۱ (سیاه)
        val c255 = st.contrast * 2.55f
        val cf = (259f * (c255 + 255f)) / (255f * (259f - c255))
        val gm = if (st.gamma >= 0) 1f + st.gamma / 50f else 1f / (1f - st.gamma / 50f)
        val bias = if (st.rasterMode == RasterMode.GRAY) 0f else (st.threshold - 128) / 255f
        val d = FloatArray(cols * rows)
        for (i in d.indices) {
            var x = v[i] + st.brightness * 2.55f
            x = cf * (x - 128f) + 128f
            x = x.coerceIn(0f, 255f)
            x = 255f * (x / 255f).pow(1f / gm)
            var dk = 1f - x / 255f
            if (st.invertImage) dk = 1f - dk
            d[i] = (dk + bias).coerceIn(-1f, 2f)
        }
        val lv = ByteArray(cols * rows)
        when (st.rasterMode) {
            RasterMode.GRAY -> for (i in d.indices) {
                val q = d[i].coerceIn(0f, 1f)
                lv[i] = if (q < 0.03f) 0 else Math.round(q * 255f).toByte()
            }
            RasterMode.THRESHOLD -> for (i in d.indices) lv[i] = if (d[i] >= 0.5f) 255.toByte() else 0
            RasterMode.BAYER -> {
                val m = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
                for (y in 0 until rows) for (x in 0 until cols) {
                    val t = (m[(y and 3) * 4 + (x and 3)] + 0.5f) / 16f
                    lv[y * cols + x] = if (d[y * cols + x] > t) 255.toByte() else 0
                }
            }
            RasterMode.FLOYD -> {
                for (y in 0 until rows) for (x in 0 until cols) {
                    val i = y * cols + x
                    val old = d[i]
                    val nw = if (old >= 0.5f) 1f else 0f
                    lv[i] = if (nw > 0f) 255.toByte() else 0
                    val e = old - nw
                    if (x + 1 < cols) d[i + 1] += e * 7f / 16f
                    if (y + 1 < rows) {
                        if (x > 0) d[i + cols - 1] += e * 3f / 16f
                        d[i + cols] += e * 5f / 16f
                        if (x + 1 < cols) d[i + cols + 1] += e * 1f / 16f
                    }
                }
            }
            RasterMode.ATKINSON -> {
                for (y in 0 until rows) for (x in 0 until cols) {
                    val i = y * cols + x
                    val old = d[i]
                    val nw = if (old >= 0.5f) 1f else 0f
                    lv[i] = if (nw > 0f) 255.toByte() else 0
                    val e = (old - nw) / 8f
                    if (x + 1 < cols) d[i + 1] += e
                    if (x + 2 < cols) d[i + 2] += e
                    if (y + 1 < rows) {
                        if (x > 0) d[i + cols - 1] += e
                        d[i + cols] += e
                        if (x + 1 < cols) d[i + cols + 1] += e
                    }
                    if (y + 2 < rows) d[i + 2 * cols] += e
                }
            }
        }
        return LaserRaster(0f, 0f, wMm, hMm, cols, rows, lv)
    }

    /** ماسک ردیابی: true = نقطهٔ «داخل» (تیره). */
    fun traceMask(g: GrayImage, st: LaserSettings): Triple<BooleanArray, Int, Int> {
        var lum = g.lum
        var w = g.w
        var h = g.h
        val rot = rotate(lum, w, h, st.imageRotate)
        lum = rot.first; w = rot.second; h = rot.third
        if (st.imageMirror) lum = mirrorX(lum, w, h)
        val longest = max(w, h)
        val k = if (longest > 800) 800f / longest else 1f
        val cols = max(1, Math.round(w * k))
        val rows = max(1, Math.round(h * k))
        val v = resample(lum, w, h, cols, rows)
        val mask = BooleanArray(cols * rows)
        for (i in mask.indices) {
            val dark = v[i] < st.traceThreshold
            mask[i] = if (st.invertImage) !dark else dark
        }
        return Triple(mask, cols, rows)
    }
}

// =====================================================================================
//  برنامه‌ریزی: منبع ← فهرست «کار»ها
// =====================================================================================

object LaserPlan {

    private fun ise(fa: String, en: String): IllegalStateException = IllegalStateException(AppLang.t(fa, en))

    private fun serial(t: String, st: LaserSettings, idx: Int): String {
        val n = st.serialStart + idx.toLong() * st.serialStep
        var s = if (n < 0) (-n).toString() else n.toString()
        if (st.serialDigits > 0) s = s.padStart(st.serialDigits, '0')
        if (n < 0) s = "-$s"
        return t.replace("{n}", s)
    }

    private fun prep(paths: List<LPath>, st: LaserSettings): List<LPath> =
        LGeo.layout(paths, st.scalePct, st.rotateDeg, st.mirrorX, st.mirrorY)

    fun shapePaths(st: LaserSettings): List<LPath> {
        val w = st.shapeW.coerceAtLeast(1f)
        val h = st.shapeH.coerceAtLeast(1f)
        return when (st.shape) {
            ShapeKind.RECT -> listOf(LGeo.rect(0f, 0f, w, h))
            ShapeKind.ROUNDRECT -> listOf(LGeo.roundRect(0f, 0f, w, h, st.shapeRadius))
            ShapeKind.ELLIPSE -> listOf(LGeo.ellipse(w / 2f, h / 2f, w / 2f, h / 2f))
            ShapeKind.POLYGON -> listOf(LGeo.polygon(w / 2f, h / 2f, min(w, h) / 2f, st.shapeSides))
            ShapeKind.STAR -> listOf(LGeo.star(w / 2f, h / 2f, min(w, h) / 2f, st.shapeSides, st.shapeRatio))
            ShapeKind.RING -> {
                val r = st.shapeRatio.coerceIn(0.1f, 0.95f)
                listOf(LGeo.ellipse(w / 2f, h / 2f, w / 2f, h / 2f), LGeo.ellipse(w / 2f, h / 2f, w / 2f * r, h / 2f * r))
            }
        }
    }

    fun codePaths(st: LaserSettings, text: String): List<LPath> {
        val kind = CodeDrawer.kindOf(st.codeKind, CodeKind.QR_CODE)
        val m = try {
            CodeDrawer.encode(kind, text, st.codeEc)
        } catch (e: IllegalArgumentException) {
            throw IllegalStateException(e.message)
        }
        val out = ArrayList<LPath>()
        if (kind.is2D) {
            val mod = st.codeSizeMm.coerceAtLeast(3f) / max(m.w, m.h)
            for (y in 0 until m.h) {
                var x = 0
                while (x < m.w) {
                    if (m.get(x, y)) {
                        var run = 1
                        while (x + run < m.w && m.get(x + run, y)) run++
                        out.add(LGeo.rect(x * mod, y * mod, run * mod, mod))
                        x += run
                    } else {
                        x++
                    }
                }
            }
        } else {
            val mod = st.codeSizeMm.coerceAtLeast(5f) / m.w
            val bh = st.codeBarHeightMm.coerceAtLeast(2f)
            var x = 0
            while (x < m.w) {
                if (m.get(x, 0)) {
                    var run = 1
                    while (x + run < m.w && m.get(x + run, 0)) run++
                    out.add(LGeo.rect(x * mod, 0f, run * mod, bh))
                    x += run
                } else {
                    x++
                }
            }
        }
        return out
    }

    /** چند نسخه (ردیف × ستون) را کنار هم می‌چیند. اگر یک نسخه داده شود برای همه تکرار می‌شود. */
    private fun arrange(copies: List<List<LPath>>, st: LaserSettings): List<LPath> {
        val cols = st.arrCols.coerceIn(1, 50)
        val rows = st.arrRows.coerceIn(1, 50)
        var cw = 0f
        var ch = 0f
        for (c in copies) {
            val b = LGeo.bounds(c) ?: continue
            cw = max(cw, b[2] - b[0])
            ch = max(ch, b[3] - b[1])
        }
        val out = ArrayList<LPath>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                val g = copies[idx % copies.size]
                out.addAll(LGeo.translate(g, c * (cw + st.arrGapX), r * (ch + st.arrGapY)))
            }
        }
        return out
    }

    fun effMode(st: LaserSettings): LaserMode {
        val raster = (st.source == LaserSource.IMAGE || st.source == LaserSource.PDF) && st.imageUse == ImageUse.RASTER
        return if (raster) {
            if (st.mode == LaserMode.RASTER_CUT) LaserMode.RASTER_CUT else LaserMode.RASTER
        } else {
            if (st.mode.needsVector) st.mode else LaserMode.CUT
        }
    }

    private fun op(kind: Int, paths: List<LPath>, st: LaserSettings): LaserOp = when (kind) {
        LaserOp.CUT -> LaserOp(kind, paths, null, st.cutPowerPct.toFloat(), st.cutSpeed.toFloat(), st.passes.coerceIn(1, 50), "CUT")
        LaserOp.LINE -> LaserOp(kind, paths, null, st.engPowerPct.toFloat(), st.engSpeed.toFloat(), 1, "LINE")
        else -> LaserOp(LaserOp.FILL, paths, null, st.engPowerPct.toFloat(), st.engSpeed.toFloat(), st.fillPasses.coerceIn(1, 20), "FILL")
    }

    private fun vecOps(paths: List<LPath>, st: LaserSettings): List<LaserOp> {
        if (paths.isEmpty()) throw ise("هندسه‌ای برای برش پیدا نشد.", "No geometry was found to cut.")
        return when (effMode(st)) {
            LaserMode.LINE -> listOf(op(LaserOp.LINE, paths, st))
            LaserMode.FILL -> listOf(op(LaserOp.FILL, paths, st))
            LaserMode.FILL_CUT -> listOf(op(LaserOp.FILL, paths, st), op(LaserOp.CUT, paths, st))
            else -> listOf(op(LaserOp.CUT, paths, st))
        }
    }

    fun ops(st: LaserSettings, inp: LaserInput, warn: MutableList<String>): List<LaserOp> {
        val total = st.arrCols.coerceIn(1, 50) * st.arrRows.coerceIn(1, 50)
        when (st.source) {
            LaserSource.IMAGE, LaserSource.PDF -> {
                val g = inp.gray ?: throw ise("ابتدا یک عکس یا PDF انتخاب کنید.", "First choose a photo or PDF.")
                if (st.imageUse == ImageUse.RASTER) {
                    val ras = LRaster.build(g, st, warn)
                    val cols = st.arrCols.coerceIn(1, 50)
                    val rows = st.arrRows.coerceIn(1, 50)
                    val ops = ArrayList<LaserOp>()
                    val frames = ArrayList<LPath>()
                    for (r in 0 until rows) {
                        for (c in 0 until cols) {
                            val x = c * (ras.wMm + st.arrGapX)
                            val y = r * (ras.hMm + st.arrGapY)
                            val rr = LaserRaster(x, y, ras.wMm, ras.hMm, ras.cols, ras.rows, ras.level)
                            ops.add(LaserOp(LaserOp.RASTER, emptyList(), rr, st.engPowerPct.toFloat(), st.engSpeed.toFloat(), st.fillPasses.coerceIn(1, 20), "RASTER"))
                            frames.add(LGeo.rect(x, y, ras.wMm, ras.hMm))
                        }
                    }
                    if (effMode(st) == LaserMode.RASTER_CUT) ops.add(op(LaserOp.CUT, frames, st))
                    return ops
                }
                val tm = LRaster.traceMask(g, st)
                val pixel = st.imageWmm.coerceAtLeast(1f) / tm.second
                val speckle = st.traceSpeckle.coerceAtLeast(0)
                val tol = max(0.3f, st.traceSmooth)
                val traced = LTrace.trace(tm.first, tm.second, tm.third, pixel, 0f, 0f, speckle, tol)
                if (traced.isEmpty()) throw ise("در این تصویر خطی پیدا نشد؛ آستانه را تغییر دهید.", "No outline was found in this image; change the threshold.")
                return vecOps(arrange(listOf(prep(traced, st)), st), st)
            }
            LaserSource.SVG -> {
                val t = inp.svgText ?: throw ise("ابتدا یک فایل SVG انتخاب کنید.", "First choose an SVG file.")
                val r = LSvg.parse(t)
                warn.addAll(r.warnings)
                return vecOps(arrange(listOf(prep(r.paths, st)), st), st)
            }
            LaserSource.DXF -> {
                val t = inp.dxfText ?: throw ise("ابتدا یک فایل DXF انتخاب کنید.", "First choose a DXF file.")
                val r = LDxf.parse(t)
                warn.addAll(r.warnings)
                return vecOps(arrange(listOf(prep(r.paths, st)), st), st)
            }
            LaserSource.TEXT -> {
                val tb = inp.textBuilder ?: throw ise("ساخت متن در دسترس نیست.", "Text building isn't available.")
                if (st.text.isBlank()) throw ise("متنی وارد نشده است.", "No text has been entered.")
                val copies = ArrayList<List<LPath>>()
                val n = if (st.text.contains("{n}")) total else 1
                for (i in 0 until n) {
                    val p = tb(serial(st.text, st, i), st.textHeightMm, st.textAlign, st.textLineSpacing)
                    copies.add(prep(p, st))
                }
                return vecOps(arrange(copies, st), st)
            }
            LaserSource.SHAPE -> return vecOps(arrange(listOf(prep(shapePaths(st), st)), st), st)
            LaserSource.CODE -> {
                if (st.codeText.isBlank()) throw ise("متن کد خالی است.", "The code text is empty.")
                val copies = ArrayList<List<LPath>>()
                val n = if (st.codeText.contains("{n}")) total else 1
                for (i in 0 until n) copies.add(prep(codePaths(st, serial(st.codeText, st, i)), st))
                return vecOps(arrange(copies, st), st)
            }
            LaserSource.MODEL -> return modelOps(st, inp, warn)
            LaserSource.TEST -> return testOps(st)
            LaserSource.GCODE -> throw ise("برای G-code آماده نیازی به ساخت کار نیست.", "A ready G-code file needs no job building.")
        }
        throw ise("منبع نامعتبر است.", "Invalid source.")
    }

    private fun modelOps(st: LaserSettings, inp: LaserInput, warn: MutableList<String>): List<LaserOp> {
        val mesh = inp.mesh ?: throw ise("ابتدا یک مدل STL یا OBJ انتخاب کنید.", "First choose an STL or OBJ model.")
        val s = st.scalePct.coerceIn(1, 5000) / 100f
        val thick = st.modelThickMm.coerceAtLeast(0.2f)
        val hz = mesh.sizeZ * s
        var layers = ceil((hz / thick).toDouble()).toInt().coerceAtLeast(1)
        if (layers > 400) {
            layers = 400
            warn.add(AppLang.t("تعداد لایه‌ها به ۴۰۰ محدود شد؛ ضخامت ورق را بیشتر کنید.", "The number of layers was limited to 400; increase the sheet thickness."))
        }
        val cuts = ArrayList<LPath>()
        val labels = ArrayList<LPath>()
        val bedW = st.bedX.toFloat()
        val gap = st.modelGapMm.coerceAtLeast(0f)
        val labelH = if (st.modelLabels) 4f else 0f
        var x = 0f
        var y = 0f
        var rowH = 0f
        var empty = 0
        for (k in 0 until layers) {
            val z = mesh.minZ + ((k + 0.5f) * thick) / s
            val loops = LMeshSlice.slice(mesh.tris, z)
            if (loops.isEmpty()) { empty++; continue }
            val scaled = loops.map { LGeo.transform(it, s, 0f, 0f, -s, 0f, 0f) }
            val b = LGeo.bounds(scaled) ?: continue
            val w = b[2] - b[0]
            val h = b[3] - b[1]
            if (x > 0f && x + w > bedW) { x = 0f; y += rowH + gap; rowH = 0f }
            cuts.addAll(LGeo.translate(scaled, x - b[0], y - b[1]))
            if (st.modelLabels) labels.addAll(LDigits.text((k + 1).toString(), 3f, x, y + h + 1f))
            x += w + gap
            rowH = max(rowH, h + labelH)
        }
        if (cuts.isEmpty()) throw ise("برشی از این مدل ساخته نشد؛ مدل را بررسی (تعمیر مش) کنید.", "No slices were produced from this model; check (repair) the mesh.")
        if (empty > 0) warn.add(AppLang.t("$empty لایه خالی بود و رد شد.", "$empty layers were empty and skipped."))
        if (y + rowH > st.bedY) warn.add(AppLang.t("همهٔ لایه‌ها روی یک ورق به اندازهٔ میز جا نمی‌شوند؛ کار را در چند ورق انجام دهید.", "Not all layers fit on one sheet the size of the bed; do the job in several sheets."))
        val ops = ArrayList<LaserOp>()
        if (labels.isNotEmpty()) ops.add(LaserOp(LaserOp.LINE, labels, null, st.engPowerPct.toFloat(), st.engSpeed.toFloat(), 1, "LINE"))
        ops.add(op(LaserOp.CUT, cuts, st))
        return ops
    }

    private fun testOps(st: LaserSettings): List<LaserOp> {
        val cols = st.testCols.coerceIn(1, 12)
        val rows = st.testRows.coerceIn(1, 12)
        val cell = st.testCellMm.coerceIn(3f, 40f)
        val gap = st.testGapMm.coerceIn(1f, 20f)
        val lh = 2.5f
        val labelW = LDigits.width("100", lh) + 3f
        val labelTop = lh + 3f
        val ops = ArrayList<LaserOp>()
        val labels = ArrayList<LPath>()
        val cut = st.testKind == TestKind.GRID_CUT
        for (r in 0 until rows) {
            val pw = if (rows == 1) st.testPowerMax.toFloat() else st.testPowerMin + (st.testPowerMax - st.testPowerMin) * r.toFloat() / (rows - 1)
            val py = labelTop + r * (cell + gap)
            val ptxt = Math.round(pw).toString()
            labels.addAll(LDigits.text(ptxt, lh, labelW - 2f - LDigits.width(ptxt, lh), py + (cell - lh) / 2f))
            for (c in 0 until cols) {
                val sp = if (cols == 1) st.testSpeedMax.toFloat() else st.testSpeedMin + (st.testSpeedMax - st.testSpeedMin) * c.toFloat() / (cols - 1)
                val px = labelW + c * (cell + gap)
                if (r == 0) {
                    val stxt = Math.round(sp).toString()
                    labels.addAll(LDigits.text(stxt, lh, px + (cell - LDigits.width(stxt, lh)) / 2f, 0f))
                }
                val sq = listOf(LGeo.rect(px, py, cell, cell))
                ops.add(LaserOp(if (cut) LaserOp.CUT else LaserOp.FILL, sq, null, pw, sp, 1, "TEST"))
            }
        }
        ops.add(0, LaserOp(LaserOp.LINE, labels, null, st.engPowerPct.toFloat(), st.engSpeed.toFloat(), 1, "LINE"))
        return ops
    }
}

// =====================================================================================
//  مولد G-code
// =====================================================================================

object LaserGen {

    fun fmt(v: Float): String {
        var n = Math.round(v.toDouble() * 1000.0)
        val neg = n < 0
        if (neg) n = -n
        val ip = n / 1000
        val fp = (n % 1000).toInt()
        val sb = StringBuilder()
        if (neg && (ip != 0L || fp != 0)) sb.append('-')
        sb.append(ip)
        if (fp != 0) {
            sb.append('.')
            sb.append(fp.toString().padStart(3, '0').trimEnd('0'))
        }
        return sb.toString()
    }

    private class Item(val path: LPath, val depth: Int)

    private class Gen(val st: LaserSettings, val w: Writer?) {
        val rec = PrevRec(700000)
        var lines = 0
        var curX = 0f
        var curY = 0f
        var curF = -1
        var curS = -1
        var on = false
        var seconds = 0.0
        var cutMm = 0.0
        var engMm = 0.0
        var rapidMm = 0.0
        var gx0 = 0f
        var gy0 = 0f
        var gx1 = 0f
        var gy1 = 0f
        var offX = 0f
        var offY = 0f

        fun mx(x: Float): Float = if (st.invertX) (gx1 - x) + offX else (x - gx0) + offX
        fun my(y: Float): Float = if (st.invertY) (y - gy0) + offY else (gy1 - y) + offY

        fun emit(s: String) {
            if (w != null) { w.write(s); w.write("\n") }
            lines++
        }

        fun comment(s: String) {
            if (st.addComments) emit("; $s")
        }

        fun off() {
            if (on) {
                emit(st.dialect.offCmd)
                on = false
                curS = -1
            }
        }

        /** آیا هد (با احتساب kerf و overscan) از میز بیرون رفته است؟ */
        var outside = false
        private fun checkBed(x: Float, y: Float) {
            if (x < -0.01f || y < -0.01f || x > st.bedX + 0.01f || y > st.bedY + 0.01f) outside = true
        }

        fun rapid(x: Float, y: Float) {
            checkBed(x, y)
            if (abs(x - curX) < 0.0005f && abs(y - curY) < 0.0005f) return
            if (on && st.dialect.offBetween) off()
            val sb = StringBuilder("G0 X").append(fmt(x)).append(" Y").append(fmt(y))
            if (on && curS != 0) { sb.append(" S").append(st.sCode(0f)); curS = 0 }
            if (st.dialect.feedOnRapid && curF != st.travelSpeed) { sb.append(" F").append(st.travelSpeed); curF = st.travelSpeed }
            emit(sb.toString())
            val d = LGeo.dist(curX, curY, x, y)
            rapidMm += d
            seconds += d / (max(st.travelSpeed, 60) / 60.0)
            rec.add(curX, curY, x, y, 0)
            curX = x
            curY = y
        }

        fun cutTo(x: Float, y: Float, feed: Int, pct: Float, type: Int) {
            checkBed(x, y)
            val sv = st.sValue(pct)
            if (!on) {
                val cmd = if (st.dynamicPower) st.dialect.dynCmd else st.dialect.onCmd
                emit(cmd + " S" + st.sCode(0f))
                curS = 0
                on = true
            }
            val sb = StringBuilder("G1 X").append(fmt(x)).append(" Y").append(fmt(y))
            if (curS != sv) { sb.append(" S").append(st.sCode(pct)); curS = sv }
            if (curF != feed) { sb.append(" F").append(feed); curF = feed }
            emit(sb.toString())
            val d = LGeo.dist(curX, curY, x, y)
            seconds += d / (max(feed, 1) / 60.0)
            if (pct > 0f) {
                if (type == 1) cutMm += d else engMm += d
                rec.add(curX, curY, x, y, type)
            } else {
                rec.add(curX, curY, x, y, 0)
            }
            curX = x
            curY = y
        }

        fun mapPath(p: LPath): LPath {
            val a = FloatArray(p.xy.size)
            for (i in 0 until p.count) {
                a[2 * i] = mx(p.x(i))
                a[2 * i + 1] = my(p.y(i))
            }
            return LPath(a, p.closed)
        }

        fun kerf(src: List<LPath>): List<LPath> {
            val dep = LGeo.depths(src)
            val half = st.kerfMm / 2f
            val out = ArrayList<LPath>(src.size)
            for (i in src.indices) {
                val p = src[i]
                if (!p.closed) { out.add(p); continue }
                val amt = when (st.kerfMode) {
                    KerfMode.AUTO -> if (dep[i] % 2 == 0) half else -half
                    KerfMode.OUTSIDE -> half
                    KerfMode.INSIDE -> -half
                    else -> 0f
                }
                out.add(LGeo.offset(p, amt))
            }
            return out
        }

        fun order(items: List<Item>): List<Item> {
            if (items.size < 2 || st.order == OrderMode.ORIGINAL) return items
            val result = ArrayList<Item>(items.size)
            var cx = curX
            var cy = curY
            val groups: List<List<Item>> = if (st.order == OrderMode.INNER_FIRST) {
                val ds = items.map { it.depth }.distinct().sortedDescending()
                ds.map { d -> items.filter { it.depth == d } }
            } else {
                listOf(items)
            }
            val full = items.size <= 800
            for (g in groups) {
                val rem = ArrayList<Item>(g)
                while (rem.isNotEmpty()) {
                    var best = 0
                    var bd = Float.MAX_VALUE
                    var bk = 0
                    var brev = false
                    for (i in rem.indices) {
                        val p = rem[i].path
                        if (p.closed) {
                            val step = if (full) max(1, p.count / 300) else p.count
                            var k = 0
                            while (k < p.count) {
                                val d = LGeo.dist(cx, cy, p.x(k), p.y(k))
                                if (d < bd) { bd = d; best = i; bk = k; brev = false }
                                k += step
                            }
                        } else {
                            val d0 = LGeo.dist(cx, cy, p.x(0), p.y(0))
                            val d1 = LGeo.dist(cx, cy, p.x(p.count - 1), p.y(p.count - 1))
                            if (d0 < bd) { bd = d0; best = i; bk = 0; brev = false }
                            if (d1 < bd) { bd = d1; best = i; bk = 0; brev = true }
                        }
                    }
                    val chosen = rem.removeAt(best)
                    var p = chosen.path
                    p = if (p.closed) LGeo.rotateStart(p, bk) else if (brev) LGeo.reversed(p) else p
                    result.add(Item(p, chosen.depth))
                    if (p.closed) { cx = p.x(0); cy = p.y(0) } else { cx = p.x(p.count - 1); cy = p.y(p.count - 1) }
                }
            }
            return result
        }

        fun zMove(pass: Int) {
            if (st.zAxis) emit("G0 Z" + fmt(st.zFocus - pass * st.zPerPass))
        }

        fun emitVector(op: LaserOp) {
            val isCut = op.kind == LaserOp.CUT
            val feed = op.speed.toInt().coerceAtLeast(1)
            var src: List<LPath> = op.paths.filter { it.count >= 2 }
            if (isCut && st.kerfMode != KerfMode.NONE && st.kerfMm > 0f) src = kerf(src)
            val joined = LGeo.join(src.map { mapPath(it) }, st.joinTolMm)
            val dep = LGeo.depths(joined)
            val items = ArrayList<Item>()
            for (i in joined.indices) {
                val p = joined[i]
                if (isCut && p.closed && st.tabCount > 0) {
                    for (q in LGeo.splitTabs(p, st.tabCount, st.tabWidthMm)) items.add(Item(q, dep[i]))
                } else {
                    items.add(Item(p, dep[i]))
                }
            }
            val ordered = order(items)
            val type = if (isCut) 1 else 2
            for (pass in 0 until op.passes.coerceIn(1, 50)) {
                zMove(pass)
                for (item in ordered) {
                    val p = item.path
                    rapid(p.x(0), p.y(0))
                    for (i in 1 until p.count) cutTo(p.x(i), p.y(i), feed, op.powerPct, type)
                    if (p.closed) {
                        cutTo(p.x(0), p.y(0), feed, op.powerPct, type)
                        if (isCut && st.overcutMm > 0f) {
                            val pts = LGeo.walk(p, 0f, st.overcutMm)
                            var k = 1
                            while (k < pts.size / 2) {
                                cutTo(pts[2 * k], pts[2 * k + 1], feed, op.powerPct, type)
                                k++
                            }
                        }
                    }
                    if (st.dialect.offBetween) off()
                }
            }
        }

        fun hatchSeg(l: HLine, flip: Boolean, feed: Int, pct: Float, os: Float) {
            var ax = mx(l.x0)
            var ay = my(l.y0)
            var bx = mx(l.x1)
            var by = my(l.y1)
            if (flip) {
                val tx = ax; ax = bx; bx = tx
                val ty = ay; ay = by; by = ty
            }
            val len = LGeo.dist(ax, ay, bx, by)
            if (len < 0.005f) return
            val dx = (bx - ax) / len
            val dy = (by - ay) / len
            if (os > 0f) {
                rapid(ax - dx * os, ay - dy * os)
                cutTo(ax, ay, feed, 0f, 3)
            } else {
                rapid(ax, ay)
            }
            cutTo(bx, by, feed, pct, 3)
            if (os > 0f) cutTo(bx + dx * os, by + dy * os, feed, 0f, 3)
            if (st.dialect.offBetween) off()
        }

        fun emitHatch(lines: List<HLine>, feed: Int, pct: Float) {
            val os = if (st.dialect.offBetween) 0f else st.overscanMm.coerceIn(0f, 20f)
            var i = 0
            var rowNo = 0
            while (i < lines.size) {
                val row = lines[i].row
                var j = i
                while (j < lines.size && lines[j].row == row) j++
                val rev = st.bidirectional && rowNo % 2 == 1
                if (!rev) {
                    for (k in i until j) hatchSeg(lines[k], false, feed, pct, os)
                } else {
                    for (k in j - 1 downTo i) hatchSeg(lines[k], true, feed, pct, os)
                }
                i = j
                rowNo++
            }
        }

        fun emitFill(op: LaserOp) {
            val feed = op.speed.toInt().coerceAtLeast(1)
            val interval = st.lineIntervalMm.coerceIn(0.02f, 5f)
            val a = LHatch.fill(op.paths, interval, st.fillAngle.toFloat(), false)
            val b = if (st.crossHatch) LHatch.fill(op.paths, interval, st.fillAngle + 90f, false) else emptyList()
            for (pass in 0 until op.passes.coerceIn(1, 20)) {
                zMove(pass)
                emitHatch(a, feed, op.powerPct)
                if (b.isNotEmpty()) emitHatch(b, feed, op.powerPct)
            }
        }

        fun emitRaster(op: LaserOp) {
            val r = op.raster ?: return
            val feed = op.speed.toInt().coerceAtLeast(1)
            val maxP = op.powerPct
            val minP = min(st.rasterMinPct.toFloat(), maxP)
            val binary = st.rasterMode != RasterMode.GRAY
            val pw = r.wMm / r.cols
            val ph = r.hMm / r.rows
            val os = if (st.dialect.offBetween) 0f else st.overscanMm.coerceIn(0f, 20f)
            val bucket = IntArray(r.cols)
            for (pass in 0 until op.passes.coerceIn(1, 20)) {
                zMove(pass)
                var rowNo = 0
                for (row in 0 until r.rows) {
                    val base = row * r.cols
                    var a = 0
                    while (a < r.cols && (r.level[base + a].toInt() and 0xFF) == 0) a++
                    if (a == r.cols) continue
                    var b = r.cols - 1
                    while (b >= 0 && (r.level[base + b].toInt() and 0xFF) == 0) b--
                    for (c in a..b) {
                        val l = r.level[base + c].toInt() and 0xFF
                        bucket[c] = if (l == 0) 0 else if (binary) 31 else max(1, Math.round(l / 255f * 31f))
                    }
                    val ym = my(r.y + (row + 0.5f) * ph)
                    fun ex(c: Int): Float = mx(r.x + c * pw)
                    val rev = st.bidirectional && rowNo % 2 == 1
                    val startX = if (!rev) ex(a) else ex(b + 1)
                    val endX = if (!rev) ex(b + 1) else ex(a)
                    val sgn = if (endX >= startX) 1f else -1f
                    if (os > 0f) {
                        rapid(startX - sgn * os, ym)
                        cutTo(startX, ym, feed, 0f, 4)
                    } else {
                        rapid(startX, ym)
                    }
                    val dir = if (!rev) 1 else -1
                    var c = if (!rev) a else b
                    while (c in a..b) {
                        val q = bucket[c]
                        var d = c
                        while ((d + dir) in a..b && bucket[d + dir] == q) d += dir
                        val xe = if (!rev) ex(d + 1) else ex(d)
                        val pct = if (q == 0) 0f else if (binary) maxP else minP + (maxP - minP) * q / 31f
                        cutTo(xe, ym, feed, pct, 4)
                        c = d + dir
                    }
                    if (os > 0f) cutTo(endX + sgn * os, ym, feed, 0f, 4)
                    if (st.dialect.offBetween) off()
                    rowNo++
                }
            }
        }

        fun userLines(t: String) {
            if (t.isBlank()) return
            for (l in t.split('\n')) {
                val s = l.trimEnd('\r').replace("{bedX}", st.bedX.toString()).replace("{bedY}", st.bedY.toString())
                if (s.isNotBlank()) emit(s)
            }
        }

        fun run(ops: List<LaserOp>, b: FloatArray) {
            gx0 = b[0]; gy0 = b[1]; gx1 = b[2]; gy1 = b[3]
            val jw = gx1 - gx0
            val jh = gy1 - gy0
            if (st.centerOnBed) {
                offX = (st.bedX - jw) / 2f
                offY = (st.bedY - jh) / 2f
            } else {
                offX = st.offsetX
                offY = st.offsetY
            }
            comment("Generated by Dabireh Irani - laser module")
            comment("Job size: " + fmt(jw) + " x " + fmt(jh) + " mm")
            emit("G21")
            emit("G90")
            if (st.homeFirst) emit(if (st.dialect == GcodeDialect.GRBL) "\$H" else "G28")
            if (st.originMode == OriginMode.CURRENT) emit("G92 X0 Y0")
            if (st.airAssist) emit("M8")
            userLines(st.startGcode)
            for (op in ops) {
                when (op.kind) {
                    LaserOp.CUT -> { comment("CUT power " + op.powerPct.toInt() + "% speed " + op.speed.toInt() + " passes " + op.passes); emitVector(op) }
                    LaserOp.LINE -> { comment("LINE power " + op.powerPct.toInt() + "% speed " + op.speed.toInt()); emitVector(op) }
                    LaserOp.FILL -> { comment("FILL power " + op.powerPct.toInt() + "% speed " + op.speed.toInt()); emitFill(op) }
                    LaserOp.RASTER -> { comment("RASTER power " + op.powerPct.toInt() + "% speed " + op.speed.toInt()); emitRaster(op) }
                }
                off()
            }
            off()
            if (st.airAssist) emit("M9")
            userLines(st.endGcode)
            if (st.returnToOrigin) {
                emit("G0 X0 Y0" + (if (st.dialect.feedOnRapid) " F" + st.travelSpeed else ""))
                rapidMm += LGeo.dist(curX, curY, 0f, 0f)
            }
            if (st.dialect == GcodeDialect.GRBL || st.dialect == GcodeDialect.LINUXCNC) emit("M2")
        }
    }

    /** از فهرست کارها G-code می‌سازد. اگر outFile داده شود در فایل نوشته می‌شود؛ وگرنه فقط پیش‌نمایش و آمار برمی‌گردد. */
    fun generate(ops: List<LaserOp>, st: LaserSettings, outFile: File?): LaserResult {
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        var any = false
        for (op in ops) {
            val b = LGeo.bounds(op.paths)
            if (b != null) {
                minX = min(minX, b[0]); minY = min(minY, b[1]); maxX = max(maxX, b[2]); maxY = max(maxY, b[3]); any = true
            }
            val r = op.raster
            if (r != null) {
                minX = min(minX, r.x); minY = min(minY, r.y); maxX = max(maxX, r.x + r.wMm); maxY = max(maxY, r.y + r.hMm); any = true
            }
        }
        if (!any) throw IllegalStateException(AppLang.t("چیزی برای برش یا حکاکی وجود ندارد.", "There is nothing to cut or engrave."))
        val writer: BufferedWriter? = if (outFile != null) BufferedWriter(FileWriter(outFile), 1 shl 16) else null
        val g = Gen(st, writer)
        try {
            g.run(ops, floatArrayOf(minX, minY, maxX, maxY))
        } finally {
            writer?.close()
        }
        val warnings = ArrayList<String>()
        val jw = maxX - minX
        val jh = maxY - minY
        if (g.offX + jw > st.bedX + 0.01f || g.offY + jh > st.bedY + 0.01f || g.offX < -0.01f || g.offY < -0.01f) {
            warnings.add(AppLang.t("کار از اندازهٔ میز دستگاه (${st.bedX}×${st.bedY} mm) بیرون می‌زند.", "The job extends beyond the machine bed (${st.bedX}×${st.bedY} mm)."))
        }
        else if (g.outside) {
            warnings.add(AppLang.t("مسیر هد (به‌خاطر kerf یا overscan) از محدودهٔ میز بیرون می‌رود؛ کار را کمی از لبه فاصله دهید.", "The head path (because of kerf or overscan) leaves the bed area; move the job away from the edge."))
        }
        if (g.rec.truncated) warnings.add(AppLang.t("کار خیلی بزرگ است؛ پیش‌نمایش فقط بخش اول را نشان می‌دهد (فایل G-code کامل است).", "The job is very large; the preview shows only the first part (the G-code file is complete)."))
        return LaserResult(
            g.lines, g.seconds * 1.08, g.cutMm, g.engMm, g.rapidMm,
            floatArrayOf(g.offX, g.offY, g.offX + jw, g.offY + jh),
            g.rec.toData(), warnings, outFile
        )
    }

    /** G-code قاب کار: لبه‌های کادر کار را می‌گردد (برای جا انداختن ماده). */
    fun frame(st: LaserSettings, bb: FloatArray): String {
        val sb = StringBuilder()
        sb.append("G21\nG90\n")
        if (st.originMode == OriginMode.CURRENT) sb.append("G92 X0 Y0\n")
        val x0 = fmt(bb[0]); val y0 = fmt(bb[1]); val x1 = fmt(bb[2]); val y1 = fmt(bb[3])
        val f = if (st.dialect.feedOnRapid) " F" + st.travelSpeed else ""
        sb.append("G0 X$x0 Y$y0$f\n")
        if (st.framePowerPct > 0f) {
            val cmd = if (st.dynamicPower) st.dialect.dynCmd else st.dialect.onCmd
            val s = st.sCode(st.framePowerPct)
            sb.append("$cmd S0\n")
            sb.append("G1 X$x1 Y$y0 S$s F3000\n")
            sb.append("G1 X$x1 Y$y1\n")
            sb.append("G1 X$x0 Y$y1\n")
            sb.append("G1 X$x0 Y$y0\n")
            sb.append(st.dialect.offCmd).append("\n")
        } else {
            sb.append("G0 X$x1 Y$y0$f\nG0 X$x1 Y$y1\nG0 X$x0 Y$y1\nG0 X$x0 Y$y0\n")
        }
        return sb.toString()
    }
}
