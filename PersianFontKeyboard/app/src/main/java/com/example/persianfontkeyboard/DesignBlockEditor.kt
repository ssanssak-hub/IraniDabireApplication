package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.text.style.ReplacementSpan
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import kotlin.math.ceil
import kotlin.math.min

/** پوشهٔ نگهداری «طراحی‌های فرستاده‌شده به ویرایشگر اصلی» (هر کدام یک پروژهٔ کامل طراحی آزاد). */
object DesignBlockStore {
    fun newId(): String = java.lang.Long.toString(System.currentTimeMillis(), 36)
    fun dir(ctx: Context, id: String): File = File(File(ctx.filesDir, "design_blocks"), id.filter { it.isLetterOrDigit() })
    fun delete(ctx: Context, id: String) { try { dir(ctx, id).deleteRecursively() } catch (_: Exception) {} }
}

/**
 * یک «بلوک طراحی» داخل ویرایشگر اصلی: کل طراحی آزاد (ضربه‌ها، شکل‌ها، متن‌های مستقل، متریال و برجستگی)
 * دقیقاً مثل خود طراحی آزاد دیده می‌شود؛ اگر ضربهٔ متحرک یا متن با افکت داشته باشد زنده است.
 * رسم با همان موتور خروجی طراحی آزاد ([FreeDesignCanvasView.renderAt]) روی پس‌زمینهٔ شفاف انجام می‌شود.
 */
class DesignBlockSpan(private val ctx: Context, val id: String) : ReplacementSpan() {

    var host: TextView? = null

    // ---- حالت خروجی‌گیری (ساعت ثابت و پهنای دلخواه)
    @Volatile var exportClock: Long? = null
    @Volatile var availOverride = 0

    fun exportCopy(widthPx: Int): DesignBlockSpan = DesignBlockSpan(ctx, id).also { it.availOverride = widthPx }

    /** شناسهٔ صدای قلم‌هایی که هنوز چیزی از آن‌ها در این طراحی هست (برای صدای زمینه). */
    fun soundPens(): Set<String> = if (prepare()) (canvasView?.soundPensInUse() ?: emptySet()) else emptySet()

    /** خط زمانی صدای قلم‌های این طراحی (برای پخش هنگام درج و برای خروجی ویدیو). */
    fun soundEvents(): List<PenSoundEvent> = if (prepare()) (canvasView?.soundTimeline() ?: emptyList()) else emptyList()

    /** مدت یک دور انیمیشن طراحی در خروجی (۰ = ثابت). */
    fun exportDurationMs(): Long = if (prepare() && animated) durationMs else 0L

    private var canvasView: FreeDesignCanvasView? = null
    private var bmp: Bitmap? = null
    private var designW = 1
    private var designH = 1
    private var durationMs = 1500L
    private var animated = false
    private var failed = false
    private val startMs = SystemClock.uptimeMillis()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    /** مدت آخرین رسم فریم (برای تنظیم خودکار نرخ فریم). */
    @Volatile var lastRenderMs = 0L

    private var outW = 1
    private var outH = 1
    private var laidW = -1

    private fun availWidth(): Int {
        val h = host
        val d = ctx.resources.displayMetrics.density
        if (availOverride > 0) return availOverride
        var avail = if (h != null) h.width - h.totalPaddingLeft - h.totalPaddingRight else 0
        if (avail < 100 * d) avail = (320 * d).toInt()
        return avail
    }

    private fun prepare(): Boolean {
        if (canvasView != null) return true
        if (failed) return false
        try {
            val dir = DesignBlockStore.dir(ctx, id)
            val json = JSONObject(File(dir, FreeDesignProject.JSON_NAME).readText(Charsets.UTF_8))
            designW = json.optDouble("w", 1000.0).toInt().coerceIn(64, 4096)
            designH = json.optDouble("h", 1000.0).toInt().coerceIn(64, 4096)
            val v = FreeDesignCanvasView(ctx)
            v.layout(0, 0, designW, designH)
            if (!FreeDesignProject.load(dir, v) { }) { failed = true; return false }
            canvasView = v
            animated = v.hasMotionText() || v.strokes.any { it.penId.startsWith("anim_") }
            durationMs = v.durationMs().coerceIn(800L, 8000L)
            return true
        } catch (_: Throwable) {
            failed = true
            return false
        }
    }

    private fun measure() {
        val avail = availWidth()
        val d = ctx.resources.displayMetrics.density
        val w = min(avail, (300 * d).toInt()).coerceAtLeast(64)
        outW = w
        outH = ceil(w * designH / designW.toDouble()).toInt().coerceAtLeast(32)
    }

    fun isLive(): Boolean = animated && !failed

    /** فریم تازه را در بیت‌مپ می‌کشد (برای ایستا فقط یک بار). */
    fun renderFrame() {
        val v = canvasView ?: return
        measure()
        var b = bmp
        if (b == null || b.width != outW || b.height != outH) {
            b = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            bmp = b
        }
        val t0 = SystemClock.uptimeMillis()
        try {
            b.eraseColor(0)
            val t = exportClock?.let { if (it < 0L) Long.MAX_VALUE else it } ?: if (animated) (SystemClock.uptimeMillis() - startMs) % durationMs else Long.MAX_VALUE
            v.renderAt(t, b, true)
        } catch (_: Throwable) {
        }
        lastRenderMs = SystemClock.uptimeMillis() - t0
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (prepare()) measure() else { outW = (120 * ctx.resources.displayMetrics.density).toInt(); outH = outW / 2 }
        laidW = outW
        if (fm != null) {
            fm.ascent = -(outH * 0.75f).toInt(); fm.top = fm.ascent
            fm.descent = (outH * 0.25f).toInt(); fm.bottom = fm.descent
        }
        return outW
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
        if (!prepare()) return
        measure()
        if (exportClock != null || bmp == null || bmp!!.width != outW) renderFrame()
        val b = bmp ?: return
        if (outW != laidW) host?.post { host?.requestLayout() }
        canvas.drawBitmap(b, x, top + (bottom - top - outH) / 2f, paint)
    }
}
