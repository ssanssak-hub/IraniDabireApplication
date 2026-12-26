package com.example.persianfontkeyboard.assistant

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.genai.GenAI
import ai.onnxruntime.genai.Generator
import ai.onnxruntime.genai.GeneratorParams
import ai.onnxruntime.genai.Model
import ai.onnxruntime.genai.Tokenizer
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import android.os.Build
import com.thalzeronlabs.llama.ChatMessage
import com.thalzeronlabs.llama.LlamaModel
import com.thalzeronlabs.llama.LlamaSession
import com.thalzeronlabs.llama.SessionParams
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** واسط موتور، تا بعداً بشود مدل یا موتور را عوض کرد. فقط از [AiRuntime.executor] صدا زده شود. */
interface AiEngine {
    fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?, images: List<String>): String
    fun close()
}

private class LiteRtEngine(context: Context, model: File, npu: Boolean, gpu: Boolean, vision: Boolean, audio: Boolean, threads: Int, maxTokens: Int?) : AiEngine {
    private val engine = Engine(EngineConfig(modelPath = model.path, backend = if (npu) Backend.NPU(nativeLibraryDir = context.applicationInfo.nativeLibraryDir)
        else if (gpu) Backend.GPU() else Backend.CPU(threads), maxNumTokens = maxTokens,
        visionBackend = if (!vision) null else if (gpu) Backend.GPU() else Backend.CPU(), audioBackend = if (audio) Backend.CPU() else null, cacheDir = context.cacheDir.path))

    init { engine.initialize() }

    override fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?, images: List<String>): String =
        engine.createConversation(ConversationConfig(systemInstruction = Contents.of(system))).use { chat ->
            val parts = images.map<String, Content> { if (it.endsWith(".wav")) Content.AudioFile(it) else Content.ImageFile(it) } + Content.Text(user)
            val message = Contents.of(*parts.toTypedArray())
            if (onPart == null) chat.sendMessage(message).toString()
            else {
                val all = StringBuilder()
                var cancelled = false
                // روی نخ مدل منتظر می‌ماند؛ هر تکه همان لحظه به صفحه می‌رسد
                try {
                    kotlinx.coroutines.runBlocking {
                        chat.sendMessageAsync(message).collect {
                            if (!cancelled && stop()) { cancelled = true; chat.cancelProcess() }
                            if (!cancelled) { all.append(it.toString()); onPart(all.toString()) }
                        }
                    }
                } catch (e: Exception) {
                    if (!cancelled) throw e
                }
                all.toString()
            }
        }

    override fun close() = engine.close()
}

/** مدل‌های GGUF با llama.cpp (فقط CPU). */
private class GgufEngine(file: File, private val plan: ModelPlan) : AiEngine {
    private val model = run {
        check(Build.VERSION.SDK_INT >= 26) { "مدل GGUF اندروید ۸ یا بالاتر می‌خواهد" }
        // کتابخانهٔ arm64 با دستور dotprod ساخته شده؛ روی پردازندهٔ قدیمی برنامه را می‌بندد
        check(Build.SUPPORTED_ABIS.firstOrNull() != "arm64-v8a" || "asimddp" in File("/proc/cpuinfo").readText()) {
            "پردازندهٔ این گوشی برای مدل GGUF قدیمی است؛ مدل litertlm بگیرید"
        }
        runBlocking { LlamaModel.load(file) }
    }

    override fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?, images: List<String>): String = runBlocking {
        val all = StringBuilder()
        var size = plan.context
        fun open(): LlamaSession = model.newSession(SessionParams(contextSize = size, batchSize = minOf(plan.batch, size), threads = plan.threads))
        // اگر حافظه برای این اندازه جا نشد، یک بار با کوچک‌ترین اندازه
        val opened = try { open() } catch (e: Exception) {
            if (size <= 1536) throw e
            size = 1536
            open()
        }
        opened.use { session ->
            try {
                session.chat(listOf(ChatMessage.system(system), ChatMessage.user(user)), maxTokens = size / 4).collect {
                    if (stop()) throw CancellationException()
                    all.append(it)
                    onPart?.invoke(all.toString())
                }
            } catch (_: CancellationException) {
            }
        }
        all.toString()
    }

    override fun close() { model.close() }
}

/** مدل‌های ONNX با ONNX Runtime GenAI (فقط متن، CPU). */
private class OnnxEngine(folder: File, private val plan: ModelPlan) : AiEngine {
    private val model: Model
    private val tokenizer: Tokenizer

    init {
        OrtEnvironment.getEnvironment().setTelemetry(false)
        GenAI.setTelemetry(false)
        model = Model(folder.path)
        tokenizer = try { Tokenizer(model) } catch (t: Throwable) { model.close(); throw t }
    }

    private fun prompt(system: String, user: String): String = try {
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", system))
            .put(JSONObject().put("role", "user").put("content", user))
        tokenizer.applyChatTemplate("", messages.toString(), null, true)
    } catch (_: Exception) {
        // مدل بدون قالب گفت‌وگو
        "$system\n\n$user\n\n"
    }

    override fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?, images: List<String>): String =
        tokenizer.encode(prompt(system, user)).use { input ->
            val length = input.getSequence(0).size
            check(length < plan.context) { "متن برای حافظهٔ این مدل روی این گوشی بلند است" }
            GeneratorParams(model).use { params ->
                params.setSearchOption("max_length", minOf(plan.context, length + plan.context / 4).toDouble())
                Generator(model, params).use { generator ->
                    tokenizer.createStream().use { stream ->
                        generator.appendTokenSequences(input)
                        val all = StringBuilder()
                        var seen = generator.getSequence(0).size
                        while (!generator.isDone && !stop()) {
                            generator.generateNextToken()
                            // یک گام ممکن است بیش از یک توکن بدهد
                            val tokens = generator.getSequence(0)
                            for (i in seen until tokens.size) all.append(stream.decode(tokens[i]))
                            seen = tokens.size
                            onPart?.invoke(all.toString())
                        }
                        all.toString()
                    }
                }
            }
        }

    override fun close() {
        tokenizer.close()
        model.close()
    }
}

object AiRuntime {
    val executor = Executors.newSingleThreadScheduledExecutor()
    private var engine: AiEngine? = null
    private var loaded = ""
    /** مسیر و برنامهٔ منابعِ مدلی که الان بار است. */
    @Volatile var loadedPlan: Pair<String, ModelPlan>? = null
        private set
    private var release: ScheduledFuture<*>? = null

    /** دلیل ناسازگاری یا null. */
    fun unsupported(c: Context): String? {
        val specs = AiModel.specs(c)
        return when {
            !specs.is64 -> "این گوشی ۳۲ بیتی است و مدل را اجرا نمی‌کند"
            specs.totalRam < 3_000_000_000L -> "حافظهٔ رم این گوشی برای مدل کم است"
            else -> null
        }
    }

    private fun marker(c: Context) = c.getSharedPreferences("ai_model", Context.MODE_PRIVATE)

    /** اگر برنامه هنگام بار کردن مدل بسته شده باشد، نام همان مدل می‌ماند. */
    fun crashedWhileLoading(c: Context): String? = marker(c).getString("loading", null)

    /** آیا دفعهٔ قبل سیستم برنامه را وسط کار مدل بست؟ اگر بله، از این پس با حافظهٔ کمتر اجرا شود. */
    private fun notePreviousKill(c: Context) {
        val prefs = marker(c)
        val id = prefs.getString("busy", null) ?: return
        val killed = if (Build.VERSION.SDK_INT >= 30) {
            val reason = (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager)
                .getHistoricalProcessExitReasons(c.packageName, 0, 1).firstOrNull()?.reason
            reason == ApplicationExitInfo.REASON_LOW_MEMORY || reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                reason == ApplicationExitInfo.REASON_SIGNALED
        } else prefs.contains("loading") // قدیمی‌تر دلیل بسته شدن را نمی‌گوید؛ فقط کرش هنگام بار کردن حساب می‌شود
        val edit = prefs.edit().remove("busy")
        if (killed) edit.putInt("penalty:$id", minOf(3, prefs.getInt("penalty:$id", 0) + 1))
        edit.commit()
    }

    private fun load(c: Context, images: Boolean, sound: Boolean): AiEngine {
        val model = AiModel.file(c)
        check(model.exists()) { "مدل نصب نیست" }
        // اگر بار قبلی با شتاب‌دهنده برنامه بسته شده، به CPU برمی‌گردد
        if (crashedWhileLoading(c) != null && (AiModel.useGpu(c) || AiModel.useNpu(c))) {
            AiModel.setGpu(c, false)
            AiModel.setNpu(c, false)
            AiData.error(c, "بار کردن با شتاب‌دهنده برنامه را بست؛ GPU و NPU خاموش شدند")
        }
        val gpu = AiModel.useGpu(c)
        val npu = AiModel.useNpu(c)
        val plan = AiModel.plan(c)
        // availMem بعد از بار شدن مدل کم می‌شود؛ مدل بارشده فقط به خاطر آن دوباره بار نشود
        val base = "${model.path}|${model.lastModified()}|$gpu|$npu"
        // موتور با بخش تصویر، برای متن هم می‌ماند تا دوباره بار نشود
        val vision = images || !plan.tight && loaded.startsWith("$base|true|")
        val audio = sound || !plan.tight && loaded == "$base|$vision|true"
        val key = "$base|$vision|$audio"
        engine?.let { if (key == loaded) return it }
        unload()
        // commit: اگر کتابخانهٔ بومی برنامه را ببندد هم نشانه بماند
        marker(c).edit().putString("loading", AiModel.title(AiModel.activeId(c))).commit()
        val started = try {
            val format = ModelInfo.format(model)
            if (format == ModelInfo.GGUF) GgufEngine(model, plan)
            else if (format == ModelInfo.ONNX) OnnxEngine(model, plan)
            else {
                // به ترتیب: NPU (اگر روشن است)، خواستهٔ کاربر برای GPU، CPU، و در آخر تنظیم پیش‌فرض خود مدل
                // هر تلاش: (NPU، GPU، سقف توکن)
                val attempts = (if (npu) listOf(Triple(true, false, plan.liteTokens)) else emptyList()) +
                    listOf(Triple(false, gpu, plan.liteTokens), Triple(false, false, plan.liteTokens), Triple(false, false, null)).distinct()
                var result: AiEngine? = null
                var failure: Throwable? = null
                for ((useNpu, useGpu, tokens) in attempts) {
                    try {
                        result = LiteRtEngine(c, model, useNpu, useGpu, vision, audio, plan.threads, tokens)
                        break
                    } catch (t: Throwable) {
                        failure = t
                        AiData.error(c, "بار کردن مدل (NPU=$useNpu, GPU=$useGpu, tokens=$tokens): ${t.message}")
                    }
                }
                result ?: throw failure!!
            }
        } finally {
            marker(c).edit().remove("loading").commit()
        }
        engine = started
        loaded = key
        loadedPlan = model.path to plan
        return started
    }

    /** مدل متنی را پیشاپیش در پس‌زمینه بار می‌کند تا اولین ترجمه منتظر بارگذاری نماند. */
    fun warm(c: Context) {
        val app = c.applicationContext
        executor.execute {
            if (unsupported(app) != null || !AiModel.file(app).exists()) return@execute
            release?.cancel(false)
            notePreviousKill(app)
            marker(app).edit().putString("busy", AiModel.activeId(app)).commit()
            runCatching { load(app, false, false) }
            marker(app).edit().remove("busy").commit()
            scheduleRelease()
        }
    }

    /** روی گوشیِ با حافظهٔ کافی، مدل بیشتر در حافظه می‌ماند. */
    private fun scheduleRelease() {
        release?.cancel(false)
        release = executor.schedule({ unload() }, if (loadedPlan?.second?.tight == false) 8L else 2L, TimeUnit.MINUTES)
    }

    /** مدل فقط هنگام نیاز بار می‌شود و پس از ۲ دقیقه بیکاری آزاد. */
    fun ask(c: Context, system: String, user: String, stop: () -> Boolean = { false }, onPart: ((String) -> Unit)? = null, images: List<String> = emptyList()): String {
        unsupported(c)?.let { error(it) }
        release?.cancel(false)
        notePreviousKill(c)
        marker(c).edit().putString("busy", AiModel.activeId(c)).commit()
        try {
            return load(c.applicationContext, images.any { !it.endsWith(".wav") }, images.any { it.endsWith(".wav") }).ask(system, user, stop, onPart, images)
        } catch (t: Throwable) {
            AiData.error(c, "${AiModel.title(AiModel.activeId(c))}: ${t.javaClass.simpleName}: ${t.message}")
            throw t
        } finally {
            marker(c).edit().remove("busy").commit()
            scheduleRelease()
        }
    }

    fun unload() {
        engine?.close()
        engine = null
        loaded = ""
        loadedPlan = null
    }
}
