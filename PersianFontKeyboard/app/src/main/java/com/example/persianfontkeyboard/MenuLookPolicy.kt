package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context

/**
 * «اولویت در تداخل»؛ برای هر بخش از برنامه که کاربر ظاهر منو اصلی را رویش تیک زده است.
 *
 * یک بخش ممکن است همزمان سه چیز داشته باشد که با هم تداخل می‌کنند:
 *  ۱) ظاهر منو اصلی (فونت، رنگ، افکت، قلم زیر متن و حرکت‌هایش)،
 *  ۲) تم اپلیکیشن (رنگ‌ها و لایهٔ زندهٔ تم متحرک / سه‌بعدی / چندرسانه‌ای که روی صفحه می‌نشیند)،
 *  ۳) انیمیشن و ظاهر خودِ همان بخش (مثلاً افکت ورود زیرنویس که کاربر در ساخت زیرنویس انتخاب کرده).
 *
 * کاربر برای هر بخش تعیین می‌کند کدام اجرا شود.
 */
enum class LookPriority(val key: String, val title: String, val description: String) {
    BOTH(
        "both", AppLang.t("هر سه با هم (پیش‌فرض)", "All three together (default)"),
        AppLang.t("ظاهر منو اصلی، لایهٔ تم اپلیکیشن و انیمیشن خود این بخش هر سه اجرا می‌شوند؛ مثل همیشه.", "The main menu look, the app theme layer and this section's own animation all run, as always.")
    ),
    MENU(
        "menu", AppLang.t("ظاهر منو اصلی", "Main menu look"),
        AppLang.t("ظاهر منو اصلی (با حرکت‌هایش) اجرا می‌شود. لایهٔ زندهٔ تم و انیمیشن خود این بخش در این بخش اجرا نمی‌شوند.", "The main menu look (with its motions) runs. The live theme layer and this section's own animation don't run in this section.")
    ),
    THEME(
        "theme", AppLang.t("تم اپلیکیشن", "App theme"),
        AppLang.t("فقط تم اپلیکیشن اجرا می‌شود. ظاهر منو اصلی روی این بخش اعمال نمی‌شود و انیمیشن خود بخش هم کنار می‌رود.", "Only the app theme runs. The main menu look isn't applied to this section and the section's own animation is set aside.")
    ),
    OWN(
        "own", AppLang.t("انیمیشن و ظاهر خود این بخش", "This section's own animation and look"),
        AppLang.t("انیمیشن و افکت‌های خود این بخش دست‌نخورده اجرا می‌شوند. فقط ظاهر ثابت منو (فونت، رنگ، اندازه، سایه) ", "This section's own animations and effects run untouched. Only the menu's fixed look (font, color, size, shadow) ") +
            AppLang.t("اعمال می‌شود؛ حرکت‌های منو و لایهٔ زندهٔ تم در این بخش اجرا نمی‌شوند.", "is applied; the menu's motions and the theme's live layer don't run in this section.")
    );

    companion object {
        fun fromKey(key: String?): LookPriority = values().firstOrNull { it.key == key } ?: BOTH
    }
}

object MenuLookPolicy {

    private const val PREFS = "main_menu_policy_prefs"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ------------------------------------------------------------------
    // ذخیره و خواندن
    // ------------------------------------------------------------------

    /** اولویتی که کاربر برای [target] ذخیره کرده است (پیش‌فرض [LookPriority.BOTH]). */
    fun stored(c: Context, target: MenuTarget): LookPriority =
        LookPriority.fromKey(prefs(c).getString(target.key, null))

    fun set(c: Context, target: MenuTarget, priority: LookPriority) {
        prefs(c).edit().apply {
            if (priority == LookPriority.BOTH) remove(target.key) else putString(target.key, priority.key)
        }.apply()
    }

    /** همهٔ اولویت‌ها را به «هر سه با هم» برمی‌گرداند. */
    fun resetAll(c: Context) {
        prefs(c).edit().clear().apply()
    }

    // ------------------------------------------------------------------
    // پرسش‌هایی که بخش‌های برنامه از آن‌ها استفاده می‌کنند
    // ------------------------------------------------------------------

    /** آیا ظاهر منو (ثابت: فونت، رنگ، اندازه، سایه، جعبه) روی [target] اعمال شود؟ */
    fun menuLookAllowed(c: Context, target: MenuTarget): Boolean = stored(c, target) != LookPriority.THEME

    /** آیا حرکت‌های ظاهر منو (افکت متحرک، قلم متحرک، حرکت رنگ) روی [target] اجرا شود؟ */
    fun menuMotionAllowed(c: Context, target: MenuTarget): Boolean =
        stored(c, target).let { it == LookPriority.BOTH || it == LookPriority.MENU }

    /** آیا انیمیشن مخصوصِ خودِ بخش [target] اجرا شود؟ بخش‌ها پیش از شروع انیمیشن خودشان این را می‌پرسند. */
    fun ownAnimationAllowed(c: Context, target: MenuTarget): Boolean =
        stored(c, target).let { it == LookPriority.BOTH || it == LookPriority.OWN }

    /**
     * آیا لایهٔ زندهٔ تم (متحرک، سه‌بعدی، چندرسانه‌ای) روی [activity] پنهان شود؟
     * فقط وقتی که این صفحه با [MainMenuApply.attach] ثبت شده، کاربر ظاهر منو را رویش تیک زده
     * و اولویت را روی «ظاهر منو» یا «خود بخش» گذاشته باشد.
     */
    fun themeOverlayHidden(activity: Activity): Boolean {
        val target = MainMenuApply.screenTarget(activity) ?: return false
        if (!MainMenuSettings.isTargetTicked(activity, target)) return false
        return stored(activity, target).let { it == LookPriority.MENU || it == LookPriority.OWN }
    }

    /** پس از تغییر اولویت‌ها، لایهٔ تمِ صفحهٔ فعلی را تازه می‌کند (صفحه‌های دیگر هنگام بازگشت تازه می‌شوند). */
    fun refreshOverlays(activity: Activity) {
        AnimatedThemeManager.applyToActivity(activity)
        MultimediaThemeOverlay.applyToActivity(activity)
    }
}
