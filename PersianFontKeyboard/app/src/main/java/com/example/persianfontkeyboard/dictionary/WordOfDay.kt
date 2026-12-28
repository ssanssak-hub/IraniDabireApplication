package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.google.android.material.navigation.NavigationView
import kotlinx.coroutines.launch

/** «واژهٔ روز» در سرصفحهٔ منوی اصلی؛ روزی یک بار انتخاب و ذخیره می‌شود. */
object WordOfDay {
    fun install(act: AppCompatActivity, nav: NavigationView) {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        fun line(size: Float) = TextView(act).apply {
            textSize = size
            setTextColor(ThemeManager.themeColor(act, R.attr.appText))
        }
        val title = line(11.5f).apply { text = AppLang.t("📅 واژهٔ روز", "📅 Word of the day") }
        val writing = line(22f).apply { typeface = AncientGlyphs.baseTypeface(act) }
        val meaning = line(13f)
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), 0)
            visibility = View.GONE
            addView(title)
            addView(writing)
            addView(meaning)
        }
        nav.addHeaderView(box)

        val prefs = act.getSharedPreferences("word_of_day", Context.MODE_PRIVATE)
        act.lifecycleScope.launch {
            runSafely {
                val repo = DictionaryRepository.get(act)
                val day = System.currentTimeMillis() / 86_400_000L
                var word = if (prefs.getLong("day", -1) == day) repo.word(prefs.getString("id", "").orEmpty()) else null
                if (word == null) {
                    val dicts = repo.allDictionaries().filter { it.wordCount > 0 }
                    val total = dicts.sumOf { it.wordCount }
                    if (total == 0) return@runSafely
                    var index = (day % total).toInt()
                    val dict = dicts.first { if (index < it.wordCount) true else { index -= it.wordCount; false } }
                    val words = repo.wordsOf(dict.dictionary.id)
                    word = words.getOrNull(index % words.size.coerceAtLeast(1)) ?: return@runSafely
                    prefs.edit().putLong("day", day).putString("id", word.id).apply()
                }
                val w = word
                writing.text = w.iranianWriting.ifBlank { w.term }
                meaning.text = listOf(w.phonetic, w.farsi).filter { it.isNotBlank() }.joinToString(" — ")
                box.visibility = View.VISIBLE
                box.setOnClickListener {
                    act.startActivity(Intent(act, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                }
            }
        }
    }
}
