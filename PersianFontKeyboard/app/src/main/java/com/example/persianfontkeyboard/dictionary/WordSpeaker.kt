package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * پخش تلفظ یک واژه از جاهایی که Activity ندارند (دکمهٔ بلندگو روی ویجت‌های صفحهٔ خانه).
 * یک AudioHelper مشترک با Context برنامه نگه می‌دارد تا پخش با بسته‌شدن گیرندهٔ پخش قطع نشود.
 */
object WordSpeaker {
    private val main = Handler(Looper.getMainLooper())
    private var helper: AudioHelper? = null
    private var pending: (() -> Unit)? = null

    /**
     * واژه را پخش می‌کند و بعد از پایان (یا بعد از ۲۰ ثانیه) یک‌بار onFinished را صدا می‌زند
     * (برای تمام‌کردن goAsync گیرندهٔ ویجت).
     */
    fun speakThen(ctx: Context, w: WordEntity, onFinished: () -> Unit) {
        val once = AtomicBoolean(false)
        val finish = { if (once.compareAndSet(false, true)) onFinished() }
        main.post {
            val h = helper ?: AudioHelper(ctx.applicationContext).also { helper = it }
            // پخش تازه قبلی را قطع می‌کند و پایانش دیگر خبر داده نمی‌شود؛ همین‌جا تمامش کن
            pending?.invoke()
            pending = { finish() }
            main.postDelayed({ finish() }, 20_000)
            h.playWord(w, onError = { }, slow = false, onDone = { finish() })
        }
    }
}
