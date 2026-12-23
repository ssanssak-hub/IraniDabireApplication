package com.example.persianfontkeyboard.assistant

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
import com.thalzeronlabs.llama.SessionParams
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** واسط موتور، تا بعداً بشود مدل یا موتور را عوض کرد. فقط از [AiRuntime.executor] صدا زده شود. */
interface AiEngine {
    fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?, images: List<String>): String
    fun close()
}

private class LiteRtEngine(context: Context, model: File, gpu: Boolean, vision: Boolean, audio: Boolean) : AiEngine {
    private val engine = Engine(EngineConfig(modelPath = model.path, backend = if (gpu) Backend.GPU() else Backend.CPU(), 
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
private class GgufEngine(file: File) : AiEngine {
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
        model.newSession(SessionParams(contextSize = 4096)).use { session ->
            try {
                session.chat(listOf(ChatMessage.system(system), ChatMessage.user(user)), maxTokens = 1024).collect {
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

object AiRuntime {
    val executor = Executors.newSingleThreadScheduledExecutor()
    private var engine: AiEngine? = null
    private var loaded = ""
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

    private fun load(c: Context, images: Boolean, sound: Boolean): AiEngine {
        val model = AiModel.file(c)
        check(model.exists()) { "مدل نصب نیست" }
        // اگر بار قبلی با GPU برنامه بسته شده، به CPU برمی‌گردد
        if (crashedWhileLoading(c) != null && AiModel.useGpu(c)) {
            AiModel.setGpu(c, false)
            AiData.error(c, "بار کردن با GPU برنامه را بست؛ GPU خاموش شد")
        }
        val gpu = AiModel.useGpu(c)
        val base = "${model.path}|${model.lastModified()}|$gpu"
        // موتور با بخش تصویر، برای متن هم می‌ماند تا دوباره بار نشود
        val vision = images || loaded.startsWith("$base|true|")
        val audio = sound || loaded == "$base|$vision|true"
        val key = "$base|$vision|$audio"
        engine?.let { if (key == loaded) return it }
        unload()
        // commit: اگر کتابخانهٔ بومی برنامه را ببندد هم نشانه بماند
        marker(c).edit().putString("loading", AiModel.title(AiModel.activeId(c))).commit()
        val started = try {
            if (ModelInfo.format(model) == ModelInfo.GGUF) GgufEngine(model)
            else try { LiteRtEngine(c, model, gpu, vision, audio) } catch (t: Throwable) {
                if (!gpu) throw t
                AiData.error(c, "GPU کار نکرد، با CPU ادامه داده شد: ${t.message}")
                LiteRtEngine(c, model, false, vision, audio)
            }
        } finally {
            marker(c).edit().remove("loading").commit()
        }
        engine = started
        loaded = key
        return started
    }

    /** مدل فقط هنگام نیاز بار می‌شود و پس از ۲ دقیقه بیکاری آزاد. */
    fun ask(c: Context, system: String, user: String, stop: () -> Boolean = { false }, onPart: ((String) -> Unit)? = null, images: List<String> = emptyList()): String {
        unsupported(c)?.let { error(it) }
        release?.cancel(false)
        try {
            return load(c.applicationContext, images.any { !it.endsWith(".wav") }, images.any { it.endsWith(".wav") }).ask(system, user, stop, onPart, images)
        } catch (t: Throwable) {
            AiData.error(c, "${AiModel.title(AiModel.activeId(c))}: ${t.javaClass.simpleName}: ${t.message}")
            throw t
        } finally {
            release = executor.schedule({ unload() }, 2, TimeUnit.MINUTES)
        }
    }

    fun unload() {
        engine?.close()
        engine = null
        loaded = ""
    }
}
