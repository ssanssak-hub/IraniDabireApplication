package com.example.persianfontkeyboard.wordgame.ui

import android.content.Intent
import android.view.ViewGroup
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.CognateJson
import com.example.persianfontkeyboard.dictionary.PartsOfSpeech
import com.example.persianfontkeyboard.dictionary.WordDetailActivity
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.wordgame.data.GameRepository
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import kotlinx.coroutines.launch

/**
 * «بیشتر دربارهٔ این واژه» پس از حل: نوع واژه، ریشه، هم‌ریشه‌ها در زبان‌های دیگر، مثال‌ها، منبع (کتاب و صفحه)
 * و پیوند به صفحهٔ جزئیات فرهنگ واژگان. اگر واژه هیچ‌کدام را نداشته باشد، چیزی نشان داده نمی‌شود.
 */
object GameWordInfo {

    fun show(act: AppCompatActivity, holder: ViewGroup, word: GameWord) {
        holder.removeAllViews()
        holder.visibility = View.GONE
        val st = GameStyle(act)
        val gen = System.nanoTime()
        holder.tag = gen
        act.lifecycleScope.launch {
            val e = runSafely { GameRepository.get(act).source.entity(word) }.getOrNull() ?: return@launch
            val lines = ArrayList<String>()
            if (e.partOfSpeech.isNotBlank()) lines.add("🏷 " + PartsOfSpeech.label(e.partOfSpeech))
            if (e.etymology.isNotBlank()) lines.add(AppLang.t("🌱 ریشه: ", "🌱 Etymology: ") + e.etymology.trim())
            val cognates = CognateJson.parse(e.cognates).take(4)
            if (cognates.isNotEmpty()) {
                lines.add(
                    AppLang.t("🔗 هم‌ریشه‌ها: ", "🔗 Cognates: ") +
                        cognates.joinToString(" ، ") { c -> if (c.language.isBlank()) c.form else "${c.form} (${c.language})" }
                )
            }
            for (ex in e.examples.filter { it.isNotBlank() }.take(2)) lines.add("💬 " + ex.trim())
            if (e.sourceBook.isNotBlank()) {
                lines.add(
                    AppLang.t("📚 منبع: ", "📚 Source: ") + e.sourceBook +
                        (if (e.sourcePage > 0) AppLang.t(" (ص ${e.sourcePage})", " (p. ${e.sourcePage})") else "")
                )
            }
            if (act.isFinishing || act.isDestroyed || holder.tag != gen) return@launch
            holder.removeAllViews()
            for (l in lines) holder.addView(st.label(l, 12f, dim = true), st.lp(3))
            holder.addView(st.button(AppLang.t("📖 جزئیات در فرهنگ واژگان", "📖 Details in the Dictionary"), filled = false) {
                act.startActivity(Intent(act, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, e.id))
            }, st.lp(6))
            holder.visibility = View.VISIBLE
        }
    }
}
