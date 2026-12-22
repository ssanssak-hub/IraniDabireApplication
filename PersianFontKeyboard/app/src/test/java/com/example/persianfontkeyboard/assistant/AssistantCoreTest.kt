package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantCoreTest {
    private val out = StringBuilder()
    private val ran = mutableListOf<String>()
    private val unknown = mutableListOf<String>()
    private val core = AssistantCore(object : DictationTarget {
        override fun insert(text: String, glue: Boolean) { out.append(if (glue && out.isNotEmpty() && !out.last().isWhitespace()) " $text" else text) }
        override fun undo() = false
    }, MemoryShortcuts()) { unknown.add(it) }.apply {
        fun f(id: String): () -> String = { ran.add(id); id }
        register("main", mainScreenCommands(f("farsi"), f("export"), f("clear"), f("share"),
            f("pdf"), f("word"), f("copy"), f("bigger"), f("smaller"),
            f("read"), f("stop"), f("count")))
        register(AssistantCore.GLOBAL, globalCommands({ ran.add(it); it }, f("back"), f("numbers"), f("hide")))
        screen = "main"
    }

    private fun say(vararg s: String) = s.forEach { core.handle(it) }

    @Test fun commandsInSeveralWordings() {
        say("خط کیبورد را فارسی کن", "کیبورد رو فارسی کن.", "با فروهر عکس بگیر", "برو به طراحی آزاد", "برگرد")
        assertEquals("", listOf("farsi", "farsi", "export", "FreeDesignActivity", "back"), ran)
    }

    @Test fun negativeAndUnknown() {
        say("کیبورد را فارسی نکن", "امروز هوا خوبه")
        assertEquals("", 0, ran.size)
        assertEquals("", 2, unknown.size)
    }

    @Test fun writeNeverRunsCommands() {
        say("بنویس خروجی عکس با فروهر")
        assertEquals("", "خروجی عکس با فروهر", out.toString())
        assertEquals("", 0, ran.size)
    }

    @Test fun dictation() {
        say("شروع نوشتن", "سلام", "نقطه", "خط بعد", "کمک", "پایان نوشتن")
        assertEquals("", "سلام.\nکمک", out.toString())
        assertEquals("", false, core.dictating)
        assertEquals("", 0, unknown.size)
    }

    @Test fun confirmation() {
        say("همه متن را پاک کن", "نه", "همه متن را پاک کن", "امروز", "همه متن را پاک کن")
        assertEquals("", 0, ran.size)
        say("بله", "دوباره")
        assertEquals("", listOf("clear"), ran)
    }

    @Test fun stageFour() {
        say("کیبورد را فارسی کن سپس برو به ماهواره", "شماره‌ها را نشان بده")
        assertEquals("", listOf("farsi", "SatelliteTvActivity", "numbers"), ran)
        assertEquals("", 3, spokenNumber("شماره سه"))
        assertEquals("", 12, spokenNumber("۱۲"))
    }

    @Test fun shortcuts() {
        say("میانبر کار همیشگی یعنی کیبورد را فارسی کن سپس بنویس سلام", "کار همیشگی")
        assertEquals("", listOf("farsi"), ran)
        assertEquals("", "سلام", out.toString())
        say("میانبر خطرناک یعنی همه متن را پاک کن", "خطرناک", "میانبر کار همیشگی را حذف کن", "کار همیشگی")
        assertEquals("", listOf("farsi"), ran)
    }

    @Test fun shareNeedsConfirmation() {
        say("همین متن را عکس کن و بفرست")
        assertEquals("", 0, ran.size)
        say("بله")
        assertEquals("", listOf("share"), ran)
    }

    @Test fun dictationWithoutTextFieldDoesNotCrash() {
        val core = AssistantCore(object : DictationTarget {
            override fun insert(text: String, glue: Boolean) { error("کادر متن نیست") }
            override fun undo() = false
        })
        core.handle("شروع نوشتن")
        org.junit.Assert.assertEquals("کادر متن نیست", core.handle("سلام").message)
        org.junit.Assert.assertFalse(core.dictating)
    }

    @Test fun newMainCommands() {
        say("پی دی اف بگیر", "خروجی ورد بگیر", "متن را کپی کن", "متن رو بزرگتر کن", "فونت را کوچک‌تر کن")
        assertEquals("", listOf("pdf", "word", "copy", "bigger", "smaller"), ran)
    }

    @Test fun guessNeedsYes() {
        say("خط کیبورد فارسی")
        assertEquals("", 0, ran.size)
        say("بله")
        assertEquals("", listOf("farsi"), ran)
    }

    @Test fun newSentenceAfterGuessStillRuns() {
        say("خط کیبورد فارسی", "برگرد")
        assertEquals("", listOf("back"), ran)
    }

    @Test fun readAndCount() {
        say("متن را بخوان", "خواندن را قطع کن", "چند تا کلمه نوشتم")
        assertEquals("", listOf("read", "stop", "count"), ran)
        assertEquals("", "3 کلمه و 12 حرف", countText("سلام دنیا ، می\u200cشه"))
    }

    @Test fun matchDoesNotRun() {
        assertEquals("", "برگرد", core.match("برگرد"))
        assertEquals("", 0, ran.size)
    }
}
