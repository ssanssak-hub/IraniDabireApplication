package com.example.persianfontkeyboard.onboarding

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.util.Log
import android.widget.Toast
import java.lang.ref.WeakReference
import com.example.persianfontkeyboard.AppLang

/**
 * موتور «تور آموزشی اولیه».
 *
 * با لمس هر آیتم منوی اصلی ([onMenuItem]) یا هر دکمهٔ دیگری که کلید دارد ([onKey])، اگر
 *  ۱) تور فعال باشد (کاربر روشن گذاشته و فایل تور دانلود شده باشد)،
 *  ۲) برای آن کلید پیامی در فایل تور (یا ویرایش کاربر) باشد،
 *  ۳) پیام «دیگر نشان نده» نشده باشد و از سقف دفعات نمایش نگذشته باشد،
 * کارت راهنما به مدت تنظیم‌شده (پیش‌فرض ۵ ثانیه) نشان داده می‌شود.
 *
 * اگر آیتم صفحهٔ تازه‌ای باز کند، کارت روی همان صفحهٔ تازه نشان داده می‌شود؛ اگر پنجره/گفتگو
 * باز کند، روی همان صفحه و بالای پنجره.
 */
object OnboardingTour {

    private const val TAG = "OnboardingTour"
    private const val SETTLE_MS = 450L
    private const val PENDING_TTL_MS = 4000L
    private const val NEW_SCREEN_DELAY_MS = 250L

    private class Pending(
        val key: String, val source: WeakReference<Activity>, val at: Long, val target: WeakReference<View>?
    )

    private val main = Handler(Looper.getMainLooper())
    private var pending: Pending? = null
    private var resumed: WeakReference<Activity>? = null
    private var current: TourCard? = null
    private var installed = false

    /** یک بار در Application.onCreate صدا زده می‌شود. */
    fun install(app: Application) {
        if (installed) return
        installed = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}

            override fun onActivityResumed(activity: Activity) {
                resumed = WeakReference(activity)
                val p = pending ?: return
                if (SystemClock.uptimeMillis() - p.at > PENDING_TTL_MS) {
                    pending = null
                    return
                }
                if (p.source.get() !== activity) {
                    // آیتم یک صفحهٔ تازه باز کرد: کارت را روی همان نشان بده
                    pending = null
                    main.postDelayed({ showFor(activity, p.key) }, NEW_SCREEN_DELAY_MS)
                }
            }

            override fun onActivityPaused(activity: Activity) {
                if (resumed?.get() === activity) resumed = null
                val c = current
                if (c != null && c.activity === activity) c.dismiss(false)
            }

            override fun onActivityDestroyed(activity: Activity) {
                val c = current
                if (c != null && c.activity === activity) c.dismiss(false)
            }
        })
    }

    // ------------------------------------------------------------ ورودی‌ها

    /** لمس آیتم منوی اصلی (نام منبع آیتم، مثل nav_text_settings، کلید پیام است). */
    fun onMenuItem(activity: Activity, itemId: Int) {
        val name = try {
            activity.resources.getResourceEntryName(itemId)
        } catch (_: Exception) {
            return
        }
        onKey(activity, name)
    }

    /** لمس هر دکمه‌ای که پیام تور دارد؛ [key] همان «item» فایل تور است. */
    fun onKey(activity: Activity, key: String, target: View? = null) {
        try {
            if (!isEligible(activity, key)) return
            val p = Pending(key, WeakReference(activity), SystemClock.uptimeMillis(), target?.let { WeakReference(it) })
            pending = p
            main.postDelayed({ flush(p) }, SETTLE_MS)
        } catch (e: Exception) {
            Log.w(TAG, "onKey failed: ${e.message}")
        }
    }

    /** پیش‌نمایش یک پیام با تنظیمات فعلی؛ به شمارنده و «دیگر نشان نده» کاری ندارد. */
    fun preview(activity: Activity, entry: TourEntry) {
        display(activity, entry, preview = true)
    }

    fun dismissCurrent() {
        current?.dismiss(false)
    }

    // ------------------------------------------------------------ منطق نمایش

    private fun isEligible(activity: Activity, key: String): Boolean {
        if (!OnboardingSettings.isActive(activity)) return false
        if (OnboardingSettings.isKeyDisabled(activity, key)) return false
        if (OnboardingStore.effectiveEntry(activity, key) == null) return false
        val max = OnboardingSettings.maxShows(activity)
        return max == 0 || OnboardingSettings.shownCount(activity, key) < max
    }

    private fun flush(p: Pending) {
        if (pending !== p) return
        val a = p.source.get()
        if (a == null || a.isFinishing || a.isDestroyed) {
            pending = null
            return
        }
        // اگر صفحهٔ مبدأ دیگر جلو نیست، منتظر صفحهٔ تازه می‌مانیم (onActivityResumed)
        if (resumed?.get() !== a) return
        pending = null
        showFor(a, p.key, p.target?.get())
    }

    private fun showFor(activity: Activity, key: String, target: View? = null) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (!isEligible(activity, key)) return
        val entry = OnboardingStore.effectiveEntry(activity, key) ?: return
        display(activity, entry, preview = false, target = target)
    }

    private fun isInLowerHalf(v: View): Boolean {
        val at = IntArray(2).also { v.getLocationInWindow(it) }
        return at[1] + v.height / 2 > v.rootView.height / 2
    }

    private fun display(activity: Activity, entry: TourEntry, preview: Boolean, target: View? = null) {
        if (activity.isFinishing || activity.isDestroyed) return
        // کارت نباید روی صفحهٔ قفل برنامه بیاید (و نمایشش هم شمرده نشود)
        if (com.example.persianfontkeyboard.security.AppLock.isLocked(activity)) return
        current?.dismiss(false)

        val max = OnboardingSettings.maxShows(activity)
        val shown = OnboardingSettings.shownCount(activity, entry.key)
        val counter = when {
            preview -> AppLang.t("پیش‌نمایش", "Preview")
            max == 0 -> AppLang.t("نمایش ", "Shown ") + OnboardingUi.fa(shown + 1)
            else -> AppLang.t("نمایش ", "Shown ") + OnboardingUi.fa(shown + 1) + AppLang.t(" از ", " of ") + OnboardingUi.fa(max)
        }

        var self: TourCard? = null
        val card = TourCard(
            activity = activity,
            entry = entry,
            durationMs = OnboardingSettings.durationSec(activity) * 1000L,
            showProgress = OnboardingSettings.showProgress(activity),
            // اگر دکمه‌ای نشان داده می‌شود، کارت در نیمهٔ دیگر صفحه می‌آید تا رویش را نپوشاند
            atTop = target?.takeIf { it.isShown }?.let { isInLowerHalf(it) }
                ?: (OnboardingSettings.position(activity) == OnboardingSettings.POS_TOP),
            target = target,
            counterText = counter,
            fancy = OnboardingSettings.fancy(activity),
            style = OnboardingTextStyle.load(activity),
            onNever = if (preview) {
                null
            } else {
                {
                    OnboardingSettings.setKeyDisabled(activity, entry.key, true)
                    Toast.makeText(
                        activity,
                        AppLang.t("این پیام دیگر نشان داده نمی‌شود؛ از «ویرایش تور اولیه» می‌توانید دوباره روشنش کنید.", "This message won't be shown anymore; you can turn it back on from “Edit the intro tour”."),
                        Toast.LENGTH_LONG
                    ).show()
                }
            },
            onClosed = { if (current === self) current = null }
        )
        self = card
        if (card.show()) {
            current = card
            if (!preview) OnboardingSettings.incShown(activity, entry.key)
        }
    }
}
