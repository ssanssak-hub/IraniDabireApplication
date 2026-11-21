package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Animatable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.persianfontkeyboard.AnimEmojiDrawable
import com.example.persianfontkeyboard.AnimEmojiRender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * پس‌زمینهٔ شخصی تالار عمومی: هر کاربر برای خودش یکی از این‌ها را می‌گذارد و فقط روی همین گوشی دیده می‌شود
 * (چیزی به سرور یا کاربران دیگر نمی‌رود):
 *  • عکس (JPG/PNG/…)
 *  • استیکر یا تصویر متحرک از گوشی (PNG شفاف، WebP، GIF؛ متحرک‌ها در اندروید ۹ به بالا متحرک می‌مانند)
 *  • یک ایموجی/استیکر (ثابت یا متحرک) از پک‌های نصب‌شدهٔ برنامه
 * حالت نمایش: «پر کردن کادر» یا «وسط‌چین» (روی پس‌زمینهٔ معمولی تالار؛ مناسب استیکر).
 */
object TalarUserBackground {
    private const val PREFS = "talar_user_bg"
    private const val FILE = "talar_user_bg.bin"
    private const val MAX_SIDE = 1600
    private const val MAX_ANIM_BYTES = 8L * 1024 * 1024

    const val DIM_NONE = 0
    const val DIM_LIGHT = 1
    const val DIM_STRONG = 2
    const val MODE_COVER = 0
    const val MODE_CENTER = 1

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun file(c: Context) = File(c.applicationContext.filesDir, FILE)

    fun hasFile(c: Context): Boolean = file(c).exists()
    fun has(c: Context): Boolean = hasFile(c) || packRef(c) != null

    /** (شناسهٔ پک، شمارهٔ آیتم) اگر پس‌زمینه از پک‌های برنامه است. */
    fun packRef(c: Context): Pair<String, Int>? {
        val s = prefs(c).getString("pack", null) ?: return null
        val i = s.lastIndexOf(':')
        if (i <= 0) return null
        val idx = s.substring(i + 1).toIntOrNull() ?: return null
        return s.substring(0, i) to idx
    }

    fun dim(c: Context): Int = prefs(c).getInt("dim", DIM_LIGHT).coerceIn(0, 2)
    fun setDim(c: Context, v: Int) = prefs(c).edit().putInt("dim", v.coerceIn(0, 2)).apply()
    fun mode(c: Context): Int = prefs(c).getInt("mode", MODE_COVER).coerceIn(0, 1)
    fun setMode(c: Context, v: Int) = prefs(c).edit().putInt("mode", v.coerceIn(0, 1)).apply()

    fun remove(c: Context) {
        runCatching { file(c).delete() }
        prefs(c).edit().remove("pack").apply()
    }

    /** ایموجی/استیکر یک پک نصب‌شده را پس‌زمینه می‌کند (وسط‌چین). */
    fun setPack(c: Context, packId: String, index: Int) {
        runCatching { file(c).delete() }
        prefs(c).edit().putString("pack", "$packId:$index").putInt("mode", MODE_CENTER).apply()
    }

    private fun startsWith(b: ByteArray, s: String, off: Int = 0): Boolean {
        if (b.size < off + s.length) return false
        for (i in s.indices) if (b[off + i] != s[i].code.toByte()) return false
        return true
    }

    /**
     * فایل انتخاب‌شده را در حافظهٔ خصوصی برنامه نگه می‌دارد. GIF/WebP همان‌طور که هست کپی می‌شود (تا متحرک بماند؛
     * حداکثر ۸ مگابایت)، بقیه کوچک می‌شوند و اگر شفافیت داشته باشند (استیکر PNG) شفافیتشان حفظ می‌شود. true = موفق.
     */
    suspend fun import(c: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val app = c.applicationContext
            val head = ByteArray(16)
            val n = app.contentResolver.openInputStream(uri)?.use { it.read(head) } ?: return@withContext false
            if (n < 12) return@withContext false
            val isGif = startsWith(head, "GIF8")
            val isWebp = startsWith(head, "RIFF") && startsWith(head, "WEBP", 8)
            val tmp = File(app.filesDir, "$FILE.tmp")
            var mode = MODE_COVER

            if (isGif || isWebp) {
                var total = 0L
                app.contentResolver.openInputStream(uri)?.use { ins ->
                    tmp.outputStream().use { out ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val r = ins.read(buf)
                            if (r < 0) break
                            total += r
                            if (total > MAX_ANIM_BYTES) return@withContext false
                            out.write(buf, 0, r)
                        }
                    }
                } ?: return@withContext false
                mode = if (isWebp) MODE_CENTER else MODE_COVER
            } else {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false
                var sample = 1
                while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
                val bmp = app.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                } ?: return@withContext false
                val scale = MAX_SIDE.toFloat() / max(bmp.width, bmp.height)
                val out = if (scale < 1f)
                    Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
                else bmp
                val alpha = out.hasAlpha()
                tmp.outputStream().use {
                    if (alpha) out.compress(Bitmap.CompressFormat.PNG, 100, it) else out.compress(Bitmap.CompressFormat.JPEG, 88, it)
                }
                if (alpha) mode = MODE_CENTER
            }

            val target = file(app)
            if (!tmp.renameTo(target)) {
                target.delete()
                tmp.renameTo(target)
            }
            prefs(app).edit().remove("pack").putInt("mode", mode).apply()
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun loadFile(c: Context): Drawable? {
        val f = file(c)
        if (!f.exists()) return null
        if (Build.VERSION.SDK_INT >= 28) {
            val d = runCatching { decodeApi28(f) }.getOrNull()
            if (d != null) return d
        }
        val bmp = runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() ?: return null
        return BitmapDrawable(c.resources, bmp)
    }

    @RequiresApi(28)
    private fun decodeApi28(f: File): Drawable {
        val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(f)) { dec, info, _ ->
            val m = max(info.size.width, info.size.height)
            if (m > MAX_SIDE) {
                val k = MAX_SIDE.toFloat() / m
                dec.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
            }
        }
        if (d is AnimatedImageDrawable) d.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        return d
    }

    /**
     * null = پس‌زمینهٔ شخصی ندارد. [base] = پس‌زمینهٔ معمولی تالار که در حالت «وسط‌چین» زیر استیکر دیده می‌شود.
     */
    fun drawable(c: Context, base: Drawable?): UserBgDrawable? {
        val app = c.applicationContext
        val pack = packRef(app)
        val content: Drawable = if (pack != null) AnimEmojiDrawable(app, pack.first, pack.second, true) else loadFile(app) ?: return null
        val alpha = when (dim(app)) { DIM_NONE -> 0; DIM_LIGHT -> 70; else -> 140 }
        return UserBgDrawable(app, base, content, if (pack != null) MODE_CENTER else mode(app), alpha)
    }

    /** پس‌زمینهٔ معمولی + (عکس | استیکر) + لایهٔ تیرهٔ اختیاری. [start]/[stop] پخش متحرک‌ها را کنترل می‌کنند. */
    class UserBgDrawable(
        private val ctx: Context,
        private val base: Drawable?,
        private val content: Drawable,
        private val mode: Int,
        private val dimAlpha: Int
    ) : Drawable(), Drawable.Callback {

        private val shade = Paint().apply { color = 0; alpha = dimAlpha }

        init {
            if (content is AnimEmojiDrawable) content.attachHost(this) else content.callback = this
        }

        fun start() {
            if (!AnimEmojiRender.allowAnimation(ctx)) return
            when (content) {
                is AnimEmojiDrawable -> content.start()
                is Animatable -> content.start()
                else -> Unit
            }
        }

        fun stop() {
            when (content) {
                is AnimEmojiDrawable -> content.stop()
                is Animatable -> content.stop()
                else -> Unit
            }
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.isEmpty) return
            base?.let { it.setBounds(b.left, b.top, b.right, b.bottom); it.draw(canvas) }
            val iw = content.intrinsicWidth.takeIf { it > 0 } ?: 1
            val ih = content.intrinsicHeight.takeIf { it > 0 } ?: 1
            val bw = b.width().toFloat()
            val bh = b.height().toFloat()
            val s = if (mode == MODE_COVER) max(bw / iw, bh / ih) else min(bw * 0.85f / iw, bh * 0.6f / ih)
            val w = iw * s
            val h = ih * s
            val l = b.left + (bw - w) / 2f
            val t = b.top + (bh - h) / 2f
            content.setBounds(l.toInt(), t.toInt(), (l + w).toInt(), (t + h).toInt())
            canvas.save()
            canvas.clipRect(b)
            content.draw(canvas)
            canvas.restore()
            if (dimAlpha > 0) canvas.drawRect(b, shade)
        }

        override fun setAlpha(alpha: Int) { content.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { content.colorFilter = cf }
        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun invalidateDrawable(who: Drawable) { invalidateSelf() }
        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) { scheduleSelf(what, `when`) }
        override fun unscheduleDrawable(who: Drawable, what: Runnable) { unscheduleSelf(what) }
    }
}
