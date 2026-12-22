package com.example.persianfontkeyboard.assistant

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.io.InputStream
import java.security.MessageDigest

/** فایل مدل: دانلود با توقف و ادامه یا افزودن دستی، بررسی سلامت و حذف. */
/** مدل‌های قابل دانلود؛ هر کدام به یک نسخهٔ ثابت و هش آن قفل است. */
class ModelChoice(val file: String, val url: String, val approxBytes: Long, val minRam: Long, val sha256: String)

object AiModel {
    val SMALL = ModelChoice(
        "Qwen3-0.6B.part",
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        343_490_560L, 3_000_000_000L, "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0"
    )
    val LARGE = ModelChoice(
        "Qwen2.5-1.5B.part",
        "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/5e6e7a58d03777898b31330a15d2e0a5a9107de3/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        1_600_000_000L, 5_000_000_000L, "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e"
    )
    const val GEMMA_PAGE = "https://huggingface.co/litert-community/Gemma3-1B-IT"

    fun file(c: Context) = File(c.filesDir, "ai_model/model.litertlm")

    @Volatile private var paused = false
    @Volatile private var running: Thread? = null
    @Volatile private var message = ""
    @Volatile private var total = 0L
    private var current = SMALL
    private fun part(c: Context, m: ModelChoice = current) = File(c.filesDir, "ai_model/${m.file}")

    /** شروع یا ادامه از جایی که مانده (HTTP Range). تا وقتی برنامه باز است ادامه دارد. */
    fun download(c: Context, model: ModelChoice, wifiOnly: Boolean): String {
        AiRuntime.unsupported(c)?.let { return it }
        val info = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        if (info.totalMem < model.minRam) return "رم این گوشی برای این مدل کم است؛ مدل کوچک‌تر را بگیرید"
        if (running?.isAlive == true) return status(c)
        current = model
        total = model.approxBytes
        val part = part(c)
        if (c.filesDir.usableSpace < model.approxBytes * 2 - part.length() + 100_000_000) return "فضای خالی کافی نیست"
        paused = false
        message = ""
        running = Thread { message = runCatching { fetch(c, model, part, wifiOnly) }.getOrElse { "دانلود قطع شد؛ «ادامه» را بزنید" } }
            .also { it.start() }
        return "دانلود شروع شد؛ «وضعیت» را برای پیشرفت بزنید"
    }

    private fun fetch(c: Context, model: ModelChoice, part: File, wifiOnly: Boolean): String {
        val network = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun metered() = wifiOnly && network.isActiveNetworkMetered
        if (metered()) return "به وای‌فای وصل نیستید"
        part.parentFile?.mkdirs()
        val connection = java.net.URL(model.url).openConnection() as HttpURLConnection
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        val have = part.length()
        if (have > 0) connection.setRequestProperty("Range", "bytes=$have-")
        try {
            val code = connection.responseCode
            // 416: چیزی برای ادامه نمانده؛ هش درستی فایل را تعیین می‌کند
            if (code != 416) {
                if (code != 200 && code != 206) return "دانلود ناموفق (کد $code)"
                val length = connection.contentLengthLong
                if (length > 0) total = if (code == 206) have + length else length
                connection.inputStream.use { input ->
                    FileOutputStream(part, code == 206).use { out ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) {
                            if (paused) return "متوقف شد"
                            if (metered()) return "وای‌فای قطع شد؛ متوقف شد"
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                        }
                    }
                }
                if (length > 0 && part.length() < total) return "دانلود ناتمام ماند؛ «ادامه» را بزنید"
            }
        } finally {
            connection.disconnect()
        }
        val result = part.inputStream().use { install(c, it, model.sha256) }
        part.delete()
        return result
    }

    fun pause(): String {
        paused = true
        return "متوقف شد؛ بعداً «دانلود / ادامه» را بزنید"
    }

    fun status(c: Context): String {
        val percent = if (total > 0) part(c).length() * 100 / total else 0
        return when {
            running?.isAlive == true -> "در حال دانلود: $percent٪"
            file(c).exists() -> "مدل نصب است (${file(c).length() / 1_000_000} مگابایت)"
            listOf(SMALL, LARGE).any { part(c, it).exists() } -> "$message دانلود ناتمام هست؛ دکمهٔ همان مدل را بزنید"
            else -> message.ifEmpty { "مدلی نصب نیست" }
        }
    }

    /** کپی امن؛ سربرگ قالب و (برای دانلود) هش بررسی می‌شود. */
    fun install(c: Context, input: InputStream, sha256: String? = null): String {
        val target = file(c)
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            part.outputStream().use { out ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    digest.update(buffer, 0, n)
                    out.write(buffer, 0, n)
                }
            }
            val magic = ByteArray(8)
            val read = part.inputStream().use { it.read(magic) }
            if (read < 8 || String(magic) != "LITERTLM") return "این فایل مدل .litertlm نیست"
            if (sha256 != null && digest.digest().joinToString("") { "%02x".format(it) } != sha256) return "فایل خراب است؛ دوباره دانلود کنید"
            AiRuntime.executor.submit { AiRuntime.unload() }.get()
            return if (part.renameTo(target)) "مدل نصب شد" else "نصب نشد"
        } finally {
            part.delete()
        }
    }

    fun delete(c: Context): String {
        pause()
        running?.join(3000)
        part(c, SMALL).delete()
        part(c, LARGE).delete()
        message = ""
        AiRuntime.executor.submit { AiRuntime.unload() }.get()
        file(c).delete()
        return "مدل حذف شد"
    }
}
