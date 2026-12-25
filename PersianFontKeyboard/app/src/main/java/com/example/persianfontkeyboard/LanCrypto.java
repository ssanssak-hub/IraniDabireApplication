package com.example.persianfontkeyboard;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * رمزنگاری «رادیوی محله»: کلید از رمز ۱۰ نویسه‌ای (PBKDF2)، تأیید شنونده بدون فرستادن رمز،
 * و صدای AES-256-GCM با کلید جدا برای هر اتصال.
 */
public final class LanCrypto {
    private static final String ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"; // بدون 0/O و 1/I
    public static final int CODE_LENGTH = 10;
    public static final int MAX_CHUNK = 4096;
    private static final int ROUNDS = 100_000;
    private static final byte[] MAGIC = {'P', 'F', 'R', '1'};
    private static final SecureRandom RANDOM = new SecureRandom();

    private LanCrypto() {}

    public static byte[] random(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    public static String newCode() {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < CODE_LENGTH; i++) s.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        return s.toString();
    }

    /** ورودی کاربر: حروف کوچک، فاصله و خط تیره پذیرفته می‌شوند. */
    public static String cleanCode(String typed) {
        return typed.toUpperCase(java.util.Locale.ROOT).replaceAll("[^0-9A-Z]", "");
    }

    /** PBKDF2-HMAC-SHA256 (یک بلوک)؛ دستی، چون نسخهٔ آمادهٔ آن در اندروید ۷ نیست. */
    public static byte[] deriveKey(String code, byte[] salt) throws GeneralSecurityException {
        Mac mac = mac(code.getBytes(StandardCharsets.UTF_8));
        mac.update(salt);
        byte[] u = mac.doFinal(new byte[]{0, 0, 0, 1});
        byte[] out = u.clone();
        for (int i = 1; i < ROUNDS; i++) {
            u = mac.doFinal(u);
            for (int j = 0; j < out.length; j++) out[j] ^= u[j];
        }
        return out;
    }

    private static Mac mac(byte[] key) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return mac;
    }

    private static byte[] sign(byte[] key, String label, byte[] a, byte[] b) throws GeneralSecurityException {
        Mac mac = mac(key);
        mac.update(label.getBytes(StandardCharsets.UTF_8));
        mac.update(a);
        mac.update(b);
        return mac.doFinal();
    }

    /** سمت فرستنده: کلید صدای این اتصال، یا null اگر شنونده رمز را نمی‌داند. */
    public static byte[] accept(InputStream in, OutputStream out, byte[] salt, byte[] master)
            throws IOException, GeneralSecurityException {
        byte[] serverNonce = random(16);
        out.write(MAGIC);
        out.write(salt);
        out.write(serverNonce);
        out.flush();
        DataInputStream data = new DataInputStream(in);
        byte[] clientNonce = new byte[16];
        byte[] proof = new byte[32];
        data.readFully(clientNonce);
        data.readFully(proof);
        if (!MessageDigest.isEqual(proof, sign(master, "client", serverNonce, clientNonce))) return null;
        return sign(master, "audio", serverNonce, clientNonce);
    }

    /** سمت شنونده: کلید صدای این اتصال. */
    public static byte[] connect(InputStream in, OutputStream out, String code)
            throws IOException, GeneralSecurityException {
        DataInputStream data = new DataInputStream(in);
        byte[] magic = new byte[4];
        byte[] salt = new byte[16];
        byte[] serverNonce = new byte[16];
        data.readFully(magic);
        if (!MessageDigest.isEqual(magic, MAGIC)) throw new IOException("protocol");
        data.readFully(salt);
        data.readFully(serverNonce);
        byte[] master = deriveKey(code, salt);
        byte[] clientNonce = random(16);
        out.write(clientNonce);
        out.write(sign(master, "client", serverNonce, clientNonce));
        out.flush();
        return sign(master, "audio", serverNonce, clientNonce);
    }

    private static Cipher cipher(int mode, byte[] key, long counter) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] iv = ByteBuffer.allocate(12).putInt(0).putLong(counter).array();
        c.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        return c;
    }

    /** [counter] برای هر تکه یکی بالا می‌رود و هرگز با همان کلید تکرار نمی‌شود. */
    public static void writeChunk(OutputStream out, byte[] key, long counter, byte[] audio)
            throws IOException, GeneralSecurityException {
        byte[] sealed = cipher(Cipher.ENCRYPT_MODE, key, counter).doFinal(audio);
        DataOutputStream data = new DataOutputStream(out);
        data.writeInt(sealed.length);
        data.write(sealed);
        data.flush();
    }

    /** تکهٔ دستکاری‌شده، جابه‌جا یا تکراری استثنا می‌دهد؛ پایان جریان EOFException است. */
    public static byte[] readChunk(InputStream in, byte[] key, long counter)
            throws IOException, GeneralSecurityException {
        DataInputStream data = new DataInputStream(in);
        int size = data.readInt();
        if (size < 16 || size > MAX_CHUNK + 16) throw new IOException("bad size");
        byte[] sealed = new byte[size];
        data.readFully(sealed);
        return cipher(Cipher.DECRYPT_MODE, key, counter).doFinal(sealed);
    }
}
