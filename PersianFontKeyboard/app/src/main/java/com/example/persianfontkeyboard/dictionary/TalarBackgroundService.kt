package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.LocationManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.persianfontkeyboard.AppLang
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration

/**
 * اجرای «تالار عمومی» و «تالار عمومی آفلاین» در پس‌زمینه، تا وقتی برنامه کامل بسته نشده:
 *  • تالار آفلاین: موتور Nearby روشن می‌ماند و پیام‌ها حتی با بسته‌شدن صفحه یا خاموش‌شدن نمایشگر می‌رسند.
 *  • تالار آنلاین: یک شنوندهٔ سبک Firestore روی پیام‌های تازه.
 *  • پیام تازه ← اعلان به سبک تلگرام ([TalarNotifier])؛ طبق قاعدهٔ «صدادار / بی‌صدا» ([TalarNotifyPolicy]).
 *
 * «کامل بسته شدن» = دکمهٔ «خروج کامل» در اعلان این سرویس، یا پاک کردن برنامه از فهرست برنامه‌های اخیر
 * (onTaskRemoved)؛ در هر دو حالت همه‌چیز خاموش می‌شود. این سرویس خودش دوباره بالا نمی‌آید
 * (START_NOT_STICKY)؛ فقط وقتی کاربر یکی از دو تالار را باز کند شروع می‌شود.
 */
class TalarBackgroundService : Service() {

    companion object {
        @Volatile
        var running = false
            private set

        private const val ACTION_STOP = "com.example.persianfontkeyboard.talar.STOP_SERVICE"

        fun wantsOffline(c: Context): Boolean {
            OfflineTalarStore.init(c.applicationContext)
            return OfflineTalarStore.joined()
        }

        fun wantsOnline(c: Context): Boolean =
            AuthRepository.isSignedIn() && TalarNotifyPrefs.onlineActive(c.applicationContext)

        /**
         * از صفحه‌های تالار صدا زده می‌شود (صفحه جلوی چشم است، پس شروع سرویس پیش‌زمینه مجاز است).
         * اگر دیگر هیچ تالاری فعال نیست، سرویس خاموش می‌شود.
         */
        fun ensure(c: Context) {
            val app = c.applicationContext
            if (!wantsOffline(app) && !wantsOnline(app)) {
                if (running) app.stopService(Intent(app, TalarBackgroundService::class.java))
                return
            }
            try {
                ContextCompat.startForegroundService(app, Intent(app, TalarBackgroundService::class.java))
            } catch (_: Exception) {
                // سیستم شروع سرویس را اجازه نداد؛ تالارها فقط تا باز بودن صفحه کار می‌کنند
            }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var onlineReg: ListenerRegistration? = null
    private var authListener: FirebaseAuth.AuthStateListener? = null
    private var offlineAttached = false
    private var stopped = false

    /** شناسهٔ پیام ← شناسهٔ فرستنده (برای تشخیص «پاسخ به پیام من» در پیام‌های قدیمی بدون replyToSenderId). */
    private val known = HashMap<String, String>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        TalarNotifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            shutdown()
            return START_NOT_STICKY
        }
        stopped = false
        if (!promote()) {
            stopSelf()
            return START_NOT_STICKY
        }
        refresh()
        return START_NOT_STICKY
    }

    /** پاک شدن برنامه از فهرست اخیرها = بسته شدن کامل برنامه. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        shutdown()
        super.onTaskRemoved(rootIntent)
    }

    /** اندروید ۱۵: سرویس‌های dataSync سقف زمانی دارند؛ ایمن و بی‌صدا خاموش می‌شود. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        shutdown()
    }

    override fun onDestroy() {
        running = false
        detachOnline()
        detachOffline()
        authListener?.let { FirebaseAuth.getInstance().removeAuthStateListener(it) }
        authListener = null
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ------------------------------------------------------------------ پیش‌زمینه

    private fun hasNearbyRuntimePermission(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return listOf(
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN
        ).any { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun foregroundType(): Int {
        if (Build.VERSION.SDK_INT < 29) return 0
        return if (wantsOffline(this) && hasNearbyRuntimePermission()) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    }

    private fun promote(): Boolean =
        try {
            ServiceCompat.startForeground(this, TalarNotifier.ID_SERVICE, buildNotification(), foregroundType())
            true
        } catch (_: Exception) {
            false
        }

    private fun buildNotification(): Notification {
        TalarNotifier.ensureChannels(this)
        val halls = ArrayList<String>()
        if (wantsOnline(this)) halls += AppLang.t("تالار عمومی", "Public forum")
        if (wantsOffline(this)) halls += AppLang.t("تالار آفلاین", "Offline hall")
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(
            this, 7310,
            Intent(this, DictionaryHubActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            flags
        )
        val quit = PendingIntent.getService(
            this, 7311,
            Intent(this, TalarBackgroundService::class.java).setAction(ACTION_STOP),
            flags
        )
        return NotificationCompat.Builder(this, TalarNotifier.CHANNEL_SERVICE)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(AppLang.t("تالار در پس‌زمینه فعال است", "Halls are running in the background"))
            .setContentText(halls.joinToString(" · "))
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, AppLang.t("خروج کامل", "Quit"), quit)
            .build()
    }

    // ------------------------------------------------------------------ هماهنگ‌سازی با وضعیت تالارها

    private fun canStartOffline(): Boolean {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) != ConnectionResult.SUCCESS) return false
        val sdk = Build.VERSION.SDK_INT
        val perms = ArrayList<String>()
        if (sdk >= 31) {
            perms += Manifest.permission.BLUETOOTH_ADVERTISE
            perms += Manifest.permission.BLUETOOTH_CONNECT
            perms += Manifest.permission.BLUETOOTH_SCAN
        }
        if (sdk >= 33) perms += Manifest.permission.NEARBY_WIFI_DEVICES
        if (sdk <= 28) perms += Manifest.permission.ACCESS_COARSE_LOCATION
        if (sdk in 29..32) perms += Manifest.permission.ACCESS_FINE_LOCATION
        if (perms.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }) return false
        // موتور روشن است ولی بلوتوث را کاربر خاموش کرده (مکث): آن را نمی‌بندیم و بلوتوث را هم روشن نمی‌کنیم
        if (OfflineTalarEngine.isRunning()) return true
        val bt = (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled
        if (bt != true) return false
        if (sdk <= 30) {
            val lm = getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            if (lm != null && !LocationManagerCompat.isLocationEnabled(lm)) return false
        }
        return true
    }

    private fun refresh() {
        if (stopped) return
        val offline = wantsOffline(this) && canStartOffline()
        val online = wantsOnline(this)

        if (offline) {
            if (!offlineAttached) {
                OfflineTalarEngine.addListener(offlineListener)
                offlineAttached = true
            }
            if (!OfflineTalarEngine.isRunning()) OfflineTalarEngine.start(this)
        } else {
            detachOffline()
        }

        if (online) {
            attachAuthListener()
            attachOnline()
        } else {
            detachOnline()
        }

        if (!offline && !online) {
            shutdown()
            return
        }
        try {
            NotificationManagerCompat.from(this).notify(TalarNotifier.ID_SERVICE, buildNotification())
        } catch (_: SecurityException) {
        }
    }

    /** خاموش کردن همه‌چیز (خروج کامل، بسته‌شدن برنامه یا نبودنِ تالار فعال). */
    private fun shutdown() {
        if (stopped) return
        stopped = true
        detachOnline()
        detachOffline()
        authListener?.let { FirebaseAuth.getInstance().removeAuthStateListener(it) }
        authListener = null
        if (OfflineTalarEngine.isRunning()) OfflineTalarEngine.stop()
        TalarNotifier.clear(this, TalarHall.ONLINE)
        TalarNotifier.clear(this, TalarHall.OFFLINE)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    // ------------------------------------------------------------------ تالار آفلاین

    private val offlineListener = object : OfflineTalarEngine.Listener {
        override fun onMessage(msg: OfflineMsg) {
            onOfflineMessage(msg)
        }

        override fun onStatus(running: Boolean, error: String?) {
            if (error != null) {
                OfflineTalarStore.setJoined(false)
                main.post { refresh() }
            }
        }

        /** تایمر جستجو تمام شد (عضویت لغو شده): اگر تالار آنلاین هم نیست سرویس خاموش می‌شود. */
        override fun onSearchTimedOut() {
            main.post { refresh() }
        }
    }

    private fun detachOffline() {
        if (offlineAttached) {
            OfflineTalarEngine.removeListener(offlineListener)
            offlineAttached = false
        }
    }

    private fun onOfflineMessage(msg: OfflineMsg) {
        val now = System.currentTimeMillis()
        TalarAlarm.onMessage(this, msg)
        if (!TalarNotifyPolicy.isFresh(msg.ts, now)) return
        val myId = OfflineTalarStore.deviceId()
        val repliesToMe = msg.replyId.isNotEmpty() &&
            OfflineTalarStore.all().firstOrNull { it.id == msg.replyId }?.senderId == myId
        val muted = TalarNotifyPrefs.isMuted(this, TalarHall.OFFLINE)
        if (!TalarNotifyPolicy.shouldNotify(muted, msg.senderId == myId, TalarScreen.offlineVisible, repliesToMe)) return
        val name = msg.nick.ifBlank { AppLang.t("ناشناس", "Anonymous") + "-" + msg.senderId.takeLast(4) }
        val text = (if (TalarSecret.isSecret(msg.text)) TalarSecret.locked() else msg.text).ifEmpty { msg.att?.let { OfflineTalarProtocol.attachLabel(it, !com.example.persianfontkeyboard.AppLang.isEnglish) } ?: msg.word?.let { "📚 " + it.term }.orEmpty() }
        TalarNotifier.postIncoming(
            this, TalarHall.OFFLINE, msg.senderId, name, "",
            AvatarFactory.colorIndexFor(msg.senderId), text, msg.ts
        )
    }

    // ------------------------------------------------------------------ تالار آنلاین

    private fun attachAuthListener() {
        if (authListener != null) return
        val l = FirebaseAuth.AuthStateListener { main.post { refresh() } }
        authListener = l
        FirebaseAuth.getInstance().addAuthStateListener(l)
    }

    private fun attachOnline() {
        if (onlineReg != null || !AuthRepository.isSignedIn()) return
        onlineReg = ChatRepository.listenNew(
            onSnapshot = { all, added -> onOnlineMessages(all, added) },
            onError = { }
        )
    }

    private fun detachOnline() {
        onlineReg?.remove()
        onlineReg = null
    }

    private fun onOnlineMessages(all: List<ChatMessage>, added: List<ChatMessage>) {
        for (m in all) known[m.id] = m.senderId
        if (known.size > 400) known.keys.take(150).toList().forEach { known.remove(it) }
        val myUid = AuthRepository.currentUser()?.uid.orEmpty()
        val muted = TalarNotifyPrefs.isMuted(this, TalarHall.ONLINE)
        val now = System.currentTimeMillis()
        for (m in added.sortedBy { it.at }) {
            if (!TalarNotifyPolicy.isFresh(m.at, now)) continue
            val repliesToMe = TalarNotifyPolicy.onlineRepliesToMe(
                myUid, m.replyToSenderId, m.replyToId, known, m.isAi && m.askerId == myUid
            )
            if (!TalarNotifyPolicy.shouldNotify(muted, m.senderId == myUid && !m.isAi, TalarScreen.onlineVisible, repliesToMe)) continue
            TalarNotifier.postIncoming(
                this, TalarHall.ONLINE,
                if (m.isAi) "claude" else m.senderId,
                if (m.isAi) "Claude" else m.senderName,
                if (m.isAi) "🤖" else m.senderEmoji,
                if (m.isAi) 10 else if (m.senderColor >= 0) m.senderColor else AvatarFactory.colorIndexFor(m.senderId),
                m.text, m.at
            )
        }
    }
}
