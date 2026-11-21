package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.util.LruCache
import com.example.persianfontkeyboard.dictionary.DictionaryRemote
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.dictionary.runSafely
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * امضای هندسی یک دست‌خط: نقطه‌های هم‌فاصله روی مسیر ضربه‌ها (مستقل از اندازه، جای نوشتن و ترتیب ضربه‌ها).
 * [pts] = x و y پشت‌سرهم، مرکز در صفر و بزرگ‌ترین ضلع = ۱.
 */
class ShapeSig(val pts: FloatArray, val aspect: Float, val strokes: Int) {
    val count: Int get() = pts.size / 2
}

/** مقایسهٔ دو «شکل برداری» دست‌خط؛ بدون وابستگی به اندروید. */
object ShapeMatcher {

    private const val SAMPLES = 64
    private const val CAP = 0.3f
    private const val DIST_WEIGHT = 14f
    private const val ASPECT_WEIGHT = 0.9f
    private const val STROKE_WEIGHT = 0.04f

    /** کمینهٔ شباهت دست‌خط‌به‌دست‌خط، به ترتیب برای حساسیت‌های «سخت‌گیر»، «متعادل» و «آسان‌گیر». */
    private val MIN_BY_SENS = floatArrayOf(0.40f, 0.30f, 0.22f)

    /** تعداد پیشنهادِ شکل-واژه (تطبیق با نگارش واژه‌ها) برای هر حساسیت. */
    private val GLYPH_TOP_BY_SENS = intArrayOf(3, 4, 6)

    fun minScore(sens: Int): Float = MIN_BY_SENS[sens.coerceIn(0, 2)]
    fun glyphTop(sens: Int): Int = GLYPH_TOP_BY_SENS[sens.coerceIn(0, 2)]

    // ضرایب تطبیق «دست‌خط ↔ نگارش چاپیِ واژه» (کالیبره‌شده با شبیه‌سازی روی فونت‌های متفاوت)
    private const val G_DIST_WEIGHT = 22f
    private const val G_ASPECT_WEIGHT = 0.5f
    private const val DENS_W = 48
    private const val DENS_H = 20
    private const val DENS_SIGMA = 0.8f

    private fun polyLen(p: FloatArray): Float {
        var s = 0f
        var i = 2
        while (i + 1 < p.size) {
            s += hypot(p[i] - p[i - 2], p[i + 1] - p[i - 1])
            i += 2
        }
        return s
    }

    /** مسیر را به [n] نقطهٔ هم‌فاصله می‌شکند؛ n=۱ یعنی فقط مرکز ضربه (نقطه‌ها و نشانه‌های کوچک). */
    private fun resample(p: FloatArray, n: Int, out: ArrayList<Float>) {
        val cnt = p.size / 2
        if (cnt == 0) return
        val len = polyLen(p)
        if (n <= 1 || cnt < 2 || len <= 1e-6f) {
            var sx = 0f
            var sy = 0f
            for (i in 0 until cnt) { sx += p[i * 2]; sy += p[i * 2 + 1] }
            out.add(sx / cnt)
            out.add(sy / cnt)
            return
        }
        val step = len / (n - 1)
        out.add(p[0]); out.add(p[1])
        var need = step
        var walked = 0f
        var added = 1
        for (i in 0 until cnt - 1) {
            var ax = p[i * 2]
            var ay = p[i * 2 + 1]
            val bx = p[(i + 1) * 2]
            val by = p[(i + 1) * 2 + 1]
            var sl = hypot(bx - ax, by - ay)
            while (walked + sl >= need - 1e-4f && added < n - 1 && sl > 0f) {
                val t = (need - walked) / sl
                ax += (bx - ax) * t
                ay += (by - ay) * t
                out.add(ax); out.add(ay)
                added++
                sl = hypot(bx - ax, by - ay)
                walked = 0f
                need = step
            }
            walked += sl
        }
        out.add(p[(cnt - 1) * 2]); out.add(p[(cnt - 1) * 2 + 1])
    }

    fun signature(s: HandwritingShape): ShapeSig? {
        if (s.isEmpty) return null
        val lens = FloatArray(s.strokes.size) { polyLen(s.strokes[it].pts) }
        val total = lens.sum()
        val raw = ArrayList<Float>(SAMPLES * 2 + 16)
        for ((i, st) in s.strokes.withIndex()) {
            val n = if (total <= 0f) 1 else max(1, (SAMPLES * lens[i] / total).roundToInt())
            resample(st.pts, n, raw)
        }
        val cnt = raw.size / 2
        if (cnt < 1) return null
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE
        var cx = 0f; var cy = 0f
        for (i in 0 until cnt) {
            val x = raw[i * 2]; val y = raw[i * 2 + 1]
            minX = min(minX, x); maxX = max(maxX, x)
            minY = min(minY, y); maxY = max(maxY, y)
            cx += x; cy += y
        }
        cx /= cnt; cy /= cnt
        val w = max(maxX - minX, 1e-3f)
        val h = max(maxY - minY, 1e-3f)
        val sc = 1f / max(w, h)
        val pts = FloatArray(cnt * 2)
        for (i in 0 until cnt) {
            pts[i * 2] = (raw[i * 2] - cx) * sc
            pts[i * 2 + 1] = (raw[i * 2 + 1] - cy) * sc
        }
        return ShapeSig(pts, w / h, s.strokes.size)
    }

    /** میانگین فاصلهٔ نزدیک‌ترین نقطه در دو جهت (Chamfer)، با سقف برای نقطه‌های پرت. */
    private fun chamfer(a: ShapeSig, b: ShapeSig): Float {
        fun one(x: ShapeSig, y: ShapeSig): Float {
            var sum = 0f
            for (i in 0 until x.count) {
                val px = x.pts[i * 2]; val py = x.pts[i * 2 + 1]
                var best = Float.MAX_VALUE
                for (j in 0 until y.count) {
                    val dx = px - y.pts[j * 2]; val dy = py - y.pts[j * 2 + 1]
                    val d2 = dx * dx + dy * dy
                    if (d2 < best) best = d2
                }
                sum += min(kotlin.math.sqrt(best), CAP)
            }
            return sum / x.count
        }
        return (one(a, b) + one(b, a)) / 2f
    }

    /** نقشهٔ تراکم تاری‌شدهٔ نقطه‌ها (بردار واحد)؛ در برابر تفاوت سبک خط مقاوم است. */
    fun density(s: ShapeSig): FloatArray {
        val g = FloatArray(DENS_W * DENS_H)
        val cells = min(DENS_W - 6f, (DENS_H - 4f) * s.aspect)
        for (i in 0 until s.count) {
            val ix = (DENS_W / 2f + s.pts[i * 2] * cells).roundToInt()
            val iy = (DENS_H / 2f + s.pts[i * 2 + 1] * cells).roundToInt()
            if (ix in 0 until DENS_W && iy in 0 until DENS_H) g[iy * DENS_W + ix] += 1f
        }
        // تاری گاوسی جداپذیر، شعاع ۳
        val k = FloatArray(7)
        var ks = 0f
        for (j in -3..3) {
            val v = exp(-(j * j) / (2f * DENS_SIGMA * DENS_SIGMA))
            k[j + 3] = v
            ks += v
        }
        for (j in k.indices) k[j] /= ks
        val tmp = FloatArray(g.size)
        for (y in 0 until DENS_H) for (x in 0 until DENS_W) {
            var s2 = 0f
            for (j in -3..3) {
                val xx = x + j
                if (xx in 0 until DENS_W) s2 += g[y * DENS_W + xx] * k[j + 3]
            }
            tmp[y * DENS_W + x] = s2
        }
        val out = FloatArray(g.size)
        for (y in 0 until DENS_H) for (x in 0 until DENS_W) {
            var s2 = 0f
            for (j in -3..3) {
                val yy = y + j
                if (yy in 0 until DENS_H) s2 += tmp[yy * DENS_W + x] * k[j + 3]
            }
            out[y * DENS_W + x] = s2
        }
        var n = 0f
        for (v in out) n += v * v
        n = kotlin.math.sqrt(n)
        if (n > 1e-9f) for (i in out.indices) out[i] /= n
        return out
    }

    /**
     * شباهت دست‌خطِ نوشته‌شده با نگارش چاپیِ یک واژه (اسکلت گلیف‌ها)؛ میانگین هندسی
     * «شباهت مسیر» (Chamfer) و «شباهت تراکم». ۰..۱
     */
    fun glyphScore(q: ShapeSig, qd: FloatArray, g: ShapeSig, gd: FloatArray): Float {
        val d = chamfer(q, g)
        val pen = abs(ln(q.aspect / g.aspect))
        val path = exp(-(G_DIST_WEIGHT * d + G_ASPECT_WEIGHT * pen))
        var dot = 0f
        for (i in qd.indices) dot += qd[i] * gd[i]
        return kotlin.math.sqrt(path * dot.coerceIn(0f, 1f))
    }

    /** شباهت ۰..۱ (۱ = یکسان). */
    fun score(a: ShapeSig, b: ShapeSig): Float {
        val d = chamfer(a, b)
        val pen = abs(ln(a.aspect / b.aspect))
        val base = exp(-(DIST_WEIGHT * d + ASPECT_WEIGHT * pen))
        return base / (1f + STROKE_WEIGHT * abs(a.strokes - b.strokes))
    }
}

/** یک پیشنهاد واژه برای دست‌خطِ نوشته‌شده. */
class HwSuggestion(
    val term: String,
    val meaning: String,
    /** ۰..۱ */
    val score: Float,
    val source: Int,
    val handwritingId: String = "",
    val shape: HandwritingShape? = null,
    val word: WordEntity? = null,
    /** شناسهٔ واژه در فرهنگ (برای پیشنهادهای شکل-واژه که هنوز رکورد کامل بارگیری نشده). */
    val wordId: String = ""
) {
    companion object {
        /** دست‌خط ذخیره‌شده روی همین گوشی (آفلاین). */
        const val SRC_OFFLINE = 0
        /** دست‌خط تأییدشدهٔ آنلاین (کش‌شده یا تازه دریافت‌شده). */
        const val SRC_ONLINE = 1
        /** واژه‌ای از فرهنگ واژگان که با متنِ تشخیص‌داده‌شده می‌خواند. */
        const val SRC_DICT = 2
        /** واژه‌ای که شکل نگارشش (در هر زبان و دبیره‌ای) به دست‌خط شباهت دارد؛ تقریبی. */
        const val SRC_GLYPH = 3
        /** «دست‌خط سریع ذخیره‌شده»؛ واژه‌هایی که پیش‌تر خودِ کاربر با دست‌خط نوشته است. */
        const val SRC_QUICK = 4
    }

    val percent: Int get() = (score * 100f).roundToInt().coerceIn(1, 99)
}

/**
 * تطبیق دست‌خطِ تازه‌نوشته با دست‌خط‌های موجود در فرهنگ‌های واژگان (آفلاین و آنلاین)
 * و پیشنهاد واژه، مثل «پیشنهاد واژه هنگام تایپ».
 */
object HandwritingMatcher {

    private const val PREFS = "handwriting_prefs"
    private const val KEY_LAST_SYNC = "match_last_sync"
    private const val SYNC_EVERY_MS = 12L * 60 * 60 * 1000
    private const val SYNC_LIMIT = 200L

    private val sigCache = LruCache<String, ShapeSig>(600)

    /** دست‌خط‌های تأییدشدهٔ آنلاین را (حداکثر هر ۱۲ ساعت) به گوشی می‌آورد تا آفلاین هم تطبیق بخورند. */
    private suspend fun syncOnline(ctx: Context, repo: HandwritingRepository) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = p.getLong(KEY_LAST_SYNC, 0L)
        if (System.currentTimeMillis() - last < SYNC_EVERY_MS) return
        val got = withTimeoutOrNull(9_000L) {
            runSafely { HandwritingRemote.approvedBatch(SYNC_LIMIT) }.getOrNull()
        } ?: return
        if (got.isNotEmpty()) runSafely { repo.cacheCloud(got) }
        p.edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply()
    }

    private suspend fun sigOf(repo: HandwritingRepository, h: HandwritingEntity): Pair<ShapeSig, HandwritingShape>? {
        val shape = repo.shapeOf(h) ?: return null
        val key = h.id + ":" + h.updatedAt
        val sig = sigCache.get(key) ?: ShapeMatcher.signature(shape)?.also { sigCache.put(key, it) } ?: return null
        return sig to shape
    }

    /**
     * [shape] دست‌خط نوشته‌شده؛ [recognized] متن‌های تشخیص‌داده‌شده (ML Kit، می‌تواند خالی باشد).
     * اگر [online] درست باشد دست‌خط‌ها و واژه‌های تأییدشدهٔ آنلاین هم به کار گرفته می‌شوند (با مهلت کوتاه؛ قطعی اینترنت مشکلی نمی‌سازد).
     */
    suspend fun match(
        ctx: Context,
        shape: HandwritingShape,
        recognized: List<String>,
        online: Boolean,
        limit: Int = 6,
        /** دبیرهٔ انتخاب‌شده در کادر نوشتن؛ خالی = همهٔ زبان‌ها و دبیره‌ها. */
        scriptFilter: String = "",
        /** دست‌خط‌های سریعِ همین نوشتن (تا به‌عنوان پیشنهاد به خودش برنگردد). */
        excludeIds: Set<String> = emptySet()
    ): List<HwSuggestion> = withContext(Dispatchers.Default) {
        val app = ctx.applicationContext
        val repo = HandwritingRepository.get(app)
        val dict = DictionaryRepository.get(app)
        val query = ShapeMatcher.signature(shape) ?: return@withContext emptyList()
        val cands = recognized.map { it.trim() }.filter { it.isNotEmpty() }.take(3)
        val candKeys = cands.map { WordForms.termKey(it) }.filter { it.isNotEmpty() }.toSet()

        if (online) {
            syncOnline(app, repo)
            // برای متن‌های تشخیص‌داده‌شده، دست‌خط‌های تأییدشدهٔ همان واژه هم گرفته می‌شود (حتی اگر در دستهٔ همگام‌سازی نبودند)
            for (k in candKeys) {
                val got = withTimeoutOrNull(5_000L) {
                    runSafely { HandwritingRemote.approvedFor(k, 3) }.getOrNull()
                }
                if (!got.isNullOrEmpty()) runSafely { repo.cacheCloud(got) }
            }
        }

        // ۱) تطبیق شکل با همهٔ دست‌خط‌های ذخیره‌شده (خودِ کاربر + کش آنلاین)
        val best = LinkedHashMap<String, HwSuggestion>()
        val sens = HandwritingSettings.padSensitivity(app)
        val minScore = ShapeMatcher.minScore(sens)
        val offQuick = HandwritingQuickPrefs.disabledIds(app)
        for (h in repo.all()) {
            if (h.id in excludeIds) continue
            if (h.origin == HwOrigin.QUICK && h.id in offQuick) continue
            if (scriptFilter.isNotEmpty() && h.script.isNotEmpty() && h.script != scriptFilter) continue
            val (sig, hs) = sigOf(repo, h) ?: continue
            var sc = ShapeMatcher.score(query, sig)
            val textHit = h.termKey in candKeys
            if (textHit) sc = max(sc + 0.25f, 0.45f).coerceAtMost(0.99f)
            if (sc < minScore) continue
            val key = h.termKey
            val old = best[key]
            if (old != null && old.score >= sc) continue
            val src = when (h.origin) {
                HwOrigin.CLOUD -> HwSuggestion.SRC_ONLINE
                HwOrigin.QUICK -> HwSuggestion.SRC_QUICK
                else -> HwSuggestion.SRC_OFFLINE
            }
            best[key] = HwSuggestion(h.term, h.farsi, sc.coerceAtMost(0.99f), src, h.id, hs, null)
        }

        // ۲) واژه‌های فرهنگ که با متن تشخیص‌داده‌شده می‌خوانند (آفلاین + آنلاین)
        for ((rank, c) in cands.withIndex()) {
            val local = runSafely { dict.suggestWords(c, 4) }.getOrNull().orEmpty()
            val remote = if (online && rank == 0) {
                withTimeoutOrNull(5_000L) {
                    runSafely { DictionaryRemote.searchApproved(c, 6) }.getOrNull()
                }.orEmpty().also { if (it.isNotEmpty()) runSafely { dict.cacheRemote(it) } }
            } else emptyList()
            for (w in (local + remote).distinctBy { it.id }) {
                if (scriptFilter.isNotEmpty() && w.script.isNotEmpty() && w.script != scriptFilter) continue
                val k = w.termKey.ifBlank { WordForms.termKey(w.term) }
                val exact = k == WordForms.termKey(c)
                val sc = (if (exact) 0.6f else 0.4f) - rank * 0.05f
                val old = best[k]
                if (old != null) {
                    // همان واژه با دست‌خط هم پیدا شده؛ فقط واژهٔ فرهنگ به آن وصل می‌شود
                    best[k] = HwSuggestion(old.term, old.meaning.ifBlank { w.farsi }, old.score, old.source, old.handwritingId, old.shape, w)
                } else {
                    best[k] = HwSuggestion(w.term, w.farsi.ifBlank { w.phonetic }, sc, HwSuggestion.SRC_DICT, "", null, w)
                }
            }
        }

        // ۳) تطبیق شکل با «نگارش» همهٔ واژه‌های فرهنگ (هر زبان و هر دبیره): گلیف‌ها با فونت درست رندر و با دست‌خط مقایسه می‌شوند.
        //    برای دبیره‌هایی که تشخیص متن ندارند (باستانی و ...) همین مسیر کار می‌کند و به دست‌خط ذخیره‌شده نیازی نیست.
        if (HandwritingSettings.padGlyph(app)) {
            val rows = runSafely { dict.glyphRows(scriptFilter) }.getOrNull().orEmpty()
            val hits = runSafely { GlyphMatcher.rank(app, query, rows, ShapeMatcher.glyphTop(sens)) }.getOrNull().orEmpty()
            for (g in hits) {
                val k = WordForms.termKey(g.row.term)
                if (best.containsKey(k)) continue
                // نگارش چاپی از دست‌خط واقعی کم‌اعتمادتر است؛ امتیاز کمی کاسته می‌شود
                val sc = (g.score * 0.9f).coerceAtMost(0.9f)
                if (sc < minScore) continue
                best[k] = HwSuggestion(g.row.term, g.row.farsi, sc, HwSuggestion.SRC_GLYPH, "", null, null, g.row.id)
            }
        }

        // معنی و واژهٔ فرهنگ برای نتیجه‌های برتر (اگر هنوز نداشتند)
        val top = best.values.sortedByDescending { it.score }.take(limit)
        top.map { s ->
            if (s.word != null && s.meaning.isNotBlank()) s
            else {
                val w = s.word
                    ?: (if (s.wordId.isNotEmpty()) runSafely { dict.word(s.wordId) }.getOrNull() else null)
                    ?: runSafely { dict.bestMatchForTerm(s.term, "") }.getOrNull()
                HwSuggestion(s.term, s.meaning.ifBlank { w?.farsi.orEmpty() }, s.score, s.source, s.handwritingId, s.shape, w, s.wordId)
            }
        }
    }
}
