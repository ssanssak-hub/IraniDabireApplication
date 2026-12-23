package com.example.persianfontkeyboard

import kotlin.math.*

object Practice {
    /** ملودی تمرینی ساخته‌شده از خود گام: بالا رفتن، جمله‌های سه‌نتی و فرود. */
    fun melody(steps: List<Int>, base: Float): List<Float> {
        fun at(i: Int) = base + (steps[i % steps.size] + 24 * (i / steps.size)) / 2f
        return (0..7).map(::at) + (0..4).flatMap { listOf(at(it), at(it + 2), at(it + 1)) } + (7 downTo 0).map(::at)
    }

    /** ارتفاع یک پنجره با خودهمبستگی (۷۰ تا ۱۰۰۰ هرتز)؛ null یعنی سکوت یا نویز. */
    fun pitch(x: ShortArray, from: Int, size: Int, rate: Int): Float? {
        var energy = 0.0
        for (i in from until from + size) energy += x[i].toDouble() * x[i]
        if (sqrt(energy / size) < 500) return null
        val min = rate / 1000; val max = rate / 70
        val score = DoubleArray(max + 2)
        for (lag in min..max + 1) {
            var ab = 0.0; var aa = 0.0; var bb = 0.0
            for (i in from until from + size - lag) {
                val a = x[i].toDouble(); val b = x[i + lag].toDouble()
                ab += a * b; aa += a * a; bb += b * b
            }
            score[lag] = ab / sqrt(aa * bb + 1.0)
        }
        val best = (min..max).maxOf { score[it] }
        if (best < 0.6) return null
        // اولین قلهٔ نزدیک به بهترین، تا یک اکتاو پایین‌تر اشتباه گرفته نشود
        val lag = (min + 1..max).firstOrNull { score[it] > best * 0.9 && score[it] >= score[it - 1] && score[it] >= score[it + 1] }
            ?: return null
        val l = score[lag - 1]; val c = score[lag]; val r = score[lag + 1]
        val bend = if (l - 2 * c + r != 0.0) 0.5 * (l - r) / (l - 2 * c + r) else 0.0
        return (69 + 12 * ln(rate / (lag + bend) / 440.0) / ln(2.0)).toFloat()
    }

    /** زمزمه به نت: گرد به ربع‌پرده؛ طول بر حسب یک‌شانزدهم. */
    fun hum(x: ShortArray, rate: Int, inst: Inst, step: Long): List<Note> {
        val hop = rate / 20
        val track = (0 until (x.size - hop * 2) / hop).map { k ->
            pitch(x, k * hop, hop * 2, rate)?.let { (it * 2).roundToInt() / 2f }
        }
        val out = ArrayList<Note>()
        var i = 0
        while (i < track.size) {
            var j = i + 1
            while (j < track.size && track[j] == track[i]) j++
            val p = track[i]
            if (p != null && j - i >= 2) {
                val frame = (i * 50L * 441 / 10 + step / 2) / step * step
                val len = max(1L, ((j - i) * 50L * 441 / 10 + step / 2) / step).toInt()
                out.add(Note(frame, inst, p, len = len))
            }
            i = j
        }
        return out
    }

    /** همراهی: برای هر میزان، واخوان (یا آکورد در گام کروماتیک) و تنبک. */
    fun accompany(notes: List<Note>, bar: Long, step: Long, persian: Boolean): List<Note> {
        val melody = notes.filter { it.inst != Inst.DRUMS }
        if (melody.isEmpty()) return emptyList()
        val out = ArrayList<Note>()
        for (b in 0..melody.maxOf { it.frame } / bar) {
            val inBar = melody.filter { it.frame / bar == b }
            val main = inBar.groupBy { it.pitch.mod(12f) }.maxByOrNull { it.value.size }?.key ?: continue
            val root = 48f + main
            val minor = inBar.any { it.pitch.mod(12f) == (main + 3).mod(12f) }
            val chord = if (persian) listOf(root, root + 7) else listOf(root, root + if (minor) 3 else 4, root + 7)
            val inst = if (persian) Inst.TAR else Inst.PIANO
            for (p in chord) out.add(Note(b * bar, inst, p, 0.45f))
            val beats = (bar / (step * 4)).toInt()
            for (k in 0 until beats) {
                out.add(Note(b * bar + k * step * 4, Inst.DRUMS, if (k == 0) 63f else 64f, 0.6f))
                out.add(Note(b * bar + k * step * 4 + step * 2, Inst.DRUMS, 64f, 0.35f))
            }
        }
        return out
    }
}
