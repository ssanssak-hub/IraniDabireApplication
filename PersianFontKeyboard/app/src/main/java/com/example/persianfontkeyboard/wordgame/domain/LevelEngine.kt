package com.example.persianfontkeyboard.wordgame.domain

import java.util.Random

/** یک مهرهٔ حرف روی صفحهٔ بازی. */
data class Tile(val id: Int, val unit: String, val isDistractor: Boolean) {
    /** کلید مقایسه (ی/ک یکسان، بدون ZWNJ). */
    val key: String = GameText.unitKey(unit)

    /** متن روی مهره (به‌صورت منفرد). */
    val label: String = GameText.displayUnit(unit)
}

enum class Outcome { NONE, IGNORED, WRONG, INCOMPLETE, SOLVED }

enum class HintOutcome { APPLIED, NOTHING, SOLVED }

/**
 * موتور خالص یک مرحله (بدون وابستگی به اندروید):
 *  ▪ مهره‌ها = حرف‌های واژه + چند حرف انحرافی (بسته به سختی) که درهم ریخته می‌شوند.
 *  ▪ کاربر مهره‌ها را «به ترتیب» انتخاب/وصل می‌کند؛ ترتیب منطقی است و جهت نمایش (RTL/LTR) کار لایهٔ رابط است.
 *  ▪ حرف‌های تکراری با کلید مقایسه سنجیده می‌شوند؛ هر نمونهٔ آن حرف پذیرفته است.
 *  ▪ راهنماها: روشن‌کردن حرف بعدی، گذاشتن حرف درست، حذف حرف‌های اضافه، نمایش سرنخ دوم؛ هر کدام در امتیاز اثر دارد ([Scoring]).
 */
class LevelEngine(
    val word: GameWord,
    unitPool: List<String>,
    private val random: Random = Random()
) {
    private val target: List<String> = word.units.map { GameText.unitKey(it) }
    private var tileList: List<Tile>
    private val byId = HashMap<Int, Tile>()
    private val chosen = ArrayList<Int>()

    /** چند حرفِ اول (از آغازِ منطقی) با راهنما گذاشته و قفل شده‌اند. */
    var locked: Int = 0
        private set
    var highlightId: Int? = null
        private set
    var wrongAttempts: Int = 0
        private set
    var hints: HintUsage = HintUsage()
        private set
    var clueRevealed: Boolean = false
        private set

    /** آیا مرحله با «پاسخ با دست‌خط» (تطبیق تقریبی شکل) حل شده؟ پاداش زنجیرهٔ بی‌خطا نمی‌گیرد. */
    var matchAssisted: Boolean = false
        private set

    /** آیا دست‌خط واژه با راهنما پیش از حل نشان داده شده است؟ */
    var handwritingRevealed: Boolean = false
        private set
    var solved: Boolean = false
        private set

    /** آیا مهره‌های انحرافی با راهنما از صفحه برداشته شده‌اند؟ */
    var extrasRemoved: Boolean = false
        private set

    /** مهره‌های آخرین تلاشِ کامل (برای انیمیشن خطا). */
    var lastAttempt: List<Int> = emptyList()
        private set

    val tiles: List<Tile> get() = if (extrasRemoved) tileList.filter { !it.isDistractor } else tileList
    val chosenIds: List<Int> get() = chosen.toList()
    val targetSize: Int get() = target.size

    init {
        val base = word.units.mapIndexed { i, u -> Tile(i, u, false) }
        val targetKeys = target.toSet()
        val extras = unitPool
            .filter { GameText.unitKey(it) !in targetKeys }
            .distinctBy { GameText.unitKey(it) }
            .shuffled(random)
            .take(word.difficulty.distractors)
            .mapIndexed { i, u -> Tile(base.size + i, u, true) }
        tileList = base + extras
        for (t in tileList) byId[t.id] = t
        reshuffle()
    }

    /** مهره‌ها را دوباره درهم می‌ریزد (ترتیب انتخاب‌شده‌ها دست‌نخورده می‌ماند). */
    fun reshuffle() {
        val list = tileList.toMutableList()
        var tries = 0
        do {
            list.shuffle(random)
            tries++
        } while (tries < 8 && list.size > 1 && list.map { it.key } == target)
        tileList = list
    }

    /** طول بزرگ‌ترین پیشوندِ درستِ انتخاب‌های فعلی. */
    fun correctPrefix(): Int {
        var i = 0
        while (i < chosen.size && i < target.size && byId.getValue(chosen[i]).key == target[i]) i++
        return i
    }

    /** مهره‌ای که روی صفحه دیده می‌شود (مهرهٔ انحرافیِ برداشته‌شده قابل‌استفاده نیست). */
    private fun usable(id: Int): Boolean {
        val t = byId[id] ?: return false
        return !(extrasRemoved && t.isDistractor)
    }

    /** لمس یک مهره: اگر انتخاب نشده باشد اضافه می‌شود، وگرنه (و قفل نبودن) برداشته می‌شود. */
    fun tap(id: Int): Outcome {
        if (solved || !usable(id)) return Outcome.IGNORED
        val pos = chosen.indexOf(id)
        if (pos >= 0) {
            if (pos < locked) return Outcome.IGNORED
            chosen.removeAt(pos)
            return Outcome.NONE
        }
        if (chosen.size >= target.size) return Outcome.IGNORED
        chosen.add(id)
        if (highlightId == id) highlightId = null
        return if (chosen.size == target.size) check() else Outcome.NONE
    }

    /** برداشتن حرفِ جایگاه [position] از ردیف ساخت (اگر قفل نباشد). */
    fun removeAt(position: Int): Outcome {
        if (solved || position !in chosen.indices || position < locked) return Outcome.IGNORED
        chosen.removeAt(position)
        return Outcome.NONE
    }

    /** برداشتن آخرین حرف (پس‌بر). */
    fun removeLast(): Outcome =
        if (chosen.size > locked) removeAt(chosen.size - 1) else Outcome.IGNORED

    /** پاک‌کردن همهٔ حرف‌های قفل‌نشده. */
    fun clearUnlocked() {
        if (solved) return
        while (chosen.size > locked) chosen.removeAt(chosen.size - 1)
    }

    /**
     * حالت «وصل‌کردن»: کاربر انگشت را از روی مهره‌ها به‌ترتیب می‌کشد و رها می‌کند.
     * حرف‌های قفل‌شده جلوی مسیر می‌مانند. اگر مسیر کامل نبود، ساخت (به‌جز قفل‌شده‌ها) خالی می‌شود.
     */
    fun submitPath(ids: List<Int>): Outcome {
        if (solved) return Outcome.IGNORED
        val path = ArrayList<Int>(chosen.take(locked))
        for (id in ids) if (usable(id) && id !in path && path.size < target.size) path.add(id)
        chosen.clear()
        chosen.addAll(path)
        if (path.size == target.size) return check()
        clearUnlocked()
        return if (ids.isEmpty()) Outcome.NONE else Outcome.INCOMPLETE
    }

    private fun check(): Outcome {
        lastAttempt = chosen.toList()
        val ok = chosen.indices.all { byId.getValue(chosen[it]).key == target[it] }
        if (ok) {
            solved = true
            highlightId = null
            return Outcome.SOLVED
        }
        wrongAttempts++
        clearUnlocked()
        return Outcome.WRONG
    }

    private fun nextTile(key: String): Tile? =
        tileList.firstOrNull { !it.isDistractor && it.key == key && it.id !in chosen }

    /** آیا راهنمای «حرف بعدی» (روشن‌کردن/گذاشتن) هنوز معنی دارد؟ */
    fun canPlaceHint(): Boolean = !solved && correctPrefix() < target.size

    fun canClueHint(): Boolean = !solved && !clueRevealed

    /** راهنمای «دست‌خط» فقط وقتی معنی دارد که واژه دست‌خط داشته باشد و هنوز نشان داده نشده باشد. */
    fun canHandwritingHint(): Boolean = !solved && !handwritingRevealed && word.hasHandwriting

    /**
     * پاسخ تایپی با کیبورد (املا): تطبیق دقیق با واژه. درست ⇒ مرحله حل می‌شود (بدون پاداش‌کاهی)؛
     * غلط ⇒ یک پاسخ غلط ثبت می‌شود.
     */
    fun submitTyped(units: List<String>): Outcome {
        if (solved) return Outcome.IGNORED
        lastAttempt = emptyList()
        if (GameText.wordKey(units) == word.wordKey) return solveByVoice()
        wrongAttempts++
        return Outcome.WRONG
    }

    /** پاسخ با دست‌خط: مثل [solveByVoice]، ولی چون تطبیق شکل تقریبی است پاداش زنجیره ندارد. */
    fun solveByHandwriting(): Outcome {
        val o = solveByVoice()
        if (o == Outcome.SOLVED) matchAssisted = true
        return o
    }

    /**
     * پاسخ با صدا: کاربر واژه را درست گفته (تشخیص گفتار تأیید کرده) پس همهٔ حرف‌ها به ترتیب گذاشته می‌شوند.
     * هیچ پاسخ غلطی ثبت نمی‌شود؛ اگر تشخیص نادرست بود، ViewModel این تابع را صدا نمی‌زند.
     */
    fun solveByVoice(): Outcome {
        if (solved) return Outcome.IGNORED
        val used = HashSet<Int>()
        val full = ArrayList<Int>(target.size)
        for (k in target) {
            val t = tileList.firstOrNull { !it.isDistractor && it.key == k && it.id !in used } ?: return Outcome.NONE
            used.add(t.id)
            full.add(t.id)
        }
        chosen.clear()
        chosen.addAll(full)
        return check()
    }

    /** آیا هنوز مهرهٔ انحرافیِ دیده‌شده‌ای هست که با راهنما حذف شود؟ */
    fun canRemoveExtras(): Boolean = !solved && !extrasRemoved && tileList.any { it.isDistractor }

    fun hint(type: HintType): HintOutcome {
        if (solved) return HintOutcome.NOTHING
        if (type == HintType.SHOW_CLUE) {
            if (clueRevealed) return HintOutcome.NOTHING
            clueRevealed = true
            hints = hints.plus(type)
            return HintOutcome.APPLIED
        }
        if (type == HintType.SHOW_HANDWRITING) {
            if (!canHandwritingHint()) return HintOutcome.NOTHING
            handwritingRevealed = true
            hints = hints.plus(type)
            return HintOutcome.APPLIED
        }
        if (type == HintType.REMOVE_EXTRAS) {
            if (!canRemoveExtras()) return HintOutcome.NOTHING
            extrasRemoved = true
            // اگر کاربر مهرهٔ انحرافی را در ردیف گذاشته بود، برداشته می‌شود (حرف‌های قفل‌شده هیچ‌وقت انحرافی نیستند)
            chosen.removeAll { id -> byId[id]?.isDistractor == true }
            hints = hints.plus(type)
            return HintOutcome.APPLIED
        }
        val p = correctPrefix()
        if (p >= target.size) return HintOutcome.NOTHING
        // حرف‌های غلطِ آخر ردیف را برمی‌داریم تا راهنما از آخرین جای درست ادامه دهد
        while (chosen.size > p) chosen.removeAt(chosen.size - 1)
        val next = nextTile(target[p]) ?: return HintOutcome.NOTHING
        hints = hints.plus(type)
        if (type == HintType.HIGHLIGHT_NEXT) {
            highlightId = next.id
            return HintOutcome.APPLIED
        }
        chosen.add(next.id)
        locked = chosen.size
        highlightId = null
        if (chosen.size == target.size) {
            return if (check() == Outcome.SOLVED) HintOutcome.SOLVED else HintOutcome.APPLIED
        }
        return HintOutcome.APPLIED
    }
}

/** نتیجهٔ یک مرحلهٔ حل‌شده. */
data class LevelResult(
    val score: ScoreBreakdown,
    val isRecord: Boolean,
    val previousBest: Int,
    val elapsedMs: Long,
    val wrongAttempts: Int,
    val hints: HintUsage,
    /** شمارهٔ مرحلهٔ بعد (از صفر) یا null اگر آخرین مرحله (یا پایان نوبت) بود. */
    val nextIndex: Int?,
    val mode: GameMode = GameMode.CLASSIC,
    /** تجربهٔ (XP) به‌دست‌آمده در این مرحله. */
    val xpGained: Int = 0,
    /** زنجیرهٔ بی‌خطای فعلی پس از این مرحله. */
    val combo: Int = 0,
    /** روزهای پیاپی بازی. */
    val streakDays: Int = 0,
    /** شناسهٔ دستاوردهای تازه‌باز‌شده. */
    val newAchievements: List<String> = emptyList(),
    val levelUp: Boolean = false,
    val rankTitle: String = "",
    /** آیا پاداش چالش روزانه در این مرحله گرفته شد؟ */
    val dailyBonus: Boolean = false
)
