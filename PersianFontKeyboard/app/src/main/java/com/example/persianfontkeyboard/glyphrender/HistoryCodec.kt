package com.example.persianfontkeyboard.glyphrender

/**
 * قالب ذخیرهٔ تاریخچهٔ مقایسه (خالص، بدون اندروید). هر ثبت یک سطر است:
 * زمان,نوع,الف,ب,پ  با درصد ۰..۱۰۰۰ (عدد صحیح) و ‎-1‎ برای «نبود».
 *  • نوع «scan» (مقایسهٔ اسکن): الف = اسکن↔رندر، ب = اسکن↔دست‌خط، پ = رندر↔دست‌خط
 *  • نوع «practice» (تمرین): الف = شباهت تمرین با رندر خودکار
 */
object HistoryCodec {

    class Entry(val ts: Long, val kind: String, val a: Float?, val b: Float?, val c: Float?)

    const val MAX_PER_WORD = 30

    private fun enc(f: Float?): String = if (f == null) "-1" else Math.round(f.coerceIn(0f, 1f) * 1000f).toString()
    private fun dec(s: String): Float? = s.toIntOrNull()?.takeIf { it >= 0 }?.let { it / 1000f }

    fun encode(e: Entry): String = "${e.ts},${e.kind},${enc(e.a)},${enc(e.b)},${enc(e.c)}"

    fun decode(line: String): Entry? {
        val p = line.trim().split(',')
        if (p.size != 5) return null
        val ts = p[0].toLongOrNull() ?: return null
        if (p[1] != "scan" && p[1] != "practice") return null
        return Entry(ts, p[1], dec(p[2]), dec(p[3]), dec(p[4]))
    }

    fun encodeAll(list: List<Entry>): String = list.joinToString("\n") { encode(it) }

    fun decodeAll(s: String?): List<Entry> =
        if (s.isNullOrBlank()) emptyList() else s.lines().mapNotNull { decode(it) }

    /** افزودن یک ثبت: ثبت تکراری (همان نوع و همان درصدها در ۱۰ دقیقه) نادیده گرفته می‌شود؛ فقط [MAX_PER_WORD] تای آخر می‌ماند. */
    fun append(list: List<Entry>, e: Entry): List<Entry> {
        val last = list.lastOrNull()
        if (last != null && last.kind == e.kind && e.ts - last.ts < 10 * 60_000L &&
            enc(last.a) == enc(e.a) && enc(last.b) == enc(e.b) && enc(last.c) == enc(e.c)
        ) return list
        val out = list + e
        return if (out.size > MAX_PER_WORD) out.subList(out.size - MAX_PER_WORD, out.size) else out
    }

    class Summary(val count: Int, val avg: Float, val best: Float, val trend: Float?)

    /**
     * خلاصهٔ یک سری درصد: میانگین، بهترین و روند (میانگین نیمهٔ دوم − میانگین نیمهٔ اول؛ مثبت = رو به بهبود).
     * روند فقط با دست‌کم ۴ نمونه حساب می‌شود.
     */
    fun summarize(values: List<Float>): Summary? {
        if (values.isEmpty()) return null
        val half = values.size / 2
        val trend = if (values.size >= 4) values.subList(values.size - half, values.size).average().toFloat() - values.subList(0, half).average().toFloat() else null
        return Summary(values.size, values.average().toFloat(), values.max(), trend)
    }
}
