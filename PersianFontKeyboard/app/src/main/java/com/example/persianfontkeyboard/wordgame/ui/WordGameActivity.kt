package com.example.persianfontkeyboard.wordgame.ui

import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.persianfontkeyboard.MainMenuApply
import com.example.persianfontkeyboard.MenuTarget
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.LanguageCatalog
import com.example.persianfontkeyboard.wordgame.data.GameSettings
import com.example.persianfontkeyboard.wordgame.puzzle.PicturePuzzleDialog
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/**
 * «بازی واژگان»: یک Activity با سه صفحه (شروع ← فهرست مرحله‌ها ← بازی) و یک ViewModel.
 * تم برنامه و «ظاهر منو اصلی» ([MenuTarget.WORD_GAME]) روی آن اعمال می‌شود.
 * در صفحهٔ شروع، نواری برای ورود به «جورچین نگاره» (پازل تصویری) هست.
 */
class WordGameActivity : AppCompatActivity() {

    private val vm: WordGameViewModel by viewModels()

    // صدا (موتور گفتار + موتور صدا به متن)؛ باید هنگام ساخت صفحه ساخته شود تا اجازهٔ میکروفون ثبت شود
    private val voice = GameVoice(this)
    private lateinit var st: GameStyle
    private lateinit var title: TextView
    private lateinit var puzzleStrip: View
    private lateinit var hub: HubScreen
    private lateinit var levels: LevelsScreen
    private lateinit var play: PlayScreen
    private lateinit var confetti: ConfettiView
    private val handler = Handler(Looper.getMainLooper())
    private val ticker = object : Runnable {
        override fun run() {
            if (vm.screen.value == GameScreen.PLAY && vm.play.value?.solved == false) play.tickTimer(vm.elapsedMs())
            handler.postDelayed(this, 500L)
        }
    }

    // انتخاب عکس از گالری گوشی برای «جورچین نگاره» (بدون نیاز به مجوز؛ انتخابگر سیستم)
    private var pendingPick: ((Uri?) -> Unit)? = null
    private val photoPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val cb = pendingPick
        pendingPick = null
        cb?.invoke(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        LanguageCatalog.init(this)
        st = GameStyle(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            layoutDirection = AppLang.layoutDirection
            setBackgroundColor(st.background)
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(st.dp(8), st.dp(8), st.dp(8), st.dp(8))
            setBackgroundColor(st.color(R.attr.appToolbar))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        }, LinearLayout.LayoutParams(st.dp(44), st.dp(44)))
        title = TextView(this).apply {
            text = AppLang.t("بازی واژگان و آموزش دبیره ایرانی", "Word game and Iranian script lessons")
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(st.dp(8), 0, st.dp(8), 0)
        }
        bar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(TextView(this).apply {
            text = "🏅"
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 16f
            minHeight = st.dp(44)
            minWidth = st.dp(44)
            gravity = Gravity.CENTER
            contentDescription = AppLang.t("رتبه‌بندی بازیکنان", "Player leaderboard")
            setOnClickListener { GameLeaderboardDialog.show(this@WordGameActivity) }
        })
        bar.addView(TextView(this).apply {
            text = "🏆"
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 16f
            minHeight = st.dp(44)
            minWidth = st.dp(44)
            gravity = Gravity.CENTER
            contentDescription = AppLang.t("آمار و دستاوردها", "Stats and achievements")
            setOnClickListener { GameStatsDialog.show(this@WordGameActivity) }
        })
        bar.addView(TextView(this).apply {
            text = AppLang.t("⚙ تنظیمات", "⚙ Settings")
            setTextColor(st.color(R.attr.appToolbarText))
            textSize = 12.5f
            minHeight = st.dp(44)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(st.dp(10), 0, st.dp(10), 0)
            setOnClickListener { GameSettingsDialog.show(this@WordGameActivity, { play.rerender() }, { vm.reloadAfterSettings() }) }
        })
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // نوار ورود به «جورچین نگاره» (فقط در صفحهٔ شروع دیده می‌شود)
        puzzleStrip = st.button(
            AppLang.t("🧩 جورچین نگاره (پازل تصویری از آثار باستانی)", "🧩 Picture puzzle (ancient monuments)"),
            filled = false
        ) {
            PicturePuzzleDialog.show(this@WordGameActivity) { cb ->
                pendingPick = cb
                photoPicker.launch("image/*")
            }
        }
        root.addView(puzzleStrip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(st.dp(14), st.dp(6), st.dp(14), 0)
        })

        hub = HubScreen(st, vm)
        levels = LevelsScreen(st, vm)
        play = PlayScreen(st, vm, voice)
        val holder = FrameLayout(this)
        for (v in listOf(hub.view, levels.view, play.view)) {
            holder.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        confetti = ConfettiView(this)
        holder.addView(confetti, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(holder, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        // کیبورد داخلی برنامه (پایین صفحه) برای نوشتن واژه در حالت املا یا با دکمهٔ «نوشتن با کیبورد»
        play.keyboard = com.example.persianfontkeyboard.dictionary.AppKeyboardAttach(this, root, listOf(play.answerBox), suggestions = false)
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.WORD_GAME)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!vm.onBack()) finish()
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { vm.screen.collect { showScreen(it) } }
                launch { vm.hub.collect { hub.render(it) } }
                launch { vm.levels.collect { levels.render(it) } }
                launch { vm.play.collect { if (it != null) play.render(it) } }
                launch { vm.events.collect { onEvent(it) } }
            }
        }
    }

    private fun showScreen(s: GameScreen) {
        hub.view.visibility = if (s == GameScreen.HUB) View.VISIBLE else View.GONE
        levels.view.visibility = if (s == GameScreen.LEVELS) View.VISIBLE else View.GONE
        play.view.visibility = if (s == GameScreen.PLAY) View.VISIBLE else View.GONE
        puzzleStrip.visibility = if (s == GameScreen.HUB) View.VISIBLE else View.GONE
        title.text = when (s) {
            GameScreen.HUB -> AppLang.t("بازی واژگان و آموزش دبیره ایرانی", "Word game and Iranian script lessons")
            GameScreen.LEVELS -> vm.levels.value.title.ifBlank { AppLang.t("بازی واژگان", "Word game") }
            GameScreen.PLAY -> AppLang.t("بازی واژگان · مرحله ${(vm.play.value?.index ?: 0) + 1}", "Word game · Level ${(vm.play.value?.index ?: 0) + 1}")
        }
        if (s == GameScreen.PLAY) play.view.scrollTo(0, 0) else play.closeKeyboard()
    }

    private fun buzz(kind: Int) {
        if (!GameSettings.haptics(this)) return
        window.decorView.performHapticFeedback(kind)
    }

    private fun onEvent(e: GameEvent) {
        when (e) {
            is GameEvent.Wrong -> {
                play.message(AppLang.t("نادرست؛ دوباره امتحان کنید", "Wrong; try again"), st.red)
                play.shake()
                play.flashWrong(e.ids)
                buzz(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS)
            }
            GameEvent.Incomplete -> play.message(AppLang.t("همهٔ حرف‌ها را به‌ترتیب وصل کنید", "Connect all the letters in order"), st.secondary)
            GameEvent.HintNothing -> play.message(AppLang.t("اکنون راهنمایی لازم نیست", "No hint is needed right now"), st.secondary)
            is GameEvent.Solved -> {
                play.message(AppLang.t("درست! ✓", "Correct! ✓"), st.green)
                play.celebrate(vm.play.value?.chosen.orEmpty())
                if (GameSettings.effects(this)) {
                    val n = if (e.result.score.stars >= 3 || e.result.levelUp || e.result.newAchievements.isNotEmpty()) 110 else 60
                    confetti.burst(intArrayOf(st.green, st.gold, st.accent, st.orange, st.red), n)
                }
                buzz(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.KEYBOARD_TAP)
                // تلفظ واژه با «موتور گفتار» برنامه (قابل‌خاموش در تنظیمات بازی)
                if (GameSettings.autoSpeak(this)) vm.play.value?.word?.let { voice.pronounce(it) }
            }
            is GameEvent.Message -> Toast.makeText(this, e.text, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
        handler.post(ticker)
    }

    override fun onDestroy() {
        voice.release()
        super.onDestroy()
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        voice.stop()
        vm.onPause()
        super.onPause()
    }
}
