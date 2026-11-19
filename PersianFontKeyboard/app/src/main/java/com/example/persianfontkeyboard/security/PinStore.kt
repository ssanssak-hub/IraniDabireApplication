package com.example.persianfontkeyboard.security

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * ذخیرهٔ امنِ «رمز اختصاصی برنامه» (فقط وقتی کاربر روش «رمز برنامه» را انتخاب کند).
 *
 *  • خودِ رمز هرگز ذخیره نمی‌شود؛ فقط هشِ PBKDF2 با نمک تصادفی.
 *  • بعد از ۵ رمز اشتباه، قفل موقت با زمان‌های فزاینده (۳۰ ثانیه تا ۶۰ دقیقه).
 */
object PinStore {

    const val MIN_LEN = 4
    const val MAX_LEN = 8

    private const val FREE_ATTEMPTS = 5
    private const val ITERATIONS = 40_000
    private const val MAX_DELAY_MS = 60L * 60L * 1000L
    private val DELAYS = longArrayOf(30_000L, 60_000L, 5 * 60_000L, 15 * 60_000L, MAX_DELAY_MS)

    private const val K_HASH = "pin_hash"
    private const val K_SALT = "pin_salt"
    private const val K_FAILS = "pin_fails"
    private const val K_UNTIL = "pin_locked_until"

    sealed class Result {
        object Ok : Result()
        class Wrong(val attemptsLeft: Int) : Result()
        class LockedOut(val millisLeft: Long) : Result()
    }

    fun hasPin(ctx: Context): Boolean {
        val p = AppLock.prefs(ctx)
        return p.getString(K_HASH, null) != null && p.getString(K_SALT, null) != null
    }

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val h = hash(pin, salt)
        AppLock.prefs(ctx).edit()
            .putString(K_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(K_HASH, Base64.encodeToString(h, Base64.NO_WRAP))
            .putInt(K_FAILS, 0)
            .putLong(K_UNTIL, 0L)
            .apply()
    }

    fun clear(ctx: Context) {
        AppLock.prefs(ctx).edit()
            .remove(K_SALT).remove(K_HASH).remove(K_FAILS).remove(K_UNTIL)
            .apply()
    }

    /** زمان باقی‌ماندهٔ قفل موقت (میلی‌ثانیه)؛ ۰ یعنی آزاد. */
    fun lockoutLeftMs(ctx: Context): Long {
        val until = AppLock.prefs(ctx).getLong(K_UNTIL, 0L)
        return (until - System.currentTimeMillis()).coerceIn(0L, MAX_DELAY_MS)
    }

    fun verify(ctx: Context, pin: String): Result {
        val left = lockoutLeftMs(ctx)
        if (left > 0L) return Result.LockedOut(left)
        val p = AppLock.prefs(ctx)
        val saltB64 = p.getString(K_SALT, null)
        val hashB64 = p.getString(K_HASH, null)
        if (saltB64 == null || hashB64 == null) return Result.Wrong(0)
        val expected = Base64.decode(hashB64, Base64.NO_WRAP)
        val actual = hash(pin, Base64.decode(saltB64, Base64.NO_WRAP))
        if (MessageDigest.isEqual(expected, actual)) {
            p.edit().putInt(K_FAILS, 0).putLong(K_UNTIL, 0L).apply()
            return Result.Ok
        }
        val fails = p.getInt(K_FAILS, 0) + 1
        val delay = if (fails < FREE_ATTEMPTS) 0L else DELAYS[minOf(fails - FREE_ATTEMPTS, DELAYS.size - 1)]
        p.edit().putInt(K_FAILS, fails)
            .putLong(K_UNTIL, if (delay > 0L) System.currentTimeMillis() + delay else 0L)
            .apply()
        return if (delay > 0L) Result.LockedOut(delay) else Result.Wrong(FREE_ATTEMPTS - fails)
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
    }
}
