package com.example.persianfontkeyboard.wordgame.domain

import java.util.Random

class MemoryCard(val pair: Int, val word: GameWord, val text: String, val isWord: Boolean)

/** «بازی حافظه»: برای هر واژه یک کارت واژه و یک کارت معنی (یا آوانگاری). خالص و بدون اندروید. */
object MemoryDeck {
    const val PAIRS = 6

    fun build(words: List<GameWord>, random: Random = Random()): List<MemoryCard> {
        fun written(w: GameWord) = GameText.join(w.units)
        fun back(w: GameWord) = w.meaning.trim().ifBlank { w.phonetic.trim() }
        // متن تکراری دو جفت را نامشخص می‌کند
        val picked = words.shuffled(random)
            .filter { back(it).isNotBlank() }
            .distinctBy { written(it) }
            .distinctBy { back(it).lowercase() }
            .take(PAIRS)
        if (picked.size < 2) return emptyList()
        return picked.flatMapIndexed { i, w ->
            listOf(MemoryCard(i, w, written(w), true), MemoryCard(i, w, back(w), false))
        }.shuffled(random)
    }
}
