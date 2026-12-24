package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.dictionary.DictionaryDatabase
import com.example.persianfontkeyboard.wordgame.learn.DabirehCore

/** تشخیص جملهٔ «… را به دبیره ایرانی بنویس» (بدون وابستگی به اندروید). */
object DabirehParse {
    // «دبیر» تنها (آموزگار) کلیدواژه نیست
    private const val KEY = "(?<!\\p{L})(?:خط[\\s\u200c]+)?دبیر(?:(?:ه\u0654?|ۀ)(?:[\\s\u200c]*(?:ای|ی))?(?:[\\s\u200c]*ایرانی)?|(?:ا?ی)?[\\s\u200c]*ایرانی)(?!\\p{L})"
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
            val all = pairs(c, "say") + (DabirehCore.stripMarks(w.trim()) to say.trim())
            prefs(c).edit().putString("say", all.entries.joinToString("\n") { e -> "${e.key}=${e.value}" }).apply()
            return Reply("تلفظ «$w» ذخیره شد")
        }
        val word = DabirehParse.word(s, lines(c, "phrases")) ?: return null
        val r = convert(c, word)
        remember(c, r)
        val failed = write != null && runCatching { write(r.keys) }.isFailure
        return Reply(r.message + if (failed) "\n(کادر متنی برای نوشتن پیدا نشد)" else "", spoken = r.persian)
    }

    fun convert(c: Context, word: String): Result {
        if (!DabirehCore.isArabicScript(word)) {
            val keys = latinKeys(word)
            return Result(keys, DabirehCore.keysToPersian(keys), false)
        }
        val plain = DabirehCore.stripMarks(word.replace("\u200c", "\u0001")).replace("\u0001", "\u200c")
        if (marks.containsMatchIn(word)) return Result(DabirehCore.persianToKeys(word), plain, false)
        val own = pairs(c, "say")
        var guessed = false
        fun one(w: String): String {
            val said = own[w] ?: COMMON[w]
            if (own[w] == null) dictionary(c, w)?.let { return it }
            if (said == null) { guessed = true; return DabirehCore.persianToKeys(w) }
            return if (DabirehCore.isArabicScript(said)) DabirehCore.persianToKeys(said) else latinKeys(said)
        }
        val keys = own[plain]?.let { one(plain) } ?: dictionary(c, plain) ?: plain.split(' ').joinToString(" ") { one(it) }
        return Result(keys, plain, guessed)
    }

    private fun latinKeys(latin: String) =
        DabirehCore.latinToKeys(DabirehCore.fixBackFrontLatin(DabirehCore.normalizeLatin(latin.replace('â', 'ā'))))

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
                latin.matches(phonetic) -> latinKeys(latin)
                else -> null
            }
        }
    }.getOrNull()

    private fun remember(c: Context, r: Result) {
        val k = r.keys.split(' ')
        val f = r.persian.split(' ')
        val new = if (k.size == f.size) k.zip(f) else listOf(r.keys to r.persian)
        val all = LinkedHashMap(pairs(c, "spoken"))
        new.forEach { (key, fa) -> if (key.length > 1) { all.remove(key); all[key] = fa } }
        prefs(c).edit().putString("spoken", all.entries.toList().takeLast(500).joinToString("\n") { "${it.key}=${it.value}" }).apply()
    }

    /** پیش از خواندن متن: واژه‌های دبیره‌ای که این قابلیت نوشته، به خط فارسی برمی‌گردند. */
    fun forSpeech(c: Context, text: String): String {
        val map = pairs(c, "spoken")
        if (map.isEmpty()) return text
        return Regex("[A-Za-z^]+").replace(text) { map[it.value] ?: it.value }
    }

    fun settings(act: Activity) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 0) }
        fun field(label: String, key: String): EditText {
            box.addView(TextView(act).apply { text = label })
            return EditText(act).apply { minLines = 3; setText(prefs(act).getString(key, "")); box.addView(this) }
        }
        val phrases = field("جمله‌های من (هر خط یک جمله؛ به جای واژه «فلان»)", "phrases")
        val say = field("تلفظ‌ها (هر خط: واژه=اعراب‌دار یا لاتین)", "say")
        AlertDialog.Builder(act).setTitle("نوشتن با دبیره ایرانی").setView(box)
            .setPositiveButton("ذخیره") { _, _ ->
                prefs(act).edit().putString("phrases", phrases.text.toString()).putString("say", say.text.toString()).apply()
            }.setNegativeButton("لغو", null).show()
    }
}
