package com.example.persianfontkeyboard.assistant

/** پیشنهاد مدل از روی مشخصات گوشی (بدون اندروید). رم گزارش‌شده همیشه کمی کمتر از رم اسمی است. */
object DeviceAdvisor {
    class Specs(val name: String, val android: String, val chip: String, val cores: Int,
                val totalRam: Long, val freeRam: Long, val freeSpace: Long, val is64: Boolean)

    fun gb(bytes: Long) = String.format(java.util.Locale.US, "%.1f", bytes / 1_000_000_000.0)

    /** null یعنی این مدل روی گوشی اجرا می‌شود؛ وگرنه دلیل. */
    fun blocker(s: Specs, m: ModelChoice): String? = when {
        !s.is64 -> "گوشی ۳۲ بیتی است"
        // وزن‌ها با mmap خوانده می‌شوند؛ مدلِ بزرگ‌تر از ۷۰٪ رم حتی در حالت فشرده هم جا نمی‌شود
        m.bytes > s.totalRam / 10 * 7 -> "رم کافی نیست"
        else -> null
    }

    /** اجرا می‌شود ولی رم کمتر از حد راحت است: مدیر منابع حافظهٔ گفت‌وگو را کوچک می‌کند. */
    fun compact(s: Specs, m: ModelChoice) = s.totalRam < m.minRam

    /** بزرگ‌ترین مدلی که هم رم و هم فضای خالی‌اش هست؛ مدل نصب‌شده فضا نمی‌خواهد. */
    fun recommend(s: Specs, models: List<ModelChoice>, installed: Set<String> = emptySet()): ModelChoice? {
        // گوشی با هستهٔ کم مدل سنگین را بسیار کند اجرا می‌کند
        val fit = models.filter { blocker(s, it) == null && !compact(s, it) && (it.id in installed || s.freeSpace > it.bytes + SPARE) }
        return fit.lastOrNull { it.tier != HEAVY_TIER || s.cores >= 8 } ?: fit.firstOrNull()
    }

    const val SPARE = 200_000_000L
    const val HEAVY_TIER = "سنگین"

    fun summary(s: Specs) = "📱 ${s.name}\nاندروید ${s.android} • پردازنده: ${s.chip} (${s.cores} هسته)\n" +
        "رم: ${gb(s.totalRam)} گیگ (آزاد ${gb(s.freeRam)}) • فضای خالی: ${gb(s.freeSpace)} گیگ" +
        if (s.is64) "" else "\n⚠️ گوشی ۳۲ بیتی است و مدل را اجرا نمی‌کند"
}
