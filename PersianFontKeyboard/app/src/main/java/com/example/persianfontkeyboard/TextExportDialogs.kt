package com.example.persianfontkeyboard

import android.content.Context
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * پنجره‌های مشترکِ «خروجی متن» (عکس / PDF / DOCX) برای ویرایشگر اصلی و مبدل دبیره‌های باستانی،
 * تا هر دو دقیقاً یک رفتار و یک ظاهر داشته باشند.
 */
object TextExportDialogs {

    /** پنجرهٔ انتخاب پس‌زمینهٔ خروجی PDF / عکس / DOCX (با پیش‌نمایش هر پس‌زمینه). */
    fun chooseBackground(
        context: Context,
        prefKey: String = "export_bg",
        onTransparent: (() -> Unit)? = null,
        onChosen: (ExportBg) -> Unit
    ) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val lastId = prefs.getString(prefKey, null)
        val last = ExportBg.byId(lastId)
        val fg = TextColorManager.getColor(context)
        val d = context.resources.displayMetrics.density
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((16 * d).toInt(), (8 * d).toInt(), (16 * d).toInt(), (8 * d).toInt())
        }
        var dialog: androidx.appcompat.app.AlertDialog? = null
        if (onTransparent != null) {
            list.addView(TextView(context).apply {
                text = (if (lastId == "transparent") "✓ " else "") + AppLang.t("شفاف (بدون پس‌زمینه)", "Transparent (no background)")
                textSize = 14f
                setTextColor(fg)
                textDirection = AppLang.textDirection
                setPadding((4 * d).toInt(), (14 * d).toInt(), (4 * d).toInt(), (14 * d).toInt())
                setOnClickListener {
                    prefs.edit().putString(prefKey, "transparent").apply()
                    dialog?.dismiss()
                    onTransparent()
                }
            })
        }
        for (bg in ExportBg.values()) {
            if (onTransparent != null && bg == ExportBg.WHITE) continue
            if (bg == ExportBg.SHARED) continue
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
                setOnClickListener {
                    prefs.edit().putString(prefKey, bg.id).apply()
                    dialog?.dismiss()
                    onChosen(bg)
                }
            }
            val thumb = ImageView(context).apply {
                setImageBitmap(ExportBackgrounds.thumbnail(context, bg, (180 * d).toInt(), (116 * d).toInt()))
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(android.graphics.Color.argb(40, 128, 128, 128))
                setPadding(1, 1, 1, 1)
            }
            row.addView(thumb, LinearLayout.LayoutParams((180 * d).toInt(), (116 * d).toInt()))
            row.addView(TextView(context).apply {
                text = (if (bg == last) "✓ " else "") + bg.title
                textSize = 14f
                setTextColor(fg)
                textDirection = AppLang.textDirection
                setPadding((12 * d).toInt(), 0, (12 * d).toInt(), 0)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            list.addView(row)
        }
        // تصاویر مشترک (با طراحی آزاد و رندر خودکار) و ۱۰۰ طرح آمادهٔ طراحی آزاد
        val act = context as? android.app.Activity
        if (act != null) {
            list.addView(TextView(context).apply {
                text = (if (last == ExportBg.SHARED) "✓ " else "") + AppLang.t(
                    "🖼 تصاویر من و طرح‌های آمادهٔ طراحی آزاد…",
                    "🖼 My images and Free design ready backgrounds…"
                )
                textSize = 14f
                setTextColor(fg)
                textDirection = AppLang.textDirection
                setPadding((4 * d).toInt(), (16 * d).toInt(), (4 * d).toInt(), (16 * d).toInt())
                setOnClickListener {
                    dialog?.dismiss()
                    SharedBackgrounds.showPicker(act, SharedBackgrounds.Config(
                        title = AppLang.t("پس‌زمینهٔ خروجی", "Output background"),
                        showImages = true,
                        showPresets = true,
                        onImage = { f ->
                            SharedBackgrounds.selectExportImage(context, f)
                            prefs.edit().putString(prefKey, ExportBg.SHARED.id).apply()
                            onChosen(ExportBg.SHARED)
                        },
                        onPreset = { id, _ ->
                            SharedBackgrounds.selectExportPreset(context, id)
                            prefs.edit().putString(prefKey, ExportBg.SHARED.id).apply()
                            onChosen(ExportBg.SHARED)
                        }
                    ))
                }
            })
        }
        // خوانایی متن روی عکس (تیرگی و تاری) و امضای خروجی؛ پنجره‌های جدا که این فهرست را نمی‌بندند
        if (act != null) {
            fun tool(text: String, click: () -> Unit) = TextView(context).apply {
                this.text = text
                textSize = 14f
                setTextColor(fg)
                textDirection = AppLang.textDirection
                setPadding((4 * d).toInt(), (14 * d).toInt(), (4 * d).toInt(), (14 * d).toInt())
                setOnClickListener { click() }
            }
            list.addView(tool(AppLang.t(
                "🎚 تیرگی و تاری عکس پس‌زمینه (برای خوانایی بهتر)…",
                "🎚 Photo darkening & blur (for readability)…"
            )) { SharedBackgrounds.showReadability(act) })
            list.addView(tool(
                (if (ExportSignature.load(context).enabled) "✓ " else "") + AppLang.t("✍ امضا / برند روی خروجی…", "✍ Output signature / brand…")
            ) { ExportSignature.showSettings(act) })
        }
        dialog = androidx.appcompat.app.AlertDialog.Builder(context)
            .setTitle(AppLang.t("پس‌زمینهٔ خروجی", "Output background"))
            .setView(ScrollView(context).apply { addView(list) })
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** انتخاب نوع DOCX: متن قابل ویرایش، یا تصویر صفحه‌ها با همان فونت دقیق. */
    fun chooseDocxMode(context: Context, onEditable: () -> Unit, onPicture: () -> Unit) {
        val items = arrayOf(
            AppLang.t(
                "متن قابل ویرایش در Word (فونت باید روی سیستم نصب باشد)",
                "Editable text in Word (the font must be installed on the computer)"
            ),
            AppLang.t(
                "عکس متن با همان فونت دقیق (صفحه‌های A4، قابل ویرایش نیست)",
                "Picture of the text with the exact same font (A4 pages, not editable)"
            )
        )
        androidx.appcompat.app.AlertDialog.Builder(context)
            .setTitle(AppLang.t("خروجی DOCX", "DOCX output"))
            .setItems(items) { _, which -> if (which == 0) onEditable() else onPicture() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
