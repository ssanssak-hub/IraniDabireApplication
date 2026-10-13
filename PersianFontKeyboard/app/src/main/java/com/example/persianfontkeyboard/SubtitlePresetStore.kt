package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

/** یک پریست ذخیره‌شده از استایل زیرنویس (اندازه، رنگ، مکان، افکت، حاشیه، جعبه و ...). */
data class SubtitlePreset(
    val name: String,
    val fontSizeSp: Int,
    val textColor: Int,
    val position: SubtitlePosition,
    val effect: SubtitleEffect,
    val bold: Boolean = false,
    val outlineColor: Int = Color.BLACK,
    val outlineSize: Int = 3,
    val shadowSize: Int = 1,
    val boxEnabled: Boolean = false,
    val boxColor: Int = Color.argb(170, 0, 0, 0),
    val marginPercent: Int = 6
) {
    /** استایل زنده‌ای که از این پریست ساخته می‌شود (خط دوم دبیره حفظ نمی‌شود). */
    fun applyTo(style: SubtitleStyle) {
        style.fontSizeSp = fontSizeSp
        style.textColor = textColor
        style.position = position
        style.effect = effect
        style.bold = bold
        style.outlineColor = outlineColor
        style.outlineSize = outlineSize
        style.shadowSize = shadowSize
        style.boxEnabled = boxEnabled
        style.boxColor = boxColor
        style.marginPercent = marginPercent
    }

    companion object {
        fun from(name: String, s: SubtitleStyle) = SubtitlePreset(
            name, s.fontSizeSp, s.textColor, s.position, s.effect,
            s.bold, s.outlineColor, s.outlineSize, s.shadowSize, s.boxEnabled, s.boxColor, s.marginPercent
        )
    }
}

object SubtitlePresetStore {

    private const val PREFS = "subtitle_presets"
    private const val KEY_LIST = "list"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun list(c: Context): List<SubtitlePreset> {
        val raw = prefs(c).getString(KEY_LIST, null) ?: return emptyList()
        val result = mutableListOf<SubtitlePreset>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val position = try {
                    SubtitlePosition.valueOf(o.getString("position"))
                } catch (_: Exception) {
                    SubtitlePosition.BOTTOM_CENTER
                }
                val effect = try {
                    SubtitleEffect.valueOf(o.getString("effect"))
                } catch (_: Exception) {
                    SubtitleEffect.NONE
                }
                result.add(
                    SubtitlePreset(
                        name = o.getString("name"),
                        fontSizeSp = o.optInt("size", 32).coerceIn(12, 96),
                        textColor = o.optInt("color", Color.WHITE),
                        position = position,
                        effect = effect,
                        bold = o.optBoolean("bold", false),
                        outlineColor = o.optInt("outlineColor", Color.BLACK),
                        outlineSize = o.optInt("outlineSize", 3).coerceIn(0, 10),
                        shadowSize = o.optInt("shadowSize", 1).coerceIn(0, 8),
                        boxEnabled = o.optBoolean("box", false),
                        boxColor = o.optInt("boxColor", Color.argb(170, 0, 0, 0)),
                        marginPercent = o.optInt("margin", 6).coerceIn(0, 30)
                    )
                )
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return result
    }

    private fun write(c: Context, presets: List<SubtitlePreset>) {
        val arr = JSONArray()
        for (p in presets) {
            arr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("size", p.fontSizeSp)
                    .put("color", p.textColor)
                    .put("position", p.position.name)
                    .put("effect", p.effect.name)
                    .put("bold", p.bold)
                    .put("outlineColor", p.outlineColor)
                    .put("outlineSize", p.outlineSize)
                    .put("shadowSize", p.shadowSize)
                    .put("box", p.boxEnabled)
                    .put("boxColor", p.boxColor)
                    .put("margin", p.marginPercent)
            )
        }
        prefs(c).edit().putString(KEY_LIST, arr.toString()).apply()
    }

    /** اگر پریستی با همین نام باشد، جایگزین می‌شود. */
    fun save(c: Context, preset: SubtitlePreset) {
        val all = list(c).filter { it.name != preset.name }.toMutableList()
        all.add(preset)
        write(c, all)
    }

    fun delete(c: Context, name: String) {
        write(c, list(c).filter { it.name != name })
    }
}
