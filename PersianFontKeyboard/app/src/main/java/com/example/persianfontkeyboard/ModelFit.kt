package com.example.persianfontkeyboard

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * آیا یک مدل روی همین دستگاه اجرا می‌شود؟ تصمیم بر پایهٔ «فرایندِ در حال اجرا» است (گوشی ۶۴بیتی
 * ممکن است اپ را ۳۲بیتی اجرا کند) و RAM کل دستگاه.
 *
 * هیچ مدلی از فهرست حذف نمی‌شود؛ فقط هشدار می‌دهد و یک جایگزینِ سازگار پیشنهاد می‌کند
 * (مثلاً Whisper روی گوشی ۳۲بیتی ← Vosk همان زبان، یا مدل بزرگ ← مدل سبک‌ترِ همان خانواده).
 */
object ModelFit {
    enum class Level { OK, WARN, BLOCKED }

    class Result(val level: Level, val reason: String, val fallback: SpeechModels.Model?)

    fun totalRamMb(c: Context): Long = try {
        val am = c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        mi.totalMem / 1_048_576L
    } catch (_: Exception) {
        0L
    }

    /** ABIهای فرایندِ در حال اجرای اپ (نه همهٔ ABIهای سخت‌افزار). */
    fun runningAbis(): List<String> =
        (if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS).toList()

    private fun basic(c: Context, m: SpeechModels.Model): Pair<Level, String> {
        if (m.engine == SpeechModels.Engine.WHISPER && !WhisperNative.available) {
            return Level.BLOCKED to AppLang.t(
                "Whisper روی این دستگاه اجرا نمی‌شود (گوشی ۶۴بیتی ARM لازم است).",
                "Whisper can't run on this device (a 64-bit ARM phone is required)."
            )
        }
        val abis = m.abis
        if (abis != null && runningAbis().none { it in abis }) {
            return Level.BLOCKED to AppLang.t(
                "این مدل برای معماری پردازندهٔ این دستگاه ساخته نشده است.",
                "This model isn't built for this device's processor architecture."
            )
        }
        val ram = totalRamMb(c)
        val need = m.minRamMb
        if (need > 0 && ram > 0 && need > ram * 0.8) {
            return Level.WARN to AppLang.t(
                "حداقل رم موردنیاز (تخمینی) حدود $need مگابایت است و این دستگاه $ram مگابایت دارد؛ ممکن است کند باشد یا اجرا نشود.",
                "The estimated RAM requirement is about $need MB and this device has $ram MB; it may be slow or fail to run."
            )
        }
        return Level.OK to ""
    }

    fun check(c: Context, m: SpeechModels.Model): Result {
        val (level, why) = basic(c, m)
        if (level == Level.OK) return Result(Level.OK, "", null)
        return Result(level, why, fallbackFor(c, m))
    }

    /** بهترین جایگزینِ سازگار برای [m]، یا null. */
    fun fallbackFor(c: Context, m: SpeechModels.Model): SpeechModels.Model? {
        // ۱) زنجیرهٔ جایگزین تعریف‌شده در خود مدل‌ها
        var cur = m.fallbackId?.let { SpeechModels.byId(it) }
        var hops = 0
        while (cur != null && hops < 6) {
            if (basic(c, cur).first == Level.OK) return cur
            cur = cur.fallbackId?.let { SpeechModels.byId(it) }
            hops++
        }
        // ۲) هم‌موتور، هم‌زبان، سبک‌تر: بزرگ‌ترینِ سازگار
        val lang = SpeechModels.langOf(m)
        SpeechModels.all
            .filter {
                it.id != m.id && it.engine == m.engine && !it.obsolete &&
                    SpeechModels.langOf(it) == lang && it.sizeMb < m.sizeMb && basic(c, it).first == Level.OK
            }
            .maxByOrNull { it.sizeMb }
            ?.let { return it }
        // ۳) موتور دیگر (مثلاً Whisper روی ۳۲بیتی ← Vosk همان زبان)
        val want = lang.ifBlank { "fa" }
        for (l in listOf(want, "fa", "en").distinct()) {
            SpeechModels.all
                .filter {
                    it.engine != m.engine && !it.obsolete && SpeechModels.langOf(it) == l && basic(c, it).first == Level.OK
                }
                .minByOrNull { it.sizeMb }
                ?.let { return it }
        }
        return null
    }
}
