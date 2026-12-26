package com.example.persianfontkeyboard.assistant

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.DocumentsContract
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.security.MessageDigest

/** مدل‌های قابل دانلود؛ هر کدام به یک نسخهٔ ثابت و هش آن قفل است. */
class ModelChoice(
    val id: String, val title: String, val tier: String, val about: String, val url: String,
    val bytes: Long, val minRam: Long, val sha256: String, val partName: String,
    /** سقف نویسه‌هایی که در هر پرسش به مدل داده می‌شود (حافظهٔ گفت‌وگو). */
    val contextChars: Int
)

/** فایل‌های مدل: دانلود با توقف و ادامه یا افزودن دستی، انتخاب مدل فعال، بررسی سلامت و حذف. */
object AiModel {
    val SMALL = ModelChoice(
        "qwen3-06b", "Qwen3 0.6B", "سبک", "سریع‌ترین؛ برای گوشی‌های معمولی. فارسی ساده",
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/8d42ab5f1db14cad987fac57aeb17d070f9e180d/Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm",
        343_490_560L, 3_000_000_000L, "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0",
        "Qwen3-0.6B.part", 3500
    )
    val LARGE = ModelChoice(
        "qwen25-15b", "Qwen2.5 1.5B", "متوسط", "تعادل سرعت و کیفیت؛ رم ۶ گیگ به بالا",
        "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/5e6e7a58d03777898b31330a15d2e0a5a9107de3/Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        1_600_000_000L, 5_000_000_000L, "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
        "Qwen2.5-1.5B.part", 6000
    )
    val HEAVY = ModelChoice(
        "gemma4-e2b", "Gemma 4 E2B", DeviceAdvisor.HEAVY_TIER, "بهترین فهم فارسی؛ کندتر. راحت روی ۸ گیگ، فشرده روی ۶",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2d74ac41a33d7da82f39f7d5720a04c68514a103/gemma-4-E2B-it.litertlm",
        2_588_147_712L, 7_000_000_000L, "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
        "gemma-4-E2B.part", 7500
    )
    val MAX = ModelChoice(
        "gemma4-e4b", "Gemma 4 E4B", DeviceAdvisor.HEAVY_TIER, "قوی‌ترین؛ متن، عکس و صدا. راحت روی ۱۲ گیگ، فشرده روی ۸ و ۶",
        "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/2eee7ac325f20eb8c9ac1d0e972f7c84663062da/gemma-4-E4B-it.litertlm",
        3_659_530_240L, 11_000_000_000L, "0b2a8980ce155fd97673d8e820b4d29d9c7d99b8fa6806f425d969b145bd52e0",
        "gemma-4-E4B.part", 7500
    )
    val ALL = listOf(SMALL, LARGE, HEAVY, MAX)
    /** مدل دستیِ قدیمی همین شناسه را دارد؛ مدل‌های دستی تازه «custom-نام». */
    const val CUSTOM = "custom"
    fun isCustom(id: String) = id == CUSTOM || id.startsWith("$CUSTOM-")
    private fun customIds(c: Context) = (listOf(CUSTOM).filter { isInstalled(c, it) } +
        dir(c).list().orEmpty().filter { it.startsWith("$CUSTOM-") && it.endsWith(".litertlm") }.map { it.removeSuffix(".litertlm") }.sorted())

    private fun prefs(c: Context) = c.getSharedPreferences("ai_model", Context.MODE_PRIVATE)
    private fun dir(c: Context) = File(c.filesDir, "ai_model")
    /** فایل دستی (و مدلی که نسخه‌های قبلی برنامه نصب کرده‌اند) همان model.litertlm است. */
    private fun target(c: Context, id: String) = File(dir(c), if (id == CUSTOM) "model.litertlm" else "$id.litertlm")
    private fun part(c: Context, m: ModelChoice) = File(dir(c), m.partName)

    fun isInstalled(c: Context, id: String) = target(c, id).exists()
    fun installed(c: Context) = ALL.map { it.id }.filter { isInstalled(c, it) } + customIds(c)
    fun partBytes(c: Context, m: ModelChoice) = part(c, m).length()
    fun title(id: String) = ALL.firstOrNull { it.id == id }?.title
        ?: if (id.startsWith("$CUSTOM-")) id.removePrefix("$CUSTOM-") else "مدل قبلی یا دستی"

    fun customName(c: Context, id: String = activeId(c)) =
        prefs(c).getString(if (id == CUSTOM) "customName" else "name:$id", null) ?: "model.litertlm"

    fun activeId(c: Context): String {
        val chosen = prefs(c).getString("active", null)
        return chosen?.takeIf { isInstalled(c, it) } ?: installed(c).firstOrNull() ?: CUSTOM
    }

    fun file(c: Context) = target(c, activeId(c))
    fun contextChars(c: Context): Int {
        val base = ALL.firstOrNull { it.id == activeId(c) }?.contextChars ?: 3500
        // برنامهٔ مدلِ بارشده مقدم است تا متن از حافظهٔ واقعی آن بزرگ‌تر نشود
        val plan = AiRuntime.loadedPlan?.takeIf { it.first == file(c).path }?.second ?: plan(c)
        return if (plan.step == 0) base else minOf(base, plan.context * 6 / 5)
    }

    fun plan(c: Context): ModelPlan {
        val specs = specs(c)
        val freqs = (0 until specs.cores).mapNotNull {
            runCatching { File("/sys/devices/system/cpu/cpu$it/cpufreq/cpuinfo_max_freq").readText().trim().toLong() }.getOrNull()
        }
        return ModelPlan.of(size(file(c)), specs.totalRam, specs.freeRam, ModelPlan.threads(freqs, specs.cores),
            prefs(c).getInt("penalty:${activeId(c)}", 0))
    }

    fun useGpu(c: Context) = prefs(c).getBoolean("gpu", false)
    fun setGpu(c: Context, on: Boolean) = prefs(c).edit().putBoolean("gpu", on).apply()
    fun useNpu(c: Context) = prefs(c).getBoolean("npu", false)
    fun setNpu(c: Context, on: Boolean) = prefs(c).edit().putBoolean("npu", on).apply()

    fun activate(c: Context, id: String): String {
        if (!isInstalled(c, id)) return "اول این مدل را دانلود کنید"
        prefs(c).edit().putString("active", id).apply()
        return "${title(id)} فعال شد"
    }

    fun specs(c: Context): DeviceAdvisor.Specs {
        val info = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        val chip = if (Build.VERSION.SDK_INT >= 31) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        return DeviceAdvisor.Specs(
            "${Build.MANUFACTURER} ${Build.MODEL}", Build.VERSION.RELEASE.orEmpty(), chip,
            Runtime.getRuntime().availableProcessors(), info.totalMem, info.availMem, c.filesDir.usableSpace,
            Build.SUPPORTED_ABIS.any { it == "arm64-v8a" || it == "x86_64" }
        )
    }

    class Progress(val id: String, val done: Long, val total: Long, val bytesPerSecond: Long, val verifying: Boolean)

    @Volatile private var paused = false
    @Volatile private var running: Thread? = null
    @Volatile var progress: Progress? = null
        private set
    /** آخرین نتیجهٔ دانلود برای نمایش در صفحهٔ مدل‌ها. */
    @Volatile var message = ""
        private set

    fun downloading(): String? = if (running?.isAlive == true) progress?.id else null

    /** شروع یا ادامه از جایی که مانده (HTTP Range). تا وقتی برنامه باز است ادامه دارد. */
    @Synchronized fun download(c: Context, model: ModelChoice, wifiOnly: Boolean): String {
        val specs = specs(c)
        DeviceAdvisor.blocker(specs, model)?.let { return "$it؛ مدل سبک‌تر را بگیرید" }
        if (running?.isAlive == true) return "یک دانلود دیگر در جریان است؛ اول آن را متوقف کنید"
        if (specs.freeSpace < model.bytes - partBytes(c, model) + DeviceAdvisor.SPARE) return "فضای خالی کافی نیست"
        paused = false
        message = ""
        progress = Progress(model.id, partBytes(c, model), model.bytes, 0, false)
        running = Thread {
            message = try { fetch(c, model, wifiOnly) } catch (e: Exception) {
                AiData.error(c, "دانلود ${model.title}: ${e.javaClass.simpleName}: ${e.message}")
                "دانلود قطع شد؛ «ادامه» را بزنید"
            }
        }.also { it.start() }
        ModelDownloadService.start(c.applicationContext, model.id)
        return "دانلود ${model.title} شروع شد"
    }

    private fun fetch(c: Context, model: ModelChoice, wifiOnly: Boolean): String {
        val network = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        fun metered() = wifiOnly && network.isActiveNetworkMetered
        if (metered()) return "به وای‌فای وصل نیستید"
        val part = part(c, model)
        part.parentFile?.mkdirs()
        var total = model.bytes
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
                var done = if (code == 206) have else 0L
                var mark = SystemClock.elapsedRealtime()
                var marked = done
                var speed = 0L
                connection.inputStream.use { input ->
                    FileOutputStream(part, code == 206).use { out ->
                        val buffer = ByteArray(1 shl 16)
                        while (true) {
                            if (paused) return "متوقف شد"
                            if (metered()) return "وای‌فای قطع شد؛ متوقف شد"
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                            val now = SystemClock.elapsedRealtime()
                            if (now - mark >= 1000) {
                                speed = (done - marked) * 1000 / (now - mark)
                                mark = now
                                marked = done
                            }
                            progress = Progress(model.id, done, total, speed, false)
                        }
                    }
                }
                if (length > 0 && part.length() < total) return "دانلود ناتمام ماند؛ «ادامه» را بزنید"
            }
        } finally {
            connection.disconnect()
        }
        progress = Progress(model.id, total, total, 0, true)
        if (sha256(part) != model.sha256) {
            part.delete()
            return "فایل ${model.title} خراب بود و پاک شد؛ دوباره دانلود کنید"
        }
        unloadNow()
        if (!part.renameTo(target(c, model.id))) return "نصب نشد"
        activate(c, model.id)
        return "${model.title} نصب و فعال شد"
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun pause(): String {
        paused = true
        return "متوقف شد؛ «ادامه» را بزنید"
    }

    /** لغو دانلود: فایل نیمه‌کاره پاک می‌شود. */
    fun cancel(c: Context, m: ModelChoice): String {
        if (downloading() == m.id) {
            pause()
            running?.join(3000)
        }
        part(c, m).delete()
        message = ""
        return "دانلود ${m.title} لغو شد"
    }

    private fun unloadNow() {
        AiRuntime.executor.submit { AiRuntime.unload() }.get()
    }

    /** افزودن دستی: ‎.gguf، ‎.litertlm یا بستهٔ فشردهٔ آن‌ها یا پوشهٔ ONNX. هر نام، یک مدل جدا می‌ماند. */
    fun install(c: Context, input: InputStream, name: String): String = staged(c) { temp, stage ->
        val model = ModelInfo.extract(input, name, temp, stage = stage)
        when {
            model != null -> adopt(c, temp, model)
            ModelInfo.format(stage) == ModelInfo.ONNX ->
                adopt(c, stage, name.replace(Regex("(\\.tar)?\\.[A-Za-z0-9]+$"), "") + ".onnx")
            else -> ModelInfo.unsupported(listOf(name) + stage.list().orEmpty())
                ?: "مدلی پیدا نشد (gguf، litertlm یا پوشهٔ ONNX دارای genai_config.json)"
        }
    }

    /** پوشهٔ مدل ONNX که کاربر انتخاب کرده؛ فقط فایل‌های خود پوشه کپی می‌شوند. */
    fun installFolder(c: Context, tree: Uri): String = staged(c) { _, stage ->
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        var folder = "onnx"
        c.contentResolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, rootId),
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) folder = it.getString(0) ?: folder
        }
        c.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId), arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE), null, null, null)?.use {
            while (it.moveToNext()) {
                val child = it.getString(1) ?: continue
                if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR || '/' in child || child == "..") continue
                val uri = DocumentsContract.buildDocumentUriUsingTree(tree, it.getString(0))
                c.contentResolver.openInputStream(uri)!!.use { src -> File(stage, child).outputStream().use { out -> src.copyTo(out, 1 shl 16) } }
            }
        }
        if (ModelInfo.format(stage) != ModelInfo.ONNX) ModelInfo.unsupported(stage.list().orEmpty().toList())
            ?: "در این پوشه genai_config.json نیست (پوشهٔ خود مدل را انتخاب کنید)"
        else adopt(c, stage, "$folder.onnx")
    }

    private fun staged(c: Context, work: (File, File) -> String): String {
        val temp = File(dir(c), "import.part")
        val stage = File(dir(c), "import.dir")
        stage.deleteRecursively()
        stage.mkdirs()
        try {
            return work(temp, stage)
        } finally {
            temp.delete()
            stage.deleteRecursively()
        }
    }

    private fun adopt(c: Context, source: File, model: String): String {
        val id = "$CUSTOM-" + model.substringBeforeLast('.').map { if (it.isLetterOrDigit() || it in "._-") it else '_' }.joinToString("").take(60)
        unloadNow()
        val target = target(c, id)
        target.deleteRecursively()
        if (!source.renameTo(target)) return "نصب نشد"
        prefs(c).edit().putString("name:$id", model).remove("penalty:$id").apply()
        activate(c, id)
        var message = "مدل $model نصب و فعال شد"
        if (size(target) > specs(c).totalRam / 10 * 7)
            message += "\n⚠️ این مدل بزرگ‌تر از توان این گوشی است؛ بسیار کند می‌شود یا برنامه بسته می‌شود"
        if (Regex("(?i)(^|[-_.])(f16|fp16|f32|bf16)([-_.]|$)").containsMatchIn(model))
            message += "\nℹ️ این نسخه فشرده نشده است؛ نسخهٔ Q4_K_M همین مدل رم بسیار کمتری می‌خواهد (با کمی افت دقت)"
        return message
    }

    /** اندازهٔ مدل روی حافظه؛ مدل ONNX یک پوشه است. */
    fun size(model: File) = model.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    /** بررسی کامل سلامت فایل نصب‌شده (برای مدل‌های بزرگ چند ده ثانیه). */
    fun verify(c: Context, id: String): String {
        val file = target(c, id)
        if (!file.exists()) return "نصب نیست"
        if (ModelInfo.format(file) == null) return "❌ سربرگ فایل خراب است؛ حذف و دوباره دانلود کنید"
        val expected = ALL.firstOrNull { it.id == id }?.sha256 ?: return "✅ سربرگ درست است (هش مدل دستی معلوم نیست)"
        return if (sha256(file) == expected) "✅ فایل سالم است" else "❌ هش فایل نمی‌خواند؛ حذف و دوباره دانلود کنید"
    }

    fun delete(c: Context, id: String): String {
        unloadNow()
        target(c, id).deleteRecursively()
        prefs(c).edit().remove("penalty:$id").remove("name:$id").apply()
        return "${title(id)} حذف شد"
    }
}
