package com.example.persianfontkeyboard.security

import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.ThemeManager

/**
 * صفحهٔ قفل کمکی؛ فقط برای صفحه‌هایی که FragmentActivity نیستند (مثل کتابخانهٔ PDF با Compose)
 * و نمی‌توانند پنجرهٔ اثر انگشت/چهره را مستقیم نشان بدهند. بعد از موفقیت خودش بسته می‌شود.
 */
class LockActivity : AppCompatActivity() {

    internal lateinit var lockView: LockView

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        if (AppLock.isEnabled(this) && AppLock.secureWindow(this)) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }
        lockView = LockView(this, AppLock.Actions(this))
        setContentView(lockView)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { finish() }
        })
    }

    override fun onStart() {
        super.onStart()
        AppLock.autoStart(this)
    }

    override fun onDestroy() {
        if (::lockView.isInitialized) lockView.stop()
        super.onDestroy()
    }
}
