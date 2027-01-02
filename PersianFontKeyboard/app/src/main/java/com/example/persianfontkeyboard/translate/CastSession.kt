package com.example.persianfontkeyboard.translate

import android.content.Context
import android.net.Uri
import com.example.persianfontkeyboard.MovieFormat
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * جلسهٔ گوینده‌شناسی برای «ترجمهٔ زنده»: اگر فیلم قبلاً تحلیل شده (دانلود/استودیو) همان استفاده می‌شود؛
 * وگرنه هر جمله همین که در صف دوبله آمد، صدای آن بازه از نخ پس‌زمینه تحلیل می‌شود.
 */
class CastSession(ctx: Context) {
    private val app = ctx.applicationContext
    private val exec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "cast-live").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }
    @Volatile var roster: CastRoster = CastRoster()
        private set
    @Volatile private var key: String? = null
    @Volatile private var ref: String? = null
    private var planner = CastPlanner(app)
    private val cueMember = ConcurrentHashMap<String, String>()
    private val pending: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())
    @Volatile private var dirty = false
    @Volatile private var lastSave = 0L
    @Volatile private var added = 0

    /** هنگام عوض شدن فیلم. */
    fun bind(uri: Uri?) {
        saveNow()
        cueMember.clear(); pending.clear(); failed.clear(); added = 0
        planner = CastPlanner(app)   // «گویندهٔ قبلی» فیلم پیش به این فیلم نرسد
        if (uri == null) { key = null; ref = null; roster = CastRoster(); return }
        val k = CastStore.keyOfUri(uri)
        key = k
        roster = CastStore.load(app, k) ?: CastRoster()
        val adaptive = (uri.scheme == "http" || uri.scheme == "https") && MovieFormat.isAdaptive(uri.toString())
        ref = if (adaptive) null else uri.toString()
    }

    /** null = هنوز در حال تحلیل است (دوبلهٔ این جمله منتظر می‌ماند). */
    fun planFor(text: String, lang: String, cueKey: String, start: Double, end: Double): SpeechSettings.Plan? {
        if (!CastSettings.enabled(app)) return SpeechSettings.Plan(text, lang, lang == "fa")
        var m = roster.byId(cueMember[cueKey])
        if (m == null) m = roster.memberAt(start, end)?.also { cueMember[cueKey] = it.id }
        if (m == null) {
            if (failed.contains(cueKey) || ref == null) return planner.plan(text, lang, null)
            schedule(cueKey, start, end)
            return null
        }
        return planner.plan(text, lang, m)
    }

    private fun schedule(cueKey: String, start: Double, end: Double) {
        if (!pending.add(cueKey)) return
        val r = ref ?: run { pending.remove(cueKey); return }
        val cast = roster
        exec.execute {
            try {
                // فیلم عوض شده؛ تحلیلِ در صفِ فیلم قبلی رها شود
                if (cast !== roster) return@execute
                val p = CastAnalyzer.analyzeSegment(app, r, start, end)
                if (cast !== roster) return@execute
                val m = if (p != null) cast.assign(p, start.toFloat(), end.toFloat()) else null
                if (m != null) {
                    cueMember[cueKey] = m.id
                    dirty = true
                    if (++added % 12 == 0) roster.finalizeCast()
                    if (System.currentTimeMillis() - lastSave > 30_000L) saveNow()
                } else failed.add(cueKey)
            } catch (_: Throwable) {
                failed.add(cueKey)
            } finally {
                pending.remove(cueKey)
            }
        }
    }

    fun saveNow() {
        val k = key ?: return
        if (!dirty) return
        dirty = false
        lastSave = System.currentTimeMillis()
        CastStore.save(app, k, roster)
    }

    /** کاربر چیزی در پنل عوض کرده؛ ذخیرهٔ فوری. */
    fun markChanged() { dirty = true; saveNow() }

    fun release() {
        saveNow()
        exec.shutdown()
    }
}
