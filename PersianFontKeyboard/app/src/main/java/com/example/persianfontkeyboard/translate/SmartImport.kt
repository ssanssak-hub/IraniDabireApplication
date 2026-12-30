package com.example.persianfontkeyboard.translate

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechPacks
import com.example.persianfontkeyboard.assistant.AiModel
import kotlinx.coroutines.CancellationException
import java.io.FilterInputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream
import java.util.zip.ZipInputStream

/**
 * وارد کردن دستی فایل‌هایی که کاربر از GitHub / Hugging Face و جاهای دیگر گرفته است:
 * نوع هر فایل تشخیص داده می‌شود و به موتور خودش سپرده می‌شود. فقط قالب‌هایی که برنامه موتورشان را دارد.
 */
object SmartImport {
    const val ACTION_IMPORT = "translate.IMPORT_TEXT_DATA"

    enum class Kind { TINY, SPEECH, AI, TEXT, ZIP, UNSUPPORTED }

    class Result(val report: List<String>, val textData: List<Uri>)

    /** نوع فایل از روی نام (پسوند .gz کنار گذاشته می‌شود). */
    fun kindOf(fileName: String): Kind {
        // «name (1).ext» که مرورگر می‌سازد
        val n = fileName.lowercase().replace(Regex(""" ?\(\d+\)"""), "")
        val base = n.removeSuffix(".gz")
        return when {
            base.endsWith(".ttpack") -> Kind.TINY
            base.startsWith("tinylid") || base.endsWith(".tpar") -> Kind.UNSUPPORTED
            base.endsWith(".tzf") || "silero_vad" in base -> Kind.SPEECH
            base.startsWith("ggml-") && base.endsWith(".bin") -> Kind.SPEECH
            base.endsWith(".gguf") || base.endsWith(".litertlm") -> Kind.AI
            n.endsWith(".tar.gz") || n.endsWith(".tar.xz") || n.endsWith(".tgz") -> Kind.AI
            base.substringAfterLast('.', "") in PackParser.EXTENSIONS -> Kind.TEXT
            n.endsWith(".zip") -> Kind.ZIP
            else -> Kind.UNSUPPORTED
        }
    }

    /** zip از روی محتوایش: tinytranslate، مدل Vosk، مدل هوش مصنوعی یا دادهٔ ترجمه. */
    fun zipKind(entries: List<String>): Kind {
        val names = entries.map { it.substringAfterLast('/').lowercase() }
        return when {
            names.any { it.removeSuffix(".gz").endsWith(".ttpack") } -> Kind.TINY
            names.any { it == "final.mdl" } -> Kind.SPEECH
            names.any { it.endsWith(".gguf") || it.endsWith(".litertlm") || it == "genai_config.json" } -> Kind.AI
            names.any { it == "tokens.txt" || it.endsWith(".onnx") } -> Kind.UNSUPPORTED
            names.any { kindOf(it) == Kind.TEXT } -> Kind.TEXT
            else -> Kind.UNSUPPORTED
        }
    }

    private fun unsupported(name: String) = AppLang.t(
        "⚠ $name: برنامه موتوری برای این قالب ندارد (مثلاً safetensors، PyTorch، مدل‌های Marian/CTranslate2 یا ONNX تکی). مدل‌های sherpa را از «مدل‌های گفتاری بیشتر» نصب کنید.",
        "⚠ $name: the app has no engine for this format (e.g. safetensors, PyTorch, Marian/CTranslate2 or a lone ONNX file). Install sherpa models via “More speech models”."
    )

    private fun displayName(c: Context, uri: Uri): String {
        c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0)?.let { n -> return n }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /** روی نخ پس‌زمینه صدا بزنید. */
    suspend fun run(c: Context, uris: List<Uri>): Result {
        val report = ArrayList<String>()
        val text = ArrayList<Uri>()
        for (uri in uris) {
            var name = "file"
            try {
                name = displayName(c, uri)
                fun open(): InputStream = c.contentResolver.openInputStream(uri) ?: error("cannot open $name")
                var kind = kindOf(name)
                if (kind == Kind.ZIP) {
                    val entries = ArrayList<String>()
                    ZipInputStream(open().buffered()).use { z ->
                        while (entries.size < 2000) entries.add((z.nextEntry ?: break).name)
                    }
                    kind = zipKind(entries)
                }
                when (kind) {
                    Kind.TINY -> if (name.lowercase().endsWith(".zip")) {
                        ZipInputStream(open().buffered()).use { z ->
                            while (true) {
                                val e = z.nextEntry ?: break
                                val inner = e.name.substringAfterLast('/')
                                if (e.isDirectory || kindOf(inner) != Kind.TINY) continue
                                // importPack جریان را می‌بندد؛ خود zip باید برای فایل بعدی باز بماند
                                val entry = object : FilterInputStream(z) { override fun close() {} }
                                try {
                                    report.add("✅ tinytranslate: " + TinyTranslatePacks.importPack(c, inner) { entry })
                                } catch (ce: CancellationException) {
                                    throw ce
                                } catch (ex: Exception) {
                                    report.add("⚠ " + (ex.message ?: inner))
                                }
                            }
                        }
                    } else {
                        report.add("✅ tinytranslate: " + TinyTranslatePacks.importPack(c, name) { open() })
                    }
                    Kind.SPEECH -> open().use { raw ->
                        // silero/tzf فشرده پیش از نصب باز می‌شوند (مثل دانلود داخل برنامه)
                        val gz = name.lowercase().endsWith(".gz") && !name.lowercase().endsWith(".tar.gz")
                        val input = if (gz) GZIPInputStream(raw) else raw
                        val o = SpeechPacks.importStream(c, if (gz) name.dropLast(3) else name, input)
                        report.add((if (o.ok) "✅ " else "⚠ ") + name + ": " + o.message)
                    }
                    Kind.AI -> open().use { report.add(name + ": " + AiModel.install(c, it, name)) }
                    Kind.TEXT -> text.add(uri)
                    Kind.ZIP, Kind.UNSUPPORTED -> report.add(unsupported(name))
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                report.add("⚠ $name: " + (e.message ?: e.javaClass.simpleName))
            }
        }
        return Result(report, text)
    }
}
