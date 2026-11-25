package com.example.persianfontkeyboard;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/**
 * نویسندهٔ فایل Adobe Illustrator (.ai) از نوع «سازگار با PDF».
 *
 * ایلستریتور فایل‌های .ai را بر پایهٔ ساختار PDF می‌خواند؛ این نویسنده یک PDF لایه‌دار می‌سازد که
 * هر لایه‌اش یک «گروه محتوای اختیاری» (OCG) است و ایلستریتور آن را در پنل Layers نشان می‌دهد:
 *  - لایهٔ برداری: شکل‌های ساده (خط، مستطیل، بیضی، پیکان، چندضلعی‌ها ...) به‌صورت مسیر برداری واقعی
 *  - لایهٔ تصویری: بقیهٔ اجزا (پس‌زمینه، متن، قلم‌ها) با شفافیت کامل
 *
 * بدون وابستگی به اندروید است تا روی JVM هم آزمایش شود. دستگاه مختصات ورودی مثل بوم اندروید است
 * (مبدأ بالا-چپ، y رو به پایین)؛ واحد = پوینت.
 *
 * ترتیب افزودن لایه‌ها: از پایین‌ترین لایه به بالاترین.
 */
public final class AiPdfWriter {

    /** یک شکل برداری؛ چندخطی‌ها از نمونه‌برداری مسیر ساخته می‌شوند. */
    public static final class Shape {
        final List<float[]> polylines = new ArrayList<>();
        final List<Boolean> closed = new ArrayList<>();
        public int rgb;
        /** ۰ تا ۱ */
        public float alpha = 1f;
        public boolean filled;
        /** پر کردن با قاعدهٔ زوج‌-فرد (مثل Path.FillType.EVEN_ODD)؛ پیش‌فرض: غیرصفر (WINDING). */
        public boolean evenOdd;
        public float strokeWidth = 1f;

        /** @param pts جفت‌های x,y پشت‌سرهم */
        public void addPolyline(float[] pts, boolean isClosed) {
            if (pts == null || pts.length < 4) return;
            polylines.add(pts);
            closed.add(isClosed);
        }

        public boolean isEmpty() {
            return polylines.isEmpty();
        }
    }

    private static final class Item {
        String name;
        boolean visible;
        // تصویر
        float x, y, w, h;
        int pxW, pxH;
        byte[] rgbZ;
        byte[] alphaZ; // null = کاملاً مات
        // برداری
        Shape shape;
    }

    private final float pageW;
    private final float pageH;
    private final List<Item> items = new ArrayList<>();
    private String title = "";

    public AiPdfWriter(float pageWidthPt, float pageHeightPt) {
        if (pageWidthPt < 1 || pageHeightPt < 1) throw new IllegalArgumentException("bad page size");
        this.pageW = pageWidthPt;
        this.pageH = pageHeightPt;
    }

    public void setTitle(String t) {
        title = t == null ? "" : t;
    }

    public int layerCount() {
        return items.size();
    }

    /**
     * لایهٔ تصویری.
     *
     * @param argb پیکسل‌های غیر پیش‌ضرب‌شده با طول pxW*pxH
     */
    public void addImageLayer(String name, float x, float y, float w, float h, int pxW, int pxH, int[] argb, boolean visible) {
        if (pxW < 1 || pxH < 1) return;
        if (argb.length < pxW * pxH) throw new IllegalArgumentException("pixel array too short");
        Item it = new Item();
        it.name = name == null ? "" : name;
        it.visible = visible;
        it.x = x;
        it.y = y;
        it.w = w;
        it.h = h;
        it.pxW = pxW;
        it.pxH = pxH;

        boolean hasAlpha = false;
        for (int i = 0, n = pxW * pxH; i < n; i++) {
            if ((argb[i] >>> 24) != 255) {
                hasAlpha = true;
                break;
            }
        }
        ByteArrayOutputStream rgbBuf = new ByteArrayOutputStream(Math.max(256, pxW * pxH / 2));
        ByteArrayOutputStream alphaBuf = hasAlpha ? new ByteArrayOutputStream(Math.max(256, pxW * pxH / 8)) : null;
        try {
            DeflaterOutputStream rgbZ = new DeflaterOutputStream(rgbBuf, new Deflater(6));
            DeflaterOutputStream alphaZ = hasAlpha ? new DeflaterOutputStream(alphaBuf, new Deflater(6)) : null;
            byte[] rowRgb = new byte[pxW * 3];
            byte[] rowA = new byte[pxW];
            for (int y2 = 0; y2 < pxH; y2++) {
                int base = y2 * pxW;
                for (int x2 = 0; x2 < pxW; x2++) {
                    int p = argb[base + x2];
                    rowRgb[x2 * 3] = (byte) (p >> 16);
                    rowRgb[x2 * 3 + 1] = (byte) (p >> 8);
                    rowRgb[x2 * 3 + 2] = (byte) p;
                    rowA[x2] = (byte) (p >>> 24);
                }
                rgbZ.write(rowRgb);
                if (hasAlpha) alphaZ.write(rowA);
            }
            rgbZ.close();
            if (hasAlpha) alphaZ.close();
        } catch (IOException e) {
            throw new IllegalStateException(e); // نوشتن در حافظه خطا نمی‌دهد
        }
        it.rgbZ = rgbBuf.toByteArray();
        it.alphaZ = hasAlpha ? alphaBuf.toByteArray() : null;
        items.add(it);
    }

    /** لایهٔ برداری شامل یک شکل. */
    public void addVectorLayer(String name, Shape shape, boolean visible) {
        if (shape == null || shape.isEmpty()) return;
        Item it = new Item();
        it.name = name == null ? "" : name;
        it.visible = visible;
        it.shape = shape;
        items.add(it);
    }

    // ------------------------------------------------------------------ نوشتن

    private static final class Counting extends OutputStream {
        final OutputStream o;
        long count;

        Counting(OutputStream o) {
            this.o = o;
        }

        @Override
        public void write(int b) throws IOException {
            o.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            o.write(b, off, len);
            count += len;
        }

        @Override
        public void flush() throws IOException {
            o.flush();
        }
    }

    public void write(OutputStream os) throws IOException {
        Counting out = new Counting(os);
        int n = items.size();

        // شماره‌گذاری اشیا
        final int catalog = 1, pages = 2, page = 3, contents = 4, info = 5;
        int next = 6;
        int[] ocg = new int[n];
        int[] img = new int[n];
        int[] smask = new int[n];
        int[] gs = new int[n];
        for (int i = 0; i < n; i++) ocg[i] = next++;
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            if (it.shape == null) {
                img[i] = next++;
                if (it.alphaZ != null) smask[i] = next++;
            } else if (it.shape.alpha < 0.999f) {
                gs[i] = next++;
            }
        }
        int total = next; // تعداد اشیا + ۱ (شیء صفر)
        long[] offsets = new long[total];

        // محتوای صفحه
        StringBuilder cs = new StringBuilder();
        cs.append("1 0 0 -1 0 ").append(num(pageH)).append(" cm\n");
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            cs.append("/OC /L").append(i).append(" BDC\n");
            if (it.shape == null) {
                cs.append("q ").append(num(it.w)).append(" 0 0 ").append(num(-it.h)).append(' ')
                        .append(num(it.x)).append(' ').append(num(it.y + it.h)).append(" cm /Im").append(i).append(" Do Q\n");
            } else {
                appendShape(cs, it.shape, gs[i] != 0 ? "/G" + i : null);
            }
            cs.append("EMC\n");
        }
        byte[] contentZ = deflate(cs.toString().getBytes(StandardCharsets.US_ASCII));

        // هدر
        out.write("%PDF-1.6\n%".getBytes(StandardCharsets.US_ASCII));
        out.write(new byte[]{(byte) 0xE2, (byte) 0xE3, (byte) 0xCF, (byte) 0xD3, '\n'});

        // کاتالوگ
        StringBuilder order = new StringBuilder();
        StringBuilder on = new StringBuilder();
        StringBuilder off = new StringBuilder();
        StringBuilder all = new StringBuilder();
        for (int i = n - 1; i >= 0; i--) order.append(ocg[i]).append(" 0 R ");
        for (int i = 0; i < n; i++) {
            all.append(ocg[i]).append(" 0 R ");
            (items.get(i).visible ? on : off).append(ocg[i]).append(" 0 R ");
        }
        offsets[catalog] = out.count;
        obj(out, catalog, "<< /Type /Catalog /Pages 2 0 R /OCProperties << /OCGs [" + all + "] /D << /Name "
                + hexString("Layers") + " /BaseState /ON /Order [" + order + "] /ON [" + on + "]"
                + (off.length() > 0 ? " /OFF [" + off + "]" : "") + " >> >> >>");
        offsets[pages] = out.count;
        obj(out, pages, "<< /Type /Pages /Kids [3 0 R] /Count 1 >>");

        StringBuilder props = new StringBuilder();
        StringBuilder xobj = new StringBuilder();
        StringBuilder gss = new StringBuilder();
        for (int i = 0; i < n; i++) {
            props.append("/L").append(i).append(' ').append(ocg[i]).append(" 0 R ");
            if (img[i] != 0) xobj.append("/Im").append(i).append(' ').append(img[i]).append(" 0 R ");
            if (gs[i] != 0) gss.append("/G").append(i).append(' ').append(gs[i]).append(" 0 R ");
        }
        offsets[page] = out.count;
        obj(out, page, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + num(pageW) + " " + num(pageH) + "] /Contents 4 0 R"
                + " /Resources << /Properties << " + props + ">>"
                + (xobj.length() > 0 ? " /XObject << " + xobj + ">>" : "")
                + (gss.length() > 0 ? " /ExtGState << " + gss + ">>" : "")
                + " >> >>");

        offsets[contents] = out.count;
        stream(out, contents, "/Filter /FlateDecode", contentZ);

        offsets[info] = out.count;
        obj(out, info, "<< /Title " + hexString(title) + " /Producer " + hexString("Dabire Irani") + " >>");

        for (int i = 0; i < n; i++) {
            offsets[ocg[i]] = out.count;
            obj(out, ocg[i], "<< /Type /OCG /Name " + hexString(items.get(i).name) + " /Intent /View >>");
        }
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            if (it.shape == null) {
                offsets[img[i]] = out.count;
                stream(out, img[i], "/Type /XObject /Subtype /Image /Width " + it.pxW + " /Height " + it.pxH
                        + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Interpolate true /Filter /FlateDecode"
                        + (it.alphaZ != null ? " /SMask " + smask[i] + " 0 R" : ""), it.rgbZ);
                if (it.alphaZ != null) {
                    offsets[smask[i]] = out.count;
                    stream(out, smask[i], "/Type /XObject /Subtype /Image /Width " + it.pxW + " /Height " + it.pxH
                            + " /ColorSpace /DeviceGray /BitsPerComponent 8 /Filter /FlateDecode", it.alphaZ);
                }
            } else if (gs[i] != 0) {
                offsets[gs[i]] = out.count;
                String a = num(it.shape.alpha);
                obj(out, gs[i], "<< /Type /ExtGState /CA " + a + " /ca " + a + " >>");
            }
        }

        // جدول ارجاع
        long xref = out.count;
        StringBuilder x = new StringBuilder();
        x.append("xref\n0 ").append(total).append("\n0000000000 65535 f \n");
        for (int i = 1; i < total; i++) x.append(String.format(Locale.US, "%010d 00000 n \n", offsets[i]));
        x.append("trailer\n<< /Size ").append(total).append(" /Root 1 0 R /Info 5 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
        out.write(x.toString().getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    // ------------------------------------------------------------------ اجزای PDF

    private static void appendShape(StringBuilder cs, Shape s, String gsName) {
        cs.append("q\n");
        if (gsName != null) cs.append(gsName).append(" gs\n");
        String color = rgbOps(s.rgb);
        if (s.filled) {
            cs.append(color).append(" rg\n");
        } else {
            cs.append(color).append(" RG\n").append(num(Math.max(1f, s.strokeWidth))).append(" w 1 J 1 j\n");
        }
        // همهٔ زیرمسیرها در یک مسیر می‌آیند تا سوراخ‌های شکل‌هایی مثل حلقه درست پر شوند
        for (int k = 0; k < s.polylines.size(); k++) {
            float[] p = s.polylines.get(k);
            for (int i = 0; i + 1 < p.length; i += 2) {
                cs.append(num(p[i])).append(' ').append(num(p[i + 1])).append(i == 0 ? " m\n" : " l\n");
            }
            if (s.closed.get(k) || s.filled) cs.append("h\n");
        }
        cs.append(s.filled ? (s.evenOdd ? "f*\n" : "f\n") : "S\n");
        cs.append("Q\n");
    }

    private static String rgbOps(int argb) {
        return num(((argb >> 16) & 255) / 255f) + " " + num(((argb >> 8) & 255) / 255f) + " " + num((argb & 255) / 255f);
    }

    private static void obj(Counting out, int id, String body) throws IOException {
        out.write((id + " 0 obj\n" + body + "\nendobj\n").getBytes(StandardCharsets.US_ASCII));
    }

    private static void stream(Counting out, int id, String dict, byte[] data) throws IOException {
        out.write((id + " 0 obj\n<< " + dict + " /Length " + data.length + " >>\nstream\n").getBytes(StandardCharsets.US_ASCII));
        out.write(data);
        out.write("\nendstream\nendobj\n".getBytes(StandardCharsets.US_ASCII));
    }

    private static byte[] deflate(byte[] raw) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(raw.length / 2 + 16);
        DeflaterOutputStream d = new DeflaterOutputStream(bos, new Deflater(6));
        d.write(raw);
        d.close();
        return bos.toByteArray();
    }

    /** رشتهٔ یونیکد PDF: UTF-16BE با BOM، به‌صورت هگز (بدون نیاز به escape). */
    static String hexString(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_16BE);
        StringBuilder sb = new StringBuilder("<FEFF");
        for (byte v : b) sb.append(String.format("%02X", v & 255));
        return sb.append('>').toString();
    }

    /** عدد اعشاری بدون نمایش علمی. */
    static String num(float v) {
        if (Float.isNaN(v) || Float.isInfinite(v)) return "0";
        String s = String.format(Locale.US, "%.3f", v);
        if (s.indexOf('.') >= 0) {
            int end = s.length();
            while (end > 0 && s.charAt(end - 1) == '0') end--;
            if (end > 0 && s.charAt(end - 1) == '.') end--;
            s = s.substring(0, end);
        }
        return s.isEmpty() || s.equals("-") || s.equals("-0") ? "0" : s;
    }
}
