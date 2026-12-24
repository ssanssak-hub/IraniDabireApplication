package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutinesTest {
    private val radio = Routine("رادیو", listOf("ر۱"), steps = listOf("پخش کن"))

    @Test fun findsByNameOrAlias() {
        assertEquals(radio, Routines.find("رادیو", listOf(radio)))
        assertEquals(radio, Routines.find("رادیو را اجرا کن", listOf(radio)))
        assertEquals(radio, Routines.find("ر۱", listOf(radio)))
        assertNull(Routines.find("رادیو خراب است", listOf(radio)))
    }

    @Test fun parsesSpokenDefinition() {
        val made = Routines.parse("وقتی گفتم خبر در صفحه ماهواره یعنی کانال بعدی سپس صبر کن دو ثانیه") { "SatelliteTvActivity" }?.first!!
        assertEquals("خبر", made.name)
        assertEquals("SatelliteTvActivity", made.page)
        assertEquals(2, made.steps.size)
        assertEquals(2, Routines.waitSeconds(made.steps[1]))
        assertNull(Routines.parse("ساعت چنده") { null })
    }

    @Test fun fillsParameters() {
        val hello = Routine("سلام به {اسم}", steps = listOf("بنویس سلام {اسم}"))
        val (r, values) = Routines.match("سلام به آرش", listOf(hello))!!
        assertEquals(listOf("بنویس سلام آرش"), Routines.fill(r.steps, values))
        assertNull(Routines.match("سلام", listOf(hello)))
    }

    @Test fun parsesDailyTime() {
        assertEquals(21 * 60 to "رادیو", Routines.parseDaily("هر شب ساعت ۹ رادیو"))
        assertEquals(7 * 60 + 30, Routines.parseTime("۷:۳۰"))
        assertNull(Routines.parseTime("25:00"))
    }
}
