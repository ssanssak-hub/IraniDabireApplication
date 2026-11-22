import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;

/**
 * فشرده‌ساز بدون افت کیفیت (Lossless) برای آیکون‌های PNG — فقط با JDK، بدون هیچ وابستگی.
 *
 * اجرا:
 *   java tools/IconOptimizer.java <پوشه> [--watch] [--max N] [--state فایل]
 *
 *  - بدون --watch: یک بار همهٔ PNGهای پوشه (و زیرپوشه‌ها) را بررسی و در همان‌جا جایگزین می‌کند (در بیلد استفاده می‌شود).
 *  - با --watch: پوشه را زیر نظر می‌گیرد؛ هر عکسی که بگذارید/عوض کنید چند ثانیه بعد کم‌حجم می‌شود و جایگزین اصل می‌شود.
 *  - --max N: (اختیاری، پیش‌فرض خاموش) ضلع بزرگ‌تر را به N پیکسل کوچک می‌کند. این گزینه «بدون افت» نیست.
 *
 * روش: پیکسل‌های کاملاً شفاف صفر می‌شوند؛ اگر ≤۲۵۶ رنگ باشد پالت (با عمق ۱/۲/۴/۸ بیت)، وگرنه RGB یا RGBA؛
 * فیلتر تطبیقی هر سطر + Deflate سطح ۹. نتیجه دوباره خوانده و پیکسل‌به‌پیکسل با اصل مقایسه می‌شود؛
 * فقط اگر یکسان و کوچک‌تر بود جایگزین می‌شود. فایل‌های JPG/WebP دست نمی‌خورند (فشرده‌سازی بدون افت ندارند).
 */
public class IconOptimizer {

    static int maxSide = 0;
    static Path stateFile = null;
    static final Properties state = new Properties();

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Path dir = null;
        boolean watch = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--watch": watch = true; break;
                case "--max": maxSide = Integer.parseInt(args[++i]); break;
                case "--state": stateFile = Paths.get(args[++i]); break;
                default: dir = Paths.get(args[i]);
            }
        }
        if (dir == null) { System.err.println("usage: IconOptimizer <dir> [--watch] [--max N] [--state file]"); System.exit(2); }
        if (!Files.isDirectory(dir)) { Files.createDirectories(dir); }
        if (stateFile == null) stateFile = dir.toAbsolutePath().getParent().resolveSibling(".icon-optimizer-state");
        loadState();

        if (!watch) {
            Result r = scanOnce(dir, false);
            saveState();
            System.out.println("[icons] " + r.done + " optimized, " + r.skipped + " unchanged, saved " + r.saved + " bytes");
            return;
        }
        System.out.println("[icons] watching " + dir.toAbsolutePath() + "  (Ctrl+C to stop)");
        Map<String, String> lastSeen = new HashMap<>();
        while (true) {
            try {
                List<Path> files = listPngs(dir);
                for (Path p : files) {
                    String sig = sig(p);
                    String key = p.toAbsolutePath().toString();
                    if (sig.equals(state.getProperty(key))) { lastSeen.remove(key); continue; }
                    // فایل باید یک دور کامل ثابت بماند تا مطمئن شویم کپی‌اش تمام شده است
                    if (!sig.equals(lastSeen.get(key))) { lastSeen.put(key, sig); continue; }
                    Result r = new Result();
                    processOne(p, r);
                    lastSeen.remove(key);
                    saveState();
                }
            } catch (Exception e) {
                System.err.println("[icons] error: " + e);
            }
            Thread.sleep(1200);
        }
    }

    static class Result { int done, skipped; long saved; }

    static Result scanOnce(Path dir, boolean force) throws IOException {
        Result r = new Result();
        for (Path p : listPngs(dir)) {
            String key = p.toAbsolutePath().toString();
            if (!force && sig(p).equals(state.getProperty(key))) { r.skipped++; continue; }
            processOne(p, r);
        }
        return r;
    }

    static List<Path> listPngs(Path dir) throws IOException {
        List<Path> out = new ArrayList<>();
        try (var s = Files.walk(dir)) {
            s.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).sorted().forEach(out::add);
        }
        return out;
    }

    static String sig(Path p) throws IOException { return Files.size(p) + ":" + Files.getLastModifiedTime(p).toMillis(); }

    static void loadState() {
        try (InputStream in = Files.newInputStream(stateFile)) { state.load(in); } catch (IOException ignored) {}
    }

    static void saveState() {
        try (OutputStream out = Files.newOutputStream(stateFile)) { state.store(out, "icon optimizer state"); } catch (IOException ignored) {}
    }

    static void processOne(Path p, Result r) {
        String key = p.toAbsolutePath().toString();
        try {
            byte[] orig = Files.readAllBytes(p);
            byte[] better = optimize(orig);
            if (better != null && better.length < orig.length) {
                Path tmp = p.resolveSibling(p.getFileName() + ".tmp-opt");
                Files.write(tmp, better);
                Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
                long saved = orig.length - better.length;
                r.done++; r.saved += saved;
                System.out.println("[icons] " + p.getFileName() + ": " + orig.length + " -> " + better.length + " bytes (-" + (saved * 100 / orig.length) + "%)");
            } else {
                r.skipped++;
                System.out.println("[icons] " + p.getFileName() + ": already optimal / skipped");
            }
            state.setProperty(key, sig(p));
        } catch (Throwable t) {
            System.err.println("[icons] " + p.getFileName() + ": failed (" + t + ")  — original kept");
        }
    }

    /** null = دست نزن. */
    static byte[] optimize(byte[] orig) throws IOException {
        if (hasChunk(orig, "iCCP")) { System.out.println("[icons] has ICC profile, skipped"); return null; }
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(orig));
        if (src == null) return null;
        int t = src.getType();
        if (t != BufferedImage.TYPE_INT_ARGB && t != BufferedImage.TYPE_INT_RGB && t != BufferedImage.TYPE_3BYTE_BGR
                && t != BufferedImage.TYPE_4BYTE_ABGR && t != BufferedImage.TYPE_BYTE_INDEXED && t != BufferedImage.TYPE_INT_BGR
                && t != BufferedImage.TYPE_4BYTE_ABGR_PRE && t != BufferedImage.TYPE_INT_ARGB_PRE
                && t != BufferedImage.TYPE_BYTE_BINARY) {
            System.out.println("[icons] unusual PNG type (gray / 16-bit), skipped to stay lossless");
            return null;
        }
        int w = src.getWidth(), h = src.getHeight();
        if (maxSide > 0 && Math.max(w, h) > maxSide) {
            double k = (double) maxSide / Math.max(w, h);
            int nw = Math.max(1, (int) Math.round(w * k)), nh = Math.max(1, (int) Math.round(h * k));
            BufferedImage sc = new BufferedImage(nw, nh, BufferedImage.TYPE_INT_ARGB);
            var g = sc.createGraphics();
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(java.awt.RenderingHints.KEY_RENDERING, java.awt.RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(src, 0, 0, nw, nh, null);
            g.dispose();
            src = sc; w = nw; h = nh;
        }
        int[] px = new int[w * h];
        src.getRGB(0, 0, w, h, px, 0, w);
        boolean alpha = false;
        for (int i = 0; i < px.length; i++) {
            int a = px[i] >>> 24;
            if (a == 0) px[i] = 0;            // پیکسل نامرئی: رنگش مهم نیست
            if (a != 255) alpha = true;
        }
        // رنگ‌های یکتا (تا ۲۵۶)
        LinkedHashMap<Integer, Integer> pal = new LinkedHashMap<>();
        boolean fits = true;
        for (int v : px) {
            if (!pal.containsKey(v)) {
                if (pal.size() >= 256) { fits = false; break; }
                pal.put(v, pal.size());
            }
        }
        byte[] best = null;
        if (fits) best = encodePalette(px, w, h, pal);
        byte[] tc = encodeTrueColor(px, w, h, alpha);
        if (best == null || tc.length < best.length) best = tc;
        // تأیید: بازخوانی و مقایسهٔ پیکسل‌به‌پیکسل
        BufferedImage chk = ImageIO.read(new ByteArrayInputStream(best));
        if (chk == null || chk.getWidth() != w || chk.getHeight() != h) return null;
        int[] back = new int[w * h];
        chk.getRGB(0, 0, w, h, back, 0, w);
        for (int i = 0; i < px.length; i++) {
            int a = back[i] >>> 24;
            int b = (a == 0) ? 0 : back[i];
            if (b != px[i]) { System.out.println("[icons] verify failed, original kept"); return null; }
        }
        return best;
    }

    static boolean hasChunk(byte[] d, String name) {
        int pos = 8;
        while (pos + 12 <= d.length) {
            int len = ((d[pos] & 255) << 24) | ((d[pos + 1] & 255) << 16) | ((d[pos + 2] & 255) << 8) | (d[pos + 3] & 255);
            String n = new String(d, pos + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
            if (n.equals(name)) return true;
            if (n.equals("IDAT")) return false;
            pos += 12 + len;
        }
        return false;
    }

    // ---------------------------------------------------------------- PNG encoder

    static byte[] encodePalette(int[] px, int w, int h, LinkedHashMap<Integer, Integer> pal) throws IOException {
        int n = pal.size();
        int bits = n <= 2 ? 1 : n <= 4 ? 2 : n <= 16 ? 4 : 8;
        int rowBytes = (w * bits + 7) / 8;
        byte[] raw = new byte[h * rowBytes];
        for (int y = 0; y < h; y++) {
            int base = y * rowBytes;
            for (int x = 0; x < w; x++) {
                int idx = pal.get(px[y * w + x]);
                if (bits == 8) raw[base + x] = (byte) idx;
                else {
                    int bitPos = x * bits;
                    raw[base + (bitPos >> 3)] |= (byte) (idx << (8 - bits - (bitPos & 7)));
                }
            }
        }
        byte[] plte = new byte[n * 3];
        byte[] trns = new byte[n];
        boolean anyAlpha = false;
        int i = 0;
        for (int c : pal.keySet()) {
            plte[i * 3] = (byte) (c >> 16); plte[i * 3 + 1] = (byte) (c >> 8); plte[i * 3 + 2] = (byte) c;
            trns[i] = (byte) (c >>> 24);
            if ((c >>> 24) != 255) anyAlpha = true;
            i++;
        }
        // tRNS: آخرین ورودیِ غیرمات به بعد لازم نیست
        int tl = n;
        while (tl > 0 && trns[tl - 1] == (byte) 255) tl--;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        header(out, w, h, bits, 3);
        chunk(out, "PLTE", plte, 0, plte.length);
        if (anyAlpha && tl > 0) chunk(out, "tRNS", trns, 0, tl);
        byte[] z = compress(raw, rowBytes, h, 1);
        chunk(out, "IDAT", z, 0, z.length);
        chunk(out, "IEND", new byte[0], 0, 0);
        return withSig(out);
    }

    static byte[] encodeTrueColor(int[] px, int w, int h, boolean alpha) throws IOException {
        int bpp = alpha ? 4 : 3;
        int rowBytes = w * bpp;
        byte[] raw = new byte[h * rowBytes];
        int o = 0;
        for (int v : px) {
            raw[o++] = (byte) (v >> 16); raw[o++] = (byte) (v >> 8); raw[o++] = (byte) v;
            if (alpha) raw[o++] = (byte) (v >>> 24);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        header(out, w, h, 8, alpha ? 6 : 2);
        byte[] z = compress(raw, rowBytes, h, bpp);
        chunk(out, "IDAT", z, 0, z.length);
        chunk(out, "IEND", new byte[0], 0, 0);
        return withSig(out);
    }

    static void header(ByteArrayOutputStream out, int w, int h, int depth, int colorType) throws IOException {
        byte[] b = new byte[13];
        putInt(b, 0, w); putInt(b, 4, h); b[8] = (byte) depth; b[9] = (byte) colorType;
        chunk(out, "IHDR", b, 0, 13);
    }

    /** فیلتر تطبیقی (کمترین مجموع قدر مطلق) + Deflate سطح ۹؛ از دو راهبرد Deflate کوچک‌تر را برمی‌گزیند. */
    static byte[] compress(byte[] raw, int rowBytes, int h, int bpp) {
        byte[] filtered = new byte[h * (rowBytes + 1)];
        byte[][] cand = new byte[5][rowBytes];
        for (int y = 0; y < h; y++) {
            int rs = y * rowBytes;
            long bestScore = Long.MAX_VALUE; int bestF = 0;
            for (int f = 0; f < 5; f++) {
                long score = 0;
                for (int i = 0; i < rowBytes; i++) {
                    int x = raw[rs + i] & 255;
                    int a = i >= bpp ? raw[rs + i - bpp] & 255 : 0;
                    int b = y > 0 ? raw[rs - rowBytes + i] & 255 : 0;
                    int c = (y > 0 && i >= bpp) ? raw[rs - rowBytes + i - bpp] & 255 : 0;
                    int pred;
                    switch (f) {
                        case 0: pred = 0; break;
                        case 1: pred = a; break;
                        case 2: pred = b; break;
                        case 3: pred = (a + b) >> 1; break;
                        default: {
                            int p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c);
                            pred = (pa <= pb && pa <= pc) ? a : (pb <= pc ? b : c);
                        }
                    }
                    int d = (x - pred) & 255;
                    cand[f][i] = (byte) d;
                    score += d < 128 ? d : 256 - d;
                }
                if (score < bestScore) { bestScore = score; bestF = f; }
            }
            int fo = y * (rowBytes + 1);
            filtered[fo] = (byte) bestF;
            System.arraycopy(cand[bestF], 0, filtered, fo + 1, rowBytes);
        }
        byte[] a = deflate(filtered, Deflater.DEFAULT_STRATEGY);
        byte[] b = deflate(filtered, Deflater.FILTERED);
        return b.length < a.length ? b : a;
    }

    static byte[] deflate(byte[] data, int strategy) {
        Deflater d = new Deflater(9);
        d.setStrategy(strategy);
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream o = new ByteArrayOutputStream(data.length / 2 + 64);
        byte[] buf = new byte[65536];
        while (!d.finished()) { int n = d.deflate(buf); o.write(buf, 0, n); }
        d.end();
        return o.toByteArray();
    }

    static byte[] withSig(ByteArrayOutputStream body) {
        byte[] sig = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        byte[] b = body.toByteArray();
        byte[] r = new byte[sig.length + b.length];
        System.arraycopy(sig, 0, r, 0, sig.length);
        System.arraycopy(b, 0, r, sig.length, b.length);
        return r;
    }

    static void chunk(ByteArrayOutputStream out, String type, byte[] data, int off, int len) throws IOException {
        byte[] l = new byte[4]; putInt(l, 0, len);
        out.write(l);
        byte[] t = type.getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        out.write(t);
        out.write(data, off, len);
        CRC32 crc = new CRC32();
        crc.update(t); crc.update(data, off, len);
        byte[] c = new byte[4]; putInt(c, 0, (int) crc.getValue());
        out.write(c);
    }

    static void putInt(byte[] b, int o, int v) { b[o] = (byte) (v >>> 24); b[o + 1] = (byte) (v >>> 16); b[o + 2] = (byte) (v >>> 8); b[o + 3] = (byte) v; }
}
