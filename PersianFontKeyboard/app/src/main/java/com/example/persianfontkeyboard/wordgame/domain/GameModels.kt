package com.example.persianfontkeyboard.wordgame.domain

/**
 * شناسهٔ یک «بازی» = یک زبان + یک خط. هر دو از خودِ دادهٔ دیکشنری می‌آیند (نه از فهرست ثابت).
 * language همان شناسهٔ زبان در LanguageCatalog است (مثلاً old_persian) و script نام خطِ ذخیره‌شده در واژه‌ها.
 */
data class PlayKey(val language: String, val script: String) {
    val id: String get() = "$language|$script"

    companion object {
        fun parse(id: String): PlayKey {
            val i = id.indexOf('|')
            return if (i < 0) PlayKey(id, "") else PlayKey(id.substring(0, i), id.substring(i + 1))
        }
    }
}

enum class Difficulty {
    EASY, MEDIUM, HARD;

    companion object {
        fun of(letters: Int): Difficulty = when {
            letters <= 3 -> EASY
            letters <= 5 -> MEDIUM
            else -> HARD
        }
    }

    /** تعداد مهرهٔ انحرافی (حرف‌های اضافه) در این سختی. */
    val distractors: Int
        get() = when (this) {
            EASY -> 0
            MEDIUM -> 2
            HARD -> 3
        }
}

/** یک واژهٔ آمادهٔ بازی (هر واژه = یک مرحله). */
data class GameWord(
    val id: String,
    /** کلید یکتا و پایدار واژه (از حرف‌های نرمال‌شده)؛ پیشرفت و تیک‌ها با آن ذخیره می‌شوند. */
    val wordKey: String,
    /** کلید ثبت تیک (خط + واژه) که با کارت‌های مرور، واژهٔ روز، کوییز و فرهنگ واژگان مشترک است. */
    val markKey: String,
    val term: String,
    val units: List<String>,
    val phonetic: String,
    val meaning: String,
    val english: String,
    val dictionaryId: String
) {
    val difficulty: Difficulty get() = Difficulty.of(units.size)
}

/** مجموعهٔ مرحله‌های یک (زبان، خط). */
class LevelSet(
    val key: PlayKey,
    /** جهت نوشتن این خط: true = راست‌به‌چپ. */
    val rtl: Boolean,
    /** واژه‌های سازگار، مرتب از کوتاه به بلند؛ ایندکس = شمارهٔ مرحله (از صفر). */
    val words: List<GameWord>,
    /** تعداد ردیف‌های دیکشنری برای این بازی. */
    val totalRows: Int,
    /** واژه‌های ردشده (تکراری، ناسازگار با خط، بدون سرنخ، خیلی کوتاه/بلند). */
    val skipped: Int
) {
    val isEmpty: Boolean get() = words.isEmpty()

    fun indexOfWordKey(wordKey: String?): Int =
        if (wordKey == null) -1 else words.indexOfFirst { it.wordKey == wordKey }

    /** صفحه‌بندی مرحله‌ها در «دسته»‌های [PACK_SIZE] تایی. */
    val packCount: Int get() = if (words.isEmpty()) 0 else (words.size + PACK_SIZE - 1) / PACK_SIZE

    fun packRange(pack: Int): IntRange {
        val from = (pack * PACK_SIZE).coerceAtLeast(0)
        val to = (from + PACK_SIZE - 1).coerceAtMost(words.size - 1)
        return from..to
    }

    companion object {
        const val PACK_SIZE = 20
    }
}

/** یک خط در فهرست انتخاب. */
data class ScriptEntry(val key: PlayKey, val wordRows: Int)

/** یک زبان در فهرست انتخاب، همراه خط‌هایی که برایشان واژه داریم. */
data class LanguageEntry(
    val languageId: String,
    val nameFa: String,
    val nameEn: String,
    val group: String,
    val rtl: Boolean?,
    val scripts: List<ScriptEntry>
) {
    val wordRows: Int get() = scripts.sumOf { it.wordRows }
}

/** فهرست زبان/خط‌های قابل بازی؛ هر بار از دادهٔ زندهٔ برنامه ساخته می‌شود. */
class GameCatalog(val languages: List<LanguageEntry>) {
    val isEmpty: Boolean get() = languages.isEmpty()

    fun language(id: String): LanguageEntry? = languages.firstOrNull { it.languageId == id }

    fun scriptEntry(key: PlayKey): ScriptEntry? =
        language(key.language)?.scripts?.firstOrNull { it.key.script == key.script }

    /** گروه‌ها به ترتیب نمایش. */
    val groups: List<String> get() = languages.map { it.group }.distinct()
}

/** خلاصهٔ پیشرفت در یک بازی. */
data class PlaySummary(
    val totalScore: Int,
    val solved: Int,
    val totalLevels: Int,
    val stars: Int
)

object Progression {
    /**
     * بالاترین مرحله‌ای که باز است: یکی بعد از آخرین مرحلهٔ حل‌شده (بر پایهٔ کلید واژه، نه شماره، تا
     * افزوده‌شدن واژه‌های تازه به دیکشنری مرحله‌های حل‌شده را دوباره قفل نکند).
     */
    fun unlockedIndex(words: List<GameWord>, solvedKeys: Set<String>): Int {
        if (words.isEmpty()) return -1
        var maxSolved = -1
        for (i in words.indices) if (words[i].wordKey in solvedKeys) maxSolved = i
        return (maxSolved + 1).coerceAtMost(words.size - 1)
    }

    /** مرحلهٔ پیشنهادی برای ادامه: اولین حل‌نشده در میان مرحله‌های باز. */
    fun resumeIndex(words: List<GameWord>, solvedKeys: Set<String>): Int {
        if (words.isEmpty()) return -1
        val open = unlockedIndex(words, solvedKeys)
        for (i in 0..open) if (words[i].wordKey !in solvedKeys) return i
        return open
    }
}

/**
 * کلید ثبت تیک واژه. هم برای واژه‌های دیکشنری و هم برای «واژگان کاربردی» (کارت‌های مرور، واژهٔ روز، کوییز)
 * یکسان ساخته می‌شود: نام خط + کلید نرمال‌شدهٔ واژه؛ پس یک واژه در همهٔ بخش‌ها یک تیک دارد.
 */
object WordMarkKey {
    fun of(script: String, term: String): String =
        "m:" + script.trim().lowercase() + "|" + GameText.wordKey(term)
}
