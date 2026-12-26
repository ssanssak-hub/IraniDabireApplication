package com.example.persianfontkeyboard

/**
 * پنهان‌کردن توکن، کلید، رمز و نام کاربری در متنی که کاربر کپی می‌کند (گزارش «بررسی کانال»، گزارش خطا و لاگ).
 * منطق خالص است (بدون اندروید) و با TvrRedactTest آزموده می‌شود.
 *
 * پنهان می‌شود:
 *  • `user:pass@` (و `user@`) پیش از نام میزبان؛
 *  • پارامترهای پرس‌وجو/مسیر که نامشان token، key، sig، pass، pwd، secret، auth، cred، policy، hmac، hdnea، hdntl،
 *    session، user، uid یا login را دارد (مثل `token=`، `X-Amz-Signature=`، `Key-Pair-Id=`، `password=`)؛
 *  • نام کاربری و رمز در مسیرِ سبک Xtream (`/live/USER/PASS/123.m3u8`)؛
 *  • خط‌های Authorization / Cookie و مقدارهای Bearer / Basic.
 * بقیهٔ آدرس (میزبان، نام فایل، پارامترهای بی‌خطر مثل exp) برای عیب‌یابی سالم می‌ماند.
 */
object StreamRedact {
    const val MASK = "***"

    private val userInfo = Regex("(?i)\\b([a-z][a-z0-9+.-]*://)[^/\\s:@]+(?::[^/\\s@]*)?@")
    private val xtreamPath = Regex("(?i)(/(?:live|movie|series|timeshift)/)[^/\\s?#]+/[^/\\s?#]+/")
    private val secretParam = Regex(
        "(?i)([?&;][A-Za-z0-9_.-]*(?:token|key|sig|pass|pwd|secret|auth|cred|policy|hmac|hdnea|hdntl|session|user|uid|login)[A-Za-z0-9_.-]*=)[^&;\\s#\"']*"
    )
    private val authLine = Regex("(?im)^(\\s*(?:authorization|proxy-authorization|cookie|set-cookie|x-api-key|x-auth-token)\\s*[:=]\\s*).+$")
    private val bearer = Regex("(?i)\\b(bearer|basic)\\s+[A-Za-z0-9._~+/=-]{16,}")

    fun redact(text: String): String {
        if (text.isEmpty()) return text
        var s = text
        s = userInfo.replace(s, "\$1$MASK@")
        s = xtreamPath.replace(s, "\$1$MASK/$MASK/")
        s = secretParam.replace(s, "\$1$MASK")
        s = authLine.replace(s, "\$1$MASK")
        s = bearer.replace(s, "\$1 $MASK")
        return s
    }
}
