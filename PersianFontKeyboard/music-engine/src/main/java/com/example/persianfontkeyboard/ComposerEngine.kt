package com.example.persianfontkeyboard

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.*

enum class Kind { PLUCK, STRUCK, SUSTAIN, DRUM }

/** shape: ضریب میرایی (زهی/ضربه‌ای) یا عمق ویبراتو (کشیده). */
enum class Inst(val fa: String, val en: String, val gm: Int, val kind: Kind, val shape: Float,
                val harm: FloatArray, val shift: Int = 0) {
    PIANO("پیانو", "Piano", 0, Kind.STRUCK, 1.8f, floatArrayOf(1f, .45f, .2f)),
    GUITAR("گیتار", "Guitar", 25, Kind.PLUCK, .996f, floatArrayOf(0f)),
    SETAR("سه‌تار", "Setar", 104, Kind.PLUCK, .997f, floatArrayOf(0f)),
    SANTUR("سنتور", "Santur", 15, Kind.PLUCK, .999f, floatArrayOf(0f)),
    NEY("نی", "Ney", 75, Kind.SUSTAIN, .6f, floatArrayOf(1f, .25f)),
    DRUMS("درام و کوبه‌ای", "Drums", 0, Kind.DRUM, 0f, floatArrayOf(0f)),
    TAR("تار", "Tar", 105, Kind.PLUCK, .998f, floatArrayOf(0f)),
    OUD("عود", "Oud", 24, Kind.PLUCK, .994f, floatArrayOf(0f)),
    QANUN("قانون", "Qanun", 46, Kind.PLUCK, .9985f, floatArrayOf(0f)),
    BANJO("بانجو", "Banjo", 105, Kind.PLUCK, .990f, floatArrayOf(0f)),
    HARP("هارپ", "Harp", 46, Kind.PLUCK, .9995f, floatArrayOf(0f)),
    BASS("گیتار باس", "Bass", 33, Kind.PLUCK, .998f, floatArrayOf(0f), -24),
    KAMANCHEH("کمانچه", "Kamancheh", 110, Kind.SUSTAIN, .9f, floatArrayOf(1f, .7f, .5f, .3f, .2f)),
    VIOLIN("ویولن", "Violin", 40, Kind.SUSTAIN, .7f, floatArrayOf(1f, .5f, .35f, .25f, .12f)),
    CELLO("ویولنسل", "Cello", 42, Kind.SUSTAIN, .5f, floatArrayOf(1f, .6f, .35f, .2f), -12),
    FLUTE("فلوت", "Flute", 73, Kind.SUSTAIN, .35f, floatArrayOf(1f, .1f)),
    CLARINET("کلارینت", "Clarinet", 71, Kind.SUSTAIN, .2f, floatArrayOf(1f, 0f, .5f, 0f, .25f)),
    SAX("ساکسوفون", "Saxophone", 65, Kind.SUSTAIN, .5f, floatArrayOf(1f, .6f, .4f, .2f)),
    TRUMPET("ترومپت", "Trumpet", 56, Kind.SUSTAIN, .3f, floatArrayOf(1f, .8f, .6f, .4f, .2f)),
    ACCORDION("آکاردئون", "Accordion", 21, Kind.SUSTAIN, .15f, floatArrayOf(1f, .6f, .6f, .3f)),
    ORGAN("ارگ", "Organ", 19, Kind.SUSTAIN, 0f, floatArrayOf(1f, .5f, .3f, .25f)),
    XYLOPHONE("زیلوفون", "Xylophone", 13, Kind.STRUCK, 6f, floatArrayOf(1f, 0f, .4f)),
    ELECTRIC("پیانوی برقی", "E-piano", 4, Kind.STRUCK, 1.2f, floatArrayOf(1f, .2f)),
    SYNTH("سینتی‌سایزر", "Synth", 81, Kind.SUSTAIN, .1f, floatArrayOf(1f, .5f, .33f, .25f, .2f))
}

/** نت: ارتفاع اعشاری MIDI (۰٫۵ = ربع‌پرده). برای درام، شمارهٔ GM. */
data class Note(val frame: Long, val inst: Inst, val pitch: Float,
                val vel: Float = 1f, val len: Int = 0, val fx: Int = 0,
                val curve: MutableList<Float>? = null)   // خم MPE، هر ۲۰ms یک مقدار   // len بر حسب یک‌شانزدهم؛ ۰ = طبیعی

private const val SR = 44100

private class Voice(val inst: Inst, val pitch: Float, private val vel: Float, private val hold: Long, private val fx: Int,
                    private val font: SoundFont?, private val regions: List<SoundFont.Region>,
                    private val curve: List<Float>?) {
    private fun bend(t: Double): Double = if (curve.isNullOrEmpty()) 1.0 else
        2.0.pow(curve[min((t * 50).toInt(), curve.lastIndex)].coerceAtLeast(-12f) / 12.0)
    private val at = DoubleArray(regions.size)

    private fun sampled(t: Double, r: Double): Double {
        var sum = 0.0
        regions.forEachIndexed { i, g ->
            var p = g.start + at[i]
            if (g.loop && g.loopEnd > g.loopStart && p >= g.loopEnd) p = g.loopStart + (p - g.loopStart) % (g.loopEnd - g.loopStart)
            if (p < g.end - 1) {
                val k = p.toInt(); val a = g.data(k)
                sum += (a + (g.data(k + 1) - a) * (p - k)) * g.gain
            }
            at[i] += r * g.rate / SR * 2.0.pow((pitch - g.root) / 12.0)
        }
        val length = if (hold > 0) hold.toDouble() / SR else 1.6
        if (t > length + 0.15) done = true
        val decay = if (inst.kind == Kind.PLUCK || inst.kind == Kind.STRUCK) exp(-t * if (hold > 3L * SR) 0.45 else 1.0) else 1.0
        return sum * 0.9 * decay * ((length + 0.15 - t) / 0.15).coerceIn(0.0, 1.0)
    }
    private var phase = 0.0

    /** تکنیک‌ها: ۱ ویبراتو، ۲ کشیدن سیم (bend)، ۳ اسلاید. */
    private fun ratio(t: Double): Double = when (fx) {
        1 -> 2.0.pow(0.3 * sin(2 * PI * 5.5 * t) / 12)
        2 -> 2.0.pow(min(1.0, t / 0.25) / 12)
        3 -> 2.0.pow(-2 * max(0.0, 1 - t / 0.12) / 12)
        else -> 1.0
    }
    private val freq = 440.0 * 2.0.pow((pitch - 69) / 12.0)
    private var n = 0
    private var last = 0f
    private var seed = 12345 + pitch.toInt() * 31
    var done = false
    private val plucked = inst.kind == Kind.PLUCK
    // تأخیر کسری تا ربع‌پرده در نت‌های زیر هم دقیق بماند
    private val delay = SR / freq - 0.5
    private val buf = FloatArray(if (plucked) (delay * (if (curve != null) 2.1 else 1.15)).toInt() + 4 else 1) { noise() * 0.6f }
    private var w = 0

    private fun noise(): Float { seed = seed * 1103515245 + 12345; return (seed shr 16) / 32768f }

    fun next(): Float {
        val t = n++.toDouble() / SR
        val attack = min(1.0, t / 0.003)
        val r = if (inst.kind == Kind.DRUM) 1.0 else ratio(t) * bend(t)
        phase += 2 * PI * freq * r / SR
        val held = hold.toDouble() / SR
        val gate = if (hold > 0) ((held + 0.03 - t) / 0.03).coerceIn(0.0, 1.0) else 1.0
        if (hold > 0 && gate <= 0.0) done = true
        val end = if (hold > 0) held + 0.03 else 1.2
        val s: Double = if (regions.isNotEmpty()) sampled(t, r) else when (inst.kind) {
            Kind.PLUCK -> {
                val dl = (SR / (freq * r) - 0.5).coerceIn(1.0, buf.size - 3.0); val i = dl.toInt(); val fr = (dl - i).toFloat(); val size = buf.size
                val x = buf[(w - i + size) % size] * (1 - fr) + buf[(w - i - 1 + size) % size] * fr
                val decay = inst.shape
                val y = decay * (x + last) * 0.5f
                last = x; buf[w] = y; w = (w + 1) % size
                if (t > 3.0) done = true
                y.toDouble() * min(1.0, (3.0 - t) * 4)
            }
            Kind.STRUCK -> {
                if (t > 2.5) done = true
                harmonics(phase) * 0.4 * exp(-t * inst.shape) * min(1.0, (2.5 - t) * 4)
            }
            Kind.SUSTAIN -> {
                if (t > end) done = true
                harmonics(phase + inst.shape * sin(2 * PI * 5 * t)) * 0.28 *
                    min(1.0, t / 0.05) * ((end - t) / 0.1).coerceIn(0.0, 1.0)
            }
            Kind.DRUM -> {
                if (t > 0.6) done = true
                val fade = min(1.0, (0.6 - t) * 20)
                fade * when (pitch.toInt()) {
                    36 -> sin(2 * PI * (50 * t + 4 * (1 - exp(-t * 30)))) * exp(-t * 9)
                    38 -> (noise() * 0.6 + sin(2 * PI * 185 * t) * 0.4) * exp(-t * 18)
                    42 -> highNoise() * exp(-t * 60)
                    46 -> highNoise() * exp(-t * 9)
                    39 -> noise() * exp(-t * 25) * (if ((t * 90).toInt() % 2 == 0 || t > 0.03) 1.0 else 0.2)
                    45 -> sin(2 * PI * 110 * t) * exp(-t * 8)
                    63 -> sin(2 * PI * 210 * t) * exp(-t * 14)                       // تنبک: تُم
                    64 -> (sin(2 * PI * 620 * t) + noise() * 0.5) * 0.6 * exp(-t * 35) // تنبک: بَک
                    65 -> (sin(2 * PI * 95 * t) + noise() * 0.15) * exp(-t * 10)        // دف: دُم
                    66 -> highNoise() * exp(-t * 14) * (0.7 + 0.3 * sin(2 * PI * 38 * t)) // دف: زنگ
                    else -> highNoise() * exp(-t * 4) * 0.6
                }
            }
        }
        return (s * attack * vel * gate).toFloat()
    }

    private fun harmonics(p: Double): Double {
        var sum = 0.0
        for (i in inst.harm.indices) sum += inst.harm[i] * sin((i + 1) * p)
        return sum
    }

    private fun highNoise(): Double { val x = noise(); val y = x - last; last = x; return y * 0.5 }
}

/** میکسر: چند صدایی (حداکثر ۳۲)، اکو و محدودکنندهٔ نرم. برای پخش زنده و رندر یکی است. */
class Mixer {
    private val voices = ArrayList<Voice>()
    private val echo = FloatArray(SR * 3 / 10)
    private var e = 0
    @Volatile var echoAmount = 0.2f
    @Volatile var pressure = 1f   // aftertouch
    val volume = FloatArray(Inst.values().size) { 1f }
    val mute = BooleanArray(Inst.values().size)
    val solo = BooleanArray(Inst.values().size)

    /** بلندی نهایی هر ساز؛ اگر سازی تک‌نوازی باشد بقیه بی‌صدا می‌شوند. */
    private fun gain(i: Int): Float =
        if (mute[i] || (solo.any { it } && !solo[i])) 0f else volume[i]

    /** کوک دلخواه: برای هر ساز و هر یک از ۱۲ نت، اختلاف بر حسب سنت. */
    val cents = Array(Inst.values().size) { FloatArray(12) }

    /** صدای واقعی (SF2)؛ null یعنی صدای ساختگی. */
    @Volatile var font: SoundFont? = null
    // سازهای ایرانی در GM نیستند و صدای ساختگی خودشان را دارند
    private val synthOnly = setOf(Inst.SETAR, Inst.TAR, Inst.NEY, Inst.KAMANCHEH, Inst.OUD, Inst.QANUN)

    private fun regionsFor(inst: Inst, pitch: Float, vel: Float): List<SoundFont.Region> {
        val v = (vel * 100).toInt().coerceIn(1, 127)
        sfz[inst.ordinal]?.let { return try { it.regions(pitch.toInt(), v, offline) } catch (_: Exception) { emptyList() } }
        val f = font ?: return emptyList()
        f.blocking = offline
        if (inst in synthOnly || (inst == Inst.DRUMS && pitch >= 63f)) return emptyList()
        val drum = inst == Inst.DRUMS
        return try {
            f.regions(if (drum) 128 else 0, if (drum) 0 else inst.gm, pitch.toInt(), v)
        } catch (_: Exception) { emptyList() }
    }

    val sfz = arrayOfNulls<SfzBank>(Inst.values().size)
    @Volatile var offline = false
    /** چپ/راست هر ساز (۱- تا ۱)؛ side: ۰ تک‌کاناله، ۱- چپ، ۱ راست. */
    val pan = FloatArray(Inst.values().size)
    var side = 0
    @Volatile var reverb = 0f
    @Volatile var bass = 0f      // ۱- تا ۱
    @Volatile var treble = 0f
    @Volatile var compress = false
    private val combs = intArrayOf(1557, 1617, 1491, 1422).map { FloatArray(it) }
    private val combAt = IntArray(4)
    private var low = 0f
    private var high = 0f
    private var level = 0f

    /** اکولایزر، ریورب و کمپرسور خروجی اصلی. */
    private fun master(x: Float): Float {
        low += 0.03f * (x - low); high += 0.4f * (x - high)
        var s = x + low * bass + (x - high) * treble
        if (reverb > 0f) {
            var wet = 0f
            for (i in 0 until 4) {
                val c = combs[i]; val old = c[combAt[i]]
                c[combAt[i]] = s + old * 0.8f; combAt[i] = (combAt[i] + 1) % c.size
                wet += old
            }
            s += wet * reverb * 0.2f
        }
        if (compress) {
            val a = kotlin.math.abs(s)
            level += (if (a > level) 0.01f else 0.0002f) * (a - level)
            if (level > 0.4f) s *= (0.4f + (level - 0.4f) * 0.3f) / level
            s *= 1.3f
        }
        return s
    }

    /** افکت‌های bus سازها، هنگام نواختن زنده هم شنیده می‌شوند. */
    @Volatile private var rack: Rack? = null
    var liveFx: Set<String> = emptySet()
        set(value) { field = value; rack = if (value.isEmpty()) null else Rack(value) }
    @Volatile var liveDelay = 0f
    @Volatile var delayFrames = SR / 2
    private val pingL = FloatArray(SR * 2)
    private val pingR = FloatArray(SR * 2)
    private var ping = 0

    /** سهم هر ساز در اکو. */
    val send = FloatArray(Inst.values().size) { 1f }

    fun copySettings(other: Mixer) {
        other.send.copyInto(send); font = other.font
        other.sfz.copyInto(sfz); other.pan.copyInto(pan)
        reverb = other.reverb; bass = other.bass; treble = other.treble; compress = other.compress
        for (i in cents.indices) other.cents[i].copyInto(cents[i])
        echoAmount = other.echoAmount
        other.volume.copyInto(volume); other.mute.copyInto(mute); other.solo.copyInto(solo)
    }

    fun on(inst: Inst, pitch: Float, vel: Float = 1f, hold: Long = 0, fx: Int = 0, curve: List<Float>? = null) {
        if (voices.size >= 32) voices.removeAt(0)
        val tune = if (inst == Inst.DRUMS) 0f else cents[inst.ordinal][pitch.toInt().mod(12)] / 100f
        val p = pitch + tune
        voices.add(Voice(inst, p, vel, hold, fx, font, regionsFor(inst, p, vel), curve))
    }

    fun render(out: ShortArray, count: Int, right: ShortArray? = null) {
        val gains = FloatArray(volume.size) { gain(it) * if (side == 0) 1f else min(1f, 1f + side * pan[it]) }
        for (i in 0 until count) {
            var s = 0f
            var wet = 0f
            for (v in voices) if (!v.done) {
                val x = v.next() * gains[v.inst.ordinal]
                s += x * pressure; wet += x * send[v.inst.ordinal]
            }
            val back = echo[e] * echoAmount
            s += back
            echo[e] = wet + back; e = (e + 1) % echo.size
            var y = master(s)
            rack?.let { y = it.process(y) }
            val size = delayFrames.coerceIn(1, pingL.size)
            val j = ping % size
            val l = pingL[j]; val r = pingR[j]
            pingL[j] = y * liveDelay + r * 0.45f; pingR[j] = l * 0.7f
            ping = (j + 1) % size
            val first = if (right != null || side < 0) l else if (side > 0) r else (l + r) * 0.5f
            out[i] = (tanh((y + first) * 0.7f) * 30000).toInt().toShort()
            if (right != null) right[i] = (tanh((y + r) * 0.7f) * 30000).toInt().toShort()
        }
        voices.removeAll { it.done }
    }
}

class ComposerEngine {
    val mixer = Mixer()
    private val live = ConcurrentLinkedQueue<Pair<Note, Int>>()
    private val bends = FloatArray(16)
    private val bending = arrayOfNulls<MutableList<Float>>(16)
    private var bendClock = 0
    fun bend(channel: Int, semis: Float) { bends[channel] = semis }
    private val takes = ArrayList<List<Note>>()
    private var current = ArrayList<Note>()
    private val history = ArrayList<List<List<Note>>>()

    private fun remember() { history.add(takes.toList()); if (history.size > 100) history.removeAt(0) }
    private fun setAll(list: List<Note>) { takes.clear(); if (list.isNotEmpty()) takes.add(list) }

    /** طول یک‌شانزدهم بر حسب فریم در سرعت فعلی. */
    fun stepFrames(): Long = (SR * 15 / bpm).toLong()

    /** old = null یعنی افزودن؛ new = null یعنی حذف. */
    @Synchronized fun replace(old: Note?, new: Note?) {
        stop(); remember()
        val list = takes.flatten().toMutableList()
        if (old != null) list.remove(old)
        if (new != null) list.add(new)
        setAll(list)
    }

    /** ریتم آماده: هر جفت = (شمارهٔ یک‌شانزدهم در میزان، نت درام GM). */
    @Synchronized fun addPattern(hits: List<Pair<Int, Int>>, stepsPerBar: Int, bars: Int) {
        stop(); remember()
        val s = stepFrames()
        val added = (0 until bars).flatMap { bar ->
            hits.map { Note((bar * stepsPerBar + it.first) * s, Inst.DRUMS, it.second.toFloat()) }
        }
        setAll(takes.flatten() + added)
    }

    @Synchronized fun addNotes(list: List<Note>) {
        if (list.isEmpty()) return
        stop(); remember(); setAll(takes.flatten() + list)
    }

    @Synchronized fun quantize() {
        stop(); remember()
        val s = stepFrames()
        setAll(takes.flatten().map { it.copy(frame = (it.frame + s / 2) / s * s) })
    }

    /** جابه‌جایی گام؛ درام تغییر نمی‌کند. */
    @Synchronized fun transpose(semis: Float) {
        stop(); remember()
        setAll(takes.flatten().map { if (it.inst == Inst.DRUMS) it else it.copy(pitch = it.pitch + semis) })
    }

    @Synchronized fun save(file: File) {
        file.writeText(takes.flatten().joinToString("\n") { "${it.frame},${it.inst.name},${it.pitch},${it.vel},${it.len},${it.fx},${it.curve?.joinToString(";") ?: ""}" })
    }

    @Synchronized fun load(file: File) {
        if (!file.isFile) return
        history.clear()
        setAll(file.readLines().mapNotNull { line ->
            try {
                val c = line.split(",")
                Note(c[0].toLong(), Inst.valueOf(c[1]), c[2].toFloat(),
                    c.getOrNull(3)?.toFloat() ?: 1f, c.getOrNull(4)?.toInt() ?: 0, c.getOrNull(5)?.toInt() ?: 0,
                    c.getOrNull(6)?.split(";")?.mapNotNull { it.toFloatOrNull() }?.toMutableList()?.ifEmpty { null })
            } catch (_: Exception) { null }
        })
    }
    @Volatile private var running = false
    @Volatile var recording = false; private set
    @Volatile var playing = false; private set
    @Volatile var metronome = false
    @Volatile var bpm = 90
    private var pos = 0L
    @Volatile var loop = false
    @Volatile var countIn = false
    @Volatile var beatsPerBar = 4
    @Volatile var fade = false

    fun barFrames(): Long = stepFrames() * 4 * beatsPerBar
    /** پایان قطعه، گرد شده تا سر میزان. */
    private fun songLength(list: List<Note>): Long =
        if (list.isEmpty()) 0L else (list.maxOf { it.frame } / barFrames() + 1) * barFrames()

    /** کل قطعه را یک بار دیگر در ادامه تکرار می‌کند. */
    @Synchronized fun duplicate() {
        stop(); remember()
        val list = takes.flatten()
        val length = songLength(list)
        setAll(list + list.map { it.copy(frame = it.frame + length) })
    }

    /** کمی نوسان در زمان و شدت تا اجرا طبیعی‌تر شود. */
    @Synchronized fun humanize(random: java.util.Random = java.util.Random()) {
        stop(); remember()
        setAll(takes.flatten().map {
            it.copy(frame = max(0L, it.frame + random.nextInt(881) - 440),
                vel = (it.vel * (0.85f + random.nextFloat() * 0.3f)).coerceIn(0.1f, 1f))
        })
    }
    private var clock = 0L
    private var thread: Thread? = null

    @Volatile var fx = 0
    @Volatile var sustain = false                 // پدال
    @Volatile var onSound: ((Note) -> Unit)? = null // خروجی MIDI
    private fun sound(n: Note, hold: Long) { mixer.on(n.inst, n.pitch, n.vel, hold, n.fx, n.curve); onSound?.invoke(n) }
    fun hit(inst: Inst, pitch: Float, vel: Float = 1f, channel: Int = -1) {
        val curve = if (channel >= 0) arrayListOf(bends[channel]) else null
        live.add(Note(0, inst, pitch, vel, if (sustain) 32 else 0, fx, curve) to channel)
    }

    @Synchronized fun notes(): List<Note> = takes.flatten().sortedBy { it.frame }
    @Synchronized fun record() { stop(); current = ArrayList(); pos = if (countIn) -barFrames() else 0L; recording = true; playing = true }
    @Synchronized fun play() { stop(); pos = 0; playing = true }
    @Synchronized fun stop() {
        if (recording && current.isNotEmpty()) { remember(); takes.add(current) }
        recording = false; playing = false
    }
    @Synchronized fun canUndo() = history.isNotEmpty() || (recording && current.isNotEmpty())
    @Synchronized fun undo() {
        stop()
        if (history.isNotEmpty()) { val h = history.removeAt(history.lastIndex); takes.clear(); takes.addAll(h) }
    }

    @Synchronized private fun step(frames: Int) {
        while (true) {
            val (n, channel) = live.poll() ?: break
            if (channel >= 0) bending[channel] = n.curve
            sound(n, n.len * stepFrames())
            if (recording) current.add(n.copy(frame = max(0L, pos)))
        }
        bendClock += frames
        while (bendClock >= SR / 50) {
            bendClock -= SR / 50
            for (ch in 0..15) bending[ch]?.let { if (it.size < 200) it.add(bends[ch]) }
        }
        mixer.delayFrames = SR * 60 / bpm
        val beat = (SR * 60 / bpm).toLong()
        if (playing && pos < 0) { // شمارش قبل از ضبط
            if (Math.floorMod(pos, beat) < frames) mixer.on(Inst.DRUMS, 42f)
        } else if (metronome && (clock + frames) / beat != clock / beat) mixer.on(Inst.DRUMS, 42f)
        clock += frames
        if (playing) {
            var end = 0L
            for (take in takes) for (n in take) {
                if (n.frame >= pos && n.frame < pos + frames) sound(n, n.len * stepFrames())
                end = max(end, n.frame)
            }
            pos += frames
            if (recording && loop && takes.isNotEmpty() && pos >= songLength(takes.flatten())) {
                if (current.isNotEmpty()) { remember(); takes.add(current); current = ArrayList() }
                pos = 0
            }
            if (!recording) {
                if (loop && takes.isNotEmpty()) { if (pos >= songLength(takes.flatten())) pos = 0 }
                else if (pos > end) playing = false
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        thread = Thread {
            val min = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val b = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(SR)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setBufferSizeInBytes(max(min, 4096))
            if (Build.VERSION.SDK_INT >= 26) b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            val track = b.build()
            track.play()
            val block = ShortArray(256)
            val right = ShortArray(block.size)
            val both = ShortArray(block.size * 2)
            while (running) {
                step(block.size); mixer.render(block, block.size, right)
                for (i in block.indices) { both[i * 2] = block[i]; both[i * 2 + 1] = right[i] }
                track.write(both, 0, both.size)
            }
            track.stop(); track.release()
        }.also { it.start() }
    }

    fun playFrame(): Long = if (playing) pos else -1L

    fun release() { stop(); running = false; thread?.join(500); thread = null; live.clear() }

    fun exportWav(file: File, only: Inst? = null, side: Int = 0, effects: Boolean = true) {
        val all = notes()
        val notes = if (only == null) all else all.filter { it.inst == only }
        val total = (all.lastOrNull()?.frame ?: 0L) + SR * 3L   // همهٔ خروجی‌های جدا هم‌طول‌اند
        val data = ByteArrayOutputStream()
        val m = Mixer().also { it.copySettings(mixer); it.offline = true; it.side = side; it.delayFrames = SR * 60 / bpm
            if (effects) { it.liveFx = mixer.liveFx; it.liveDelay = mixer.liveDelay }; if (only != null) { it.mute.fill(false); it.solo.fill(false) } }
        val block = ShortArray(256)
        var p = 0L; var i = 0
        while (p < total) {
            while (i < notes.size && notes[i].frame < p + block.size) { val n = notes[i]; m.on(n.inst, n.pitch, n.vel, n.len * stepFrames(), n.fx, n.curve); i++ }
            m.render(block, block.size)
            for (s in block) { data.write(s.toInt() and 255); data.write(s.toInt() shr 8 and 255) }
            p += block.size
        }
        val pcm = data.toByteArray()
        if (fade) { // محو شدن ۲ ثانیه در آغاز و پایان
            val count = pcm.size / 2
            val ramp = min(SR * 2, count / 2)
            for (k in 0 until ramp) for (index in intArrayOf(k, count - 1 - k)) {
                val s = ((pcm[index * 2].toInt() and 255) or (pcm[index * 2 + 1].toInt() shl 8)) * k / ramp
                pcm[index * 2] = s.toByte(); pcm[index * 2 + 1] = (s shr 8).toByte()
            }
        }
        DataOutputStream(file.outputStream().buffered()).use { o ->
            fun le(v: Int) = o.writeInt(Integer.reverseBytes(v))
            fun le16(v: Int) = o.writeShort(java.lang.Short.reverseBytes(v.toShort()).toInt())
            o.writeBytes("RIFF"); le(36 + data.size()); o.writeBytes("WAVEfmt "); le(16)
            le16(1); le16(1); le(SR); le(SR * 2); le16(2); le16(16)
            o.writeBytes("data"); le(data.size()); o.write(pcm)
        }
    }

    /** خروجی MIDI. کانال ۲ با Pitch Bend ربع‌پرده (+۵۰ سنت) کوک می‌شود. */
    fun exportMidi(file: File) {
        val body = ByteArrayOutputStream()
        fun ev(delta: Long, vararg b: Int) {
            var v = delta.toInt(); val q = ArrayList<Int>(); q.add(v and 127); v = v shr 7
            while (v > 0) { q.add(0, v and 127 or 128); v = v shr 7 }
            q.forEach { body.write(it) }; b.forEach { body.write(it) }
        }
        val us = 60_000_000 / bpm
        ev(0, 0xFF, 0x51, 3, us shr 16 and 255, us shr 8 and 255, us and 255)
        val events = ArrayList<Pair<Long, IntArray>>()
        val pairs = listOf(0, 2, 4, 6, 10, 12, 14)
        val used = notes().map { it.inst }.distinct().filter { it != Inst.DRUMS }
        val channels = used.withIndex().associate { (i, inst) -> inst to pairs[min(i, pairs.lastIndex)] } +
            (Inst.DRUMS to 9)
        for ((inst, ch) in channels) if (inst != Inst.DRUMS) {
            events.add(0L to intArrayOf(0xC0 + ch, inst.gm))
            events.add(0L to intArrayOf(0xC0 + ch + 1, inst.gm))
            events.add(0L to intArrayOf(0xE0 + ch + 1, 0, 0x50))
        }
        for (n in notes()) {
            val tick = n.frame * bpm * 480 / (60L * SR)
            val key = floor(n.pitch).toInt().coerceIn(0, 127)
            var ch = channels.getValue(n.inst)
            if (n.pitch - key > 0.25f && n.inst != Inst.DRUMS) ch += 1
            events.add(tick to intArrayOf(0x90 + ch, key, (96 * n.vel).toInt().coerceIn(1, 127)))
            events.add(tick + (if (n.len > 0) n.len * 120L else 240L) to intArrayOf(0x80 + ch, key, 0))
        }
        var prev = 0L
        for ((t, b) in events.sortedBy { it.first }) { ev(t - prev, *b); prev = t }
        ev(0, 0xFF, 0x2F, 0)
        DataOutputStream(file.outputStream()).use {
            it.writeBytes("MThd"); it.writeInt(6); it.writeShort(0); it.writeShort(1); it.writeShort(480)
            it.writeBytes("MTrk"); it.writeInt(body.size()); it.write(body.toByteArray())
        }
    }
}
