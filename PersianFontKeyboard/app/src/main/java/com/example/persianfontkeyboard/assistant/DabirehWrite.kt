package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Context
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import com.example.persianfontkeyboard.dictionary.DictionaryEntity
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.WordEntity
import com.example.persianfontkeyboard.dictionary.reindexed
import com.example.persianfontkeyboard.wordgame.learn.DabirehCore
import com.example.persianfontkeyboard.wordgame.learn.DabirehWords
import com.example.persianfontkeyboard.wordgame.learn.LearnSettings
import kotlinx.coroutines.runBlocking

/** تشخیص جملهٔ «… را به دبیره ایرانی بنویس» (بدون وابستگی به اندروید). */
object DabirehParse {
    // «دبیر» تنها (آموزگار) کلیدواژه نیست
    const val KEY = "(?<!\\p{L})(?:خط[\\s\u200c]+)?دبیر(?:(?:ه\u0654?|ۀ)(?:[\\s\u200c]*(?:ای|ی))?(?:[\\s\u200c]*ایرانی)?|(?:ا?ی)?[\\s\u200c]*ایرانی)(?!\\p{L})"
    private val keyword = Regex("(?:(?<!\\p{L})(?:به|با|تو|توی|در)\\s+)?$KEY")
    private val verb = Regex("(?<!\\p{L})(?:بنویس(?:ش|ی|ید|ین)?|تبدیل(?:ش|شون)?\\s+کن(?:ی|ید|ین)?|برگرد(?:ان|ون)(?:ش|ی|ید)?|در\\s?(?:بیار|آور)(?:ش|ی)?|نش(?:ان|ون)م?\\s+بده)(?!\\p{L})")
    private val head = Regex("^(?:(?:لطفا[ً]?|بی\\s?زحمت|می[\\s\u200c]?شه|می[\\s\u200c]?تونی|برام|برای من|این|کلمه[\u200cٔ]*(?:ی)?|واژه[\u200cٔ]*(?:ی)?|لغت|عبارت|جمله[\u200cٔ]*(?:ی)?)(?:\\s+|$))+")
    private val tail = Regex("(?:(?:^|\\s+)(?:را|رو|برام|لطفا[ً]?|می[\\s\u200c]?شه))+$")
    // پرسش، نفی و دستورهای باز کردن صفحه نوشتن نیستند
    private val skip = Regex("(?<!\\p{L})(?:چیست|چیه|چطور|چگونه|نکن|ننویس|آموزش|باز کن|برو|راهنما)(?!\\p{L})")

    fun unify(s: String) = s.replace('ي', 'ی').replace('ك', 'ک').trim().trimEnd('.', '!', '؟', '?', '،').trim()

    private fun clean(s: String): String? {
        val w = s.trim().replace(head, "").replace(tail, "").trim().removeSurrounding("«", "»")
        return w.takeIf { it.isNotEmpty() && it != "اینو" && it != "رو" && it != "را" }
    }

    /** واژهٔ خواسته‌شده؛ null یعنی جمله درخواست نوشتن دبیره نیست. [custom] جمله‌های کاربر با «فلان» یا *. */
    fun word(raw: String, custom: List<String> = emptyList()): String? {
        val s = unify(raw)
        for (t in custom) {
            val parts = unify(t).replace("*", "فلان").split(Regex("[\\s\u200c]+"))
            if ("فلان" !in parts || parts.size < 2) continue
            val pattern = parts.joinToString("[\\s\u200c]+") { if (it == "فلان") "(.+?)" else Regex.escape(it) }
            Regex("^$pattern$").find(s)?.let { m -> return clean(m.groupValues[1]) }
        }
        if (skip.containsMatchIn(s)) return null
        val key = keyword.find(s) ?: return null
        var rest = s.replaceRange(key.range, " § ")
        val v = verb.findAll(rest).lastOrNull()
        // بدون فعل فقط «فلان به دبیره ایرانی» پذیرفته می‌شود
        if (v != null) rest = rest.replaceRange(v.range, " ")
        else if (!rest.trim().endsWith("§") || key.value.trim().split(' ')[0] !in setOf("به", "با")) return null
        return clean(rest.replace("§", " ").replace(Regex("\\s+"), " "))
    }
}

/** واژه ← دبیره ایرانی: اعراب کاربر ← لاتین ← تلفظ‌های کاربر ← فرهنگ واژگان ← واژه‌های درونی ← حدس. */
object DabirehWrite {
    class Result(val keys: String, val persian: String, val guessed: Boolean) {
        val message get() = "«$persian» به دبیره ایرانی: $keys" +
            if (guessed) "\n(مصوت‌های کوتاه حدسی است؛ درستش کنید: «تلفظ دبیره $persian یعنی …» با اعراب یا لاتین)" else ""
    }

    private val COMMON = ("سَلام دُرود کِتاب مادَر پِدَر بَرادَر خانِه مَن دِل گُل شَب سَر اِمروز فَردا مِهر زَبان جَهان خُدا " +
        "مَردُم دَر بَر دَست چَشم سُخَن خِرَد").split(' ').associateBy { DabirehCore.stripMarks(it) }
    private val marks = Regex("[\u064B-\u0651]")
    private val phonetic = Regex("[A-Za-zāâšžčğɟð’' \\-]+")

    private fun prefs(c: Context) = c.getSharedPreferences("dabireh_write", Context.MODE_PRIVATE)
    private fun lines(c: Context, key: String) = prefs(c).getString(key, "").orEmpty().lines().filter { it.isNotBlank() }
    private fun pairs(c: Context, key: String) =
        lines(c, key).filter { '=' in it }.associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }

    var lastResult: Result? = null

    fun saveSay(c: Context, word: String, say: String) {
        val all = pairs(c, "say") + (DabirehCore.stripMarks(word) to say)
        prefs(c).edit().putString("say", all.entries.joinToString("\n") { "${it.key}=${it.value}" }).apply()
    }

    /** تلفظ‌های تأییدشده ← فرهنگ واژگان (بازی واژگان و آموزش دبیره هم آن‌ها را می‌خوانند). */
    private fun export(act: Activity) {
        LearnSettings.loadRules(act)
        val all = pairs(act, "say")
        val app = act.applicationContext
        Thread {
            var n = 0
            runCatching {
                runBlocking {
                    val repo = DictionaryRepository.get(app)
                    val id = "dabireh_confirmed"
                    if (repo.dictionary(id) == null) repo.saveDictionary(DictionaryEntity(id = id, name = "تلفظ‌های دبیره", language = "fa"))
                    all.forEach { (word, say) ->
                        val keys = when {
                            say.startsWith("@") -> say.drop(1)
                            DabirehCore.isArabicScript(say) -> DabirehCore.persianToKeys(say)
                            else -> latinKeys(act, say)
                        }
                        val latin = if (say.startsWith("@") || DabirehCore.isArabicScript(say)) DabirehCore.keysToLatin(keys) else say
                        repo.saveWord(WordEntity(id = "dabireh_$word", dictionaryId = id, term = word, farsi = word,
                            phonetic = latin, iranianWriting = keys).reindexed())
                        n++
                    }
                }
            }
            act.runOnUiThread { Toast.makeText(app, "$n واژه در فرهنگ ذخیره شد", Toast.LENGTH_LONG).show() }
        }.start()
    }

    fun enabled(c: Context) = AssistantPrefs.flag(c, "iraniWrite", true)

    /** پاسخ دستیار؛ null یعنی جمله مال این قابلیت نیست. [write] نوشتن در کادر متن. */
    fun handle(c: Context, raw: String, write: ((String) -> Unit)? = null): Reply? {
        if (!enabled(c)) return null
        val s = DabirehParse.unify(raw)
        Regex("^(?:جمله|عبارت) دبیره (?:را )?(?:اضافه کن|یاد بگیر)\\s*[:،]?\\s+(.+)$").find(s)?.let {
            val t = it.groupValues[1].trim()
            if ("فلان" !in t && "*" !in t) return Reply("در جمله به جای واژه بگویید «فلان»")
            prefs(c).edit().putString("phrases", (lines(c, "phrases") + t).distinct().joinToString("\n")).apply()
            return Reply("جمله افزوده شد: $t")
        }
        Regex("^تلفظ دبیره (.+?) (?:یعنی|برابر) (.+)$").find(s)?.let {
            val (w, say) = it.destructured
            saveSay(c, w.trim(), say.trim())
            return Reply("تلفظ «$w» ذخیره شد")
        }
        val word = DabirehParse.word(s, lines(c, "phrases")) ?: return null
        val r = convert(c, word)
        remember(c, r)
        lastResult = r
        val failed = write != null && runCatching { write(r.keys) }.isFailure
        return Reply(r.message + if (failed) "\n(کادر متنی برای نوشتن پیدا نشد)" else "", spoken = r.persian)
    }

    fun convert(c: Context, word: String): Result {
        LearnSettings.loadKnown(c)
        if (!DabirehCore.isArabicScript(word)) {
            val keys = latinKeys(c, word)
            return Result(keys, DabirehCore.keysToPersian(keys), false)
        }
        val ez = LearnSettings.ezafeRule(c)
        val sh = LearnSettings.shenaseRule(c)
        val joined = if (sh) DabirehCore.joinShenase(word) else word
        val own0 = LearnSettings.exceptionMap(c)
        val dropped = DabirehCore.markYe(joined, own0)
        val marked = if (ez) DabirehCore.markEzafe(dropped) else dropped
        val plain = DabirehCore.stripMarks(marked.replace("\u200c", "\u0001")).replace("\u0001", "\u200c")
        val said = plain.replace("ه${DabirehCore.EZAFE}", "ه\u200Cی").replace(DabirehCore.EZAFE.toString(), "").replace(DabirehCore.YE, 'ی').replace(DabirehCore.JOIN, '\u200C')
        if (marks.containsMatchIn(word)) return Result(DabirehCore.persianToKeys(word, ezafe = ez, shenase = sh), said, false)
        val own = pairs(c, "say")
        var guessed = false
        fun one(token: String, double: String? = null): String {
            val w = token.removeSuffix(DabirehCore.EZAFE.toString()).removeSuffix(DabirehCore.YE.toString())
            if (w != token) return DabirehCore.withEzafe(one(w, double), token)
            if (w == "و") return "P"
            // استثناهای شخصی مبدل در دستیار هم مقدم‌اند
            own0[DabirehCore.canonPersian(w)]?.let { return it }
            if (double != null && own[w] == null) return double
            if (w == "برای" && own[w] == null) return "bArayI"
            if (own[w] == null) DabirehCore.knownKeys(w, sh)?.let { return it }
            if (own[w] == null) DabirehWords.lessonKeys(w)?.let { return it }
            val said = own[w] ?: COMMON[w]
            if (own[w] == null) dictionary(c, w)?.let { return it }
            if (said == null) { guessed = true; return DabirehCore.persianToKeys(w, shenase = sh) }
            if (said.startsWith("@")) return said.drop(1)
            return if (DabirehCore.isArabicScript(said)) DabirehCore.persianToKeys(said) else latinKeys(c, said)
        }
        val keys = own[plain]?.let { one(plain) } ?: dictionary(c, plain) ?: DabirehCore.punct(run {
            val tokens = DabirehCore.faWord.findAll(plain).map { it.value.removeSuffix(DabirehCore.EZAFE.toString()).removeSuffix(DabirehCore.YE.toString()) }.toList()
            val doubles = DabirehWords.resolve(tokens)
            var n = 0
            DabirehCore.faWord.replace(plain) { one(it.value, doubles.getOrNull(n++)?.keys) }
        })
        return Result(keys, said, guessed)
    }

    /** مانند مبدل: ویرایش ک/گ فقط وقتی کاربر روشنش کرده باشد. */
    private fun latinKeys(c: Context, latin: String): String {
        val n = DabirehCore.normalizeLatin(latin.replace('â', 'ā'))
        return DabirehCore.latinToKeys(if (LearnSettings.autoFixKg(c)) DabirehCore.fixBackFrontLatin(n) else n)
    }

    /** نگارش دبیرهٔ خودِ فرهنگ واژگان، وگرنه آوانویسی آن. */
    private fun dictionary(c: Context, word: String): String? = runCatching {
        DictionaryDatabase.get(c.applicationContext).openHelper.readableDatabase.query(
            "SELECT iranianWriting, phonetic FROM words WHERE term = ? AND status NOT IN ('pending','rejected') " +
                "ORDER BY iranianWriting = '' LIMIT 1", arrayOf<Any>(word)
        ).use {
            if (!it.moveToFirst()) return@use null
            val keys = it.getString(0).orEmpty().trim()
            val latin = it.getString(1).orEmpty().trim().trim('/', '[', ']')
            when {
                keys.isNotEmpty() && DabirehCore.usesOnly36(keys) -> keys
                latin.matches(phonetic) -> latinKeys(c, latin)
                else -> null
            }
        }
    }.getOrNull()

    fun remember(c: Context, r: Result) {
        val marks = charArrayOf(',', '.', ';', '?', '!', '،', '؛', '؟')
        val k = r.keys.split(' ').map { it.trim(*marks) }
        val f = r.persian.split(' ').map { it.trim(*marks) }
        val new = if (k.size == f.size) k.zip(f) else listOf(r.keys to r.persian)
        val all = LinkedHashMap(pairs(c, "spoken"))
        new.forEach { (key, fa) -> if (key.length > 1) { all.remove(key); all[key] = fa } }
        prefs(c).edit().putString("spoken", all.entries.toList().takeLast(500).joinToString("\n") { "${it.key}=${it.value}" }).apply()
    }

    /** پیش از خواندن متن: واژه‌های دبیره‌ای که این قابلیت نوشته، به خط فارسی برمی‌گردند. */
    fun forSpeech(c: Context, text: String): String {
        val map = pairs(c, "spoken")
        if (map.isEmpty()) return text
        return Regex("[A-Za-z^]+").replace(text) { map[it.value] ?: if (it.value == "P") "و" else it.value }
    }

    fun settings(act: Activity) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 0) }
        fun field(label: String, key: String): EditText {
            box.addView(TextView(act).apply { text = label })
            return EditText(act).apply { minLines = 3; setText(prefs(act).getString(key, "")); box.addView(this) }
        }
        val phrases = field("جمله‌های من (هر خط یک جمله؛ به جای واژه «فلان»)", "phrases")
        val say = field("تلفظ‌ها (هر خط: واژه=اعراب‌دار یا لاتین)", "say")
        box.addView(Button(act).apply { text = "📚 افزودن تلفظ‌های ذخیره‌شده به فرهنگ"; setOnClickListener { export(act) } })
        AlertDialog.Builder(act).setTitle("نوشتن با دبیره ایرانی").setView(box)
            .setPositiveButton("ذخیره") { _, _ ->
                prefs(act).edit().putString("phrases", phrases.text.toString()).putString("say", say.text.toString()).apply()
            }.setNegativeButton("لغو", null).showPersian()
    }
}
