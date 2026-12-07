package com.example.persianfontkeyboard

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.abs

/**
 * پیش‌شنیدن صدای قلم با نگه‌داشتن انگشت روی آن در نوار قلم‌ها (بدون انتخاب قلم).
 *
 *  - نگه‌داشتن ~۰٫۳۵ ثانیه: صدای قلم (شروع، اصلی، و با برداشتن انگشت صدای پایان) پخش می‌شود و قلم انتخاب نمی‌شود.
 *  - ادامهٔ نگه‌داشتن تا ~۱٫۵ ثانیه: پنجرهٔ تنظیم صدای همان قلم باز می‌شود.
 *  - قلمی که صدا ندارد مثل قبل با نگه‌داشتن ~نیم ثانیه پنجرهٔ صدا را باز می‌کند.
 *  - ضربهٔ کوتاه مثل همیشه قلم را انتخاب می‌کند؛ کشیدن نوار قلم‌ها هم بی‌اثر می‌ماند.
 */
object PenSoundPreview {

    private const val HOLD_MS = 350L
    private const val OPEN_MS = 1500L
    private const val OPEN_NO_SOUND_MS = 500L

    @SuppressLint("ClickableViewAccessibility")
    fun attach(a: AppCompatActivity, v: View, penId: () -> String, onOpenSettings: () -> Unit) {
        val h = Handler(Looper.getMainLooper())
        val slop = ViewConfiguration.get(a).scaledTouchSlop
        var started = false
        var opened = false
        var dx = 0f
        var dy = 0f

        val startTask = Runnable {
            val id = penId()
            if (PenSoundStore.isActive(a, id) && PenSoundStore.settings(a).enabled) {
                started = true
                v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                PenSoundPlayer.startPreview(a, id)
            }
        }
        val openTask = Runnable {
            opened = true
            if (started) { started = false; PenSoundPlayer.endPreview() }
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            onOpenSettings()
        }
        fun cancelAll() {
            h.removeCallbacks(startTask)
            h.removeCallbacks(openTask)
            if (started) { started = false; PenSoundPlayer.endPreview() }
        }

        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    started = false; opened = false
                    dx = e.x; dy = e.y
                    val has = PenSoundStore.isActive(a, penId())
                    if (has) {
                        h.postDelayed(startTask, HOLD_MS)
                        h.postDelayed(openTask, OPEN_MS)
                    } else {
                        h.postDelayed(openTask, OPEN_NO_SOUND_MS)
                    }
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(e.x - dx) > slop || abs(e.y - dy) > slop) cancelAll()
                    false
                }
                MotionEvent.ACTION_UP -> {
                    val consume = started || opened
                    cancelAll()
                    if (consume) {
                        // انگشت برداشته شد ولی نباید قلم انتخاب شود
                        view.isPressed = false
                        opened = false
                        true
                    } else false
                }
                MotionEvent.ACTION_CANCEL -> { cancelAll(); false }
                else -> false
            }
        }
    }
}
