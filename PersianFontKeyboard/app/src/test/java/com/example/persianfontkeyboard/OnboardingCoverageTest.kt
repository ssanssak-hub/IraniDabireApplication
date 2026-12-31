package com.example.persianfontkeyboard

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** هر آیتم منو و هر دکمهٔ صفحهٔ اصلی باید در هر دو زبان پیام تور داشته باشد. */
class OnboardingCoverageTest {
    @Test
    fun everyMenuItemAndMainButtonHasATourMessage() {
        val menu = Regex("@\\+id/(nav_\\w+)").findAll(File("src/main/res/menu/drawer_menu.xml").readText())
        val buttons = Regex("to \"(main_\\w+)\"")
            .findAll(File("src/main/java/com/example/persianfontkeyboard/MainActivity.kt").readText())
        val wanted = (menu + buttons).map { it.groupValues[1] }.toSet()
        for (name in listOf("onboarding", "onboarding_en")) {
            val tours = JSONObject(File("src/main/assets/onboarding/$name.json").readText()).getJSONArray("tours")
            val have = (0 until tours.length()).map { tours.getJSONObject(it).getString("item") }.toSet()
            assertEquals(name, emptySet<String>(), wanted - have)
        }
    }
}
