package com.example.persianfontkeyboard.assistant

/** ابزارهای بدون اندرویدِ گفت‌وگو: جستجو، متن کامل و دستورهای تغییر پاسخ. */
object ChatTools {
    class Match(val turn: Int, val snippet: String)

    /** عنوان دکمه و دستوری که برای آخرین پاسخ به مدل داده می‌شود. */
    val REWRITES = listOf(
        "کوتاه‌تر" to "پاسخ قبلی‌ات را کوتاه‌تر کن و فقط نکته‌های اصلی را نگه دار.",
        "ساده‌تر" to "پاسخ قبلی‌ات را با زبان ساده و با یک مثال توضیح بده.",
        "مفصل‌تر" to "پاسخ قبلی‌ات را با جزئیات بیشتر و مثال کامل کن.",
        "به صورت فهرست" to "پاسخ قبلی‌ات را به صورت فهرست مرتب بازنویسی کن.",
        "به صورت جدول" to "پاسخ قبلی‌ات را تا جایی که می‌شود در یک جدول مرتب کن.",
        "به انگلیسی" to "پاسخ قبلی‌ات را به انگلیسی ترجمه کن.",
    )

    /** ي/ك عربی، اعراب و نیم‌فاصله نباید جستجو را خراب کنند. */
    fun fold(s: String): String = s.lowercase()
        .replace('ي', 'ی').replace('ك', 'ک')
        .replace(Regex("[\\u064B-\\u0652\\u0640]"), "")
        .replace('\u200C', ' ')

    /** هر نوبت حداکثر یک نتیجه دارد. [turns]: (پرسش، پاسخِ بدون نشانه‌گذاری). */
    fun search(turns: List<Pair<String, String>>, query: String): List<Match> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        return turns.mapIndexedNotNull { i, (question, answer) ->
            listOf(question, answer).firstNotNullOfOrNull { text ->
                val folded = fold(text)
                val at = folded.indexOf(q)
                if (at < 0) null
                else Match(i, "…" + folded.substring(maxOf(0, at - 20), minOf(folded.length, at + q.length + 30)).replace('\n', ' ') + "…")
            }
        }
    }

    fun transcript(title: String, turns: List<Pair<String, String>>): String =
        "$title\n\n" + turns.joinToString("\n\n————\n\n") { "🧑 ${it.first}\n\n🤖 ${it.second}" }
}
