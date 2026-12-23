package com.example.persianfontkeyboard.assistant

import android.app.ActivityManager
import android.content.Context
import android.os.Build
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
    fun ask(system: String, user: String, onPart: ((String) -> Unit)? = null): String
    fun close()
}

private class LiteRtEngine(context: Context, model: File) : AiEngine {
    private val engine = Engine(EngineConfig(modelPath = model.path, backend = Backend.CPU(), cacheDir = context.cacheDir.path))

    init { engine.initialize() }

    override fun ask(system: String, user: String, onPart: ((String) -> Unit)?): String =
        engine.createConversation(ConversationConfig(systemInstruction = Contents.of(system))).use { chat ->
            if (onPart == null) chat.sendMessage(user).toString()
            else StringBuilder().also { all ->
                // روی نخ مدل منتظر می‌ماند؛ هر تکه همان لحظه به صفحه می‌رسد
                kotlinx.coroutines.runBlocking {
                    chat.sendMessageAsync(user).collect { all.append(it.toString()); onPart(all.toString()) }
                }
            }.toString()
        }

    override fun close() = engine.close()
}

object AiRuntime {
    val executor = Executors.newSingleThreadScheduledExecutor()
    private var engine: AiEngine? = null
    private var release: ScheduledFuture<*>? = null

    /** دلیل ناسازگاری یا null. */
    fun unsupported(c: Context): String? {
        if (Build.SUPPORTED_ABIS.none { it == "arm64-v8a" || it == "x86_64" }) return "این گوشی ۳۲ بیتی است و مدل را اجرا نمی‌کند"
        val info = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(info)
        return if (info.totalMem < 3_000_000_000L) "حافظهٔ رم این گوشی برای مدل کم است" else null
    }

    /** مدل فقط هنگام نیاز بار می‌شود و پس از ۲ دقیقه بیکاری آزاد. */
    fun ask(c: Context, system: String, user: String, onPart: ((String) -> Unit)? = null): String {
        unsupported(c)?.let { error(it) }
        release?.cancel(false)
        val e = engine ?: LiteRtEngine(c.applicationContext, AiModel.file(c).also { check(it.exists()) { "مدل نصب نیست" } }).also { engine = it }
        try {
            return e.ask(system, user, onPart)
        } finally {
            release = executor.schedule({ unload() }, 2, TimeUnit.MINUTES)
        }
    }

    fun unload() {
        engine?.close()
        engine = null
    }
}
