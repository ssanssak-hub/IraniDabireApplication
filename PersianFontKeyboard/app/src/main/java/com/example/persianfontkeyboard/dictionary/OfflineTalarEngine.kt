package com.example.persianfontkeyboard.dictionary

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.persianfontkeyboard.AppLang
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.nearby.Nearby
import com.google.android.gms.nearby.connection.AdvertisingOptions
import com.google.android.gms.nearby.connection.ConnectionInfo
import com.google.android.gms.nearby.connection.ConnectionLifecycleCallback
import com.google.android.gms.nearby.connection.ConnectionResolution
import com.google.android.gms.nearby.connection.ConnectionsClient
import com.google.android.gms.nearby.connection.ConnectionsStatusCodes
import com.google.android.gms.nearby.connection.DiscoveredEndpointInfo
import com.google.android.gms.nearby.connection.DiscoveryOptions
import com.google.android.gms.nearby.connection.EndpointDiscoveryCallback
import com.google.android.gms.nearby.connection.Payload
import com.google.android.gms.nearby.connection.PayloadCallback
import com.google.android.gms.nearby.connection.PayloadTransferUpdate
import com.google.android.gms.nearby.connection.Strategy
import java.util.concurrent.CopyOnWriteArraySet

/**
 * موتور «تالار عمومی آفلاین» روی Nearby Connections (بلوتوث / BLE / وای‌فای دایرکت، بدون اینترنت).
 *
 *  • استراتژی P2P_CLUSTER: هر گوشی هم تبلیغ می‌کند و هم دنبال دیگران می‌گردد؛ همه با همه می‌توانند وصل شوند.
 *  • فقط یک طرف (شناسهٔ بزرگ‌تر) درخواست اتصال می‌دهد؛ طرف دیگر اگر تا چند ثانیه درخواستی نیامد، خودش می‌فرستد.
 *  • عبور پیام: هر پیام تازه به بقیهٔ همسایه‌ها هم فرستاده می‌شود (تا [OfflineTalarProtocol.MAX_HOPS] پرش)
 *    و شناسهٔ پیام جلوی چرخش دوباره‌اش را می‌گیرد.
 *  • همگام‌سازی: هنگام اتصال یک همسایهٔ تازه، پیام‌های اخیر ۲۴ ساعت گذشته برایش فرستاده می‌شود.
 *
 *  • بلوتوث/وای‌فای را هرگز به‌زور روشن نمی‌کنیم: اگر کاربر بلوتوث را خاموش کند، موتور «مکث» می‌کند
 *    (هیچ جستجو/تبلیغی صدا زده نمی‌شود، چون سرویس‌های گوگل ممکن است رادیو را خودشان روشن کنند) و فقط وقتی
 *    خودِ کاربر بلوتوث را روشن کرد ادامه می‌دهد. با خاموش‌شدن وای‌فای، تالار فقط با بلوتوث ادامه می‌دهد.
 *  • تایمر جستجو: اگر مدت تنظیم‌شده هیچ گوشی‌ای وصل نشد، تالار خودکار بسته می‌شود ([OfflineTalarStore.searchTimeoutMin]).
 *
 * همهٔ فراخوانی‌ها و بازخوردها روی نخ اصلی هستند. موتور تا زمانی که [stop] صدا زده نشود
 * (صفحهٔ تالار بسته شود) روشن می‌ماند و گردش پیام ادامه دارد.
 */
object OfflineTalarEngine {

    enum class PeerState { FOUND, CONNECTING, CONNECTED }

    data class Peer(
        val endpointId: String,
        val deviceId: String,
        val nick: String,
        val state: PeerState
    )

    enum class SendResult { OK, EMPTY, TOO_FAST, NOT_RUNNING }

    interface Listener {
        /** [error] = متن خطای قابل‌نمایش؛ در این حالت موتور خاموش شده است. */
        fun onStatus(running: Boolean, error: String?) {}
        fun onPeersChanged(peers: List<Peer>) {}
        fun onMessage(msg: OfflineMsg) {}
        fun onReaction(changed: List<OfflineReaction>) {}
        /** پیامِ خودم دست‌کم به یک گوشی رسید (تیک دوم). */
        fun onDelivered(messageId: String) {}
        /** مدت جستجو بدون هیچ اتصالی تمام شد؛ موتور خاموش و عضویت لغو شده است. */
        fun onSearchTimedOut() {}
    }

    /** بیشترین تعداد اتصال هم‌زمان (وای‌فای دایرکت با اتصال‌های زیاد ناپایدار می‌شود). */
    private const val MAX_LINKS = 6
    private const val FALLBACK_DELAY_MS = 8_000L
    private const val RETRY_COOLDOWN_MS = 15_000L
    private const val REDISCOVER_MS = 45_000L

    private lateinit var app: Context
    private var client: ConnectionsClient? = null
    private var running = false
    private var myId = ""
    private var myNick = ""

    /** بلوتوث خاموش شده و موتور منتظر روشن‌کردنِ دستی کاربر است. */
    private var paused = false
    private var wifiOn = true
    private var radioReceiverOn = false
    /** زمان پایان تایمر جستجو (elapsedRealtime)؛ ۰ = تایمر روشن نیست. */
    private var searchDeadline = 0L

    private val handler = Handler(Looper.getMainLooper())
    private val peers = LinkedHashMap<String, Peer>()
    private val lastAttempt = HashMap<String, Long>()
    private val pendingConnect = HashMap<String, Runnable>()
    private val perLink = HashMap<String, OfflineTalarProtocol.BurstLimiter>()
    private val listeners = CopyOnWriteArraySet<Listener>()
    private val seen = OfflineTalarProtocol.SeenCache()
    private val sendLimiter = OfflineTalarProtocol.RateLimiter(1_200L)
    private val reactLimiter = OfflineTalarProtocol.RateLimiter(300L)

    /** شناسهٔ بستهٔ Nearby ← شناسهٔ پیامِ خودم؛ وقتی ارسال بسته موفق شد، پیام «تحویل‌شده» (دو تیک) می‌شود. */
    private val outgoing = HashMap<Long, String>()

    fun addListener(l: Listener) { listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    fun isRunning(): Boolean = running
    fun peersSnapshot(): List<Peer> = peers.values.toList()
    fun connectedCount(): Int = peers.values.count { it.state == PeerState.CONNECTED }
    fun isPaused(): Boolean = running && paused
    fun isWifiOff(): Boolean = running && !wifiOn

    /** میلی‌ثانیهٔ باقی‌مانده تا بسته‌شدن خودکار؛ -۱ = تایمر روشن نیست. */
    fun searchRemainingMs(): Long =
        if (searchDeadline == 0L) -1L else (searchDeadline - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    /** بعد از تغییر مدت تایمر در تنظیمات صدا زده می‌شود. */
    fun refreshSearchTimer() {
        cancelSearchTimer()
        updateSearchTimer()
    }

    // ------------------------------------------------------------------ شروع و پایان

    fun start(context: Context) {
        if (running) return
        app = context.applicationContext
        OfflineTalarStore.init(app)
        myId = OfflineTalarStore.deviceId()
        myNick = OfflineTalarStore.nickname()
        running = true
        paused = false
        wifiOn = wifiEnabled()
        registerRadioReceiver()
        if (bluetoothOn()) {
            launchNearby()
        } else {
            // بلوتوث خاموش است: به‌زور روشنش نمی‌کنیم؛ با روشن‌شدنِ دستی ادامه می‌دهیم
            paused = true
        }
        notifyStatus(null)
        notifyPeers()
    }

    private fun launchNearby() {
        val c = Nearby.getConnectionsClient(app)
        client = c
        c.startAdvertising(
            OfflineTalarProtocol.buildEndpointName(myId, myNick),
            OfflineTalarProtocol.SERVICE_ID,
            lifecycle,
            advertisingOptions()
        ).addOnFailureListener { onStartFailure(it) }

        startDiscovery(c, fatal = true)
        handler.removeCallbacks(rediscoverTick)
        handler.postDelayed(rediscoverTick, REDISCOVER_MS)
    }

    private fun advertisingOptions(): AdvertisingOptions {
        val b = AdvertisingOptions.Builder().setStrategy(Strategy.P2P_CLUSTER)
        // وای‌فای خاموش است: تا جای ممکن نخواهیم سرویس گوگل برای «ارتقای پهنای‌باند» آن را روشن کند
        if (!wifiOn) disableWifiUpgrade(b)
        return b.build()
    }

    /**
     * بهترین تلاش: اگر این نسخهٔ کتابخانه گزینه‌ها را داشته باشد خاموش می‌شوند، وگرنه بی‌اثر است
     * (با reflection تا اگر نبودند، برنامه کامپایل‌نشدنی یا ناپایدار نشود).
     */
    private fun disableWifiUpgrade(builder: Any) {
        for (name in arrayOf("setAutoUpgradeBandwidth", "setDisruptiveUpgrade")) {
            try {
                builder.javaClass.getMethod(name, java.lang.Boolean.TYPE).invoke(builder, false)
            } catch (_: Throwable) {
            }
        }
    }

    /** [fatal] = false برای تازه‌سازی دوره‌ای: خطای گذرا تالار را خاموش نمی‌کند و دور بعد دوباره امتحان می‌شود. */
    private fun startDiscovery(c: ConnectionsClient, fatal: Boolean) {
        c.startDiscovery(
            OfflineTalarProtocol.SERVICE_ID,
            discovery,
            DiscoveryOptions.Builder().setStrategy(Strategy.P2P_CLUSTER).build()
        ).addOnFailureListener { if (fatal) onStartFailure(it) }
    }

    fun stop() {
        val wasRunning = running
        running = false
        paused = false
        searchDeadline = 0L
        handler.removeCallbacksAndMessages(null)
        unregisterRadioReceiver()
        teardownNearby()
        if (wasRunning) {
            notifyPeers()
            notifyStatus(null)
        }
    }

    /** همهٔ کارهای Nearby را می‌بندد و حالت اتصال‌ها را پاک می‌کند (برای stop و مکث). */
    private fun teardownNearby() {
        handler.removeCallbacks(rediscoverTick)
        handler.removeCallbacks(rediscoverSoon)
        handler.removeCallbacks(resumeTick)
        pendingConnect.values.forEach { handler.removeCallbacks(it) }
        pendingConnect.clear()
        client?.let {
            try {
                it.stopAdvertising()
                it.stopDiscovery()
                it.stopAllEndpoints()
            } catch (_: Exception) {
            }
        }
        client = null
        peers.clear()
        lastAttempt.clear()
        perLink.clear()
        outgoing.clear()
    }

    // ------------------------------------------------------------------ بلوتوث و وای‌فای (بدون روشن‌کردن اجباری)

    private fun bluetoothOn(): Boolean = try {
        (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled == true
    } catch (_: Exception) {
        true
    }

    private fun wifiEnabled(): Boolean = try {
        (app.getSystemService(Context.WIFI_SERVICE) as? WifiManager)?.isWifiEnabled ?: false
    } catch (_: Exception) {
        true
    }

    private val radioReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> when (
                    intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                ) {
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> onBluetoothOff()
                    BluetoothAdapter.STATE_ON -> onBluetoothOn()
                }
                WifiManager.WIFI_STATE_CHANGED_ACTION -> when (
                    intent.getIntExtra(WifiManager.EXTRA_WIFI_STATE, WifiManager.WIFI_STATE_UNKNOWN)
                ) {
                    WifiManager.WIFI_STATE_DISABLED -> onWifiChanged(false)
                    WifiManager.WIFI_STATE_ENABLED -> onWifiChanged(true)
                }
            }
        }
    }

    private fun registerRadioReceiver() {
        if (radioReceiverOn) return
        val f = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        }
        try {
            ContextCompat.registerReceiver(app, radioReceiver, f, ContextCompat.RECEIVER_NOT_EXPORTED)
            radioReceiverOn = true
        } catch (_: Exception) {
        }
    }

    private fun unregisterRadioReceiver() {
        if (!radioReceiverOn) return
        try {
            app.unregisterReceiver(radioReceiver)
        } catch (_: Exception) {
        }
        radioReceiverOn = false
    }

    /** کاربر بلوتوث را خاموش کرد: همه‌چیز را می‌بندیم و دیگر چیزی را صدا نمی‌زنیم تا رادیو دوباره روشن نشود. */
    private fun onBluetoothOff() {
        handler.removeCallbacks(resumeTick)
        if (!running || paused) return
        paused = true
        teardownNearby()
        notifyPeers()
        notifyStatus(null)
    }

    /** کاربر خودش بلوتوث را روشن کرد: کمی صبر می‌کنیم تا سیستم آماده شود، بعد ادامه می‌دهیم. */
    private fun onBluetoothOn() {
        if (!running || !paused) return
        handler.removeCallbacks(resumeTick)
        handler.postDelayed(resumeTick, 1_500L)
    }

    private val resumeTick = Runnable {
        if (running && paused && bluetoothOn()) {
            paused = false
            wifiOn = wifiEnabled()
            cancelSearchTimer()
            launchNearby()
            notifyStatus(null)
            notifyPeers()
        }
    }

    /** وای‌فای عوض شد: فقط تبلیغ با گزینه‌های تازه دوباره شروع می‌شود؛ اتصال‌های موجود دست نمی‌خورند. */
    private fun onWifiChanged(on: Boolean) {
        if (wifiOn == on) return
        wifiOn = on
        val c = client
        if (running && !paused && c != null) {
            try {
                c.stopAdvertising()
            } catch (_: Exception) {
            }
            handler.postDelayed({
                val cc = client
                if (running && !paused && cc != null && bluetoothOn()) {
                    cc.startAdvertising(
                        OfflineTalarProtocol.buildEndpointName(myId, myNick),
                        OfflineTalarProtocol.SERVICE_ID,
                        lifecycle,
                        advertisingOptions()
                    )
                }
            }, 700L)
        }
        notifyStatus(null)
    }

    // ------------------------------------------------------------------ تایمر جستجو

    private val searchTimeoutTick = Runnable {
        searchDeadline = 0L
        if (running && connectedCount() == 0) {
            OfflineTalarStore.setJoined(false)
            stop()
            try {
                TalarBackgroundService.ensure(app)
            } catch (_: Exception) {
            }
            listeners.forEach { it.onSearchTimedOut() }
        } else {
            updateSearchTimer()
        }
    }

    private fun cancelSearchTimer() {
        handler.removeCallbacks(searchTimeoutTick)
        searchDeadline = 0L
    }

    /** تا وقتی هیچ گوشی‌ای وصل نیست تایمر می‌شمارد؛ با اولین اتصال لغو و با قطع شدن همه از نو شروع می‌شود. */
    private fun updateSearchTimer() {
        val limitMs = OfflineTalarStore.searchTimeoutMin() * 60_000L
        val idle = running && connectedCount() == 0
        if (!idle || limitMs <= 0L) {
            if (searchDeadline != 0L) cancelSearchTimer()
            return
        }
        if (searchDeadline != 0L) return
        searchDeadline = SystemClock.elapsedRealtime() + limitMs
        handler.postDelayed(searchTimeoutTick, limitMs)
    }

    private fun onStartFailure(e: Exception) {
        val code = (e as? ApiException)?.statusCode
        // «از قبل روشن است» خطا نیست
        if (code == ConnectionsStatusCodes.STATUS_ALREADY_ADVERTISING ||
            code == ConnectionsStatusCodes.STATUS_ALREADY_DISCOVERING
        ) return
        if (!running) return
        val detail = (code?.let { "($it) " } ?: "") + (e.message ?: "")
        stop()
        notifyStatus(
            AppLang.t(
                "راه‌اندازی تالار آفلاین ناموفق بود. بلوتوث و وای‌فای را روشن و مجوزها را بررسی کنید. $detail",
                "Couldn't start the offline hall. Turn on Bluetooth and Wi-Fi and check the permissions. $detail"
            )
        )
    }

    // ------------------------------------------------------------------ پیدا کردن دستگاه‌ها

    private val discovery = object : EndpointDiscoveryCallback() {
        override fun onEndpointFound(endpointId: String, info: DiscoveredEndpointInfo) {
            if (!running) return
            val pn = OfflineTalarProtocol.parseEndpointName(info.endpointName) ?: return
            if (pn.id == myId || OfflineTalarStore.isBlocked(pn.id)) return
            val cur = peers[endpointId]
            if (cur == null || cur.state == PeerState.FOUND) {
                peers[endpointId] = Peer(endpointId, pn.id, pn.nick, PeerState.FOUND)
                notifyPeers()
                scheduleConnect(endpointId, null)
            }
        }

        override fun onEndpointLost(endpointId: String) {
            val cur = peers[endpointId] ?: return
            if (cur.state == PeerState.FOUND) {
                cancelConnect(endpointId)
                peers.remove(endpointId)
                notifyPeers()
            }
        }
    }

    private fun linkCount(): Int =
        peers.values.count { it.state != PeerState.FOUND }

    private fun hasLinkTo(deviceId: String, exceptEndpoint: String): Boolean =
        peers.values.any { it.deviceId == deviceId && it.endpointId != exceptEndpoint && it.state != PeerState.FOUND }

    private fun cancelConnect(endpointId: String) {
        pendingConnect.remove(endpointId)?.let { handler.removeCallbacks(it) }
    }

    /** [delayMs] = null: فوراً (با کمی تأخیر تصادفی) اگر نوبت من است، وگرنه بعد از [FALLBACK_DELAY_MS]. */
    private fun scheduleConnect(endpointId: String, delayMs: Long?) {
        cancelConnect(endpointId)
        val p = peers[endpointId] ?: return
        val delay = delayMs ?: if (OfflineTalarProtocol.shouldInitiate(myId, p.deviceId)) {
            (0L..800L).random()
        } else {
            FALLBACK_DELAY_MS
        }
        val r = Runnable {
            pendingConnect.remove(endpointId)
            tryConnect(endpointId)
        }
        pendingConnect[endpointId] = r
        handler.postDelayed(r, delay)
    }

    private fun tryConnect(endpointId: String) {
        val c = client ?: return
        val p = peers[endpointId] ?: return
        if (!running || paused || p.state != PeerState.FOUND) return
        // بلوتوث خاموش شده؟ درخواست اتصال ممکن است آن را دوباره روشن کند؛ پس نه
        if (!bluetoothOn()) return
        if (OfflineTalarStore.isBlocked(p.deviceId)) return
        if (hasLinkTo(p.deviceId, endpointId)) return
        if (linkCount() >= MAX_LINKS) {
            scheduleConnect(endpointId, RETRY_COOLDOWN_MS)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val last = lastAttempt[endpointId]
        if (last != null && now - last < RETRY_COOLDOWN_MS) {
            scheduleConnect(endpointId, RETRY_COOLDOWN_MS - (now - last))
            return
        }
        lastAttempt[endpointId] = now
        peers[endpointId] = p.copy(state = PeerState.CONNECTING)
        notifyPeers()
        c.requestConnection(
            OfflineTalarProtocol.buildEndpointName(myId, myNick),
            endpointId,
            lifecycle
        ).addOnFailureListener { e ->
            val code = (e as? ApiException)?.statusCode
            val cur = peers[endpointId] ?: return@addOnFailureListener
            if (code == ConnectionsStatusCodes.STATUS_ALREADY_CONNECTED_TO_ENDPOINT) return@addOnFailureListener
            if (code == ConnectionsStatusCodes.STATUS_ENDPOINT_UNKNOWN) {
                peers.remove(endpointId)
                notifyPeers()
                return@addOnFailureListener
            }
            if (cur.state == PeerState.CONNECTING) {
                peers[endpointId] = cur.copy(state = PeerState.FOUND)
                notifyPeers()
                scheduleConnect(endpointId, RETRY_COOLDOWN_MS)
            }
        }
    }

    /** فهرست «پیداشده‌ها» دوباره ساخته می‌شود تا دستگاه‌های جدا و دوباره‌آمده از قلم نیفتند. */
    private val rediscoverTick = object : Runnable {
        override fun run() {
            val c = client
            if (!running || c == null) return
            rediscover(c)
            handler.postDelayed(this, REDISCOVER_MS)
        }
    }

    private fun rediscover(c: ConnectionsClient) {
        if (paused || !bluetoothOn()) return
        val stale = peers.values.filter { it.state == PeerState.FOUND }.map { it.endpointId }
        stale.forEach { cancelConnect(it); peers.remove(it) }
        if (stale.isNotEmpty()) notifyPeers()
        c.stopDiscovery()
        startDiscovery(c, fatal = false)
    }

    private val rediscoverSoon = Runnable {
        val c = client
        if (running && c != null) rediscover(c)
    }

    // ------------------------------------------------------------------ چرخهٔ اتصال

    private val lifecycle = object : ConnectionLifecycleCallback() {
        override fun onConnectionInitiated(endpointId: String, info: ConnectionInfo) {
            val c = client ?: return
            val pn = OfflineTalarProtocol.parseEndpointName(info.endpointName)
            val existing = peers[endpointId]
            val tooMany = existing?.state != PeerState.CONNECTING && linkCount() >= MAX_LINKS
            if (!running || pn == null || pn.id == myId ||
                OfflineTalarStore.isBlocked(pn.id) ||
                hasLinkTo(pn.id, endpointId) || tooMany
            ) {
                c.rejectConnection(endpointId)
                if (existing != null && existing.state != PeerState.CONNECTED) {
                    peers[endpointId] = existing.copy(state = PeerState.FOUND)
                    notifyPeers()
                }
                return
            }
            cancelConnect(endpointId)
            peers[endpointId] = Peer(endpointId, pn.id, pn.nick, PeerState.CONNECTING)
            notifyPeers()
            c.acceptConnection(endpointId, payloads)
        }

        override fun onConnectionResult(endpointId: String, result: ConnectionResolution) {
            val p = peers[endpointId]
            if (result.status.isSuccess) {
                if (p == null) return
                peers[endpointId] = p.copy(state = PeerState.CONNECTED)
                notifyPeers()
                sendHistoryTo(endpointId)
            } else if (p != null) {
                peers[endpointId] = p.copy(state = PeerState.FOUND)
                notifyPeers()
                scheduleConnect(endpointId, RETRY_COOLDOWN_MS)
            }
        }

        override fun onDisconnected(endpointId: String) {
            perLink.remove(endpointId)
            if (peers.remove(endpointId) != null) notifyPeers()
            // بعد از قطع، همان دستگاه ممکن است هنوز در برد باشد؛ جستجو را کمی بعد تازه می‌کنیم
            handler.removeCallbacks(rediscoverSoon)
            if (!paused && bluetoothOn()) handler.postDelayed(rediscoverSoon, 3_000L)
        }
    }

    // ------------------------------------------------------------------ دریافت پیام

    private val payloads = object : PayloadCallback() {
        override fun onPayloadReceived(endpointId: String, payload: Payload) {
            if (payload.type != Payload.Type.BYTES) return
            val bytes = payload.asBytes() ?: return
            handleIncoming(endpointId, bytes)
        }

        override fun onPayloadTransferUpdate(endpointId: String, update: PayloadTransferUpdate) {
            if (update.status == PayloadTransferUpdate.Status.IN_PROGRESS) return
            val msgId = outgoing[update.payloadId] ?: return
            // یک مقصد کافی است؛ بستهٔ ناموفق یا لغوشده فقط از فهرست پیگیری حذف می‌شود (تیک اول می‌ماند)
            outgoing.remove(update.payloadId)
            if (update.status == PayloadTransferUpdate.Status.SUCCESS && OfflineTalarStore.markDelivered(msgId)) {
                listeners.forEach { it.onDelivered(msgId) }
            }
        }
    }

    private fun trackOwn(payloadId: Long, messageId: String) {
        if (outgoing.size > 300) outgoing.clear()
        outgoing[payloadId] = messageId
    }

    private fun handleIncoming(endpointId: String, bytes: ByteArray) {
        val link = peers[endpointId]
        if (link != null && OfflineTalarStore.isBlocked(link.deviceId)) return
        val now = System.currentTimeMillis()
        // هر همسایه حداکثر ۶۰ بسته در ۱۰ ثانیه (همگام‌سازی اولیه حدود ۳۵ بسته است)
        val limiter = perLink.getOrPut(endpointId) { OfflineTalarProtocol.BurstLimiter(60, 10_000L) }
        if (!limiter.tryAcquire(SystemClock.elapsedRealtime())) return

        when (val pk = OfflineTalarProtocol.decodePacket(bytes, now) ?: return) {
            is OfflinePacket.Message -> handleMessage(endpointId, pk.msg, now)
            is OfflinePacket.Reactions -> handleReactions(endpointId, pk, now)
        }
    }

    private fun handleMessage(endpointId: String, m: OfflineMsg, now: Long) {
        if (m.senderId == myId) return
        if (OfflineTalarStore.isBlocked(m.senderId)) return
        if (!OfflineTalarProtocol.isFresh(m.ts, now)) return
        if (!seen.add(m.id)) return
        if (!OfflineTalarStore.add(m)) return

        listeners.forEach { it.onMessage(m) }
        if (OfflineTalarProtocol.shouldRelay(m)) forward(m, endpointId)
    }

    private fun handleReactions(endpointId: String, pk: OfflinePacket.Reactions, now: Long) {
        val changed = pk.items.filter {
            !OfflineTalarStore.isBlocked(it.senderId) &&
                OfflineTalarProtocol.isFresh(it.ts, now) &&
                OfflineTalarStore.applyReaction(it)
        }
        if (changed.isEmpty()) return
        listeners.forEach { it.onReaction(changed) }
        if (pk.hop < OfflineTalarProtocol.MAX_HOPS) forwardReactions(changed, pk.hop + 1, endpointId)
    }

    private fun connectedTargets(except: String?, notDevice: String? = null): List<String> =
        peers.values
            .filter {
                it.state == PeerState.CONNECTED &&
                    it.endpointId != except &&
                    (notDevice == null || it.deviceId != notDevice)
            }
            .map { it.endpointId }

    private fun forwardReactions(items: List<OfflineReaction>, hop: Int, exceptEndpoint: String?) {
        val c = client ?: return
        val targets = connectedTargets(exceptEndpoint)
        if (targets.isEmpty()) return
        for (chunk in items.chunked(OfflineTalarProtocol.MAX_REACTIONS_PER_PACKET)) {
            c.sendPayload(targets, Payload.fromBytes(OfflineTalarProtocol.encodeReactions(chunk, hop)))
        }
    }

    /** [relay] = true: پیام از دست دیگری رسیده و یک پرش بیشتر می‌شود؛ false: پیام خودم است و با پرش ۰ می‌رود. */
    private fun forward(m: OfflineMsg, exceptEndpoint: String?, relay: Boolean = true) {
        val c = client ?: return
        val targets = connectedTargets(exceptEndpoint, notDevice = m.senderId)
        if (targets.isEmpty()) return
        val out = if (relay) OfflineTalarProtocol.relayCopy(m) else m
        val payload = Payload.fromBytes(OfflineTalarProtocol.encode(out))
        if (m.senderId == myId) trackOwn(payload.id, m.id)
        c.sendPayload(targets, payload)
    }

    private fun sendHistoryTo(endpointId: String) {
        val c = client ?: return
        val target = peers[endpointId] ?: return
        val batch = OfflineTalarProtocol.syncBatch(OfflineTalarStore.all(), System.currentTimeMillis())
        val sent = HashSet<String>()
        for (m in batch) {
            if (m.senderId == target.deviceId || OfflineTalarStore.isBlocked(m.senderId)) continue
            val payload = Payload.fromBytes(OfflineTalarProtocol.encode(OfflineTalarProtocol.relayCopy(m)))
            if (m.senderId == myId) trackOwn(payload.id, m.id)
            c.sendPayload(endpointId, payload)
            sent.add(m.id)
        }
        // واکنش‌های همین پیام‌ها (چند واکنش در هر بسته)
        val rx = OfflineTalarStore.reactionsFor(sent).filter { !OfflineTalarStore.isBlocked(it.senderId) }
        for (chunk in rx.chunked(OfflineTalarProtocol.MAX_REACTIONS_PER_PACKET)) {
            c.sendPayload(endpointId, Payload.fromBytes(OfflineTalarProtocol.encodeReactions(chunk, 1)))
        }
    }

    // ------------------------------------------------------------------ ارسال

    /**
     * @param reply     پیامی که به آن پاسخ داده می‌شود (اختیاری)
     * @param mentions  شناسهٔ دستگاه‌هایی که در متن نام برده شده‌اند
     * @param word      کارت واژه‌ای از فرهنگ (اختیاری؛ بدون متن هم می‌شود فرستاد)
     */
    fun send(
        text: String,
        reply: OfflineMsg? = null,
        mentions: List<String> = emptyList(),
        word: OfflineWord? = null
    ): SendResult {
        if (!running) return SendResult.NOT_RUNNING
        val now = System.currentTimeMillis()
        val m = OfflineTalarProtocol.newMessage(myId, myNick, text, now, reply, mentions, word)
            ?: return SendResult.EMPTY
        if (!sendLimiter.tryAcquire(SystemClock.elapsedRealtime())) return SendResult.TOO_FAST
        seen.add(m.id)
        OfflineTalarStore.add(m)
        listeners.forEach { it.onMessage(m) }
        forward(m, null, relay = false)
        return SendResult.OK
    }

    /** واکنش به یک پیام؛ [emoji] خالی = برداشتن واکنش خودم. */
    fun react(targetId: String, emoji: String): SendResult {
        if (!running) return SendResult.NOT_RUNNING
        if (emoji.isNotEmpty() && emoji !in OfflineTalarProtocol.REACTIONS) return SendResult.EMPTY
        if (!reactLimiter.tryAcquire(SystemClock.elapsedRealtime())) return SendResult.TOO_FAST
        // زمان هر واکنش باید از واکنش قبلیِ خودم بیشتر باشد تا «آخرین» درست انتخاب شود
        val prev = OfflineTalarStore.reactionOf(targetId, myId)?.ts ?: 0L
        val ts = maxOf(System.currentTimeMillis(), prev + 1)
        val r = OfflineReaction(targetId, myId, emoji, ts)
        if (!OfflineTalarStore.applyReaction(r)) return SendResult.EMPTY
        listeners.forEach { it.onReaction(listOf(r)) }
        forwardReactions(listOf(r), 0, null)
        return SendResult.OK
    }

    /** قطع و حذف از فهرست یک همسایه (مثلاً بعد از مسدود کردن). */
    fun disconnect(deviceId: String) {
        val c = client ?: return
        val victims = peers.values.filter { it.deviceId == deviceId }.map { it.endpointId }
        for (id in victims) {
            cancelConnect(id)
            c.disconnectFromEndpoint(id)
            peers.remove(id)
        }
        if (victims.isNotEmpty()) notifyPeers()
    }

    // ------------------------------------------------------------------ اطلاع‌رسانی

    private fun notifyPeers() {
        updateSearchTimer()
        val snap = peersSnapshot()
        listeners.forEach { it.onPeersChanged(snap) }
    }

    private fun notifyStatus(error: String?) {
        listeners.forEach { it.onStatus(running, error) }
    }
}
