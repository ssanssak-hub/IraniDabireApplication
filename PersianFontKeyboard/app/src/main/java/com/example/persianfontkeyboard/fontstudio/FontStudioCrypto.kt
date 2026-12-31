package com.example.persianfontkeyboard.fontstudio

import android.util.Base64
import com.example.persianfontkeyboard.BuildConfig
import com.example.persianfontkeyboard.tvradio.TvRadioPackage
import java.io.File
import java.util.zip.ZipFile
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** باز کردن بستهٔ رمزشدهٔ استودیو (AES-256-GCM و امضای ECDSA). ساخت بسته: tools/fontstudio/pack.py */
object FontStudioCrypto {
    fun configured(): Boolean = BuildConfig.TVR_KEY.isNotEmpty() && BuildConfig.TVR_PUB.isNotEmpty()

    fun isSealed(file: File): Boolean =
        try { ZipFile(file).use { it.getEntry("payload.enc") != null } } catch (_: Exception) { false }

    private fun moduleKey(): ByteArray {
        val masked = Base64.decode(BuildConfig.TVR_KEY, Base64.DEFAULT)
        val master = ByteArray(masked.size) { (masked[it].toInt() xor (0x5A + it * 31)).toByte() }
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(master, "HmacSHA256"))
        return mac.doFinal("font-studio".toByteArray())
    }

    /** زیپ داخلی را برمی‌گرداند؛ اگر دستکاری شده یا برای برنامهٔ دیگری باشد خطا می‌دهد. */
    fun open(file: File): ByteArray {
        val opened = TvRadioPackage.open(file, moduleKey(), Base64.decode(BuildConfig.TVR_PUB, Base64.DEFAULT), BuildConfig.APPLICATION_ID)
        check(opened.meta["kind"] == "font-studio")
        return opened.payload
    }
}
