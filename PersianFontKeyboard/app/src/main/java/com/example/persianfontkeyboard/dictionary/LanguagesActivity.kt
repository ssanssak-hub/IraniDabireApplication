package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * فهرست زبان‌ها: تعداد واژه‌ها، نشان‌کردن، دانلود فونت زبان (fontUrl) و رفتن به جستجو.
 * ادمین می‌تواند زبان جدید اضافه، زبان‌ها را ویرایش، مخفی یا بازنشانی کند (ذخیره در Firestore، مجموعهٔ languages).
 */
class LanguagesActivity : BaseDictActivity() {

    private lateinit var repo: DictionaryRepository
    private lateinit var list: LinearLayout
    private var isAdmin = false
    private val fontJobs = HashMap<String, Job>()
    private val prefs by lazy { getSharedPreferences("dictionary_prefs", Context.MODE_PRIVATE) }

    override fun screenTitle(): String = AppLang.t("لیست زبان‌ها", "Language list")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(list, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addBarAction(AppLang.t("تازه‌سازی", "Refresh")) { refreshRemote(force = true) }
        addBarAction(AppLang.t("＋ زبان", "＋ Language")) {
            if (isAdmin) showLanguageDialog(null) else toast(AppLang.t("افزودن زبان فقط برای ادمین است.", "Adding a language is only for the admin."))
        }
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            isAdmin = AuthRepository.isAdmin()
            render()
        }
        refreshRemote(force = false)
    }

    private fun refreshRemote(force: Boolean) {
        lifecycleScope.launch {
            val r = runSafely { LanguageCatalog.refresh(this@LanguagesActivity, force) }
            r.onSuccess {
                if (it) render()
                if (force) toast(AppLang.t("فهرست زبان‌ها به‌روز شد", "The language list was updated"))
            }
            if (force) r.onFailure { toast(AppLang.t("دریافت فهرست زبان‌ها ناموفق بود: ${friendlyError(it)}", "Receiving the language list failed: ${friendlyError(it)}")) }
        }
    }

    private fun bookmarks(): MutableSet<String> =
        (prefs.getStringSet("bookmarked_languages", emptySet()) ?: emptySet()).toMutableSet()

    private fun render() {
        lifecycleScope.launch {
            repo.ensureSeeded()
            val counts = repo.languageCounts()
            val marked = bookmarks()
            list.removeAllViews()

            fun row(lang: Language) {
                val c = card()
                val top = LinearLayout(this@LanguagesActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val names = LinearLayout(this@LanguagesActivity).apply { orientation = LinearLayout.VERTICAL }
                val origin = if (isAdmin) when (LanguageCatalog.origin(lang.id)) {
                    "custom" -> AppLang.t("  (سفارشی)", "  (custom)")
                    "override" -> AppLang.t("  (ویرایش‌شده)", "  (edited)")
                    else -> ""
                } else ""
                names.addView(label(lang.fa + origin, 14.5f, bold = true))
                val n = counts[lang.id] ?: 0
                val sub = listOf(
                    lang.en,
                    if (lang.rtl) AppLang.t("راست‌به‌چپ", "Right-to-left") else AppLang.t("چپ‌به‌راست", "Left-to-right"),
                    lang.script,
                    AppLang.t("$n واژه", "$n words")
                ).filter { it.isNotBlank() }.joinToString("  ·  ")
                names.addView(label(sub, 11f, secondary = true), lp(2))
                val info = listOf(lang.family, lang.period).filter { it.isNotBlank() }.joinToString("  ·  ")
                if (info.isNotBlank()) names.addView(label(info, 11f, secondary = true), lp(2))
                if (lang.description.isNotBlank()) names.addView(label(lang.description, 12f), lp(4))
                top.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
                top.addView(TextView(this@LanguagesActivity).apply {
                    text = if (lang.id in marked) "★" else "☆"
                    textSize = 24f
                    setTextColor(textColor())
                    setPadding(dp(10), dp(4), dp(4), dp(4))
                    setOnClickListener {
                        val m = bookmarks()
                        if (!m.add(lang.id)) m.remove(lang.id)
                        prefs.edit().putStringSet("bookmarked_languages", m).apply()
                        render()
                    }
                })
                c.addView(top)

                if (lang.fontUrl.isNotBlank()) {
                    val has = LanguageFonts.isDownloaded(this@LanguagesActivity, lang.id)
                    val running = fontJobs[lang.id]?.isActive == true
                    c.addView(
                        button(
                            when {
                                running -> AppLang.t("در حال دانلود فونت…", "Downloading the font…")
                                has -> AppLang.t("حذف فونت این زبان", "Delete this language's font")
                                else -> AppLang.t("دانلود فونت این زبان", "Download this language's font")
                            },
                            filled = !has
                        ) {
                            if (running) return@button
                            if (has) {
                                LanguageFonts.delete(this@LanguagesActivity, lang.id)
                                render()
                            } else {
                                downloadFont(lang)
                            }
                        },
                        lp(6)
                    )
                }
                if (isAdmin) {
                    c.addView(button(AppLang.t("ویرایش زبان", "Edit language"), filled = false) { showLanguageDialog(lang) }, lp(4))
                }
                c.setOnClickListener {
                    startActivity(
                        Intent(this@LanguagesActivity, WordSearchActivity::class.java)
                            .putExtra(WordSearchActivity.EXTRA_LANGUAGE, lang.id)
                    )
                }
                list.addView(c, lp(6))
            }

            val favs = LanguageCatalog.all.filter { it.id in marked }
            if (favs.isNotEmpty()) {
                list.addView(label(AppLang.t("★ نشان‌شده‌ها", "★ Starred"), 13f, bold = true), lp(8))
                favs.forEach { row(it) }
            }
            for (g in LanguageCatalog.groups) {
                list.addView(label(g, 13f, bold = true), lp(14))
                LanguageCatalog.all.filter { it.group == g }.forEach { row(it) }
            }
            if (isAdmin) {
                val hidden = LanguageCatalog.hiddenLanguages()
                if (hidden.isNotEmpty()) {
                    list.addView(label(AppLang.t("زبان‌های مخفی‌شده", "Hidden languages"), 13f, bold = true), lp(18))
                    for (h in hidden) {
                        val c = card()
                        c.addView(label("${h.fa} (${h.en})", 14f, bold = true))
                        c.addView(button(AppLang.t("نمایش دوباره", "Show again")) {
                            lifecycleScope.launch {
                                runSafely { LanguageCatalog.deleteDoc(this@LanguagesActivity, h.id) }
                                    .onSuccess { render() }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }, lp(6))
                        list.addView(c, lp(6))
                    }
                }
            }
        }
    }

    private fun downloadFont(lang: Language) {
        fontJobs[lang.id] = lifecycleScope.launch {
            toast(AppLang.t("دانلود فونت «${lang.fa}» شروع شد", "Downloading the font of “${lang.fa}” started"))
            runSafely { LanguageFonts.download(this@LanguagesActivity, lang.id, lang.fontUrl) { _, _ -> } }
                .onSuccess { toast(AppLang.t("فونت «${lang.fa}» نصب شد و برای نمایش واژه‌های این زبان استفاده می‌شود", "The font of “${lang.fa}” was installed and is used to show this language's words")) }
                .onFailure { toast(AppLang.t("دانلود فونت ناموفق بود: ${it.message}", "The font download failed: ${it.message}")) }
            fontJobs.remove(lang.id)
            render()
        }
        render()
    }

    // ------------------------------------------------------------ ویرایش زبان (ادمین)

    private fun showLanguageDialog(existing: Language?) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(4))
        }
        fun field(hint: String, value: String, lines: Int = 1): EditText = EditText(this).apply {
            this.hint = hint
            setText(value)
            if (lines > 1) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = lines
            }
            box.addView(this)
        }
        val idBox = field(AppLang.t("شناسهٔ یکتا (لاتین، بدون فاصله؛ مثلاً mitanni)", "Unique ID (Latin, no spaces; for example mitanni)"), existing?.id.orEmpty())
        if (existing != null) idBox.isEnabled = false
        val fa = field(AppLang.t("نام فارسی (اجباری)", "Persian name (required)"), existing?.fa.orEmpty())
        val en = field(AppLang.t("نام انگلیسی (اجباری)", "English name (required)"), existing?.en.orEmpty())
        val group = field(AppLang.t("گروه (مثلاً ${LanguageCatalog.G_ANCIENT_IRAN})", "Group (for example ${LanguageCatalog.G_ANCIENT_IRAN})"), existing?.group.orEmpty())
        box.addView(TextView(this).apply { text = AppLang.t("جهت نوشتار", "Writing direction") })
        val dir = Spinner(this).apply {
            adapter = ArrayAdapter(this@LanguagesActivity, android.R.layout.simple_spinner_dropdown_item, listOf(AppLang.t("راست به چپ (RTL)", "Right to left (RTL)"), AppLang.t("چپ به راست (LTR)", "Left to right (LTR)")))
            setSelection(if (existing?.rtl == false) 1 else 0)
        }
        box.addView(dir)
        val script = field(AppLang.t("دبیرهٔ پیش‌فرض", "Default script"), existing?.script.orEmpty())
        val family = field(AppLang.t("خانوادهٔ زبانی (مثلاً هندواروپایی – ایرانی)", "Language family (for example Indo-European – Iranian)"), existing?.family.orEmpty())
        val period = field(AppLang.t("دوره (مثلاً ۵۵۰–۳۳۰ پیش از میلاد)", "Period (for example 550–330 BCE)"), existing?.period.orEmpty())
        val desc = field(AppLang.t("توضیح", "Description"), existing?.description.orEmpty(), 2)
        val font = field(AppLang.t("نشانی فونت (https، فایل ttf/otf؛ اختیاری)", "Font address (https, ttf/otf file; optional)"), existing?.fontUrl.orEmpty())

        val origin = existing?.let { LanguageCatalog.origin(it.id) }
        val neutral = when (origin) {
            "custom" -> AppLang.t("حذف زبان", "Delete language")
            "override" -> AppLang.t("بازنشانی به پیش‌فرض", "Reset to default")
            "base" -> AppLang.t("مخفی‌کردن", "Hide")
            else -> null
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) AppLang.t("زبان جدید", "New language") else AppLang.t("ویرایش «${existing.fa}»", "Edit “${existing.fa}”"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        if (neutral != null) builder.setNeutralButton(neutral) { _, _ -> neutralAction(existing!!, origin!!) }
        val dlg = builder.create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val id = idBox.text.toString().trim().lowercase()
                val faT = fa.text.toString().trim()
                val enT = en.text.toString().trim()
                val url = font.text.toString().trim()
                when {
                    !Regex("[a-z0-9_]{2,40}").matches(id) -> idBox.error = AppLang.t("فقط حرف کوچک لاتین، رقم و _ (۲ تا ۴۰ نویسه)", "Only lowercase Latin letters, digits and _ (2 to 40 characters)")
                    existing == null && LanguageCatalog.byId(id) != null -> idBox.error = AppLang.t("این شناسه از قبل هست", "This ID already exists")
                    faT.isEmpty() -> fa.error = AppLang.t("نام فارسی را بنویسید", "Write the Persian name")
                    enT.isEmpty() -> en.error = AppLang.t("نام انگلیسی را بنویسید", "Write the English name")
                    url.isNotEmpty() && !url.startsWith("https://") -> font.error = AppLang.t("نشانی باید با https:// شروع شود", "The address must start with https://")
                    else -> {
                        val lang = Language(
                            id = id, fa = faT, en = enT,
                            group = group.text.toString().trim().ifEmpty { AppLang.t("سایر زبان‌ها", "Other languages") },
                            rtl = dir.selectedItemPosition == 0,
                            script = script.text.toString().trim(),
                            family = family.text.toString().trim(),
                            period = period.text.toString().trim(),
                            description = desc.text.toString().trim(),
                            fontUrl = url,
                            scripts = existing?.scripts ?: emptyList()
                        )
                        dlg.dismiss()
                        lifecycleScope.launch {
                            runSafely { LanguageCatalog.save(this@LanguagesActivity, lang) }
                                .onSuccess { toast(AppLang.t("زبان ذخیره شد", "The language was saved")); render() }
                                .onFailure { toast(friendlyError(it)) }
                        }
                    }
                }
            }
        }
        dlg.showStyled()
    }

    private fun neutralAction(l: Language, origin: String) {
        val msg = when (origin) {
            "custom" -> AppLang.t("زبان «${l.fa}» حذف شود؟ (واژه‌های ثبت‌شده با این زبان پاک نمی‌شوند.)", "Delete the language “${l.fa}”? (Words recorded with this language aren't deleted.)")
            "override" -> AppLang.t("ویرایش‌های «${l.fa}» برگردد به حالت پیش‌فرض برنامه؟", "Reset the edits of “${l.fa}” to the app's default?")
            else -> AppLang.t("«${l.fa}» از فهرست مخفی شود؟ (بعداً می‌توانید دوباره نشانش دهید.)", "Hide “${l.fa}” from the list? (You can show it again later.)")
        }
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setPositiveButton(AppLang.t("بله", "Yes")) { _, _ ->
                lifecycleScope.launch {
                    runSafely {
                        if (origin == "base") LanguageCatalog.hide(this@LanguagesActivity, l)
                        else LanguageCatalog.deleteDoc(this@LanguagesActivity, l.id)
                    }.onSuccess { render() }.onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
