package com.example.persianfontkeyboard.tvradio;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * دانلود با ادامه از محل قطع‌شده (HTTP Range) و کنترل sha256. جاوای خالص تا جدا آزمایش شود.
 * توقف: stop = true؛ فایل ناتمام می‌ماند و فراخوانی بعدی ادامه می‌دهد.
 */
public final class ResumableDownload {
    public interface Progress { void on(long done, long total); }

    private ResumableDownload() { }

    /** true = فایل کامل و سالم است؛ false = با stop متوقف شد. */
    public static boolean run(String url, File part, long size, String sha256, AtomicBoolean stop, Progress progress) throws Exception {
        if (part.length() > size) delete(part);
        if (part.length() < size) {
            long have = part.length();
            HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-");
            try {
                int code = c.getResponseCode();
                if (code != 200 && code != 206) throw new IOException("HTTP " + code);
                boolean append = code == 206;
                if (append) {
                    String range = c.getHeaderField("Content-Range");
                    if (range == null || !range.startsWith("bytes " + have + "-")) throw new IOException("bad range answer");
                } else have = 0;
                try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(part, append)) {
                    byte[] buf = new byte[32768];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        if (stop.get()) return false;
                        have += n;
                        if (have > size) throw new IOException("file larger than expected");
                        out.write(buf, 0, n);
                        progress.on(have, size);
                    }
                }
            } finally {
                c.disconnect();
            }
            if (part.length() < size) throw new IOException("connection lost");
        }
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(part)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
        }
        if (!TvRadioPackage.hex(md.digest()).equalsIgnoreCase(sha256)) {
            delete(part);
            throw new IOException("sha256 mismatch");
        }
        return true;
    }

    private static void delete(File f) throws IOException {
        if (f.exists() && !f.delete()) throw new IOException("cannot delete partial file");
    }
}
