package com.example.persianfontkeyboard.wordgame.ui

import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.handwriting.HandwritingEntity
import com.example.persianfontkeyboard.handwriting.HandwritingRepository
import com.example.persianfontkeyboard.handwriting.HandwritingSettings
import com.example.persianfontkeyboard.handwriting.HandwritingUi
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import kotlinx.coroutines.launch

/**
 * نمایش «دست‌خط اختصاصی» یک واژهٔ بازی. دست‌خط از سه راه پیدا می‌شود (به همین ترتیب):
 *  ۱) دست‌خطی که به خودِ همین واژهٔ دیکشنری وصل است (شناسهٔ واژه)،
 *  ۲) دست‌خطی که شکل نرمال‌شدهٔ واژه را دارد (حتی اگر در دیکشنری دیگری یا بدون دیکشنری ثبت شده باشد)،
 *  ۳) دست‌خط تأییدشدهٔ آنلاین (اگر کاربر در تنظیمات دست‌خط اجازه داده باشد؛ برای دفعهٔ بعد در گوشی ذخیره می‌شود).
 * اگر چیزی پیدا نشود [holder] خالی و نامرئی می‌ماند.
 */
object GameHandwriting {

    fun show(act: AppCompatActivity, holder: ViewGroup, word: GameWord, heightDp: Int = 100) {
        holder.removeAllViews()
        holder.visibility = View.GONE
        if (!HandwritingSettings.enabled(act, HandwritingSettings.Place.GAME)) return
        val gen = System.nanoTime()
        holder.tag = gen
        act.lifecycleScope.launch {
            val repo = HandwritingRepository.get(act)
            val entity = runSafely { DictionaryRepository.get(act).word(word.id) }.getOrNull()
            var found: HandwritingEntity? = entity?.let { e -> runSafely { repo.forWord(e) }.getOrNull() }
            if (found == null) found = runSafely { repo.forTerm(word.term) }.getOrNull()
            if (found == null && word.phonetic.isNotBlank()) found = runSafely { repo.forTerm(word.phonetic) }.getOrNull()
            if (found == null) {
                // محلی نبود: مسیر مشترکِ برنامه (جستجوی دست‌خط تأییدشدهٔ آنلاین و ذخیره برای بعد)
                if (act.isFinishing || act.isDestroyed || holder.tag != gen) return@launch
                HandwritingUi.fillText(
                    act, holder, listOf(word.term, word.phonetic),
                    HandwritingSettings.Place.GAME, heightDp, tryWords = false
                )
                return@launch
            }
            val shape = repo.shapeOf(found) ?: return@launch
            if (act.isFinishing || act.isDestroyed || holder.tag != gen) return@launch
            holder.removeAllViews()
            holder.addView(
                HandwritingUi.card(act, shape, heightDp),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            holder.visibility = View.VISIBLE
        }
    }
}
