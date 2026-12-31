package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import com.example.persianfontkeyboard.tvradio.TvRadioModule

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
        "ReportsActivity", "UsersActivity", "StatsActivity", "BroadcastActivity", "RoutineTransferActivity", "OnboardingEditActivity", "ExternalPdfActivity")

    private val rows = WeakHashMap<Activity, LinearLayout>()
    private var current = java.lang.ref.WeakReference<Activity>(null)
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var runId = 0
    private var running = false
    /** دستورالعملی که اعلان زمان‌دار خواسته. */
    var scheduled: String? = null
    private var scheduleSynced = false

    private fun showMic(act: Activity) {
        val mic = act.window.decorView.findViewWithTag<View>(ScreenNumbers.MIC_TAG) ?: return
        MicPlacement.place(act, mic, rows[act], AssistantPrefs.flag(act, "enabled", false))
    }

    private fun toast(act: Activity, text: String) = Toast.makeText(act, text, Toast.LENGTH_LONG).show()

    private fun cls(act: Activity) = act.javaClass.name.removePrefix("com.example.persianfontkeyboard.")

    fun runRoutine(act: Activity, r: Routine, values: Map<String, String> = emptyMap(), stepByStep: Boolean = false) {
        val missing = Routines.params(r).firstOrNull { it !in values }
        if (missing != null) {
            val input = EditText(act)
            androidx.appcompat.app.AlertDialog.Builder(act).setTitle(missing).setView(input)
                .setPositiveButton("ادامه") { _, _ ->
                    input.text.toString().trim().takeIf { it.isNotEmpty() }?.let { runRoutine(act, r, values + (missing to it), stepByStep) }
                }
                .setNegativeButton("لغو", null).showPersian()
            return
        }
        val steps = Routines.fill(r.steps, values)
        val here = r.page.isEmpty() || cls(act) == r.page
        runSteps(act, if (here) steps else listOf(OPEN + r.page) + steps, r.name, stepByStep)
    }

    fun stopRun() {
        runId++
        running = false
        current.get()?.let { removeBar(it) }
    }

    fun removeBar(act: Activity) {
        val root = act.findViewById<View>(android.R.id.content) as? ViewGroup ?: return
        root.findViewWithTag<View>(ScreenNumbers.BAR_TAG)?.let { root.removeView(it) }
    }

    /** نوار کوچک بالای صفحه برای توقف اجرا یا کنترل ضبط. */
    fun showBar(act: Activity, title: String, buttons: List<Pair<String, () -> Unit>>) {
        val root = act.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        removeBar(act)
        val dp = act.resources.displayMetrics.density
        val bar = LinearLayout(act).apply {
            tag = ScreenNumbers.BAR_TAG
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xEE222222.toInt())
            setPadding((8 * dp).toInt(), (4 * dp).toInt(), (8 * dp).toInt(), (24 * dp).toInt())
            elevation = 20 * dp
        }
        bar.addView(TextView(act).apply { text = title; setTextColor(-1); maxLines = 1 },
            LinearLayout.LayoutParams(0, -2, 1f))
        buttons.forEach { (label, run) ->
            bar.addView(TextView(act).apply {
                text = label; setTextColor(0xFFFFD54F.toInt()); textSize = 16f
                setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                setOnClickListener { run() }
            })
        }
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
    }

    /** نام دستورالعمل‌های داخل قدم‌ها باز می‌شود (تا ۳ لایه، تا حلقه نشود). */
    private fun expand(act: Activity, steps: List<String>, depth: Int): List<String> = steps.flatMap { step ->
        val found = if (depth < 3) Routines.match(step, RoutineStore.all(act)) else null
        if (found == null) listOf(step)
        else found.first.let { inner ->
            expand(act, (if (inner.page.isEmpty()) emptyList() else listOf(OPEN + inner.page)) +
                Routines.fill(inner.steps, found.second), depth + 1)
        }
    }

    private fun runSteps(act: Activity, steps: List<String>, title: String, stepByStep: Boolean = false) {
        stopRun()
        val token = ++runId
        running = true
        val list = expand(act, steps, 0).take(30)
        handler.postDelayed({ step(token, list, 0, 0, title, stepByStep) }, 400)
    }

    /** هر قدم روی صفحه‌ای که همان لحظه باز است اجرا می‌شود. */
    private fun step(token: Int, steps: List<String>, i: Int, tries: Int, title: String, ask: Boolean, asked: Boolean = false) {
        if (token != runId) return
        val act = current.get()
        val core = act?.let { cores[it] }
        fun retry() { handler.postDelayed({ step(token, steps, i, tries + 1, title, ask, asked) }, 700) }
        fun next(delay: Long = 1200) { handler.postDelayed({ step(token, steps, i + 1, 0, title, ask) }, delay) }
        fun fail(why: String) {
            stopRun()
            act?.let { toast(it, "«$title» در قدم ${i + 1} متوقف شد: $why") }
        }
        if (act == null || core == null) { if (tries < 6) retry() else stopRun(); return }
        if (AppLock.isLocked(act)) { stopRun(); return }
        if (i >= steps.size) { stopRun(); toast(act, "«$title» انجام شد"); return }
        val s = steps[i]
        showBar(act, "⏳ $title (${i + 1}/${steps.size})", listOf("⏹ توقف" to { stopRun() }))
        if (ask && !asked) {
            androidx.appcompat.app.AlertDialog.Builder(act).setTitle("قدم ${i + 1} از ${steps.size}")
                .setMessage(if (s.startsWith(OPEN)) "باز کردن صفحه" else s)
                .setPositiveButton("اجرا") { _, _ -> step(token, steps, i, 0, title, true, true) }
                .setNeutralButton("رد") { _, _ -> next(0) }
                .setNegativeButton("توقف") { _, _ -> stopRun() }
                .setOnCancelListener { stopRun() }.showPersian()
            return
        }
        core.autoNearest = AssistantPrefs.flag(act, "autoDo", true)
        try {
            val wait = Routines.waitSeconds(s)
            val text = core.writeStep(s)
            when {
                s.startsWith(OPEN) -> {
                    if (!TvRadioModule.handles(act, s.removePrefix(OPEN))) act.startActivity(Intent().setClassName(act, "com.example.persianfontkeyboard." + s.removePrefix(OPEN))
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                    next(1500)
                }
                wait != null -> next(wait * 1000L)
                s.startsWith("بگو ") -> { val said = s.removePrefix("بگو "); toast(act, said); active[act]?.speak(said); next(2500) }
                text != null -> { core.writeText(text); next() }
                else -> {
                    val cmd = core.stepCommand(s)
                    if (cmd == null) { if (tries < 3) retry() else fail("قدم «$s» در این صفحه پیدا نشد") }
                    else if (cmd.sensitive && AssistantPrefs.flag(act, "confirm", true)) {
                        androidx.appcompat.app.AlertDialog.Builder(act).setMessage("«${cmd.example}» انجام شود؟")
                            .setPositiveButton("بله") { _, _ ->
                                if (token == runId) runCatching(cmd.run).onSuccess { next() }.onFailure { fail(it.message.orEmpty()) }
                            }
                            .setNegativeButton("نه") { _, _ -> stopRun() }
                            .setOnCancelListener { stopRun() }
                            .showPersian()
                    } else { cmd.run(); next() }
                }
            }
        } catch (e: Exception) {
            fail(e.message ?: "خطا")
        }
    }

    /** جمله‌های مربوط به دستورالعمل و آیکون؛ null یعنی مال این‌ها نیست. */
    private fun userRequest(act: Activity, core: AssistantCore, raw: String): Reply? {
        val n = AssistantCore.normalize(raw).replace("دستور العمل", "دستورالعمل")
        if (running && (n == "لغو" || n == "توقف دستورالعمل")) { stopRun(); return Reply("دستورالعمل متوقف شد") }
        if (n == "ضبط دستورالعمل") { RoutineRecorder.start(act); return Reply("ضبط شروع شد؛ کارها را انجام دهید") }
        if (n == "این نبود" || n == "اشتباه بود") return Reply(AssistantHistory.wrong(act, AssistantHistory.all(act).firstOrNull { it.id.isNotEmpty() }, core))
        Routines.parseDaily(raw)?.let { (time, name) ->
            val r = Routines.find(name, RoutineStore.all(act)) ?: return Reply("دستورالعملی به نام «$name» نیست")
            RoutineStore.put(act, r.copy(time = time))
            return Reply("هر روز ساعت ${Routines.formatTime(time)} برای «${r.name}» اعلان می‌فرستم")
        }
        if (n == "دستورالعمل ها" || n == "دستورالعمل های من") {
            val names = RoutineStore.all(act).joinToString("\n") { it.name }
            return Reply(names.ifEmpty { "دستورالعملی ندارید" }, dialog = names.ifEmpty { null })
        }
        Regex("^دستورالعمل (.+?) (?:را |رو )?(?:حذف|پاک) کن$").find(n)?.let {
            val r = Routines.find(it.groupValues[1], RoutineStore.all(act)) ?: return Reply("دستورالعملی به این نام نیست")
            return Reply("«${r.name}» حذف شود؟ بله یا نه", true, confirm = { RoutineStore.remove(act, r.name); Reply("حذف شد") })
                .also { core.askRoutine(it) }
        }
        Routines.parse(raw) { name ->
            RoutineUi.PAGES.firstOrNull { AssistantCore.normalize(it.second) == name }?.first
        }?.let { (routine, message) ->
            if (routine != null) {
                if (core.match(routine.name) != null) return Reply("این نام یک دستور برنامه است؛ نام دیگری بگویید")
                RoutineStore.put(act, routine)
            }
            return Reply(message)
        }
        Routines.match(raw, RoutineStore.all(act))?.let { (r, values) -> runRoutine(act, r, values); return Reply("اجرای «${r.name}»") }
        // «برو به … و پخش کن»: قدم‌های بعدی روی صفحهٔ تازه اجرا می‌شوند
        val parts = Routines.split(raw).let { if (it.size > 1) it else raw.split(" و ").map(String::trim) }
        if (parts.size > 1 && core.resolve(parts[0])?.id?.startsWith("go:") == true) {
            runSteps(act, parts, "کار چندمرحله‌ای"); return Reply("انجام می‌دهم")
        }
        return null
    }

    override fun onActivityResumed(activity: Activity) {
        // ComponentActivity: هم صفحه‌های AppCompat و هم صفحه‌های Compose
        if (activity !is ComponentActivity || !activity.javaClass.name.startsWith("com.example.persianfontkeyboard") ||
            activity.javaClass.simpleName.contains("Admin") || activity.javaClass.simpleName in EXCLUDED) return
        val assistant = active[activity] ?: attach(activity) ?: return
        current = java.lang.ref.WeakReference(activity)
        if (!scheduleSynced) { scheduleSynced = true; RoutineSchedule.sync(activity) }
        RoutineRecorder.attach(activity)
        scheduled?.takeIf { !AppLock.isLocked(activity) }?.let { name ->
            scheduled = null
            RoutineStore.all(activity).firstOrNull { it.name == name }?.let { runRoutine(activity, it) }
        }
        showMic(activity)
        if (!MicPlacement.shown(activity)) assistant.cancel()
        else if (activity.javaClass.simpleName !in OWN_MIC) assistant.resume()
        if (activity.javaClass.simpleName == "MainActivity") runMainTask(activity)
    }

    override fun onActivityPaused(activity: Activity) {
        if (current.get() === activity) current.clear()
        RoutineRecorder.flush()
        active[activity]?.cancel()
    }
    override fun onActivityDestroyed(activity: Activity) { cores.remove(activity); rows.remove(activity); active.remove(activity)?.release() }
    override fun onActivityCreated(a: Activity, b: Bundle?) {}
    override fun onActivityStarted(a: Activity) {}
    override fun onActivityStopped(a: Activity) {}
    override fun onActivitySaveInstanceState(a: Activity, b: Bundle) {}

    private fun firstField(v: View): EditText? = if (v is EditText && v.isShown && v.isEnabled) v
        else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { firstField(g.getChildAt(it)) } }

    /** در صفحه‌های دیگر متن در کادرِ فعال نوشته می‌شود. */
    private fun focusedField(act: Activity) = object : DictationTarget {
        private val done = ArrayDeque<Triple<EditText, Int, String>>()
        override fun insert(text: String, glue: Boolean) {
            val field = act.currentFocus as? EditText ?: firstField(act.window.decorView) ?: error("اول یک کادر متن را انتخاب کنید")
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
                if (!TvRadioModule.handles(act, name)) act.startActivity(Intent().setClassName(act, "com.example.persianfontkeyboard.$name")
                    .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                "باز کردم"
            },
            back = { act.onBackPressedDispatcher.onBackPressed(); "برگشتم" },
            showNumbers = numbers::show, hideNumbers = numbers::hide
        ) + windowCommands(numbers) + deviceCommands(act) + micCommands(act))
        core.closest = numbers::closest
        core.rejected = { said, id -> AssistantHistory.rejected(act, said, id) }
        core.routines = { userRequest(act, core, it) }
        val dabireh = DabirehSession(act, {
            val main = act.resources.getIdentifier("textDisplay", "id", act.packageName)
            act.currentFocus as? android.widget.EditText ?: act.findViewById<android.view.View>(main) as? android.widget.EditText
        }, { text, glue -> core.writeText(text, glue) }, { core.undoWrite() })
        core.dabireh = dabireh::handle
        core.dabirehUndo = dabireh::undo
        core.dabirehBusy = { dabireh.busy }
        core.dabirehReset = dabireh::reset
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
            content.addView(mic, FrameLayout.LayoutParams((48 * dp).toInt(), (48 * dp).toInt(), Gravity.END or Gravity.CENTER_VERTICAL))
        }
        if (row != null) rows[act] = row
        // در پنجرهٔ کوچک (تصویر در تصویر) دکمه روی محتوا نیفتد
        act.addOnPictureInPictureModeChangedListener { info ->
            if (info.isInPictureInPictureMode) mic.visibility = View.GONE else showMic(act)
        }

        if (act is com.example.persianfontkeyboard.MainActivity && row != null && row.findViewWithTag<View>("keyboard_ai") == null) {
            val ai = android.widget.TextView(act).apply {
                tag = "keyboard_ai"; text = "✨"; textSize = 18f; gravity = Gravity.CENTER
                contentDescription = "دستیار نوشتن"
                setOnClickListener { act.showKeyboardAi(it) }
                setOnLongClickListener { act.showKeyboardAiMenu(it); true }
                var downX = 0f
                var downY = 0f
                var swiped = false
                setOnTouchListener { v, e ->
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> {
                            downX = e.rawX; downY = e.rawY; swiped = false
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                            false
                        }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            if (!swiped && maxOf(Math.abs(dx), Math.abs(dy)) > 24 * dp) {
                                swiped = true
                                v.cancelLongPress()
                                v.isPressed = false
                            }
                            swiped
                        }
                        android.view.MotionEvent.ACTION_UP -> {
                            if (swiped) {
                                val key = if (Math.abs(dx) > Math.abs(dy)) { if (dx < 0) "swipeLeft" else "swipeRight" }
                                    else if (dy < 0) "swipeUp" else "swipeDown"
                                act.swipeKeyboardAi(key)
                            }
                            swiped
                        }
                        else -> swiped
                    }
                }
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
        fun settings() = AssistantUi.settings(act, core.examples(), { assistant.tutorial() }, { assistant.testMic() },
            { MicPlacement.settings(act) { showMic(act) } }, { RoutineUi.show(act, core.examples(), numbers.labels()) }) {
            if (!AssistantPrefs.flag(act, "enabled", false)) assistant.cancel()
            showMic(act)
        }
        mic.setOnClickListener {
            core.autoNearest = AssistantPrefs.flag(act, "autoDo", true)
            core.confirmSensitive = AssistantPrefs.flag(act, "confirm", true)
            if (AssistantPrefs.flag(act, "enabled", false)) assistant.toggle() else settings()
        }
        mic.setOnLongClickListener { settings(); true }
        mic.viewTreeObserver.addOnWindowFocusChangeListener { focused ->
            core.autoNearest = AssistantPrefs.flag(act, "autoDo", true)
            core.confirmSensitive = AssistantPrefs.flag(act, "confirm", true)
            // پنجره‌های خود برنامه گوش‌دادن را قطع نمی‌کنند؛ تداخل میکروفون در ضبط بررسی می‌شود
            if (!focused && act.javaClass.simpleName in OWN_MIC) assistant.cancel()
            else if (focused && act.javaClass.simpleName !in OWN_MIC) assistant.resume()
        }
        active[act] = assistant
        cores[act] = core
        // اجرای خودکار هنگام ورود؛ قدم حساس همچنان تأیید می‌خواهد
        if (AssistantPrefs.flag(act, "enabled", false) && !running && !AppLock.isLocked(act))
            RoutineStore.all(act).firstOrNull { it.onOpen && it.page == cls(act) }?.let { runRoutine(act, it) }
        return assistant
    }

    private fun micCommands(act: Activity): List<VoiceCommand> {
        fun command(id: String, vararg phrases: String, run: () -> String): VoiceCommand {
            val said = phrases.map { AssistantCore.normalize(it) }.toSet()
            return VoiceCommand(id, phrases.first(), matches = { _, t -> t in said }, run = { val m = run(); showMic(act); m })
        }
        return listOf(
            command("micLock", "آیکون را قفل کن", "آیکون رو قفل کن") { MicPlacement.setLocked(act, true); "قفل شد" },
            command("micUnlock", "قفل آیکون را باز کن", "قفل آیکون رو باز کن") { MicPlacement.setLocked(act, false); "قفل باز شد" },
            command("micReset", "جای آیکون را بازنشانی کن", "جای آیکون رو برگردون") { MicPlacement.reset(act, false); "به جای اول برگشت" },
            command("micHide", "آیکون را در این صفحه مخفی کن", "آیکون رو اینجا مخفی کن") {
                MicPlacement.setShown(act, false); "مخفی شد؛ از گفت‌وگو با دستیار می‌توانید برگردانید"
            }
        )
    }

    private const val OPEN = "@open:"
}
