package com.example.persianfontkeyboard.stylus

import android.content.Context

/** همهٔ تنظیمات «سامانه قلم نوری»؛ هر تغییر بلافاصله ذخیره می‌شود. */
data class StylusSettings(
    val cfg: StylusConfig = StylusConfig(),
    val fingerMode: FingerMode = FingerMode.PAN,
    val buttonAction: ButtonAction = ButtonAction.ERASER,
    /** وقتی قلم نزدیک صفحه است، انگشت/کف دست نادیده گرفته شود. */
    val palmRejection: Boolean = true,
    /** ته قلم (TOOL_TYPE_ERASER) پاک‌کن باشد. */
    val eraserEndEnabled: Boolean = true,
    /** نشانگر شناور (Hover) بالای صفحه. */
    val hoverCursor: Boolean = true,
    /** لرزش کوتاه هنگام پاک‌کردن و انتخاب رنگ. */
    val haptics: Boolean = true,
    /** پس‌زمینهٔ بوم: ۰ سفید، ۱ کاغذ کرم، ۲ خط‌دار، ۳ شطرنجی، ۴ تیره */
    val paper: Int = 1,
    /** نمایش زندهٔ فشار/شیب/سرعت بالای بوم. */
    val showLiveStats: Boolean = true,
    /** حالت بدون تأخیر (requestUnbufferedDispatch). */
    val lowLatency: Boolean = true,
    /** وقتی قلم به صفحه می‌خورد، بدون تنظیم دستی به حالت «فقط قلم» برود. */
    val autoStylusOnly: Boolean = true,
    /** نوع پاک‌کنِ ته قلم و دکمهٔ قلم. */
    val eraserKind: EraserKind = EraserKind.PIXEL,
    /** تشخیص و صاف‌کردن شکل (خط، دایره، مستطیل) با نگه‌داشتن قلم در پایان خط. */
    val shapeSnap: Boolean = true,
    /** حرکات هوایی S-Pen سامسونگ (کلیک دکمه در هوا و تکان‌دادن قلم) با کتابخانهٔ S Pen Remote. */
    val airActions: Boolean = true,
    val airClick: AirAction = AirAction.UNDO,
    val airSwipeLeft: AirAction = AirAction.UNDO,
    val airSwipeRight: AirAction = AirAction.REDO,
    val airSwipeUp: AirAction = AirAction.SIZE_UP,
    val airSwipeDown: AirAction = AirAction.SIZE_DOWN
)

object StylusPrefs {
    private const val PREFS = "stylus_prefs"

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(c: Context): StylusSettings {
        val p = sp(c)
        val d = StylusSettings()
        val dc = d.cfg
        val cfg = StylusConfig(
            pen = StylusPenType.fromKey(p.getString("pen", dc.pen.key)),
            baseSize = p.getFloat("size", dc.baseSize).coerceIn(1f, 60f),
            color = p.getInt("color", dc.color),
            curve = PressureCurve.fromKey(p.getString("curve", dc.curve.key)),
            pressureSensitivity = p.getFloat("pSens", dc.pressureSensitivity).coerceIn(0f, 1f),
            minWidthRatio = p.getFloat("minW", dc.minWidthRatio).coerceIn(0.02f, 1f),
            maxWidthRatio = p.getFloat("maxW", dc.maxWidthRatio).coerceIn(1f, 6f),
            tiltSensitivity = p.getFloat("tSens", dc.tiltSensitivity).coerceIn(0f, 1f),
            smoothing = p.getFloat("smooth", dc.smoothing).coerceIn(0f, 0.92f),
            velocityThinning = p.getFloat("velThin", dc.velocityThinning).coerceIn(0f, 1f),
            customMaxPressure = p.getFloat("customMax", dc.customMaxPressure).coerceIn(0.05f, 1f),
            texture = p.getFloat("texture", dc.texture).coerceIn(0f, 1f)
        )
        return StylusSettings(
            cfg = cfg,
            fingerMode = FingerMode.fromKey(p.getString("finger", d.fingerMode.key)),
            buttonAction = ButtonAction.fromKey(p.getString("button", d.buttonAction.key)),
            palmRejection = p.getBoolean("palm", d.palmRejection),
            eraserEndEnabled = p.getBoolean("eraserEnd", d.eraserEndEnabled),
            hoverCursor = p.getBoolean("hover", d.hoverCursor),
            haptics = p.getBoolean("haptics", d.haptics),
            paper = p.getInt("paper", d.paper).coerceIn(0, 4),
            showLiveStats = p.getBoolean("liveStats", d.showLiveStats),
            lowLatency = p.getBoolean("lowLatency", d.lowLatency),
            autoStylusOnly = p.getBoolean("autoStylusOnly", d.autoStylusOnly),
            eraserKind = EraserKind.fromKey(p.getString("eraserKind", d.eraserKind.key)),
            shapeSnap = p.getBoolean("shapeSnap", d.shapeSnap),
            airActions = p.getBoolean("airActions", d.airActions),
            airClick = AirAction.fromKey(p.getString("airClick", null), d.airClick),
            airSwipeLeft = AirAction.fromKey(p.getString("airLeft", null), d.airSwipeLeft),
            airSwipeRight = AirAction.fromKey(p.getString("airRight", null), d.airSwipeRight),
            airSwipeUp = AirAction.fromKey(p.getString("airUp", null), d.airSwipeUp),
            airSwipeDown = AirAction.fromKey(p.getString("airDown", null), d.airSwipeDown)
        )
    }

    fun save(c: Context, s: StylusSettings) {
        val k = s.cfg
        sp(c).edit()
            .putString("pen", k.pen.key)
            .putFloat("size", k.baseSize)
            .putInt("color", k.color)
            .putString("curve", k.curve.key)
            .putFloat("pSens", k.pressureSensitivity)
            .putFloat("minW", k.minWidthRatio)
            .putFloat("maxW", k.maxWidthRatio)
            .putFloat("tSens", k.tiltSensitivity)
            .putFloat("smooth", k.smoothing)
            .putFloat("velThin", k.velocityThinning)
            .putFloat("customMax", k.customMaxPressure)
            .putFloat("texture", k.texture)
            .putString("finger", s.fingerMode.key)
            .putString("button", s.buttonAction.key)
            .putBoolean("palm", s.palmRejection)
            .putBoolean("eraserEnd", s.eraserEndEnabled)
            .putBoolean("hover", s.hoverCursor)
            .putBoolean("haptics", s.haptics)
            .putInt("paper", s.paper)
            .putBoolean("liveStats", s.showLiveStats)
            .putBoolean("lowLatency", s.lowLatency)
            .putBoolean("autoStylusOnly", s.autoStylusOnly)
            .putString("eraserKind", s.eraserKind.key)
            .putBoolean("shapeSnap", s.shapeSnap)
            .putBoolean("airActions", s.airActions)
            .putString("airClick", s.airClick.key)
            .putString("airLeft", s.airSwipeLeft.key)
            .putString("airRight", s.airSwipeRight.key)
            .putString("airUp", s.airSwipeUp.key)
            .putString("airDown", s.airSwipeDown.key)
            .apply()
    }

    /** بازگشت به پیش‌فرض‌ها (پریست‌های ذخیره‌شده و ترتیب صفحه‌ها حفظ می‌شود). */
    fun reset(c: Context): StylusSettings {
        val keep = sp(c).all.filterKeys { it == KEY_PRESETS || it.startsWith("pages_") }
        val e = sp(c).edit().clear()
        for ((k, v) in keep) when (v) {
            is String -> e.putString(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
        }
        e.apply()
        return StylusSettings()
    }

    const val KEY_PRESETS = "presets"

    fun loadPresets(c: Context): List<StylusPreset> =
        StylusPresetCodec.decodeAll(sp(c).getString(KEY_PRESETS, null))

    fun savePresets(c: Context, list: List<StylusPreset>) {
        sp(c).edit().putString(KEY_PRESETS, StylusPresetCodec.encodeAll(list)).apply()
    }

    internal fun prefs(c: Context) = sp(c)
}
