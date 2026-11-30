package com.example.persianfontkeyboard.wordgame.domain

import java.util.Random

/** بازی‌های چندگزینه‌ای روی همان واژه‌های بازی. */
enum class ChoiceMode(val id: String) {
    /** واژه را می‌بینید، معنی درست را انتخاب کنید. */
    MEANING("meaning"),

    /** معنی را می‌بینید، واژهٔ درست را انتخاب کنید. */
    WORD("word"),

    /** تلفظ را می‌شنوید، واژهٔ درست را انتخاب کنید. */
    LISTEN("listen"),

    /** واژه را به خط خودش می‌بینید، آوانگاری درست را انتخاب کنید («خواندن دبیره»). */
    READ("read");

    companion object {
        fun fromId(id: String?): ChoiceMode = values().firstOrNull { it.id == id } ?: MEANING
    }
}

class ChoiceQuestion(
    val word: GameWord,
    /** متن پرسش (خالی در حالت شنیداری). */
    val prompt: String,
    val options: List<String>,
    val correct: Int
)

/** ساخت پرسش‌ها؛ خالص و بدون اندروید. */
object ChoiceBuilder {
    const val OPTIONS = 4

    private fun written(w: GameWord) = GameText.join(w.units)

    private fun answerOf(mode: ChoiceMode, w: GameWord): String = when (mode) {
        ChoiceMode.MEANING -> w.meaning.trim()
        ChoiceMode.WORD, ChoiceMode.LISTEN -> written(w)
        ChoiceMode.READ -> w.phonetic.trim()
    }

    private fun promptOf(mode: ChoiceMode, w: GameWord): String = when (mode) {
        ChoiceMode.MEANING, ChoiceMode.READ -> written(w)
        ChoiceMode.WORD -> w.meaning.trim()
        ChoiceMode.LISTEN -> ""
    }

    /** واژه‌ای که برای این حالت پرسش دارد (پاسخ و پرسشش خالی نیست). */
    fun eligible(mode: ChoiceMode, w: GameWord): Boolean {
        if (answerOf(mode, w).isBlank()) return false
        return mode == ChoiceMode.LISTEN || promptOf(mode, w).isNotBlank()
    }

    fun build(mode: ChoiceMode, words: List<GameWord>, count: Int, random: Random = Random()): List<ChoiceQuestion> {
        val pool = words.filter { eligible(mode, it) }
        if (pool.size < 2) return emptyList()
        val out = ArrayList<ChoiceQuestion>()
        for (w in pool.shuffled(random)) {
            if (out.size >= count) break
            val answer = answerOf(mode, w)
            val key = answer.lowercase()
            // گزینه‌های انحرافی: پاسخ‌های متفاوت؛ در حالت‌های نوشتاری از واژه‌هایی با طول نزدیک
            val others = pool.filter { it !== w && answerOf(mode, it).lowercase() != key }
                .distinctBy { answerOf(mode, it).lowercase() }
            val near = if (mode == ChoiceMode.MEANING) others.shuffled(random)
            else others.sortedBy { Math.abs(it.units.size - w.units.size) }.take(12).shuffled(random)
            val options = ArrayList<String>()
            options.add(answer)
            for (o in near) {
                if (options.size >= OPTIONS) break
                options.add(answerOf(mode, o))
            }
            if (options.size < 2) continue
            options.shuffle(random)
            out.add(ChoiceQuestion(w, promptOf(mode, w), options, options.indexOf(answer)))
        }
        return out
    }
}
