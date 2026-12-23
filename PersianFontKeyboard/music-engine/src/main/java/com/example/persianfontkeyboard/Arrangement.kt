package com.example.persianfontkeyboard

import java.io.DataOutputStream
import java.io.File
import kotlin.math.*

/** lengthMs = ۰ یعنی تا آخر فایل. */
data class Clip(val path: String, var track: Int, var startMs: Long, val offsetMs: Long = 0, val lengthMs: Long = 0)
data class Point(val track: Int, val ms: Long, val gain: Float)

/** افکت‌های یک bus. */
class Rack(private val on: Set<String>) {
    private val line = FloatArray(2048)
    private var w = 0
    private var t = 0
    private val ap = FloatArray(4)
    private var env = 0f
    private var open = 1f

    private fun tap(delay: Double): Float {
        val p = (w - delay + line.size * 2) % line.size
        val i = p.toInt(); val f = (p - i).toFloat()
        return line[i] * (1 - f) + line[(i + 1) % line.size] * f
    }

    fun process(input: Float): Float {
        var x = input
        val time = t++ / 44100.0
        if ("gate" in on) {
            env = max(abs(x), env * 0.999f)
            open += ((if (env > 0.02f) 1f else 0f) - open) * 0.005f
            x *= open
        }
        if ("distortion" in on) x = tanh(x * 5f) * 0.5f
        if ("phaser" in on) {
            val k = (0.5 + 0.4 * sin(2 * PI * 0.4 * time)).toFloat()
            var y = x
            for (i in 0 until 4) { val out = -k * y + ap[i]; ap[i] = y + k * out; y = out }
            x = (x + y) * 0.5f
        }
        line[w] = x
        if ("chorus" in on) x = (x + tap(880 + 220 * sin(2 * PI * 0.8 * time))) * 0.6f
        if ("flanger" in on) { val d = tap(130 + 100 * sin(2 * PI * 0.25 * time)); line[w] += d * 0.5f; x = (x + d) * 0.6f }
        w = (w + 1) % line.size
        return x
    }
}

class Arrangement {
    val clips = ArrayList<Clip>()
    val points = ArrayList<Point>()
    /** bus صفر = سازها، bus یک = ترک‌های صوتی. */
    val inserts = arrayOf(HashSet<String>(), HashSet<String>())
    val send = floatArrayOf(0f, 0f)   // سهم هر bus در دیلی ping-pong
    var sidechain = false

    /** منحنی نرم بلندی بین نقاط اتوماسیون. */
    fun gain(track: Int, ms: Long): Float {
        var a: Point? = null; var b: Point? = null
        for (p in points) if (p.track == track) {
            if (p.ms <= ms) { if (a == null || p.ms > a.ms) a = p } else if (b == null || p.ms < b.ms) b = p
        }
        if (a == null) return b?.gain ?: 1f
        if (b == null) return a.gain
        val x = (ms - a.ms).toFloat() / (b.ms - a.ms)
        return a.gain + (b.gain - a.gain) * x * x * (3 - 2 * x)
    }

    fun save(file: File) = file.writeText((clips.map { "C\t${it.path}\t${it.track}\t${it.startMs}\t${it.offsetMs}\t${it.lengthMs}" } +
        points.map { "P\t${it.track}\t${it.ms}\t${it.gain}" } +
        listOf("F\t${inserts[0].joinToString(",")}\t${inserts[1].joinToString(",")}\t${send[0]}\t${send[1]}\t$sidechain")).joinToString("\n"))

    fun load(file: File) {
        clips.clear(); points.clear()
        if (!file.isFile) return
        for (line in file.readLines()) runCatching { // سطر خراب نادیده گرفته می‌شود
            val c = line.split("\t")
            if (c[0] == "C") clips.add(Clip(c[1], c[2].toInt(), c[3].toLong(), c[4].toLong(), c[5].toLong()))
            if (c[0] == "F") {
                for (b in 0..1) { inserts[b].clear(); inserts[b].addAll(c[1 + b].split(",").filter { it.isNotEmpty() }); send[b] = c[3 + b].toFloat() }
                sidechain = c[5].toBoolean()
            }
            if (c[0] == "P") points.add(Point(c[1].toInt(), c[2].toLong(), c[3].toFloat()))
        }
    }

    /** میکس استریو؛ bits = 16، 24 یا 32. */
    fun render(out: File, synth: ShortArray, bits: Int, bpm: Int, decode: (File) -> ShortArray) {
        val audio = clips.map { it to decode(File(it.path)) }
        fun frames(ms: Long) = (ms * 441 / 10).toInt()
        fun length(c: Clip, pcm: ShortArray) =
            if (c.lengthMs > 0) frames(c.lengthMs) else max(0, pcm.size - frames(c.offsetMs))
        val total = max(synth.size, audio.maxOfOrNull { frames(it.first.startMs) + length(it.first, it.second) } ?: 0) + 44100
        val racks = inserts.map { Rack(it) }
        val echo = 44100 * 60 / bpm   // هم‌زمان با تمپو
        val left = FloatArray(echo); val right = FloatArray(echo)
        var env = 0f
        val bytes = bits / 8
        DataOutputStream(out.outputStream().buffered()).use { o ->
            fun le(v: Long, n: Int) { for (k in 0 until n) o.write((v shr (8 * k)).toInt() and 255) }
            o.writeBytes("RIFF"); le(36L + total.toLong() * bytes * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4)
            le(1, 2); le(2, 2); le(44100, 4); le(44100L * bytes * 2, 4); le(bytes * 2L, 2); le(bits.toLong(), 2)
            o.writeBytes("data"); le(total.toLong() * bytes * 2, 4)
            val gains = FloatArray(4) { 1f }
            for (i in 0 until total) {
                if (i % 441 == 0) for (t in 0..3) gains[t] = gain(t, i * 10L / 441)
                var a = if (i < synth.size) synth[i] / 32768f * gains[0] else 0f
                var b = 0f
                for ((c, pcm) in audio) {
                    val at = i - frames(c.startMs)
                    if (at < 0 || at >= length(c, pcm)) continue
                    val k = at + frames(c.offsetMs)
                    if (k < pcm.size) b += pcm[k] / 32768f * gains[c.track]
                }
                a = racks[0].process(a); b = racks[1].process(b)
                env = max(abs(b), env * 0.9995f)
                if (sidechain) a *= 1f - min(0.75f, env * 2f)
                val j = i % echo
                val l = left[j]; val r = right[j]
                left[j] = a * send[0] + b * send[1] + r * 0.45f
                right[j] = l * 0.7f
                for (s in floatArrayOf(a + b + l, a + b + r)) {
                    val v = s.coerceIn(-1f, 1f).toDouble()
                    le((v * ((1L shl (bits - 1)) - 1)).toLong(), bytes)
                }
            }
        }
    }
}

object Latency {
    /** فاصلهٔ اولین صدای بلند تا زمان مورد انتظار؛ null اگر چیزی شنیده نشد. */
    fun find(pcm: ShortArray, expectedMs: Long): Long? {
        val peak = pcm.maxOfOrNull { kotlin.math.abs(it.toInt()) } ?: return null
        if (peak < 2000) return null
        val first = pcm.indexOfFirst { kotlin.math.abs(it.toInt()) > peak / 3 }
        return (first * 10L / 441 - expectedMs).takeIf { it in 0..700 }
    }
}
