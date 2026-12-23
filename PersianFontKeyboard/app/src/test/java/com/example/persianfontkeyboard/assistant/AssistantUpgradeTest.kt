package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantUpgradeTest {
    private val ran = mutableListOf<String>()
    private val core = AssistantCore(object : DictationTarget {
        override fun insert(text: String, glue: Boolean) {}
        override fun undo() = false
    }).apply {
        fun f(id: String): () -> String = { ran.add(id); id }
        register("main", mainScreenCommands(f("farsi"), f("export"), f("clear"), f("share"),
            f("pdf"), f("word"), f("copy"), f("bigger"), f("smaller"), f("read"), f("stop"), f("count")))
        screen = "main"
    }

    @Test fun politeAndSpokenSentencesRun() {
        core.handle("میشه کیبوردو فارسی کنی")
        core.handle("لطفا متنو کپی کن")
        assertEquals(listOf("farsi", "copy"), ran)
        core.handle("میشه کیبوردو فارسی نکنی")
        assertEquals(2, ran.size)
    }

    @Test fun confirmationCanBeTappedAfterSilence() {
        val reply = core.handle("همه متن را پاک کن")
        core.reset()
        reply.confirm!!.invoke()
        assertEquals(listOf("clear"), ran)
    }

    @Test fun promptKeepsMoreHistoryWithinBudget() {
        val history = List(30) { "پرسش $it" to "پاسخ ".repeat(40) }
        val prompt = ChatLogic.prompt(history, "ادامه بده", null, emptyList(), "اسم من سارا است", 6000)
        assertTrue(prompt.length <= 6100)
        assertTrue("پرسش 29" in prompt && "پرسش 20" in prompt && "سارا" in prompt)
    }
}
