package com.example.persianfontkeyboard.dictionary.vr

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.persianfontkeyboard.AncientScript
import org.json.JSONArray
import org.json.JSONObject

/** تنظیمات «تالار VR»؛ در همان فایل تنظیمات فرهنگ واژگان ذخیره می‌شود. */
object VrPrefs {
    private const val PREFS = "dictionary_prefs"
    private const val K_SCRIPT = "vr_script"
    private const val K_STEREO = "vr_stereo"
    private const val K_LENS = "vr_lens"
    private const val K_IPD = "vr_ipd_mm"
    private const val K_DWELL = "vr_dwell_ms"
    private const val K_FREE_WALK = "vr_free_walk"
    private const val K_CONTENT = "vr_content"
    private const val K_SEEN_HELP = "vr_seen_help"
    private const val K_IMMERSIVE = "vr_immersive_xr"
    private const val K_XR_SNAP = "vr_xr_snap_turn"
    private const val K_THEME = "vr_theme"
    private const val K_GAZE_FLOOR = "vr_gaze_floor"
    private const val K_AUTO_WALK = "vr_auto_walk"
    private const val K_WALK_SPEED = "vr_walk_speed"
    private const val K_WEATHER = "vr_weather"
    private const val K_ENV_AUTO = "vr_env_auto"
    private const val K_TIME_H = "vr_time_hour"
    private const val K_MINIMAP = "vr_minimap"
    private const val K_VOICE = "vr_voice"
    private const val K_BEST = "vr_game_best"
    private const val K_SFX = "vr_sfx"
    private const val K_BOB = "vr_head_bob"
    private const val K_SFX_VOL = "vr_sfx_volume"
    private const val K_BREATH = "vr_breath"
    private const val K_BREATH_VOL = "vr_breath_volume"
    private const val K_MAP_X = "vr_map_x"
    private const val K_MAP_Y = "vr_map_y"
    private const val K_MAP_SIZE = "vr_map_size"
    private const val K_MAP_HINT = "vr_map_hint_seen"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun script(c: Context): AncientScript {
        val n = p(c).getString(K_SCRIPT, null)
        return AncientScript.values().firstOrNull { it.name == n } ?: AncientScript.OLD_PERSIAN
    }
    fun setScript(c: Context, s: AncientScript) { p(c).edit().putString(K_SCRIPT, s.name).apply() }

    /** true = حالت عینک (دو چشمی)؛ false = نمایش ۳بعدی روی یک صفحه. پیش‌فرض: روی هدست‌های مستقل، نمایش ۳بعدی. */
    fun stereo(c: Context): Boolean = p(c).getBoolean(K_STEREO, false)
    fun setStereo(c: Context, on: Boolean) { p(c).edit().putBoolean(K_STEREO, on).apply() }

    /** شدت اعوجاج عدسی: ۰ تا ۱٫۲ */
    fun lens(c: Context): Float = p(c).getFloat(K_LENS, 0.6f).coerceIn(0f, 1.2f)
    fun setLens(c: Context, v: Float) { p(c).edit().putFloat(K_LENS, v.coerceIn(0f, 1.2f)).apply() }

    /** فاصلهٔ دو چشم (میلی‌متر) */
    fun ipdMm(c: Context): Int = p(c).getInt(K_IPD, 63).coerceIn(50, 75)
    fun setIpdMm(c: Context, v: Int) { p(c).edit().putInt(K_IPD, v.coerceIn(50, 75)).apply() }

    /** مدت نگاه‌کردن برای انتخاب (میلی‌ثانیه) */
    fun dwellMs(c: Context): Long = p(c).getInt(K_DWELL, 1400).coerceIn(600, 3000).toLong()
    fun setDwellMs(c: Context, v: Int) { p(c).edit().putInt(K_DWELL, v.coerceIn(600, 3000)).apply() }

    /** راه‌رفتن آزاد با جوی‌استیک / دسته؛ خاموش = فقط پرش‌های راحت با نقطه‌های کف. */
    fun freeWalk(c: Context): Boolean = p(c).getBoolean(K_FREE_WALK, true)
    fun setFreeWalk(c: Context, on: Boolean) { p(c).edit().putBoolean(K_FREE_WALK, on).apply() }

    /**
     * true = تالار واقعی OpenXR (غوطه‌ور کامل روی Meta Quest و هدست‌های OpenXR).
     * پیش‌فرض: روشن روی هدست‌های مستقل، خاموش روی گوشی.
     */
    fun immersive(c: Context): Boolean = p(c).getBoolean(K_IMMERSIVE, VrDevice.supportsOpenXr(c))
    fun setImmersive(c: Context, on: Boolean) { p(c).edit().putBoolean(K_IMMERSIVE, on).apply() }

    /** چرخش پله‌ای (۳۰ درجه) با استیک راست در حالت OpenXR؛ خاموش = چرخش نرم. */
    fun xrSnapTurn(c: Context): Boolean = p(c).getBoolean(K_XR_SNAP, true)
    fun setXrSnapTurn(c: Context, on: Boolean) { p(c).edit().putBoolean(K_XR_SNAP, on).apply() }

    /** تم تالار (کتابخانه، کاخ مرمرین، معبد شب‌ستاره، غار بلورین، باغ‌تالار). */
    fun theme(c: Context): VrTheme = VrTheme.fromKey(p(c).getString(K_THEME, null))
    fun setTheme(c: Context, t: VrTheme) { p(c).edit().putString(K_THEME, t.key).apply() }

    /** حالت عینک: به هر نقطهٔ کف نگاه کنید و صبر کنید تا به آنجا بروید. */
    fun gazeFloor(c: Context): Boolean = p(c).getBoolean(K_GAZE_FLOOR, true)
    fun setGazeFloor(c: Context, on: Boolean) { p(c).edit().putBoolean(K_GAZE_FLOOR, on).apply() }

    /** حالت عینک: لمس صفحه یا دکمه (وقتی چیزی زیر نگاه نیست) راه رفتن خودکار را روشن/خاموش می‌کند. */
    fun autoWalk(c: Context): Boolean = p(c).getBoolean(K_AUTO_WALK, true)
    fun setAutoWalk(c: Context, on: Boolean) { p(c).edit().putBoolean(K_AUTO_WALK, on).apply() }

    /** سرعت راه رفتن بر حسب دهم متر بر ثانیه (۸ تا ۴۰؛ پیش‌فرض ۱٫۷ م/ث). */
    fun walkSpeedDm(c: Context): Int = p(c).getInt(K_WALK_SPEED, 17).coerceIn(8, 40)
    fun setWalkSpeedDm(c: Context, v: Int) { p(c).edit().putInt(K_WALK_SPEED, v.coerceIn(8, 40)).apply() }

    /** آب‌وهوای تالار. */
    fun weather(c: Context): VrWeather = VrWeather.fromKey(p(c).getString(K_WEATHER, null))
    fun setWeather(c: Context, w: VrWeather) { p(c).edit().putString(K_WEATHER, w.key).apply() }

    /** چرخهٔ خودکار شبانه‌روز (هر ۴ دقیقه یک شبانه‌روز)؛ خاموش = ساعت ثابت. */
    fun envAuto(c: Context): Boolean = p(c).getBoolean(K_ENV_AUTO, true)
    fun setEnvAuto(c: Context, on: Boolean) { p(c).edit().putBoolean(K_ENV_AUTO, on).apply() }

    /** ساعت شروع (یا ساعت ثابت) تالار: ۰ تا ۲۳. */
    fun timeHour(c: Context): Int = p(c).getInt(K_TIME_H, 17).coerceIn(0, 23)
    fun setTimeHour(c: Context, h: Int) { p(c).edit().putInt(K_TIME_H, h.coerceIn(0, 23)).apply() }

    /** نقشهٔ کوچک و ردیاب مکان. */
    /** دکمه‌هایی که کاربر خواسته روی صفحهٔ بازی باشند (باقی فقط در ⚙ هستند). */
    fun hudButtons(c: Context): Set<String> = p(c).getStringSet("vr_hud_buttons", setOf("jump"))!!.toSet()
    fun setHudButtons(c: Context, ids: Set<String>) { p(c).edit().putStringSet("vr_hud_buttons", ids).apply() }

    fun minimap(c: Context): Boolean = p(c).getBoolean(K_MINIMAP, true)
    fun setMinimap(c: Context, on: Boolean) { p(c).edit().putBoolean(K_MINIMAP, on).apply() }

    /** راهنمای صوتی (خواندن واژه و ترجمه، بازی). */
    fun voice(c: Context): Boolean = p(c).getBoolean(K_VOICE, true)
    fun setVoice(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VOICE, on).apply() }

    /** لرزش ملایم سر با هر قدم (فقط نمایش عادی). */
    fun headBob(c: Context): Boolean = p(c).getBoolean(K_BOB, true)
    fun setHeadBob(c: Context, on: Boolean) { p(c).edit().putBoolean(K_BOB, on).apply() }

    /** صدای قدم‌ها و محیط (باد، باران، رعد). */
    fun sfx(c: Context): Boolean = p(c).getBoolean(K_SFX, true)
    fun setSfx(c: Context, on: Boolean) { p(c).edit().putBoolean(K_SFX, on).apply() }

    /** بلندی صدای قدم‌ها و محیط: ۰ تا ۱۰۰ (پیش‌فرض ۸۰). */
    fun sfxVolume(c: Context): Int = p(c).getInt(K_SFX_VOL, 80).coerceIn(0, 100)
    fun setSfxVolume(c: Context, v: Int) { p(c).edit().putInt(K_SFX_VOL, v.coerceIn(0, 100)).apply() }

    /** صدای نفس (آرام هنگام ایستادن، نفس‌نفس هنگام راه رفتن). */
    fun breath(c: Context): Boolean = p(c).getBoolean(K_BREATH, true)
    fun setBreath(c: Context, on: Boolean) { p(c).edit().putBoolean(K_BREATH, on).apply() }

    /** بلندی صدای نفس (نفس کشیدن و نفس‌نفس زدن): ۰ تا ۱۰۰ (پیش‌فرض ۷۰). */
    fun breathVolume(c: Context): Int = p(c).getInt(K_BREATH_VOL, 70).coerceIn(0, 100)
    fun setBreathVolume(c: Context, v: Int) { p(c).edit().putInt(K_BREATH_VOL, v.coerceIn(0, 100)).apply() }

    /** جای دلخواه نقشهٔ کوچک: کسر ۰..۱ از فضای خالی؛ [VrMapLayout.NO_POS] = پیش‌فرض (وسطِ بالا). */
    fun mapX(c: Context): Float = p(c).getFloat(K_MAP_X, VrMapLayout.NO_POS)
    fun mapY(c: Context): Float = p(c).getFloat(K_MAP_Y, VrMapLayout.NO_POS)
    fun setMapPos(c: Context, x: Float, y: Float) { p(c).edit().putFloat(K_MAP_X, x).putFloat(K_MAP_Y, y).apply() }
    fun resetMapPos(c: Context) { p(c).edit().remove(K_MAP_X).remove(K_MAP_Y).apply() }

    /** اندازهٔ نقشهٔ کوچک: ۰ کوچک، ۱ متوسط، ۲ بزرگ. */
    fun mapSize(c: Context): Int = p(c).getInt(K_MAP_SIZE, 0).coerceIn(0, 2)
    fun setMapSize(c: Context, v: Int) { p(c).edit().putInt(K_MAP_SIZE, v.coerceIn(0, 2)).apply() }

    /** راهنمای یک‌بارهٔ «نقشه را نگه دارید و بکشید». */
    fun mapHintSeen(c: Context): Boolean = p(c).getBoolean(K_MAP_HINT, false)
    fun setMapHintSeen(c: Context) { p(c).edit().putBoolean(K_MAP_HINT, true).apply() }

    /** بهترین امتیاز بازی «لوح درست را پیدا کن». */
    fun bestScore(c: Context): Int = p(c).getInt(K_BEST, 0)
    fun setBestScore(c: Context, v: Int) { p(c).edit().putInt(K_BEST, v).apply() }

    fun seenHelp(c: Context): Boolean = p(c).getBoolean(K_SEEN_HELP, false)
    fun setSeenHelp(c: Context) { p(c).edit().putBoolean(K_SEEN_HELP, true).apply() }

    // ───────── کتیبه‌های من ─────────

    private const val MAX_MINE = 24

    fun mine(c: Context): List<VrPanelSpec> {
        val raw = p(c).getString(K_CONTENT, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val out = ArrayList<VrPanelSpec>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val t = o.optString("t")
                if (t.isBlank()) continue
                out.add(VrPanelSpec(t, o.optString("s"), o.optString("fa"), o.optString("en"), o.optString("ph"), true))
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /** افزودن کتیبه‌ها (تازه‌ترین‌ها در ابتدا؛ تکراری‌ها حذف می‌شوند). */
    fun addMine(c: Context, items: List<VrPanelSpec>) {
        val merged = ArrayList<VrPanelSpec>()
        merged.addAll(items)
        for (old in mine(c)) if (merged.none { it.text == old.text && it.scriptName == old.scriptName }) merged.add(old)
        val arr = JSONArray()
        for (s in merged.take(MAX_MINE)) {
            arr.put(JSONObject().put("t", s.text).put("s", s.scriptName).put("fa", s.fa).put("en", s.en).put("ph", s.phonetic))
        }
        p(c).edit().putString(K_CONTENT, arr.toString()).apply()
    }

    fun clearMine(c: Context) { p(c).edit().remove(K_CONTENT).apply() }
}

/** تشخیص نوع دستگاه برای پیش‌فرض‌های بهتر. */
object VrDevice {
    /** هدست مستقل (مثل Meta Quest) که برنامهٔ اندرویدی را در پنجرهٔ ۲بعدی اجرا می‌کند. */
    fun isStandaloneHeadset(): Boolean {
        val m = Build.MANUFACTURER.orEmpty()
        val model = Build.MODEL.orEmpty()
        return m.equals("Oculus", ignoreCase = true) || m.equals("Meta", ignoreCase = true) ||
            model.startsWith("Quest", ignoreCase = true)
    }

    /**
     * آیا این دستگاه هدست واقعی است که OpenXR دارد؟ (ردیابی سر = ویژگی سیستمی هدست‌ها)
     * اگر نباشد هم می‌شود امتحان کرد؛ ولی ما گزینهٔ «واقعی» را فقط روی هدست‌ها پیشنهاد می‌دهیم.
     */
    fun supportsOpenXr(c: Context): Boolean {
        if (isStandaloneHeadset()) return true
        return try {
            c.packageManager.hasSystemFeature("android.hardware.vr.headtracking")
        } catch (_: Throwable) {
            false
        }
    }

    /** مقصد «ورود به تالار»: روی هدست و با گزینهٔ واقعی، تالار OpenXR؛ وگرنه تالار عادی/عینک. */
    fun hallIntent(c: Context): Intent =
        if (VrPrefs.immersive(c) && supportsOpenXr(c)) Intent(c, VrXrActivity::class.java)
        else Intent(c, VrHallActivity::class.java)
}
