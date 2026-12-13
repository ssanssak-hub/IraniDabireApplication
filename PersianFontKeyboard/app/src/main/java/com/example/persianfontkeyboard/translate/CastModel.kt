package com.example.persianfontkeyboard.translate

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object CastFx {
    const val AUTO = "auto"
    const val NONE = "none"
}

private fun lg2(x: Double) = ln(x) / ln(2.0)

/** یک گوینده (کاراکتر) در فیلم. */
class CastMember(val id: String) {
    var name = ""
    var named = false
    var index = 0
    var gender = CastGender.UNKNOWN
    var genderLocked = false
    var logF0 = 0.0
    var logCentroid = 0.0
    var tilt = 0.0
    var seconds = 0.0
    /** صدای انتخابی کاربر با پیشوند موتور؛ خالی = خودکار بر پایهٔ جنسیت. */
    var voice = ""
    /** «auto»، «none» یا شناسهٔ افکت. */
    var fx = CastFx.AUTO
    var autoFx: String? = null

    val f0: Float get() = if (logF0 == 0.0) 0f else 2.0.pow(logF0).toFloat()
    val centroid: Float get() = if (logCentroid == 0.0) 0f else 2.0.pow(logCentroid).toFloat()
    fun profile() = VoiceProfile(f0, centroid, tilt.toFloat(), 99, seconds.toFloat())

    fun displayName(): String =
        if (named && name.isNotBlank()) name
        else com.example.persianfontkeyboard.AppLang.t("${CastGender.label(gender)} $index", "${CastGender.label(gender)} $index")
}

class CastSeg(val start: Float, val end: Float, var memberId: String)

/** فهرست گوینده‌ها و خط زمانیِ «چه کسی کِی حرف می‌زند». همهٔ توابع هم‌زمان‌امن‌اند. */
class CastRoster {
    private val ms = ArrayList<CastMember>()
    private val segs = ArrayList<CastSeg>()
    private val redirect = HashMap<String, String>()
    private var nextId = 1

    companion object {
        const val THRESHOLD = 0.22
    }

    @Synchronized fun snapshot(): List<CastMember> = ms.toList()
    @Synchronized fun isEmpty(): Boolean = ms.isEmpty()
    @Synchronized fun segmentCount(): Int = segs.size

    @Synchronized fun byId(id: String?): CastMember? {
        var k = id ?: return null
        var hops = 0
        while (hops++ < 8) k = redirect[k] ?: break
        return ms.firstOrNull { it.id == k }
    }

    /** گفتار را به نزدیک‌ترین گوینده می‌دهد یا گوینده‌ای تازه می‌سازد. null = نمایه قابل‌استفاده نبود. */
    @Synchronized fun assign(p: VoiceProfile, start: Float, end: Float, addSeg: Boolean = true): CastMember? {
        if (!p.usable) return null
        val guess = CastDsp.classify(p.f0, p.centroid)
        val lf = lg2(p.f0.toDouble())
        val lc = if (p.centroid > 0f) lg2(p.centroid.toDouble()) else 0.0
        var best: CastMember? = null
        var bestD = Double.MAX_VALUE
        for (m in ms) {
            if (m.gender != CastGender.UNKNOWN && guess.confidence >= 0.35f && m.gender != guess.gender) continue
            val dc = if (lc != 0.0 && m.logCentroid != 0.0) abs(lc - m.logCentroid) else 0.0
            val d = abs(lf - m.logF0) + 0.5 * dc
            if (d < bestD) { bestD = d; best = m }
        }
        val w = p.seconds.toDouble().coerceIn(0.3, 6.0)
        val m: CastMember
        if (best != null && bestD <= THRESHOLD) {
            m = best
            val tot = m.seconds + w
            m.logF0 = (m.logF0 * m.seconds + lf * w) / tot
            if (lc != 0.0) m.logCentroid = if (m.logCentroid == 0.0) lc else (m.logCentroid * m.seconds + lc * w) / tot
            m.tilt = (m.tilt * m.seconds + p.tilt * w) / tot
            m.seconds = tot
            if (!m.genderLocked) m.gender = CastDsp.classify(m.f0, m.centroid).gender
            m.autoFx = null
        } else {
            m = CastMember("c${nextId++}")
            m.logF0 = lf; m.logCentroid = lc; m.tilt = p.tilt.toDouble(); m.seconds = w
            m.gender = guess.gender
            ms.add(m)
            renumber()
        }
        if (addSeg && end > start) {
            segs.add(CastSeg(start, end, m.id))
            segs.sortBy { it.start }
        }
        return m
    }

    @Synchronized fun memberAt(start: Double, end: Double): CastMember? {
        if (segs.isEmpty()) return null
        val e = if (end > start) end else start + 0.5
        var lo = 0
        var hi = segs.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (segs[mid].end > start) hi = mid else lo = mid + 1 }
        val over = HashMap<String, Double>()
        var i = max(0, lo - 20)
        while (i < segs.size && segs[i].start < e) {
            val s = segs[i]
            val ov = min(e, s.end.toDouble()) - max(start, s.start.toDouble())
            if (ov > 0) over[s.memberId] = (over[s.memberId] ?: 0.0) + ov
            i++
        }
        if (over.isEmpty()) {
            var bestSeg: CastSeg? = null
            var bd = 0.8
            for (s in segs) {
                val d = if (s.end < start) start - s.end else if (s.start > e) s.start - e else 0.0
                if (d < bd) { bd = d; bestSeg = s }
            }
            return byId(bestSeg?.memberId)
        }
        return byId(over.maxByOrNull { it.value }?.key)
    }

    /** شروع زیرنویس را به نزدیک‌ترین آغاز واقعیِ گفتار (از روی صدا) می‌چسباند تا لب‌سینک دقیق‌تر شود. */
    @Synchronized fun snapOnset(start: Double, window: Double = 0.35): Double {
        var best = start
        var bd = Double.MAX_VALUE
        for (s in segs) {
            val d = abs(s.start - start)
            if (d <= window && d < bd) { bd = d; best = s.start.toDouble() }
        }
        return best
    }

    @Synchronized fun merge(fromId: String, intoId: String) {
        val a = byId(fromId) ?: return
        val b = byId(intoId) ?: return
        if (a === b) return
        mergeLocked(a, b)
        renumber()
    }

    private fun mergeLocked(a: CastMember, b: CastMember) {
        val tot = a.seconds + b.seconds
        if (tot > 0) {
            b.logF0 = (a.logF0 * a.seconds + b.logF0 * b.seconds) / tot
            if (a.logCentroid != 0.0 && b.logCentroid != 0.0) b.logCentroid = (a.logCentroid * a.seconds + b.logCentroid * b.seconds) / tot
            b.seconds = tot
        }
        for (s in segs) if (s.memberId == a.id) s.memberId = b.id
        redirect[a.id] = b.id
        ms.remove(a)
        b.autoFx = null
    }

    @Synchronized fun remove(id: String) {
        val m = byId(id) ?: return
        segs.removeAll { it.memberId == m.id }
        ms.remove(m)
        renumber()
    }

    /** گوینده‌های خیلی کوتاه به نزدیک‌ترین هم‌جنسشان می‌پیوندند و تعداد از سقف بیشتر نمی‌شود. */
    @Synchronized fun finalizeCast(maxMembers: Int = 10, minSec: Double = 5.0) {
        fun dist(x: CastMember, y: CastMember) = abs(x.logF0 - y.logF0) +
            0.5 * (if (x.logCentroid != 0.0 && y.logCentroid != 0.0) abs(x.logCentroid - y.logCentroid) else 0.0)
        var again = true
        while (again && ms.size > 1) {
            again = false
            for (small in ms.filter { it.seconds < minSec && !it.genderLocked }.sortedBy { it.seconds }) {
                val t = ms.filter { it !== small && it.gender == small.gender }.minByOrNull { dist(small, it) } ?: continue
                mergeLocked(small, t); again = true; break
            }
        }
        while (ms.size > maxMembers) {
            var bx: CastMember? = null
            var by: CastMember? = null
            var bd = Double.MAX_VALUE
            for (x in ms) for (y in ms) {
                if (x === y || x.gender != y.gender) continue
                val d = dist(x, y)
                if (d < bd) { bd = d; bx = x; by = y }
            }
            if (bx == null || by == null) break
            if (bx.seconds <= by.seconds) mergeLocked(bx, by) else mergeLocked(by, bx)
        }
        renumber()
    }

    private fun renumber() {
        for (g in intArrayOf(CastGender.MALE, CastGender.FEMALE, CastGender.UNKNOWN)) {
            var i = 1
            for (m in ms.filter { it.gender == g }.sortedByDescending { it.seconds }) m.index = i++
        }
    }

    // ───────── ذخیره ─────────

    @Synchronized fun toJson(): String {
        val o = JSONObject().put("next", nextId)
        val a = JSONArray()
        for (m in ms) a.put(
            JSONObject().put("id", m.id).put("name", m.name).put("named", m.named).put("g", m.gender).put("lock", m.genderLocked)
                .put("lf", m.logF0).put("lc", m.logCentroid).put("tilt", m.tilt).put("sec", m.seconds)
                .put("voice", m.voice).put("fx", m.fx)
        )
        o.put("members", a)
        val s = JSONArray()
        for (x in segs) s.put(JSONArray().put(x.start.toDouble()).put(x.end.toDouble()).put(x.memberId))
        o.put("segs", s)
        val r = JSONObject()
        for ((k, v) in redirect) r.put(k, v)
        o.put("redirect", r)
        return o.toString()
    }

    @Synchronized fun loadJson(json: String): Boolean = try {
        val o = JSONObject(json)
        ms.clear(); segs.clear(); redirect.clear()
        nextId = o.optInt("next", 1)
        val a = o.getJSONArray("members")
        for (i in 0 until a.length()) {
            val x = a.getJSONObject(i)
            val m = CastMember(x.getString("id"))
            m.name = x.optString("name"); m.named = x.optBoolean("named"); m.gender = x.optInt("g"); m.genderLocked = x.optBoolean("lock")
            m.logF0 = x.optDouble("lf"); m.logCentroid = x.optDouble("lc"); m.tilt = x.optDouble("tilt"); m.seconds = x.optDouble("sec")
            m.voice = x.optString("voice"); m.fx = x.optString("fx", CastFx.AUTO)
            ms.add(m)
        }
        val s = o.getJSONArray("segs")
        for (i in 0 until s.length()) {
            val x = s.getJSONArray(i)
            segs.add(CastSeg(x.getDouble(0).toFloat(), x.getDouble(1).toFloat(), x.getString(2)))
        }
        o.optJSONObject("redirect")?.let { r -> for (k in r.keys()) redirect[k] = r.getString(k) }
        renumber()
        true
    } catch (_: Throwable) {
        false
    }
}
