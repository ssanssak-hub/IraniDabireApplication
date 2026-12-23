package com.example.persianfontkeyboard.assistant

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/** تشخیص فرمت فایل مدل از روی سربرگ، باز کردن zip و شرح توانایی‌ها (بدون اندروید). */
object ModelInfo {
    const val GGUF = "GGUF"
    const val LITERT = "LiteRT-LM"

    fun format(file: File): String? = file.inputStream().use { format(head(it)) }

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
     * مدل را (خام یا داخل zip) در [out] می‌نویسد و نام آن را برمی‌گرداند؛ null یعنی مدلی نبود.
     * نام‌های داخل zip هرگز مسیر خروجی نمی‌شوند، پس «zip slip» ممکن نیست.
     */
    fun extract(input: InputStream, name: String, out: File, depth: Int = 0): String? {
        val source = BufferedInputStream(input, 1 shl 16)
        source.mark(16)
        val head = head(source)
        source.reset()
        if (format(head) != null) {
            out.outputStream().use { source.copyTo(it, 1 shl 16) }
            return name
        }
        if (!head.startsWith("PK") || depth > 1) return null
        val zip = ZipInputStream(source)
        while (true) {
            val entry = zip.nextEntry ?: return null
            // mmproj فقط بخش تصویر مدل است، خودش مدل گفت‌وگو نیست
            if (entry.isDirectory || "mmproj" in entry.name.lowercase()) continue
            extract(zip, entry.name.substringAfterLast('/'), out, depth + 1)?.let { return it }
        }
    }

    /** فقط مدل‌های litertlm چندرسانه‌ای (Gemma 4 و 3n) تصویر را مستقیم می‌گیرند. */
    fun seesImages(id: String, name: String) = id == "gemma4-e2b" || id == "gemma4-e4b" ||
        id == "custom" && name.endsWith(".litertlm") && Regex("gemma-?4|gemma-?3n|fastvlm").containsMatchIn(name.lowercase())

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
