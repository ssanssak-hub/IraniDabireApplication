package com.example.persianfontkeyboard.wordgame.data

import android.content.Context
import com.example.persianfontkeyboard.wordgame.domain.WordMarkKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** نشان نمایشی یک تیک. */
class MarkBadge(val text: String, val color: Int, val description: String)

/**
 * تیک واژه‌ها («درست ✓» یا «خطا ✗») که همهٔ بخش‌های برنامه از همین‌جا می‌خوانند و می‌نویسند.
 *
 *  ▪ خواندن همگام و آنی است ([stateOf]/[badge]) چون همهٔ تیک‌ها یک‌بار در حافظه بار می‌شوند؛ پس
 *    آداپتر لیست‌ها و دکمه‌ها بدون صبر برای دیتابیس می‌توانند تیک را نشان بدهند.
 *  ▪ نوشتن ([record]) حافظه را فوراً به‌روز می‌کند و در پس‌زمینه در Room ذخیره می‌کند.
 *  ▪ کلید تیک = [WordMarkKey]؛ یک واژه در همهٔ بخش‌ها یک تیک دارد (آخرین نتیجه می‌ماند).
 *  ▪ همهٔ نوشتن/نمایش‌ها تابع [WordMarkSettings] هستند.
 */
object WordMarks {
    const val CORRECT = 1
    const val WRONG = -1
    const val NONE = 0

    private const val GREEN = 0xFF2E7D32.toInt()
    private const val RED = 0xFFC62828.toInt()

    private val cache = ConcurrentHashMap<String, WordMarkEntity>()

    @Volatile
    private var loaded = false

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeLock = Mutex()
    private val loadLock = Mutex()

    val isLoaded: Boolean get() = loaded

    /** همهٔ تیک‌ها را (یک‌بار) از Room در حافظه می‌آورد. */
    suspend fun ensureLoaded(context: Context) {
        if (loaded) return
        loadLock.withLock {
            if (loaded) return
            val all = GameDatabase.get(context).dao().allMarks()
            for (m in all) cache.putIfAbsent(m.markKey, m)
            loaded = true
        }
    }

    /** بار کردن در پس‌زمینه؛ در onCreate صفحه‌ها صدا زده می‌شود. */
    fun preload(context: Context) {
        if (loaded) return
        val app = context.applicationContext
        scope.launch { try { ensureLoaded(app) } catch (e: Exception) { /* بار بعد دوباره */ } }
    }

    /** وضعیت تیک: ‎1 درست، ‎-1 خطا، ‎0 بدون تیک. */
    fun stateOf(markKey: String): Int = cache[markKey]?.lastResult ?: NONE

    fun entry(markKey: String): WordMarkEntity? = cache[markKey]

    /** تیک یک واژهٔ معمولی با نام خط و متن واژه. */
    fun stateOf(script: String, term: String): Int = stateOf(WordMarkKey.of(script, term))

    /**
     * نشان قابل‌نمایش برای یک بخش؛ null اگر تیک خاموش است، واژه تیک ندارد، یا نوعش (درست/خطا) پنهان شده.
     */
    fun badge(context: Context, source: String, markKey: String): MarkBadge? {
        if (!WordMarkSettings.isActive(context, source)) return null
        return when (stateOf(markKey)) {
            CORRECT -> if (WordMarkSettings.showCorrect(context)) MarkBadge("✓", GREEN, "پاسخ درست") else null
            WRONG -> if (WordMarkSettings.showWrong(context)) MarkBadge("✗", RED, "پاسخ نادرست") else null
            else -> null
        }
    }

    fun badge(context: Context, source: String, script: String, term: String): MarkBadge? =
        badge(context, source, WordMarkKey.of(script, term))

    /** ثبت نتیجه. اگر این بخش خاموش باشد کاری نمی‌کند. */
    fun record(context: Context, source: String, markKey: String, correct: Boolean) {
        if (markKey.isBlank() || !WordMarkSettings.isActive(context, source)) return
        val app = context.applicationContext
        val now = System.currentTimeMillis()
        synchronized(cache) {
            val old = cache[markKey]
            cache[markKey] = WordMarkEntity(
                markKey = markKey,
                lastResult = if (correct) CORRECT else WRONG,
                correctCount = (old?.correctCount ?: 0) + if (correct) 1 else 0,
                wrongCount = (old?.wrongCount ?: 0) + if (correct) 0 else 1,
                lastSource = source,
                updatedAt = now
            )
        }
        scope.launch {
            writeLock.withLock {
                val latest = cache[markKey] ?: return@withLock
                try { GameDatabase.get(app).dao().upsertMark(latest) } catch (e: Exception) { /* بعداً دوباره */ }
            }
        }
    }

    fun record(context: Context, source: String, script: String, term: String, correct: Boolean) =
        record(context, source, WordMarkKey.of(script, term), correct)

    /** حذف همهٔ تیک‌ها (از تنظیمات). */
    suspend fun clearAll(context: Context) {
        cache.clear()
        loaded = true
        writeLock.withLock { GameDatabase.get(context).dao().clearMarks() }
    }

    /** شمار تیک‌ها: (درست، خطا). */
    suspend fun counts(context: Context): Pair<Int, Int> {
        val dao = GameDatabase.get(context).dao()
        return dao.correctMarkCount() to dao.wrongMarkCount()
    }
}
