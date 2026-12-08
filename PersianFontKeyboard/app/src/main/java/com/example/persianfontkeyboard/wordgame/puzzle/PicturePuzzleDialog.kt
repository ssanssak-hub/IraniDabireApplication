package com.example.persianfontkeyboard.wordgame.puzzle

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
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.data.GameStats
import com.example.persianfontkeyboard.wordgame.ui.ConfettiView
import com.example.persianfontkeyboard.wordgame.ui.GameStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «جورچین نگاره» (پازل تصویری) در بازی واژگان و آموزش دبیره ایرانی.
 * - فهرست آثار باستانی ایران و جهان (تصویرها از ویکی‌پدیا گرفته و روی گوشی ذخیره می‌شوند)
 * - افزودن عکس از گالری گوشی یا از پیوند https
 * - اندازهٔ ۳×۳ تا ۶×۶، شمارندهٔ حرکت و زمان، رکورد، ستاره، XP و روزهای پیاپیِ بازی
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
    private var playing = false
    private var current: PuzzleImage? = null
    private var bitmap: Bitmap? = null
    private var board: PuzzleBoardView? = null
    private var movesChip: TextView? = null
    private var timeChip: TextView? = null
    private var rightChip: TextView? = null
    private var resultBox: LinearLayout? = null
    private var loadJob: Job? = null

    private var startMs = 0L
    private var elapsed = 0L
    private var running = false
    private var peeked = false
    private var hinted = false

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            elapsed = SystemClock.elapsedRealtime() - startMs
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
        val full = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        frame.addView(menuScroll, full)
        frame.addView(playScroll, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(confetti, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        frame.addView(lo, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        d.setContentView(root)
        d.window?.apply {
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundDrawable(ColorDrawable(st.background))
        }
        d.setOnDismissListener {
            stopTimer()
            loadJob?.cancel()
            handler.removeCallbacksAndMessages(null)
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

    // ───────────────────────── فهرست تصویرها ─────────────────────────

    private fun showMenu() {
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

    private fun renderMenu() {
        menuCol.removeAllViews()
        menuCol.addView(st.label(AppLang.t("🧩 جورچین نگاره (پازل تصویری)", "🧩 Picture puzzle"), 20f, bold = true))
        menuCol.addView(
            st.label(
                AppLang.t(
                    "تکه‌های درهم‌ریختهٔ یک اثر باستانی را جابه‌جا کنید تا تصویر کامل شود. تکه را بکشید و روی تکهٔ دیگر رها کنید، یا دو تکه را پشت‌سرهم لمس کنید.",
                    "Rearrange the scrambled pieces of an ancient monument to rebuild the picture. Drag a piece onto another, or tap two pieces to swap them."
                ), 12.5f, dim = true
            ), st.lp(4)
        )

        menuCol.addView(st.label(AppLang.t("اندازهٔ جورچین", "Puzzle size"), 12.5f, bold = true), st.lp(12))
        val sizes = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in PuzzleStore.MIN_GRID..PuzzleStore.MAX_GRID) {
            sizes.addView(st.button("$k×$k", k == gridN) {
                gridN = k
                PuzzleStore.setGridSize(act, k)
                renderMenu()
            }, st.lp(0, 1f))
        }
        menuCol.addView(sizes, st.lp(4))
        menuCol.addView(st.button(AppLang.t("🎲 تصویر تصادفی", "🎲 Random picture")) {
            val all = PuzzleCatalog.all + PuzzleStore.customList(act)
            if (all.isNotEmpty()) start(all.random())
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
                    "تصویر آثار از ویکی‌پدیا (ویکی‌انبار) گرفته می‌شود؛ بار اول به اینترنت نیاز است و سپس روی گوشی می‌ماند. عکس‌های شما فقط روی همین گوشی ذخیره می‌شود و تصویر غیرمربعی از مرکز بریده می‌شود.",
                    "Monument pictures come from Wikipedia (Wikimedia Commons); the first play needs the internet, then the picture stays on the phone. Your own pictures are stored only on this phone, and non-square pictures are centre-cropped."
                ), 11f, dim = true
            ), st.lp(14)
        )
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
            setOnClickListener { start(img) }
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
        val best = PuzzleStore.best(act, img.id, gridN)
        val sub = when {
            best != null -> AppLang.t("بهترین: ${best.moves} حرکت · ${fmtTime(best.ms)}", "Best: ${best.moves} moves · ${fmtTime(best.ms)}")
            !img.isCustom && !PuzzleImages.isCached(act, img) -> AppLang.t("بار اول از اینترنت بارگیری می‌شود", "Downloaded on first play")
            else -> AppLang.t("هنوز حل نشده", "Not solved yet")
        }
        texts.addView(st.label(sub, 11.5f, dim = true), st.lp(2))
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

    // ───────────────────────── عکس خود کاربر ─────────────────────────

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
            .show()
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
        startWith(img, bmp)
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
                        .show()
                } else {
                    AlertDialog.Builder(act)
                        .setMessage(AppLang.t("این عکس از جورچین‌ها حذف شود؟", "Remove this picture from the puzzles?"))
                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> PuzzleStore.removeCustom(act, img.id); renderMenu() }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .show()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .show()
    }

    // ───────────────────────── شروع و بازی ─────────────────────────

    private fun start(img: PuzzleImage) {
        loadJob?.cancel()
        busy(true, AppLang.t("در حال بارگیری تصویر…", "Loading the picture…"))
        loadJob = act.lifecycleScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { PuzzleImages.load(act, img) } }
            busy(false)
            if (!dialog.isShowing) return@launch
            r.onSuccess { startWith(img, it) }
                .onFailure {
                    toast(AppLang.t("تصویر بارگیری نشد؛ اینترنت را بررسی کنید و دوباره بزنید.", "The picture could not be loaded; check the internet and try again."))
                    renderMenu()
                }
        }
    }

    private fun startWith(img: PuzzleImage, bmp: Bitmap) {
        current = img
        bitmap = bmp
        playing = true
        menuScroll.visibility = View.GONE
        playScroll.visibility = View.VISIBLE
        titleView.text = AppLang.t("🧩 جورچین نگاره · ${gridN}×$gridN", "🧩 Picture puzzle · ${gridN}x$gridN")
        renderPlay(img, bmp)
    }

    private fun renderPlay(img: PuzzleImage, bmp: Bitmap) {
        playCol.removeAllViews()
        peeked = false
        hinted = false
        val chips = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun cm() = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginEnd = st.dp(6) }
        val mc = st.chip("", st.withAlpha(st.accent, 60), st.text)
        val tc = st.chip("", st.withAlpha(st.secondary, 50), st.text)
        val rc = st.chip("", st.withAlpha(st.green, 70), st.text)
        chips.addView(mc, cm()); chips.addView(tc, cm()); chips.addView(rc, cm())
        movesChip = mc; timeChip = tc; rightChip = rc
        playCol.addView(chips)
        playCol.addView(st.label(img.title(), 15f, bold = true), st.lp(8))

        val b = PuzzleBoardView(act).apply {
            boardColor = st.background
            hintColor = st.green
            selectColor = st.gold
        }
        b.onMove = { updateStats() }
        b.onSolved = { onSolved() }
        board = b
        playCol.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = st.dp(8) })

        val row1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(st.button(AppLang.t("👁 نگاهی به تصویر", "👁 Peek"), false) {
            if (!b.solved) {
                peeked = true
                b.showPreview = true
                handler.postDelayed({ b.showPreview = false }, 2000L)
            }
        }, st.lp(0, 1f))
        val hintBtn = st.button(AppLang.t("💡 جاهای درست", "💡 Correct spots"), false) {}
        hintBtn.setOnClickListener {
            if (!b.solved) {
                hinted = true
                b.showHints = !b.showHints
                hintBtn.text = if (b.showHints) AppLang.t("💡 پنهان کردن نشانه‌ها", "💡 Hide markers") else AppLang.t("💡 جاهای درست", "💡 Correct spots")
            }
        }
        row1.addView(hintBtn, st.lp(0, 1f))
        playCol.addView(row1, st.lp(10))

        val row2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(st.button(AppLang.t("🔀 دوباره درهم‌بریز", "🔀 Reshuffle"), false) { restart() }, st.lp(0, 1f))
        row2.addView(st.button(AppLang.t("‹ فهرست تصویرها", "‹ Picture list"), false) { showMenu() }, st.lp(0, 1f))
        playCol.addView(row2, st.lp(4))

        val rb = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        resultBox = rb
        playCol.addView(rb, st.lp(10))

        b.start(bmp, gridN)
        updateStats()
        startTimer()
        playScroll.scrollTo(0, 0)
    }

    private fun restart() {
        val img = current ?: return
        val bmp = bitmap ?: return
        renderPlay(img, bmp)
    }

    private fun startTimer() {
        startMs = SystemClock.elapsedRealtime()
        elapsed = 0L
        running = true
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private fun stopTimer() {
        running = false
        handler.removeCallbacks(tick)
    }

    private fun updateStats() {
        val b = board ?: return
        movesChip?.text = AppLang.t("حرکت ${b.moves}", "Moves ${b.moves}")
        timeChip?.text = "⏱ ${fmtTime(elapsed)}"
        rightChip?.text = "✓ ${b.correctCount()}/${b.n * b.n}"
    }

    private fun starsFor(moves: Int, total: Int): Int {
        var s = when {
            moves <= (total * 1.4).toInt() + 1 -> 3
            moves <= (total * 2.5).toInt() + 1 -> 2
            else -> 1
        }
        if (peeked || hinted) s = (s - 1).coerceAtLeast(1)
        return s
    }

    private fun onSolved() {
        stopTimer()
        val img = current ?: return
        val b = board ?: return
        updateStats()
        val n = b.n
        val total = n * n
        val moves = b.moves
        val ms = elapsed
        val stars = starsFor(moves, total)
        val hadBefore = PuzzleStore.best(act, img.id, n) != null
        val record = PuzzleStore.saveBest(act, img.id, n, moves, ms)
        val xp = try { GameStats.recordPractice(act, n, n) } catch (e: Exception) { 0 }

        if (GameSettings.effects(act)) {
            confetti.burst(intArrayOf(st.green, st.gold, st.accent, st.orange, st.red), if (stars >= 3) 110 else 60)
        }
        if (GameSettings.haptics(act)) {
            dialog.window?.decorView?.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP
            )
        }

        val rb = resultBox ?: return
        rb.removeAllViews()
        val card = st.elevatedCard()
        card.addView(st.label(AppLang.t("آفرین! تصویر کامل شد ✓", "Well done! The picture is complete ✓"), 17f, bold = true, center = true))
        card.addView(st.label(img.title(), 13f, center = true, dim = true), st.lp(2))
        card.addView(st.label(st.stars(stars), 34f, center = true), st.lp(6))
        card.addView(
            st.label(AppLang.t("$moves حرکت  ·  زمان ${fmtTime(ms)}", "$moves moves  ·  time ${fmtTime(ms)}"), 14f, bold = true, center = true),
            st.lp(4)
        )
        if (record && hadBefore) card.addView(st.label(AppLang.t("رکورد تازه! 🎉", "New record! 🎉"), 13f, bold = true, center = true), st.lp(4))
        if (peeked || hinted) {
            card.addView(st.label(AppLang.t("با کمک (نگاه به تصویر یا نشانه‌ها) یک ستاره کم شد.", "One star was deducted for using help (peek or markers)."), 11.5f, dim = true, center = true), st.lp(4))
        }
        if (xp > 0) card.addView(st.label(AppLang.t("+$xp XP (به آمار و روزهای پیاپی شما افزوده شد)", "+$xp XP (added to your stats and streak)"), 12f, dim = true, center = true), st.lp(4))
        rb.addView(card)
        rb.addView(st.button(AppLang.t("🔁 دوباره (همین تصویر)", "🔁 Again (same picture)")) { restart() }, st.lp(10))
        rb.addView(st.button(AppLang.t("🖼 تصویر دیگر", "🖼 Another picture"), false) { showMenu() }, st.lp(6))
        rb.addView(st.button(AppLang.t("📤 اشتراک نتیجه", "📤 Share the result"), false) {
            val text = AppLang.t(
                "🧩 جورچین نگاره (دبیره ایرانی)\n${img.title()} · ${n}×$n\n$moves حرکت · ${fmtTime(ms)} · ${st.stars(stars)}",
                "🧩 Picture puzzle (Iranian Script)\n${img.title()} · ${n}x$n\n$moves moves · ${fmtTime(ms)} · ${st.stars(stars)}"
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
