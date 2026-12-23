package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideTest {
    private fun ask(q: String, page: String = "MainActivity") = Guide.answer(AssistantCore.normalize(q), page)

    @Test fun samples() {
        listOf("چطور پی‌دی‌اف بگیرم؟" to "PDF", "چطور فونت دانلود کنم" to "دانلود همه", "مدل را کجا اضافه کنم" to "افزودن فایل",
            "چطور عکس بگیرم" to "خروجی عکس", "فایل‌های ذخیره‌شده کجاست" to "اشتراک").forEach { (q, part) ->
            assertEquals(q, true, Guide.isQuestion(AssistantCore.normalize(q)) && ask(q)?.contains(part) == true)
        }
        assertEquals("", true, ask("این صفحه چیه", "QuizActivity")?.contains("کوییز") == true)
        assertEquals("", true, ask("چطور پیتزا بپزم") == null)
        assertEquals("", true, ask("ساخت آهنگ کجاست")?.contains("پیانو‌رول") == true)
    }
}
