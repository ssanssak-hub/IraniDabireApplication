package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.translate.LocalHlsProxy

/**
 * پلِ https برای هر کاری که نشانی اینترنتی را به FFmpeg می‌دهد (ضبط، کلیپ، خواندن صدای زنده، …).
 *
 * اگر FFmpegِ برنامه پروتکل https نداشته باشد («https protocol not found»)، نشانی از [LocalHlsProxy]
 * (پراکسی http محلی با TLS خودِ اندروید) رد می‌شود. اگر داشته باشد، نشانی بدون تغییر می‌ماند.
 *
 * استفاده:
 * ```
 * val h = FfmpegHttpsBridge.open(url, headers)
 * ... FFmpeg را با h.url اجرا کن ...
 * h.close()   // وقتی کار FFmpeg تمام شد
 * ```
 * از نخ اصلی صدا نزنید (اولین بار FFmpeg را برای بررسی اجرا می‌کند).
 */
object FfmpegHttpsBridge {

    class Handle internal constructor(
        /** نشانی‌ای که باید به FFmpeg داده شود. */
        val url: String,
        private val proxy: LocalHlsProxy?
    ) {
        /** آیا نشانی از پراکسی محلی می‌گذرد. */
        val proxied: Boolean get() = proxy != null
        fun close() {
            try { proxy?.stop() } catch (_: Throwable) { }
        }
    }

    /** هرگز استثنا نمی‌دهد؛ اگر پراکسی نشد، نشانی اصلی را برمی‌گرداند. */
    fun open(url: String, headers: Map<String, String>): Handle {
        if (!url.startsWith("https", true)) return Handle(url, null)
        val has = try { FfmpegSupport.supportsHttps() } catch (_: Throwable) { false }
        if (has) return Handle(url, null)
        return try {
            val ua = headers.entries.firstOrNull { it.key.equals("User-Agent", true) }?.value ?: StreamNet.DEFAULT_UA
            val px = LocalHlsProxy(headers, ua)
            if (px.start()) Handle(px.wrap(url), px) else Handle(url, null)
        } catch (_: Throwable) {
            Handle(url, null)
        }
    }
}
