package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** فهرست زبان‌ها: تعداد واژه‌ها، نشان‌کردن (Bookmark) و رفتن به جستجو در همان زبان. */
class LanguagesActivity : BaseDictActivity() {

    private lateinit var repo: DictionaryRepository
    private lateinit var list: LinearLayout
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
    }

    override fun onResume() {
        super.onResume()
        render()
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
                    gravity = android.view.Gravity.CENTER_VERTICAL
                }
                val names = LinearLayout(this@LanguagesActivity).apply { orientation = LinearLayout.VERTICAL }
                names.addView(label(lang.fa, 14.5f, bold = true))
                val n = counts[lang.id] ?: 0
                val sub = listOf(
                    lang.en,
                    if (lang.rtl) "راست‌به‌چپ" else "چپ‌به‌راست",
                    lang.script,
                    "$n واژه"
                ).filter { it.isNotBlank() }.joinToString("  ·  ")
                names.addView(label(sub, 11f, secondary = true), lp(2))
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
        }
    }
}
