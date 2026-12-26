package com.example.persianfontkeyboard

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.WindowManager

/**
 * حریم خصوصی اختیاری حالت ۱۸+ (هر کدام را کاربر جداگانه در «🧰 ابزارهای ۱۸+» روشن می‌کند؛ پیش‌فرض همه خاموش):
 *  • قفل شدن با رفتن از برنامه؛
 *  • جلوگیری از اسکرین‌شات و دیده‌شدن تصویر در فهرست برنامه‌های اخیر (FLAG_SECURE)؛
 *  • ثبت‌نشدن کانال‌های ۱۸+ در «آخرین دیده‌شده» (جزئیات در [TvrAdultTools]).
 */
object TvrAdultPrivacy {

    private val main = Handler(Looper.getMainLooper())
    private var started = 0
    private var pending: Runnable? = null

    /** مهلت میان «رفتن از برنامه» و قفل شدن؛ چرخش صفحه یا رفتن میان دو صفحهٔ همین بخش را قفل نمی‌کند. */
    const val LOCK_DELAY_MS = 1500L

    /** از onStart هر صفحهٔ بخش تلویزیون صدا زده می‌شود. */
    fun onStart() {
        started++
        pending?.let { main.removeCallbacks(it) }
        pending = null
    }

    /** از onStop هر صفحهٔ بخش تلویزیون صدا زده می‌شود. */
    fun onStop(act: Activity) {
        started = (started - 1).coerceAtLeast(0)
        if (started > 0) return
        val app = act.applicationContext
        if (!TvrAdultTools.lockOnLeave(app) || !TvrParental.adultEnabled(app)) return
        val r = Runnable {
            pending = null
            if (started == 0) TvrParental.lockNow(app)
        }
        pending = r
        main.postDelayed(r, LOCK_DELAY_MS)
    }

    /** FLAG_SECURE را روشن یا خاموش می‌کند. */
    fun applySecure(act: Activity, on: Boolean) {
        val w = act.window
        if (on) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
