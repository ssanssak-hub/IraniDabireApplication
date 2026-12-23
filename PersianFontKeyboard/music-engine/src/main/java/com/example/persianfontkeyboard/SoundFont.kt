package com.example.persianfontkeyboard

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.pow

/** خوانندهٔ سبک SF2. نمونه‌ها با memory-map خوانده می‌شوند و حافظهٔ برنامه را پر نمی‌کنند. */
class SoundFont(file: File) {
    private val path = file.path
    class Region(val start: Int, val end: Int, val loopStart: Int, val loopEnd: Int, val loop: Boolean,
                 val rate: Int, val root: Float, val gain: Float,
                 val data: (Int) -> Float)

    private val map: ByteBuffer = RandomAccessFile(file, "r").use {
        it.channel.map(FileChannel.MapMode.READ_ONLY, 0, it.length()).order(ByteOrder.LITTLE_ENDIAN)
    }
    private val chunks = HashMap<String, Pair<Int, Int>>() // شناسه -> (جای شروع، اندازه)

    init {
        require(id(0) == "RIFF" && id(8) == "sfbk") { "not sf2" }
        scan(12, map.limit())
        for (c in listOf("smpl", "phdr", "pbag", "pgen", "inst", "ibag", "igen", "shdr")) require(c in chunks) { c }
    }

    private fun id(at: Int) = String(ByteArray(4) { map.get(at + it) })
    private fun scan(from: Int, to: Int) {
        var p = from
        while (p + 8 <= to) {
            val size = map.getInt(p + 4)
            if (size < 0 || p + 8L + size > to) break
            if (id(p) == "LIST") scan(p + 12, p + 8 + size) else chunks[id(p)] = (p + 8) to size
            p += 8 + size + (size and 1)
        }
    }

    private fun u16(chunk: String, rec: Int, size: Int, off: Int) =
        map.getShort(chunks.getValue(chunk).first + rec * size + off).toInt() and 0xFFFF

    /** ناحیه‌های یک bag: جدول ژنراتورها، با ادغام ناحیهٔ سراسری. */
    private fun zones(bag: String, gen: String, first: Int, last: Int, terminal: Int): List<Map<Int, Int>> {
        var global = emptyMap<Int, Int>()
        val out = ArrayList<Map<Int, Int>>()
        for (z in first until last) {
            val g = HashMap<Int, Int>()
            for (i in u16(bag, z, 4, 0) until u16(bag, z + 1, 4, 0)) g[u16(gen, i, 4, 0)] = u16(gen, i, 4, 2)
            if (terminal in g) out.add(global + g) else if (z == first) global = g
        }
        return out
    }

    private fun inRange(g: Map<Int, Int>, op: Int, v: Int) = g[op]?.let { v >= (it and 255) && v <= (it shr 8) } ?: true
    private fun signed(g: Map<Int, Int>, op: Int) = (g[op] ?: 0).toShort().toInt()

    // نت تکراری دوباره در فایل جستجو نمی‌شود تا صدا نپرد
    private val cache = java.util.concurrent.ConcurrentHashMap<List<Int>, List<Region>>()

    fun regions(bank: Int, program: Int, key: Int, vel: Int): List<Region> {
        val id = listOf(bank, program, key, vel / 16)
        cache[id]?.let { return it }
        var ready = true
        val found = find(bank, program, key, vel) { ready = false }
        if (ready) cache[id] = found
        return found
    }

    /** هنگام خروجی گرفتن، رمزگشایی SF3 منتظر می‌ماند. */
    @Volatile var blocking = false

    private fun find(bank: Int, program: Int, key: Int, vel: Int, notReady: () -> Unit): List<Region> {
        val count = chunks.getValue("phdr").second / 38 - 1
        val preset = (0 until count).firstOrNull { u16("phdr", it, 38, 20) == program && u16("phdr", it, 38, 22) == bank }
            ?: return emptyList()
        val out = ArrayList<Region>()
        for (pz in zones("pbag", "pgen", u16("phdr", preset, 38, 24), u16("phdr", preset + 1, 38, 24), 41)) {
            if (!inRange(pz, 43, key) || !inRange(pz, 44, vel)) continue
            val n = pz.getValue(41)
            for (z in zones("ibag", "igen", u16("inst", n, 22, 20), u16("inst", n + 1, 22, 20), 53)) {
                if (!inRange(z, 43, key) || !inRange(z, 44, vel)) continue
                val h = chunks.getValue("shdr").first + z.getValue(53) * 46
                fun addr(at: Int, fine: Int, coarse: Int) = map.getInt(h + at) + signed(z, fine) + 32768 * signed(z, coarse)
                val root = z[58]?.takeIf { it <= 127 } ?: (map.get(h + 40).toInt() and 255)
                val tune = signed(z, 51) + signed(pz, 51) + (signed(z, 52) + signed(pz, 52) + map.get(h + 41)) / 100f
                val att = signed(z, 48) + signed(pz, 48)
                val gain = 10.0.pow(-att.coerceAtLeast(0) * 0.4 / 200).toFloat()
                val loop = ((z[54] ?: 0) and 1) == 1
                val rate = map.getInt(h + 36)
                if (map.getShort(h + 44).toInt() and 0x10 != 0) { // SF3: نمونهٔ Ogg Vorbis
                    val from = map.getInt(h + 20); val to = map.getInt(h + 24)
                    val pcm = Samples.get("$path:$from", blocking) {
                        val (at, _) = chunks.getValue("smpl")
                        val bytes = ByteArray(to - from) { map.get(at + from + it) }
                        val temp = File.createTempFile("sf3", ".ogg")
                        try { temp.writeBytes(bytes); Samples.decode(temp, rate) } finally { temp.delete() }
                    }
                    if (pcm == null) { notReady(); continue }
                    out.add(Region(0, pcm.size, map.getInt(h + 28), map.getInt(h + 32), loop, rate, root - tune, gain,
                        Samples.reader(pcm)))
                } else out.add(Region(addr(20, 0, 4), addr(24, 1, 12), addr(28, 2, 45), addr(32, 3, 50),
                    loop, rate, root - tune, gain, ::sample))
                if (out.size == 2) return out
            }
        }
        return out
    }

    fun sample(index: Int): Float {
        val (at, size) = chunks.getValue("smpl")
        return if (index < 0 || index * 2 + 1 >= size) 0f else map.getShort(at + index * 2) / 32768f
    }
}

/** رمزگشایی نمونه‌های فشرده در پس‌زمینه، تا پخش زنده گیر نکند. */
object Samples {
    /** (فایل، نرخ نمونه) -> PCM تک‌کاناله؛ برنامه آن را با FFmpeg پر می‌کند. */
    @Volatile var decode: (File, Int) -> ShortArray = { _, _ -> ShortArray(0) }
    private val cache = java.util.concurrent.ConcurrentHashMap<String, ShortArray>()
    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it).apply { isDaemon = true } }
    private val queued = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun get(id: String, wait: Boolean, load: () -> ShortArray): ShortArray? {
        cache[id]?.let { return it }
        if (wait) return load().also { cache[id] = it }
        if (queued.add(id)) worker.execute { try { cache[id] = load() } catch (_: Throwable) {} finally { queued.remove(id) } }
        return null
    }

    fun reader(pcm: ShortArray): (Int) -> Float = { if (it >= 0 && it < pcm.size) pcm[it] / 32768f else 0f }
}

/** ساز SFZ: یک فایل متنی به‌همراه نمونه‌های صوتی کنار آن. */
class SfzBank(private val file: File) {
    private val zones = ArrayList<Map<String, String>>()

    init {
        var global = emptyMap<String, String>(); var group = emptyMap<String, String>()
        var control = emptyMap<String, String>(); var header = ""; var current = HashMap<String, String>()
        fun close() {
            when (header) {
                "control" -> control = current
                "global" -> { global = current; group = emptyMap() }
                "group" -> group = current
                "region" -> zones.add(control + global + group + current)
            }
            current = HashMap()
        }
        val defines = HashMap<String, String>()
        fun expand(source: File, depth: Int): String = source.also { require(it.length() < 4_000_000) { "sfz too big" } }.readLines().filter { it.isNotBlank() }.joinToString(" ") { raw ->
            var line = raw.substringBefore("//").trim()
            val define = Regex("#define\\s+(\\$\\w+)\\s+(\\S+)").find(line)
            if (define != null) { defines[define.groupValues[1]] = define.groupValues[2]; "" }
            else {
                for ((k, v) in defines.entries.sortedByDescending { it.key.length }) line = line.replace(k, v)
                val include = Regex("#include\\s+\"(.+?)\"").find(line)
                if (include != null && depth < 8)
                    expand(File(file.parentFile, include.groupValues[1].replace('\\', '/')), depth + 1)
                else line
            }
        }
        val text = expand(file, 0)
        // مقدار sample ممکن است فاصله داشته باشد؛ تا opcode یا سرتیتر بعدی ادامه دارد
        for (m in Regex("<(\\w+)>|(\\w+)=(.*?)(?=\\s+\\w+=|\\s*<|\\s*$)").findAll(text)) {
            if (m.groupValues[1].isNotEmpty()) { close(); header = m.groupValues[1] }
            else current[m.groupValues[2]] = m.groupValues[3].trim()
        }
        close()
        require(zones.isNotEmpty()) { "empty sfz" }
    }

    private val noteName = Regex("([a-gA-G])([#b]?)(-?\\d)")

    private fun key(s: String?): Int? {
        if (s == null) return null
        s.toIntOrNull()?.let { return it }
        val m = noteName.matchEntire(s) ?: return null
        val (n, a, o) = m.destructured
        val base = intArrayOf(9, 11, 0, 2, 4, 5, 7)[n.lowercase()[0] - 'a']
        return (o.toInt() + 1) * 12 + base + if (a == "#") 1 else if (a == "b") -1 else 0
    }

    fun regions(pitch: Int, vel: Int, wait: Boolean): List<SoundFont.Region> {
        val out = ArrayList<SoundFont.Region>()
        for (z in zones) {
            val one = key(z["key"])
            if (pitch < (key(z["lokey"]) ?: one ?: 0) || pitch > (key(z["hikey"]) ?: one ?: 127)) continue
            if (vel < (z["lovel"]?.toIntOrNull() ?: 0) || vel > (z["hivel"]?.toIntOrNull() ?: 127)) continue
            val name = ((z["default_path"] ?: "") + (z["sample"] ?: continue)).replace('\\', '/')
            val source = File(file.parentFile, name)
            if (!source.isFile) continue
            val pcm = Samples.get(source.path, wait) { Samples.decode(source, 44100) } ?: continue
            val root = (key(z["pitch_keycenter"]) ?: one ?: 60) - (z["transpose"]?.toIntOrNull() ?: 0) -
                (z["tune"]?.toFloatOrNull() ?: 0f) / 100f
            val gain = 10.0.pow((z["volume"]?.toDoubleOrNull() ?: 0.0) / 20).toFloat()
            val loop = z["loop_mode"]?.startsWith("loop") == true
            out.add(SoundFont.Region(0, pcm.size, z["loop_start"]?.toIntOrNull() ?: 0,
                z["loop_end"]?.toIntOrNull() ?: pcm.size, loop, 44100, root, gain, Samples.reader(pcm)))
            if (out.size == 2) break
        }
        return out
    }
}
