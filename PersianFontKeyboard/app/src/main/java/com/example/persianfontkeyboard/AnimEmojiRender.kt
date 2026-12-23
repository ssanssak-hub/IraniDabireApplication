package com.example.persianfontkeyboard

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
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.util.LruCache
import android.view.View
import android.widget.TextView
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieCompositionFactory
import com.airbnb.lottie.LottieDrawable
import java.io.File
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * موتور رسم ایموجی‌های سفارشی (متحرک و ثابت):
 *  • TGS (لاتی gzip) و Lottie JSON با کتابخانهٔ Lottie
 *  • WebP متحرک، GIF و APNG با ImageDecoder (اندروید ۹+)؛ در اندرویدهای قدیمی‌تر فریم اول (ثابت)
 *  • PNG / JPG / WebP ثابت
 * هر ایموجی ابتدا به‌صورت یک تصویر ثابتِ کش‌شده (سبک) نشان داده می‌شود و فقط وقتی جلوی چشم است
 * و سقف همزمانی اجازه بدهد متحرک می‌شود؛ پس لیست‌های طولانی گوشی را کند نمی‌کنند.
 */
object AnimEmojiRender {

    private const val DECODE = 160
    /** استیکرها بزرگ‌تر از ایموجی رسم می‌شوند، پس تصویر ثابتشان هم با کیفیت بالاتر ساخته می‌شود. */
    private const val DECODE_STICKER = 288
    private fun px(pack: AnimEmojiStore.Pack) = if (pack.kind == AnimEmojiStore.KIND_STICKER) DECODE_STICKER else DECODE
    private val exec = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val comps = LruCache<String, LottieComposition>(48)
    private val bitmaps = object : LruCache<String, Bitmap>(14 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val active: MutableSet<AnimEmojiDrawable> = Collections.newSetFromMap(WeakHashMap<AnimEmojiDrawable, Boolean>())
    private val attempted = HashSet<String>()
    /** دانلودهای خودکار پک‌ها پشت‌سرهم (نه ده‌ها نخ موازی هنگام اسکرول سریع). */
    private val fetchQueue = Executors.newSingleThreadExecutor()
    private val hosted = WeakHashMap<View, Boolean>()

    fun key(packId: String, index: Int) = "$packId:$index"

    fun post(block: () -> Unit) = exec.execute { try { block() } catch (_: Throwable) { } }
    fun ui(block: () -> Unit) = main.post { block() }

    // ------------------------------------------------------------------ مجوز پخش

    fun allowAnimation(c: Context): Boolean {
        if (!AnimEmojiStore.animate(c)) return false
        if (AnimEmojiStore.pauseOnPowerSave(c)) {
            try {
                if ((c.applicationContext.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode) return false
            } catch (_: Exception) { }
        }
        return true
    }

    @Synchronized fun tryAcquire(c: Context, d: AnimEmojiDrawable): Boolean {
        if (active.contains(d)) return true
        if (active.size >= AnimEmojiStore.maxConcurrent(c)) return false
        active.add(d)
        return true
    }

    @Synchronized fun release(d: AnimEmojiDrawable) { active.remove(d) }

    fun evictPack(id: String) {
        val prefix = "$id:"
        for (k in bitmaps.snapshot().keys) if (k.startsWith(prefix)) bitmaps.remove(k)
        for (k in comps.snapshot().keys) if (k.startsWith(prefix)) comps.remove(k)
    }

    fun clearCaches() { bitmaps.evictAll(); comps.evictAll() }

    // ------------------------------------------------------------------ بارگذاری (روی نخ پس‌زمینه)

    fun cachedStatic(packId: String, index: Int): Bitmap? = bitmaps.get(key(packId, index))

    internal fun composition(c: Context, pack: AnimEmojiStore.Pack, item: AnimEmojiStore.Item): LottieComposition? {
        val k = key(pack.id, item.index)
        comps.get(k)?.let { return it }
        return try {
            val f = AnimEmojiStore.fileOf(c, pack, item)
            // جریانی (Streaming) خوانده می‌شود تا استیکرهای بزرگ تلگرام یک رشتهٔ چندده‌مگابایتی در حافظه نسازند؛
            // سقف حجمِ بعد از بازکردن gzip هنوز هست (جلوگیری از «بمب فشرده») و سقف مدت انیمیشن (جلوگیری از ایموجی سنگین).
            val comp = AnimEmojiImporter.openLottie(f, item.fmt == "tgs").use { ins ->
                LottieCompositionFactory.fromJsonInputStreamSync(ins, k).value
            }
            if (comp != null && comp.duration > 15_000f) return null
            if (comp != null) comps.put(k, comp)
            comp
        } catch (_: Throwable) {
            null
        }
    }

    fun loadStatic(c: Context, packId: String, index: Int): Bitmap? {
        cachedStatic(packId, index)?.let { return it }
        val (pack, item) = AnimEmojiStore.find(c, packId, index) ?: return null
        val bmp: Bitmap? = try {
            if (item.fmt == "tgs" || item.fmt == "lottie") {
                composition(c, pack, item)?.let { comp ->
                    val d = LottieDrawable()
                    d.setComposition(comp)
                    d.setProgress(0f)
                    val b = Bitmap.createBitmap(px(pack), px(pack), Bitmap.Config.ARGB_8888)
                    d.setBounds(0, 0, px(pack), px(pack))
                    d.draw(Canvas(b))
                    b
                }
            } else decodeBitmap(AnimEmojiStore.fileOf(c, pack, item), px(pack))
        } catch (_: Throwable) {
            null
        }
        if (bmp != null) bitmaps.put(key(packId, index), bmp)
        return bmp
    }

    /** تصویر بزرگ‌تر (برای ارسال به برنامه‌های دیگر): Lottie با اندازهٔ دلخواه، بقیه با اندازهٔ اصلی. */
    fun renderBitmap(c: Context, packId: String, index: Int, size: Int): Bitmap? {
        val (pack, item) = AnimEmojiStore.find(c, packId, index) ?: return null
        return try {
            if (item.fmt == "tgs" || item.fmt == "lottie") {
                val comp = composition(c, pack, item) ?: return null
                val d = LottieDrawable()
                d.setComposition(comp)
                d.setProgress(0f)
                val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                d.setBounds(0, 0, size, size)
                d.draw(Canvas(b))
                b
            } else BitmapFactory.decodeFile(AnimEmojiStore.fileOf(c, pack, item).absolutePath)
        } catch (_: Throwable) { null }
    }

    private fun decodeBitmap(f: File, target: Int = DECODE): Bitmap? {
        if (Build.VERSION.SDK_INT >= 28) {
            return try {
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(f)) { dec, info, _ ->
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > target) {
                        val k = target.toFloat() / m
                        dec.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                    }
                    dec.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } catch (_: Throwable) {
                null
            }
        }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= target) s *= 2
        return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = s })
    }

    /** نسخهٔ متحرک (یا null اگر قالب/نسخهٔ اندروید متحرک‌شدن را پشتیبانی نکند). */
    fun newAnimated(c: Context, packId: String, index: Int): Drawable? {
        val (pack, item) = AnimEmojiStore.find(c, packId, index) ?: return null
        if (!item.animated) return null
        val loop = AnimEmojiStore.loopForever(c)
        return try {
            when (item.fmt) {
                "tgs", "lottie" -> composition(c, pack, item)?.let { comp ->
                    LottieDrawable().apply {
                        setComposition(comp)
                        setRepeatCount(if (loop) LottieDrawable.INFINITE else 0)
                    }
                }
                else -> if (Build.VERSION.SDK_INT >= 28) {
                    val d = ImageDecoder.decodeDrawable(ImageDecoder.createSource(AnimEmojiStore.fileOf(c, pack, item))) { dec, info, _ ->
                        val m = maxOf(info.size.width, info.size.height)
                        if (m > px(pack)) {
                            val k = px(pack).toFloat() / m
                            dec.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
                        }
                    }
                    if (d is AnimatedImageDrawable) {
                        d.repeatCount = if (loop) AnimatedImageDrawable.REPEAT_INFINITE else 0
                        d
                    } else null
                } else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ دانلود خودکار پک دیده‌شده

    /**
     * پکی که در پیام دیگران دیده شده ولی در گوشی نیست را (اگر اجازه باشد) می‌گیرد.
     * [sticker] = true: پک استیکر است (مخزن ایموجی بررسی نمی‌شود و به‌عنوان استیکر نصب می‌شود).
     */
    fun fetchMissing(c: Context, packId: String, sticker: Boolean = false) {
        val app = c.applicationContext
        if (!AnimEmojiStore.autoFetch(app) || packId.startsWith("local_")) return
        synchronized(attempted) { if (!attempted.add(packId)) return }          // در همین اجرا فقط یک‌بار
        if (!AnimEmojiStore.tryMarkFetchAttempt(app, packId)) return              // و بین اجراها با cooldown ۶ ساعته
        val kind = if (sticker) AnimEmojiStore.KIND_STICKER else AnimEmojiStore.KIND_EMOJI
        fetchQueue.execute {
            try {
                // اول مخزن پک‌ها (فقط ایموجی، بدون توکن)، بعد تلگرام (توکن شخصی یا سرور)
                if (sticker || !AnimEmojiRepo.installById(app, packId)) {
                    val viaServer = AnimEmojiServer.enabled(app) && AnimEmojiServer.install(app, packId, kind) { _, _ -> } is AnimEmojiImporter.Result.Ok
                    if (!viaServer && AnimEmojiStore.canFetchFromTelegram(app)) AnimEmojiImporter.importTelegram(app, packId, kind) { _, _ -> }
                }
            } catch (_: Throwable) { }
        }
    }

    fun onPacksChanged() { main.post { EmojiText.rerenderAll() } }

    // ------------------------------------------------------------------ اتصال به View

    private class HostCallback(tv: View) : Drawable.Callback {
        private val ref = WeakReference(tv)
        private var pending = false
        private val refresh = Runnable {
            pending = false
            val v = ref.get() as? TextView ?: return@Runnable
            val ed = v.text as? android.text.Spannable ?: run { v.invalidate(); return@Runnable }
            // EditText (و متن‌های انتخاب‌پذیر) متن را در display list کش می‌کنند و invalidate() ساده آن را دوباره
            // نمی‌کشد؛ برای همین استیکر متحرکِ کادر نوشتن تا تایپ بعدی ثابت می‌ماند. ثبت دوبارهٔ همان Span
            // کش بازهٔ خودش را باطل می‌کند و فریم تازه رسم می‌شود (حداکثر یک‌بار در هر فریم صفحه).
            for (sp in ed.getSpans(0, ed.length, AnimEmojiSpan::class.java)) {
                val a = ed.getSpanStart(sp)
                val b = ed.getSpanEnd(sp)
                if (a >= 0 && b >= a) ed.setSpan(sp, a, b, ed.getSpanFlags(sp))
            }
            v.invalidate()
        }

        override fun invalidateDrawable(who: Drawable) {
            val v = ref.get() ?: return
            if (v is TextView && (v is android.widget.EditText || v.isTextSelectable) && v.text is android.text.Spannable) {
                if (!pending) { pending = true; v.postOnAnimation(refresh) }
            } else {
                v.invalidate()
            }
        }
        override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) {
            ref.get()?.postDelayed(what, `when` - SystemClock.uptimeMillis())
        }
        override fun unscheduleDrawable(who: Drawable, what: Runnable) { ref.get()?.removeCallbacks(what) }
    }

    private fun spansOf(tv: TextView): Array<AnimEmojiSpan> {
        val sp = tv.text as? Spanned ?: return emptyArray()
        return sp.getSpans(0, sp.length, AnimEmojiSpan::class.java)
    }

    /** Spanهای ایموجی متحرکِ این TextView را به آن وصل می‌کند تا بازرسم شود و با دیده‌شدن/ناپدیدشدن شروع/توقف کند. */
    fun bind(tv: TextView) {
        GifInline.bind(tv) // گیف‌های داخل همان متن
        val spans = spansOf(tv)
        if (spans.isEmpty()) return
        val cb = HostCallback(tv)
        for (s in spans) s.drawable.attachHost(cb)
        val first = synchronized(hosted) { if (hosted.containsKey(tv)) false else { hosted[tv] = true; true } }
        if (first) {
            tv.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { spansOf(tv).forEach { it.drawable.start() } }
                override fun onViewDetachedFromWindow(v: View) { spansOf(tv).forEach { it.drawable.stop() } }
            })
        }
        if (tv.isAttachedToWindow) spans.forEach { it.drawable.start() }
    }
}

/** ایموجی سفارشی به‌صورت Drawable: ابتدا تصویر ثابت، سپس (در صورت اجازه) متحرک. */
class AnimEmojiDrawable(
    private val ctx: Context,
    val packId: String,
    val index: Int,
    private val wantAnim: Boolean
) : Drawable(), Drawable.Callback {

    private val app = ctx.applicationContext
    private var bmp: Bitmap? = AnimEmojiRender.cachedStatic(packId, index)
    private var anim: Drawable? = null
    private var running = false
    private var hostCb: Drawable.Callback? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    init {
        if (bmp == null) {
            AnimEmojiRender.post {
                val b = AnimEmojiRender.loadStatic(app, packId, index)
                AnimEmojiRender.ui { bmp = b; invalidateSelf() }
            }
        }
    }

    fun attachHost(cb: Drawable.Callback) {
        hostCb = cb      // نگه‌داشتن ارجاع قوی (Drawable.callback ضعیف است)
        callback = cb
    }

    fun start() {
        if (!wantAnim || running) return
        if (!AnimEmojiRender.allowAnimation(app) || !AnimEmojiRender.tryAcquire(app, this)) return
        running = true
        AnimEmojiRender.post {
            val d = AnimEmojiRender.newAnimated(app, packId, index)
            AnimEmojiRender.ui {
                if (!running || d == null) {
                    if (d == null) { running = false; AnimEmojiRender.release(this) }
                    return@ui
                }
                d.callback = this
                d.bounds = bounds
                anim = d
                (d as? Animatable)?.start()
                invalidateSelf()
            }
        }
    }

    fun stop() {
        if (!running) return
        running = false
        anim?.let { (it as? Animatable)?.stop(); it.callback = null }
        anim = null
        AnimEmojiRender.release(this)
        invalidateSelf()
    }

    override fun draw(canvas: Canvas) {
        val a = anim
        if (a != null) { a.bounds = bounds; a.draw(canvas); return }
        bmp?.let { canvas.drawBitmap(it, null, bounds, paint) }
    }

    override fun onBoundsChange(b: android.graphics.Rect) { anim?.bounds = b }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Suppress("OVERRIDE_DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun invalidateDrawable(who: Drawable) { invalidateSelf() }
    override fun scheduleDrawable(who: Drawable, what: Runnable, `when`: Long) { scheduleSelf(what, `when`) }
    override fun unscheduleDrawable(who: Drawable, what: Runnable) { unscheduleSelf(what) }
}

/**
 * جایگزین بازهٔ یک ایموجی/استیکر سفارشی داخل متن.
 * ایموجی: اندازه = اندازهٔ متن × درصد تنظیمات. استیکر ([sticker] = true): اندازهٔ ثابت و بزرگ (۹۶dp).
 */
class AnimEmojiSpan(val drawable: AnimEmojiDrawable, private val scale: Float, private val sticker: Boolean = false) : ReplacementSpan() {

    private fun sizeFor(p: Paint): Int =
        if (sticker) (STICKER_DP * android.content.res.Resources.getSystem().displayMetrics.density).toInt()
        else (p.textSize * scale).toInt().coerceAtLeast(8)

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        val s = sizeFor(paint)
        if (fm != null) {
            val fi = paint.fontMetricsInt
            val h = fi.descent - fi.ascent
            if (s > h) {
                val extra = s - h
                fm.ascent = fi.ascent - extra / 2
                fm.descent = fi.descent + (extra - extra / 2)
                fm.top = fm.ascent
                fm.bottom = fm.descent
            }
        }
        return s + 2
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val s = sizeFor(paint)
        val cy = (top + bottom) / 2f
        drawable.setBounds(0, 0, s, s)
        canvas.save()
        canvas.translate(x + 1f, cy - s / 2f)
        drawable.draw(canvas)
        canvas.restore()
    }

    companion object { const val STICKER_DP = 96 }
}
