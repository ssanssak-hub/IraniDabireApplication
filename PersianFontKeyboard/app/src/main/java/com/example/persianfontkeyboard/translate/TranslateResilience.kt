package com.example.persianfontkeyboard.translate

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.min

/** تلاش مجدد با تأخیر فزاینده برای ترجمه‌ای که خطا داده (قطع اینترنت، محدودیت سرویس). */
object TranslateRetry {
    const val MAX_ATTEMPTS = 4

    /** تأخیر پیش از تلاش بعدی: ۱٫۵، ۳، ۶، ۱۲ ثانیه … تا سقف ۳۰ ثانیه. */
    fun delayMs(attempt: Int): Long {
        val n = (attempt - 1).coerceIn(0, 5)
        return min(30_000L, 1_500L shl n)
    }

    suspend fun <T> run(
        attempts: Int = MAX_ATTEMPTS,
        isActive: () -> Boolean = { true },
        onRetry: (attempt: Int, error: Throwable) -> Unit = { _, _ -> },
        block: suspend (attempt: Int) -> T
    ): T {
        var last: Throwable? = null
        for (i in 1..attempts) {
            if (!isActive()) break
            try {
                return block(i)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                last = t
                if (i < attempts) {
                    onRetry(i, t)
                    delay(delayMs(i))
                }
            }
        }
        throw last ?: IllegalStateException("cancelled")
    }
}

/**
 * ترجمه با زمینهٔ جمله‌های قبلی: جمله‌های قبلی همراه جملهٔ جاری برای موتور ترجمه فرستاده می‌شوند
 * و فقط بخش آخر نتیجه برداشته می‌شود. اگر موتور جداکننده را خراب کرد، [unwrap] مقدار null می‌دهد
 * و فراخواننده باید همان جملهٔ تنها را ترجمه کند.
 */
object TranslateContext {
    const val MARK = "§§§"
    const val MAX_PREVIOUS = 2

    class Wrapped(val text: String, val previousCount: Int)

    fun wrap(previous: List<String>, text: String): Wrapped {
        val p = previous.takeLast(MAX_PREVIOUS)
            .map { it.replace('\n', ' ').trim() }
            .filter { it.isNotEmpty() }
        if (p.isEmpty()) return Wrapped(text, 0)
        return Wrapped(p.joinToString("\n$MARK\n") + "\n$MARK\n" + text, p.size)
    }

    fun unwrap(result: String, previousCount: Int): String? {
        if (previousCount == 0) return result
        val parts = result.split(MARK)
        if (parts.size != previousCount + 1) return null
        return parts.last().trim().ifEmpty { null }
    }
}
