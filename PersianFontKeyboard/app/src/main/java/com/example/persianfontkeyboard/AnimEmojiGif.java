package com.example.persianfontkeyboard;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * کدگذار GIF89a برای ساخت ایموجی متحرکِ قابل‌ارسال به برنامه‌های دیگر.
 *
 * نسبت به FreeDesignGifEncoder:
 *  • شفافیت واقعی (پیکسل با آلفای کمتر از ۱۲۸ شفاف می‌شود؛ اندیس ۲۵۵ پالت)
 *  • پالت تطبیقی ۲۵۵ رنگی (median-cut) از روی خود فریم‌ها، نه مکعب ثابت ۲۱۶ رنگ
 *  • خروجی جریانی: فریم‌ها یکی‌یکی نوشته می‌شوند و همه با هم در حافظه نمی‌مانند
 *
 * کاربرد:
 *   int[] hist = AnimEmojiGif.newHistogram();
 *   for (نمونه‌فریم‌ها) AnimEmojiGif.accumulate(hist, argb);
 *   AnimEmojiGif g = new AnimEmojiGif(out, w, h, delayCs, hist);
 *   for (همهٔ فریم‌ها) g.addFrame(argb);
 *   g.finish();
 *
 * آرایه‌های argb غیر-premultiplied هستند (همان خروجی Bitmap.getPixels).
 */
public final class AnimEmojiGif {

    private static final int TRANSPARENT_INDEX = 255;
    private static final int KEYS = 1 << 15; // رنگ ۵-۵-۵ بیتی

    private final OutputStream out;
    private final int width;
    private final int height;
    private final int delayCs;
    private final int[] palette = new int[256]; // 0xRRGGBB
    private int paletteSize;
    private final short[] cache = new short[KEYS];

    // ------------------------------------------------------------------ هیستوگرام

    public static int[] newHistogram() {
        return new int[KEYS];
    }

    /** رنگ‌های مات یک فریم را به هیستوگرام اضافه می‌کند (برای ساخت پالت). */
    public static void accumulate(int[] hist, int[] argb) {
        for (int p : argb) {
            if ((p >>> 24) < 128) continue;
            hist[key(p)]++;
        }
    }

    private static int key(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return ((r >> 3) << 10) | ((g >> 3) << 5) | (b >> 3);
    }

    private static int expand5(int v) {
        return (v << 3) | (v >> 2);
    }

    private static int rgbOfKey(int k) {
        int r = expand5((k >> 10) & 31);
        int g = expand5((k >> 5) & 31);
        int b = expand5(k & 31);
        return (r << 16) | (g << 8) | b;
    }

    // ------------------------------------------------------------------ ساخت

    public AnimEmojiGif(OutputStream out, int width, int height, int delayCs, int[] hist) throws IOException {
        if (width <= 0 || height <= 0 || width > 0xFFFF || height > 0xFFFF) throw new IllegalArgumentException("bad size");
        this.out = out;
        this.width = width;
        this.height = height;
        this.delayCs = Math.max(2, delayCs); // مرورگرها/برنامه‌ها زیر ۲ سانتی‌ثانیه را کند می‌کنند
        buildPalette(hist);
        Arrays.fill(cache, (short) -1);
        writeHeader();
    }

    private void buildPalette(int[] hist) {
        int n = 0;
        for (int c : hist) if (c > 0) n++;
        int[] keys = new int[n];
        int[] cnt = new int[n];
        int j = 0;
        for (int k = 0; k < hist.length; k++) {
            if (hist[k] > 0) {
                keys[j] = k;
                cnt[j] = hist[k];
                j++;
            }
        }
        if (n == 0) {
            palette[0] = 0;
            paletteSize = 1;
            return;
        }
        if (n <= TRANSPARENT_INDEX) {
            for (int i = 0; i < n; i++) palette[i] = rgbOfKey(keys[i]);
            paletteSize = n;
            return;
        }
        List<int[]> boxes = new ArrayList<>();
        int[] all = new int[n];
        for (int i = 0; i < n; i++) all[i] = i;
        boxes.add(all);
        while (boxes.size() < TRANSPARENT_INDEX) {
            // جعبه‌ای با بیشترین جمعیت که قابل‌تقسیم است
            int best = -1;
            long bestPop = -1;
            for (int b = 0; b < boxes.size(); b++) {
                int[] box = boxes.get(b);
                if (box.length < 2) continue;
                long pop = 0;
                for (int idx : box) pop += cnt[idx];
                if (pop > bestPop) {
                    bestPop = pop;
                    best = b;
                }
            }
            if (best < 0) break;
            int[] box = boxes.get(best);
            int rMin = 31, rMax = 0, gMin = 31, gMax = 0, bMin = 31, bMax = 0;
            for (int idx : box) {
                int k = keys[idx];
                int r = (k >> 10) & 31, g = (k >> 5) & 31, bl = k & 31;
                if (r < rMin) rMin = r;
                if (r > rMax) rMax = r;
                if (g < gMin) gMin = g;
                if (g > gMax) gMax = g;
                if (bl < bMin) bMin = bl;
                if (bl > bMax) bMax = bl;
            }
            int rr = rMax - rMin, gr = gMax - gMin, br = bMax - bMin;
            int shift = (gr >= rr && gr >= br) ? 5 : (rr >= br ? 10 : 0);
            long[] sorted = new long[box.length];
            for (int i = 0; i < box.length; i++) {
                int idx = box[i];
                sorted[i] = (((long) ((keys[idx] >> shift) & 31)) << 20) | idx;
            }
            Arrays.sort(sorted);
            long acc = 0;
            long half = bestPop / 2;
            int split = 1;
            for (int i = 0; i < sorted.length - 1; i++) {
                acc += cnt[(int) (sorted[i] & 0xFFFFF)];
                split = i + 1;
                if (acc >= half) break;
            }
            int[] a = new int[split];
            int[] c = new int[sorted.length - split];
            for (int i = 0; i < split; i++) a[i] = (int) (sorted[i] & 0xFFFFF);
            for (int i = split; i < sorted.length; i++) c[i - split] = (int) (sorted[i] & 0xFFFFF);
            boxes.set(best, a);
            boxes.add(c);
        }
        paletteSize = boxes.size();
        for (int b = 0; b < paletteSize; b++) {
            int[] box = boxes.get(b);
            long r = 0, g = 0, bl = 0, pop = 0;
            for (int idx : box) {
                int rgb = rgbOfKey(keys[idx]);
                long w = cnt[idx];
                r += ((rgb >> 16) & 0xFF) * w;
                g += ((rgb >> 8) & 0xFF) * w;
                bl += (rgb & 0xFF) * w;
                pop += w;
            }
            if (pop == 0) pop = 1;
            palette[b] = (int) (((r / pop) << 16) | ((g / pop) << 8) | (bl / pop));
        }
    }

    private int nearest(int k) {
        int rgb = rgbOfKey(k);
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        int best = 0;
        int bestD = Integer.MAX_VALUE;
        for (int i = 0; i < paletteSize; i++) {
            int p = palette[i];
            int dr = r - ((p >> 16) & 0xFF);
            int dg = g - ((p >> 8) & 0xFF);
            int db = b - (p & 0xFF);
            int d = dr * dr * 2 + dg * dg * 4 + db * db * 3;
            if (d < bestD) {
                bestD = d;
                best = i;
                if (d == 0) break;
            }
        }
        return best;
    }

    // ------------------------------------------------------------------ نوشتن

    private void writeShort(int v) throws IOException {
        out.write(v & 0xFF);
        out.write((v >> 8) & 0xFF);
    }

    private void writeHeader() throws IOException {
        out.write(new byte[]{'G', 'I', 'F', '8', '9', 'a'});
        writeShort(width);
        writeShort(height);
        out.write(0xF7);                // پالت سراسری ۲۵۶ رنگی
        out.write(TRANSPARENT_INDEX);   // رنگ پس‌زمینه = اندیس شفاف
        out.write(0);
        byte[] pal = new byte[256 * 3];
        for (int i = 0; i < 256; i++) {
            int p = (i < paletteSize) ? palette[i] : 0;
            pal[i * 3] = (byte) (p >> 16);
            pal[i * 3 + 1] = (byte) (p >> 8);
            pal[i * 3 + 2] = (byte) p;
        }
        out.write(pal);
        // حلقهٔ بی‌نهایت
        out.write(0x21);
        out.write(0xFF);
        out.write(11);
        out.write(new byte[]{'N', 'E', 'T', 'S', 'C', 'A', 'P', 'E', '2', '.', '0'});
        out.write(3);
        out.write(1);
        writeShort(0);
        out.write(0);
    }

    public void addFrame(int[] argb) throws IOException {
        if (argb.length != width * height) throw new IllegalArgumentException("bad frame size");
        byte[] idx = new byte[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            if ((p >>> 24) < 128) {
                idx[i] = (byte) TRANSPARENT_INDEX;
            } else {
                int k = key(p);
                short c = cache[k];
                if (c < 0) {
                    c = (short) nearest(k);
                    cache[k] = c;
                }
                idx[i] = (byte) c;
            }
        }
        // کنترل گرافیکی: پاک‌کردن به پس‌زمینه بعد از هر فریم (برای شفافیت درست) + اندیس شفاف
        out.write(0x21);
        out.write(0xF9);
        out.write(4);
        out.write((2 << 2) | 1);
        writeShort(delayCs);
        out.write(TRANSPARENT_INDEX);
        out.write(0);
        // توصیف تصویر
        out.write(0x2C);
        writeShort(0);
        writeShort(0);
        writeShort(width);
        writeShort(height);
        out.write(0);
        lzw(idx);
    }

    public void finish() throws IOException {
        out.write(0x3B);
        out.flush();
    }

    // ------------------------------------------------------------------ LZW

    private static final class BitWriter {
        final OutputStream os;
        final byte[] block = new byte[255];
        int len = 0;
        int acc = 0;
        int bits = 0;

        BitWriter(OutputStream os) {
            this.os = os;
        }

        void put(int code, int size) throws IOException {
            acc |= code << bits;
            bits += size;
            while (bits >= 8) {
                byteOut(acc & 0xFF);
                acc >>>= 8;
                bits -= 8;
            }
        }

        private void byteOut(int b) throws IOException {
            block[len++] = (byte) b;
            if (len == 255) flushBlock();
        }

        private void flushBlock() throws IOException {
            if (len > 0) {
                os.write(len);
                os.write(block, 0, len);
                len = 0;
            }
        }

        void finish() throws IOException {
            if (bits > 0) {
                byteOut(acc & 0xFF);
                acc = 0;
                bits = 0;
            }
            flushBlock();
            os.write(0);
        }
    }

    private void lzw(byte[] px) throws IOException {
        final int clear = 256, eoi = 257;
        out.write(8);
        BitWriter bw = new BitWriter(out);
        final int hsize = 1 << 14;
        int[] hk = new int[hsize];
        int[] hv = new int[hsize];
        Arrays.fill(hk, -1);

        int codeSize = 9;
        int maxCode = (1 << codeSize) - 1;
        int next = 258;

        bw.put(clear, codeSize);
        int prefix = px[0] & 0xFF;
        for (int i = 1; i < px.length; i++) {
            int c = px[i] & 0xFF;
            int key = (prefix << 8) | c;
            int h = (key * 0x9E3779B1) >>> 18;
            int found = -1;
            while (hk[h] != -1) {
                if (hk[h] == key) {
                    found = hv[h];
                    break;
                }
                h = (h + 1) & (hsize - 1);
            }
            if (found >= 0) {
                prefix = found;
                continue;
            }
            bw.put(prefix, codeSize);
            if (next > maxCode && codeSize < 12) {
                codeSize++;
                maxCode = (1 << codeSize) - 1;
            }
            if (next < 4096) {
                hk[h] = key;
                hv[h] = next++;
            } else {
                bw.put(clear, codeSize);
                Arrays.fill(hk, -1);
                codeSize = 9;
                maxCode = (1 << codeSize) - 1;
                next = 258;
            }
            prefix = c;
        }
        bw.put(prefix, codeSize);
        if (next > maxCode && codeSize < 12) {
            codeSize++;
        }
        bw.put(eoi, codeSize);
        bw.finish();
    }
}
