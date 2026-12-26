package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import java.lang.ref.WeakReference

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

    // نگه‌داری ضعیف از Activityهای زنده تا تغییر گزینه، صفحه‌های پشت‌سرهم
    // را هم همان لحظه هماهنگ کند؛ بدون جلوگیری از آزادشدن Activityها توسط GC.
    private val activities = mutableListOf<WeakReference<Activity>>()
    private val activitiesLock = Any()

    // Activityهایی که کاربر با دکمهٔ «تمام صفحه» (مثلاً در پخش شبکه‌های تلویزیونی و رادیویی) آن‌ها را افقی کرده است.
    // این حالت فقط جهت «افقی» را اجبار می‌کند؛ اما همچنان به همین تنظیم سراسری «چرخش خودکار» وصل است:
    //  - چرخش خودکار روشن: بین دو حالت افقی (راست/چپ) با حسگر می‌چرخد (SENSOR_LANDSCAPE)؛
    //  - چرخش خودکار خاموش: در همان افقی قفل می‌ماند (LANDSCAPE).
    private val fullscreenActivities = mutableListOf<WeakReference<Activity>>()

    private fun isFullscreen(activity: Activity): Boolean = synchronized(activitiesLock) {
        fullscreenActivities.removeAll { it.get() == null }
        fullscreenActivities.any { it.get() === activity }
    }

    /** آیا این Activity الان در حالت «تمام صفحهٔ افقی» است؟ */
    fun isFullscreenLandscape(activity: Activity): Boolean = isFullscreen(activity)

    /**
     * روشن/خاموش کردن «تمام صفحهٔ افقی» برای یک Activity. با خاموش‌کردن، جهت دوباره طبق
     * تنظیم سراسری «چرخش خودکار» (منوی اصلی برنامه) تعیین می‌شود.
     */
    fun setFullscreenLandscape(activity: Activity, on: Boolean) {
        synchronized(activitiesLock) {
            fullscreenActivities.removeAll { it.get() == null || it.get() === activity }
            if (on) fullscreenActivities.add(WeakReference(activity))
        }
        track(activity)
        apply(activity)
    }

    private fun track(activity: Activity) {
        synchronized(activitiesLock) {
            activities.removeAll { it.get() == null || it.get() === activity }
            activities.add(WeakReference(activity))
        }
    }

    private fun untrack(activity: Activity) {
        synchronized(activitiesLock) {
            activities.removeAll { it.get() == null || it.get() === activity }
            fullscreenActivities.removeAll { it.get() == null || it.get() === activity }
        }
    }

    private fun applyToAllActivities() {
        val live = synchronized(activitiesLock) {
            activities.mapNotNull { it.get() }.also {
                activities.removeAll { ref -> ref.get() == null }
            }
        }
        live.forEach { activity ->
            if (!activity.isFinishing && !activity.isDestroyed) apply(activity)
        }
    }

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
        track(activity)
        applyToAllActivities()
    }

    /**
     * جهتی که وقتی «همگام‌سازی چرخش» روشن است باید درخواست شود.
     *
     * قبلاً اینجا SCREEN_ORIENTATION_USER بود که روی بعضی گوشی‌ها/نسخه‌های اندروید
     * (به‌ویژه بعد از قفل‌شدن روی عمودی یا افقی و دوباره باز شدن قفل) صفحه را
     * با چرخش خودکار گوشی نمی‌چرخاند. حالا:
     *  - اگر «چرخش خودکار» گوشی روشن است، صریحاً از حسگر پیروی می‌کنیم (SENSOR)؛
     *  - اگر خاموش است، تصمیم را به خود سیستم می‌سپاریم (UNSPECIFIED) تا برنامه
     *    در همان جهتی که کاربر گوشی را قفل کرده بماند.
     * تغییر تنظیم گوشی (مثلاً از پنل تنظیمات سریع) با ContentObserver دیده می‌شود.
     */
    private fun followSystemOrientation(c: Context): Int =
        if (isSystemAutoRotateOn(c)) ActivityInfo.SCREEN_ORIENTATION_SENSOR
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED

    /**
     * انیمیشن چرخش نرم (محو شدن تدریجی) به‌جای «پرش» ناگهانی. صفحه‌هایی که با چرخش دوباره
     * ساخته می‌شوند بدون این تنظیم، لحظه‌ای فریز/چشمک‌زن دیده می‌شدند و چرخش خشک به نظر می‌رسید.
     */
    private fun enableSmoothRotation(activity: Activity) {
        val window = activity.window ?: return
        val lp = window.attributes ?: return
        if (lp.rotationAnimation != WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE) {
            lp.rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
            window.attributes = lp
        }
    }

    /** جهت درخواستی را برای این Activity طبق تنظیم فعلی می‌گذارد. */
    fun apply(activity: Activity) {
        enableSmoothRotation(activity)
        val target = if (isFullscreen(activity)) {
            if (isEnabled(activity) && isSystemAutoRotateOn(activity)) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else if (isEnabled(activity)) {
            followSystemOrientation(activity)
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
        // اگر کاربر «چرخش خودکار» گوشی را روشن/خاموش کرد، همهٔ صفحه‌ها همان لحظه هماهنگ شوند
        runCatching {
            app.contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION),
                false,
                object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        applyToAllActivities()
                    }
                }
            )
        }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
                track(activity)
                apply(activity)
            }

            override fun onActivityResumed(activity: Activity) {
                track(activity)
                apply(activity)
            }

            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = untrack(activity)
        })
    }
}
