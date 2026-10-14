package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.drawable.Drawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.MenuItem
import android.view.View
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

    const val ACT_PREFIX = "act:"
    const val MENU_PREFIX = "menu:"

    const val LAYOUT_SCROLL = 0
    const val LAYOUT_GRID = 1

    /** میانبرهای پیش‌فرض و ترتیبشان (کلیدهای کیبورد + چند مورد ضروری مثل چسباندن). */
    val DEFAULT_KEYS: List<String> = listOf(
        "backspace", "enter", "space", "script_next", "script_prev",
        "undo", "redo", "copy", "cut", "paste", "clear", "select_all"
    ).map { ACT_PREFIX + it }

    data class Config(
        val enabled: Boolean,
        val showTop: Boolean,
        val showKeyboard: Boolean,
        val layoutMode: Int,
        val sizeLevel: Int,
        val showLabels: Boolean,
        val keys: List<String>
    ) {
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
        val isMenu: Boolean
    )

    private class Builtin(
        val id: String,
        val label: String,
        val caption: String,
        val glyph: String?,
        val glyphSp: Float,
        val iconRes: Int
    )

    // نویسه‌های ⌫ ⏎ «خط ▶» «◀ خط» دقیقاً همان‌هایی‌اند که روی خود کیبورد کشیده می‌شوند.
    private val BUILTINS = listOf(
        Builtin("backspace", "حذف (پاک‌کردن نویسهٔ قبلی)", "حذف", "⌫", 20f, 0),
        Builtin("enter", "اینتر (سطر جدید)", "اینتر", "⏎", 20f, 0),
        Builtin("space", "فاصله", "فاصله", null, 0f, R.drawable.ic_sc_space),
        Builtin("script_next", "خط بعدی", "خط بعد", "خط ▶", 11f, 0),
        Builtin("script_prev", "خط قبلی", "خط قبل", "◀ خط", 11f, 0),
        Builtin("undo", "واگردانی (Undo)", "واگرد", null, 0f, R.drawable.ic_sc_undo),
        Builtin("redo", "تکرار (Redo)", "تکرار", null, 0f, R.drawable.ic_sc_redo),
        Builtin("copy", "کپی", "کپی", null, 0f, R.drawable.ic_sc_copy),
        Builtin("cut", "برش (Cut)", "برش", null, 0f, R.drawable.ic_sc_cut),
        Builtin("paste", "چسباندن (Paste)", "چسباندن", null, 0f, R.drawable.ic_sc_paste),
        Builtin("clear", "پاک کردن همهٔ متن", "پاک", null, 0f, R.drawable.ic_sc_clear),
        Builtin("select_all", "انتخاب همه", "همه", null, 0f, R.drawable.ic_sc_select_all),
        Builtin("cursor_start", "رفتن به ابتدای متن", "ابتدا", null, 0f, R.drawable.ic_sc_cursor_start),
        Builtin("cursor_end", "رفتن به انتهای متن", "انتها", null, 0f, R.drawable.ic_sc_cursor_end)
    )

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
            enabled = p.getBoolean(K_ENABLED, false),
            showTop = p.getBoolean(K_SHOW_TOP, false),
            showKeyboard = p.getBoolean(K_SHOW_KEYBOARD, true),
            layoutMode = p.getInt(K_LAYOUT, LAYOUT_SCROLL).coerceIn(0, 1),
            sizeLevel = p.getInt(K_SIZE, 1).coerceIn(0, 2),
            showLabels = p.getBoolean(K_LABELS, false),
            keys = keys
        )
    }

    fun save(ctx: Context, cfg: Config) {
        prefs(ctx).edit()
            .putBoolean(K_ENABLED, cfg.enabled)
            .putBoolean(K_SHOW_TOP, cfg.showTop)
            .putBoolean(K_SHOW_KEYBOARD, cfg.showKeyboard)
            .putInt(K_LAYOUT, cfg.layoutMode)
            .putInt(K_SIZE, cfg.sizeLevel)
            .putBoolean(K_LABELS, cfg.showLabels)
            .putString(K_KEYS, cfg.keys.joinToString(","))
            .apply()
    }

    /** پیش‌فرض: دکمه‌های بالای صفحه (پاک کردن، تنظیمات متن، PDF، عکس) به‌صورت آیکون نمایش داده شوند. */
    fun topButtonsAsIcons(ctx: Context): Boolean = prefs(ctx).getBoolean(K_TOP_ICONS, true)

    fun setTopButtonsAsIcons(ctx: Context, icons: Boolean) {
        prefs(ctx).edit().putBoolean(K_TOP_ICONS, icons).apply()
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
        val popup = PopupMenu(ctx, View(ctx))
        popup.menuInflater.inflate(R.menu.drawer_menu, popup.menu)
        val menu = popup.menu
        val out = ArrayList<Shortcut>()
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            val name = entryName(ctx, item.itemId) ?: continue
            if (forPicker && name in PICKER_HIDDEN_MENU_NAMES) continue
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

    /** همهٔ میانبرهای شناخته‌شده (ویرایش + منو) با کلیدشان. */
    fun allKnown(ctx: Context): Map<String, Shortcut> =
        (builtinShortcuts() + menuShortcuts(ctx, forPicker = false)).associateBy { it.key }

    /**
     * کلیدهای ذخیره‌شده را به میانبر واقعی تبدیل می‌کند و موارد نامعتبر (مثلاً آیتمی که از منو حذف شده)
     * را کنار می‌گذارد. با [includeMenu] = false فقط میانبرهای ویرایش برمی‌گردند (برای صفحه‌هایی که منوی
     * اصلی را ندارند) و چیزی از تنظیمات کاربر پاک نمی‌شود.
     */
    fun resolve(ctx: Context, cfg: Config, includeMenu: Boolean): List<Shortcut> {
        val builtin = builtinShortcuts().associateBy { it.key }
        val menu: Map<String, Shortcut> =
            if (includeMenu) menuShortcuts(ctx, forPicker = false).associateBy { it.key } else emptyMap()
        val out = ArrayList<Shortcut>()
        val validKeys = ArrayList<String>()
        for (k in cfg.keys) {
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
    }

    /** بخش انتخاب‌شده را کپی می‌کند؛ اگر چیزی انتخاب نشده باشد کل متن را. */
    fun copy(ctx: Context, e: EditText) {
        val (l, r) = selection(e)
        val hasSelection = r > l
        val text = if (hasSelection) e.text.subSequence(l, r).toString() else e.text.toString()
        if (text.isEmpty()) {
            Toast.makeText(ctx, "متنی برای کپی وجود ندارد", Toast.LENGTH_SHORT).show()
            return
        }
        put(ctx, text)
        Toast.makeText(
            ctx,
            if (hasSelection) "کپی شد" else "کل متن کپی شد",
            Toast.LENGTH_SHORT
        ).show()
    }

    /** فقط بخش انتخاب‌شده را می‌برد (برش بدون انتخاب، برای جلوگیری از پاک‌شدن ناخواسته، انجام نمی‌شود). */
    fun cut(ctx: Context, e: EditText) {
        val (l, r) = selection(e)
        if (r <= l) {
            Toast.makeText(ctx, "ابتدا بخشی از متن را انتخاب کنید", Toast.LENGTH_SHORT).show()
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

    fun paste(ctx: Context, e: EditText) {
        val text = clipboardText(ctx)
        if (text == null) {
            Toast.makeText(ctx, "چیزی برای چسباندن در کلیپ‌بورد نیست", Toast.LENGTH_SHORT).show()
            return
        }
        insert(e, text)
    }
}

/** تاریخچهٔ واگردانی/تکرار برای کادرهای متنی صفحه‌هایی که تاریخچهٔ خودشان را ندارند. */
class EditHistory(private val edit: EditText) {

    private class Snap(val text: String, val caret: Int)

    private val undoStack = ArrayDeque<Snap>()
    private val redoStack = ArrayDeque<Snap>()
    private var last: String = edit.text.toString()
    private var restoring = false

    init {
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (restoring) return
                val now = s?.toString() ?: ""
                if (now == last) return
                undoStack.addLast(Snap(last, edit.selectionStart.coerceIn(0, last.length)))
                while (undoStack.size > 100) undoStack.removeFirst()
                redoStack.clear()
                last = now
            }
        })
    }

    fun undo(): Boolean {
        val snap = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(Snap(edit.text.toString(), edit.selectionStart.coerceAtLeast(0)))
        restore(snap)
        return true
    }

    fun redo(): Boolean {
        val snap = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(Snap(edit.text.toString(), edit.selectionStart.coerceAtLeast(0)))
        restore(snap)
        return true
    }

    private fun restore(s: Snap) {
        restoring = true
        edit.setText(s.text)
        edit.setSelection(s.caret.coerceIn(0, edit.length()))
        last = s.text
        restoring = false
    }
}
