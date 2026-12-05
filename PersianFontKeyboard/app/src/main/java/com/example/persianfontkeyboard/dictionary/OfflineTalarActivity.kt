package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TehranTime
import com.example.persianfontkeyboard.showStyled
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * «تالار عمومی آفلاین» در فرهنگ واژگان: چت گروهی بدون اینترنت با گوشی‌های اطراف
 * (بلوتوث / BLE / وای‌فای دایرکت از راه Nearby Connections). پیام‌ها از گوشی‌های میانی هم عبور می‌کنند.
 */
class OfflineTalarActivity : BaseDictActivity(), OfflineTalarEngine.Listener {

    // موتور تبدیل صدا به متن؛ باید هنگام ساخت صفحه ساخته شود تا درخواست اجازهٔ میکروفون ثبت شود
    private val speechInput = SttDialog(this)

    override fun screenTitle(): String = AppLang.t("تالار عمومی آفلاین", "Offline public hall")

    private lateinit var joinSwitch: SwitchCompat
    private lateinit var statusLabel: TextView
    private lateinit var rv: RecyclerView
    private lateinit var lm: LinearLayoutManager
    private lateinit var adapter: MsgAdapter
    private lateinit var emptyLabel: TextView
    private lateinit var box: EditText
    private lateinit var sendBtn: Button
    private lateinit var replyBar: LinearLayout
    private lateinit var replyLabel: TextView
    private lateinit var wordBar: LinearLayout
    private lateinit var wordLabel: TextView

    private var items: List<OfflineMsg> = emptyList()
    private var suppressSwitch = false

    private var myId = ""
    private var myNick = ""

    /** پیامی که در حال پاسخ دادن به آن هستم، و کارت واژه‌ای که به پیام بعدی وصل است. */
    private var replyTo: OfflineMsg? = null
    private var pendingWord: OfflineWord? = null

    /** نشانهٔ منشن (@نام) ← شناسهٔ دستگاه، برای منشن‌هایی که از فهرست انتخاب شده‌اند. */
    private val pendingMentions = LinkedHashMap<String, String>()

    private var reloadScheduled = false

    /** گروه کوچک دکمه + کنش، برای منوها. */
    private class Act(val label: String, val run: () -> Unit)

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            if (res.isNotEmpty() && res.values.all { it }) startHall() else onPermissionDenied()
        }

    // ------------------------------------------------------------------ ساخت صفحه

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfflineTalarStore.init(this)
        myId = OfflineTalarStore.deviceId()
        myNick = OfflineTalarStore.nickname()

        addBarAction(AppLang.t("👥 اطراف", "👥 Nearby")) { showPeers() }
        addBarAction("🔔") { TalarNotifier.showMuteDialog(this, TalarHall.OFFLINE) }
        addBarAction(AppLang.t("🔖 ذخیره‌شده‌ها", "🔖 Saved")) { showSaved() }
        addBarAction(AppLang.t("⚙ تنظیمات", "⚙ Settings")) { showSettings() }

        // ─── کارت وضعیت ───
        val head = card()
        joinSwitch = SwitchCompat(this).apply {
            text = AppLang.t("پیوستن به تالار (بلوتوث و وای‌فای دایرکت)", "Join the hall (Bluetooth & Wi-Fi Direct)")
            textSize = 13f
            setTextColor(textColor())
            setOnCheckedChangeListener { _, on ->
                if (!suppressSwitch) {
                    if (on) tryJoin() else leave()
                }
            }
        }
        head.addView(joinSwitch)
        statusLabel = label("", 11.5f, secondary = true)
        head.addView(statusLabel, lp(4))
        // فونت پیام‌ها: پیش‌فرض فونت برنامه؛ با این گزینه فونت سیستم گوشی (همان تنظیم تالار گفتگو و دیگر صفحه‌های فرهنگ)
        head.addView(DictFontPrefs.checkBox(this) { applyFonts() }, lp(2))
        root.addView(head, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(10), dp(8), dp(10), 0) })

        // ─── فهرست پیام‌ها ───
        val frame = FrameLayout(this)
        lm = LinearLayoutManager(this).apply { stackFromEnd = true }
        adapter = MsgAdapter()
        rv = RecyclerView(this).apply {
            layoutManager = lm
            adapter = this@OfflineTalarActivity.adapter
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
            itemAnimator = null
        }
        frame.addView(rv, FrameLayout.LayoutParams(-1, -1))
        emptyLabel = label(
            AppLang.t(
                "📡 هنوز پیامی نیست.\n\nبه تالار بپیوندید؛ هر کس در اطراف شما (حدود ۱۰ تا ۱۰۰ متر) همین برنامه را باز کرده و پیوسته باشد، پیام‌های شما را می‌بیند و پیام‌ها از گوشی او هم به دیگران می‌رسند. اینترنت لازم نیست.",
                "📡 No messages yet.\n\nJoin the hall; anyone nearby (about 10 to 100 m) who has this app open and joined will see your messages, and their phone passes them on to others. No internet needed."
            ),
            13f, secondary = true, center = true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(20), dp(28), dp(20))
        }
        frame.addView(emptyLabel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // ─── کادر نوشتن ───
        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(6), dp(10), dp(8))
        }

        // نوار پاسخ و نوار کارت واژه (فقط وقتی چیزی وصل است دیده می‌شوند)
        replyBar = attachBar { clearReply() }
        replyLabel = replyBar.getChildAt(0) as TextView
        wordBar = attachBar { clearWord() }
        wordLabel = wordBar.getChildAt(0) as TextView
        composer.addView(replyBar, lp(0))
        composer.addView(wordBar, lp(4))

        val tools = flowRow()
        tools.addView(smallAction("@ " + AppLang.t("نام‌بردن", "Mention")) { showMentionPicker(-1) })
        tools.addView(smallAction("📚 " + AppLang.t("واژه از فرهنگ", "Dictionary word")) { showWordPicker() })
        composer.addView(tools, lp(0))

        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        box = input(AppLang.t("پیام برای همهٔ اطراف…", "Message to everyone nearby…"), 2).apply {
            maxLines = 4
            filters = arrayOf(InputFilter.LengthFilter(OfflineTalarProtocol.MAX_TEXT))
            // تایپ «@» در ابتدای واژه، فهرست افراد را باز می‌کند
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    if (s != null && count == 1 && before == 0 && start < s.length && s[start] == '@' &&
                        (start == 0 || s[start - 1].isWhitespace())
                    ) {
                        post { showMentionPicker(start) }
                    }
                }
                override fun afterTextChanged(e: Editable?) {}
            })
        }
        sendBtn = button(AppLang.t("ارسال", "Send")) { onSend() }
        inputRow.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // موتور تبدیل صدا به متن و موتور گفتار (همان آیکون‌های بالای ویرایشگر اصلی)
        inputRow.addView(VoiceInputButtons.micButton(this, speechInput, box, 36))
        inputRow.addView(VoiceInputButtons.speakButton(this, box, 36))
        inputRow.addView(com.example.persianfontkeyboard.translate.TranslateQuick.button(this, box, "talar_offline", 36))
        inputRow.addView(
            sendBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { marginStart = dp(8) }
        )
        composer.addView(inputRow, lp(4))
        root.addView(composer, LinearLayout.LayoutParams(-1, -2))

        applyFonts()
        reload(scroll = true)
        resumeIfJoined()
        updateStatus()
    }

    override fun onStart() {
        super.onStart()
        // صفحه جلوی چشم است: اعلان‌های این تالار برداشته می‌شوند و تا بسته شدن صفحه اعلان تازه نمی‌آید
        TalarScreen.offlineVisible = true
        TalarNotifier.clear(this, TalarHall.OFFLINE)
        OfflineTalarEngine.addListener(this)
        myNick = OfflineTalarStore.nickname()
        setSwitch(OfflineTalarEngine.isRunning())
        reload(scroll = false)
        updateStatus()
    }

    override fun onStop() {
        statusLabel.removeCallbacks(statusTick)
        TalarScreen.offlineVisible = false
        OfflineTalarEngine.removeListener(this)
        super.onStop()
    }

    override fun onDestroy() {
        // اگر کاربر هنوز به تالار پیوسته است، سرویس پس‌زمینه ([TalarBackgroundService]) آن را روشن نگه می‌دارد؛
        // رادیو فقط وقتی خاموش می‌شود که دیگر پیوسته نباشد
        if (isFinishing && !TalarBackgroundService.wantsOffline(this)) OfflineTalarEngine.stop()
        super.onDestroy()
    }

    // ------------------------------------------------------------------ پیوستن و مجوزها

    private fun setSwitch(on: Boolean) {
        if (joinSwitch.isChecked == on) return
        suppressSwitch = true
        joinSwitch.isChecked = on
        suppressSwitch = false
    }

    private fun requiredPermissions(): List<String> {
        val sdk = Build.VERSION.SDK_INT
        val l = ArrayList<String>()
        if (sdk >= 31) {
            l += Manifest.permission.BLUETOOTH_ADVERTISE
            l += Manifest.permission.BLUETOOTH_CONNECT
            l += Manifest.permission.BLUETOOTH_SCAN
        }
        if (sdk >= 33) l += Manifest.permission.NEARBY_WIFI_DEVICES
        if (sdk <= 28) l += Manifest.permission.ACCESS_COARSE_LOCATION
        // اندروید ۱۰ تا ۱۲L (۲۹..۳۲): وای‌فای دایرکت/اسکن به «مکان دقیق» نیاز دارد؛ از اندروید ۱۳ جایش «دستگاه‌های نزدیک» است
        if (sdk in 29..32) l += Manifest.permission.ACCESS_FINE_LOCATION
        return l
    }

    private fun missingPermissions(): List<String> =
        requiredPermissions().filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

    private fun playServicesOk(): Boolean =
        GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS

    private fun bluetoothState(): Boolean? =
        (getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter?.isEnabled

    private fun locationEnabled(): Boolean {
        val lmgr = getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return true
        return LocationManagerCompat.isLocationEnabled(lmgr)
    }

    /** اندروید ۱۱ و قدیمی‌تر: برای پیدا کردن بلوتوث، روشن بودن «مکان» اجباری است. */
    private fun locationOk(): Boolean {
        if (Build.VERSION.SDK_INT > 30) return true
        return locationEnabled()
    }

    /** اگر همه‌چیز آماده بود و کاربر قبلاً پیوسته بود، بی‌صدا دوباره شروع می‌کند. */
    private fun resumeIfJoined() {
        if (!OfflineTalarStore.joined() || OfflineTalarEngine.isRunning()) return
        if (playServicesOk() && bluetoothState() == true && locationOk() && missingPermissions().isEmpty()) {
            OfflineTalarEngine.start(this)
            setSwitch(true)
            TalarBackgroundService.ensure(this)
        } else {
            OfflineTalarStore.setJoined(false)
        }
    }

    private fun tryJoin() {
        if (!playServicesOk()) {
            setSwitch(false)
            info(
                AppLang.t("نیاز به سرویس‌های گوگل", "Google services required"),
                AppLang.t(
                    "این قابلیت از «Google Play Services» استفاده می‌کند و روی این گوشی در دسترس نیست (مثلاً گوشی‌های بدون خدمات گوگل).",
                    "This feature uses Google Play Services, which isn't available on this phone (for example phones without Google services)."
                )
            )
            return
        }
        val bt = bluetoothState()
        if (bt == null) {
            setSwitch(false)
            info(
                AppLang.t("بلوتوث ندارد", "No Bluetooth"),
                AppLang.t("این گوشی بلوتوث ندارد؛ تالار آفلاین کار نمی‌کند.", "This phone has no Bluetooth; the offline hall can't work.")
            )
            return
        }
        if (!bt) {
            setSwitch(false)
            infoWithSettings(
                AppLang.t("بلوتوث خاموش است", "Bluetooth is off"),
                AppLang.t("بلوتوث (و ترجیحاً وای‌فای) را روشن کنید و دوباره امتحان کنید.", "Turn on Bluetooth (and preferably Wi-Fi) and try again."),
                Settings.ACTION_BLUETOOTH_SETTINGS
            )
            return
        }
        if (!locationOk()) {
            setSwitch(false)
            infoWithSettings(
                AppLang.t("مکان‌یاب خاموش است", "Location is off"),
                AppLang.t(
                    "در اندروید ۱۱ و قدیمی‌تر، سیستم برای پیدا کردن دستگاه‌های بلوتوث نزدیک، روشن بودن «مکان» را می‌خواهد. مکان شما ثبت یا ارسال نمی‌شود.",
                    "On Android 11 and older the system requires Location to be on to find nearby Bluetooth devices. Your location isn't recorded or sent."
                ),
                Settings.ACTION_LOCATION_SOURCE_SETTINGS
            )
            return
        }
        val missing = missingPermissions()
        if (missing.isEmpty()) {
            startHall()
            return
        }
        setSwitch(false)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مجوزهای لازم", "Permissions needed"))
            .setMessage(
                AppLang.t(
                    "برای پیدا کردن گوشی‌های اطراف و اتصال به آن‌ها، اندروید این مجوزها را می‌خواهد: «دستگاه‌های نزدیک» (بلوتوث و وای‌فای) و در نسخه‌های قدیمی‌تر «مکان». از این مجوزها فقط برای همین تالار استفاده می‌شود.",
                    "To find and connect to nearby phones, Android asks for: “Nearby devices” (Bluetooth and Wi-Fi) and, on older versions, “Location”. They are used only for this hall."
                )
            )
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ -> permLauncher.launch(missing.toTypedArray()) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun onPermissionDenied() {
        setSwitch(false)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مجوز داده نشد", "Permission not granted"))
            .setMessage(
                AppLang.t(
                    "بدون این مجوزها گوشی‌های اطراف پیدا نمی‌شوند. می‌توانید از تنظیمات برنامه آن‌ها را بدهید.",
                    "Without these permissions nearby phones can't be found. You can grant them in the app settings."
                )
            )
            .setPositiveButton(AppLang.t("تنظیمات برنامه", "App settings")) { _, _ ->
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                )
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun startHall() {
        // اندروید ۱۲ و ۱۲L: بلوتوث بدون «مکان» هم کار می‌کند، اما وای‌فای دایرکت برای اسکن به آن نیاز دارد (اجباری نیست)
        if (Build.VERSION.SDK_INT in 31..32 && !locationEnabled()) {
            toast(
                AppLang.t(
                    "«مکان» خاموش است؛ تالار با بلوتوث کار می‌کند ولی برای وای‌فای دایرکت (سرعت بیشتر) باید روشن باشد.",
                    "Location is off; the hall works over Bluetooth, but Wi-Fi Direct (faster) needs it on."
                )
            )
        }
        OfflineTalarStore.setJoined(true)
        OfflineTalarEngine.start(this)
        setSwitch(true)
        TalarNotifier.askPermissionOnce(this)
        TalarBackgroundService.ensure(this)
        updateStatus()
    }

    private fun leave() {
        OfflineTalarStore.setJoined(false)
        OfflineTalarEngine.stop()
        TalarBackgroundService.ensure(this)
        updateStatus()
    }

    private fun info(title: String, msg: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .showStyled()
    }

    private fun infoWithSettings(title: String, msg: String, action: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(msg)
            .setPositiveButton(AppLang.t("باز کردن تنظیمات", "Open settings")) { _, _ ->
                try {
                    startActivity(Intent(action))
                } catch (_: Exception) {
                    toast(AppLang.t("تنظیمات باز نشد.", "Couldn't open settings."))
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ بازخورد موتور

    override fun onStatus(running: Boolean, error: String?) {
        setSwitch(running)
        if (error != null) {
            OfflineTalarStore.setJoined(false)
            TalarBackgroundService.ensure(this)
            info(AppLang.t("تالار آفلاین", "Offline hall"), error)
        }
        updateStatus()
    }

    override fun onPeersChanged(peers: List<OfflineTalarEngine.Peer>) {
        updateStatus()
    }

    /** تایمر جستجو تمام شد و کسی پیدا/وصل نشد: موتور خودکار خاموش و جستجو پاک شده است. */
    override fun onSearchTimedOut() {
        setSwitch(false)
        updateStatus()
        val min = OfflineTalarStore.searchTimeoutMin()
        info(
            AppLang.t("کسی پیدا نشد", "Nobody found"),
            AppLang.t(
                "در ${num(min)} دقیقه هیچ گوشی‌ای در اطراف وصل نشد؛ برای صرفه‌جویی در باتری، جستجو بسته شد. هر وقت خواستید دوباره به تالار بپیوندید. مدت این تایمر در «تنظیمات» قابل تغییر است.",
                "No phone connected within $min min, so the search was closed to save battery. Join again whenever you like. You can change the timer in Settings."
            )
        )
    }

    override fun onMessage(msg: OfflineMsg) {
        val atBottom = items.isEmpty() || lm.findLastVisibleItemPosition() >= items.size - 2
        reload(scroll = atBottom || msg.senderId == myId)
        if (OfflineTalarProtocol.isMentioned(msg, myId, myNick)) {
            toast(
                AppLang.t(
                    "📣 «${displayNick(msg.nick, msg.senderId)}» شما را نام برد.",
                    "📣 “${displayNick(msg.nick, msg.senderId)}” mentioned you."
                )
            )
        }
    }

    override fun onReaction(changed: List<OfflineReaction>) {
        scheduleReload()
    }

    /** پیام من به یک گوشی رسید: تیک دوم. */
    override fun onDelivered(messageId: String) {
        scheduleReload()
    }

    /** چند واکنش پشت‌سرهم (مثلاً هنگام همگام‌سازی) فقط یک بار فهرست را تازه می‌کنند. */
    private fun scheduleReload() {
        if (reloadScheduled) return
        reloadScheduled = true
        rv.postDelayed({
            reloadScheduled = false
            adapter.notifyDataSetChanged()
        }, 150L)
    }

    private fun num(n: Int): String = if (AppLang.isEnglish) n.toString() else TehranTime.faDigits(n.toString())

    /** شمارندهٔ زندهٔ تایمر جستجو، هر ثانیه. */
    private val statusTick = Runnable { updateStatus() }

    private fun clock(ms: Long): String {
        val sec = (ms + 999) / 1000
        val t = String.format(java.util.Locale.US, "%d:%02d", sec / 60, sec % 60)
        return if (AppLang.isEnglish) t else TehranTime.faDigits(t)
    }

    private fun updateStatus() {
        val peers = OfflineTalarEngine.peersSnapshot()
        val connected = peers.count { it.state == OfflineTalarEngine.PeerState.CONNECTED }
        val running = OfflineTalarEngine.isRunning()
        val paused = OfflineTalarEngine.isPaused()
        val left = OfflineTalarEngine.searchRemainingMs()
        val sb = StringBuilder()
        sb.append(
            when {
                !running -> AppLang.t(
                    "⚪ خاموش. برای دریافت و فرستادن پیام تازه به تالار بپیوندید.",
                    "⚪ Off. Join the hall to receive and send new messages."
                )
                paused -> AppLang.t(
                    "⏸ بلوتوث خاموش شد و تالار متوقف است. برای ادامه، خودتان بلوتوث را روشن کنید؛ برنامه آن را به‌زور روشن نمی‌کند.",
                    "⏸ Bluetooth was turned off, so the hall is paused. Turn Bluetooth back on yourself to continue; the app never forces it on."
                )
                peers.isEmpty() -> AppLang.t(
                    "🔎 در جستجوی گوشی‌های اطراف… پیام‌هایی که بنویسید ذخیره می‌شوند و وقتی کسی برسد برایش فرستاده می‌شوند.",
                    "🔎 Looking for phones nearby… messages you write are saved and sent to whoever arrives."
                )
                else -> AppLang.t(
                    "🟢 به ${num(connected)} نفر وصل هستید · ${num(peers.size)} نفر در اطراف دیده شد",
                    "🟢 Connected to ${num(connected)} · ${num(peers.size)} seen nearby"
                )
            }
        )
        if (running && !paused && OfflineTalarEngine.isWifiOff()) {
            sb.append("\n").append(
                AppLang.t(
                    "📴 وای‌فای خاموش است؛ فقط با بلوتوث کار می‌کند (برد و سرعت کمتر).",
                    "📴 Wi-Fi is off; working over Bluetooth only (shorter range, slower)."
                )
            )
        }
        if (running && left >= 0) {
            sb.append("\n").append(
                AppLang.t(
                    "⏱ اگر کسی وصل نشود، تا ${clock(left)} دیگر جستجو بسته می‌شود.",
                    "⏱ If nobody connects, the search closes in ${clock(left)}."
                )
            )
        }
        statusLabel.text = sb.toString()
        sendBtn.alpha = if (running) 1f else 0.5f
        statusLabel.removeCallbacks(statusTick)
        if (running && left >= 0) statusLabel.postDelayed(statusTick, 1000L)
    }

    // ------------------------------------------------------------------ پیام‌ها

    private fun reload(scroll: Boolean) {
        items = OfflineTalarStore.all().filter { !OfflineTalarStore.isBlocked(it.senderId) }
        adapter.notifyDataSetChanged()
        emptyLabel.visibility = if (items.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        if (scroll && items.isNotEmpty()) rv.scrollToPosition(items.size - 1)
    }

    private fun onSend() {
        val text = box.text.toString()
        val ids = pendingMentions.filter { text.contains(it.key) }.values.toList()
        when (OfflineTalarEngine.send(text, replyTo, ids, pendingWord)) {
            OfflineTalarEngine.SendResult.OK -> {
                box.setText("")
                pendingMentions.clear()
                clearReply()
                clearWord()
            }
            OfflineTalarEngine.SendResult.EMPTY -> {}
            OfflineTalarEngine.SendResult.TOO_FAST ->
                toast(AppLang.t("کمی آهسته‌تر بفرستید.", "Please send a bit slower."))
            OfflineTalarEngine.SendResult.NOT_RUNNING ->
                toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
        }
    }

    private fun displayNick(nick: String, id: String): String =
        nick.ifBlank { AppLang.t("ناشناس", "Anonymous") + "-" + id.takeLast(4) }

    // ------------------------------------------------------------------ فونت

    /** فونت پیام‌ها: فونت برنامه، یا فونت گوشی اگر کاربر خواسته (DictFontPrefs، مشترک با تالار گفتگو). */
    private fun applyFonts() {
        DictFontPrefs.apply(box, 14f, 16f)
        DictFontPrefs.apply(replyLabel, 12f, 13f)
        DictFontPrefs.apply(wordLabel, 12f, 13f)
        adapter.notifyDataSetChanged()
    }

    // ------------------------------------------------------------------ پاسخ و کارت واژه (نوارهای بالای کادر نوشتن)

    private fun attachBar(onClear: () -> Unit): LinearLayout {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appBackground), color(R.attr.appAccent), 10)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
        }
        val tv = label("", 12f).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        bar.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(
            label("✕", 16f, secondary = true).apply {
                setPadding(dp(10), 0, dp(4), 0)
                setOnClickListener { onClear() }
            }
        )
        return bar
    }

    private fun smallAction(text: String, onClick: () -> Unit): TextView =
        label(text, 12f, bold = true).apply {
            setTextColor(color(R.attr.appAccent))
            background = roundBg(color(R.attr.appBackground), color(R.attr.appAccent), 14)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { onClick() }
        }

    private fun setReply(m: OfflineMsg) {
        replyTo = m
        replyLabel.text = "↩️ " + displayNick(m.nick, m.senderId) + ": " + OfflineTalarProtocol.quotePreview(m)
        replyBar.visibility = View.VISIBLE
        box.requestFocus()
    }

    private fun clearReply() {
        replyTo = null
        replyBar.visibility = View.GONE
    }

    private fun setWord(w: OfflineWord) {
        pendingWord = w
        wordLabel.text = "📚 " + w.term + if (w.meaning.isNotEmpty()) " — " + w.meaning else ""
        wordBar.visibility = View.VISIBLE
    }

    private fun clearWord() {
        pendingWord = null
        wordBar.visibility = View.GONE
    }

    // ------------------------------------------------------------------ @منشن

    /** افراد شناخته‌شده: همسایه‌های فعلی و فرستنده‌های پیام‌ها (شناسه ← تازه‌ترین نام). */
    private fun participants(): List<Pair<String, String>> {
        val map = LinkedHashMap<String, String>()
        for (p in OfflineTalarEngine.peersSnapshot()) map[p.deviceId] = p.nick
        for (m in items.asReversed()) if (!map.containsKey(m.senderId)) map[m.senderId] = m.nick
        map.remove(myId)
        return map.entries
            .filter { !OfflineTalarStore.isBlocked(it.key) }
            .map { it.key to displayNick(it.value, it.key) }
    }

    /** [replaceAt] ≥ 0: «@»ی که کاربر تایپ کرده با نام انتخابی عوض می‌شود. */
    private fun showMentionPicker(replaceAt: Int) {
        val list = participants()
        if (list.isEmpty()) {
            toast(AppLang.t("هنوز کسی برای نام‌بردن پیدا نشده است.", "Nobody to mention yet."))
            return
        }
        pickDialog(
            AppLang.t("نام‌بردن از…", "Mention…"),
            list.map { (id, nick) -> Act(nick) { insertMention(id, nick, replaceAt) } },
            ""
        )
    }

    private fun insertMention(id: String, nick: String, replaceAt: Int) {
        val token = OfflineTalarProtocol.mentionToken(nick)
        val ed = box.text
        if (replaceAt in 0 until ed.length && ed[replaceAt] == '@') {
            ed.replace(replaceAt, replaceAt + 1, "$token ")
        } else {
            val at = box.selectionStart.coerceIn(0, ed.length)
            ed.insert(at, "$token ")
        }
        pendingMentions[token] = id
        box.requestFocus()
    }

    // ------------------------------------------------------------------ واژه از فرهنگ

    private fun showWordPicker() {
        val et = input(AppLang.t("جستجوی واژه در فرهنگ شما…", "Search a word in your dictionary…"))
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(results) }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(et, LinearLayout.LayoutParams(-1, -2))
            addView(scroll, LinearLayout.LayoutParams(-1, dp(280)).apply { topMargin = dp(8) })
        }
        var dlg: AlertDialog? = null
        var job: Job? = null
        et.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable?) {
                job?.cancel()
                val q = e?.toString()?.trim().orEmpty()
                results.removeAllViews()
                if (q.isEmpty()) return
                job = lifecycleScope.launch {
                    delay(250)
                    val list = try {
                        DictionaryRepository.get(this@OfflineTalarActivity).search(q, "", "", "", 20, 0)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    results.removeAllViews()
                    if (list.isEmpty()) {
                        results.addView(label(AppLang.t("واژه‌ای پیدا نشد.", "No word found."), 13f, secondary = true), lp(8))
                    }
                    for (w in list) {
                        val meaning = w.farsi.ifBlank { w.english }
                        val row = LinearLayout(this@OfflineTalarActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            background = roundBg(color(R.attr.appSurface), 0, 10)
                            setPadding(dp(12), dp(8), dp(12), dp(8))
                            setOnClickListener {
                                dlg?.dismiss()
                                val card = OfflineTalarProtocol.newWord(
                                    w.id, w.term, meaning, LanguageCatalog.displayName(w.language), w.script
                                )
                                if (card != null) setWord(card)
                            }
                        }
                        // خود واژه همیشه با فونت برنامه (دبیره‌های باستانی با فونت گوشی دیده نمی‌شوند)
                        row.addView(label(w.term, 16f, bold = true).apply { typeface = glyphTypeface })
                        if (meaning.isNotBlank()) {
                            row.addView(label(meaning, 12.5f, secondary = true).also { DictFontPrefs.apply(it, 12.5f, 13.5f) })
                        }
                        results.addView(row, lp(6))
                    }
                }
            }
        })
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن واژه به پیام", "Attach a word to the message"))
            .setView(wrap)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun openWord(w: OfflineWord) {
        lifecycleScope.launch {
            val repo = DictionaryRepository.get(this@OfflineTalarActivity)
            val local = try {
                if (w.id.isNotEmpty()) repo.word(w.id) else null
            } catch (_: Exception) {
                null
            }
            if (local != null && local.term == w.term) {
                startActivity(
                    Intent(this@OfflineTalarActivity, WordDetailActivity::class.java)
                        .putExtra(WordDetailActivity.EXTRA_WORD_ID, local.id)
                )
            } else {
                toast(AppLang.t("این واژه در فرهنگ شما نبود؛ در فرهنگ جستجو شد.", "This word wasn't in your dictionary; searching for it."))
                startActivity(
                    Intent(this@OfflineTalarActivity, WordSearchActivity::class.java)
                        .putExtra(WordSearchActivity.EXTRA_QUERY, w.term)
                )
            }
        }
    }

    // ------------------------------------------------------------------ منوی پیام

    private fun showMessageMenu(m: OfflineMsg) {
        val mine = m.senderId == myId
        val acts = ArrayList<Act>()
        acts += Act(AppLang.t("↩️ پاسخ", "↩️ Reply")) { setReply(m) }
        acts += Act(AppLang.t("😊 واکنش", "😊 React")) { showReactionPicker(m) }
        if (m.text.isNotEmpty()) {
            acts += Act(AppLang.t("📋 کپی متن", "📋 Copy text")) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("message", m.text))
                toast(AppLang.t("کپی شد.", "Copied."))
            }
        }
        if (m.text.isNotEmpty()) acts += Act(AppLang.t("🌐 ترجمهٔ پیام", "🌐 Translate message")) { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, m.text, "talar_offline") }
        m.word?.let { w -> acts += Act(AppLang.t("📚 باز کردن واژه", "📚 Open the word")) { openWord(w) } }
        if (OfflineTalarStore.isSaved(m.id)) {
            acts += Act(AppLang.t("🔖 برداشتن از ذخیره‌شده‌ها", "🔖 Remove from saved")) {
                OfflineTalarStore.unsave(m.id)
                adapter.notifyDataSetChanged()
            }
        } else {
            acts += Act(AppLang.t("🔖 ذخیره", "🔖 Save")) {
                OfflineTalarStore.save(m)
                adapter.notifyDataSetChanged()
                toast(AppLang.t("در «ذخیره‌شده‌ها» نگه داشته شد.", "Kept in “Saved”."))
            }
        }
        if (!mine) {
            acts += Act(AppLang.t("@ نام‌بردن از او", "@ Mention them")) {
                insertMention(m.senderId, displayNick(m.nick, m.senderId), -1)
            }
            acts += Act(AppLang.t("🚫 مسدود کردن فرستنده", "🚫 Block sender")) {
                confirmBlock(m.senderId, displayNick(m.nick, m.senderId))
            }
        }
        acts += Act(AppLang.t("🗑 حذف پیام", "🗑 Delete message")) { confirmDelete(m) }
        AlertDialog.Builder(this)
            .setItems(acts.map { it.label }.toTypedArray()) { _, i -> acts[i].run() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** حذف یک پیام فقط از روی همین گوشی (پیام‌های دیگران و پیام‌های خودم). */
    private fun confirmDelete(m: OfflineMsg) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف این پیام؟", "Delete this message?"))
            .setMessage(
                AppLang.t(
                    "پیام فقط از روی همین گوشی حذف می‌شود و با همگام‌سازی گوشی‌های دیگر هم دوباره برنمی‌گردد. گوشی‌های دیگر نسخهٔ خودشان را نگه می‌دارند. اگر آن را «ذخیره» کرده باشید، در «ذخیره‌شده‌ها» می‌ماند.",
                    "The message is deleted on this phone only and won't come back when other phones sync. Other phones keep their own copy. If you saved it, it stays in “Saved”."
                )
            )
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                OfflineTalarStore.delete(m.id)
                if (replyTo?.id == m.id) clearReply()
                reload(scroll = false)
                toast(AppLang.t("پیام حذف شد.", "Message deleted."))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ واکنش

    private fun showReactionPicker(m: OfflineMsg) {
        if (!OfflineTalarEngine.isRunning()) {
            toast(AppLang.t("برای واکنش اول به تالار بپیوندید.", "Join the hall first to react."))
            return
        }
        val cur = OfflineTalarStore.myReaction(m.id)
        var dlg: AlertDialog? = null
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(16), dp(8), dp(8))
        }
        for (e in OfflineTalarProtocol.REACTIONS) {
            row.addView(
                TextView(this).apply {
                    text = e
                    textSize = 28f
                    gravity = Gravity.CENTER
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    if (e == cur) background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 12)
                    setOnClickListener {
                        dlg?.dismiss()
                        react(m, if (e == cur) "" else e)
                    }
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
        }
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("واکنش (دوباره لمس = برداشتن)", "Reaction (tap again to remove)"))
            .setView(row)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun react(m: OfflineMsg, emoji: String) {
        when (OfflineTalarEngine.react(m.id, emoji)) {
            OfflineTalarEngine.SendResult.NOT_RUNNING ->
                toast(AppLang.t("برای واکنش اول به تالار بپیوندید.", "Join the hall first to react."))
            OfflineTalarEngine.SendResult.TOO_FAST ->
                toast(AppLang.t("کمی آهسته‌تر.", "A bit slower, please."))
            else -> adapter.notifyDataSetChanged()
        }
    }

    // ------------------------------------------------------------------ ذخیره‌شده‌ها

    private fun previewOf(m: OfflineMsg): String =
        displayNick(m.nick, m.senderId) + ": " + OfflineTalarProtocol.cleanLine(
            m.text.ifEmpty { m.word?.let { "📚 " + it.term }.orEmpty() }, 90
        )

    private fun showSaved() {
        val list = OfflineTalarStore.saved()
        pickDialog(
            AppLang.t("🔖 پیام‌های ذخیره‌شده (${num(list.size)})", "🔖 Saved messages (${num(list.size)})"),
            list.map { m -> Act(previewOf(m)) { showSavedActions(m) } },
            AppLang.t(
                "هنوز پیامی ذخیره نکرده‌اید. روی هر پیام بزنید و «ذخیره» را انتخاب کنید.",
                "You haven't saved any message yet. Tap a message and choose “Save”."
            )
        )
    }

    private fun showSavedActions(m: OfflineMsg) {
        val acts = ArrayList<Act>()
        if (m.text.isNotEmpty()) {
            acts += Act(AppLang.t("📋 کپی متن", "📋 Copy text")) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("message", m.text))
                toast(AppLang.t("کپی شد.", "Copied."))
            }
        }
        if (m.text.isNotEmpty()) acts += Act(AppLang.t("🌐 ترجمهٔ پیام", "🌐 Translate message")) { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, m.text, "talar_offline") }
        m.word?.let { w -> acts += Act(AppLang.t("📚 باز کردن واژه", "📚 Open the word")) { openWord(w) } }
        acts += Act(AppLang.t("📤 انتقال به «پیام‌های ذخیره‌شدهٔ من» (آنلاین)", "📤 Move to “My saved messages” (online)")) {
            sendToOnlineSaved(m)
        }
        acts += Act(AppLang.t("🗑 حذف از ذخیره‌شده‌ها", "🗑 Remove from saved")) {
            OfflineTalarStore.unsave(m.id)
            adapter.notifyDataSetChanged()
            showSaved()
        }
        AlertDialog.Builder(this)
            .setTitle(previewOf(m))
            .setItems(acts.map { it.label }.toTypedArray()) { _, i -> acts[i].run() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /**
     * رونوشت پیام به «پیام‌های ذخیره‌شدهٔ من» در تالار آنلاین (نیاز به حساب).
     * بدون اینترنت، Firestore نوشتن را در صف می‌گذارد و بعداً می‌فرستد.
     */
    private fun sendToOnlineSaved(m: OfflineMsg) {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای انتقال اول وارد حساب شوید (فرهنگ واژگان ← حساب).", "Sign in first to move it (Dictionary → Account)."))
            return
        }
        val body = buildString {
            append("«").append(displayNick(m.nick, m.senderId)).append("»: ").append(m.text)
            m.word?.let { w ->
                if (isNotEmpty() && !endsWith(" ")) append("\n")
                append("📚 ").append(w.term)
                if (w.meaning.isNotEmpty()) append(" — ").append(w.meaning)
            }
        }
        lifecycleScope.launch {
            try {
                SavedMessagesRepository.addNote(body)
            } catch (_: Exception) {
            }
        }
        toast(
            AppLang.t(
                "به صف پیام‌های ذخیره‌شدهٔ آنلاین رفت؛ با اتصال به اینترنت ذخیره می‌شود.",
                "Queued for your online saved messages; it will be stored once you're online."
            )
        )
    }

    /** فهرست لمس‌شدنی با فونت پیام‌ها (برای متن‌هایی که کاربران نوشته‌اند). */
    private fun pickDialog(title: String, rows: List<Act>, emptyText: String) {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        var dlg: AlertDialog? = null
        if (rows.isEmpty() && emptyText.isNotEmpty()) col.addView(label(emptyText, 13f, secondary = true), lp(4))
        for (r in rows) {
            val tv = label(r.label, 13.5f).apply {
                background = roundBg(color(R.attr.appSurface), 0, 10)
                setPadding(dp(12), dp(10), dp(12), dp(10))
                maxLines = 4
                ellipsize = android.text.TextUtils.TruncateAt.END
                setOnClickListener {
                    dlg?.dismiss()
                    r.run()
                }
            }
            DictFontPrefs.apply(tv, 13.5f, 15f)
            col.addView(tv, lp(6))
        }
        dlg = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(ScrollView(this).apply { addView(col) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun confirmBlock(deviceId: String, nick: String) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مسدود کردن «$nick»؟", "Block “$nick”?"))
            .setMessage(
                AppLang.t(
                    "پیام‌های این دستگاه دیگر نمایش داده و از گوشی شما رد نمی‌شوند. از «تنظیمات ← مسدودشده‌ها» می‌توانید آزادش کنید.",
                    "Messages from this device will no longer be shown or passed on by your phone. You can unblock it in Settings → Blocked."
                )
            )
            .setPositiveButton(AppLang.t("مسدود کن", "Block")) { _, _ ->
                OfflineTalarStore.block(deviceId, nick)
                OfflineTalarEngine.disconnect(deviceId)
                reload(scroll = false)
                updateStatus()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ افراد نزدیک

    private fun showPeers() {
        if (!OfflineTalarEngine.isRunning()) {
            toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
            return
        }
        val peers = OfflineTalarEngine.peersSnapshot()
        if (peers.isEmpty()) {
            info(
                AppLang.t("افراد نزدیک", "People nearby"),
                AppLang.t(
                    "هنوز کسی در اطراف پیدا نشده است. هر دو طرف باید تالار را باز کرده و پیوسته باشند و بلوتوث (و وای‌فای) روشن باشد.",
                    "Nobody has been found nearby yet. Both sides must have the hall open and joined, with Bluetooth (and Wi-Fi) on."
                )
            )
            return
        }
        val labels = peers.map { p ->
            val dot = when (p.state) {
                OfflineTalarEngine.PeerState.CONNECTED -> "🟢 "
                OfflineTalarEngine.PeerState.CONNECTING -> "🟡 "
                OfflineTalarEngine.PeerState.FOUND -> "🔎 "
            }
            dot + displayNick(p.nick, p.deviceId)
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افراد نزدیک (🟢 وصل · 🟡 در حال اتصال · 🔎 پیداشده)", "People nearby (🟢 connected · 🟡 connecting · 🔎 found)"))
            .setItems(labels) { _, i ->
                val p = peers[i]
                confirmBlock(p.deviceId, displayNick(p.nick, p.deviceId))
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ تنظیمات

    private fun showSettings() {
        val blockedCount = OfflineTalarStore.blocked().size
        val labels = arrayOf(
            AppLang.t("✏️ نام مستعار من: ", "✏️ My nickname: ") + OfflineTalarStore.nickname(),
            AppLang.t("🚫 مسدودشده‌ها (${num(blockedCount)})", "🚫 Blocked (${num(blockedCount)})"),
            AppLang.t("🗑 پاک‌کردن تاریخچهٔ این گوشی", "🗑 Clear this phone's history"),
            AppLang.t("⏱ تایمر جستجو: ", "⏱ Search timer: ") + timeoutLabel(OfflineTalarStore.searchTimeoutMin()),
            AppLang.t("ℹ️ راهنما و حریم خصوصی", "ℹ️ Help and privacy")
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تنظیمات تالار آفلاین", "Offline hall settings"))
            .setItems(labels) { _, i ->
                when (i) {
                    0 -> editNickname()
                    1 -> showBlocked()
                    2 -> confirmClear()
                    3 -> pickSearchTimeout()
                    4 -> showHelp()
                    else -> {}
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun timeoutLabel(min: Int): String =
        if (min <= 0) AppLang.t("خاموش", "Off") else AppLang.t("${num(min)} دقیقه", "$min min")

    /** اگر این مدت هیچ گوشی‌ای وصل نشود، تالار خودکار بسته می‌شود. */
    private fun pickSearchTimeout() {
        val opts = intArrayOf(1, 3, 5, 10, 0)
        val cur = OfflineTalarStore.searchTimeoutMin()
        val labels = opts.map { timeoutLabel(it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("بستن خودکار اگر کسی پیدا نشد", "Auto-close if nobody is found"))
            .setSingleChoiceItems(labels, opts.indexOf(cur).coerceAtLeast(0)) { d, i ->
                OfflineTalarStore.setSearchTimeoutMin(opts[i])
                OfflineTalarEngine.refreshSearchTimer()
                updateStatus()
                d.dismiss()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun editNickname() {
        val et = input(AppLang.t("نام مستعار (حداکثر ${num(OfflineTalarProtocol.MAX_NICK)} نویسه)", "Nickname (max ${OfflineTalarProtocol.MAX_NICK} chars)"))
        et.setText(OfflineTalarStore.nickname())
        et.filters = arrayOf(InputFilter.LengthFilter(OfflineTalarProtocol.MAX_NICK))
        val wrap = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0) }
        wrap.addView(et, FrameLayout.LayoutParams(-1, -2))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نام مستعار", "Nickname"))
            .setMessage(
                AppLang.t(
                    "این نام برای هر گوشی در اطراف دیده می‌شود. نام واقعی‌تان را ننویسید مگر بخواهید.",
                    "This name is visible to every phone nearby. Don't use your real name unless you want to."
                )
            )
            .setView(wrap)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val nick = OfflineTalarProtocol.cleanNick(et.text.toString())
                if (nick.isEmpty()) {
                    toast(AppLang.t("نام نمی‌تواند خالی باشد.", "The name can't be empty."))
                } else {
                    OfflineTalarStore.setNickname(nick)
                    if (OfflineTalarEngine.isRunning()) {
                        // نام تبلیغ‌شده با شروع دوبارهٔ موتور تازه می‌شود
                        OfflineTalarEngine.stop()
                        OfflineTalarEngine.start(this)
                    }
                    updateStatus()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showBlocked() {
        val map = OfflineTalarStore.blocked()
        if (map.isEmpty()) {
            info(AppLang.t("مسدودشده‌ها", "Blocked"), AppLang.t("کسی مسدود نشده است.", "Nobody is blocked."))
            return
        }
        val ids = map.keys.toList()
        val labels = ids.map { displayNick(map[it].orEmpty(), it) + "  (" + it + ")" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مسدودشده‌ها (برای آزاد کردن لمس کنید)", "Blocked (tap to unblock)"))
            .setItems(labels) { _, i ->
                OfflineTalarStore.unblock(ids[i])
                reload(scroll = false)
                toast(AppLang.t("آزاد شد.", "Unblocked."))
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پاک‌کردن تاریخچه؟", "Clear history?"))
            .setMessage(
                AppLang.t(
                    "پیام‌های ذخیره‌شدهٔ تالار آفلاین فقط روی همین گوشی پاک می‌شوند. اگر گوشی‌های دیگر هنوز آن‌ها را داشته باشند ممکن است دوباره برسند.",
                    "Offline hall messages are deleted on this phone only. Other phones that still have them may send them again."
                )
            )
            .setPositiveButton(AppLang.t("پاک کن", "Clear")) { _, _ ->
                OfflineTalarStore.clear()
                reload(scroll = false)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showHelp() {
        info(
            AppLang.t("راهنما و حریم خصوصی", "Help and privacy"),
            AppLang.t(
                "• با بلوتوث و وای‌فای دایرکت کار می‌کند و اینترنت لازم نیست.\n" +
                    "• برد هر اتصال حدود ۱۰ تا ۱۰۰ متر است؛ پیام‌ها تا ${num(OfflineTalarProtocol.MAX_HOPS)} گوشی میانی هم عبور می‌کنند.\n" +
                    "• لمس هر پیام: پاسخ، واکنش، ذخیره، کپی، نام‌بردن (@)، مسدود کردن و حذف (فقط روی همین گوشی).\n" +
                    "• اگر کسی پیدا نشود، بعد از مدت «تایمر جستجو» (در تنظیمات) تالار خودکار بسته می‌شود.\n" +
                    "• اگر بلوتوث را خاموش کنید تالار مکث می‌کند و برنامه هرگز بلوتوث یا وای‌فای را به‌زور روشن نمی‌کند.\n" +
                    "• «📚 واژه از فرهنگ»: کارت یک واژه را همراه پیام بفرستید؛ دیگران با لمسش آن را در فرهنگ خودشان باز می‌کنند.\n" +
                    "• فونت پیام‌ها فونت برنامه است؛ با گزینهٔ بالای صفحه می‌توانید فونت گوشی را بخواهید.\n" +
                    "• وقتی گوشی تازه‌ای وصل شود، پیام‌ها و واکنش‌های ۲۴ ساعت اخیر برایش فرستاده می‌شود.\n" +
                    "• تالار عمومی است: هر کس در برد، پیام‌ها و نام مستعار را می‌بیند. هویت فرستنده تأیید نمی‌شود و نام مستعار قابل جعل است؛ اطلاعات شخصی ننویسید.\n" +
                    "• پیام‌ها فقط روی گوشی‌ها ذخیره می‌شوند و به سرور نمی‌روند. فقط گوشی‌های اندروید با سرویس‌های گوگل پشتیبانی می‌شوند.",
                "• Works over Bluetooth and Wi-Fi Direct; no internet needed.\n" +
                    "• Each link reaches about 10 to 100 m; messages are passed through up to ${OfflineTalarProtocol.MAX_HOPS} intermediate phones.\n" +
                    "• Tap a message: reply, react, save, copy, mention (@), block and delete (on this phone only).\n" +
                    "• If nobody is found, the hall closes itself after the “Search timer” (in Settings).\n" +
                    "• If you turn Bluetooth off the hall pauses, and the app never forces Bluetooth or Wi-Fi back on.\n" +
                    "• “📚 Dictionary word”: send a word card with your message; others tap it to open the word in their own dictionary.\n" +
                    "• Messages use the app font; use the option at the top to use the phone's font instead.\n" +
                    "• When a new phone connects, it receives the last 24 hours of messages and reactions.\n" +
                    "• The hall is public: anyone in range sees messages and nicknames. Senders aren't verified and nicknames can be faked; don't share personal information.\n" +
                    "• Messages are stored on phones only and never go to a server. Only Android phones with Google services are supported."
            )
        )
    }

    /** برجسته کردن @نام‌ها داخل متن پیام. */
    private fun withMentions(text: String, mine: Boolean): CharSequence {
        val ranges = OfflineTalarProtocol.mentionRanges(text)
        if (ranges.isEmpty()) return text
        val sp = SpannableString(text)
        for (r in ranges) {
            val end = r.last + 1
            sp.setSpan(StyleSpan(Typeface.BOLD), r.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (mine) {
                sp.setSpan(UnderlineSpan(), r.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                sp.setSpan(ForegroundColorSpan(color(R.attr.appAccent)), r.first, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        return sp
    }

    private fun jumpTo(id: String) {
        val idx = items.indexOfFirst { it.id == id }
        if (idx >= 0) {
            lm.scrollToPositionWithOffset(idx, dp(48))
        } else {
            toast(AppLang.t("پیام اصلی روی این گوشی نیست.", "The original message isn't on this phone."))
        }
    }

    private inner class MsgAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private inner class Holder(val frame: FrameLayout) : RecyclerView.ViewHolder(frame)

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val frame = FrameLayout(this@OfflineTalarActivity).apply {
                layoutParams = RecyclerView.LayoutParams(-1, -2).apply {
                    topMargin = dp(3)
                    bottomMargin = dp(3)
                }
            }
            return Holder(frame)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val frame = (holder as Holder).frame
            frame.removeAllViews()
            val m = items[position]
            val mine = m.senderId == myId
            val mentionedMe = OfflineTalarProtocol.isMentioned(m, myId, myNick)
            val maxW = (resources.displayMetrics.widthPixels * 0.78f).toInt()
            val fg = if (mine) color(R.attr.appOnAccent) else textColor()
            val soft = Color.argb(38, 128, 128, 128)

            val bubble = LinearLayout(this@OfflineTalarActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(6))
                background = when {
                    mine -> roundBg(color(R.attr.appAccent), 0, 14)
                    mentionedMe -> roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 14)
                    else -> roundBg(color(R.attr.appSurface), 0, 14)
                }
                // لمس هر پیام: منوی پاسخ / واکنش / ذخیره / ...
                setOnClickListener { showMessageMenu(m) }
            }

            if (!mine) {
                bubble.addView(
                    label(displayNick(m.nick, m.senderId), 11.5f, bold = true).apply {
                        setTextColor(color(R.attr.appAccent))
                        maxWidth = maxW
                    }
                )
            }

            // ─── نقل‌قول (پاسخ به پیام) ───
            if (m.replyId.isNotEmpty()) {
                val quote = LinearLayout(this@OfflineTalarActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = roundBg(soft, 0, 8)
                    setPadding(dp(8), dp(4), dp(8), dp(4))
                    setOnClickListener { jumpTo(m.replyId) }
                }
                quote.addView(
                    View(this@OfflineTalarActivity).apply {
                        setBackgroundColor(if (mine) fg else color(R.attr.appAccent))
                    },
                    LinearLayout.LayoutParams(dp(3), -1).apply { marginEnd = dp(8) }
                )
                val qcol = LinearLayout(this@OfflineTalarActivity).apply { orientation = LinearLayout.VERTICAL }
                qcol.addView(
                    label(m.replyNick.ifBlank { AppLang.t("ناشناس", "Anonymous") }, 11f, bold = true).apply {
                        setTextColor(if (mine) fg else color(R.attr.appAccent))
                        maxWidth = maxW
                    }
                )
                qcol.addView(
                    label(m.replyText, 12f).apply {
                        setTextColor(fg)
                        maxLines = 2
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        maxWidth = maxW
                        DictFontPrefs.apply(this, 12f, 13f)
                    }
                )
                quote.addView(qcol)
                bubble.addView(quote, lp(2))
            }

            // ─── کارت واژه از فرهنگ ───
            m.word?.let { w ->
                val card = LinearLayout(this@OfflineTalarActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    background = roundBg(soft, 0, 10)
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    setOnClickListener { openWord(w) }
                }
                // خود واژه همیشه با فونت برنامه تا دبیره‌های باستانی درست دیده شوند
                card.addView(
                    label("📚 " + w.term, 18f, bold = true).apply {
                        setTextColor(fg)
                        typeface = glyphTypeface
                        maxWidth = maxW
                    }
                )
                if (w.meaning.isNotEmpty()) {
                    card.addView(
                        label(w.meaning, 13f).apply {
                            setTextColor(fg)
                            maxWidth = maxW
                            DictFontPrefs.apply(this, 13f, 14.5f)
                        }
                    )
                }
                val meta = listOf(w.lang, w.script).filter { it.isNotEmpty() }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    card.addView(label(meta, 10.5f, secondary = !mine).apply { if (mine) setTextColor(fg) })
                }
                bubble.addView(card, lp(2))
            }

            // ─── متن پیام (فونت برنامه یا گوشی) ───
            if (m.text.isNotEmpty()) {
                bubble.addView(
                    label(withMentions(m.text, mine), 14f).apply {
                        setTextColor(fg)
                        maxWidth = maxW
                        DictFontPrefs.apply(this, 14f, 16f)
                    },
                    lp(2)
                )
                com.example.persianfontkeyboard.translate.TranslateInline.attach(this@OfflineTalarActivity, bubble, m.text, fg, "talar_offline")
            }

            // ─── واکنش‌ها ───
            val counts = OfflineTalarStore.reactionCounts(m.id)
            if (counts.isNotEmpty()) {
                val mineReaction = OfflineTalarStore.myReaction(m.id)
                val chips = WrapLayout(this@OfflineTalarActivity).apply {
                    hSpacing = dp(4)
                    vSpacing = dp(4)
                }
                for ((emoji, n) in counts) {
                    val isMine = emoji == mineReaction
                    chips.addView(
                        TextView(this@OfflineTalarActivity).apply {
                            text = emoji + " " + num(n)
                            textSize = 12f
                            setTextColor(if (mine) fg else textColor())
                            background = roundBg(
                                if (isMine) soft else Color.TRANSPARENT,
                                if (isMine) color(R.attr.appAccent) else color(R.attr.appSecondaryText),
                                12
                            )
                            setPadding(dp(8), dp(2), dp(8), dp(2))
                            // لمس شمارنده: واکنش من همین ایموجی می‌شود (یا برداشته می‌شود)
                            setOnClickListener { react(m, if (isMine) "" else emoji) }
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                bubble.addView(chips, lp(4))
            }

            // ─── ساعت و وضعیت ───
            val relayed = if (m.hop > 0) {
                "  ·  " + AppLang.t("📡 از مسیر ${num(m.hop)} گوشی", "📡 via ${num(m.hop)} phone(s)")
            } else {
                ""
            }
            val saved = if (OfflineTalarStore.isSaved(m.id)) "  ·  🔖" else ""
            // مثل تلگرام: یک تیک = پیام ارسال شد/ذخیره شد، دو تیک = دست‌کم به یک گوشی رسید
            val ticks = if (mine) "  " + (if (OfflineTalarStore.isDelivered(m.id)) "✓✓" else "✓") else ""
            bubble.addView(
                label(TehranTime.time(m.ts) + ticks + relayed + saved, 10f, secondary = !mine).apply {
                    if (mine) {
                        setTextColor(fg)
                        alpha = 0.75f
                    }
                },
                lp(2)
            )
            frame.addView(
                bubble,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { gravity = if (mine) Gravity.END else Gravity.START }
            )
        }
    }
}
