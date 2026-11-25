package com.example.persianfontkeyboard;

import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

/**
 * خواندن و نوشتن جدول در فایل‌های Excel (.xlsx) و خواندن جدول/متن از Word (.docx)،
 * بدون هیچ کتابخانهٔ بیرونی و بدون وابستگی به اندروید (فقط java.util.zip و SAX).
 *
 * نوشتن جدول در docx در {@link DocxWriter#writeTable} است (کنار خروجی‌های ویرایشگر اصلی).
 *
 * ایمنی: DTD و موجودیت‌های بیرونی (XXE) غیرفعال است؛ اندازهٔ هر بخش و تعداد سطر/ستون سقف دارد
 * تا فایل خراب یا مخرب (zip bomb) برنامه را از کار نیندازد.
 */
public final class OfficeTables {

    private OfficeTables() {
    }

    public static final String XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    public static final String DOCX_MIME = DocxWriter.MIME;

    /** سقف اندازهٔ هر بخش XML پس از باز شدن (۱۵۰ مگابایت)، سطر و ستون. */
    private static final long MAX_PART_BYTES = 150L * 1024 * 1024;
    private static final int MAX_ROWS = 300_000;
    private static final int MAX_COLS = 200;
    private static final int MAX_CELL_CHARS = 32_000; // سقف Excel: ۳۲۷۶۷

    public enum Kind { XLSX, DOCX, OTHER }

    /** نتیجهٔ خواندن docx: جدول اول (اگر باشد) و همهٔ بندهای متن. */
    public static final class DocxContent {
        public final List<List<String>> table;
        public final List<String> paragraphs;

        DocxContent(List<List<String>> table, List<String> paragraphs) {
            this.table = table;
            this.paragraphs = paragraphs;
        }
    }

    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n";
    private static final String NS_MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
    private static final String NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships";

    // ================================================================== تشخیص نوع فایل

    /**
     * از روی سرایند فایل و نام بخش‌های داخل زیپ تشخیص می‌دهد xlsx است یا docx.
     * جریان ورودی بسته نمی‌شود.
     */
    public static Kind detect(InputStream in) {
        try {
            ZipInputStream zin = new ZipInputStream(in);
            ZipEntry e;
            int guard = 0;
            while ((e = zin.getNextEntry()) != null && guard++ < 200) {
                String n = e.getName();
                if (n.equals("xl/workbook.xml")) return Kind.XLSX;
                if (n.equals("word/document.xml")) return Kind.DOCX;
            }
        } catch (Exception ignored) {
            // خراب یا زیپ نیست
        }
        return Kind.OTHER;
    }

    // ================================================================== XLSX: نوشتن

    /**
     * @param rows سطر اول سرستون است (پررنگ، رنگ‌دار و ثابت در بالای صفحه).
     * @param rtl  برگه راست‌به‌چپ باشد؟
     */
    public static void writeXlsx(OutputStream os, String sheetName, List<List<String>> rows, boolean rtl)
            throws IOException {
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("no rows");
        if (rows.size() > 1_048_576) throw new IllegalArgumentException("too many rows");
        int cols = 0;
        for (List<String> r : rows) cols = Math.max(cols, r.size());
        cols = Math.min(cols, 16_384);
        if (cols == 0) throw new IllegalArgumentException("no columns");

        String sheet = sanitizeSheetName(sheetName);

        ZipOutputStream zip = new ZipOutputStream(os);
        putStr(zip, "[Content_Types].xml", XML
                + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>"
                + "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
                + "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
                + "</Types>");
        putStr(zip, "_rels/.rels", XML
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + NS_R + "/officeDocument\" Target=\"xl/workbook.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
                + "</Relationships>");
        putStr(zip, "docProps/core.xml", XML
                + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" "
                + "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>" + esc(sheet)
                + "</dc:title><dc:creator>Dabire Irani</dc:creator></cp:coreProperties>");
        putStr(zip, "xl/workbook.xml", XML
                + "<workbook xmlns=\"" + NS_MAIN + "\" xmlns:r=\"" + NS_R + "\"><sheets>"
                + "<sheet name=\"" + escAttr(sheet) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>");
        putStr(zip, "xl/_rels/workbook.xml.rels", XML
                + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rId1\" Type=\"" + NS_R + "/worksheet\" Target=\"worksheets/sheet1.xml\"/>"
                + "<Relationship Id=\"rId2\" Type=\"" + NS_R + "/styles\" Target=\"styles.xml\"/>"
                + "</Relationships>");
        // سبک ۰: عادی (بالا-چپ‌چین‌شده با شکستن خط)، سبک ۱: سرستون پررنگ با پس‌زمینه
        putStr(zip, "xl/styles.xml", XML
                + "<styleSheet xmlns=\"" + NS_MAIN + "\">"
                + "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>"
                + "<font><b/><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                + "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill>"
                + "<fill><patternFill patternType=\"gray125\"/></fill>"
                + "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFD9E2F3\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>"
                + "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>"
                + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
                + "<cellXfs count=\"2\">"
                + "<xf numFmtId=\"49\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\" applyAlignment=\"1\"><alignment vertical=\"top\" wrapText=\"1\"/></xf>"
                + "<xf numFmtId=\"49\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment vertical=\"center\" wrapText=\"1\"/></xf>"
                + "</cellXfs>"
                + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>"
                + "</styleSheet>");

        // پهنای ستون‌ها از روی محتوا (حداکثر ۵۰ نویسه)
        int[] width = new int[cols];
        int scan = Math.min(rows.size(), 500);
        for (int i = 0; i < scan; i++) {
            List<String> r = rows.get(i);
            for (int c = 0; c < Math.min(cols, r.size()); c++) {
                String v = r.get(c);
                if (v == null) continue;
                int longest = 0;
                for (String part : v.split("\n", -1)) longest = Math.max(longest, part.length());
                width[c] = Math.max(width[c], longest);
            }
        }

        // برگه را مستقیم در زیپ بنویس تا برای دیکشنری‌های بزرگ حافظه پر نشود
        zip.putNextEntry(new ZipEntry("xl/worksheets/sheet1.xml"));
        StringBuilder sb = new StringBuilder(8192);
        sb.append(XML).append("<worksheet xmlns=\"").append(NS_MAIN).append("\" xmlns:r=\"").append(NS_R).append("\">");
        sb.append("<dimension ref=\"A1:").append(colName(cols - 1)).append(rows.size()).append("\"/>");
        sb.append("<sheetViews><sheetView workbookViewId=\"0\"").append(rtl ? " rightToLeft=\"1\"" : "")
                .append(" tabSelected=\"1\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
                .append("<selection pane=\"bottomLeft\"/></sheetView></sheetViews>");
        sb.append("<sheetFormatPr defaultRowHeight=\"15\"/><cols>");
        for (int c = 0; c < cols; c++) {
            int w = Math.max(10, Math.min(50, width[c] + 3));
            sb.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1).append("\" width=\"").append(w)
                    .append("\" customWidth=\"1\"/>");
        }
        sb.append("</cols><sheetData>");
        flush(zip, sb);
        for (int ri = 0; ri < rows.size(); ri++) {
            List<String> r = rows.get(ri);
            sb.append("<row r=\"").append(ri + 1).append("\">");
            for (int c = 0; c < Math.min(cols, r.size()); c++) {
                String v = r.get(c);
                if (v == null || v.isEmpty()) continue;
                if (v.length() > MAX_CELL_CHARS) v = v.substring(0, MAX_CELL_CHARS);
                // متن همیشه به‌صورت رشتهٔ درون‌خطی ذخیره می‌شود؛ پس هیچ مقداری (مثل «=…») فرمول اجرا نمی‌کند
                sb.append("<c r=\"").append(colName(c)).append(ri + 1).append("\" s=\"").append(ri == 0 ? 1 : 0)
                        .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">").append(esc(v)).append("</t></is></c>");
            }
            sb.append("</row>");
            if (sb.length() > 6000) flush(zip, sb);
        }
        sb.append("</sheetData>");
        sb.append("<autoFilter ref=\"A1:").append(colName(cols - 1)).append(rows.size()).append("\"/>");
        sb.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.75\" bottom=\"0.75\" header=\"0.3\" footer=\"0.3\"/>");
        sb.append("</worksheet>");
        flush(zip, sb);
        zip.closeEntry();
        zip.finish();
        zip.flush();
    }

    private static void flush(ZipOutputStream zip, StringBuilder sb) throws IOException {
        zip.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        sb.setLength(0);
    }

    private static String sanitizeSheetName(String s) {
        String n = s == null ? "" : s.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        n = DocxWriter.xmlSafe(n);
        if (n.startsWith("'")) n = n.substring(1);
        if (n.endsWith("'")) n = n.substring(0, n.length() - 1);
        if (n.length() > 31) n = n.substring(0, 31).trim();
        return n.isEmpty() ? "Sheet1" : n;
    }

    static String colName(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        do {
            sb.insert(0, (char) ('A' + n % 26));
            n = n / 26 - 1;
        } while (n >= 0);
        return sb.toString();
    }

    /** «B3» ← ۱ ؛ فقط بخش حروف را می‌خواند. -1 اگر نامعتبر باشد. */
    static int colIndex(String ref) {
        if (ref == null) return -1;
        int n = 0;
        int letters = 0;
        for (int i = 0; i < ref.length(); i++) {
            char c = ref.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                n = n * 26 + (c - 'A' + 1);
            } else if (c >= 'a' && c <= 'z') {
                n = n * 26 + (c - 'a' + 1);
            } else {
                break;
            }
            letters++;
            if (letters > 3) return -1;
        }
        return letters == 0 ? -1 : n - 1;
    }

    private static String esc(String s) {
        return DocxWriter.escapeText(DocxWriter.xmlSafe(s));
    }

    private static String escAttr(String s) {
        return DocxWriter.escapeAttr(s);
    }

    private static void putStr(ZipOutputStream zip, String name, String content) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    // ================================================================== XLSX: خواندن

    /**
     * جدول اولین برگهٔ غیرخالی را برمی‌گرداند (سطرهای کاملاً خالی حذف می‌شوند).
     * مقدار فرمول‌ها همان مقدار ذخیره‌شدهٔ آخرین محاسبه است؛ تاریخ‌ها به‌صورت عدد سریال Excel می‌آیند.
     */
    public static List<List<String>> readXlsx(InputStream in) throws IOException {
        Map<String, byte[]> parts = readParts(in, new PartFilter() {
            @Override
            public boolean wants(String name) {
                return name.equals("xl/workbook.xml") || name.equals("xl/_rels/workbook.xml.rels")
                        || name.equals("xl/sharedStrings.xml")
                        || (name.startsWith("xl/worksheets/") && name.endsWith(".xml") && name.indexOf('/', 14) < 0);
            }
        });
        if (!parts.containsKey("xl/workbook.xml")) throw new IOException("not an xlsx file");

        List<String> shared = new ArrayList<>();
        byte[] ss = parts.get("xl/sharedStrings.xml");
        if (ss != null) parseXml(ss, new SharedStringsHandler(shared));

        // ترتیب برگه‌ها از workbook.xml و مسیرشان از rels
        List<String[]> sheetRefs = new ArrayList<>(); // {name, rId}
        parseXml(parts.get("xl/workbook.xml"), new WorkbookHandler(sheetRefs));
        Map<String, String> rels = new HashMap<>();
        byte[] relBytes = parts.get("xl/_rels/workbook.xml.rels");
        if (relBytes != null) parseXml(relBytes, new RelsHandler(rels));

        List<String> orderedPaths = new ArrayList<>();
        for (String[] s : sheetRefs) {
            String target = rels.get(s[1]);
            if (target == null) continue;
            String path = target.startsWith("/") ? target.substring(1) : "xl/" + target;
            if (parts.containsKey(path)) orderedPaths.add(path);
        }
        if (orderedPaths.isEmpty()) { // rels خراب: برگه‌ها به ترتیب نام
            TreeMap<String, byte[]> sorted = new TreeMap<>();
            for (Map.Entry<String, byte[]> e : parts.entrySet()) {
                if (e.getKey().startsWith("xl/worksheets/")) sorted.put(e.getKey(), e.getValue());
            }
            orderedPaths.addAll(sorted.keySet());
        }
        for (String p : orderedPaths) {
            List<List<String>> rows = new ArrayList<>();
            parseXml(parts.get(p), new SheetHandler(shared, rows));
            if (!rows.isEmpty()) return rows;
        }
        return new ArrayList<>();
    }

    private static final class SharedStringsHandler extends DefaultHandler {
        private final List<String> out;
        private final StringBuilder cur = new StringBuilder();
        private boolean inSi;
        private boolean inT;
        private int phoneticDepth;

        SharedStringsHandler(List<String> out) {
            this.out = out;
        }

        @Override
        public void startElement(String uri, String local, String q, Attributes a) {
            String n = name(local, q);
            if (n.equals("si")) {
                inSi = true;
                cur.setLength(0);
            } else if (n.equals("rPh")) {
                phoneticDepth++;
            } else if (n.equals("t") && inSi) {
                inT = true;
            }
        }

        @Override
        public void characters(char[] ch, int s, int l) {
            if (inT && phoneticDepth == 0 && cur.length() < MAX_CELL_CHARS * 2) cur.append(ch, s, l);
        }

        @Override
        public void endElement(String uri, String local, String q) {
            String n = name(local, q);
            if (n.equals("si")) {
                out.add(cur.toString());
                inSi = false;
            } else if (n.equals("rPh")) {
                phoneticDepth--;
            } else if (n.equals("t")) {
                inT = false;
            }
        }
    }

    private static final class WorkbookHandler extends DefaultHandler {
        private final List<String[]> out;

        WorkbookHandler(List<String[]> out) {
            this.out = out;
        }

        @Override
        public void startElement(String uri, String local, String q, Attributes a) {
            if (name(local, q).equals("sheet")) {
                String rid = a.getValue("r:id");
                if (rid == null) rid = a.getValue(NS_R, "id");
                if (rid != null) out.add(new String[]{a.getValue("name"), rid});
            }
        }
    }

    private static final class RelsHandler extends DefaultHandler {
        private final Map<String, String> out;

        RelsHandler(Map<String, String> out) {
            this.out = out;
        }

        @Override
        public void startElement(String uri, String local, String q, Attributes a) {
            if (name(local, q).equals("Relationship")) {
                String id = a.getValue("Id");
                String target = a.getValue("Target");
                if (id != null && target != null) out.put(id, target);
            }
        }
    }

    private static final class SheetHandler extends DefaultHandler {
        private final List<String> shared;
        private final List<List<String>> rows;
        private ArrayList<String> row;
        private int col;
        private String type;
        private final StringBuilder text = new StringBuilder();
        private boolean inV;
        private boolean inInlineT;
        private boolean inIs;
        private int phoneticDepth;

        SheetHandler(List<String> shared, List<List<String>> rows) {
            this.shared = shared;
            this.rows = rows;
        }

        @Override
        public void startElement(String uri, String local, String q, Attributes a) throws SAXException {
            String n = name(local, q);
            switch (n) {
                case "row":
                    row = new ArrayList<>();
                    col = 0;
                    break;
                case "c": {
                    String ref = a.getValue("r");
                    int idx = colIndex(ref);
                    if (idx >= 0) col = idx;
                    if (col >= MAX_COLS) col = MAX_COLS; // ستون‌های بیش از سقف نادیده گرفته می‌شوند
                    type = a.getValue("t");
                    text.setLength(0);
                    break;
                }
                case "v":
                    inV = true;
                    break;
                case "is":
                    inIs = true;
                    break;
                case "rPh":
                    phoneticDepth++;
                    break;
                case "t":
                    if (inIs) inInlineT = true;
                    break;
                default:
                    break;
            }
        }

        @Override
        public void characters(char[] ch, int s, int l) {
            if ((inV || (inInlineT && phoneticDepth == 0)) && text.length() < MAX_CELL_CHARS * 2) text.append(ch, s, l);
        }

        @Override
        public void endElement(String uri, String local, String q) throws SAXException {
            String n = name(local, q);
            switch (n) {
                case "v":
                    inV = false;
                    break;
                case "t":
                    inInlineT = false;
                    break;
                case "is":
                    inIs = false;
                    break;
                case "rPh":
                    phoneticDepth--;
                    break;
                case "c": {
                    if (row != null && col < MAX_COLS) {
                        String value = cellValue();
                        while (row.size() < col) row.add("");
                        if (row.size() == col) row.add(value); else row.set(col, value);
                    }
                    col++;
                    break;
                }
                case "row": {
                    if (row != null) {
                        int last = row.size();
                        while (last > 0 && row.get(last - 1).trim().isEmpty()) last--;
                        if (last > 0) {
                            if (rows.size() >= MAX_ROWS) throw new SAXException("too many rows");
                            rows.add(new ArrayList<>(row.subList(0, last)));
                        }
                    }
                    row = null;
                    break;
                }
                default:
                    break;
            }
        }

        private String cellValue() {
            String raw = text.toString();
            if (type == null || type.equals("n")) return plainNumber(raw);
            switch (type) {
                case "s": {
                    try {
                        int i = Integer.parseInt(raw.trim());
                        return i >= 0 && i < shared.size() ? shared.get(i) : "";
                    } catch (NumberFormatException e) {
                        return "";
                    }
                }
                case "b":
                    return raw.trim().equals("1") ? "TRUE" : "FALSE";
                case "e":
                    return "";
                default: // str, inlineStr, d
                    return raw;
            }
        }
    }

    /** «12.0» ← «12» و حذف فاصله‌های اطراف؛ بقیهٔ عددها دست‌نخورده. */
    static String plainNumber(String raw) {
        String t = raw.trim();
        if (t.matches("-?\\d+\\.0+")) return t.substring(0, t.indexOf('.'));
        return t;
    }

    // ================================================================== DOCX: خواندن

    /**
     * جدول اول سند و همهٔ بندهای متن را برمی‌گرداند. اگر جدولی نباشد table خالی (نه null) است.
     */
    public static DocxContent readDocx(InputStream in) throws IOException {
        Map<String, byte[]> parts = readParts(in, new PartFilter() {
            @Override
            public boolean wants(String name) {
                return name.equals("word/document.xml");
            }
        });
        byte[] doc = parts.get("word/document.xml");
        if (doc == null) throw new IOException("not a docx file");
        DocxHandler h = new DocxHandler();
        parseXml(doc, h);
        return new DocxContent(h.firstTable, h.paragraphs);
    }

    private static final class DocxHandler extends DefaultHandler {
        final List<List<String>> firstTable = new ArrayList<>();
        final List<String> paragraphs = new ArrayList<>();
        private boolean tableDone;
        private int tblDepth;
        private ArrayList<String> row;
        private final StringBuilder cell = new StringBuilder();
        private final StringBuilder para = new StringBuilder();
        private boolean inT;
        private boolean cellHasPara;
        private int pendingSpan = 1;

        @Override
        public void startElement(String uri, String local, String q, Attributes a) {
            String n = name(local, q);
            switch (n) {
                case "tbl":
                    tblDepth++;
                    break;
                case "tr":
                    if (tblDepth == 1 && !tableDone) row = new ArrayList<>();
                    break;
                case "tc":
                    if (tblDepth == 1 && !tableDone) {
                        cell.setLength(0);
                        cellHasPara = false;
                        pendingSpan = 1;
                    }
                    break;
                case "gridSpan": {
                    String v = a.getValue("w:val");
                    if (v == null) v = a.getValue("val");
                    try {
                        if (v != null) pendingSpan = Math.max(1, Math.min(MAX_COLS, Integer.parseInt(v.trim())));
                    } catch (NumberFormatException ignored) {
                    }
                    break;
                }
                case "p":
                    para.setLength(0);
                    break;
                case "t":
                    inT = true;
                    break;
                case "tab":
                    // <w:tab/> داخل <w:r> یک تب است؛ اما در <w:tabs> (تنظیمات بند) هم همین نام با فرزند می‌آید
                    // که ویژگی val دارد و نه نویسه؛ تب واقعی ویژگی ندارد.
                    if (a.getValue("w:val") == null && a.getValue("val") == null) para.append('\t');
                    break;
                case "br":
                case "cr":
                    para.append('\n');
                    break;
                default:
                    break;
            }
        }

        @Override
        public void characters(char[] ch, int s, int l) {
            if (inT && para.length() < MAX_CELL_CHARS * 2) para.append(ch, s, l);
        }

        @Override
        public void endElement(String uri, String local, String q) throws SAXException {
            String n = name(local, q);
            switch (n) {
                case "t":
                    inT = false;
                    break;
                case "p": {
                    String p = para.toString();
                    paragraphs.add(p);
                    if (tblDepth >= 1 && !tableDone) {
                        if (cellHasPara) cell.append('\n');
                        cell.append(p);
                        cellHasPara = true;
                    }
                    para.setLength(0);
                    break;
                }
                case "tc":
                    if (tblDepth == 1 && !tableDone && row != null) {
                        if (row.size() < MAX_COLS) row.add(cell.toString().trim());
                        for (int i = 1; i < pendingSpan && row.size() < MAX_COLS; i++) row.add("");
                    }
                    break;
                case "tr":
                    if (tblDepth == 1 && !tableDone && row != null) {
                        int last = row.size();
                        while (last > 0 && row.get(last - 1).isEmpty()) last--;
                        if (last > 0) {
                            if (firstTable.size() >= MAX_ROWS) throw new SAXException("too many rows");
                            firstTable.add(new ArrayList<>(row.subList(0, last)));
                        }
                        row = null;
                    }
                    break;
                case "tbl":
                    if (tblDepth == 1 && !firstTable.isEmpty()) tableDone = true;
                    tblDepth--;
                    break;
                default:
                    break;
            }
        }
    }

    // ================================================================== کمکی مشترک

    private interface PartFilter {
        boolean wants(String name);
    }

    /** بخش‌های موردنیاز زیپ را (با سقف اندازه) در حافظه می‌خواند. */
    private static Map<String, byte[]> readParts(InputStream in, PartFilter filter) throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        ZipInputStream zin = new ZipInputStream(in);
        long total = 0;
        ZipEntry e;
        int guard = 0;
        while ((e = zin.getNextEntry()) != null) {
            if (++guard > 5000) throw new IOException("too many entries");
            String name = e.getName();
            if (e.isDirectory() || !filter.wants(name)) continue;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            long size = 0;
            while ((n = zin.read(buf)) > 0) {
                size += n;
                total += n;
                if (size > MAX_PART_BYTES || total > MAX_PART_BYTES * 2) throw new IOException("file too large");
                bos.write(buf, 0, n);
            }
            out.put(name, bos.toByteArray());
        }
        return out;
    }

    private static void parseXml(byte[] xml, DefaultHandler h) throws IOException {
        try {
            SAXParserFactory f = SAXParserFactory.newInstance();
            f.setNamespaceAware(false);
            trySetFeature(f, "http://apache.org/xml/features/disallow-doctype-decl", true);
            trySetFeature(f, "http://xml.org/sax/features/external-general-entities", false);
            trySetFeature(f, "http://xml.org/sax/features/external-parameter-entities", false);
            trySetFeature(f, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            SAXParser p = f.newSAXParser();
            InputSource src = new InputSource(new ByteArrayInputStream(xml));
            p.parse(src, h);
        } catch (SAXException e) {
            throw new IOException(e.getMessage() == null ? "bad xml" : e.getMessage(), e);
        } catch (javax.xml.parsers.ParserConfigurationException e) {
            throw new IOException("xml parser unavailable", e);
        }
    }

    private static void trySetFeature(SAXParserFactory f, String feature, boolean value) {
        try {
            f.setFeature(feature, value);
        } catch (Exception ignored) {
            // بعضی پیاده‌سازی‌ها (از جمله اندروید) همهٔ ویژگی‌ها را ندارند؛ آن‌ها به‌طور پیش‌فرض DTD بیرونی را نمی‌خوانند
        }
    }

    /** نام محلی عنصر بدون پیشوند فضای نام («w:t» ← «t»). */
    private static String name(String local, String q) {
        String n = (local != null && !local.isEmpty()) ? local : q;
        if (n == null) return "";
        int i = n.indexOf(':');
        return i >= 0 ? n.substring(i + 1) : n;
    }
}
