package com.example.persianfontkeyboard.print

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.example.persianfontkeyboard.TehranTime
import kotlin.math.max
import com.example.persianfontkeyboard.AppLang

class FormField(val key: String, val label: String, val def: String, val multiline: Boolean = false)

/**
 * یک قالب آماده. صفحه A4 عمودی است و به cols×rows خانه تقسیم می‌شود؛ هر خانه یک بار [draw] می‌شود.
 * اگر در متنی {n} باشد با شمارهٔ سریال و {shamsi} با تاریخ شمسی امروز جایگزین می‌شود.
 */
class FormTemplate(
    val id: String,
    val title: String,
    val fields: List<FormField>,
    val cols: Int,
    val rows: Int,
    val draw: (c: Canvas, r: RectF, v: (String) -> String, number: String) -> Unit
)

object FormTemplates {

    private fun paint(size: Float, bold: Boolean = false, align: Paint.Align = Paint.Align.RIGHT): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.BLACK
        p.textSize = size
        p.textAlign = align
        p.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        return p
    }

    private fun stroke(w: Float = 0.8f, dashed: Boolean = false): Paint {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE
        p.strokeWidth = w
        p.color = Color.BLACK
        if (dashed) p.pathEffect = DashPathEffect(floatArrayOf(5f, 4f), 0f)
        return p
    }

    /** متن چندخطی با شکستن خودکار؛ از راست شروع می‌شود (فارسی). خروجی: ارتفاع مصرف‌شده. */
    private fun wrapped(c: Canvas, text: String, right: Float, top: Float, maxW: Float, p: Paint, lineH: Float, maxLines: Int): Float {
        var y = top + p.textSize
        var lines = 0
        for (para in text.split('\n')) {
            var line = ""
            for (w in para.split(' ')) {
                val t = if (line.isEmpty()) w else "$line $w"
                if (p.measureText(t) > maxW && line.isNotEmpty()) {
                    if (lines >= maxLines) return y - top
                    c.drawText(line, right, y, p)
                    y += lineH
                    lines++
                    line = w
                } else {
                    line = t
                }
            }
            if (lines >= maxLines) return y - top
            c.drawText(line, right, y, p)
            y += lineH
            lines++
        }
        return y - top
    }

    private fun fitted(c: Canvas, text: String, x: Float, y: Float, maxW: Float, p: Paint) {
        val o = p.textSize
        val w = p.measureText(text)
        if (w > maxW && w > 0f) p.textSize = o * maxW / w
        c.drawText(text, x, y, p)
        p.textSize = o
    }

    val all: List<FormTemplate> = listOf(
        FormTemplate(
            "RECEIPT", AppLang.t("رسید دریافت وجه (۲ عدد در هر برگه)", "Payment receipt (2 per sheet)"),
            listOf(
                FormField("org", AppLang.t("نام مجموعه / فروشنده", "Business / seller name"), ""),
                FormField("payer", AppLang.t("دریافت شد از", "Received from"), ""),
                FormField("amount", AppLang.t("مبلغ به عدد", "Amount in numbers"), ""),
                FormField("words", AppLang.t("مبلغ به حروف", "Amount in words"), ""),
                FormField("reason", AppLang.t("بابت", "For"), "")
            ), 1, 2
        ) { c, r, v, n ->
            c.drawRect(RectF(r.left + 14f, r.top + 14f, r.right - 14f, r.bottom - 14f), stroke(1f))
            val right = r.right - 28f
            val left = r.left + 28f
            c.drawText(AppLang.t("رسید دریافت وجه", "Payment receipt"), r.centerX(), r.top + 50f, paint(20f, true, Paint.Align.CENTER))
            fitted(c, v("org"), right, r.top + 80f, r.width() - 40f, paint(13f, true))
            c.drawText(AppLang.t("شمارهٔ رسید: $n", "Receipt number: $n"), left, r.top + 80f, paint(12f, false, Paint.Align.LEFT))
            c.drawText(AppLang.t("تاریخ: ${TehranTime.jalaliDate(System.currentTimeMillis())}", "Date: ${TehranTime.jalaliDate(System.currentTimeMillis())}"), left, r.top + 100f, paint(12f, false, Paint.Align.LEFT))
            val w = right - left
            val rows = listOf(AppLang.t("دریافت شد از: ", "Received from: ") + v("payer"), AppLang.t("مبلغ: ", "Amount: ") + v("amount") + AppLang.t(" ریال", " rials"), AppLang.t("به حروف: ", "In words: ") + v("words"), AppLang.t("بابت: ", "For: ") + v("reason"))
            var y = r.top + 140f
            for (t in rows) {
                fitted(c, t, right, y, w, paint(13f))
                c.drawLine(left, y + 6f, right, y + 6f, stroke(0.4f, true))
                y += 34f
            }
            c.drawText(AppLang.t("امضا و مهر دریافت‌کننده", "Receiver's signature and stamp"), right, r.bottom - 36f, paint(11f))
            c.drawText(AppLang.t("امضای پرداخت‌کننده", "Payer's signature"), left, r.bottom - 36f, paint(11f, false, Paint.Align.LEFT))
        },
        FormTemplate(
            "INVOICE", AppLang.t("فاکتور فروش ساده", "Simple sales invoice"),
            listOf(
                FormField("biz", AppLang.t("نام فروشگاه / شرکت", "Store / company name"), ""),
                FormField("phone", AppLang.t("تلفن", "Phone"), ""),
                FormField("addr", AppLang.t("نشانی", "Address"), ""),
                FormField("cust", AppLang.t("نام خریدار", "Buyer name"), "")
            ), 1, 1
        ) { c, r, v, n ->
            val m = 36f
            val right = r.right - m
            val left = r.left + m
            fitted(c, v("biz").ifBlank { AppLang.t("فاکتور فروش", "Sales invoice") }, r.centerX(), r.top + 64f, r.width() - 40f, paint(22f, true, Paint.Align.CENTER))
            fitted(c, v("addr") + "  ·  " + v("phone"), r.centerX(), r.top + 88f, r.width() - 40f, paint(11f, false, Paint.Align.CENTER))
            c.drawText(AppLang.t("شمارهٔ فاکتور: $n", "Invoice number: $n"), left, r.top + 120f, paint(12f, false, Paint.Align.LEFT))
            c.drawText(AppLang.t("تاریخ: ${TehranTime.jalaliDate(System.currentTimeMillis())}", "Date: ${TehranTime.jalaliDate(System.currentTimeMillis())}"), left, r.top + 138f, paint(12f, false, Paint.Align.LEFT))
            fitted(c, AppLang.t("خریدار: ", "Buyer: ") + v("cust"), right, r.top + 120f, r.width() - 40f, paint(13f, true))
            val top = r.top + 160f
            val rowH = 30f
            val cols = floatArrayOf(right, right - 40f, right - 270f, right - 340f, right - 430f)
            val heads = listOf(AppLang.t("ردیف", "No."), AppLang.t("شرح کالا / خدمت", "Item / service description"), AppLang.t("تعداد", "Quantity"), AppLang.t("قیمت واحد", "Unit price"), AppLang.t("مبلغ", "Amount"))
            val rowsN = 14
            c.drawRect(RectF(left, top, right, top + rowH * (rowsN + 1)), stroke(1f))
            for (i in 1..rowsN) c.drawLine(left, top + rowH * i, right, top + rowH * i, stroke(0.5f))
            for (i in 1 until cols.size) c.drawLine(cols[i], top, cols[i], top + rowH * (rowsN + 1), stroke(0.5f))
            for (i in heads.indices) c.drawText(heads[i], cols[i] - 6f, top + 20f, paint(11f, true))
            for (i in 1..rowsN) c.drawText(TehranTime.faDigits(i.toString()), cols[0] - 6f, top + rowH * i + 20f, paint(11f))
            val ty = top + rowH * (rowsN + 1) + 40f
            c.drawText(AppLang.t("جمع کل: ......................................... ریال", "Grand total: ......................................... rials"), right, ty, paint(13f, true))
            c.drawText(AppLang.t("امضای فروشنده", "Seller's signature"), right, ty + 50f, paint(11f))
            c.drawText(AppLang.t("امضای خریدار", "Buyer's signature"), left, ty + 50f, paint(11f, false, Paint.Align.LEFT))
        },
        FormTemplate(
            "POST", AppLang.t("برچسب پستی (۶ عدد در هر برگه)", "Shipping label (6 per sheet)"),
            listOf(
                FormField("to", AppLang.t("نام گیرنده", "Recipient name"), ""),
                FormField("addr", AppLang.t("نشانی گیرنده", "Recipient address"), "", true),
                FormField("zip", AppLang.t("کد پستی", "Postal code"), ""),
                FormField("tel", AppLang.t("تلفن گیرنده", "Recipient phone"), ""),
                FormField("from", AppLang.t("فرستنده (نام و نشانی)", "Sender (name and address)"), "", true)
            ), 2, 3
        ) { c, r, v, n ->
            c.drawRect(RectF(r.left + 8f, r.top + 8f, r.right - 8f, r.bottom - 8f), stroke(0.8f, true))
            val right = r.right - 18f
            val w = r.width() - 36f
            // عرض محدود تا با شماره (سمت چپ) و برچسب کناری روی هم نیفتد
            fitted(c, AppLang.t("گیرنده: ", "Recipient: ") + v("to"), right, r.top + 34f, w - if (n.isNotBlank()) 40f else 0f, paint(13f, true))
            val used = wrapped(c, v("addr"), right, r.top + 40f, w, paint(11.5f), 15f, 3)
            val y = r.top + 40f + used + 12f
            fitted(c, AppLang.t("کد پستی: ", "Postal code: ") + v("zip"), right, y, w, paint(12f, true))
            fitted(c, AppLang.t("تلفن: ", "Phone: ") + v("tel"), right, y + 18f, w, paint(11.5f))
            c.drawLine(r.left + 18f, r.bottom - 72f, r.right - 18f, r.bottom - 72f, stroke(0.4f, true))
            wrapped(c, AppLang.t("فرستنده: ", "Sender: ") + v("from"), right, r.bottom - 68f, w, paint(10f), 13f, 3)
            if (n.isNotBlank()) c.drawText(n, r.left + 18f, r.top + 34f, paint(10f, false, Paint.Align.LEFT))
        },
        FormTemplate(
            "CARD", AppLang.t("کارت ویزیت (۱۰ عدد در هر برگه)", "Business card (10 per sheet)"),
            listOf(
                FormField("name", AppLang.t("نام و نام خانوادگی", "Full name"), ""),
                FormField("job", AppLang.t("سمت / تخصص", "Position / specialty"), ""),
                FormField("tel", AppLang.t("تلفن", "Phone"), ""),
                FormField("mail", AppLang.t("ایمیل / سایت", "Email / website"), ""),
                FormField("addr", AppLang.t("نشانی", "Address"), "")
            ), 2, 5
        ) { c, r, v, _ ->
            c.drawRect(RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f), stroke(0.4f, true))
            val right = r.right - 16f
            val w = r.width() - 32f
            fitted(c, v("name"), right, r.top + 34f, w, paint(17f, true))
            fitted(c, v("job"), right, r.top + 54f, w, paint(11.5f))
            fitted(c, v("tel"), right, r.bottom - 52f, w, paint(11f))
            fitted(c, v("mail"), right, r.bottom - 36f, w, paint(10f))
            fitted(c, v("addr"), right, r.bottom - 20f, w, paint(9.5f))
        },
        FormTemplate(
            "INVITE", AppLang.t("دعوت‌نامه / کارت تبریک", "Invitation / greeting card"),
            listOf(
                FormField("title", AppLang.t("عنوان", "Title"), AppLang.t("دعوت‌نامه", "Invitation")),
                FormField("body", AppLang.t("متن", "Text"), "", true),
                FormField("when", AppLang.t("زمان", "Time"), ""),
                FormField("where", AppLang.t("مکان", "Place"), ""),
                FormField("from", AppLang.t("از طرف", "From"), "")
            ), 1, 1
        ) { c, r, v, _ ->
            val m = 48f
            c.drawRect(RectF(r.left + m, r.top + m, r.right - m, r.bottom - m), stroke(2f))
            c.drawRect(RectF(r.left + m + 10f, r.top + m + 10f, r.right - m - 10f, r.bottom - m - 10f), stroke(0.6f))
            val right = r.right - m - 36f
            fitted(c, v("title"), r.centerX(), r.top + 190f, r.width() - 40f, paint(34f, true, Paint.Align.CENTER))
            wrapped(c, v("body"), right, r.top + 250f, r.width() - 2 * (m + 36f), paint(16f), 28f, 14)
            fitted(c, AppLang.t("زمان: ", "Time: ") + v("when"), right, r.bottom - 190f, r.width() - 40f, paint(15f, true))
            fitted(c, AppLang.t("مکان: ", "Place: ") + v("where"), right, r.bottom - 160f, r.width() - 40f, paint(15f, true))
            fitted(c, v("from"), r.centerX(), r.bottom - 100f, r.width() - 40f, paint(15f, false, Paint.Align.CENTER))
        },
        FormTemplate(
            "TICKET", AppLang.t("بلیط / کوپن شماره‌دار (۱۰ عدد در هر برگه)", "Numbered ticket / coupon (10 per sheet)"),
            listOf(
                FormField("event", AppLang.t("عنوان رویداد", "Event title"), ""),
                FormField("place", AppLang.t("مکان", "Place"), ""),
                FormField("time", AppLang.t("زمان", "Time"), ""),
                FormField("price", AppLang.t("قیمت / توضیح", "Price / description"), "")
            ), 2, 5
        ) { c, r, v, n ->
            c.drawRect(RectF(r.left + 4f, r.top + 4f, r.right - 4f, r.bottom - 4f), stroke(0.8f, true))
            val stubX = r.left + r.width() * 0.28f
            c.drawLine(stubX, r.top + 4f, stubX, r.bottom - 4f, stroke(0.6f, true))
            val right = r.right - 14f
            val w = r.right - 14f - stubX - 10f
            fitted(c, v("event"), right, r.top + 32f, w, paint(16f, true))
            fitted(c, v("place"), right, r.top + 54f, w, paint(11f))
            fitted(c, v("time"), right, r.top + 72f, w, paint(11f))
            fitted(c, v("price"), right, r.bottom - 16f, w, paint(11f, true))
            c.drawText(n, (r.left + stubX) / 2f, r.centerY() + 5f, paint(15f, true, Paint.Align.CENTER))
        }
    )

    fun byId(id: String): FormTemplate = all.firstOrNull { it.id == id } ?: all[0]
}

/** صفحه‌های قالب را با شماره‌گذاری خودکار می‌سازد؛ هر صفحه A4 عمودی است. */
class FormSource(
    private val tpl: FormTemplate,
    private val values: Map<String, String>,
    private val copies: Int,
    private val start: Long,
    private val step: Int,
    private val digits: Int
) : PageSource {
    private val w = 595f
    private val h = 842f
    override val pageCount: Int get() = copies.coerceIn(1, 1000)
    override fun naturalSize(index: Int): FloatArray = floatArrayOf(w, h)
    override val supportsBands: Boolean get() = true
    override fun render(index: Int, widthPx: Int, heightPx: Int): Bitmap? = renderBand(index, widthPx, heightPx, 0, heightPx)

    private fun numberFor(i: Int): String {
        var s = (start + i.toLong() * (if (step == 0) 1 else step)).toString()
        if (digits > 0) s = s.padStart(digits, '0')
        return TehranTime.faDigits(s)
    }

    override fun renderBand(index: Int, widthPx: Int, heightPx: Int, top: Int, bandH: Int): Bitmap? {
        val bmp = Bitmap.createBitmap(max(1, widthPx), max(1, bandH), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        c.translate(0f, -top.toFloat())
        c.scale(widthPx / w, heightPx / h)
        val margin = 20f
        val cw = (w - 2 * margin) / tpl.cols
        val ch = (h - 2 * margin) / tpl.rows
        val shamsi = TehranTime.jalaliDate(System.currentTimeMillis())
        for (r in 0 until tpl.rows) {
            for (cl in 0 until tpl.cols) {
                val cell = RectF(margin + cl * cw, margin + r * ch, margin + (cl + 1) * cw, margin + (r + 1) * ch)
                val seq = index * tpl.cols * tpl.rows + r * tpl.cols + cl
                val num = numberFor(seq)
                val getter: (String) -> String = { key ->
                    (values[key] ?: "").replace("{n}", num).replace("{shamsi}", shamsi)
                }
                tpl.draw(c, cell, getter, num)
            }
        }
        return bmp
    }

    override fun close() {}
}
