package com.example.persianfontkeyboard.assistant

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/** واسط موتور، تا بعداً بشود مدل یا موتور را عوض کرد. فقط از [AiRuntime.executor] صدا زده شود. */
interface AiEngine {
    fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?): String
    fun close()
}

private class LiteRtEngine(context: Context, model: File, gpu: Boolean) : AiEngine {
    private val engine = Engine(EngineConfig(modelPath = model.path, backend = if (gpu) Backend.GPU() else Backend.CPU(), cacheDir = context.cacheDir.path))

    init { engine.initialize() }

    override fun ask(system: String, user: String, stop: () -> Boolean, onPart: ((String) -> Unit)?): String =
        engine.createConversation(ConversationConfig(systemInstruction = Contents.of(system))).use { chat ->
            if (onPart == null) chat.sendMessage(user).toString()
            else {
                val all = StringBuilder()
                var cancelled = false
                // روی نخ مدل منتظر می‌ماند؛ هر تکه همان لحظه به صفحه می‌رسد
                try {
                    kotlinx.coroutines.runBlocking {
                        chat.sendMessageAsync(user).collect {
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

    private fun load(c: Context): AiEngine {
        val model = AiModel.file(c)
        check(model.exists()) { "مدل نصب نیست" }
        // اگر بار قبلی با GPU برنامه بسته شده، به CPU برمی‌گردد
        if (crashedWhileLoading(c) != null && AiModel.useGpu(c)) {
            AiModel.setGpu(c, false)
            AiData.error(c, "بار کردن با GPU برنامه را بست؛ GPU خاموش شد")
        }
        val gpu = AiModel.useGpu(c)
        val key = "${model.path}|${model.lastModified()}|$gpu"
        engine?.let { if (key == loaded) return it }
        unload()
        // commit: اگر کتابخانهٔ بومی برنامه را ببندد هم نشانه بماند
        marker(c).edit().putString("loading", AiModel.title(AiModel.activeId(c))).commit()
        val started = try {
            try { LiteRtEngine(c, model, gpu) } catch (t: Throwable) {
                if (!gpu) throw t
                AiData.error(c, "GPU کار نکرد، با CPU ادامه داده شد: ${t.message}")
                LiteRtEngine(c, model, false)
            }
        } finally {
            marker(c).edit().remove("loading").commit()
        }
        engine = started
        loaded = key
        return started
    }

    /** مدل فقط هنگام نیاز بار می‌شود و پس از ۲ دقیقه بیکاری آزاد. */
    fun ask(c: Context, system: String, user: String, stop: () -> Boolean = { false }, onPart: ((String) -> Unit)? = null): String {
        unsupported(c)?.let { error(it) }
        release?.cancel(false)
        try {
            return load(c.applicationContext).ask(system, user, stop, onPart)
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
