package com.example.persianfontkeyboard.handwriting

/** تصمیم‌های «نوشتن روی صفحه»، جدا از اندروید تا آزمون‌پذیر باشند. */
object ScreenInkLogic {

    const val MODE_ASK = 0
    const val MODE_AUTO_IF_SURE = 1
    const val MODE_ALWAYS_BEST = 2

    /**
     * واژه‌ای که باید خودکار نوشته شود؛ null یعنی نامزدها برای انتخاب نشان داده شوند.
     * [texts] متن‌های تشخیص‌داده‌شده و [matches] نتیجه‌های تطبیق شکل (واژه و امتیاز ۰..۱)، بهترین اول.
     * در «همیشه بهترین»، تطبیق ضعیف‌تر از حد [minAutoPct] جای متنِ تشخیص‌داده‌شده را نمی‌گیرد.
     */
    fun pick(mode: Int, minAutoPct: Int, texts: List<String>, matches: List<Pair<String, Float>>): String? {
        val best = matches.firstOrNull { it.first.isNotBlank() }
        val sure = best != null && best.second * 100f >= minAutoPct
        return when (mode) {
            MODE_AUTO_IF_SURE -> if (sure) best?.first else null
            MODE_ALWAYS_BEST -> if (sure) best?.first else texts.firstOrNull { it.isNotBlank() } ?: best?.first
            else -> null
        }
    }

    fun candidates(texts: List<String>, matches: List<Pair<String, Float>>, limit: Int = 6): List<String> =
        (texts.take(3) + matches.map { it.first }).map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(limit)

    /** آیا پیش از واژهٔ تازه (در جای [cursor]) فاصله لازم است؟ */
    fun needsSpace(text: CharSequence, cursor: Int): Boolean {
        if (cursor <= 0 || cursor > text.length) return false
        val c = text[cursor - 1]
        return !c.isWhitespace() && c != '(' && c != '-' && c != '«'
    }

    /** برای برگرداندن یک درج: بازهٔ [start] تا [end] متنِ پس از درج با [text] عوض شود. */
    class Restore(val start: Int, val end: Int, val text: String)

    fun restore(before: String, after: String): Restore {
        val max = minOf(before.length, after.length)
        var p = 0
        while (p < max && before[p] == after[p]) p++
        var s = 0
        while (s < max - p && before[before.length - 1 - s] == after[after.length - 1 - s]) s++
        return Restore(p, after.length - s, before.substring(p, before.length - s))
    }
}

/** ژستِ خط‌خطی، حذف واژه و شکلِ دست‌خط برای «یادگیری از انتخاب کاربر». */
object ScreenInkGestures {

    private const val SAMPLES = 16
    const val SAME_SHAPE = 0.10f

    /**
     * خط‌خطیِ رفت‌وبرگشتیِ افقی: دست‌کم چهار بار تغییر جهت و پهن‌تر از بلندی.
     * دندانه‌های حروف (مثل «س») افقی برنمی‌گردند و خط‌خطی حساب نمی‌شوند.
     * [xy] = x0,y0,x1,y1,…
     */
    fun isScribble(xy: FloatArray, minWidth: Float): Boolean {
        if (xy.size < 10) return false
        var minX = xy[0]
        var maxX = xy[0]
        var minY = xy[1]
        var maxY = xy[1]
        var i = 2
        while (i + 1 < xy.size) {
            minX = minOf(minX, xy[i]); maxX = maxOf(maxX, xy[i])
            minY = minOf(minY, xy[i + 1]); maxY = maxOf(maxY, xy[i + 1])
            i += 2
        }
        val w = maxX - minX
        if (w < minWidth || maxY - minY > w * 0.7f) return false
        val back = w * 0.35f
        var dir = 0
        var extreme = xy[0]
        var turns = 0
        i = 2
        while (i + 1 < xy.size) {
            val x = xy[i]
            when {
                dir == 0 -> if (kotlin.math.abs(x - extreme) >= back) { dir = if (x > extreme) 1 else -1; extreme = x }
                (x - extreme) * dir > 0 -> extreme = x
                kotlin.math.abs(x - extreme) >= back -> { dir = -dir; extreme = x; turns++ }
            }
            i += 2
        }
        return turns >= 4
    }

    /** آغاز واژهٔ پیش از مکان‌نما (فاصله‌های دنباله هم جزو آن حذف می‌شوند). */
    fun wordStart(text: CharSequence, cursor: Int): Int {
        var i = cursor.coerceIn(0, text.length)
        while (i > 0 && text[i - 1].isWhitespace()) i--
        while (i > 0 && !text[i - 1].isWhitespace()) i--
        return i
    }

    /** هر خط به ۱۶ نقطه، نسبت به کادر کل نوشته و با حفظ تناسب. */
    fun feature(strokes: List<FloatArray>): List<FloatArray> {
        val used = strokes.filter { it.size >= 2 }
        if (used.isEmpty()) return emptyList()
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (s in used) for (i in 0 until s.size / 2) {
            minX = minOf(minX, s[i * 2]); maxX = maxOf(maxX, s[i * 2])
            minY = minOf(minY, s[i * 2 + 1]); maxY = maxOf(maxY, s[i * 2 + 1])
        }
        val scale = maxOf(maxX - minX, maxY - minY, 1f)
        return used.map { s ->
            val n = s.size / 2
            val len = FloatArray(n)
            for (i in 1 until n) len[i] = len[i - 1] + kotlin.math.hypot(s[i * 2] - s[i * 2 - 2], s[i * 2 + 1] - s[i * 2 - 1])
            val out = FloatArray(SAMPLES * 2)
            var j = 0
            for (k in 0 until SAMPLES) {
                val at = len[n - 1] * k / (SAMPLES - 1)
                while (j < n - 2 && len[j + 1] < at) j++
                val next = minOf(j + 1, n - 1)
                val seg = len[next] - len[j]
                val f = if (seg > 0f) ((at - len[j]) / seg).coerceIn(0f, 1f) else 0f
                out[k * 2] = (s[j * 2] + (s[next * 2] - s[j * 2]) * f - minX) / scale
                out[k * 2 + 1] = (s[j * 2 + 1] + (s[next * 2 + 1] - s[j * 2 + 1]) * f - minY) / scale
            }
            out
        }
    }

    /** فاصلهٔ دو شکل؛ تعداد خط‌ها (مثلاً شمار نقطه‌ها) باید برابر باشد. سخت‌گیر: بدترین خط ملاک است. */
    fun distance(a: List<FloatArray>, b: List<FloatArray>): Float {
        if (a.size != b.size || a.isEmpty()) return Float.MAX_VALUE
        var worst = 0f
        for (i in a.indices) {
            var sum = 0f
            for (k in 0 until SAMPLES) sum += kotlin.math.hypot(a[i][k * 2] - b[i][k * 2], a[i][k * 2 + 1] - b[i][k * 2 + 1])
            worst = maxOf(worst, sum / SAMPLES)
        }
        return worst
    }
}

/** ژست‌های ویرایش، جدا کردن واژه‌های پشت‌سرهم و پیش‌بینی واژهٔ بعد. */
object ScreenInkEditing {

    /** کادر [l, t, r, b] تازه آن‌قدر از نوشتهٔ قبلی دور است که واژهٔ دیگری باشد؟ */
    fun isSeparate(old: FloatArray, new: FloatArray, gapX: Float, gapY: Float): Boolean =
        maxOf(new[0] - old[2], old[0] - new[2]) > gapX || maxOf(new[1] - old[3], old[1] - new[3]) > gapY

    private fun bounds(xy: FloatArray): FloatArray {
        val b = floatArrayOf(xy[0], xy[1], xy[0], xy[1])
        for (i in 0 until xy.size / 2) {
            b[0] = minOf(b[0], xy[i * 2]); b[1] = minOf(b[1], xy[i * 2 + 1])
            b[2] = maxOf(b[2], xy[i * 2]); b[3] = maxOf(b[3], xy[i * 2 + 1])
        }
        return b
    }

    private fun length(xy: FloatArray, from: Int, to: Int): Float {
        var sum = 0f
        for (i in from + 1..to) sum += kotlin.math.hypot(xy[i * 2] - xy[i * 2 - 2], xy[i * 2 + 1] - xy[i * 2 - 1])
        return sum
    }

    /** دایره یا بیضیِ بسته (برای انتخاب واژه): دو سرِ نزدیک و یک دور کامل چرخش. */
    fun isCircle(xy: FloatArray, minWidth: Float): Boolean {
        val n = xy.size / 2
        if (n < 8) return false
        val b = bounds(xy)
        val w = b[2] - b[0]
        val h = b[3] - b[1]
        if (w < minWidth || h < minWidth * 0.3f || w / h < 0.6f || w / h > 6f) return false
        if (kotlin.math.hypot(xy[0] - xy[n * 2 - 2], xy[1] - xy[n * 2 - 1]) > maxOf(w, h) * 0.25f) return false
        // مجموع زاویهٔ چرخش، با گام‌های درشت تا لرزش دست حساب نشود
        val step = length(xy, 0, n - 1) / 24f
        var lastX = xy[0]
        var lastY = xy[1]
        var angle = Double.NaN
        var total = 0.0
        for (i in 1 until n) {
            val dx = xy[i * 2] - lastX
            val dy = xy[i * 2 + 1] - lastY
            if (kotlin.math.hypot(dx, dy) < step) continue
            val a = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
            if (!angle.isNaN()) {
                var diff = a - angle
                while (diff > Math.PI) diff -= 2 * Math.PI
                while (diff < -Math.PI) diff += 2 * Math.PI
                total += diff
            }
            angle = a
            lastX = xy[i * 2]
            lastY = xy[i * 2 + 1]
        }
        val turned = kotlin.math.abs(total)
        return turned > Math.PI * 1.55 && turned < Math.PI * 2.6
    }

    /** ژست «خط بعد» (↵): راست پایین، سپس گوشهٔ تیز و راست به چپ. */
    fun isReturn(xy: FloatArray, min: Float): Boolean {
        val n = xy.size / 2
        if (n < 3) return false
        val sx = xy[0]
        val sy = xy[1]
        val ex = xy[n * 2 - 2]
        val ey = xy[n * 2 - 1]
        // گوشه: دورترین نقطه از خطِ آغاز تا پایان
        var corner = 0
        var far = 0f
        for (i in 1 until n - 1) {
            val d = kotlin.math.abs((ex - sx) * (sy - xy[i * 2 + 1]) - (sx - xy[i * 2]) * (ey - sy))
            if (d > far) { far = d; corner = i }
        }
        if (corner == 0) return false
        val cx = xy[corner * 2]
        val cy = xy[corner * 2 + 1]
        val down = cy - sy
        val left = cx - ex
        if (down < min || left < maxOf(min, down * 1.1f)) return false
        if (kotlin.math.abs(cx - sx) > down * 0.3f || kotlin.math.abs(ey - cy) > left * 0.25f) return false
        return length(xy, 0, n - 1) < (kotlin.math.hypot(cx - sx, down) + kotlin.math.hypot(left, ey - cy)) * 1.12f
    }

    private fun clean(word: String): String = word.trim { !it.isLetterOrDigit() }

    fun lastWord(text: CharSequence): String? =
        text.toString().split(Regex("\\s+")).lastOrNull { it.isNotBlank() }?.let { clean(it) }?.takeIf { it.isNotEmpty() }

    /** واژه‌های محتمل بعد از [previous]: از آموخته‌ها و جفت‌واژه‌های متن فعلی. */
    fun predict(learned: Map<String, Int>, previous: String, text: CharSequence, limit: Int = 5): List<String> {
        val count = HashMap<String, Int>()
        for ((w, n) in learned) if (n > 0) count[w] = n * 2
        val words = text.toString().split(Regex("\\s+")).map { clean(it) }.filter { it.isNotEmpty() }
        for (i in 0 until words.size - 1) if (words[i] == previous) count[words[i + 1]] = (count[words[i + 1]] ?: 0) + 1
        return count.entries.sortedByDescending { it.value }.take(limit).map { it.key }
    }
}
