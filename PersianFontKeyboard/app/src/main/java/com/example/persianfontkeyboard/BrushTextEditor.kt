package com.example.persianfontkeyboard

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.ReplacementSpan
import android.view.View
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** رنگ‌بندیِ ذخیره‌شدنی (برای ذخیرهٔ بلوک‌ها و انتقال بین صفحه‌ها). */
internal object BrushStyleCodec {
    fun put(o: JSONObject, color: Int, style: PenColorStyle?) {
        o.put("c", color)
        if (style != null) {
            o.put("sk", style.kind.ordinal); o.put("spal", style.palette); o.put("sph", style.phase.toDouble())
        }
    }

    fun style(o: JSONObject, color: Int): PenColorStyle? {
        if (!o.has("sk")) return null
        val kinds = PenColorStyle.Kind.values()
        val k = kinds.getOrElse(o.optInt("sk", 0)) { PenColorStyle.Kind.SOLID }
        return PenColorStyle(k, color, o.optString("spal", ""), o.optDouble("sph", 0.0).toFloat())
    }
}

/** کدکِ کاملِ یک «متن مستقل» (همهٔ ویژگی‌ها: قلم، منحنی، افکت، رنگ‌بندی، دورخط…) برای انتقال و ذخیره. */
object BrushBlockCodec {
    fun toJson(o: FreeDesignTextObject): JSONObject = JSONObject().apply {
        put("text", o.text); put("scale", o.scale.toDouble()); put("a", o.alpha)
        put("ow", o.outlineWidth.toDouble()); put("oc", o.outlineColor); put("sh", o.useShadow)
        put("curve", o.curveAngle.toDouble()); put("fx", o.fxName)
        put("rd", o.rotation.toDouble())
        if (o.pathKind.isNotEmpty()) { put("pk", o.pathKind); put("pa", o.pathAmp.toDouble()) }
        o.narration?.let { put("narr", it.toJson()) }
        BrushStyleCodec.put(this, o.color, o.style)
        o.brush?.let { put("brush", it.toJson()) }
    }

    fun fromJson(j: JSONObject): FreeDesignTextObject {
        val color = j.optInt("c", Color.BLACK)
        return FreeDesignTextObject(
            id = 1L, text = j.optString("text", ""), x = 0f, y = 0f,
            scale = j.optDouble("scale", 1.0).toFloat(), rotation = j.optDouble("rd", 0.0).toFloat(),
            color = color, alpha = j.optInt("a", 255),
            outlineWidth = j.optDouble("ow", -1.0).toFloat(), outlineColor = j.optInt("oc", Color.BLACK),
            useShadow = j.optBoolean("sh", true), curveAngle = j.optDouble("curve", 0.0).toFloat(),
            fxName = j.optString("fx", "NONE"), style = BrushStyleCodec.style(j, color),
            brush = BrushTextSpec.fromJson(j.optJSONObject("brush")),
            pathKind = j.optString("pk", ""), pathAmp = j.optDouble("pa", 1.0).toFloat().coerceIn(0.2f, 3f),
            narration = TextNarration.fromJson(j.optJSONObject("narr"))
        )
    }

    /** متن ساده: بدون قلم، منحنی، افکت، چرخش (کج‌بودن)، دورخطِ اختصاصی و خوانش. */
    fun isPlain(o: FreeDesignTextObject): Boolean =
        o.brush == null && abs(o.curveAngle) <= 0.5f && o.fxName == "NONE" &&
            abs(o.rotation % 360f) <= 0.5f && o.outlineWidth <= 0f && o.pathKind.isEmpty() &&
            o.narration == null
}

/**
 * یک «بلوک متنِ با قلم» داخل ویرایشگر اصلی. نویسه‌های واقعی زیرش می‌مانند (قابل کپی/ذخیره)،
 * ولی رسمش را یک نمونهٔ بدون‌نمایش از همان بوم طراحی آزاد انجام می‌دهد؛ پس قلم‌ها (ثابت/متحرک/سه‌بعدی)،
 * متن منحنی، افکت‌های متن، متریال و سه‌بعدی‌سازی دقیقاً مثل طراحی آزاد کار می‌کنند.
 */
class BrushTextBlockSpan(var obj: FreeDesignTextObject) : ReplacementSpan() {

    @Volatile var host: TextView? = null

    // ---- حالت خروجی‌گیری: بدون ویرایشگر، با ساعتِ ثابت و پهنای دلخواه (ویرایشگر خودش این‌ها را نمی‌گذارد)
    @Volatile var exportCtx: android.content.Context? = null
    @Volatile var exportClock: Long? = null
    @Volatile var availOverride = 0

    /** نسخهٔ مستقل برای خروجی؛ بلوک اصلیِ ویرایشگر دست نمی‌خورد. */
    fun exportCopy(ctx: android.content.Context, widthPx: Int): BrushTextBlockSpan =
        BrushTextBlockSpan(obj.copy()).also { it.exportCtx = ctx; it.availOverride = widthPx }

    /** مدت یک دورِ انیمیشن این بلوک در خروجی (۰ = ثابت). */
    fun exportDurationMs(): Long {
        val b = obj.brush
        var d = 0L
        if (b != null && BrushTextRenderer.isAnimatedPen(b.penId)) d = 3000L
        val fx = TextEffectCatalog.fromName(obj.fxName)
        if (TextFxMotion.isMotion(fx)) d = maxOf(d, TextFxMotion.exportDurationMs(fx))
        // متنِ ثابت با «خوانش»: یک کلیپ کوتاه (فیلم تا پایان خوانش ادامه می‌یابد)
        if (d == 0L && obj.narration != null) d = 1500L
        return d
    }

    /** مدت آخرین رسم این بلوک (برای تنظیم خودکار نرخ فریم و سقف بلوک‌های زنده). */
    @Volatile var lastDrawMs = 0L
    private var view: FreeDesignCanvasView? = null
    private var builtKey: String? = null
    // اندازهٔ داخلیِ بلوک (بدون چرخش) = اندازهٔ بومِ بدون‌نمایش
    private var bw = 1
    private var bh = 1

    // اندازهٔ بیرونی در خط ویرایشگر (بعد از چرخش/کج‌شدن) و ضریب جاشدن در پهنای ویرایشگر
    private var outW = 1
    private var outH = 1
    private var fit = 1f
    private var measureKey: String? = null

    // اندازه‌ای که آخرین بار به چیدمان متن (Layout) داده شد؛ اگر هنگام رسم فرق کند، چیدمان کهنه است
    private var laidW = -1
    private var laidH = -1
    private var relayoutPosted = false
    private var relayoutTries = 0

    /** نویسه‌هایی که در ویرایشگر زیر بلوک هستند (خط جدید با فاصله جایگزین است). */
    fun plain(): String = obj.text.replace('\n', ' ')

    /**
     * آیا بلوک متحرک است (قلم متحرک یا افکت حرکتی)؟ مستقل از ساخته‌شدن بوم تعیین می‌شود تا
     * حلقهٔ بازکشی همان لحظهٔ درج شروع شود و منتظر اولین رسم یا تایپ نماند.
     */
    fun isLive(): Boolean {
        if (obj.text.isBlank()) return false
        val b = obj.brush
        if (b != null && BrushTextRenderer.isAnimatedPen(b.penId)) return true
        if (TextFxMotion.isMotion(TextEffectCatalog.fromName(obj.fxName))) return true
        return view?.hasLiveText() == true
    }

    private fun measure(paint: Paint) {
        val h = host
        val density = h?.resources?.displayMetrics?.density ?: exportCtx?.resources?.displayMetrics?.density ?: 2.5f
        var avail = if (availOverride > 0) availOverride else if (h != null) h.width - h.totalPaddingLeft - h.totalPaddingRight else 0
        if (avail < 100 * density) avail = (320 * density).toInt()
        val key = "${obj.text}|${obj.scale}|${obj.curveAngle}|${obj.rotation}|${obj.pathKind}|${obj.pathAmp}|${obj.brush?.rot3d}|${paint.textSize}|$avail|" +
            System.identityHashCode(paint.typeface)
        if (key == measureKey) return
        val size = paint.textSize * obj.scale
        val tp = TextPaint().apply { typeface = paint.typeface ?: Typeface.DEFAULT; textSize = size }
        var natural = 1f
        for (line in obj.text.split('\n')) natural = max(natural, Layout.getDesiredWidth(line, tp))
        val pad = max(12f, size * 0.45f)
        val w = min(avail, ceil((natural / 0.92f + 2 * pad).toDouble()).toInt()).coerceAtLeast(8)
        val textW = min((w * 0.92f).toInt(), ceil(natural.toDouble()).toInt() + 4).coerceAtLeast(1)
        val lay = StaticLayout.Builder.obtain(obj.text, 0, obj.text.length, tp, textW).setIncludePad(false).build()
        var hgt = lay.height + 2 * pad
        val ang = Math.toRadians(abs(obj.curveAngle).toDouble())
        if (ang > 0.01) {
            val r = natural / ang
            hgt += min((r * (1 - cos(ang / 2))).toFloat(), size * 4f)
        }
        bw = w
        bh = ceil(hgt.toDouble()).toInt().coerceAtLeast(8)
        if (obj.pathKind.isNotEmpty()) {
            // متن روی مسیر: جعبه به اندازهٔ مستقیم‌الاضلاعِ دربرگیرندهٔ مسیر (و ارتفاع حروف) بزرگ می‌شود
            val (pw, ph) = TextPathPresets.extent(obj.pathKind, natural, obj.pathAmp * lay.height.coerceAtLeast(1) * 1.0f)
            bw = min(avail, ceil((max(natural, pw) + 2 * pad).toDouble()).toInt()).coerceAtLeast(8)
            bh = ceil((ph + lay.height + 2 * pad).toDouble()).toInt().coerceAtLeast(8)
        }

        // چرخش با آیکون چرخش سه‌بعدی: ورقِ چرخیده (قلم دوبعدی) یا جسم چرخیده (قلم سه‌بعدی) از جعبه بیرون می‌زند
        obj.brush?.rotArray()?.let { r ->
            if (FreeDesign3DRotate.is3D(BrushTextRenderer.penFor(obj.brush!!.penId))) {
                val diag = hypot(bw.toFloat(), bh.toFloat())
                bw = max(bw, ceil(diag.toDouble()).toInt())
                bh = max(bh, ceil(diag.toDouble()).toInt())
            } else {
                val e = FreeDesign3DRotate.sheetBounds(r, bw / 2f, bh / 2f)
                bw = max(bw, ceil((e[0] * 1.12f).toDouble()).toInt())
                bh = max(bh, ceil((e[1] * 1.12f).toDouble()).toInt())
            }
        }

        // متنِ کج (چرخیده): جعبهٔ بیرونی به اندازهٔ مستطیلِ دربرگیرندهٔ متنِ چرخیده می‌شود؛
        // اگر از پهنای ویرایشگر بیشتر شد، همهٔ بلوک با یک ضریب کوچک می‌شود تا جا بگیرد.
        val rad = Math.toRadians(obj.rotation.toDouble())
        val c = abs(cos(rad)).toFloat()
        val sn = abs(sin(rad)).toFloat()
        var ow = bw * c + bh * sn
        var oh = bw * sn + bh * c
        fit = if (ow > avail) avail / ow else 1f
        ow *= fit
        oh *= fit
        outW = ceil(ow.toDouble()).toInt().coerceAtLeast(8)
        outH = ceil(oh.toDouble()).toInt().coerceAtLeast(8)
        measureKey = key
    }

    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        measure(paint)
        laidW = outW
        laidH = outH
        if (fm != null) {
            // خط به اندازهٔ بلوک بلند می‌شود (بلوک چندخطی و کج هم جا می‌شود)
            fm.ascent = -(outH * 0.75f).toInt(); fm.top = fm.ascent
            fm.descent = (outH * 0.25f).toInt(); fm.bottom = fm.descent
        }
        return outW
    }

    private fun requestRelayout(h: TextView) {
        if (relayoutPosted || relayoutTries >= 4) return
        relayoutPosted = true
        relayoutTries++
        h.post {
            relayoutPosted = false
            BrushTextEditor.refreshSpanLayout(h, this)
        }
    }

    private fun ensureView(ctx: android.content.Context, paint: Paint): FreeDesignCanvasView {
        val tf = paint.typeface ?: Typeface.DEFAULT
        val key = "$bw|$bh|${obj.hashCode()}|${paint.textSize}|${System.identityHashCode(tf)}|${BrushTextEditor.settingsVersion}"
        var v = view
        if (v == null) {
            v = FreeDesignCanvasView(ctx)
            view = v
        }
        if (key != builtKey) {
            // اول اندازه (onSizeChanged ممکن است چیزی جابه‌جا کند)، بعد محتوا
            if (v.width != bw || v.height != bh) v.layout(0, 0, bw, bh)
            v.textObjects.clear()
            v.textObjects.add(
                obj.copy(id = 1L, x = bw / 2f, y = bh / 2f, rotation = 0f, layerId = 1, visible = true, locked = false, link = 0) // چرخش را خودِ اسپن اعمال می‌کند
            )
            v.letterTypeface = tf
            v.letterSizePx = paint.textSize
            v.rtlLetters = BrushTextGeometry.isRtl(obj.text, true)
            v.textSettings = BrushTextEditor.settings(ctx)
            v.externalRedraw = { host?.postInvalidate() }
            builtKey = key
        }
        return v
    }

    override fun draw(
        canvas: Canvas, text: CharSequence, start: Int, end: Int,
        x: Float, top: Int, y: Int, bottom: Int, paint: Paint
    ) {
        val h = host
        val ctx = h?.context ?: exportCtx
        if (ctx == null) {
            canvas.drawText(text, start, end, x, y.toFloat(), paint)
            return
        }
        measure(paint)
        // هنگام درج، پهنای ویرایشگر یا هندسهٔ حروف ممکن است هنوز آماده نباشد و اندازهٔ بلوک بعداً فرق کند؛
        // چیدمانِ کهنه باعث می‌شد متن تا اولین نویسه‌ای که کاربر بنویسد درست نمایش داده نشود.
        // اینجا اگر اندازه با چیدمان نخواند، خودمان یک بار چیدمان را تازه می‌کنیم.
        if (h != null) { if (outW != laidW || outH != laidH) requestRelayout(h) else relayoutTries = 0 }
        val v = try { ensureView(ctx, paint) } catch (_: Throwable) {
            canvas.drawText(text, start, end, x, y.toFloat(), paint)
            return
        }
        canvas.save()
        // مرکزِ جعبهٔ بیرونی؛ متن دور مرکزش می‌چرخد (دقیقاً مثل طراحی آزاد که دور مرکز متن می‌چرخد)
        canvas.translate(x + outW / 2f, top + (bottom - top) / 2f)
        if (fit != 1f) canvas.scale(fit, fit)
        if (obj.rotation % 360f != 0f) canvas.rotate(obj.rotation)
        canvas.translate(-bw / 2f, -bh / 2f)
        val drawT0 = android.os.SystemClock.uptimeMillis()
        try {
            v.drawTextObjectsOnly(canvas, exportClock)
        } catch (_: Throwable) {
            // بلوک خراب نباید ویرایشگر را بیندازد
        }
        lastDrawMs = android.os.SystemClock.uptimeMillis() - drawT0
        canvas.restore()
    }
}

/** ارسال متن با قلم به ویرایشگر اصلی، ساخت بلوک از متن انتخاب‌شده، و نگهداری/بازیابی بلوک‌ها. */
object BrushTextEditor {

    /** بستهٔ انتقال از طراحی آزاد به ویرایشگر اصلی (هر دو در یک پردازه‌اند). */
    class Payload(val obj: FreeDesignTextObject)

    @Volatile var pending: Payload? = null

    /** بیشترین تعداد بلوکِ زنده (متحرک) که هم‌زمان در ویرایشگر بازکشی می‌شوند. */
    private const val MAX_LIVE = 6

    private val tick = Handler(Looper.getMainLooper())
    private val attached = java.util.WeakHashMap<TextView, Runnable>()
    private val watchers = java.util.WeakHashMap<TextView, TextWatcher>()

    // ---- تنظیمات متنِ مشترک با ویرایشگر (سایه، دورخط، سبک ضخیم/کج)
    @Volatile var settingsVersion = 0
        private set
    @Volatile private var cachedSettings: TextSettings? = null

    fun setSettings(s: TextSettings) {
        cachedSettings = s
        settingsVersion++
    }

    fun settings(ctx: android.content.Context): TextSettings =
        cachedSettings ?: TextSettings.load(ctx).also { cachedSettings = it }

    /** متن را در جای مکان‌نما می‌گذارد؛ اگر قلم/منحنی/افکت دارد به‌صورت بلوک، وگرنه متن ساده. */
    fun insert(edit: EditText, p: Payload) {
        val text = p.obj.text.trim()
        if (text.isBlank()) return
        val chars = text.replace('\n', ' ')
        val sb = SpannableStringBuilder(chars)
        if (!BrushBlockCodec.isPlain(p.obj)) {
            val span = BrushTextBlockSpan(p.obj.copy(text = text))
            span.host = edit
            sb.setSpan(span, 0, chars.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val e = edit.text
        val a = edit.selectionStart.coerceIn(0, e.length)
        val b = edit.selectionEnd.coerceIn(0, e.length)
        val lo = min(a, b)
        e.replace(lo, max(a, b), sb)
        edit.setSelection((lo + sb.length).coerceAtMost(e.length))
        attach(edit)
        edit.invalidate()
        kick(edit)
        // صدای قلم (اگر کاربر برای این قلم وویس گذاشته باشد و صدا را از ویرایشگر اصلی حذف نکرده باشد)
        if (!BrushBlockCodec.isPlain(p.obj)) {
            if (!MainEditorItems.isSoundMuted(edit.context)) PenSoundPlayer.playForBlock(edit.context, p.obj)
            MainEditorItems.hintOnce(edit.context)
        }
        // درج درست پیش از اولین چیدمان/رسم ویرایشگر انجام می‌شود (مثلاً هنگام برگشت از طراحی آزاد)؛
        // پس بعد از آماده‌شدن چیدمان، بلوک را یک بار با اندازهٔ واقعی دوباره جا می‌اندازیم تا بی‌نیاز از تایپ، همان‌طور که هست دیده شود.
        edit.post { refreshSpanLayout(edit, null) }
        edit.postDelayed({ refreshSpanLayout(edit, null) }, 350L)
    }

    /** طراحیِ ذخیره‌شده در [DesignBlockStore] را به‌صورت بلوک (زنده اگر متحرک باشد) در جای مکان‌نما می‌گذارد. */
    fun insertDesign(edit: EditText, id: String) {
        val sb = SpannableStringBuilder("\uFFFC")
        val span = DesignBlockSpan(edit.context, id)
        span.host = edit
        sb.setSpan(span, 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        val e = edit.text
        val a = edit.selectionStart.coerceIn(0, e.length)
        val b = edit.selectionEnd.coerceIn(0, e.length)
        val lo = min(a, b)
        e.replace(lo, max(a, b), sb)
        edit.setSelection((lo + 1).coerceAtMost(e.length))
        attach(edit)
        edit.invalidate()
        kick(edit)
        edit.post { edit.requestLayout() }
        // صدای قلم‌های طراحی فرستاده‌شده (اگر از ویرایشگر اصلی بی‌صدا نشده باشد)
        if (!MainEditorItems.isSoundMuted(edit.context)) {
            try { PenSoundPlayer.playDesignBlock(edit.context, span.soundEvents()) } catch (_: Throwable) {}
        }
        MainEditorItems.hintOnce(edit.context)
    }

    @Volatile var pendingDesign: String? = null

    /** متنِ دارای بلوک که به صفحهٔ QR فرستاده می‌شود (فقط برای نوشتهٔ زیر QR؛ داده‌ی QR همان متن ساده است). */
    @Volatile var qrRich: CharSequence? = null
    fun takeQrRich(): CharSequence? { val r = qrRich; qrRich = null; return r }

    /**
     * چیدمان متن را برای بلوک‌ها تازه می‌کند: اسپن برداشته و دوباره گذاشته می‌شود تا Layout اندازهٔ جدیدش را بگیرد.
     * [only] = فقط همان اسپن؛ null = همهٔ بلوک‌های ویرایشگر.
     */
    fun refreshSpanLayout(edit: TextView, only: BrushTextBlockSpan?) {
        val e = edit.text as? Editable ?: return
        val spans = if (only != null) arrayOf(only) else e.getSpans(0, e.length, BrushTextBlockSpan::class.java)
        var changed = false
        for (sp in spans) {
            val st = e.getSpanStart(sp)
            val en = e.getSpanEnd(sp)
            if (st < 0 || en <= st) continue
            val fl = e.getSpanFlags(sp)
            sp.host = edit
            e.removeSpan(sp)
            e.setSpan(sp, st, en, fl)
            changed = true
        }
        if (changed) {
            edit.requestLayout()
            edit.invalidate()
        }
    }

    /** اولین بلوک ویرایشگر (برای فرستادن به طراحی آزاد). */
    fun firstBlock(edit: EditText): FreeDesignTextObject? =
        edit.text.getSpans(0, edit.text.length, BrushTextBlockSpan::class.java)
            .minByOrNull { edit.text.getSpanStart(it) }?.obj

    // ------------------------------------------------------------ بازکشی و همگام‌سازی

    private val catalogListener: () -> Unit = {
        tick.post { for (tv in attached.keys.toList()) tv.invalidate() }
    }
    private var catalogHooked = false

    /** بازکشی را همین لحظه شروع می‌کند (بدون صبر برای دورهٔ بعدی حلقه). */
    fun kick(edit: TextView) {
        val r = attached[edit] ?: return
        tick.removeCallbacks(r)
        tick.post(r)
    }

    /** حلقهٔ بازکشی برای بلوک‌های زنده، همگام‌سازی متن زیر بلوک با ویرایش کاربر، و تازه‌شدن با تغییر کاتالوگ قلم‌ها. */
    fun attach(edit: TextView) {
        if (!catalogHooked) { catalogHooked = true; FreeDesignPens.addCatalogListener(catalogListener) }
        if (attached.containsKey(edit)) return
        val r = object : Runnable {
            override fun run() {
                val e = edit.text
                // صدای زمینه: تا وقتی بلوکی با آن قلم در متن هست (و صفحه دیده می‌شود) پیوسته؛ وگرنه قطع.
                // اگر کاربر صدای قلم را از ویرایشگر اصلی حذف کرده باشد، مجموعه خالی می‌ماند و صدا قطع می‌شود.
                try {
                    val vis = e is Spannable && edit.isShown && edit.windowVisibility == View.VISIBLE && edit.hasWindowFocus()
                    val ids = HashSet<String>()
                    if (vis && !MainEditorItems.isSoundMuted(edit.context) && PenSoundStore.hasAmbient(edit.context)) {
                        val sp = e as Spannable
                        for (s in sp.getSpans(0, sp.length, BrushTextBlockSpan::class.java)) {
                            s.obj.brush?.let { ids.add(PenSoundStore.idFor(edit.context, it)) }
                        }
                        for (s in sp.getSpans(0, sp.length, DesignBlockSpan::class.java)) ids.addAll(s.soundPens())
                    }
                    PenSoundPlayer.syncAmbient(edit.context, System.identityHashCode(edit), ids)
                } catch (_: Throwable) {}
                var live = false
                var slowestMs = 0L
                // صفحه دیده نمی‌شود (برنامه در پس‌زمینه یا پنجره پوشیده) = بازکشی نکن؛ باتری و پردازنده حفظ شود
                if (e is Spannable && edit.isShown && edit.windowVisibility == View.VISIBLE) {
                    var liveCount = 0
                    for (s in e.getSpans(0, e.length, BrushTextBlockSpan::class.java)) {
                        s.host = edit
                        if (!s.isLive()) continue
                        // سقف بلوک‌های زنده: بیش از MAX_LIVE بلوک هم‌زمان همه را کند می‌کند؛ بقیه ثابت می‌مانند
                        if (++liveCount > MAX_LIVE) continue
                        live = true
                        if (s.lastDrawMs > slowestMs) slowestMs = s.lastDrawMs
                        // EditText متن را در display list کش می‌کند و invalidate() ساده آن را دوباره نمی‌کشد
                        // (برای همین قلم متحرک تا تایپ بعدی ثابت می‌ماند و با هر حرف یک فریم می‌رفت).
                        // ثبت دوبارهٔ همان اسپن کشِ بازهٔ خودش را باطل می‌کند و فریم تازه رسم می‌شود.
                        val st = e.getSpanStart(s)
                        val en = e.getSpanEnd(s)
                        if (st >= 0 && en > st) e.setSpan(s, st, en, e.getSpanFlags(s))
                    }
                    for (s in e.getSpans(0, e.length, DesignBlockSpan::class.java)) {
                        s.host = edit
                        if (!s.isLive()) continue
                        if (++liveCount > MAX_LIVE) continue
                        live = true
                        s.renderFrame()
                        if (s.lastRenderMs > slowestMs) slowestMs = s.lastRenderMs
                        val st = e.getSpanStart(s)
                        val en = e.getSpanEnd(s)
                        if (st >= 0 && en > st) e.setSpan(s, st, en, e.getSpanFlags(s))
                    }
                    if (live) edit.invalidate()
                }
                // نرخ فریم خودکار: هر چه رسم کندتر باشد فاصلهٔ فریم‌ها بیشتر می‌شود (۳۳ تا ۲۰۰ میلی‌ثانیه)
                tick.postDelayed(this, if (live) (slowestMs * 1.3f).toLong().coerceIn(33L, 200L) else 400L)
            }
        }
        attached[edit] = r
        tick.postDelayed(r, 200L)

        // حذف بلوک‌ها با نگه‌داشتن انگشت روی آن‌ها (متن مستقل، طراحی، صدای قلم، پس‌زمینه)
        MainEditorItems.install(edit)

        val w = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable) {
                // اگر کاربر نویسه‌های زیر بلوک را ویرایش کرد، متن بلوک هم همان می‌شود
                for (sp in e.getSpans(0, e.length, BrushTextBlockSpan::class.java)) {
                    val st = e.getSpanStart(sp); val en = e.getSpanEnd(sp)
                    if (st < 0 || en <= st) continue
                    val chars = e.substring(st, en)
                    if (chars != sp.plain()) { sp.obj = sp.obj.copy(text = chars); sp.host = edit }
                }
            }
        }
        watchers[edit] = w
        edit.addTextChangedListener(w)
        edit.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                tick.removeCallbacks(r)
                PenSoundPlayer.stopAmbient(System.identityHashCode(edit))
                attached.remove(edit)
                watchers.remove(edit)?.let { edit.removeTextChangedListener(it) }
                edit.removeOnAttachStateChangeListener(this)
            }
        })
    }

    // ------------------------------------------------------------ ذخیره و بازیابی (پیش‌نویس)

    fun serialize(e: Editable): String {
        val arr = JSONArray()
        for (s in e.getSpans(0, e.length, BrushTextBlockSpan::class.java)) {
            val st = e.getSpanStart(s)
            val en = e.getSpanEnd(s)
            if (st < 0 || en <= st) continue
            arr.put(JSONObject().put("s", st).put("e", en).put("t", e.substring(st, en)).put("o", BrushBlockCodec.toJson(s.obj)))
        }
        for (s in e.getSpans(0, e.length, DesignBlockSpan::class.java)) {
            val st = e.getSpanStart(s)
            val en = e.getSpanEnd(s)
            if (st < 0 || en <= st) continue
            arr.put(JSONObject().put("s", st).put("e", en).put("t", e.substring(st, en)).put("d", s.id))
        }
        return if (arr.length() == 0) "" else arr.toString()
    }

    /** بلوک‌ها را فقط جایی برمی‌گرداند که متنِ همان بازه هنوز با متنِ ذخیره‌شده یکی است. */
    fun restore(edit: EditText, json: String?) {
        if (json.isNullOrBlank()) return
        try {
            val arr = JSONArray(json)
            val e = edit.text
            var any = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val s = o.getInt("s"); val en = o.getInt("e")
                if (s < 0 || en > e.length || en <= s) continue
                if (e.substring(s, en) != o.optString("t")) continue
                if (o.has("d")) {
                    val ds = DesignBlockSpan(edit.context, o.getString("d"))
                    ds.host = edit
                    e.setSpan(ds, s, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    any = true
                    continue
                }
                val span = BrushTextBlockSpan(BrushBlockCodec.fromJson(o.getJSONObject("o")))
                span.host = edit
                e.setSpan(span, s, en, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                any = true
            }
            if (any) { attach(edit); edit.invalidate() }
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------ «قلم روی متن انتخاب‌شده»

    /**
     * متن انتخاب‌شده (یا بلوکی که مکان‌نما روی آن است) را با پنجرهٔ قلم تبدیل/ویرایش می‌کند:
     * قلم، حالت، ضخامت، متریال، سه‌بعدی‌سازی، منحنی و افکت متن. هر تغییر همان لحظه دیده می‌شود.
     */
    fun openPenDialog(activity: AppCompatActivity, edit: EditText, material: MaterialSpec?, relief: ReliefSpec?) {
        val e = edit.text
        val selS = min(edit.selectionStart, edit.selectionEnd).coerceIn(0, e.length)
        val selE = max(edit.selectionStart, edit.selectionEnd).coerceIn(0, e.length)
        var span: BrushTextBlockSpan? = e.getSpans(max(0, selS - 1), min(e.length, selE + 1), BrushTextBlockSpan::class.java)
            .firstOrNull()
        var rs = selS
        var re = selE
        if (span != null) { rs = e.getSpanStart(span); re = e.getSpanEnd(span) }
        else {
            if (selE <= selS) {
                Toast.makeText(activity, AppLang.t("ابتدا متنی را انتخاب کنید", "Select some text first"), Toast.LENGTH_SHORT).show()
                return
            }
            if (e.substring(selS, selE).contains('\n')) {
                Toast.makeText(activity, AppLang.t("انتخاب باید داخل یک سطر باشد", "The selection must stay within one line"), Toast.LENGTH_SHORT).show()
                return
            }
        }
        val base: FreeDesignTextObject = span?.obj ?: FreeDesignTextObject(
            id = 1L, text = e.substring(rs, re), x = 0f, y = 0f, color = edit.currentTextColor
        )
        var cur = base

        fun commit(o: FreeDesignTextObject) {
            cur = o
            val s = span
            if (BrushBlockCodec.isPlain(o)) {
                // هیچ قلم/منحنی/افکتی نمانده: به متن ساده برمی‌گردد
                if (s != null) { e.removeSpan(s); span = null }
            } else if (s == null) {
                val ns = BrushTextBlockSpan(o)
                ns.host = edit
                e.setSpan(ns, rs, re, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                span = ns
                attach(edit)
            } else {
                s.obj = o
            }
            edit.invalidate()
            kick(edit)
        }

        val extras = BrushTextPenDialog.Extras(cur.curveAngle, cur.fxName) { curve, fx ->
            commit(cur.copy(curveAngle = curve, fxName = fx))
        }
        extras.path = cur.pathKind
        extras.pathAmp = cur.pathAmp
        extras.onPath = { kind, amp -> commit(cur.copy(pathKind = kind, pathAmp = amp)) }
        // خوانش متن (صدای من یا موتور گفتار) مثل «متن مستقل» در طراحی آزاد
        extras.narration = cur.narration
        extras.textProvider = { cur.text }
        extras.onNarration = { n -> commit(cur.copy(narration = n)) }
        // سبک‌های ذخیره‌شده: ذخیرهٔ سبکِ همین متن و اعمال سبک‌های قبلی (بعد از اعمال، پنجره بسته می‌شود)
        val hooks = BrushTextPenDialog.StyleHooks(
            save = { BrushStyleStore.showSaveDialog(activity, cur) },
            pick = { dismiss ->
                BrushStyleStore.showPicker(activity) { saved ->
                    val o = cur.copy()
                    BrushStyleStore.applyTo(o, saved)
                    commit(o)
                    dismiss()
                }
            }
        )
        BrushTextPenDialog.show(
            activity, cur.brush, { pen -> BrushTextPenDialog.simplePreview(activity, pen) },
            material, relief, extras, hooks
        ) { spec -> commit(cur.copy(brush = spec)) }
    }

    /** ساختن فهرست افکت‌ها برای پنجرهٔ انتخاب. */
    internal fun effectChoices(): List<SubtitleEffect> = TextEffectCatalog.allWithNone()
}
