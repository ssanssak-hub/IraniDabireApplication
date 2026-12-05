package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import com.arthenica.ffmpegkit.FFmpegKit
import java.io.File
import java.io.FileOutputStream

object FreeDesignExporter {

    enum class StaticFormat { PNG, JPEG, WEBP }
    enum class AnimFormat { GIF, MP4, WEBP, STICKER, APNG }

    fun saveStatic(bitmap: Bitmap, file: File, format: StaticFormat) {
        FileOutputStream(file).use { out ->
            val ok = when (format) {
                StaticFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                StaticFormat.JPEG -> bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
                StaticFormat.WEBP -> {
                    val fmt = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
                    else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                    bitmap.compress(fmt, 90, out)
                }
            }
            if (!ok) throw IllegalStateException(AppLang.t("فشرده‌سازی تصویر ناموفق بود", "Compressing the image failed"))
        }
    }

    fun saveAnimatedGif(frames: List<Bitmap>, fps: Int, file: File) {
        if (frames.isEmpty()) throw IllegalStateException(AppLang.t("فریمی برای ذخیره نیست", "There is no frame to save"))
        val w = frames[0].width
        val h = frames[0].height
        val enc = FreeDesignGifEncoder()
        enc.delayCs = (100f / fps.coerceIn(4, 24)).toInt().coerceAtLeast(3)
        enc.repeat = 0
        FileOutputStream(file).use { os ->
            enc.start(os, w, h)
            for (f in frames) enc.addFrame(f)
            enc.finish()
        }
    }

    /** APNG: PNG متحرکِ شفاف با ۸ بیت آلفا و بدون افت کیفیت (بدون وابستگی به FFmpeg). */
    fun saveAnimatedApng(frames: List<Bitmap>, fps: Int, file: File) {
        if (frames.isEmpty()) throw IllegalStateException(AppLang.t("فریمی برای ذخیره نیست", "There is no frame to save"))
        val pngs = frames.map { bmp ->
            val bo = java.io.ByteArrayOutputStream()
            if (!bmp.compress(Bitmap.CompressFormat.PNG, 100, bo)) {
                throw IllegalStateException(AppLang.t("فشرده‌سازی تصویر ناموفق بود", "Compressing the image failed"))
            }
            bo.toByteArray()
        }
        FileOutputStream(file).use { ApngEncoder.write(pngs, fps.coerceIn(4, 30), it) }
    }

    fun saveAnimatedWithFfmpeg(
        context: Context,
        frames: List<Bitmap>,
        fps: Int,
        file: File,
        format: AnimFormat
    ) {
        if (frames.isEmpty()) throw IllegalStateException(AppLang.t("فریمی برای ذخیره نیست", "There is no frame to save"))
        val tmp = File(context.cacheDir, "free_design_frames_${System.currentTimeMillis()}")
        tmp.mkdirs()
        try {
            frames.forEachIndexed { i, bmp ->
                val f = File(tmp, "frame_%04d.png".format(i))
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            val pattern = File(tmp, "frame_%04d.png").absolutePath
            val cmd = when (format) {
                AnimFormat.GIF ->
                    "-y -framerate $fps -i \"$pattern\" -vf \"split[s0][s1];[s0]palettegen[p];[s1][p]paletteuse=dither=bayer\" \"${file.absolutePath}\""
                // استیکر متحرک واقعی: WebP متحرک با پس‌زمینهٔ شفاف (قالب واتس‌اپ و تلگرام)
                AnimFormat.STICKER ->
                    "-y -framerate $fps -i \"$pattern\" -loop 0 -q:v 55 -compression_level 6 \"${file.absolutePath}\""
                AnimFormat.MP4 ->
                    "-y -framerate $fps -i \"$pattern\" -c:v mpeg4 -q:v 5 -pix_fmt yuv420p \"${file.absolutePath}\""
                AnimFormat.WEBP ->
                    "-y -framerate $fps -i \"$pattern\" -loop 0 -q:v 70 \"${file.absolutePath}\""
                AnimFormat.APNG ->
                    "-y -framerate $fps -i \"$pattern\" -plays 0 -f apng \"${file.absolutePath}\""
            }
            val session = FFmpegKit.execute(cmd)
            if (!session.returnCode.isValueSuccess) {
                if (format == AnimFormat.GIF) {
                    saveAnimatedGif(frames, fps, file)
                } else if (format == AnimFormat.MP4) {
                    saveMp4(frames, fps, file)
                } else {
                    android.util.Log.w("FreeDesignExporter", session.failStackTrace ?: "ffmpeg failed")
                    throw IllegalStateException(AppLang.t("ساخت فایل متحرک ناموفق بود؛ قالب دیگری را امتحان کنید", "Creating the animated file failed; try another format"))
                }
            }
        } finally {
            tmp.listFiles()?.forEach { it.delete() }
            tmp.delete()
        }
    }

    fun stickerFrames(source: List<Bitmap>): List<Bitmap> {
        return source.map { StickerUtils.fitToSticker(it, 8) }
    }

    /** پشتیبان MP4 بدون FFmpeg (کدک سخت‌افزاری). */
    fun saveMp4(frames: List<Bitmap>, fps: Int, file: File) {
        if (frames.isEmpty()) throw IllegalStateException(AppLang.t("فریمی برای ذخیره نیست", "There is no frame to save"))
        val w = frames[0].width and 1.inv()
        val h = frames[0].height and 1.inv()
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (w * h * 4).coerceAtLeast(800_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface: Surface = codec.createInputSurface()
        codec.start()
        val muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track = -1
        var muxing = false
        val info = MediaCodec.BufferInfo()
        val canvasPaint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        try {
            frames.forEachIndexed { index, bmp ->
                val c = surface.lockCanvas(null)
                c.drawColor(android.graphics.Color.BLACK)
                val scaled = if (bmp.width == w && bmp.height == h) bmp else Bitmap.createScaledBitmap(bmp, w, h, true)
                c.drawBitmap(scaled, 0f, 0f, canvasPaint)
                if (scaled !== bmp) scaled.recycle()
                surface.unlockCanvasAndPost(c)
                // زمان‌بندی فریم‌ها از لحظهٔ ارسال گرفته می‌شود؛ بدون این مکث، فیلم بسیار کوتاه می‌شد
                try { Thread.sleep((1000L / fps.coerceAtLeast(1))) } catch (_: InterruptedException) {}
                drain(codec, muxer, info, { t, _ ->
                    track = t
                    muxing = true
                }, muxing, track, end = false)
                if (index == frames.lastIndex) codec.signalEndOfInputStream()
            }
            drain(codec, muxer, info, { t, _ ->
                track = t
                muxing = true
            }, muxing, track, end = true)
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            try { codec.release() } catch (_: Exception) {}
            try { surface.release() } catch (_: Exception) {}
            try { if (muxing) muxer.stop() } catch (_: Exception) {}
            try { muxer.release() } catch (_: Exception) {}
        }
    }

    private fun drain(
        codec: MediaCodec,
        muxer: MediaMuxer,
        info: MediaCodec.BufferInfo,
        onFormat: (Int, MediaFormat) -> Unit,
        muxing: Boolean,
        track: Int,
        end: Boolean
    ) {
        var running = true
        var isMuxing = muxing
        var t = track
        while (running) {
            val idx = codec.dequeueOutputBuffer(info, if (end) 10_000 else 2_000)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!end) running = false
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val fmt = codec.outputFormat
                    t = muxer.addTrack(fmt)
                    muxer.start()
                    isMuxing = true
                    onFormat(t, fmt)
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 && isMuxing && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(t, buf, info)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) running = false
                }
            }
        }
    }
}
