package com.example.persianfontkeyboard

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import java.lang.ref.WeakReference

/**
 * زنده نگه‌داشتن جلوهٔ پس‌زمینهٔ بوم طراحی آزاد.
 *
 * بوم فقط وقتی خودش را دوباره می‌کشد که چیزی تغییر کند؛ پس جلوه (باران، ستاره…) روی آن ثابت می‌ماند.
 * تا وقتی صفحهٔ طراحی آزاد دیده می‌شود و پس‌زمینهٔ بوم جلوه دارد، اینجا هر ~۸۰ میلی‌ثانیه بوم بازکشی می‌شود.
 * بدون جلوه هیچ بازکشی‌ای انجام نمی‌شود و باتری مصرف نمی‌شود.
 * از [KeyboardBackgroundManager] هنگام resume/pause صفحه‌ها صدا زده می‌شود.
 */
object FreeDesignBackgroundFxTicker {

    private const val FRAME_MS = 80L
    private const val IDLE_MS = 600L

    private val handler = Handler(Looper.getMainLooper())
    private var ref: WeakReference<Activity>? = null

    private val tick = object : Runnable {
        override fun run() {
            val act = ref?.get() ?: return
            if (act.isFinishing || act.isDestroyed) return
            val canvas = findCanvas(act.window.decorView)
            val animated = canvas != null && FreeDesignBackgroundFx.fxOf(canvas.bgPresetId) > 0
            if (animated) canvas?.invalidate()
            handler.postDelayed(this, if (animated) FRAME_MS else IDLE_MS)
        }
    }

    fun onResume(activity: Activity) {
        if (activity !is FreeDesignActivity) return
        ref = WeakReference(activity)
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    fun onPause(activity: Activity) {
        if (ref?.get() !== activity) return
        handler.removeCallbacks(tick)
        ref = null
    }

    private fun findCanvas(v: View): FreeDesignCanvasView? {
        if (v is FreeDesignCanvasView) return v
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) {
                findCanvas(v.getChildAt(i))?.let { return it }
            }
        }
        return null
    }
}
