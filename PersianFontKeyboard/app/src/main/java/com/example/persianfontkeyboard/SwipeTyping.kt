package com.example.persianfontkeyboard

import android.content.Context
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max

/**
 * واژگان تایپ کشیدنی: همهٔ واژه‌های فرهنگ‌های برنامه (واژه، نگارش دبیرهٔ ایرانی، آوانگاری و معنی)
 * که در حافظه نگه داشته و بر اساس نخستین نویسه گروه‌بندی می‌شوند. فقط واژه‌هایی که همهٔ نویسه‌هایشان
 * روی کیبورد فعلی هست پیشنهاد می‌شوند. با تغییر فرهنگ‌ها خودکار دوباره خوانده می‌شود.
 */
object SwipeLexicon {

    @Volatile private var byFirst: Map<Int, List<String>> = emptyMap()
    @Volatile private var quickFirst: Map<Int, List<String>> = emptyMap()
    @Volatile private var signature = ""
    @Volatile private var loading = false

    fun isReady(): Boolean = byFirst.isNotEmpty() || quickFirst.isNotEmpty()

    /** واژه‌های شروع‌شده با [first] از منبع انتخاب‌شده ([GlideSettings.SRC_DICT] / QUICK / ALL). */
    fun words(first: Int, source: String = GlideSettings.SRC_ALL): List<String> = when (source) {
        GlideSettings.SRC_DICT -> byFirst[first].orEmpty()
        GlideSettings.SRC_QUICK -> quickFirst[first].orEmpty()
        GlideSettings.SRC_FREE -> emptyList()
        else -> byFirst[first].orEmpty() + quickFirst[first].orEmpty()
    }

    /** مثل [words] ولی بدون ساختن فهرست تازه (دو فهرست به‌ترتیب پیموده می‌شوند). */
    fun wordLists(first: Int, source: String): List<List<String>> = when (source) {
        GlideSettings.SRC_DICT -> listOf(byFirst[first].orEmpty())
        GlideSettings.SRC_QUICK -> listOf(quickFirst[first].orEmpty())
        GlideSettings.SRC_FREE -> emptyList()
        else -> listOf(byFirst[first].orEmpty(), quickFirst[first].orEmpty())
    }

    /** واژهٔ سریع تازه را بی‌درنگ به حافظه اضافه می‌کند (بدون بارگذاری دوباره). */
    @Synchronized
    fun addQuick(term: String) {
        if (term.isBlank()) return
        val first = term.codePointAt(0)
        val m = HashMap(quickFirst)
        m[first] = m[first].orEmpty() + term
        quickFirst = m
    }

    private const val CONTROLS = "\u202A\u202B\u202C\u202D\u202E\u200E\u200F\u200C\u200D"
    private val SPLIT = Regex("[\\s،,;؛/()\\[\\]:.!?؟\"'«»]+")

    private fun addTokens(raw: String?, seen: HashSet<String>, groups: HashMap<Int, ArrayList<String>>) {
        if (raw.isNullOrBlank()) return
        val cleaned = raw.filter { CONTROLS.indexOf(it) < 0 }
        for (tok in cleaned.split(SPLIT)) {
            if (tok.isEmpty()) continue
            val n = tok.codePointCount(0, tok.length)
            if (n < 2 || n > 25) continue
            if (seen.size > 250_000) return
            if (seen.add(tok)) groups.getOrPut(tok.codePointAt(0)) { ArrayList() }.add(tok)
            val lower = tok.lowercase()
            if (lower != tok && seen.add(lower)) groups.getOrPut(lower.codePointAt(0)) { ArrayList() }.add(lower)
        }
    }

    /**
     * در پس‌زمینه می‌خواند. واژگان سریع هر بار تازه خوانده می‌شود (کوچک است)؛
     * واژگان دیکشنری‌ها فقط اگر چیزی عوض شده باشد (یا [force]).
     */
    fun ensureLoaded(ctx: Context, force: Boolean = false) {
        if (loading) return
        loading = true
        val app = ctx.applicationContext
        Thread {
            try {
                val db = DictionaryDatabase.get(app).openHelper.readableDatabase
                try {
                    val seenQ = HashSet<String>()
                    val groupsQ = HashMap<Int, ArrayList<String>>()
                    db.query("SELECT term FROM quick_words").use { c ->
                        while (c.moveToNext()) addTokens(c.getString(0), seenQ, groupsQ)
                    }
                    quickFirst = groupsQ
                } catch (_: Throwable) {
                    // جدول هنوز ساخته نشده؛ واژگان سریع خالی می‌ماند
                }
                var sig = ""
                db.query("SELECT COUNT(*) || ':' || IFNULL(SUM(updatedAt), 0) FROM words").use { c ->
                    if (c.moveToFirst()) sig = c.getString(0).orEmpty()
                }
                if (!force && sig == signature && byFirst.isNotEmpty()) return@Thread
                val seen = HashSet<String>()
                val groups = HashMap<Int, ArrayList<String>>()
                db.query("SELECT term, iranianWriting, phonetic, farsi, english FROM words").use { c ->
                    while (c.moveToNext()) {
                        for (i in 0..4) addTokens(c.getString(i), seen, groups)
                    }
                }
                byFirst = groups
                signature = sig
            } catch (_: Throwable) {
                // اگر خواندن نشد، تایپ کشیدنی فقط بی‌صدا کار نمی‌کند
            } finally {
                loading = false
            }
        }.start()
    }
}

/**
 * تطبیق مسیر انگشت با واژه‌ها. مسیر آرمانی هر واژه از مرکز کلیدهای نویسه‌هایش می‌گذرد؛
 * شکل مسیر کاربر با آن مقایسه می‌شود (روش شبیه SHARK2)، نه فقط ترتیب کلیدهای لمس‌شده.
 */
object SwipeEngine {

    private const val N = 40

    class Key(val text: String, val cx: Float, val cy: Float)

    /** [xs]/[ys] مسیر انگشت؛ [keys] نگاشت نویسه ← مرکز کلید؛ [keyW]/[keyH] اندازهٔ کلید. بهترین واژه‌ها اول. */
    fun match(
        xs: FloatArray, ys: FloatArray, count: Int, keys: Map<String, Key>, keyW: Float, keyH: Float,
        limit: Int = 5, source: String = GlideSettings.SRC_ALL
    ): List<String> {
        if (count < 3 || keys.isEmpty()) return emptyList()
        val unit = (keyW + keyH) / 2f
        val user = resample(xs, ys, count, N) ?: return emptyList()
        val userLen = pathLength(xs, ys, count)
        if (userLen < unit * 1.2f) return emptyList()
        val dense = resample(xs, ys, count, N * 2) ?: user

        val sx = xs[0]
        val sy = ys[0]
        val ex = xs[count - 1]
        val ey = ys[count - 1]
        val radius = unit * 1.7f

        // نویسه‌های کلیدی که نزدیک آغاز مسیرند
        val starts = ArrayList<Int>()
        for (k in keys.values) {
            if (hypot(k.cx - sx, k.cy - sy) <= radius) starts.add(k.text.codePointAt(0))
        }
        if (starts.isEmpty()) return emptyList()

        val scored = ArrayList<Pair<Float, String>>()
        var examined = 0
        // کلیدها بر پایهٔ کدپوینت، تا برای هر حرفِ هر واژه رشتهٔ تازه ساخته نشود
        val byCodePoint = HashMap<Int, Key>(keys.size * 2)
        for ((text, key) in keys) {
            if (text.isNotEmpty() && text.codePointCount(0, text.length) == 1) byCodePoint[text.codePointAt(0)] = key
        }
        for (first in starts.distinct()) {
            words@ for (list in SwipeLexicon.wordLists(first, source)) {
                for (w in list) {
                    if (examined++ > 12_000) break@words
                    val score = scoreWord(w, byCodePoint, user, dense, userLen, ex, ey, radius, unit) ?: continue
                    scored.add(score to w)
                }
            }
        }
        scored.sortBy { it.first }
        return scored.asSequence().filter { it.first < 1.7f }.map { it.second }.distinct().take(limit).toList()
    }

    /**
     * حالت آزاد: نویسه‌های کلیدهایی که مسیر انگشت از رویشان گذشته، به ترتیب (بدون تطبیق با واژگان).
     * کلیدی که فقط لب‌به‌لب رد شده (کمتر از دو نمونه) نادیده گرفته می‌شود، به‌جز کلید اول و آخر.
     */
    fun freeText(xs: FloatArray, ys: FloatArray, count: Int, keys: Map<String, Key>, keyW: Float, keyH: Float): String {
        if (count < 2 || keys.isEmpty() || keyW <= 0f || keyH <= 0f) return ""
        val step = (keyW + keyH) / 2f * 0.25f
        val names = ArrayList<String>()
        val runs = ArrayList<Int>()
        fun visit(x: Float, y: Float) {
            var best: Key? = null
            var bestD = Float.MAX_VALUE
            for (k in keys.values) {
                val dx = abs(x - k.cx)
                val dy = abs(y - k.cy)
                if (dx <= keyW * 0.5f && dy <= keyH * 0.5f) {
                    val d = hypot(dx, dy)
                    if (d < bestD) { bestD = d; best = k }
                }
            }
            val k = best ?: return
            if (names.isNotEmpty() && names.last() == k.text) runs[runs.size - 1] = runs.last() + 1
            else { names.add(k.text); runs.add(1) }
        }
        visit(xs[0], ys[0])
        for (i in 1 until count) {
            val len = hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            val parts = max(1, (len / step).toInt())
            for (p in 1..parts) {
                val t = p.toFloat() / parts
                visit(xs[i - 1] + (xs[i] - xs[i - 1]) * t, ys[i - 1] + (ys[i] - ys[i - 1]) * t)
            }
        }
        val sb = StringBuilder()
        var prev = ""
        for (i in names.indices) {
            val edge = i == 0 || i == names.size - 1
            if (runs[i] < 2 && !edge) continue
            if (names[i] == prev) continue
            sb.append(names[i])
            prev = names[i]
        }
        return sb.toString()
    }

    private fun scoreWord(
        w: String, keys: Map<Int, Key>, user: FloatArray, dense: FloatArray,
        userLen: Float, ex: Float, ey: Float, radius: Float, unit: Float
    ): Float? {
        if (w.isEmpty()) return null
        // بیشتر واژه‌ها با همین بررسی سریعِ حرف آخر کنار می‌روند
        val last = keys[w.codePointBefore(w.length)] ?: return null
        if (hypot(last.cx - ex, last.cy - ey) > radius) return null

        val cx = FloatArray(w.length)
        val cy = FloatArray(w.length)
        var n = 0
        var prev = -1
        var i = 0
        while (i < w.length) {
            val cp = w.codePointAt(i)
            i += Character.charCount(cp)
            val k = keys[cp] ?: return null
            if (cp == prev) continue
            prev = cp
            cx[n] = k.cx
            cy[n] = k.cy
            n++
        }
        if (n < 2) return null

        val px = cx.copyOf(n)
        val py = cy.copyOf(n)
        val idealLen = pathLength(px, py, px.size)
        if (idealLen <= 0f) return null
        val ratio = userLen / idealLen
        if (ratio < 0.45f || ratio > 2.4f) return null
        val ideal = resample(px, py, px.size, N) ?: return null

        var sum = 0f
        for (i in 0 until N) {
            sum += hypot(user[i * 2] - ideal[i * 2], user[i * 2 + 1] - ideal[i * 2 + 1])
        }
        val shape = sum / N / unit

        // نویسه‌هایی که مسیر از نزدیکشان نگذشته
        var misses = 0
        for (i in px.indices) {
            var best = Float.MAX_VALUE
            for (j in 0 until dense.size / 2) {
                val d = hypot(dense[j * 2] - px[i], dense[j * 2 + 1] - py[i])
                if (d < best) best = d
            }
            if (best > unit * 0.95f) misses++
        }
        if (misses > max(1, px.size / 3)) return null
        return shape + misses * 0.45f + abs(ln(ratio)) * 0.25f
    }

    private fun pathLength(xs: FloatArray, ys: FloatArray, n: Int): Float {
        var l = 0f
        for (i in 1 until n) l += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        return l
    }

    /** مسیر را به n نقطهٔ هم‌فاصله (به‌اندازهٔ طول کمان) تبدیل می‌کند؛ خروجی x,y پشت‌سرهم. */
    private fun resample(xs: FloatArray, ys: FloatArray, count: Int, n: Int): FloatArray? {
        val total = pathLength(xs, ys, count)
        if (total <= 0f || count < 2) return null
        val out = FloatArray(n * 2)
        val step = total / (n - 1)
        var seg = 1
        var acc = 0f
        var prevD = 0f
        for (i in 0 until n) {
            val target = i * step
            while (seg < count - 1 && acc + hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1]) < target) {
                acc += hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1])
                seg++
            }
            val segLen = hypot(xs[seg] - xs[seg - 1], ys[seg] - ys[seg - 1])
            val t = if (segLen <= 0f) 0f else ((target - acc) / segLen).coerceIn(0f, 1f)
            out[i * 2] = xs[seg - 1] + (xs[seg] - xs[seg - 1]) * t
            out[i * 2 + 1] = ys[seg - 1] + (ys[seg] - ys[seg - 1]) * t
            prevD = target
        }
        return out
    }
}
