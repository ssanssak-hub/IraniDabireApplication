package com.example.persianfontkeyboard

/**
 * یک گروه از Unicodeهایی که واقعاً در فونت وجود دارند.
 */
data class ScriptBlock(
    val name: String,
    val codePoints: List<Int>,
    /** توضیح کوتاهی که در کیبورد زیر نام خط نشان داده می‌شود (می‌تواند خالی باشد). */
    val note: String = ""
)

object UnicodeScripts {

    private data class Range(
        val name: String,
        val start: Int,
        val end: Int,
        val note: String = "",
        // بخش‌های دوم و سوم یک خط که در بلوک‌های دیگری از یونی‌کد ساخته شده‌اند؛
        // با بخش اول یکپارچه نشان داده می‌شوند.
        val extraRanges: List<IntRange> = emptyList(),
        // بازه‌هایی که مختص همین گروه‌اند و هیچ گروه دیگری نمی‌تواند بردارد.
        // مستقل از وجود/نبود بخش اصلی برداشته می‌شوند.
        val exclusiveRanges: List<IntRange> = emptyList()
    )

    private val KNOWN_RANGES = listOf(

        Range("کنترل‌ها و قالب‌بندی", 0x0000, 0x001F),
        Range("دبیره ایرانی پایه", 0x0020, 0x007F),
        Range("کنترل‌های C1", 0x0080, 0x009F),
        Range("لاتین / Latin", 0x1D400, 0x1D7FF),
        Range(
            "عربی / فارسی",
            0x0600, 0x06FF,
            extraRanges = listOf(0x0750..0x077F, 0x08A0..0x08FF),
        ),
        Range(
            "IPA+لاتین‌مکمل۱",
            0x0250, 0x02AF,
            extraRanges = listOf(
                0x00A0..0x00FF,
                0x1D00..0x1DBF
            )
        ),

        Range("نشانه‌ها", 0x02B0, 0x02FF,
              extraRanges = listOf(
                  0x20D0..0x20FF,
                  0x0300..0x036F,
                  0xA700..0xA71F
              )
        ),
        // ✅ لاتین گسترش‌یافته A + B + C + D + E (ادغام شد)
        Range(
            "لاتین گسترش‌یافته A-E",
            0x0100, 0x017F,
            extraRanges = listOf(
                0x0180..0x024F,
                0x2C60..0x2C7F,
                0xA720..0xA7FF,
                0xAB30..0xAB6F
            )
        ),
        // ادغام عربی و عربی مکمل برای نمایش در یک کیبورد واحد

        Range(
            "دبیره ایرانی ادامه ۱",
            0x0370, 0x03FF,
            extraRanges = listOf(
                0x2000..0x200A,
                0xA7C0..0xA7C9,
                0x10780..0x107BF,
                0x1C80..0x1C8F
            )
        ),
        Range("دبیره ایرانی ادامه ۲", 0x0400, 0x04FF),
        Range("دبیره ایرانی ادامه ۳", 0x0500, 0x052F),
        Range("دبیره ایرانی ادامه ۴", 0x0530, 0x058F),
        Range("ایرانی ادامه ۵", 0x1F00, 0x1FFF,
             extraRanges = listOf(0x1E00..0x1EFF)
        ),
        Range("دبیره ایرانی «سینک دیجیتالی هفت‌قطعه‌ای»", 0x2D00, 0x2D2F),

        Range(
            "پاراگراف+علائم عمومی+ارز",
            0x2E00, 0x2E7F,
            extraRanges = listOf(
                0x2000..0x206F,
                0x2070..0x209F,
                0x20A0..0x20CF,
                0x1DC0..0x1DFF,
                0xFE20..0xFE2F
            )
        ),

        Range("تزئینات نمادین", 0x1F650, 0x1F67F),

        Range("حروف‌مانند و شکل‌های عددی", 0x2100, 0x218F),
        // ✅ فلش‌ها + فنی و متفرقه + عملگرهای ریاضی + نمادها (ادغام شد)
        // ترتیب نمایش: فلش‌ها → فنی و متفرقه → عملگرهای ریاضی → نمادها
        Range(
            "فلش،متفرقه و ریاضی",
            0x2190, 0x21FF,
            extraRanges = listOf(
                0x2300..0x23FF,
                0x2200..0x22FF,
                0x2600..0x27BF
            )
        ),

        // ✅ خط پارسی باستان (خط میخی هخامنشی) با ادغام یکپارچه
        // ۱۵ نویسهٔ میخی که در Latin Extended Additional (0x1E00..0x1EFF) قرار دارند
        // به صورت exclusive اعلام می‌شوند تا گروه «ایرانی ادامه ۵» (که زودتر پردازش
        // می‌شود و کل 0x1E00..0x1EFF را به عنوان extraRanges دارد) نتواند آن‌ها را
        // بردارد. بقیهٔ ۲۴۱ نویسهٔ همان بلوک همچنان به «ایرانی ادامه ۵» می‌روند.
        Range(
            "پارسی باستان (خط میخی هخامنشی)",
            0x103A0, 0x103DF,
            exclusiveRanges = listOf(
                0x1E80..0x1E85,   // Ẁ ẁ Ẃ ẃ Ẅ ẅ
                0x1EF2..0x1EF3,   // Ỳ ỳ
                0x1EA0..0x1EA6    // Ạ ạ Ả ả Ấ ấ Ầ
            ),
            extraRanges = listOf(
                0x1C90..0x1CBF    // Georgian Extended
            )
        ),
        Range("پهلوی کتابی دستورمند", 0x0590, 0x05FF),
        // --- دبیره‌های باستانی و میانه‌ی ایرانی ---
        Range(
            "پهلوی کتابی بی دستور",
            BookPahlavi.MAIN_RANGE.first, BookPahlavi.MAIN_RANGE.last,
            note = BookPahlavi.NOTE,
            extraRanges = listOf(
                BookPahlavi.PRIVATE_RANGE,
                BookPahlavi.ARABIC_RANGE, 0x0870..0x089F
            )
        ),
        // مانوی بدون دستور A و سپس مانوی
        Range("مانوی", 0x10AC0, 0x10AFF),

        Range("پهلوی زبوری", 0x10B80, 0x10BAF),
        Range("پارتی سنگ‌نبشته‌ای", 0x10B40, 0x10B5F),
        Range("پهلوی سنگ‌نبشته‌ای", 0x10B60, 0x10B7F),
        Range("سغدی باستان", 0x10F00, 0x10F2F),
        Range("سغدی", 0x10F30, 0x10F6F),
        Range("خوارزمی", 0x10FB0, 0x10FDF),
        Range("خوارزمی دستورمند", 0x10C80, 0x10CFF),
        // ✅ خط اوستایی با ادغام یکپارچه
        Range(
            "اوستایی",
            0x10B00, 0x10B3F,
            extraRanges = listOf(
                0xFBC4..0xFBC9,
                0xFBCA..0xFBCF,
                0xFBD0..0xFBD2,
                0xFD90..0xFD91,
                // FD90..FD91 عمداً اینجا نیست: داخل بخش سه پهلوی کتابی (FC92..FDAB) است
                // و آن گروه زودتر پردازش می‌شود، پس این بازه همیشه بی‌اثر بود.
                0xFDC8..0xFDC9,
                0xFDCA..0xFDCE
            )
        ),
        Range("الیمایی", 0x10FE0, 0x10FFF),
        // عیلامی خطی (نگاشت شده روی بلوک‌های Deseret)
        Range(
            "عیلامی خطی",
            0x10400, 0x1044F // Deseret
        ),
        Range("آرامی (امپراتوری)", 0x10840, 0x1085F),
        Range("سریانی", 0x0700, 0x074F),
        Range("دِواناگری", 0x0900, 0x097F),
        Range("بنگالی", 0x0980, 0x09FF),
        Range("گورموخی", 0x0A00, 0x0A7F),
        Range("گجراتی", 0x0A80, 0x0AFF),
        Range("تامیلی", 0x0B80, 0x0BFF),
        Range("تلوگو", 0x0C00, 0x0C7F),
        Range("کانادا", 0x0C80, 0x0CFF),
        Range("مالایالام", 0x0D00, 0x0D7F),
        Range("سینهالی", 0x0D80, 0x0DFF),
        Range("تایلندی", 0x0E00, 0x0E7F),
        Range("تبتی", 0x0F00, 0x0FFF),
        Range("میانماری", 0x1000, 0x109F),
        Range("گرجی", 0x10A0, 0x10FF),
        Range("اوگام", 0x1680, 0x169C),
        Range("گلاگولیتی", 0x2C00, 0x2C5F),
        Range("اوگاریتی", 0x10380, 0x1039F),
        Range("خط میخی", 0x12000, 0x12399),
        Range("اعداد و نشانه‌های میخی", 0x12400, 0x12474),
        Range(
            "هیروگلیف مصری",
            0x13000, 0x1342F,
            extraRanges = listOf(0x13430..0x13438)
        ),
        Range("مکمل باموم", 0x16800, 0x16A38),
        Range("ترکیبی نشانه‌ها مکمل", 0x1AB0, 0x1AFF),

        //Range("ودایی", 0x1CD0, 0x1CFF),

        // ✅ پاراگراف + علائم عمومی + نشانه‌های عمومی مکمل + نمادهای ارز (ادغام شد)
        // ترتیب نمایش: پراگراف → علائم عمومی → نشانه‌های عمومی مکمل → ارز

        Range("جعبه و شکل‌های هندسی", 0x2500, 0x25FF),
        Range("حروف چینی", 0x3400, 0x4DBF),
        Range("حروف چینی توسعه A", 0x4E00, 0x9FFF),
        Range("هیرگانا", 0x3040, 0x309F),
        Range("کاتاکانا", 0x30A0, 0x30FF),
        Range("کره‌ای", 0xAC00, 0xD7AF),
        //Range("کاراکترهای خصوصی BMP", 0xE000, 0xF8FF),
        Range("فرم‌های عرضه الفبایی", 0xFB00, 0xFB4F),
        Range(" بریل ", 0x2800, 0x28FF),
        Range(" پاسور و کارت بازی", 0x01F0A0, 0x01F0F5),
        // فرم‌های عرضه عربی (FB50..FDFF و FE70..FEFF) نمایش داده نمی‌شوند؛ HIDDEN_RANGES را ببینید.
        // (نکته: بازه‌های مورد نیاز پهلوی کتابی و اوستایی در extraRanges همان خط‌ها تعریف شده‌اند
        // و چون زودتر پردازش می‌شوند، از این حذف تأثیر نمی‌پذیرند.)
        Range("علائم تصویری", 0x1F300, 0x1FAFF),
        Range("حروف چینی توسعه B", 0x20000, 0x2A6DF),
        Range("کاراکترهای خصوصی Plane 15", 0xF0000, 0xFFFFD),
        Range("کاراکترهای خصوصی Plane 16", 0x100000, 0x10FFFD)
    )

    /**
     * نویسه‌هایی که عمداً در هیچ گروهی نشان داده نمی‌شوند (حتی در «سایر Unicode»).
     * فقط نویسه‌هایی را پنهان می‌کند که هیچ گروه شناخته‌شده‌ای (مثل پهلوی کتابی و اوستایی) برنداشته باشد.
     */
    private val HIDDEN_RANGES = listOf(
        0xFB50..0xFDFF,   // فرم‌های عرضه عربی - A
        0xFE70..0xFEFF,   // فرم‌های عرضه عربی - B
        0xFFF9..0xFFFD    // نویسه‌های جایگزین/کنترلی (مثل U+FFFC) که درج‌شان متن را خراب می‌کند
    )

    private fun isHidden(cp: Int): Boolean = HIDDEN_RANGES.any { cp in it }

    /**
     * نگاشت هر code point به نام گروهی که آن را به‌صورت انحصاری در اختیار دارد.
     * از exclusiveRanges همهٔ KNOWN_RANGES ساخته می‌شود.
     */
    private val exclusiveOwner: Map<Int, String> = buildMap {
        for (r in KNOWN_RANGES) {
            for (er in r.exclusiveRanges) {
                for (cp in er) put(cp, r.name)
            }
        }
    }

    /**
     * true اگر cp انحصاراً به گروه دیگری تعلق دارد (نه به blockName).
     * برای گروه صاحبِ بازه، false برمی‌گرداند.
     */
    private fun isReservedForOther(cp: Int, blockName: String): Boolean {
        val owner = exclusiveOwner[cp] ?: return false
        return owner != blockName
    }

    fun buildScripts(
        codePoints: Set<Int>
    ): List<ScriptBlock> {

        val all = codePoints
            .asSequence()
            .filter {
                it in 0x0000..0x10FFFF &&
                        it !in 0xD800..0xDFFF
            }
            .distinct()
            .sorted()
            .toList()

        if (all.isEmpty()) {
            return emptyList()
        }

        val assigned = HashSet<Int>()
        val result = mutableListOf<ScriptBlock>()

        /*
         * هر Unicode فقط یک بار در یک گروه قرار می‌گیرد.
         */
        for (range in KNOWN_RANGES) {

            // بخش اصلی: نویسه‌هایی که در بازه‌ی اصلی هستند و به گروه دیگری
            // به‌صورت انحصاری تعلق ندارند.
            var values = all.filter { cp ->
                cp !in assigned &&
                        cp in range.start..range.end &&
                        !isReservedForOther(cp, range.name)
            }

            // بازه‌های انحصاری همیشه برداشته می‌شوند (حتی اگر بخش اصلی در فونت نباشد).
            // این بازه‌ها با تعریف مختص همین گروه‌اند، پس نیازی به isReservedForOther نیست.
            if (range.exclusiveRanges.isNotEmpty()) {
                values = values + all.filter { cp ->
                    cp !in assigned &&
                            range.exclusiveRanges.any { cp in it }
                }
            }

            // بخش‌های دوم و سوم فقط وقتی اضافه می‌شوند که یا بخش اصلی یا یکی از
            // بازه‌های انحصاری در فونت وجود داشته باشد (یعنی این خط در فونت هست).
            if (values.isNotEmpty()) {
                for (extraRange in range.extraRanges) {
                    values = values + all.filter { cp ->
                        cp !in assigned &&
                                cp in extraRange &&
                                !isReservedForOther(cp, range.name)
                    }
                }
            }

            val finalValues = values.distinct()

            if (finalValues.isNotEmpty()) {

                // ترتیب نمایش هر گروه: بازه‌ی اصلی → exclusiveRanges → extraRanges
                // (برای پارسی باستان: بخش میخی اصلی ← ۱۵ نویسهٔ میخی در Latin Extended
                //  ← گرجی گسترش‌یافته)
                result += ScriptBlock(
                    name = range.name,
                    codePoints = finalValues,
                    note = range.note
                )

                assigned.addAll(finalValues)
            }
        }

        /*
         * بسیار مهم:
         *
         * هر چیزی که در cmap فونت بوده ولی UnicodeScripts
         * برای آن Range شناخته‌شده نداشته، اینجا می‌آید.
         *
         * بنابراین هیچ code point گم نمی‌شود.
         */
        val other = all.filter { it !in assigned && !isHidden(it) }

        if (other.isNotEmpty()) {

            result += ScriptBlock(
                name = "سایر Unicode",
                codePoints = other
            )
        }

        return result
    }

    /**
     * جهت نوشتن خط: از روی قوی‌ترین نویسه‌ی بلوک تشخیص داده می‌شود.
     * نویسه‌های خصوصی پهلوی کتابی در یونیکد چپ‌به‌راست‌اند ولی خط راست‌به‌چپ است.
     */
    fun isRtl(block: ScriptBlock?): Boolean {
        if (block == null) return true

        for (cp in block.codePoints) {
            when (Character.getDirectionality(cp).toInt()) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT.toInt(),
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC.toInt() ->
                    return true

                Character.DIRECTIONALITY_LEFT_TO_RIGHT.toInt() ->
                    return cp in BookPahlavi.PRIVATE_RANGE
            }
        }

        return true
    }
}
