package com.example.persianfontkeyboard.wordgame.learn

/**
 * تشخیص «کلیدهای دبیره ایرانی» (حرف‌های بزرگ لاتین مثل Z ، P ، G ، K ، A ، I ، U ، V ، E و ^) میان متن توضیح‌ها و نکته‌ها.
 *
 * فونت پیش‌فرض اپلیکیشن این کلیدها را به شکل دبیره ایرانی می‌کشد؛ پس هر جای توضیح که چنین کلیدی آمده باید با فونت اپلیکیشن
 * نشان داده شود (نه با فونت گوشی). این شیء فقط متن را به تکه‌هایی می‌شکند و هیچ وابستگی به اندروید ندارد (قابل آزمون است).
 *
 * قاعده‌ها:
 *  - فقط متن‌های فارسی/عربی بررسی می‌شوند؛ رشته‌های انگلیسی (رابط انگلیسی) هرگز دست نمی‌خورند.
 *  - یک «واژهٔ لاتین» (دنباله‌ای از A-Z ، a-z و ^) وقتی کلید است که دست‌کم یک حرف بزرگ یا ^ داشته باشد،
 *    مگر اینکه نام یک قالب/برنامه باشد (PDF ، Word ، Excel ، CSV ، JSON ، SQLite ، QR …).
 *  - اگر چند واژهٔ لاتین فقط با یک فاصله پشت‌هم بیایند و یکی‌شان کلید باشد (مثل «gaz P gUl»)، کل دنباله یک تکه می‌شود
 *    تا میان یک نمونه دو فونت دیده نشود.
 *  - حرف‌های کوچکِ آوانگاری (مثل g ، k ، c ، ɟ ، ā) که حرف بزرگ ندارند دست‌نخورده می‌مانند.
 */
object KeyText {

    /** یک تکه از متن؛ [key] = با فونت اپلیکیشن کشیده شود. */
    data class Seg(val text: String, val key: Boolean)

    /** نام قالب‌ها و برنامه‌هایی که با حرف بزرگ نوشته می‌شوند و کلید دبیره نیستند. */
    private val notKeys: Set<String> = setOf(
        "pdf", "word", "excel", "csv", "json", "sqlite", "sql", "qr", "xlsx", "docx", "html", "ai", "ok",
        "android", "google", "github", "firebase", "wifi", "gps", "usb", "tts", "stt", "api", "url", "app"
    )

    private val token = Regex("[A-Za-z^]+")

    fun isArabicScript(s: CharSequence): Boolean = s.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\uFB50'..'\uFDFF' || it in '\uFE70'..'\uFEFF' }

    private fun isKeyToken(t: String): Boolean {
        if (t.lowercase() in notKeys) return false
        return t.any { it in 'A'..'Z' || it == '^' }
    }

    /** متن را به تکه‌های «کلید» و «غیرکلید» می‌شکند؛ پیوستن متن همهٔ تکه‌ها دقیقاً همان رشتهٔ ورودی است. */
    fun split(text: String): List<Seg> {
        if (text.isEmpty()) return emptyList()
        if (!isArabicScript(text)) return listOf(Seg(text, false))
        val toks = token.findAll(text).toList()
        if (toks.isEmpty()) return listOf(Seg(text, false))

        // دنباله‌های واژه‌های لاتینی که فقط با یک فاصله از هم جدا شده‌اند
        val runs = ArrayList<IntRange>()          // بازهٔ اندیس نشانه‌ها (روی toks)
        var s = 0
        for (i in 1..toks.size) {
            val joined = i < toks.size &&
                text.substring(toks[i - 1].range.last + 1, toks[i].range.first) == " "
            if (!joined) { runs.add(s until i); s = i }
        }

        val out = ArrayList<Seg>()
        var pos = 0
        for (run in runs) {
            val keyRun = run.any { isKeyToken(toks[it].value) }
            if (!keyRun) continue
            val from = toks[run.first].range.first
            val to = toks[run.last].range.last + 1
            if (from > pos) out.add(Seg(text.substring(pos, from), false))
            out.add(Seg(text.substring(from, to), true))
            pos = to
        }
        if (pos < text.length) out.add(Seg(text.substring(pos), false))
        return out
    }

    /** آیا در این متن دست‌کم یک کلید دبیره هست؟ */
    fun hasKeys(text: String): Boolean = split(text).any { it.key }
}
