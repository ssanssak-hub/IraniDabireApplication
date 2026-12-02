package com.example.persianfontkeyboard.wordgame.learn

import kotlin.random.Random

/** نوع پاسخی که از کاربر خواسته می‌شود. */
enum class Ans { DABIREH, PERSIAN, LATIN, BOTH }

/** تنظیم‌هایی که ساخت و تصحیح پرسش‌ها به آن‌ها نیاز دارد (مستقل از اندروید). */
data class QuizConfig(
    /** خط پرسش: 0 دبیره ایرانی، 1 فارسی-عربی، 2 لاتین، 3 تصادفی */
    val qScript: Int = 3,
    /** پاسخ به پرسشِ دبیره‌ای: 0 فارسی-عربی، 1 لاتین، 2 هر دو */
    val aScript: Int = 0,
    val minPercent: Int = 50,
    val maxScore: Int = 100,
    /** در لاتین، نبودن نشانهٔ بلندی (ā ← a) و ’ خطا حساب نشود. */
    val looseLatin: Boolean = true
)

class Question(
    /** متنی که نشان داده می‌شود */
    val shown: String,
    /** خط متن نشان‌داده‌شده: 0 دبیره (فونت اپلیکیشن)، 1 فارسی-عربی، 2 لاتین (فونت گوشی) */
    val shownScript: Int,
    /** خط دوم (مثلاً لاتینِ همان واژه در بازیِ گزینه‌ای) */
    val shownAlt: String = "",
    val ans: Ans,
    val acceptD: List<String> = emptyList(),
    val acceptP: List<String> = emptyList(),
    val acceptL: List<String> = emptyList(),
    /** مهره‌های دبیره برای پاسخ به سبک بازی */
    val tiles: List<String> = emptyList(),
    /** true = ساختن یک واژه با مهره‌ها؛ false = انتخابِ یک حرف */
    val sequence: Boolean = false,
    /** دو نگارش دبیره برای گزینه‌ای‌کردن (خالی = ندارد) */
    val choicesD: List<String> = emptyList(),
    val choicesP: List<String> = emptyList(),
    val choicesL: List<String> = emptyList(),
    /** شمارهٔ حرف (برای پرسش‌های مرحلهٔ حرف‌ها؛ وگرنه 0) */
    val letterNum: Int = 0
) {
    /** پاسخ درست برای نمایش پس از پاسخ نادرست. */
    fun correctText(): String = when (ans) {
        Ans.DABIREH -> acceptD.firstOrNull().orEmpty()
        Ans.PERSIAN -> acceptP.firstOrNull().orEmpty()
        Ans.LATIN -> acceptL.firstOrNull().orEmpty()
        Ans.BOTH -> acceptP.firstOrNull().orEmpty() + "  /  " + acceptL.firstOrNull().orEmpty()
    }
}

data class QuizResult(val correct: Int, val total: Int, val cfg: QuizConfig) {
    val percent: Int get() = if (total == 0) 0 else Math.round(correct * 100f / total)
    val score: Int get() = if (total == 0) 0 else Math.round(correct * cfg.maxScore.toFloat() / total)
    val passed: Boolean get() = percent >= cfg.minPercent
}

object LearnQuiz {

    private val partner = mapOf(
        'k' to 'K', 'K' to 'k', 'g' to 'G', 'G' to 'g', 'a' to 'A', 'A' to 'a', 'I' to 'U', 'U' to 'I',
        'v' to 'V', 'V' to 'v', 'i' to 'u', 'u' to 'i', 'Z' to 'z', 'z' to 'Z', 'c' to 'K', 'o' to 'e', 'e' to 'o'
    )

    private fun pickScript(cfg: QuizConfig, rnd: Random): Int = if (cfg.qScript in 0..2) cfg.qScript else rnd.nextInt(3)

    private fun ansFor(cfg: QuizConfig): Ans = when (cfg.aScript) {
        0 -> Ans.PERSIAN
        1 -> Ans.LATIN
        else -> Ans.BOTH
    }

    private fun <T> distinctOthers(correct: T, pool: List<T>, same: (T, T) -> Boolean, n: Int, rnd: Random): List<T> {
        val out = ArrayList<T>()
        for (c in pool.shuffled(rnd)) {
            if (same(c, correct)) continue
            if (out.any { same(it, c) }) continue
            out.add(c)
            if (out.size == n) break
        }
        return out
    }

    // ------------------------------------------------------------------ مرحلهٔ ۳۶ حرف
    fun letterQuiz(cfg: QuizConfig, rnd: Random = Random.Default): List<Question> =
        DabirehCore.letters.shuffled(rnd).map { l -> letterQuestion(l, cfg, rnd) }

    private fun letterQuestion(l: DLetter, cfg: QuizConfig, rnd: Random): Question {
        val all = DabirehCore.letters
        return when (pickScript(cfg, rnd)) {
            0 -> {
                val cp = distinctOthers(l.shownArabic, all.map { it.shownArabic }, { a, b -> DabirehCore.canonPersian(a) == DabirehCore.canonPersian(b) }, 3, rnd)
                val cl = distinctOthers(l.latin, all.map { it.latin }, { a, b -> a == b }, 3, rnd)
                Question(
                    shown = l.key, shownScript = 0, ans = ansFor(cfg),
                    acceptP = l.arabic, acceptL = listOf(l.latin),
                    choicesP = (cp + l.shownArabic).shuffled(rnd), choicesL = (cl + l.latin).shuffled(rnd),
                    letterNum = l.num
                )
            }
            1 -> {
                val acc = all.filter { x -> x.arabic.any { it == l.shownArabic } }.map { it.key }
                Question(
                    shown = l.shownArabic, shownScript = 1, ans = Ans.DABIREH,
                    acceptD = acc, tiles = letterTiles(acc, rnd), letterNum = l.num
                )
            }
            else -> Question(
                shown = l.latin, shownScript = 2, ans = Ans.DABIREH,
                acceptD = listOf(l.key), tiles = letterTiles(listOf(l.key), rnd), letterNum = l.num
            )
        }
    }

    /** ۸ مهره: پاسخ(های) درست + حرف‌های هم‌ریخت + چند حرف تصادفی. */
    private fun letterTiles(correct: List<String>, rnd: Random): List<String> {
        val set = LinkedHashSet<String>(correct)
        for (c in correct) c.firstOrNull()?.let { ch -> partner[ch]?.let { set.add(it.toString()) } }
        for (l in DabirehCore.letters.shuffled(rnd)) {
            if (set.size >= 8) break
            if (l.num in DabirehCore.unusedNums) continue
            set.add(l.key)
        }
        return set.toList().shuffled(rnd)
    }

    // ------------------------------------------------------------------ مرحله‌های واژه
    fun wordQuiz(words: List<LearnWord>, cfg: QuizConfig, count: Int, chooseSpelling: Boolean, rnd: Random = Random.Default): List<Question> {
        if (words.isEmpty()) return emptyList()
        val picked = words.shuffled(rnd).let { if (count in 1 until it.size) it.take(count) else it }
        return picked.map { wordQuestion(it, words, cfg, chooseSpelling, rnd) }
    }

    private fun flipVariant(keys: String): String =
        keys.map { c -> when (c) { 'k' -> 'K'; 'K' -> 'k'; 'g' -> 'G'; 'G' -> 'g'; else -> c } }.joinToString("")

    private fun wordQuestion(w: LearnWord, pool: List<LearnWord>, cfg: QuizConfig, chooseSpelling: Boolean, rnd: Random): Question {
        val script = pickScript(cfg, rnd)
        if (script == 0) {
            val cp = distinctOthers(w.fa, pool.map { it.fa }, { a, b -> DabirehCore.samePersian(a, b) }, 3, rnd)
            val cl = distinctOthers(w.latin, pool.map { it.latin }, { a, b -> DabirehCore.sameLatin(a, b, false) }, 3, rnd)
            return Question(
                shown = w.keys, shownScript = 0, ans = ansFor(cfg),
                acceptP = listOf(w.fa), acceptL = listOf(w.latin),
                choicesP = (cp + w.fa).shuffled(rnd), choicesL = (cl + w.latin).shuffled(rnd)
            )
        }
        val letters = w.keys.filter { !it.isWhitespace() }.map { it.toString() }
        val extra = LinkedHashSet<String>()
        for (c in letters) c.firstOrNull()?.let { ch -> partner[ch]?.let { if (it.toString() !in letters) extra.add(it.toString()) } }
        val tiles = (letters + extra.take(3)).shuffled(rnd)
        val variant = flipVariant(w.keys)
        val choices = if (chooseSpelling && variant != w.keys) listOf(w.keys, variant).shuffled(rnd) else emptyList()
        return Question(
            shown = if (script == 1) w.fa else w.latin, shownScript = script,
            shownAlt = if (chooseSpelling) (if (script == 1) w.latin else w.fa) else "",
            ans = Ans.DABIREH, acceptD = listOf(w.keys), tiles = tiles, sequence = true, choicesD = choices
        )
    }

    // ------------------------------------------------------------------ تصحیح
    /** پاسخ‌های کاربر: دبیره [d]، فارسی-عربی [p]، لاتین [l]؛ فقط آنچه پرسیده شده بررسی می‌شود. */
    fun check(q: Question, d: String, p: String, l: String, cfg: QuizConfig): Boolean {
        val okD = q.acceptD.any { DabirehCore.sameKeys(d, it) }
        val okP = q.acceptP.any { DabirehCore.samePersian(p, it) }
        val okL = q.acceptL.any { DabirehCore.sameLatin(l, it, cfg.looseLatin) }
        return when (q.ans) {
            Ans.DABIREH -> okD
            Ans.PERSIAN -> okP
            Ans.LATIN -> okL
            Ans.BOTH -> okP && okL
        }
    }

    /** پاسخ تایپ‌شده را برای ans تقسیم می‌کند؛ برای BOTH: بخش فارسی-عربی و بخش لاتین جدا می‌شود. */
    fun splitTyped(q: Question, typed: String): Triple<String, String, String> {
        val tx = typed.trim()
        return when (q.ans) {
            Ans.DABIREH -> Triple(tx, "", "")
            Ans.PERSIAN -> Triple("", tx, "")
            Ans.LATIN -> Triple("", "", tx)
            Ans.BOTH -> {
                val tokens = tx.split(Regex("[\\s/،,|]+")).filter { it.isNotEmpty() }
                Triple("", tokens.filter { DabirehCore.isArabicScript(it) }.joinToString(" "), tokens.filter { !DabirehCore.isArabicScript(it) }.joinToString(" "))
            }
        }
    }

    /** واژه‌های فرهنگ واژگان که فقط از ۳۶ حرف جدول ساخته شده‌اند برای تمرین آزاد. */
    fun usable(words: List<LearnWord>): List<LearnWord> = words.filter { it.keys.isNotBlank() && DabirehCore.usesOnly36(it.keys) && it.fa.isNotBlank() }
}
