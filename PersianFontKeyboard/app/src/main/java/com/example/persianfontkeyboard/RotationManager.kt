package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Bundle
import android.provider.Settings

/**
 * «همگام‌سازی چرخش» — تنظیم سراسری چرخش صفحه برای همهٔ صفحه‌های برنامه.
 *
 * - روشن (پیش‌فرض): همهٔ صفحه‌ها با چرخش خودکار گوشی می‌چرخند و چون این تنظیم
 *   برای تک‌تک Activityها (حتی صفحه‌هایی که پشت صفحهٔ فعلی مانده‌اند) اعمال می‌شود،
 *   همه همیشه هم‌جهت و هماهنگ‌اند.
 * - خاموش: برنامه در همان جهتی که کاربر خاموش کرده قفل می‌شود (عمودی یا افقی)
 *   و با چرخش گوشی نمی‌چرخد.
 *
 * ThemeManager.apply برای هر Activity این شیء را صدا می‌زند، پس صفحهٔ تازه‌ساخته‌شده
 * هم از همان ابتدا هماهنگ است.
 */
object RotationManager {

    private const val PREFS = "app_prefs"
    private const val KEY_ENABLED = "rotation_sync_enabled"
    private const val KEY_LOCKED_ORIENTATION = "rotation_sync_locked_orientation"

    @Volatile
    private var lifecycleRegistered = false

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(c: Context): Boolean = prefs(c).getBoolean(KEY_ENABLED, true)

    /** آیا «چرخش خودکار» خود گوشی روشن است؟ */
    fun isSystemAutoRotateOn(c: Context): Boolean =
        runCatching {
            Settings.System.getInt(c.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1) == 1
        }.getOrDefault(true)

    /**
     * روشن/خاموش کردن همگام‌سازی چرخش و اعمال فوری روی صفحهٔ فعلی.
     * هنگام خاموش‌کردن، جهت فعلی صفحه به‌عنوان جهت قفل ذخیره می‌شود.
     */
    fun setEnabled(activity: Activity, enabled: Boolean) {
        val editor = prefs(activity).edit().putBoolean(KEY_ENABLED, enabled)
        if (!enabled) {
            val landscape =
                activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            editor.putInt(
                KEY_LOCKED_ORIENTATION,
                if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            )
        }
        editor.apply()
        apply(activity)
    }

    /** جهت درخواستی را برای این Activity طبق تنظیم فعلی می‌گذارد. */
    fun apply(activity: Activity) {
        val target = if (isEnabled(activity)) {
            // از تنظیم چرخش خودکار گوشی پیروی می‌کند
            ActivityInfo.SCREEN_ORIENTATION_USER
        } else {
            prefs(activity).getInt(
                KEY_LOCKED_ORIENTATION,
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            )
        }
        if (activity.requestedOrientation != target) {
            activity.requestedOrientation = target
        }
    }

    /**
     * ثبت یک‌بارهٔ callback چرخهٔ حیات: هر Activity هنگام ساخته‌شدن و بازگشت به
     * جلو (مثلاً بعد از تغییر تنظیم در صفحهٔ دیگر) با تنظیم فعلی هماهنگ می‌شود.
     */
    fun ensureLifecycle(context: Context) {
        if (lifecycleRegistered) return
        val app = context.applicationContext as? Application ?: return
        lifecycleRegistered = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                apply(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                apply(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }
}
