package com.example.persianfontkeyboard.wordgame.learn

import org.junit.Assert.assertTrue
import org.junit.Test

/** جاوای رایانه پس‌نگری بی‌کران را می‌پذیرد ولی اندروید نه؛ این تست همان را می‌گیرد. */
class AndroidRegexTest {
    private val unbounded = Regex("\\(\\?<[=!](?:\\[(?:\\\\.|[^\\]])*]|\\\\.|[^)\\[\\\\])*?(?:[*+]|\\{\\d+,})")

    @Test fun dabirehLookBehindsAreBounded() {
        val patterns = DabirehCore::class.java.declaredFields.filter { it.type == Regex::class.java }.map {
            it.isAccessible = true
            (it.get(DabirehCore) as Regex).pattern
        }
        assertTrue(patterns.isNotEmpty())
        patterns.forEach { assertTrue(it, !unbounded.containsMatchIn(it)) }
    }

    @Test fun everyKgGetsAReason() {
        val why = DabirehCore.kgReasons("sIkut sAG")
        assertTrue(why.size == 2 && "u" in why[0] && "K/G" in why[1])
    }
}
