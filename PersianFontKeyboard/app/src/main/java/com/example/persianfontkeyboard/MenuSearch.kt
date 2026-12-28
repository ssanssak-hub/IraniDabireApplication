package com.example.persianfontkeyboard

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.content.Context
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import android.widget.EditText
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.navigation.NavigationView

/**
 * کادر جستجوی بالای منوی اصلی: آیتم‌های منو و تنظیمات درون آن‌ها.
 * با لمس نتیجه، بخش مربوط باز می‌شود و گزینه پیدا و برجسته می‌شود.
 */
object MenuSearch {

    /** [steps] متن‌هایی است که پس از باز شدن [menuId] دنبال می‌شود؛ همهٔ مرحله‌ها جز آخری لمس می‌شوند. */
    private class Entry(
        val menuId: Int,
        val title: String,
        val path: String,
        val keywords: String = "",
        val steps: List<String> = emptyList(),
        /** اگر داده شود، به‌جای آیتم منو همین صفحه باز می‌شود. */
        val screen: Class<*>? = null
    )

    /** آیتم‌هایی که با لمس، کاری را بی‌درنگ انجام می‌دهند؛ پیش از اجرا پرسیده می‌شود. */
    private val ACTIONS = setOf(
        R.id.nav_toggle_dark, R.id.nav_rotation_sync, R.id.nav_glide_typing, R.id.nav_system_keyboard,
        R.id.nav_undo, R.id.nav_redo, R.id.nav_clear_quick_chars, R.id.nav_screenshot,
        R.id.nav_export_transparent, R.id.nav_share_app, R.id.nav_backup_share, R.id.nav_telegram_channel
    )

    fun install(act: AppCompatActivity, nav: NavigationView, closeDrawer: () -> Unit, run: (MenuItem) -> Unit) {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = EditText(act).apply {
            hint = AppLang.t("🔍  جستجو در منو و تنظیمات…", "🔍  Search menu and settings…")
            textSize = 14f
            isSingleLine = true
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_SEARCH
            textDirection = View.TEXT_DIRECTION_LOCALE
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
            setHintTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), ThemeManager.themeColor(act, R.attr.appAccent))
                setColor(ThemeManager.themeColor(act, R.attr.appSurface))
            }
        }
        val results = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            tag = MainMenuStyler.HEADER_TAG
            setPadding(dp(12), dp(12), dp(12), dp(8))
            addView(box, LinearLayout.LayoutParams(-1, -2))
            addView(results, LinearLayout.LayoutParams(-1, -2))
        }
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = show(act, nav, box, results, closeDrawer, run)
        })
        nav.addHeaderView(header)
    }

    private fun entries(nav: NavigationView): List<Entry> {
        val menu = nav.menu
        val out = ArrayList<Entry>()
        val main = AppLang.t("منوی اصلی", "Main menu")
        val synonyms = mapOf(
            R.id.nav_select_font to "فونت قلم انتخاب افزودن بروزرسانی دانلود font",
            R.id.nav_toggle_dark to "تم تاریک روشن شب رنگ theme dark",
            R.id.nav_text_settings to "اندازه رنگ متن میانبر کیبورد size color",
            R.id.nav_backup to "پشتیبان ذخیره backup",
            R.id.nav_security to "قفل رمز اثر انگشت lock",
            R.id.nav_language to "زبان فارسی انگلیسی language"
        )
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            if (item.isVisible) out.add(Entry(item.itemId, item.title.toString(), main, synonyms[item.itemId].orEmpty()))
        }
        fun sub(menuId: Int, fa: String, en: String, keywords: String = "", vararg before: String) {
            val parent = menu.findItem(menuId)?.takeIf { it.isVisible } ?: return
            val title = AppLang.t(fa, en)
            out.add(Entry(menuId, title, "$main ← ${parent.title}", keywords, before.toList() + title))
        }
        val text = R.id.nav_text_settings
        sub(text, "تنظیمات متن", "Text settings", "اندازه تراز فاصله سطر")
        sub(text, "رنگ متن", "Text color")
        sub(text, "پالت از روی عکس", "Palette from photo", "رنگ")
        sub(text, "تنظیمات میانبرها", "Shortcut settings", "دکمه آیکون")
        sub(text, "ابعاد کیبورد اپلیکیشن", "App keyboard size", "اندازه ارتفاع کلید")
        val shortcuts = AppLang.t("تنظیمات میانبرها", "Shortcut settings")
        sub(text, "اندازهٔ آیکون‌ها", "Icon size", "میانبر", shortcuts)
        sub(text, "میانبرهای سفارشی ساخته‌شده", "Custom shortcuts you made", "", shortcuts)
        val size = AppLang.t("ابعاد کیبورد اپلیکیشن", "App keyboard size")
        sub(text, "نمایش خطوط استفاده‌شدهٔ کیبورد", "Show recently used scripts", "اخیر خط کیبورد", size)
        sub(text, "جای کیبورد روی صفحه", "Keyboard position on screen", "", size)
        sub(text, "اندازهٔ آماده", "Quick sizes", "کیبورد", size)
        val welcome = R.id.nav_welcome_settings
        sub(welcome, "👤 نام من", "👤 My name")
        sub(welcome, "📝 متن خوش‌آمدگویی", "📝 Welcome text", "پیام")
        sub(welcome, "🔤 خط‌هایی که نمایش داده شوند", "🔤 Lines to show", "دبیره پهلوی میخی")
        sub(welcome, "✨ جلوه‌ها و افکت‌ها", "✨ Effects", "انیمیشن")
        sub(welcome, "نمایش نام خط بالای هر جمله", "Show the script name above each sentence")
        val font = R.id.nav_select_font
        sub(font, "افزودن فونت از گوشی", "Add a font from the phone", "فایل ttf")
        sub(font, "لیست فونت گوشی", "Phone font list")
        sub(font, "دانلود و به‌روزرسانی فونت‌ها", "Download and update fonts", "بروزرسانی")
        sub(font, "😀 فونت‌های ایموجی (دانلود و به‌روزرسانی)", "😀 Emoji fonts (download and update)", "شکلک")
        sub(font, "گلیف‌های خالی", "Empty glyphs", "گلیف خالی کم‌رنگ حذف glyph")
        val dict = R.id.nav_dictionary_hub
        sub(dict, "جستجوی واژگان", "Word search", "لغت معنی")
        sub(dict, "تالار گفتگو", "Public forum", "چت")
        sub(dict, "تالار عمومی آفلاین", "Offline public hall", "بلوتوث وای‌فای")
        sub(dict, "پیام‌های ذخیره‌شدهٔ من", "My saved messages")
        sub(dict, "تالار کتیبه‌ها (VR)", "Inscription hall (VR)")
        sub(dict, "جستجو با عکس کتیبه", "Search by inscription photo")
        sub(dict, "پیشنهاد واژه هنگام تایپ", "Word suggestions while typing")
        sub(dict, "دانلود دیکشنری", "Download dictionary", "فرهنگ")
        sub(dict, "دیکشنری‌های من", "My dictionaries")
        sub(dict, "کتابخانه اپلیکیشن", "App library")
        sub(dict, "واژگان سریع ذخیره‌شده", "Saved quick words")
        sub(dict, "ساخت دیکشنری جدید", "Create a new dictionary")
        val lock = R.id.nav_security
        sub(lock, "روش قفل", "Lock method", "رمز اثر انگشت امنیت")
        sub(lock, "قفل شدن پس از خروج از برنامه", "Lock after leaving the app", "امنیت زمان")
        out.add(
            Entry(
                0, AppLang.t("حساب کاربری", "User account"), main,
                "پروفایل ثبت‌نام ورود آیدی profile account sign in",
                screen = com.example.persianfontkeyboard.dictionary.AuthActivity::class.java
            )
        )
        return out
    }

    /** نتایج زیر همان کادر جستجو (بدون پنجرهٔ جدید). */
    private fun show(
        act: AppCompatActivity,
        nav: NavigationView,
        box: EditText,
        results: LinearLayout,
        closeDrawer: () -> Unit,
        run: (MenuItem) -> Unit
    ) {
        results.removeAllViews()
        val q = box.text.toString()
        if (q.isBlank()) return
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun row(value: String, onClick: (() -> Unit)?) = results.addView(TextView(act).apply {
            text = value
            textSize = 13f
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
            if (onClick != null) setOnClickListener { onClick() }
        })
        fun done() {
            val ime = act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            ime.hideSoftInputFromWindow(box.windowToken, 0)
            box.text.clear()
            box.clearFocus()
        }
        val shown = entries(nav).filter { SearchNorm.matches("${it.title} ${it.keywords} ${it.path}", q) }
            // هم‌نام بودن عنوان مهم‌تر از کلیدواژه است
            .sortedBy { if (SearchNorm.matches(it.title, q)) 0 else 1 }
        if (shown.isEmpty()) row(AppLang.t("چیزی پیدا نشد.", "Nothing found."), null)
        for (entry in shown) row("${entry.title}\n${entry.path}") {
            done()
            if (entry.screen != null) {
                closeDrawer()
                act.startActivity(android.content.Intent(act, entry.screen))
            } else nav.menu.findItem(entry.menuId)?.let { item ->
                val go = {
                    closeDrawer()
                    run(item)
                    if (entry.steps.isNotEmpty()) follow(act, entry.steps, 0, 0)
                }
                if (entry.menuId in ACTIONS) {
                    AlertDialog.Builder(act)
                        .setTitle(item.title)
                        .setMessage(AppLang.t("این گزینه اجرا شود؟", "Run this option?"))
                        .setPositiveButton(AppLang.t("اجرا", "Run")) { _, _ -> go() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showStyled()
                } else go()
            }
        }
    }

    /** پنجرهٔ باز شده (دیالوگ یا صفحه) را برای متن مرحله می‌گردد؛ تا حدود ۳ ثانیه دوباره تلاش می‌کند. */
    private fun follow(act: AppCompatActivity, steps: List<String>, step: Int, attempt: Int) {
        act.window.decorView.postDelayed({
            val roots: List<View> = if (Build.VERSION.SDK_INT >= 29) {
                // پنجرهٔ تازه‌باز (دیالوگ/صفحه) اول؛ خودِ صفحهٔ اصلی کنار گذاشته می‌شود
                WindowInspector.getGlobalWindowViews().filter { it !== act.window.decorView }.reversed()
            } else listOf(act.window.decorView)
            val target = SearchNorm.of(steps[step])
            val found = roots.firstNotNullOfOrNull { find(it, target) }
            when {
                found == null -> if (attempt < 8) follow(act, steps, step, attempt + 1)
                step < steps.lastIndex -> {
                    click(found)
                    follow(act, steps, step + 1, 0)
                }
                else -> highlight(found)
            }
        }, 350L)
    }

    private fun find(view: View, target: String): View? {
        if (view.visibility != View.VISIBLE) return null
        if (view is TextView && view !is EditText && SearchNorm.of(view.text).contains(target)) return view
        if (view is ListView) {
            val a = view.adapter
            for (i in 0 until (a?.count ?: 0)) {
                if (SearchNorm.of(a.getItem(i).toString()).contains(target) &&
                    (i < view.firstVisiblePosition || i > view.lastVisiblePosition)
                ) {
                    view.setSelection(i)
                    return null // در تلاش بعدی سطر ساخته شده است
                }
            }
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) find(view.getChildAt(i), target)?.let { return it }
        }
        return null
    }

    private fun click(view: View) {
        var v: View = view
        while (true) {
            val parent = v.parent
            if (parent is ListView) {
                val position = parent.getPositionForView(v)
                parent.performItemClick(v, position, parent.adapter.getItemId(position))
                return
            }
            if (v.hasOnClickListeners()) {
                v.performClick()
                return
            }
            v = parent as? View ?: return
        }
    }

    private fun highlight(view: View) {
        view.requestRectangleOnScreen(android.graphics.Rect(0, 0, view.width, view.height), false)
        val old = view.foreground.takeIf { Build.VERSION.SDK_INT >= 23 }
        val mark = ColorDrawable(0x66FFC107)
        var blink = 0
        val toggle = object : Runnable {
            override fun run() {
                view.foreground = if (blink % 2 == 0) mark else old
                if (++blink < 6) view.postDelayed(this, 350L)
            }
        }
        toggle.run()
    }
}
