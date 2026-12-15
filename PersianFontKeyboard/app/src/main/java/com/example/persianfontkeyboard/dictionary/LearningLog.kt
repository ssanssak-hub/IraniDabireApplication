package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * دفترچهٔ یادگیری روی دستگاه (SharedPreferences): جلسه‌های «ترجمه AR»، «عکس کتیبه» و «جستجو با عکس کتیبه»،
 * اصلاح‌های کاربر و ماتریس اشتباه حروف («موتور فلان حرف را خواند ولی درستش بهمان بود»).
 * هیچ داده‌ای از گوشی بیرون نمی‌رود مگر وقتی خودتان فایل یادگیری بسازید. منطق شمارش در [LearningCore] است.
 *
 * اشتباه‌های از فایل دیگران جدا از اشتباه‌های خودتان (با شناسهٔ ادغام) نگه داشته می‌شود و وزن هر جفت
 * حداکثر [IMPORT_CAP] است تا بر تجربهٔ خودتان غلبه نکند.
 */
object LearningLog {

    private const val PREFS = "learning_log"
    private const val K_EVENTS = "events"
    private const val K_CONF = "conf"
    private const val K_CONF_IN = "conf_in"
    private const val MAX_EVENTS = 500
    private const val MAX_CONF = 300
    private const val MAX_IMPORT_BATCHES = 10
    private const val IMPORT_CAP = 3

    /**
     * «جلسه» یعنی یک رشته فعالیت: دوربین AR هر لحظه متن می‌دهد و در عکس کتیبه هر اصلاح نشانه صفحه را دوباره
     * می‌سازد؛ پس جلسه‌های یک بخش که کمتر از این مدت از هم فاصله دارند یک جلسه حساب می‌شوند.
     */
    private const val MIN_GAP_MS = 90_000L

    private val gson = Gson()
    private val lock = Any()
    private val tracker = LearningCore.PairTracker()

    /** بخش ← (هش آخرین متن، زمانش)؛ برای رد سریعِ تکراری‌ها بدون خواندن فایل. */
    private val lastSeen = HashMap<String, Pair<Int, Long>>()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun load(ctx: Context): MutableList<LearningCore.Event> = try {
        val t = object : TypeToken<List<LearningCore.Event>>() {}.type
        gson.fromJson<List<LearningCore.Event>>(prefs(ctx).getString(K_EVENTS, null) ?: "[]", t)?.toMutableList() ?: ArrayList()
    } catch (_: Throwable) {
        ArrayList()
    }

    private fun save(ctx: Context, list: List<LearningCore.Event>) {
        val keep = if (list.size > MAX_EVENTS) list.takeLast(MAX_EVENTS) else list
        prefs(ctx).edit().putString(K_EVENTS, gson.toJson(keep)).apply()
    }

    fun events(ctx: Context): List<LearningCore.Event> = synchronized(lock) { load(ctx) }

    /**
     * یک جلسهٔ اسکن. [conf] میانگین اطمینان خوانش (۰..۱) یا ‎-1 اگر نداریم؛ [low] شمار نشانه‌های مشکوک.
     * متنِ تکراری یا جلسهٔ خیلی نزدیک به قبلی ثبت نمی‌شود.
     */
    fun session(ctx: Context, feature: String, script: String, text: String, signs: Int, conf: Float, low: Int) {
        if (signs <= 0 || text.isBlank()) return
        val now = System.currentTimeMillis()
        val h = text.hashCode()
        synchronized(lock) {
            val seen = lastSeen[feature]
            if (seen != null && (seen.first == h || now - seen.second < MIN_GAP_MS)) return
            lastSeen[feature] = h to now
            val list = load(ctx)
            list.add(LearningCore.Event(now, LearningCore.Event.SESSION, feature, script, h, signs, conf, low))
            save(ctx, list)
        }
    }

    /** کاربر یک ترجمه یا خوانش را اصلاح کرد. */
    fun correction(ctx: Context, feature: String, script: String) {
        synchronized(lock) {
            val list = load(ctx)
            list.add(LearningCore.Event(System.currentTimeMillis(), LearningCore.Event.CORRECTION, feature, script, 0, 0, -1f, 0))
            save(ctx, list)
        }
    }

    /**
     * بازیابی پیشرفت از فایل پشتیبان: فقط وقتی که دفترچهٔ این دستگاه خالی است (گوشی تازه، برگرداندن بعد از پاک‌کردن).
     * به این ترتیب فایل دیگران هرگز آمار خودتان را خراب نمی‌کند. خروجی: شمار رویدادهای بازیابی‌شده.
     */
    fun restoreProgressIfEmpty(ctx: Context, incoming: List<LearningCore.Event>): Int {
        if (incoming.isEmpty()) return 0
        synchronized(lock) {
            if (load(ctx).isNotEmpty()) return 0
            save(ctx, incoming)
            return minOf(incoming.size, MAX_EVENTS)
        }
    }

    // ───────────── ماتریس اشتباه حروف ─────────────

    private fun loadConf(ctx: Context): MutableMap<String, Int> = try {
        val t = object : TypeToken<Map<String, Int>>() {}.type
        gson.fromJson<Map<String, Int>>(prefs(ctx).getString(K_CONF, null) ?: "{}", t)?.toMutableMap() ?: HashMap()
    } catch (_: Throwable) {
        HashMap()
    }

    /** اشتباه‌های واردشده از فایل دیگران: شناسهٔ ادغام ← (کلید ← شمار). ترتیب ورود حفظ می‌شود. */
    private fun loadImported(ctx: Context): LinkedHashMap<String, MutableMap<String, Int>> = try {
        val t = object : TypeToken<Map<String, Map<String, Int>>>() {}.type
        val raw: Map<String, Map<String, Int>>? = gson.fromJson(prefs(ctx).getString(K_CONF_IN, null) ?: "{}", t)
        val out = LinkedHashMap<String, MutableMap<String, Int>>()
        raw?.forEach { (b, m) -> out[b] = m.toMutableMap() }
        out
    } catch (_: Throwable) {
        LinkedHashMap()
    }

    private fun saveImported(ctx: Context, m: Map<String, Map<String, Int>>) {
        prefs(ctx).edit().putString(K_CONF_IN, gson.toJson(m)).apply()
    }

    /** فقط اشتباه‌های خودتان (برای صادر کردن در فایل؛ تا دادهٔ دیگران دوباره پخش نشود). */
    fun ownConfusions(ctx: Context): Map<String, Int> = synchronized(lock) { loadConf(ctx) }

    /** اشتباه‌های خودتان + واردشده‌ها (برای داشبورد و بازرتبه‌بندی خوانش). */
    fun confusions(ctx: Context): Map<String, Int> = synchronized(lock) {
        val m = loadConf(ctx)
        for ((_, b) in loadImported(ctx)) for ((k, n) in b) m[k] = (m[k] ?: 0) + n
        m
    }

    private fun addConfusion(ctx: Context, script: String, wrong: String, right: String) {
        synchronized(lock) {
            val m = loadConf(ctx)
            val k = LearningCore.confKey(script, wrong, right)
            m[k] = (m[k] ?: 0) + 1
            LearningCore.trimConf(m, MAX_CONF)
            prefs(ctx).edit().putString(K_CONF, gson.toJson(m)).apply()
        }
    }

    /**
     * اشتباه‌های فایل دیگران را جدا و با شناسهٔ [batchId] نگه می‌دارد. وزن هر جفت حداکثر [IMPORT_CAP]؛ حداکثر ۱۰ ادغام نگه داشته
     * می‌شود. خروجی: شمار جفت‌های پذیرفته‌شده.
     */
    fun mergeConfusions(ctx: Context, incoming: List<LearningCore.Confusion>, batchId: String): Int {
        if (incoming.isEmpty()) return 0
        synchronized(lock) {
            val b = HashMap<String, Int>()
            for (c in incoming) {
                if (b.size >= MAX_CONF) break
                if (c.wrong == c.right || c.count <= 0) continue
                b[LearningCore.confKey(c.script, c.wrong, c.right)] = c.count.coerceIn(1, IMPORT_CAP)
            }
            if (b.isEmpty()) return 0
            val all = loadImported(ctx)
            all[batchId] = b
            while (all.size > MAX_IMPORT_BATCHES) all.remove(all.keys.first())
            saveImported(ctx, all)
            return b.size
        }
    }

    /** بازگرداندن اشتباه‌های یک ادغام. خروجی: شمار جفت‌های حذف‌شده. */
    fun removeConfusionBatch(ctx: Context, batchId: String): Int {
        synchronized(lock) {
            val all = loadImported(ctx)
            val gone = all.remove(batchId) ?: return 0
            saveImported(ctx, all)
            return gone.size
        }
    }

    /** از GlyphLearning.unlearn صدا زده می‌شود: کاربر گفت این نشانه «آن حرف» نبود. */
    fun noteUnlearn(ctx: Context, script: String, text: String) {
        tracker.onUnlearn(script, text, System.currentTimeMillis())?.let { addConfusion(ctx, script, it.first, it.second) }
    }

    /** از GlyphLearning.learn صدا زده می‌شود: کاربر گفت این نشانه «همین حرف» است. */
    fun noteLearn(ctx: Context, script: String, text: String) {
        tracker.onLearn(script, text, System.currentTimeMillis())?.let { addConfusion(ctx, script, it.first, it.second) }
    }

    fun reset(ctx: Context) {
        synchronized(lock) {
            lastSeen.clear()
            prefs(ctx).edit().clear().apply()
        }
    }
}
