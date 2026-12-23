package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatLogicTest {
    @Test fun excerptKeepsTheRelevantPart() {
        val text = "الف ".repeat(2000) + "گنجینه " + "ب ".repeat(2000)
        val part = ChatLogic.excerpt(text, "گنجینه کجاست")
        assertTrue("گنجینه" in part && part.length < 2100)
    }

    @Test fun condenseReadsEveryPartAndOldTurnsAreRecalled() {
        var seen = 0
        val short = ChatLogic.condense("a".repeat(9000), { false }) { part, _, _ -> seen += part.length; "n" }
        assertEquals(9000, seen)
        assertTrue(short.length <= 2000)
        val history = listOf("گنجینه" to "x") + List(5) { "q$it" to "a" }
        assertEquals("گنجینه", ChatLogic.relevant(history, "گنجینه چه بود").first().first)
        assertEquals("http://a", ChatLogic.parseBing("<item><title>t</title><link>http://a</link></item>").single().url)
    }

    @Test fun parsesSearchResultAndHidesThinking() {
        val html = """<a rel="nofollow" class="result__a" href="//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.com%2Fa&amp;rut=1">A <b>B</b></a>
            <a class="result__snippet" href="x">C &amp; D</a>"""
        val hit = ChatLogic.parseDuckDuckGo(html).single()
        assertEquals("https://example.com/a", hit.url)
        assertEquals("A B", hit.title)
        assertEquals("C & D", hit.snippet)
        assertEquals("سلام", ChatLogic.clean("<think>x</think> سلام"))
    }
}
