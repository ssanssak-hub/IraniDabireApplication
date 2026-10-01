package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** یک پریست ذخیره‌شده از استایل زیرنویس (اندازه، رنگ، مکان، افکت). */
data class SubtitlePreset(
    val name: String,
    val fontSizeSp: Int,
    val textColor: Int,
    val position: SubtitlePosition,
    val effect: SubtitleEffect
)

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
                        textColor = o.optInt("color", android.graphics.Color.WHITE),
                        position = position,
                        effect = effect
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
