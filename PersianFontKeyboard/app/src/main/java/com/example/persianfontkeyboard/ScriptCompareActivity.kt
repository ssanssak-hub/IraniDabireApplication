package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * مقایسهٔ دبیره‌ها: یک نام یا واژه (فارسی یا لاتین) همزمان به همهٔ دبیره‌های باستانی تبدیل
 * و کنار هم نشان داده می‌شود. هر کارت دکمهٔ کپی دارد و «کپی همه» همهٔ نتیجه‌ها را با نام دبیره می‌دهد.
 */
class ScriptCompareActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_TEXT = "compare_text"
    }

    private lateinit var results: LinearLayout
    private lateinit var input: EditText
    private var glyphTypeface: Typeface = Typeface.DEFAULT
    private val scripts = AncientScript.values()
    private var lastAll: List<Pair<AncientScript, String>> = emptyList()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun textColor(): Int = TextColorManager.getColor(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        glyphTypeface = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = "بازگشت"
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = "مقایسهٔ دبیره‌ها"
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        input = EditText(this).apply {
            hint = "یک نام یا واژه (فارسی یا لاتین)"
            textDirection = View.TEXT_DIRECTION_RTL
            textSize = 16f
            maxLines = 3
            setTextColor(textColor())
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(10), dp(10), dp(10))
            setText(intent.getStringExtra(EXTRA_TEXT).orEmpty())
        }
        root.addView(
            input,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(10), dp(10), dp(10), dp(4)) }
        )

        root.addView(
            Button(this).apply {
                text = "کپی همهٔ نتیجه‌ها"
                textSize = 12f
                setTextColor(color(R.attr.appOnAccent))
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
                setOnClickListener { copyAll() }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(10), 0, dp(10), dp(4)) }
        )

        results = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(16))
        }
        val scroll = ScrollView(this)
        scroll.addView(results, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) = refresh()
        })
        refresh()
    }

    private fun clip(text: String, what: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("dabireh", text))
        Toast.makeText(this, "$what کپی شد", Toast.LENGTH_SHORT).show()
    }

    private fun copyAll() {
        if (lastAll.isEmpty()) {
            Toast.makeText(this, "ابتدا متنی بنویسید", Toast.LENGTH_SHORT).show()
            return
        }
        clip(lastAll.joinToString("\n") { (s, t) -> "${s.title}: $t" }, "همهٔ نتیجه‌ها")
    }

    private fun refresh() {
        val text = input.text.toString().trim()
        results.removeAllViews()
        lastAll = emptyList()
        if (text.isEmpty()) {
            results.addView(TextView(this).apply {
                this.text = "یک نام یا واژه بنویسید تا در همهٔ دبیره‌ها کنار هم دیده شود."
                textSize = 12.5f
                setTextColor(textColor())
                textDirection = View.TEXT_DIRECTION_RTL
                setPadding(0, dp(12), 0, 0)
            })
            return
        }
        val list = ArrayList<Pair<AncientScript, String>>()
        for (script in scripts) {
            val converted = try {
                ScriptConverter.convert(text, script)
            } catch (_: Exception) {
                ""
            }
            list.add(script to converted)

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(color(R.attr.appSurface))
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }
            card.addView(TextView(this).apply {
                this.text = script.title
                textSize = 12f
                setTypeface(Typeface.DEFAULT_BOLD)
                setTextColor(textColor())
                textDirection = View.TEXT_DIRECTION_RTL
            })
            card.addView(TextView(this).apply {
                this.text = if (converted.isBlank()) "—" else AncientGlyphs.style(this@ScriptCompareActivity, converted) { false }
                typeface = glyphTypeface
                textSize = 30f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                setPadding(0, dp(6), 0, dp(6))
            })
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                Button(this).apply {
                    this.text = "کپی"
                    textSize = 11f
                    minHeight = 0
                    setOnClickListener { if (converted.isNotBlank()) clip(converted, "نتیجه") }
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(
                Button(this).apply {
                    this.text = "جدول این دبیره"
                    textSize = 11f
                    minHeight = 0
                    setOnClickListener {
                        startActivity(
                            Intent(this@ScriptCompareActivity, AlphabetTableActivity::class.java)
                                .putExtra(AlphabetTableActivity.EXTRA_SCRIPT_INDEX, scripts.indexOf(script))
                        )
                    }
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(6) }
            )
            card.addView(row)
            results.addView(
                card,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = dp(6) }
            )
        }
        lastAll = list.filter { it.second.isNotBlank() }
    }
}
