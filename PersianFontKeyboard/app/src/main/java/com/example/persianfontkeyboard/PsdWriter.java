package com.example.persianfontkeyboard;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * نویسندهٔ فایل PSD لایه‌دار (فتوشاپ): RGB، ۸ بیت، فشرده‌سازی RLE (PackBits).
 *
 * بدون هیچ وابستگی به اندروید است تا روی JVM هم آزمایش شود. هر لایه همراه شفافیتش ذخیره می‌شود؛
 * نام لایه هم به‌صورت ASCII (برای فتوشاپ قدیمی) و هم یونیکد (بلوک luni) نوشته می‌شود تا نام فارسی سالم بماند.
 * تصویر ادغام‌شده (composite) هم در فایل هست تا پیش‌نمایش گالری/ویندوز درست دیده شود.
 *
 * ترتیب افزودن لایه‌ها: از پایین‌ترین لایه (پس‌زمینه) به بالاترین.
 */
public final class PsdWriter {

    /** حداکثر ابعاد قالب PSD نسخهٔ ۱. */
    public static final int MAX_SIDE = 30000;

    private static final class Layer {
        String name;
        int top, left, bottom, right;
        int opacity;
        boolean visible;
        // ترتیب کانال‌ها: R, G, B, A  (شناسه‌ها: 0, 1, 2, -1)
        byte[][] channelData = new byte[4][];
    }

    private final int width;
    private final int height;
    private final List<Layer> layers = new ArrayList<>();

    public PsdWriter(int width, int height) {
        if (width < 1 || height < 1 || width > MAX_SIDE || height > MAX_SIDE) {
            throw new IllegalArgumentException("PSD size out of range: " + width + "x" + height);
        }
        this.width = width;
        this.height = height;
    }

    public int layerCount() {
        return layers.size();
    }

    /**
     * یک لایه اضافه می‌کند.
     *
     * @param argb پیکسل‌های ردیفی (غیر پیش‌ضرب‌شده) با طول w*h
     * @param opacity ۰ تا ۲۵۵
     */
    public void addLayer(String name, int left, int top, int w, int h, int[] argb, int opacity, boolean visible) {
        if (w < 1 || h < 1) return; // لایهٔ خالی ذخیره نمی‌شود
        if (argb.length < w * h) throw new IllegalArgumentException("pixel array too short");
        Layer l = new Layer();
        l.name = name == null ? "" : name;
        l.left = left;
        l.top = top;
        l.right = left + w;
        l.bottom = top + h;
        l.opacity = Math.max(0, Math.min(255, opacity));
        l.visible = visible;

        byte[][] planes = new byte[4][w * h];
        for (int i = 0, n = w * h; i < n; i++) {
            int p = argb[i];
            planes[0][i] = (byte) (p >> 16);
            planes[1][i] = (byte) (p >> 8);
            planes[2][i] = (byte) p;
            planes[3][i] = (byte) (p >>> 24);
        }
        for (int c = 0; c < 4; c++) {
            l.channelData[c] = rleChannel(planes[c], w, h);
        }
        layers.add(l);
    }

    // ------------------------------------------------------------------ نوشتن

    /**
     * فایل را می‌نویسد.
     *
     * @param composite تصویر ادغام‌شدهٔ کل بوم (width*height) به‌صورت ARGB؛ شفافیت روی سفید ترکیب می‌شود
     */
    public void write(OutputStream os, int[] composite) throws IOException {
        if (composite == null || composite.length < width * height) {
            throw new IllegalArgumentException("composite size mismatch");
        }
        Out out = new Out(os);

        // ---- هدر
        out.ascii("8BPS");
        out.u16(1);
        out.zeros(6);
        out.u16(3);        // تعداد کانال‌های تصویر ادغام‌شده (RGB)
        out.u32(height);
        out.u32(width);
        out.u16(8);        // عمق بیت
        out.u16(3);        // حالت رنگ: RGB

        // ---- بخش داده‌های حالت رنگ (خالی)
        out.u32(0);

        // ---- منابع تصویر: فقط وضوح ۷۲ نقطه در اینچ
        out.u32(28);
        out.ascii("8BIM");
        out.u16(0x03ED);
        out.u16(0);        // نام خالی (پاسکال، با بالشتک)
        out.u32(16);
        out.u32(72 << 16); // hRes (fixed 16.16)
        out.u16(1);
        out.u16(1);
        out.u32(72 << 16); // vRes
        out.u16(1);
        out.u16(1);

        // ---- لایه‌ها
        byte[] records = buildLayerRecords();
        long dataLen = 0;
        for (Layer l : layers) for (int c = 0; c < 4; c++) dataLen += l.channelData[c].length;
        long layerInfoLen = 2 + records.length + dataLen;
        boolean pad = (layerInfoLen & 1) != 0;
        if (pad) layerInfoLen++;

        long sectionLen = 4 + layerInfoLen + 4;
        if (sectionLen > 0x7FFFFFFFL) throw new IOException("PSD too large");
        out.u32((int) sectionLen);
        out.u32((int) layerInfoLen);
        out.u16(layers.size());          // مثبت: تصویر ادغام‌شده شفافیت ندارد
        out.bytes(records);
        for (Layer l : layers) for (int c = 0; c < 4; c++) out.bytes(l.channelData[c]);
        if (pad) out.zeros(1);
        out.u32(0);                      // ماسک سراسری: خالی

        // ---- تصویر ادغام‌شده (RLE)
        out.u16(1);
        byte[][] planes = new byte[3][width * height];
        for (int i = 0, n = width * height; i < n; i++) {
            int p = composite[i];
            int a = p >>> 24;
            int r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            if (a != 255) {
                r = (r * a + 255 * (255 - a) + 127) / 255;
                g = (g * a + 255 * (255 - a) + 127) / 255;
                b = (b * a + 255 * (255 - a) + 127) / 255;
            }
            planes[0][i] = (byte) r;
            planes[1][i] = (byte) g;
            planes[2][i] = (byte) b;
        }
        ByteArrayOutputStream counts = new ByteArrayOutputStream(3 * height * 2);
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        for (int c = 0; c < 3; c++) {
            for (int y = 0; y < height; y++) {
                int before = data.size();
                packBits(planes[c], y * width, width, data);
                int n = data.size() - before;
                counts.write(n >> 8);
                counts.write(n);
            }
        }
        out.bytes(counts.toByteArray());
        out.bytes(data.toByteArray());
        out.flush();
    }

    private byte[] buildLayerRecords() throws IOException {
        Out out = new Out(new ByteArrayOutputStream());
        ByteArrayOutputStream sink = (ByteArrayOutputStream) out.os;
        int index = 0;
        for (Layer l : layers) {
            index++;
            out.u32(l.top);
            out.u32(l.left);
            out.u32(l.bottom);
            out.u32(l.right);
            out.u16(4);
            int[] ids = {0, 1, 2, -1};
            for (int c = 0; c < 4; c++) {
                out.u16(ids[c] & 0xFFFF);
                out.u32(l.channelData[c].length);
            }
            out.ascii("8BIM");
            out.ascii("norm");
            out.u8(l.opacity);
            out.u8(0);                         // برش
            out.u8(l.visible ? 8 : 10);        // پرچم‌ها: بیت ۱ = پنهان
            out.u8(0);

            byte[] asciiName = asciiName(l.name, index);
            int pascalLen = 1 + asciiName.length;
            int pascalPadded = (pascalLen + 3) & ~3;

            byte[] uni = l.name.isEmpty() ? ("Layer " + index).getBytes(StandardCharsets.UTF_16BE)
                    : l.name.getBytes(StandardCharsets.UTF_16BE);
            int uniChars = uni.length / 2;
            int uniDataLen = 4 + uni.length;
            int uniPadded = (uniDataLen + 1) & ~1;

            int extra = 4 + 4 + pascalPadded + 12 + uniPadded;
            out.u32(extra);
            out.u32(0);                        // داده ماسک لایه
            out.u32(0);                        // محدودهٔ ترکیب
            out.u8(asciiName.length);
            out.bytes(asciiName);
            out.zeros(pascalPadded - pascalLen);
            out.ascii("8BIM");
            out.ascii("luni");
            out.u32(uniPadded);
            out.u32(uniChars);
            out.bytes(uni);
            out.zeros(uniPadded - uniDataLen);
        }
        out.flush();
        return sink.toByteArray();
    }

    private static byte[] asciiName(String name, int index) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < name.length() && sb.length() < 31; i++) {
            char ch = name.charAt(i);
            sb.append(ch >= 32 && ch < 127 ? ch : '_');
        }
        String s = sb.toString();
        // نام فقط خط‌زیر (مثلاً کاملاً فارسی) بی‌معناست؛ نام عمومی بگذار
        if (s.replace("_", "").trim().isEmpty()) s = "Layer " + index;
        return s.getBytes(StandardCharsets.US_ASCII);
    }

    // ------------------------------------------------------------------ RLE

    private static byte[] rleChannel(byte[] plane, int w, int h) {
        ByteArrayOutputStream counts = new ByteArrayOutputStream(h * 2);
        ByteArrayOutputStream data = new ByteArrayOutputStream(Math.max(64, w * h / 4));
        for (int y = 0; y < h; y++) {
            int before = data.size();
            packBits(plane, y * w, w, data);
            int n = data.size() - before;
            counts.write(n >> 8);
            counts.write(n);
        }
        ByteArrayOutputStream all = new ByteArrayOutputStream(2 + counts.size() + data.size());
        all.write(0);
        all.write(1); // فشرده‌سازی = RLE
        byte[] c = counts.toByteArray();
        all.write(c, 0, c.length);
        byte[] d = data.toByteArray();
        all.write(d, 0, d.length);
        return all.toByteArray();
    }

    /** PackBits یک ردیف. */
    static void packBits(byte[] src, int off, int len, ByteArrayOutputStream out) {
        int i = 0;
        while (i < len) {
            int run = 1;
            while (i + run < len && run < 128 && src[off + i + run] == src[off + i]) run++;
            if (run >= 2) {
                out.write(1 - run);
                out.write(src[off + i]);
                i += run;
            } else {
                int start = i;
                int n = 1;
                i++;
                while (i < len && n < 128) {
                    if (i + 1 < len && src[off + i] == src[off + i + 1]) break;
                    n++;
                    i++;
                }
                out.write(n - 1);
                out.write(src, off + start, n);
            }
        }
    }

    // ------------------------------------------------------------------ کمکی

    private static final class Out {
        final OutputStream os;

        Out(OutputStream os) {
            this.os = os;
        }

        void u8(int v) throws IOException {
            os.write(v & 255);
        }

        void u16(int v) throws IOException {
            os.write((v >> 8) & 255);
            os.write(v & 255);
        }

        void u32(int v) throws IOException {
            os.write((v >> 24) & 255);
            os.write((v >> 16) & 255);
            os.write((v >> 8) & 255);
            os.write(v & 255);
        }

        void ascii(String s) throws IOException {
            os.write(s.getBytes(StandardCharsets.US_ASCII));
        }

        void zeros(int n) throws IOException {
            for (int i = 0; i < n; i++) os.write(0);
        }

        void bytes(byte[] b) throws IOException {
            os.write(b);
        }

        void flush() throws IOException {
            os.flush();
        }
    }
}
