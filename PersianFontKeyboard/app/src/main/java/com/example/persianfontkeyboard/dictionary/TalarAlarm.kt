package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/** «پیام اضطراری» تالار آفلاین: زنگ و لرزش روی گوشی‌های گیرنده. */
object TalarAlarm {
    const val PREFIX = "🆘"
    private const val PREFS = "talar_alarm"
    private const val FRESH_MS = 10 * 60_000L
    private const val PER_SENDER_MS = 60_000L

    private val main = Handler(Looper.getMainLooper())
    private val seen = HashSet<String>()
    private val lastBySender = HashMap<String, Long>()
    private var tone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private val autoStop = Runnable { stop() }

    fun isEmergency(m: OfflineMsg): Boolean = m.text.startsWith(PREFIX)

    fun enabled(c: Context): Boolean = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", true)
    fun setEnabled(c: Context, on: Boolean) =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", on).apply()

    /** هم صفحهٔ تالار و هم سرویس پس‌زمینه صدا می‌زنند؛ برای هر پیام فقط یک‌بار زنگ می‌زند. روی نخ اصلی. */
    fun onMessage(c: Context, m: OfflineMsg) {
        if (!isEmergency(m) || !enabled(c) || m.senderId == OfflineTalarStore.deviceId()) return
        val now = System.currentTimeMillis()
        if (now - m.ts > FRESH_MS || !seen.add(m.id)) return
        if (now - (lastBySender[m.senderId] ?: 0L) < PER_SENDER_MS) return
        lastBySender[m.senderId] = now
        start(c.applicationContext)
    }

    private fun start(app: Context) {
        stop()
        try {
            tone = RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                play()
            }
        } catch (_: Exception) {
        }
        try {
            val v = app.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            vibrator = v
            val pattern = longArrayOf(0, 600, 300, 600, 300, 600)
            if (Build.VERSION.SDK_INT >= 26) v?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            else @Suppress("DEPRECATION") v?.vibrate(pattern, 0)
        } catch (_: Exception) {
        }
        main.postDelayed(autoStop, 12_000L)
    }

    fun stop() {
        main.removeCallbacks(autoStop)
        try { tone?.stop() } catch (_: Exception) { }
        try { vibrator?.cancel() } catch (_: Exception) { }
        tone = null
        vibrator = null
    }
}
