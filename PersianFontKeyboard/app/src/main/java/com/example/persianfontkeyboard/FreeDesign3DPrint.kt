package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.example.persianfontkeyboard.print.Mesh
import com.example.persianfontkeyboard.print.MeshIO
import com.example.persianfontkeyboard.print.MeshRepair
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ساخت مدل STL قابل‌چاپ از طراحی آزاد (برای «سامانه چاپگری ← سه‌بعدی»).
 *
 * قلم‌های سه‌بعدی (چه ثابت و چه متحرک) روی بوم فقط تصویر می‌کشند؛ این شیء همان رسم را یک بار دیگر
 * اجرا می‌کند و دو چیز را از آن می‌گیرد:
 *  ۱) ردّ پوشش (آلفا) برای همهٔ اجزای طراحی (قلم، متن، شکل و پرکردن): این‌ها یک نقش‌برجستهٔ نرم می‌شوند؛
 *  ۲) عمق واقعی مش‌های [Mini3D] (از طریق [Mini3D.MeshRecorder]) که روی همان نقش‌برجسته می‌نشیند.
 * نتیجه یک «میدان ارتفاع» است: صفحهٔ پایهٔ تخت + سطح بالا؛ دیوارهٔ کناری و کف تخت.
 *
 * چرا قابل‌چاپ است:
 *  - مش همیشه یک جسم بستهٔ یک‌تکه است (بدون سوراخ، بدون لبهٔ باز و با جهت وجه‌های درست)؛
 *  - کف کاملاً تخت است و هیچ بخشی در هوا معلق نیست، پس ساپورت لازم نیست؛
 *  - ضخامت پایه ۱٫۶ میلی‌متر است و شیب‌ها نرم‌اند تا اسلایسر دیواره‌ها را بسازد.
 * مرحلهٔ آخر مش را با [MeshRepair.analyze] می‌سنجد و گزارش آن در [Result] می‌آید.
 */
object FreeDesign3DPrint {

    /** ضخامت صفحهٔ پایه (mm). */
    const val PLATE_MM = 1.6f

    /** ارتفاع نقش‌برجستهٔ هر جایی که طراحی دارد (mm). */
    const val FOOT_MM = 1.2f

    /** ارتفاع گنبدی نرم برای قلم‌هایی که مش ندارند (mm). */
    const val DOME_MM = 1.4f

    /** بیشترین ارتفاع اضافهٔ مش‌های قلم (mm). */
    const val MAX_RELIEF_MM = 6f

    /** اندازهٔ ضلع بزرگ مدل (mm)؛ کاربر در سامانهٔ چاپ می‌تواند مقیاس را عوض کند. */
    const val DEFAULT_SIDE_MM = 100f

    private const val GRID = 220

    class Result(
        val file: File,
        val triangles: Int,
        val widthMm: Float,
        val depthMm: Float,
        val heightMm: Float,
        val watertight: Boolean,
        val stampFaces: Int,
        val report: String
    )

    /** رسم‌کنندهٔ عمق: وجه‌های مش را روی شبکهٔ گره‌ها می‌ریزد و بیشینهٔ ارتفاع هر گره را نگه می‌دارد. */
    private class Recorder(
        private val nx: Int,
        private val ny: Int,
        private val sx: Float,
        private val sy: Float,
        private val mmPerPx: Float,
        val height: FloatArray
    ) : Mini3D.MeshRecorder {

        var faces = 0

        override fun onFace(px: FloatArray, py: FloatArray, tz: FloatArray, scale: Float, face: IntArray) {
            faces++
            val a = face[0]
            for (k in 1 until face.size - 1) {
                val b = face[k]
                val c = face[k + 1]
                tri(
                    px[a] * sx, py[a] * sy, max(0f, tz[a] * scale) * mmPerPx,
                    px[b] * sx, py[b] * sy, max(0f, tz[b] * scale) * mmPerPx,
                    px[c] * sx, py[c] * sy, max(0f, tz[c] * scale) * mmPerPx
                )
            }
        }

        private fun tri(
            x0: Float, y0: Float, z0: Float,
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float
        ) {
            val den = (y1 - y2) * (x0 - x2) + (x2 - x1) * (y0 - y2)
            if (abs(den) < 1e-6f) return
            val minX = floor(min(x0, min(x1, x2))).toInt().coerceAtLeast(0)
            val maxX = ceil(max(x0, max(x1, x2))).toInt().coerceAtMost(nx - 1)
            val minY = floor(min(y0, min(y1, y2))).toInt().coerceAtLeast(0)
            val maxY = ceil(max(y0, max(y1, y2))).toInt().coerceAtMost(ny - 1)
            if (minX > maxX || minY > maxY) return
            for (j in minY..maxY) {
                for (i in minX..maxX) {
                    val l0 = ((y1 - y2) * (i - x2) + (x2 - x1) * (j - y2)) / den
                    val l1 = ((y2 - y0) * (i - x2) + (x0 - x2) * (j - y2)) / den
                    val l2 = 1f - l0 - l1
                    if (l0 < -0.02f || l1 < -0.02f || l2 < -0.02f) continue
                    val z = l0 * z0 + l1 * z1 + l2 * z2
                    val ix = j * nx + i
                    if (z > height[ix]) height[ix] = z
                }
            }
        }
    }

    private fun boxBlur(src: FloatArray, nx: Int, ny: Int, r: Int): FloatArray {
        if (r <= 0) return src
        val tmp = FloatArray(src.size)
        val out = FloatArray(src.size)
        val w = (2 * r + 1).toFloat()
        for (j in 0 until ny) {
            for (i in 0 until nx) {
                var s = 0f
                for (k in -r..r) s += src[j * nx + (i + k).coerceIn(0, nx - 1)]
                tmp[j * nx + i] = s / w
            }
        }
        for (j in 0 until ny) {
            for (i in 0 until nx) {
                var s = 0f
                for (k in -r..r) s += tmp[(j + k).coerceIn(0, ny - 1) * nx + i]
                out[j * nx + i] = s / w
            }
        }
        return out
    }

    /**
     * از وضعیت فعلی بوم یک فایل STL می‌سازد (باید روی نخ پس‌زمینه صدا زده شود).
     * @param maxSideMm اندازهٔ ضلع بزرگ مدل به میلی‌متر
     */
    fun export(ctx: Context, canvas: FreeDesignCanvasView, maxSideMm: Float = DEFAULT_SIDE_MM): Result {
        val vw = canvas.width.coerceAtLeast(1)
        val vh = canvas.height.coerceAtLeast(1)
        val gw: Int
        val gh: Int
        if (vw >= vh) {
            gw = GRID
            gh = max(8, (GRID * vh.toFloat() / vw).roundToInt())
        } else {
            gh = GRID
            gw = max(8, (GRID * vw.toFloat() / vh).roundToInt())
        }
        val nx = gw + 1
        val ny = gh + 1
        val mmPerPx = maxSideMm / max(vw, vh).toFloat()
        val widthMm = vw * mmPerPx
        val depthMm = vh * mmPerPx
        val cellX = widthMm / gw
        val cellY = depthMm / gh

        // ۱) رسم یک‌بارهٔ طراحی روی بیت‌مپ شفاف، هم‌زمان با ضبط عمق مش‌ها
        val meshH = FloatArray(nx * ny)
        val rec = Recorder(nx, ny, gw.toFloat() / vw, gh.toFloat() / vh, mmPerPx, meshH)
        val bw = gw * 2
        val bh = gh * 2
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        Mini3D.recorder.set(rec)
        try {
            canvas.renderAt(Long.MAX_VALUE, bmp, true)
        } finally {
            Mini3D.recorder.set(null)
        }
        val pix = IntArray(bw * bh)
        bmp.getPixels(pix, 0, bw, 0, 0, bw, bh)
        bmp.recycle()

        val cov = FloatArray(nx * ny)
        for (j in 0 until ny) {
            val py = min(bh - 1, j * 2)
            for (i in 0 until nx) {
                val px = min(bw - 1, i * 2)
                cov[j * nx + i] = Color.alpha(pix[py * bw + px]) / 255f
            }
        }

        // ۲) میدان ارتفاع: صفحهٔ پایه + نقش‌برجستهٔ نرم + عمق مش‌ها
        val soft = boxBlur(boxBlur(cov, nx, ny, 2), nx, ny, 1)
        val mh = boxBlur(meshH, nx, ny, 1)
        val z = FloatArray(nx * ny)
        var zMax = 0f
        for (n in z.indices) {
            val sv = soft[n].coerceIn(0f, 1f)
            val cf = min(1f, sv * 1.5f)
            val dome = DOME_MM * sv * sv
            val relief = FOOT_MM * cf + max(dome, min(mh[n], MAX_RELIEF_MM))
            z[n] = PLATE_MM + relief
            if (z[n] > zMax) zMax = z[n]
        }

        // ۳) ساخت مش بستهٔ جهت‌دار (بالا، دیواره‌ها و کف)
        val triCount = 2 * gw * gh + 6 * (gw + gh)
        val t = FloatArray(triCount * 9)
        var o = 0
        fun put(
            ax: Float, ay: Float, az: Float,
            bx: Float, by: Float, bz: Float,
            cx: Float, cy: Float, cz: Float
        ) {
            t[o] = ax; t[o + 1] = ay; t[o + 2] = az
            t[o + 3] = bx; t[o + 4] = by; t[o + 5] = bz
            t[o + 6] = cx; t[o + 7] = cy; t[o + 8] = cz
            o += 9
        }

        fun gx(i: Int): Float = i * cellX
        fun gy(j: Int): Float = (gh - j) * cellY

        for (j in 0 until gh) {
            for (i in 0 until gw) {
                val ax = gx(i)
                val bx = gx(i + 1)
                val yT = gy(j)
                val yB = gy(j + 1)
                val za = z[j * nx + i]
                val zb = z[j * nx + i + 1]
                val zc = z[(j + 1) * nx + i + 1]
                val zd = z[(j + 1) * nx + i]
                // a(بالا-چپ) d(پایین-چپ) c(پایین-راست) b(بالا-راست): خلاف عقربه‌های ساعت از بالا
                put(ax, yT, za, ax, yB, zd, bx, yB, zc)
                put(ax, yT, za, bx, yB, zc, bx, yT, zb)
            }
        }

        // محیط، خلاف عقربه‌های ساعت از بالا (بدون تکرار گوشه‌ها)
        val per = ArrayList<IntArray>(2 * (gw + gh))
        for (i in 0 until gw) per.add(intArrayOf(i, gh))
        for (j in gh downTo 1) per.add(intArrayOf(gw, j))
        for (i in gw downTo 1) per.add(intArrayOf(i, 0))
        for (j in 0 until gh) per.add(intArrayOf(0, j))
        val n = per.size
        val cxm = widthMm / 2f
        val cym = depthMm / 2f
        for (k in 0 until n) {
            val p = per[k]
            val q = per[(k + 1) % n]
            val pX = gx(p[0])
            val pY = gy(p[1])
            val pZ = z[p[1] * nx + p[0]]
            val qX = gx(q[0])
            val qY = gy(q[1])
            val qZ = z[q[1] * nx + q[0]]
            // کف (رو به پایین): بادبزن از مرکز
            put(cxm, cym, 0f, qX, qY, 0f, pX, pY, 0f)
            // دیوارهٔ بیرونی
            put(pX, pY, 0f, qX, qY, 0f, qX, qY, qZ)
            put(pX, pY, 0f, qX, qY, qZ, pX, pY, pZ)
        }

        val mesh = Mesh(t, "design3d")
        val dir = File(ctx.cacheDir, "print3d")
        dir.mkdirs()
        // فایل‌های قدیمیِ خروجی پاک می‌شوند تا حافظه پر نشود
        dir.listFiles()?.filter { it.name.endsWith(".stl") }
            ?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach { it.delete() }
        val file = File(dir, "design3d_${System.currentTimeMillis()}.stl")
        MeshIO.writeBinaryStl(mesh, 100, 0, file)

        val rep = try {
            MeshRepair.analyze(mesh)
        } catch (_: Throwable) {
            null
        }
        return Result(
            file = file,
            triangles = triCount,
            widthMm = widthMm,
            depthMm = depthMm,
            heightMm = zMax,
            watertight = rep?.watertight ?: false,
            stampFaces = rec.faces,
            report = rep?.describe() ?: ""
        )
    }
}
