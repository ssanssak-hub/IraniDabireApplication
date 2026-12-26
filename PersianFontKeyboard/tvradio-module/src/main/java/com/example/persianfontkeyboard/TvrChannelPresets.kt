package com.example.persianfontkeyboard

import android.content.Context
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.TranslateLangs
import com.example.persianfontkeyboard.translate.TranslateSettings
import org.json.JSONObject

/**
 * پیش‌تنظیم ترجمه/دوبلهٔ یک کانال. [mode] یکی از «off»، «subtitle»، «dub»، «learn» (همان پیش‌تنظیم‌های
 * `LiveTranslateSettings.applyPreset`)؛ [from] زبان گفتار کانال و [to] زبان مقصد؛ خالی = «مثل تنظیمات عمومی».
 */
data class TvrChannelPreset(val mode: String, val from: String = "", val to: String = "")

/** ذخیره‌سازی خالص (بدون اندروید؛ با TvrChannelPresetTest آزموده می‌شود). */
object TvrChannelPresetCodec {
    val modes = listOf("off", "subtitle", "dub", "learn")

    fun isValidMode(m: String) = m in modes

    fun encode(map: Map<String, TvrChannelPreset>): String {
        val o = JSONObject()
        for ((k, p) in map) {
            o.put(k, JSONObject().put("m", p.mode).put("f", p.from).put("t", p.to))
        }
        return o.toString()
    }

    fun decode(text: String?): Map<String, TvrChannelPreset> {
        if (text.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<String, TvrChannelPreset>()
        try {
            val o = JSONObject(text)
            for (k in o.keys()) {
                val e = o.optJSONObject(k) ?: continue
                val m = e.optString("m")
                if (!isValidMode(m)) continue
                out[k] = TvrChannelPreset(m, e.optString("f"), e.optString("t"))
            }
        } catch (_: Exception) {
        }
        return out
    }
}

/**
 * هر شبکه می‌تواند پیش‌تنظیم خودش را داشته باشد (مثلاً شبکهٔ عربی همیشه «عربی ← فارسی + دوبله» و شبکهٔ دیگر فقط زیرنویس).
 *
 * پیش‌تنظیم‌ها همان تنظیمات عمومی «ترجمه و دوبله» را موقتاً عوض می‌کنند؛ پیش از اولین تغییر یک عکس از تنظیمات
 * عمومی گرفته می‌شود و وقتی به کانالِ بدون پیش‌تنظیم می‌روید یا از پخش‌کننده بیرون می‌آیید، همان برمی‌گردد.
 * (اگر برنامه وسط کار بسته شود، عکس ذخیره می‌ماند و دفعهٔ بعد که پخش‌کننده باز شد برمی‌گردد.)
 */
object TvrChannelPresets {
    private const val PREFS = "sat_channel_presets"
    private const val KEY_MAP = "map"
    private const val KEY_SNAP = "snapshot"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(c: Context): Map<String, TvrChannelPreset> = TvrChannelPresetCodec.decode(prefs(c).getString(KEY_MAP, null))

    fun get(c: Context, key: String): TvrChannelPreset? = all(c)[key]

    fun set(c: Context, key: String, p: TvrChannelPreset?) {
        val m = LinkedHashMap(all(c))
        if (p == null) m.remove(key) else m[key] = p
        prefs(c).edit().putString(KEY_MAP, TvrChannelPresetCodec.encode(m)).apply()
    }

    // ------------------------------------------------------------------ عکس از تنظیمات عمومی

    private fun hasSnapshot(c: Context) = prefs(c).contains(KEY_SNAP)

    private fun saveSnapshot(c: Context) {
        val o = JSONObject()
            .put("place", TranslateSettings.placeEnabled(c, LiveTranslateSettings.PLACE))
            .put("placeTo", TranslateSettings.placeTarget(c, LiveTranslateSettings.PLACE))
            .put("file", LiveTranslateSettings.fileEnabled(c))
            .put("audio", LiveTranslateSettings.audioEnabled(c))
            .put("dub", LiveTranslateSettings.dubEnabled(c))
            .put("adv", LiveTranslateSettings.advDub(c))
            .put("any", LiveTranslateSettings.anyLanguage(c))
            .put("strict", LiveTranslateSettings.strictLanguage(c))
            .put("display", LiveTranslateSettings.display(c))
            .put("orig", LiveTranslateSettings.originalAudio(c))
            .put("fit", LiveTranslateSettings.dubFit(c))
            .put("ahead", LiveTranslateSettings.aheadEnabled(c))
            .put("speech", LiveTranslateSettings.speechLang(c))
        prefs(c).edit().putString(KEY_SNAP, o.toString()).apply()
    }

    /** تنظیمات عمومیِ عکس‌گرفته‌شده را برمی‌گرداند (اگر عکسی نباشد کاری نمی‌کند). */
    fun restore(c: Context) {
        val raw = prefs(c).getString(KEY_SNAP, null) ?: return
        try {
            val o = JSONObject(raw)
            TranslateSettings.setPlaceEnabled(c, LiveTranslateSettings.PLACE, o.optBoolean("place", true))
            TranslateSettings.setPlaceTarget(c, LiveTranslateSettings.PLACE, o.optString("placeTo"))
            LiveTranslateSettings.setFileEnabled(c, o.optBoolean("file"))
            LiveTranslateSettings.setAudioEnabled(c, o.optBoolean("audio"))
            LiveTranslateSettings.setDubEnabled(c, o.optBoolean("dub"))
            LiveTranslateSettings.setAdvDub(c, o.optBoolean("adv"))
            LiveTranslateSettings.setAnyLanguage(c, o.optBoolean("any"))
            LiveTranslateSettings.setStrictLanguage(c, o.optBoolean("strict", true))
            LiveTranslateSettings.setDisplay(c, o.optInt("display"))
            LiveTranslateSettings.setOriginalAudio(c, o.optInt("orig"))
            LiveTranslateSettings.setDubFit(c, o.optBoolean("fit", true))
            LiveTranslateSettings.setAheadEnabled(c, o.optBoolean("ahead", true))
            LiveTranslateSettings.setSpeechLang(c, o.optString("speech", "auto").ifBlank { "auto" })
        } catch (_: Exception) {
        }
        prefs(c).edit().remove(KEY_SNAP).apply()
    }

    /**
     * پیش‌تنظیم کانال [key] را اعمال می‌کند (اول تنظیمات عمومیِ قبلی برمی‌گردد تا پیش‌تنظیم کانال قبلی نماند).
     * true = این کانال پیش‌تنظیم دارد و اعمال شد؛ false = کانال پیش‌تنظیم ندارد و تنظیمات عمومی برقرار است.
     */
    fun applyFor(c: Context, key: String): Boolean {
        restore(c)
        val p = get(c, key) ?: return false
        saveSnapshot(c)
        LiveTranslateSettings.applyPreset(c, p.mode)
        if (p.from.isNotBlank()) LiveTranslateSettings.setSpeechLang(c, p.from)
        if (p.to.isNotBlank()) LiveTranslateSettings.setTarget(c, p.to)
        return true
    }

    // ------------------------------------------------------------------ متن و پنجره

    private fun modeLabel(mode: String): String = when (mode) {
        "off" -> AppLang.t("بدون ترجمه و دوبله", "No translation or dubbing")
        "subtitle" -> AppLang.t("فقط زیرنویس", "Subtitles only")
        "dub" -> AppLang.t("زیرنویس + دوبله", "Subtitles + dubbing")
        "learn" -> AppLang.t("دوزبانه (یادگیری)", "Bilingual (learning)")
        else -> mode
    }

    /** خلاصهٔ کوتاه، مثل «عربی ← فارسی + دوبله». */
    fun describe(p: TvrChannelPreset): String {
        val parts = ArrayList<String>()
        if (p.from.isNotBlank() || p.to.isNotBlank()) {
            val f = if (p.from.isBlank()) "…" else TranslateLangs.nameOf(p.from)
            val t = if (p.to.isBlank()) "…" else TranslateLangs.nameOf(p.to)
            parts.add(if (AppLang.isEnglish) "$f → $t" else "$f ← $t")
        }
        parts.add(modeLabel(p.mode))
        return parts.joinToString(" + ")
    }

    /** پنجرهٔ ساخت/تغییر/حذف پیش‌تنظیم کانال؛ [onChanged] بعد از ذخیره یا حذف صدا زده می‌شود. */
    fun showDialog(act: AppCompatActivity, item: StreamItem, onChanged: () -> Unit) {
        val cur = get(act, item.key)
        val dp = act.resources.displayMetrics.density
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (8 * dp).toInt(), (20 * dp).toInt(), (4 * dp).toInt())
        }
        fun label(t: String) = box.addView(TextView(act).apply { text = t; textSize = 12f; setPadding(0, (10 * dp).toInt(), 0, 0) })
        fun spinner(items: List<String>, sel: Int): Spinner = Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_item, items).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
            setSelection(sel.coerceIn(0, items.size - 1))
            box.addView(this)
        }

        box.addView(TextView(act).apply {
            text = AppLang.t(
                "این پیش‌تنظیم فقط وقتی «${item.name}» پخش می‌شود اعمال می‌شود؛ با رفتن به کانال دیگر یا بستن پخش‌کننده تنظیمات عمومی برمی‌گردد.",
                "This preset applies only while “${item.name}” plays; switching channel or closing the player restores your general settings."
            )
            textSize = 12f
        })

        label(AppLang.t("حالت", "Mode"))
        val modeKeys = listOf("") + TvrChannelPresetCodec.modes
        val modeItems = listOf(AppLang.t("بدون پیش‌تنظیم (تنظیمات عمومی)", "No preset (general settings)")) + TvrChannelPresetCodec.modes.map {
            when (it) {
                "off" -> "⛔ " + modeLabel(it)
                "subtitle" -> "💬 " + modeLabel(it)
                "dub" -> "🎙 " + modeLabel(it)
                else -> "🎓 " + modeLabel(it)
            }
        }
        val spMode = spinner(modeItems, modeKeys.indexOf(cur?.mode ?: ""))

        label(AppLang.t("زبان گفتار این کانال", "This channel's spoken language"))
        val fromCodes = listOf("", TranslateLangs.AUTO) + TranslateLangs.all.map { it.code }
        val fromItems = listOf(AppLang.t("مثل تنظیمات عمومی", "Same as general settings"), AppLang.t("تشخیص خودکار", "Auto-detect")) + TranslateLangs.all.map { it.name }
        val spFrom = spinner(fromItems, fromCodes.indexOf(cur?.from ?: ""))

        label(AppLang.t("ترجمه به", "Translate to"))
        val toCodes = listOf("") + TranslateLangs.all.map { it.code }
        val toItems = listOf(AppLang.t("مثل تنظیمات عمومی", "Same as general settings")) + TranslateLangs.all.map { it.name }
        val spTo = spinner(toItems, toCodes.indexOf(cur?.to ?: ""))

        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🎛 پیش‌تنظیم ترجمه و دوبلهٔ این کانال", "🎛 Translation & dubbing preset for this channel"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val mode = modeKeys[spMode.selectedItemPosition.coerceIn(0, modeKeys.size - 1)]
                if (mode.isEmpty()) set(act, item.key, null)
                else set(act, item.key, TvrChannelPreset(mode, fromCodes[spFrom.selectedItemPosition.coerceIn(0, fromCodes.size - 1)], toCodes[spTo.selectedItemPosition.coerceIn(0, toCodes.size - 1)]))
                onChanged()
            }
            .setNeutralButton(if (cur != null) AppLang.t("حذف پیش‌تنظیم", "Remove preset") else null) { _, _ ->
                set(act, item.key, null)
                onChanged()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
