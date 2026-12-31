package com.example.persianfontkeyboard.security

import android.content.Context
import android.os.SystemClock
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
    private const val K_DURESS_HASH = "duress_hash"
    private const val K_DURESS_SALT = "duress_salt"
    private const val K_FAILS = "pin_fails"
    private const val K_UNTIL = "pin_locked_until"
    private const val K_UNTIL_UP = "pin_locked_until_elapsed"
    private const val K_DELAY = "pin_lock_delay"
    private const val K_LAST_FAIL = "pin_last_fail"
    private const val K_BAD_COUNT = "pin_bad_count"
    private const val K_BAD_TIME = "pin_bad_time"

    sealed class Result {
        /** [duress]: با «رمز اضطراری» باز شده است. */
        class Ok(val duress: Boolean = false) : Result()
        class Wrong(val attemptsLeft: Int) : Result()
        class LockedOut(val millisLeft: Long) : Result()
    }

    fun hasPin(ctx: Context): Boolean {
        val p = AppLock.prefs(ctx)
        return p.getString(K_HASH, null) != null && p.getString(K_SALT, null) != null
    }

    fun failCount(ctx: Context) = AppLock.prefs(ctx).getInt(K_FAILS, 0)

    // ---------- رمز اضطراری: برنامه باز می‌شود ولی فایل‌های ذخیره‌شده خالی دیده می‌شوند ----------
    fun hasDuress(ctx: Context) = AppLock.prefs(ctx).getString(K_DURESS_HASH, null) != null

    fun setDuress(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        AppLock.prefs(ctx).edit()
            .putString(K_DURESS_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(K_DURESS_HASH, Base64.encodeToString(hash(pin, salt), Base64.NO_WRAP))
            .apply()
    }

    fun clearDuress(ctx: Context) {
        AppLock.prefs(ctx).edit().remove(K_DURESS_SALT).remove(K_DURESS_HASH).apply()
    }

    fun isDuressPin(ctx: Context, pin: String) = matches(ctx, pin, K_DURESS_HASH, K_DURESS_SALT)

    fun isMainPin(ctx: Context, pin: String) = matches(ctx, pin, K_HASH, K_SALT)

    private fun matches(ctx: Context, pin: String, hashKey: String, saltKey: String): Boolean {
        val p = AppLock.prefs(ctx)
        val expected = p.getString(hashKey, null) ?: return false
        val salt = p.getString(saltKey, null) ?: return false
        return MessageDigest.isEqual(Base64.decode(expected, Base64.NO_WRAP), hash(pin, Base64.decode(salt, Base64.NO_WRAP)))
    }

    fun setPin(ctx: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val h = hash(pin, salt)
        AppLock.prefs(ctx).edit()
            .putString(K_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(K_HASH, Base64.encodeToString(h, Base64.NO_WRAP))
            .putInt(K_FAILS, 0)
            .putLong(K_UNTIL, 0L)
            .putLong(K_UNTIL_UP, 0L)
            .apply()
    }

    fun clear(ctx: Context) {
        AppLock.prefs(ctx).edit()
            .remove(K_SALT).remove(K_HASH).remove(K_DURESS_SALT).remove(K_DURESS_HASH).remove(K_FAILS).remove(K_UNTIL).remove(K_UNTIL_UP)
            .apply()
    }

    /** زمان باقی‌ماندهٔ قفل موقت (میلی‌ثانیه)؛ ۰ یعنی آزاد. */
    fun lockoutLeftMs(ctx: Context): Long {
        val p = AppLock.prefs(ctx)
        return remaining(
            p.getLong(K_UNTIL, 0L), System.currentTimeMillis(),
            p.getLong(K_UNTIL_UP, 0L), SystemClock.elapsedRealtime(), p.getLong(K_DELAY, 0L)
        )
    }

    /**
     * دو ساعت، تا جلو بردن ساعت گوشی قفل موقت را باز نکند: ساعت دیواری و زمان از روشن شدن گوشی.
     * بعد از ریبوت مقدار دوم بی‌معنی می‌شود (بیشتر از خود تأخیر یا منفی) و کنار گذاشته می‌شود.
     */
    internal fun remaining(until: Long, now: Long, untilUp: Long, nowUp: Long, delay: Long): Long {
        val wall = (until - now).coerceIn(0L, MAX_DELAY_MS)
        val up = (untilUp - nowUp).takeIf { it in 0L..delay } ?: 0L
        return maxOf(wall, up)
    }

    /** پس از ورود موفق: شمارندهٔ خطا را صفر می‌کند و تعداد تلاش‌های ناموفق قبلی را برمی‌گرداند. */
    fun settleFailures(ctx: Context): Int {
        val p = AppLock.prefs(ctx)
        val fails = p.getInt(K_FAILS, 0)
        val e = p.edit().putInt(K_FAILS, 0).putLong(K_UNTIL, 0L).putLong(K_UNTIL_UP, 0L)
        if (fails > 0) e.putInt(K_BAD_COUNT, fails).putLong(K_BAD_TIME, p.getLong(K_LAST_FAIL, 0L))
        e.apply()
        return fails
    }

    /** آخرین دورهٔ رمزهای اشتباه: (تعداد، زمان)؛ null اگر هرگز نبوده. */
    fun lastFailures(ctx: Context): Pair<Int, Long>? {
        val p = AppLock.prefs(ctx)
        val n = p.getInt(K_BAD_COUNT, 0)
        return if (n > 0) n to p.getLong(K_BAD_TIME, 0L) else null
    }

    /** رمز اضطراری فقط در صفحهٔ قفل پذیرفته می‌شود ([allowDuress])؛ در بقیهٔ جاها رمز اشتباه است. */
    fun verify(ctx: Context, pin: String, allowDuress: Boolean = false): Result {
        val left = lockoutLeftMs(ctx)
        if (left > 0L) return Result.LockedOut(left)
        val p = AppLock.prefs(ctx)
        if (!hasPin(ctx)) return Result.Wrong(0)
        if (isMainPin(ctx, pin)) {
            settleFailures(ctx)
            return Result.Ok()
        }
        if (allowDuress && isDuressPin(ctx, pin)) {
            // بی‌صدا: نه هشدار و نه ثبت تلاش ناموفق
            p.edit().putInt(K_FAILS, 0).putLong(K_UNTIL, 0L).putLong(K_UNTIL_UP, 0L).apply()
            return Result.Ok(duress = true)
        }
        val fails = p.getInt(K_FAILS, 0) + 1
        val delay = if (fails < FREE_ATTEMPTS) 0L else DELAYS[minOf(fails - FREE_ATTEMPTS, DELAYS.size - 1)]
        p.edit().putInt(K_FAILS, fails)
            .putLong(K_UNTIL, if (delay > 0L) System.currentTimeMillis() + delay else 0L)
            .putLong(K_UNTIL_UP, if (delay > 0L) SystemClock.elapsedRealtime() + delay else 0L)
            .putLong(K_DELAY, delay)
            .putLong(K_LAST_FAIL, System.currentTimeMillis())
            .apply()
        return if (delay > 0L) Result.LockedOut(delay) else Result.Wrong(FREE_ATTEMPTS - fails)
    }

    private fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(spec).encoded
    }
}
