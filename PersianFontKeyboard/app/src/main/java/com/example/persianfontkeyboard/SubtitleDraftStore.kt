package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/**
 * پیش‌نویس خودکار «استودیوی زیرنویس»: خط‌های زیرنویس و آخرین استایل انتخاب‌شده.
 *
 * تا امروز اگر کاربر وسط کار از صفحه بیرون می‌رفت یا سیستم برنامه را می‌بست، همهٔ خط‌هایی که
 * دستی تایپ یا اصلاح کرده بود از بین می‌رفت و استایل هم به حالت پیش‌فرض برمی‌گشت.
 */
object SubtitleDraftStore {

    private const val PREFS = "subtitle_draft"
    private const val KEY_LINES = "lines"
    private const val KEY_STYLE = "style"

    // سقف منطقی تا ذخیره‌سازی سنگین نشود (حدود ۲ ساعت فیلم پر از دیالوگ)
    private const val MAX_LINES = 5000

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(c: Context, lines: List<SubtitleLine>, style: SubtitleStyle) {
        val arr = JSONArray()
        for (l in lines.take(MAX_LINES)) {
            arr.put(JSONObject().put("t", l.text).put("s", l.startSeconds).put("e", l.endSeconds))
        }
        val st = JSONObject()
            .put("size", style.fontSizeSp)
            .put("color", style.textColor)
            .put("position", style.position.name)
            .put("effect", style.effect.name)
            .put("second", style.secondScript?.name ?: "")
            .put("bold", style.bold)
            .put("outlineColor", style.outlineColor)
            .put("outlineSize", style.outlineSize)
            .put("shadowSize", style.shadowSize)
            .put("box", style.boxEnabled)
            .put("boxColor", style.boxColor)
            .put("margin", style.marginPercent)
        prefs(c).edit().putString(KEY_LINES, arr.toString()).putString(KEY_STYLE, st.toString()).apply()
    }

    fun loadLines(c: Context): List<SubtitleLine> {
        val raw = prefs(c).getString(KEY_LINES, null) ?: return emptyList()
        val out = ArrayList<SubtitleLine>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val text = o.optString("t", "")
                val s = o.optDouble("s", -1.0)
                val e = o.optDouble("e", -1.0)
                if (text.isNotEmpty() && s >= 0.0 && e > s && !s.isNaN() && !e.isNaN()) out.add(SubtitleLine(text, s, e))
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return out
    }

    fun loadStyle(c: Context): SubtitleStyle? {
        val raw = prefs(c).getString(KEY_STYLE, null) ?: return null
        return try {
            val o = JSONObject(raw)
            val style = SubtitleStyle()
            style.fontSizeSp = o.optInt("size", 32).coerceIn(12, 96)
            style.textColor = o.optInt("color", Color.WHITE)
            style.position = try {
                SubtitlePosition.valueOf(o.getString("position"))
            } catch (_: Exception) {
                SubtitlePosition.BOTTOM_CENTER
            }
            style.effect = try {
                SubtitleEffect.valueOf(o.getString("effect"))
            } catch (_: Exception) {
                SubtitleEffect.NONE
            }
            val second = o.optString("second", "")
            style.secondScript = if (second.isEmpty()) null else try {
                AncientScript.valueOf(second)
            } catch (_: Exception) {
                null
            }
            style.bold = o.optBoolean("bold", false)
            style.outlineColor = o.optInt("outlineColor", Color.BLACK)
            style.outlineSize = o.optInt("outlineSize", 3).coerceIn(0, 10)
            style.shadowSize = o.optInt("shadowSize", 1).coerceIn(0, 8)
            style.boxEnabled = o.optBoolean("box", false)
            style.boxColor = o.optInt("boxColor", Color.argb(170, 0, 0, 0))
            style.marginPercent = o.optInt("margin", 6).coerceIn(0, 30)
            style
        } catch (_: Exception) {
            null
        }
    }
}
