package com.example.persianfontkeyboard

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * ساخت «کارت»: نام (یا هر متن) به یکی از دبیره‌های باستانی، همراه با نام فارسی و نام دبیره.
 *
 * چهار قالب دارد (کارت اسم، کارت تبریک، دعوت‌نامه، پس‌زمینهٔ گوشی) و چند سبک رنگی.
 * هر کارت یک بار به‌صورت «طرح» (Plan) ساخته می‌شود و سپس سه خروجی می‌گیرد:
 *  - تصویر PNG (بیت‌مپ)
 *  - PDF برداری (متن با همان فونت و بدون افت کیفیت در چاپ)
 *  - SVG برداری (شکل حرف‌ها به‌صورت مسیر ذخیره می‌شود، پس بدون نصب فونت هم درست دیده می‌شود)
 * سبک «استیکر شفاف» فقط خود نوشته را روی بوم ۵۱۲×۵۱۲ شفاف می‌کشد (با حاشیه‌ی دورِ نوشته).
 */
object NameCardRenderer {

    enum class Style(
        val title: String,
        val top: Int,
        val bottom: Int,
        val text: Int,
        val accent: Int,
        val transparent: Boolean = false
    ) {
        STONE(AppLang.t("سنگ‌نبشته", "Inscription"), Color.parseColor("#D9C7A0"), Color.parseColor("#B8A27A"), Color.parseColor("#3B2F1E"), Color.parseColor("#6B5638")),
        GOLD(AppLang.t("زرین روی شب", "Gold on night"), Color.parseColor("#101820"), Color.parseColor("#1B2A38"), Color.parseColor("#E7C873"), Color.parseColor("#E7C873")),
        PAPYRUS(AppLang.t("پاپیروس", "Papyrus"), Color.parseColor("#F3E7C9"), Color.parseColor("#E5D3A3"), Color.parseColor("#4A3520"), Color.parseColor("#8B6B3D")),
        ROYAL(AppLang.t("آبی شاهانه", "Royal blue"), Color.parseColor("#0B2A5B"), Color.parseColor("#16407F"), Color.parseColor("#F4F1E8"), Color.parseColor("#D4AF37")),
        ROSE(AppLang.t("گل‌سرخ", "Rose"), Color.parseColor("#F6E1E5"), Color.parseColor("#E8BFCA"), Color.parseColor("#5B2333"), Color.parseColor("#9C4259")),
        GARDEN(AppLang.t("سبز بوستان", "Garden green"), Color.parseColor("#E4F0DC"), Color.parseColor("#C6DEB8"), Color.parseColor("#1F4020"), Color.parseColor("#4C7A3D")),
        TURQUOISE(AppLang.t("فیروزه‌ای", "Turquoise"), Color.parseColor("#0F3D3E"), Color.parseColor("#14595B"), Color.parseColor("#F4EFD8"), Color.parseColor("#E7C873")),
        MARBLE(AppLang.t("مرمر سفید", "White marble"), Color.parseColor("#FAFAFA"), Color.parseColor("#E6E6EA"), Color.parseColor("#232323"), Color.parseColor("#8A8A8A")),
        STICKER(AppLang.t("استیکر شفاف (۵۱۲×۵۱۲)", "Transparent sticker (512×512)"), Color.TRANSPARENT, Color.TRANSPARENT, Color.parseColor("#222222"), Color.parseColor("#222222"), true)
    }

    /** قالب‌های کارت: اندازهٔ بوم، عنوان بالا و متن پیام پیش‌فرض. */
    enum class Template(
        val title: String,
        val w: Int,
        val h: Int,
        /** اگر null باشد عنوانِ بالا همان نام دبیره است. */
        val header: String?,
        /** متن پیشنهادیِ زیر نام؛ null یعنی قالب پیام ندارد. */
        val defaultMessage: String?
    ) {
        CARD(AppLang.t("کارت اسم (۱۰۸۰×۱۳۵۰)", "Name card (1080×1350)"), 1080, 1350, null, null),
        GREETING(AppLang.t("کارت تبریک (افقی)", "Greeting card (landscape)"), 1350, 1080, AppLang.t("تبریک", "Greetings"), AppLang.t("روزتان شاد و دلتان آباد", "Wishing you a joyful day and a happy heart")),
        INVITATION(AppLang.t("دعوت‌نامه", "Invitation"), 1080, 1350, AppLang.t("دعوت‌نامه", "Invitation"), AppLang.t("با مهر و افتخار، شما را به همراهی دعوت می‌کنم.", "With affection and honor, I invite you to join me.")),
        WALLPAPER(AppLang.t("پس‌زمینهٔ گوشی (۱۰۸۰×۲۳۴۰)", "Phone wallpaper (1080×2340)"), 1080, 2340, null, null)
    }

    enum class Format(val title: String, val extension: String) {
        PNG(AppLang.t("تصویر PNG", "PNG image"), "png"),
        PDF(AppLang.t("پی‌دی‌اف (برداری، مناسب چاپ)", "PDF (vector, good for printing)"), "pdf"),
        SVG(AppLang.t("SVG (برداری)", "SVG (vector)"), "svg")
    }

    // ---------------------------------------------------------------------------------
    // طرح کارت
    // ---------------------------------------------------------------------------------

    private sealed class Op {
        class Gradient(val top: Int, val bottom: Int) : Op()
        class Frame(val l: Float, val t: Float, val r: Float, val b: Float, val width: Float, val color: Int, val alpha: Int) : Op()
        class Dot(val cx: Float, val cy: Float, val radius: Float, val color: Int) : Op()
        class Rule(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, val color: Int) : Op()
        class Text(val layout: StaticLayout, val x: Float, val y: Float) : Op()
    }

    private class Plan(val w: Int, val h: Int, val ops: List<Op>)

    private class Spec(
        val frame: Boolean,
        val headerY: Float,
        val headerSize: Float,
        val areaTop: Float,
        val areaHeight: Float,
        val maxLines: Int,
        val ruleY: Float,
        val nameY: Float,
        val nameSize: Float,
        val msgY: Float,
        val msgSize: Float,
        val msgMaxLines: Int,
        val footY: Float
    )

    private fun specOf(t: Template): Spec = when (t) {
        Template.CARD -> Spec(true, 150f, 44f, 260f, 700f, 3, 1040f, 1075f, 72f, 0f, 0f, 0, 1240f)
        Template.GREETING -> Spec(true, 120f, 52f, 200f, 420f, 3, 690f, 720f, 64f, 830f, 44f, 2, 990f)
        Template.INVITATION -> Spec(true, 140f, 64f, 250f, 500f, 3, 790f, 820f, 68f, 940f, 42f, 4, 1240f)
        Template.WALLPAPER -> Spec(false, 520f, 44f, 650f, 1000f, 4, 1760f, 1800f, 60f, 0f, 0f, 0, 2150f)
    }

    private fun layoutOf(text: String, paint: TextPaint, width: Int, rtl: Boolean): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(if (rtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
            .setLineSpacing(0f, 1.1f)
            .setIncludePad(false)
            .build()

    private fun buildPlan(
        template: Template,
        scriptTitle: String,
        ancientText: String,
        persianName: String,
        message: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float,
        scriptOnly: Boolean
    ): Plan {
        val w = template.w
        val h = template.h
        val s = specOf(template)
        val ops = ArrayList<Op>()
        ops.add(Op.Gradient(style.top, style.bottom))

        if (s.frame) {
            ops.add(Op.Frame(36f, 36f, w - 36f, h - 36f, 8f, style.accent, 255))
            ops.add(Op.Frame(62f, 62f, w - 62f, h - 62f, 2.5f, style.accent, 170))
            for ((cx, cy) in listOf(62f to 62f, (w - 62f) to 62f, 62f to (h - 62f), (w - 62f) to (h - 62f))) {
                ops.add(Op.Dot(cx, cy, 11f, style.accent))
            }
        }

        val contentWidth = w - 2 * 130

        // عنوان بالا: نام دبیره (یا عنوان قالب، مثل «دعوت‌نامه»)
        if (!scriptOnly) {
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.accent
                textSize = s.headerSize
                typeface = Typeface.DEFAULT_BOLD
            }
            val headerText = template.header ?: scriptTitle
            ops.add(Op.Text(layoutOf(headerText, titlePaint, contentWidth, true), 130f, s.headerY))
        }

        // متن دبیره‌ی باستانی: بزرگ‌ترین اندازه‌ای که در کادر جا شود
        val ancientPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.text
            typeface = ancientTypeface
        }
        val text = if (ancientText.isBlank()) " " else ancientText
        var size = if (sizeFraction > 0f) (sizeFraction * w).coerceIn(20f, 300f) else 300f
        var ancientLayout = layoutOf(text, ancientPaint.apply { textSize = size }, contentWidth, rtl)
        val areaTop = if (scriptOnly) 130f else s.areaTop
        val areaHeight = if (scriptOnly) h - 260f else s.areaHeight
        val maxHeight = areaHeight - 60f
        val maxLines = if (scriptOnly) 5 else s.maxLines
        while (size > 12f && (ancientLayout.height > maxHeight || ancientLayout.lineCount > maxLines)) {
            size -= 12f
            ancientLayout = layoutOf(text, ancientPaint.apply { textSize = size }, contentWidth, rtl)
        }
        ops.add(Op.Text(ancientLayout, 130f, areaTop + (areaHeight - ancientLayout.height) / 2f))

        if (scriptOnly) return Plan(w, h, ops)

        // خط جداکننده
        ops.add(Op.Rule(w / 2f - 200f, s.ruleY, w / 2f + 200f, s.ruleY, 3f, style.accent))

        // نام فارسی
        val faPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.text
            typeface = Typeface.DEFAULT_BOLD
        }
        val faText = if (persianName.isBlank()) " " else persianName
        var faSize = s.nameSize
        var faLayout = layoutOf(faText, faPaint.apply { textSize = faSize }, contentWidth, true)
        while (faSize > 34f && faLayout.lineCount > 2) {
            faSize -= 4f
            faLayout = layoutOf(faText, faPaint.apply { textSize = faSize }, contentWidth, true)
        }
        ops.add(Op.Text(faLayout, 130f, s.nameY))

        // پیام (فقط قالب‌هایی که پیام دارند)
        if (s.msgMaxLines > 0 && message.isNotBlank()) {
            val msgPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = style.text
                typeface = Typeface.DEFAULT
            }
            var msgSize = s.msgSize
            var msgLayout = layoutOf(message, msgPaint.apply { textSize = msgSize }, contentWidth, true)
            while (msgSize > 24f && msgLayout.lineCount > s.msgMaxLines) {
                msgSize -= 3f
                msgLayout = layoutOf(message, msgPaint.apply { textSize = msgSize }, contentWidth, true)
            }
            ops.add(Op.Text(msgLayout, 130f, s.msgY))
        }

        // امضای پایین کارت
        val footPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.accent
            alpha = 190
            textSize = 30f
            typeface = Typeface.DEFAULT
        }
        val footText = if (template.header != null) AppLang.t("$scriptTitle  ·  دبیره ایرانی", "$scriptTitle  ·  Iranian Script") else AppLang.t("دبیره ایرانی", "Iranian Script")
        ops.add(Op.Text(layoutOf(footText, footPaint, contentWidth, true), 130f, s.footY))

        return Plan(w, h, ops)
    }

    // ---------------------------------------------------------------------------------
    // رسم روی بوم (PNG و PDF)
    // ---------------------------------------------------------------------------------

    private fun drawPlan(canvas: Canvas, plan: Plan) {
        for (op in plan.ops) {
            when (op) {
                is Op.Gradient -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = LinearGradient(0f, 0f, 0f, plan.h.toFloat(), op.top, op.bottom, Shader.TileMode.CLAMP)
                    }
                    canvas.drawRect(0f, 0f, plan.w.toFloat(), plan.h.toFloat(), paint)
                }
                is Op.Frame -> {
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        strokeWidth = op.width
                        color = op.color
                        alpha = op.alpha
                    }
                    canvas.drawRect(op.l, op.t, op.r, op.b, paint)
                }
                is Op.Dot -> canvas.drawCircle(op.cx, op.cy, op.radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = op.color })
                is Op.Rule -> canvas.drawLine(
                    op.x1, op.y1, op.x2, op.y2,
                    Paint(Paint.ANTI_ALIAS_FLAG).apply { color = op.color; strokeWidth = op.width }
                )
                is Op.Text -> {
                    canvas.save()
                    canvas.translate(op.x, op.y)
                    op.layout.draw(canvas)
                    canvas.restore()
                }
            }
        }
    }

    fun render(
        scriptTitle: String,
        ancientText: String,
        persianName: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float = 0f,
        // «فیلتر متن اولیه»: اگر true باشد فقط متن دبیره‌ی مقصد کشیده می‌شود (بدون نام فارسی/لاتین و عنوان)
        scriptOnly: Boolean = false,
        template: Template = Template.CARD,
        message: String = ""
    ): Bitmap {
        if (style.transparent) return renderSticker(ancientText, ancientTypeface, style, rtl, sizeFraction)
        val plan = buildPlan(template, scriptTitle, ancientText, persianName, message, ancientTypeface, style, rtl, sizeFraction, scriptOnly)
        val bmp = Bitmap.createBitmap(plan.w, plan.h, Bitmap.Config.ARGB_8888)
        drawPlan(Canvas(bmp), plan)
        return bmp
    }

    /** PDF برداری: صفحه به اندازهٔ کارت، نیمِ اندازهٔ پیکسلی (۷٫۵×۹٫۴ اینچ برای کارت اسم). */
    fun renderPdf(
        out: File,
        scriptTitle: String,
        ancientText: String,
        persianName: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float,
        scriptOnly: Boolean,
        template: Template,
        message: String
    ) {
        val plan = buildPlan(template, scriptTitle, ancientText, persianName, message, ancientTypeface, style, rtl, sizeFraction, scriptOnly)
        val scale = 0.5f
        val doc = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder((plan.w * scale).roundToInt(), (plan.h * scale).roundToInt(), 1).create()
            val page = doc.startPage(info)
            page.canvas.scale(scale, scale)
            drawPlan(page.canvas, plan)
            doc.finishPage(page)
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    // ---------------------------------------------------------------------------------
    // SVG برداری
    // ---------------------------------------------------------------------------------

    private fun hex(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    private fun num(v: Float): String {
        val r = (v * 10f).roundToInt() / 10f
        return if (r == r.toInt().toFloat()) r.toInt().toString() else r.toString()
    }

    /** مسیر حرف‌ها را (با نمونه‌برداری از خط‌های منحنی) به دستور مسیر SVG برمی‌گرداند. */
    private fun appendPath(sb: StringBuilder, path: Path, ox: Float, oy: Float, step: Float) {
        val measure = PathMeasure(path, false)
        val pos = FloatArray(2)
        while (true) {
            val length = measure.length
            if (length > 0f) {
                val n = max(3, ceil(length / step).toInt())
                val closed = measure.isClosed
                val last = if (closed) n - 1 else n
                for (k in 0..last) {
                    measure.getPosTan(length * k / n, pos, null)
                    sb.append(if (k == 0) 'M' else 'L').append(num(pos[0] + ox)).append(' ').append(num(pos[1] + oy))
                }
                if (closed) sb.append('Z')
            }
            if (!measure.nextContour()) break
        }
    }

    private fun textPathData(op: Op.Text): String {
        val layout = op.layout
        val text = layout.text.toString()
        val paint = TextPaint(layout.paint)
        val step = max(1.2f, paint.textSize / 180f)
        val sb = StringBuilder()
        for (i in 0 until layout.lineCount) {
            val start = layout.getLineStart(i)
            var end = layout.getLineEnd(i)
            while (end > start && (text[end - 1] == '\n' || text[end - 1] == ' ')) end--
            if (end <= start) continue
            val path = Path()
            paint.getTextPath(text, start, end, 0f, 0f, path)
            appendPath(sb, path, op.x + layout.getLineLeft(i), op.y + layout.getLineBaseline(i), step)
        }
        return sb.toString()
    }

    fun renderSvg(
        scriptTitle: String,
        ancientText: String,
        persianName: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float,
        scriptOnly: Boolean,
        template: Template,
        message: String
    ): String {
        val plan = buildPlan(template, scriptTitle, ancientText, persianName, message, ancientTypeface, style, rtl, sizeFraction, scriptOnly)
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${plan.w}\" height=\"${plan.h}\" viewBox=\"0 0 ${plan.w} ${plan.h}\">\n")
        for (op in plan.ops) {
            when (op) {
                is Op.Gradient -> {
                    sb.append("<defs><linearGradient id=\"bg\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\">")
                    sb.append("<stop offset=\"0\" stop-color=\"${hex(op.top)}\"/><stop offset=\"1\" stop-color=\"${hex(op.bottom)}\"/>")
                    sb.append("</linearGradient></defs>\n")
                    sb.append("<rect width=\"${plan.w}\" height=\"${plan.h}\" fill=\"url(#bg)\"/>\n")
                }
                is Op.Frame -> sb.append(
                    "<rect x=\"${num(op.l)}\" y=\"${num(op.t)}\" width=\"${num(op.r - op.l)}\" height=\"${num(op.b - op.t)}\" " +
                        "fill=\"none\" stroke=\"${hex(op.color)}\" stroke-width=\"${num(op.width)}\" " +
                        "stroke-opacity=\"${num(op.alpha / 255f)}\"/>\n"
                )
                is Op.Dot -> sb.append("<circle cx=\"${num(op.cx)}\" cy=\"${num(op.cy)}\" r=\"${num(op.radius)}\" fill=\"${hex(op.color)}\"/>\n")
                is Op.Rule -> sb.append(
                    "<line x1=\"${num(op.x1)}\" y1=\"${num(op.y1)}\" x2=\"${num(op.x2)}\" y2=\"${num(op.y2)}\" " +
                        "stroke=\"${hex(op.color)}\" stroke-width=\"${num(op.width)}\"/>\n"
                )
                is Op.Text -> {
                    val d = textPathData(op)
                    if (d.isNotEmpty()) {
                        val alpha = op.layout.paint.alpha / 255f
                        sb.append("<path d=\"$d\" fill=\"${hex(op.layout.paint.color)}\" fill-rule=\"nonzero\"")
                        if (alpha < 0.99f) sb.append(" fill-opacity=\"${num(alpha)}\"")
                        sb.append("/>\n")
                    }
                }
            }
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    // ---------------------------------------------------------------------------------
    // استیکر شفاف
    // ---------------------------------------------------------------------------------

    private fun drawLayout(canvas: Canvas, layout: StaticLayout, x: Float, y: Float) {
        canvas.save()
        canvas.translate(x, y)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun renderSticker(
        ancientText: String,
        ancientTypeface: Typeface,
        style: Style,
        rtl: Boolean,
        sizeFraction: Float
    ): Bitmap {
        val side = 512
        val pad = 28
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val width = side - 2 * pad
        val text = if (ancientText.isBlank()) " " else ancientText

        val fill = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.text
            typeface = ancientTypeface
        }
        val stroke = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = ancientTypeface
            this.style = Paint.Style.STROKE
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 12f
        }

        var size = if (sizeFraction > 0f) (sizeFraction * side).coerceIn(16f, 220f) else 220f
        var fillLayout = layoutOf(text, fill.apply { textSize = size }, width, rtl)
        while (size > 12f && fillLayout.height > width) {
            size -= 8f
            fillLayout = layoutOf(text, fill.apply { textSize = size }, width, rtl)
        }
        stroke.strokeWidth = (size * 0.08f).coerceIn(4f, 12f)
        val strokeLayout = layoutOf(text, stroke.apply { textSize = size }, width, rtl)

        val top = (side - fillLayout.height) / 2f
        drawLayout(canvas, strokeLayout, pad.toFloat(), top)
        drawLayout(canvas, fillLayout, pad.toFloat(), top)
        return bmp
    }
}
