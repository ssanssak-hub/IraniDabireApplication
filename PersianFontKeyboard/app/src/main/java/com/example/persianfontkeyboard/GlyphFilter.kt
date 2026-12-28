package com.example.persianfontkeyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import java.util.WeakHashMap

/** گلیف‌های خالی فونت (نویسه‌ای که فونت اعلام کرده ولی شکلی ندارد) در کیبورد کم‌رنگ یا حذف می‌شوند. */
object GlyphFilter {

    const val NORMAL = 0
    const val DIM = 1
    const val HIDE = 2

    /** با هر تغییر تنظیم بالا می‌رود تا کیبوردهای باز دوباره چیده شوند. */
    @Volatile
    var version = 0
        private set

    private val cache = WeakHashMap<Typeface, HashMap<Int, Boolean>>()

    private fun prefs(c: Context) = c.getSharedPreferences("glyph_filter", Context.MODE_PRIVATE)

    @Volatile
    private var cachedMode = -1

    /** در هر کلید هنگام کشیدن خوانده می‌شود؛ پس در حافظه نگه داشته می‌شود. */
    fun mode(c: Context): Int =
        cachedMode.takeIf { it >= 0 } ?: prefs(c).getInt("mode", DIM).also { cachedMode = it }

    private fun setMode(c: Context, value: Int) {
        if (value == mode(c)) return
        prefs(c).edit().putInt("mode", value).apply()
        cachedMode = value
        version++
    }

    /** فاصله‌ها و نویسه‌های کنترلی (مثل نیم‌فاصله) ذاتاً بی‌شکل‌اند و «خالی» به حساب نمی‌آیند. */
    private fun invisibleByDesign(cp: Int): Boolean {
        val type = Character.getType(cp).toByte()
        return type == Character.SPACE_SEPARATOR || type == Character.FORMAT || type == Character.CONTROL ||
            type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR ||
            cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF || cp == 0x034F || cp == 0x115F || cp == 0x1160 || cp == 0x3164
    }

    internal fun measureBlank(paint: Paint, cp: Int, bounds: Rect): Boolean {
        if (invisibleByDesign(cp)) return false
        val s = String(Character.toChars(cp))
        if (!paint.hasGlyph(s)) return true
        paint.getTextBounds(s, 0, s.length, bounds)
        return bounds.isEmpty
    }

    @Synchronized
    fun isBlank(typeface: Typeface, cp: Int): Boolean =
        cache.getOrPut(typeface) { HashMap() }.getOrPut(cp) {
            val paint = Paint().apply { this.typeface = typeface; textSize = 64f }
            measureBlank(paint, cp, Rect())
        }

    fun showDialog(activity: Activity) {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val group = RadioGroup(activity)
        val labels = listOf(
            AppLang.t("نمایش عادی", "Show normally"),
            AppLang.t("کم‌رنگ کردن گلیف‌های خالی (با کد نویسه)", "Dim empty glyphs (with code point)"),
            AppLang.t("حذف گلیف‌های خالی از کیبورد", "Remove empty glyphs from the keyboard")
        )
        val current = mode(activity)
        labels.forEachIndexed { i, label ->
            group.addView(RadioButton(activity).apply { id = 100 + i; text = label; isChecked = i == current })
        }
        group.setOnCheckedChangeListener { _, id -> setMode(activity, id - 100) }
        val report = TextView(activity).apply {
            text = AppLang.t("در حال بررسی فونت فعلی…", "Checking the current font…")
            textSize = 12.5f
            setPadding(0, dp(10), 0, 0)
        }
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(group)
            addView(report)
        }
        var blankList = ""
        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("گلیف‌های خالی", "Empty glyphs"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("کپی فهرست خالی‌ها", "Copy empty list"), null)
            .create()
        dialog.showStyled(MenuTarget.FONT_MANAGER)
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.setOnClickListener {
            if (blankList.isEmpty()) return@setOnClickListener
            val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("empty glyphs", blankList))
            Toast.makeText(activity, AppLang.t("کپی شد", "Copied"), Toast.LENGTH_SHORT).show()
        }
        Thread {
            var list = ""
            val text = try {
                val file = FontManager.getSelectedFontFile(activity) ?: FontManager.getDefaultFontFile(activity)
                    ?: error("no font")
                val face = FontManager.createTypefaceOrNull(activity, file) ?: error("bad font")
                val scripts = UnicodeScripts.buildScripts(
                    FontUnicodeReader.getSupportedCodePoints(FontManager.readFontBytes(activity, file))
                )
                val paint = Paint().apply { typeface = face; textSize = 64f }
                val bounds = Rect()
                val perScript = scripts.map { s ->
                    s to s.codePoints.filter { measureBlank(paint, it, bounds) }
                }
                val total = scripts.sumOf { it.codePoints.size }
                val blank = perScript.sumOf { it.second.size }
                list = perScript.filter { it.second.isNotEmpty() }.joinToString("\n") { (s, cps) ->
                    s.name + ": " + cps.joinToString(" ") { "U+%04X".format(it) }
                }
                val worst = perScript.filter { it.second.isNotEmpty() }.sortedByDescending { it.second.size }.take(8)
                    .joinToString("\n") { (s, cps) -> "• ${ScriptNames.block(s.name)}: ${cps.size} / ${s.codePoints.size}" }
                AppLang.t(
                    "فونت: ${FontManager.displayName(file)}\nکل نویسه‌ها: $total\nخالی: $blank\n$worst",
                    "Font: ${FontManager.displayName(file)}\nCharacters: $total\nEmpty: $blank\n$worst"
                )
            } catch (_: Exception) {
                AppLang.t("بررسی فونت ممکن نشد.", "The font could not be checked.")
            }
            activity.runOnUiThread {
                blankList = list
                report.text = text
            }
        }.start()
    }
}
