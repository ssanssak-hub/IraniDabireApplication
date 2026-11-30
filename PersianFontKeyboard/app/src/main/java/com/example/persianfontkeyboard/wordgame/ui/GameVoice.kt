package com.example.persianfontkeyboard.wordgame.ui

import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.SttDialog
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.wordgame.data.GameRepository
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import kotlinx.coroutines.launch

/**
 * صدای بازی واژگان، با همان موتورهای فرهنگ واژگان و با همان تنظیماتی که کاربر در صفحه‌هایشان گذاشته:
 *  ▪ «موتور گفتار» ([AudioHelper]): صدای ضبط‌شدهٔ واژه ← نشانی صوتی ← تلفظ ماشینی (موتور، صدا، سرعت، زیر و بمی).
 *  ▪ «موتور صدا به متن» ([SttDialog]): پاسخ با صدا و سنجش تلفظ.
 *
 * باید هنگام ساخت Activity ساخته شود (مثلاً property)، چون [SttDialog] درخواست اجازهٔ میکروفون را پیش از شروع صفحه ثبت می‌کند.
 */
class GameVoice(private val act: AppCompatActivity) {

    private val stt = SttDialog(act)
    private var audio: AudioHelper? = null

    private fun helper(): AudioHelper = audio ?: AudioHelper(act.applicationContext).also { audio = it }

    private fun toast(msg: String) = Toast.makeText(act, msg, Toast.LENGTH_LONG).show()

    /** رکورد کامل واژه (صدا و آوانگاری)؛ اگر دیگر در دیکشنری نبود، از خودِ واژهٔ بازی ساخته می‌شود. */
    private suspend fun entityOf(word: GameWord): WordEntity =
        runSafely { GameRepository.get(act).source.entity(word) }.getOrNull()
            ?: WordEntity(
                id = word.id,
                dictionaryId = word.dictionaryId,
                term = word.term,
                farsi = word.meaning,
                english = word.english,
                phonetic = word.phonetic
            )

    /** تلفظ خودِ واژه (پس از حل). slow = آهسته برای یادگیری. */
    fun pronounce(word: GameWord, slow: Boolean = false) {
        act.lifecycleScope.launch {
            val e = entityOf(word)
            helper().playWord(e, onError = { toast(it) }, slow = slow)
        }
    }

    /**
     * خواندن سرنخِ مرحله (پیش از حل)؛ فقط همان چیزی که روی صفحه نوشته شده خوانده می‌شود، پس چیزی لو نمی‌رود:
     * اگر سرنخ آوانگاری است تلفظ واژه، و اگر معنی است همان معنی خوانده می‌شود.
     */
    fun speakClue(word: GameWord, clueIsPhonetic: Boolean) {
        act.lifecycleScope.launch {
            val e = entityOf(word)
            if (clueIsPhonetic) helper().playWord(e, onError = { toast(it) })
            else helper().speakMeaning(e, onError = { toast(it) })
        }
    }

    /** «بگویید تا بنویسم»: واژه را بگو؛ نتیجهٔ انتخاب‌شده از [onPick] می‌آید. زبان گفتار = زبان همین بازی. */
    fun listen(key: PlayKey, onPick: (SttDialog.Pick) -> Unit) {
        stt.show(languageId = key.language.takeIf { it.isNotBlank() }, ownScript = true, onPick = onPick)
    }

    /** سنجش تلفظ کاربر با تلفظ مرجعِ واژه. */
    fun practice(word: GameWord, key: PlayKey) {
        act.lifecycleScope.launch {
            val e = entityOf(word)
            stt.show(languageId = key.language.takeIf { it.isNotBlank() }, practiceWord = e)
        }
    }

    fun stop() {
        audio?.stop()
    }

    fun release() {
        audio?.release()
        audio = null
    }
}
