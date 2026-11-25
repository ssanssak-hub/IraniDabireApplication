package com.example.persianfontkeyboard.physical

import android.content.Context
import com.example.persianfontkeyboard.AppLang

/** تنظیمات «پشتیبانی از کیبورد و ماوس فیزیکی». */
object PhysicalInputPrefs {
    private const val PREFS = "physical_input_prefs"

    private const val K_ENABLED = "enabled"
    private const val K_PERSIAN_LAYOUT = "persian_layout"
    private const val K_PERSIAN_ACTIVE = "persian_active"
    private const val K_SWITCH = "switch_shortcut"
    private const val K_ZWNJ = "zwnj_shift_space"
    private const val K_DIGITS = "persian_digits"
    private const val K_HIDE_SOFT = "hide_soft_keyboards"
    private const val K_TOAST = "toast_on_switch"
    private const val K_POINTER = "pointer_shape"

    private const val K_VR = "vr_enabled"
    private const val K_VR_KEYS = "vr_keys"
    private const val K_VR_STYLE = "vr_cursor_style"
    private const val K_VR_SIZE = "vr_cursor_size"
    private const val K_VR_COLOR = "vr_cursor_color"
    private const val K_VR_SENS = "vr_mouse_sens"
    private const val K_VR_INVERT = "vr_invert_y"
    private const val K_VR_LOOK = "vr_mouse_look"
    private const val K_VR_WHEEL = "vr_wheel_walk"
    private const val K_VR_WHEEL_INV = "vr_wheel_invert"
    private const val K_VR_SWAP = "vr_swap_buttons"
    private const val K_VR_XR_AIM = "vr_xr_mouse_aim"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    // ───────────── کلی ─────────────

    /** کلید اصلی: خاموش = هیچ‌کدام از قابلیت‌های این بخش اثر ندارد و اندروید مثل قبل رفتار می‌کند. */
    fun enabled(c: Context): Boolean = p(c).getBoolean(K_ENABLED, true)
    fun setEnabled(c: Context, on: Boolean) { p(c).edit().putBoolean(K_ENABLED, on).apply() }

    // ───────────── کیبورد ─────────────

    /** چیدمان فارسی روی کیبورد فیزیکی (روشن = با میان‌بر می‌شود بین فارسی و انگلیسی عوض کرد). */
    fun persianLayout(c: Context): Boolean = p(c).getBoolean(K_PERSIAN_LAYOUT, true)
    fun setPersianLayout(c: Context, on: Boolean) { p(c).edit().putBoolean(K_PERSIAN_LAYOUT, on).apply() }

    /** الان فارسی می‌نویسد؟ پیش‌فرض: اگر زبان برنامه فارسی است بله. */
    fun persianActive(c: Context): Boolean = p(c).getBoolean(K_PERSIAN_ACTIVE, !AppLang.isEnglish)
    fun setPersianActive(c: Context, on: Boolean) { p(c).edit().putBoolean(K_PERSIAN_ACTIVE, on).apply() }

    fun switchShortcut(c: Context): SwitchShortcut = SwitchShortcut.fromKey(p(c).getString(K_SWITCH, null))
    fun setSwitchShortcut(c: Context, s: SwitchShortcut) { p(c).edit().putString(K_SWITCH, s.key).apply() }

    /** Shift+Space = نیم‌فاصله (ZWNJ) */
    fun zwnjOnShiftSpace(c: Context): Boolean = p(c).getBoolean(K_ZWNJ, true)
    fun setZwnjOnShiftSpace(c: Context, on: Boolean) { p(c).edit().putBoolean(K_ZWNJ, on).apply() }

    /** ارقام فارسی (۱۲۳) به‌جای لاتین، در چیدمان فارسی */
    fun persianDigits(c: Context): Boolean = p(c).getBoolean(K_DIGITS, true)
    fun setPersianDigits(c: Context, on: Boolean) { p(c).edit().putBoolean(K_DIGITS, on).apply() }

    /** با کیبورد فیزیکی، کیبورد اپلیکیشن و کیبورد گوشی خودکار پنهان شوند. */
    fun hideSoftKeyboards(c: Context): Boolean = p(c).getBoolean(K_HIDE_SOFT, true)
    fun setHideSoftKeyboards(c: Context, on: Boolean) { p(c).edit().putBoolean(K_HIDE_SOFT, on).apply() }

    fun toastOnSwitch(c: Context): Boolean = p(c).getBoolean(K_TOAST, true)
    fun setToastOnSwitch(c: Context, on: Boolean) { p(c).edit().putBoolean(K_TOAST, on).apply() }

    // ───────────── ماوس ─────────────

    /** شکل نشانگر ماوس در صفحه‌های عادی: ۰ پیش‌فرض سیستم، ۱ پیکان، ۲ دست، ۳ هدف‌گیر */
    fun pointerShape(c: Context): Int = p(c).getInt(K_POINTER, 0).coerceIn(0, 3)
    fun setPointerShape(c: Context, v: Int) { p(c).edit().putInt(K_POINTER, v.coerceIn(0, 3)).apply() }

    // ───────────── تالار کتیبه‌ها (VR) ─────────────

    /** کیبورد و ماوس فیزیکی در تالار VR */
    fun vrEnabled(c: Context): Boolean = p(c).getBoolean(K_VR, true)
    fun setVrEnabled(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR, on).apply() }

    /** کلیدهای میان‌بر تالار (W A S D، Q E، فاصله، Esc، اعداد…) */
    fun vrKeys(c: Context): Boolean = p(c).getBoolean(K_VR_KEYS, true)
    fun setVrKeys(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_KEYS, on).apply() }

    fun vrCursorStyle(c: Context): VrCursorStyle = VrCursorStyle.fromKey(p(c).getInt(K_VR_STYLE, VrCursorStyle.RING.key))
    fun setVrCursorStyle(c: Context, s: VrCursorStyle) { p(c).edit().putInt(K_VR_STYLE, s.key).apply() }

    /** اندازهٔ نشانگر: ۱ تا ۱۰ */
    fun vrCursorSize(c: Context): Int = p(c).getInt(K_VR_SIZE, 5).coerceIn(1, 10)
    fun setVrCursorSize(c: Context, v: Int) { p(c).edit().putInt(K_VR_SIZE, v.coerceIn(1, 10)).apply() }

    fun vrCursorColor(c: Context): Int = p(c).getInt(K_VR_COLOR, 0).coerceIn(0, VrCursorPalette.colors.size - 1)
    fun setVrCursorColor(c: Context, v: Int) { p(c).edit().putInt(K_VR_COLOR, v.coerceIn(0, VrCursorPalette.colors.size - 1)).apply() }

    /** حساسیت ماوس برای چرخاندن نگاه: ۱ تا ۱۰ */
    fun vrSensitivity(c: Context): Int = p(c).getInt(K_VR_SENS, 5).coerceIn(1, 10)
    fun setVrSensitivity(c: Context, v: Int) { p(c).edit().putInt(K_VR_SENS, v.coerceIn(1, 10)).apply() }

    fun vrInvertY(c: Context): Boolean = p(c).getBoolean(K_VR_INVERT, false)
    fun setVrInvertY(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_INVERT, on).apply() }

    /** با ورود به تالار، ماوس مستقیم نگاه را بچرخاند (نشانگر قفل می‌شود؛ با Tab یا کلیک وسط برمی‌گردد) */
    fun vrStartMouseLook(c: Context): Boolean = p(c).getBoolean(K_VR_LOOK, false)
    fun setVrStartMouseLook(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_LOOK, on).apply() }

    /** چرخ ماوس = راه رفتن جلو و عقب */
    fun vrWheelWalk(c: Context): Boolean = p(c).getBoolean(K_VR_WHEEL, true)
    fun setVrWheelWalk(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_WHEEL, on).apply() }

    fun vrWheelInvert(c: Context): Boolean = p(c).getBoolean(K_VR_WHEEL_INV, false)
    fun setVrWheelInvert(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_WHEEL_INV, on).apply() }

    /** ماوس چپ‌دست: دکمهٔ راست = انتخاب، چپ = بستن کارت */
    fun vrSwapButtons(c: Context): Boolean = p(c).getBoolean(K_VR_SWAP, false)
    fun setVrSwapButtons(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_SWAP, on).apply() }

    /** در هدست‌های OpenXR، ماوس یک نشانگر شناور دارد (نسبت به جهت سر) */
    fun vrXrMouseAim(c: Context): Boolean = p(c).getBoolean(K_VR_XR_AIM, true)
    fun setVrXrMouseAim(c: Context, on: Boolean) { p(c).edit().putBoolean(K_VR_XR_AIM, on).apply() }

    /** نام فارسی/انگلیسی شکل‌ها و میان‌برها برای صفحهٔ تنظیمات */
    fun switchTitle(s: SwitchShortcut): String = when (s) {
        SwitchShortcut.ALT_SHIFT -> "Alt + Shift"
        SwitchShortcut.CTRL_SHIFT -> "Ctrl + Shift"
        SwitchShortcut.CTRL_SPACE -> AppLang.t("Ctrl + Space (ممکن است سیستم آن را بگیرد)", "Ctrl + Space (the system may take it)")
        SwitchShortcut.CAPS_LOCK -> "Caps Lock"
        SwitchShortcut.NONE -> AppLang.t("بدون میان‌بر", "No shortcut")
    }

    fun cursorStyleTitle(s: VrCursorStyle): String = when (s) {
        VrCursorStyle.DOT -> AppLang.t("نقطه", "Dot")
        VrCursorStyle.RING -> AppLang.t("حلقه", "Ring")
        VrCursorStyle.CROSS -> AppLang.t("ضربدر", "Crosshair")
        VrCursorStyle.ARROW -> AppLang.t("پیکان", "Arrow")
    }

    fun cursorColorTitle(i: Int): String {
        val k = i.coerceIn(0, VrCursorPalette.colors.size - 1)
        return AppLang.t(VrCursorPalette.namesFa[k], VrCursorPalette.namesEn[k])
    }

    fun pointerShapeTitle(v: Int): String = when (v) {
        1 -> AppLang.t("پیکان", "Arrow")
        2 -> AppLang.t("دست", "Hand")
        3 -> AppLang.t("هدف‌گیر", "Crosshair")
        else -> AppLang.t("پیش‌فرض سیستم", "System default")
    }
}
