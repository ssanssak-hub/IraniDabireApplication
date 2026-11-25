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
