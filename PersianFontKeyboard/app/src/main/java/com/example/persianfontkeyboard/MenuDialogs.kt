package com.example.persianfontkeyboard

import androidx.appcompat.app.AlertDialog

/**
 * جایگزین `Builder.show()` برای پنجره‌هایی که باید ظاهر «منو اصلی» را بگیرند.
 *
 * پنجره را نشان می‌دهد و اگر کاربر در «تنظیمات منو اصلی ← محل‌های اعمال» همان بخش را تیک زده باشد،
 * ظاهر منو را روی آن می‌نشاند؛ وگرنه دقیقاً مثل `show()` معمولی رفتار می‌کند (هزینهٔ اضافه ندارد).
 *
 * @param target بخشی که این پنجره به آن تعلق دارد. اگر ندهید، بخشِ صفحه‌ای که پنجره از آن باز شده
 *   ([MainMenuApply.attach]) برداشته می‌شود؛ پس همهٔ پنجره‌های یک صفحه خودکار هم‌ظاهر با همان صفحه می‌شوند.
 */
fun AlertDialog.Builder.showStyled(target: MenuTarget? = null): AlertDialog {
    val dialog = create()
    val resolved = target ?: MainMenuApply.screenTarget(context)
    if (resolved != null) MainMenuApply.show(dialog, resolved) else dialog.show()
    com.example.persianfontkeyboard.physical.PhysicalInputHook.attachDialog(dialog)
    return dialog
}

/**
 * مثل [showStyled] روی Builder، ولی برای پنجره‌ای که پیش‌تر با `create()` ساخته شده
 * (مثلاً وقتی بعد از ساختن، `setOnShowListener` یا دکمه‌ها را دستی تنظیم می‌کنید).
 */
fun AlertDialog.showStyled(target: MenuTarget? = null): AlertDialog {
    val resolved = target ?: MainMenuApply.screenTarget(context)
    if (resolved != null) MainMenuApply.show(this, resolved) else show()
    com.example.persianfontkeyboard.physical.PhysicalInputHook.attachDialog(this)
    return this
}
