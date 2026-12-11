package com.example.persianfontkeyboard.mediatext

import android.content.Context
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.example.persianfontkeyboard.AppLang
import java.io.File

/**
 * صدای افزوده (مثلاً دوبلهٔ دانلودشده) برای «پخش زنده فیلم».
 * یک پلیر صوتی جدا هم‌زمان با فیلم پخش می‌شود (مکث، پرش، سرعت و تأخیر هماهنگ)، و بلندی صدای اصلی و صدای دوبله
 * جدا تنظیم می‌شود. حالت‌ها: فقط دوبله (صدای اصلی بی‌صدا)، هر دو، یا فقط صدای اصلی.
 * بی‌صداکردن برگشت‌پذیر است و فایل فیلم را عوض نمی‌کند؛ حذف همیشگیِ صدای اصلی در «ساخت فیلم با این صدا» انجام می‌شود.
 * همهٔ توابع روی نخ اصلی صدا زده می‌شوند.
 */
@UnstableApi
class ExtraAudioMixer(
    private val ctx: Context,
    private val mainPlayer: () -> ExoPlayer?,
    private val key: () -> String,
    private val say: (String) -> Unit
) {
    var s = DubSettings()
        private set

    private var dub: ExoPlayer? = null
    private var boost: LoudnessEnhancer? = null
    private var hooked: ExoPlayer? = null
    private val handler = Handler(Looper.getMainLooper())

    val active: Boolean get() = dub != null

    private fun prefs() = ctx.getSharedPreferences("dub_mix", Context.MODE_PRIVATE)

    private val mainListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) = syncPlay()
        override fun onPlaybackParametersChanged(p: PlaybackParameters) { dub?.playbackParameters = PlaybackParameters(p.speed) }
        override fun onPositionDiscontinuity(o: Player.PositionInfo, n: Player.PositionInfo, reason: Int) = seekDub()
        override fun onPlaybackStateChanged(state: Int) {
            if (state == Player.STATE_BUFFERING) dub?.pause() else syncPlay()
        }
    }

    /** تنظیمات ذخیره‌شدهٔ این فیلم را می‌خواند و اگر صدایی افزوده بود پلیر صوتی را می‌سازد. */
    fun load() {
        detach(keepSettings = false)
        s = DubSettings.fromJson(prefs().getString("s_" + key(), null))
        if (s.source != null) attach()
        apply()
    }

    private fun save() {
        prefs().edit().putString("s_" + key(), s.toJson()).apply()
    }

    fun setSource(src: String?, name: String) {
        s.source = src
        s.name = name
        save()
        if (src == null) detach(keepSettings = true) else { detachPlayerOnly(); attach() }
        apply()
    }

    fun setMode(m: DubMode) { s.mode = m; save(); apply() }
    fun setOrigPercent(p: Int) { s.origPercent = p.coerceIn(0, 100); save(); apply() }
    fun setDubPercent(p: Int) { s.dubPercent = p.coerceIn(0, 200); save(); apply() }
    fun setOffset(ms: Long) { s.offsetMs = ms.coerceIn(-60_000L, 60_000L); save(); seekDub() }

    private fun attach() {
        val src = s.source ?: return
        val main = mainPlayer() ?: return
        try {
            val p = ExoPlayer.Builder(ctx).build()
            p.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                false // تمرکز صدا را فیلم دارد؛ پلیر دوبله نباید فیلم را قطع کند
            )
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
            p.addListener(object : Player.Listener {
                override fun onPlayerError(error: PlaybackException) {
                    say(AppLang.t("پخش صدای دوبله ممکن نشد: ", "Couldn't play the dub audio: ") + (error.message ?: ""))
                }
            })
            val uri = if (src.startsWith("/")) Uri.fromFile(File(src)) else Uri.parse(src)
            p.setMediaItem(MediaItem.fromUri(uri))
            p.playbackParameters = PlaybackParameters(main.playbackParameters.speed)
            p.prepare()
            dub = p
            try {
                boost = LoudnessEnhancer(p.audioSessionId).also { it.enabled = true }
            } catch (_: Throwable) {
                boost = null
            }
            main.addListener(mainListener)
            hooked = main
            seekDub()
            syncPlay()
        } catch (t: Throwable) {
            say(AppLang.t("افزودن صدا ناموفق بود: ", "Adding the audio failed: ") + (t.message ?: ""))
            detachPlayerOnly()
        }
    }

    private fun detachPlayerOnly() {
        try { hooked?.removeListener(mainListener) } catch (_: Throwable) { }
        hooked = null
        try { boost?.release() } catch (_: Throwable) { }
        boost = null
        try { dub?.release() } catch (_: Throwable) { }
        dub = null
    }

    private fun detach(keepSettings: Boolean) {
        detachPlayerOnly()
        if (!keepSettings) s = DubSettings()
        AudioMix.originalFactor = 1f
        try { mainPlayer()?.volume = 1f } catch (_: Throwable) { }
    }

    /** بلندی‌ها و پخش/توقف را بر اساس تنظیمات اعمال می‌کند. */
    fun apply() {
        val d = dub
        if (d == null) {
            AudioMix.originalFactor = 1f
            try { mainPlayer()?.volume = 1f } catch (_: Throwable) { }
            return
        }
        val f = DubMath.originalFactor(s.mode, s.origPercent)
        AudioMix.originalFactor = f
        try { mainPlayer()?.volume = f } catch (_: Throwable) { }
        d.volume = DubMath.dubVolume(s.mode, s.dubPercent)
        try { boost?.setTargetGain(DubMath.boostMillibel(s.dubPercent)) } catch (_: Throwable) { }
        syncPlay()
    }

    private fun syncPlay() {
        val d = dub ?: return
        val m = mainPlayer() ?: return
        val want = m.isPlaying && DubMath.dubShouldPlay(s.mode) && m.currentPosition - s.offsetMs >= 0
        if (d.playWhenReady != want) d.playWhenReady = want
    }

    private fun seekDub() {
        val d = dub ?: return
        val m = mainPlayer() ?: return
        val pos = m.currentPosition - s.offsetMs
        if (pos < 0) { d.pause(); d.seekTo(0) } else d.seekTo(pos)
        syncPlay()
    }

    /** هر ۲۰۰ میلی‌ثانیه از ضربان پلیر صدا زده می‌شود: اگر دو صدا از هم دور شدند دوبله دوباره همگام می‌شود. */
    fun tick() {
        val d = dub ?: return
        val m = mainPlayer() ?: return
        if (!m.isPlaying || !DubMath.dubShouldPlay(s.mode)) return
        if (m.currentPosition - s.offsetMs < 0) return
        if (d.playbackState == Player.STATE_READY && DubMath.needsResync(m.currentPosition, d.currentPosition, s.offsetMs)) seekDub()
        else if (!d.playWhenReady) syncPlay()
    }

    fun release() {
        handler.removeCallbacksAndMessages(null)
        detachPlayerOnly()
        AudioMix.originalFactor = 1f
    }
}
