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

    override fun screenTitle(): String = "لیست زبان‌ها"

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
        addBarAction("تازه‌سازی") { refreshRemote(force = true) }
        addBarAction("＋ زبان") {
            if (isAdmin) showLanguageDialog(null) else toast("افزودن زبان فقط برای ادمین است.")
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
                if (force) toast("فهرست زبان‌ها به‌روز شد")
            }
            if (force) r.onFailure { toast("دریافت فهرست زبان‌ها ناموفق بود: ${friendlyError(it)}") }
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
                    "custom" -> "  (سفارشی)"
                    "override" -> "  (ویرایش‌شده)"
                    else -> ""
                } else ""
                names.addView(label(lang.fa + origin, 14.5f, bold = true))
                val n = counts[lang.id] ?: 0
                val sub = listOf(
                    lang.en,
                    if (lang.rtl) "راست‌به‌چپ" else "چپ‌به‌راست",
                    lang.script,
                    "$n واژه"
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
                                running -> "در حال دانلود فونت…"
                                has -> "حذف فونت این زبان"
                                else -> "دانلود فونت این زبان"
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
                    c.addView(button("ویرایش زبان", filled = false) { showLanguageDialog(lang) }, lp(4))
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
                list.addView(label("★ نشان‌شده‌ها", 13f, bold = true), lp(8))
                favs.forEach { row(it) }
            }
            for (g in LanguageCatalog.groups) {
                list.addView(label(g, 13f, bold = true), lp(14))
                LanguageCatalog.all.filter { it.group == g }.forEach { row(it) }
            }
            if (isAdmin) {
                val hidden = LanguageCatalog.hiddenLanguages()
                if (hidden.isNotEmpty()) {
                    list.addView(label("زبان‌های مخفی‌شده", 13f, bold = true), lp(18))
                    for (h in hidden) {
                        val c = card()
                        c.addView(label("${h.fa} (${h.en})", 14f, bold = true))
                        c.addView(button("نمایش دوباره") {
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
            toast("دانلود فونت «${lang.fa}» شروع شد")
            runSafely { LanguageFonts.download(this@LanguagesActivity, lang.id, lang.fontUrl) { _, _ -> } }
                .onSuccess { toast("فونت «${lang.fa}» نصب شد و برای نمایش واژه‌های این زبان استفاده می‌شود") }
                .onFailure { toast("دانلود فونت ناموفق بود: ${it.message}") }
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
        val idBox = field("شناسهٔ یکتا (لاتین، بدون فاصله؛ مثلاً mitanni)", existing?.id.orEmpty())
        if (existing != null) idBox.isEnabled = false
        val fa = field("نام فارسی (اجباری)", existing?.fa.orEmpty())
        val en = field("نام انگلیسی (اجباری)", existing?.en.orEmpty())
        val group = field("گروه (مثلاً ${LanguageCatalog.G_ANCIENT_IRAN})", existing?.group.orEmpty())
        box.addView(TextView(this).apply { text = "جهت نوشتار" })
        val dir = Spinner(this).apply {
            adapter = ArrayAdapter(this@LanguagesActivity, android.R.layout.simple_spinner_dropdown_item, listOf("راست به چپ (RTL)", "چپ به راست (LTR)"))
            setSelection(if (existing?.rtl == false) 1 else 0)
        }
        box.addView(dir)
        val script = field("دبیرهٔ پیش‌فرض", existing?.script.orEmpty())
        val family = field("خانوادهٔ زبانی (مثلاً هندواروپایی – ایرانی)", existing?.family.orEmpty())
        val period = field("دوره (مثلاً ۵۵۰–۳۳۰ پیش از میلاد)", existing?.period.orEmpty())
        val desc = field("توضیح", existing?.description.orEmpty(), 2)
        val font = field("نشانی فونت (https، فایل ttf/otf؛ اختیاری)", existing?.fontUrl.orEmpty())

        val origin = existing?.let { LanguageCatalog.origin(it.id) }
        val neutral = when (origin) {
            "custom" -> "حذف زبان"
            "override" -> "بازنشانی به پیش‌فرض"
            "base" -> "مخفی‌کردن"
            else -> null
        }
        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "زبان جدید" else "ویرایش «${existing.fa}»")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("ذخیره", null)
            .setNegativeButton("انصراف", null)
        if (neutral != null) builder.setNeutralButton(neutral) { _, _ -> neutralAction(existing!!, origin!!) }
        val dlg = builder.create()
        dlg.setOnShowListener {
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val id = idBox.text.toString().trim().lowercase()
                val faT = fa.text.toString().trim()
                val enT = en.text.toString().trim()
                val url = font.text.toString().trim()
                when {
                    !Regex("[a-z0-9_]{2,40}").matches(id) -> idBox.error = "فقط حرف کوچک لاتین، رقم و _ (۲ تا ۴۰ نویسه)"
                    existing == null && LanguageCatalog.byId(id) != null -> idBox.error = "این شناسه از قبل هست"
                    faT.isEmpty() -> fa.error = "نام فارسی را بنویسید"
                    enT.isEmpty() -> en.error = "نام انگلیسی را بنویسید"
                    url.isNotEmpty() && !url.startsWith("https://") -> font.error = "نشانی باید با https:// شروع شود"
                    else -> {
                        val lang = Language(
                            id = id, fa = faT, en = enT,
                            group = group.text.toString().trim().ifEmpty { "سایر زبان‌ها" },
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
                                .onSuccess { toast("زبان ذخیره شد"); render() }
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
            "custom" -> "زبان «${l.fa}» حذف شود؟ (واژه‌های ثبت‌شده با این زبان پاک نمی‌شوند.)"
            "override" -> "ویرایش‌های «${l.fa}» برگردد به حالت پیش‌فرض برنامه؟"
            else -> "«${l.fa}» از فهرست مخفی شود؟ (بعداً می‌توانید دوباره نشانش دهید.)"
        }
        AlertDialog.Builder(this)
            .setMessage(msg)
            .setPositiveButton("بله") { _, _ ->
                lifecycleScope.launch {
                    runSafely {
                        if (origin == "base") LanguageCatalog.hide(this@LanguagesActivity, l)
                        else LanguageCatalog.deleteDoc(this@LanguagesActivity, l.id)
                    }.onSuccess { render() }.onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
