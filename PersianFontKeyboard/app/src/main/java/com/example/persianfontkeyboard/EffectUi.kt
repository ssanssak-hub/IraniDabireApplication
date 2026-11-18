package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

/** پخش افکت تمام‌صفحه + یادداشتِ «این پیام قبلاً پخش شده» (تا با باز کردن دوبارهٔ صفحه تکرار نشود). */
object EffectPlayer {

    private const val PREFS = "message_effects"
    private const val KEY_PLAYED = "played"
    private const val KEY_AUTO = "auto_incoming"
    private const val MAX_PLAYED = 300

    private val playedMem = LinkedHashSet<String>()
    private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized private fun ensureLoaded(c: Context) {
        if (loaded) return
        loaded = true
        prefs(c).getString(KEY_PLAYED, "").orEmpty().split(',').filter { it.isNotBlank() }.forEach { playedMem.add(it) }
    }

    @Synchronized fun wasPlayed(c: Context, id: String): Boolean {
        ensureLoaded(c)
        return id in playedMem
    }

    @Synchronized fun markPlayed(c: Context, id: String) {
        ensureLoaded(c)
        if (id.isBlank() || !playedMem.add(id)) return
        while (playedMem.size > MAX_PLAYED) playedMem.remove(playedMem.first())
        prefs(c).edit().putString(KEY_PLAYED, playedMem.joinToString(",")).apply()
    }

    /** پخش خودکار افکتِ پیام‌های دریافتیِ تازه (پیش‌فرض روشن). افکت پیام خودِ فرستنده همیشه پس از ارسال پخش می‌شود. */
    fun autoEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO, true)
    fun setAutoEnabled(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_AUTO, on).apply()

    /** اگر کاربر انیمیشن‌ها را در تنظیمات سیستم خاموش کرده باشد، افکتی پخش نمی‌شود. */
    fun canAnimate(c: Context): Boolean = try {
        Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (_: Exception) {
        true
    }

    /** افکت را روی کل صفحه پخش می‌کند؛ لمس‌ها از زیرش رد می‌شوند و خودش را برمی‌دارد. */
    fun play(activity: Activity, effect: String) {
        val e = MessageEffects.sanitize(effect)
        if (e.isEmpty() || activity.isFinishing || activity.isDestroyed || !canAnimate(activity)) return
        val host = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        for (i in host.childCount - 1 downTo 0) (host.getChildAt(i) as? EffectOverlayView)?.finishNow()
        host.addView(EffectOverlayView(activity, e), FrameLayout.LayoutParams(-1, -1))
    }
}

/** پنجره‌های انتخاب افکت پیام و واکنش، و نشانگر کوچک افکت کنار ساعت پیام (مشترک بین تالار و نظرهای واژه). */
object EffectUi {

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    private fun round(c: Context, fill: Int, radiusDp: Int) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(c, radiusDp).toFloat()
    }

    /**
     * نشانگر افکت: ایموجی ثابت (کوچک) کنار ساعت پیام؛ با لمس آن انیمیشن تمام‌صفحه پخش می‌شود.
     * ایموجی سفارشی/متحرک هم اینجا ثابت دیده می‌شود تا هنگام لمس متحرک شود.
     */
    fun badge(act: Activity, effect: String, sizeSp: Float = 13f): TextView = TextView(act).apply {
        text = EmojiText.render(act, effect, animate = false)
        textSize = sizeSp
        setPadding(dp(act, 3), 0, dp(act, 3), 0)
        contentDescription = AppLang.t("پخش افکت پیام", "Play message effect")
        setOnClickListener { EffectPlayer.play(act, effect) }
        AnimEmojiRender.bind(this)
    }

    /**
     * پنجرهٔ «افزودن افکت متحرک» (مثل تلگرام): ایموجی‌های سریع، «➕» برای هر ایموجی دیگر (از جمله ایموجی سفارشی/متحرک)،
     * حذف افکت فعلی و کلید «پخش خودکار افکت پیام‌های دریافتی».
     * [onPick] با ایموجی انتخابی صدا زده می‌شود؛ رشتهٔ خالی یعنی «بدون افکت».
     */
    fun pickEffect(act: Activity, current: String, onPick: (String) -> Unit) {
        if (act.isFinishing) return
        val face = EmojiFontManager.typeface(act)
        val textCol = TextColorManager.getColor(act)
        val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        val surface = ThemeManager.themeColor(act, R.attr.appBackground)
        val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)

        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 14), dp(act, 6), dp(act, 14), dp(act, 4))
        }
        root.addView(TextView(act).apply {
            text = AppLang.t(
                "ایموجی کنار ساعت پیام دیده می‌شود و با لمس آن، انیمیشن تمام‌صفحه پخش می‌شود.",
                "The emoji appears next to the message time; tapping it plays a full-screen animation."
            )
            textSize = 12f
            setTextColor(secondary)
            textDirection = AppLang.textDirection
        })

        var dlg: AlertDialog? = null
        fun cell(emo: String): TextView = TextView(act).apply {
            text = emo
            textSize = 28f
            typeface = face
            gravity = Gravity.CENTER
            setPadding(dp(act, 4), dp(act, 8), dp(act, 4), dp(act, 8))
            if (MessageEffects.sanitize(current) == emo) background = round(act, surface, 12).also { it.setStroke(dp(act, 2), accent) }
            setOnClickListener { dlg?.dismiss(); onPick(emo) }
        }
        MessageEffects.PRESETS.chunked(5).forEach { rowItems ->
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            rowItems.forEach { e -> row.addView(cell(e), LinearLayout.LayoutParams(0, -2, 1f).apply { margin(act, 2) }) }
            root.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 8) })
        }
        root.addView(TextView(act).apply {
            text = AppLang.t("➕ ایموجی دیگر (از جمله متحرک)", "➕ More emoji (including animated)")
            textSize = 13f
            setTextColor(textCol)
            gravity = Gravity.CENTER
            background = round(act, surface, 12)
            setPadding(dp(act, 10), dp(act, 10), dp(act, 10), dp(act, 10))
            setOnClickListener {
                dlg?.dismiss()
                EmojiPicker.show(act, null, closeOnPick = true, allowCustom = true) { picked ->
                    val ok = MessageEffects.sanitize(picked)
                    if (ok.isEmpty()) {
                        Toast.makeText(act, AppLang.t("این مورد را نمی‌شود افکت کرد (فقط ایموجی).", "This can't be used as an effect (emoji only)."), Toast.LENGTH_SHORT).show()
                    } else onPick(ok)
                }
            }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 10) })
        root.addView(CheckBox(act).apply {
            text = AppLang.t("پخش خودکار افکت پیام‌های دریافتی", "Auto-play effects of received messages")
            textSize = 12.5f
            setTextColor(textCol)
            isChecked = EffectPlayer.autoEnabled(act)
            setOnCheckedChangeListener { _, on -> EffectPlayer.setAutoEnabled(act, on) }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(act, 8) })

        val b = AlertDialog.Builder(act)
            .setTitle(AppLang.t("✨ افزودن افکت متحرک", "✨ Add an animated effect"))
            .setView(root)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        if (current.isNotEmpty()) b.setNeutralButton(AppLang.t("حذف افکت", "Remove effect")) { _, _ -> onPick("") }
        dlg = b.showStyled()
    }

    private fun LinearLayout.LayoutParams.margin(c: Context, v: Int) {
        setMargins(dp(c, v), dp(c, v), dp(c, v), dp(c, v))
    }

    /** پنجرهٔ واکنش به یک پیام/نظر: ایموجی‌های سریع و «➕» برای هر ایموجی دیگر، از جمله سفارشی و متحرک. */
    fun pickReaction(act: Activity, quick: List<String>, onPick: (String) -> Unit) {
        if (act.isFinishing) return
        val face = EmojiFontManager.typeface(act)
        val strip = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(act, 8), dp(act, 12), dp(act, 8), dp(act, 4))
        }
        var dlg: AlertDialog? = null
        for (emo in quick) {
            strip.addView(
                TextView(act).apply {
                    text = emo
                    textSize = 28f
                    typeface = face
                    gravity = Gravity.CENTER
                    setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6))
                    setOnClickListener { dlg?.dismiss(); onPick(emo) }
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }
        strip.addView(
            TextView(act).apply {
                text = "➕"
                textSize = 24f
                gravity = Gravity.CENTER
                setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6))
                setOnClickListener {
                    dlg?.dismiss()
                    EmojiPicker.show(act, null, closeOnPick = true, allowCustom = true) { picked -> onPick(picked) }
                }
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("واکنش", "React"))
            .setView(strip)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
