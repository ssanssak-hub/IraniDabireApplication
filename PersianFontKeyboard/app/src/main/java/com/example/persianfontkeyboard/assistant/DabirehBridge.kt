package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.example.persianfontkeyboard.AlphabetTableActivity
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.ScriptConverterActivity
import com.example.persianfontkeyboard.wordgame.learn.DabirehCore
import com.example.persianfontkeyboard.wordgame.learn.DabirehWords
import com.example.persianfontkeyboard.wordgame.learn.IraniLearnActivity
import com.example.persianfontkeyboard.wordgame.learn.LearnContent
import com.example.persianfontkeyboard.wordgame.learn.LearnSettings

/**
 * پل دستیار صوتی و «گفت‌وگو با هوش مصنوعی» به «تبدیل متن به دبیره‌های باستانی»،
 * «جدول آموزشی دبیره‌ها» و «مبدل خط به خط».
 */
object DabirehBridge {
    private const val I = DabirehBridgeParse.IRANI
    private const val L = DabirehBridgeParse.LATIN
    private const val P = DabirehBridgeParse.PERSIAN

    private fun script(name: String) = runCatching { AncientScript.valueOf(name) }.getOrNull()

    /** دستور را واقعاً انجام می‌دهد و گزارش آن را برمی‌گرداند؛ null یعنی دستور این بخش نیست. */
    fun run(act: Activity, question: String, previous: String? = null): String? {
        val actions = DabirehBridgeParse.parse(question, previous) ?: return null
        LearnSettings.loadKnown(act)
        val screens = ArrayList<Intent>()
        val report = actions.joinToString("\n\n") { a ->
            when (a) {
                is DabirehBridgeParse.Action.Convert -> convert(act, a.text, a.targets)
                is DabirehBridgeParse.Action.Letter -> letter(a.letter, a.targets)
                is DabirehBridgeParse.Action.OpenConverter -> {
                    screens.add(Intent(act, IraniLearnActivity::class.java).putExtra(IraniLearnActivity.EXTRA_CONVERTER_TEXT, a.text))
                    "مبدل خط به خط را " + (if (a.text.isBlank()) "باز کردم." else "با «${a.text}» باز کردم.\n" + convert(act, a.text, listOf(I, L)))
                }
                is DabirehBridgeParse.Action.OpenAncient -> {
                    screens.add(Intent(act, ScriptConverterActivity::class.java).putExtra(ScriptConverterActivity.EXTRA_INITIAL_TEXT, a.text))
                    "تبدیل متن به دبیره‌های باستانی را باز کردم." +
                        (a.script?.let(::script)?.let { "\n${it.title}: ${ScriptConverter.convert(a.text, it)}" } ?: "")
                }
                is DabirehBridgeParse.Action.OpenTable -> {
                    screens.add(Intent(act, AlphabetTableActivity::class.java)
                        .putExtra(AlphabetTableActivity.EXTRA_SCRIPT_INDEX, a.script?.let(::script)?.ordinal ?: 0))
                    "جدول آموزشی دبیره‌ها را باز کردم."
                }
            }
        }
        // فقط آخرین صفحهٔ خواسته‌شده رو می‌آید؛ بقیه زیر آن می‌مانند
        if (screens.isNotEmpty()) act.startActivities(screens.toTypedArray())
        return report
    }

    private fun convert(c: Context, text: String, targets: List<String>): String {
        val r = DabirehWrite.convert(c, text)
        DabirehWrite.remember(c, r)
        val lines = targets.map { t ->
            when (t) {
                I -> "دبیره ایرانی: ${r.keys}"
                L -> "لاتین: " + DabirehCore.keyWord.replace(r.keys) { DabirehWords.latinFor(it.value) ?: DabirehCore.keysToLatin(it.value) }
                P -> "فارسی-عربی: ${DabirehCore.persianShown(r.persian)}"
                else -> script(t)?.let { "${it.title}: ${ScriptConverter.convert(r.persian, it)}" } ?: ""
            }
        }
        val notes = DabirehWords.homographsIn(r.persian).map { w ->
            "ℹ «$w»: " + DabirehWords.homographs.getValue(w).joinToString(" ؛ ") { "${it.keys} (${it.latin}) = ${it.meaning}" } +
                " — گزینش در مبدل خط به خط"
        }
        return "«$text»\n" + (lines + notes).joinToString("\n")
    }

    private fun letter(letter: String, targets: List<String>): String = targets.joinToString("\n") { t ->
        when (t) {
            I, L -> "«$letter» در جدول دبیره ایرانی: " + DabirehCore.letters.filter { letter in it.arabic }
                .joinToString(" ، ") { "شمارهٔ ${it.num}، کلید ${it.key}، لاتین ${it.latin}" }.ifEmpty { "نیست" }
            P -> "فارسی-عربی: $letter"
            else -> script(t)?.let { "${it.title}: ${ScriptConverter.convert(letter, it)}" } ?: ""
        }
    }

    private val topic = Regex("دبیر|اژم|کئلیل|واو معدوله|مبدل خط|لاتین")

    /** دانش دقیق برای مدل هوش مصنوعی، فقط وقتی پرسش دربارهٔ دبیره است. */
    fun knowledge(c: Context, question: String): String {
        if (!topic.containsMatchIn(question)) return ""
        LearnSettings.loadKnown(c)
        val words = DabirehCore.faWord.findAll(question).map { it.value }.distinct()
            .filter { DabirehWords.keysFor(it) != null }.take(12)
            .joinToString("؛ ") { "$it = ${DabirehWords.keysFor(it)} (${DabirehCore.keysToLatin(DabirehWords.keysFor(it)!!)})" }
        val table = DabirehCore.letters.joinToString("، ") { "${it.shownArabic}=${it.key}/${it.latin}" }
        val rules = LearnContent.stages.filter { s -> s.step == 3 && s.title.substringAfter(": ").split(' ').any { it.length > 2 && it in question } }
            .take(3).joinToString("\n") { s -> s.title + ": " + s.intro.joinToString(" ") { l -> l.pieces.joinToString("") { it.text } } }
        return "\n\nدانش برنامه دربارهٔ دبیره ایرانی (فقط از همین استفاده کن و حرف تازه نساز). حرف=کلید/لاتین: $table" +
            (if (words.isEmpty()) "" else "\nواژه‌ها: $words") + (if (rules.isEmpty()) "" else "\n${rules.take(1500)}") +
            "\nسه بخش برنامه: تبدیل متن به دبیره‌های باستانی، جدول آموزشی دبیره‌ها، مبدل خط به خط (در آموزش دبیره ایرانی)."
    }
}
