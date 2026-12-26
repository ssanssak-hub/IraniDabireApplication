package com.example.persianfontkeyboard

import android.content.Context
import android.view.View
import androidx.appcompat.view.ContextThemeWrapper
import androidx.mediarouter.app.MediaRouteButton
import androidx.media3.cast.CastPlayer
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.media.CastMediaOptions

/** تنظیم Chromecast: گیرندهٔ پیش‌فرض گوگل که لینک عمومی را خودش باز می‌کند. */
class StreamCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(com.google.android.gms.cast.CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setCastMediaOptions(CastMediaOptions.Builder().setMediaSessionEnabled(false).setNotificationOptions(null).build())
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * پخش روی Chromecast؛ مشترک بین «پخش زنده شبکه‌های تلویزیونی و رادیویی» (کانال زنده) و «پخش زنده فیلم» (فیلم/VOD).
 * دستگاه گیرنده خودش لینک را می‌گیرد؛ پس هدرهای ویژه (Referer، رمز) ارسال نمی‌شود
 * و لینک‌هایی که به آن‌ها نیاز دارند روی تلویزیون پخش نمی‌شوند. ترجمه/دوبلهٔ زنده فقط روی گوشی است؛
 * برای دیدن فیلمِ همراه ترجمه/دوبله روی تلویزیون، نسخهٔ ساخته‌شده فرستاده می‌شود (ر.ک. پخش زنده فیلم).
 * همهٔ کارها بی‌صدا شکست می‌خورند اگر گوشی خدمات Google Play ندارد ([available] = false).
 *
 * تنظیمات اختیاری (پیش‌فرض‌ها همان رفتار قبلیِ کانال زنده را می‌دهند):
 *  • [vod]: فیلم است؛ ارسال از موقعیت فعلی شروع می‌شود و با پایان ارسال، پخش گوشی از همان نقطه ادامه می‌یابد.
 *  • [onSessionStart]: اگر true برگرداند، با شروع نشست خودکار چیزی فرستاده نمی‌شود و مالک بعد از انتخاب کاربر [startRemote] را صدا می‌زند.
 */
class StreamCast(
    private val ctx: Context,
    private val currentLocal: () -> androidx.media3.common.Player?,
    private val currentMedia: () -> Triple<String, String, String>?, // نشانی، عنوان، نشانی لوگو
    private val onState: (Boolean) -> Unit
) {
    private var cast: CastPlayer? = null
    var available = false
        private set

    /** فیلم (VOD) است نه کانال زنده. */
    var vod = false

    /** موقعیت شروع روی تلویزیون (میلی‌ثانیه)؛ فقط برای [vod]. */
    var startPositionMs: () -> Long = { 0L }

    /** نوع فایل (MIME) اگر از روی پسوند نشانی قابل‌تشخیص نیست؛ null = تشخیص خودکار. */
    var mimeType: () -> String? = { null }

    /**
     * با آماده‌شدن نشست Cast صدا زده می‌شود. اگر true برگرداند، ارسال خودکار انجام نمی‌شود (نشست «نگه داشته» می‌ماند)
     * و مالک باید بعد از انتخاب کاربر [startRemote] را صدا بزند.
     */
    var onSessionStart: (() -> Boolean)? = null

    @Volatile private var held = false

    /** آخرین موقعیتِ شناخته‌شدهٔ پخش روی تلویزیون (برای ادامه از همان نقطه روی گوشی). */
    @Volatile var lastRemotePosMs = 0L
        private set

    /** نشست Cast برقرار است (چه چیزی فرستاده شده باشد چه نه). */
    val sessionAvailable: Boolean get() = cast?.isCastSessionAvailable == true

    /** پخش واقعاً روی تلویزیون است (نشست برقرار و ارسال از سوی مالک «نگه داشته» نشده). */
    val casting: Boolean get() = sessionAvailable && !held

    init {
        try {
            val cc = CastContext.getSharedInstance(ctx)
            val p = CastPlayer(cc)
            p.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() {
                    val hold = try { onSessionStart?.invoke() == true } catch (_: Throwable) { false }
                    if (hold) held = true else startRemote()
                }
                override fun onCastSessionUnavailable() { stopRemote() }
            })
            cast = p
            available = true
        } catch (_: Throwable) {
            available = false
        }
    }

    /** دکمهٔ انتخاب دستگاه؛ null اگر Cast در دسترس نیست. */
    fun button(): View? {
        if (!available) return null
        return try {
            val themed = ContextThemeWrapper(ctx, androidx.appcompat.R.style.Theme_AppCompat)
            MediaRouteButton(themed).also { CastButtonFactory.setUpMediaRouteButton(ctx, it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun mime(url: String): String? {
        val l = url.lowercase().substringBefore('?')
        return when {
            l.endsWith(".m3u8") || url.lowercase().contains(".m3u8") -> MimeTypes.APPLICATION_M3U8
            l.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD
            l.endsWith(".mp4") -> MimeTypes.VIDEO_MP4
            else -> null
        }
    }

    /** ارسال پخش فعلی به تلویزیون (و بی‌صدا/توقف پخش گوشی). true = ارسال شروع شد. */
    fun startRemote(): Boolean {
        val c = cast ?: return false
        val m = currentMedia() ?: return false
        held = false
        val b = MediaItem.Builder().setUri(m.first)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(m.second).also { if (m.third.startsWith("http")) it.setArtworkUri(android.net.Uri.parse(m.third)) }.build())
        val mt = try { mimeType() } catch (_: Throwable) { null }
        val mm = mt ?: mime(m.first)
        if (mm != null) b.setMimeType(mm)
        return try {
            val startMs = if (vod) startPositionMs().coerceAtLeast(0L) else 0L
            currentLocal()?.pause()
            lastRemotePosMs = startMs
            if (startMs > 0L) c.setMediaItem(b.build(), startMs) else c.setMediaItem(b.build())
            c.prepare()
            c.playWhenReady = true
            onState(true)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** نشست پایان یافت: پخش محلی ادامه می‌یابد (کانال زنده: از لبهٔ زنده؛ فیلم: از همان نقطه‌ای که روی تلویزیون بود). */
    fun stopRemote() {
        val pos = lastRemotePosMs
        held = false
        try { cast?.stop() } catch (_: Throwable) { }
        try {
            currentLocal()?.let {
                if (vod) { if (pos > 0L) it.seekTo(pos) } else it.seekToDefaultPosition()
                it.play()
            }
        } catch (_: Throwable) {
        }
        lastRemotePosMs = 0L
        onState(false)
    }

    /** کانال عوض شد: اگر در حال Cast هستیم، کانال جدید را بفرست. */
    fun channelChanged() { if (casting) startRemote() }

    // ─── کنترل پخش روی تلویزیون (برای فیلم؛ پیام‌رسانی/اعلان سیستمی Cast خاموش است) ───

    /** موقعیت فعلی روی تلویزیون (میلی‌ثانیه)؛ هر بار صدا زدن آخرین مقدار معتبر را هم نگه می‌دارد. */
    fun remotePosition(): Long {
        val c = cast ?: return lastRemotePosMs
        return try {
            val p = c.currentPosition
            if (p >= 0L) lastRemotePosMs = p
            lastRemotePosMs
        } catch (_: Throwable) {
            lastRemotePosMs
        }
    }

    /** مدت فیلم روی تلویزیون؛ ۰ = نامعلوم. */
    fun remoteDuration(): Long = try {
        val d = cast?.duration ?: 0L
        if (d < 0L) 0L else d
    } catch (_: Throwable) {
        0L
    }

    fun remoteIsPlaying(): Boolean = try { cast?.isPlaying == true } catch (_: Throwable) { false }

    fun remoteEnded(): Boolean = try {
        cast?.playbackState == androidx.media3.common.Player.STATE_ENDED
    } catch (_: Throwable) {
        false
    }

    /** پخش/مکث روی تلویزیون؛ بعد از پایان فیلم، از ابتدا. */
    fun remoteToggle() {
        val c = cast ?: return
        try {
            if (c.isPlaying) c.pause() else {
                if (c.playbackState == androidx.media3.common.Player.STATE_ENDED) c.seekTo(0L)
                c.play()
            }
        } catch (_: Throwable) {
        }
    }

    fun remoteSeekTo(ms: Long) {
        try { cast?.seekTo(ms.coerceAtLeast(0L)) } catch (_: Throwable) { }
    }

    /** فقط پخش روی تلویزیون را متوقف می‌کند (نشست می‌ماند). */
    fun stopMedia() {
        try { cast?.stop() } catch (_: Throwable) { }
    }

    /** نشست Cast را می‌بندد؛ پخش گوشی (از طریق [stopRemote]) ادامه می‌یابد. */
    fun endSession() {
        try {
            CastContext.getSharedInstance(ctx).sessionManager.endCurrentSession(true)
        } catch (_: Throwable) {
            // اگر بستن نشست نشد، دست‌کم پخش گوشی را برگردان
            if (casting || held) stopRemote()
        }
    }

    fun release() {
        try { cast?.setSessionAvailabilityListener(null); cast?.release() } catch (_: Throwable) { }
        cast = null
    }
}
