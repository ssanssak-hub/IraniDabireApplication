package com.example.persianfontkeyboard.glyphrender

import java.util.Locale

/**
 * ساخت متن SVG از کانتورهای چندضلعی (خالص، بدون اندروید). مختصات Y رو به پایین است، مثل Canvas اندروید.
 * هر کانتور یک FloatArray از جفت‌های x,y است. پر شدن با قاعدهٔ nonzero (پیش‌فرض SVG و همان Path اندروید)
 * پس سوراخ‌ها (مثل داخل «ه» یا «o») درست می‌ماند.
 */
object SvgExport {

    private fun f(v: Float): String = String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    /** داده‌های d برای یک مسیر. */
    fun pathData(contours: List<FloatArray>): String {
        val sb = StringBuilder()
        for (c in contours) {
            if (c.size < 6) continue
            sb.append('M').append(f(c[0])).append(' ').append(f(c[1]))
            var i = 2
            while (i + 1 < c.size) {
                sb.append('L').append(f(c[i])).append(' ').append(f(c[i + 1]))
                i += 2
            }
            sb.append('Z')
        }
        return sb.toString()
    }

    /** [vb] = minX, minY, width, height. [paths]: شناسه، کانتورها و رنگ پر شدن هر قطعه. */
    class Piece(val id: String, val contours: List<FloatArray>, val fill: String)

    fun svg(vb: FloatArray, pieces: List<Piece>, background: String? = null, title: String = ""): String {
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"")
            .append(f(vb[0])).append(' ').append(f(vb[1])).append(' ').append(f(vb[2])).append(' ').append(f(vb[3])).append("\"")
            .append(" width=\"").append(f(vb[2] * 4)).append("\" height=\"").append(f(vb[3] * 4)).append("\">\n")
        if (title.isNotBlank()) sb.append("  <title>").append(escape(title)).append("</title>\n")
        if (background != null) {
            sb.append("  <rect x=\"").append(f(vb[0])).append("\" y=\"").append(f(vb[1])).append("\" width=\"")
                .append(f(vb[2])).append("\" height=\"").append(f(vb[3])).append("\" fill=\"").append(background).append("\"/>\n")
        }
        for (p in pieces) {
            val d = pathData(p.contours)
            if (d.isEmpty()) continue
            sb.append("  <path id=\"").append(escape(p.id)).append("\" fill=\"").append(p.fill).append("\" fill-rule=\"nonzero\" d=\"").append(d).append("\"/>\n")
        }
        sb.append("</svg>\n")
        return sb.toString()
    }

    fun escape(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
