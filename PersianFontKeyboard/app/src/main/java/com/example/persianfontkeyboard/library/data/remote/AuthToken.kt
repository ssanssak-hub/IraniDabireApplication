package com.example.persianfontkeyboard.library.data.remote

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** منبع توکن اختیاری گیت‌هاب. اگر null باشد درخواست‌ها بدون احراز هویت می‌روند. */
interface AuthTokenProvider {
    fun token(): String?
}

/**
 * ذخیرهٔ امن توکن با androidx.security.crypto.
 * برای خصوصی کردن مخزن فقط کافی است saveToken("ghp_...") صدا زده شود؛
 * بقیهٔ کد تغییری نمی‌کند.
 */
@Singleton
class SecureTokenStore @Inject constructor(
    @ApplicationContext private val context: Context
) : AuthTokenProvider {

    private val prefs: SharedPreferences? by lazy {
        try {
            val key = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                context,
                "library_secure_prefs",
                key,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        } catch (e: Exception) {
            // خرابی Keystore (مثلاً بعد از بازیابی بک‌آپ) نباید برنامه را از کار بیندازد
            null
        }
    }

    override fun token(): String? = try {
        prefs?.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }
    } catch (e: Exception) {
        null
    }

    fun saveToken(token: String?) {
        val editor = prefs?.edit() ?: return
        if (token.isNullOrBlank()) editor.remove(KEY_TOKEN) else editor.putString(KEY_TOKEN, token.trim())
        editor.apply()
    }

    private companion object {
        const val KEY_TOKEN = "github_token"
    }
}
