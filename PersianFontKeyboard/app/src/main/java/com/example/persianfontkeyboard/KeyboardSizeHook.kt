package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import java.util.WeakHashMap

/**
 * اتصال «ابعاد کیبورد اپلیکیشن» به صفحهٔ اصلی بدون دست‌زدن به [MainActivity] یا layoutها.
 *
 * مثل بقیهٔ هوک‌های برنامه (PhysicalInputHook، OnboardingTour) یک‌بار از [StudioApp] نصب می‌شود و
 * هر وقت [MainActivity] شروع شود، [KeyboardSizeController] را به پنل کیبوردش وصل می‌کند. با چرخش صفحه،
 * Activity دوباره ساخته می‌شود و کنترلر روی layout عمودی یا افقی تازه وصل می‌شود.
 * گزینهٔ «فونت گوشی در ویرایشگر اصلی» ([MainEditorFont]) هم از همین‌جا وصل می‌شود.
 */
object KeyboardSizeHook {

    private val controllers = WeakHashMap<Activity, KeyboardSizeController>()

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {

            override fun onActivityStarted(activity: Activity) {
                if (activity !is MainActivity) return
                MainEditorFont.attach(activity)
                val existing = controllers[activity]
                if (existing != null) {
                    existing.refresh()
                    return
                }
                val panel = activity.findViewById<View>(R.id.keyboardPanel) as? LinearLayout ?: return
                val keyboard = activity.findViewById<CustomKeyboardView>(R.id.customKeyboard) ?: return
                val controller = KeyboardSizeController(activity, panel, keyboard)
                controller.attach()
                controllers[activity] = controller
            }

            override fun onActivityDestroyed(activity: Activity) {
                if (activity is MainActivity) MainEditorFont.detach(activity)
                // مقدار نقشه به Activity اشاره می‌کند؛ باید برداشته شود تا نشتی حافظه نشود
                controllers.remove(activity)?.detach()
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
    }
}
