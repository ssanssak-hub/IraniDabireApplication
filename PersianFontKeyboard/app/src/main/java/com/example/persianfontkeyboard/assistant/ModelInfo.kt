package com.example.persianfontkeyboard.assistant

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/** تشخیص فرمت فایل مدل از روی سربرگ، باز کردن zip و شرح توانایی‌ها (بدون اندروید). */
object ModelInfo {
    const val GGUF = "GGUF"
    const val LITERT = "LiteRT-LM"
    const val ONNX = "ONNX"
    /** فایلی که نشان می‌دهد پوشه یک مدل ONNX GenAI است. */
    const val ONNX_CONFIG = "genai_config.json"

    fun format(file: File): String? =
        if (file.isDirectory) ONNX.takeIf { File(file, ONNX_CONFIG).isFile }
        else file.inputStream().use { format(head(it)) }

    /**
     * قالب‌هایی که موتوری برای اجرایشان در برنامه نیست: دلیل و راه جایگزین، یا null.
     * [names]: نام فایل انتخاب‌شده و فایل‌های داخل بسته یا پوشه.
     */
    fun unsupported(names: List<String>): String? {
        val all = names.map { it.lowercase() }
        fun has(vararg ext: String) = all.any { n -> ext.any { n.endsWith(it) } }
        return when {
            has(".safetensors") && all.any { "awq" in it } ->
                "مدل AWQ برای کارت گرافیک رایانه ساخته شده و روی گوشی اجرا نمی‌شود. نسخهٔ GGUF (Q4_K_M) همین مدل را بگیرید."
            has(".safetensors") ->
                "فایل SafeTensors فقط وزن‌های مدل است و مستقیم اجرا نمی‌شود. نسخهٔ GGUF یا litertlm همین مدل را بگیرید، " +
                    "یا روی رایانه با convert_hf_to_gguf.py (از llama.cpp) به GGUF تبدیل کنید."
            has(".engine", ".trt", ".plan") ->
                "موتور TensorRT فقط روی کارت گرافیک NVIDIA کار می‌کند و روی گوشی اجرا نمی‌شود."
            has(".pte") -> "مدل ExecuTorch (‎.pte) هنوز پشتیبانی نمی‌شود. نسخهٔ litertlm یا GGUF همین مدل را بگیرید."
            has(".tflite", ".task") ->
                "فایل ‎.tflite یا ‎.task تنها برای گفت‌وگو کافی نیست. نسخهٔ litertlm (قالب تازهٔ TFLite برای مدل‌های زبانی) را بگیرید."
            has(".onnx") ->
                "فایل ONNX تنها کافی نیست: توکن‌ساز و genai_config.json هم لازم است. کل پوشهٔ مدل یا zip آن را اضافه کنید."
            else -> null
        }
    }

    private fun head(input: InputStream): String {
        val bytes = ByteArray(8)
        var n = 0
        while (n < 8) { val r = input.read(bytes, n, 8 - n); if (r < 0) break; n += r }
        return String(bytes, 0, n, Charsets.ISO_8859_1)
    }

    private fun format(head: String) = when {
        head.startsWith("GGUF") -> GGUF
        head == "LITERTLM" -> LITERT
        else -> null
    }

    /**
     * مدل را (خام، داخل zip، یا فشرده با gz/bz2/xz و tar) در [out] می‌نویسد و نام آن را برمی‌گرداند؛ null یعنی مدلی نبود.
     * فایل‌های دیگرِ بسته (برای مدل ONNX) با نام خالی از مسیر در [stage] ریخته می‌شوند، پس «zip slip» ممکن نیست.
     */
    fun extract(input: InputStream, name: String, out: File, depth: Int = 0, stage: File? = null): String? {
        val source = BufferedInputStream(input, 1 shl 16)
        source.mark(16)
        val head = head(source)
        source.reset()
        if (format(head) != null) {
            out.outputStream().use { source.copyTo(it, 1 shl 16) }
            return name
        }
        if (depth > 1) return null
        val unpacked = when {
            head.startsWith("\u001f\u008b") -> GZIPInputStream(source)
            head.startsWith("BZh") -> BZip2CompressorInputStream(source)
            head.startsWith("\u00fd7zXZ") -> XZCompressorInputStream(source)
            else -> null
        }
        if (unpacked != null) return extractTar(BufferedInputStream(unpacked, 1 shl 16), name.substringBeforeLast('.'), out, depth, stage)
        // tar بدون فشرده‌سازی
        if (name.endsWith(".tar", true)) return extractTar(source, name, out, depth, stage)
        if (!head.startsWith("PK")) return null
        val zip = ZipInputStream(source)
        while (true) {
            val entry = zip.nextEntry ?: return null
            // mmproj فقط بخش تصویر مدل است، خودش مدل گفت‌وگو نیست
            if (entry.isDirectory || "mmproj" in entry.name.lowercase()) continue
            member(zip, entry.name, out, depth, stage)?.let { return it }
        }
    }

    private fun member(input: InputStream, path: String, out: File, depth: Int, stage: File?): String? {
        val name = path.substringAfterLast('/')
        val source = BufferedInputStream(input, 1 shl 16)
        source.mark(16)
        val head = head(source)
        source.reset()
        val archive = listOf(".zip", ".tar", ".gz", ".tgz", ".xz", ".bz2").any { name.endsWith(it, true) }
        if (stage == null || format(head) != null || archive) return extract(source, name, out, depth + 1, stage)
        if (name.isEmpty() || name == "." || name == "..") return null
        val file = File(stage, name)
        if (name == ONNX_CONFIG && file.exists()) throw java.io.IOException("بسته بیش از یک مدل ONNX دارد؛ فقط یک نسخه را بگذارید")
        file.outputStream().use { source.copyTo(it, 1 shl 16) }
        return null
    }

    private fun extractTar(source: BufferedInputStream, name: String, out: File, depth: Int, stage: File?): String? {
        source.mark(512)
        val block = ByteArray(512)
        var n = 0
        while (n < block.size) { val r = source.read(block, n, block.size - n); if (r < 0) break; n += r }
        source.reset()
        // فقط یک فایل فشرده (مثل model.gguf.gz)
        if (n < 262 || String(block, 257, 5, Charsets.ISO_8859_1) != "ustar") return extract(source, name, out, depth + 1, stage)
        val tar = TarArchiveInputStream(source)
        while (true) {
            val entry = tar.nextEntry ?: return null
            if (!entry.isFile || "mmproj" in entry.name.lowercase()) continue
            member(tar, entry.name, out, depth, stage)?.let { return it }
        }
    }

    /** فقط مدل‌های litertlm چندرسانه‌ای (Gemma 4 و 3n) تصویر را مستقیم می‌گیرند. */
    fun seesImages(id: String, name: String) = id == "gemma4-e2b" || id == "gemma4-e4b" ||
        id.startsWith("custom") && name.endsWith(".litertlm") && Regex("gemma-?4|gemma-?3n|fastvlm").containsMatchIn(name.lowercase())

    /** توانایی‌ها؛ برای مدل دستی فقط حدس از روی نام فایل است. */
    fun capabilities(id: String, name: String): String {
        val n = name.lowercase()
        val persian = when (id) {
            "qwen3-06b" -> "✅ ساده"
            "qwen25-15b" -> "✅ متوسط"
            "gemma4-e2b" -> "✅ خوب"
            else -> if (listOf("gemma-3", "gemma-4", "gemma3", "gemma4", "qwen", "aya", "persian", "dorna", "maral").any { it in n })
                "✅ احتمالاً (از روی نام)" else "❔ نامعلوم؛ با «آزمایش» بسنجید"
        }
        val image = if (seesImages(id, name)) "✅ خود تصویر را می‌بیند" else "⚠ فقط نوشته‌های لاتین داخل تصویر"
        return "متن: ✅\nفارسی: $persian\nتصویر: $image\nصدا و فیلم: ✅ با موتور صدا به متن"
    }
}
