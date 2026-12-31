package com.example.persianfontkeyboard.physical

import android.app.Activity
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang

/** پنجرهٔ راهنمای میان‌برها (کلید F1 در ویرایشگرها). */
object ShortcutHelp {

    fun studio(): String = AppLang.t(
        "استودیو ویرایش نگاره\n" +
            "Ctrl+Z / Ctrl+Y: واگرد / جلو\nCtrl+S: ذخیره\nCtrl+Shift+S: ذخیرهٔ پروژه\nCtrl+O: عکس جدید\nCtrl+T: متن تازه\nCtrl+V: چسباندن متن یا تصویر\n" +
            "Ctrl+D: کپی لایه\nDelete: حذف لایه\nF2: ویرایش متن\nTab: لایهٔ بعدی\nEsc: برداشتن انتخاب\n" +
            "جهت‌ها: جابه‌جایی (با Shift سریع‌تر)\n+ و −: اندازه\n[ و ]: چرخش\nPageUp / PageDown: ترتیب لایه\n" +
            "ماوس: چرخ = اندازه، Shift+چرخ = چرخش، Ctrl+چرخ = شفافیت، کلیک راست = منوی لایه، دوبار کلیک = ویرایش متن",
        "Image studio\n" +
            "Ctrl+Z / Ctrl+Y: undo / redo\nCtrl+S: save\nCtrl+Shift+S: save project\nCtrl+O: new photo\nCtrl+T: new text\nCtrl+V: paste text or image\n" +
            "Ctrl+D: duplicate layer\nDelete: remove layer\nF2: edit text\nTab: next layer\nEsc: deselect\n" +
            "Arrows: move (Shift = faster)\n+ and −: size\n[ and ]: rotate\nPageUp / PageDown: layer order\n" +
            "Mouse: wheel = size, Shift+wheel = rotate, Ctrl+wheel = opacity, right click = layer menu, double click = edit text"
    )

    fun stylus(): String = AppLang.t(
        "سامانه قلم نوری\n" +
            "Ctrl+Z / Ctrl+Y: برگرداندن / جلو\nCtrl+S: ذخیره در گالری\nCtrl+C: کپی تصویر صفحه\nCtrl+V: چسباندن تصویر در پس‌زمینه\n" +
            "Ctrl+N: صفحهٔ تازه\nCtrl+O: باز کردن عکس\nPageUp / PageDown: صفحهٔ قبل / بعد\n+ و −: ضخامت قلم\nE: پاک‌کن\nM: رسم قرینه\n0: نمایش کامل صفحه\n" +
            "ماوس: چرخ = جابه‌جایی، Shift+چرخ = افقی، Ctrl+چرخ = بزرگ‌نمایی، کشیدن با دکمهٔ راست یا وسط = جابه‌جایی",
        "Stylus system\n" +
            "Ctrl+Z / Ctrl+Y: undo / redo\nCtrl+S: save to gallery\nCtrl+C: copy page image\nCtrl+V: paste image as background\n" +
            "Ctrl+N: new page\nCtrl+O: open a photo\nPageUp / PageDown: previous / next page\n+ and −: pen size\nE: eraser\nM: mirror drawing\n0: fit page\n" +
            "Mouse: wheel = scroll, Shift+wheel = horizontal, Ctrl+wheel = zoom, right or middle drag = pan"
    )

    fun show(act: Activity, text: String = studio() + "\n\n" + stylus()) {
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("میان‌برهای کیبورد و ماوس", "Keyboard and mouse shortcuts"))
            .setMessage(text)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .show()
    }
}
