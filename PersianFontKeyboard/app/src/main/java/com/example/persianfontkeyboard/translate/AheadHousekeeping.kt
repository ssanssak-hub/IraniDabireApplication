package com.example.persianfontkeyboard.translate

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import java.io.File

/** زمان‌بندی ذخیرهٔ بخشی کش: هر [everyMediaSec] ثانیه از فیلم یا هر [everyWallMs] میلی‌ثانیه، اگر چیز تازه‌ای هست. */
class PartialCachePlan(
    private val everyMediaSec: Double = 120.0,
    private val everyWallMs: Long = 90_000L
) {
    private var lastMedia = 0.0
    private var lastWall = 0L

    fun due(processedUntilSec: Double, nowMs: Long, dirty: Boolean): Boolean {
        if (!dirty) return false
        if (lastWall == 0L) lastWall = nowMs
        return processedUntilSec - lastMedia >= everyMediaSec || nowMs - lastWall >= everyWallMs
    }

    fun markSaved(processedUntilSec: Double, nowMs: Long) {
        lastMedia = processedUntilSec
        lastWall = nowMs
    }

    fun reset() {
        lastMedia = 0.0
        lastWall = 0L
    }
}

/** سقف حجم پوشهٔ کش؛ قدیمی‌ترین فایل‌ها اول پاک می‌شوند. */
object CacheJanitor {
    fun prune(dir: File, maxBytes: Long, keep: Set<String> = emptySet()): Int {
        val files = dir.listFiles()?.filter { it.isFile } ?: return 0
        var total = files.sumOf { it.length() }
        var removed = 0
        for (f in files.sortedBy { it.lastModified() }) {
            if (total <= maxBytes) break
            if (f.name in keep) continue
            val len = f.length()
            if (f.delete()) {
                total -= len
                removed++
            }
        }
        return removed
    }
}

/** شرط‌های اجرای پردازش پس‌زمینه: فقط Wi‑Fi (شبکهٔ نامحدود) و باتری. نیازمند ACCESS_NETWORK_STATE. */
object AheadPowerPolicy {
    fun onUnmeteredNetwork(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) ?: false
    } catch (_: Throwable) {
        true
    }

    fun batteryLow(ctx: Context, thresholdPercent: Int = 15): Boolean = try {
        val i: Intent? = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (i == null) {
            false
        } else {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
            !charging && level >= 0 && scale > 0 && level * 100 / scale <= thresholdPercent
        }
    } catch (_: Throwable) {
        false
    }

    fun allowed(ctx: Context, wifiOnly: Boolean, pauseOnLowBattery: Boolean): Boolean {
        if (wifiOnly && !onUnmeteredNetwork(ctx)) return false
        if (pauseOnLowBattery && batteryLow(ctx)) return false
        return true
    }
}
