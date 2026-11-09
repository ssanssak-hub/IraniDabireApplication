package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Movie
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * لایهٔ «تم چندرسانه‌ای» روی همهٔ صفحه‌های برنامه.
 *
 * ▪ استیکر متحرک WebP و گیف: با ImageDecoder (اندروید ۹+) یا Movie (اندروید قدیمی‌تر یا
 *   وقتی سرعت گیف روی ۱۰۰٪ نیست). عکس ثابت هم پشتیبانی می‌شود.
 * ▪ فیلم: MediaPlayer + TextureView با برش ابتدا/انتها، تکرار، سرعت، محو لبه‌ها و صدا.
 * ▪ همهٔ تنظیمات (شدت، افکت رنگ، چرخش/آینه، زوم، بلور...) هر حدود نیم‌ثانیه دوباره خوانده
 *   می‌شود؛ پس تغییر تنظیمات بدون ساخت دوبارهٔ صفحه اعمال می‌شود.
 * ▪ لمس را نمی‌گیرد؛ وقتی صفحه دیده نمی‌شود (Activity متوقف) پخش و دیکودر آزاد می‌شود؛
 *   در صرفه‌جویی باتری (اگر تنظیم شده باشد) متوقف می‌شود.
 * ▪ اگر فایل خراب باشد یا دستگاه نتواند پخشش کند، لایه بی‌صدا خاموش می‌ماند و برنامه کرش نمی‌کند.
 */
class MultimediaThemeView(context: Context) : FrameLayout(context) {

    companion object {
        private const val RELOAD_EVERY_MS = 600L
        private const val POLL_MS = 120L
        private const val FADE_MS = 700f
    }

    private val main = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density

    private var media: MultimediaThemeManager.MediaInfo? = null
    private var settings: MultimediaThemeManager.Settings = MultimediaThemeManager.settings(context)
    private var rev = -1
    private var contentSig = ""

    private var imageLayer: MultimediaImageLayer? = null
    private var textureView: TextureView? = null
    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var playerReady = false
    private var vidW = 0
    private var vidH = 0

    private var failed = false
    private var paused = false
    private var windowShown = false
    private var loadToken = 0
    private var fadeFactor = 1f
    private var polling = false
    private val videoMatrix = Matrix()

    private val reloadTick = object : Runnable {
        override fun run() {
            reload()
            if (isAttachedToWindow && windowShown) main.postDelayed(this, RELOAD_EVERY_MS)
        }
    }

    private val pollTick = object : Runnable {
        override fun run() {
            poll()
            if (polling && player != null && playerReady) main.postDelayed(this, POLL_MS)
        }
    }

    // ------------------------------------------------------------------
    // چرخهٔ عمر
    // ------------------------------------------------------------------

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        windowShown = windowVisibility == View.VISIBLE
        if (windowShown) startTicks()
    }

    override fun onDetachedFromWindow() {
        stopTicks()
        releaseContent()
        contentSig = ""
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowShown = visibility == View.VISIBLE
        if (windowShown) {
            if (isAttachedToWindow) startTicks()
        } else {
            // صفحه دیده نمی‌شود: دیکودر و حافظه آزاد می‌شوند؛ هنگام بازگشت دوباره ساخته می‌شود
            stopTicks()
            releaseContent()
            contentSig = ""
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateTransform()
    }

    private fun startTicks() {
        main.removeCallbacks(reloadTick)
        main.post(reloadTick)
    }

    private fun stopTicks() {
        main.removeCallbacks(reloadTick)
        main.removeCallbacks(pollTick)
        polling = false
    }

    // ------------------------------------------------------------------
    // بارگذاری مجدد تنظیمات و رسانه
    // ------------------------------------------------------------------

    private fun useMovie(info: MultimediaThemeManager.MediaInfo, s: MultimediaThemeManager.Settings): Boolean =
        info.kind == MultimediaThemeManager.MediaKind.ANIMATED_IMAGE &&
            info.path.endsWith(".gif", ignoreCase = true) &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || s.speedPercent != 100)

    private fun reload() {
        if (!MultimediaThemeManager.isEnabled(context)) {
            // کاربر تم را خاموش یا رسانه را حذف کرده؛ لایه خودش را برمی‌دارد
            val p = parent as? ViewGroup
            if (p != null) post { p.removeView(this) }
            return
        }
        val info = MultimediaThemeManager.activeMedia(context) ?: return
        val newSettings = MultimediaThemeManager.settings(context)
        val newRev = MultimediaThemeManager.revision(context)

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val nowPaused = newSettings.pauseInPowerSave && pm?.isPowerSaveMode == true

        val sig = "${info.path}|${useMovie(info, newSettings)}"
        val settingsChanged = newSettings != settings
        settings = newSettings

        if (newRev != rev) failed = false
        if (failed) return

        if (newRev != rev || sig != contentSig) {
            rev = newRev
            media = info
            contentSig = sig
            rebuildContent()
        } else if (settingsChanged) {
            applySettings()
        }
        if (nowPaused != paused) {
            paused = nowPaused
            updatePlaying()
        }
    }

    private fun shouldRun(): Boolean = isAttachedToWindow && windowShown && !paused && !failed

    private fun markFailed() {
        failed = true
        releaseContent()
    }

    // ------------------------------------------------------------------
    // ساخت محتوا
    // ------------------------------------------------------------------

    private fun rebuildContent() {
        releaseContent()
        val info = media ?: return
        if (info.isVideo) buildVideo() else loadImage(info)
    }

    private fun releaseContent() {
        loadToken++
        releasePlayer()
        textureView?.let {
            it.surfaceTextureListener = null
            removeView(it)
        }
        textureView = null
        imageLayer?.let {
            it.release()
            removeView(it)
        }
        imageLayer = null
        alpha = 1f
    }

    // ---------------------------- فیلم ----------------------------

    private fun buildVideo() {
        val tv = TextureView(context)
        tv.isOpaque = false
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                startPlayer(st)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                updateTransform()
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                releasePlayer()
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
        textureView = tv
        addView(tv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        applySettings()
    }

    private fun startPlayer(st: SurfaceTexture) {
        val info = media ?: return
        releasePlayer()
        val sf = Surface(st)
        surface = sf
        val mp = MediaPlayer()
        player = mp
        playerReady = false
        try {
            mp.setDataSource(info.path)
            mp.setSurface(sf)
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            mp.isLooping = false
            mp.setOnPreparedListener { p -> if (p === player) onPrepared(p) }
            mp.setOnVideoSizeChangedListener { p, w, h ->
                if (p === player && w > 0 && h > 0) {
                    vidW = w
                    vidH = h
                    updateTransform()
                }
            }
            mp.setOnCompletionListener { p -> if (p === player) onCompleted(p) }
            mp.setOnErrorListener { p, _, _ ->
                if (p === player) markFailed()
                true
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            markFailed()
        }
    }

    private fun startMs(durMs: Int): Int =
        min((settings.trimStartSec * 1000f).toInt(), max(0, durMs - 500)).coerceAtLeast(0)

    private fun endMs(durMs: Int): Int =
        max(durMs - (settings.trimEndSec * 1000f).toInt(), startMs(durMs) + 500).coerceAtMost(durMs)

    private fun seek(mp: MediaPlayer, ms: Int) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mp.seekTo(ms.toLong(), MediaPlayer.SEEK_CLOSEST)
            } else {
                mp.seekTo(ms)
            }
        }
    }

    private fun onPrepared(mp: MediaPlayer) {
        playerReady = true
        if (mp.videoWidth > 0 && mp.videoHeight > 0) {
            vidW = mp.videoWidth
            vidH = mp.videoHeight
        } else {
            media?.let {
                vidW = it.width
                vidH = it.height
            }
        }
        applyVolume()
        val dur = runCatching { mp.duration }.getOrDefault(0)
        if (dur > 0) {
            val from = startMs(dur)
            val resume = MultimediaThemeOverlay.resumePosition(rev)
            // ادامه از همان نقطه‌ای که صفحهٔ قبلی رسیده بود تا بین صفحه‌ها پرش دیده نشود
            val target = if (resume in (from + 1) until endMs(dur)) resume else from
            if (target > 0) seek(mp, target)
        }
        updateTransform()
        updatePlaying()
    }

    private fun onCompleted(mp: MediaPlayer) {
        if (settings.loop && shouldRun()) {
            val dur = runCatching { mp.duration }.getOrDefault(0)
            seek(mp, startMs(dur))
            runCatching { mp.start() }
            applySpeed()
        }
    }

    private fun applyVolume() {
        val mp = player ?: return
        val v = if (settings.muted) 0f else settings.volume.coerceIn(0, 100) / 100f
        runCatching { mp.setVolume(v, v) }
    }

    private fun applySpeed() {
        val mp = player ?: return
        if (!playerReady) return
        runCatching {
            val pp = PlaybackParams()
            pp.speed = settings.speedPercent.coerceIn(25, 300) / 100f
            mp.playbackParams = pp
        }
    }

    private fun poll() {
        val mp = player ?: return
        if (!playerReady) return
        val dur = runCatching { mp.duration }.getOrDefault(0)
        if (dur <= 0) return
        val pos = runCatching { mp.currentPosition }.getOrDefault(0)
        val from = startMs(dur)
        val to = endMs(dur)
        MultimediaThemeOverlay.rememberPosition(rev, pos)

        if (pos >= to - 40) {
            if (settings.loop) {
                seek(mp, from)
            } else {
                runCatching { mp.pause() }
                polling = false
            }
        }

        fadeFactor = if (settings.fadeEdges) {
            min((pos - from) / FADE_MS, (to - pos) / FADE_MS).coerceIn(0f, 1f)
        } else 1f
        alpha = settings.intensity.coerceIn(5, 100) / 100f * fadeFactor
    }

    private fun releasePlayer() {
        val mp = player ?: return
        if (playerReady) {
            runCatching { MultimediaThemeOverlay.rememberPosition(rev, mp.currentPosition) }
        }
        player = null
        playerReady = false
        polling = false
        main.removeCallbacks(pollTick)
        runCatching {
            mp.setOnPreparedListener(null)
            mp.setOnCompletionListener(null)
            mp.setOnErrorListener(null)
            mp.setOnVideoSizeChangedListener(null)
        }
        runCatching { mp.stop() }
        runCatching { mp.release() }
        surface?.let { runCatching { it.release() } }
        surface = null
    }

    // ---------------------------- تصویر / گیف / استیکر ----------------------------

    private fun loadImage(info: MultimediaThemeManager.MediaInfo) {
        val token = ++loadToken
        val movieMode = useMovie(info, settings)
        val dm = resources.displayMetrics
        val maxDim = max(max(dm.widthPixels, dm.heightPixels) * 3 / 2, 800)
        Thread {
            var d: Drawable? = null
            var mv: Movie? = null
            try {
                if (movieMode) {
                    @Suppress("DEPRECATION")
                    mv = Movie.decodeFile(info.path)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    d = decodeModern(info.path, maxDim)
                } else {
                    d = decodeLegacy(info.path, maxDim)
                }
            } catch (_: Throwable) {
                // خرابی فایل یا کمبود حافظه: پایین‌تر به‌عنوان «ناموفق» برخورد می‌شود
            }
            val finalDrawable = d
            val finalMovie = mv
            main.post {
                if (token != loadToken || !isAttachedToWindow) return@post
                @Suppress("DEPRECATION")
                val movieOk = finalMovie != null && finalMovie.width() > 0 && finalMovie.height() > 0
                if (finalDrawable == null && !movieOk) {
                    markFailed()
                    return@post
                }
                installImage(finalDrawable, if (movieOk) finalMovie else null)
            }
        }.start()
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeModern(path: String, maxDim: Int): Drawable? =
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(File(path))) { decoder, info, _ ->
            val big = max(info.size.width, info.size.height)
            if (big > maxDim) decoder.setTargetSampleSize((big + maxDim - 1) / maxDim)
        }

    private fun decodeLegacy(path: String, maxDim: Int): Drawable? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > maxDim) sample *= 2
        val bmp: Bitmap = BitmapFactory.decodeFile(
            path,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
        ) ?: return null
        return BitmapDrawable(resources, bmp)
    }

    private fun installImage(d: Drawable?, mv: Movie?) {
        val layer = MultimediaImageLayer(context)
        layer.setContent(d, mv)
        imageLayer = layer
        addView(layer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        applySettings()
        updatePlaying()
    }

    // ------------------------------------------------------------------
    // اعمال تنظیمات
    // ------------------------------------------------------------------

    private fun updatePlaying() {
        imageLayer?.setPlaying(shouldRun())
        val mp = player ?: return
        if (!playerReady) return
        if (shouldRun()) {
            val running = runCatching { mp.isPlaying }.getOrDefault(false)
            if (!running) {
                runCatching { mp.start() }
                applySpeed()
            }
            if (!polling) {
                polling = true
                main.removeCallbacks(pollTick)
                main.post(pollTick)
            }
        } else {
            runCatching { if (mp.isPlaying) mp.pause() }
            polling = false
            main.removeCallbacks(pollTick)
        }
    }

    private fun updateTransform() {
        val tv = textureView ?: return
        val vw = width.toFloat()
        val vh = height.toFloat()
        if (vw <= 0f || vh <= 0f || vidW <= 0 || vidH <= 0) return
        // سطح تکسچر ابتدا کش‌آمده تا اندازهٔ View است؛ پیش‌مقیاس آن را به اندازهٔ واقعی فیلم برمی‌گرداند.
        MultimediaMatrix.build(
            videoMatrix, vidW.toFloat(), vidH.toFloat(), vw, vh, settings,
            vidW / vw, vidH / vh
        )
        tv.setTransform(videoMatrix)
    }

    private fun applySettings() {
        val s = settings
        if (fadeFactor >= 1f || !s.fadeEdges) {
            fadeFactor = 1f
            alpha = s.intensity.coerceIn(5, 100) / 100f
        }
        val filter = MultimediaThemeManager.colorFilter(s)
        textureView?.setLayerPaint(filter?.let { f -> Paint().apply { colorFilter = f } })
        imageLayer?.applySettings(s)
        applyVolume()
        applySpeed()
        updateTransform()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyBlur(MultimediaThemeManager.blurRadiusPx(s, density))
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun applyBlur(radius: Float) {
        runCatching {
            if (radius > 0f) {
                setRenderEffect(RenderEffect.createBlurEffect(radius, radius, Shader.TileMode.CLAMP))
            } else {
                setRenderEffect(null)
            }
        }
    }
}

/** ماتریس قرارگرفتن محتوا (فیلم/تصویر) در صفحه با درنظرگرفتن نحوهٔ نمایش، زوم، چرخش و آینه. */
internal object MultimediaMatrix {

    fun build(
        m: Matrix,
        cw: Float,
        ch: Float,
        vw: Float,
        vh: Float,
        s: MultimediaThemeManager.Settings,
        preX: Float = 1f,
        preY: Float = 1f
    ) {
        val swap = s.rotate == 90 || s.rotate == 270
        val ew = if (swap) ch else cw
        val eh = if (swap) cw else ch
        var sx = 1f
        var sy = 1f
        when (s.fit) {
            MultimediaThemeManager.FitMode.COVER -> {
                val k = max(vw / ew, vh / eh)
                sx = k
                sy = k
            }
            MultimediaThemeManager.FitMode.CONTAIN -> {
                val k = min(vw / ew, vh / eh)
                sx = k
                sy = k
            }
            MultimediaThemeManager.FitMode.STRETCH -> {
                sx = vw / ew
                sy = vh / eh
            }
        }
        val z = s.zoomPercent.coerceIn(100, 300) / 100f

        m.reset()
        if (preX != 1f || preY != 1f) m.postScale(preX, preY)
        m.postTranslate(-cw / 2f, -ch / 2f)
        m.postScale(if (s.flipH) -1f else 1f, if (s.flipV) -1f else 1f)
        if (s.rotate != 0) m.postRotate(s.rotate.toFloat())
        m.postScale(sx * z, sy * z)
        m.postTranslate(vw / 2f, vh / 2f)
    }
}

/** لایهٔ رسم تصویر ثابت، استیکر/گیف متحرک (Drawable) یا گیف با سرعت دلخواه (Movie). */
@Suppress("DEPRECATION")
internal class MultimediaImageLayer(context: Context) : View(context) {

    private var drawable: Drawable? = null
    private var movie: Movie? = null
    private var contentW = 0
    private var contentH = 0
    private var settings: MultimediaThemeManager.Settings? = null
    private val matrix = Matrix()
    private val moviePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var playing = false
    private var movieStartMs = 0L

    fun setContent(d: Drawable?, mv: Movie?) {
        drawable = d
        movie = mv
        if (d != null) {
            d.callback = this
            contentW = d.intrinsicWidth
            contentH = d.intrinsicHeight
        } else if (mv != null) {
            contentW = mv.width()
            contentH = mv.height()
            // Movie روی لایهٔ سخت‌افزاری درست رسم نمی‌شود
            setLayerType(LAYER_TYPE_SOFTWARE, null)
        }
        movieStartMs = SystemClock.uptimeMillis()
        invalidate()
    }

    fun applySettings(s: MultimediaThemeManager.Settings) {
        settings = s
        val filter = MultimediaThemeManager.colorFilter(s)
        drawable?.colorFilter = filter
        moviePaint.colorFilter = filter
        (drawable as? AnimatedImageDrawable)?.repeatCount =
            if (s.loop) AnimatedImageDrawable.REPEAT_INFINITE else 0
        invalidate()
    }

    fun setPlaying(p: Boolean) {
        playing = p
        val anim = drawable as? AnimatedImageDrawable
        if (anim != null) {
            if (p && !anim.isRunning) anim.start()
            if (!p && anim.isRunning) anim.stop()
        }
        if (movie != null) invalidate()
    }

    fun release() {
        playing = false
        (drawable as? AnimatedImageDrawable)?.let { runCatching { it.stop() } }
        drawable?.callback = null
        drawable = null
        movie = null
    }

    override fun verifyDrawable(who: Drawable): Boolean = who === drawable || super.verifyDrawable(who)

    override fun onDraw(canvas: Canvas) {
        val s = settings ?: return
        val cw = contentW
        val ch = contentH
        if (cw <= 0 || ch <= 0 || width <= 0 || height <= 0) return

        MultimediaMatrix.build(matrix, cw.toFloat(), ch.toFloat(), width.toFloat(), height.toFloat(), s)
        val saved = canvas.save()
        canvas.concat(matrix)

        val d = drawable
        val mv = movie
        if (d != null) {
            d.setBounds(0, 0, cw, ch)
            d.draw(canvas)
        } else if (mv != null) {
            val dur = mv.duration()
            var t = 0
            var more = false
            if (dur > 0) {
                val elapsed = (SystemClock.uptimeMillis() - movieStartMs) * s.speedPercent.coerceIn(25, 300) / 100L
                if (s.loop) {
                    t = (elapsed % dur).toInt()
                    more = true
                } else {
                    t = min(elapsed, (dur - 1).toLong()).toInt()
                    more = elapsed < dur
                }
            }
            mv.setTime(t)
            mv.draw(canvas, 0f, 0f, moviePaint)
            if (playing && more) postInvalidateDelayed(40L)
        }
        canvas.restoreToCount(saved)
    }
}

/**
 * ثبت و مدیریت لایهٔ تم چندرسانه‌ای روی Activityها.
 * ThemeManager.apply برای همهٔ صفحه‌ها ensureLifecycle را صدا می‌زند.
 */
object MultimediaThemeOverlay {

    private const val OVERLAY_TAG = "persian_multimedia_theme_overlay"

    @Volatile
    private var lifecycleRegistered = false

    // آخرین نقطهٔ پخش فیلم؛ صفحهٔ بعدی از همان‌جا ادامه می‌دهد تا بین صفحه‌ها پرش نباشد.
    private var resumeRev = -1
    private var resumePosMs = 0

    fun rememberPosition(rev: Int, posMs: Int) {
        resumeRev = rev
        resumePosMs = posMs
    }

    fun resumePosition(rev: Int): Int = if (rev == resumeRev) resumePosMs else 0

    private fun isEditorScreen(a: Activity): Boolean =
        a is FreeDesignActivity || a is ImageTextEditorActivity || a is SubtitleBurnActivity

    private fun shouldShow(a: Activity): Boolean {
        if (!MultimediaThemeManager.isEnabled(a)) return false
        // کاربر در «تنظیمات منو اصلی ← اولویت در تداخل» برای این صفحه، ظاهر منو یا انیمیشن خود صفحه را برگزیده است
        if (MenuLookPolicy.themeOverlayHidden(a)) return false
        if (!MultimediaThemeManager.settings(a).showOnEditors && isEditorScreen(a)) return false
        return true
    }

    private fun findOverlay(root: ViewGroup): View? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child.tag == OVERLAY_TAG) return child
        }
        return null
    }

    /** لایهٔ تم چندرسانه‌ای را (در صورت فعال بودن) به این Activity اضافه یا از آن حذف می‌کند. */
    fun applyToActivity(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        MultimediaThemeManager.normalize(activity)
        val decor = activity.window?.decorView as? ViewGroup ?: return
        val existing = findOverlay(decor)
        if (!shouldShow(activity)) {
            existing?.let { decor.removeView(it) }
            return
        }
        if (existing != null) {
            existing.bringToFront()
            return
        }
        val view = MultimediaThemeView(activity).apply {
            tag = OVERLAY_TAG
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        decor.addView(
            view,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    /** توسط ThemeManager.apply برای همهٔ Activityها یک‌بار ثبت می‌شود. */
    fun ensureLifecycle(context: Context) {
        if (lifecycleRegistered) return
        val app = context.applicationContext as? Application ?: return
        lifecycleRegistered = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                activity.window?.decorView?.post { applyToActivity(activity) }
            }

            override fun onActivityResumed(activity: Activity) {
                applyToActivity(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
