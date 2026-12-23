package com.example.persianfontkeyboard.assistant

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.*
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/** فرایند برنامه را تا پایان دانلود مدل زنده نگه می‌دارد و درصد پیشرفت را نشان می‌دهد. */
class ModelDownloadService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var id = ""
    private val tick = object : Runnable {
        override fun run() {
            val model = AiModel.ALL.firstOrNull { it.id == id }
            if (model == null || AiModel.downloading() != id) { stopSelf(); return }
            val percent = (AiModel.partBytes(this@ModelDownloadService, model) * 100 / model.bytes).toInt()
            getSystemService(NotificationManager::class.java).notify(ID, note(model.title, percent))
            handler.postDelayed(this, 1000)
        }
    }

    private fun note(title: String, percent: Int) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("دانلود $title")
        .setContentText("$percent٪").setProgress(100, percent, false).setOngoing(true).setOnlyAlertOnce(true).build()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        id = intent?.getStringExtra("id").orEmpty()
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "دانلود مدل", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(this, ID, note("مدل", 0),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0)
        handler.removeCallbacks(tick)
        handler.post(tick)
        return START_NOT_STICKY
    }

    override fun onDestroy() { handler.removeCallbacks(tick) }
    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val CHANNEL = "model_download"
        private const val ID = 7301
        fun start(c: Context, id: String) {
            runCatching { ContextCompat.startForegroundService(c, Intent(c, ModelDownloadService::class.java).putExtra("id", id)) }
        }
    }
}
