package com.example.persianfontkeyboard.tvradio;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.zip.*;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * خواندن بستهٔ ماژول «تلویزیون و رادیو». جاوای خالص است تا همین کد در ورک‌فلو هم آزمایش شود.
 *
 * زیپ بیرونی سه ورودی دارد: module.json (مشخصات)، module.sig (امضای ECDSA روی module.json)
 * و payload.enc (زیپ داخلی، رمزشده با AES-256-GCM). کلید هر بسته = HMAC-SHA256(کلید اصلی، salt).
 * ساخت بسته: tools/tvradio/tvr.py
 */
public final class TvRadioPackage {
    private static final int MAX_META = 64 * 1024;
    private static final int MAX_PAYLOAD = 64 * 1024 * 1024;

    public static final class Opened {
        public final Map<String, String> meta;
        public final byte[] payload;
        Opened(Map<String, String> meta, byte[] payload) { this.meta = meta; this.payload = payload; }
        public long number(String key) {
            String v = meta.get(key);
            return v == null ? 0 : Long.parseLong(v);
        }
    }

    private TvRadioPackage() { }

    public static Opened open(File file, byte[] masterKey, byte[] publicKeyDer, String packageName) throws Exception {
        byte[] json, sig, enc;
        try (ZipFile zip = new ZipFile(file)) {
            json = entry(zip, "module.json", MAX_META);
            sig = entry(zip, "module.sig", MAX_META);
            enc = entry(zip, "payload.enc", MAX_PAYLOAD);
        }
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(publicKeyDer)));
        verifier.update(json);
        if (!verifier.verify(sig)) throw new GeneralSecurityException("bad signature");

        Map<String, String> meta = parseFlatJson(new String(json, StandardCharsets.UTF_8));
        if (!"1".equals(meta.get("format"))) throw new IOException("unsupported format");
        if (!packageName.equals(meta.get("packageName"))) throw new GeneralSecurityException("wrong application");
        if (!hex(MessageDigest.getInstance("SHA-256").digest(enc)).equals(meta.get("payloadSha256")))
            throw new IOException("payload damaged");

        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(masterKey, "HmacSHA256"));
        byte[] key = mac.doFinal(unhex(meta.get("salt")));
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, unhex(meta.get("iv"))));
        cipher.updateAAD(packageName.getBytes(StandardCharsets.UTF_8));
        return new Opened(meta, cipher.doFinal(enc));
    }

    /** زیپ داخلی را در پوشه باز می‌کند؛ مسیرهای بیرون از پوشه رد می‌شوند. */
    public static void extract(byte[] payload, File dir) throws IOException {
        String root = dir.getCanonicalPath() + File.separator;
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(payload))) {
            ZipEntry e;
            byte[] buf = new byte[16384];
            while ((e = in.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                File out = new File(dir, e.getName());
                if (!out.getCanonicalPath().startsWith(root)) throw new IOException("unsafe path");
                File parent = out.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("cannot create folder");
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
    }

    private static byte[] entry(ZipFile zip, String name, int max) throws IOException {
        ZipEntry e = zip.getEntry(name);
        if (e == null) throw new IOException("missing " + name);
        try (InputStream in = zip.getInputStream(e)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                if (out.size() + n > max) throw new IOException(name + " too large");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** JSON تخت (فقط رشته و عدد)؛ بدون وابستگی به org.json تا روی JVM هم کار کند. */
    public static Map<String, String> parseFlatJson(String s) throws IOException {
        Map<String, String> map = new HashMap<>();
        int[] p = {0};
        expect(s, p, '{');
        if (peek(s, p) == '}') return map;
        while (true) {
            String key = string(s, p);
            expect(s, p, ':');
            if (peek(s, p) == '"') {
                map.put(key, string(s, p));
            } else {
                int start = p[0];
                while (p[0] < s.length() && ",}".indexOf(s.charAt(p[0])) < 0) p[0]++;
                map.put(key, s.substring(start, p[0]).trim());
            }
            char c = peek(s, p);
            p[0]++;
            if (c == '}') return map;
            if (c != ',') throw new IOException("bad json");
        }
    }

    private static char peek(String s, int[] p) throws IOException {
        while (p[0] < s.length() && Character.isWhitespace(s.charAt(p[0]))) p[0]++;
        if (p[0] >= s.length()) throw new IOException("bad json");
        return s.charAt(p[0]);
    }

    private static void expect(String s, int[] p, char c) throws IOException {
        if (peek(s, p) != c) throw new IOException("bad json");
        p[0]++;
    }

    private static String string(String s, int[] p) throws IOException {
        expect(s, p, '"');
        StringBuilder b = new StringBuilder();
        while (p[0] < s.length()) {
            char c = s.charAt(p[0]++);
            if (c == '"') return b.toString();
            if (c == '\\') {
                char n = s.charAt(p[0]++);
                if (n == 'u') {
                    b.append((char) Integer.parseInt(s.substring(p[0], p[0] + 4), 16));
                    p[0] += 4;
                } else b.append(n == 'n' ? '\n' : n == 't' ? '\t' : n == 'r' ? '\r' : n);
            } else b.append(c);
        }
        throw new IOException("bad json");
    }

    public static String hex(byte[] bytes) {
        StringBuilder b = new StringBuilder();
        for (byte x : bytes) b.append(String.format(Locale.ROOT, "%02x", x & 255));
        return b.toString();
    }

    private static byte[] unhex(String s) throws IOException {
        if (s == null || s.length() % 2 != 0) throw new IOException("bad hex");
        byte[] out = new byte[s.length() / 2];
        for (int i = 0; i < out.length; i++) out[i] = (byte) Integer.parseInt(s.substring(2 * i, 2 * i + 2), 16);
        return out;
    }
}
