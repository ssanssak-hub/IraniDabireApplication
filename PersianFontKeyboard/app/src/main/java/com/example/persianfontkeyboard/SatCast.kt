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
class SatCastOptionsProvider : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions =
        CastOptions.Builder()
            .setReceiverApplicationId(com.google.android.gms.cast.CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
            .setCastMediaOptions(CastMediaOptions.Builder().setMediaSessionEnabled(false).setNotificationOptions(null).build())
            .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}

/**
 * پخش کانال روی Chromecast. دستگاه گیرنده خودش لینک را می‌گیرد؛ پس هدرهای ویژه (Referer، رمز) ارسال نمی‌شود
 * و کانال‌هایی که به آن‌ها نیاز دارند روی تلویزیون پخش نمی‌شوند. ترجمه/دوبلهٔ زنده فقط روی گوشی است.
 * همهٔ کارها بی‌صدا شکست می‌خورند اگر گوشی خدمات Google Play ندارد ([available] = false).
 */
class SatCast(
    private val ctx: Context,
    private val currentLocal: () -> androidx.media3.common.Player?,
    private val currentMedia: () -> Triple<String, String, String>?, // نشانی، عنوان، نشانی لوگو
    private val onState: (Boolean) -> Unit
) {
    private var cast: CastPlayer? = null
    var available = false
        private set
    val casting: Boolean get() = cast?.isCastSessionAvailable == true

    init {
        try {
            val cc = CastContext.getSharedInstance(ctx)
            val p = CastPlayer(cc)
            p.setSessionAvailabilityListener(object : SessionAvailabilityListener {
                override fun onCastSessionAvailable() { startRemote() }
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

    /** ارسال کانال فعلی به تلویزیون (و بی‌صدا/توقف پخش گوشی). */
    fun startRemote() {
        val c = cast ?: return
        val m = currentMedia() ?: return
        val b = MediaItem.Builder().setUri(m.first)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(m.second).also { if (m.third.startsWith("http")) it.setArtworkUri(android.net.Uri.parse(m.third)) }.build())
        mime(m.first)?.let { b.setMimeType(it) }
        try {
            currentLocal()?.pause()
            c.setMediaItem(b.build())
            c.prepare()
            c.playWhenReady = true
            onState(true)
        } catch (_: Throwable) {
        }
    }

    /** نشست پایان یافت: پخش محلی دوباره از لبهٔ زنده ادامه می‌یابد. */
    fun stopRemote() {
        try { cast?.stop() } catch (_: Throwable) { }
        try {
            currentLocal()?.let { it.seekToDefaultPosition(); it.play() }
        } catch (_: Throwable) {
        }
        onState(false)
    }

    /** کانال عوض شد: اگر در حال Cast هستیم، کانال جدید را بفرست. */
    fun channelChanged() { if (casting) startRemote() }

    fun release() {
        try { cast?.setSessionAvailabilityListener(null); cast?.release() } catch (_: Throwable) { }
        cast = null
    }
}
