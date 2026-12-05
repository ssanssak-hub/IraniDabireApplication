package com.example.persianfontkeyboard.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.MetricAffectingSpan
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.dictionary.DictionaryLink
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.WriterException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.Encoder
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * موتور «متن به QR Code و برعکس».
 *
 * ساخت: با zxing (همان کتابخانهٔ QR فرهنگ واژگان) ماتریس QR ساخته می‌شود و خودِ برنامه آن را به
 * تصویر (مربعی / نقطه‌ای / گرد)، SVG و PDF تبدیل می‌کند؛ پس رنگ، حاشیه و سبک آزادانه عوض می‌شود.
 * خواندن: چند روش (عادی، وارونه، چند اندازه) امتحان می‌شود تا QRهای کم‌کیفیت یا روشن‌روی‌تیره هم خوانده شوند.
 */
object QrEngine {

    const val FONT_URL = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/fonts"

    // ------------------------------------------------------------------ ساخت

    class QrMatrix(val size: Int, private val cells: BooleanArray, val version: Int, val eccName: String) {
        fun get(x: Int, y: Int): Boolean = cells[y * size + x]
    }

    class Style(val sizePx: Int, val margin: Int, val fg: Int, val bg: Int, val shape: Int)

    /** [eccIndex]: ۰ خودکار (Q، اگر جا نشد M و بعد L)، ۱ L، ۲ M، ۳ Q، ۴ H. اگر متن بیش از حد بلند باشد WriterException می‌اندازد. */
    fun encode(text: String, eccIndex: Int): QrMatrix {
        val hints = HashMap<EncodeHintType, Any>()
        hints[EncodeHintType.CHARACTER_SET] = "UTF-8"
        val order = when (eccIndex) {
            1 -> listOf(ErrorCorrectionLevel.L)
            2 -> listOf(ErrorCorrectionLevel.M)
            3 -> listOf(ErrorCorrectionLevel.Q)
            4 -> listOf(ErrorCorrectionLevel.H)
            else -> listOf(ErrorCorrectionLevel.Q, ErrorCorrectionLevel.M, ErrorCorrectionLevel.L)
        }
        var last: Exception? = null
        for (level in order) {
            try {
                val code = Encoder.encode(text, level, hints)
                val m = code.matrix
                val n = m.width
                val cells = BooleanArray(n * n)
                for (y in 0 until n) {
                    for (x in 0 until n) {
                        cells[y * n + x] = m.get(x, y).toInt() == 1
                    }
                }
                return QrMatrix(n, cells, code.version.versionNumber, level.name)
            } catch (e: WriterException) {
                last = e
            }
        }
        throw last ?: WriterException("QR encode failed")
    }

    private fun isFinder(x: Int, y: Int, n: Int): Boolean =
        (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)

    /** تصویر خودِ QR (بدون متن زیرش). */
    fun render(m: QrMatrix, s: Style): Bitmap {
        val total = m.size + 2 * s.margin
        val side = s.sizePx
        val bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (Color.alpha(s.bg) == 0) bmp.eraseColor(Color.TRANSPARENT) else c.drawColor(s.bg)
        val unit = side.toFloat() / total
        val p = Paint()
        p.color = s.fg
        p.style = Paint.Style.FILL
        p.isAntiAlias = s.shape != 0
        val rect = RectF()
        for (y in 0 until m.size) {
            for (x in 0 until m.size) {
                if (!m.get(x, y)) continue
                if (s.shape == 0) {
                    // مرزها با ریاضی صحیح محاسبه می‌شوند تا بین خانه‌ها شکاف نیفتد
                    val l = (x + s.margin) * side / total
                    val t = (y + s.margin) * side / total
                    val r = (x + s.margin + 1) * side / total
                    val b = (y + s.margin + 1) * side / total
                    c.drawRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), p)
                } else {
                    val left = (x + s.margin) * unit
                    val top = (y + s.margin) * unit
                    rect.set(left, top, left + unit, top + unit)
                    if (s.shape == 1 && !isFinder(x, y, m.size)) {
                        c.drawCircle(left + unit / 2f, top + unit / 2f, unit * 0.46f, p)
                    } else {
                        val r = if (s.shape == 1) unit * 0.3f else unit * 0.32f
                        c.drawRoundRect(rect, r, r, p)
                    }
                }
            }
        }
        return bmp
    }

    /** QR همراه متن زیرش (اگر [caption] خالی نباشد). */
    fun compose(qr: Bitmap, caption: CharSequence?, s: Style, captionSizeIdx: Int): Bitmap {
        if (caption == null || caption.isBlank()) return qr
        val w = qr.width
        val pad = (w * 0.06f).toInt()
        val divisor = when (captionSizeIdx) {
            0 -> 32f
            2 -> 17f
            else -> 24f
        }
        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tp.color = s.fg
        tp.textSize = w / divisor
        val layout = StaticLayout.Builder.obtain(caption, 0, caption.length, tp, w - 2 * pad)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
            .setLineSpacing(0f, 1.15f)
            .build()
        val out = Bitmap.createBitmap(w, qr.height + layout.height + pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (Color.alpha(s.bg) == 0) out.eraseColor(Color.TRANSPARENT) else c.drawColor(s.bg)
        c.drawBitmap(qr, 0f, 0f, null)
        c.save()
        c.translate(pad.toFloat(), qr.height.toFloat())
        layout.draw(c)
        c.restore()
        return out
    }

    /**
     * مثل [compose]، ولی نوشتهٔ اصلیِ زیر QR یک تصویر است ([rich]؛ متنِ دارای قلم/سبک از ویرایشگر) و
     * بقیهٔ زیرنویس (مثلاً «ساخته‌شده با…» و لینک) زیرِ آن به‌صورت متن می‌آید. بدون [rich] همان [compose] است.
     */
    fun composeRich(qr: Bitmap, rich: Bitmap?, rest: CharSequence?, s: Style, captionSizeIdx: Int): Bitmap {
        if (rich == null) return compose(qr, rest, s, captionSizeIdx)
        val w = qr.width
        val pad = (w * 0.06f).toInt()
        val divisor = when (captionSizeIdx) { 0 -> 32f; 2 -> 17f; else -> 24f }
        var restLayout: StaticLayout? = null
        if (rest != null && rest.isNotBlank()) {
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
            tp.color = s.fg
            tp.textSize = w / divisor
            restLayout = StaticLayout.Builder.obtain(rest, 0, rest.length, tp, w - 2 * pad)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_RTL)
                .setLineSpacing(0f, 1.15f)
                .build()
        }
        val out = Bitmap.createBitmap(w, qr.height + rich.height + (restLayout?.height ?: 0) + pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        if (Color.alpha(s.bg) == 0) out.eraseColor(Color.TRANSPARENT) else c.drawColor(s.bg)
        c.drawBitmap(qr, 0f, 0f, null)
        c.drawBitmap(rich, pad.toFloat(), qr.height.toFloat(), null)
        restLayout?.let {
            c.save()
            c.translate(pad.toFloat(), (qr.height + rich.height).toFloat())
            it.draw(c)
            c.restore()
        }
        return out
    }

    /** اندازهٔ حروف زیرنویس برای پهنای QR ([w]) با همان قاعدهٔ [compose]. */
    fun captionTextSize(w: Int, captionSizeIdx: Int): Float =
        w / when (captionSizeIdx) { 0 -> 32f; 2 -> 17f; else -> 24f }

    private fun hex(c: Int): String = String.format(Locale.ROOT, "#%06X", c and 0xFFFFFF)

    /** خروجی SVG برداری (فقط خود QR با خانه‌های مربعی). */
    fun toSvg(m: QrMatrix, s: Style): String {
        val total = m.size + 2 * s.margin
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${total} ${total}\" ")
        sb.append("width=\"${s.sizePx}\" height=\"${s.sizePx}\" shape-rendering=\"crispEdges\">\n")
        if (Color.alpha(s.bg) != 0) {
            sb.append("<rect width=\"${total}\" height=\"${total}\" fill=\"${hex(s.bg)}\"/>\n")
        }
        sb.append("<path fill=\"${hex(s.fg)}\" d=\"")
        for (y in 0 until m.size) {
            var x = 0
            while (x < m.size) {
                if (m.get(x, y)) {
                    var e = x
                    while (e < m.size && m.get(e, y)) e++
                    sb.append("M${x + s.margin},${y + s.margin}h${e - x}v1h-${e - x}z")
                    x = e
                } else {
                    x++
                }
            }
        }
        sb.append("\"/>\n</svg>\n")
        return sb.toString()
    }

    /** تصویر را روی زمینهٔ سفید می‌گذارد (برای JPG و PDF که شفافیت ندارند). */
    fun flattenOnWhite(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(src, 0f, 0f, null)
        return out
    }

    fun writePdf(bm: Bitmap, out: File) {
        val doc = PdfDocument()
        try {
            val pw = 595
            val ph = 842
            val margin = 48f
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, 1).create())
            val c = page.canvas
            c.drawColor(Color.WHITE)
            val scale = minOf((pw - 2 * margin) / bm.width, (ph - 2 * margin) / bm.height)
            val w = bm.width * scale
            val h = bm.height * scale
            val left = (pw - w) / 2f
            c.drawBitmap(bm, null, RectF(left, margin, left + w, margin + h), Paint(Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(page)
            FileOutputStream(out).use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
    }

    // ------------------------------------------------------------------ متن‌های افزودنی (اختیاری)

    fun madeByLine(en: Boolean): String =
        if (en) "This text was created by the Irani Dabireh app."
        else "این نوشته توسط اپلیکیشن دبیره ایرانی ساخته شده است."

    fun noticeLine(en: Boolean): String =
        if (en) "If the text isn't displayed, you need to download the Irani Dabireh font."
        else "اگر متن به شما نمایش داده نمی‌شود باید فونت ایرانی دبیره را دانلود کنید."

    fun linkLabel(en: Boolean): String =
        if (en) "Download the Irani Dabireh font:" else "دانلود فونت ایرانی دبیره :"

    /** یک تکه از متن QR؛ [phoneFont] درست یعنی با فونت پیش‌فرض گوشی نوشته شود (انگلیسی و لینک). */
    class Piece(val text: String, val phoneFont: Boolean)

    class Built(val pieces: List<Piece>) {
        val text: String = pieces.joinToString("") { it.text }
    }

    /** متن کاربر + (اگر خواست) متن‌های افزودنی به فارسی یا انگلیسی. تکهٔ اول همیشه متن کاربر است. */
    fun build(main: String, madeBy: Boolean, notice: Boolean, link: Boolean, english: Boolean): Built {
        val m = main.trimEnd()
        val pieces = ArrayList<Piece>()
        pieces.add(Piece(m, false))
        val foot = ArrayList<Piece>()
        if (madeBy) foot.add(Piece(madeByLine(english), english))
        if (notice) foot.add(Piece(noticeLine(english), english))
        if (link) {
            foot.add(Piece(linkLabel(english), english))
            foot.add(Piece(FONT_URL, true))
        }
        for ((i, p) in foot.withIndex()) {
            val sep = if (i == 0) (if (m.isEmpty()) "" else "\n\n") else "\n"
            pieces.add(Piece(sep, true))
            pieces.add(p)
        }
        return Built(pieces)
    }

    private class FaceSpan(private val tf: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(tp: TextPaint) {
            tp.typeface = tf
        }

        override fun updateMeasureState(tp: TextPaint) {
            tp.typeface = tf
        }
    }

    private fun coversOf(face: Typeface): (Int) -> Boolean {
        val paint = Paint()
        paint.typeface = face
        return { cp -> paint.hasGlyph(String(Character.toChars(cp))) }
    }

    /**
     * متن نمایشی: متن کاربر با [mainFace] (نشانه‌های باستانیِ ناموجود در آن فونت با فونت دبیره)،
     * متن‌های فارسیِ افزوده با [appFace] و متن‌های انگلیسی و لینک با فونت پیش‌فرض گوشی.
     */
    fun styled(ctx: Context, built: Built, mainFace: Typeface, appFace: Typeface): CharSequence {
        val sb = SpannableStringBuilder()
        for ((idx, p) in built.pieces.withIndex()) {
            val start = sb.length
            sb.append(p.text)
            if (p.text.isEmpty()) continue
            if (idx == 0) {
                sb.setSpan(FaceSpan(mainFace), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                val fixed = AncientGlyphs.style(ctx, p.text, coversOf(mainFace))
                if (fixed is Spanned) {
                    TextUtils.copySpansFrom(fixed, 0, fixed.length, Any::class.java, sb, start)
                }
            } else {
                val face = if (p.phoneFont) Typeface.DEFAULT else appFace
                sb.setSpan(FaceSpan(face), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sb
    }

    /** برای کادر ورودی: اگر [face] نشانه‌ای از [run] را نداشته باشد فونت پایهٔ دبیره، وگرنه خودِ [face]. */
    fun faceForRun(ctx: Context, run: String, face: Typeface): Typeface =
        AncientGlyphs.typefaceFor(ctx, run, face, coversOf(face))

    /** نمایش متنِ خوانده‌شده: خط‌های انگلیسیِ افزودهٔ دبیره و لینک با فونت گوشی، بقیه با [face]. */
    fun styleDecoded(ctx: Context, text: String, face: Typeface): CharSequence {
        val phoneLines = HashSet<String>()
        phoneLines.add(madeByLine(true))
        phoneLines.add(noticeLine(true))
        phoneLines.add(linkLabel(true))
        phoneLines.add(FONT_URL)
        val sb = SpannableStringBuilder()
        val lines = text.split("\n")
        for ((i, line) in lines.withIndex()) {
            val start = sb.length
            sb.append(line)
            val end = sb.length
            if (i < lines.size - 1) sb.append("\n")
            if (end > start) {
                val phone = line.trim() in phoneLines
                sb.setSpan(FaceSpan(if (phone) Typeface.DEFAULT else face), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        if (face !== Typeface.DEFAULT && text.isNotEmpty()) {
            val fixed = AncientGlyphs.style(ctx, text, coversOf(face))
            if (fixed is Spanned) {
                TextUtils.copySpansFrom(fixed, 0, fixed.length, Any::class.java, sb, 0)
            }
        }
        return sb
    }

    class Stripped(val text: String, val changed: Boolean)

    /** متن‌های افزودهٔ دبیره (فارسی و انگلیسی) را از متن خوانده‌شده برمی‌دارد. */
    fun stripFooter(text: String): Stripped {
        val known = HashSet<String>()
        for (en in listOf(false, true)) {
            known.add(madeByLine(en))
            known.add(noticeLine(en))
            known.add(linkLabel(en))
        }
        known.add(FONT_URL)
        val kept = text.split("\n").filter { it.trim() !in known }
        val out = kept.joinToString("\n").trim()
        return Stripped(out, out != text.trim())
    }

    // ------------------------------------------------------------------ نوع محتوا

    enum class Kind { DICTIONARY, URL, WIFI, PHONE, EMAIL, SMS, GEO, CONTACT, TEXT }

    fun kindOf(t: String): Kind {
        val s = t.trim()
        val l = s.lowercase(Locale.ROOT)
        return when {
            DictionaryLink.parse(s) != null -> Kind.DICTIONARY
            (l.startsWith("http://") || l.startsWith("https://")) && !s.contains('\n') -> Kind.URL
            l.startsWith("wifi:") -> Kind.WIFI
            l.startsWith("tel:") -> Kind.PHONE
            l.startsWith("mailto:") -> Kind.EMAIL
            l.startsWith("smsto:") || l.startsWith("sms:") -> Kind.SMS
            l.startsWith("geo:") -> Kind.GEO
            l.startsWith("begin:vcard") -> Kind.CONTACT
            else -> Kind.TEXT
        }
    }

    /** فیلدهای QR وای‌فای (T، S، P، H) را می‌خواند. */
    fun parseWifi(t: String): Map<String, String> {
        val body = t.trim().substring(5)
        val out = HashMap<String, String>()
        val sb = StringBuilder()
        var key = ""
        var inKey = true
        var i = 0
        while (i < body.length) {
            val ch = body[i]
            when {
                ch == '\\' && i + 1 < body.length -> {
                    sb.append(body[i + 1])
                    i++
                }
                inKey && ch == ':' -> {
                    key = sb.toString()
                    sb.setLength(0)
                    inKey = false
                }
                !inKey && ch == ';' -> {
                    out[key] = sb.toString()
                    sb.setLength(0)
                    inKey = true
                }
                ch == ';' -> sb.setLength(0)
                else -> sb.append(ch)
            }
            i++
        }
        return out
    }

    fun wifiEscape(s: String): String =
        s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace(":", "\\:")

    // ------------------------------------------------------------------ خواندن

    /** QR را از تصویر می‌خواند؛ اگر پیدا نشد null. (روی نخ پس‌زمینه صدا بزنید.) */
    fun decode(source: Bitmap): String? {
        val src = if (source.hasAlpha()) flattenOnWhite(source) else source
        try {
            val maxSide = maxOf(src.width, src.height)
            if (maxSide < 400) {
                val up = Bitmap.createScaledBitmap(src, src.width * 3, src.height * 3, true)
                val r = decodePixels(up)
                if (up !== src) up.recycle()
                if (r != null) return r
            }
            val targets = listOf(minOf(maxSide, 1600), 1000, 640)
            val tried = HashSet<Int>()
            for (t in targets) {
                if (t > maxSide || !tried.add(t)) continue
                val bm = if (t == maxSide) src else Bitmap.createScaledBitmap(
                    src, maxOf(1, src.width * t / maxSide), maxOf(1, src.height * t / maxSide), true
                )
                val r = decodePixels(bm)
                if (bm !== src) bm.recycle()
                if (r != null) return r
            }
            return null
        } finally {
            if (src !== source) src.recycle()
        }
    }

    private fun decodePixels(bm: Bitmap): String? {
        val w = bm.width
        val h = bm.height
        val px = IntArray(w * h)
        bm.getPixels(px, 0, w, 0, 0, w, h)
        val source = RGBLuminanceSource(w, h, px)
        val hints = HashMap<DecodeHintType, Any>()
        hints[DecodeHintType.POSSIBLE_FORMATS] = listOf(BarcodeFormat.QR_CODE)
        hints[DecodeHintType.TRY_HARDER] = true
        val reader = QRCodeReader()
        val sources = listOf<LuminanceSource>(source, source.invert())
        for (s in sources) {
            val bitmaps = listOf(BinaryBitmap(HybridBinarizer(s)), BinaryBitmap(GlobalHistogramBinarizer(s)))
            for (b in bitmaps) {
                try {
                    return reader.decode(b, hints).text
                } catch (_: Exception) {
                    // این روش جواب نداد؛ روش بعدی
                } finally {
                    reader.reset()
                }
            }
        }
        return null
    }

    /** تصویر را (با کوچک‌کردن در صورت بزرگی) از Uri می‌خواند. */
    fun loadBitmap(ctx: Context, uri: Uri, maxSide: Int = 2400): Bitmap? = try {
        val bounds = BitmapFactory.Options()
        bounds.inJustDecodeBounds = true
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
        val opts = BitmapFactory.Options()
        opts.inSampleSize = sample
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (_: Exception) {
        null
    }
}
