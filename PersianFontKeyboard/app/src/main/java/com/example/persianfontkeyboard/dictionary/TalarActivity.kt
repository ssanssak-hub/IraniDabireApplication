package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.BackgroundColorSpan
import android.graphics.Canvas
import android.graphics.Paint
import androidx.recyclerview.widget.ItemTouchHelper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TehranTime
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.EmojiFontManager
import com.example.persianfontkeyboard.EmojiText
import com.example.persianfontkeyboard.EffectPlayer
import com.example.persianfontkeyboard.EffectUi
import com.example.persianfontkeyboard.MessageEffects

/**
 * تالار گفتگوی عمومی: چت لحظه‌ای، پاسخ (ریپلای) به هر پیام، ویرایش/حذف، واکنش، @منشن،
 * نمایهٔ کاربران و حضور Claude (با @claude، کلید 🤖 یا پاسخ به پیام Claude).
 */
class TalarActivity : BaseDictActivity() {

    // موتور تبدیل صدا به متن؛ باید هنگام ساخت صفحه ساخته شود تا درخواست اجازهٔ میکروفون ثبت شود
    private val speechInput = SttDialog(this)

    // ─── امکانات تالار آفلاین (محلی؛ فقط متن به سرور می‌رود) ───
    private val attachHost = TalarOnlineAttachHost(
        this,
        composerText = { box.text.toString() },
        sendLocal = { att, caption -> sendLocalOnly(att, caption) },
        sendText = { t -> box.setText(t); submit(); OfflineTalarEngine.SendResult.OK }
    )
    private var localViews: OfflineTalarAttachViews? = null
    private var scheduleJob: kotlinx.coroutines.Job? = null

    private sealed class Row {
        data class Header(val label: String, val unread: Boolean = false) : Row()
        data class Msg(val m: ChatMessage, val first: Boolean) : Row()
        object LoadMore : Row()
        /** پیوستی که فقط روی همین گوشی است (برای دیگران فرستاده نشده). */
        data class Local(val m: OfflineMsg) : Row()
    }

    override fun screenTitle(): String = AppLang.t("تالار گفتگو", "Public forum")

    private val handler = Handler(Looper.getMainLooper())
    private var listener: ListenerRegistration? = null
    private var gen = 0
    private var admin = false
    private var banned = false
    private val myUid: String get() = AuthRepository.currentUser()?.uid.orEmpty()

    private var older: List<ChatMessage> = emptyList()
    private var live: List<ChatMessage> = emptyList()
    private var hasMore = true
    private var loadingOlder = false
    private var firstLoad = true
    private var unread = 0
    private var replyTarget: ChatMessage? = null
    private var editTarget: ChatMessage? = null
    private var askToggle = false
    private var aiWaiting: String? = null
    private var highlightId: String? = null
    private var lastSentAt = 0L
    private var rows: List<Row> = emptyList()
    /** افکت متحرکِ انتخاب‌شده برای پیام بعدی (ضربهٔ طولانی روی ارسال)؛ خالی = بدون افکت. */
    private var pendingEffect = ""

    // ─── آمار و حضور، پس‌زمینه، انتخاب چندتایی، لینک پیام ───
    private var superAdmin = false
    private var memberTotal = -1L
    private var onlineAll: List<OnlineUser> = emptyList()
    private var presenceReg: ListenerRegistration? = null
    private var bgReg: ListenerRegistration? = null
    private var bgId = ""
    private var pendingLinkId: String? = null
    private var beatTick = 0
    private val selected = LinkedHashSet<String>()
    private val selecting: Boolean get() = selected.isNotEmpty()
    private lateinit var chatFrame: FrameLayout
    private lateinit var statsBar: LinearLayout
    private lateinit var statsText: TextView
    private lateinit var manageBtn: TextView
    private lateinit var selBar: LinearLayout
    private lateinit var selCount: TextView

    // ─── جستجو در پیام‌ها ───
    private lateinit var searchBar: LinearLayout
    private lateinit var searchBox: EditText
    private lateinit var searchCount: TextView
    private var searchQuery = ""
    private var unreadSince = 0L
    private var searchHits: List<String> = emptyList()
    private var searchIdx = -1

    // ─── پیام‌های نخوانده ───
    private lateinit var unreadChip: TextView
    private var unreadBoundary = Long.MAX_VALUE     // زمانِ آخرین پیام خواندهٔ پیش از ورود به تالار
    private var unreadInitCount = 0
    private val statePrefs by lazy { getSharedPreferences("talar_state", MODE_PRIVATE) }
    private fun lastReadKey() = "lastRead_$myUid"

    /** هر ۳۰ ثانیه: آمار دوباره حساب می‌شود؛ هر ۶۰ ثانیه «من آنلاینم» ثبت می‌شود. */
    private val beatTask = object : Runnable {
        override fun run() {
            if (beatTick++ % 2 == 0) lifecycleScope.launch { TalarPresence.beat() }
            refreshStats()
            handler.postDelayed(this, TalarPresence.BEAT_MS / 2)
        }
    }

    private lateinit var rv: RecyclerView
    private lateinit var lm: LinearLayoutManager
    private lateinit var adapter: ChatAdapter
    private lateinit var jumpChip: TextView
    private lateinit var typingLabel: TextView
    private lateinit var modeBar: LinearLayout
    private lateinit var modeLabel: TextView
    private lateinit var effectBar: LinearLayout
    private lateinit var effectLabel: TextView
    private lateinit var mentionScroll: HorizontalScrollView
    private lateinit var mentionRow: LinearLayout
    private lateinit var composer: LinearLayout
    private lateinit var notice: LinearLayout
    private lateinit var noticeText: TextView
    private lateinit var noticeBtn: android.widget.Button
    private lateinit var box: EditText
    private lateinit var aiBtn: TextView
    private lateinit var sendBtn: android.widget.ImageView
    private lateinit var emojiBtn: TextView
    private lateinit var kb: AppKeyboardAttach
    private var emojiVer = -1
    private val speaker by lazy { ChatSpeaker(this) }

    // پیام‌های پین‌شده (برای همه؛ فقط ادمین پین می‌کند)
    private var pins: List<PinnedMessage> = emptyList()
    private var pinIdx = 0
    private var pinListener: ListenerRegistration? = null
    private lateinit var pinBar: LinearLayout
    private lateinit var pinTitle: TextView
    private lateinit var pinText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfflineTalarStore.init(this)
        localViews = OfflineTalarAttachViews(this, { rebuildRows() }) { _ -> AppLang.t("من", "Me") }.also { it.localOnly = true }
        addBarAction(AppLang.t("راهنما", "Help")) { showHelp() }
        addBarAction("🔍") { toggleSearch() }
        addBarAction("#") {
            ChatTags.show(this, (older + live).map { it.text }) { tag ->
                if (searchBar.visibility != View.VISIBLE) toggleSearch()
                searchBox.setText(tag)
            }
        }
        addBarAction("🧾") {
            val hidden = TalarLocalOutbox.hidden(this)
            ChatSummary.show(this, unreadSince, (older + live).distinctBy { it.id }
                .filter { it.senderId !in hidden && it.text.isNotEmpty() }
                .sortedBy { it.at }.map { it.at to (it.senderName + ": " + it.text) })
        }
        addBarAction("🔔") { TalarNotifier.showMuteDialog(this, TalarHall.ONLINE) }
        addBarAction("🖼") { showMyBackground() }
        addBarAction(AppLang.t("🔖 ذخیره‌شده‌ها", "🔖 Saved")) {
            startActivity(Intent(this, SavedMessagesActivity::class.java))
        }

        // ─── نوار آمار تالار (اعضا / آنلاین؛ با لمس: فهرست اعضا) ───
        statsBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(12), dp(7), dp(12), dp(7))
            setOnClickListener { startActivity(Intent(this@TalarActivity, TalarMembersActivity::class.java)) }
        }
        statsText = label("", 12.5f, bold = true)
        statsBar.addView(statsText, LinearLayout.LayoutParams(0, -2, 1f))
        manageBtn = label("⚙", 18f).apply {
            visibility = View.GONE
            contentDescription = AppLang.t("مدیریت تالار", "Forum admin tools")
            setPadding(dp(14), 0, dp(4), 0)
            setOnClickListener { showAdminTools() }
        }
        statsBar.addView(manageBtn)
        root.addView(statsBar, LinearLayout.LayoutParams(-1, -2))
        refreshStats()

        // ─── نوار انتخاب چندتایی (با ضربهٔ طولانی روی یک پیام شروع می‌شود) ───
        selBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.attr.appAccent))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
        }
        selCount = TextView(this).apply {
            textSize = 14f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(color(R.attr.appOnAccent))
        }
        selBar.addView(selCount, LinearLayout.LayoutParams(0, -2, 1f))
        fun selAction(txt: String, desc: String, onClick: () -> Unit) = TextView(this).apply {
            text = txt
            textSize = 19f
            contentDescription = desc
            setTextColor(color(R.attr.appOnAccent))
            setPadding(dp(9), dp(2), dp(9), dp(2))
            setOnClickListener { onClick() }
        }
        selBar.addView(selAction("☑", AppLang.t("انتخاب همهٔ پیام‌ها", "Select all")) { selectAll() })
        selBar.addView(selAction("⇳", AppLang.t("انتخاب بازه‌ای (بین اولین و آخرین پیام انتخاب‌شده)", "Select range (between first and last selected)")) { selectRange() })
        selBar.addView(selAction("📋", AppLang.t("کپی پیام‌های انتخاب‌شده", "Copy selected")) { copySelected() })
        selBar.addView(selAction("↪", AppLang.t("فروارد پیام‌های انتخاب‌شده", "Forward selected")) { forwardSelected() })
        selBar.addView(selAction("🗑", AppLang.t("حذف پیام‌های انتخاب‌شده", "Delete selected")) { deleteSelected() })
        selBar.addView(selAction("✕", AppLang.t("لغو انتخاب", "Cancel selection")) { clearSelection() })
        root.addView(selBar, LinearLayout.LayoutParams(-1, -2))

        // ─── نوار پیام پین‌شده (با لمس: رفتن به پیام و نمایش پین بعدی) ───
        pinBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
            setOnClickListener { onPinBarTap() }
        }
        pinBar.addView(
            View(this).apply { setBackgroundColor(color(R.attr.appAccent)) },
            LinearLayout.LayoutParams(dp(3), dp(34)).apply { marginEnd = dp(8) }
        )
        val pinCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        pinTitle = label("", 11f, bold = true).apply { setTextColor(color(R.attr.appAccent)) }
        pinText = label("", 12.5f).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        pinCol.addView(pinTitle)
        pinCol.addView(pinText)
        pinBar.addView(pinCol, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(pinBar, LinearLayout.LayoutParams(-1, -2))

        // ─── نوار جستجو (با 🔍 بالای صفحه باز می‌شود) ───
        searchBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(8), dp(4), dp(8), dp(4))
            visibility = View.GONE
        }
        searchBox = input(AppLang.t("جستجو در پیام‌ها…", "Search messages…")).apply {
            setSingleLine()
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = runSearch(s?.toString().orEmpty())
            })
        }
        searchBar.addView(searchBox, LinearLayout.LayoutParams(0, -2, 1f))
        searchCount = label("", 12f, secondary = true).apply { setPadding(dp(8), 0, dp(4), 0) }
        searchBar.addView(searchCount)
        fun sAct(t: String, d: String, f: () -> Unit) = label(t, 18f).apply {
            contentDescription = d
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setOnClickListener { f() }
        }
        searchBar.addView(sAct("▲", AppLang.t("نتیجهٔ قدیمی‌تر", "Older result")) { searchStep(-1) })
        searchBar.addView(sAct("▼", AppLang.t("نتیجهٔ تازه‌تر", "Newer result")) { searchStep(1) })
        searchBar.addView(sAct("✕", AppLang.t("بستن جستجو", "Close search")) { closeSearch() })
        root.addView(searchBar, LinearLayout.LayoutParams(-1, -2))

        // ─── فهرست پیام‌ها + دکمهٔ «پیام‌های جدید» ───
        chatFrame = FrameLayout(this)
        lm = LinearLayoutManager(this).apply { stackFromEnd = true }
        adapter = ChatAdapter()
        rv = RecyclerView(this).apply {
            layoutManager = lm
            adapter = this@TalarActivity.adapter
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
            itemAnimator = null
        }
        chatFrame.addView(rv, FrameLayout.LayoutParams(-1, -1))
        jumpChip = TextView(this).apply {
            textSize = 12.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(color(R.attr.appOnAccent))
            background = roundBg(color(R.attr.appAccent), 0, 18)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
            setOnClickListener { scrollToBottom(true) }
        }
        chatFrame.addView(
            jumpChip,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(10) }
        )
        unreadChip = TextView(this).apply {
            textSize = 12.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(color(R.attr.appOnAccent))
            background = roundBg(color(R.attr.appAccent), 0, 18)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
            setOnClickListener { jumpToUnread() }
        }
        chatFrame.addView(
            unreadChip,
            FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(10) }
        )
        root.addView(chatFrame, LinearLayout.LayoutParams(-1, 0, 1f))
        setupSwipeToReply()
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) {
                if (unreadChip.visibility == View.VISIBLE) {
                    val di = rows.indexOfFirst { it is Row.Header && it.unread }
                    if (di >= 0 && lm.findFirstVisibleItemPosition() <= di) unreadChip.visibility = View.GONE
                }
                if (isAtBottom()) {
                    unread = 0
                    jumpChip.visibility = View.GONE
                    markRead()
                } else if (dy < 0 && jumpChip.visibility == View.GONE && unread == 0) {
                    jumpChip.text = AppLang.t("⬇ رفتن به آخرین پیام", "⬇ Go to the latest message")
                    jumpChip.visibility = View.VISIBLE
                }
            }
        })

        typingLabel = label(AppLang.t("🤖 Claude در حال نوشتن…", "🤖 Claude is typing…"), 12f, secondary = true).apply {
            visibility = View.GONE
            setPadding(dp(14), dp(4), dp(14), dp(2))
        }
        root.addView(typingLabel, LinearLayout.LayoutParams(-1, -2))

        // ─── نوار پاسخ / ویرایش، پیشنهاد منشن و کادر نوشتن ───
        composer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        modeBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appBackground), color(R.attr.appAccent), 10)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
        }
        modeLabel = label("", 12f)
        modeLabel.maxLines = 2
        modeBar.addView(modeLabel, LinearLayout.LayoutParams(0, -2, 1f))
        modeBar.addView(
            label("✕", 15f, secondary = true).apply {
                setPadding(dp(10), 0, dp(4), 0)
                setOnClickListener { clearMode(clearText = true) }
            },
            LinearLayout.LayoutParams(-2, -2)
        )
        composer.addView(modeBar, lp(0))

        // نوار «افکت متحرک» پیش از ارسال (با ضربهٔ طولانی روی ➤ انتخاب می‌شود)
        effectBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appBackground), color(R.attr.appAccent), 10)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
        }
        effectLabel = label("", 12f)
        effectLabel.maxLines = 2
        effectBar.addView(effectLabel, LinearLayout.LayoutParams(0, -2, 1f))
        effectBar.addView(
            label("✕", 15f, secondary = true).apply {
                setPadding(dp(10), 0, dp(4), 0)
                setOnClickListener { setEffect("") }
            },
            LinearLayout.LayoutParams(-2, -2)
        )
        composer.addView(effectBar, lp(6))

        mentionScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
        }
        mentionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mentionScroll.addView(mentionRow)
        composer.addView(mentionScroll, lp(6))

        box = input(AppLang.t("پیام شما… (برای صدا زدن Claude بنویسید @claude)", "Your message… (write @claude to call Claude)"), 1).apply {
            filters = arrayOf(InputFilter.LengthFilter(ChatRepository.MAX_LEN))
            minLines = 1
            maxLines = 5
        }
        DictFontPrefs.apply(box, 14f, 16f)
        // ایموجی‌هایی که تایپ یا وارد می‌شوند فقط با «فونت ایموجی» نمایش داده می‌شوند
        EmojiText.attachLive(box)
        aiBtn = TextView(this).apply {
            text = "🤖"
            textSize = 20f
            gravity = Gravity.CENTER
            contentDescription = AppLang.t("پرسیدن از Claude", "Ask Claude")
            setOnClickListener {
                askToggle = !askToggle
                refreshAiBtn()
                toast(if (askToggle) AppLang.t("Claude به پیام بعدی شما پاسخ می‌دهد.", "Claude replies to your next message.") else AppLang.t("حالت پرسش از Claude خاموش شد.", "Ask-Claude mode turned off."))
            }
        }
        emojiBtn = TextView(this).apply {
            text = "😊"
            textSize = 20f
            gravity = Gravity.CENTER
            typeface = EmojiFontManager.typeface(this@TalarActivity)
            contentDescription = AppLang.t("ایموجی", "Emoji")
            setOnClickListener { kb.toggleEmoji() }
        }
        sendBtn = SendIconButton.create(this).apply {
            setOnClickListener { submit() }
            // ضربهٔ طولانی روی ارسال: زمان‌بندی، بازنویسی هوشمند، ترجمه، افکت (مثل تلگرام)
            setOnLongClickListener { showSendMenu(this); true }
            contentDescription = AppLang.t("ارسال (ضربهٔ طولانی: گزینه‌های بیشتر)", "Send (long-press: more options)")
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(emojiBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        row.addView(box, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(2) })
        // موتور تبدیل صدا به متن و موتور گفتار (همان آیکون‌های بالای ویرایشگر اصلی)
        row.addView(VoiceInputButtons.micButton(this, speechInput, box, 36))
        row.addView(VoiceInputButtons.speakButton(this, box, 36))
        row.addView(com.example.persianfontkeyboard.translate.TranslateQuick.button(this, box, "talar", 36))
        row.addView(label("📎", 20f).apply {
            gravity = Gravity.CENTER
            contentDescription = AppLang.t("پیوست", "Attach")
            setOnClickListener { attachHost.showMenu() }
        }, LinearLayout.LayoutParams(dp(36), dp(36)))
        row.addView(sendBtn, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(4) })
        composer.addView(row, lp(6))
        val extras = WrapLayout(this).apply { hSpacing = dp(6); vSpacing = dp(4) }
        fun extra(t: String, f: () -> Unit) = extras.addView(label(t, 12f, bold = true).apply {
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 12)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            setOnClickListener { f() }
        }, LinearLayout.LayoutParams(-2, -2))
        extra("🎙 " + AppLang.t("وویس", "Voice")) { attachHost.showVoice() }
        extra("📚 " + AppLang.t("واژه از فرهنگ", "Dictionary word")) {
            TalarWordPicker.show(this) { VoiceInputButtons.insertAtCursor(box, it) }
        }
        extras.addView(aiBtn.apply {
            textSize = 16f
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 12)
            setPadding(dp(10), dp(2), dp(10), dp(2))
        }, LinearLayout.LayoutParams(-2, -2))
        composer.addView(extras, lp(6))
        refreshAiBtn()
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) = updateMentions()
        })
        root.addView(composer, LinearLayout.LayoutParams(-1, -2))

        notice = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            visibility = View.GONE
        }
        noticeText = label("", 12.5f, secondary = true)
        noticeBtn = button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) { startActivity(Intent(this, AuthActivity::class.java)) }
        notice.addView(noticeText)
        notice.addView(noticeBtn, lp(6))
        root.addView(notice, LinearLayout.LayoutParams(-1, -2))

        // کیبورد اپلیکیشن (اطلاعات خط بالای آن) یا کیبورد گوشی + گزینهٔ فونت پیش‌فرض گوشی
        kb = AppKeyboardAttach(this, root, listOf(box))
        kb.stickerSender = { submit() }       // لمس استیکر در پنل ایموجی = ارسال فوری به تالار
        kb.gifSender = { f -> sendGifLocal(f) }
        composer.addView(kb.selector(), lp(4))
        composer.addView(DictFontPrefs.checkBox(this) { applyChatFont() }, lp(0))
        ChatDrafts.restore(box, "online")
        rebuildRows() // پیوست‌های محلی حتی پیش از رسیدن پیام‌های سرور دیده شوند

        // «برگشت» ابتدا انتخاب چندتایی را می‌بندد
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selecting) {
                    clearSelection()
                } else if (searchBar.visibility == View.VISIBLE) {
                    closeSearch()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        pendingLinkId = linkIdFrom(intent)
    }

    // ─────────────────────────────────────────────────────────────
    // لینک پیام: dabire://talar/{id}
    // ─────────────────────────────────────────────────────────────

    private fun linkIdFrom(i: Intent?): String? {
        val u = i?.data ?: return null
        return TalarLinks.idFromUriParts(u.scheme, u.host, u.path)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val id = linkIdFrom(intent) ?: return
        if (live.isEmpty() && older.isEmpty()) pendingLinkId = id else jumpToMessage(id)
    }

    /** به پیام می‌رود؛ اگر هنوز بارگذاری نشده، صفحه‌های قدیمی‌تر را تا پیدا شدنش (حداکثر ۱۲ صفحه) می‌آورد. */
    private fun jumpToMessage(id: String, tries: Int = 0) {
        if (rows.any { it is Row.Msg && it.m.id == id }) {
            scrollToMessage(id)
            return
        }
        if (!hasMore || tries >= 12) {
            toast(AppLang.t("این پیام پیدا نشد؛ شاید حذف شده باشد.", "This message wasn't found; it may have been deleted."))
            return
        }
        loadOlder { jumpToMessage(id, tries + 1) }
    }

    private fun copyLink(m: ChatMessage) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("talar-link", TalarLinks.build(m.id)))
        toast(AppLang.t("لینک پیام کپی شد.", "Message link copied."))
    }

    /** پس از تغییر گزینهٔ فونت: کادر نوشتن و پیام‌ها دوباره با فونت انتخاب‌شده نشان داده می‌شوند. */
    private fun applyChatFont() {
        DictFontPrefs.apply(box, 14f, 16f)
        adapter.notifyDataSetChanged()
    }

    override fun onStart() {
        super.onStart()
        unreadSince = ChatSummary.lastSeen(this, TalarHall.ONLINE)
        ChatReminders.rearm(this)
        // صفحهٔ تالار جلوی چشم است: اعلان‌های این تالار برداشته می‌شوند و تا بسته شدن صفحه اعلان تازه نمی‌آید
        TalarScreen.onlineVisible = true
        // پیام‌های زمان‌بندی‌شده تا وقتی صفحه باز است سر وقت فرستاده می‌شوند
        scheduleJob?.cancel()
        scheduleJob = lifecycleScope.launch {
            while (true) {
                TalarScheduler.fireDue(this@TalarActivity)
                kotlinx.coroutines.delay(20_000L)
            }
        }
        userBg?.start()
        TalarNotifier.clear(this, TalarHall.ONLINE)
        // اگر کاربر در «فونت‌های ایموجی» فونت را عوض کرده، پیام‌ها و کادر نوشتن دوباره رسم می‌شوند
        val ev = EmojiFontManager.version.get()
        if (emojiVer != ev) {
            if (emojiVer != -1) {
                adapter.notifyDataSetChanged()
                EmojiText.refreshLive(box)
                emojiBtn.typeface = EmojiFontManager.typeface(this)
            }
            emojiVer = ev
        }
        refreshAccess()
    }

    override fun onStop() {
        ChatSummary.markSeen(this, TalarHall.ONLINE)
        if (editTarget == null) ChatDrafts.save(this, "online", box.text.toString())
        TalarScreen.onlineVisible = false
        scheduleJob?.cancel()
        userBg?.stop()
        markRead()
        listener?.remove()
        listener = null
        pinListener?.remove()
        pinListener = null
        presenceReg?.remove()
        presenceReg = null
        bgReg?.remove()
        bgReg = null
        handler.removeCallbacks(beatTask)
        // فقط با خروج واقعی «آفلاین» ثبت می‌شود؛ رفتن به صفحهٔ اعضا/نمایه خودبه‌خود پس از ~۲.۵ دقیقه منقضی می‌شود
        if (isFinishing) TalarPresence.leave()
        TalarAudio.stop()
        super.onStop()
    }

    override fun onDestroy() {
        localViews?.release()
        speaker.release()
        gen++
        handler.removeCallbacksAndMessages(null)
        listener?.remove()
        listener = null
        pinListener?.remove()
        pinListener = null
        presenceReg?.remove()
        presenceReg = null
        bgReg?.remove()
        bgReg = null
        super.onDestroy()
    }

    /** وضعیت ورود/مسدودی را می‌خواند و بر اساس آن کادر نوشتن یا پیام مناسب را نشان می‌دهد؛ سپس به پیام‌ها گوش می‌دهد. */
    private fun refreshAccess() {
        if (!AuthRepository.isSignedIn()) {
            composer.visibility = View.GONE
            statsBar.visibility = View.GONE
            notice.visibility = View.VISIBLE
            noticeText.text = AppLang.t("برای دیدن و نوشتن در تالار باید وارد حساب شوید.", "To see and write in the forum you must sign in.")
            noticeBtn.visibility = View.VISIBLE
            return
        }
        notice.visibility = View.GONE
        composer.visibility = View.VISIBLE
        val g = ++gen
        lifecycleScope.launch {
            admin = AuthRepository.isAdmin()
            superAdmin = admin && AppFeatures.isSuperAdmin()
            // ادمین همیشه دسترسی دارد؛ بقیه بسته به «تالار برای همه» و محدودیت شخصی
            val access = if (admin) AppFeatures.ChatAccess.OPEN else AppFeatures.chatAccess(myUid)
            banned = access == AppFeatures.ChatAccess.MUTED
            if (g != gen) return@launch
            if (access == AppFeatures.ChatAccess.ALL_OFF || access == AppFeatures.ChatAccess.BLOCKED) {
                composer.visibility = View.GONE
                rv.visibility = View.GONE
                statsBar.visibility = View.GONE
                notice.visibility = View.VISIBLE
                noticeText.text = if (access == AppFeatures.ChatAccess.ALL_OFF)
                    AppLang.t("تالار گفتگو موقتاً توسط مدیر برنامه برای همه غیرفعال شده است.", "The forum has been temporarily disabled for everyone by the app admin.")
                else AppLang.t("دسترسی شما به تالار گفتگو توسط ادمین غیرفعال شده است.", "Your access to the forum has been disabled by the admin.")
                noticeBtn.visibility = View.GONE
                return@launch
            }
            rv.visibility = View.VISIBLE
            if (!selecting) statsBar.visibility = View.VISIBLE
            manageBtn.visibility = if (superAdmin) View.VISIBLE else View.GONE
            if (banned) {
                composer.visibility = View.GONE
                notice.visibility = View.VISIBLE
                noticeText.text = AppLang.t("دسترسی شما به نوشتن در تالار توسط ادمین محدود شده است.", "Your ability to write in the forum has been restricted by the admin.")
                noticeBtn.visibility = View.GONE
            }
            // تالار در پس‌زمینه هم کار کند (تا بسته نشدنِ کامل برنامه) و اعلان بدهد
            TalarNotifyPrefs.setOnlineActive(this@TalarActivity, true)
            TalarNotifier.askPermissionOnce(this@TalarActivity)
            TalarBackgroundService.ensure(this@TalarActivity)
            startListening()
        }
    }

    private fun startListening() {
        startPresence()
        startBackground()
        if (pinListener == null) {
            val pg = gen
            pinListener = ChatRepository.listenPins(
                onData = { list -> if (pg == gen) { pins = list; refreshPinBar() } },
                onError = { }
            )
        }
        if (listener != null) return
        val g = gen
        listener = ChatRepository.listen(
            onData = { list -> if (g == gen) onLive(list) },
            onError = { e -> if (g == gen) toast(friendlyError(e)) }
        )
    }

    // ─────────────────────────────────────────────────────────────
    // آمار (اعضا / آنلاین)، حضور و پس‌زمینهٔ همگانی
    // ─────────────────────────────────────────────────────────────

    private fun startPresence() {
        if (presenceReg == null) {
            val pg = gen
            presenceReg = TalarPresence.listen(
                onData = { list -> if (pg == gen) { onlineAll = list; refreshStats() } },
                onError = { }
            )
        }
        beatTick = 0
        handler.removeCallbacks(beatTask)
        handler.post(beatTask)
        val g = gen
        lifecycleScope.launch {
            val n = runCatching { TalarMembers.count() }.getOrDefault(-1L)
            if (g == gen && n >= 0) { memberTotal = n; refreshStats() }
        }
    }

    private fun refreshStats() {
        // خودم همیشه آنلاینم (حتی پیش از رسیدن سند حضورم)
        val online = TalarPresence.onlineOnly(onlineAll, System.currentTimeMillis()).size
            .coerceAtLeast(if (AuthRepository.isSignedIn()) 1 else 0)
        val members = if (memberTotal >= 0) talarNum(memberTotal) else "…"
        statsText.text = AppLang.t(
            "👥 $members عضو   •   🟢 ${talarNum(online.toLong())} آنلاین",
            "👥 $members members   •   🟢 ${talarNum(online.toLong())} online"
        )
    }

    private fun startBackground() {
        applyBackground()   // عکس شخصی بدون انتظار برای شبکه نشان داده شود
        if (bgReg != null) return
        val g = gen
        bgReg = TalarBackgroundConfig.listen { id -> if (g == gen) { bgId = id; applyBackground() } }
    }

    private var userBg: TalarUserBackground.UserBgDrawable? = null

    private fun applyBackground() {
        userBg?.stop()
        userBg = null
        val base = TalarBackgrounds.drawable(this, bgId)
        // پس‌زمینهٔ شخصی کاربر (عکس یا استیکر؛ فقط روی همین گوشی) جای پس‌زمینهٔ همگانی را می‌گیرد
        val mine = TalarUserBackground.drawable(this, base)
        if (mine != null) {
            userBg = mine
            chatFrame.background = mine
            mine.start()
        } else {
            chatFrame.background = base
        }
    }

    /** انتخاب عکس یا استیکر (PNG، WebP، GIF) از گوشی برای پس‌زمینهٔ شخصی. */
    private val pickMyBackground = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch {
            if (TalarUserBackground.import(this@TalarActivity, uri)) {
                applyBackground()
                toast(AppLang.t("به‌عنوان پس‌زمینهٔ شخصی شما گذاشته شد؛ فقط برای خودتان دیده می‌شود.", "Set as your personal background; only you can see it."))
            } else {
                toast(AppLang.t("این فایل باز نشد (یا تصویر متحرکش از ۸ مگابایت بزرگ‌تر است).", "Couldn't open this file (or the animated image is over 8 MB)."))
            }
        }
    }

    private fun showMyBackground() {
        val items = ArrayList<Pair<String, () -> Unit>>()
        items += AppLang.t("🖼 عکس یا استیکر از گوشی (JPG، PNG، WebP، GIF)", "🖼 Photo or sticker from the phone (JPG, PNG, WebP, GIF)") to { pickMyBackground.launch("image/*") }
        items += AppLang.t("✨ ایموجی/استیکر از پک‌های برنامه (ثابت یا متحرک)", "✨ Emoji/sticker from the app's packs (static or animated)") to { choosePackBackground() }
        if (TalarUserBackground.has(this)) {
            if (TalarUserBackground.hasFile(this)) {
                val cover = TalarUserBackground.mode(this) == TalarUserBackground.MODE_COVER
                items += AppLang.t("📐 نمایش: ", "📐 Display: ") + (if (cover) AppLang.t("پر کردن کادر", "Fill") else AppLang.t("وسط‌چین", "Centered")) to {
                    TalarUserBackground.setMode(this, if (cover) TalarUserBackground.MODE_CENTER else TalarUserBackground.MODE_COVER)
                    applyBackground()
                    showMyBackground()
                }
            }
            val names = arrayOf(AppLang.t("بدون تیرگی", "No dimming"), AppLang.t("تیرگی کم", "Light dimming"), AppLang.t("تیرگی زیاد", "Strong dimming"))
            items += AppLang.t("🌓 تیرگی: ", "🌓 Dimming: ") + names[TalarUserBackground.dim(this)] to {
                TalarUserBackground.setDim(this, (TalarUserBackground.dim(this) + 1) % 3)
                applyBackground()
                showMyBackground()
            }
            items += AppLang.t("🗑 حذف پس‌زمینهٔ شخصی من", "🗑 Remove my personal background") to {
                TalarUserBackground.remove(this)
                applyBackground()
            }
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پس‌زمینهٔ شخصی (فقط برای شما)", "Personal background (only for you)"))
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** انتخاب یک ایموجی/استیکر از پک‌های نصب‌شده: اول پک، بعد آیتم. */
    private fun choosePackBackground() {
        val packs = com.example.persianfontkeyboard.AnimEmojiStore.packs(this).filter { it.items.isNotEmpty() }
        if (packs.isEmpty()) {
            toast(AppLang.t("هنوز پک ایموجی/استیکری نصب نکرده‌اید؛ از «سامانهٔ استیکر» اضافه کنید.", "No emoji/sticker pack is installed yet; add one from the sticker system."))
            return
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کدام پک؟", "Which pack?"))
            .setItems(packs.map { (if (it.animated) "✨ " else "🖼 ") + it.title }.toTypedArray()) { _, i -> showPackItems(packs[i]) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showPackItems(pack: com.example.persianfontkeyboard.AnimEmojiStore.Pack) {
        val wrap = WrapLayout(this).apply {
            hSpacing = dp(6)
            vSpacing = dp(6)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val scroll = android.widget.ScrollView(this).apply { addView(wrap) }
        var dlg: AlertDialog? = null
        for (item in pack.items.take(150)) {
            wrap.addView(
                android.widget.ImageView(this).apply {
                    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                    setImageDrawable(com.example.persianfontkeyboard.AnimEmojiDrawable(this@TalarActivity, pack.id, item.index, false))
                    setOnClickListener {
                        dlg?.dismiss()
                        TalarUserBackground.setPack(this@TalarActivity, pack.id, item.index)
                        applyBackground()
                        toast(AppLang.t("به‌عنوان پس‌زمینهٔ شخصی شما گذاشته شد؛ فقط برای خودتان دیده می‌شود.", "Set as your personal background; only you can see it."))
                    }
                },
                LinearLayout.LayoutParams(dp(72), dp(72))
            )
        }
        dlg = AlertDialog.Builder(this)
            .setTitle(pack.title)
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun refreshPinBar() {
        if (pins.isEmpty()) {
            pinBar.visibility = View.GONE
            return
        }
        pinIdx = pinIdx.coerceIn(0, pins.size - 1)
        val p = pins[pinIdx]
        pinTitle.text = AppLang.t("📌 پیام پین‌شده", "📌 Pinned message") + if (pins.size > 1) "  (${pinIdx + 1}/${pins.size})" else ""
        EmojiText.setText(pinText, "${p.senderName}: ${p.text.replace('\n', ' ')}")
        pinBar.visibility = View.VISIBLE
    }

    /** لمس نوار پین: رفتن به پیام نشان‌داده‌شده و آماده شدن پین بعدی. */
    private fun onPinBarTap() {
        if (pins.isEmpty()) return
        val p = pins[pinIdx.coerceIn(0, pins.size - 1)]
        scrollToMessage(p.id)
        pinIdx = (pinIdx + 1) % pins.size
        refreshPinBar()
    }

    private fun togglePin(m: ChatMessage) {
        val pinned = pins.any { it.id == m.id }
        if (!pinned && pins.size >= ChatRepository.MAX_PINS) {
            toast(AppLang.t("حداکثر ${ChatRepository.MAX_PINS} پیام را می‌توان هم‌زمان پین کرد؛ ابتدا یکی را بردارید.", "At most ${ChatRepository.MAX_PINS} messages can be pinned at once; unpin one first."))
            return
        }
        lifecycleScope.launch {
            runSafely { if (pinned) ChatRepository.unpin(m.id) else ChatRepository.pin(m) }
                .onSuccess { toast(if (pinned) AppLang.t("پین برداشته شد.", "Unpinned.") else AppLang.t("پیام پین شد.", "Message pinned.")) }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun onLive(desc: List<ChatMessage>) {
        val wasAtBottom = isAtBottom()
        val oldIds = (older + live).map { it.id }.toHashSet()
        live = desc.reversed()
        val fresh = live.filter { it.id !in oldIds }
        autoPlayEffects(fresh)
        hasMore = hasMore && (older.isNotEmpty() || desc.size >= ChatRepository.PAGE)
        if (firstLoad) initUnread()

        // Claude جواب داد → نشانگر «در حال نوشتن» برداشته می‌شود
        aiWaiting?.let { waiting ->
            if (live.any { it.isAi && it.replyToId == waiting }) setTyping(null)
        }
        rebuildRows()
        pendingLinkId?.let { id ->
            pendingLinkId = null
            handler.post { jumpToMessage(id) }
        }
        val lastMine = live.lastOrNull()?.senderId == myUid
        if (firstLoad || wasAtBottom || lastMine) {
            val wasFirst = firstLoad
            firstLoad = false
            scrollToBottom(false)
            if (wasFirst) showUnreadChip()
            markRead()
        } else {
            val n = fresh.count { it.senderId != myUid }
            if (n > 0) {
                unread += n
                jumpChip.text = AppLang.t("⬇ $unread پیام جدید", "⬇ $unread new messages")
                jumpChip.visibility = View.VISIBLE
            }
        }
    }

    private fun loadOlder(onDone: (() -> Unit)? = null) {
        if (loadingOlder) return
        val oldest = (older + live).minByOrNull { it.at } ?: return
        loadingOlder = true
        lifecycleScope.launch {
            runSafely { ChatRepository.loadOlder(oldest.at) }
                .onSuccess { page ->
                    loadingOlder = false
                    if (page.size < ChatRepository.OLDER_PAGE) hasMore = false
                    val known = (older + live).map { it.id }.toHashSet()
                    val add = page.reversed().filter { it.id !in known }
                    older = add + older
                    rebuildRows()
                    if (add.isNotEmpty() && onDone == null) lm.scrollToPositionWithOffset(add.size + 1, dp(60))
                    onDone?.invoke()
                }
                .onFailure {
                    loadingOlder = false
                    toast(friendlyError(it))
                }
        }
    }

    private fun rebuildRows() {
        val hiddenUsers = TalarLocalOutbox.hidden(this)
        val all = (older + live).distinctBy { it.id }.filter { it.senderId !in hiddenUsers }.sortedBy { it.at }
        val out = ArrayList<Row>()
        if (hasMore && all.isNotEmpty()) out.add(Row.LoadMore)
        var prev: ChatMessage? = null
        var prevDay = ""
        var dividerDone = unreadInitCount <= 0
        for (m in all) {
            val day = if (m.at > 0L) TehranTime.jalaliDate(m.at) else prevDay
            if (day != prevDay && day.isNotEmpty()) {
                out.add(Row.Header(dayLabel(m.at)))
                prevDay = day
            }
            var forceFirst = false
            if (!dividerDone && m.at > unreadBoundary && m.senderId != myUid && !m.pending) {
                out.add(Row.Header(AppLang.t("— ${talarNum(unreadInitCount.toLong())} پیام نخوانده —", "— $unreadInitCount unread messages —"), unread = true))
                dividerDone = true
                forceFirst = true
            }
            val grouped = !forceFirst && prev != null && prev.senderId == m.senderId && !m.isAi.xor(prev.isAi) &&
                m.at - prev.at < 5 * 60_000L && day == (if (prev.at > 0L) TehranTime.jalaliDate(prev.at) else day) &&
                m.replyToId == null
            out.add(Row.Msg(m, first = !grouped))
            prev = m
        }
        rows = withLocalRows(out, all)
        adapter.notifyDataSetChanged()
        if (searchBar.visibility == View.VISIBLE && searchQuery.isNotBlank()) computeHits(keepId = searchHits.getOrNull(searchIdx))
    }

    // ─────────────────────────────────────────────────────────────
    // پیوست‌های محلی
    // ─────────────────────────────────────────────────────────────

    private fun withLocalRows(out: ArrayList<Row>, all: List<ChatMessage>): List<Row> {
        val oldest = all.firstOrNull { it.at > 0L }?.at ?: 0L
        for (l in TalarLocalOutbox.all(this).sortedBy { it.ts }) {
            if (hasMore && l.ts < oldest) continue
            val i = out.indexOfFirst { it is Row.Msg && it.m.at > l.ts }
            if (i >= 0) out.add(i, Row.Local(l)) else out.add(Row.Local(l))
        }
        return out
    }

    private fun sendLocalOnly(att: OfflineAttach, caption: String): OfflineTalarEngine.SendResult {
        if (!TalarLocalOutbox.add(this, OfflineTalarStore.deviceId(), "", caption, att)) return OfflineTalarEngine.SendResult.EMPTY
        if (caption.isNotBlank() && box.text.toString() == caption) box.setText("")
        toast(TalarLocalOutbox.notice())
        rebuildRows()
        scrollToBottom(false)
        return OfflineTalarEngine.SendResult.OK
    }

    private fun sendGifLocal(f: java.io.File) {
        OfflineTalarMedia.io.execute {
            val att = GifStore.toAttach(this, f)
            runOnUiThread {
                if (att == null) toast(AppLang.t("گیف خوانده نشد.", "Couldn't read the GIF."))
                else sendLocalOnly(att, "")
            }
        }
    }

    private fun bindLocal(row: LinearLayout, m: OfflineMsg) {
        row.removeAllViews()
        row.setOnClickListener(null)
        row.setOnLongClickListener(null)
        row.isClickable = false
        row.gravity = Gravity.END
        val fg = textColor()
        val maxW = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        val menu = { localMenu(m) }
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(6))
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 14)
            setOnClickListener { menu() }
        }
        localViews?.bind(bubble, m, fg, maxW, menu)
        if (m.text.isNotEmpty() && localViews?.captionVisible(m) != false) {
            bubble.addView(label(m.text, 14f).apply { maxWidth = maxW }, LinearLayout.LayoutParams(-2, -2))
        }
        bubble.addView(
            label(TalarLocalOutbox.notice(), 10.5f, secondary = true).apply { maxWidth = maxW },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) }
        )
        bubble.addView(label(TehranTime.time(m.ts), 10f, secondary = true), LinearLayout.LayoutParams(-2, -2))
        row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
    }

    private fun localMenu(m: OfflineMsg) {
        AlertDialog.Builder(this)
            .setItems(arrayOf(AppLang.t("🗑 حذف", "🗑 Delete"))) { _, _ ->
                TalarLocalOutbox.remove(this, m.id)
                rebuildRows()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** متن ← وویس در تالار آنلاین: وویس فقط برای خود کاربر ساخته می‌شود. */
    private fun textToLocalVoice(text: String) {
        toast(AppLang.t("در حال ساخت وویس…", "Creating the voice message…"))
        OfflineTalarMedia.textToVoice(this, text) { prepared, error ->
            if (isFinishing || isDestroyed) return@textToVoice
            if (prepared == null) toast(error ?: AppLang.t("ساخت وویس ناموفق بود.", "Creating the voice message failed."))
            else sendLocalOnly(prepared.att, text)
        }
    }

    // ─────────────────────────────────────────────────────────────
    // پیام‌های نخوانده
    // ─────────────────────────────────────────────────────────────

    /** یک‌بار هنگام اولین بارگذاری: مرز «خوانده‌شده» و تعداد پیام‌های نخوانده (از دیگران) را ثابت می‌کند. */
    private fun initUnread() {
        val last = statePrefs.getLong(lastReadKey(), 0L)
        if (last <= 0L) {           // اولین ورود: همه را خوانده حساب می‌کنیم
            unreadBoundary = Long.MAX_VALUE
            unreadInitCount = 0
            return
        }
        unreadBoundary = last
        unreadInitCount = live.count { it.at > last && it.senderId != myUid && !it.pending }
    }

    private fun showUnreadChip() {
        if (unreadInitCount <= 0) return
        val plus = if ((older + live).none { it.at <= unreadBoundary } && hasMore) "+" else ""
        unreadChip.text = AppLang.t("⬆ ${talarNum(unreadInitCount.toLong())}$plus پیام نخوانده", "⬆ $unreadInitCount$plus unread")
        unreadChip.visibility = View.VISIBLE
    }

    /** رفتن به اولین پیام نخوانده؛ اگر هنوز بارگذاری نشده، صفحه‌های قدیمی‌تر را می‌آورد. */
    private fun jumpToUnread(tries: Int = 0) {
        val idx = rows.indexOfFirst { it is Row.Header && it.unread }
        if (idx >= 0) {
            unreadChip.visibility = View.GONE
            lm.scrollToPositionWithOffset(idx, dp(8))
            return
        }
        if (!hasMore || tries >= 12) {
            unreadChip.visibility = View.GONE
            return
        }
        loadOlder { jumpToUnread(tries + 1) }
    }

    /** آخرین پیامی که کاربر دیده را ذخیره می‌کند (فقط وقتی انتهای فهرست دیده شده). */
    private fun markRead() {
        if (!AuthRepository.isSignedIn() || rows.isEmpty() || !isAtBottom()) return
        val newest = (older + live).filter { !it.pending }.maxOfOrNull { it.at } ?: return
        if (newest > statePrefs.getLong(lastReadKey(), 0L)) statePrefs.edit().putLong(lastReadKey(), newest).apply()
    }

    // ─────────────────────────────────────────────────────────────
    // جستجو در پیام‌ها
    // ─────────────────────────────────────────────────────────────

    private fun toggleSearch() {
        if (searchBar.visibility == View.VISIBLE) { closeSearch(); return }
        searchBar.visibility = View.VISIBLE
        searchBox.requestFocus()
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(searchBox, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeSearch() {
        searchBar.visibility = View.GONE
        searchBox.setText("")
        searchQuery = ""
        searchHits = emptyList()
        searchIdx = -1
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(searchBox.windowToken, 0)
        adapter.notifyDataSetChanged()
    }

    private fun runSearch(q: String) {
        searchQuery = q.trim()
        computeHits(keepId = null)
        if (searchHits.isNotEmpty()) goHit(searchHits.size - 1) else { updateSearchCount(); adapter.notifyDataSetChanged() }
    }

    private fun computeHits(keepId: String?) {
        val q = searchQuery
        searchHits = if (q.isEmpty()) emptyList() else (older + live).distinctBy { it.id }.sortedBy { it.at }
            .filter { it.text.contains(q, ignoreCase = true) || (!it.isAi && it.senderName.contains(q, ignoreCase = true)) }
            .map { it.id }
        searchIdx = if (keepId != null) searchHits.indexOf(keepId) else -1
        updateSearchCount()
    }

    private fun updateSearchCount() {
        searchCount.text = when {
            searchQuery.isEmpty() -> ""
            searchHits.isEmpty() -> AppLang.t("۰", "0")
            else -> "${talarNum((searchIdx + 1).toLong())}/${talarNum(searchHits.size.toLong())}"
        }
    }

    private fun goHit(i: Int) {
        if (i !in searchHits.indices) return
        searchIdx = i
        updateSearchCount()
        scrollToMessage(searchHits[i])
    }

    /** dir = -1: نتیجهٔ قدیمی‌تر، +1: تازه‌تر. اگر قدیمی‌تر در پیام‌های بارگذاری‌شده نبود، صفحهٔ قدیمی‌تر را می‌آورد. */
    private fun searchStep(dir: Int) {
        if (searchHits.isEmpty()) return
        val next = searchIdx + dir
        if (next in searchHits.indices) { goHit(next); return }
        if (dir < 0 && hasMore) {
            val cur = searchHits.getOrNull(searchIdx)
            loadOlder {
                computeHits(keepId = cur)
                val i = searchHits.indexOf(cur)
                if (i > 0) goHit(i - 1) else toast(AppLang.t("نتیجهٔ قدیمی‌تری پیدا نشد.", "No older result found."))
            }
        } else {
            toast(if (dir < 0) AppLang.t("این قدیمی‌ترین نتیجه است.", "This is the oldest result.") else AppLang.t("این تازه‌ترین نتیجه است.", "This is the newest result."))
        }
    }

    /** بخش‌های تطبیق‌یافته با عبارت جستجو در متن پیام رنگ می‌شود. */
    private fun highlightSearch(sp: SpannableString): SpannableString {
        val q = searchQuery
        if (q.isEmpty() || searchBar.visibility != View.VISIBLE) return sp
        val hay = sp.toString()
        var from = 0
        while (true) {
            val i = hay.indexOf(q, from, ignoreCase = true)
            if (i < 0) break
            sp.setSpan(BackgroundColorSpan(Color.argb(150, 255, 214, 0)), i, i + q.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(ForegroundColorSpan(Color.BLACK), i, i + q.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            from = i + q.length
        }
        return sp
    }

    // ─────────────────────────────────────────────────────────────
    // کشیدن پیام (سوایپ) برای پاسخ سریع
    // ─────────────────────────────────────────────────────────────

    private fun setupSwipeToReply() {
        val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = dp(24).toFloat() }
        val cb = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun getSwipeDirs(recyclerView: RecyclerView, vh: RecyclerView.ViewHolder): Int {
                val r = rows.getOrNull(vh.adapterPosition)
                val ok = r is Row.Msg && !selecting && !banned && AuthRepository.isSignedIn() && composer.visibility == View.VISIBLE
                return if (ok) super.getSwipeDirs(recyclerView, vh) else 0
            }
            override fun onMove(r: RecyclerView, v: RecyclerView.ViewHolder, t: RecyclerView.ViewHolder) = false
            override fun getSwipeThreshold(vh: RecyclerView.ViewHolder) = 0.22f
            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.adapterPosition
                (rows.getOrNull(pos) as? Row.Msg)?.let {
                    vh.itemView.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    startReply(it.m)
                }
                if (pos >= 0) adapter.notifyItemChanged(pos)
            }
            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder, dX: Float, dY: Float, state: Int, active: Boolean) {
                val limit = dp(110).toFloat()
                val dx = dX.coerceIn(-limit, limit)
                super.onChildDraw(c, rv, vh, dx, dY, state, active)
                if (dx == 0f) return
                val v = vh.itemView
                iconPaint.color = color(R.attr.appAccent)
                iconPaint.alpha = (255 * (kotlin.math.abs(dx) / limit)).toInt().coerceIn(40, 255)
                val y = v.top + v.height / 2f + iconPaint.textSize / 3f
                val x = if (dx > 0) v.left + dp(14).toFloat() else v.right - dp(14) - iconPaint.measureText("↩")
                c.drawText("↩", x, y, iconPaint)
            }
        }
        ItemTouchHelper(cb).attachToRecyclerView(rv)
    }

    // ─────────────────────────────────────────────────────────────
    // انتخاب همه / انتخاب بازه‌ای
    // ─────────────────────────────────────────────────────────────

    private fun selectAll() {
        val ids = rows.filterIsInstance<Row.Msg>().map { it.m.id }
        if (ids.isEmpty()) return
        if (selected.containsAll(ids)) { clearSelection(); return }
        selected.addAll(ids)
        onSelectionChanged()
    }

    private fun selectRange() {
        val idx = rows.mapIndexedNotNull { i, r -> if (r is Row.Msg && r.m.id in selected) i else null }
        if (idx.size < 2) {
            toast(AppLang.t("دست‌کم دو پیام انتخاب کنید تا هر پیام بین آن‌ها هم انتخاب شود.", "Select at least two messages to select everything between them."))
            return
        }
        for (i in idx.first()..idx.last()) (rows[i] as? Row.Msg)?.let { selected.add(it.m.id) }
        onSelectionChanged()
    }

    private fun dayLabel(ms: Long): String {
        val d = TehranTime.jalaliDate(ms)
        val now = System.currentTimeMillis()
        return when (d) {
            TehranTime.jalaliDate(now) -> AppLang.t("امروز", "Today")
            TehranTime.jalaliDate(now - 86_400_000L) -> AppLang.t("دیروز", "Yesterday")
            else -> d
        }
    }

    private fun isAtBottom(): Boolean {
        val n = adapter.itemCount
        if (n == 0) return true
        return lm.findLastVisibleItemPosition() >= n - 2
    }

    private fun scrollToBottom(smooth: Boolean) {
        val n = adapter.itemCount
        if (n == 0) return
        unread = 0
        jumpChip.visibility = View.GONE
        if (smooth) rv.smoothScrollToPosition(n - 1) else rv.scrollToPosition(n - 1)
    }

    private fun scrollToMessage(id: String) {
        val idx = rows.indexOfFirst { it is Row.Msg && it.m.id == id }
        if (idx < 0) {
            toast(AppLang.t("پیام اصلی در فهرست بارگذاری‌شده نیست؛ پیام‌های قدیمی‌تر را بارگذاری کنید.", "The original message isn't in the loaded list; load older messages."))
            return
        }
        highlightId = id
        adapter.notifyDataSetChanged()
        rv.smoothScrollToPosition(idx)
        handler.postDelayed({ highlightId = null; adapter.notifyDataSetChanged() }, 1800L)
    }

    // ─────────────────────────────────────────────────────────────
    // نوشتن، پاسخ، ویرایش
    // ─────────────────────────────────────────────────────────────

    private fun refreshAiBtn() {
        aiBtn.background = if (askToggle) roundBg(color(R.attr.appAccent), 0, 12) else roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 12)
        aiBtn.alpha = if (askToggle) 1f else 0.7f
    }

    private fun startReply(m: ChatMessage) {
        editTarget = null
        replyTarget = m
        modeLabel.text = AppLang.t("↩ پاسخ به ${m.senderName}: ${m.text.take(60)}", "↩ Reply to ${m.senderName}: ${m.text.take(60)}")
        modeBar.visibility = View.VISIBLE
        focusBox()
    }

    private fun startEdit(m: ChatMessage) {
        replyTarget = null
        editTarget = m
        modeLabel.text = AppLang.t("✏️ ویرایش پیام شما", "✏️ Editing your message")
        modeBar.visibility = View.VISIBLE
        box.setText(m.text)
        box.setSelection(box.text.length)
        focusBox()
    }

    private fun clearMode(clearText: Boolean) {
        val wasEdit = editTarget != null
        replyTarget = null
        editTarget = null
        modeBar.visibility = View.GONE
        if (clearText && wasEdit) box.setText("")
    }

    private fun focusBox() {
        box.requestFocus()
        // وقتی کیبورد اپلیکیشن باز است، کیبورد گوشی نباید باز شود
        if (kb.isAppKeyboardVisible()) return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(box, InputMethodManager.SHOW_IMPLICIT)
    }

    /** نگه‌داشتن دکمهٔ ارسال (مثل تلگرام). */
    private fun showSendMenu(anchor: View) {
        SendHoldMenu.show(this, anchor, listOf(
            SendHoldMenu.Item(AppLang.t("⏰ ارسال زمان‌بندی‌شده", "⏰ Schedule message")) {
                TalarScheduler.show(this, TalarHall.ONLINE, box.text.toString()) { box.setText("") }
            },
            SendHoldMenu.Item(AppLang.t("✨ بازنویسی با هوش مصنوعی", "✨ Rewrite with AI")) {
                AiRewriteSheet.show(this, box.text.toString(), "talar",
                    { box.setText(it.take(ChatRepository.MAX_LEN)) },
                    { box.setText(it.take(ChatRepository.MAX_LEN)); submit() })
            },
            SendHoldMenu.Item(AppLang.t("🌐 ترجمه پیش از ارسال", "🌐 Translate before sending")) {
                com.example.persianfontkeyboard.translate.TranslateQuick.openSheet(this, box.text.toString(), "talar", box)
            },
            SendHoldMenu.Item(AppLang.t("𐭯 تبدیل به دبیرهٔ ایرانی", "𐭯 Iranian script")) {
                ScriptSend.show(this, box.text.toString()) { box.setText(it.take(ChatRepository.MAX_LEN)) }
            },
            // تالار آنلاین فقط متن می‌فرستد؛ کارت فقط روی همین گوشی می‌ماند (یا به اشتراک گذاشته می‌شود)
            SendHoldMenu.Item(AppLang.t("🖼 ساخت کارت تصویری", "🖼 Make an image card")) {
                MessageCard.show(this, box.text.toString()) { sendLocalOnly(it, "") }
            },
            SendHoldMenu.Item(AppLang.t("🎉 ارسال با افکت متحرک", "🎉 Send with animated effect")) { openEffectPicker() }
        ))
    }

    private fun submit() {
        val text = box.text.toString().trim()
        if (text.isEmpty()) return
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای نوشتن باید وارد حساب شوید.", "To write you must sign in."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSentAt < 1_200L) return
        lastSentAt = now
        val edit = editTarget
        val reply = replyTarget
        val ask = askToggle
        val effect = if (edit == null) pendingEffect else ""
        box.setText("")
        clearMode(clearText = false)
        if (edit != null) {
            if (edit.text == text) return
            lifecycleScope.launch {
                runSafely { ChatRepository.edit(edit.id, text) }
                    .onFailure { if (box.text.isNullOrEmpty()) box.setText(text); toast(friendlyError(it)) }
            }
            return
        }
        askToggle = false
        refreshAiBtn()
        if (effect.isNotEmpty()) setEffect("")
        scrollToBottom(false)
        lifecycleScope.launch {
            runSafely { ChatRepository.send(text, reply, ask, effect) }
                .onSuccess { sent -> if (sent.askClaude) askClaude(sent.id) }
                .onFailure {
                    if (box.text.isNullOrEmpty()) box.setText(text)
                    if (effect.isNotEmpty() && pendingEffect.isEmpty()) setEffect(effect)
                    toast(friendlyError(it))
                }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // افکت متحرک پیام
    // ─────────────────────────────────────────────────────────────

    private fun openEffectPicker() {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای نوشتن باید وارد حساب شوید.", "To write you must sign in."))
            return
        }
        if (editTarget != null) {
            toast(AppLang.t("افکت فقط برای پیام تازه است، نه ویرایش.", "Effects are for new messages, not edits."))
            return
        }
        EffectUi.pickEffect(this, pendingEffect) { setEffect(it) }
    }

    private fun setEffect(effect: String) {
        pendingEffect = MessageEffects.sanitize(effect)
        if (pendingEffect.isEmpty()) {
            effectBar.visibility = View.GONE
            return
        }
        EmojiText.setText(
            effectLabel,
            AppLang.t("✨ افکت متحرک: $pendingEffect  (با ارسال، ایموجی کنار ساعت پیام می‌نشیند)", "✨ Animated effect: $pendingEffect  (it appears next to the message time)")
        )
        effectBar.visibility = View.VISIBLE
    }

    /**
     * افکتِ پیام‌های تازه‌ای که در همین نشست رسیده‌اند: پیام خودم همیشه (پس از ارسال)، پیام دیگران اگر پخش خودکار روشن باشد.
     * فقط یک افکت در هر بار پخش می‌شود و بقیه «پخش‌شده» حساب می‌شوند تا بعداً تکرار نشوند.
     */
    private fun autoPlayEffects(fresh: List<ChatMessage>) {
        if (firstLoad) return           // پیام‌های قدیمیِ بارِ اول خودکار پخش نمی‌شوند (با لمس پخش می‌شوند)
        val now = System.currentTimeMillis()
        val withFx = fresh.filter { it.effect.isNotEmpty() }
        if (withFx.isEmpty()) return
        val pick = withFx.firstOrNull {
            MessageEffects.shouldAutoPlay(it.effect, it.at, now, EffectPlayer.wasPlayed(this, it.id), firstLoad) &&
                (it.senderId == myUid || EffectPlayer.autoEnabled(this))
        }
        withFx.forEach { EffectPlayer.markPlayed(this, it.id) }
        if (pick != null) EffectPlayer.play(this, pick.effect)
    }

    private fun askClaude(messageId: String) {
        setTyping(messageId)
        lifecycleScope.launch {
            runSafely { ChatAi.ask(messageId) }
                .onSuccess { handler.postDelayed({ if (aiWaiting == messageId) setTyping(null) }, 2500L) }
                .onFailure {
                    setTyping(null)
                    toast(friendlyError(it))
                }
        }
    }

    private fun setTyping(messageId: String?) {
        aiWaiting = messageId
        typingLabel.visibility = if (messageId != null) View.VISIBLE else View.GONE
        if (messageId != null) {
            handler.postDelayed({ if (aiWaiting == messageId) setTyping(null) }, 60_000L)
        }
    }

    // ─────────────────────────────────────────────────────────────
    // پیشنهاد @منشن
    // ─────────────────────────────────────────────────────────────

    private val tokenRe = Regex("(?:^|\\s)@([A-Za-z0-9_]*)$")

    private fun updateMentions() {
        val cursor = box.selectionStart.coerceAtLeast(0)
        val upTo = box.text.toString().take(cursor)
        val m = tokenRe.find(upTo)
        mentionRow.removeAllViews()
        if (m == null) {
            mentionScroll.visibility = View.GONE
            return
        }
        val prefix = m.groupValues[1].lowercase()
        val names = LinkedHashSet<String>()
        names.add("claude")
        for (x in (older + live).asReversed()) {
            if (x.senderHandle.isNotBlank() && x.senderId != myUid && !x.isAi) names.add(x.senderHandle)
        }
        val list = names.filter { it.startsWith(prefix) }.take(8)
        if (list.isEmpty()) {
            mentionScroll.visibility = View.GONE
            return
        }
        for (h in list) {
            val chip = TextView(this).apply {
                text = if (h == "claude") "🤖 @claude" else "@$h"
                textSize = 12.5f
                setTextColor(textColor())
                background = roundBg(color(R.attr.appBackground), 0, 14)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                setOnClickListener { insertMention(h, cursor, m.groupValues[1].length) }
            }
            mentionRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        mentionScroll.visibility = View.VISIBLE
    }

    private fun insertMention(handle: String, cursor: Int, typedLen: Int) {
        val t = box.text.toString()
        val start = cursor - typedLen - 1          // محل «@»
        if (start < 0 || start > t.length) return
        val newText = t.substring(0, start) + "@$handle " + t.substring(cursor.coerceAtMost(t.length))
        box.setText(newText)
        box.setSelection((start + handle.length + 2).coerceAtMost(box.text.length))
    }

    // ─────────────────────────────────────────────────────────────
    // منوی پیام و واکنش‌ها
    // ─────────────────────────────────────────────────────────────

    private fun showActions(m: ChatMessage, anchor: View) {
        val mine = m.senderId == myUid && !m.isAi
        val owner = m.senderId == myUid
        // دو ردیف واکنش: «ثابت» (ایموجی یا استیکر ثابت) و «متحرک» (ایموجی یا استیکر متحرک)
        val staticKind = ReactionSource.staticKind(this)
        val animKind = ReactionSource.animKind(this)
        var quick = ReactionSource.items(this, staticKind)
        val animQuick = ReactionSource.items(this, animKind)
        var hint: String? = null
        if (quick.isEmpty()) {
            // از نوع ثابتِ انتخابی چیزی نصب نیست → ایموجی ثابت نشان می‌دهیم
            quick = ChatRepository.REACTIONS
            if (staticKind != ReactionKind.STATIC_EMOJI) {
                hint = AppLang.t("از این نوع چیزی نصب نیست؛ با ⚙ نوع را عوض کنید یا پک اضافه کنید.", "None of this type is installed; change the type with ⚙ or add a pack.")
            }
        }
        if (animQuick.isEmpty() && hint == null) {
            hint = AppLang.t("ایموجی/استیکر متحرکی نصب نیست؛ با ⚙ نوع را عوض کنید یا پک اضافه کنید.", "No animated emoji/sticker is installed; change the type with ⚙ or add a pack.")
        }

        val items = ArrayList<TalarMessageMenu.Item>()
        fun add(label: String, destructive: Boolean = false, action: () -> Unit) {
            items += TalarMessageMenu.Item(label, destructive, action)
        }
        add(AppLang.t("↩ پاسخ", "↩ Reply")) { startReply(m) }
        add(AppLang.t("👥 لیست واکنش‌دهنده‌ها", "👥 Reactors list")) { showReactors(m) }
        add(AppLang.t("🖼 کارت تصویری", "🖼 Image card")) { MessageCard.show(this, m.text) }
        add(AppLang.t("🔔 یادم بینداز", "🔔 Remind me")) { ChatReminders.pick(this, TalarHall.ONLINE, m.text) }
        add(AppLang.t("🔊 خواندن با صدا", "🔊 Read aloud")) { com.example.persianfontkeyboard.SpeechQuick.speak(this, com.example.persianfontkeyboard.SpeechQuick.chatSafe(m.text)) }
        add(AppLang.t("🎙 تبدیل به وویس (فقط برای من)", "🎙 Convert to voice (only for me)")) { textToLocalVoice(m.text) }
        if (!owner && !m.isAi && m.senderId.isNotBlank()) {
            add(AppLang.t("🚫 مسدود کردن (فقط برای من)", "🚫 Block (only for me)")) {
                TalarLocalOutbox.hide(this, m.senderId)
                rebuildRows()
            }
        }
        if (TalarLocalOutbox.hidden(this).isNotEmpty()) {
            add(AppLang.t("♻ رفع همهٔ مسدودی‌های شخصی", "♻ Lift all my blocks")) {
                TalarLocalOutbox.unhideAll(this)
                rebuildRows()
            }
        }
        add(AppLang.t("🔗 کپی لینک پیام", "🔗 Copy message link")) { copyLink(m) }
        add(AppLang.t("📋 کپی متن", "📋 Copy text")) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("chat", m.text))
            toast(AppLang.t("کپی شد", "Copied"))
        }
        add(AppLang.t("🌐 ترجمهٔ پیام", "🌐 Translate message")) { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, m.text, "talar") }
        TalarLinks.extractId(m.text)?.let { linked ->
            add(AppLang.t("↗ رفتن به پیام لینک‌شده", "↗ Go to the linked message")) { jumpToMessage(linked) }
        }
        add(AppLang.t("↪ فروارد به پیام‌های ذخیره‌شدهٔ من", "↪ Forward to my saved messages")) { forwardToSaved(m) }
        if (admin) {
            add(
                if (pins.any { it.id == m.id }) AppLang.t("📍 برداشتن پین", "📍 Unpin")
                else AppLang.t("📌 پین کردن برای همه", "📌 Pin for everyone")
            ) { togglePin(m) }
        }
        add(AppLang.t("🤖 پرسیدن از Claude دربارهٔ این پیام", "🤖 Ask Claude about this message")) {
            startReply(m)
            box.setText("@claude ")
            box.setSelection(box.text.length)
        }
        if (!m.isAi && m.senderId.isNotBlank()) {
            add(AppLang.t("👤 مشاهدهٔ نمایهٔ ${m.senderName}", "👤 View ${m.senderName}'s profile")) {
                startActivity(UserProfileActivity.intent(this, uid = m.senderId, handle = m.senderHandle))
            }
        }
        if (mine) add(AppLang.t("✏️ ویرایش", "✏️ Edit")) { startEdit(m) }
        add(AppLang.t("☑ انتخاب (چند پیام)", "☑ Select (multiple)")) { toggleSelect(m.id) }
        if (canDelete(m)) add(AppLang.t("🗑 حذف", "🗑 Delete"), destructive = true) { confirmDelete(m) }
        if (admin && !owner && !m.isAi && m.senderId.isNotBlank()) {
            add(AppLang.t("⛔ محدودکردن نوشتن این کاربر", "⛔ Restrict this user from writing")) { moderate(m, ban = true) }
            add(AppLang.t("✅ رفع محدودیت این کاربر", "✅ Lift this user's restriction")) { moderate(m, ban = false) }
        }
        if (superAdmin && !owner && !m.isAi && m.senderId.isNotBlank()) {
            add(AppLang.t("🧹 پاک‌کردن همهٔ پیام‌های این کاربر", "🧹 Delete all messages of this user"), destructive = true) {
                confirmDeleteAllOf(m.senderId, m.senderName)
            }
        }

        TalarMessageMenu.show(
            this, anchor, mine,
            TalarMessageMenu.Spec(
                reactions = quick,
                myReaction = m.reactions[myUid],
                animReactions = animQuick,
                myAnimReaction = m.reactionsAnim[myUid],
                hint = hint,
                onReact = { react(m, it, animated = false) },
                onReactAnim = { react(m, it, animated = true) },
                onMore = { pickReaction(m) },
                onKindSettings = { chooseReactionKind { showActions(m, anchor) } },
                items = items
            )
        )
    }

    /**
     * کاربر تعیین می‌کند در پنجرهٔ واکنش سریع کدام نوع نشان داده شود. انتخاب هر نوع فقط ردیف هم‌نوعش را عوض می‌کند:
     * ایموجی/استیکر «ثابت» ردیف اول، ایموجی/استیکر «متحرک» ردیف دوم. نوع‌های فعال با ✓ مشخص‌اند.
     */
    private fun chooseReactionKind(after: () -> Unit) {
        val kinds = ReactionKind.values()
        val active = setOf(ReactionSource.staticKind(this), ReactionSource.animKind(this))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("نوع واکنش‌ها در پنجرهٔ سریع", "Reaction type in the quick bar"))
            .setItems(
                kinds.map { (if (it in active) "✓  " else "     ") + ReactionSource.title(it) }.toTypedArray()
            ) { _, i ->
                ReactionSource.setKind(this, kinds[i])
                after()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ─────────────────────────────────────────────────────────────
    // انتخاب چندتایی و حذف گروهی
    // ─────────────────────────────────────────────────────────────

    private fun canDelete(m: ChatMessage): Boolean =
        m.senderId == myUid || admin || (m.isAi && m.askerId == myUid)

    private fun toggleSelect(id: String) {
        if (!selected.add(id)) selected.remove(id)
        onSelectionChanged()
    }

    private fun clearSelection() {
        if (selected.isEmpty()) return
        selected.clear()
        onSelectionChanged()
    }

    private fun onSelectionChanged() {
        val on = selecting
        selBar.visibility = if (on) View.VISIBLE else View.GONE
        if (on) statsBar.visibility = View.GONE
        else if (rv.visibility == View.VISIBLE && AuthRepository.isSignedIn()) statsBar.visibility = View.VISIBLE
        selCount.text = AppLang.t("${talarNum(selected.size.toLong())} پیام انتخاب شد", "${selected.size} selected")
        adapter.notifyDataSetChanged()
    }

    private fun selectedMessages(): List<ChatMessage> =
        rows.filterIsInstance<Row.Msg>().map { it.m }.filter { it.id in selected }   // به ترتیب زمان

    private fun copySelected() {
        val text = selectedMessages().joinToString("\n\n") { "${if (it.isAi) "Claude" else it.senderName}: ${it.text}" }
        if (text.isBlank()) return
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("chat", text))
        toast(AppLang.t("پیام‌های انتخاب‌شده کپی شد.", "Selected messages copied."))
        clearSelection()
    }

    /** فروارد همهٔ پیام‌های انتخاب‌شده (به ترتیب زمان) به «پیام‌های ذخیره‌شدهٔ من». */
    private fun forwardSelected() {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
            return
        }
        val picked = selectedMessages()
        if (picked.isEmpty()) return
        lifecycleScope.launch {
            var ok = 0
            var lastError: Throwable? = null
            for (m in picked) {
                runSafely { SavedMessagesRepository.forward(m) }
                    .onSuccess { ok++ }
                    .onFailure { lastError = it }
            }
            if (ok == 0) {
                toast(friendlyError(lastError ?: IllegalStateException()))
                return@launch
            }
            clearSelection()
            AlertDialog.Builder(this@TalarActivity)
                .setMessage(
                    AppLang.t(
                        "${talarNum(ok.toLong())} پیام به «پیام‌های ذخیره‌شدهٔ من» فروارد شد.",
                        "$ok messages were forwarded to “My saved messages”."
                    ) + if (ok < picked.size) AppLang.t("\n(${talarNum((picked.size - ok).toLong())} پیام فروارد نشد.)", "\n(${picked.size - ok} failed.)") else ""
                )
                .setPositiveButton(AppLang.t("باز کردن", "Open")) { _, _ ->
                    startActivity(Intent(this@TalarActivity, SavedMessagesActivity::class.java))
                }
                .setNegativeButton(AppLang.t("ماندن در تالار", "Stay in the forum"), null)
                .showStyled()
        }
    }

    private fun deleteSelected() {
        val picked = selectedMessages()
        val ok = picked.filter { canDelete(it) }
        if (ok.isEmpty()) {
            toast(AppLang.t("هیچ‌کدام از پیام‌های انتخابی را نمی‌توانید حذف کنید.", "You can't delete any of the selected messages."))
            return
        }
        val skipped = picked.size - ok.size
        AlertDialog.Builder(this)
            .setMessage(
                AppLang.t("${talarNum(ok.size.toLong())} پیام حذف شود؟", "Delete ${ok.size} messages?") +
                    if (skipped > 0) AppLang.t("\n(${talarNum(skipped.toLong())} پیام دیگران حذف نمی‌شود.)", "\n($skipped messages by others will be skipped.)") else ""
            )
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { TalarAdminOps.deleteMessages(ok.map { it.id }, alsoUnpin = admin) }
                        .onSuccess {
                            removeLocally(ok.map { m -> m.id }.toHashSet())
                            selected.clear()
                            onSelectionChanged()
                        }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun removeLocally(ids: Set<String>) {
        older = older.filter { it.id !in ids }
        live = live.filter { it.id !in ids }
        rebuildRows()
    }

    // ─────────────────────────────────────────────────────────────
    // ابزار ادمین اصلی: پس‌زمینه، پاک‌کردن پیام‌های یک کاربر / همه
    // ─────────────────────────────────────────────────────────────

    private fun showAdminTools() {
        if (!superAdmin) return
        val items = listOf<Pair<String, () -> Unit>>(
            AppLang.t("🎨 پس‌زمینهٔ تالار (برای همه)", "🎨 Forum background (for everyone)") to { pickBackground() },
            AppLang.t("👥 اعضای تالار", "👥 Forum members") to { startActivity(Intent(this, TalarMembersActivity::class.java)) },
            AppLang.t("🧹 پاک‌کردن همهٔ پیام‌های یک کاربر", "🧹 Delete all messages of one user") to { askHandleForWipe() },
            AppLang.t("🧨 پاک‌کردن همهٔ پیام‌های تالار", "🧨 Delete ALL forum messages") to { confirmWipeAll() }
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("مدیریت تالار (ادمین اصلی)", "Forum admin (main admin)"))
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun askHandleForWipe() {
        val et = input(AppLang.t("آیدی کاربر، مثلاً ali_k", "User ID, e.g. ali_k"))
        val wrap = FrameLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(et) }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پیام‌های کدام کاربر پاک شود؟", "Whose messages should be deleted?"))
            .setView(wrap)
            .setPositiveButton(AppLang.t("ادامه", "Next")) { _, _ ->
                val h = ProfileRepository.normalizeHandle(et.text.toString())
                if (h.isEmpty()) return@setPositiveButton
                lifecycleScope.launch {
                    val uid = runCatching { ProfileRepository.uidForHandle(h) }.getOrNull()
                    if (uid == null) toast(AppLang.t("کاربری با این آیدی پیدا نشد.", "No user with this ID."))
                    else confirmDeleteAllOf(uid, "@$h")
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmDeleteAllOf(uid: String, name: String) {
        if (!superAdmin) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پاک‌کردن همهٔ پیام‌های $name؟", "Delete all messages of $name?"))
            .setMessage(AppLang.t("همهٔ پیام‌های این کاربر در تالار برای همیشه حذف می‌شود و برگشت‌پذیر نیست.", "All of this user's forum messages will be deleted permanently."))
            .setPositiveButton(AppLang.t("پاک شود", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { TalarAdminOps.deleteAllByUser(uid) }
                        .onSuccess { n ->
                            older = older.filter { it.senderId != uid }
                            live = live.filter { it.senderId != uid }
                            rebuildRows()
                            toast(AppLang.t("${talarNum(n.toLong())} پیام حذف شد.", "$n messages deleted."))
                        }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmWipeAll() {
        if (!superAdmin) return
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پاک‌کردن کل تالار؟", "Delete the whole forum?"))
            .setMessage(AppLang.t("پیام‌های همهٔ کاربران (و Claude) و پین‌ها حذف می‌شود.", "Messages of all users (and Claude) and pins will be deleted."))
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("آخرین تأیید", "Final confirmation"))
                    .setMessage(AppLang.t("این کار برگشت‌پذیر نیست. مطمئنید؟", "This can't be undone. Are you sure?"))
                    .setPositiveButton(AppLang.t("بله، همه پاک شود", "Yes, delete everything")) { _, _ ->
                        lifecycleScope.launch {
                            runSafely { TalarAdminOps.deleteAll() }
                                .onSuccess { n ->
                                    older = emptyList()
                                    live = emptyList()
                                    hasMore = false
                                    rebuildRows()
                                    toast(AppLang.t("${talarNum(n.toLong())} پیام حذف شد.", "$n messages deleted."))
                                }
                                .onFailure { toast(friendlyError(it)) }
                        }
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun roundClip(v: View, rDp: Int) {
        v.outlineProvider = object : android.view.ViewOutlineProvider() {
            override fun getOutline(view: View, outline: android.graphics.Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, dp(rDp).toFloat())
            }
        }
        v.clipToOutline = true
    }

    /** شبکهٔ پیش‌نمایش پس‌زمینه‌ها؛ انتخاب = اعمال برای همهٔ کاربران (لحظه‌ای). */
    private fun pickBackground() {
        if (!superAdmin) return
        val current = bgId.ifBlank { TalarBackgrounds.DEFAULT_ID }
        val grid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        var dlg: AlertDialog? = null
        for (chunk in TalarBackgrounds.ALL.chunked(3)) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (p in chunk) {
                val cell = FrameLayout(this).apply {
                    background = TalarBackgrounds.drawable(this@TalarActivity, p.id)
                        ?: roundBg(color(R.attr.appBackground), color(R.attr.appSecondaryText), 0)
                    roundClip(this, 12)
                    setOnClickListener { dlg?.dismiss(); applyBackgroundForAll(p.id) }
                }
                cell.addView(
                    TextView(this).apply {
                        text = p.title()
                        textSize = 10.5f
                        gravity = Gravity.CENTER
                        setTextColor(Color.WHITE)
                        setBackgroundColor(0x99000000.toInt())
                        setPadding(dp(4), dp(4), dp(4), dp(4))
                        maxLines = 2
                    },
                    FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)
                )
                if (p.id == current) {
                    cell.addView(
                        TextView(this).apply {
                            text = "✓"
                            textSize = 14f
                            gravity = Gravity.CENTER
                            setTextColor(color(R.attr.appOnAccent))
                            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(color(R.attr.appAccent)) }
                        },
                        FrameLayout.LayoutParams(dp(24), dp(24), Gravity.TOP or Gravity.LEFT).apply { setMargins(dp(6), dp(6), 0, 0) }
                    )
                }
                row.addView(cell, LinearLayout.LayoutParams(0, dp(120), 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            }
            // ردیف ناقص را با خانهٔ خالی پر می‌کنیم تا عرض خانه‌ها برابر بماند
            repeat(3 - chunk.size) { row.addView(View(this), LinearLayout.LayoutParams(0, dp(120), 1f)) }
            grid.addView(row)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(grid) }
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("پس‌زمینهٔ تالار برای همه", "Forum background for everyone"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun applyBackgroundForAll(id: String) {
        bgId = id
        applyBackground()
        lifecycleScope.launch {
            runSafely { TalarBackgroundConfig.set(id) }
                .onSuccess { toast(AppLang.t("پس‌زمینه برای همه اعمال شد.", "The background was applied for everyone.")) }
                .onFailure {
                    toast(
                        if (it.message?.contains("PERMISSION_DENIED") == true)
                            AppLang.t("فقط ادمین اصلی می‌تواند پس‌زمینه را عوض کند (قوانین Firestore را به‌روز کرده‌اید؟).", "Only the main admin can change the background (did you update the Firestore rules?).")
                        else friendlyError(it)
                    )
                }
        }
    }

    /** فروارد پیام تالار به «پیام‌های ذخیرهٔ من» (خصوصی؛ فقط خود کاربر می‌بیند). */
    private fun forwardToSaved(m: ChatMessage) {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
            return
        }
        lifecycleScope.launch {
            runSafely { SavedMessagesRepository.forward(m) }
                .onSuccess {
                    AlertDialog.Builder(this@TalarActivity)
                        .setMessage(AppLang.t("پیام به «پیام‌های ذخیره‌شدهٔ من» فروارد شد.", "The message was forwarded to “My saved messages”."))
                        .setPositiveButton(AppLang.t("باز کردن", "Open")) { _, _ ->
                            startActivity(Intent(this@TalarActivity, SavedMessagesActivity::class.java))
                        }
                        .setNegativeButton(AppLang.t("ماندن در تالار", "Stay in the forum"), null)
                        .showStyled()
                }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun pickReaction(m: ChatMessage) {
        if (!AuthRepository.isSignedIn()) return
        // ایموجی‌های واکنش هم با «فونت ایموجی» انتخاب‌شده نشان داده می‌شوند؛ «➕»: هر ایموجی دیگر، از جمله سفارشی و متحرک
        EffectUi.pickReaction(this, ChatRepository.REACTIONS) { react(m, it) }
    }

    /**
     * [animated] = جایگاه واکنش: false ثابت، true متحرک. اگر داده نشود، از روی خودِ ایموجی/استیکر تشخیص داده می‌شود
     * (مثلاً وقتی از «➕» ایموجی متحرک انتخاب شده).
     */
    private fun react(m: ChatMessage, emoji: String, animated: Boolean = ReactionSource.isAnimated(this, emoji)) {
        if (banned) return
        // واکنش متحرکِ تازه، مثل تلگرام تمام‌صفحه پخش می‌شود
        if (animated && m.reactionsAnim[myUid] != emoji) com.example.persianfontkeyboard.EffectPlayer.play(this, emoji)
        lifecycleScope.launch {
            runSafely { ChatRepository.react(m, emoji, animated) }.onFailure { toast(friendlyError(it)) }
        }
    }

    /** «لیست واکنش‌دهنده‌ها»: افرادی که واکنش ثابت و واکنش متحرک زده‌اند، جدا از هم؛ لمس نام = نمایهٔ کاربر. */
    private fun showReactors(m0: ChatMessage) {
        val m = (older + live).firstOrNull { it.id == m0.id } ?: m0
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        val scroll = android.widget.ScrollView(this).apply { addView(box) }
        val loading = label(AppLang.t("در حال دریافت…", "Loading…"), 13f, secondary = true)
        box.addView(loading)
        val dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("👥 لیست واکنش‌دهنده‌ها", "👥 Reactors list"))
            .setView(scroll)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()

        val uids = (m.reactions.keys + m.reactionsAnim.keys).filter { it.isNotBlank() }
        if (uids.isEmpty()) {
            loading.text = AppLang.t("هنوز کسی به این پیام واکنش نداده است.", "Nobody has reacted to this message yet.")
            return
        }
        lifecycleScope.launch {
            val profiles = runCatching { ChatRepository.profilesOf(uids) }.getOrDefault(emptyMap())
            if (isFinishing || !dlg.isShowing) return@launch
            box.removeAllViews()

            fun section(title: String, map: Map<String, String>) {
                if (map.isEmpty()) return
                box.addView(
                    label("$title (${talarNum(map.size.toLong())})", 13f, bold = true),
                    LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(4) }
                )
                for ((uid, reaction) in map) {
                    val p = profiles[uid]
                    val name = p?.name?.takeIf { it.isNotBlank() } ?: AppLang.t("کاربر", "User")
                    val handle = p?.handle.orEmpty()
                    val row = LinearLayout(this@TalarActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(4), dp(6), dp(4), dp(6))
                        setOnClickListener {
                            dlg.dismiss()
                            startActivity(UserProfileActivity.intent(this@TalarActivity, uid = uid, handle = handle))
                        }
                    }
                    row.addView(
                        AvatarFactory.view(
                            this@TalarActivity, name, p?.emoji.orEmpty(),
                            p?.color ?: AvatarFactory.colorIndexFor(uid), 34
                        ),
                        LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) }
                    )
                    val names = LinearLayout(this@TalarActivity).apply { orientation = LinearLayout.VERTICAL }
                    names.addView(label(name + if (uid == myUid) AppLang.t(" (شما)", " (you)") else "", 14f, bold = true))
                    if (handle.isNotBlank()) names.addView(label("@$handle", 11f, secondary = true))
                    row.addView(names, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(
                        TextView(this@TalarActivity).apply {
                            EmojiText.setText(this, ReactionSource.displayForm(this@TalarActivity, reaction))
                            textSize = 20f
                        },
                        LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) }
                    )
                    box.addView(row, LinearLayout.LayoutParams(-1, -2))
                }
            }
            section(AppLang.t("😀 واکنش ثابت", "😀 Static reaction"), m.reactions.filterKeys { it.isNotBlank() })
            section(AppLang.t("✨ واکنش متحرک", "✨ Animated reaction"), m.reactionsAnim.filterKeys { it.isNotBlank() })
        }
    }

    private fun confirmDelete(m: ChatMessage) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این پیام حذف شود؟", "Delete this message?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { ChatRepository.delete(m.id) }
                        .onSuccess {
                            if (admin && pins.any { it.id == m.id }) runCatching { ChatRepository.unpin(m.id) }
                            older = older.filter { it.id != m.id }
                            live = live.filter { it.id != m.id }
                            rebuildRows()
                        }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun moderate(m: ChatMessage, ban: Boolean) {
        lifecycleScope.launch {
            runSafely { if (ban) ChatRepository.ban(m.senderId, m.senderName) else ChatRepository.unban(m.senderId) }
                .onSuccess { toast(if (ban) AppLang.t("کاربر محدود شد.", "The user was restricted.") else AppLang.t("محدودیت برداشته شد.", "The restriction was lifted.")) }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("راهنمای تالار", "Forum help"))
            .setMessage(
                AppLang.t("• روی هر پیام بزنید: بالای آن واکنش سریع (با ⚙ نوعش را انتخاب کنید: ایموجی یا استیکر، ثابت یا متحرک) و زیرش پاسخ، کپی لینک، کپی، فروارد، ویرایش یا حذف.\n", "• Tap any message: quick reactions on top (choose their type with ⚙: emoji or sticker, static or animated), and below it reply, copy link, copy, forward, edit or delete.\n") +
                    AppLang.t("• «🔗 کپی لینک پیام» لینک اختصاصی همان پیام را می‌دهد؛ هر کس لینک را باز کند به همان پیام می‌پرد.\n", "• “🔗 Copy message link” gives that message's own link; opening it jumps to the message.\n") +
                    AppLang.t("• ضربهٔ طولانی روی یک پیام = انتخاب چندتایی (کپی یا حذف چند پیام با هم).\n", "• Long-press a message = multi-select (copy or delete several at once).\n") +
                    AppLang.t("• 🔍 بالای صفحه: جستجو در پیام‌ها؛ با ▲ و ▼ بین نتیجه‌ها بروید (اگر نتیجهٔ قدیمی‌تر بارگذاری نشده بود خودکار آورده می‌شود).\n", "• 🔍 at the top: search messages; use ▲ and ▼ to move between results (older pages are loaded automatically).\n") +
                    AppLang.t("• هر پیام را به چپ یا راست بکشید تا فوراً به آن پاسخ بدهید (↩).\n", "• Swipe a message left or right to reply to it instantly (↩).\n") +
                    AppLang.t("• در انتخاب چندتایی: ☑ انتخاب همه، ⇳ انتخاب همهٔ پیام‌های بین اولین و آخرین پیام انتخاب‌شده، ↪ فروارد.\n", "• In multi-select: ☑ select all, ⇳ select everything between the first and last selected, ↪ forward.\n") +
                    AppLang.t("• اگر پیام نخوانده داشته باشید، دکمهٔ «⬆ پیام نخوانده» بالا می‌آید و شما را به اولین پیام نخوانده می‌برد.\n", "• If you have unread messages, a “⬆ unread” button appears at the top and takes you to the first unread one.\n") +
                    AppLang.t("• نوار بالا تعداد اعضا و آنلاین‌ها را نشان می‌دهد؛ آن را لمس کنید تا فهرست اعضا باز شود.\n", "• The top bar shows members and online counts; tap it for the member list.\n") +
                    AppLang.t("• پیام‌های پین‌شده بالای صفحه نمایش داده می‌شوند؛ آن را لمس کنید تا به پیام بروید. پین کردن با ادمین است.\n", "• Pinned messages are shown at the top; tap it to jump to the message. Pinning is done by the admin.\n") +
                    AppLang.t("• «↪ فروارد به پیام‌های ذخیره‌شدهٔ من» پیام را برای خودتان نگه می‌دارد (خصوصی)؛ دکمهٔ 🔖 بالای صفحه آن‌ها را باز می‌کند و می‌توانید در آن یادداشت هم بنویسید.\n", "• “↪ Forward to my saved messages” keeps the message for yourself (private); the 🔖 button at the top opens them and you can write notes there too.\n") +
                    AppLang.t("• روی دکمهٔ ➤ ارسال ضربهٔ طولانی بزنید تا یک افکت متحرک (مثل 🔥) به پیام اضافه کنید؛ با لمس ایموجی کنار ساعت پیام، انیمیشن تمام‌صفحه پخش می‌شود.\n", "• Long-press the ➤ send button to add an animated effect (like 🔥) to your message; tap the emoji next to the message time to play the full-screen animation.\n") +
                    AppLang.t("• با @آیدی کاربری را نام ببرید تا اعلان بگیرد.\n", "• Mention a user with @id so they get a notification.\n") +
                    AppLang.t("• با نوشتن @claude یا زدن 🤖 (یا پاسخ دادن به پیام Claude) از Claude سؤال بپرسید؛ پاسخ او برای همه نمایش داده می‌شود.\n", "• Ask Claude by writing @claude or tapping 🤖 (or replying to a Claude message); his answer is shown to everyone.\n") +
                    AppLang.t("• روی نام یا آواتار کسی بزنید تا نمایه و راه‌های ارتباطی عمومی‌اش را ببینید.\n", "• Tap a name or avatar to see that person's profile and public contact methods.\n") +
                    AppLang.t("• لطفاً محترمانه بنویسید؛ ادمین می‌تواند پیام‌ها را حذف یا نوشتن را محدود کند.", "• Please write respectfully; the admin can delete messages or restrict writing.")
            )
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .showStyled()
    }

    // ─────────────────────────────────────────────────────────────
    // نمایش پیام‌ها
    // ─────────────────────────────────────────────────────────────

    private fun nameColor(m: ChatMessage): Int =
        if (m.isAi) AvatarFactory.color(10)
        else AvatarFactory.color(if (m.senderColor >= 0) m.senderColor else AvatarFactory.colorIndexFor(m.senderId))

    private fun bubbleBackground(mine: Boolean, ai: Boolean, highlighted: Boolean, tailSmall: Boolean): GradientDrawable {
        val r = dp(16).toFloat()
        val s = dp(4).toFloat()
        // ‌گوشهٔ نزدیک به آواتار/لبه کوچک‌تر می‌شود
        val radii = if (mine) floatArrayOf(r, r, r, r, s, s, r, r) else floatArrayOf(r, r, r, r, r, r, s, s)
        return GradientDrawable().apply {
            cornerRadii = if (tailSmall) radii else floatArrayOf(r, r, r, r, r, r, r, r)
            setColor(if (mine) color(R.attr.appAccent) else color(R.attr.appSurface))
            if (highlighted) setStroke(dp(2), color(R.attr.appAccent))
            else if (ai) setStroke(dp(1), AvatarFactory.color(10))
        }
    }

    private fun mentionSpans(text: String, base: Int, mine: Boolean): SpannableString {
        val sp = SpannableString(text)
        val accent = if (mine) base else AvatarFactory.color(4)
        for (mt in Regex("@[A-Za-z0-9_]{3,20}").findAll(text)) {
            sp.setSpan(ForegroundColorSpan(accent), mt.range.first, mt.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sp.setSpan(android.text.style.StyleSpan(Typeface.BOLD), mt.range.first, mt.range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return sp
    }

    private fun bindMessage(row: LinearLayout, r: Row.Msg) {
        val m = r.m
        row.removeAllViews()
        val mine = m.senderId == myUid && !m.isAi
        val textCol = if (mine) color(R.attr.appOnAccent) else textColor()
        val subCol = if (mine) Color.argb(200, Color.red(textCol), Color.green(textCol), Color.blue(textCol)) else color(R.attr.appSecondaryText)

        row.gravity = if (mine) Gravity.RIGHT else Gravity.LEFT
        val isSel = m.id in selected
        val acc = color(R.attr.appAccent)
        row.setBackgroundColor(if (isSel) Color.argb(40, Color.red(acc), Color.green(acc), Color.blue(acc)) else Color.TRANSPARENT)
        if (selecting) {
            row.addView(
                TextView(this).apply {
                    text = if (isSel) "✓" else ""
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(color(R.attr.appOnAccent))
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        if (isSel) setColor(acc) else { setColor(Color.TRANSPARENT); setStroke(dp(2), color(R.attr.appSecondaryText)) }
                    }
                },
                LinearLayout.LayoutParams(dp(22), dp(22)).apply { gravity = Gravity.BOTTOM; marginStart = dp(2); marginEnd = dp(6) }
            )
        }
        (row.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = if (r.first) dp(8) else dp(2)

        // آواتار (فقط برای دیگران و فقط اول هر گروه)
        if (!mine) {
            if (r.first) {
                val av = if (m.isAi) AvatarFactory.view(this, "C", "🤖", 10, 34)
                else AvatarFactory.view(this, m.senderName, m.senderEmoji, if (m.senderColor >= 0) m.senderColor else AvatarFactory.colorIndexFor(m.senderId), 34)
                if (!m.isAi) av.setOnClickListener {
                    startActivity(UserProfileActivity.intent(this, uid = m.senderId, handle = m.senderHandle))
                }
                row.addView(av, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(6); gravity = Gravity.BOTTOM })
            } else {
                row.addView(View(this), LinearLayout.LayoutParams(dp(40), 1))
            }
        }

        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bubbleBackground(mine, m.isAi, highlightId == m.id || isSel, r.first || true)
            setPadding(dp(11), dp(7), dp(11), dp(6))
            // لمس: منوی پیام (واکنش سریع + گزینه‌ها)؛ در حالت انتخاب: انتخاب/لغو. ضربهٔ طولانی: شروع انتخاب چندتایی
            setOnClickListener { if (selecting) toggleSelect(m.id) else showActions(m, this) }
            setOnLongClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                toggleSelect(m.id)
                true
            }
        }

        if (!mine && r.first) {
            val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val nm = TextView(this).apply {
                text = if (m.isAi) "Claude" else m.senderName
                textSize = 12.5f
                setTypeface(Typeface.DEFAULT_BOLD)
                setTextColor(nameColor(m))
                if (!m.isAi) setOnClickListener {
                    startActivity(UserProfileActivity.intent(this@TalarActivity, uid = m.senderId, handle = m.senderHandle))
                }
            }
            head.addView(nm, LinearLayout.LayoutParams(-2, -2))
            if (m.isAi) {
                head.addView(
                    TextView(this).apply {
                        text = "AI"
                        textSize = 9.5f
                        setTypeface(Typeface.DEFAULT_BOLD)
                        setTextColor(Color.WHITE)
                        background = roundBg(AvatarFactory.color(10), 0, 6)
                        setPadding(dp(5), dp(1), dp(5), dp(1))
                    },
                    LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) }
                )
            } else if (m.senderHandle.isNotBlank()) {
                head.addView(
                    label("@${m.senderHandle}", 10.5f, secondary = true),
                    LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) }
                )
            }
            bubble.addView(head, LinearLayout.LayoutParams(-2, -2))
        }

        // نقل‌قول پیام اصلی
        if (m.replyToId != null) {
            val q = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                background = roundBg(Color.argb(if (mine) 40 else 22, 128, 128, 128), 0, 8)
                setPadding(dp(8), dp(5), dp(8), dp(5))
                setOnClickListener { scrollToMessage(m.replyToId) }
            }
            q.addView(
                View(this).apply { setBackgroundColor(if (mine) textCol else AvatarFactory.color(4)) },
                LinearLayout.LayoutParams(dp(3), -1).apply { marginEnd = dp(6) }
            )
            val qc = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            qc.addView(TextView(this).apply {
                text = m.replyToName.orEmpty()
                textSize = 11f
                setTypeface(Typeface.DEFAULT_BOLD)
                setTextColor(textCol)
            })
            qc.addView(TextView(this).apply {
                EmojiText.setText(this, m.replyToText.orEmpty())
                textSize = 11.5f
                DictFontPrefs.applyFace(this)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(subCol)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            })
            q.addView(qc, LinearLayout.LayoutParams(0, -2, 1f))
            bubble.addView(q, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        }

        val body = TextView(this).apply {
            EmojiText.setText(this, highlightSearch(mentionSpans(m.text, textCol, mine)))
            DictFontPrefs.apply(this, 14.5f, 16f)
            setTextColor(textCol)
            setLineSpacing(0f, 1.2f)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
        }
        bubble.addView(body, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
        speaker.bind(m.id, body, m.text) { highlightSearch(mentionSpans(m.text, textCol, mine)) }
        bubble.addView(speaker.icon(m.id, textCol))
        com.example.persianfontkeyboard.translate.TranslateInline.attach(this, bubble, m.text, textCol, "talar")

        // زمان و وضعیت
        val meta = listOf(
            if (m.at > 0L) TehranTime.time(m.at) else "",
            if (m.editedAt > 0L) AppLang.t("ویرایش‌شده", "edited") else "",
            // مثل تلگرام: یک تیک = ارسال در جریان است، دو تیک = با موفقیت به سرور رسید
            if (mine) (if (m.pending) "✓" else "✓✓") else ""
        ).filter { it.isNotBlank() }.joinToString("  ")
        // ایموجیِ افکت (ثابت) کنار ساعت؛ با لمس آن انیمیشن تمام‌صفحه پخش می‌شود
        val metaRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        if (m.effect.isNotEmpty()) {
            metaRow.addView(EffectUi.badge(this, m.effect), LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
        }
        metaRow.addView(
            TextView(this).apply {
                text = meta
                textSize = 10f
                setTextColor(subCol)
            },
            LinearLayout.LayoutParams(-2, -2)
        )
        bubble.addView(metaRow, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2); gravity = Gravity.END })

        // واکنش‌ها: دو جایگاه جدا (ثابت و متحرک)؛ هر کاربر می‌تواند از هر کدام یکی زده باشد
        if (m.reactions.isNotEmpty() || m.reactionsAnim.isNotEmpty()) {
            val rr = WrapLayout(this).apply {
                hSpacing = dp(4)
                vSpacing = dp(4)
            }
            fun addChips(map: Map<String, String>, animated: Boolean) {
                val counts = map.values.groupingBy { it }.eachCount()
                val myReact = map[myUid]
                for ((emo, n) in counts) {
                    rr.addView(
                        TextView(this).apply {
                            EmojiText.setText(this, "${ReactionSource.displayForm(this@TalarActivity, emo)} $n")
                            textSize = 11.5f
                            setTextColor(if (emo == myReact) color(R.attr.appOnAccent) else textColor())
                            background = roundBg(if (emo == myReact) color(R.attr.appAccent) else color(R.attr.appBackground), 0, 12)
                            setPadding(dp(8), dp(3), dp(8), dp(3))
                            setOnClickListener { react(m, emo, animated) }
                        },
                        LinearLayout.LayoutParams(-2, -2)
                    )
                }
            }
            addChips(m.reactions, animated = false)
            addChips(m.reactionsAnim, animated = true)
            bubble.addView(rr, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        }

        row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
        bubble.maxWidth()

        // در حالت انتخاب، هر لمسی روی هر بخشِ ردیف (آواتار، نام، نقل‌قول، واکنش، افکت و فضای خالی کنار حباب)
        // فقط انتخاب/لغوِ همین پیام است؛ لازم نیست دوباره ضربهٔ طولانی بزنید.
        if (selecting) {
            val toggle = View.OnClickListener { toggleSelect(m.id) }
            val toggleLong = View.OnLongClickListener { toggleSelect(m.id); true }
            fun route(v: View) {
                if (v !== row && v.hasOnClickListeners()) v.setOnClickListener(toggle)
                if (v is ViewGroup) for (i in 0 until v.childCount) route(v.getChildAt(i))
            }
            route(row)
            row.setOnClickListener(toggle)
            row.setOnLongClickListener(toggleLong)
        } else {
            row.setOnClickListener(null)
            row.setOnLongClickListener(null)
            row.isClickable = false
            row.isLongClickable = false
        }
    }

    /** عرض حباب را به حدود ۷۸٪ صفحه محدود می‌کند. */
    private fun LinearLayout.maxWidth() {
        val maxPx = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        post {
            if (width > maxPx) {
                layoutParams = (layoutParams as ViewGroup.LayoutParams).also { it.width = maxPx }
                requestLayout()
            }
        }
    }

    private inner class ChatAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private val T_MSG = 0
        private val T_HEAD = 1
        private val T_MORE = 2
        private val T_LOCAL = 3

        private inner class Holder(val box: LinearLayout) : RecyclerView.ViewHolder(box)

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is Row.Msg -> T_MSG
            is Row.Header -> T_HEAD
            Row.LoadMore -> T_MORE
            is Row.Local -> T_LOCAL
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val box = LinearLayout(this@TalarActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            return Holder(box)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val box = (holder as Holder).box
            when (val r = rows[position]) {
                is Row.Local -> {
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = dp(8) }
                    bindLocal(box, r.m)
                }
                is Row.Msg -> {
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = if (r.first) dp(8) else dp(2) }
                    bindMessage(box, r)
                }
                is Row.Header -> {
                    box.removeAllViews()
                    box.gravity = Gravity.CENTER
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(4) }
                    box.addView(
                        label(r.label, 11f, secondary = !r.unread, bold = r.unread).apply {
                            if (r.unread) setTextColor(color(R.attr.appOnAccent))
                            background = roundBg(if (r.unread) color(R.attr.appAccent) else color(R.attr.appSurface), 0, 12)
                            setPadding(dp(12), dp(3), dp(12), dp(3))
                        }
                    )
                }
                Row.LoadMore -> {
                    box.removeAllViews()
                    box.gravity = Gravity.CENTER
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2)
                    box.addView(
                        label(if (loadingOlder) AppLang.t("در حال دریافت…", "Receiving…") else AppLang.t("⬆ بارگذاری پیام‌های قدیمی‌تر", "⬆ Load older messages"), 12f, secondary = true).apply {
                            setPadding(dp(14), dp(8), dp(14), dp(8))
                            setOnClickListener { loadOlder() }
                        }
                    )
                }
            }
        }
    }
}
