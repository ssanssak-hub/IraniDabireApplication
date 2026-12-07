package com.example.persianfontkeyboard

/**
 * منطق خالصِ «صدا برای GIF/WebP/APNG»: این فرمت‌ها صدا ندارند، پس چهار راه هست.
 * ۰ = MP4 صدادار، ۱ = همان فرمت بی‌صدا، ۲ = همان فرمت + فایل صدای جدا، ۳ = MP4 بی‌صدا + فایل صدای جدا.
 * طراحی آزاد، ویرایشگر اصلی و آزمون‌ها همه از همین‌جا می‌خوانند تا رفتارشان یکی بماند.
 */
object AnimSoundPlan {

    /** نتیجهٔ یک انتخاب: آیا خروجی MP4 شود، بی‌صدا باشد، و آیا فایل صدای جدا هم ساخته شود. */
    data class Plan(val toMp4: Boolean, val silent: Boolean, val alsoSoundFile: Boolean)

    const val ASK_EVERY_TIME = -1

    /** انتخابِ یادآوری‌شده معتبر است؟ (۰ تا ۳؛ ‎-۱ یعنی هر بار بپرس). */
    fun isRemembered(saved: Int): Boolean = saved in 0..3

    /** MP4 و استیکر متحرک خودشان پرسش ندارند؛ بقیه فقط اگر طراحی/متن صدا داشته باشد می‌پرسند. */
    fun needsAsk(silentOnlyFormat: Boolean, hasSound: Boolean): Boolean = !silentOnlyFormat && hasSound

    fun plan(choice: Int): Plan = when (choice) {
        0 -> Plan(toMp4 = true, silent = false, alsoSoundFile = false)
        1 -> Plan(toMp4 = false, silent = false, alsoSoundFile = false)
        2 -> Plan(toMp4 = false, silent = false, alsoSoundFile = true)
        else -> Plan(toMp4 = true, silent = true, alsoSoundFile = true)
    }
}
