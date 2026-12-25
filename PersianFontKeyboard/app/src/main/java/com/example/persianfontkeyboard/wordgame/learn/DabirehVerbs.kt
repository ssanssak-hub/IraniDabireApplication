package com.example.persianfontkeyboard.wordgame.learn

/** صرف فعل‌های پرکاربرد: ریشه + پیشوند می/ب/ن + شناسه، با کلید اعراب‌دار. */
object DabirehVerbs {
    // ریشهٔ گذشته، کلیدش، ریشهٔ حال، کلیدش
    private val verbs = listOf(
        "رفت rAft رو rAV", "آمد amAd آ a", "کرد KArd کن kUn", "گفت gUft گو gu", "دید did بین bin",
        "خورد xUrd خور xUr", "برد bUrd بر bAr", "زد zAd زن zAn", "داد dad ده dIh", "داشت daot دار dar",
        "خواست xast خواه xah", "دانست danAst دان dan", "نوشت nIVIot نویس nIVis", "شد oUd شو oAV",
        "خواند xand خوان xan", "آورد avArd آور avAr", "گرفت gIrIft گیر Gir", "شنید oInid شنو oInAV",
        "نشست nIoAst نشین nIoin", "بست bAst بند bAnd"
    )

    val forms: Map<String, String> by lazy {
        val out = HashMap<String, String>()
        for (line in verbs) {
            val (past, pastKey, now, nowKey) = line.split(' ')
            add(out, past, pastKey, listOf("" to "", "م" to "Am", "ی" to "i", "یم" to "im", "ید" to "id", "ند" to "And"),
                listOf("" to "", "می" to "mi", "ن" to "nA", "نمی" to "nImi"))
            val vowel = now == "گو" || now == "آ"
            val ends = listOf("م" to "Am", "ی" to "i", "د" to "Ad", "یم" to "im", "ید" to "id", "ند" to "And")
                .map { (p, k) -> if (vowel) "ی$p" to "y$k" else p to k }
            // ریشهٔ حال بدون پیشوند ساخته نمی‌شود (بر، ده، زن، دار معنی دیگر دارند)
            add(out, now, nowKey, ends, listOf("می" to "mi", "ب" to "bI", "ن" to "nA", "نمی" to "nImi"))
            add(out, now, nowKey, listOf("" to ""), listOf("ب" to "bI", "ن" to "nA"))
        }
        out["برو"] = "bUrU"; out["بگو"] = "bUgu"; out["بخور"] = "bUxUr"
        out
    }

    private fun add(out: HashMap<String, String>, stem: String, key: String,
                    ends: List<Pair<String, String>>, starts: List<Pair<String, String>>) {
        for ((p, pk) in starts) for ((e, ek) in ends) {
            // آ پس از ب/ن: بیا، نیامد
            val glide = stem.startsWith("آ") && (p == "ب" || p == "ن")
            val word = p + (if (glide) "یا" + stem.drop(1) else stem) + e
            out.putIfAbsent(word, pk + (if (glide) "y" else "") + key + ek)
        }
    }
}
