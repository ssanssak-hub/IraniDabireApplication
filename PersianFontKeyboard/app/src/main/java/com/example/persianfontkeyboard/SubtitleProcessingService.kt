package com.example.persianfontkeyboard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import com.arthenica.ffmpegkit.Statistics
import java.io.File

class SubtitleProcessingService : Service() {
    companion object {
        const val ACTION_START="com.example.persianfontkeyboard.SUBTITLE_START"
        const val ACTION_CANCEL="com.example.persianfontkeyboard.SUBTITLE_CANCEL"
        const val ACTION_PROGRESS="com.example.persianfontkeyboard.SUBTITLE_PROGRESS"
        const val ACTION_FINISHED="com.example.persianfontkeyboard.SUBTITLE_FINISHED"
        const val EXTRA_INPUT="input"; const val EXTRA_ASS="ass"; const val EXTRA_OUTPUT="output"; const val EXTRA_FILTER="filter"; const val EXTRA_DURATION="duration"
        private const val CHANNEL="subtitle_processing"
        private const val NOTIFICATION_ID=7311
        @Volatile var currentSessionId: Long? = null
    }
    override fun onCreate(){ super.onCreate(); createChannel() }
    override fun onStartCommand(intent: Intent?, flags:Int, startId:Int):Int {
        if(intent?.action==ACTION_CANCEL){ currentSessionId?.let{FFmpegKit.cancel(it)}; return START_NOT_STICKY }
        if(intent?.action==ACTION_START && currentSessionId==null){
            startForeground(NOTIFICATION_ID, notification(0,"در حال پردازش زیرنویس…"))
            process(intent)
        }
        return START_NOT_STICKY
    }
    private fun process(i:Intent){
        val input=i.getStringExtra(EXTRA_INPUT) ?: return stopSelf()
        val ass=i.getStringExtra(EXTRA_ASS) ?: return stopSelf()
        val output=i.getStringExtra(EXTRA_OUTPUT) ?: return stopSelf()
        val filter=i.getStringExtra(EXTRA_FILTER) ?: return stopSelf()
        val duration=i.getDoubleExtra(EXTRA_DURATION,0.0)
        val fontsDir=File(filesDir,"ffmpeg_fonts")
        FFmpegKitConfig.setFontDirectoryList(this,listOf(fontsDir.absolutePath,"/system/fonts"),emptyMap())
        val command="-y -i \"$input\" -vf \"$filter\" -c:v mpeg4 -q:v 3 -c:a copy \"$output\""
        val session=FFmpegKit.executeAsync(command,{s->
            val success=ReturnCode.isSuccess(s.returnCode); val cancelled=ReturnCode.isCancel(s.returnCode)
            sendBroadcast(Intent(ACTION_FINISHED).setPackage(packageName).putExtra("success",success).putExtra("cancelled",cancelled).putExtra("output",output))
            currentSessionId=null; stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        },{ },{st:Statistics->
            val percent=if(duration>0) ((st.time/1000.0/duration)*100).toInt().coerceIn(0,100) else 0
            sendBroadcast(Intent(ACTION_PROGRESS).setPackage(packageName).putExtra("percent",percent))
            getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID,notification(percent,"در حال پردازش زیرنویس… $percent٪"))
        })
        currentSessionId=session.sessionId
    }
    private fun notification(percent:Int,text:String):Notification{
        val cancel=PendingIntent.getService(this,99,Intent(this,javaClass).setAction(ACTION_CANCEL),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("استودیوی زیرنویس").setContentText(text).setProgress(100,percent,false).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"لغو پردازش",cancel).build()
    }
    private fun createChannel(){ if(Build.VERSION.SDK_INT>=26)getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL,"پردازش زیرنویس",NotificationManager.IMPORTANCE_LOW)) }
    override fun onBind(intent:Intent?):IBinder?=null
}
