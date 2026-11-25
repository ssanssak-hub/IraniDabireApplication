package com.example.persianfontkeyboard;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * نویسندهٔ فایل Word (.docx) بدون هیچ کتابخانهٔ بیرونی و بدون وابستگی به اندروید.
 *
 * دو حالت:
 *  - [writeText]: متن واقعی و قابل ویرایش (راست‌به‌چپ، با نام فونت، اندازه و رنگ). فایل فونت داخل سند
 *    گذاشته نمی‌شود؛ فونت‌های برنامه محافظت‌شده‌اند و باید فقط داخل خود برنامه استفاده شوند.
 *  - [writePageImages]: هر صفحه یک تصویر PNG تمام‌صفحهٔ A4 (ظاهر دقیقاً همان فونت برنامه؛ غیرقابل ویرایش).
 */
public final class DocxWriter {

    private DocxWriter() {
    }

    private static final String NS_W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";

    public static final String MIME = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    // ------------------------------------------------------------------ متن قابل ویرایش

    /**
     * @param fontName نام خانوادهٔ فونت؛ اگر خالی باشد Tahoma
     * @param sizePt اندازهٔ متن به پوینت (۶ تا ۱۴۴)
     * @param rgb رنگ متن (بدون آلفا)
     * @param rtl راست‌به‌چپ بودن متن
     */
    public static void writeText(OutputStream os, String text, String fontName, float sizePt, int rgb, boolean rtl, String title)
            throws IOException {
        String font = escapeAttr(fontName == null || fontName.trim().isEmpty() ? "Tahoma" : fontName.trim());
        int half = Math.round(Math.max(6f, Math.min(144f, sizePt)) * 2f);
        String color = String.format("%06X", rgb & 0xFFFFFF);

        String rPr = "<w:rPr><w:rFonts w:ascii=\"" + font + "\" w:hAnsi=\"" + font + "\" w:eastAsia=\"" + font
                + "\" w:cs=\"" + font + "\"/>" + (rtl ? "<w:rtl/>" : "") + "<w:color w:val=\"" + color + "\"/><w:sz w:val=\"" + half
                + "\"/><w:szCs w:val=\"" + half + "\"/><w:lang w:bidi=\"fa-IR\"/></w:rPr>";

        StringBuilder body = new StringBuilder();
        String norm = (text == null ? "" : text).replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = norm.split("\n", -1);
        for (String line : lines) {
            body.append("<w:p>");
            if (rtl) body.append("<w:pPr><w:bidi/></w:pPr>");
            String clean = xmlSafe(line);
            if (!clean.isEmpty()) {
                body.append("<w:r>").append(rPr);
                String[] parts = clean.split("\t", -1);
                for (int i = 0; i < parts.length; i++) {
                    if (i > 0) body.append("<w:tab/>");
                    if (!parts[i].isEmpty()) {
                        body.append("<w:t xml:space=\"preserve\">").append(escapeText(parts[i])).append("</w:t>");
                    }
                }
                body.append("</w:r>");
            }
            body.append("</w:p>");
        }
        String sect = "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1134\" w:right=\"1134\" w:bottom=\"1134\" "
                + "w:left=\"1134\" w:header=\"708\" w:footer=\"708\" w:gutter=\"0\"/>" + (rtl ? "<w:bidi/>" : "") + "</w:sectPr>";
        String document = XML + "<w:document xmlns:w=\"" + NS_W + "\" xmlns:r=\"" + NS_R + "\"><w:body>" + body + sect
                + "</w:body></w:document>";

        String styles = XML + "<w:styles xmlns:w=\"" + NS_W + "\"><w:docDefaults><w:rPrDefault><w:rPr>"
                + "<w:rFonts w:ascii=\"" + font + "\" w:hAnsi=\"" + font + "\" w:eastAsia=\"" + font + "\" w:cs=\"" + font + "\"/>"
                + "<w:sz w:val=\"" + half + "\"/><w:szCs w:val=\"" + half + "\"/>"
                + "<w:lang w:val=\"en-US\" w:eastAsia=\"en-US\" w:bidi=\"fa-IR\"/></w:rPr></w:rPrDefault>"
                + "<w:pPrDefault><w:pPr><w:spacing w:after=\"0\" w:line=\"276\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>"
                + "</w:styles>";

        ZipOutputStream zip = new ZipOutputStream(os);
        putCommon(zip, false, title);
        put(zip, "word/_rels/document.xml.rels", XML
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + NS_R + "/styles\" Target=\"styles.xml\"/></Relationships>");
        put(zip, "word/styles.xml", styles);
        put(zip, "word/document.xml", document);
        zip.finish();
        zip.flush();
    }

    // ------------------------------------------------------------------ جدول (خروجی فرهنگ واژگان)

    /**
     * سند Word با یک عنوان، یک سطر توضیح و یک جدول. سطر اول جدول سرستون است (پررنگ، رنگ‌دار و در هر صفحه تکرار می‌شود).
     * خوانندهٔ همین جدول {@link OfficeTables#readDocx} است؛ پس خروجی دوباره قابل ورود است.
     *
     * @param subtitle می‌تواند خالی باشد
     * @param rows     سطر اول سرستون؛ سلول با «\n» چندبندی و با «\t» دارای تب می‌شود
     * @param fontName نام فونت؛ اگر خالی باشد Tahoma
     * @param rtl      جدول و متن راست‌به‌چپ
     */
    public static void writeTable(OutputStream os, String title, String subtitle, List<List<String>> rows,
                                  String fontName, boolean rtl) throws IOException {
        writeTable(os, title, subtitle, rows, fontName, rtl, null);
    }

    /**
     * مثل {@link #writeTable(OutputStream, String, String, List, String, boolean)} ولی با چند بند توضیح زیر جدول
     * (مثلاً قاعدهٔ نوشتاری یک دبیره و جملهٔ پایانی برنامه) که در جدول جا نمی‌شوند.
     *
     * @param notes هر عنصر یک بند؛ می‌تواند null یا خالی باشد
     */
    public static void writeTable(OutputStream os, String title, String subtitle, List<List<String>> rows,
                                  String fontName, boolean rtl, List<String> notes) throws IOException {
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("no rows");
        int cols = 0;
        for (List<String> r : rows) cols = Math.max(cols, r.size());
        if (cols == 0) throw new IllegalArgumentException("no columns");
        String font = escapeAttr(fontName == null || fontName.trim().isEmpty() ? "Tahoma" : fontName.trim());
        boolean landscape = cols > 5;
        int pageW = landscape ? 16838 : 11906;
        int pageH = landscape ? 11906 : 16838;
        int margin = 567; // ۱ سانتی‌متر
        int usable = pageW - 2 * margin;
        int cellSz = cols > 8 ? 16 : (cols > 5 ? 18 : 20); // نیم‌پوینت

        // پهنای ستون‌ها متناسب با طول محتوا (۶ تا ۴۰)
        int[] weight = new int[cols];
        int scan = Math.min(rows.size(), 400);
        for (int i = 0; i < scan; i++) {
            List<String> r = rows.get(i);
            for (int c = 0; c < Math.min(cols, r.size()); c++) {
                String v = r.get(c);
                if (v == null) continue;
                int longest = 0;
                for (String part : v.split("\n", -1)) longest = Math.max(longest, part.length());
                weight[c] = Math.max(weight[c], longest);
            }
        }
        int sum = 0;
        for (int c = 0; c < cols; c++) {
            weight[c] = Math.max(6, Math.min(40, weight[c]));
            sum += weight[c];
        }
        int[] w = new int[cols];
        for (int c = 0; c < cols; c++) w[c] = Math.max(500, (int) ((long) usable * weight[c] / sum));

        String rFonts = "<w:rFonts w:ascii=\"" + font + "\" w:hAnsi=\"" + font + "\" w:eastAsia=\"" + font + "\" w:cs=\"" + font + "\"/>";
        String sz = "<w:sz w:val=\"" + cellSz + "\"/><w:szCs w:val=\"" + cellSz + "\"/>";
        String bidiP = rtl ? "<w:bidi/>" : "";
        String rtlR = rtl ? "<w:rtl/>" : "";

        StringBuilder body = new StringBuilder();
        if (title != null && !title.trim().isEmpty()) {
            body.append("<w:p><w:pPr>").append(bidiP).append("<w:spacing w:after=\"60\"/></w:pPr><w:r><w:rPr>").append(rFonts)
                    .append("<w:b/><w:bCs/>").append(rtlR).append("<w:sz w:val=\"32\"/><w:szCs w:val=\"32\"/></w:rPr><w:t xml:space=\"preserve\">")
                    .append(escapeText(xmlSafe(title.trim()))).append("</w:t></w:r></w:p>");
        }
        if (subtitle != null && !subtitle.trim().isEmpty()) {
            body.append("<w:p><w:pPr>").append(bidiP).append("<w:spacing w:after=\"160\"/></w:pPr><w:r><w:rPr>").append(rFonts)
                    .append("<w:color w:val=\"595959\"/>").append(rtlR).append("<w:sz w:val=\"20\"/><w:szCs w:val=\"20\"/></w:rPr><w:t xml:space=\"preserve\">")
                    .append(escapeText(xmlSafe(subtitle.trim()))).append("</w:t></w:r></w:p>");
        }

        String border = "<w:top w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"A6A6A6\"/>"
                + "<w:left w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"A6A6A6\"/>"
                + "<w:bottom w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"A6A6A6\"/>"
                + "<w:right w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"A6A6A6\"/>"
                + "<w:insideH w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"A6A6A6\"/>"
                + "<w:insideV w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"A6A6A6\"/>";
        body.append("<w:tbl><w:tblPr><w:tblW w:w=\"").append(usable).append("\" w:type=\"dxa\"/>")
                .append(rtl ? "<w:bidiVisual/>" : "")
                .append("<w:tblBorders>").append(border).append("</w:tblBorders><w:tblLayout w:type=\"fixed\"/>")
                .append("<w:tblCellMar><w:top w:w=\"40\" w:type=\"dxa\"/><w:left w:w=\"80\" w:type=\"dxa\"/>")
                .append("<w:bottom w:w=\"40\" w:type=\"dxa\"/><w:right w:w=\"80\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>");
        for (int c = 0; c < cols; c++) body.append("<w:gridCol w:w=\"").append(w[c]).append("\"/>");
        body.append("</w:tblGrid>");

        for (int ri = 0; ri < rows.size(); ri++) {
            boolean header = ri == 0;
            List<String> r = rows.get(ri);
            body.append("<w:tr><w:trPr><w:cantSplit/>").append(header ? "<w:tblHeader/>" : "").append("</w:trPr>");
            for (int c = 0; c < cols; c++) {
                String v = c < r.size() && r.get(c) != null ? xmlSafe(r.get(c)) : "";
                body.append("<w:tc><w:tcPr><w:tcW w:w=\"").append(w[c]).append("\" w:type=\"dxa\"/>");
                if (header) body.append("<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"D9E2F3\"/>");
                body.append("</w:tcPr>");
                String rPr = "<w:rPr>" + rFonts + (header ? "<w:b/><w:bCs/>" : "") + rtlR + sz + "</w:rPr>";
                String norm = v.replace("\r\n", "\n").replace('\r', '\n');
                for (String line : norm.split("\n", -1)) {
                    body.append("<w:p><w:pPr>").append(bidiP).append("<w:spacing w:after=\"0\"/></w:pPr>");
                    if (!line.isEmpty()) {
                        body.append("<w:r>").append(rPr);
                        String[] parts = line.split("\t", -1);
                        for (int i = 0; i < parts.length; i++) {
                            if (i > 0) body.append("<w:tab/>");
                            if (!parts[i].isEmpty()) {
                                body.append("<w:t xml:space=\"preserve\">").append(escapeText(parts[i])).append("</w:t>");
                            }
                        }
                        body.append("</w:r>");
                    }
                    body.append("</w:p>");
                }
                body.append("</w:tc>");
            }
            body.append("</w:tr>");
        }
        body.append("</w:tbl>");
        // یک بند خالی پس از جدول (Word بدون آن فایل را خراب می‌داند)
        body.append("<w:p/>");
        // بندهای توضیح زیر جدول (۹ پوینت، راست‌به‌چپ مثل بقیهٔ سند)
        if (notes != null) {
            String noteRPr = "<w:rPr>" + rFonts + rtlR + "<w:sz w:val=\"18\"/><w:szCs w:val=\"18\"/></w:rPr>";
            for (String note : notes) {
                if (note == null || note.trim().isEmpty()) continue;
                String normNote = xmlSafe(note.trim()).replace("\r\n", "\n").replace('\r', '\n');
                for (String line : normNote.split("\n", -1)) {
                    body.append("<w:p><w:pPr>").append(bidiP).append("<w:spacing w:before=\"120\" w:after=\"60\"/></w:pPr>");
                    if (!line.isEmpty()) {
                        body.append("<w:r>").append(noteRPr).append("<w:t xml:space=\"preserve\">")
                                .append(escapeText(line)).append("</w:t></w:r>");
                    }
                    body.append("</w:p>");
                }
            }
        }

        String sect = "<w:sectPr><w:pgSz w:w=\"" + pageW + "\" w:h=\"" + pageH + "\"" + (landscape ? " w:orient=\"landscape\"" : "")
                + "/><w:pgMar w:top=\"" + margin + "\" w:right=\"" + margin + "\" w:bottom=\"" + margin + "\" w:left=\"" + margin
                + "\" w:header=\"400\" w:footer=\"400\" w:gutter=\"0\"/>" + (rtl ? "<w:bidi/>" : "") + "</w:sectPr>";
        String document = XML + "<w:document xmlns:w=\"" + NS_W + "\" xmlns:r=\"" + NS_R + "\"><w:body>" + body + sect
                + "</w:body></w:document>";
        String styles = XML + "<w:styles xmlns:w=\"" + NS_W + "\"><w:docDefaults><w:rPrDefault><w:rPr>" + rFonts
                + "<w:sz w:val=\"" + cellSz + "\"/><w:szCs w:val=\"" + cellSz + "\"/>"
                + "<w:lang w:val=\"en-US\" w:eastAsia=\"en-US\" w:bidi=\"fa-IR\"/></w:rPr></w:rPrDefault>"
                + "<w:pPrDefault><w:pPr><w:spacing w:after=\"0\" w:line=\"259\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>"
                + "</w:styles>";

        ZipOutputStream zip = new ZipOutputStream(os);
        putCommon(zip, false, title);
        put(zip, "word/_rels/document.xml.rels", XML
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + NS_R + "/styles\" Target=\"styles.xml\"/></Relationships>");
        put(zip, "word/styles.xml", styles);
        put(zip, "word/document.xml", document);
        zip.finish();
        zip.flush();
    }

    // ------------------------------------------------------------------ تصویر صفحه‌ها

    /**
     * هر عنصر [pagesPng] یک صفحهٔ PNG با نسبت ابعاد pxW:pxH (A4) است.
     */
    public static void writePageImages(OutputStream os, List<byte[]> pagesPng, int pxW, int pxH, String title) throws IOException {
        if (pagesPng == null || pagesPng.isEmpty() || pxW < 1 || pxH < 1) throw new IllegalArgumentException("no pages");
        // صفحهٔ A4 با حاشیهٔ ۰٫۵ سانتی‌متر؛ عرض تصویر ۲۰ سانتی‌متر (۳۶۰۰۰۰ EMU در هر سانتی‌متر)
        long cx = 7_200_000L;
        long cy = Math.round(cx * (double) pxH / pxW);

        StringBuilder body = new StringBuilder();
        StringBuilder rels = new StringBuilder();
        rels.append("<Relationship Id=\"rId1\" Type=\"").append(NS_R).append("/styles\" Target=\"styles.xml\"/>");
        for (int i = 0; i < pagesPng.size(); i++) {
            int n = i + 1;
            String rid = "rId" + (n + 1);
            rels.append("<Relationship Id=\"").append(rid).append("\" Type=\"").append(NS_R)
                    .append("/image\" Target=\"media/page").append(n).append(".png\"/>");
            body.append("<w:p><w:pPr>").append(i > 0 ? "<w:pageBreakBefore/>" : "")
                    .append("<w:spacing w:before=\"0\" w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr><w:r><w:drawing>")
                    .append("<wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/>")
                    .append("<wp:docPr id=\"").append(n).append("\" name=\"Page ").append(n).append("\"/>")
                    .append("<wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                    .append("<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\">")
                    .append("<a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                    .append("<pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">")
                    .append("<pic:nvPicPr><pic:cNvPr id=\"").append(n).append("\" name=\"page").append(n).append(".png\"/><pic:cNvPicPr/></pic:nvPicPr>")
                    .append("<pic:blipFill><a:blip r:embed=\"").append(rid).append("\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>")
                    .append("<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(cx).append("\" cy=\"").append(cy).append("\"/></a:xfrm>")
                    .append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline>")
                    .append("</w:drawing></w:r></w:p>");
        }
        String sect = "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"283\" w:right=\"283\" w:bottom=\"283\" "
                + "w:left=\"283\" w:header=\"0\" w:footer=\"0\" w:gutter=\"0\"/></w:sectPr>";
        String document = XML + "<w:document xmlns:w=\"" + NS_W + "\" xmlns:r=\"" + NS_R
                + "\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\"><w:body>"
                + body + sect + "</w:body></w:document>";
        String styles = XML + "<w:styles xmlns:w=\"" + NS_W + "\"><w:docDefaults><w:pPrDefault><w:pPr>"
                + "<w:spacing w:after=\"0\" w:line=\"240\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>"
                + "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style></w:styles>";

        ZipOutputStream zip = new ZipOutputStream(os);
        putCommon(zip, true, title);
        put(zip, "word/_rels/document.xml.rels", XML
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" + rels + "</Relationships>");
        put(zip, "word/styles.xml", styles);
        put(zip, "word/document.xml", document);
        for (int i = 0; i < pagesPng.size(); i++) {
            ZipEntry e = new ZipEntry("word/media/page" + (i + 1) + ".png");
            zip.putNextEntry(e);
            zip.write(pagesPng.get(i));
            zip.closeEntry();
        }
        zip.finish();
        zip.flush();
    }

    // ------------------------------------------------------------------ کمکی

    /** [Content_Types].xml، روابط ریشه و مشخصات سند. */
    private static void putCommon(ZipOutputStream zip, boolean png, String title) throws IOException {
        put(zip, "[Content_Types].xml", XML
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + (png ? "<Default Extension=\"png\" ContentType=\"image/png\"/>" : "")
                + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                + "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>"
                + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
                + "</Types>");
        put(zip, "_rels/.rels", XML
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + NS_R + "/officeDocument\" Target=\"word/document.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
                + "</Relationships>");
        put(zip, "docProps/core.xml", XML
                + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>" + escapeText(xmlSafe(title == null ? "" : title))
                + "</dc:title><dc:creator>Dabire Irani</dc:creator></cp:coreProperties>");
    }

    private static void put(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    /** نویسه‌های غیرمجاز XML ۱٫۰ و نیم‌جفت‌های تنها را حذف می‌کند. */
    static String xmlSafe(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                    sb.append(c).append(s.charAt(++i));
                }
            } else if (Character.isLowSurrogate(c)) {
                // تنها؛ حذف
            } else if (c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD)) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    static String escapeText(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    static String escapeAttr(String s) {
        return escapeText(xmlSafe(s)).replace("\"", "&quot;");
    }
}
