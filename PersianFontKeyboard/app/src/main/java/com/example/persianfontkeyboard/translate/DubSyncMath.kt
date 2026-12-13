package com.example.persianfontkeyboard.translate

import com.example.persianfontkeyboard.AppLang
import kotlin.math.max
import kotlin.math.min

/** ریاضیات خالص همگام‌سازی دوبله با زمان گفتار اصلی. */
object DubSyncMath {

    class Slot(val start: Double, val end: Double) {
        val length: Double get() = end - start
    }

    /**
     * بازهٔ مجاز هر جمله: گفتار اصلی + بخشی از مکث بعدش (حداکثر [maxSpill])، بدون رفتن روی جملهٔ بعد.
     */
    fun slots(starts: DoubleArray, ends: DoubleArray, maxSpill: Double = 1.2, gap: Double = 0.08): List<Slot> {
        val n = starts.size
        val out = ArrayList<Slot>(n)
        for (i in 0 until n) {
            val s = starts[i]
            val own = max(0.5, (if (i < ends.size) ends[i] else s + 1.0) - s)
            val limit = if (i + 1 < n) max(s + 0.4, starts[i + 1] - gap) else Double.MAX_VALUE
            val room = if (limit == Double.MAX_VALUE) maxSpill else max(0.0, limit - (s + own))
            val end = min(limit, s + own + min(maxSpill, room * 0.85))
            out.add(Slot(s, max(s + 0.4, end)))
        }
        return out
    }

    /** nativeMul > 1 یعنی باید با سرعت خواندنِ بیشتر موتور گفتار دوباره ساخته شود؛ tempo برای تند کردن نهایی. */
    class Fit(val nativeMul: Double, val tempo: Double, val overflow: Boolean)

    fun fit(speechSec: Double, slotSec: Double, refitDone: Boolean, maxTempo: Double = 1.35): Fit {
        if (slotSec <= 0.05 || speechSec <= 0.0) return Fit(1.0, 1.0, false)
        val r = speechSec / slotSec
        return when {
            r <= 1.03 -> Fit(1.0, 1.0, false)
            r <= 1.25 -> Fit(1.0, r, false)
            !refitDone -> Fit((r / 1.1).coerceIn(1.15, 1.8), 1.0, false)
            else -> Fit(1.0, min(r, maxTempo), r > maxTempo * 1.02)
        }
    }

    class Layout(val pos: DoubleArray, val drift: DoubleArray)

    /** جای نهایی هر کلیپ؛ اگر کلیپ قبلی هنوز تمام نشده، بعدی پشت آن می‌آید و تأخیرش در drift ثبت می‌شود. */
    fun layout(starts: DoubleArray, durs: DoubleArray, gap: Double = 0.04): Layout {
        val n = starts.size
        val pos = DoubleArray(n)
        val drift = DoubleArray(n)
        var cursor = 0.0
        for (i in 0 until n) {
            val p = max(starts[i], cursor)
            pos[i] = p
            drift[i] = p - starts[i]
            cursor = p + max(0.0, if (i < durs.size) durs[i] else 0.0) + gap
        }
        return Layout(pos, drift)
    }
}

/** گزارش همگامی که پس از ساخت دوبله نشان داده می‌شود. */
class SyncReport(
    val total: Int, val exact: Int, val tempoFit: Int, val refit: Int, val overflow: Int,
    val maxDriftMs: Int, val worst: List<Int>
) {
    fun summary(): String = AppLang.t(
        "همگامی دوبله: $exact از $total جمله دقیقاً سر زمان؛ $refit جمله با سرعت خواندن بیشتر بازسازی و $tempoFit جمله کمی تندتر شد؛ $overflow جمله بلندتر از بازه ماند (بیشینهٔ تأخیر $maxDriftMs میلی‌ثانیه)." +
            (if (worst.isNotEmpty()) " جمله‌های مشکل‌دار: ${worst.joinToString("، ") { (it + 1).toString() }}" else ""),
        "Dub sync: $exact of $total lines exactly on time; $refit rebuilt with faster speech, $tempoFit sped up slightly; $overflow stayed longer than the slot (max delay $maxDriftMs ms)." +
            (if (worst.isNotEmpty()) " Problem lines: ${worst.joinToString(", ") { (it + 1).toString() }}" else "")
    )
}
