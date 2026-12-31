package com.example.persianfontkeyboard.print

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import com.example.persianfontkeyboard.AppLang

/** ماتریس کد (بدون حاشیهٔ خالی) برای رسم برداری. */
class CodeMatrix(val w: Int, val h: Int, private val bits: BooleanArray) {
    fun get(x: Int, y: Int): Boolean = bits[y * w + x]
}

/** ساخت و رسم بارکد/کد دوبعدی. رسم به‌صورت برداری است تا روی هر چاپگری تیز دربیاید. */
object CodeDrawer {

    private fun format(kind: CodeKind): BarcodeFormat = when (kind) {
        CodeKind.CODE_128 -> BarcodeFormat.CODE_128
        CodeKind.CODE_39 -> BarcodeFormat.CODE_39
        CodeKind.CODE_93 -> BarcodeFormat.CODE_93
        CodeKind.EAN_13 -> BarcodeFormat.EAN_13
        CodeKind.EAN_8 -> BarcodeFormat.EAN_8
        CodeKind.UPC_A -> BarcodeFormat.UPC_A
        CodeKind.UPC_E -> BarcodeFormat.UPC_E
        CodeKind.ITF -> BarcodeFormat.ITF
        CodeKind.CODABAR -> BarcodeFormat.CODABAR
        CodeKind.QR_CODE -> BarcodeFormat.QR_CODE
        CodeKind.DATA_MATRIX -> BarcodeFormat.DATA_MATRIX
        CodeKind.PDF_417 -> BarcodeFormat.PDF_417
        CodeKind.AZTEC -> BarcodeFormat.AZTEC
    }

    fun kindOf(name: String, fallback: CodeKind): CodeKind = try {
        CodeKind.valueOf(name)
    } catch (_: Exception) {
        fallback
    }

    /** در صورت نامعتبر بودن داده، Exception با پیام فارسی می‌اندازد. */
    fun encode(kind: CodeKind, text: String, ec: String): CodeMatrix {
        if (text.isEmpty()) throw IllegalArgumentException(AppLang.t("متن کد خالی است", "The code text is empty"))
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.MARGIN] = 0
        if (kind == CodeKind.QR_CODE) {
            hints[EncodeHintType.ERROR_CORRECTION] = when (ec) {
                "L" -> ErrorCorrectionLevel.L
                "Q" -> ErrorCorrectionLevel.Q
                "H" -> ErrorCorrectionLevel.H
                else -> ErrorCorrectionLevel.M
            }
            hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        } else if (kind == CodeKind.PDF_417 || kind == CodeKind.AZTEC) {
            hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        }
        val bm: BitMatrix = try {
            MultiFormatWriter().encode(text, format(kind), 1, 1, hints)
        } catch (e: Exception) {
            throw IllegalArgumentException(AppLang.t("داده برای ${kind.title} معتبر نیست (${kind.hint})", "The data isn't valid for ${kind.title} (${kind.hint})"))
        }
        return trim(bm)
    }

    private fun trim(bm: BitMatrix): CodeMatrix {
        var minX = bm.width
        var minY = bm.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until bm.height) {
            for (x in 0 until bm.width) {
                if (bm.get(x, y)) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) throw IllegalArgumentException(AppLang.t("کد خالی ساخته شد", "An empty code was created"))
        val w = maxX - minX + 1
        val h = maxY - minY + 1
        val bits = BooleanArray(w * h)
        for (y in 0 until h) {
            for (x in 0 until w) {
                bits[y * w + x] = bm.get(minX + x, minY + y)
            }
        }
        return CodeMatrix(w, h, bits)
    }

    /**
     * کد را در مستطیل [area] می‌کشد. برای تک‌بعدی میله‌ها کل ارتفاع مستطیل را می‌گیرند؛
     * برای دوبعدی ماژول‌ها مربع و وسط‌چین هستند.
     */
    fun draw(canvas: Canvas, kind: CodeKind, m: CodeMatrix, area: RectF, quietModules: Int) {
        val paint = Paint()
        paint.color = Color.BLACK
        paint.style = Paint.Style.FILL
        paint.isAntiAlias = false
        val q = quietModules.coerceIn(0, 20)
        if (!kind.is2D) {
            val mod = area.width() / (m.w + 2 * q)
            if (mod <= 0f) return
            val left = area.left + q * mod
            var x = 0
            while (x < m.w) {
                if (m.get(x, 0)) {
                    var run = 1
                    while (x + run < m.w && m.get(x + run, 0)) run++
                    canvas.drawRect(left + x * mod, area.top, left + (x + run) * mod + 0.02f, area.bottom, paint)
                    x += run
                } else {
                    x++
                }
            }
        } else {
            val mod = min(area.width() / (m.w + 2 * q), area.height() / (m.h + 2 * q))
            if (mod <= 0f) return
            val totalW = (m.w + 2 * q) * mod
            val totalH = (m.h + 2 * q) * mod
            val left = area.left + (area.width() - totalW) / 2f + q * mod
            val top = area.top + (area.height() - totalH) / 2f + q * mod
            for (y in 0 until m.h) {
                var x = 0
                while (x < m.w) {
                    if (m.get(x, y)) {
                        var run = 1
                        while (x + run < m.w && m.get(x + run, y)) run++
                        canvas.drawRect(
                            left + x * mod, top + y * mod,
                            left + (x + run) * mod + 0.02f, top + (y + 1) * mod + 0.02f, paint
                        )
                        x += run
                    } else {
                        x++
                    }
                }
            }
        }
    }

    fun drawFitted(canvas: Canvas, text: String, cx: Float, baseline: Float, maxW: Float, paint: Paint) {
        val orig = paint.textSize
        val w = paint.measureText(text)
        if (w > maxW && w > 0f && maxW > 0f) paint.textSize = orig * maxW / w
        canvas.drawText(text, cx, baseline, paint)
        paint.textSize = orig
    }
}

/** نمایش‌دهندهٔ برچسب‌ها: بارکد و کدهای دوبعدی به‌صورت تک‌برچسب در صفحه یا چند برچسب در برگه. */
class LabelSheetRenderer(private val L: LabelSettings) : SheetRenderer {

    private val items: List<String> = L.items()
    private val kind: CodeKind = L.kind
    private val cache = HashMap<String, CodeMatrix?>()
    private fun mm(v: Float): Float = v * 72f / 25.4f

    private fun perSheet(): Int = max(1, L.cols.coerceIn(1, 20) * L.rows.coerceIn(1, 60))

    private fun skip(): Int = L.skipCells.coerceIn(0, perSheet() - 1)

    override val sheetCount: Int
        get() = if (items.isEmpty()) 0 else if (L.mode == LabelMode.PER_PAGE) items.size
        else ceil((items.size + skip()) / perSheet().toDouble()).toInt()

    override fun prepare(pageWpts: Float, pageHpts: Float) {}
    override fun afterSheet() {}
    override fun release() {
        cache.clear()
    }

    /** اولین خطای داده‌ها (برای هشدار پیش از چاپ) یا null اگر همه درست است. */
    fun firstError(): String? {
        if (items.isEmpty()) return AppLang.t("متنی برای ساخت برچسب وارد نشده است", "No text was entered to make labels")
        for (t in items) {
            try {
                CodeDrawer.encode(kind, t, L.ecLevel)
            } catch (e: Exception) {
                return "«$t»: ${e.message}"
            }
        }
        return null
    }

    private fun matrixFor(text: String): CodeMatrix? {
        if (cache.containsKey(text)) return cache[text]
        val m = try {
            CodeDrawer.encode(kind, text, L.ecLevel)
        } catch (_: Exception) {
            null
        }
        if (cache.size > 400) cache.clear()
        cache[text] = m
        return m
    }

    override fun paint(canvas: Canvas, pageW: Float, pageH: Float, sheetIndex: Int, cancelled: () -> Boolean) {
        canvas.drawColor(Color.WHITE)
        if (items.isEmpty()) return
        if (L.mode == LabelMode.PER_PAGE) {
            if (sheetIndex >= items.size) return
            val lw = mm(L.labelWmm.coerceIn(10f, 600f))
            val lh = mm(L.labelHmm.coerceIn(8f, 600f))
            val sc = min(pageW / lw, pageH / lh)
            canvas.save()
            canvas.translate((pageW - lw * sc) / 2f, (pageH - lh * sc) / 2f)
            canvas.scale(sc, sc)
            drawLabel(canvas, RectF(0f, 0f, lw, lh), items[sheetIndex])
            canvas.restore()
        } else {
            val per = perSheet()
            val cols = L.cols.coerceIn(1, 20)
            val lw = mm(L.labelWmm.coerceIn(10f, 600f))
            val lh = mm(L.labelHmm.coerceIn(8f, 600f))
            val gx = mm(L.gapXmm)
            val gy = mm(L.gapYmm)
            val ml = mm(L.sheetMarginLeftMm)
            val mt = mm(L.sheetMarginTopMm)
            for (k in 0 until per) {
                if (cancelled()) return
                val i = sheetIndex * per + k - skip()
                if (i < 0) continue
                if (i >= items.size) break
                val c = k % cols
                val r = k / cols
                val x = ml + c * (lw + gx)
                val y = mt + r * (lh + gy)
                drawLabel(canvas, RectF(x, y, x + lw, y + lh), items[i])
            }
        }
    }

    private fun drawLabel(canvas: Canvas, rect: RectF, text: String) {
        val border = Paint()
        border.style = Paint.Style.STROKE
        border.strokeWidth = 0.6f
        border.color = Color.BLACK
        if (L.border) canvas.drawRect(rect, border)

        canvas.save()
        var w = rect.width()
        var h = rect.height()
        if (L.rotate90) {
            canvas.translate(rect.centerX(), rect.centerY())
            canvas.rotate(90f)
            val t = w
            w = h
            h = t
            canvas.translate(-w / 2f, -h / 2f)
        } else {
            canvas.translate(rect.left, rect.top)
        }
        val pad = mm(1.5f)
        val inner = RectF(pad, pad, w - pad, h - pad)

        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.color = Color.BLACK
        tp.textAlign = Paint.Align.CENTER
        tp.typeface = Typeface.DEFAULT
        tp.textSize = L.textSizePt.coerceIn(4f, 40f)

        var top = inner.top
        if (L.caption.isNotBlank()) {
            val capSize = tp.textSize
            val base = top + capSize
            tp.typeface = Typeface.DEFAULT_BOLD
            CodeDrawer.drawFitted(canvas, L.caption, w / 2f, base, inner.width(), tp)
            tp.typeface = Typeface.DEFAULT
            top = base + capSize * 0.35f
        }
        var bottom = inner.bottom
        val textH = if (L.showText) tp.textSize * 1.25f else 0f
        if (L.showText) {
            CodeDrawer.drawFitted(canvas, text, w / 2f, bottom - tp.textSize * 0.2f, inner.width(), tp)
            bottom -= textH
        }
        val m = matrixFor(text)
        if (m == null) {
            tp.color = Color.RED
            CodeDrawer.drawFitted(canvas, AppLang.t("✗ داده نامعتبر", "✗ Invalid data"), w / 2f, (top + bottom) / 2f, inner.width(), tp)
        } else if (bottom - top > 4f) {
            val area = RectF(inner.left, top, inner.right, bottom)
            if (!kind.is2D) {
                val hFrac = (L.barHeightPct.coerceIn(20, 100)) / 100f
                val bh = area.height() * hFrac
                area.bottom = area.top + bh
            }
            CodeDrawer.draw(canvas, kind, m, area, L.quietModules)
        }
        canvas.restore()
    }
}
