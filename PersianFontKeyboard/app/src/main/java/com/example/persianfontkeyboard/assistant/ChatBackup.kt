package com.example.persianfontkeyboard.assistant

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * پشتیبان رمزدار گفت‌وگوها (متن، پوشه، برچسب، حافظه و سنجاق‌ها). فایل‌های پیوست داخل آن نیستند.
 * قالب: نشان ۵ بایتی، نمک ۱۶، بردار ۱۲ و سپس AES-GCM. کلید با PBKDF2 از گذرواژه ساخته می‌شود.
 */
object ChatBackup {
    private val MAGIC = "DBCH1".toByteArray()
    const val MAX_BYTES = 30_000_000

    private fun cipher(mode: Int, password: CharArray, salt: ByteArray, iv: ByteArray): Cipher {
        val spec = PBEKeySpec(password, salt, 200_000, 256)
        // SHA1: روی اندروید ۷ هم هست
        val key = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
        return Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
    }

    fun export(c: Context, password: String): ByteArray {
        val data = JSONObject()
            .put("chats", ChatStore.export())
            .put("memory", ChatStore.memory(c))
            .put("pins", JSONArray(ChatPrefs.pins(c)))
        val random = SecureRandom()
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        return MAGIC + salt + iv + cipher(Cipher.ENCRYPT_MODE, password.toCharArray(), salt, iv).doFinal(data.toString().toByteArray())
    }

    /** تعداد گفت‌وگوهای افزوده‌شده. گذرواژهٔ نادرست یا فایل دستکاری‌شده خطا می‌دهد و چیزی عوض نمی‌شود. */
    fun restore(c: Context, bytes: ByteArray, password: String): Int {
        require(bytes.size > 33 && bytes.copyOfRange(0, 5).contentEquals(MAGIC)) { "این فایل پشتیبان گفت‌وگو نیست" }
        val plain = runCatching {
            cipher(Cipher.DECRYPT_MODE, password.toCharArray(), bytes.copyOfRange(5, 21), bytes.copyOfRange(21, 33))
                .doFinal(bytes, 33, bytes.size - 33)
        }.getOrElse { error("گذرواژه نادرست است یا فایل خراب شده") }
        val data = JSONObject(String(plain))
        val added = ChatStore.merge(c, data.getJSONArray("chats"))
        val memory = data.optString("memory")
        if (memory.isNotBlank() && memory !in ChatStore.memory(c)) ChatStore.remember(c, memory)
        data.optJSONArray("pins")?.let { pins -> for (i in 0 until pins.length()) ChatPrefs.pin(c, pins.getString(i), true) }
        return added
    }
}
