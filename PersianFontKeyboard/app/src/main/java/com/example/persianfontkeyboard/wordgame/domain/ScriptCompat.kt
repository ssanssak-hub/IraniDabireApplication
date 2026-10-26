package com.example.persianfontkeyboard.wordgame.domain

/**
 * سازگاری واژه با «خط انتخابی». هیچ جدول ثابتی از خط‌ها ندارد؛ نمایهٔ (profile) هر خط
 * از خودِ واژه‌های همان خط در دیکشنری آماری ساخته می‌شود:
 *   بلوک‌های یونیکدی که دست‌کم [MIN_SHARE_PERCENT] درصد حرف‌های آن خط را می‌سازند «پذیرفته» هستند.
 * واژه‌ای که حرفی از بلوک پذیرفته‌نشده داشته باشد (مثلاً آوانوشت لاتین لای واژه‌های پهلوی) نمایش داده نمی‌شود.
 * پس با افزودن زبان/خط تازه به داده، بدون تغییر کد درست کار می‌کند.
 *
 * اگر واژه‌های کمی داریم (کمتر از [MIN_WORDS_FOR_PROFILE]) آمار قابل‌اعتماد نیست و فقط شرط «حرف بودن» بررسی می‌شود.
 */
object ScriptCompat {

    const val MIN_SHARE_PERCENT = 3
    const val MIN_WORDS_FOR_PROFILE = 4

    class Profile internal constructor(private val accepted: Set<String>?) {
        /** نام بلوک‌های پذیرفته؛ null یعنی آمار کافی نبود و همه‌چیز (که حرف است) پذیرفته می‌شود. */
        val acceptedBlocks: Set<String>? get() = accepted

        fun accepts(units: List<String>): Boolean {
            if (units.isEmpty()) return false
            for (u in units) {
                val cp = GameText.baseCodePoint(u)
                if (!GameText.isLetterLike(cp)) return false
                if (accepted != null && blockOf(cp) !in accepted) return false
            }
            return true
        }
    }

    /** نام بلوک/خط یونیکدی یک نویسه؛ ناحیهٔ کاربر-خصوصی «PUA» نام می‌گیرد. */
    fun blockOf(cp: Int): String {
        if (Character.getType(cp) == Character.PRIVATE_USE.toInt()) return "PUA"
        return try {
            Character.UnicodeScript.of(cp).name
        } catch (e: IllegalArgumentException) {
            "UNKNOWN"
        }
    }

    /** نمایهٔ یک خط را از واژه‌هایش (به‌صورت فهرست حرف‌ها) می‌سازد. */
    fun profile(words: List<List<String>>): Profile {
        val letterWords = words.filter { w ->
            w.isNotEmpty() && w.all { GameText.isLetterLike(GameText.baseCodePoint(it)) }
        }
        if (letterWords.size < MIN_WORDS_FOR_PROFILE) return Profile(null)
        val counts = HashMap<String, Int>()
        var total = 0
        for (w in letterWords) for (u in w) {
            val b = blockOf(GameText.baseCodePoint(u))
            counts[b] = (counts[b] ?: 0) + 1
            total++
        }
        if (total == 0) return Profile(null)
        val accepted = counts.filterValues { it * 100 >= total * MIN_SHARE_PERCENT }.keys
        return if (accepted.isEmpty()) Profile(null) else Profile(HashSet(accepted))
    }

    /**
     * جهت نوشتن: ۱) جهت خودِ خط اگر برنامه می‌شناسد (از بیرون داده می‌شود)، ۲) جهت زبان،
     * ۳) جهت‌مندی یونیکدیِ حرف‌ها (اکثریت).
     */
    fun inferRtl(knownByScript: Boolean?, knownByLanguage: Boolean?, sample: List<List<String>>): Boolean {
        if (knownByScript != null) return knownByScript
        if (knownByLanguage != null) return knownByLanguage
        var rtl = 0
        var ltr = 0
        for (w in sample.take(200)) for (u in w) {
            when (Character.getDirectionality(GameText.baseCodePoint(u))) {
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC -> rtl++
                Character.DIRECTIONALITY_LEFT_TO_RIGHT -> ltr++
                else -> Unit
            }
        }
        return rtl > ltr
    }
}
