package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.EffectPlayer
import com.example.persianfontkeyboard.EffectUi
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.text.InputFilter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.EmojiFontManager
import com.example.persianfontkeyboard.EmojiText
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TehranTime
import com.example.persianfontkeyboard.showStyled
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

/**
 * «پیام‌های ذخیره‌شدهٔ من»: چت خصوصی با خودم. هم می‌توان در آن یادداشت نوشت
 * و هم پیام‌های تالار عمومی را به آن فروارد کرد (از منوی هر پیام در تالار).
 */
class SavedMessagesActivity : BaseDictActivity() {

    // موتور تبدیل صدا به متن؛ باید هنگام ساخت صفحه ساخته شود تا درخواست اجازهٔ میکروفون ثبت شود
    private val speechInput = SttDialog(this)

    // پیوست و وویس (همان امکانات 📎 تالار آفلاین)؛ همه روی همین گوشی ذخیره می‌شوند
    private val attachHost = TalarOnlineAttachHost(
        act = this,
        composerText = { box.text.toString() },
        sendLocal = { att, caption -> saveLocal(att, caption) },
        sendText = { t ->
            box.setText(t)
            submit()
            OfflineTalarEngine.SendResult.OK
        }
    )
    private val pickBackground = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) lifecycleScope.launch {
            if (TalarUserBackground.import(this@SavedMessagesActivity, uri)) applyBackground()
            else toast(AppLang.t("پس‌زمینه ذخیره نشد.", "Couldn't save the background."))
        }
    }
    private var localViews: OfflineTalarAttachViews? = null
    private var userBg: TalarUserBackground.UserBgDrawable? = null
    private val speaker by lazy { ChatSpeaker(this) }
    private var replyQuote = ""
    private var query = ""
    private var unreadSince = 0L
    private val selected = LinkedHashSet<String>()
    private lateinit var searchBox: EditText
    private lateinit var selBar: LinearLayout
    private lateinit var selCount: TextView

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class Msg(val m: SavedMessage) : Row()
        data class Local(val m: OfflineMsg) : Row()
    }

    override fun screenTitle(): String = AppLang.t("پیام‌های ذخیره‌شدهٔ من", "My saved messages")

    private var listener: ListenerRegistration? = null
    private var gen = 0
    private var firstLoad = true
    private var editTarget: SavedMessage? = null
    private var lastSentAt = 0L
    private var items: List<SavedMessage> = emptyList()
    private var rows: List<Row> = emptyList()
    private var emojiVer = -1
    private var pinIdx = 0
    private var pinnedList: List<SavedMessage> = emptyList()
    private lateinit var pinBar: LinearLayout
    private lateinit var pinTitle: TextView
    private lateinit var pinText: TextView

    private lateinit var rv: RecyclerView
    private lateinit var lm: LinearLayoutManager
    private lateinit var adapter: SavedAdapter
    private lateinit var emptyLabel: TextView
    private lateinit var composer: LinearLayout
    private lateinit var modeBar: LinearLayout
    private lateinit var modeLabel: TextView
    private lateinit var notice: LinearLayout
    private lateinit var box: EditText
    private lateinit var emojiBtn: TextView
    private lateinit var sendBtn: android.widget.ImageView
    private lateinit var kb: AppKeyboardAttach

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OfflineTalarStore.init(this)
        localViews = OfflineTalarAttachViews(this, { rebuildRows() }) { _ -> AppLang.t("من", "Me") }.also { it.localOnly = true }
        addBarAction("🔍") {
            val show = searchBox.visibility != View.VISIBLE
            searchBox.visibility = if (show) View.VISIBLE else View.GONE
            if (!show) searchBox.setText("") else searchBox.requestFocus()
        }
        addBarAction("🖼") { backgroundMenu() }
        addBarAction("#") {
            ChatTags.show(this, items.map { it.text } + SavedLocal.all(this).map { it.text }) { tag ->
                searchBox.visibility = View.VISIBLE
                searchBox.setText(tag)
            }
        }
        addBarAction("🧾") {
            ChatSummary.show(this, unreadSince, items.map { it.at to it.text })
        }

        searchBox = input(AppLang.t("جستجو در پیام‌ها…", "Search messages…")).apply {
            setSingleLine()
            visibility = View.GONE
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: android.text.Editable?) {
                    query = s?.toString().orEmpty().trim()
                    rebuildRows()
                }
            })
        }
        root.addView(searchBox, LinearLayout.LayoutParams(-1, -2))

        // ─── نوار انتخاب چندتایی ───
        selBar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(color(R.attr.appAccent))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
        }
        selCount = label("", 14f, bold = true).apply { setTextColor(color(R.attr.appOnAccent)) }
        selBar.addView(selCount, LinearLayout.LayoutParams(0, -2, 1f))
        for ((icon, action) in listOf<Pair<String, () -> Unit>>(
            "📋" to { copySelected() }, "🗑" to { deleteSelected() }, "✕" to { selected.clear(); refreshSelection() }
        )) {
            selBar.addView(label(icon, 19f).apply {
                setPadding(dp(10), dp(2), dp(10), dp(2))
                setOnClickListener { action() }
            })
        }
        root.addView(selBar, LinearLayout.LayoutParams(-1, -2))

        // ─── نوار پیام پین‌شده ───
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

        // ─── فهرست پیام‌ها ───
        val frame = FrameLayout(this)
        lm = LinearLayoutManager(this).apply { stackFromEnd = true }
        adapter = SavedAdapter()
        rv = RecyclerView(this).apply {
            layoutManager = lm
            adapter = this@SavedMessagesActivity.adapter
            clipToPadding = false
            setPadding(dp(8), dp(8), dp(8), dp(8))
            itemAnimator = null
        }
        frame.addView(rv, FrameLayout.LayoutParams(-1, -1))
        androidx.recyclerview.widget.ItemTouchHelper(object : androidx.recyclerview.widget.ItemTouchHelper.SimpleCallback(
            0, androidx.recyclerview.widget.ItemTouchHelper.LEFT
        ) {
            override fun onMove(r: RecyclerView, a: RecyclerView.ViewHolder, b: RecyclerView.ViewHolder) = false
            override fun getSwipeDirs(r: RecyclerView, h: RecyclerView.ViewHolder): Int =
                if (rows.getOrNull(h.bindingAdapterPosition) is Row.Msg) super.getSwipeDirs(r, h) else 0
            override fun onSwiped(h: RecyclerView.ViewHolder, dir: Int) {
                val pos = h.bindingAdapterPosition
                (rows.getOrNull(pos) as? Row.Msg)?.let { startReply(it.m) }
                adapter.notifyItemChanged(pos)
            }
        }).attachToRecyclerView(rv)
        applyBackground()
        emptyLabel = label(
            AppLang.t(
                "🔖 هنوز پیامی ذخیره نکرده‌اید.\n\nدر همین‌جا برای خودتان یادداشت بنویسید، یا در «تالار گفتگو» روی هر پیام بزنید و «فروارد به پیام‌های ذخیره‌شدهٔ من» را انتخاب کنید.",
                "🔖 You haven't saved any messages yet.\n\nWrite notes to yourself here, or tap any message in the “Public forum” and choose “Forward to my saved messages”."
            ),
            13f, secondary = true, center = true
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(20), dp(28), dp(20))
            visibility = View.GONE
        }
        frame.addView(emptyLabel, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))

        // ─── نوار ویرایش + کادر نوشتن ───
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
                setOnClickListener { clearEdit(clearText = true); replyQuote = "" }
            },
            LinearLayout.LayoutParams(-2, -2)
        )
        composer.addView(modeBar, lp(0))

        box = input(AppLang.t("یادداشت یا پیام برای خودم…", "A note or message to myself…"), 1).apply {
            filters = arrayOf(InputFilter.LengthFilter(SavedMessagesRepository.MAX_LEN))
            minLines = 1
            maxLines = 5
        }
        DictFontPrefs.apply(box, 14f, 16f)
        EmojiText.attachLive(box)
        emojiBtn = TextView(this).apply {
            text = "😊"
            textSize = 20f
            gravity = Gravity.CENTER
            typeface = EmojiFontManager.typeface(this@SavedMessagesActivity)
            contentDescription = AppLang.t("ایموجی", "Emoji")
            setOnClickListener { kb.toggleEmoji() }
        }
        sendBtn = SendIconButton.create(this).apply {
            setOnClickListener { submit() }
            setOnLongClickListener { showSendMenu(this); true }
            contentDescription = AppLang.t("ذخیره (ضربهٔ طولانی: گزینه‌های بیشتر)", "Save (long-press: more options)")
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
        row.addView(com.example.persianfontkeyboard.translate.TranslateQuick.button(this, box, "saved", 36))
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
        composer.addView(extras, lp(6))
        root.addView(composer, LinearLayout.LayoutParams(-1, -2))

        notice = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(14), dp(10), dp(14), dp(10))
            visibility = View.GONE
        }
        notice.addView(label(AppLang.t("برای دیدن و نوشتن پیام‌های ذخیره‌شده باید وارد حساب شوید.", "To see and write saved messages you must sign in."), 12.5f, secondary = true))
        notice.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) {
            startActivity(Intent(this, AuthActivity::class.java))
        }, lp(6))
        root.addView(notice, LinearLayout.LayoutParams(-1, -2))

        kb = AppKeyboardAttach(this, root, listOf(box))
        kb.stickerSender = { submit() }
        kb.gifSender = { f ->
            OfflineTalarMedia.io.execute {
                val att = GifStore.toAttach(this, f)
                runOnUiThread {
                    if (att == null) toast(AppLang.t("گیف خوانده نشد.", "Couldn't read the GIF.")) else saveLocal(att, "")
                }
            }
        }
        composer.addView(kb.selector(), lp(4))
        composer.addView(DictFontPrefs.checkBox(this) { applyFont() }, lp(0))
        ChatDrafts.restore(box, "saved")
    }

    private fun applyFont() {
        DictFontPrefs.apply(box, 14f, 16f)
        adapter.notifyDataSetChanged()
    }

    override fun onStart() {
        super.onStart()
        userBg?.start()
        unreadSince = ChatSummary.lastSeen(this, TalarHall.SAVED)
        ChatReminders.rearm(this)
        val ev = EmojiFontManager.version.get()
        if (emojiVer != ev) {
            if (emojiVer != -1) {
                adapter.notifyDataSetChanged()
                EmojiText.refreshLive(box)
                emojiBtn.typeface = EmojiFontManager.typeface(this)
            }
            emojiVer = ev
        }
        if (!AuthRepository.isSignedIn()) {
            composer.visibility = View.GONE
            notice.visibility = View.VISIBLE
            emptyLabel.visibility = View.GONE
            return
        }
        // پیام‌های زمان‌بندی‌شدهٔ سررسیدشده
        lifecycleScope.launch { TalarScheduler.fireDue(this@SavedMessagesActivity) }
        notice.visibility = View.GONE
        composer.visibility = View.VISIBLE
        if (listener == null) {
            val g = ++gen
            listener = SavedMessagesRepository.listen(
                onData = { list -> if (g == gen) onData(list) },
                onError = { e -> if (g == gen) toast(friendlyError(e)) }
            )
        }
    }

    override fun onStop() {
        ChatSummary.markSeen(this, TalarHall.SAVED)
        if (editTarget == null) ChatDrafts.save(this, "saved", box.text.toString())
        userBg?.stop()
        listener?.remove()
        listener = null
        super.onStop()
    }

    override fun onDestroy() {
        localViews?.release()
        speaker.release()
        gen++
        listener?.remove()
        listener = null
        super.onDestroy()
    }

    private fun onData(desc: List<SavedMessage>) {
        val wasAtBottom = isAtBottom()
        val prevCount = items.size
        items = desc.reversed()
        rebuildRows()
        emptyLabel.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        refreshPinBar()
        if (firstLoad || wasAtBottom || items.size > prevCount) {
            firstLoad = false
            scrollToBottom()
        }
    }

    private fun refreshPinBar() {
        pinnedList = items.filter { it.pinned }.sortedByDescending { it.pinnedAt }
        if (pinnedList.isEmpty()) {
            pinBar.visibility = View.GONE
            return
        }
        pinIdx = pinIdx.coerceIn(0, pinnedList.size - 1)
        val p = pinnedList[pinIdx]
        pinTitle.text = AppLang.t("📌 پیام پین‌شده", "📌 Pinned message") + if (pinnedList.size > 1) "  (${pinIdx + 1}/${pinnedList.size})" else ""
        val who = if (p.isForward && p.fromName.isNotBlank()) "${p.fromName}: " else ""
        EmojiText.setText(pinText, who + p.text.replace('\n', ' '))
        pinBar.visibility = View.VISIBLE
    }

    /** لمس نوار پین: رفتن به پیام نشان‌داده‌شده و آماده شدن پین بعدی. */
    private fun onPinBarTap() {
        if (pinnedList.isEmpty()) return
        val p = pinnedList[pinIdx.coerceIn(0, pinnedList.size - 1)]
        val idx = rows.indexOfFirst { it is Row.Msg && it.m.id == p.id }
        if (idx >= 0) rv.smoothScrollToPosition(idx)
        pinIdx = (pinIdx + 1) % pinnedList.size
        refreshPinBar()
    }

    private fun togglePin(m: SavedMessage) {
        lifecycleScope.launch {
            runSafely { SavedMessagesRepository.setPinned(m.id, !m.pinned) }
                .onSuccess { toast(if (m.pinned) AppLang.t("پین برداشته شد.", "Unpinned.") else AppLang.t("پیام پین شد.", "Message pinned.")) }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun rebuildRows() {
        val merged = ArrayList<Pair<Long, Row>>()
        for (m in items) if (query.isEmpty() || m.text.contains(query, true)) {
            // پیامِ هنوز بی‌زمان (در حال ارسال) ته فهرست می‌ماند
            merged.add((if (m.at > 0L) m.at else Long.MAX_VALUE) to Row.Msg(m))
        }
        for (m in SavedLocal.all(this)) {
            if (query.isEmpty() || m.text.contains(query, true) || m.att?.name?.contains(query, true) == true) {
                merged.add(m.ts to Row.Local(m))
            }
        }
        val out = ArrayList<Row>()
        var prevDay = ""
        for ((at, row) in merged.sortedBy { it.first }) {
            val day = if (at != Long.MAX_VALUE && at > 0L) TehranTime.jalaliDate(at) else prevDay
            if (day != prevDay && day.isNotEmpty()) {
                out.add(Row.Header(dayLabel(at)))
                prevDay = day
            }
            out.add(row)
        }
        rows = out
        adapter.notifyDataSetChanged()
    }

    // ─────────────────────────────────────────────────────────────
    // پیوست محلی، پاسخ، واکنش، انتخاب، پس‌زمینه و منوی ارسال
    // ─────────────────────────────────────────────────────────────

    private fun saveLocal(att: OfflineAttach, caption: String): OfflineTalarEngine.SendResult {
        if (!SavedLocal.add(this, OfflineTalarStore.deviceId(), caption, att)) return OfflineTalarEngine.SendResult.EMPTY
        if (caption.isNotBlank() && box.text.toString() == caption) box.setText("")
        rebuildRows()
        emptyLabel.visibility = View.GONE
        scrollToBottom()
        toast(AppLang.t("پیوست روی همین گوشی ذخیره شد.", "Attachment saved on this phone."))
        return OfflineTalarEngine.SendResult.OK
    }

    private fun startReply(m: SavedMessage) {
        clearEdit(clearText = true)
        val preview = m.text.replace('\n', ' ').take(60)
        replyQuote = "↩️ «$preview»\n"
        modeLabel.text = AppLang.t("↩ پاسخ به: ", "↩ Reply to: ") + preview
        modeBar.visibility = View.VISIBLE
        box.requestFocus()
    }

    private fun showSendMenu(anchor: View) {
        SendHoldMenu.show(this, anchor, listOf(
            SendHoldMenu.Item(AppLang.t("⏰ ارسال زمان‌بندی‌شده", "⏰ Schedule message")) {
                TalarScheduler.show(this, TalarHall.SAVED, box.text.toString()) { box.setText("") }
            },
            SendHoldMenu.Item(AppLang.t("✨ بازنویسی با هوش مصنوعی", "✨ Rewrite with AI")) {
                AiRewriteSheet.show(this, box.text.toString(), "saved", { box.setText(it) }, { box.setText(it); submit() })
            },
            SendHoldMenu.Item(AppLang.t("🌐 ترجمه پیش از ارسال", "🌐 Translate before sending")) {
                com.example.persianfontkeyboard.translate.TranslateQuick.openSheet(this, box.text.toString(), "saved", box)
            },
            SendHoldMenu.Item(AppLang.t("𐭯 تبدیل به دبیرهٔ ایرانی", "𐭯 Iranian script")) {
                ScriptSend.show(this, box.text.toString()) { box.setText(it) }
            },
            SendHoldMenu.Item(AppLang.t("🖼 ساخت کارت تصویری", "🖼 Make an image card")) {
                MessageCard.show(this, box.text.toString()) { saveLocal(it, "") }
            },
            SendHoldMenu.Item(AppLang.t("🎉 ارسال با افکت متحرک", "🎉 Send with animated effect")) {
                EffectUi.pickEffect(this, "") { fx ->
                    if (box.text.isNullOrBlank()) toast(AppLang.t("اول متن پیام را بنویسید.", "Write the message first."))
                    else {
                        submit()
                        EffectPlayer.play(this, fx)
                    }
                }
            }
        ))
    }

    private fun showReactions(id: String, anchor: View, items: List<TalarMessageMenu.Item>) {
        val (fixed, anim) = SavedLocal.reaction(this, id)
        fun set(f: String, a: String) {
            SavedLocal.setReaction(this, id, f, a)
            adapter.notifyDataSetChanged()
        }
        fun animate(e: String) {
            if (e != anim) EffectPlayer.play(this, e)
            set(fixed, if (e == anim) "" else e)
        }
        TalarMessageMenu.show(this, anchor, true, TalarMessageMenu.Spec(
            reactions = OfflineTalarProtocol.REACTIONS.take(6),
            myReaction = fixed,
            animReactions = listOf("🔥", "❤️", "🎉", "😂", "🤩", "👍"),
            myAnimReaction = anim,
            hint = null,
            onReact = { e -> set(if (e == fixed) "" else e, anim) },
            onReactAnim = { e -> animate(e) },
            onMore = { EffectUi.pickReaction(this, OfflineTalarProtocol.REACTIONS) { e -> set(e, anim) } },
            onKindSettings = {
                EffectPlayer.setAutoEnabled(this, !EffectPlayer.autoEnabled(this))
                toast(if (EffectPlayer.autoEnabled(this)) AppLang.t("پخش خودکار افکت روشن شد.", "Effect autoplay on.") else AppLang.t("پخش خودکار افکت خاموش شد.", "Effect autoplay off."))
            },
            items = items
        ))
    }

    private fun addReactionChips(bubble: LinearLayout, id: String) {
        val (fixed, anim) = SavedLocal.reaction(this, id)
        val shown = listOf(fixed, anim).filter { it.isNotEmpty() }
        if (shown.isEmpty()) return
        bubble.addView(TextView(this).apply {
            EmojiText.setText(this, shown.joinToString("  "))
            textSize = 13f
            background = roundBg(color(R.attr.appBackground), 0, 12)
            setPadding(dp(8), dp(2), dp(8), dp(2))
            setOnClickListener { if (anim.isNotEmpty()) EffectPlayer.play(this@SavedMessagesActivity, anim) }
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
    }

    private fun toggleSelect(id: String) {
        if (!selected.add(id)) selected.remove(id)
        refreshSelection()
    }

    private fun refreshSelection() {
        selBar.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
        selCount.text = AppLang.t("انتخاب‌شده: ", "Selected: ") + selected.size
        adapter.notifyDataSetChanged()
    }

    private fun copy(text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("saved", text))
        toast(AppLang.t("کپی شد", "Copied"))
    }

    private fun copySelected() {
        copy(items.filter { it.id in selected }.joinToString("\n\n") { it.text })
        selected.clear()
        refreshSelection()
    }

    private fun deleteSelected() {
        val ids = selected.toList()
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("پیام‌های انتخاب‌شده حذف شوند؟", "Delete the selected messages?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                selected.clear()
                refreshSelection()
                lifecycleScope.launch {
                    for (id in ids) runSafely { SavedMessagesRepository.delete(id) }.onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun applyBackground() {
        userBg?.stop()
        userBg = TalarUserBackground.drawable(this, null)
        rv.background = userBg
        userBg?.start()
    }

    private fun backgroundMenu() {
        AlertDialog.Builder(this)
            .setItems(arrayOf(AppLang.t("🖼 انتخاب عکس پس‌زمینه", "🖼 Choose a background"), AppLang.t("🗑 حذف پس‌زمینه", "🗑 Remove background"))) { _, i ->
                if (i == 0) pickBackground.launch("image/*") else {
                    TalarUserBackground.remove(this)
                    applyBackground()
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun bindLocal(row: LinearLayout, m: OfflineMsg) {
        row.removeAllViews()
        row.gravity = Gravity.RIGHT
        val fg = textColor()
        val maxW = (resources.displayMetrics.widthPixels * 0.78f).toInt()
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 14)
            setPadding(dp(11), dp(7), dp(11), dp(6))
        }
        fun menu() {
            val acts = ArrayList<TalarMessageMenu.Item>()
            if (m.text.isNotEmpty()) acts += TalarMessageMenu.Item(AppLang.t("📋 کپی متن", "📋 Copy text")) { copy(m.text) }
            val a = m.att
            val f = if (a != null && a.hasFile) OfflineTalarFiles.get(this, a.fid) else null
            if (a != null && f != null) {
                acts += TalarMessageMenu.Item(AppLang.t("💾 ذخیره در گوشی", "💾 Save to phone")) {
                    val where = OfflineTalarMedia.saveToDevice(this, f, a)
                    toast(if (where != null) AppLang.t("ذخیره شد: ", "Saved: ") + where else AppLang.t("ذخیره ناموفق بود.", "Saving failed."))
                }
                if (!OfflineTalarProtocol.isRiskyFile(a.name, a.mime)) {
                    acts += TalarMessageMenu.Item(AppLang.t("↗ اشتراک‌گذاری", "↗ Share")) { OfflineTalarMedia.share(this, f, a) }
                }
            }
            acts += TalarMessageMenu.Item(AppLang.t("🗑 حذف", "🗑 Delete"), destructive = true) {
                SavedLocal.remove(this, m.id)
                rebuildRows()
            }
            showReactions(m.id, bubble, acts)
        }
        bubble.setOnClickListener { menu() }
        localViews?.bind(bubble, m, fg, maxW) { menu() }
        if (m.text.isNotEmpty() && localViews?.captionVisible(m) != false) {
            bubble.addView(label(m.text, 14f).apply { maxWidth = maxW }, LinearLayout.LayoutParams(-2, -2))
        }
        addReactionChips(bubble, m.id)
        bubble.addView(label(TehranTime.time(m.ts) + "  📱", 10f, secondary = true), LinearLayout.LayoutParams(-2, -2))
        row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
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

    private fun scrollToBottom() {
        val n = adapter.itemCount
        if (n > 0) rv.scrollToPosition(n - 1)
    }

    // ─────────────────────────────────────────────────────────────
    // نوشتن و ویرایش
    // ─────────────────────────────────────────────────────────────

    private fun startEdit(m: SavedMessage) {
        editTarget = m
        modeLabel.text = AppLang.t("✏️ ویرایش یادداشت", "✏️ Editing note")
        modeBar.visibility = View.VISIBLE
        box.setText(m.text)
        box.setSelection(box.text.length)
        box.requestFocus()
        if (!kb.isAppKeyboardVisible()) {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(box, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    private fun clearEdit(clearText: Boolean) {
        val wasEdit = editTarget != null
        editTarget = null
        modeBar.visibility = View.GONE
        if (clearText && wasEdit) box.setText("")
    }

    private fun submit() {
        val typed = box.text.toString().trim()
        if (typed.isEmpty()) return
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای نوشتن باید وارد حساب شوید.", "To write you must sign in."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSentAt < 600L) return
        lastSentAt = now
        val edit = editTarget
        val text = if (edit == null) (replyQuote + typed).take(SavedMessagesRepository.MAX_LEN) else typed
        replyQuote = ""
        box.setText("")
        clearEdit(clearText = false)
        lifecycleScope.launch {
            if (edit != null) {
                if (edit.text == text) return@launch
                runSafely { SavedMessagesRepository.edit(edit.id, text) }
                    .onFailure { if (box.text.isNullOrEmpty()) box.setText(text); toast(friendlyError(it)) }
            } else {
                runSafely { SavedMessagesRepository.addNote(text) }
                    .onSuccess { scrollToBottom() }
                    .onFailure { if (box.text.isNullOrEmpty()) box.setText(text); toast(friendlyError(it)) }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // منوی پیام
    // ─────────────────────────────────────────────────────────────

    private fun showActions(m: SavedMessage, anchor: View) {
        val list = ArrayList<TalarMessageMenu.Item>()
        fun add(label: String, destructive: Boolean = false, action: () -> Unit) {
            list += TalarMessageMenu.Item(label, destructive, action)
        }
        add(AppLang.t("↩️ پاسخ", "↩️ Reply")) { startReply(m) }
        add(AppLang.t("📋 کپی متن", "📋 Copy text")) { copy(m.text) }
        add(AppLang.t("🖼 کارت تصویری", "🖼 Image card")) { MessageCard.show(this, m.text) }
        add(AppLang.t("🔔 یادم بینداز", "🔔 Remind me")) { ChatReminders.pick(this, TalarHall.SAVED, m.text) }
        add(AppLang.t("🔊 خواندن با صدا (با هایلایت کلمه)", "🔊 Read aloud (with word highlight)")) { speaker.toggle(m.id) }
        add(AppLang.t("🌐 ترجمهٔ پیام", "🌐 Translate message")) { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, m.text, "saved") }
        add(if (m.pinned) AppLang.t("📍 برداشتن پین", "📍 Unpin") else AppLang.t("📌 پین کردن", "📌 Pin")) { togglePin(m) }
        add(AppLang.t("☑ انتخاب (چند پیام)", "☑ Select (multiple)")) { toggleSelect(m.id) }
        if (!m.isForward) add(AppLang.t("✏️ ویرایش", "✏️ Edit")) { replyQuote = ""; startEdit(m) }
        if (m.isForward && m.fromId.isNotBlank() && m.fromName != "Claude") {
            add(AppLang.t("👤 مشاهدهٔ نمایهٔ ${m.fromName}", "👤 View ${m.fromName}'s profile")) {
                startActivity(UserProfileActivity.intent(this, uid = m.fromId, handle = m.fromHandle))
            }
        }
        add(AppLang.t("🗑 حذف", "🗑 Delete"), true) { confirmDelete(m) }
        showReactions(m.id, anchor, list)
    }

    private fun confirmDelete(m: SavedMessage) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این پیام از پیام‌های ذخیره‌شده حذف شود؟", "Delete this message from your saved messages?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { SavedMessagesRepository.delete(m.id) }
                        .onSuccess {
                            if (editTarget?.id == m.id) clearEdit(clearText = true)
                            items = items.filter { it.id != m.id }
                            rebuildRows()
                            refreshPinBar()
                            emptyLabel.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                        }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ─────────────────────────────────────────────────────────────
    // نمایش پیام‌ها
    // ─────────────────────────────────────────────────────────────

    private fun bindMessage(row: LinearLayout, m: SavedMessage) {
        row.removeAllViews()
        row.gravity = Gravity.RIGHT
        // یادداشت‌های خودم با رنگ تأکید؛ پیام‌های فروارد‌شده با رنگ سطح
        val own = !m.isForward
        val textCol = if (own) color(R.attr.appOnAccent) else textColor()
        val subCol = if (own) Color.argb(200, Color.red(textCol), Color.green(textCol), Color.blue(textCol)) else color(R.attr.appSecondaryText)

        val r = dp(16).toFloat()
        val s = dp(4).toFloat()
        val bubble = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadii = floatArrayOf(r, r, r, r, s, s, r, r)
                setColor(if (own) color(R.attr.appAccent) else color(R.attr.appSurface))
            }
            setPadding(dp(11), dp(7), dp(11), dp(6))
            setOnClickListener { if (selected.isEmpty()) showActions(m, this) else toggleSelect(m.id) }
            setOnLongClickListener { toggleSelect(m.id); true }
        }

        if (m.isForward) {
            val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val nameColor = if (m.fromName == "Claude") AvatarFactory.color(10)
            else AvatarFactory.color(if (m.fromColor >= 0) m.fromColor else AvatarFactory.colorIndexFor(m.fromId))
            head.addView(TextView(this).apply {
                text = AppLang.t("↪ فروارد‌شده از ", "↪ Forwarded from ") + m.fromName.ifBlank { "—" }
                textSize = 12f
                setTypeface(Typeface.DEFAULT_BOLD)
                setTextColor(nameColor)
            })
            val sub = listOf(
                if (m.fromHandle.isNotBlank()) "@${m.fromHandle}" else "",
                if (m.origAt > 0L) TehranTime.short(m.origAt) else ""
            ).filter { it.isNotBlank() }.joinToString("  ·  ")
            if (sub.isNotEmpty()) head.addView(label(sub, 10.5f, secondary = true))
            bubble.addView(head, LinearLayout.LayoutParams(-2, -2))
        }

        val body = TextView(this).apply {
            EmojiText.setText(this, m.text)
            DictFontPrefs.apply(this, 14.5f, 16f)
            setTextColor(textCol)
            setLineSpacing(0f, 1.2f)
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            setTextIsSelectable(false)
        }
        bubble.addView(body, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) })
        speaker.bind(m.id, body, m.text) { m.text }
        bubble.addView(speaker.icon(m.id, textCol))
        com.example.persianfontkeyboard.translate.TranslateInline.attach(this, bubble, m.text, textCol, "saved")

        addReactionChips(bubble, m.id)

        val meta = listOf(
            if (m.pinned) "📌" else "",
            if (m.at > 0L) TehranTime.time(m.at) else "",
            if (m.editedAt > 0L) AppLang.t("ویرایش‌شده", "edited") else "",
            if (m.pending) "⏳" else ""
        ).filter { it.isNotBlank() }.joinToString("  ")
        bubble.addView(
            TextView(this).apply {
                text = meta
                textSize = 10f
                gravity = Gravity.END
                setTextColor(subCol)
            },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(2); gravity = Gravity.END }
        )

        row.setBackgroundColor(if (m.id in selected) Color.argb(60, 128, 128, 128) else Color.TRANSPARENT)
        row.addView(bubble, LinearLayout.LayoutParams(-2, -2))
        val maxPx = (resources.displayMetrics.widthPixels * 0.82f).toInt()
        bubble.post {
            if (bubble.width > maxPx) {
                bubble.layoutParams = bubble.layoutParams.also { it.width = maxPx }
                bubble.requestLayout()
            }
        }
    }

    private inner class SavedAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private inner class Holder(val box: LinearLayout) : RecyclerView.ViewHolder(box)

        override fun getItemCount(): Int = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val box = LinearLayout(this@SavedMessagesActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = RecyclerView.LayoutParams(-1, -2)
            }
            return Holder(box)
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val box = (holder as Holder).box
            box.setBackgroundColor(Color.TRANSPARENT)
            when (val r = rows[position]) {
                is Row.Msg -> {
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                    bindMessage(box, r.m)
                }
                is Row.Local -> {
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                    bindLocal(box, r.m)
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
            }
        }
    }
}
