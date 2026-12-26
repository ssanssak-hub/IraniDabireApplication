package com.example.persianfontkeyboard.dictionary

import android.util.Base64
import com.example.persianfontkeyboard.AppLang
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * «اتاق خصوصی» تالار آفلاین: متن پیام با کلیدِ ساخته‌شده از رمز (AES-GCM) رمزگذاری می‌شود.
 * همهٔ کسانی که همان رمز را وارد کنند می‌خوانند. کلید فقط در حافظه است و ذخیره نمی‌شود.
 * فقط متن رمز می‌شود؛ نام فرستنده و زمان پیدا است. قدرت آن به قوت رمز بستگی دارد.
 */
object TalarSecret {
    const val MARK = "\uD83D\uDD12S1:"
    /** سقف نویسه تا متن رمزشده از سقف طول پیام بیشتر نشود. */
    const val MAX_PLAIN = 600

    @Volatile private var key: SecretKeySpec? = null

    val isOn: Boolean get() = key != null

    /** رمز اتاق فقط در حافظه (برای نمایش QR پیوستن)؛ با خروج پاک می‌شود. */
    @Volatile var passcode: String = ""
        private set
    const val QR_PREFIX = "PTALAR1:"

    fun isSecret(text: String): Boolean = text.startsWith(MARK)

    fun leave() {
        key = null
        passcode = ""
    }

    /** ساخت کلید کمی طول می‌کشد؛ روی نخ پس‌زمینه صدا بزنید. */
    fun join(pass: String) {
        val spec = PBEKeySpec(pass.trim().toCharArray(), "PersianTalarRoom.v1".toByteArray(), 60_000, 256)
        key = SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded, "AES")
        passcode = pass.trim()
    }

    fun seal(plain: String): String? {
        val k = key ?: return null
        return try {
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, iv))
            MARK + Base64.encodeToString(iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    /** متن باز؛ یا null اگر رمز نداریم یا رمز دیگری است. */
    fun open(text: String): String? {
        val k = key ?: return null
        if (!isSecret(text)) return null
        return try {
            val raw = Base64.decode(text.substring(MARK.length), Base64.NO_WRAP)
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, raw, 0, 12))
            String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    fun locked(): String = AppLang.t("🔒 پیام خصوصی", "🔒 Private message")

    fun reveal(text: String): String = if (isSecret(text)) open(text) ?: locked() else text

    /** نسخهٔ نمایشی پیام (خود پیام ذخیره‌شده رمزشده می‌ماند). */
    fun view(m: OfflineMsg): OfflineMsg {
        if (!isSecret(m.text) && !isSecret(m.replyText)) return m
        return m.copy(
            text = reveal(m.text),
            replyText = if (isSecret(m.replyText)) locked() else m.replyText
        )
    }
}
