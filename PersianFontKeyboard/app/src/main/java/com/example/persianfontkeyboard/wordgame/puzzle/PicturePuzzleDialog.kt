package com.example.persianfontkeyboard.wordgame.puzzle

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Dialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.GameStats
import com.example.persianfontkeyboard.wordgame.domain.Achievements
import com.example.persianfontkeyboard.wordgame.domain.DailyChallenge
import com.example.persianfontkeyboard.wordgame.domain.SolveReward
import com.example.persianfontkeyboard.wordgame.ui.ConfettiView
import com.example.persianfontkeyboard.wordgame.ui.GameStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «جورچین نگاره» (پازل تصویری) در بازی واژگان و آموزش دبیره ایرانی.
 * - فهرست آثار باستانی ایران و جهان (تصویر از ویکی‌پدیا، ذخیره روی گوشی) + عکس خودِ کاربر (گالری یا پیوند https)
 * - تعداد تکه‌ها را کاربر تعیین می‌کند: از ۲×۲ تا ۱۲×۱۲
 * - «مدل پازل» ([PuzzleModel]): مربع، مستطیل، جیگ‌سا، حلقه‌ها و کاشی چرخان و شکل‌های دیگر
 * - انیمیشن و صدا برای برداشتن، گذاشتن، چسبیدن، غلط و پیروزی (در تنظیمات قابل‌خاموش‌کردن)
 * - ادامهٔ بازی نیمه‌کاره، «جورچین روز»، رکورد هر تصویر، ستاره، XP، دستاورد و رتبه‌بندی آنلاین
 * این صفحه یک Dialog تمام‌صفحه است تا نیازی به افزودن Activity در Manifest نباشد.
 * [pick] را Activity می‌دهد: گالری را باز می‌کند و نتیجه را به تابع پس‌خوان می‌رساند.
 */
class PicturePuzzleDialog private constructor(
    private val act: AppCompatActivity,
    private val pick: ((Uri?) -> Unit) -> Unit
) {
    companion object {
        fun show(act: AppCompatActivity, pick: ((Uri?) -> Unit) -> Unit) {
            PicturePuzzleDialog(act, pick).open()
        }
    }

    private val st = GameStyle(act)
    private val handler = Handler(Looper.getMainLooper())
    private val sounds = PuzzleSounds(act)
    private lateinit var dialog: Dialog
    private lateinit var titleView: TextView
    private lateinit var menuCol: LinearLayout
    private lateinit var playCol: LinearLayout
    private lateinit var menuScroll: ScrollView
    private lateinit var playScroll: ScrollView
    private lateinit var loading: View
    private lateinit var loadingText: TextView
    private lateinit var confetti: ConfettiView

    private var gridN = PuzzleStore.gridSize(act)
    private var playN = gridN
    private var playModel = PuzzleStore.model(act)
    private var playing = false
    private var dailyRun = false
    private var current: PuzzleImage? = null
    private var bitmap: Bitmap? = null
    private var board: PuzzleBoardView? = null
    private var movesChip: TextView? = null
    private var timeChip: TextView? = null
    private var rightChip: TextView? = null
    private var resultBox: LinearLayout? = null
    private var loadJob: Job? = null
    private val rowSubs = ArrayList<Pair<TextView, PuzzleImage>>()

    // زمان‌سنج (هنگام رفتن پنجره به پس‌زمینه می‌ایستد)
    private var baseElapsed = 0L
    private var resumeAt = 0L
    private var elapsed = 0L
    private var running = false
    private var paused = false
    private var peeked = false
    private var hinted = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running || paused) return
            elapsed = baseElapsed + (SystemClock.elapsedRealtime() - resumeAt)
            updateStats()
            handler.postDelayed(this, 500L)
        }
    }

    // ───────────────────────── ساخت پنجره ─────────────────────────

    private fun open() {
        val d = object : Dialog(act, android.R.style.Theme_DeviceDefault_NoActionBar) {
            @Suppress("OVERRIDE_DEPRECATION")
            override fun onBackPressed() {
                handleBack()
            }

            override fun onWindowFocusChanged(hasFocus: Boolean) {
                super.onWindowFocusChanged(hasFocus)
                if (hasFocus) resumeTimer() else {
                    pauseTimer()
                    savePlay()
                }
            }
        }
        dialog = d
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.background)
        }
        val bar = LinearLayout(act).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(st.dp(8), st.dp(8), st.dp(8), st.dp(8))
            setBackgroundColor(st.color(R.attr.appToolbar))
        }
        bar.addView(ImageButton(act).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { handleBack() }
        }, LinearLayout.LayoutParams(st.dp(44), st.dp(44)))
        titleView = TextView(act).apply {
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
            setPadding(st.dp(8), 0, st.dp(8), 0)
        }
        bar.addView(titleView)
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        menuCol = column()
        playCol = column()
        menuScroll = scrollOf(menuCol)
        playScroll = scrollOf(playCol)
        playScroll.visibility = View.GONE
        confetti = ConfettiView(act)
        val lo = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            isClickable = true
            setBackgroundColor(st.withAlpha(st.background, 210))
        }
        lo.addView(ProgressBar(act))
        loadingText = st.label("", 13f, center = true)
        lo.addView(loadingText, st.lp(10))
        loading = lo

        val frame = FrameLayout(act)
        val full = { FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT) }
        frame.addView(menuScroll, full())
        frame.addView(playScroll, full())
        frame.addView(confetti, full())
        frame.addView(lo, full())
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        d.setContentView(root)
        d.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(st.background))
        }
        d.setOnDismissListener {
            savePlay()
            stopTimer()
            loadJob?.cancel()
            handler.removeCallbacksAndMessages(null)
            sounds.release()
        }
        showMenu()
        d.show()
    }

    private fun column(): LinearLayout = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = AppLang.layoutDirection
        setPadding(st.dp(14), st.dp(12), st.dp(14), st.dp(24))
    }

    private fun scrollOf(inner: LinearLayout): ScrollView = ScrollView(act).apply {
        isFillViewport = true
        addView(inner, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun handleBack() {
        if (loading.visibility == View.VISIBLE) {
            loadJob?.cancel()
            busy(false)
            return
        }
        if (playing) showMenu() else dialog.dismiss()
    }

    private fun busy(on: Boolean, msg: String = "") {
        loadingText.text = msg
        loading.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun toast(t: String) = Toast.makeText(act, t, Toast.LENGTH_LONG).show()

    private fun fmtTime(ms: Long): String {
        val sec = (ms / 1000).toInt()
        return "%d:%02d".format(sec / 60, sec % 60)
    }

    // ───────────────────────── صدا و لرزش ─────────────────────────

    private fun fx(ev: PuzzleEvent) {
        sounds.enabled = PuzzleStore.flag(act, PuzzleStore.F_SOUND)
        sounds.play(ev)
        if (!PuzzleStore.flag(act, PuzzleStore.F_HAPTIC)) return
        val kind = when (ev) {
            PuzzleEvent.SNAP, PuzzleEvent.WIN ->
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
            PuzzleEvent.WRONG ->
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
            else -> -1
        }
        if (kind >= 0) dialog.window?.decorView?.performHapticFeedback(kind)
    }

    // ───────────────────────── زمان‌سنج ─────────────────────────

    private fun startTimer(initial: Long) {
        baseElapsed = initial
        elapsed = initial
        resumeAt = SystemClock.elapsedRealtime()
        running = true
        paused = false
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun pauseTimer() {
        if (running && !paused) {
            elapsed = baseElapsed + (SystemClock.elapsedRealtime() - resumeAt)
            baseElapsed = elapsed
            paused = true
            handler.removeCallbacks(tick)
        }
    }

    private fun resumeTimer() {
        if (running && paused) {
            resumeAt = SystemClock.elapsedRealtime()
            paused = false
            handler.post(tick)
        }
    }

    private fun stopTimer() {
        if (running && !paused) elapsed = baseElapsed + (SystemClock.elapsedRealtime() - resumeAt)
        running = false
        paused = false
        handler.removeCallbacks(tick)
    }

    // ───────────────────────── فهرست تصویرها ─────────────────────────

    private fun showMenu() {
        savePlay()
        playing = false
        stopTimer()
        playScroll.visibility = View.GONE
        menuScroll.visibility = View.VISIBLE
        titleView.text = AppLang.t("🧩 جورچین نگاره", "🧩 Picture puzzle")
        renderMenu()
    }

    private fun section(title: String, sub: String? = null) {
        menuCol.addView(st.label(title, 15f, bold = true), st.lp(18))
        if (sub != null) menuCol.addView(st.label(sub, 11.5f, dim = true), st.lp(2))
    }

    private fun dailyImage(): PuzzleImage {
        val all = PuzzleCatalog.all
        return all[(DailyChallenge.dayNumber() % all.size).toInt()]
    }

    private fun dailyN(): Int = 4 + (DailyChallenge.dayNumber() % 3).toInt()

    private fun renderMenu() {
        menuCol.removeAllViews()
        rowSubs.clear()
        menuCol.addView(st.label(AppLang.t("🧩 جورچین نگاره (پازل تصویری)", "🧩 Picture puzzle"), 20f, bold = true))
        menuCol.addView(
            st.label(
                AppLang.t(
                    "تکه‌های درهم‌ریختهٔ یک اثر باستانی را جابه‌جا کنید تا تصویر کامل شود. تکه را بکشید و روی تکهٔ دیگر رها کنید، یا دو تکه را پشت‌سرهم لمس کنید. در مدل‌های چرخشی، تکه را لمس کنید تا بچرخد؛ حلقه‌ها را با انگشت هم می‌توان چرخاند.",
                    "Rearrange the scrambled pieces of an ancient monument to rebuild the picture. Drag a piece onto another, or tap two pieces to swap them. In the rotating models, tap a piece to turn it; rings can also be dragged round."
                ), 12.5f, dim = true
            ), st.lp(4)
        )
        val top = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(st.button(AppLang.t("🏅 رتبه‌بندی", "🏅 Leaderboard"), false) { PuzzleLeaderboardDialog.show(act) }, st.lp(0, 1f))
        top.addView(st.button(AppLang.t("⚙ تنظیمات", "⚙ Settings"), false) { settingsDialog() }, st.lp(0, 1f))
        menuCol.addView(top, st.lp(8))
        menuCol.addView(
            st.label(
                AppLang.t(
                    "حل‌شده: ${PuzzleStore.solvedCount(act)} جورچین · بزرگ‌ترین: ${PuzzleStore.bestPieces(act)} تکه · امتیاز: ${PuzzleStore.points(act)}",
                    "Solved: ${PuzzleStore.solvedCount(act)} puzzles · biggest: ${PuzzleStore.bestPieces(act)} pieces · score: ${PuzzleStore.points(act)}"
                ), 11.5f, dim = true
            ), st.lp(6)
        )

        // ادامهٔ بازی نیمه‌کاره
        val saved = PuzzleStore.loadProgress(act)
        val savedImg = saved?.let { PuzzleStore.findImage(act, it.imageId) }
        if (saved != null && savedImg != null) {
            val card = st.elevatedCard()
            card.addView(st.label(AppLang.t("▶ بازی نیمه‌کاره", "▶ Unfinished puzzle"), 14f, bold = true))
            card.addView(
                st.label(
                    AppLang.t(
                        "${savedImg.title()} · ${saved.model.icon} ${sizeLabel(saved.model, saved.n)} · ${saved.moves} حرکت · ${fmtTime(saved.elapsedMs)}",
                        "${savedImg.title()} · ${saved.model.icon} ${sizeLabel(saved.model, saved.n)} · ${saved.moves} moves · ${fmtTime(saved.elapsedMs)}"
                    ), 12f, dim = true
                ), st.lp(2)
            )
            card.addView(st.button(AppLang.t("ادامه دادن", "Continue")) { start(savedImg, saved.n, saved.daily, saved) }, st.lp(8))
            menuCol.addView(card, st.lp(12))
        } else if (saved != null) {
            PuzzleStore.clearProgress(act)
        }

        // جورچین روز
        val day = DailyChallenge.dayNumber()
        val dImg = dailyImage()
        val dN = dailyN()
        val done = PuzzleStore.dailyDone(act, day)
        val dCard = st.elevatedCard()
        dCard.addView(st.label(AppLang.t("🎯 جورچین امروز", "🎯 Today's puzzle"), 14f, bold = true))
        dCard.addView(
            st.label(
                AppLang.t(
                    "${dImg.title()} · ${dN}×$dN" + if (done) " · ✓ انجام شد" else " · پاداش +۳۰ XP",
                    "${dImg.title()} · ${dN}x$dN" + if (done) " · ✓ done" else " · bonus +30 XP"
                ), 12f, dim = true
            ), st.lp(2)
        )
        dCard.addView(st.button(if (done) AppLang.t("دوباره بازی کنید", "Play again") else AppLang.t("شروع", "Start"), !done) { start(dImg, dN, true, null) }, st.lp(8))
        menuCol.addView(dCard, st.lp(10))

        // مدل پازل
        val model = PuzzleStore.model(act)
        menuCol.addView(st.button(modelText(model), false) { modelDialog { renderMenu() } }, st.lp(12))

        // تعداد تکه‌ها
        menuCol.addView(st.label(AppLang.t("تعداد تکه‌ها (۲×۲ تا ۱۲×۱۲)", "Number of pieces (2x2 to 12x12)"), 13f, bold = true), st.lp(14))
        menuCol.addView(sizeControl(gridN, model) { k ->
            gridN = k
            PuzzleStore.setGridSize(act, k)
            for ((tv, img) in rowSubs) tv.text = subText(img)
        }, st.lp(4))

        menuCol.addView(st.button(AppLang.t("🎲 تصویر تصادفی", "🎲 Random picture")) {
            val all = PuzzleCatalog.all + PuzzleStore.customList(act)
            if (all.isNotEmpty()) start(all.random(), gridN, false, null)
        }, st.lp(10))

        section(AppLang.t("🏛 آثار باستانی ایران", "🏛 Ancient sites of Iran"))
        for (img in PuzzleCatalog.iran) menuCol.addView(imageRow(img), st.lp(6))
        section(AppLang.t("🌍 آثار باستانی جهان", "🌍 Ancient sites of the world"))
        for (img in PuzzleCatalog.world) menuCol.addView(imageRow(img), st.lp(6))

        section(
            AppLang.t("📷 عکس‌های من", "📷 My pictures"),
            AppLang.t("عکس خودتان را وارد کنید و جورچینش کنید. برای تغییر نام یا حذف، «⋮» را بزنید.", "Import your own picture and puzzle it. Tap “⋮” to rename or delete.")
        )
        for (img in PuzzleStore.customList(act)) menuCol.addView(imageRow(img), st.lp(6))
        menuCol.addView(st.button(AppLang.t("📷 افزودن عکس از گوشی", "📷 Add a picture from the phone"), false) { addFromPhone() }, st.lp(8))
        menuCol.addView(st.button(AppLang.t("🔗 افزودن با پیوند (https)", "🔗 Add from a link (https)"), false) { addFromLink() }, st.lp(6))
        menuCol.addView(
            st.label(
                AppLang.t(
                    "تصویر آثار از ویکی‌پدیا (ویکی‌انبار) گرفته می‌شود؛ بار اول به اینترنت نیاز است و سپس روی گوشی می‌ماند. عکس‌های شما فقط روی همین گوشی ذخیره می‌شود و تصویر غیرمربع از مرکز بریده می‌شود.",
                    "Monument pictures come from Wikipedia (Wikimedia Commons); the first play needs the internet, then the picture stays on the phone. Your own pictures are stored only on this phone, and non-square pictures are centre-cropped."
                ), 11f, dim = true
            ), st.lp(14)
        )
    }

    private fun subText(img: PuzzleImage): String {
        val model = PuzzleStore.model(act)
        val size = sizeLabel(model, gridN)
        val best = PuzzleStore.best(act, img.id, gridN, model)
        return when {
            best != null -> AppLang.t("بهترین $size: ${best.moves} حرکت · ${fmtTime(best.ms)}", "Best $size: ${best.moves} moves · ${fmtTime(best.ms)}")
            !img.isCustom && !PuzzleImages.isCached(act, img) -> AppLang.t("بار اول از اینترنت بارگیری می‌شود", "Downloaded on first play")
            else -> AppLang.t("با $size هنوز حل نشده", "Not solved yet at $size")
        }
    }

    private fun sizeLabel(m: PuzzleModel, n: Int): String =
        if (m == PuzzleModel.RINGS) AppLang.t("$n حلقه", "$n rings") else "${m.cols(n)}×${m.rows(n)}"

    private fun modelText(m: PuzzleModel): String =
        AppLang.t("${m.icon} مدل پازل: ${m.fa}", "${m.icon} Puzzle shape: ${m.en}")

    private fun modelDialog(onPicked: (PuzzleModel) -> Unit) {
        val models = PuzzleModel.values()
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("مدل پازل", "Puzzle shape"))
            .setSingleChoiceItems(
                models.map { "${it.icon}  ${AppLang.t(it.fa, it.en)}" }.toTypedArray(),
                PuzzleStore.model(act).ordinal
            ) { d, i ->
                PuzzleStore.setModel(act, models[i])
                d.dismiss()
                onPicked(models[i])
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun imageRow(img: PuzzleImage): View {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = st.roundBg(st.surface, st.withAlpha(st.secondary, 60), 12)
            setPadding(st.dp(8), st.dp(8), st.dp(8), st.dp(8))
            isClickable = true
            isFocusable = true
            contentDescription = img.title()
            setOnClickListener { start(img, gridN, false, null) }
        }
        val iv = ImageView(act).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = st.roundBg(st.withAlpha(st.secondary, 40), 0, 8)
            outlineProvider = ViewOutlineProvider.BACKGROUND
            clipToOutline = true
        }
        PuzzleImages.thumb(act, img, 96)?.let { iv.setImageBitmap(it) }
        row.addView(iv, LinearLayout.LayoutParams(st.dp(64), st.dp(64)).apply { marginEnd = st.dp(10) })

        val texts = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(st.label(img.title(), 14f, bold = true))
        val sub = st.label(subText(img), 11.5f, dim = true)
        texts.addView(sub, st.lp(2))
        rowSubs.add(sub to img)
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        if (img.isCustom) {
            row.addView(TextView(act).apply {
                text = "⋮"
                textSize = 22f
                setTextColor(st.text)
                gravity = Gravity.CENTER
                minWidth = st.dp(44)
                minHeight = st.dp(44)
                contentDescription = AppLang.t("تغییر نام یا حذف", "Rename or delete")
                setOnClickListener { manage(img) }
            })
            row.setOnLongClickListener { manage(img); true }
        }
        return row
    }

    /** لغزندهٔ تعداد تکه‌ها (۲ تا ۱۲) با دکمه‌های میان‌بر. */
    private fun sizeControl(initial: Int, model: PuzzleModel, onChange: (Int) -> Unit): LinearLayout {
        val min = PuzzleStore.MIN_GRID
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val lab = st.label("", 15f, bold = true, center = true)
        val sb = SeekBar(act).apply {
            max = PuzzleStore.MAX_GRID - min
            progress = initial - min
        }
        fun show(k: Int) {
            lab.text = AppLang.t("${sizeLabel(model, k)} = ${model.count(k)} تکه", "${sizeLabel(model, k)} = ${model.count(k)} pieces")
        }
        show(initial)
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                show(p + min)
                if (fromUser) onChange(p + min)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        box.addView(lab)
        box.addView(sb, st.lp(4))
        val presets = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in intArrayOf(3, 4, 5, 6, 8, 10)) {
            val btn = st.button("$k", false) {
                sb.progress = k - min
                show(k)
                onChange(k)
            }
            btn.minWidth = 0
            btn.minimumWidth = 0
            presets.addView(btn, st.lp(0, 1f))
        }
        box.addView(presets, st.lp(6))
        box.addView(
            st.label(
                AppLang.t("تکهٔ بیشتر = سخت‌تر و امتیاز بیشتر", "More pieces = harder and a higher score"),
                11f, dim = true, center = true
            ), st.lp(4)
        )
        return box
    }

    // ───────────────────────── تنظیمات ─────────────────────────

    private fun settingsDialog() {
        val keys = arrayOf(PuzzleStore.F_SOUND, PuzzleStore.F_ANIM, PuzzleStore.F_HAPTIC, PuzzleStore.F_NUMBERS, PuzzleStore.F_THUMB)
        val names = arrayOf(
            AppLang.t("🔊 صدا (برداشتن، گذاشتن، چسبیدن، غلط، پیروزی)", "🔊 Sounds (pick, drop, snap, wrong, win)"),
            AppLang.t("✨ انیمیشن‌ها", "✨ Animations"),
            AppLang.t("📳 لرزش", "📳 Vibration"),
            AppLang.t("🔢 شمارهٔ جای درست روی تکه‌ها", "🔢 Show piece numbers"),
            AppLang.t("🖼 تصویر راهنمای کوچک بالای صفحه", "🖼 Small reference picture")
        )
        val checked = BooleanArray(keys.size) { PuzzleStore.flag(act, keys[it]) }
        val box = column()
        val modelBtn = st.button(modelText(PuzzleStore.model(act)), false) {}
        modelBtn.setOnClickListener {
            modelDialog {
                modelBtn.text = modelText(it)
                renderMenu()
            }
        }
        box.addView(modelBtn)
        keys.indices.forEach { i ->
            box.addView(CheckBox(act).apply {
                text = names[i]
                isChecked = checked[i]
                setOnCheckedChangeListener { _, on -> checked[i] = on }
            }, st.lp(4))
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("تنظیمات جورچین", "Puzzle settings"))
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                for (i in keys.indices) PuzzleStore.setFlag(act, keys[i], checked[i])
                sounds.enabled = checked[0]
                board?.let { b ->
                    b.animate = checked[1]
                    b.showNumbers = checked[3]
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    // ───────────────────────── عکس خودِ کاربر ─────────────────────────

    private fun addFromPhone() {
        pick { uri ->
            if (uri != null && dialog.isShowing) {
                busy(true, AppLang.t("در حال آماده‌سازی عکس…", "Preparing the picture…"))
                act.lifecycleScope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { PuzzleImages.importUri(act, uri) } }
                    busy(false)
                    r.onSuccess { importDone(it, null) }
                        .onFailure { toast(AppLang.t("این عکس خوانده نشد.", "This picture could not be read.")) }
                }
            }
        }
    }

    private fun addFromLink() {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(st.dp(20), st.dp(8), st.dp(20), 0)
        }
        val url = EditText(act).apply {
            hint = "https://…"
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_LTR
        }
        val name = EditText(act).apply {
            hint = AppLang.t("نام (اختیاری)", "Name (optional)")
            setSingleLine(true)
        }
        box.addView(url)
        box.addView(name)
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("افزودن با پیوند", "Add from a link"))
            .setMessage(AppLang.t("نشانی مستقیم یک عکس (JPG یا PNG) با https.", "A direct https link to a picture (JPG or PNG)."))
            .setView(box)
            .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ ->
                val u = url.text.toString().trim()
                val nm = name.text.toString().trim()
                if (!u.startsWith("https://")) {
                    toast(AppLang.t("فقط پیوند https پذیرفته می‌شود.", "Only https links are accepted."))
                } else {
                    busy(true, AppLang.t("در حال بارگیری عکس…", "Downloading the picture…"))
                    act.lifecycleScope.launch {
                        val r = withContext(Dispatchers.IO) { runCatching { PuzzleImages.importUrl(act, u) } }
                        busy(false)
                        r.onSuccess { importDone(it, nm.ifBlank { null }) }
                            .onFailure { toast(AppLang.t("عکس از این پیوند بارگیری نشد.", "The picture could not be downloaded from this link.")) }
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun importDone(bmp: Bitmap, title: String?) {
        if (!dialog.isShowing) return
        val n = PuzzleStore.customList(act).size + 1
        val img = PuzzleStore.addCustom(act, title ?: AppLang.t("عکس من $n", "My picture $n"))
        try {
            PuzzleImages.saveCustom(act, img.id, bmp)
        } catch (e: Exception) {
            PuzzleStore.removeCustom(act, img.id)
            toast(AppLang.t("ذخیرهٔ عکس انجام نشد.", "Saving the picture failed."))
            return
        }
        dailyRun = false
        playModel = PuzzleStore.model(act)
        startWith(img, bmp, gridN, null)
    }

    private fun manage(img: PuzzleImage) {
        val items = arrayOf(AppLang.t("✏ تغییر نام", "✏ Rename"), AppLang.t("🗑 حذف", "🗑 Delete"))
        AlertDialog.Builder(act)
            .setTitle(img.title())
            .setItems(items) { _, i ->
                if (i == 0) {
                    val et = EditText(act).apply { setText(img.titleFa); setSingleLine(true) }
                    AlertDialog.Builder(act)
                        .setTitle(AppLang.t("نام تازه", "New name"))
                        .setView(et)
                        .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                            val t = et.text.toString().trim()
                            if (t.isNotEmpty()) { PuzzleStore.renameCustom(act, img.id, t); renderMenu() }
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showPersian()
                } else {
                    AlertDialog.Builder(act)
                        .setMessage(AppLang.t("این عکس از جورچین‌ها حذف شود؟", "Remove this picture from the puzzles?"))
                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> PuzzleStore.removeCustom(act, img.id); renderMenu() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showPersian()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    // ───────────────────────── شروع و بازی ─────────────────────────

    private fun start(img: PuzzleImage, n: Int, daily: Boolean, saved: PuzzleStore.Progress?) {
        loadJob?.cancel()
        // «جورچین امروز» برای همه یکسان (مربع) است
        playModel = saved?.model ?: if (daily) PuzzleModel.SQUARE else PuzzleStore.model(act)
        busy(true, AppLang.t("در حال بارگیری تصویر…", "Loading the picture…"))
        loadJob = act.lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { PuzzleImages.load(act, img) } }
            busy(false)
            if (!dialog.isShowing) return@launch
            r.onSuccess {
                dailyRun = daily
                startWith(img, it, n, saved)
            }.onFailure {
                toast(AppLang.t("تصویر بارگیری نشد؛ اینترنت را بررسی کنید و دوباره بزنید.", "The picture could not be loaded; check the internet and try again."))
                renderMenu()
            }
        }
    }

    private fun startWith(img: PuzzleImage, bmp: Bitmap, n: Int, saved: PuzzleStore.Progress?) {
        current = img
        bitmap = bmp
        playing = true
        menuScroll.visibility = View.GONE
        playScroll.visibility = View.VISIBLE
        renderPlay(img, bmp, n, saved)
    }

    private fun renderPlay(img: PuzzleImage, bmp: Bitmap, n: Int, saved: PuzzleStore.Progress?) {
        playCol.removeAllViews()
        playN = n
        peeked = false
        hinted = false
        titleView.text = AppLang.t("🧩 جورچین نگاره · ${sizeLabel(playModel, n)}", "🧩 Picture puzzle · ${sizeLabel(playModel, n)}")

        val chips = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun cm() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(6) }
        val mc = st.chip("", st.withAlpha(st.accent, 60), st.text)
        val tc = st.chip("", st.withAlpha(st.secondary, 50), st.text)
        val rc = st.chip("", st.withAlpha(st.green, 70), st.text)
        chips.addView(mc, cm()); chips.addView(tc, cm()); chips.addView(rc, cm())
        movesChip = mc; timeChip = tc; rightChip = rc
        playCol.addView(chips)

        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(
            st.label(img.title() + if (dailyRun) AppLang.t("  🎯", "  🎯") else "", 15f, bold = true),
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (PuzzleStore.flag(act, PuzzleStore.F_THUMB)) {
            head.addView(ImageView(act).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = st.roundBg(st.withAlpha(st.secondary, 40), 0, 8)
                outlineProvider = ViewOutlineProvider.BACKGROUND
                clipToOutline = true
                contentDescription = AppLang.t("تصویر راهنما", "Reference picture")
            }, LinearLayout.LayoutParams(st.dp(56), st.dp(56)))
        }
        playCol.addView(head, st.lp(8))

        val b = PuzzleBoardView(act).apply {
            boardColor = st.background
            hintColor = st.green
            selectColor = st.gold
            correctColor = st.green
            wrongColor = st.red
            animate = PuzzleStore.flag(act, PuzzleStore.F_ANIM)
            showNumbers = PuzzleStore.flag(act, PuzzleStore.F_NUMBERS)
        }
        b.onMove = { updateStats(); savePlay() }
        b.onSolving = { stopTimer(); updateStats() }
        b.onSolved = { onSolved() }
        b.onEvent = { fx(it) }
        board = b
        playCol.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = st.dp(8) })

        val row1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(st.button(AppLang.t("👁 نگاهی به تصویر", "👁 Peek"), false) {
            if (!b.solved) {
                fx(PuzzleEvent.TICK)
                peeked = true
                b.showPreview = true
                handler.postDelayed({ b.showPreview = false }, 2000L)
            }
        }, st.lp(0, 1f))
        val hintBtn = st.button(AppLang.t("💡 جاهای درست", "💡 Correct spots"), false) {}
        hintBtn.setOnClickListener {
            if (!b.solved) {
                fx(PuzzleEvent.TICK)
                hinted = true
                b.showHints = !b.showHints
                hintBtn.text = if (b.showHints) AppLang.t("💡 پنهان‌کردن نشانه‌ها", "💡 Hide markers") else AppLang.t("💡 جاهای درست", "💡 Correct spots")
            }
        }
        row1.addView(hintBtn, st.lp(0, 1f))
        playCol.addView(row1, st.lp(10))

        val row2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val numBtn = st.button("", false) {}
        val mark = if (playModel.rotates) AppLang.t("🧭 نشانهٔ جهت", "🧭 Direction marks") else AppLang.t("🔢 شماره‌ها", "🔢 Numbers")
        fun numText() = mark + if (b.showNumbers) AppLang.t(": روشن", ": on") else AppLang.t(": خاموش", ": off")
        numBtn.text = numText()
        numBtn.setOnClickListener {
            fx(PuzzleEvent.TICK)
            b.showNumbers = !b.showNumbers
            PuzzleStore.setFlag(act, PuzzleStore.F_NUMBERS, b.showNumbers)
            numBtn.text = numText()
        }
        row2.addView(numBtn, st.lp(0, 1f))
        row2.addView(st.button(AppLang.t("🔢 تعداد تکه‌ها", "🔢 Pieces"), false) { sizeDialog() }, st.lp(0, 1f))
        playCol.addView(row2, st.lp(4))

        val row3 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row3.addView(st.button(AppLang.t("🔀 دوباره درهم‌بریز", "🔀 Reshuffle"), false) { restart() }, st.lp(0, 1f))
        row3.addView(st.button(AppLang.t("‹ فهرست تصویرها", "‹ Picture list"), false) { showMenu() }, st.lp(0, 1f))
        playCol.addView(row3, st.lp(4))

        val rb = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        resultBox = rb
        playCol.addView(rb, st.lp(10))

        val restored = saved != null && b.restore(bmp, n, saved.perm, saved.moves, playModel)
        if (restored) {
            startTimer(saved.elapsedMs)
        } else {
            PuzzleStore.clearProgress(act)
            b.start(bmp, n, playModel)
            startTimer(0L)
        }
        updateStats()
        playScroll.scrollTo(0, 0)
    }

    private fun restart() {
        val img = current ?: return
        val bmp = bitmap ?: return
        renderPlay(img, bmp, playN, null)
    }

    private fun sizeDialog() {
        val img = current ?: return
        val bmp = bitmap ?: return
        var chosen = playN
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(st.dp(20), st.dp(12), st.dp(20), 0)
        }
        box.addView(sizeControl(playN, playModel) { chosen = it })
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("تعداد تکه‌ها", "Number of pieces"))
            .setMessage(AppLang.t("با تغییر اندازه، جورچین از نو درهم ریخته می‌شود.", "Changing the size reshuffles the puzzle."))
            .setView(box)
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ ->
                gridN = chosen
                PuzzleStore.setGridSize(act, chosen)
                renderPlay(img, bmp, chosen, null)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showPersian()
    }

    private fun savePlay() {
        val img = current ?: return
        val b = board ?: return
        if (!playing || b.solved || b.moves == 0) return
        val el = if (running && !paused) baseElapsed + (SystemClock.elapsedRealtime() - resumeAt) else elapsed
        PuzzleStore.saveProgress(act, PuzzleStore.Progress(img.id, b.n, b.exportPerm(), b.moves, el, dailyRun, b.model))
    }

    private fun updateStats() {
        val b = board ?: return
        movesChip?.text = AppLang.t("حرکت ${b.moves}", "Moves ${b.moves}")
        timeChip?.text = "⏱ ${fmtTime(elapsed)}"
        rightChip?.text = "✓ ${b.correctCount()}/${b.pieceCount()}"
    }

    private fun starsFor(moves: Int, par: Int): Int {
        var s = when {
            moves <= (par * 1.4).toInt() + 1 -> 3
            moves <= (par * 2.5).toInt() + 1 -> 2
            else -> 1
        }
        if (peeked || hinted) s = (s - 1).coerceAtLeast(1)
        return s
    }

    private fun onSolved() {
        if (!dialog.isShowing || !playing) return
        val img = current ?: return
        val b = board ?: return
        val n = b.n
        val model = b.model
        val total = b.pieceCount()
        val size = sizeLabel(model, n)
        val moves = b.moves
        val ms = elapsed
        val stars = starsFor(moves, total * when (model) { PuzzleModel.RINGS -> 3; PuzzleModel.SPIN -> 2; else -> 1 })
        val day = DailyChallenge.dayNumber()
        val dailyBonus = dailyRun && !PuzzleStore.dailyDone(act, day)
        val hadBefore = PuzzleStore.best(act, img.id, n, model) != null
        val record = PuzzleStore.saveBest(act, img.id, n, moves, ms, model)
        val pts = total * stars * 2 + if (dailyBonus) 50 else 0
        PuzzleStore.addSolve(act, total, pts)
        if (dailyBonus) PuzzleStore.setDailyDone(act, day)
        PuzzleStore.clearProgress(act)
        val reward: SolveReward? = try { GameStats.recordPuzzle(act, total, stars, dailyBonus) } catch (e: Exception) { null }
        PuzzleLeaderboard.publishAsync(act)

        if (GameSettings.effects(act) && PuzzleStore.flag(act, PuzzleStore.F_ANIM)) {
            confetti.burst(intArrayOf(st.green, st.gold, st.accent, st.orange, st.red), if (stars >= 3) 110 else 60)
        }

        val rb = resultBox ?: return
        rb.removeAllViews()
        val card = st.elevatedCard()
        card.addView(st.label(AppLang.t("آفرین! تصویر کامل شد ✓", "Well done! The picture is complete ✓"), 17f, bold = true, center = true))
        card.addView(st.label(img.title(), 13f, center = true, dim = true), st.lp(2))
        card.addView(st.label(st.stars(stars), 34f, center = true), st.lp(6))
        card.addView(st.label(AppLang.t("$moves حرکت  ·  زمان ${fmtTime(ms)}  ·  $total تکه", "$moves moves  ·  time ${fmtTime(ms)}  ·  $total pieces"), 14f, bold = true, center = true), st.lp(4))
        if (record && hadBefore) card.addView(st.label(AppLang.t("رکورد تازه! 🎉", "New record! 🎉"), 13f, bold = true, center = true), st.lp(4))
        if (peeked || hinted) {
            card.addView(st.label(AppLang.t("با کمک (نگاه به تصویر یا نشانه‌ها) یک ستاره کم شد.", "One star was deducted for using help (peek or markers)."), 11.5f, dim = true, center = true), st.lp(4))
        }
        card.addView(st.label(AppLang.t("+$pts امتیاز جورچین" + if (dailyBonus) "  (با پاداش جورچین روز)" else "", "+$pts puzzle points" + if (dailyBonus) "  (incl. daily bonus)" else ""), 12.5f, center = true), st.lp(4))
        if (reward != null) {
            card.addView(st.label(AppLang.t("+${reward.xp} XP (به آمار و روزهای پیاپی شما افزوده شد)", "+${reward.xp} XP (added to your stats and streak)"), 12f, dim = true, center = true), st.lp(4))
            if (reward.levelUp) card.addView(st.label(AppLang.t("⬆ رتبهٔ تازه: ${reward.rankTitle}", "⬆ New rank: ${reward.rankTitle}"), 13f, bold = true, center = true), st.lp(4))
            for (id in reward.newAchievements) {
                val a = Achievements.byId(id) ?: continue
                card.addView(st.label(AppLang.t("${a.icon} دستاورد تازه: ${a.title}", "${a.icon} New achievement: ${a.title}"), 13f, bold = true, center = true), st.lp(4))
            }
        }
        rb.addView(card)
        rb.addView(st.button(AppLang.t("🔁 دوباره (همین تصویر)", "🔁 Again (same picture)")) { restart() }, st.lp(10))
        rb.addView(st.button(AppLang.t("🖼 تصویر دیگر", "🖼 Another picture"), false) { showMenu() }, st.lp(6))
        rb.addView(st.button(AppLang.t("🏅 رتبه‌بندی جورچین", "🏅 Puzzle leaderboard"), false) { PuzzleLeaderboardDialog.show(act) }, st.lp(6))
        rb.addView(st.button(AppLang.t("📤 اشتراک نتیجه", "📤 Share the result"), false) {
            val text = AppLang.t(
                "🧩 جورچین نگاره (دبیره ایرانی)\n${img.title()} · ${model.icon} $size\n$moves حرکت · ${fmtTime(ms)} · ${st.stars(stars)}",
                "🧩 Picture puzzle (Iranian Script)\n${img.title()} · ${model.icon} $size\n$moves moves · ${fmtTime(ms)} · ${st.stars(stars)}"
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            act.startActivity(Intent.createChooser(send, AppLang.t("اشتراک نتیجه", "Share the result")))
        }, st.lp(6))
        rb.visibility = View.VISIBLE
        playScroll.post { playScroll.fullScroll(View.FOCUS_DOWN) }
    }
}
