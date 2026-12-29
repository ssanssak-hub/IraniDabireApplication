package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.EffectPlayer
import com.example.persianfontkeyboard.EffectUi
import android.Manifest
import android.app.Activity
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
import android.provider.ContactsContract
import android.provider.Settings
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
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
import java.io.File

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
    private lateinit var sendBtn: android.widget.ImageView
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

    // ─── امکانات تالار آنلاین (همه محلی یا از راه بلوتوث/وای‌فای دایرکت) ───
    private var searchQuery = ""
    private var unreadSince = 0L
    private val scanRoom = registerForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val code = r.contents ?: return@registerForActivityResult
        val pass = code.removePrefix(TalarSecret.QR_PREFIX)
        if (!code.startsWith(TalarSecret.QR_PREFIX) || pass.length < 6) {
            toast(AppLang.t("این QR اتاق خصوصی نیست.", "This isn't a private-room QR."))
        } else joinRoom(pass)
    }
    private val ptt by lazy { TalarPtt(applicationContext) }
    private var pttRecorder: OfflineTalarPcmRecorder? = null
    private lateinit var privateChip: TextView
    private val secretIds = HashSet<String>()
    private var scheduleJob: kotlinx.coroutines.Job? = null
    private lateinit var searchBox: EditText
    private lateinit var pinLabel: TextView
    private lateinit var selBar: LinearLayout
    private lateinit var selCount: TextView
    private lateinit var jumpChip: TextView
    private lateinit var chatFrame: FrameLayout
    private val selected = LinkedHashSet<String>()
    private var userBg: TalarUserBackground.UserBgDrawable? = null
    private val pickBg = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            if (TalarUserBackground.import(this@OfflineTalarActivity, uri)) applyBackground()
            else toast(AppLang.t("این فایل باز نشد.", "Couldn't open this file."))
        }
    }

    /** گروه کوچک دکمه + کنش، برای منوها. */
    private class Act(val label: String, val run: () -> Unit)

    // ─── پیوست‌ها (📎) ───
    private lateinit var views: OfflineTalarAttachViews
    private lateinit var attachMenu: OfflineTalarAttachMenu

    /** انتخابگر فایل سیستم با نوع‌های دلخواه (برای گالری، موسیقی و حافظهٔ داخلی). */
    private class PickDocs : ActivityResultContract<Pair<Array<String>, Boolean>, List<Uri>>() {
        override fun createIntent(context: Context, input: Pair<Array<String>, Boolean>): Intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, input.first)
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, input.second)
            }

        override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
            if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
            val out = ArrayList<Uri>()
            intent.data?.let { out.add(it) }
            val cd = intent.clipData
            if (cd != null) for (i in 0 until cd.itemCount) cd.getItemAt(i).uri?.let { if (it !in out) out.add(it) }
            return out
        }
    }

    private class PickPhone : ActivityResultContract<Unit, Uri?>() {
        override fun createIntent(context: Context, input: Unit): Intent =
            Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)

        override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
            if (resultCode == Activity.RESULT_OK) intent?.data else null
    }

    private var docsCallback: ((List<Uri>) -> Unit)? = null
    private val docsLauncher = registerForActivityResult(PickDocs()) { uris ->
        val cb = docsCallback
        docsCallback = null
        cb?.invoke(uris)
    }

    private var contactCallback: ((String, String) -> Unit)? = null
    private val contactLauncher = registerForActivityResult(PickPhone()) { uri ->
        val cb = contactCallback
        contactCallback = null
        if (uri != null && cb != null) {
            var name = ""
            var phone = ""
            try {
                contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0).orEmpty()
                        phone = c.getString(1).orEmpty()
                    }
                }
            } catch (_: Exception) {
            }
            cb(name, phone)
        }
    }

    private var locationCallback: ((Boolean) -> Unit)? = null
    private val locationLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val cb = locationCallback
        locationCallback = null
        cb?.invoke(res.values.any { it })
    }

    private var micCallback: ((Boolean) -> Unit)? = null
    private val micLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val cb = micCallback
        micCallback = null
        cb?.invoke(ok)
    }

    // مجوزهای صفحه‌های گالری، موسیقی، مخاطب و مکان در منوی 📎
    private var permsCallback: (() -> Unit)? = null
    private val permsLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val cb = permsCallback
        permsCallback = null
        cb?.invoke()
    }

    // دوربین (خانهٔ اول شبکه): عکس یا فیلم. CAMERA در مانیفست هست، پس پیش از باز کردن دوربین باید مجوزش گرفته شود
    private class CaptureVideoLimited : ActivityResultContract<Uri, Boolean>() {
        override fun createIntent(context: Context, input: Uri): Intent =
            Intent(android.provider.MediaStore.ACTION_VIDEO_CAPTURE)
                .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, input)
                // فیلم باید زیر سقف حجم فایل تالار بماند؛ بیشتر برنامه‌های دوربین این سقف را رعایت می‌کنند
                .putExtra(android.provider.MediaStore.EXTRA_SIZE_LIMIT, OfflineTalarProtocol.MAX_FILE_BYTES - 512L * 1024)

        override fun parseResult(resultCode: Int, intent: Intent?): Boolean = resultCode == Activity.RESULT_OK
    }

    private var cameraCallback: ((Uri?) -> Unit)? = null
    private var cameraUri: Uri? = null
    private var cameraWantsVideo = false

    private fun cameraDone(ok: Boolean) {
        val cb = cameraCallback
        val u = cameraUri
        cameraCallback = null
        cameraUri = null
        cb?.invoke(if (ok) u else null)
    }

    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> cameraDone(ok) }
    private val videoLauncher = registerForActivityResult(CaptureVideoLimited()) { ok -> cameraDone(ok) }
    // دوربین برنامه با شکل (دایره، ستاره، …)
    private var shapedCallback: ((File?, Int) -> Unit)? = null
    private val shapedLauncher = registerForActivityResult(OfflineTalarCameraActivity.Contract()) { r ->
        val cb = shapedCallback
        shapedCallback = null
        cb?.invoke(r?.first, r?.second ?: 0)
    }

    private val cameraPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchCamera(cameraWantsVideo) else cameraDone(false)
    }

    private fun launchCamera(video: Boolean) {
        try {
            val dir = File(cacheDir, "talar_cam").apply { mkdirs() }
            val old = System.currentTimeMillis() - 10 * 60 * 1000L
            dir.listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
            val f = File(dir, (if (video) "VID_" else "IMG_") + System.currentTimeMillis() + (if (video) ".mp4" else ".jpg"))
            val u = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            cameraUri = u
            if (video) videoLauncher.launch(u) else cameraLauncher.launch(u)
        } catch (_: Throwable) {
            cameraDone(false)
        }
    }

    private fun askMic(cb: (Boolean) -> Unit) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) cb(true)
        else {
            micCallback = cb
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    /** پنل میکروفون مثل تلگرام: ضبط، تبدیل زندهٔ گفتار به متن، و ارسال فقط متن، فقط وویس یا هر دو (وویس با متنش به‌صورت شرح). */
    private val voiceSheet: OfflineTalarVoiceSheet by lazy {
        OfflineTalarVoiceSheet(
            act = this,
            askMicPerm = { cb -> askMic(cb) },
            sendVoice = { att, caption -> sendAttachment(att, caption, clearBox = false) },
            sendText = { t -> sendPlainText(t) }
        )
    }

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

        views = OfflineTalarAttachViews(this, { scheduleReload() }) { id -> nickFor(id) }
        attachMenu = OfflineTalarAttachMenu(
            act = this,
            pickDocs = { mimes, multiple, cb ->
                docsCallback = cb
                docsLauncher.launch(mimes to multiple)
            },
            pickContact = { cb ->
                contactCallback = cb
                contactLauncher.launch(Unit)
            },
            askLocationPerm = { cb ->
                if (OfflineTalarMedia.hasLocationPermission(this)) cb(true)
                else {
                    locationCallback = cb
                    locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            },
            askMicPerm = { cb ->
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) cb(true)
                else {
                    micCallback = cb
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            composerText = { box.text.toString() },
            send = { att, caption -> sendAttachment(att, caption) },
            askPerms = { perms, cb ->
                permsCallback = cb
                permsLauncher.launch(perms)
            },
            takeMedia = { video, cb ->
                cameraCallback = cb
                cameraWantsVideo = video
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera(video)
                else cameraPermLauncher.launch(Manifest.permission.CAMERA)
            },
            openVoice = { voiceSheet.show() },
            recordShaped = { cb ->
                shapedCallback = cb
                shapedLauncher.launch(Unit)
            }
        )

        addBarAction("🔍") { toggleSearch() }
        addBarAction("#") {
            ChatTags.show(this, items.map { it.text }) { tag ->
                if (searchBox.visibility != View.VISIBLE) toggleSearch()
                searchBox.setText(tag)
            }
        }
        addBarAction("🧾") {
            ChatSummary.show(this, unreadSince, items.filter { it.id !in secretIds && it.text.isNotEmpty() }
                .map { it.ts to (displayNick(it.nick, it.senderId) + ": " + it.text) })
        }
        addBarAction("🖼") { backgroundMenu() }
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

        // ─── جستجو، پین و انتخاب چندتایی ───
        searchBox = input(AppLang.t("جستجو در پیام‌ها…", "Search messages…"), 1).apply {
            visibility = android.view.View.GONE
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                override fun afterTextChanged(e: Editable?) {
                    searchQuery = e?.toString()?.trim().orEmpty()
                    reload(scroll = false)
                }
            })
        }
        root.addView(searchBox, LinearLayout.LayoutParams(-1, -2))
        pinLabel = label("", 12f).apply {
            visibility = android.view.View.GONE
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setOnClickListener { pins().lastOrNull()?.let { jumpTo(it) } }
            setOnLongClickListener { pins().lastOrNull()?.let { togglePin(it) }; true }
        }
        root.addView(pinLabel, LinearLayout.LayoutParams(-1, -2))
        selBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = android.view.View.GONE
            setPadding(dp(12), dp(4), dp(12), dp(4))
        }
        selCount = label("", 13f, bold = true)
        selBar.addView(selCount, LinearLayout.LayoutParams(0, -2, 1f))
        selBar.addView(smallAction("📋") { copySelected() })
        selBar.addView(smallAction("🔖") {
            selectedMessages().forEach { OfflineTalarStore.save(it) }
            toast(AppLang.t("ذخیره شد.", "Saved."))
            clearSelection()
        })
        selBar.addView(smallAction("🗑") {
            selected.forEach { OfflineTalarStore.delete(it) }
            clearSelection()
        })
        selBar.addView(smallAction("✕") { clearSelection() })
        root.addView(selBar, LinearLayout.LayoutParams(-1, -2))

        // ─── فهرست پیام‌ها ───
        val frame = FrameLayout(this)
        chatFrame = frame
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
        jumpChip = label("⬇ " + AppLang.t("پیام جدید", "New message"), 12f, bold = true).apply {
            visibility = android.view.View.GONE
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 14)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            setOnClickListener {
                visibility = android.view.View.GONE
                if (items.isNotEmpty()) rv.scrollToPosition(items.size - 1)
            }
        }
        frame.addView(jumpChip, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(8) })
        setupSwipeToReply()
        applyBackground()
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
                override fun afterTextChanged(e: Editable?) {
                    // پیش از این متنِ بلند بی‌صدا بریده می‌شد؛ حالا کاربر خبردار می‌شود
                    if (e != null && e.length >= OfflineTalarProtocol.MAX_TEXT) {
                        toast(AppLang.t("به سقف طول پیام رسیدید؛ ادامهٔ متن را جدا بفرستید.", "You reached the message length limit; send the rest separately."))
                    }
                }
            })
        }
        // دکمهٔ گردِ ارسال با آیکون هواپیمای کاغذی (مثل تلگرام)
        sendBtn = SendIconButton.create(this).apply {
            contentDescription = AppLang.t("ارسال", "Send")
            setOnClickListener { onSend() }
            setOnLongClickListener { showSendMenu(this); true }
        }
        // ایموجی، استیکر و گیف (مثل تالار آنلاین)
        com.example.persianfontkeyboard.EmojiText.attachLive(box)
        inputRow.addView(TextView(this).apply {
            text = "😊"
            textSize = 20f
            gravity = Gravity.CENTER
            contentDescription = AppLang.t("ایموجی، استیکر و گیف", "Emoji, stickers and GIFs")
            setOnClickListener {
                com.example.persianfontkeyboard.EmojiPicker.show(
                    this@OfflineTalarActivity, box,
                    allowCustom = true,
                    onSticker = { onSend() },
                    onGif = { f -> sendGif(f) }
                )
            }
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        inputRow.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // موتور تبدیل صدا به متن و موتور گفتار (همان آیکون‌های بالای ویرایشگر اصلی)
        inputRow.addView(VoiceInputButtons.micButton(this, 36) { voiceSheet.show() }.apply {
            // نگه‌داشتن: همان دیکته‌کردن قبلی داخل کادر نوشتن
            setOnLongClickListener {
                com.example.persianfontkeyboard.SpeechQuick.listen(this@OfflineTalarActivity, speechInput) { VoiceInputButtons.insertAtCursor(box, it) }
                true
            }
        })
        inputRow.addView(VoiceInputButtons.speakButton(this, box, 36))
        inputRow.addView(com.example.persianfontkeyboard.translate.TranslateQuick.button(this, box, "talar_offline", 36))
        inputRow.addView(attachButton())
        inputRow.addView(
            sendBtn,
            LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(8) }
        )
        composer.addView(inputRow, lp(4))
        composer.addView(extrasRow(), lp(4))
        root.addView(composer, LinearLayout.LayoutParams(-1, -2))

        applyFonts()
        ChatDrafts.restore(box, "offline")
        reload(scroll = true)
        resumeIfJoined()
        updateStatus()
    }

    override fun onStart() {
        super.onStart()
        // صفحه جلوی چشم است: اعلان‌های این تالار برداشته می‌شوند و تا بسته شدن صفحه اعلان تازه نمی‌آید
        TalarScreen.offlineVisible = true
        unreadSince = ChatSummary.lastSeen(this, TalarHall.OFFLINE)
        ChatReminders.rearm(this)
        scheduleJob?.cancel()
        scheduleJob = lifecycleScope.launch {
            while (true) {
                TalarScheduler.fireDue(this@OfflineTalarActivity)
                kotlinx.coroutines.delay(20_000L)
            }
        }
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
        ChatSummary.markSeen(this, TalarHall.OFFLINE)
        // در اتاق خصوصی پیش‌نویس روی گوشی نوشته نمی‌شود
        ChatDrafts.save(this, "offline", if (TalarSecret.isOn) "" else box.text.toString())
        scheduleJob?.cancel()
        pttRecorder?.stop()
        pttRecorder = null
        ptt.clear()
        TalarAlarm.stop()
        OfflineTalarEngine.removeListener(this)
        TalarAudio.stop()
        super.onStop()
    }

    override fun onDestroy() {
        // اگر کاربر هنوز به تالار پیوسته است، سرویس پس‌زمینه ([TalarBackgroundService]) آن را روشن نگه می‌دارد؛
        // رادیو فقط وقتی خاموش می‌شود که دیگر پیوسته نباشد
        if (isFinishing) TalarSecret.leave()
        if (isFinishing && !TalarBackgroundService.wantsOffline(this)) OfflineTalarEngine.stop()
        if (::views.isInitialized) views.release()
        if (speakingMsg != null) com.example.persianfontkeyboard.SpeechQuick.stop()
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
        if (msg.senderId != myId && msg.fx.isNotEmpty() && EffectPlayer.autoEnabled(this) &&
            !OfflineTalarStore.isBlocked(msg.senderId) &&
            System.currentTimeMillis() - msg.ts < com.example.persianfontkeyboard.MessageEffects.AUTO_WINDOW_MS
        ) EffectPlayer.play(this, msg.fx)
        ptt.onMessage(msg, myId)
        TalarAlarm.onMessage(this, msg)
        if (TalarAlarm.isEmergency(msg) && msg.senderId != myId) showEmergency(msg)
        val atBottom = items.isEmpty() || lm.findLastVisibleItemPosition() >= items.size - 2
        reload(scroll = atBottom || msg.senderId == myId)
        if (!atBottom && msg.senderId != myId) jumpChip.visibility = android.view.View.VISIBLE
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

    override fun onMessageEdited(msg: OfflineMsg) {
        reload(scroll = false)
    }

    override fun onState(changed: List<OfflineState>) {
        scheduleReload()
    }

    override fun onFileProgress(fid: String, done: Long, total: Long) {
        views.onProgress(fid, done, total)
        scheduleReload()
    }

    override fun onFileReady(fid: String) {
        views.onFileEnd(fid)
        ptt.playNext()
        scheduleReload()
    }

    override fun onFileFailed(fid: String) {
        views.onFileEnd(fid)
        toast(AppLang.t("دریافت فایل ناموفق بود؛ دوباره «دریافت» را بزنید.", "Receiving the file failed; tap “Download” again."))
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
        secretIds.clear()
        items = OfflineTalarStore.all().map { raw ->
            if (TalarSecret.isSecret(raw.text)) secretIds.add(raw.id)
            TalarSecret.view(raw)
        }.filter { m ->
            !OfflineTalarStore.isBlocked(m.senderId) && (searchQuery.isEmpty() ||
                m.text.contains(searchQuery, true) || m.nick.contains(searchQuery, true) ||
                m.att?.name?.contains(searchQuery, true) == true)
        }
        refreshPinBar()
        adapter.notifyDataSetChanged()
        emptyLabel.visibility = if (items.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        if (scroll && items.isNotEmpty()) rv.scrollToPosition(items.size - 1)
    }

    /** نگه‌داشتن دکمهٔ ارسال (مثل تلگرام): زمان‌بندی، بازنویسی با هوش مصنوعی، ترجمه و افکت متحرک. */
    private fun showSendMenu(anchor: View) {
        SendHoldMenu.show(this, anchor, listOf(
            SendHoldMenu.Item(AppLang.t("⏰ ارسال زمان‌بندی‌شده", "⏰ Schedule message")) {
                TalarScheduler.show(this, TalarHall.OFFLINE, box.text.toString(), prepare = { protect(it) }) { box.setText("") }
            },
            SendHoldMenu.Item(AppLang.t("✨ بازنویسی با هوش مصنوعی", "✨ Rewrite with AI")) {
                AiRewriteSheet.show(this, box.text.toString(), "talar_offline", { box.setText(it) }, { box.setText(it); onSend() })
            },
            SendHoldMenu.Item(AppLang.t("🌐 ترجمه پیش از ارسال", "🌐 Translate before sending")) {
                com.example.persianfontkeyboard.translate.TranslateQuick.openSheet(this, box.text.toString(), "talar_offline", box)
            },
            SendHoldMenu.Item(AppLang.t("𐭯 تبدیل به دبیرهٔ ایرانی", "𐭯 Iranian script")) {
                ScriptSend.show(this, box.text.toString()) { box.setText(it) }
            },
            SendHoldMenu.Item(AppLang.t("🖼 ساخت کارت تصویری", "🖼 Make an image card")) {
                MessageCard.show(this, box.text.toString()) { att ->
                    if (sendAttachment(att, "", clearBox = false) == OfflineTalarEngine.SendResult.OK) box.setText("")
                    else toast(AppLang.t("ارسال نشد؛ به تالار پیوسته‌اید؟", "Not sent; have you joined the hall?"))
                }
            },
            SendHoldMenu.Item(AppLang.t("🎉 ارسال با افکت متحرک", "🎉 Send with animated effect")) {
                EffectUi.pickEffect(this, "") { fx ->
                    if (box.text.isNullOrBlank() && pendingWord == null) {
                        toast(AppLang.t("اول متن پیام را بنویسید.", "Write the message first."))
                    } else onSend(fx)
                }
            }
        ))
    }

    private fun onSend(fx: String = "") {
        val text = box.text.toString()
        val ids = pendingMentions.filter { text.contains(it.key) }.values.toList()
        val out = protect(text) ?: return
        when (OfflineTalarEngine.send(out, replyTo, ids, pendingWord, fx = fx)) {
            OfflineTalarEngine.SendResult.OK -> {
                if (fx.isNotEmpty()) EffectPlayer.play(this, fx)
                box.setText("")
                pendingMentions.clear()
                clearReply()
                clearWord()
            }
            OfflineTalarEngine.SendResult.EMPTY, OfflineTalarEngine.SendResult.NO_PEERS -> {}
            OfflineTalarEngine.SendResult.TOO_FAST ->
                toast(AppLang.t("کمی آهسته‌تر بفرستید.", "Please send a bit slower."))
            OfflineTalarEngine.SendResult.NOT_RUNNING ->
                toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
        }
    }

    /** فرزندان حباب باید هم‌عرض محتوای خود باشند؛ MATCH_PARENT متن را به عرض آیکون‌ها می‌برید. */
    private fun wrapLp(top: Int) = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(top) }

    /** دکمهٔ 📎 کنار آیکون ترجمه. */
    private fun attachButton(): TextView = TextView(this).apply {
        text = "📎"
        textSize = 20f
        gravity = Gravity.CENTER
        contentDescription = AppLang.t("پیوست (عکس، فایل، مکان، نظرسنجی و ...)", "Attach (photo, file, location, poll, …)")
        layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        setOnClickListener { attachMenu.show() }
    }

    /** نام نمایشی یک دستگاه از روی پیام‌های دیده‌شده. */
    private fun nickFor(id: String): String {
        if (id == myId) return myNick.ifBlank { displayNick("", id) }
        val nick = items.lastOrNull { it.senderId == id }?.nick.orEmpty()
        return displayNick(nick, id)
    }

    /** فرستادن یک پیوست (و شرح اختیاری) از منوی 📎؛ پاسخ و @منشن به پیام اول می‌چسبد. */
    private fun sendAttachment(att: OfflineAttach, caption: String, clearBox: Boolean = true): OfflineTalarEngine.SendResult {
        if (TalarSecret.isOn) {
            toast(AppLang.t("در اتاق خصوصی فقط متن فرستاده می‌شود؛ برای پیوست از اتاق خارج شوید.", "The private room is text only; leave it to send attachments."))
            return OfflineTalarEngine.SendResult.EMPTY
        }
        val ids = pendingMentions.filter { caption.contains(it.key) }.values.toList()
        val r = OfflineTalarEngine.send(caption, replyTo, ids, null, att)
        if (r == OfflineTalarEngine.SendResult.OK) {
            if (clearBox && caption.isNotBlank()) box.setText("")
            pendingMentions.clear()
            clearReply()
        }
        return r
    }

    /** پیام متنیِ ساده (مثلاً متنِ ساخته‌شده از گفتار) بدون دست‌زدن به کادر نوشتن. */
    private fun sendPlainText(text: String): OfflineTalarEngine.SendResult {
        val ids = pendingMentions.filter { text.contains(it.key) }.values.toList()
        val out = protect(text) ?: return OfflineTalarEngine.SendResult.EMPTY
        val r = OfflineTalarEngine.send(out, replyTo, ids, null)
        if (r == OfflineTalarEngine.SendResult.OK) {
            pendingMentions.clear()
            clearReply()
        }
        return r
    }

    /** پیام متنیِ خودم ← وویس (ویرایش پیام برای همه)؛ متن اصلی اختیاری همراهش می‌ماند. */
    private fun confirmTextToVoice(m: OfflineMsg) {
        if (m.id in secretIds) {
            toast(AppLang.t("پیام خصوصی به وویس تبدیل نمی‌شود، چون صدا رمز نمی‌شود.", "A private message can't become a voice message: audio isn't encrypted."))
            return
        }
        val keep = CheckBox(this).apply {
            text = AppLang.t("متن اصلی هم همراه وویس بماند و نشان داده شود", "Keep the original text with the voice message")
            isChecked = OfflineTalarStore.sendOriginalWithVoice()
            setTextColor(textColor())
            textSize = 13f
        }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(4))
            addView(label(AppLang.t(
                "این پیام با موتور گفتار فرهنگ واژگان به وویس تبدیل می‌شود و پیام شما برای همه به وویس ویرایش می‌شود. وویس مثل هر وویس دیگر می‌تواند به متن تبدیل یا ترجمه شود.",
                "The message is turned into a voice message with the dictionary's speech engine and your message is edited into a voice message for everyone. Like any voice message it can be converted to text or translated."
            ), 12.5f))
            addView(keep, lp(8))
        }
        AlertDialog.Builder(this)
            .setTitle("🔊 " + AppLang.t("تبدیل به وویس", "Convert to voice"))
            .setView(col)
            .setPositiveButton(AppLang.t("تبدیل و ویرایش", "Convert and edit")) { _, _ -> runTextToVoice(m, keep.isChecked) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    @Suppress("DEPRECATION")
    private fun runTextToVoice(m: OfflineMsg, keepOriginal: Boolean) {
        OfflineTalarStore.setSendOriginalWithVoice(keepOriginal)
        val wait = android.app.ProgressDialog(this).apply {
            setMessage(AppLang.t("در حال ساخت وویس…", "Creating the voice message…"))
            setCancelable(false)
            show()
        }
        OfflineTalarMedia.textToVoice(this, m.text) { prepared, error ->
            try { wait.dismiss() } catch (_: Exception) { }
            if (prepared == null) {
                toast(error ?: AppLang.t("ساخت وویس ناموفق بود.", "Creating the voice message failed."))
                return@textToVoice
            }
            // متن اصلی روی همین گوشی همیشه می‌ماند (برای ترجمه و نمایش)، حتی اگر همراه وویس فرستاده نشود
            OfflineTalarStore.setDerived(m.id, OfflineTalarStore.derived(m.id).copy(transcript = m.text))
            when (OfflineTalarEngine.edit(m.id, if (keepOriginal) m.text else "", prepared.att)) {
                OfflineTalarEngine.SendResult.OK -> {
                    reload(scroll = false)
                    toast(AppLang.t("پیام به وویس تبدیل شد.", "The message is now a voice message."))
                }
                OfflineTalarEngine.SendResult.TOO_FAST -> toast(AppLang.t("کمی آهسته‌تر.", "A bit slower."))
                OfflineTalarEngine.SendResult.NOT_RUNNING -> toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
                else -> toast(AppLang.t("ویرایش ممکن نشد.", "Couldn't edit the message."))
            }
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
        replyTo = OfflineTalarStore.find(m.id) ?: m // نقل‌قول از نسخهٔ رمزشده ساخته شود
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
        // متن پیام خصوصی روی گوشی ذخیره نمی‌شود (نه کارت، نه یادآوری)
        if (m.text.isNotEmpty() && m.id !in secretIds) {
            acts += Act(AppLang.t("🖼 کارت تصویری", "🖼 Image card")) { MessageCard.show(this, m.text) }
            acts += Act(AppLang.t("🔔 یادم بینداز", "🔔 Remind me")) { ChatReminders.pick(this, TalarHall.OFFLINE, m.text) }
        }
        if (mine && m.text.isNotEmpty()) acts += Act(AppLang.t("✏️ ویرایش", "✏️ Edit")) { editMessage(m) }
        acts += Act(if (m.id in pins()) AppLang.t("📍 برداشتن پین", "📍 Unpin") else AppLang.t("📌 پین (روی این گوشی)", "📌 Pin (on this phone)")) { togglePin(m.id) }
        acts += Act(AppLang.t("☑ انتخاب (چند پیام)", "☑ Select (multiple)")) { toggleSelect(m.id) }
        if (m.text.isNotEmpty()) {
            acts += Act(AppLang.t("📋 کپی متن", "📋 Copy text")) {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("message", m.text))
                toast(AppLang.t("کپی شد.", "Copied."))
            }
        }
        m.att?.takeIf { it.hasFile }?.let { a ->
            val f = OfflineTalarFiles.get(this, a.fid)
            if (f != null) {
                acts += Act(AppLang.t("💾 ذخیره در گوشی", "💾 Save to phone")) {
                    val where = OfflineTalarMedia.saveToDevice(this, f, a)
                    toast(if (where != null) AppLang.t("ذخیره شد: ", "Saved: ") + where else AppLang.t("ذخیره ناموفق بود.", "Saving failed."))
                }
                if (a.kind == AttachKind.VIDEO) {
                    acts += Act(AppLang.t("🎬 استودیو فیلم: پخش زنده، زیرنویس و دوبله", "🎬 Video studio: live play, subtitles and dubbing")) {
                        OfflineTalarVideoHub.showHub(this, f, a)
                    }
                }
                if (!OfflineTalarProtocol.isRiskyFile(a.name, a.mime)) {
                    acts += Act(AppLang.t("↗ اشتراک‌گذاری با برنامه‌های دیگر", "↗ Share with other apps")) { OfflineTalarMedia.share(this, f, a) }
                }
            } else {
                acts += Act(AppLang.t("⬇ دریافت فایل", "⬇ Download file")) {
                    if (OfflineTalarEngine.requestFile(a.fid)) {
                        toast(AppLang.t("درخواست دریافت فرستاده شد.", "Download requested."))
                        scheduleReload()
                    } else {
                        toast(AppLang.t("هیچ گوشی‌ای وصل نیست.", "No phone is connected."))
                    }
                }
            }
        }
        if (m.att == null && m.text.isNotEmpty()) {
            acts += Act(AppLang.t("🔊 خواندن با صدا (با هایلایت کلمه)", "🔊 Read aloud (with word highlight)")) { speakMessage(m, mine) }
            if (mine) acts += Act(AppLang.t("🎙 تبدیل به وویس (ویرایش پیام)", "🎙 Convert to voice (edit message)")) { confirmTextToVoice(m) }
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
                OfflineTalarStore.save(OfflineTalarStore.find(m.id) ?: m)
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

    /** منوی واکنش مثل تلگرام: ردیف ثابت و ردیف متحرک (با پخش تمام‌صفحه)، و فهرست واکنش‌دهنده‌ها. */
    private fun showReactionPicker(m: OfflineMsg) {
        if (!OfflineTalarEngine.isRunning()) {
            toast(AppLang.t("برای واکنش اول به تالار بپیوندید.", "Join the hall first to react."))
            return
        }
        val anchor = msgTextViews[m.id]?.get()?.takeIf { it.isAttachedToWindow } ?: rv
        val cur = OfflineTalarStore.myReaction(m.id)
        val fixed = OfflineTalarProtocol.fixedReaction(cur)
        val anim = OfflineTalarProtocol.animReaction(cur)
        fun pickFixed(e: String) = react(m, OfflineTalarProtocol.joinReaction(if (e == fixed) "" else e, anim))
        fun pickAnim(e: String) {
            if (e != anim) EffectPlayer.play(this, e)
            react(m, OfflineTalarProtocol.joinReaction(fixed, if (e == anim) "" else e))
        }
        val all = OfflineTalarProtocol.REACTIONS
        TalarMessageMenu.show(this, anchor, m.senderId == myId, TalarMessageMenu.Spec(
            reactions = all.take(6),
            myReaction = fixed,
            animReactions = listOf("🔥", "❤️", "🎉", "😂", "🤩", "👍"),
            myAnimReaction = anim,
            hint = null,
            onReact = { pickFixed(it) },
            onReactAnim = { pickAnim(it) },
            onMore = { EffectUi.pickReaction(this, all) { e -> if (e in all) pickFixed(e) else toast(AppLang.t("در تالار آفلاین فقط واکنش‌های همین فهرست فرستاده می‌شود.", "Only the listed reactions can be sent offline.")) } },
            onKindSettings = {
                EffectPlayer.setAutoEnabled(this, !EffectPlayer.autoEnabled(this))
                toast(if (EffectPlayer.autoEnabled(this)) AppLang.t("پخش خودکار افکت روشن شد.", "Effect autoplay on.") else AppLang.t("پخش خودکار افکت خاموش شد.", "Effect autoplay off."))
            },
            items = listOf(
                TalarMessageMenu.Item(AppLang.t("👥 فهرست واکنش‌ها", "👥 Who reacted")) { showReactors(m) },
                TalarMessageMenu.Item(AppLang.t("↩️ نوشتن پاسخ", "↩️ Write a reply")) { setReply(m) }
            )
        ))
    }

    private fun showReactors(m: OfflineMsg) {
        val lines = OfflineTalarStore.reactionsFor(setOf(m.id))
            .filter { it.emoji.isNotEmpty() && !OfflineTalarStore.isBlocked(it.senderId) }
            .map { r ->
                listOf(OfflineTalarProtocol.fixedReaction(r.emoji), OfflineTalarProtocol.animReaction(r.emoji))
                    .filter { it.isNotEmpty() }.joinToString(" ") + "  " + nickFor(r.senderId)
            }
        if (lines.isEmpty()) {
            toast(AppLang.t("هنوز واکنشی نیست.", "No reactions yet."))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("واکنش‌ها", "Reactions"))
            .setItems(lines.toTypedArray(), null)
            .setPositiveButton(AppLang.t("نوشتن پاسخ", "Reply")) { _, _ -> setReply(m) }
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
            TalarSecret.reveal(m.text).ifEmpty { m.att?.let { OfflineTalarProtocol.attachLabel(it, !AppLang.isEnglish) } ?: m.word?.let { "📚 " + it.term }.orEmpty() }, 90
        )

    private fun showSaved() {
        val list = OfflineTalarStore.saved().map { TalarSecret.view(it) }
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
            AppLang.t("ℹ️ راهنما و حریم خصوصی", "ℹ️ Help and privacy"),
            onOff(AppLang.t("📝 نمایش متن اصلی زیر وویسِ ساخته‌شده از متن", "📝 Show the original text under text-made voice messages"), OfflineTalarStore.showOriginal()),
            onOff(AppLang.t("🌐 نمایش ترجمه‌ها", "🌐 Show translations"), OfflineTalarStore.showTranslation()),
            onOff(AppLang.t("🔤 ترجمهٔ خودکار پس از «تبدیل صدا به متن»", "🔤 Auto-translate after “speech to text”"), OfflineTalarStore.autoTranslateAfterStt()),
            onOff(AppLang.t("📥 دریافت خودکار فایل‌های کوچک (تا ۸ مگابایت)", "📥 Auto-receive small files (up to 8 MB)"), OfflineTalarStore.autoFiles())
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
                    5 -> { OfflineTalarStore.setShowOriginal(!OfflineTalarStore.showOriginal()); adapter.notifyDataSetChanged(); showSettings() }
                    6 -> { OfflineTalarStore.setShowTranslation(!OfflineTalarStore.showTranslation()); adapter.notifyDataSetChanged(); showSettings() }
                    7 -> { OfflineTalarStore.setAutoTranslateAfterStt(!OfflineTalarStore.autoTranslateAfterStt()); showSettings() }
                    8 -> { OfflineTalarStore.setAutoFiles(!OfflineTalarStore.autoFiles()); showSettings() }
                    else -> {}
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun onOff(label: String, on: Boolean): String = label + ": " + if (on) AppLang.t("روشن ✅", "On ✅") else AppLang.t("خاموش ⬜", "Off ⬜")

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
                    "• 📎 کنار آیکون ترجمه: گالری، فایل (پوشهٔ برنامه، گالری، حافظهٔ داخلی)، مکان، مقاله، مخاطب، موسیقی، چک‌لیست، نظرسنجی و وویس؛ بالای صفحه عکس‌ها و ویدیوهای اخیر با دوربین (عکس یا فیلم) هست. فایل‌ها با وای‌فای دایرکت/بلوتوث می‌روند؛ تا ${num(30)} مگابایت، و فایل‌های بزرگ‌تر از ${num(8)} مگابایت فقط با «دریافت» می‌آیند (باید گوشی دارندهٔ فایل در برد باشد).\n" +
                    "• 📊 نظرسنجی (در 📎): مثل تلگرام با پرسش، تا ${num(20)} گزینه، رأی ناشناس، چند پاسخ و حالت آزمون (گزینهٔ درست و توضیح). بیشتر از تلگرام: چند پاسخ درست، سقف تعداد پاسخ، مهلت (۱ ساعت تا ۷ روز)، رأی قطعی، پنهان‌بودن نتیجه تا رأی‌دادن، ترتیب تصادفی، و «پایان نظرسنجی» برای فرستنده. در چندپاسخی پس از انتخاب «رأی دادن» را بزنید.\n" +
                    "• 🎙 میکروفون: صدا ضبط می‌شود و می‌توانید فقط متنِ گفتار، فقط وویس، یا هر دو را بفرستید. در «فقط متن» و «هر دو» گفتارتان هم‌زمان با ضبط، همان لحظه به متن تبدیل می‌شود (با موتور انتخاب‌شده در «موتور تبدیل صدا به متن»؛ کلمهٔ در حال گفته‌شدن مثل زیرنویس زندهٔ استودیو فیلم هایلایت می‌شود و با ✨ یا «تنظیمات دوبله و ترجمه» خاموش و روشن می‌شود). «هر دو»: وویس با متنش به‌صورت شرح (کپشن) وویس فرستاده می‌شود. متن پیش از ارسال قابل ویرایش است. نگه‌داشتن میکروفون: دیکته‌کردن داخل کادر نوشتن.\n" +
                    "• 🎬 فیلم: در 📎 دوربین (خانهٔ اول) › «فیلم با شکل» با دوربین برنامه تا ۶۰ ثانیه فیلم می‌گیرد؛ پیش از ارسال شکل را انتخاب کنید (دایره، مربع، مربع گرد، مثلث، لوزی، پنج‌ضلعی، شش‌ضلعی، هشت‌ضلعی، ستاره، قلب) و گیرنده فیلم را در همان شکل می‌بیند. زدن روی هر فیلم آن را در «پخش زنده فیلم» باز می‌کند، و «🎬 استودیو فیلم» (یا نگه‌داشتن روی پیام) زیرنویس، دوبله، زیرنویس خودکار و شبکه‌های تلویزیونی و رادیویی را در دسترس می‌گذارد.\n" +
                    "• روی وویس و موسیقی دو آیکون هست: میکروفون = تبدیل صدا به متن (موتور فرهنگ واژگان)، ترجمه = موتور ترجمهٔ فرهنگ واژگان. متن و ترجمه فقط روی گوشی شما می‌مانند و نمایششان اختیاری است (تنظیمات).\n" +
                    "• 🔊 روی پیام متنی آن را با صدا می‌خواند و کلمهٔ در حال خواندن را روی خود متن هایلایت می‌کند (لمس دوباره = توقف). «تبدیل به وویس» (ویرایش پیام برای همه) در منوی نگه‌داشتن پیام خودتان است.\n" +
                    "• 🎙 روی وویس یا موسیقیِ در حال پخش: متن همان لحظه هم‌زمان با صدا نوشته و کلمهٔ در حال گفته‌شدن هایلایت می‌شود و زیر فایل می‌ماند؛ اگر پخش نشود، فقط متن کل فایل ساخته می‌شود.\n" +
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
                    "• 📎 next to the translate icon: gallery, file (app folder, gallery, internal storage), location, article, contact, music, checklist, poll and voice; recent photos and videos plus the camera (photo or video) are at the top. Files travel over Wi-Fi Direct/Bluetooth, up to ${num(30)} MB; files over ${num(8)} MB arrive only when you tap “Download” (a phone that has the file must be in range).\n" +
                    "• 📊 Poll (in 📎): like Telegram, with a question, up to ${num(20)} options, anonymous voting, multiple answers and quiz mode (right answer + explanation). More than Telegram: several right answers, an answer limit, a deadline (1 hour to 7 days), final votes, results hidden until you vote, shuffled options, and “Stop poll” for the sender. With multiple answers, pick options then tap “Vote”.\n" +
                    "• 🎙 Microphone: records your voice and lets you send only the speech as text, only the voice, or both. In “Text only” and “Both” your speech is turned into text live while you record (with the engine chosen in the Speech-to-text engine; the word being spoken is highlighted like the live subtitles in Video studio, and ✨ or the Dubbing & translation settings turn that on/off). “Both” sends the voice with its text as the voice caption. The text can be edited before sending. Long-press the microphone to dictate into the message box.\n" +
                    "• 🎬 Video: in 📎 camera (first tile) › “Shaped video” records up to 60 s with the app camera; pick the shape before sending (circle, square, rounded square, triangle, diamond, pentagon, hexagon, octagon, star, heart) and the receiver sees it in that shape. Tapping any video opens it in Live Movie, and “🎬 Video studio” (or long-pressing the message) gives you subtitles, dubbing, auto subtitles and the TV and radio channels.\n" +
                    "• Voice and music messages have two icons: microphone = speech to text (the dictionary's engine), translate = the dictionary's translation engine. Text and translation stay on your phone and showing them is optional (Settings).\n" +
                    "• 🔊 on a text message reads it aloud and highlights the word being read in the text itself (tap again to stop). “Convert to voice” (edits the message for everyone) is in the long-press menu of your own message.\n" +
                    "• 🎙 on a voice message or song that is playing: the text is written live along with the sound and the word being spoken is highlighted; it stays under the file. If it isn't playing, only the full text of the file is made.\n" +
                    "• The hall is public: anyone in range sees messages and nicknames. Senders aren't verified and nicknames can be faked; don't share personal information.\n" +
                    "• Messages are stored on phones only and never go to a server. Only Android phones with Google services are supported."
            )
        )
    }

    // ------------------------------------------------------------------ خواندن پیام با صدا + هایلایت کلمه

    private var speakingMsg: OfflineMsg? = null
    private var speakingMine = false
    private var speakingWord = -1
    private val msgTextViews = HashMap<String, java.lang.ref.WeakReference<TextView>>()

    /**
     * پیام را با «موتور گفتار» می‌خواند و کلمهٔ در حال خوانده‌شدن را روی خود متن پیام هایلایت می‌کند
     * (همان هایلایت «تنظیمات دوبله و ترجمه»؛ اگر آن‌جا برای متن اصلی خاموش باشد فقط خوانده می‌شود).
     * لمس دوبارهٔ همان پیام، خواندن را قطع می‌کند.
     */
    private fun speakMessage(m: OfflineMsg, mine: Boolean) {
        if (speakingMsg?.id == m.id) {
            com.example.persianfontkeyboard.SpeechQuick.stop()
            return
        }
        restoreSpeaking()
        speakingMsg = m
        speakingMine = mine
        speakingWord = -1
        val highlight = com.example.persianfontkeyboard.translate.LiveTranslateSettings.highlightEnabled(this) &&
            com.example.persianfontkeyboard.translate.WordHighlight.applies(
                com.example.persianfontkeyboard.translate.LiveTranslateSettings.highlightMode(this), true
            )
        com.example.persianfontkeyboard.SpeechQuick.speakHighlighted(
            this, com.example.persianfontkeyboard.SpeechQuick.chatSafe(m.text),
            onWord = { idx ->
                if (speakingMsg?.id == m.id) {
                    speakingWord = idx
                    if (highlight) paintSpeaking()
                }
            },
            onEnd = { if (speakingMsg?.id == m.id) restoreSpeaking() }
        )
    }

    /** هایلایت را برمی‌دارد و متن پیام را به حالت عادی برمی‌گرداند. */
    private fun restoreSpeaking() {
        val m = speakingMsg ?: return
        speakingMsg = null
        speakingWord = -1
        msgTextViews[m.id]?.get()?.let { com.example.persianfontkeyboard.EmojiText.setText(it, withMentions(m.text, speakingMine)) }
    }

    private fun paintSpeaking() {
        val m = speakingMsg ?: return
        val tv = msgTextViews[m.id]?.get() ?: return
        val r = com.example.persianfontkeyboard.translate.WordHighlight.wordRanges(m.text).getOrNull(speakingWord) ?: return
        val sb = SpannableStringBuilder(withMentions(m.text, speakingMine))
        // روی حباب رنگی خودم رنگ متن، روی حباب دیگران رنگ تأکید برنامه
        val base = if (speakingMine) tv.currentTextColor else color(R.attr.appAccent)
        sb.setSpan(BackgroundColorSpan(Color.argb(105, Color.red(base), Color.green(base), Color.blue(base))), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(StyleSpan(Typeface.BOLD), r[0], r[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        tv.text = sb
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

    // ------------------------------------------------------------------ امکانات مشترک با تالار آنلاین

    private fun sendGif(f: File) {
        if (!OfflineTalarEngine.isRunning()) {
            toast(AppLang.t("اول به تالار بپیوندید (کلید بالای صفحه).", "Join the hall first (switch at the top)."))
            return
        }
        OfflineTalarMedia.io.execute {
            val att = com.example.persianfontkeyboard.dictionary.GifStore.toAttach(this, f)
            runOnUiThread {
                if (att == null) toast(AppLang.t("گیف خوانده نشد.", "Couldn't read the GIF."))
                else if (sendAttachment(att, "", clearBox = false) != OfflineTalarEngine.SendResult.OK) {
                    toast(AppLang.t("ارسال نشد؛ دوباره امتحان کنید.", "Couldn't send; try again."))
                } else reload(scroll = true)
            }
        }
    }

    private fun toggleSearch() {
        if (searchBox.visibility == View.VISIBLE) {
            searchBox.visibility = View.GONE
            searchBox.setText("")
        } else {
            searchBox.visibility = View.VISIBLE
            searchBox.requestFocus()
        }
    }

    private fun pinPrefs() = getSharedPreferences("talar_offline_pins", Context.MODE_PRIVATE)
    private fun pins(): List<String> = pinPrefs().getString("ids", "").orEmpty().split(' ').filter { it.isNotEmpty() }

    private fun togglePin(id: String) {
        val list = pins()
        val next = if (id in list) list - id else (list + id).takeLast(10)
        pinPrefs().edit().putString("ids", next.joinToString(" ")).apply()
        refreshPinBar()
    }

    private fun refreshPinBar() {
        val m = pins().lastOrNull()?.let { OfflineTalarStore.find(it) }
        pinLabel.visibility = if (m == null) View.GONE else View.VISIBLE
        if (m != null) pinLabel.text = "📌 " + previewOf(m)
    }

    private fun editMessage(m: OfflineMsg) {
        val et = input(AppLang.t("متن تازه", "New text"), 2).apply {
            filters = arrayOf(InputFilter.LengthFilter(OfflineTalarProtocol.MAX_TEXT))
            setText(m.text)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ویرایش پیام", "Edit message"))
            .setView(et)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val t = et.text.toString()
                if (t.isBlank() || t == m.text) return@setPositiveButton
                val out = if (m.id in secretIds) {
                    if (t.length > TalarSecret.MAX_PLAIN) null else TalarSecret.seal(t)
                } else t
                if (out == null) {
                    toast(AppLang.t("ویرایش خصوصی ممکن نشد (رمز یا طول متن).", "Couldn't edit the private message (passcode or length)."))
                    return@setPositiveButton
                }
                when (OfflineTalarEngine.edit(m.id, out, m.att)) {
                    OfflineTalarEngine.SendResult.OK -> reload(scroll = false)
                    OfflineTalarEngine.SendResult.NOT_RUNNING -> toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
                    else -> toast(AppLang.t("ویرایش ممکن نشد.", "Couldn't edit the message."))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun selectedMessages(): List<OfflineMsg> = OfflineTalarStore.all().filter { it.id in selected }

    private fun toggleSelect(id: String) {
        if (!selected.remove(id)) selected.add(id)
        selBar.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
        selCount.text = num(selected.size)
        adapter.notifyDataSetChanged()
    }

    private fun clearSelection() {
        selected.clear()
        selBar.visibility = View.GONE
        reload(scroll = false)
    }

    private fun copySelected() {
        val text = selectedMessages().map { TalarSecret.view(it) }.filter { it.text.isNotEmpty() }
            .joinToString("\n\n") { displayNick(it.nick, it.senderId) + ": " + it.text }
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("messages", text))
        toast(AppLang.t("کپی شد.", "Copied."))
        clearSelection()
    }

    private fun setupSwipeToReply() {
        val cb = object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
            0, androidx.recyclerview.widget.ItemTouchHelper.LEFT or androidx.recyclerview.widget.ItemTouchHelper.RIGHT
        ) {
            override fun onMove(r: RecyclerView, v: RecyclerView.ViewHolder, t: RecyclerView.ViewHolder) = false
            override fun getSwipeThreshold(viewHolder: RecyclerView.ViewHolder) = 0.22f
            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                val pos = viewHolder.adapterPosition
                items.getOrNull(pos)?.let { setReply(it) }
                if (pos >= 0) adapter.notifyItemChanged(pos)
            }
        }
        androidx.recyclerview.widget.ItemTouchHelper(cb).attachToRecyclerView(rv)
    }

    private fun applyBackground() {
        userBg?.stop()
        userBg = TalarUserBackground.drawable(this, null)
        chatFrame.background = userBg
        userBg?.start()
    }

    private fun backgroundMenu() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پس‌زمینهٔ شخصی", "Personal background"))
            .setItems(arrayOf(AppLang.t("🖼 انتخاب عکس یا گیف", "🖼 Choose a photo or GIF"), AppLang.t("✖ حذف پس‌زمینه", "✖ Remove"))) { _, i ->
                if (i == 0) pickBg.launch("image/*") else {
                    TalarUserBackground.remove(this)
                    applyBackground()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ زمان‌بندی، بی‌سیم، اضطراری، اتاق خصوصی

    private fun extrasRow(): View {
        val row = WrapLayout(this).apply { hSpacing = dp(6); vSpacing = dp(4) }
        fun chip(t: String): TextView = label(t, 12f, bold = true).apply {
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 12)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            row.addView(this, LinearLayout.LayoutParams(-2, -2))
        }
        val talk = chip("🎙 " + AppLang.t("بی‌سیم (نگه‌دارید)", "Walkie-talkie (hold)"))
        @Suppress("ClickableViewAccessibility")
        talk.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    v.parent.requestDisallowInterceptTouchEvent(true)
                    startTalk()
                    v.alpha = 0.5f
                }
                android.view.MotionEvent.ACTION_UP -> { v.alpha = 1f; endTalk(send = true) }
                android.view.MotionEvent.ACTION_CANCEL -> { v.alpha = 1f; endTalk(send = false) }
            }
            true
        }
        chip("🆘 " + AppLang.t("اضطراری", "Emergency")).setOnClickListener { confirmEmergency() }
        privateChip = chip("")
        privateChip.setOnClickListener { privateRoom() }
        updatePrivateChip()
        chip("▦ QR " + AppLang.t("اتاق", "room")).setOnClickListener { roomQr() }
        chip("⚙").setOnClickListener { extraSettings() }
        return row
    }

    /** متن خروجی: در اتاق خصوصی رمز می‌شود؛ null یعنی نفرست. */
    private fun protect(text: String): String? {
        if (!TalarSecret.isOn || text.isBlank()) return text
        if (pendingWord != null) {
            toast(AppLang.t("کارت واژه رمز نمی‌شود؛ آن را بردارید.", "The word card isn't encrypted; remove it first."))
            return null
        }
        if (text.length > TalarSecret.MAX_PLAIN) {
            toast(AppLang.t("پیام خصوصی حداکثر ۶۰۰ نویسه است.", "A private message is at most 600 characters."))
            return null
        }
        return TalarSecret.seal(text).also { if (it == null) toast(AppLang.t("رمزگذاری ناموفق بود.", "Encryption failed.")) }
    }

    private fun updatePrivateChip() {
        privateChip.text = if (TalarSecret.isOn) AppLang.t("🔒 اتاق خصوصی: روشن", "🔒 Private room: on")
        else AppLang.t("🔓 اتاق خصوصی", "🔓 Private room")
    }

    private fun privateRoom() {
        if (TalarSecret.isOn) {
            TalarSecret.leave()
            updatePrivateChip()
            reload(scroll = false)
            return
        }
        val et = input(AppLang.t("رمز مشترک (دست‌کم ۶ نویسه)", "Shared passcode (6+ characters)"), 1)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ورود به اتاق خصوصی", "Join a private room"))
            .setMessage(AppLang.t("هر کس همین رمز را وارد کند پیام‌ها را می‌خواند. فقط متن رمز می‌شود.", "Anyone with the same passcode can read the messages. Only text is encrypted."))
            .setView(et)
            .setPositiveButton(AppLang.t("ورود", "Join")) { _, _ ->
                val pass = et.text.toString().trim()
                if (pass.length < 6) {
                    toast(AppLang.t("رمز کوتاه است.", "The passcode is too short."))
                    return@setPositiveButton
                }
                joinRoom(pass)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun joinRoom(pass: String) {
        if (pass.trim().length < 8) {
            toast(AppLang.t("رمز اتاق باید دست‌کم ۸ نویسه باشد.", "The room password must be at least 8 characters."))
            return
        }
        OfflineTalarMedia.io.execute {
            val ok = runCatching { TalarSecret.join(pass) }.isSuccess
            runOnUiThread {
                toast(if (ok) AppLang.t("وارد اتاق خصوصی شدید.", "You joined the private room.") else AppLang.t("ورود ناموفق بود.", "Couldn't join."))
                updatePrivateChip()
                reload(scroll = false)
            }
        }
    }

    /** پیوستن به اتاق خصوصی با QR: یکی نشان می‌دهد، دیگری اسکن می‌کند. */
    private fun roomQr() {
        val acts = arrayOf(
            AppLang.t("▦ نمایش QR اتاق من", "▦ Show my room's QR"),
            AppLang.t("📷 اسکن QR و پیوستن", "📷 Scan a QR to join")
        )
        AlertDialog.Builder(this)
            .setItems(acts) { _, i ->
                if (i == 0) showRoomQr() else scanRoom.launch(com.journeyapps.barcodescanner.ScanOptions().apply {
                    setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
                    setOrientationLocked(false)
                    setBeepEnabled(false)
                })
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showRoomQr() {
        val pass = TalarSecret.passcode
        if (!TalarSecret.isOn || pass.isEmpty()) {
            toast(AppLang.t("اول وارد اتاق خصوصی شوید.", "Join a private room first."))
            return
        }
        val bmp = runCatching {
            val m = com.example.persianfontkeyboard.qr.QrEngine.encode(TalarSecret.QR_PREFIX + pass, 0)
            com.example.persianfontkeyboard.qr.QrEngine.render(m, com.example.persianfontkeyboard.qr.QrEngine.Style(800, 4, Color.BLACK, Color.WHITE, 0))
        }.getOrNull() ?: return toast(AppLang.t("ساخت QR ناموفق بود.", "Couldn't make the QR."))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پیوستن به اتاق", "Join the room"))
            .setMessage(AppLang.t("هر کس این کد را ببیند می‌تواند پیام‌های اتاق را بخواند.", "Anyone who sees this code can read the room."))
            .setView(android.widget.ImageView(this).apply { adjustViewBounds = true; setImageBitmap(bmp); setPadding(dp(16), dp(8), dp(16), dp(8)) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun startTalk() {
        if (pttRecorder != null) return
        if (!OfflineTalarEngine.isRunning()) {
            toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
            return
        }
        if (TalarSecret.isOn) {
            toast(AppLang.t("در اتاق خصوصی بی‌سیم خاموش است (صدا رمز نمی‌شود).", "Walkie-talkie is off in the private room (audio isn't encrypted)."))
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micCallback = { }
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        TalarAudio.stop()
        try {
            val r = OfflineTalarPcmRecorder(this)
            r.start()
            r.onAutoStop = { endTalk(send = true) }
            pttRecorder = r
        } catch (_: Throwable) {
            toast(AppLang.t("میکروفون در دسترس نیست.", "The microphone isn't available."))
        }
    }

    private fun endTalk(send: Boolean) {
        val r = pttRecorder ?: return
        pttRecorder = null
        val pcm = r.stop()
        if (!send) return
        if (pcm == null) {
            toast(AppLang.t("خیلی کوتاه بود؛ دکمه را نگه دارید و حرف بزنید.", "Too short; hold the button while talking."))
            return
        }
        val app = applicationContext
        OfflineTalarMedia.io.execute {
            val att = try {
                OfflineTalarPcmRecorder.encodeToM4a(app, pcm)?.let { OfflineTalarMedia.prepareVoice(app, it).att }
            } catch (_: Throwable) {
                null
            }
            runOnUiThread {
                if (att == null) toast(AppLang.t("آماده‌سازی صدا ناموفق بود.", "Preparing the audio failed."))
                else if (sendAttachment(att.copy(name = TalarPtt.PREFIX + "voice.m4a"), "", clearBox = false) != OfflineTalarEngine.SendResult.OK) {
                    toast(AppLang.t("فرستاده نشد.", "Not sent."))
                }
            }
        }
    }

    private fun confirmEmergency() {
        if (!OfflineTalarEngine.isRunning()) {
            toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
            return
        }
        val et = input(AppLang.t("چه کمکی لازم دارید؟ (اختیاری)", "What help do you need? (optional)"), 2)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("🆘 پیام اضطراری", "🆘 Emergency message"))
            .setMessage(AppLang.t("گوشی‌های اطراف زنگ می‌زنند و مکان شما (اگر پیدا شود) برای همه فرستاده می‌شود. این جای تماس با اورژانس را نمی‌گیرد.", "Nearby phones ring and your location (if found) is sent to everyone. This doesn't replace calling emergency services."))
            .setView(et)
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val note = et.text.toString().trim().take(500)
                if (OfflineTalarMedia.hasLocationPermission(this)) {
                    // پیام فوراً می‌رود؛ مکان جداگانه می‌رسد تا ۱۵ ثانیه معطل نشود
                    sendEmergency(note, null)
                    OfflineTalarMedia.currentLocation(applicationContext) { loc ->
                        if (loc != null) pinLabel.postDelayed({ sendEmergencyLocation(loc.latitude, loc.longitude) }, 3_000L)
                    }
                } else {
                    sendEmergency(note, null)
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun sendEmergency(note: String, att: OfflineAttach?) {
        val text = TalarAlarm.PREFIX + " " + AppLang.t("درخواست کمک اضطراری", "Emergency: I need help") +
            if (note.isEmpty()) "" else "\n" + note
        if (OfflineTalarEngine.send(text, null, emptyList(), null, att) != OfflineTalarEngine.SendResult.OK) {
            toast(AppLang.t("پیام اضطراری فرستاده نشد؛ دوباره بزنید.", "The emergency message wasn't sent; try again."))
        }
    }

    private fun sendEmergencyLocation(lat: Double, lon: Double) {
        OfflineTalarEngine.send("", null, emptyList(), null, OfflineAttach(kind = AttachKind.LOCATION, lat = lat, lon = lon, name = "🆘"))
    }

    private fun showEmergency(m: OfflineMsg) {
        if (isFinishing || !TalarAlarm.enabled(this) || System.currentTimeMillis() - m.ts > 10 * 60_000L) return
        AlertDialog.Builder(this)
            .setTitle("🆘 " + displayNick(m.nick, m.senderId))
            .setMessage(TalarSecret.reveal(m.text))
            .setPositiveButton(AppLang.t("قطع زنگ", "Stop the alarm")) { _, _ -> TalarAlarm.stop() }
            .setOnDismissListener { TalarAlarm.stop() }
            .showStyled()
    }

    private fun extraSettings() {
        val names = arrayOf(
            AppLang.t("پخش خودکار بی‌سیم", "Auto-play walkie-talkie"),
            AppLang.t("زنگ پیام اضطراری", "Emergency alarm")
        )
        val on = booleanArrayOf(TalarPtt.autoPlay(this), TalarAlarm.enabled(this))
        AlertDialog.Builder(this)
            .setMultiChoiceItems(names, on) { _, i, checked ->
                if (i == 0) TalarPtt.setAutoPlay(this, checked) else TalarAlarm.setEnabled(this, checked)
            }
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .showStyled()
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
                bubble.addView(quote, wrapLp(2))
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
                bubble.addView(card, wrapLp(2))
            }

            // ─── پیوست (عکس، فیلم، فایل، وویس، موسیقی، مکان، مخاطب، مقاله، چک‌لیست، نظرسنجی) ───
            if (m.att != null) views.bind(bubble, m, fg, maxW) { showMessageMenu(m) }

            // ─── متن پیام (فونت برنامه یا گوشی) ───
            if (m.id in secretIds) {
                bubble.addView(label("🔒 " + AppLang.t("خصوصی", "Private"), 10.5f, secondary = true))
            }
            if (m.text.isNotEmpty() && views.captionVisible(m)) {
                val msgTv = label("", 14f).apply {
                    com.example.persianfontkeyboard.EmojiText.setText(this, withMentions(m.text, mine))
                    setTextColor(fg)
                    maxWidth = maxW
                    DictFontPrefs.apply(this, 14f, 16f)
                }
                msgTextViews[m.id] = java.lang.ref.WeakReference(msgTv)
                bubble.addView(msgTv, wrapLp(2))
                // پیام در حال خواندن بود و نما دوباره ساخته شد: هایلایت را برگردان
                if (speakingMsg?.id == m.id && speakingWord >= 0) paintSpeaking()
                com.example.persianfontkeyboard.translate.TranslateInline.attach(this@OfflineTalarActivity, bubble, m.text, fg, "talar_offline")
                // آیکون بلندگو: پیام متنی خودم ← وویس (ویرایش پیام)؛ پیام دیگران ← خواندن با صدا
                if (m.att == null) {
                    bubble.addView(
                        android.widget.ImageView(this@OfflineTalarActivity).apply {
                            setImageResource(R.drawable.ic_btn_speak)
                            imageTintList = android.content.res.ColorStateList.valueOf(fg)
                            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                            setPadding(dp(6), dp(6), dp(6), dp(6))
                            contentDescription = AppLang.t("خواندن با صدا", "Read aloud")
                            // لمس = خواندن با هایلایت کلمه (برای پیام خودم هم)؛ «تبدیل به وویس» در منوی نگه‌داشتن پیام است
                            setOnClickListener { speakMessage(m, mine) }
                            setOnLongClickListener { showMessageMenu(m); true }
                        },
                        LinearLayout.LayoutParams(dp(34), dp(34)).apply { topMargin = dp(2) }
                    )
                }
            }

            // ─── واکنش‌ها ───
            val counts = OfflineTalarStore.reactionCounts(m.id)
            if (counts.isNotEmpty()) {
                val mineReaction = OfflineTalarStore.myReaction(m.id)
                val chips = WrapLayout(this@OfflineTalarActivity).apply {
                    hSpacing = dp(4)
                    vSpacing = dp(4)
                }
                val myFixed = OfflineTalarProtocol.fixedReaction(mineReaction)
                val myAnim = OfflineTalarProtocol.animReaction(mineReaction)
                for ((emoji, n) in counts) {
                    val isMine = emoji == myFixed || emoji == myAnim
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
                            setOnClickListener {
                                react(m, when (emoji) {
                                    myAnim -> OfflineTalarProtocol.joinReaction(myFixed, "")
                                    myFixed -> OfflineTalarProtocol.joinReaction("", myAnim)
                                    else -> OfflineTalarProtocol.joinReaction(emoji, myAnim)
                                })
                            }
                            setOnLongClickListener { showReactors(m); true }
                        },
                        LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    )
                }
                bubble.addView(chips, wrapLp(4))
            }

            // ─── ساعت و وضعیت ───
            val relayed = if (m.hop > 0) {
                "  ·  " + AppLang.t("📡 از مسیر ${num(m.hop)} گوشی", "📡 via ${num(m.hop)} phone(s)")
            } else {
                ""
            }
            val saved = (if (OfflineTalarStore.isSaved(m.id)) "  ·  🔖" else "") + (if (m.ev > 0) "  ·  ✏️ " + AppLang.t("ویرایش‌شده", "edited") else "")
            // مثل تلگرام: یک تیک = پیام ارسال شد/ذخیره شد، دو تیک = دست‌کم به یک گوشی رسید
            val ticks = if (mine) "  " + (if (OfflineTalarStore.isDelivered(m.id)) "✓✓" else "✓") else ""
            if (m.fx.isNotEmpty()) {
                bubble.addView(EffectUi.badge(this@OfflineTalarActivity, m.fx, 15f), wrapLp(2))
            }
            bubble.addView(
                label(TehranTime.time(m.ts) + ticks + relayed + saved, 10f, secondary = !mine).apply {
                    if (mine) {
                        setTextColor(fg)
                        alpha = 0.75f
                    }
                },
                wrapLp(2)
            )
            frame.addView(
                bubble,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { gravity = if (mine) Gravity.END else Gravity.START }
            )
            frame.setBackgroundColor(if (m.id in selected) Color.argb(60, 128, 128, 128) else Color.TRANSPARENT)
            // در حالت انتخاب، لمس هر جای ردیف فقط همان پیام را انتخاب یا لغو می‌کند
            if (selected.isNotEmpty()) {
                frame.addView(View(this@OfflineTalarActivity).apply { setOnClickListener { toggleSelect(m.id) } }, FrameLayout.LayoutParams(-1, -1))
            }
        }
    }
}
