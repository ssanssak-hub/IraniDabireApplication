import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.Raster;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import javax.imageio.ImageIO;

/**
 * آماده‌ساز خودکار آیکون‌ها — فقط با JDK، بدون هیچ وابستگی.
 *
 * اجرا:
 *   java tools/IconOptimizer.java <پوشه> [--watch] [--size N] [--state فایل]
 *
 * هر عکس (png / jpg / jpeg / bmp / webp) که در پوشه (و زیرپوشه‌ها) باشد:
 *  ۱) به PNG تبدیل می‌شود (فایل اصلی حذف و نام آن در icons.json هم اصلاح می‌شود؛ مثلاً gold.jpg ← gold.png)
 *  ۲) اندازه‌اش N×N می‌شود (پیش‌فرض ۵۱۲×۵۱۲). عکس غیرمربع بدون کشیدگی و برش، وسط بوم شفاف قرار می‌گیرد.
 *     اگر عکس از قبل N×N باشد اصلاً بازنمونه‌برداری نمی‌شود و کیفیتش دقیقاً حفظ می‌شود.
 *     کوچک‌کردن با فیلتر باکیفیت (مرحله‌ای + bicubic) و بدون هالهٔ تیره دور لبه‌های شفاف انجام می‌شود.
 *  ۳) کم‌حجم می‌شود بدون هیچ افت اضافه: پیکسل‌های کاملاً شفاف صفر؛ اگر ≤۲۵۶ رنگ باشد پالت (عمق ۱/۲/۴/۸ بیت)،
 *     وگرنه RGB یا RGBA؛ فیلتر تطبیقی هر سطر + Deflate سطح ۹. نتیجه دوباره خوانده و پیکسل‌به‌پیکسل با
 *     تصویر نهایی مقایسه می‌شود و فقط در صورت یکسان‌بودن جایگزین اصل می‌شود.
 *
 *  - بدون --watch: یک بار همهٔ عکس‌ها را بررسی و در همان‌جا جایگزین می‌کند (در بیلد استفاده می‌شود).
 *  - با --watch: پوشه را زیر نظر می‌گیرد؛ هر عکسی که بگذارید چند ثانیه بعد پردازش می‌شود.
 *  - --size N: اندازهٔ نهایی (پیش‌فرض ۵۱۲). با --size 0 فقط تبدیل به PNG و کم‌حجم‌سازی انجام می‌شود. (--max هم معادل است)
 *
 * نکته: PNG که از قبل N×N باشد ولی ۱۶بیتی باشد دست نمی‌خورد (تبدیل به ۸بیت افت دارد). WebP فقط اگر JDK
 * آن را بخواند تبدیل می‌شود؛ وگرنه دست‌نخورده می‌ماند.
 */
public class IconOptimizer {

    static int size = 512;
    static Path stateFile = null;
    static Path rootDir = null;
    static final Properties state = new Properties();
    static final Set<String> EXT = Set.of("png", "jpg", "jpeg", "bmp", "webp");

    public static void main(String[] args) throws Exception {
        System.setProperty("java.awt.headless", "true");
        Path dir = null;
        boolean watch = false;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--watch": watch = true; break;
                case "--size": case "--max": size = Integer.parseInt(args[++i]); break;
                case "--state": stateFile = Paths.get(args[++i]); break;
                default: dir = Paths.get(args[i]);
            }
        }
        if (dir == null) { System.err.println("usage: IconOptimizer <dir> [--watch] [--size N] [--state file]"); System.exit(2); }
        if (!Files.isDirectory(dir)) { Files.createDirectories(dir); }
        rootDir = dir.toAbsolutePath().normalize();
        if (stateFile == null) stateFile = rootDir.getParent().resolveSibling(".icon-optimizer-state");
        loadState();

        if (!watch) {
            Result r = scanOnce(dir, false);
            saveState();
            System.out.println("[icons] " + r.done + " processed, " + r.skipped + " unchanged, saved " + r.saved + " bytes");
            return;
        }
        System.out.println("[icons] watching " + dir.toAbsolutePath() + "  (Ctrl+C to stop)");
        Map<String, String> lastSeen = new HashMap<>();
        while (true) {
            try {
                List<Path> files = listImages(dir);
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
        for (Path p : listImages(dir)) {
            String key = p.toAbsolutePath().toString();
            if (!force && sig(p).equals(state.getProperty(key))) { r.skipped++; continue; }
            processOne(p, r);
        }
        return r;
    }

    static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i < 0 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static List<Path> listImages(Path dir) throws IOException {
        List<Path> out = new ArrayList<>();
        try (var s = Files.walk(dir)) {
            s.filter(Files::isRegularFile).filter(p -> EXT.contains(ext(p.getFileName().toString()))).sorted().forEach(out::add);
        }
        return out;
    }

    /** امضای فایل + اندازهٔ هدف؛ اگر اندازهٔ هدف عوض شود همهٔ عکس‌ها دوباره بررسی می‌شوند. */
    static String sig(Path p) throws IOException { return Files.size(p) + ":" + Files.getLastModifiedTime(p).toMillis() + "@" + size; }

    static void loadState() {
        try (InputStream in = Files.newInputStream(stateFile)) { state.load(in); } catch (IOException ignored) {}
    }

    static void saveState() {
        try (OutputStream out = Files.newOutputStream(stateFile)) { state.store(out, "icon optimizer state"); } catch (IOException ignored) {}
    }

    static void processOne(Path p, Result r) {
        String key = p.toAbsolutePath().toString();
        String name = p.getFileName().toString();
        try {
            boolean isPng = ext(name).equals("png");
            Path target = isPng ? p : p.resolveSibling(name.substring(0, name.lastIndexOf('.')) + ".png");
            if (!isPng && Files.exists(target)) {
                System.out.println("[icons] " + name + ": " + target.getFileName() + " already exists, skipped");
                r.skipped++; state.setProperty(key, sig(p)); return;
            }
            byte[] orig = Files.readAllBytes(p);
            BufferedImage src = ImageIO.read(new ByteArrayInputStream(orig));
            if (src == null) {
                System.out.println("[icons] " + name + ": format not readable here, kept as is");
                r.skipped++; state.setProperty(key, sig(p)); return;
            }
            int w = src.getWidth(), h = src.getHeight();
            boolean resize = size > 0 && (w != size || h != size);
            if (isPng && !resize && src.getColorModel().getComponentSize(0) > 8) {
                System.out.println("[icons] " + name + ": 16-bit PNG, kept to stay lossless");
                r.skipped++; state.setProperty(key, sig(p)); return;
            }
            int[] px = resize ? fitToSquare(src, size) : toArgb(src);
            int ow = resize ? size : w, oh = resize ? size : h;
            byte[] better = encode(px, ow, oh);
            if (better == null) {
                System.out.println("[icons] " + name + ": verify failed, original kept");
                r.skipped++; state.setProperty(key, sig(p)); return;
            }
            if (isPng && !resize && better.length >= orig.length) {
                System.out.println("[icons] " + name + ": already optimal (" + w + "x" + h + ")");
                r.skipped++; state.setProperty(key, sig(p)); return;
            }
            Path tmp = p.resolveSibling(name + ".tmp-opt");
            Files.write(tmp, better);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            if (!isPng) {
                Files.delete(p);
                state.remove(key);
                updateIconsJson(p, target);
            }
            long saved = orig.length - better.length;
            r.done++; r.saved += Math.max(0, saved);
            System.out.println("[icons] " + name + (isPng ? "" : " -> " + target.getFileName()) + ": " + w + "x" + h + " -> " + ow + "x" + oh
                    + ", " + orig.length + " -> " + better.length + " bytes");
            state.setProperty(target.toAbsolutePath().toString(), sig(target));
        } catch (Throwable t) {
            System.err.println("[icons] " + name + ": failed (" + t + ")  — original kept");
        }
    }

    /** اگر icons.json به فایل قدیمی (مثلاً gold.jpg) اشاره کرده بود، به نام PNG جدید اصلاح می‌شود. */
    static void updateIconsJson(Path oldFile, Path newFile) {
        try {
            Path js = rootDir.resolve("icons.json");
            if (!Files.isRegularFile(js)) return;
            String o = rootDir.relativize(oldFile.toAbsolutePath().normalize()).toString().replace('\\', '/');
            String n = rootDir.relativize(newFile.toAbsolutePath().normalize()).toString().replace('\\', '/');
            String text = new String(Files.readAllBytes(js), StandardCharsets.UTF_8);
            String fixed = text.replace("\"" + o + "\"", "\"" + n + "\"");
            if (!fixed.equals(text)) Files.write(js, fixed.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            System.err.println("[icons] icons.json not updated: " + e);
        }
    }

    // ---------------------------------------------------------------- pixels

    /** همهٔ پیکسل‌ها به ARGB غیرپیش‌ضرب‌شده. خاکستری مستقیم از raster خوانده می‌شود تا رنگ جابه‌جا نشود. */
    static int[] toArgb(BufferedImage src) {
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        int t = src.getType();
        if (t == BufferedImage.TYPE_BYTE_GRAY || t == BufferedImage.TYPE_USHORT_GRAY) {
            Raster ras = src.getRaster();
            int shift = t == BufferedImage.TYPE_USHORT_GRAY ? 8 : 0;
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int g = ras.getSample(x, y, 0) >> shift;
                    px[y * w + x] = 0xFF000000 | (g << 16) | (g << 8) | g;
                }
        } else {
            src.getRGB(0, 0, w, h, px, 0, w);
        }
        for (int i = 0; i < px.length; i++) if ((px[i] >>> 24) == 0) px[i] = 0;   // پیکسل نامرئی: رنگش مهم نیست
        return px;
    }

    /** عکس را بدون کشیدگی و بدون برش داخل بوم شفاف s×s می‌گذارد (تقریباً مربع‌ها کل بوم را پر می‌کنند). */
    static int[] fitToSquare(BufferedImage src, int s) {
        int w = src.getWidth(), h = src.getHeight();
        int nw, nh;
        if (Math.abs(w - h) <= Math.max(w, h) * 0.01) { nw = s; nh = s; }
        else if (w > h) { nw = s; nh = Math.max(1, (int) Math.round((double) h * s / w)); }
        else { nh = s; nw = Math.max(1, (int) Math.round((double) w * s / h)); }

        BufferedImage cur = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        BufferedImage plain = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        plain.setRGB(0, 0, w, h, toArgb(src), 0, w);
        var g0 = cur.createGraphics(); g0.drawImage(plain, 0, 0, null); g0.dispose();

        // کوچک‌کردن مرحله‌ای (نیمه‌نیمه) برای جلوگیری از دندانه‌دندانه شدن، سپس مرحلهٔ آخر با bicubic
        int cw = w, ch = h;
        while (cw / 2 >= nw && ch / 2 >= nh) {
            cw /= 2; ch /= 2;
            BufferedImage next = new BufferedImage(cw, ch, BufferedImage.TYPE_INT_ARGB_PRE);
            var g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(cur, 0, 0, cw, ch, null);
            g.dispose();
            cur = next;
        }
        BufferedImage canvas = new BufferedImage(s, s, BufferedImage.TYPE_INT_ARGB_PRE);
        var g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(cur, (s - nw) / 2, (s - nh) / 2, nw, nh, null);
        g.dispose();

        int[] out = new int[s * s];
        canvas.getRGB(0, 0, s, s, out, 0, s);
        for (int i = 0; i < out.length; i++) if ((out[i] >>> 24) == 0) out[i] = 0;
        return out;
    }

    // ---------------------------------------------------------------- encode + verify

    /** null = تأیید ناموفق. */
    static byte[] encode(int[] px, int w, int h) throws IOException {
        boolean alpha = false;
        for (int v : px) if ((v >>> 24) != 255) { alpha = true; break; }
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
            if (b != px[i]) return null;
        }
        return best;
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
