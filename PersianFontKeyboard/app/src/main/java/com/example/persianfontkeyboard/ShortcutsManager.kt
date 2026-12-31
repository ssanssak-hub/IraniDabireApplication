package com.example.persianfontkeyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import org.json.JSONArray
import org.json.JSONObject
import android.widget.ImageButton
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.Toast

/**
 * «میانبرها»: آیکون‌های دسترسی سریع که کاربر می‌تواند در صفحهٔ اصلی و کنار کیبورد اپلیکیشن ببیند.
 *
 * - میانبرهای «ویرایش» (حذف، اینتر، فاصله، تغییر خط، واگردانی، کپی و ...) از پیش تعریف شده‌اند.
 * - میانبرهای «منو» مستقیم از فایل منوی کناری (R.menu.drawer_menu) خوانده می‌شوند؛ پس اگر آیتمی به منو
 *   اضافه یا از آن حذف شود، بدون هیچ تغییر دیگری در فهرست انتخاب و نوار میانبرها اعمال می‌شود.
 *
 * تنظیمات در فایل «shortcut_prefs» ذخیره می‌شوند (و در پشتیبان‌گیری هم هستند).
 */
object ShortcutsManager {

    private const val PREFS = "shortcut_prefs"
    private const val K_ENABLED = "enabled"
    private const val K_SHOW_TOP = "show_top"
    private const val K_SHOW_KEYBOARD = "show_keyboard"
    private const val K_LAYOUT = "layout_mode"
    private const val K_SIZE = "size_level"
    private const val K_LABELS = "show_labels"
    private const val K_KEYS = "keys"
    private const val K_TOP_ICONS = "top_buttons_as_icons"
    private const val K_STYLE = "display_style"
    private const val K_SHOW_APPLY_TOP = "show_apply_look_top"

    const val ACT_PREFIX = "act:"
    const val MENU_PREFIX = "menu:"

    /** پیشوند میانبرهای خودکارِ دکمه‌های صفحهٔ اصلی؛ مثلاً view:btnSomething */
    const val VIEW_PREFIX = "view:"

    /** میانبر «اعمال ظاهر منو روی متن» (کادر اصلی صفحهٔ اول)؛ فقط در صفحهٔ اصلی کار می‌کند. */
    const val ACT_APPLY_LOOK = "act:apply_menu_look"

    /**
     * میانبرهایی که فقط در صفحهٔ اصلی کار می‌کنند (به دکمه‌ها و منوی صفحهٔ اصلی وابسته‌اند)؛
     * در صفحه‌های فرهنگ واژگان و مانند آن نشان داده نمی‌شوند.
     */
    val MAIN_ONLY_KEYS: Set<String> = setOf(
        ACT_APPLY_LOOK,
        ACT_PREFIX + "export_pdf",
        ACT_PREFIX + "export_docx",
        ACT_PREFIX + "export_image",
        ACT_PREFIX + "toggle_app_keyboard",
        ACT_PREFIX + "toggle_system_keyboard",
        ACT_PREFIX + "toggle_book_rules",
        ACT_PREFIX + "toggle_book_alt"
    )

    const val LAYOUT_SCROLL = 0
    const val LAYOUT_GRID = 1

    /** سبک نمایش میانبرها و دکمه‌های بالای صفحه: فقط آیکون، فقط متن، یا هر دو. */
    const val STYLE_ICON = 0
    const val STYLE_TEXT = 1
    const val STYLE_BOTH = 2

    /** میانبرهای پیش‌فرض و ترتیبشان (کلیدهای کیبورد + چند مورد ضروری مثل چسباندن). */
    val DEFAULT_KEYS: List<String> = listOf(
        "backspace", "enter", "space", "script_next", "script_prev",
        "undo", "redo", "copy", "cut", "paste", "clear", "select_all", "text_align"
    ).map { ACT_PREFIX + it }

    data class Config(
        val enabled: Boolean,
        val showTop: Boolean,
        val showKeyboard: Boolean,
        val layoutMode: Int,
        val sizeLevel: Int,
        val displayStyle: Int,
        val keys: List<String>,
        /** دکمهٔ «ظاهر منو» (اعمال ظاهر منو روی متن) بین دکمه‌های بالای صفحه دیده شود. پیش‌فرض: بله. */
        val showApplyLookTop: Boolean = true
    ) {
        /** آیا نام (متن) هم زیر آیکون نشان داده می‌شود؟ (فقط در سبک «هر دو») */
        val showLabels: Boolean get() = displayStyle == STYLE_BOTH

        /** اندازهٔ هر آیکون بر حسب dp. */
        val sizeDp: Int
            get() = when (sizeLevel) {
                0 -> 36
                2 -> 48
                else -> 42
            }
    }

    /**
     * یک میانبر قابل‌نمایش. اگر [glyph] خالی نباشد همان نویسهٔ کیبورد (مثل ⌫ و ⏎) کشیده می‌شود،
     * وگرنه [menuIcon] (آیکون آیتم منو) یا [iconRes] (آیکون برداری).
     */
    data class Shortcut(
        val key: String,
        val label: String,
        val caption: String,
        val glyph: String?,
        val glyphSp: Float,
        val iconRes: Int,
        val menuIcon: Drawable?,
        val isMenu: Boolean,
        /** دکمه‌ای از خود صفحهٔ اصلی که خودکار پیدا شده است. */
        val isView: Boolean = false
    )

    private class Builtin(
        val id: String,
        val label: String,
        val caption: String,
        val glyph: String?,
        val glyphSp: Float,
        val iconRes: Int
    )

    /** پیشوند شناسهٔ میانبرهای «درج نویسه»؛ مثلاً act:ins_dot */
    const val INS_PREFIX = "ins_"

    /**
     * میانبرهای درج نویسه و علامت. اگر [text] دو نویسه و یک جفت پرانتز/آکولاد/کروشه باشد، هر دو با هم
     * درج می‌شوند و مکان‌نما بینشان می‌ماند (اگر متنی انتخاب شده باشد، همان متن داخل جفت قرار می‌گیرد).
     */
    class InsertChar(
        val id: String,
        val text: String,
        val label: String,
        val caption: String,
        val glyphSp: Float,
        /** نمایش روی دکمه، اگر با خود نویسه فرق دارد (مثلاً برای نویسه‌های نامرئی مثل نیم‌فاصله). */
        val glyph: String? = null
    )

    val INSERT_CHARS: List<InsertChar> = listOf(
        InsertChar("dot", ".", AppLang.t("نقطه ( . )", "Period ( . )"), AppLang.t("نقطه", "Period"), 26f),
        InsertChar("comma", ",", AppLang.t("ویرگول انگلیسی ( , )", "Comma ( , )"), AppLang.t("ویرگول", "Comma"), 26f),
        InsertChar("apostrophe", "'", AppLang.t("آپوستروف ( ' )", "Apostrophe ( ' )"), AppLang.t("آپوستروف", "Apostrophe"), 24f),
        InsertChar("slash", "/", AppLang.t("اسلش ( / )", "Slash ( / )"), AppLang.t("اسلش", "Slash"), 22f),
        InsertChar("parens", "()", AppLang.t("پرانتز ( )", "Parentheses ( )"), AppLang.t("پرانتز", "Parentheses"), 18f),
        InsertChar("colon", ":", AppLang.t("دونقطه ( : )", "Colon ( : )"), AppLang.t("دونقطه", "Colon"), 24f),
        InsertChar("braces", "{}", AppLang.t("آکولاد { }", "Braces { }"), AppLang.t("آکولاد", "Braces"), 18f),
        InsertChar("brackets", "[]", AppLang.t("کروشه [ ]", "Brackets [ ]"), AppLang.t("کروشه", "Brackets"), 18f),
        InsertChar("pipe", "|", AppLang.t("خط عمودی ( | )", "Vertical bar ( | )"), AppLang.t("خط عمودی", "Vertical bar"), 22f),
        InsertChar("hyphen", "-", AppLang.t("خط تیره ( - )", "Hyphen ( - )"), AppLang.t("تیره", "Hyphen"), 24f),
        InsertChar("plus", "+", AppLang.t("بعلاوه ( + )", "Plus ( + )"), AppLang.t("بعلاوه", "Plus"), 22f),
        InsertChar("mod_left", "˂", AppLang.t("پیکان کوچک چپ ( ˂ )", "Small left arrow ( ˂ )"), "˂", 24f),
        InsertChar("mod_right", "˃", AppLang.t("پیکان کوچک راست ( ˃ )", "Small right arrow ( ˃ )"), "˃", 24f),
        InsertChar("mod_up", "˄", AppLang.t("پیکان کوچک بالا ( ˄ )", "Small up arrow ( ˄ )"), "˄", 24f),
        InsertChar("mod_down", "˅", AppLang.t("پیکان کوچک پایین ( ˅ )", "Small down arrow ( ˅ )"), "˅", 24f),
        InsertChar("prime", "′", AppLang.t("پرایم ( ′ )", "Prime ( ′ )"), AppLang.t("پرایم", "Prime"), 24f),
        InsertChar("prime_rev", "‵", AppLang.t("پرایم معکوس ( ‵ )", "Reversed prime ( ‵ )"), AppLang.t("پرایم معکوس", "Reversed prime"), 24f),
        InsertChar("single_guil_right", "›", AppLang.t("گیومهٔ تکی ( › )", "Single quote ( › )"), "›", 24f),
        InsertChar("single_guil_left", "‹", AppLang.t("گیومهٔ تکی ( ‹ )", "Single quote ( ‹ )"), "‹", 24f),
        InsertChar("arrow_left", "←", AppLang.t("فلش چپ ( ← )", "Left arrow ( ← )"), "←", 22f),
        InsertChar("arrow_up", "↑", AppLang.t("فلش بالا ( ↑ )", "Up arrow ( ↑ )"), "↑", 22f),
        InsertChar("arrow_right", "→", AppLang.t("فلش راست ( → )", "Right arrow ( → )"), "→", 22f),
        InsertChar("arrow_down", "↓", AppLang.t("فلش پایین ( ↓ )", "Down arrow ( ↓ )"), "↓", 22f),
        InsertChar("question", "?", AppLang.t("علامت سؤال انگلیسی ( ? )", "Question mark ( ? )"), AppLang.t("سؤال", "Question"), 24f),
        InsertChar("equals", "=", AppLang.t("مساوی ( = )", "Equals ( = )"), AppLang.t("مساوی", "Equals"), 24f),
        InsertChar("guil_left", "«", AppLang.t("گیومهٔ باز ( « )", "Opening quote ( « )"), "«", 24f),
        InsertChar("guil_right", "»", AppLang.t("گیومهٔ بسته ( » )", "Closing quote ( » )"), "»", 24f),
        InsertChar("times", "×", AppLang.t("ضرب ( × )", "Multiply ( × )"), AppLang.t("ضرب", "Multiply"), 24f),
        InsertChar("zwnj", "\u200C", AppLang.t("نیم‌فاصله (ZWNJ)", "Zero-width non-joiner (ZWNJ)"), AppLang.t("نیم‌فاصله", "ZWNJ"), 11f, "ZWNJ")
    )

    /** متنی که میانبر [actionId] (مثل ins_dot یا ins_custom_3) درج می‌کند؛ برای میانبرهای دیگر null. */
    fun insertTextFor(ctx: Context, actionId: String): String? {
        if (!actionId.startsWith(INS_PREFIX)) return null
        val id = actionId.removePrefix(INS_PREFIX)
        if (id.startsWith(CUSTOM_ID_PREFIX)) {
            val n = id.removePrefix(CUSTOM_ID_PREFIX).toIntOrNull() ?: return null
            return customChars(ctx).firstOrNull { it.first == n }?.second?.let { encodeCustom(it) }
        }
        return INSERT_CHARS.firstOrNull { it.id == id }?.text
    }

    // ---------------------------------------------------------------------------------
    // میانبرهای سفارشی (نویسه یا عبارتی که خود کاربر می‌سازد)
    // ---------------------------------------------------------------------------------

    /** نشانهٔ داخلی «جای مکان‌نما» در متن میانبرهای سفارشی؛ کاربر آن را با | می‌نویسد. */
    const val CURSOR_MARK = '\uE000'

    /**
     * متن خام میانبر سفارشی را برای درج آماده می‌کند: اولین | تکی جای مکان‌نما می‌شود،
     * و || یعنی خودِ نویسهٔ | (پس نویسهٔ | هم قابل درج است).
     */
    private fun encodeCustom(raw: String): String {
        val sb = StringBuilder()
        var marked = false
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '|') {
                if (i + 1 < raw.length && raw[i + 1] == '|') {
                    sb.append('|')
                    i += 2
                    continue
                }
                if (!marked) {
                    sb.append(CURSOR_MARK)
                    marked = true
                } else {
                    sb.append('|')
                }
            } else {
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private const val K_CUSTOM = "custom_chars"
    private const val K_CUSTOM_NEXT = "custom_chars_next"
    private const val CUSTOM_ID_PREFIX = "custom_"

    /** میانبرهای سفارشی ذخیره‌شده: جفت (شمارهٔ یکتا، متن). */
    fun customChars(ctx: Context): List<Pair<Int, String>> {
        val raw = prefs(ctx).getString(K_CUSTOM, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull {
                val o = arr.optJSONObject(it) ?: return@mapNotNull null
                val t = o.optString("t", "")
                if (t.isEmpty()) null else o.optInt("i", -1) to t
            }.filter { it.first >= 0 }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveCustom(ctx: Context, list: List<Pair<Int, String>>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("i", it.first).put("t", it.second)) }
        prefs(ctx).edit().putString(K_CUSTOM, arr.toString()).apply()
    }

    /** یک میانبر سفارشی می‌سازد و کلید آن (مثل act:ins_custom_3) را برمی‌گرداند. شمارهٔ حذف‌شده‌ها دوباره به کار نمی‌رود. */
    fun addCustom(ctx: Context, text: String): String {
        val p = prefs(ctx)
        val next = maxOf(p.getInt(K_CUSTOM_NEXT, 0), (customChars(ctx).maxOfOrNull { it.first } ?: -1) + 1)
        saveCustom(ctx, customChars(ctx) + (next to text))
        p.edit().putInt(K_CUSTOM_NEXT, next + 1).apply()
        return ACT_PREFIX + INS_PREFIX + CUSTOM_ID_PREFIX + next
    }

    /** اگر [key] یک میانبر سفارشی باشد، آن را برای همیشه پاک می‌کند. */
    fun removeCustom(ctx: Context, key: String) {
        val prefix = ACT_PREFIX + INS_PREFIX + CUSTOM_ID_PREFIX
        if (!key.startsWith(prefix)) return
        val n = key.removePrefix(prefix).toIntOrNull() ?: return
        saveCustom(ctx, customChars(ctx).filter { it.first != n })
    }

    /** مثل take ولی ایموجی و نویسه‌های دوبخشی را از وسط نمی‌برد. */
    private fun String.takeWhole(n: Int): String =
        if (length > n && this[n - 1].isHighSurrogate()) take(n - 1) else take(n)

    fun customShortcuts(ctx: Context): List<Shortcut> = customChars(ctx).map { (n, text) ->
        val invisible = text.all { it.isWhitespace() || it in "\u200C\u200D\u200E\u200F" }
        val oneLine = text.replace("\n", " ")
        Shortcut(
            key = ACT_PREFIX + INS_PREFIX + CUSTOM_ID_PREFIX + n,
            label = AppLang.t("سفارشی: ", "Custom: ") + (if (oneLine.length > 28) oneLine.takeWhole(28) + "…" else oneLine),
            caption = if (invisible) AppLang.t("سفارشی", "Custom") else oneLine.takeWhole(6),
            glyph = when {
                invisible -> "[ ]"
                text.length <= 3 -> text
                else -> text.takeWhole(2) + "…"
            },
            glyphSp = when {
                invisible || text.length >= 3 -> 15f
                text.length == 2 -> 20f
                else -> 24f
            },
            iconRes = 0, menuIcon = null, isMenu = false
        )
    }

    // نویسه‌های ⌫ ⏎ ▶ ◀ همان‌هایی‌اند که روی خود کیبورد کشیده می‌شوند.
    private val BUILTINS = listOf(
        Builtin("backspace", AppLang.t("حذف (پاک‌کردن نویسهٔ قبلی)", "Delete (erase the previous character)"), AppLang.t("حذف", "Delete"), "⌫", 20f, 0),
        Builtin("enter", AppLang.t("اینتر (سطر جدید)", "Enter (new line)"), AppLang.t("اینتر", "Enter"), "⏎", 20f, 0),
        Builtin("space", AppLang.t("فاصله", "Space"), AppLang.t("فاصله", "Space"), null, 0f, R.drawable.ic_sc_space),
        // در سبک آیکون فقط مثلث دیده می‌شود (بدون واژهٔ «خط»)؛ نام فقط در سبک متن / هر دو می‌آید
        Builtin("script_next", AppLang.t("خط بعدی", "Next line"), AppLang.t("خط بعد", "Next line"), "▶", 18f, 0),
        Builtin("script_prev", AppLang.t("خط قبلی", "Previous line"), AppLang.t("خط قبل", "Previous line"), "◀", 18f, 0),
        Builtin("undo", AppLang.t("واگردانی (Undo)", "Undo"), AppLang.t("واگرد", "Undo"), null, 0f, R.drawable.ic_sc_undo),
        Builtin("redo", AppLang.t("تکرار (Redo)", "Redo"), AppLang.t("تکرار", "Redo"), null, 0f, R.drawable.ic_sc_redo),
        Builtin("copy", AppLang.t("کپی", "Copy"), AppLang.t("کپی", "Copy"), null, 0f, R.drawable.ic_sc_copy),
        Builtin("cut", AppLang.t("برش (Cut)", "Cut"), AppLang.t("برش", "Cut"), null, 0f, R.drawable.ic_sc_cut),
        Builtin("paste", AppLang.t("چسباندن (Paste)", "Paste"), AppLang.t("چسباندن", "Paste"), null, 0f, R.drawable.ic_sc_paste),
        Builtin("clipboard", AppLang.t("تاریخچهٔ کلیپ‌بورد", "Clipboard history"), AppLang.t("کلیپ‌بورد", "Clipboard"), null, 0f, R.drawable.ic_sc_clipboard),
        Builtin("clear", AppLang.t("پاک کردن همهٔ متن", "Clear all text"), AppLang.t("پاک", "Clear"), null, 0f, R.drawable.ic_sc_clear),
        Builtin("select_all", AppLang.t("انتخاب همه", "Select all"), AppLang.t("همه", "All"), null, 0f, R.drawable.ic_sc_select_all),
        Builtin("cursor_start", AppLang.t("رفتن به ابتدای متن", "Go to the start of the text"), AppLang.t("ابتدا", "Start"), null, 0f, R.drawable.ic_sc_cursor_start),
        Builtin("cursor_end", AppLang.t("رفتن به انتهای متن", "Go to the end of the text"), AppLang.t("انتها", "End"), null, 0f, R.drawable.ic_sc_cursor_end),
        // همان «تراز متن» تنظیمات متن با چهار گزینه (راست / وسط / چپ / دوطرفه)
        Builtin("text_align", AppLang.t("تراز متن (راست / وسط / چپ / دوطرفه)", "Text alignment (right / center / left / justify)"), AppLang.t("تراز", "Align"), null, 0f, R.drawable.ic_sc_text_align),
        Builtin("apply_menu_look", AppLang.t("اعمال ظاهر منو روی متن (کادر اصلی)", "Apply the menu look to text (main box)"), AppLang.t("ظاهر منو", "Menu look"), null, 0f, R.drawable.ic_sc_menu_look),
        // دکمه‌ها و گزینه‌های صفحهٔ اصلی که تا پیش از این میانبر نبودند
        Builtin("export_pdf", AppLang.t("ذخیره PDF (صفحهٔ اصلی)", "Save PDF (main screen)"), "PDF", null, 0f, R.drawable.ic_btn_pdf),
        Builtin("export_docx", AppLang.t("ذخیره DOCX / Word (صفحهٔ اصلی)", "Save DOCX / Word (main screen)"), "DOCX", null, 0f, R.drawable.ic_btn_docx),
        Builtin("export_image", AppLang.t("ذخیره عکس (صفحهٔ اصلی)", "Save image (main screen)"), AppLang.t("عکس", "Image"), null, 0f, R.drawable.ic_btn_image),
        Builtin("toggle_app_keyboard", AppLang.t("باز / بستن کیبورد اپلیکیشن (صفحهٔ اصلی)", "Open / close the app keyboard (main screen)"), AppLang.t("کیبورد اپ", "App keyboard"), null, 0f, 0),
        Builtin("toggle_system_keyboard", AppLang.t("باز / بستن کیبورد گوشی (صفحهٔ اصلی)", "Open / close the phone keyboard (main screen)"), AppLang.t("کیبورد گوشی", "Phone keyboard"), null, 0f, 0),
        Builtin("toggle_book_rules", AppLang.t("روشن/خاموش: اعمال قوانین خط پهلوی کتابی (صفحهٔ اصلی)", "On/Off: apply Book Pahlavi script rules (main screen)"), AppLang.t("قوانین پهلوی", "Pahlavi rules"), null, 0f, 0),
        Builtin("toggle_book_alt", AppLang.t("روشن/خاموش: استفاده از حروف جایگزین پهلوی کتابی (صفحهٔ اصلی)", "On/Off: use Book Pahlavi alternative letters (main screen)"), AppLang.t("حروف جایگزین", "Alt. letters"), null, 0f, 0)
    ) + listOf(
        Builtin("text_settings", AppLang.t("تنظیمات متن (صفحهٔ اصلی)", "Text settings (main screen)"), AppLang.t("تنظیم متن", "Text settings"), null, 0f, R.drawable.ic_btn_text_settings),
        Builtin("text_presets", AppLang.t("پیش‌تنظیم‌های متن (صفحهٔ اصلی)", "Text presets (main screen)"), AppLang.t("پیش‌تنظیم", "Presets"), "✨", 18f, 0),
        Builtin("font_bigger", AppLang.t("بزرگ‌تر کردن فونت (صفحهٔ اصلی)", "Bigger font (main screen)"), AppLang.t("بزرگ‌تر", "Bigger"), "A+", 18f, 0),
        Builtin("font_smaller", AppLang.t("کوچک‌تر کردن فونت (صفحهٔ اصلی)", "Smaller font (main screen)"), AppLang.t("کوچک‌تر", "Smaller"), "A−", 18f, 0),
        Builtin("keyboard_size", AppLang.t("ابعاد کیبورد اپلیکیشن (صفحهٔ اصلی)", "App keyboard size (main screen)"), AppLang.t("ابعاد کیبورد", "Keyboard size"), "⇲", 20f, 0)
    ) + INSERT_CHARS.map { Builtin(INS_PREFIX + it.id, it.label, it.caption, it.glyph ?: it.text, it.glyphSp, 0) }

    /** این دو آیتم منو با میانبرهای «واگردانی» و «تکرار» یکی‌اند و در فهرست انتخاب تکراری نشان داده نمی‌شوند. */
    private val PICKER_HIDDEN_MENU_NAMES = setOf("nav_undo", "nav_redo")

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(ctx: Context): Config {
        val p = prefs(ctx)
        val raw = p.getString(K_KEYS, null)
        val keys = if (raw == null) {
            DEFAULT_KEYS
        } else {
            raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
        return Config(
            enabled = p.getBoolean(K_ENABLED, true),
            showTop = p.getBoolean(K_SHOW_TOP, false),
            showKeyboard = p.getBoolean(K_SHOW_KEYBOARD, true),
            layoutMode = p.getInt(K_LAYOUT, LAYOUT_SCROLL).coerceIn(0, 1),
            sizeLevel = p.getInt(K_SIZE, 1).coerceIn(0, 2),
            displayStyle = displayStyle(ctx),
            keys = keys,
            showApplyLookTop = p.getBoolean(K_SHOW_APPLY_TOP, true)
        )
    }

    fun save(ctx: Context, cfg: Config) {
        prefs(ctx).edit()
            .putBoolean(K_ENABLED, cfg.enabled)
            .putBoolean(K_SHOW_TOP, cfg.showTop)
            .putBoolean(K_SHOW_KEYBOARD, cfg.showKeyboard)
            .putInt(K_LAYOUT, cfg.layoutMode)
            .putInt(K_SIZE, cfg.sizeLevel)
            .putInt(K_STYLE, cfg.displayStyle.coerceIn(0, 2))
            .putBoolean(K_LABELS, cfg.displayStyle == STYLE_BOTH)
            .putBoolean(K_TOP_ICONS, cfg.displayStyle != STYLE_TEXT)
            .putString(K_KEYS, cfg.keys.joinToString(","))
            .putBoolean(K_SHOW_APPLY_TOP, cfg.showApplyLookTop)
            .apply()
    }

    /**
     * سبک نمایش (آیکون / متن / هر دو) برای دکمه‌های بالای صفحه و آیکون‌های میانبر.
     * اگر هنوز انتخاب نشده باشد، از تنظیمات قدیمی (آیکون/متن بالای صفحه و «نمایش نام») ساخته می‌شود.
     */
    fun displayStyle(ctx: Context): Int {
        val p = prefs(ctx)
        if (p.contains(K_STYLE)) return p.getInt(K_STYLE, STYLE_ICON).coerceIn(0, 2)
        return when {
            p.contains(K_TOP_ICONS) && !p.getBoolean(K_TOP_ICONS, true) -> STYLE_TEXT
            p.getBoolean(K_LABELS, false) -> STYLE_BOTH
            else -> STYLE_ICON
        }
    }

    fun setDisplayStyle(ctx: Context, style: Int) {
        val st = style.coerceIn(0, 2)
        prefs(ctx).edit()
            .putInt(K_STYLE, st)
            .putBoolean(K_LABELS, st == STYLE_BOTH)
            .putBoolean(K_TOP_ICONS, st != STYLE_TEXT)
            .apply()
    }

    /** با نگه‌داشتن طولانی: آیکون ⇄ متن (از «هر دو» به آیکون). نتیجه سبک جدید است. */
    fun toggleDisplayStyle(ctx: Context): Int {
        val next = if (displayStyle(ctx) == STYLE_ICON) STYLE_TEXT else STYLE_ICON
        setDisplayStyle(ctx, next)
        return next
    }

    /**
     * شنونده‌ای که با هر تغییر سبک نمایش صدا زده می‌شود. نگه‌داشتن ارجاع به شنونده با فراخواننده است
     * (اندروید آن را ضعیف نگه می‌دارد) و با [removeStyleListener] برداشته می‌شود.
     */
    fun addStyleListener(ctx: Context, onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener {
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == K_STYLE) onChange()
        }
        prefs(ctx).registerOnSharedPreferenceChangeListener(l)
        return l
    }

    fun removeStyleListener(ctx: Context, l: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(ctx).unregisterOnSharedPreferenceChangeListener(l)
    }

    // ---------------------------------------------------------------------------------
    // فهرست میانبرها
    // ---------------------------------------------------------------------------------

    fun builtinShortcuts(): List<Shortcut> = BUILTINS.map {
        Shortcut(
            key = ACT_PREFIX + it.id,
            label = it.label,
            caption = it.caption,
            glyph = it.glyph,
            glyphSp = it.glyphSp,
            iconRes = it.iconRes,
            menuIcon = null,
            isMenu = false
        )
    }

    private fun entryName(ctx: Context, id: Int): String? =
        try {
            ctx.resources.getResourceEntryName(id)
        } catch (_: Exception) {
            null
        }

    /**
     * آیتم‌های منوی کناری، هر بار مستقیم از منبع منو ساخته می‌شوند تا همیشه با منوی واقعی برنامه یکی باشند.
     * کلید هر آیتم نام منبع آن است (مثل nav_save_text) که بین نسخه‌ها پایدار می‌ماند.
     */
    fun menuShortcuts(ctx: Context, forPicker: Boolean): List<Shortcut> {
        val all = menuShortcutsCached(ctx)
        return if (forPicker) all.filter { it.key.removePrefix(MENU_PREFIX) !in PICKER_HIDDEN_MENU_NAMES } else all
    }

    // ساختن فهرست منو (باز کردن XML و ساخت PopupMenu) هر بار که نوار میانبرها به‌روز می‌شود هزینه دارد؛
    // پس برای هر صفحه (Activity) یک بار ساخته و نگه داشته می‌شود. منوی برنامه در زمان اجرا عوض نمی‌شود.
    private var menuCacheOwner: java.lang.ref.WeakReference<Context>? = null
    private var menuCacheList: List<Shortcut>? = null

    private fun menuShortcutsCached(ctx: Context): List<Shortcut> {
        val cached = menuCacheList
        if (cached != null && menuCacheOwner?.get() === ctx) return cached
        val built = buildMenuShortcuts(ctx)
        menuCacheOwner = java.lang.ref.WeakReference(ctx)
        menuCacheList = built
        return built
    }

    private fun buildMenuShortcuts(ctx: Context): List<Shortcut> {
        val popup = PopupMenu(ctx, View(ctx))
        popup.menuInflater.inflate(R.menu.drawer_menu, popup.menu)
        val menu = popup.menu
        val out = ArrayList<Shortcut>()
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val name = entryName(ctx, item.itemId) ?: continue
            val title = item.title?.toString().orEmpty().trim()
            if (title.isEmpty()) continue
            out += Shortcut(
                key = MENU_PREFIX + name,
                label = title,
                caption = title,
                glyph = null,
                glyphSp = 0f,
                iconRes = 0,
                menuIcon = item.icon,
                isMenu = true
            )
        }
        return out
    }

    /** دکمه‌هایی از صفحهٔ اصلی که با میانبرهای دیگر (ویرایش/منو) پوشش داده شده‌اند و دوباره فهرست نمی‌شوند. */
    private val COVERED_VIEW_NAMES = setOf(
        "btnMenu", "btnSearch", "btnClear", "btnTextColor", "btnApplyMenuLook",
        "btnExportPdf", "btnExportDocx", "btnExportImage", "btnToggleAppKeyboard", "btnSystemKeyboard"
    )

    /**
     * هر دکمهٔ (Button / ImageButton) دارای شناسه در صفحهٔ اصلی که میانبر دیگری ندارد، خودکار پیدا می‌شود؛
     * پس اگر دکمه‌ای به صفحهٔ اصلی اضافه شود، بدون تغییر دیگری در فهرست «افزودن میانبر» می‌آید.
     * فقط وقتی [ctx] خودِ صفحهٔ اصلی باشد نتیجه دارد.
     */
    fun viewShortcuts(ctx: Context): List<Shortcut> {
        val root = (ctx as? Activity)?.findViewById<View>(R.id.mainContent) as? ViewGroup ?: return emptyList()
        val out = ArrayList<Shortcut>()
        fun walk(v: View) {
            if ((v is Button || v is ImageButton) && v.id != View.NO_ID) {
                val name = entryName(ctx, v.id)
                if (name != null && name !in COVERED_VIEW_NAMES) {
                    val label = (v.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                        ?: (v as? Button)?.text?.toString()?.takeIf { it.isNotBlank() }
                        ?: name).trim()
                    val icon = (v as? ImageButton)?.drawable?.let { it.constantState?.newDrawable()?.mutate() }
                    out += Shortcut(
                        key = VIEW_PREFIX + name, label = label, caption = label,
                        glyph = null, glyphSp = 0f, iconRes = 0, menuIcon = icon,
                        isMenu = false, isView = true
                    )
                }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return out
    }

    /** همهٔ میانبرهای شناخته‌شده (ویرایش + منو + دکمه‌های صفحهٔ اصلی) با کلیدشان. */
    fun allKnown(ctx: Context): Map<String, Shortcut> =
        (builtinShortcuts() + customShortcuts(ctx) + menuShortcuts(ctx, forPicker = false) + viewShortcuts(ctx)).associateBy { it.key }

    /**
     * کلیدهای ذخیره‌شده را به میانبر واقعی تبدیل می‌کند و موارد نامعتبر (مثلاً آیتمی که از منو حذف شده)
     * را کنار می‌گذارد. با [includeMenu] = false فقط میانبرهای ویرایش برمی‌گردند (برای صفحه‌هایی که منوی
     * اصلی را ندارند) و چیزی از تنظیمات کاربر پاک نمی‌شود.
     */
    fun resolve(ctx: Context, cfg: Config, includeMenu: Boolean): List<Shortcut> {
        val builtin = (builtinShortcuts() + customShortcuts(ctx)).associateBy { it.key }
        val menu: Map<String, Shortcut> =
            if (includeMenu) (menuShortcuts(ctx, forPicker = false) + viewShortcuts(ctx)).associateBy { it.key } else emptyMap()
        val out = ArrayList<Shortcut>()
        val validKeys = ArrayList<String>()
        for (k in cfg.keys) {
            // میانبرهای ویژهٔ صفحهٔ اصلی (ظاهر منو، PDF، عکس، کیبورد‌ها) در صفحه‌های بدون منوی اصلی (فرهنگ واژگان) دیده نمی‌شوند
            if (!includeMenu && k in MAIN_ONLY_KEYS) continue
            val s = builtin[k] ?: menu[k]
            if (s != null) {
                out += s
                validKeys += k
            }
        }
        if (includeMenu && validKeys.size != cfg.keys.size) {
            // آیتم‌های حذف‌شده از منو به‌صورت خودکار از فهرست کاربر هم پاک می‌شوند
            save(ctx, cfg.copy(keys = validKeys))
        }
        return out
    }

    /** آیتم منوی واقعی (از NavigationView) برای کلیدی مثل «menu:nav_save_text»؛ یا null. */
    fun findMenuItem(ctx: Context, menu: Menu, key: String): MenuItem? {
        if (!key.startsWith(MENU_PREFIX)) return null
        val name = key.removePrefix(MENU_PREFIX)
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            if (entryName(ctx, item.itemId) == name) return item
        }
        return null
    }
}

/** کپی، برش و چسباندن روی هر EditText (برای صفحهٔ اصلی و کادرهای فرهنگ واژگان). */
object EditActions {

    private fun clipboard(ctx: Context): ClipboardManager? =
        ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private fun selection(e: EditText): Pair<Int, Int> {
        val a = e.selectionStart.coerceAtLeast(0)
        val b = e.selectionEnd.coerceAtLeast(0)
        return minOf(a, b) to maxOf(a, b)
    }

    private fun put(ctx: Context, text: String) {
        clipboard(ctx)?.setPrimaryClip(ClipData.newPlainText("text", text))
        ClipboardHistory.record(ctx, text)
    }

    /** بخش انتخاب‌شده را کپی می‌کند؛ اگر چیزی انتخاب نشده باشد کل متن را. */
    fun copy(ctx: Context, e: EditText) {
        val (l, r) = selection(e)
        val hasSelection = r > l
        val text = if (hasSelection) e.text.subSequence(l, r).toString() else e.text.toString()
        if (text.isEmpty()) {
            Toast.makeText(ctx, AppLang.t("متنی برای کپی وجود ندارد", "There is no text to copy"), Toast.LENGTH_SHORT).show()
            return
        }
        put(ctx, text)
        Toast.makeText(
            ctx,
            if (hasSelection) AppLang.t("کپی شد", "Copied") else AppLang.t("کل متن کپی شد", "The whole text was copied"),
            Toast.LENGTH_SHORT
        ).show()
    }

    /** فقط بخش انتخاب‌شده را می‌برد (برش بدون انتخاب، برای جلوگیری از پاک‌شدن ناخواسته، انجام نمی‌شود). */
    fun cut(ctx: Context, e: EditText) {
        val (l, r) = selection(e)
        if (r <= l) {
            Toast.makeText(ctx, AppLang.t("ابتدا بخشی از متن را انتخاب کنید", "First select part of the text"), Toast.LENGTH_SHORT).show()
            return
        }
        put(ctx, e.text.subSequence(l, r).toString())
        e.text.delete(l, r)
        e.setSelection(l.coerceIn(0, e.length()))
    }

    /** متن کلیپ‌بورد، یا null اگر خالی/غیرمتنی است. */
    fun clipboardText(ctx: Context): String? {
        val clip = clipboard(ctx)?.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val text = clip.getItemAt(0).coerceToText(ctx)?.toString().orEmpty()
        return text.ifEmpty { null }
    }

    fun insert(e: EditText, text: String) {
        val (l, r) = selection(e)
        e.text.replace(l, r, text)
        e.setSelection((l + text.length).coerceAtMost(e.length()))
    }

    /**
     * درج نویسهٔ یک میانبر. برای جفت‌ها «()» «{}» «[]»: اگر متنی انتخاب شده باشد داخل جفت می‌رود،
     * وگرنه جفت درج می‌شود و مکان‌نما بین دو نویسه می‌ماند.
     */
    fun insertShortcutText(e: EditText, text: String) {
        // میانبر سفارشی با نشانهٔ جای مکان‌نما: متن انتخاب‌شده (اگر باشد) بین دو بخش می‌نشیند
        val mark = text.indexOf(ShortcutsManager.CURSOR_MARK)
        if (mark >= 0) {
            val before = text.substring(0, mark)
            val after = text.substring(mark + 1)
            val (l, r) = selection(e)
            val inner = if (r > l) e.text.subSequence(l, r).toString() else ""
            e.text.replace(l, r, before + inner + after)
            e.setSelection((l + before.length + inner.length).coerceAtMost(e.length()))
            return
        }
        val pair = text.length == 2 && (text == "()" || text == "{}" || text == "[]")
        if (!pair) {
            insert(e, text)
            return
        }
        val (l, r) = selection(e)
        val open = text.substring(0, 1)
        val close = text.substring(1)
        if (r > l) {
            val inner = e.text.subSequence(l, r).toString()
            e.text.replace(l, r, open + inner + close)
            e.setSelection((l + 1 + inner.length + 1).coerceAtMost(e.length()))
        } else {
            e.text.replace(l, r, text)
            e.setSelection((l + 1).coerceAtMost(e.length()))
        }
    }

    fun paste(ctx: Context, e: EditText) {
        val text = clipboardText(ctx)
        if (text == null) {
            Toast.makeText(ctx, AppLang.t("چیزی برای چسباندن در کلیپ‌بورد نیست", "There is nothing on the clipboard to paste"), Toast.LENGTH_SHORT).show()
            return
        }
        ClipboardHistory.record(ctx, text)
        insert(e, text)
    }
}

/**
 * تاریخچهٔ واگردانی/تکرار برای کادرهای متنی (صفحهٔ اصلی و کادرهای فرهنگ واژگان).
 *
 * - هر تغییر متن (تایپ با هر دو کیبورد، حذف، چسباندن، میانبرها و ...) ثبت می‌شود.
 * - تایپ یا حذف پشت‌سرهمِ تک‌نویسه‌ای در یک فاصلهٔ کوتاه یک مرحله حساب می‌شود.
 * - واگردانی/تکرار فقط بخش تغییرکرده را برمی‌گرداند، مکان‌نما را درست جابه‌جا می‌کند و
 *   اگر وضعیتی با متن فعلی یکی باشد از آن رد می‌شود (دکمه هرگز «بی‌اثر» نمی‌ماند).
 */
class EditHistory(private val edit: EditText) {

    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var last: String = edit.text.toString()
    private var restoring = false
    private var lastPushTime = 0L
    private var lastKind = 0 // 1 = درج، 2 = حذف، 0 = سایر
    private var mergeNext = false

    /**
     * تغییر بعدی (که برنامه خودش می‌دهد، مثل افزودن خودکار ה) با تغییر پیشین یک مرحله حساب می‌شود،
     * تا یک بار واگردانی هر دو را با هم برگرداند.
     */
    fun mergeNextChange() {
        mergeNext = true
    }

    init {
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (restoring) return
                val now = s?.toString() ?: ""
                if (now == last) return
                if (mergeNext) {
                    mergeNext = false
                    redoStack.clear()
                    last = now
                    lastKind = 0
                    lastPushTime = System.currentTimeMillis()
                    return
                }
                val kind = when {
                    now.length == last.length + 1 -> 1
                    now.length == last.length - 1 -> 2
                    else -> 0
                }
                val t = System.currentTimeMillis()
                val merge = kind != 0 && kind == lastKind && t - lastPushTime < MERGE_MS &&
                    undoStack.isNotEmpty() && !endsWithBoundary(now, kind)
                if (!merge) {
                    undoStack.addLast(last)
                    while (undoStack.size > MAX_STEPS) undoStack.removeFirst()
                }
                redoStack.clear()
                last = now
                lastKind = kind
                lastPushTime = t
                trimMemory()
            }
        })
    }

    /**
     * هر مرحله نسخهٔ کامل متن است؛ برای متن‌های بلند، قدیمی‌ترین مراحل حذف می‌شوند
     * تا مجموع حافظهٔ تاریخچه از MAX_TOTAL_CHARS بیشتر نشود (جلوگیری از OutOfMemory).
     */
    private fun trimMemory() {
        var total = 0L
        for (x in undoStack) total += x.length
        for (x in redoStack) total += x.length
        while (total > MAX_TOTAL_CHARS && undoStack.isNotEmpty()) {
            total -= undoStack.removeFirst().length
        }
        while (total > MAX_TOTAL_CHARS && redoStack.isNotEmpty()) {
            total -= redoStack.removeFirst().length
        }
    }

    /** پس از فاصله یا سطر جدید، مرحلهٔ تازه‌ای شروع می‌شود تا واگردانی کلمه‌به‌کلمه باشد. */
    private fun endsWithBoundary(text: String, kind: Int): Boolean =
        kind == 1 && text.isNotEmpty() && (text.last() == ' ' || text.last() == '\n')

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun canRedo(): Boolean = redoStack.isNotEmpty()

    /** پس از تغییر برنامه‌ای متن که نباید قابل‌واگردانی باشد (مثلاً بارگذاری پیش‌نویس). */
    fun reset() {
        undoStack.clear()
        redoStack.clear()
        last = edit.text.toString()
        lastKind = 0
    }

    fun undo(): Boolean {
        val current = edit.text.toString()
        var target: String? = null
        while (undoStack.isNotEmpty()) {
            val s = undoStack.removeLast()
            if (s != current) {
                target = s
                break
            }
        }
        val t = target ?: return false
        redoStack.addLast(current)
        restore(t)
        trimMemory()
        return true
    }

    fun redo(): Boolean {
        val current = edit.text.toString()
        var target: String? = null
        while (redoStack.isNotEmpty()) {
            val s = redoStack.removeLast()
            if (s != current) {
                target = s
                break
            }
        }
        val t = target ?: return false
        undoStack.addLast(current)
        restore(t)
        trimMemory()
        return true
    }

    private fun restore(target: String) {
        val cur = edit.text
        val curStr = cur.toString()
        var p = 0
        val maxP = minOf(curStr.length, target.length)
        while (p < maxP && curStr[p] == target[p]) p++
        var q = 0
        val maxQ = minOf(curStr.length, target.length) - p
        while (q < maxQ && curStr[curStr.length - 1 - q] == target[target.length - 1 - q]) q++
        // از شکستن جفت‌های جانشین (نویسه‌های بالای U+FFFF) جلوگیری می‌شود
        if (p > 0 && p < target.length && Character.isLowSurrogate(target[p]) && Character.isHighSurrogate(target[p - 1])) p--
        if (q > 0 && target.length - q < target.length && target.length - q > 0 &&
            Character.isLowSurrogate(target[target.length - q]) && Character.isHighSurrogate(target[target.length - q - 1])
        ) q--
        restoring = true
        try {
            cur.replace(p, curStr.length - q, target.substring(p, target.length - q))
            edit.setSelection((target.length - q).coerceIn(0, edit.length()))
        } finally {
            restoring = false
        }
        last = target
        lastKind = 0
    }

    private companion object {
        const val MAX_STEPS = 200
        const val MERGE_MS = 900L
        /** سقف مجموع نویسه‌های نگه‌داشته‌شده در تاریخچه (حدود ۱۶ مگابایت). */
        const val MAX_TOTAL_CHARS = 8_000_000L
    }
}
