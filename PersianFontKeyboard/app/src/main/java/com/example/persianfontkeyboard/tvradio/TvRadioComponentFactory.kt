package com.example.persianfontkeyboard.tvradio

import android.app.Activity
import android.app.AppComponentFactory
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import androidx.annotation.RequiresApi

/** اندروید ۹ به بالا: اجزایی که در Manifest هستند ولی کدشان در ماژول است از بارگذار ماژول ساخته می‌شوند. */
@RequiresApi(28)
class TvRadioComponentFactory : AppComponentFactory() {
    private fun module(name: String): Any? = try {
        TvRadioModule.loader?.loadClass(name)?.getDeclaredConstructor()?.newInstance()
    } catch (_: ClassNotFoundException) { null }

    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity = try {
        super.instantiateActivity(cl, className, intent)
    } catch (e: ClassNotFoundException) {
        module(className) as? Activity ?: TvRadioMissingActivity()
    }

    override fun instantiateService(cl: ClassLoader, className: String, intent: Intent?): Service = try {
        super.instantiateService(cl, className, intent)
    } catch (e: ClassNotFoundException) {
        module(className) as? Service ?: TvRadioMissingService()
    }

    override fun instantiateReceiver(cl: ClassLoader, className: String, intent: Intent?): BroadcastReceiver = try {
        super.instantiateReceiver(cl, className, intent)
    } catch (e: ClassNotFoundException) {
        module(className) as? BroadcastReceiver ?: TvRadioMissingReceiver()
    }
}

/** جایگزین‌های بی‌خطر وقتی کد ماژول در دسترس نیست. */
class TvRadioMissingActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, TvRadioManagerActivity::class.java))
        finish()
    }
}

class TvRadioMissingService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        stopSelf()
        return START_NOT_STICKY
    }
}

class TvRadioMissingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
