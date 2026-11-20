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
import android.text.Editable
import android.text.InputFilter
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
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

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class Msg(val m: ChatMessage, val first: Boolean) : Row()
        object LoadMore : Row()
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
    private lateinit var sendBtn: TextView
    private lateinit var emojiBtn: TextView
    private lateinit var kb: AppKeyboardAttach
    private var emojiVer = -1

    // پیام‌های پین‌شده (برای همه؛ فقط ادمین پین می‌کند)
    private var pins: List<PinnedMessage> = emptyList()
    private var pinIdx = 0
    private var pinListener: ListenerRegistration? = null
    private lateinit var pinBar: LinearLayout
    private lateinit var pinTitle: TextView
    private lateinit var pinText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction(AppLang.t("راهنما", "Help")) { showHelp() }
        addBarAction(AppLang.t("🔖 ذخیره‌شده‌ها", "🔖 Saved")) {
            startActivity(Intent(this, SavedMessagesActivity::class.java))
        }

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

        // ─── فهرست پیام‌ها + دکمهٔ «پیام‌های جدید» ───
        val frame = FrameLayout(this)
        lm = LinearLayoutManager(this).apply { stackFromEnd = true }
        adapter = ChatAdapter()
        rv = RecyclerView(this).apply {
            layoutManager = lm
            adapter = this@TalarActivity.adapter
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
            itemAnimator = null
        }
        frame.addView(rv, FrameLayout.LayoutParams(-1, -1))
        jumpChip = TextView(this).apply {
            textSize = 12.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(color(R.attr.appOnAccent))
            background = roundBg(color(R.attr.appAccent), 0, 18)
            setPadding(dp(14), dp(8), dp(14), dp(8))
            visibility = View.GONE
            setOnClickListener { scrollToBottom(true) }
        }
        frame.addView(
            jumpChip,
            FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(10) }
        )
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) {
                if (isAtBottom()) {
                    unread = 0
                    jumpChip.visibility = View.GONE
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
        sendBtn = TextView(this).apply {
            text = "➤"
            textSize = 18f
            gravity = Gravity.CENTER
            setTextColor(color(R.attr.appOnAccent))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color(R.attr.appAccent))
            }
            setOnClickListener { submit() }
            // ضربهٔ طولانی روی ارسال: انتخاب افکت متحرک (مثل تلگرام)
            setOnLongClickListener {
                performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                openEffectPicker()
                true
            }
            contentDescription = AppLang.t("ارسال (ضربهٔ طولانی: افکت متحرک)", "Send (long-press: animated effect)")
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(aiBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        row.addView(emojiBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        row.addView(box, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4); marginEnd = dp(6) })
        row.addView(sendBtn, LinearLayout.LayoutParams(dp(42), dp(42)))
        composer.addView(row, lp(6))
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
        composer.addView(kb.selector(), lp(4))
        composer.addView(DictFontPrefs.checkBox(this) { applyChatFont() }, lp(0))
    }

    /** پس از تغییر گزینهٔ فونت: کادر نوشتن و پیام‌ها دوباره با فونت انتخاب‌شده نشان داده می‌شوند. */
    private fun applyChatFont() {
        DictFontPrefs.apply(box, 14f, 16f)
        adapter.notifyDataSetChanged()
    }

    override fun onStart() {
        super.onStart()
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
        listener?.remove()
        listener = null
        pinListener?.remove()
        pinListener = null
        super.onStop()
    }

    override fun onDestroy() {
        gen++
        handler.removeCallbacksAndMessages(null)
        listener?.remove()
        listener = null
        pinListener?.remove()
        pinListener = null
        super.onDestroy()
    }

    /** وضعیت ورود/مسدودی را می‌خواند و بر اساس آن کادر نوشتن یا پیام مناسب را نشان می‌دهد؛ سپس به پیام‌ها گوش می‌دهد. */
    private fun refreshAccess() {
        if (!AuthRepository.isSignedIn()) {
            composer.visibility = View.GONE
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
            // ادمین همیشه دسترسی دارد؛ بقیه بسته به «تالار برای همه» و محدودیت شخصی
            val access = if (admin) AppFeatures.ChatAccess.OPEN else AppFeatures.chatAccess(myUid)
            banned = access == AppFeatures.ChatAccess.MUTED
            if (g != gen) return@launch
            if (access == AppFeatures.ChatAccess.ALL_OFF || access == AppFeatures.ChatAccess.BLOCKED) {
                composer.visibility = View.GONE
                rv.visibility = View.GONE
                notice.visibility = View.VISIBLE
                noticeText.text = if (access == AppFeatures.ChatAccess.ALL_OFF)
                    AppLang.t("تالار گفتگو موقتاً توسط مدیر برنامه برای همه غیرفعال شده است.", "The forum has been temporarily disabled for everyone by the app admin.")
                else AppLang.t("دسترسی شما به تالار گفتگو توسط ادمین غیرفعال شده است.", "Your access to the forum has been disabled by the admin.")
                noticeBtn.visibility = View.GONE
                return@launch
            }
            rv.visibility = View.VISIBLE
            if (banned) {
                composer.visibility = View.GONE
                notice.visibility = View.VISIBLE
                noticeText.text = AppLang.t("دسترسی شما به نوشتن در تالار توسط ادمین محدود شده است.", "Your ability to write in the forum has been restricted by the admin.")
                noticeBtn.visibility = View.GONE
            }
            startListening()
        }
    }

    private fun startListening() {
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

        // Claude جواب داد → نشانگر «در حال نوشتن» برداشته می‌شود
        aiWaiting?.let { waiting ->
            if (live.any { it.isAi && it.replyToId == waiting }) setTyping(null)
        }
        rebuildRows()
        val lastMine = live.lastOrNull()?.senderId == myUid
        if (firstLoad || wasAtBottom || lastMine) {
            firstLoad = false
            scrollToBottom(false)
        } else {
            val n = fresh.count { it.senderId != myUid }
            if (n > 0) {
                unread += n
                jumpChip.text = AppLang.t("⬇ $unread پیام جدید", "⬇ $unread new messages")
                jumpChip.visibility = View.VISIBLE
            }
        }
    }

    private fun loadOlder() {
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
                    if (add.isNotEmpty()) lm.scrollToPositionWithOffset(add.size + 1, dp(60))
                }
                .onFailure {
                    loadingOlder = false
                    toast(friendlyError(it))
                }
        }
    }

    private fun rebuildRows() {
        val all = (older + live).distinctBy { it.id }.sortedBy { it.at }
        val out = ArrayList<Row>()
        if (hasMore && all.isNotEmpty()) out.add(Row.LoadMore)
        var prev: ChatMessage? = null
        var prevDay = ""
        for (m in all) {
            val day = if (m.at > 0L) TehranTime.jalaliDate(m.at) else prevDay
            if (day != prevDay && day.isNotEmpty()) {
                out.add(Row.Header(dayLabel(m.at)))
                prevDay = day
            }
            val grouped = prev != null && prev.senderId == m.senderId && !m.isAi.xor(prev.isAi) &&
                m.at - prev.at < 5 * 60_000L && day == (if (prev.at > 0L) TehranTime.jalaliDate(prev.at) else day) &&
                m.replyToId == null
            out.add(Row.Msg(m, first = !grouped))
            prev = m
        }
        rows = out
        adapter.notifyDataSetChanged()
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
        aiBtn.background = if (askToggle) roundBg(color(R.attr.appAccent), 0, 20) else null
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

    private fun showActions(m: ChatMessage) {
        val mine = m.senderId == myUid
        val items = ArrayList<Pair<String, () -> Unit>>()
        items += AppLang.t("↩ پاسخ", "↩ Reply") to { startReply(m) }
        items += AppLang.t("😀 واکنش", "😀 React") to { pickReaction(m) }
        items += AppLang.t("📋 کپی متن", "📋 Copy text") to {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("chat", m.text))
            toast(AppLang.t("کپی شد", "Copied"))
        }
        items += AppLang.t("↪ فروارد به پیام‌های ذخیره‌شدهٔ من", "↪ Forward to my saved messages") to { forwardToSaved(m) }
        if (admin) {
            items += (if (pins.any { it.id == m.id }) AppLang.t("📍 برداشتن پین", "📍 Unpin")
            else AppLang.t("📌 پین کردن برای همه", "📌 Pin for everyone")) to { togglePin(m) }
        }
        items += AppLang.t("🤖 پرسیدن از Claude دربارهٔ این پیام", "🤖 Ask Claude about this message") to {
            startReply(m)
            box.setText("@claude ")
            box.setSelection(box.text.length)
        }
        if (!m.isAi && m.senderId.isNotBlank()) {
            items += AppLang.t("👤 مشاهدهٔ نمایهٔ ${m.senderName}", "👤 View ${m.senderName}'s profile") to {
                startActivity(UserProfileActivity.intent(this, uid = m.senderId, handle = m.senderHandle))
            }
        }
        if (mine && !m.isAi) items += AppLang.t("✏️ ویرایش", "✏️ Edit") to { startEdit(m) }
        if (mine || admin || (m.isAi && m.askerId == myUid)) items += AppLang.t("🗑 حذف", "🗑 Delete") to { confirmDelete(m) }
        if (admin && !mine && !m.isAi && m.senderId.isNotBlank()) {
            items += AppLang.t("⛔ محدودکردن نوشتن این کاربر", "⛔ Restrict this user from writing") to { moderate(m, ban = true) }
            items += AppLang.t("✅ رفع محدودیت این کاربر", "✅ Lift this user's restriction") to { moderate(m, ban = false) }
        }
        AlertDialog.Builder(this)
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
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

    private fun react(m: ChatMessage, emoji: String) {
        if (banned) return
        lifecycleScope.launch {
            runSafely { ChatRepository.react(m, emoji) }.onFailure { toast(friendlyError(it)) }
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
                AppLang.t("• روی هر پیام بزنید: پاسخ، واکنش، کپی، فروارد، ویرایش یا حذف.\n", "• Tap any message: reply, react, copy, forward, edit or delete.\n") +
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

    private fun mentionSpans(text: String, base: Int, mine: Boolean): CharSequence {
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
            background = bubbleBackground(mine, m.isAi, highlightId == m.id, r.first || true)
            setPadding(dp(11), dp(7), dp(11), dp(6))
            setOnClickListener { showActions(m) }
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

        bubble.addView(
            TextView(this).apply {
                EmojiText.setText(this, mentionSpans(m.text, textCol, mine))
                DictFontPrefs.apply(this, 14.5f, 16f)
                setTextColor(textCol)
                setLineSpacing(0f, 1.2f)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) }
        )

        // زمان و وضعیت
        val meta = listOf(
            if (m.at > 0L) TehranTime.time(m.at) else "",
            if (m.editedAt > 0L) AppLang.t("ویرایش‌شده", "edited") else "",
            if (m.pending) "⏳" else ""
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
        bubble.addView(metaRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })

        // واکنش‌ها
        if (m.reactions.isNotEmpty()) {
            val rr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val counts = m.reactions.values.groupingBy { it }.eachCount()
            val myReact = m.reactions[myUid]
            for ((emo, n) in counts) {
                rr.addView(
                    TextView(this).apply {
                        EmojiText.setText(this, "$emo $n")
                        textSize = 11.5f
                        setTextColor(if (emo == myReact) color(R.attr.appOnAccent) else textColor())
                        background = roundBg(if (emo == myReact) color(R.attr.appAccent) else color(R.attr.appBackground), 0, 12)
                        setPadding(dp(8), dp(3), dp(8), dp(3))
                        setOnClickListener { react(m, emo) }
                    },
                    LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) }
                )
            }
            bubble.addView(rr, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(4) })
        }

        row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
        bubble.maxWidth()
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

        private inner class Holder(val box: LinearLayout) : RecyclerView.ViewHolder(box)

        override fun getItemCount(): Int = rows.size

        override fun getItemViewType(position: Int): Int = when (rows[position]) {
            is Row.Msg -> T_MSG
            is Row.Header -> T_HEAD
            Row.LoadMore -> T_MORE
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
                is Row.Msg -> {
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = if (r.first) dp(8) else dp(2) }
                    bindMessage(box, r)
                }
                is Row.Header -> {
                    box.removeAllViews()
                    box.gravity = Gravity.CENTER
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(4) }
                    box.addView(
                        label(r.label, 11f, secondary = true).apply {
                            background = roundBg(color(R.attr.appSurface), 0, 12)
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
