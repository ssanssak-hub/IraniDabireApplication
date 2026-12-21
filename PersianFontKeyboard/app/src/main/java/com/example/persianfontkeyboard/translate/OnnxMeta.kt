package com.example.persianfontkeyboard.translate

import java.io.File
import java.io.RandomAccessFile

/**
 * خواندن «متادیتای» (metadata_props) یک فایل ONNX، بدون بارگذاری مدل.
 *
 * چرا لازم است: sherpa-onnx وقتی متادیتای لازم در مدل نباشد یا نوع مدل را نشناسد، به‌جای خطا، مستقیم
 * `_Exit(-1)` صدا می‌زند؛ یعنی کل برنامه بی‌صدا بسته می‌شود و هیچ try/catch جاوایی جلویش را نمی‌گیرد
 * (کرشی که با مدل‌هایی مثل Shenava هنگام «ترجمهٔ زنده» رخ می‌داد). با خواندن متادیتا پیش از ساخت تشخیص‌گر
 * می‌فهمیم مدل برای sherpa قابل‌بارگذاری هست یا نه و به‌جای کرش، پیام روشن نشان می‌دهیم.
 *
 * فقط فیلدهای سطح‌بالای protobuf پیمایش می‌شوند و بخش‌های بزرگ (graph) با seek رد می‌شوند؛ پس روی فایل‌های
 * چندصد مگابایتی هم در چند میلی‌ثانیه تمام می‌شود.
 */
internal object OnnxMeta {

    /** فیلد metadata_props در ModelProto. */
    private const val F_METADATA = 14

    /** فیلد graph در ModelProto (برای اطمینان از اینکه فایل واقعاً ONNX است). */
    private const val F_GRAPH = 7

    private const val MAX_ENTRY_BYTES = 4 * 1024 * 1024L

    /**
     * کلید→مقدار متادیتا. null یعنی فایل خوانده نشد یا ONNX نیست (پس نمی‌شود دربارهٔ آن قضاوت کرد و
     * نباید مدل را رد کرد)؛ نقشهٔ خالی یعنی ONNX معتبر است ولی متادیتا ندارد.
     */
    fun read(file: File): Map<String, String>? = try {
        if (!file.isFile || file.length() < 8) null else parse(file)
    } catch (_: Throwable) {
        null
    }

    private fun parse(file: File): Map<String, String>? {
        RandomAccessFile(file, "r").use { raf ->
            val len = raf.length()
            val out = LinkedHashMap<String, String>()
            var pos = 0L
            var seenGraph = false
            var fields = 0
            while (pos < len) {
                if (++fields > 200_000) return null
                raf.seek(pos)
                val tag = varint(raf) ?: return null
                pos = raf.filePointer
                val field = (tag.first ushr 3).toInt()
                val wire = (tag.first and 7L).toInt()
                if (field <= 0) return null
                when (wire) {
                    0 -> {
                        varint(raf) ?: return null
                        pos = raf.filePointer
                    }
                    1 -> pos += 8
                    5 -> pos += 4
                    2 -> {
                        val l = varint(raf)?.first ?: return null
                        pos = raf.filePointer
                        if (l < 0 || pos + l > len) return null
                        if (field == F_GRAPH) seenGraph = true
                        if (field == F_METADATA) {
                            if (l > MAX_ENTRY_BYTES) return null
                            val buf = ByteArray(l.toInt())
                            raf.seek(pos)
                            raf.readFully(buf)
                            entry(buf)?.let { out[it.first] = it.second }
                        }
                        pos += l
                    }
                    else -> return null
                }
            }
            if (pos != len || !seenGraph) return null
            return out
        }
    }

    /** یک عدد varint از جریان؛ (مقدار، تعداد بایت‌ها) یا null اگر فایل ناقص باشد. */
    private fun varint(raf: RandomAccessFile): Pair<Long, Int>? {
        var result = 0L
        var shift = 0
        var count = 0
        while (shift < 64) {
            val b = raf.read()
            if (b < 0) return null
            count++
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return Pair(result, count)
            shift += 7
        }
        return null
    }

    /** StringStringEntryProto: key = فیلد ۱، value = فیلد ۲. */
    private fun entry(b: ByteArray): Pair<String, String>? {
        var i = 0
        var key: String? = null
        var value = ""
        while (i < b.size) {
            var tag = 0L
            var shift = 0
            while (true) {
                if (i >= b.size || shift >= 64) return null
                val x = b[i++].toInt() and 0xFF
                tag = tag or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) break
                shift += 7
            }
            val field = (tag ushr 3).toInt()
            val wire = (tag and 7L).toInt()
            if (wire != 2) return null
            var l = 0L
            shift = 0
            while (true) {
                if (i >= b.size || shift >= 64) return null
                val x = b[i++].toInt() and 0xFF
                l = l or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) break
                shift += 7
            }
            if (l < 0 || i + l > b.size) return null
            val s = String(b, i, l.toInt(), Charsets.UTF_8)
            i += l.toInt()
            if (field == 1) key = s else if (field == 2) value = s
        }
        return key?.let { Pair(it, value) }
    }
}
