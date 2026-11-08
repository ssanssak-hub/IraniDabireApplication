package com.example.persianfontkeyboard

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * رمزنگاری فونت‌های دانلودشده: AES-256-GCM.
 *
 *  - کلید داخل Android Keystore ساخته می‌شود و از دستگاه بیرون نمی‌آید.
 *  - اگر Keystore روی یک گوشی خراب/ناسازگار بود، کلید نرم‌افزاری در حافظهٔ خصوصی برنامه
 *    (noBackupFilesDir) ساخته می‌شود تا برنامه نیفتد.
 *  - نام فونت به‌عنوان AAD وارد احراز GCM می‌شود: فایل رمزشدهٔ یک فونت را نمی‌شود به‌جای فونت دیگر گذاشت،
 *    و هر دست‌کاری در فایل باعث شکست رمزگشایی (و حذف خودکار آن فونت) می‌شود.
 *
 * قالب فایل: MAGIC(4) + IV(12) + متن رمزشده‌ی GCM (شامل تگ ۱۶ بایتی).
 */
internal object FontCrypto {

    private const val KEYSTORE = "AndroidKeyStore"
    private const val ALIAS = "dabire_font_store_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val TAG_BITS = 128
    private const val IV_BYTES = 12
    private const val SOFT_KEY_FILE = ".dfk"

    private val MAGIC_KEYSTORE = byteArrayOf(0x44, 0x46, 0x4E, 0x31) // "DFN1"
    private val MAGIC_SOFT = byteArrayOf(0x44, 0x46, 0x4E, 0x32)     // "DFN2"

    @Synchronized
    private fun keystoreKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(KEYSTORE)
            ks.load(null)
            val existing = ks.getKey(ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            gen.init(
                KeyGenParameterSpec.Builder(
                    ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            gen.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    @Synchronized
    private fun softKey(context: Context): SecretKey {
        val f = File(context.noBackupFilesDir, SOFT_KEY_FILE)
        if (f.isFile && f.length() == 32L) {
            return SecretKeySpec(f.readBytes(), "AES")
        }
        val raw = ByteArray(32)
        SecureRandom().nextBytes(raw)
        f.parentFile?.mkdirs()
        f.writeBytes(raw)
        return SecretKeySpec(raw, "AES")
    }

    private fun encryptWith(key: SecretKey, magic: ByteArray, plain: ByteArray, aad: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        if (iv == null || iv.size != IV_BYTES) throw IllegalStateException("bad iv")
        val body = cipher.doFinal(plain)
        val out = ByteArray(magic.size + iv.size + body.size)
        System.arraycopy(magic, 0, out, 0, magic.size)
        System.arraycopy(iv, 0, out, magic.size, iv.size)
        System.arraycopy(body, 0, out, magic.size + iv.size, body.size)
        return out
    }

    fun encrypt(context: Context, plain: ByteArray, aad: String): ByteArray {
        val ks = keystoreKey()
        if (ks != null) {
            try {
                return encryptWith(ks, MAGIC_KEYSTORE, plain, aad)
            } catch (_: Exception) {
                // برخی گوشی‌ها Keystore معیوب دارند؛ به کلید نرم‌افزاری برمی‌گردیم
            }
        }
        return encryptWith(softKey(context), MAGIC_SOFT, plain, aad)
    }

    /** در صورت کلید گم‌شده، فایل خراب یا دست‌کاری‌شده استثنا می‌اندازد. */
    fun decrypt(context: Context, blob: ByteArray, aad: String): ByteArray {
        val headerSize = MAGIC_KEYSTORE.size
        if (blob.size < headerSize + IV_BYTES + 16) throw IllegalArgumentException("blob too small")
        val head = blob.copyOfRange(0, headerSize)
        val key: SecretKey = when {
            head.contentEquals(MAGIC_KEYSTORE) -> keystoreKey() ?: throw IllegalStateException("keystore key missing")
            head.contentEquals(MAGIC_SOFT) -> softKey(context)
            else -> throw IllegalArgumentException("unknown format")
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, blob, headerSize, IV_BYTES))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(blob, headerSize + IV_BYTES, blob.size - headerSize - IV_BYTES)
    }
}
