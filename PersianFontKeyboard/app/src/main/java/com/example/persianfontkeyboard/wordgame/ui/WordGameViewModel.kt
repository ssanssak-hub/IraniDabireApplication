package com.example.persianfontkeyboard.wordgame.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.wordgame.data.GameLeaderboard
import com.example.persianfontkeyboard.wordgame.data.GameRepository
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.GameStats
import com.example.persianfontkeyboard.wordgame.data.LevelProgressEntity
import com.example.persianfontkeyboard.wordgame.data.WordMarkSettings
import com.example.persianfontkeyboard.wordgame.data.WordMarks
import com.example.persianfontkeyboard.wordgame.domain.DailyChallenge
import com.example.persianfontkeyboard.wordgame.domain.GameMode
import com.example.persianfontkeyboard.wordgame.domain.GameText
import com.example.persianfontkeyboard.wordgame.domain.GameWord
import com.example.persianfontkeyboard.wordgame.domain.HintOutcome
import com.example.persianfontkeyboard.wordgame.domain.HintType
import com.example.persianfontkeyboard.wordgame.domain.LevelEngine
import com.example.persianfontkeyboard.wordgame.domain.LevelResult
import com.example.persianfontkeyboard.wordgame.domain.LevelSet
import com.example.persianfontkeyboard.wordgame.domain.Outcome
import com.example.persianfontkeyboard.wordgame.domain.PlayKey
import com.example.persianfontkeyboard.wordgame.domain.PlaySummary
import com.example.persianfontkeyboard.wordgame.domain.Progression
import com.example.persianfontkeyboard.wordgame.domain.Scoring
import com.example.persianfontkeyboard.wordgame.domain.WeakInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/**
 * وضعیت کل بازی واژگان در یک ViewModel (با چرخش صفحه و بسته‌شدنِ موقت می‌ماند):
 * صفحهٔ شروع ← انتخاب زبان/خط ← فهرست مرحله‌ها ← بازی.
 * پیشرفت و امتیاز بلافاصله در Room ذخیره می‌شود؛ پس با بستن و بازکردن برنامه می‌ماند.
 */
class WordGameViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx = app.applicationContext
    private val repo = GameRepository.get(app)

    private val _screen = MutableStateFlow(GameScreen.HUB)
    val screen: StateFlow<GameScreen> = _screen.asStateFlow()

    private val _hub = MutableStateFlow(HubState())
    val hub: StateFlow<HubState> = _hub.asStateFlow()

    private val _levels = MutableStateFlow(LevelsState())
    val levels: StateFlow<LevelsState> = _levels.asStateFlow()

    private val _play = MutableStateFlow<PlayState?>(null)
    val play: StateFlow<PlayState?> = _play.asStateFlow()

    private val _events = Channel<GameEvent>(Channel.BUFFERED)
    val events: Flow<GameEvent> = _events.receiveAsFlow()

    private var levelSet: LevelSet? = null
    private var unitPool: List<String> = emptyList()
    private var progress: Map<String, LevelProgressEntity> = emptyMap()
    private var progressJob: Job? = null
    private var engine: LevelEngine? = null
    private var currentIndex = -1
    private var lastResult: LevelResult? = null

    // ----- شیوهٔ بازیِ جاری: مرحله‌ای / چالش روزانه / مرور واژه‌های سخت
    private var mode = GameMode.CLASSIC
    private var queue: List<Int> = emptyList()
    private var queuePos = 0
    private var runId = 0

    // ----- زمان‌سنج: فقط وقتی صفحهٔ بازی دیده می‌شود و مرحله حل نشده است می‌شمارد
    private var accumulatedMs = 0L
    private var runningSince = 0L
    private var running = false

    init {
        WordMarks.preload(ctx)
        refreshHub()
    }

    // ------------------------------------------------------------------ صفحهٔ شروع

    private fun titleFor(key: PlayKey): String {
        val lang = LanguageCatalog.byId(key.language) ?: LanguageCatalog.find(key.language)
        val name = lang?.fa ?: key.language.ifBlank { AppLang.t("بدون زبان", "No language") }
        return if (key.script.isBlank()) name else "$name · ${key.script}"
    }

    fun refreshHub() {
        viewModelScope.launch {
            val old = _hub.value
            _hub.value = old.copy(loading = old.catalog == null, error = null)
            try {
                val catalog = repo.catalog()
                val last = repo.lastSession()?.let { PlayKey.parse(it.playKey) }
                val cont = last?.takeIf { catalog.scriptEntry(it) != null }?.let { ContinueInfo(it, titleFor(it)) }
                val pre = GameSettings.lastPlayKey(ctx).takeIf { it.isNotEmpty() }?.let { PlayKey.parse(it) }
                _hub.value = HubState(
                    loading = false,
                    catalog = catalog,
                    cont = cont,
                    preselect = pre?.takeIf { catalog.scriptEntry(it) != null } ?: cont?.key,
                    stats = GameStats.read(ctx)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _hub.value = HubState(loading = false, error = AppLang.t("خواندن دیکشنری ممکن نشد.", "Reading the dictionary wasn't possible."), stats = GameStats.read(ctx))
            }
        }
    }

    /** در onResume صفحه صدا زده می‌شود تا تغییر دیکشنری/زبان‌ها خودکار دیده شود. */
    fun onResume() {
        when (_screen.value) {
            GameScreen.HUB -> refreshHub()
            GameScreen.LEVELS -> _levels.value.key?.let { selectPlay(it, keepPack = true) }
            GameScreen.PLAY -> if (engine?.solved == false) startTimer()
        }
    }

    fun onPause() {
        stopTimer()
    }

    fun continueGame() {
        _hub.value.cont?.let { c ->
            selectPlay(c.key)
        }
    }

    // ------------------------------------------------------------------ فهرست مرحله‌ها

    fun selectPlay(key: PlayKey, keepPack: Boolean = false) {
        GameSettings.setLastPlayKey(ctx, key.id)
        val keptPack = if (keepPack) _levels.value.pack else -1
        _screen.value = GameScreen.LEVELS
        if (!keepPack) _levels.value = LevelsState(loading = true, key = key, title = titleFor(key))
        viewModelScope.launch {
            try {
                val set = repo.levelSet(key)
                levelSet = set
                unitPool = set.words.flatMap { it.units }.distinctBy { GameText.unitKey(it) }
                progress = repo.progress(key)
                publishLevels(initialPack = keptPack)
                progressJob?.cancel()
                progressJob = viewModelScope.launch {
                    repo.observeProgress(key).collect { map ->
                        progress = map
                        publishLevels(initialPack = -2)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _levels.value = LevelsState(key = key, title = titleFor(key), message = AppLang.t("خواندن واژه‌ها ممکن نشد.", "Reading the words wasn't possible."))
            }
        }
    }

    /** initialPack: ‎-1 = بسته به مرحلهٔ ادامه، ‎-2 = همان صفحهٔ فعلی، غیر از این = همان شماره. */
    private fun publishLevels(initialPack: Int) {
        val set = levelSet ?: return
        val key = set.key
        if (set.isEmpty) {
            _levels.value = LevelsState(
                key = key,
                title = titleFor(key),
                set = set,
                message = when {
                    set.totalRows == 0 -> AppLang.t("برای این زبان و خط هنوز واژه‌ای در دیکشنری نیست.", "There is no word in the dictionary for this language and script yet.")
                    else -> AppLang.t("واژه‌های این زبان و خط برای بازی مناسب نیستند ", "The words of this language and script aren't suitable for the game ") +
                        AppLang.t("(باید تک‌کلمه‌ای، دست‌کم دو حرف، سازگار با خط و دارای معنی یا آوانگاری باشند).", "(they must be single words, at least two letters, compatible with the script, and have a meaning or transcription).")
                }
            )
            return
        }
        val solved = progress.filterValues { it.isSolved }.keys
        val unlocked = Progression.unlockedIndex(set.words, solved)
        val mine = set.words.mapNotNull { progress[it.wordKey] }.filter { it.isSolved }
        val summary = PlaySummary(
            totalScore = mine.sumOf { it.bestScore },
            solved = mine.size,
            totalLevels = set.words.size,
            stars = mine.sumOf { it.bestStars },
            wrongTotal = mine.sumOf { it.wrongTotal },
            bestTimeSumMs = mine.sumOf { it.bestTimeMs }
        )
        // چالش امروز: واژه یک‌بار در روز انتخاب و ذخیره می‌شود تا با پیشرفت کاربر عوض نشود
        val today = DailyChallenge.dayNumber()
        var dailyIdx = set.indexOfWordKey(GameStats.dailyPick(ctx, key.id, today))
        if (dailyIdx < 0) {
            dailyIdx = DailyChallenge.pickIndex(today, key.id, set.words.size, unlocked)
            if (dailyIdx >= 0) GameStats.setDailyPick(ctx, key.id, today, set.words[dailyIdx].wordKey)
        }
        val weak = Progression.weakQueue(set.words, { w -> weakInfo(w) })
        val pack = when {
            initialPack >= 0 -> initialPack.coerceIn(0, set.packCount - 1)
            initialPack == -2 -> _levels.value.pack.coerceIn(0, set.packCount - 1)
            else -> (Progression.resumeIndex(set.words, solved) / LevelSet.PACK_SIZE).coerceIn(0, set.packCount - 1)
        }
        _levels.value = LevelsState(
            key = key,
            title = titleFor(key),
            set = set,
            progress = progress,
            unlocked = unlocked,
            summary = summary,
            pack = pack,
            dailyIndex = dailyIdx,
            dailyDone = GameStats.dailyDone(ctx, key.id, today),
            weakCount = weak.size,
            stats = GameStats.read(ctx, today)
        )
    }

    private fun weakInfo(w: GameWord): WeakInfo? =
        progress[w.wordKey]?.let { WeakInfo(it.wrongTotal, it.bestHints, it.bestStars, it.isSolved, it.attempts) }

    fun showPack(pack: Int) {
        val set = levelSet ?: return
        if (set.isEmpty) return
        _levels.value = _levels.value.copy(pack = pack.coerceIn(0, set.packCount - 1))
    }

    /** مرحلهٔ پیشنهادی برای «ادامه» در همین بازی. */
    fun resumeLevel() {
        val set = levelSet ?: return
        val idx = Progression.resumeIndex(set.words, progress.filterValues { it.isSolved }.keys)
        if (idx >= 0) startLevel(idx)
    }

    /** چالش روزانه: واژهٔ ویژهٔ امروز (پاداش XP فقط بار اول هر روز). */
    fun startDaily() {
        val set = levelSet ?: return
        val idx = _levels.value.dailyIndex
        if (idx !in set.words.indices) return
        mode = GameMode.DAILY
        queue = emptyList()
        queuePos = 0
        beginLevel(idx)
    }

    /** مرور واژه‌های سخت: چند واژه‌ای که بیشتر غلط شده یا راهنما خواسته‌اند. */
    fun startReview() {
        val set = levelSet ?: return
        val q = Progression.weakQueue(set.words, { w -> weakInfo(w) })
        if (q.isEmpty()) {
            emit(GameEvent.Message(AppLang.t("هنوز واژهٔ سختی ثبت نشده؛ چند مرحله بازی کنید.", "No hard word is recorded yet; play a few levels.")))
            return
        }
        mode = GameMode.REVIEW
        queue = q
        queuePos = 0
        beginLevel(q[0])
    }

    fun resetProgress() {
        val key = levelSet?.key ?: return
        viewModelScope.launch {
            repo.resetProgress(key)
            progress = emptyMap()
            GameLeaderboard.publishAsync(ctx, force = true)   // امتیازِ جدول با بهترین بازیِ باقی‌مانده هم‌خوان شود
            publishLevels(initialPack = 0)
        }
    }

    // ------------------------------------------------------------------ بازی

    fun startLevel(index: Int) {
        val set = levelSet ?: return
        if (index !in set.words.indices) return
        if (index > _levels.value.unlocked) {
            emit(GameEvent.Message(AppLang.t("این مرحله هنوز قفل است؛ اول مرحله‌های پیش از آن را حل کنید.", "This level is still locked; solve the earlier levels first.")))
            return
        }
        mode = GameMode.CLASSIC
        queue = emptyList()
        queuePos = 0
        beginLevel(index)
    }

    private fun beginLevel(index: Int) {
        val set = levelSet ?: return
        if (index !in set.words.indices) return
        val word = set.words[index]
        engine = LevelEngine(word, unitPool)
        runId++
        currentIndex = index
        lastResult = null
        accumulatedMs = 0L
        running = false
        startTimer()
        _screen.value = GameScreen.PLAY
        publishPlay()
        viewModelScope.launch {
            try { repo.recordStart(set.key, word, index) } catch (e: Exception) { /* پیشرفت بعداً ثبت می‌شود */ }
        }
    }

    fun retryLevel() {
        if (currentIndex >= 0) beginLevel(currentIndex)
    }

    fun nextLevel() {
        val next = lastResult?.nextIndex ?: return
        if (mode == GameMode.REVIEW) queuePos++
        beginLevel(next)
    }

    fun tapTile(id: Int) = act { it.tap(id) }

    fun tapSlot(position: Int) = act { it.removeAt(position) }

    fun backspace() = act { it.removeLast() }

    fun clearChosen() {
        val e = engine ?: return
        e.clearUnlocked()
        publishPlay()
    }

    fun submitPath(ids: List<Int>) = act { it.submitPath(ids) }

    fun reshuffle() {
        val e = engine ?: return
        if (e.solved) return
        e.reshuffle()
        publishPlay()
    }

    fun hint(type: HintType) {
        val e = engine ?: return
        when (e.hint(type)) {
            HintOutcome.NOTHING -> emit(GameEvent.HintNothing)
            HintOutcome.SOLVED -> { publishPlay(); onSolved() }
            HintOutcome.APPLIED -> publishPlay()
        }
    }

    private fun act(block: (LevelEngine) -> Outcome) {
        val e = engine ?: return
        if (e.solved) return
        val outcome = block(e)
        publishPlay()
        when (outcome) {
            Outcome.WRONG -> onWrong()
            Outcome.SOLVED -> onSolved()
            Outcome.INCOMPLETE -> emit(GameEvent.Incomplete)
            else -> Unit
        }
    }

    private fun onWrong() {
        val set = levelSet ?: return
        val e = engine ?: return
        val word = e.word
        emit(GameEvent.Wrong(e.lastAttempt))
        WordMarks.record(ctx, WordMarkSettings.SRC_GAME, word.markKey, correct = false)
        viewModelScope.launch {
            try { repo.recordWrong(set.key, word) } catch (e: Exception) { /* آمار ناقص می‌ماند */ }
        }
    }

    private fun onSolved() {
        val set = levelSet ?: return
        val e = engine ?: return
        val word = e.word
        val index = currentIndex
        stopTimer()
        val elapsed = accumulatedMs
        val wrong = e.wrongAttempts
        val hints = e.hints
        val flawless = Scoring.isFlawless(wrong, hints)
        val breakdown = Scoring.compute(word.units.size, wrong, hints, elapsed, GameStats.combo(ctx))
        val previousBest = progress[word.wordKey]?.takeIf { it.isSolved }?.bestScore ?: 0
        val firstSolve = progress[word.wordKey]?.isSolved != true
        val reward = GameStats.recordSolve(
            ctx, firstSolve, flawless, breakdown.stars, breakdown.total,
            if (mode == GameMode.DAILY) set.key.id else null,
            DailyChallenge.dayNumber()
        )
        val next: Int? = when (mode) {
            GameMode.CLASSIC -> if (index + 1 < set.words.size) index + 1 else null
            GameMode.DAILY -> null
            GameMode.REVIEW -> queue.getOrNull(queuePos + 1)
        }
        // تیک «درست» فقط وقتی که بدون پاسخ غلط و بدون گذاشتنِ حرف توسط راهنما حل شده باشد
        if (wrong == 0 && hints.reveal == 0) {
            WordMarks.record(ctx, WordMarkSettings.SRC_GAME, word.markKey, correct = true)
        }
        viewModelScope.launch {
            val record = try {
                repo.recordSolved(set.key, word, breakdown, elapsed, hints.total, wrong)
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: Exception) {
                breakdown.total > previousBest
            }
            // بهترین امتیاز و مهلت ۷ روزهٔ من را در جدول رتبه‌بندی تازه کن (بی‌صدا و در پس‌زمینه)
            GameLeaderboard.publishAsync(ctx)
            val result = LevelResult(
                breakdown, record, previousBest, elapsed, wrong, hints, next,
                mode = mode,
                xpGained = reward.xp,
                combo = reward.combo,
                streakDays = reward.streak,
                newAchievements = reward.newAchievements,
                levelUp = reward.levelUp,
                rankTitle = reward.rankTitle,
                dailyBonus = reward.dailyBonus
            )
            lastResult = result
            publishPlay()
            emit(GameEvent.Solved(result))
        }
    }

    // ------------------------------------------------------------------ نمایش وضعیت

    private fun clueFor(word: GameWord): ClueInfo {
        val phon = word.phonetic.trim()
        val mean = word.meaning.trim()
        val preferMeaning = when (GameSettings.clueMode(ctx)) {
            GameSettings.CLUE_MEANING -> mean.isNotEmpty()
            GameSettings.CLUE_PHONETIC -> phon.isEmpty()
            else -> phon.isEmpty()
        }
        return if (preferMeaning) {
            ClueInfo(mean.ifEmpty { phon }, mean.isEmpty(), if (mean.isEmpty()) "" else phon, true)
        } else {
            ClueInfo(phon, true, if (mean == phon) "" else mean, false)
        }
    }

    private fun publishPlay() {
        val e = engine ?: return
        val set = levelSet ?: return
        val word = e.word
        _play.value = PlayState(
            index = currentIndex,
            total = set.words.size,
            word = word,
            rtl = set.rtl,
            tiles = e.tiles,
            chosen = e.chosenIds,
            locked = e.locked,
            highlightId = e.highlightId,
            wrongAttempts = e.wrongAttempts,
            hints = e.hints,
            clue = clueFor(word),
            clueRevealed = e.clueRevealed,
            solved = e.solved,
            result = lastResult,
            canPlaceHint = e.canPlaceHint(),
            canClueHint = e.canClueHint() && clueFor(word).hasSecondary,
            mark = WordMarks.stateOf(word.markKey),
            bestScore = progress[word.wordKey]?.takeIf { it.isSolved }?.bestScore ?: 0,
            mode = mode,
            combo = GameStats.combo(ctx),
            canExtras = e.canRemoveExtras(),
            queuePos = if (mode == GameMode.REVIEW) queuePos else 0,
            queueSize = if (mode == GameMode.REVIEW) queue.size else 0,
            runId = runId
        )
    }

    /** زمان سپری‌شدهٔ فعال (میلی‌ثانیه)؛ رابط کاربری برای نمایش زمان صدایش می‌زند. */
    fun elapsedMs(): Long =
        accumulatedMs + if (running) SystemClock.elapsedRealtime() - runningSince else 0L

    private fun startTimer() {
        if (running || engine?.solved != false) return
        runningSince = SystemClock.elapsedRealtime()
        running = true
    }

    private fun stopTimer() {
        if (!running) return
        accumulatedMs += SystemClock.elapsedRealtime() - runningSince
        running = false
    }

    private fun emit(ev: GameEvent) {
        _events.trySend(ev)
    }

    // ------------------------------------------------------------------ پیمایش

    /** دکمهٔ برگشت: true یعنی خودِ بازی آن را مصرف کرد. */
    fun onBack(): Boolean = when (_screen.value) {
        GameScreen.PLAY -> {
            stopTimer()
            _screen.value = GameScreen.LEVELS
            true
        }
        GameScreen.LEVELS -> {
            progressJob?.cancel()
            _screen.value = GameScreen.HUB
            refreshHub()
            true
        }
        GameScreen.HUB -> false
    }
}
