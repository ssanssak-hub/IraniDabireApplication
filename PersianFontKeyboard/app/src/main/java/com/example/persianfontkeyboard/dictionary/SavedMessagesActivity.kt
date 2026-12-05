package com.example.persianfontkeyboard.dictionary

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

    private sealed class Row {
        data class Header(val label: String) : Row()
        data class Msg(val m: SavedMessage) : Row()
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
    private lateinit var sendBtn: TextView
    private lateinit var kb: AppKeyboardAttach

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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
                setOnClickListener { clearEdit(clearText = true) }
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
            contentDescription = AppLang.t("ذخیره", "Save")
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
        row.addView(sendBtn, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(4) })
        composer.addView(row, lp(6))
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
        composer.addView(kb.selector(), lp(4))
        composer.addView(DictFontPrefs.checkBox(this) { applyFont() }, lp(0))
    }

    private fun applyFont() {
        DictFontPrefs.apply(box, 14f, 16f)
        adapter.notifyDataSetChanged()
    }

    override fun onStart() {
        super.onStart()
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
        listener?.remove()
        listener = null
        super.onStop()
    }

    override fun onDestroy() {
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
        emptyLabel.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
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
        val out = ArrayList<Row>()
        var prevDay = ""
        for (m in items.sortedBy { it.at }) {
            val day = if (m.at > 0L) TehranTime.jalaliDate(m.at) else prevDay
            if (day != prevDay && day.isNotEmpty()) {
                out.add(Row.Header(dayLabel(m.at)))
                prevDay = day
            }
            out.add(Row.Msg(m))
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
        val text = box.text.toString().trim()
        if (text.isEmpty()) return
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای نوشتن باید وارد حساب شوید.", "To write you must sign in."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastSentAt < 600L) return
        lastSentAt = now
        val edit = editTarget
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

    private fun showActions(m: SavedMessage) {
        val list = ArrayList<Pair<String, () -> Unit>>()
        list += AppLang.t("📋 کپی متن", "📋 Copy text") to {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("saved", m.text))
            toast(AppLang.t("کپی شد", "Copied"))
        }
        list += AppLang.t("🌐 ترجمهٔ پیام", "🌐 Translate message") to { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, m.text, "saved") }
        list += (if (m.pinned) AppLang.t("📍 برداشتن پین", "📍 Unpin") else AppLang.t("📌 پین کردن", "📌 Pin")) to { togglePin(m) }
        if (!m.isForward) list += AppLang.t("✏️ ویرایش", "✏️ Edit") to { startEdit(m) }
        if (m.isForward && m.fromId.isNotBlank() && m.fromName != "Claude") {
            list += AppLang.t("👤 مشاهدهٔ نمایهٔ ${m.fromName}", "👤 View ${m.fromName}'s profile") to {
                startActivity(UserProfileActivity.intent(this, uid = m.fromId, handle = m.fromHandle))
            }
        }
        list += AppLang.t("🗑 حذف", "🗑 Delete") to { confirmDelete(m) }
        AlertDialog.Builder(this)
            .setItems(list.map { it.first }.toTypedArray()) { _, i -> list[i].second() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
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
                            emptyLabel.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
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
            setOnClickListener { showActions(m) }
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

        bubble.addView(
            TextView(this).apply {
                EmojiText.setText(this, m.text)
                DictFontPrefs.apply(this, 14.5f, 16f)
                setTextColor(textCol)
                setLineSpacing(0f, 1.2f)
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
                setTextIsSelectable(false)
            },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(3) }
        )
        com.example.persianfontkeyboard.translate.TranslateInline.attach(this, bubble, m.text, textCol, "saved")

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
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) }
        )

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
            when (val r = rows[position]) {
                is Row.Msg -> {
                    box.layoutParams = RecyclerView.LayoutParams(-1, -2).apply { topMargin = dp(6) }
                    bindMessage(box, r.m)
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
