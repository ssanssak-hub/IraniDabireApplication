package com.example.persianfontkeyboard

import android.content.Context
import android.os.SystemClock
import com.example.persianfontkeyboard.security.AppLock

/**
 * وضعیت واقعی قفل برنامه برای بخش‌هایی که صفحه ندارند (ویجت).
 * AppLock مهلت قفل خودکار را فقط هنگام باز شدن صفحهٔ بعدی حساب می‌کند؛ این‌جا همان حساب همین حالا انجام می‌شود.
 */
object TvrLock {

    /** [backgroundAt] صفر = برنامه روی صفحه است. */
    fun expired(backgroundAt: Long, now: Long, timeoutSec: Int): Boolean =
        backgroundAt > 0L && now - backgroundAt >= timeoutSec * 1000L

    fun isLockedNow(c: Context): Boolean {
        if (!AppLock.isEnabled(c)) return false
        if (AppLock.isLocked(c)) return true
        return try {
            val field = AppLock::class.java.getDeclaredField("backgroundAt")
            field.isAccessible = true
            expired(field.getLong(null), SystemClock.elapsedRealtime(), AppLock.timeoutSec(c))
        } catch (_: Exception) {
            true // اگر وضعیت خوانده نشد، احتیاط: قفل فرض می‌شود
        }
    }
}
