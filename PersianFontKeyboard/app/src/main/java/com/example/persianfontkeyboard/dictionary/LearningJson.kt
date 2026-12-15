package com.example.persianfontkeyboard.dictionary

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

/**
 * تبدیل ماتریس اشتباه حروف و پیشرفت روزانه به JSON و برعکس برای «فایل یادگیری».
 * همهٔ ورودی‌ها نامعتبرمحاسبند (فایل ممکن است از دیگران بیاید): موارد خراب نادیده گرفته می‌شوند،
 * نه اینکه کل ادغام شکست بخورد. بدون وابستگی به اندروید؛ تست‌پذیر.
 */
object LearningJson {

    const val MAX_CONFUSIONS = 300
    const val MAX_EVENTS = 500
    private const val MAX_STR = 24
    private const val MAX_GLYPH = 16

    private fun cleanStr(s: String?, max: Int): String? =
        if (s.isNullOrEmpty() || s.length > max || '\u0001' in s) null else s

    // ───────────── ماتریس اشتباه ─────────────

    fun confusionsToJson(list: List<LearningCore.Confusion>): JsonArray {
        val a = JsonArray()
        for (c in list.take(MAX_CONFUSIONS)) {
            a.add(JsonObject().apply {
                addProperty("script", c.script)
                addProperty("wrong", c.wrong)
                addProperty("right", c.right)
                addProperty("count", c.count)
            })
        }
        return a
    }

    fun confusionsFromJson(el: JsonElement?, validScripts: Set<String>): List<LearningCore.Confusion> {
        val arr = try { if (el != null && el.isJsonArray) el.asJsonArray else null } catch (_: Throwable) { null } ?: return emptyList()
        val out = ArrayList<LearningCore.Confusion>()
        for (x in arr) {
            if (out.size >= MAX_CONFUSIONS) break
            try {
                val o = x.asJsonObject
                val s = cleanStr(o.get("script").asString, MAX_STR) ?: continue
                val w = cleanStr(o.get("wrong").asString, MAX_GLYPH) ?: continue
                val r = cleanStr(o.get("right").asString, MAX_GLYPH) ?: continue
                val n = o.get("count").asInt
                if (s !in validScripts || w == r || n <= 0) continue
                out.add(LearningCore.Confusion(s, w, r, n))
            } catch (_: Throwable) {
            }
        }
        return out
    }

    // ───────────── پیشرفت روزانه (فقط برای پشتیبان خودتان) ─────────────

    fun progressToJson(events: List<LearningCore.Event>): JsonArray {
        val a = JsonArray()
        for (e in events.takeLast(MAX_EVENTS)) {
            a.add(JsonObject().apply {
                addProperty("ts", e.ts)
                addProperty("kind", e.kind)
                addProperty("feature", e.feature)
                addProperty("script", e.script)
                addProperty("hash", e.hash)
                addProperty("signs", e.signs)
                addProperty("conf", e.conf)
                addProperty("low", e.low)
            })
        }
        return a
    }

    fun progressFromJson(el: JsonElement?): List<LearningCore.Event> {
        val arr = try { if (el != null && el.isJsonArray) el.asJsonArray else null } catch (_: Throwable) { null } ?: return emptyList()
        val out = ArrayList<LearningCore.Event>()
        for (x in arr) {
            if (out.size >= MAX_EVENTS) break
            try {
                val o = x.asJsonObject
                val kind = o.get("kind").asString
                if (kind != LearningCore.Event.SESSION && kind != LearningCore.Event.CORRECTION) continue
                val ts = o.get("ts").asLong
                val feature = cleanStr(o.get("feature").asString, MAX_STR) ?: continue
                val script = cleanStr(o.get("script").asString, MAX_STR) ?: continue
                val signs = o.get("signs").asInt
                var conf = o.get("conf").asFloat
                val low = o.get("low").asInt
                val hash = try { o.get("hash").asInt } catch (_: Throwable) { 0 }
                if (ts <= 0L || signs < 0 || signs > 100_000 || low < 0 || low > signs) continue
                if (conf.isNaN() || conf < -1f || conf > 1f) conf = -1f
                out.add(LearningCore.Event(ts, kind, feature, script, hash, signs, conf, low))
            } catch (_: Throwable) {
            }
        }
        return out.sortedBy { it.ts }
    }
}
