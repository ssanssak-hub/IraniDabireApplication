package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * دفترچهٔ یادگیری روی دستگاه (SharedPreferences): جلسه‌های «ترجمه AR»، «عکس کتیبه» و «جستجو با عکس کتیبه»،
 * اصلاح‌های کاربر و ماتریس اشتباه حروف («موتور فلان حرف را خواند ولی درستش بهمان بود»).
 * هیچ داده‌ای از گوشی بیرون نمی‌رود. منطق شمارش در [LearningCore] است.
 */
object LearningLog {

    private const val PREFS = "learning_log"
    private const val K_EVENTS = "events"
    private const val K_CONF = "conf"
    private const val MAX_EVENTS = 500
    private const val MAX_CONF = 300

    /** دوربین AR هر لحظه متن می‌دهد؛ جلسه‌های یک بخش کمتر از این فاصله ثبت نمی‌شوند. */
    private const val MIN_GAP_MS = 8_000L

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

    // ───────────── ماتریس اشتباه حروف ─────────────

    private fun loadConf(ctx: Context): MutableMap<String, Int> = try {
        val t = object : TypeToken<Map<String, Int>>() {}.type
        gson.fromJson<Map<String, Int>>(prefs(ctx).getString(K_CONF, null) ?: "{}", t)?.toMutableMap() ?: HashMap()
    } catch (_: Throwable) {
        HashMap()
    }

    fun confusions(ctx: Context): Map<String, Int> = synchronized(lock) { loadConf(ctx) }

    private fun addConfusion(ctx: Context, script: String, wrong: String, right: String) {
        synchronized(lock) {
            val m = loadConf(ctx)
            val k = LearningCore.confKey(script, wrong, right)
            m[k] = (m[k] ?: 0) + 1
            LearningCore.trimConf(m, MAX_CONF)
            prefs(ctx).edit().putString(K_CONF, gson.toJson(m)).apply()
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
