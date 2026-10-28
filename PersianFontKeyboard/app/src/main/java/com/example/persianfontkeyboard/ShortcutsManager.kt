package com.example.persianfontkeyboard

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

    /** میانبر «اعمال ظاهر منو روی متن» (کادر اصلی صفحهٔ اول)؛ فقط در صفحهٔ اصلی کار می‌کند. */
    const val ACT_APPLY_LOOK = "act:apply_menu_look"

    const val LAYOUT_SCROLL = 0
    const val LAYOUT_GRID = 1

    /** سبک نمایش میانبرها و دکمه‌های بالای صفحه: فقط آیکون، فقط متن، یا هر دو. */
    const val STYLE_ICON = 0
    const val STYLE_TEXT = 1
    const val STYLE_BOTH = 2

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
        val glyphSp: Float
    )

    val INSERT_CHARS: List<InsertChar> = listOf(
        InsertChar("dot", ".", "نقطه ( . )", "نقطه", 26f),
        InsertChar("comma", ",", "ویرگول انگلیسی ( , )", "ویرگول", 26f),
        InsertChar("apostrophe", "'", "آپوستروف ( ' )", "آپوستروف", 24f),
        InsertChar("slash", "/", "اسلش ( / )", "اسلش", 22f),
        InsertChar("parens", "()", "پرانتز ( )", "پرانتز", 18f),
        InsertChar("colon", ":", "دونقطه ( : )", "دونقطه", 24f),
        InsertChar("braces", "{}", "آکولاد { }", "آکولاد", 18f),
        InsertChar("brackets", "[]", "کروشه [ ]", "کروشه", 18f),
        InsertChar("pipe", "|", "خط عمودی ( | )", "خط عمودی", 22f),
        InsertChar("hyphen", "-", "خط تیره ( - )", "تیره", 24f),
        InsertChar("plus", "+", "بعلاوه ( + )", "بعلاوه", 22f)
    )

    /** متنی که میانبر [actionId] (مثل ins_dot) درج می‌کند؛ برای میانبرهای دیگر null. */
    fun insertTextFor(actionId: String): String? =
        if (actionId.startsWith(INS_PREFIX)) {
            INSERT_CHARS.firstOrNull { INS_PREFIX + it.id == actionId }?.text
        } else null

    // نویسه‌های ⌫ ⏎ ▶ ◀ همان‌هایی‌اند که روی خود کیبورد کشیده می‌شوند.
    private val BUILTINS = listOf(
        Builtin("backspace", "حذف (پاک‌کردن نویسهٔ قبلی)", "حذف", "⌫", 20f, 0),
        Builtin("enter", "اینتر (سطر جدید)", "اینتر", "⏎", 20f, 0),
        Builtin("space", "فاصله", "فاصله", null, 0f, R.drawable.ic_sc_space),
        // در سبک آیکون فقط مثلث دیده می‌شود (بدون واژهٔ «خط»)؛ نام فقط در سبک متن / هر دو می‌آید
        Builtin("script_next", "خط بعدی", "خط بعد", "▶", 18f, 0),
        Builtin("script_prev", "خط قبلی", "خط قبل", "◀", 18f, 0),
        Builtin("undo", "واگردانی (Undo)", "واگرد", null, 0f, R.drawable.ic_sc_undo),
        Builtin("redo", "تکرار (Redo)", "تکرار", null, 0f, R.drawable.ic_sc_redo),
        Builtin("copy", "کپی", "کپی", null, 0f, R.drawable.ic_sc_copy),
        Builtin("cut", "برش (Cut)", "برش", null, 0f, R.drawable.ic_sc_cut),
        Builtin("paste", "چسباندن (Paste)", "چسباندن", null, 0f, R.drawable.ic_sc_paste),
        Builtin("clipboard", "تاریخچهٔ کلیپ‌بورد", "کلیپ‌بورد", null, 0f, R.drawable.ic_sc_clipboard),
        Builtin("clear", "پاک کردن همهٔ متن", "پاک", null, 0f, R.drawable.ic_sc_clear),
        Builtin("select_all", "انتخاب همه", "همه", null, 0f, R.drawable.ic_sc_select_all),
        Builtin("cursor_start", "رفتن به ابتدای متن", "ابتدا", null, 0f, R.drawable.ic_sc_cursor_start),
        Builtin("cursor_end", "رفتن به انتهای متن", "انتها", null, 0f, R.drawable.ic_sc_cursor_end),
        // همان «تراز متن» تنظیمات متن با چهار گزینه (راست / وسط / چپ / دوطرفه)
        Builtin("text_align", "تراز متن (راست / وسط / چپ / دوطرفه)", "تراز", null, 0f, R.drawable.ic_sc_text_align),
        Builtin("apply_menu_look", "اعمال ظاهر منو روی متن (کادر اصلی)", "ظاهر منو", null, 0f, R.drawable.ic_sc_menu_look)
    ) + INSERT_CHARS.map { Builtin(INS_PREFIX + it.id, it.label, it.caption, it.text, it.glyphSp, 0) }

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
            // «اعمال ظاهر منو» فقط برای صفحهٔ اصلی است؛ در صفحه‌های بدون منوی اصلی (فرهنگ واژگان) دیده نمی‌شود
            if (!includeMenu && k == ACT_APPLY_LOOK) continue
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

    /**
     * درج نویسهٔ یک میانبر. برای جفت‌ها «()» «{}» «[]»: اگر متنی انتخاب شده باشد داخل جفت می‌رود،
     * وگرنه جفت درج می‌شود و مکان‌نما بین دو نویسه می‌ماند.
     */
    fun insertShortcutText(e: EditText, text: String) {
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
            Toast.makeText(ctx, "چیزی برای چسباندن در کلیپ‌بورد نیست", Toast.LENGTH_SHORT).show()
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

    init {
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (restoring) return
                val now = s?.toString() ?: ""
                if (now == last) return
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
            }
        })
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
    }
}
