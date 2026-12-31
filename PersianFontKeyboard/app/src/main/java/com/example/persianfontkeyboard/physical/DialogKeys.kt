package com.example.persianfontkeyboard.physical

import android.app.Dialog
import androidx.appcompat.app.AlertDialog

/*
 * پنجره‌های دیالوگ پنجرهٔ جدا دارند؛ با این‌ها به‌جای show() چیدمان فارسیِ کیبورد فیزیکی
 * و میان‌بر تعویض زبان در کادرهای متنِ دیالوگ هم کار می‌کند. ظاهر دیالوگ تغییری نمی‌کند.
 */
fun Dialog.showPersian() {
    show()
    PhysicalInputHook.attachDialog(this)
}

fun AlertDialog.Builder.showPersian(): AlertDialog =
    show().also { PhysicalInputHook.attachDialog(it) }

fun android.app.AlertDialog.Builder.showPersian(): android.app.AlertDialog =
    show().also { PhysicalInputHook.attachDialog(it) }
