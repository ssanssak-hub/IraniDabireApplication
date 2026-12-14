package com.example.persianfontkeyboard

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * یادگیری روی دستگاه برای خواندن نشانه‌های کتیبه.
 *
 * هر بار که کاربر نشانه‌ای را اصلاح یا تأیید می‌کند، شکل همان نشانه (شبکهٔ ۱۰×۱۰ + نسبت ابعاد) به‌عنوان
 * «نمونهٔ کاربر» برای همان حرف ذخیره می‌شود. [InscriptionReader] در خواندن‌های بعدی علاوه بر قالب فونت،
 * با این نمونه‌ها هم مقایسه می‌کند؛ پس هرچه بیشتر استفاده شود، شکل واقعی کتیبه‌ها بهتر شناخته می‌شود.
 * نمونه‌های نزدیک به‌هم ادغام (میانگین‌گیری) می‌شوند تا حافظه بزرگ نشود. هیچ داده‌ای از گوشی بیرون نمی‌رود.
 */
object GlyphLearning {

    class Sample(
        val key: String, var grid: FloatArray, var aspect: Float, var count: Int,
        /** شناسهٔ «ادغام» اگر این نمونه از فایل دیگران آمده؛ برای بازگردانی. نمونه‌های خودتان null است. */
        var src: String? = null
    )

    private const val FILE = "glyph_learning.json"
    private const val MAX_PER_GLYPH = 10
    private const val MERGE_SIM = 0.90f
    private const val UNLEARN_SIM = 0.93f

    private val gson = Gson()
    private val lock = Any()
    private var loaded = false
    private val data = HashMap<String, MutableList<Sample>>()   // نام دبیره → نمونه‌ها
    private val cache = HashMap<String, Map<String, List<Sample>>>()

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, FILE)

    private fun ensureLoaded(ctx: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = file(ctx)
            if (!f.isFile) return
            val type = object : TypeToken<Map<String, List<Sample>>>() {}.type
            val m: Map<String, List<Sample>>? = gson.fromJson(f.readText(), type)
            m?.forEach { (k, v) -> data[k] = v.filter { it.grid.size == 100 && it.count > 0 }.toMutableList() }
        } catch (_: Throwable) {
            data.clear()
        }
    }

    private fun persist(ctx: Context) {
        val snapshot = gson.toJson(data)
        val f = file(ctx)
        Thread {
            try {
                f.writeText(snapshot)
            } catch (_: Throwable) {
            }
        }.start()
    }

    /** وزن اطمینانِ یک نمونه؛ هرچه بیشتر تأیید شده باشد بیشتر. */
    fun bonus(count: Int): Float = 0.015f * min(count, 6)

    /** نمونه‌های یادگرفتهٔ یک دبیره، گروه‌بندی‌شده با متن حرف (AlphaEntry.text). */
    fun samplesFor(ctx: Context, script: AncientScript): Map<String, List<Sample>> = synchronized(lock) {
        ensureLoaded(ctx)
        cache[script.name]?.let { return it }
        val m = (data[script.name] ?: emptyList<Sample>()).groupBy { it.key }
        cache[script.name] = m
        m
    }

    /** کاربر این نشانه را «همین حرف» دانسته (اصلاح یا تأیید). */
    fun learn(ctx: Context, script: AncientScript, entryText: String, grid: FloatArray, aspect: Float, weight: Int = 1) {
        if (grid.size != 100 || entryText.isEmpty()) return
        // ثبت برای ماتریس اشتباه حروف در داشبورد یادگیری
        com.example.persianfontkeyboard.dictionary.LearningLog.noteLearn(ctx, script.name, entryText)
        synchronized(lock) {
            ensureLoaded(ctx)
            learnLocked(script.name, entryText, grid, aspect, weight)
            cache.remove(script.name)
            persist(ctx)
        }
    }

    /** بدنهٔ مشترک یادگیری (قفل باید گرفته شده باشد): نمونهٔ نزدیک ادغام می‌شود، وگرنه نمونهٔ تازه اضافه می‌شود. */
    private fun learnLocked(scriptName: String, entryText: String, grid: FloatArray, aspect: Float, weight: Int) {
        val list = data.getOrPut(scriptName) { ArrayList() }
        val same = list.filter { it.key == entryText && it.src == null }
        var best: Sample? = null
        var bestSim = 0f
        for (s in same) {
            val sim = InscriptionReader.similarityRaw(grid, aspect, s.grid, s.aspect)
            if (sim > bestSim) { bestSim = sim; best = s }
        }
        if (best != null && bestSim >= MERGE_SIM) {
            val n = best.count.toFloat()
            val w = weight.toFloat()
            for (i in best.grid.indices) best.grid[i] = (best.grid[i] * n + grid[i] * w) / (n + w)
            best.aspect = (best.aspect * n + aspect * w) / (n + w)
            best.count += weight
        } else {
            list.add(Sample(entryText, grid.copyOf(), aspect, max(1, weight)))
            if (same.size + 1 > MAX_PER_GLYPH) {
                same.minByOrNull { it.count }?.let { list.remove(it) }
            }
        }
    }

    /** نسخهٔ کپی‌شدهٔ همهٔ نمونه‌ها (نام دبیره ← نمونه‌ها) برای ذخیره در فایل. */
    fun snapshot(ctx: Context): Map<String, List<Sample>> = synchronized(lock) {
        ensureLoaded(ctx)
        data.filter { it.value.isNotEmpty() }
            .mapValues { (_, v) -> v.filter { it.src == null }.map { Sample(it.key, it.grid.copyOf(), it.aspect, it.count) } }
            .filter { it.value.isNotEmpty() }
    }

    private const val EXTRA_IMPORTED_PER_GLYPH = 4
    private const val DUP_SIM = 0.97f

    /**
     * نمونه‌های فایل دیگران را «جدا» از نمونه‌های خودتان اضافه می‌کند (با برچسب [batchId]) تا بشود بازگرداند.
     * نمونهٔ نامعتبر یا تقریباً تکراری نادیده گرفته می‌شود و وزن هر نمونه حداکثر ۲ است تا بر یادگیری خودتان غلبه نکند.
     * خروجی: شمار نمونه‌های پذیرفته‌شده.
     */
    fun mergeTagged(ctx: Context, incoming: Map<String, List<Sample>>, batchId: String): Int = synchronized(lock) {
        ensureLoaded(ctx)
        val valid = AncientScript.values().map { it.name }.toSet()
        var n = 0
        for ((scriptName, list) in incoming) {
            if (scriptName !in valid) continue
            val target = data.getOrPut(scriptName) { ArrayList() }
            for (s in list) {
                if (s.grid.size != 100 || s.key.isEmpty() || s.key.length > 16) continue
                if (!(s.aspect > 0f && s.aspect < 50f) || s.grid.any { !it.isFinite() }) continue
                val g = FloatArray(100) { s.grid[it].coerceIn(0f, 1f) }
                val sameKey = target.filter { it.key == s.key }
                if (sameKey.size >= MAX_PER_GLYPH + EXTRA_IMPORTED_PER_GLYPH) continue
                if (sameKey.any { InscriptionReader.similarityRaw(g, s.aspect, it.grid, it.aspect) >= DUP_SIM }) continue
                target.add(Sample(s.key, g, s.aspect, s.count.coerceIn(1, 2), batchId))
                n++
            }
            cache.remove(scriptName)
        }
        if (n > 0) persist(ctx)
        n
    }

    /** نمونه‌های یک ادغام را برمی‌گرداند (حذف می‌کند). خروجی: شمار نمونه‌های حذف‌شده. */
    fun removeBatch(ctx: Context, batchId: String): Int = synchronized(lock) {
        ensureLoaded(ctx)
        var n = 0
        for ((name, list) in data) {
            val before = list.size
            list.removeAll { it.src == batchId }
            if (list.size != before) { n += before - list.size; cache.remove(name) }
        }
        if (n > 0) persist(ctx)
        n
    }

    /** کاربر گفته این نشانه «آن حرف» نبوده؛ اگر نمونهٔ یادگرفته‌شدهٔ خیلی شبیهی برای آن حرف داریم، کم‌اعتبارتر یا حذف می‌شود. */
    fun unlearn(ctx: Context, script: AncientScript, wrongText: String, grid: FloatArray, aspect: Float) {
        if (grid.size != 100) return
        // ثبت برای ماتریس اشتباه حروف در داشبورد یادگیری
        com.example.persianfontkeyboard.dictionary.LearningLog.noteUnlearn(ctx, script.name, wrongText)
        synchronized(lock) {
            ensureLoaded(ctx)
            val list = data[script.name] ?: return
            var changed = false
            val it = list.iterator()
            while (it.hasNext()) {
                val s = it.next()
                if (s.key != wrongText) continue
                if (InscriptionReader.similarityRaw(grid, aspect, s.grid, s.aspect) >= UNLEARN_SIM) {
                    s.count -= 1
                    if (s.count <= 0) it.remove()
                    changed = true
                }
            }
            if (changed) {
                cache.remove(script.name)
                persist(ctx)
            }
        }
    }

    /** (شمار نمونه‌ها، شمار دبیره‌هایی که نمونه دارند). */
    fun stats(ctx: Context): Pair<Int, Int> = synchronized(lock) {
        ensureLoaded(ctx)
        data.values.sumOf { it.size } to data.count { it.value.isNotEmpty() }
    }

    fun reset(ctx: Context) = synchronized(lock) {
        ensureLoaded(ctx)
        data.clear()
        cache.clear()
        try { file(ctx).delete() } catch (_: Throwable) {}
        com.example.persianfontkeyboard.dictionary.LearningLog.reset(ctx)
    }
}
