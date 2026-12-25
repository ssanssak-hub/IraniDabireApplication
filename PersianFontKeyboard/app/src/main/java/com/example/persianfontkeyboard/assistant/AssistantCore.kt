package com.example.persianfontkeyboard.assistant

/** هستهٔ دستیار (بدون اندروید). هر صفحه فقط دستورهای خودش را ثبت می‌کند. */
class VoiceCommand(
    val id: String,
    val example: String,
    val sensitive: Boolean = false,
    val matches: (words: Set<String>, text: String) -> Boolean,
    val run: () -> String
)

/** متنی که دستیار در آن می‌نویسد. */
interface DictationTarget {
    fun insert(text: String, glue: Boolean)
    fun undo(): Boolean
}

class Reply(val message: String, val listenAgain: Boolean = false, val showHelp: Boolean = false, val stop: Boolean = false, val dialog: String? = null, val unknown: Boolean = false,
    /** کاری که منتظر تأیید است؛ با دکمه هم می‌شود تأییدش کرد. */
    val confirm: (() -> Reply)? = null,
    /** متنی که به جای [message] خوانده می‌شود. */
    val spoken: String? = null)

/** میانبرهای شخصی: نام ← دستورهای پشت‌سرهم. */
interface ShortcutStore {
    fun all(): Map<String, String>
    fun put(name: String, steps: String)
    fun remove(name: String)
}

class MemoryShortcuts : ShortcutStore {
    private val map = LinkedHashMap<String, String>()
    override fun all(): Map<String, String> = map
    override fun put(name: String, steps: String) { map[name] = steps }
    override fun remove(name: String) { map.remove(name) }
}

class AssistantCore(
    private val target: DictationTarget,
    private val shortcuts: ShortcutStore = MemoryShortcuts(),
    private val onUnknown: (String) -> Unit = {}
) {
    private val commands = LinkedHashMap<String, List<VoiceCommand>>()
    private var pending: VoiceCommand? = null
    /** جمله‌هایی که کاربر با «بله» تأیید کرده: جمله ← شناسهٔ دستور. */
    var learned: ShortcutStore = MemoryShortcuts()
    private var heard: String? = null
    private var guessed = false
    private var last: VoiceCommand? = null
    var dictating = false
        private set
    var screen = ""
    var page = "MainActivity"
    var dynamic: (String) -> VoiceCommand? = { null }
    var choosing: () -> Boolean = { false }
    private fun visibleCommands() = commands[screen].orEmpty() + commands[GLOBAL].orEmpty().takeIf { screen != GLOBAL }.orEmpty()
    var confirmSensitive = true
    /** کار نزدیک و غیرحساس بدون پرسیدن انجام شود. */
    var autoNearest = false
    /** دستورالعمل‌های کاربر؛ null یعنی جمله مال آن‌ها نیست. */
    var routines: (String) -> Reply? = { null }
    /** نوشتن با دبیره ایرانی؛ null یعنی جمله مال آن نیست. */
    var dabireh: (String) -> Reply? = { null }
    var dabirehUndo: () -> Reply? = { null }
    var dabirehBusy: () -> Boolean = { false }
    var dabirehReset: () -> Unit = {}
    /** نزدیک‌ترین دکمهٔ روی صفحه. */
    var closest: (String) -> VoiceCommand? = { null }
    /** حدس‌هایی که کاربر گفته «این نبود»: (جمله، شناسه). */
    var rejected: (String, String) -> Boolean = { _, _ -> false }
    /** شناسهٔ آخرین دستوری که در همین جمله اجرا شد. */
    var lastRun: String? = null

    /** دستور یک قدمِ دستورالعمل روی همین صفحه. */
    fun stepCommand(step: String): VoiceCommand? {
        val n = canonical(normalize(step))
        return find(n) ?: dynamic(n) ?: if (autoNearest) closest(n) ?: nearest(n, 0.65) else null
    }

    /** متنِ بعد از «بنویس»، اگر قدم نوشتن است. */
    fun writeStep(step: String): String? = write.find(unify(step))?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }

    fun writeText(text: String, glue: Boolean = true) = target.insert(text, glue)
    fun undoWrite() = target.undo()
    private var step = -1
    private val practice = listOf("farsi" to "خط کیبورد را فارسی کن", "write" to "بنویس امروز آفتابی است", "export" to "خروجی عکس با پس‌زمینهٔ فروهر")

    /** چیزی در جریان است و جملهٔ بعدی بدون بیدارباش هم مال دستیار است. */
    val inConversation get() = dictating || pending != null || step >= 0 || choosing() || dabirehBusy()

    fun dropPending() { pending = null }

    fun startTutorial(): Reply {
        reset(); step = 0
        return Reply("تمرین. بگویید: ${practice[0].second}. برای رد کردن بگویید: رد کن", true)
    }

    /** در تمرین هیچ دستوری اجرا نمی‌شود. */
    private fun tutorial(raw: String, n: String): Reply {
        if (n == "رد کن" || n in CANCEL) { step = -1; return Reply("تمرین رد شد") }
        val id = practice[step].first
        val ok = if (id == "write") write.find(unify(raw))?.groupValues?.get(1)?.isNotBlank() == true
            else visibleCommands().any { it.id == id && it.matches(n.split(' ').toSet(), n) }
        if (!ok) return Reply("دوباره بگویید: ${practice[step].second}", true)
        step++
        if (step == practice.size) { step = -1; return Reply("آفرین، تمرین تمام شد") }
        return Reply("درست بود. حالا بگویید: ${practice[step].second}", true)
    }

    fun register(screen: String, list: List<VoiceCommand>) { commands[screen] = list }

    fun reset() { dictating = false; pending = null; step = -1; dabirehReset() }

    fun examples(): List<String> = visibleCommands().map { it.example } +
        listOf("سلام را به دبیره ایرانی بنویس", "بنویس امروز آفتابی است", "شروع نوشتن … پایان نوشتن", "نقطه / خط بعد", "آخری را پاک کن", "ذخیره را بزن", "… سپس …", "میانبر کار همیشگی یعنی … سپس …", "میانبرها را نشان بده", "دوباره", "لغو", "دیگه گوش نده")

    fun handle(raw: String): Reply {
        lastRun = null
        // هنگام املا جمله‌های هم‌معنی تبدیل نمی‌شوند تا متن کاربر دستور حساب نشود
        val n = normalize(raw).let { if (dictating || it in shortcuts.all()) it else canonical(it) }
        if (n == "دیگه گوش نده" || n == "دیگر گوش نده") { reset(); return Reply("دیگر گوش نمی‌دهم", stop = true) }
        if (step >= 0) return tutorial(raw, n)
        if (n == "اموزش") return startTutorial()
        pending?.let { cmd ->
            pending = null
            if (n in YES) return accept(cmd)
            // اگر فقط حدس بوده و کاربر جملهٔ تازه‌ای گفته، همان جمله بررسی می‌شود
            if (!guessed || n == "نه" || n in CANCEL) return Reply("انجام نشد؛ لغو کردم", dictating)
        }
        if (n in CANCEL) { reset(); return Reply("لغو شد") }
        if (n in UNDO) dabirehUndo()?.let { return it }
        if (n in UNDO) return Reply(if (target.undo()) "پاک شد" else "چیزی برای پاک کردن نیست", dictating)
        if (dictating) {
            if (n == "پایان نوشتن" || n == "تمام نوشتن") { dictating = false; return Reply("نوشتن تمام شد") }
            val wrote = runCatching {
                when (n) {
                    "نقطه" -> target.insert(".", false)
                    "خط بعد", "سطر بعد" -> target.insert("\n", false)
                    else -> target.insert(raw.trim(), true)
                }
            }
            wrote.exceptionOrNull()?.let { dictating = false; return Reply(it.message ?: "نوشته نشد") }
            return Reply("…", true)
        }
        if (n == "شروع نوشتن") { dictating = true; return Reply("بگویید؛ برای پایان: «پایان نوشتن»", true) }
        routines(raw)?.let { return it }
        // پیش از «بنویس …» تا «بنویس فلان با دبیره ایرانی» متن خام نشود
        dabireh(raw)?.let { return it }
        shortcutRequest(raw, n)?.let { return it }
        write.find(unify(raw))?.let {
            val text = it.groupValues[1].trim()
            if (text.isEmpty()) return Reply("چه بنویسم؟ بگویید «بنویس» و بعد متن")
            return runCatching { target.insert(text, true); Reply("نوشتم") }.getOrElse { Reply(it.message ?: "نوشته نشد") }
        }
        if (n in HELP) return Reply("دستورهای این صفحه", showHelp = true)
        // سؤال هرگز دستوری را اجرا نمی‌کند
        if (Guide.isQuestion(n)) {
            val a = Guide.answer(n, page)
            if (a != null) return Reply(a, dialog = a)
            onUnknown(raw)
            return Reply("نمی‌دانم؛ در راهنما نیست")
        }
        if (n == "دوباره" || n == "دوباره انجام بده") return last?.let { execute(it) } ?: Reply("دستوری برای تکرار نیست")
        val parts = split(raw)
        if (parts.size > 1) return runSteps(parts)
        shortcuts.all()[n]?.let { return runSteps(split(it)) }
        val cmd = find(n) ?: dynamic(n)
        if (cmd == null) {
            onUnknown(raw)
            if (autoNearest) (closest(n) ?: nearest(n, 0.65))?.takeIf { !it.sensitive && !rejected(n, it.id) }?.let {
                val done = execute(it)
                return Reply("نزدیک‌ترین کار «${it.example}» بود: ${done.message}")
            }
            nearest(n, if (autoNearest) 0.5 else 0.65)?.takeIf { !rejected(n, it.id) }?.let { guessed = true; return askFirst(it, "منظورتان «${it.example}» بود؟ بله یا نه") }
            return Reply("این دستور را نفهمیدم؛ بگویید «اینجا چی بگم»", unknown = true)
        }
        if (cmd.sensitive && confirmSensitive) {
            guessed = false
            return askFirst(cmd, "«${cmd.example}» انجام شود؟ بله یا نه")
        }
        return execute(cmd)
    }

    /** نام دستوری که با این جمله اجرا می‌شد (بدون اجرا)؛ برای آزمایش میکروفون. */
    fun match(raw: String): String? = find(normalize(raw))?.example

    /** دستورهایی که مدل اجازه دارد پیشنهاد بدهد. */
    fun modelChoices(): Map<String, String> = visibleCommands().associate { it.id to it.example }

    /** پیشنهاد مدل هرگز مستقیم اجرا نمی‌شود؛ فقط شناسهٔ ثبت‌شده و همیشه با تأیید. */
    fun suggest(id: String, said: String? = null): Reply? {
        val cmd = visibleCommands().firstOrNull { it.id == id } ?: return null
        guessed = true
        val reply = askFirst(cmd, "منظورتان «${cmd.example}» بود؟ بله یا نه")
        heard = said?.let(::normalize)
        return reply
    }

    /** «بله»ی گفتاری برای تأییدی که بیرون از هسته ساخته شده. */
    fun askRoutine(reply: Reply) {
        val run = reply.confirm ?: return
        pending = VoiceCommand("routine", reply.message, matches = { _, _ -> false }, run = { run().message })
        guessed = false
        heard = null
    }

    private fun askFirst(cmd: VoiceCommand, question: String): Reply {
        pending = cmd
        heard = null
        return Reply(question, true, confirm = { pending = null; accept(cmd) })
    }

    private fun accept(cmd: VoiceCommand): Reply {
        heard?.let { learned.put(it, cmd.id) }
        heard = null
        return execute(cmd)
    }

    /** دستورِ منطبق با جمله، بدون اجرا (برای صفحهٔ گفت‌وگو). */
    fun resolve(raw: String): VoiceCommand? = find(normalize(raw))

    /** اجرای مستقیم دستوری که قبلاً تأیید شده؛ null یعنی در این صفحه نیست. */
    fun runById(id: String): String? = visibleCommands().firstOrNull { it.id == id }?.let { execute(it).message }

    private fun split(raw: String) = unify(raw).split(separator).map { it.trim() }.filter { it.isNotEmpty() }

    private fun shortcutRequest(raw: String, n: String): Reply? {
        if (n == "میانبرها را نشان بده" || n == "میانبرهای من") {
            val all = shortcuts.all()
            return Reply(if (all.isEmpty()) "میانبری ندارید" else all.entries.joinToString("\n") { "${it.key}: ${it.value}" })
        }
        Regex("^میانبر (.+?) (?:را |رو )?(?:حذف|پاک) کن$").find(n)?.let {
            val name = it.groupValues[1]
            if (name !in shortcuts.all()) return Reply("میانبری به این نام نیست")
            shortcuts.remove(name)
            return Reply("حذف شد")
        }
        val m = Regex("^\\s*میان[\u200c ]?بر (.+?) یعنی (.+)$", RegexOption.DOT_MATCHES_ALL).find(unify(raw)) ?: return null
        val name = normalize(m.groupValues[1])
        val steps = split(m.groupValues[2])
        // نام نباید دستور دیگری را بپوشاند
        if (name.isEmpty() || find(name) != null || canonical(name) in CANCEL || canonical(name) in HELP || canonical(name) in UNDO) return Reply("این نام را نمی‌شود گذاشت")
        plan(steps) ?: return Reply("همهٔ قدم‌ها باید دستورهای غیرحساسِ همین صفحه باشند")
        shortcuts.put(name, steps.joinToString(" سپس "))
        return Reply("میانبر «$name» ذخیره شد")
    }

    /** هر قدم پیش از اجرا بررسی می‌شود؛ رفتن به صفحهٔ دیگر فقط در قدم آخر. */
    private fun plan(steps: List<String>): List<() -> String>? {
        return steps.mapIndexed { i, step ->
            val text = write.find(step)?.groupValues?.get(1)?.trim()
            if (!text.isNullOrEmpty()) { { target.insert(text, true); "نوشتم" } }
            else {
                val c = find(normalize(step))
                if (c == null || c.sensitive || (i < steps.lastIndex && (c.id.startsWith("go:") || c.id == "back"))) return null
                c.run
            }
        }
    }

    private fun runSteps(steps: List<String>): Reply {
        val actions = plan(steps) ?: return Reply("این ترکیب را انجام نمی‌دهم؛ جداگانه بگویید")
        val done = ArrayList<String>()
        for (action in actions) {
            val result = runCatching(action)
            done.add(result.getOrElse { "انجام نشد: ${it.message}" })
            if (result.isFailure) break
        }
        return Reply(done.joinToString("، "))
    }

    private fun find(said: String): VoiceCommand? {
        learned.all()[said]?.let { id -> visibleCommands().firstOrNull { it.id == id }?.let { return it } }
        val n = canonical(said)
        return match1(n) ?: canonical(colloquial(n)).takeIf { it != n }?.let(::match1)
    }

    private fun match1(n: String): VoiceCommand? {
        val words = n.split(' ').toSet()
        // جملهٔ منفی اجرا نمی‌شود
        return if (words.any { it in NEGATIVE }) null else visibleCommands().firstOrNull { it.matches(words, n) }
    }

    /** نزدیک‌ترین دستور از روی جفت‌حرف‌های مشترک؛ فقط پیشنهاد است و اجرا تأیید می‌خواهد. */
    private fun nearest(n: String, atLeast: Double): VoiceCommand? {
        if (n.length < 5 || n.split(' ').any { it in NEGATIVE }) return null
        fun pairs(s: String) = s.replace(" ", "").windowed(2).toSet()
        val said = pairs(n)
        return visibleCommands().map { cmd ->
            val example = pairs(normalize(cmd.example))
            cmd to 2.0 * said.count { it in example } / (said.size + example.size)
        }.filter { it.second >= atLeast }.maxByOrNull { it.second }?.first
    }

    private fun execute(cmd: VoiceCommand): Reply {
        lastRun = cmd.id
        last = if (cmd.sensitive || cmd.id == "tap") null else cmd
        return Reply(runCatching(cmd.run).getOrElse { "انجام نشد: ${it.message ?: "خطا"}" })
    }

    companion object {
        const val GLOBAL = "*"
        private val separator = Regex("\\s+(?:و بعدش|و بعد|بعدش|سپس)\\s+")
        private val YES = setOf("بله", "اره", "تایید", "تایید می کنم", "انجام بده")
        private val CANCEL = setOf("لغو", "لغو کن", "ولش کن", "بی خیال", "بیخیال")
        private val UNDO = setOf("برگردون", "اخری را پاک کن", "اخری رو پاک کن", "اخریو پاک کن")
        private val HELP = setOf("کمک", "اینجا چی بگم", "چی بگم", "چی می تونم بگم", "راهنما")
        private val NEGATIVE = setOf("نکن", "نکنید", "نکنی", "نکنین", "نگیر", "نده", "نرو")
        private val write = Regex("^\\s*(?:لطفا[ً]?\\s+)?(?:(?:برام|برای?م|برا\\s+من|برای\\s+من)\\s+)?(?:بنویس|بنویسید)(?:\\s+که)?(?=\\s|$|[:،])[\\s:،]*(.*)$", RegexOption.DOT_MATCHES_ALL)

        private val POLITE = Regex("(^| )(لطفا|می شه|میشه|می تونی|میتونی|بی زحمت|برام|برایم|برای من)(?= |$)")
        private val SPOKEN = mapOf("کنی" to "کن", "بکنی" to "کن", "کنین" to "کنید", "بگیری" to "بگیر", "بدی" to "بده",
            "متنو" to "متن", "متنمو" to "متن", "کیبوردو" to "کیبورد", "نوشتمو" to "نوشته", "خطو" to "خط")

        /** گفتار محاوره‌ای و مؤدبانه به شکل دستور: «میشه متنو پاک کنی» ← «متن پاک کن». */
        fun colloquial(n: String): String = POLITE.replace(n, " ").split(' ').filter { it.isNotEmpty() }
            .joinToString(" ") { SPOKEN[it] ?: it }

        private fun unify(s: String) = s.replace('ي', 'ی').replace('ك', 'ک')

        fun normalize(s: String): String = unify(s).replace('آ', 'ا').replace('أ', 'ا').replace('\u200c', ' ')
            .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace(Regex("[.,!?؟،؛:«»\"/\\\\…]"), " ")
            .replace(Regex("\\s+"), " ").trim().lowercase()
    }
}
