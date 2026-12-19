package com.example.persianfontkeyboard.translate

import android.content.Context
import android.os.Build
import com.example.persianfontkeyboard.AppLang

/**
 * عیب‌یابی موتور sherpa-onnx داخل برنامه (برای صفحهٔ «موتور گفتار»).
 *
 * به‌جای نمایش خام خطایی مثل «ClassNotFoundException: …SherpaDenoiseBridge»، هر بخش جداگانه بررسی می‌شود
 * (معماری گوشی، پل‌های اتصال، کلاس‌های sherpa، کتابخانهٔ بومی، پشتیبانی DPDFNet، مدل‌های نصب‌شده) و علت
 * و راه‌حل به زبان ساده گفته می‌شود. هیچ‌کدام از این بررسی‌ها چیزی را تغییر نمی‌دهند.
 */
object SherpaDiagnostics {

    private const val PKG = "com.k2fsa.sherpa.onnx."
    private const val PKG_APP = "com.example.persianfontkeyboard.translate."

    class Item(val title: String, val ok: Boolean, val detail: String = "")

    /** null = کلاس هست (و در صورت [init] مقداردهی اولیه‌اش، یعنی بارشدن کتابخانهٔ بومی هم، موفق بود). */
    private fun probe(name: String, init: Boolean): Throwable? = try {
        Class.forName(name, init, SherpaDiagnostics::class.java.classLoader)
        null
    } catch (t: Throwable) {
        t
    }

    fun abiSupported(): Boolean = Build.SUPPORTED_ABIS.any { it == "arm64-v8a" }

    /**
     * نسخهٔ sherpa-onnx که داخل APK است (sherpa.gradle هنگام بیلد کلاس SherpaBuildInfo را می‌نویسد). null = نامشخص
     * (موتور در این بیلد نیست یا بیلد قدیمی است).
     */
    fun engineVersion(): String? = try {
        val c = Class.forName(PKG + "SherpaBuildInfo", false, SherpaDiagnostics::class.java.classLoader)
        (c.getField("MARK").get(null) as? String)?.substringAfter(':')?.trim()?.takeIf { it.isNotEmpty() }
    } catch (_: Throwable) {
        null
    }

    /** نسخهٔ ۲٫x espeak-ng ندارد؛ Piper در آن صدای خالی می‌دهد. */
    fun isEngineV2(): Boolean = engineVersion()?.startsWith("2.") == true

    /** نام فایل مدل‌های نصب‌شدهٔ جداسازی (برای گزارش). */
    private fun separationModels(ctx: Context?): String {
        if (ctx == null) return ""
        return try {
            DubSepModels.installed(ctx).joinToString("، ") { it.id }
        } catch (_: Throwable) {
            ""
        }
    }

    fun items(ctx: Context? = null): List<Item> {
        val out = ArrayList<Item>()
        val abis = Build.SUPPORTED_ABIS.joinToString(", ")
        out.add(
            Item(
                AppLang.t("معماری گوشی (فقط arm64-v8a پشتیبانی می‌شود)", "Phone architecture (only arm64-v8a is supported)"),
                abiSupported(), abis
            )
        )

        fun add(fa: String, en: String, name: String, init: Boolean) {
            val e = probe(name, init)
            out.add(Item(AppLang.t(fa, en), e == null, if (e == null) "" else describe(e)))
        }
        add("پل تشخیص گفتار (SherpaAsrBridge)", "Speech recognition bridge (SherpaAsrBridge)", PKG_APP + "SherpaAsrBridge", false)
        add("پل جداسازی گفتار (SherpaDenoiseBridge)", "Speech separation bridge (SherpaDenoiseBridge)", PKG_APP + "SherpaDenoiseBridge", false)
        add("تشخیص گفتار + بارشدن کتابخانهٔ بومی (OfflineRecognizer)", "Recognition + native library load (OfflineRecognizer)", PKG + "OfflineRecognizer", true)
        add("صدای Piper (OfflineTts)", "Piper voice (OfflineTts)", PKG + "OfflineTts", false)
        add("جداسازی گفتار (OfflineSpeechDenoiser)", "Speech separation (OfflineSpeechDenoiser)", PKG + "OfflineSpeechDenoiser", true)
        add("مدل‌های DPDFNet (OfflineSpeechDenoiserDpdfNetModelConfig)", "DPDFNet models (OfflineSpeechDenoiserDpdfNetModelConfig)", PKG + "OfflineSpeechDenoiserDpdfNetModelConfig", false)

        val models = separationModels(ctx)
        if (ctx != null) {
            out.add(
                Item(
                    AppLang.t("مدل جداسازی نصب‌شده", "Installed separation model"),
                    models.isNotBlank(),
                    models.ifBlank { AppLang.t("هیچ مدلی نصب نیست", "none installed") }
                )
            )
        }
        val ver = engineVersion()
        out.add(
            Item(
                AppLang.t("نسخهٔ sherpa-onnx (برای Piper فارسی باید ۱٫x باشد)", "sherpa-onnx version (must be 1.x for Persian Piper)"),
                ver != null && !ver.startsWith("2."),
                ver ?: AppLang.t("نامشخص", "unknown")
            )
        )
        return out
    }

    /** گزارش متنی کامل برای نمایش یا کپی. */
    fun report(ctx: Context? = null): String {
        val list = items(ctx)
        val sb = StringBuilder()
        for (i in list) {
            sb.append(if (i.ok) "✅ " else "❌ ").append(i.title)
            if (i.detail.isNotBlank()) sb.append("\n    ").append(i.detail)
            sb.append('\n')
        }
        sb.append('\n').append(verdict(list))
        // آخرین «آزمایش کامل» / «بررسی پس از نصب» Piper (ذخیره‌شده؛ بدون اجرای دوباره)
        if (ctx != null) {
            val last = try { com.example.persianfontkeyboard.dictionary.PiperLocal.lastSelfTest(ctx) } catch (_: Throwable) { null }
            sb.append("\n\n").append(last ?: AppLang.t("آزمایش Piper هنوز انجام نشده (موتور گفتار ← آزمایش کامل).", "Piper hasn't been tested yet (Speech engine → Full test)."))
        }
        sb.append("\n\nAndroid ").append(Build.VERSION.RELEASE).append(" · ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
        return sb.toString().trim()
    }

    /** نتیجهٔ کوتاه: مشکل کجاست و چه باید کرد. */
    fun verdict(list: List<Item> = items()): String {
        val abi = list.firstOrNull()?.ok ?: true
        val bridges = list.drop(1).take(2).all { it.ok }
        val classes = list.drop(3).take(2).all { it.ok }
        val sep = list.drop(5).firstOrNull()?.ok ?: false
        return when {
            isEngineV2() -> AppLang.t(
                "نسخهٔ sherpa-onnx داخل برنامه ۲٫x است و espeak-ng ندارد؛ Piper (صدای فارسی آفلاین) صدای خالی می‌دهد. برنامه را با نسخهٔ ۱٫۱۳ دوباره بسازید.",
                "The app's sherpa-onnx is 2.x, which has no espeak-ng; Piper (offline Persian voice) produces empty audio. Rebuild the app with 1.13.x."
            )
            !abi -> AppLang.t(
                "این گوشی ۶۴بیتی (arm64) نیست؛ موتور sherpa-onnx روی آن اجرا نمی‌شود. تشخیص گفتار با Vosk/Whisper و صدای گوشی کار می‌کند.",
                "This phone isn't 64-bit (arm64); the sherpa-onnx engine can't run on it. Recognition with Vosk/Whisper and the phone voice still work."
            )
            !bridges -> AppLang.t(
                "پل‌های اتصال داخل این نسخهٔ برنامه نیستند؛ نسخهٔ جدیدتر برنامه را نصب کنید.",
                "The bridge classes aren't in this app version; install a newer version of the app."
            )
            !classes -> AppLang.t(
                "کلاس‌ها یا کتابخانهٔ بومی sherpa-onnx در این نسخه نیست یا بار نشد (بیلدی که موتور را دانلود نکرده). نسخهٔ جدیدتری که با «مسیر سبک» ساخته شده نصب کنید.",
                "The sherpa-onnx classes or native library aren't in this build or failed to load (a build that didn't fetch the engine). Install a newer build made with the light path."
            )
            !sep -> AppLang.t(
                "موتور هست ولی بخش جداسازی گفتار (OfflineSpeechDenoiser) را ندارد؛ نسخهٔ sherpa-onnx بیلد قدیمی است. تشخیص گفتار و Piper کار می‌کنند.",
                "The engine is present but has no speech-separation part (OfflineSpeechDenoiser); the build's sherpa-onnx is too old. Recognition and Piper still work."
            )
            else -> AppLang.t("همه‌چیز سالم است.", "Everything looks fine.")
        }
    }

    private fun describe(t: Throwable): String =
        t.javaClass.simpleName + (t.message?.take(140)?.let { ": $it" } ?: "")

    /** توضیح ساده و فارسی/انگلیسی برای یک خطای فنی؛ متن فنی خام فقط در گزارش عیب‌یابی می‌آید. */
    fun friendly(t: Throwable?): String {
        if (t == null) return ""
        val msg = t.message.orEmpty()
        return when {
            t is UnsatisfiedLinkError || (t is NoClassDefFoundError && msg.contains("Could not initialize class")) ->
                AppLang.t(
                    "کتابخانهٔ بومی sherpa-onnx روی این گوشی بار نشد (معماری: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}؛ فقط arm64 پشتیبانی می‌شود).",
                    "The sherpa-onnx native library failed to load on this phone (ABI: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "?"}; only arm64 is supported)."
                )
            msg.contains("Sherpa") && msg.contains("Bridge") ->
                AppLang.t(
                    "پل اتصال موتور گفتار داخل این نسخهٔ برنامه نیست؛ نسخهٔ جدیدتر را نصب کنید.",
                    "The speech-engine bridge isn't in this app version; install a newer version."
                )
            msg.contains("com.k2fsa") || t is ClassNotFoundException || t is NoClassDefFoundError ->
                AppLang.t(
                    "کلاس‌های sherpa-onnx داخل این بیلد نیست (دانلود موتور هنگام ساخت برنامه انجام نشده یا نسخه‌اش قدیمی است).",
                    "The sherpa-onnx classes aren't in this build (the engine wasn't fetched while building, or it's too old)."
                )
            else -> t.javaClass.simpleName + (if (msg.isBlank()) "" else ": " + msg.take(160))
        }
    }
}
