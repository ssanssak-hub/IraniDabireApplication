package com.example.persianfontkeyboard.wordgame.ui

import com.example.persianfontkeyboard.wordgame.data.LevelProgressEntity
import com.example.persianfontkeyboard.wordgame.domain.GameCatalog
import com.example.persianfontkeyboard.wordgame.domain.GameMode
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.HintUsage
import com.example.persianfontkeyboard.wordgame.domain.LevelResult
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.example.persianfontkeyboard.wordgame.domain.PlaySummary
import com.example.persianfontkeyboard.wordgame.domain.PlayerStats
import com.example.persianfontkeyboard.wordgame.domain.Tile

/** صفحه‌های بازی (همه در یک Activity با یک ViewModel). */
enum class GameScreen { HUB, LEVELS, PLAY }

/** «ادامهٔ بازی» در صفحهٔ شروع. */
data class ContinueInfo(val key: PlayKey, val title: String)

data class HubState(
    val loading: Boolean = true,
    val catalog: GameCatalog? = null,
    val cont: ContinueInfo? = null,
    /** آخرین بازیِ انتخاب‌شده برای انتخاب خودکار در فهرست‌ها. */
    val preselect: PlayKey? = null,
    val error: String? = null,
    /** آمار کلی بازیکن (رتبه، XP، روزهای پیاپی…). */
    val stats: PlayerStats? = null
)

data class LevelsState(
    val loading: Boolean = false,
    val key: PlayKey? = null,
    val title: String = "",
    val set: LevelSet? = null,
    val progress: Map<String, LevelProgressEntity> = emptyMap(),
    /** بالاترین مرحلهٔ باز (از صفر)؛ ‎-1 اگر مرحله‌ای نیست. */
    val unlocked: Int = -1,
    val summary: PlaySummary? = null,
    val pack: Int = 0,
    /** پیام خالی/ناسازگار (مثلاً «واژهٔ سازگار نیست»). */
    val message: String? = null,
    /** شمارهٔ مرحلهٔ چالش امروز (‎-1 اگر نیست) و اینکه امروز انجام شده یا نه. */
    val dailyIndex: Int = -1,
    val dailyDone: Boolean = false,
    /** تعداد واژه‌های سخت برای «مرور» (۰ = چیزی برای مرور نیست). */
    val weakCount: Int = 0,
    val stats: PlayerStats? = null,
    /** مسابقهٔ هفتگی: شمارهٔ مرحله‌های این هفته، چندتا انجام شده و مجموع امتیازشان. */
    val weeklyIndices: List<Int> = emptyList(),
    val weeklyDone: Int = 0,
    val weeklyScore: Int = 0
)

/** سرنخ‌های واژه: اصلی همیشه دیده می‌شود، دومی فقط با راهنما. */
data class ClueInfo(
    val primary: String,
    val primaryIsPhonetic: Boolean,
    val secondary: String,
    val secondaryIsPhonetic: Boolean
) {
    val hasSecondary: Boolean get() = secondary.isNotBlank()
}

data class PlayState(
    val index: Int,
    val total: Int,
    val word: GameWord,
    val rtl: Boolean,
    val tiles: List<Tile>,
    /** شناسهٔ مهره‌های انتخاب‌شده به ترتیب منطقی. */
    val chosen: List<Int>,
    val locked: Int,
    val highlightId: Int?,
    val wrongAttempts: Int,
    val hints: HintUsage,
    val clue: ClueInfo,
    val clueRevealed: Boolean,
    val solved: Boolean,
    val result: LevelResult?,
    val canPlaceHint: Boolean,
    val canClueHint: Boolean,
    /** این واژه دست‌خط اختصاصی دارد و نمایش آن در بازی مجاز است. */
    val hasHandwriting: Boolean = false,
    /** دست‌خط با راهنما پیش از حل نشان داده شده است. */
    val handwritingRevealed: Boolean = false,
    val canHandwritingHint: Boolean = false,
    /** تیک فعلی واژه: ‎1 درست، ‎-1 خطا، ‎0 هیچ. */
    val mark: Int,
    /** امتیاز بهترین اجرای قبلی همین مرحله (۰ = هنوز حل نشده). */
    val bestScore: Int,
    val mode: GameMode = GameMode.CLASSIC,
    /** زنجیرهٔ بی‌خطای فعلی. */
    val combo: Int = 0,
    val canExtras: Boolean = false,
    /** جای مرحله در نوبت «مرور» (از صفر) و اندازهٔ نوبت؛ در حالت‌های دیگر ۰. */
    val queuePos: Int = 0,
    val queueSize: Int = 0,
    /** شمارهٔ این اجرا (با هر شروع/تکرار مرحله زیاد می‌شود) تا انیمیشن‌ها دوباره‌کاری نشوند. */
    val runId: Int = 0
)

/** رویدادهای یک‌باره برای لرزش، پیام و انیمیشن. */
sealed interface GameEvent {
    data class Wrong(val ids: List<Int>) : GameEvent
    object Incomplete : GameEvent
    object HintNothing : GameEvent
    data class Solved(val result: LevelResult) : GameEvent
    data class Message(val text: String) : GameEvent
}
