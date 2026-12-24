package com.example.persianfontkeyboard.assistant

/**
 * مدیر منابع (بدون اندروید): از روی اندازهٔ مدل و رم گوشی، طول حافظهٔ گفت‌وگو و تعداد رشته‌ها را تعیین می‌کند.
 * وزن‌های مدل دست نمی‌خورند؛ فقط حافظهٔ کاری (KV cache) کوچک می‌شود، پس کیفیت هر جمله همان است
 * ولی مدل متن کوتاه‌تری را به یاد می‌آورد.
 */
class ModelPlan(val step: Int, val context: Int, val batch: Int, val threads: Int) {
    /** حافظه تنگ است: بخش تصویر و صدا فقط وقتی لازم است بار می‌شود. */
    val tight get() = step >= 2
    /** null = مقدار پیش‌فرض خود مدل litertlm (گوشی حافظهٔ کافی دارد). */
    val liteTokens: Int? get() = if (step == 0) null else context

    companion object {
        /** [penalty]: تعداد دفعاتی که سیستم برنامه را هنگام کار همین مدل بسته است. */
        fun of(modelBytes: Long, totalRam: Long, availRam: Long, threads: Int, penalty: Int = 0): ModelPlan {
            val ratio = if (totalRam > 0) modelBytes.toDouble() / totalRam else 1.0
            var step = when {
                ratio < 0.25 -> 0
                ratio < 0.40 -> 1
                ratio < 0.55 -> 2
                else -> 3
            }
            if (availRam < modelBytes / 2) step++
            step = (step + penalty).coerceIn(0, 3)
            return ModelPlan(step, intArrayOf(4096, 3072, 2048, 1536)[step], intArrayOf(512, 512, 256, 128)[step], threads)
        }

        /** فقط هسته‌های قوی: کار دادن به هسته‌های کم‌مصرف، کل مدل را کند می‌کند. */
        fun threads(maxFreqs: List<Long>, cores: Int): Int {
            val slowest = maxFreqs.minOrNull()
            val big = maxFreqs.count { it != slowest }
            return (if (big > 0) big else cores / 2).coerceIn(2, 6)
        }
    }
}
