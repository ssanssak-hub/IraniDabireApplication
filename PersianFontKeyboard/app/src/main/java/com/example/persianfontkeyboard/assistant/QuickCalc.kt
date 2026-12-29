package com.example.persianfontkeyboard.assistant

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/** حساب دو عدد بدون مدل و اینترنت، مثل «۱۲ ضربدر ۵ چند می‌شود؟». */
object QuickCalc {
    private val ASK = Regex(
        """^(?:(?:حساب کن|محاسبه کن)\s*:?\s*)?(-?\d+(?:\.\d+)?)\s*(به علاوه|بعلاوه|\+|منهای|ضربدر|ضرب در|×|\*|تقسیم بر|÷|درصد از)\s*(-?\d+(?:\.\d+)?)""" +
            """(?:\s*(?:=|(?:چند|چقدر)(?:ه|\s*(?:است|می[‌ ]?شه|می[‌ ]?شود))?))?\s*[؟?.]?$""")

    /** رقم‌های فارسی و عربی به لاتین؛ جداکنندهٔ هزارگان حذف می‌شود. */
    fun digits(text: String) = text.trim().map { c ->
        when (c) { in '۰'..'۹' -> '0' + (c - '۰'); in '٠'..'٩' -> '0' + (c - '٠'); '٫' -> '.'; else -> c }
    }.joinToString("").replace(Regex("(?<=\\d)[,٬](?=\\d{3})"), "")

    /** نام واحد ← (نوع، اندازه بر پایهٔ متر، گرم یا لیتر). */
    private val UNITS = mapOf(
        "میلیمتر" to (0 to "0.001"), "سانتیمتر" to (0 to "0.01"), "سانت" to (0 to "0.01"), "متر" to (0 to "1"),
        "کیلومتر" to (0 to "1000"), "اینچ" to (0 to "0.0254"), "فوت" to (0 to "0.3048"), "مایل" to (0 to "1609.344"),
        "گرم" to (1 to "1"), "کیلوگرم" to (1 to "1000"), "کیلو" to (1 to "1000"), "تن" to (1 to "1000000"),
        "پوند" to (1 to "453.59237"), "اونس" to (1 to "28.349523125"),
        "میلیلیتر" to (2 to "0.001"), "لیتر" to (2 to "1"), "گالن" to (2 to "3.785411784"),
        "سانتیگراد" to (3 to "0"), "فارنهایت" to (3 to "0"),
    )
    private val UNIT = UNITS.keys.sortedByDescending { it.length }.joinToString("|")
    private val CONVERT = Regex(
        """^(-?\d+(?:\.\d+)?)\s*($UNIT)\s*(?:به|چند|چقدر)\s*($UNIT)(?:\s*(?:است|می[‌ ]?شه|می[‌ ]?شود))?\s*[؟?.]?$""")

    private fun convert(plain: String): String? {
        val joined = plain.replace(Regex("(سانتی|میلی|کیلو)[‌ ](?=متر|گرم|لیتر|گراد)"), "$1").replace("درجه ", "")
        val (number, from, to) = CONVERT.find(joined)?.destructured ?: return null
        val (kind, size) = UNITS.getValue(from)
        val (otherKind, otherSize) = UNITS.getValue(to)
        if (kind != otherKind) return null
        val x = BigDecimal(number)
        val result = when {
            kind != 3 -> x.multiply(BigDecimal(size)).divide(BigDecimal(otherSize), MathContext.DECIMAL128)
            from == to -> x
            from == "سانتیگراد" -> x.multiply(BigDecimal("1.8")) + BigDecimal(32)
            else -> (x - BigDecimal(32)).divide(BigDecimal("1.8"), MathContext.DECIMAL128)
        }
        return "حاصل: ${show(result)} $to"
    }

    private fun show(x: BigDecimal) = x.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

    fun answer(text: String): String? {
        val plain = digits(text)
        if (plain.length > 80) return null
        val (first, op, second) = ASK.find(plain)?.destructured ?: return convert(plain)
        val a = BigDecimal(first)
        val b = BigDecimal(second)
        val result = when (op) {
            "به علاوه", "بعلاوه", "+" -> a + b
            "منهای" -> a - b
            "ضربدر", "ضرب در", "×", "*" -> a.multiply(b)
            "درصد از" -> a.multiply(b).divide(BigDecimal(100), MathContext.DECIMAL128)
            else -> if (b.signum() == 0) return "تقسیم بر صفر ممکن نیست" else a.divide(b, MathContext.DECIMAL128)
        }
        return "حاصل: " + show(result)
    }
}
