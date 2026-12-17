package com.example.persianfontkeyboard.glyphrender

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.os.SystemClock
import com.example.persianfontkeyboard.dictionary.WordEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * تطبیق «شکلی» عکس اسکن‌شده با واژه‌های فرهنگ‌های آفلاین (مکمل تطبیق متنی):
 * اگر خواندن نشانه‌ها کمی اشتباه باشد، شکل واژه‌های فرهنگ ساخته و با شکل اسکن مقایسه می‌شود.
 *  • شکل اسکن در چند زاویهٔ کم هم سنجیده می‌شود (عکس‌های دستی کج‌اند).
 *  • امضای شکل واژه‌ها روی دیسک کش می‌شود ([ShapeSigCache]).
 *  • انتخاب‌های پیشین کاربر ([ShapeWordMemory]) بالاتر می‌آیند.
 * خروجی «پیشنهاد» است و تقریبی.
 */
object ShapeDictMatch {

    class Hit(val word: WordEntity, val score: Float, val remembered: Boolean = false)
    class MatchResult(val hits: List<Hit>, val query: GlyphCompare.Entry?)

    private const val W = 160
    private const val H = 64
    private val ANGLES = floatArrayOf(0f, -7f, 7f)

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

    suspend fun match(
        ctx: Context, script: RenderScript, words: List<WordEntity>, letters: List<ScanLetter>,
        skipIds: Set<String> = emptySet(), budgetMs: Long = 2500L, top: Int = 4, minScore: Float = 0.40f
    ): MatchResult = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        val bmp = GlyphCompare.composeWord(letters, script.rtl) ?: return@withContext MatchResult(emptyList(), null)
        val qs = ArrayList<GlyphCompare.Entry>()
        for (a in ANGLES) {
            val b = rotated(bmp, a)
            GlyphCompare.maskOfBitmap(b, W, H)?.let { m -> GlyphCompare.entryOfMask(m, W, H)?.let { qs.add(it) } }
            if (b !== bmp) b.recycle()
        }
        bmp.recycle()
        if (qs.isEmpty()) return@withContext MatchResult(emptyList(), null)
        val q0 = qs[0]
        fun scoreOf(e: GlyphCompare.Entry): Float {
            var s = 0f
            for (q in qs) s = max(s, GlyphCompare.score(q, e))
            return s
        }

        val byId = HashMap<String, WordEntity>()
        for (w in words) byId[w.id] = w
        val best = ArrayList<Hit>()
        // ۱) انتخاب‌های پیشین کاربر
        for ((smp, sc) in ShapeWordMemory.recall(app, script.id, q0)) {
            val w = byId[smp.wordId] ?: continue
            if (w.id in skipIds) continue
            best.add(Hit(w, min(0.99f, sc + 0.08f + 0.01f * min(smp.count, 5)), true))
        }
        // ۲) فرهنگ آفلاین (با کش دیسکی)
        val start = SystemClock.elapsedRealtime()
        var n = 0
        var added = 0
        for (w in words) {
            if (w.id in skipIds || best.any { it.word.id == w.id }) continue
            if (SystemClock.elapsedRealtime() - start > budgetMs || ++n > 8000) break
            val text = GlyphClusters.clean(w.term.ifBlank { w.iranianWriting })
            if (text.isEmpty() || text.length > 24) continue
            var e = ShapeSigCache.get(app, script.id, text)
            if (e == null) {
                val rw = GlyphRenderEngine.render(app, text, script) ?: continue
                e = GlyphCompare.entryOfMask(GlyphRenderEngine.maskOfWord(rw, W, H), W, H) ?: continue
                ShapeSigCache.put(app, script.id, text, e)
                added++
            }
            if (abs(ln(e.sig.aspect / q0.sig.aspect)) > 0.9f) continue
            val sc = scoreOf(e)
            if (sc >= minScore) {
                best.add(Hit(w, sc))
                best.sortByDescending { it.score }
                while (best.size > top) best.removeAt(best.size - 1)
            }
        }
        if (added > 0) ShapeSigCache.flush(app)
        best.sortByDescending { it.score }
        MatchResult(best.take(top), q0)
    }
}
