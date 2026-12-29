package com.example.persianfontkeyboard.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickCalcTest {
    @Test fun calculates() {
        assertEquals("حاصل: 60", QuickCalc.answer("۱۲ ضربدر ۵ چند می‌شود؟"))
        assertEquals("حاصل: 60", QuickCalc.answer("20 درصد از 300 چقدره"))
        assertEquals("حاصل: 2.5", QuickCalc.answer("حساب کن 10 تقسیم بر 4"))
        assertEquals("حاصل: 1005", QuickCalc.answer("۱,۰۰۰ + ۵ ="))
        assertEquals("تقسیم بر صفر ممکن نیست", QuickCalc.answer("5 تقسیم بر 0"))
    }

    @Test fun convertsUnits() {
        assertEquals("حاصل: 8.04672 کیلومتر", QuickCalc.answer("۵ مایل چند کیلومتر؟"))
        assertEquals("حاصل: 212 فارنهایت", QuickCalc.answer("۱۰۰ درجه سانتی‌گراد به فارنهایت"))
        assertNull(QuickCalc.answer("۵ متر چند کیلو"))
    }

    @Test fun leavesOrdinaryTextToTheModel() {
        assertNull(QuickCalc.answer("۱۴۰۵/۱۰/۰۸"))
        assertNull(QuickCalc.answer("۲ ضربدر ۳ سیب را توضیح بده"))
    }
}
