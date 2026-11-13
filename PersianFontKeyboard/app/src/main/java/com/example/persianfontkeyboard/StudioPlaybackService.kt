package com.example.persianfontkeyboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

/**
 * اعلان پخش و سرویس پیش‌زمینه تا آهنگ بعد از بستن صفحهٔ تنظیم آهنگ
 * (و در صورت انتخاب کاربر، بعد از بستن خود برنامه) قطع نشود.
 * خودِ پخش‌کننده در [StudioPlayback] است.
 */
class StudioPlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        StudioPlayback.refresher = { refresh() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        StudioPlayback.noteServiceAlive()
        createChannel()
        // قبل از هر کار دیگری، وگرنه سیستم سرویس را می‌کشد
        goForeground()
        when (intent?.action) {
            ACTION_TOGGLE -> StudioPlayback.toggle()
            ACTION_NEXT -> StudioPlayback.step(1)
            ACTION_PREV -> StudioPlayback.step(-1)
            ACTION_STOP -> StudioPlayback.stopUser()
            else -> StudioPlayback.onServiceStarted()
        }
        return START_NOT_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        StudioPlayback.onTaskRemoved()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        StudioPlayback.refresher = null
        StudioPlayback.onServiceDestroyed()
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL_ID, AppLang.t("پخش آهنگ", "Song playback"), NotificationManager.IMPORTANCE_LOW)
            ch.setSound(null, null)
            ch.description = AppLang.t("کنترل آهنگی که از تنظیم آهنگ پخش شده است", "Control of the song played from the audio studio")
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun goForeground() {
        val n = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, n)
            }
        } catch (_: Exception) {
            try { startForeground(NOTIFICATION_ID, n) } catch (_: Exception) {}
        }
    }

    private fun refresh() {
        if (!StudioPlayback.serviceAlive) return
        try { goForeground() } catch (_: Exception) {}
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, AudioStudioActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val playing = StudioPlayback.isPlaying()
        val title = StudioPlayback.currentTitle() ?: AppLang.t("تنظیم آهنگ", "Audio studio")
        val b = (if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID) else Notification.Builder(this))
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(StudioPlayback.policyTitle() + if (playing) "" else AppLang.t("  ·  مکث", "  ·  paused"))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open)

        // ✅ جدید: نمایش نوار پیشرفت پخش روی اعلان
        val dur = StudioPlayback.durationMs()
        val pos = StudioPlayback.positionMs()
        if (dur > 0L) {
            b.setProgress(1000, ((pos * 1000L) / dur).toInt().coerceIn(0, 1000), false)
        }

        val token = StudioPlayback.sessionToken()
        if (token != null) {
            b.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(token)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        b.addAction(action(android.R.drawable.ic_media_previous, AppLang.t("قبلی", "Previous"), ACTION_PREV, 1))
        b.addAction(
            if (playing) action(android.R.drawable.ic_media_pause, AppLang.t("مکث", "Pause"), ACTION_TOGGLE, 2)
            else action(android.R.drawable.ic_media_play, AppLang.t("پخش", "Play"), ACTION_TOGGLE, 2)
        )
        b.addAction(action(android.R.drawable.ic_media_next, AppLang.t("بعدی", "Next"), ACTION_NEXT, 3))
        b.addAction(action(android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("توقف", "Stop"), ACTION_STOP, 4))
        return b.build()
    }

    private fun action(icon: Int, text: String, act: String, req: Int): Notification.Action {
        val pi = PendingIntent.getService(
            this, req,
            Intent(this, StudioPlaybackService::class.java).setAction(act),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(icon, text, pi).build()
    }

    companion object {
        const val ACTION_TOGGLE = "com.example.persianfontkeyboard.STUDIO_TOGGLE"
        const val ACTION_NEXT = "com.example.persianfontkeyboard.STUDIO_NEXT"
        const val ACTION_PREV = "com.example.persianfontkeyboard.STUDIO_PREV"
        const val ACTION_STOP = "com.example.persianfontkeyboard.STUDIO_STOP"
        private const val CHANNEL_ID = "studio_playback"
        private const val NOTIFICATION_ID = 4311
    }
}
