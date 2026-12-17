package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import com.example.persianfontkeyboard.handwriting.GridThinning
import com.example.persianfontkeyboard.handwriting.HandwritingRender
import com.example.persianfontkeyboard.handwriting.HandwritingRepository
import com.example.persianfontkeyboard.handwriting.HandwritingSettings
import com.example.persianfontkeyboard.handwriting.HandwritingShape
import com.example.persianfontkeyboard.handwriting.ShapeMatcher
import com.example.persianfontkeyboard.handwriting.ShapeSig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

/** یک حرفِ اسکن‌شده: متنِ خوانده‌شده + تصویر (سیاه روی سفید یا عکس خام) + کادرش روی تصویر تحلیل‌شده (اختیاری). */
class ScanLetter(val text: String, val image: Bitmap, val box: Rect? = null)

/**
 * ورودی مقایسه برای یک واژه.
 * [letters]: حرف‌های اسکن‌شده به ترتیب نوشتن (برای دبیره‌هایی که حرف‌به‌حرف خوانده می‌شوند).
 * [wordImage]: تصویر کل واژه (برای لاتین و فارسی/عربی که از OCR می‌آیند)؛ اگر نبود از [letters] ساخته می‌شود.
 */
class ScanWordInput(
    val text: String,
    val script: RenderScript,
    val wordImage: Bitmap? = null,
    val letters: List<ScanLetter>? = null,
    val typeface: Typeface? = null
)

/** حرف پیشنهادی برای اصلاح خوانش: متن حرف و شباهتش با شکل اسکن‌شده. */
class Suggestion(val text: String, val score: Float)

class LetterScore(val index: Int, val text: String, val score: Float, val suggestions: List<Suggestion> = emptyList())

/**
 * نتیجهٔ مقایسه. هر امتیاز ۰..۱ است و null یعنی آن مقایسه ممکن نبود
 * (مثلاً دست‌خطی برای واژه نیست یا تصویر اسکن ندارد).
 */
class CompareResult(
    val text: String,
    val script: RenderScript,
    val auto: RenderedWord?,
    val hand: HandwritingShape?,
    val scanVsAuto: Float?,
    val scanVsHand: Float?,
    val autoVsHand: Float?,
    val letters: List<LetterScore>,
    /** شکل اسکن‌شدهٔ کل واژه (ماسک سفید روی شفاف، بریده تا کادر جوهر)؛ null = تصویر اسکن نبود. */
    val scanWordMask: Bitmap? = null,
    /** شکل اسکن‌شدهٔ هر حرف؛ هم‌ردیف با [letters]. */
    val scanLetterMasks: List<Bitmap?> = emptyList(),
    /** شکل دست‌خط شخصی (ماسک سفید روی شفاف) برای همپوشانی. */
    val handMask: Bitmap? = null
) {
    val hasHandwriting: Boolean get() = hand != null
}

/**
 * مقایسهٔ سه‌طرفهٔ شکل: «اسکن‌شده» ↔ «رندر خودکار» ↔ «دست‌خط شخصی».
 *
 * هر سه به یک ماسک جوهر تبدیل می‌شوند، اسکلت‌گیری می‌شوند و با همان معیاری سنجیده می‌شوند که برای تطبیق
 * دست‌خط با نگارش واژه‌ها به کار می‌رود ([ShapeMatcher.glyphScore]). پس مقایسه به ضخامت قلم و سبک فونت حساس نیست
 * و فقط «شکل مسیر» را می‌سنجد. این شباهت شکلی است، نه تشخیص حرف؛ عددها تقریبی‌اند.
 */
object GlyphCompare {

    private const val WW = 160
    private const val WH = 64
    private const val LW = 96
    private const val LH = 96
    private const val SAMPLES = 96
    private const val WORK = 256

    class Entry(val sig: ShapeSig, val dens: FloatArray)

    // ───────────────────────── اسکلت و امضا ─────────────────────────

    /** ماسک (با حاشیهٔ خالی) ← امضای اسکلت. null = اسکلتی نماند. */
    fun entryOfMask(mask: BooleanArray, w: Int, h: Int): Entry? {
        val m = mask.copyOf()
        for (x in 0 until w) { m[x] = false; m[(h - 1) * w + x] = false }
        for (y in 0 until h) { m[y * w] = false; m[y * w + w - 1] = false }
        GridThinning.thin(m, w, h)
        var cnt = 0
        for (x in 0 until w) for (y in 0 until h) if (m[y * w + x]) cnt++
        if (cnt < 2) return null
        val xs = FloatArray(cnt)
        val ys = FloatArray(cnt)
        var k = 0
        for (x in 0 until w) for (y in 0 until h) if (m[y * w + x]) { xs[k] = x.toFloat(); ys[k] = y.toFloat(); k++ }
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
        val bw = maxX - minX + 1f
        val bh = maxY - minY + 1f
        val s = 1f / max(bw, bh)
        val pts = FloatArray(n * 2)
        for (i in 0 until n) {
            pts[i * 2] = (sx[i] - cx) * s
            pts[i * 2 + 1] = (sy[i] - cy) * s
        }
        val sig = ShapeSig(pts, bw / bh, 1)
        return Entry(sig, ShapeMatcher.density(sig))
    }

    // ───────────────────────── پیشنهاد اصلاح خوانش ─────────────────────────

    /** حداکثر شباهتی که یک حرف می‌تواند داشته باشد تا دیگر پیشنهاد نخواهد؛ زیر این مقدار پیشنهاد ساخته می‌شود. */
    const val WEAK = 0.5f

    private val alphabetCache = HashMap<String, List<Pair<String, Entry>>>()

    /** شکل رندرشدهٔ هر حرف الفبای یک دبیره (یک‌بار ساخته و نگه داشته می‌شود). */
    private fun alphabetEntries(app: Context, script: RenderScript): List<Pair<String, Entry>> {
        val a = script.ancient ?: return emptyList()
        synchronized(alphabetCache) { alphabetCache[script.id]?.let { return it } }
        val out = ArrayList<Pair<String, Entry>>()
        val seen = HashSet<String>()
        for (e in com.example.persianfontkeyboard.ScriptConverter.alphabet(a)) {
            if (e.show != null || !seen.add(e.text)) continue
            val g = GlyphRenderEngine.renderIsolated(app, e.text, script) ?: continue
            val en = entryOfMask(GlyphRenderEngine.maskOfGlyph(g, LW, LH), LW, LH) ?: continue
            out.add(e.text to en)
        }
        synchronized(alphabetCache) { alphabetCache[script.id] = out }
        return out
    }

    /**
     * شبیه‌ترین حرف‌های الفبای دبیره به شکل اسکن‌شده؛ فقط آنهایی که از حرف فعلی بهترند.
     * فقط برای دبیره‌های باستانی (حرف‌به‌حرف خوانده می‌شوند).
     */
    fun suggest(app: Context, script: RenderScript, scanEntry: Entry, currentText: String, currentScore: Float, limit: Int = 3): List<Suggestion> {
        val list = alphabetEntries(app, script)
        return list.asSequence()
            .filter { it.first != currentText }
            .map { Suggestion(it.first, score(scanEntry, it.second)) }
            .filter { it.score > currentScore + 0.05f }
            .sortedByDescending { it.score }
            .take(limit).toList()
    }

    /** شباهت ۰..۱ دو امضا. */
    fun score(a: Entry, b: Entry): Float = ShapeMatcher.glyphScore(a.sig, a.dens, b.sig, b.dens).coerceIn(0f, 1f)

    // ───────────────────────── ماسک از منبع‌های گوناگون ─────────────────────────

    /** تصویر (سیاه روی سفید، یا عکس خام با هر قطبیت) ← ماسک جوهرِ بریده‌شده و جاسازی‌شده در [bw]×[bh]. */
    fun maskOfBitmap(src: Bitmap, bw: Int, bh: Int): BooleanArray? {
        if (src.width < 2 || src.height < 2) return null
        val m = max(src.width, src.height)
        val sc = if (m > WORK) WORK.toFloat() / m else 1f
        val w = max(1, (src.width * sc).toInt())
        val h = max(1, (src.height * sc).toInt())
        val scaled = if (sc < 1f) Bitmap.createScaledBitmap(src, w, h, true) else src
        val px = IntArray(w * h)
        scaled.getPixels(px, 0, w, 0, 0, w, h)
        if (scaled !== src) scaled.recycle()
        val gray = IntArray(px.size) {
            val c = px[it]
            // شفاف را سفید حساب می‌کنیم تا ماسک‌های آلفایی هم درست خوانده شوند
            val a = Color.alpha(c)
            val g = (Color.red(c) * 30 + Color.green(c) * 59 + Color.blue(c) * 11) / 100
            (g * a + 255 * (255 - a)) / 255
        }
        val mask = InkExtract.closeSpecks(InkExtract.mask(gray, w, h), w, h)
        val box = MaskOps.inkBox(mask, w, h) ?: return null
        return MaskOps.fit(mask, w, box, bw, bh)
    }

    /** ماسک ← تصویر «سفید روی شفاف» بریده تا کادر جوهر (برای نمایش با هر رنگ جوهر). */
    fun maskToBitmap(mask: BooleanArray, w: Int, h: Int): Bitmap? {
        val box = MaskOps.inkBox(mask, w, h, 1) ?: return null
        val px = IntArray(box.w * box.h)
        for (y in 0 until box.h) for (x in 0 until box.w) {
            if (mask[(box.y0 + y) * w + (box.x0 + x)]) px[y * box.w + x] = Color.WHITE
        }
        return Bitmap.createBitmap(px, box.w, box.h, Bitmap.Config.ARGB_8888)
    }

    /** دست‌خط شخصی (ضربه‌های برداری) ← ماسک. */
    fun maskOfHandwriting(shape: HandwritingShape, bw: Int, bh: Int): BooleanArray? {
        if (shape.isEmpty) return null
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        HandwritingRender.draw(c, shape, RectF(3f, 3f, bw - 3f, bh - 3f), Color.WHITE)
        val px = IntArray(bw * bh)
        bmp.getPixels(px, 0, bw, 0, 0, bw, bh)
        bmp.recycle()
        return BooleanArray(px.size) { (px[it] ushr 24) > 110 }
    }

    /**
     * حرف‌های اسکن‌شده را (با کادرهای خودشان) همان‌طور که روی عکس کنار هم بودند به یک تصویر واژه می‌چسباند.
     * اگر کادرها نبود حرف‌ها هم‌قد در یک ردیف می‌آیند (به ترتیب دیداری).
     */
    fun composeWord(letters: List<ScanLetter>, rtl: Boolean): Bitmap? {
        if (letters.isEmpty()) return null
        val withBox = letters.all { it.box != null && it.box.width() > 0 && it.box.height() > 0 }
        if (withBox) {
            val u = Rect(letters[0].box!!)
            for (l in letters) u.union(l.box!!)
            if (u.width() < 2 || u.height() < 2) return null
            val out = Bitmap.createBitmap(u.width(), u.height(), Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.drawColor(Color.WHITE)
            for (l in letters) {
                val b = l.box!!
                c.drawBitmap(l.image, null, Rect(b.left - u.left, b.top - u.top, b.right - u.left, b.bottom - u.top), null)
            }
            return out
        }
        val order = if (rtl) letters.reversed() else letters
        val h = 64
        var total = 0
        val widths = order.map { l -> max(2, (l.image.width * h.toFloat() / max(l.image.height, 1)).toInt()) }
        for (w in widths) total += w + 4
        val out = Bitmap.createBitmap(max(total, 2), h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        var x = 0
        for ((i, l) in order.withIndex()) {
            c.drawBitmap(l.image, null, Rect(x, 0, x + widths[i], h), null)
            x += widths[i] + 4
        }
        return out
    }

    // ───────────────────────── چرخش‌های کوچک ─────────────────────────

    private val WORD_ANGLES = floatArrayOf(0f, -6f, 6f, -12f, 12f)
    private val LETTER_ANGLES = floatArrayOf(-8f, 8f, -15f, 15f)

    class Fit(val mask: BooleanArray, val entry: Entry, val score: Float)

    /** تصویر را کمی می‌چرخاند؛ گوشه‌های خالی با رنگ لبهٔ تصویر پر می‌شوند تا جوهر کاذب نسازند. */
    private fun rotated(src: Bitmap, deg: Float): Bitmap {
        if (deg == 0f) return src
        return try {
            val rot = Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(deg) }, true)
            val out = Bitmap.createBitmap(rot.width, rot.height, Bitmap.Config.ARGB_8888)
            Canvas(out).apply { drawColor(src.getPixel(0, 0)); drawBitmap(rot, 0f, 0f, null) }
            rot.recycle()
            out
        } catch (_: Throwable) { src }
    }

    /** بهترین تطبیق با [ref] در میان زاویه‌های [angles]؛ بدون [ref] فقط اولین زاویه. null = ماسکی ساخته نشد. */
    private fun bestFit(src: Bitmap, bw: Int, bh: Int, ref: Entry?, angles: FloatArray): Fit? {
        var best: Fit? = null
        for (a in angles) {
            val b = rotated(src, a)
            val m = maskOfBitmap(b, bw, bh)
            if (b !== src) b.recycle()
            if (m == null) continue
            val e = entryOfMask(m, bw, bh) ?: continue
            val sc = if (ref != null) score(e, ref) else 0f
            if (best == null || sc > best.score) best = Fit(m, e, sc)
            if (ref == null) break
        }
        return best
    }

    // ───────────────────────── مقایسه ─────────────────────────

    /** دست‌خط شخصی کاربر برای واژه (اگر باشد و نمایش دست‌خط در برنامه خاموش نباشد). */
    suspend fun handwritingFor(ctx: Context, text: String): HandwritingShape? {
        if (!HandwritingSettings.masterEnabled(ctx)) return null
        val t = GlyphClusters.clean(text)
        if (t.isEmpty()) return null
        return try { HandwritingRepository.get(ctx.applicationContext).shapeForTerm(t) } catch (_: Throwable) { null }
    }

    suspend fun compare(ctx: Context, input: ScanWordInput): CompareResult = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        val text = GlyphClusters.clean(input.text)
        val auto = GlyphRenderEngine.render(app, text, input.script, input.typeface)
        val hand = handwritingFor(app, text)

        val autoE = auto?.let { entryOfMask(GlyphRenderEngine.maskOfWord(it, WW, WH), WW, WH) }
        val handE = hand?.let { s -> maskOfHandwriting(s, WW, WH)?.let { entryOfMask(it, WW, WH) } }

        val wordBmp = input.wordImage ?: input.letters?.let { composeWord(it, input.script.rtl) }
        // عکس‌های دستی معمولاً کج‌اند: چند زاویهٔ کم امتحان می‌شود و بهترین می‌ماند
        val wordFit = wordBmp?.let { bestFit(it, WW, WH, autoE, if (autoE != null) WORD_ANGLES else floatArrayOf(0f)) }
        val wordMask = wordFit?.mask
        val scanE = wordFit?.entry
        if (input.wordImage == null && wordBmp != null) wordBmp.recycle()

        val letters = ArrayList<LetterScore>()
        val letterMasks = ArrayList<Bitmap?>()
        val ls = input.letters
        if (ls != null) {
            for ((i, l) in ls.withIndex()) {
                val g = GlyphRenderEngine.renderIsolated(app, l.text, input.script, input.typeface) ?: continue
                val ae = entryOfMask(GlyphRenderEngine.maskOfGlyph(g, LW, LH), LW, LH) ?: continue
                var lfit = bestFit(l.image, LW, LH, ae, floatArrayOf(0f)) ?: continue
                if (lfit.score < 0.6f) bestFit(l.image, LW, LH, ae, LETTER_ANGLES)?.let { if (it.score > lfit.score) lfit = it }
                val lm = lfit.mask
                val se = lfit.entry
                val sc = lfit.score
                val sug = if (sc < ScoreCalibration.get(app).scanSuggest && input.script.isAncient) suggest(app, input.script, se, l.text, sc) else emptyList()
                letters.add(LetterScore(i, l.text, sc, sug))
                letterMasks.add(maskToBitmap(lm, LW, LH))
            }
        }

        CompareResult(
            text, input.script, auto, hand,
            if (scanE != null && autoE != null) score(scanE, autoE) else null,
            if (scanE != null && handE != null) score(scanE, handE) else null,
            if (autoE != null && handE != null) score(autoE, handE) else null,
            letters,
            wordMask?.let { maskToBitmap(it, WW, WH) },
            letterMasks,
            hand?.let { s -> maskOfHandwriting(s, WW, WH)?.let { maskToBitmap(it, WW, WH) } }
        )
    }
}
