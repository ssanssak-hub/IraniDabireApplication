package com.example.persianfontkeyboard

import android.content.ClipData
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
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
                contentDescription = AppLang.t("بازگشت", "Back")
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = AppLang.t("مقایسهٔ دبیره‌ها", "Compare scripts")
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        input = EditText(this).apply {
            hint = AppLang.t("یک نام یا واژه (فارسی یا لاتین)", "A name or word (Persian or Latin)")
            textDirection = AppLang.textDirection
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

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(10), 0, dp(10), dp(4))
        }
        btnRow.addView(
            Button(this).apply {
                text = AppLang.t("کپی همه", "Copy all")
                textSize = 12f
                setTextColor(color(R.attr.appOnAccent))
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appAccent))
                setOnClickListener { copyAll() }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(6) }
        )
        btnRow.addView(
            Button(this).apply {
                text = AppLang.t("کارت اشتراک", "Share card")
                textSize = 12f
                setTextColor(color(R.attr.appOnAccent))
                backgroundTintList = ColorStateList.valueOf(color(R.attr.appPrimary))
                setOnClickListener { shareCompareCard() }
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        results = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(16))
        }
        val scroll = ScrollView(this)
        scroll.addView(results, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.COMPARE_SCRIPTS)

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
        Toast.makeText(this, AppLang.t("$what کپی شد", "$what copied"), Toast.LENGTH_SHORT).show()
    }


    /** کارت تصویری قابل اشتراک از مقایسهٔ زندهٔ دبیره‌ها (فونت پیش‌فرض اپ). */
    private fun shareCompareCard() {
        val word = input.text.toString().trim()
        if (word.isEmpty() || lastAll.isEmpty()) {
            Toast.makeText(this, AppLang.t("ابتدا یک واژه بنویسید", "First write a word"), Toast.LENGTH_SHORT).show()
            return
        }
        val density = resources.displayMetrics.density
        val width = (360 * density).toInt().coerceAtLeast(720)
        val pad = (16 * density).toInt()
        val lineH = (28 * density).toInt()
        val titleH = (40 * density).toInt()
        val rows = lastAll.filter { it.second.isNotBlank() }
        if (rows.isEmpty()) {
            Toast.makeText(this, AppLang.t("نتیجهٔ قابل‌نمایش نیست", "The result can't be displayed"), Toast.LENGTH_SHORT).show()
            return
        }
        val height = pad * 2 + titleH + rows.size * lineH + pad
        val bmp = Bitmap.createBitmap(width, height.coerceAtLeast(200), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFFAFAFA.toInt())
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF1A237E.toInt()
            textSize = 18 * density
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }
        c.drawText(AppLang.t("مقایسهٔ دبیره: $word", "Script comparison: $word"), width / 2f, pad + 28 * density, titlePaint)
        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF455A64.toInt()
            textSize = 12 * density
            textAlign = Paint.Align.RIGHT
        }
        val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF212121.toInt()
            textSize = 16 * density
            typeface = glyphTypeface
            textAlign = Paint.Align.LEFT
        }
        var y = pad + titleH.toFloat()
        for ((script, converted) in rows) {
            c.drawText(script.title, width - pad.toFloat(), y + lineH * 0.65f, namePaint)
            val shown = AncientGlyphs.style(this, converted) { false }.toString()
            c.drawText(shown, pad.toFloat(), y + lineH * 0.7f, glyphPaint)
            y += lineH
            // separator
            val sep = Paint().apply { color = 0x22000000; strokeWidth = 1f }
            c.drawLine(pad.toFloat(), y - 4f, width - pad.toFloat(), y - 4f, sep)
        }
        try {
            val dir = File(cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "compare_${System.currentTimeMillis()}.png")
            FileOutputStream(file).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
            val uri = try {
                FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            } catch (_: Exception) {
                Uri.fromFile(file)
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, AppLang.t("مقایسهٔ دبیره برای «$word»", "Script comparison for “$word”"))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, AppLang.t("اشتراک کارت مقایسه", "Share comparison card")))
        } catch (e: Exception) {
            Toast.makeText(this, AppLang.t("خطا در ساخت کارت", "Error creating the card"), Toast.LENGTH_SHORT).show()
        } finally {
            if (!bmp.isRecycled) bmp.recycle()
        }
    }

    private fun copyAll() {
        if (lastAll.isEmpty()) {
            Toast.makeText(this, AppLang.t("ابتدا متنی بنویسید", "First write some text"), Toast.LENGTH_SHORT).show()
            return
        }
        clip(lastAll.joinToString("\n") { (s, t) -> "${s.title}: $t" }, AppLang.t("همهٔ نتیجه‌ها", "All results"))
    }

    private fun refresh() {
        val text = input.text.toString().trim()
        results.removeAllViews()
        lastAll = emptyList()
        if (text.isEmpty()) {
            results.addView(TextView(this).apply {
                this.text = AppLang.t("یک نام یا واژه بنویسید تا در همهٔ دبیره‌ها کنار هم دیده شود.", "Write a name or word to see it in all scripts side by side.")
                textSize = 12.5f
                setTextColor(textColor())
                textDirection = AppLang.textDirection
                setPadding(0, dp(12), 0, 0)
            })
            return
        }
        // اگر واژهٔ جستجوشده دست‌خط داشته باشد، کنار خود واژه (بالای همهٔ دبیره‌ها) نمایش داده می‌شود
        val hwHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        results.addView(
            hwHolder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(6) }
        )
        com.example.persianfontkeyboard.handwriting.HandwritingUi.fillText(
            this, hwHolder, listOf(text),
            com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.COMPARE,
            110, AppLang.t("دست‌خط واژه «$text»", "Handwriting of the word “$text”")
        )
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
                textDirection = AppLang.textDirection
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
                    this.text = AppLang.t("کپی", "Copy")
                    textSize = 11f
                    minHeight = 0
                    setOnClickListener { if (converted.isNotBlank()) clip(converted, AppLang.t("نتیجه", "Result")) }
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            row.addView(
                Button(this).apply {
                    this.text = AppLang.t("جدول این دبیره", "Table of this script")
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
