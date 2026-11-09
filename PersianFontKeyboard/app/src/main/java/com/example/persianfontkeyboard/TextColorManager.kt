package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.Button
import android.widget.GridLayout
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog

/**
 * تنظیم مشترک رنگ متن برنامه.
 *
 * رنگ انتخاب‌شده در SharedPreferences نگهداری می‌شود تا متن فعلی، متن‌های
 * ذخیره‌شده‌ای که دوباره باز می‌شوند، کاراکترهای کیبورد و خروجی PDF/PNG
 * همگی از یک رنگ استفاده کنند.
 */
object TextColorManager {

    private const val PREFS = "app_prefs"
    private const val KEY_TEXT_COLOR = "text_color"

    data class ColorOption(
        val name: String,
        val color: Int?
    )

    private val options = listOf(
        ColorOption("پیش‌فرض", null),
        ColorOption("مشکی", Color.BLACK),
        ColorOption("سفید", Color.WHITE),
        ColorOption("قرمز", Color.rgb(211, 47, 47)),
        ColorOption("سبز", Color.rgb(46, 125, 50)),
        ColorOption("آبی", Color.rgb(25, 103, 210)),
        ColorOption("زرد", Color.rgb(251, 192, 45)),
        ColorOption("نارنجی", Color.rgb(239, 108, 0)),
        ColorOption("بنفش", Color.rgb(123, 31, 162)),
        ColorOption("صورتی", Color.rgb(216, 27, 96)),
        ColorOption("فیروزه‌ای", Color.rgb(0, 137, 123)),
        ColorOption("قهوه‌ای", Color.rgb(109, 76, 65)),
        ColorOption("خاکستری", Color.rgb(84, 110, 122))
    )

    /** رنگ‌های نام‌دار تنظیمات متن (بدون گزینهٔ «پیش‌فرض»)؛ برای استفادهٔ بخش‌های دیگر مثل منوی اصلی. */
    fun namedColors(): List<ColorOption> = options.filter { it.color != null }

    fun defaultColor(context: Context): Int =
        ThemeManager.themeColor(context, R.attr.appText)

    fun getColor(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (prefs.contains(KEY_TEXT_COLOR)) {
            prefs.getInt(KEY_TEXT_COLOR, defaultColor(context))
        } else {
            defaultColor(context)
        }
    }

    fun setColor(context: Context, color: Int?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .apply {
                if (color == null) remove(KEY_TEXT_COLOR)
                else putInt(KEY_TEXT_COLOR, color)
            }
            .apply()
    }

    fun showPicker(
        context: Context,
        currentColor: Int,
        onPickFromImage: (() -> Unit)? = null,
        extraColors: List<Int> = emptyList(),
        onColorSelected: (Int) -> Unit
    ) {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 8, 24, 8)
        }

        val grid = GridLayout(context).apply {
            columnCount = 4
            useDefaultMargins = true
        }

        fun swatchBackground(color: Int): GradientDrawable =
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 14f
                setColor(color)
                setStroke(
                    3,
                    if (color == currentColor) Color.DKGRAY else Color.TRANSPARENT
                )
            }

        for (option in options.drop(1)) {
            val view = View(context).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    val size = (58 * context.resources.displayMetrics.density).toInt()
                    width = size
                    height = size
                    setMargins(
                        (8 * context.resources.displayMetrics.density).toInt(),
                        (8 * context.resources.displayMetrics.density).toInt(),
                        (8 * context.resources.displayMetrics.density).toInt(),
                        (8 * context.resources.displayMetrics.density).toInt()
                    )
                }
                background = swatchBackground(option.color!!)
                contentDescription = option.name
                isClickable = true
                isFocusable = true
            }
            grid.addView(view)
        }

        // رنگ‌های استخراج‌شده از عکس کاربر
        if (extraColors.isNotEmpty()) {
            val label = android.widget.TextView(context).apply {
                text = "از روی عکس"
                setPadding(8, 12, 8, 4)
            }
            container.addView(label)
            val extraGrid = GridLayout(context).apply {
                columnCount = 4
                useDefaultMargins = true
            }
            for (c in extraColors) {
                val view = View(context).apply {
                    tag = c
                    layoutParams = GridLayout.LayoutParams().apply {
                        val size = (58 * context.resources.displayMetrics.density).toInt()
                        width = size; height = size
                        setMargins(
                            (8 * context.resources.displayMetrics.density).toInt(),
                            (8 * context.resources.displayMetrics.density).toInt(),
                            (8 * context.resources.displayMetrics.density).toInt(),
                            (8 * context.resources.displayMetrics.density).toInt()
                        )
                    }
                    background = swatchBackground(c)
                    isClickable = true
                    isFocusable = true
                }
                extraGrid.addView(view)
            }
            container.addView(extraGrid)
        }

        container.addView(grid)

        if (onPickFromImage != null) {
            container.addView(Button(context).apply {
                text = "پالت از روی عکس"
                setOnClickListener { onPickFromImage.invoke() }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }

        val defaultButton = Button(context).apply {
            text = "پیش‌فرض"
            setOnClickListener {
                val color = defaultColor(context)
                setColor(context, null)
                onColorSelected(color)
            }
        }
        container.addView(
            defaultButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )

        val dialog = AlertDialog.Builder(context)
            .setTitle("انتخاب رنگ متن")
            .setMessage("رنگ انتخاب‌شده روی متن، کاراکترهای کیبورد و خروجی PDF/عکس اعمال می‌شود.")
            .setView(container)
            .setNegativeButton("بستن", null)
            .create()

        // بستن دیالوگ بعد از انتخاب هر رنگ.
        for (i in 0 until grid.childCount) {
            grid.getChildAt(i).setOnClickListener {
                val option = options[i + 1]
                val color = option.color!!
                setColor(context, color)
                onColorSelected(color)
                dialog.dismiss()
            }
        }
        // رنگ‌های استخراج‌شده از عکس
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child is GridLayout && child !== grid) {
                for (j in 0 until child.childCount) {
                    val sw = child.getChildAt(j)
                    sw.setOnClickListener {
                        val c = sw.tag as? Int ?: return@setOnClickListener
                        setColor(context, c)
                        onColorSelected(c)
                        dialog.dismiss()
                    }
                }
            }
        }

        defaultButton.setOnClickListener {
            val color = defaultColor(context)
            setColor(context, null)
            onColorSelected(color)
            dialog.dismiss()
        }

        dialog.showStyled(MenuTarget.TEXT_SETTINGS)
    }
}
