package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DabirehParseTest {
    @Test fun sentences() {
        listOf(
            "کلمه کتاب رو به دبیره ایرانی تبدیل کن", "کتاب کلمه رو با دبیره ایرانی بنویس".replace(" کلمه", ""),
            "کتاب رو به دبیره ایرانی بنویس", "بنویس کتاب با دبیرهٔ ایرانی", "لطفا واژه کتاب را به خط دبیره برگردان",
            "کتاب به دبیره ایرانی"
        ).forEach { assertEquals(it, "کتاب", DabirehParse.word(it)) }
    }

    @Test fun custom() = assertEquals("مهر", DabirehParse.word("مهر را ایرانی‌اش کن", listOf("فلان را ایرانی‌اش کن")))

    @Test fun others() {
        listOf("دبیره ایرانی چیست", "آموزش دبیره ایرانی را باز کن", "به دبیر ریاضی پیام بده")
            .forEach { assertNull(it, DabirehParse.word(it)) }
    }
}
