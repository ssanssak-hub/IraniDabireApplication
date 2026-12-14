package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import android.util.LruCache
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.runSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * حدس آفلاینِ واژهٔ فارسی/عربی از روی عکس، بدون هوش مصنوعی:
 * موتور رندر «معکوس» می‌شود، یعنی شکل واژه‌های فرهنگ‌های خودِ کاربر ساخته و با شکل عکس مقایسه می‌شود
 * و نزدیک‌ترین‌ها پیشنهاد می‌شوند.
 *
 * محدودیت: فقط واژه‌هایی را می‌یابد که در فرهنگ‌های کاربر هستند، و مثل هر تطبیق شکلی ممکن است اشتباه کند؛
 * خروجی «پیشنهاد» است و کاربر باید تأیید کند.
 */
object PaOffline {

    class Candidate(val text: String, val score: Float)

    private const val W = 160
    private const val H = 64
    private val sigCache = LruCache<String, GlyphCompare.Entry>(3000)
    @Volatile private var lexicon: List<String>? = null

    /** واژه‌های فارسی/عربی فرهنگ‌ها (نگارش خود واژه، نگارش عربی، و معنی‌های فارسی تک‌واژه‌ای). */
    suspend fun lexicon(ctx: Context): List<String> {
        lexicon?.let { return it }
        val rows = runSafely { DictionaryRepository.get(ctx.applicationContext).glyphRows("") }.getOrNull().orEmpty()
        val set = LinkedHashSet<String>()
        fun add(s: String?) {
            val t = GlyphClusters.clean(s.orEmpty())
            if (t.length in 2..24 && !t.contains(' ') && GlyphClusters.looksPersianArabic(t)) set.add(t)
        }
        for (r in rows) {
            add(r.term); add(r.arabicWriting); add(r.farsi.trim().split(Regex("[\\s،,؛;]+")).firstOrNull())
            if (set.size >= 40000) break
        }
        return set.toList().also { lexicon = it }
    }

    fun invalidate() { lexicon = null; sigCache.evictAll() }

    private fun maskOfTerm(term: String, paint: Paint, b: Rect): BooleanArray {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val aw = W - 6f; val ah = H - 6f
        val s = min(aw / max(b.width(), 1), ah / max(b.height(), 1))
        c.translate(3f + (aw - b.width() * s) / 2f, 3f + (ah - b.height() * s) / 2f)
        c.scale(s, s)
        c.drawText(term, -b.left.toFloat(), -b.top.toFloat(), paint)
        val px = IntArray(W * H)
        bmp.getPixels(px, 0, W, 0, 0, W, H)
        bmp.recycle()
        return BooleanArray(px.size) { (px[it] ushr 24) > 110 }
    }

    /**
     * [wordImage] تصویر یک واژه. [budgetMs] سقف زمان جست‌وجو؛ [onProgress] درصد ۰..۱۰۰ (روی نخ پس‌زمینه).
     * خروجی از بهترین به بدترین، فقط آن‌هایی که امتیازشان از [minScore] کمتر نیست.
     */
    suspend fun recognize(
        ctx: Context, wordImage: Bitmap, typeface: android.graphics.Typeface? = null,
        budgetMs: Long = 6000L, top: Int = 5, minScore: Float = 0.30f, onProgress: ((Int) -> Unit)? = null
    ): List<Candidate> = withContext(Dispatchers.Default) {
        val q = GlyphCompare.maskOfBitmap(wordImage, W, H)?.let { GlyphCompare.entryOfMask(it, W, H) } ?: return@withContext emptyList()
        // نسبت پهنا به بلندیِ کادر جوهر (از اسکلت)
        val qAspect = q.sig.aspect
        val words = lexicon(ctx)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface ?: android.graphics.Typeface.DEFAULT
            textSize = 100f
            color = Color.WHITE
        }
        // پیش‌فیلتر ارزان با اندازهٔ متن: نسبت‌های نزدیک‌تر اول
        class Pre(val t: String, val b: Rect, val d: Float)
        val pre = ArrayList<Pre>(words.size)
        val tmp = Rect()
        for (t in words) {
            paint.getTextBounds(t, 0, t.length, tmp)
            if (tmp.width() <= 0 || tmp.height() <= 0) continue
            val a = tmp.width().toFloat() / tmp.height()
            val d = abs(ln(a / max(qAspect, 0.05f)))
            if (d < 0.45f) pre.add(Pre(t, Rect(tmp), d))
        }
        pre.sortBy { it.d }
        val start = SystemClock.elapsedRealtime()
        val best = ArrayList<Candidate>()
        val limit = min(pre.size, 1200)
        for ((i, p) in pre.take(limit).withIndex()) {
            if (SystemClock.elapsedRealtime() - start > budgetMs) break
            var e = sigCache.get(p.t)
            if (e == null) {
                e = GlyphCompare.entryOfMask(maskOfTerm(p.t, paint, p.b), W, H)
                if (e != null) sigCache.put(p.t, e)
            }
            if (e != null) {
                val sc = GlyphCompare.score(q, e)
                if (sc >= minScore) {
                    best.add(Candidate(p.t, sc))
                    best.sortByDescending { it.score }
                    while (best.size > top) best.removeAt(best.size - 1)
                }
            }
            if (onProgress != null && i % 40 == 0) onProgress(100 * i / max(limit, 1))
        }
        best
    }
}
