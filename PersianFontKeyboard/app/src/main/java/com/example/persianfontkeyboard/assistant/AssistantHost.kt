package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.security.AppLock
import java.util.WeakHashMap

/** صفحه‌ای که دستور یا متنِ مخصوص خودش دارد. */
interface VoiceScreen {
    fun voiceCommands(): List<VoiceCommand>
    val voiceTarget: DictationTarget
}

/** دستیار را روی همهٔ صفحه‌های غیرمدیریتی سوار می‌کند. */
object AssistantHost : Application.ActivityLifecycleCallbacks {
    private val active = WeakHashMap<Activity, VoiceAssistant>()
    private val cores = WeakHashMap<Activity, AssistantCore>()

    /** کاری که از صفحهٔ گفت‌وگو خواسته شده و باید در صفحهٔ اصلی انجام شود. */
    private class MainTask(val command: String?, val text: String?, val at: Long = SystemClock.elapsedRealtime())
    private var mainTask: MainTask? = null

    fun runOnMain(from: Activity, command: String?, text: String? = null) {
        mainTask = MainTask(command, text)
        from.startActivity(Intent().setClassName(from, "com.example.persianfontkeyboard.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    private fun runMainTask(act: Activity) {
        val task = mainTask ?: return
        if (AppLock.isLocked(act)) return
        mainTask = null
        if (SystemClock.elapsedRealtime() - task.at > 60_000) return
        act.window.decorView.post {
            val message = runCatching {
                if (task.text != null) { (act as VoiceScreen).voiceTarget.insert(task.text, true); "نوشتم" }
                else cores[act]?.runById(task.command.orEmpty()) ?: "انجام نشد"
            }.getOrElse { "انجام نشد: ${it.message}" }
            if (message.isNotEmpty()) Toast.makeText(act, message, Toast.LENGTH_LONG).show()
        }
    }
    // صفحه‌هایی که خودشان میکروفون دارند: اینجا گوش‌دادن مداوم خودکار شروع نمی‌شود
    private val OWN_MIC = setOf("TranslateEngineActivity", "TranslateDubSettingsActivity", "IraniLearnActivity", "SttEngineActivity",
        "StudyActivity", "WordSearchActivity", "TalarActivity", "WordCommentsActivity", "SavedMessagesActivity", "OfflineTalarActivity",
        "WordDetailActivity", "BatchRecordActivity", "AddEditWordActivity", "ScriptConverterActivity", "AudioStudioActivity",
        "ComposerStudioActivity")

    // قفل، امنیت و صفحه‌های مدیریتی‌ای که نامشان «Admin» ندارد؛ ExternalPdfActivity فقط یک واسط شفاف است
    private val EXCLUDED = setOf("LockActivity", "SecurityActivity", "PendingWordsActivity", "PendingDictionariesActivity",
        "ReportsActivity", "UsersActivity", "StatsActivity", "BroadcastActivity", "OnboardingEditActivity", "ExternalPdfActivity")

    /** دکمهٔ شناور فقط وقتی دستیار روشن است دیده می‌شود تا روی محتوای صفحه‌ها نیفتد. */
    private fun showFloatingMic(act: Activity) {
        val mic = act.window.decorView.findViewWithTag<View>(ScreenNumbers.MIC_TAG) ?: return
        if (mic.parent === act.findViewById<View>(android.R.id.content))
            mic.visibility = if (AssistantPrefs.flag(act, "enabled", false)) View.VISIBLE else View.GONE
    }

    override fun onActivityResumed(activity: Activity) {
        // ComponentActivity: هم صفحه‌های AppCompat و هم صفحه‌های Compose
        if (activity !is ComponentActivity || !activity.javaClass.name.startsWith("com.example.persianfontkeyboard") ||
            activity.javaClass.simpleName.contains("Admin") || activity.javaClass.simpleName in EXCLUDED) return
        val assistant = active[activity] ?: attach(activity) ?: return
        showFloatingMic(activity)
        if (activity.javaClass.simpleName !in OWN_MIC) assistant.resume()
        if (activity.javaClass.simpleName == "MainActivity") runMainTask(activity)
    }

    override fun onActivityPaused(activity: Activity) { active[activity]?.cancel() }
    override fun onActivityDestroyed(activity: Activity) { cores.remove(activity); active.remove(activity)?.release() }
    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityStarted(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}

    /** در صفحه‌های دیگر متن در کادرِ فعال نوشته می‌شود. */
    private fun focusedField(act: Activity) = object : DictationTarget {
        private val done = ArrayDeque<Triple<EditText, Int, String>>()
        override fun insert(text: String, glue: Boolean) {
            val field = act.currentFocus as? EditText ?: error("اول یک کادر متن را انتخاب کنید")
            val at = field.selectionEnd.coerceIn(0, field.text.length)
            val value = (if (glue && at > 0 && !field.text[at - 1].isWhitespace()) " " else "") + text
            field.text.insert(at, value)
            done.add(Triple(field, at, value))
        }
        override fun undo(): Boolean {
            val (field, at, value) = done.removeLastOrNull() ?: return false
            if (at + value.length > field.text.length || field.text.substring(at, at + value.length) != value) return false
            field.text.delete(at, at + value.length)
            return true
        }
    }

    private fun windowCommands(numbers: ScreenNumbers) = listOf(
        VoiceCommand("close", "ببند", matches = { _, t -> t == "ببند" || t == "پنجره را ببند" }, run = numbers::close),
        VoiceCommand("down", "برو پایین", matches = { _, t -> t == "برو پایین" }, run = { numbers.scroll(1) }),
        VoiceCommand("up", "برو بالا", matches = { _, t -> t == "برو بالا" }, run = { numbers.scroll(-1) })
    )

    private fun attach(act: ComponentActivity): VoiceAssistant? {
        val screen = act as? VoiceScreen
        val numbers = ScreenNumbers(act)
        val mic = TextView(act).apply {
            text = "🎙"
            textSize = 18f
            gravity = Gravity.CENTER
            tag = ScreenNumbers.MIC_TAG
            contentDescription = AppLang.t("دستیار صوتی؛ نگه‌داشتن برای تنظیمات", "Voice assistant; hold for settings")
        }
        val dp = act.resources.displayMetrics.density
        val core = AssistantCore(screen?.voiceTarget ?: focusedField(act), PrefShortcuts(act)) { AssistantPrefs.addUnknown(act, it) }
        core.learned = PrefShortcuts(act, "voice_learned")
        core.register(AssistantCore.GLOBAL, globalCommands(
            open = { name ->
                act.startActivity(Intent().setClassName(act, "com.example.persianfontkeyboard.$name")
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                "باز کردم"
            },
            back = { act.onBackPressedDispatcher.onBackPressed(); "برگشتم" },
            showNumbers = numbers::show, hideNumbers = numbers::hide
        ) + windowCommands(numbers) + deviceCommands(act))
        screen?.let { core.screen = "own"; core.register("own", it.voiceCommands()) }
        core.dynamic = numbers::command
        core.page = act.javaClass.simpleName
        core.choosing = { numbers.visible }

        // صفحهٔ اصلی: نوار بالا؛ بقیه: دکمهٔ شناور
        val menuId = act.resources.getIdentifier("btnMenu", "id", act.packageName)
        val menu = act.findViewById<android.view.View>(menuId)
        // صفحه‌ای که دکمهٔ شناور مزاحمش است (ساز)، ردیفی با این برچسب می‌دهد
        val row = menu?.parent as? LinearLayout
            ?: act.window.decorView.findViewWithTag<LinearLayout>("voice_mic_row")
        if (row != null) row.addView(mic, if (menu == null) row.childCount else row.indexOfChild(menu) + 1, LinearLayout.LayoutParams((34 * dp).toInt(), (34 * dp).toInt()))
        else {
            val content = act.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout ?: return null
            val theme = com.example.persianfontkeyboard.ThemeManager.let { m -> m.currentTheme(act).run { if (m.isDark(act)) darkSwatch else lightSwatch } }
            mic.background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(theme[1]); setStroke((2 * dp).toInt(), theme[3])
            }
            content.addView(mic, FrameLayout.LayoutParams((48 * dp).toInt(), (48 * dp).toInt(), Gravity.END or Gravity.CENTER_VERTICAL))
            // در پنجرهٔ کوچک (تصویر در تصویر) دکمه روی محتوا نیفتد
            act.addOnPictureInPictureModeChangedListener { info ->
                if (info.isInPictureInPictureMode) mic.visibility = View.GONE else showFloatingMic(act)
            }
        }

        if (act is com.example.persianfontkeyboard.MainActivity && row != null && row.findViewWithTag<View>("keyboard_ai") == null) {
            val ai = android.widget.TextView(act).apply {
                tag = "keyboard_ai"; text = "✨"; textSize = 18f; gravity = Gravity.CENTER
                contentDescription = "دستیار نوشتن"
                setOnClickListener { act.showKeyboardAi(it) }
            }
            row.addView(ai, row.indexOfChild(mic) + 1, LinearLayout.LayoutParams((34 * dp).toInt(), (34 * dp).toInt()))
        }

        var listening = false
        val assistant = VoiceAssistant(act, { on ->
            // فقط هنگام تغییر حالت؛ تابع تنظیم لمسیِ گوشی است و مجوز نمی‌خواهد
            if (on != listening) mic.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            listening = on
            mic.text = if (on) "🔴" else "🎙"
            mic.contentDescription = if (on) AppLang.t("دستیار در حال گوش دادن است", "Assistant is listening")
                else AppLang.t("دستیار صوتی؛ نگه‌داشتن برای تنظیمات", "Voice assistant; hold for settings")
        }, core) { answer ->
            if (answer == null) AssistantUi.help(act, numbers.labels() + core.examples()) else AssistantUi.answer(act, answer)
        }
        fun settings() = AssistantUi.settings(act, core.examples(), { assistant.tutorial() }, { assistant.testMic() }) {
            if (!AssistantPrefs.flag(act, "enabled", false)) assistant.cancel()
            showFloatingMic(act)
        }
        mic.setOnClickListener {
            core.confirmSensitive = AssistantPrefs.flag(act, "confirm", true)
            if (AssistantPrefs.flag(act, "enabled", false)) assistant.toggle() else settings()
        }
        mic.setOnLongClickListener { settings(); true }
        mic.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            core.confirmSensitive = AssistantPrefs.flag(act, "confirm", true)
            // پنجره‌های خود برنامه گوش‌دادن را قطع نمی‌کنند؛ تداخل میکروفون در ضبط بررسی می‌شود
            if (!focused && act.javaClass.simpleName in OWN_MIC) assistant.cancel()
            else if (focused && act.javaClass.simpleName !in OWN_MIC) assistant.resume()
        }
        active[act] = assistant
        cores[act] = core
        return assistant
    }
}
