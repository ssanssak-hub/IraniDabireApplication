package com.example.persianfontkeyboard.dictionary

/** دو تالار عمومی برنامه (و «ذخیره‌شده‌ها» برای پیام زمان‌بندی‌شده). */
enum class TalarHall(val key: String) {
    ONLINE("online"),
    OFFLINE("offline"),
    SAVED("saved");

    companion object {
        fun fromKey(k: String?): TalarHall? = values().firstOrNull { it.key == k }
    }
}

/**
 * آیا صفحهٔ هر تالار همین الان جلوی چشم کاربر است؟ (وقتی باز است، اعلان نمی‌دهیم؛ مثل تلگرام.)
 * مقدار را خود صفحه‌ها در onStart/onStop می‌گذارند.
 */
object TalarScreen {
    @Volatile var onlineVisible = false
    @Volatile var offlineVisible = false

    fun visible(hall: TalarHall): Boolean = if (hall == TalarHall.ONLINE) onlineVisible else offlineVisible
}

/**
 * منطق خالص (بدون اندروید) تصمیم‌گیری برای اعلان تالارها؛ جدا شده تا آزمون واحد شود.
 *
 *  • صدادار (muted = false): هر پیام تازهٔ دیگران اعلان می‌دهد.
 *  • بی‌صدا (muted = true): فقط وقتی کسی به پیام خودِ کاربر جواب داده اعلان می‌دهد.
 *  • پیام خودم یا وقتی صفحهٔ همان تالار باز است، هرگز اعلان نمی‌دهد.
 */
object TalarNotifyPolicy {

    /** پیام‌های قدیمی‌تر از این (مثلاً همگام‌سازی تاریخچه یا پیام‌های از دست‌رفته) اعلان نمی‌دهند. */
    const val FRESH_MS = 5 * 60 * 1000L

    fun shouldNotify(muted: Boolean, fromMe: Boolean, hallVisible: Boolean, repliesToMe: Boolean): Boolean {
        if (fromMe || hallVisible) return false
        return !muted || repliesToMe
    }

    fun isFresh(messageAt: Long, now: Long): Boolean = messageAt <= 0L || now - messageAt <= FRESH_MS

    /** نویسه‌های نامرئیِ «برچسب» (U+E0000..U+E007F) که ایموجی/استیکر سفارشی را در متن حمل می‌کنند، از اعلان کنار می‌روند. */
    fun plain(text: String): String {
        val sb = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            i += Character.charCount(cp)
            if (cp in 0xE0000..0xE007F) continue
            sb.appendCodePoint(cp)
        }
        return sb.toString().replace('\n', ' ').replace(Regex(" {2,}"), " ").trim()
    }

    fun preview(text: String, max: Int = 160): String {
        val p = plain(text)
        if (p.codePointCount(0, p.length) <= max) return p
        return p.substring(0, p.offsetByCodePoints(0, max)) + "…"
    }

    /**
     * آیا این پیامِ آنلاین پاسخ به پیام من است؟
     * [replyToSenderId] از خودِ پیام می‌آید (پیام‌های تازه)؛ برای پیام‌های قدیمی از روی پیام‌های شناخته‌شده [knownSenders] پیدا می‌شود.
     */
    fun onlineRepliesToMe(
        myUid: String,
        replyToSenderId: String?,
        replyToId: String?,
        knownSenders: Map<String, String>,
        isAiAnswerToMe: Boolean
    ): Boolean {
        if (myUid.isEmpty()) return false
        if (isAiAnswerToMe) return true
        if (!replyToSenderId.isNullOrEmpty()) return replyToSenderId == myUid
        if (replyToId.isNullOrEmpty()) return false
        return knownSenders[replyToId] == myUid
    }
}

/**
 * ترجیح کاربر برای «بی‌صدا / صدادار» هر تالار (جدا برای هر تالار) و اینکه کاربر تالار آنلاین را باز کرده
 * (فقط در این صورت سرویس پس‌زمینه به پیام‌های آنلاین گوش می‌دهد).
 */
object TalarNotifyPrefs {
    private const val PREFS = "talar_notify"

    private fun p(c: android.content.Context) =
        c.applicationContext.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    fun isMuted(c: android.content.Context, hall: TalarHall): Boolean = p(c).getBoolean("muted_${hall.key}", false)

    fun setMuted(c: android.content.Context, hall: TalarHall, muted: Boolean) {
        p(c).edit().putBoolean("muted_${hall.key}", muted).apply()
    }

    fun onlineActive(c: android.content.Context): Boolean = p(c).getBoolean("online_active", false)

    fun setOnlineActive(c: android.content.Context, v: Boolean) {
        p(c).edit().putBoolean("online_active", v).apply()
    }

    fun askedPermission(c: android.content.Context): Boolean = p(c).getBoolean("asked_post_notifications", false)

    fun setAskedPermission(c: android.content.Context) {
        p(c).edit().putBoolean("asked_post_notifications", true).apply()
    }
}
