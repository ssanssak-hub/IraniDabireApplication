package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * خواندن یک عکس کتیبه: عکس را دودویی می‌کند، به سطر و نشانه می‌شکند و هر نشانه را با
 * جدول الفبای دبیرهٔ انتخاب‌شده مقایسه می‌کند (بدون مدل سنگین؛ فقط شباهت شکل و نسبت ابعاد).
 * خروجی همیشه «به ترتیب دیداریِ عکس» است (چپ‌به‌راست)؛ ترتیب خواندن را صفحه مشخص می‌کند.
 */
object InscriptionReader {

    class Cand(val entry: AlphaEntry, val score: Float)

    /** یک نشانهٔ بریده‌شده از عکس. crop سیاه روی سفید است. */
    class Item(
        val crop: Bitmap,
        val line: Int,
        /** بین این نشانه و نشانهٔ قبلیِ همان سطر فاصلهٔ واژه‌ای است */
        val gapBefore: Boolean,
        /** گزینه‌های نشانه؛ وقتی کاربر حرفی از کیبورد اضافه کند، به ابتدای این فهرست افزوده می‌شود. */
        var cands: List<Cand>,
        /** کادر نشانه روی تصویرِ تحلیل‌شده (برای رسم روی دوربین زنده) */
        val box: Rect = Rect(),
        /** ویژگی شکل نشانه (شبکهٔ ۱۰×۱۰) برای یادگیری از اصلاح‌های کاربر */
        val grid: FloatArray = FloatArray(0),
        val aspect: Float = 1f
    )

    /** width/height = ابعاد تصویری که کادرهای Item روی آن‌اند (پیش‌نمایش ممکن است کوچک‌تر باشد). */
    class Result(val preview: Bitmap, val items: List<Item>, val width: Int = 0, val height: Int = 0)

    private const val GRID = 10
    private const val MAX_DIM = 1400

    private class Feat(val grid: FloatArray, val aspect: Float)

    private val indexCache = HashMap<String, List<Pair<AlphaEntry, Feat>>>()

    /** null = عکس خوانده نشد. روی نخ پس‌زمینه صدا بزنید. */
    fun read(ctx: Context, uri: Uri, typeface: Typeface, script: AncientScript, topK: Int = 8): Result? {
        val decoded = decode(ctx, uri) ?: return null
        // «بهبود عکس» (اختیاری): روشنایی یکنواخت، کنتراست و صاف‌کردن کجی پیش از خواندن
        val photo = if (com.example.persianfontkeyboard.dictionary.ScanPrefs.enhancePhoto(ctx)) {
            try {
                com.example.persianfontkeyboard.glyphrender.ImageEnhance.enhance(decoded).also { if (it !== decoded) decoded.recycle() }
            } catch (_: Throwable) { decoded }
        } else decoded
        val res = analyze(ctx, photo, typeface, script, topK, makePreview = true)
        if (res.preview !== photo) photo.recycle()
        return res
    }

    /**
     * خواندن یک فریم (دوربین زنده / عکس ثابت). تصویر ورودی را مصرف نمی‌کند و recycle هم نمی‌کند؛
     * اگر بزرگ‌تر از maxDim باشد، کوچک‌شدهٔ آن تحلیل می‌شود و کادرها روی همان اندازه‌اند (Result.width/height).
     * روی نخ پس‌زمینه صدا بزنید.
     */
    fun readBitmap(
        ctx: Context, bitmap: Bitmap, typeface: Typeface, script: AncientScript,
        topK: Int = 6, maxDim: Int = 720
    ): Result {
        val photo = scaleDown(bitmap, maxDim)
        return analyze(ctx, photo, typeface, script, topK, makePreview = false)
    }

    private fun analyze(
        ctx: Context, photo: Bitmap, typeface: Typeface, script: AncientScript,
        topK: Int, makePreview: Boolean
    ): Result {
        val w = photo.width
        val h = photo.height
        val ink = binarize(photo, w, h)
        val found = segment(ink, w, h)
        val boxes = if (com.example.persianfontkeyboard.dictionary.ArDetect.cleanShapes(ctx)) dropNonLetters(found, ink, w, h) else found
        val index = indexFor(script, typeface)
        val learned = GlyphLearning.samplesFor(ctx, script)

        val items = ArrayList<Item>()
        for (b in boxes) {
            val bw = b.x1 - b.x0 + 1
            val bh = b.y1 - b.y0 + 1
            val mask = BooleanArray(bw * bh)
            for (y in 0 until bh) for (x in 0 until bw) mask[y * bw + x] = ink[(b.y0 + y) * w + (b.x0 + x)]
            val feat = featOf(mask, bw, bh) ?: continue
            val cands = index.map { (e, f) ->
                var sc = similarity(feat, f)
                // نمونه‌هایی که کاربر پیش‌تر برای همین نشانه تأیید/اصلاح کرده، دقت را بالا می‌برند
                val ls = learned[e.text]
                if (ls != null) {
                    for (smp in ls) {
                        val s2 = similarityRaw(feat.grid, feat.aspect, smp.grid, smp.aspect) + GlyphLearning.bonus(smp.count)
                        if (s2 > sc) sc = s2
                    }
                }
                Cand(e, sc.coerceIn(0f, 1f))
            }.sortedByDescending { it.score }.take(topK)
            items.add(
                Item(
                    maskBitmap(mask, bw, bh), b.line, b.gapBefore, cands,
                    Rect(b.x0, b.y0, b.x1 + 1, b.y1 + 1), feat.grid, feat.aspect
                )
            )
        }
        val preview = if (makePreview) scaleDown(photo, 900) else photo
        return Result(preview, items, w, h)
    }

    // ───────────────────────── پیشنهاد تقسیم نشانه (فقط دبیره‌های منفصل) ─────────────────────────

    /** یک پیشنهاد برای تقسیم یک نشانهٔ پهن به دو حرف؛ [gain] = میانگین امتیاز دو نیمه منهای امتیاز نشانهٔ کامل. */
    class SplitOption(val left: Item, val right: Item, val avg: Float, val gain: Float)

    private fun candidatesFor(
        feat: Feat, index: List<Pair<AlphaEntry, Feat>>, learned: Map<String, List<GlyphLearning.Sample>>, topK: Int
    ): List<Cand> = index.map { (e, f) ->
        var sc = similarity(feat, f)
        val ls = learned[e.text]
        if (ls != null) for (smp in ls) {
            val s2 = similarityRaw(feat.grid, feat.aspect, smp.grid, smp.aspect) + GlyphLearning.bonus(smp.count)
            if (s2 > sc) sc = s2
        }
        Cand(e, sc.coerceIn(0f, 1f))
    }.sortedByDescending { it.score }.take(topK)

    /**
     * اگر نشانه شاید دو حرفِ چسبیده باشد، برش‌های ممکن (روی «گلوگاه» ستون جوهر) و امتیاز هر دو نیمه را می‌دهد.
     * فقط پیشنهاد است و هیچ‌چیز خودکار تقسیم نمی‌شود. برای دبیره‌های متصل (مثل پهلوی کتابی) همیشه خالی برمی‌گردد
     * تا اتصال حرف‌ها خراب نشود ([com.example.persianfontkeyboard.glyphrender.ScriptJoining]).
     */
    fun splitOptions(ctx: Context, item: Item, tf: Typeface, script: AncientScript, topK: Int = 6): List<SplitOption> {
        if (com.example.persianfontkeyboard.glyphrender.ScriptJoining.isJoined(script)) return emptyList()
        val bmp = item.crop
        val w = bmp.width
        val h = bmp.height
        if (w < 10 || h < 8 || w.toFloat() / h < 1.1f) return emptyList()
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val mask = BooleanArray(w * h) { Color.red(px[it]) < 128 }
        val col = IntArray(w)
        for (y in 0 until h) for (x in 0 until w) if (mask[y * w + x]) col[x]++
        val maxCol = col.maxOrNull() ?: 0
        if (maxCol <= 0) return emptyList()

        val lo = (w * 0.25f).toInt().coerceAtLeast(1)
        val hi = (w * 0.75f).toInt().coerceAtMost(w - 2)
        val thr = max(1, (maxCol * 0.30f).toInt())
        val valleys = ArrayList<Int>()
        var x = lo
        while (x <= hi) {
            if (col[x] <= thr) {
                var best = x
                while (x <= hi && col[x] <= thr) { if (col[x] < col[best]) best = x; x++ }
                valleys.add(best)
            } else x++
        }
        val cuts = ArrayList<Int>()
        for (c in valleys.sortedBy { col[it] }) if (cuts.none { abs(it - c) < w * 0.15f }) cuts.add(c)

        val index = indexFor(script, tf)
        val learned = GlyphLearning.samplesFor(ctx, script)
        val base = item.cands.firstOrNull()?.score ?: 0f

        fun half(x0: Int, x1: Int, gap: Boolean): Item? {
            var xx0 = x1; var xx1 = x0 - 1; var yy0 = h; var yy1 = -1; var n = 0
            for (y in 0 until h) for (xi in x0 until x1) if (mask[y * w + xi]) {
                n++
                if (xi < xx0) xx0 = xi; if (xi > xx1) xx1 = xi
                if (y < yy0) yy0 = y; if (y > yy1) yy1 = y
            }
            if (n < 12 || xx1 < xx0 || yy1 < yy0) return null
            val bw = xx1 - xx0 + 1
            val bh = yy1 - yy0 + 1
            val sub = BooleanArray(bw * bh)
            for (y in 0 until bh) for (xi in 0 until bw) sub[y * bw + xi] = mask[(yy0 + y) * w + (xx0 + xi)]
            val feat = featOf(sub, bw, bh) ?: return null
            val cands = candidatesFor(feat, index, learned, topK)
            if (cands.isEmpty()) return null
            return Item(
                maskBitmap(sub, bw, bh), item.line, gap, cands,
                Rect(item.box.left + xx0, item.box.top + yy0, item.box.left + xx1 + 1, item.box.top + yy1 + 1),
                feat.grid, feat.aspect
            )
        }

        val out = ArrayList<SplitOption>()
        for (c in cuts.take(2)) {
            val l = half(0, c, item.gapBefore) ?: continue
            val r = half(c + 1, w, false) ?: continue
            val ls = l.cands[0].score
            val rs = r.cands[0].score
            val avg = (ls + rs) / 2f
            if (min(ls, rs) < 0.35f || avg - base < 0.04f) continue
            out.add(SplitOption(l, r, avg, avg - base))
        }
        return out.sortedByDescending { it.gain }
    }

    // ───────────────────────── خواندن و دودویی‌سازی ─────────────────────────

    private fun decode(ctx: Context, uri: Uri): Bitmap? = try {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / sample > MAX_DIM * 2 || bounds.outHeight / sample > MAX_DIM * 2) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        ) ?: return null
        // چرخش بر اساس EXIF (عکس‌های دوربین)
        val rot = try {
            when (ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        }
        if (rot != 0f) {
            val m = Matrix().apply { postRotate(rot) }
            val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (r !== bmp) bmp.recycle()
            bmp = r
        }
        scaleDown(bmp, MAX_DIM).also { if (it !== bmp) bmp.recycle() }
    } catch (_: Throwable) {
        null
    }

    private fun scaleDown(src: Bitmap, maxDim: Int): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxDim) return src
        val s = maxDim.toFloat() / m
        return Bitmap.createScaledBitmap(src, (src.width * s).toInt().coerceAtLeast(1), (src.height * s).toInt().coerceAtLeast(1), true)
    }

    /**
     * جداسازی جوهر: آستانهٔ محلی با پنجرهٔ بزرگ + آستانهٔ سراسری ([InscriptionReader] پیشین با پنجرهٔ کوچک فقط
     * لبهٔ حرف‌های ضخیم را برمی‌داشت و شکل توخالی می‌شد)؛ قطبیت (تیره/روشن) خودکار.
     */
    private fun binarize(bmp: Bitmap, w: Int, h: Int): BooleanArray {
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            gray[i] = (Color.red(c) * 30 + Color.green(c) * 59 + Color.blue(c) * 11) / 100
        }
        return com.example.persianfontkeyboard.glyphrender.InkExtract.closeSpecks(
            com.example.persianfontkeyboard.glyphrender.InkExtract.mask(gray, w, h), w, h
        )
    }

    // ───────────────────────── شکستن به سطر و نشانه ─────────────────────────

    private class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val line: Int, var gapBefore: Boolean)

    private fun runs(active: BooleanArray, mergeGap: Int): MutableList<IntArray> {
        val out = ArrayList<IntArray>()
        var s = -1
        for (i in 0..active.size) {
            val on = i < active.size && active[i]
            if (on && s < 0) s = i
            if (!on && s >= 0) {
                if (out.isNotEmpty() && s - out.last()[1] - 1 <= mergeGap) out.last()[1] = i - 1
                else out.add(intArrayOf(s, i - 1))
                s = -1
            }
        }
        return out
    }

    private fun segment(ink: BooleanArray, w: Int, h: Int): List<Box> {
        // سطرها
        val rowCnt = IntArray(h)
        for (y in 0 until h) { var c = 0; for (x in 0 until w) if (ink[y * w + x]) c++; rowCnt[y] = c }
        val rowOn = BooleanArray(h) { rowCnt[it] >= max(2, (w * 0.003f).toInt()) }
        val bands = runs(rowOn, max(2, (h * 0.01f).toInt()))
        if (bands.isEmpty()) return emptyList()
        val bandInk = bands.map { b -> (b[0]..b[1]).sumOf { rowCnt[it] } }
        val maxInk = bandInk.maxOrNull() ?: 1
        val lines = bands.filterIndexed { i, b -> bandInk[i] >= maxInk * 0.08 && (b[1] - b[0] + 1) >= 10 }

        val boxes = ArrayList<Box>()
        for ((li, band) in lines.withIndex()) {
            val bh = band[1] - band[0] + 1
            val colCnt = IntArray(w)
            for (x in 0 until w) {
                var c = 0
                for (y in band[0]..band[1]) if (ink[y * w + x]) c++
                colCnt[x] = c
            }
            val colOn = BooleanArray(w) { colCnt[it] >= 1 }
            val cols = runs(colOn, max(2, (bh * 0.08f).toInt()))
            // شکستن نشانه‌های بیش‌ازحد پهن (دو نشانهٔ چسبیده)
            val split = ArrayList<IntArray>()
            for (c in cols) {
                val cw = c[1] - c[0] + 1
                if (cw > bh * 1.7f) {
                    val lo = c[0] + (cw * 0.35f).toInt()
                    val hi = c[0] + (cw * 0.65f).toInt()
                    var cut = lo
                    for (x in lo..hi) if (colCnt[x] < colCnt[cut]) cut = x
                    split.add(intArrayOf(c[0], cut - 1)); split.add(intArrayOf(cut + 1, c[1]))
                } else split.add(c)
            }
            var prevEnd = -1
            for (c in split) {
                if (c[1] < c[0]) continue
                // کادر عمودی دقیق
                var y0 = band[1]; var y1 = band[0]; var n = 0
                for (y in band[0]..band[1]) for (x in c[0]..c[1]) if (ink[y * w + x]) {
                    n++; if (y < y0) y0 = y; if (y > y1) y1 = y
                }
                if (n < 12 || y1 < y0) continue
                if ((c[1] - c[0] + 1) < max(3, (bh * 0.05f).toInt())) continue
                val gap = prevEnd >= 0 && (c[0] - prevEnd - 1) > bh * 0.45f
                boxes.add(Box(c[0], y0, c[1], y1, li, gap))
                prevEnd = c[1]
            }
        }
        return boxes
    }

    /**
     * کنار گذاشتن چیزهایی که حرف نیستند: لکه‌های ریز، خط‌کشی و ترک‌های دراز، لکهٔ توپر،
     * شکل‌های خیلی بزرگ‌تر از بقیه و سایهٔ لبهٔ تصویر. محافظه‌کارانه است تا حرف واقعی حذف نشود.
     */
    private fun dropNonLetters(boxes: List<Box>, ink: BooleanArray, w: Int, h: Int): List<Box> {
        if (boxes.isEmpty()) return boxes
        fun median(v: List<Int>) = v.sorted()[v.size / 2]
        val mw = median(boxes.map { it.x1 - it.x0 + 1 })
        val mh = median(boxes.map { it.y1 - it.y0 + 1 })
        val kept = boxes.filter { b ->
            val bw = b.x1 - b.x0 + 1
            val bh = b.y1 - b.y0 + 1
            var on = 0
            for (y in b.y0..b.y1) for (x in b.x0..b.x1) if (ink[y * w + x]) on++
            val fill = on.toFloat() / (bw * bh)
            val speck = bw < mw * 0.28f && bh < mh * 0.28f
            val rule = bw > bh * 6 || bh > bw * 14
            val blob = fill > 0.92f && bw * bh > 150 && bw * 2 > bh && bh * 2 > bw
            val huge = boxes.size >= 4 && (bh > mh * 3 || bw > mw * 4)
            val edges = (if (b.x0 <= 1) 1 else 0) + (if (b.x1 >= w - 2) 1 else 0) +
                (if (b.y0 <= 1) 1 else 0) + (if (b.y1 >= h - 2) 1 else 0)
            val border = edges >= 2 && (bw > w / 3 || bh > h / 3)
            !(speck || rule || blob || huge || border)
        }
        // فاصلهٔ واژه‌ایِ شکلِ حذف‌شده نباید گم شود
        var gap = false
        var line = -1
        for (b in boxes) {
            if (b.line != line) { line = b.line; gap = false }
            if (b in kept) { if (gap) b.gapBefore = true; gap = false } else if (b.gapBefore) gap = true
        }
        return kept
    }

    // ───────────────────────── ویژگی‌ها و مقایسه ─────────────────────────

    /** شبکهٔ ۱۰×۱۰ چگالی جوهر + نسبت ابعاد؛ کمی نرم‌شده برای تحمل لرزش لبه‌ها. */
    private fun featOf(mask: BooleanArray, w: Int, h: Int): Feat? {
        if (w < 2 || h < 2) return null
        val g = FloatArray(GRID * GRID)
        for (gy in 0 until GRID) {
            val ys = gy * h / GRID
            val ye = max(ys + 1, (gy + 1) * h / GRID)
            for (gx in 0 until GRID) {
                val xs = gx * w / GRID
                val xe = max(xs + 1, (gx + 1) * w / GRID)
                var on = 0; var n = 0
                for (y in ys until min(ye, h)) for (x in xs until min(xe, w)) { n++; if (mask[y * w + x]) on++ }
                g[gy * GRID + gx] = if (n == 0) 0f else on.toFloat() / n
            }
        }
        val b = FloatArray(g.size)
        for (y in 0 until GRID) for (x in 0 until GRID) {
            var s = 0f; var c = 0
            for (dy in -1..1) for (dx in -1..1) {
                val yy = y + dy; val xx = x + dx
                if (yy in 0 until GRID && xx in 0 until GRID) { s += g[yy * GRID + xx]; c++ }
            }
            b[y * GRID + x] = (g[y * GRID + x] * 2f + s / c) / 3f
        }
        return Feat(b, w.toFloat() / h.toFloat())
    }

    private fun similarity(a: Feat, b: Feat): Float = similarityRaw(a.grid, a.aspect, b.grid, b.aspect)

    /** شباهت دو نشانه از روی شبکه و نسبت ابعاد (۰..۱)؛ برای نمونه‌های یادگرفته‌شده هم به‌کار می‌رود. */
    fun similarityRaw(ga: FloatArray, aa: Float, gb: FloatArray, ab: Float): Float {
        if (ga.isEmpty() || ga.size != gb.size) return 0f
        var sum = 0.0
        for (i in ga.indices) { val d = (ga[i] - gb[i]).toDouble(); sum += d * d }
        val gridDist = sqrt(sum / ga.size)
        val ar = abs(ln((aa / ab).toDouble()))
        return (1.0 - (gridDist * 1.6 + ar * 0.22)).coerceIn(0.0, 1.0).toFloat()
    }

    private fun indexFor(script: AncientScript, tf: Typeface): List<Pair<AlphaEntry, Feat>> {
        val key = script.name + "#" + System.identityHashCode(tf)
        synchronized(indexCache) {
            indexCache[key]?.let { return it }
            val out = ArrayList<Pair<AlphaEntry, Feat>>()
            for (e in ScriptConverter.alphabet(script).filter { it.show == null }) {
                val f = renderFeat(e.display, tf) ?: continue
                out.add(e to f)
            }
            indexCache[key] = out
            return out
        }
    }

    private fun renderFeat(text: String, tf: Typeface): Feat? {
        val size = 160
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = tf; color = Color.BLACK; textAlign = Paint.Align.CENTER; textSize = size * 0.62f
        }
        val fm = p.fontMetrics
        c.drawText(text, size / 2f, size / 2f - (fm.ascent + fm.descent) / 2f, p)
        val px = IntArray(size * size)
        bmp.getPixels(px, 0, size, 0, 0, size, size)
        bmp.recycle()
        var x0 = size; var y0 = size; var x1 = -1; var y1 = -1
        for (y in 0 until size) for (x in 0 until size) {
            if (Color.red(px[y * size + x]) < 128) {
                if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y
            }
        }
        if (x1 < x0 || y1 < y0) return null
        val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
        val mask = BooleanArray(bw * bh)
        for (y in 0 until bh) for (x in 0 until bw) mask[y * bw + x] = Color.red(px[(y0 + y) * size + (x0 + x)]) < 128
        return featOf(mask, bw, bh)
    }

    private fun maskBitmap(mask: BooleanArray, w: Int, h: Int): Bitmap {
        val px = IntArray(w * h) { if (mask[it]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}
