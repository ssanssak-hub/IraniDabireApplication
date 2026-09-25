package com.example.persianfontkeyboard

/** یک «خط» (اسکریپت) با فهرست کاراکترهایی از آن که واقعاً داخل فونت موجودند */
data class ScriptBlock(val name: String, val codePoints: List<Int>)

object UnicodeScripts {

    private data class Range(val name: String, val start: Int, val end: Int)

    // ترتیب این لیست، ترتیب نمایش خط‌ها روی دکمه‌ی «⇄ خط» را هم مشخص می‌کند:
    // ۱) لاتین، یونانی، سیریلیک، ارمنی (خط‌های اصلی)
    // ۲) یونیکدهای فرعی/گسترش‌یافته‌ی همین خط‌ها
    // ۳) عربی/فارسی و سایر خط‌ها در آخر
    private val KNOWN_RANGES = listOf(
        // --- خط‌های اصلی ---
        Range("لاتین پایه", 0x0000, 0x007F),
        Range("لاتین-۱ مکمل", 0x0080, 0x00FF),
        Range("یونانی", 0x0370, 0x03FF),
        Range("سیریلیک", 0x0400, 0x04FF),
        Range("ارمنی", 0x0530, 0x058F),

        // --- یونیکدهای فرعی همین خط‌ها ---
        Range("لاتین گسترش‌یافته A", 0x0100, 0x017F),
        Range("لاتین گسترش‌یافته B", 0x0180, 0x024F),
        Range("لاتین گسترش‌یافته اضافی", 0x1E00, 0x1EFF),
        Range("یونانی گسترش‌یافته", 0x1F00, 0x1FFF),
        Range("سیریلیک مکمل", 0x0500, 0x052F),

        // --- عربی/فارسی و سایر خط‌ها ---
        Range("عربی / فارسی", 0x0600, 0x06FF),
        Range("عربی مکمل", 0x0750, 0x077F),
        Range("عربی گسترش‌یافته A", 0x08A0, 0x08FF),
        Range("فرم‌های عرضه عربی A", 0xFB50, 0xFDFF),
        Range("فرم‌های عرضه عربی B", 0xFE70, 0xFEFF),
        Range("سریانی", 0x0700, 0x074F),
        Range("عبری", 0x0590, 0x05FF),
        Range("گرجی", 0x10A0, 0x10FF),
        Range("نشانه‌های عمومی", 0x2000, 0x206F),
        Range("نمادهای ارز", 0x20A0, 0x20CF),
        Range("فلش‌ها و نمادهای ریاضی", 0x2190, 0x22FF)
    )

    /** ورودی: تمام کدهای یونیکد کشف‌شده در فونت. خروجی: خط‌های غیرخالی، دسته‌بندی و مرتب‌شده. */
    fun buildScripts(codePoints: Set<Int>): List<ScriptBlock> {
        // کاراکترهای کنترلی/غیرقابل‌تایپ حذف می‌شوند
        val filtered = codePoints.filter { cp -> cp >= 0x20 && cp !in 0x7F..0x9F }.toSortedSet()

        val used = mutableSetOf<Int>()
        val blocks = mutableListOf<ScriptBlock>()

        for (range in KNOWN_RANGES) {
            val inRange = filtered.filter { it in range.start..range.end }
            if (inRange.isNotEmpty()) {
                blocks.add(ScriptBlock(range.name, inRange))
                used.addAll(inRange)
            }
        }

        // هر کاراکتری که در هیچ‌کدام از بازه‌های شناخته‌شده‌ی بالا نبود، اینجا جمع می‌شود
        // (همین‌طور هم تضمین می‌کند که واقعاً «همه‌ی» کاراکترهای فونت جایی نمایش داده شوند)
        val leftover = filtered.filter { it !in used }
        if (leftover.isNotEmpty()) {
            blocks.add(ScriptBlock("سایر کاراکترها", leftover))
        }

        return blocks
    }
}
