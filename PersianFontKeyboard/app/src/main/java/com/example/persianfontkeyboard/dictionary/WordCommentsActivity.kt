package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TehranTime
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.EmojiFontManager
import com.example.persianfontkeyboard.EmojiPicker
import com.example.persianfontkeyboard.EmojiText
import com.example.persianfontkeyboard.EffectPlayer
import com.example.persianfontkeyboard.EffectUi
import com.example.persianfontkeyboard.MessageEffects

/**
 * گفتگوی یک واژه: نظر، پاسخ، لایک، ویرایش و حذف؛ برای همهٔ واژه‌ها
 * (دیکشنری برنامه، دیکشنری ساخته‌شده/دانلودشده و واژه‌های عمومی). به‌روزرسانی لحظه‌ای.
 */
class WordCommentsActivity : BaseDictActivity() {

    // موتور تبدیل صدا به متن؛ باید هنگام ساخت صفحه ساخته شود تا درخواست اجازهٔ میکروفون ثبت شود
    private val speechInput = SttDialog(this)

    companion object {
        const val EXTRA_WORD_ID = "word_id"
        const val EXTRA_THREAD_KEY = "thread_key"
        const val EXTRA_TERM = "term"
        const val EXTRA_FARSI = "farsi"
        const val EXTRA_LANGUAGE = "language"
        const val EXTRA_SCRIPT = "script"
        /** شناسهٔ نظری که باید مستقیم در حالت ویرایش باز شود («نظرهای من»). */
        const val EXTRA_EDIT_COMMENT_ID = "edit_comment_id"

        /** ایموجی‌های سریعِ واکنش به نظر (همان‌های تالار)؛ «➕» هر ایموجی دیگر، از جمله سفارشی و متحرک. */
        private val REACTIONS = ChatRepository.REACTIONS

        fun intentForWord(ctx: Context, wordId: String): Intent =
            Intent(ctx, WordCommentsActivity::class.java).putExtra(EXTRA_WORD_ID, wordId)

        fun intentForThread(ctx: Context, t: WordThread, editCommentId: String? = null): Intent =
            Intent(ctx, WordCommentsActivity::class.java)
                .putExtra(EXTRA_THREAD_KEY, t.key)
                .putExtra(EXTRA_TERM, t.term)
                .putExtra(EXTRA_FARSI, t.farsi)
                .putExtra(EXTRA_LANGUAGE, t.language)
                .putExtra(EXTRA_SCRIPT, t.script)
                .apply { if (editCommentId != null) putExtra(EXTRA_EDIT_COMMENT_ID, editCommentId) }
    }

    private var thread: WordThread? = null
    private var word: WordEntity? = null
    private var listener: ListenerRegistration? = null
    private var gen = 0
    private var admin = false
    private var replyTarget: WordComment? = null
    private var editTarget: WordComment? = null
    private var last: List<WordComment> = emptyList()
    private var loaded = false
    private val likedCache = HashMap<String, Boolean>()
    private val likedFetching = HashSet<String>()
    private var pendingEditId: String? = null
    private var lastSentAt = 0L
    /** افکت متحرکِ انتخاب‌شده برای نظر بعدی (ضربهٔ طولانی روی «ارسال»)؛ خالی = بدون افکت. */
    private var pendingEffect = ""
    /** شناسهٔ نظرهایی که تا این لحظه دیده‌ایم (تا فقط افکتِ نظرِ تازه خودکار پخش شود). */
    private val knownIds = HashSet<String>()

    private lateinit var headerBox: LinearLayout
    private lateinit var listBox: LinearLayout
    private lateinit var composer: LinearLayout
    private lateinit var loginBar: LinearLayout
    private lateinit var modeBar: LinearLayout
    private lateinit var modeLabel: TextView
    private lateinit var effectBar: LinearLayout
    private lateinit var effectLabel: TextView
    private lateinit var box: EditText
    private lateinit var counter: TextView
    private lateinit var sendBtn: Button
    private lateinit var emojiBtn: TextView
    private var emojiVer = -1
    private lateinit var scroll: ScrollView
    private lateinit var kb: AppKeyboardAttach

    override fun screenTitle(): String = AppLang.t("نظرات واژه", "Word comments")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingEditId = intent.getStringExtra(EXTRA_EDIT_COMMENT_ID)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(16))
        }
        headerBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(headerBox, lp(0))
        // نظرها و کادر نوشتن: پیش‌فرض با فونت اپلیکیشن؛ با این گزینه با فونت گوشی
        content.addView(DictFontPrefs.checkBox(this) { applyCommentFont() }, lp(6))
        content.addView(listBox, lp(10))
        scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // ─── کادر نوشتن (ثابت پایین صفحه) ───
        composer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        modeBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appBackground), color(R.attr.appAccent), 10)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
        }
        modeLabel = label("", 12f, bold = true)
        modeBar.addView(modeLabel, LinearLayout.LayoutParams(0, -2, 1f))
        modeBar.addView(
            label(AppLang.t("✕ لغو", "✕ Cancel"), 12f, secondary = true).apply { setOnClickListener { clearMode(clearText = true) } },
            LinearLayout.LayoutParams(-2, -2)
        )
        composer.addView(modeBar, lp(0))

        // نوار «افکت متحرک» پیش از ارسال (با ضربهٔ طولانی روی «ارسال» انتخاب می‌شود)
        effectBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appBackground), color(R.attr.appAccent), 10)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = View.GONE
        }
        effectLabel = label("", 12f, bold = true)
        effectBar.addView(effectLabel, LinearLayout.LayoutParams(0, -2, 1f))
        effectBar.addView(
            label("✕", 14f, secondary = true).apply {
                setPadding(dp(10), 0, dp(4), 0)
                setOnClickListener { setEffect("") }
            },
            LinearLayout.LayoutParams(-2, -2)
        )
        composer.addView(effectBar, lp(6))

        box = input(AppLang.t("نظر شما…", "Your comment…"), 1).apply {
            filters = arrayOf(InputFilter.LengthFilter(WordSocial.MAX_LEN))
            minLines = 1
            maxLines = 5
        }
        DictFontPrefs.apply(box, 14f, 16f)
        // ایموجی‌هایی که تایپ یا وارد می‌شوند فقط با «فونت ایموجی» نمایش داده می‌شوند
        EmojiText.attachLive(box)
        counter = label("0/${WordSocial.MAX_LEN}", 10.5f, secondary = true)
        sendBtn = button(AppLang.t("ارسال", "Send")) { submit() }
        // ضربهٔ طولانی روی ارسال: انتخاب افکت متحرک (مثل تلگرام)
        sendBtn.setOnLongClickListener {
            sendBtn.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            openEffectPicker()
            true
        }
        emojiBtn = TextView(this).apply {
            text = "😊"
            textSize = 22f
            gravity = Gravity.CENTER
            typeface = EmojiFontManager.typeface(this@WordCommentsActivity)
            contentDescription = AppLang.t("ایموجی", "Emoji")
            setOnClickListener { kb.toggleEmoji() }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(emojiBtn, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginStart = dp(4) })
        // موتور تبدیل صدا به متن و موتور گفتار (همان آیکون‌های بالای ویرایشگر اصلی)
        row.addView(VoiceInputButtons.micButton(this, speechInput, box, 38))
        row.addView(VoiceInputButtons.speakButton(this, box, 38))
        row.addView(com.example.persianfontkeyboard.translate.TranslateQuick.button(this, box, "comments", 38))
        row.addView(sendBtn, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        composer.addView(row, lp(6))
        composer.addView(counter, lp(2))
        box.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                counter.text = "${s?.length ?: 0}/${WordSocial.MAX_LEN}"
            }
        })

        loginBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        loginBar.addView(label(AppLang.t("برای نوشتن نظر، پاسخ یا لایک باید وارد حساب شوید.", "To write a comment, reply or like, you must sign in."), 12f, secondary = true))
        loginBar.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) {
            startActivity(Intent(this, AuthActivity::class.java))
        }, lp(6))
        root.addView(composer, LinearLayout.LayoutParams(-1, -2))
        root.addView(loginBar, LinearLayout.LayoutParams(-1, -2))

        // کیبورد اپلیکیشن (اطلاعات خط بالای آن) یا کیبورد گوشی برای کادر نظر
        kb = AppKeyboardAttach(this, root, listOf(box))
        kb.stickerSender = { submit() }       // لمس استیکر در پنل ایموجی = ارسال فوری به‌عنوان نظر
        composer.addView(kb.selector(), lp(4))

        listBox.addView(label(AppLang.t("در حال دریافت نظرها…", "Receiving comments…"), 12f, secondary = true))
        resolveThread()
    }

    private fun resolveThread() {
        lifecycleScope.launch {
            val wid = intent.getStringExtra(EXTRA_WORD_ID)
            val key = intent.getStringExtra(EXTRA_THREAD_KEY)
            var t: WordThread? = null
            if (!wid.isNullOrBlank()) {
                val w = DictionaryRepository.get(this@WordCommentsActivity).word(wid)
                word = w
                if (w != null) t = WordThreads.of(w)
            } else if (!key.isNullOrBlank()) {
                val term = intent.getStringExtra(EXTRA_TERM).orEmpty()
                var th = WordThreads.forKey(
                    key, term,
                    intent.getStringExtra(EXTRA_FARSI).orEmpty(),
                    intent.getStringExtra(EXTRA_LANGUAGE).orEmpty(),
                    intent.getStringExtra(EXTRA_SCRIPT).orEmpty()
                )
                if (term.isBlank() && !th.legacy) {
                    runSafely { WordSocial.loadThread(key) }.getOrNull()?.let { th = it }
                }
                t = th
            }
            if (t == null) {
                toast(AppLang.t("واژه پیدا نشد.", "The word wasn't found."))
                finish()
                return@launch
            }
            thread = t
            renderHeader(t)
            startListening(t)
        }
    }

    override fun onStart() {
        super.onStart()
        thread?.let { startListening(it) }
        refreshAuthUi()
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

    private fun refreshAuthUi() {
        val signed = AuthRepository.isSignedIn()
        composer.visibility = if (signed) View.VISIBLE else View.GONE
        loginBar.visibility = if (signed) View.GONE else View.VISIBLE
    }

    private fun renderHeader(t: WordThread) {
        headerBox.removeAllViews()
        val c = card()
        val w = word
        c.addView(
            TextView(this).apply {
                text = t.term.ifBlank { AppLang.t("واژه", "Word") }
                textSize = 26f
                gravity = Gravity.CENTER
                setTextColor(textColor())
                typeface = if (w != null) FontResolver.forWord(this@WordCommentsActivity, w, null, glyphTypeface) else glyphTypeface
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            }
        )
        if (t.farsi.isNotBlank()) c.addView(label(t.farsi, 15f, bold = true, center = true), lp(4))
        val meta = listOf(
            if (t.language.isNotBlank()) LanguageCatalog.displayName(t.language) else "",
            t.script
        ).filter { it.isNotBlank() }.joinToString("  ·  ")
        if (meta.isNotBlank()) c.addView(label(meta, 11.5f, secondary = true, center = true), lp(2))
        if (w != null) {
            c.addView(button(AppLang.t("جزئیات کامل واژه", "Full word details"), filled = false) {
                startActivity(
                    Intent(this, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id)
                )
            }, lp(8))
        }
        headerBox.addView(c)
    }

    private fun startListening(t: WordThread) {
        if (listener != null) return
        val g = ++gen
        lifecycleScope.launch {
            admin = AuthRepository.isAdmin()
            if (g != gen || listener != null) return@launch
            listener = WordSocial.listenComments(
                t,
                onData = { list -> if (g == gen) onCommentsChanged(list) },
                onError = { e ->
                    if (g == gen) {
                        listBox.removeAllViews()
                        listBox.addView(label(friendlyError(e), 12f, secondary = true))
                    }
                }
            )
        }
    }

    private fun onCommentsChanged(list: List<WordComment>) {
        autoPlayEffects(list)
        last = list
        loaded = true
        pendingEditId?.let { id ->
            list.firstOrNull { it.id == id }?.let { startEdit(it) }
            pendingEditId = null
        }
        renderList()
        val t = thread ?: return
        if (!AuthRepository.isSignedIn()) return
        val unknown = list.map { it.id }.filter { it !in likedCache && it !in likedFetching }
        if (unknown.isEmpty()) return
        likedFetching.addAll(unknown)
        val g = gen
        lifecycleScope.launch {
            val liked = WordSocial.likedAmong(t, unknown)
            likedFetching.removeAll(unknown.toSet())
            if (g != gen) return@launch
            for (id in unknown) likedCache[id] = id in liked
            renderList()
        }
    }

    /** نظرهای سطح اول (تازه‌ترین اول) و زیر هر کدام پاسخ‌ها (قدیمی‌ترین اول) با کمی تورفتگی. */
    private fun renderList() {
        listBox.removeAllViews()
        val list = last
        listBox.addView(
            label(if (list.isEmpty()) "" else AppLang.t("${list.size} نظر", "${list.size} comments"), 12f, bold = true, secondary = true)
                .apply { if (list.isEmpty()) visibility = View.GONE }
        )
        if (list.isEmpty()) {
            listBox.addView(
                label(
                    if (loaded) AppLang.t("هنوز نظری ثبت نشده؛ اولین نفر باشید ✍", "No comment has been recorded yet; be the first ✍") else AppLang.t("در حال دریافت نظرها…", "Receiving comments…"),
                    13f, center = true, secondary = true
                ),
                lp(24)
            )
            return
        }
        val ids = list.map { it.id }.toSet()
        // پاسخی که نظر والدش بین نظرهای خوانده‌شده نیست، مثل نظر مستقل نمایش داده می‌شود.
        val tops = list.filter { it.parentId == null || it.parentId !in ids }
        val repliesByParent = list.filter { it.parentId != null && it.parentId in ids }.groupBy { it.parentId!! }
        for (c in tops) {
            listBox.addView(commentCard(c, false), lp(8))
            for (r in repliesByParent[c.id].orEmpty().sortedBy { it.at }) {
                listBox.addView(commentCard(r, true), lp(4).apply { marginStart = dp(26) })
            }
        }
    }

    private fun avatarColor(seed: String): Int {
        val h = (seed.hashCode() and 0x7fffffff) % 360
        return Color.HSVToColor(floatArrayOf(h.toFloat(), 0.45f, 0.62f))
    }

    private fun avatar(name: String, seed: String): TextView = TextView(this).apply {
        text = name.trim().firstOrNull()?.toString() ?: AppLang.t("؟", "?")
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        textSize = 14f
        setTypeface(Typeface.DEFAULT_BOLD)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(avatarColor(seed))
        }
    }

    private fun chip(text: String, active: Boolean = false, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 12f
        setTextColor(if (active) color(R.attr.appOnAccent) else textColor())
        background = roundBg(if (active) color(R.attr.appAccent) else color(R.attr.appBackground), 0, 14)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        setOnClickListener { onClick() }
    }

    private fun commentCard(c: WordComment, isReply: Boolean): LinearLayout {
        val uid = AuthRepository.currentUser()?.uid
        val mine = uid != null && uid == c.authorId
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = when {
                editTarget?.id == c.id || replyTarget?.id == c.id ->
                    roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 12)
                mine -> roundBg(color(R.attr.appSurface), color(R.attr.appSecondaryText), 12)
                else -> roundBg(color(R.attr.appSurface))
            }
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        val av = avatar(c.author, c.authorId.ifBlank { c.author })
        card.addView(av, LinearLayout.LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(10) })

        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameView = label(c.author, 12.5f, bold = true)
        val openProfile = {
            startActivity(UserProfileActivity.intent(this, uid = c.authorId, handle = c.authorHandle))
        }
        nameView.setOnClickListener { openProfile() }
        av.setOnClickListener { openProfile() }
        nameRow.addView(nameView, LinearLayout.LayoutParams(-2, -2))
        if (c.authorHandle.isNotBlank()) {
            nameRow.addView(
                label("@${c.authorHandle}", 10.5f, secondary = true).apply { setOnClickListener { openProfile() } },
                LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) }
            )
        }
        val meta = listOf(ago(c.at), if (c.editedAt > 0L) AppLang.t("ویرایش‌شده", "edited") else "").filter { it.isNotBlank() }.joinToString("  ·  ")
        nameRow.addView(label(meta, 10.5f, secondary = true), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(8) })
        // ایموجیِ افکت (ثابت) کنار زمان؛ با لمس آن انیمیشن تمام‌صفحه پخش می‌شود
        if (c.effect.isNotEmpty()) {
            nameRow.addView(EffectUi.badge(this, c.effect, 14f), LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        }
        col.addView(nameRow)
        if (isReply && !c.replyToName.isNullOrBlank()) {
            col.addView(label(AppLang.t("↩ در پاسخ به ${c.replyToName}", "↩ In reply to ${c.replyToName}"), 11f, secondary = true), lp(2))
        }
        col.addView(label(c.text, 13.5f).apply {
            DictFontPrefs.apply(this, 13.5f, 15f)
            EmojiText.setText(this, c.text) // ایموجی فقط با فونت ایموجی
        }, lp(4))

        // واکنش‌های ایموجی (ثابت و متحرک)؛ لمس هر کدام = گذاشتن/برداشتن واکنش من
        if (c.reactions.isNotEmpty()) {
            val rr = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val counts = c.reactions.values.groupingBy { it }.eachCount()
            val myReact = uid?.let { c.reactions[it] }
            for ((emo, n) in counts) {
                rr.addView(
                    TextView(this).apply {
                        EmojiText.setText(this, "$emo $n")
                        textSize = 12f
                        setTextColor(if (emo == myReact) color(R.attr.appOnAccent) else textColor())
                        background = roundBg(if (emo == myReact) color(R.attr.appAccent) else color(R.attr.appBackground), 0, 12)
                        setPadding(dp(8), dp(3), dp(8), dp(3))
                        setOnClickListener { reactTo(c, emo) }
                    },
                    LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) }
                )
            }
            col.addView(rr, lp(6))
        }

        val liked = likedCache[c.id] == true
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val m = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        actions.addView(chip("👍 ${c.likeCount}", liked) { toggleLike(c) }, m)
        actions.addView(chip("😀 " + AppLang.t("واکنش", "React")) { pickReactionFor(c) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        actions.addView(chip(AppLang.t("↩ پاسخ", "↩ Reply")) { startReply(c) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        actions.addView(chip("🌐 " + AppLang.t("ترجمه", "Translate")) { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(this, c.text, "comments") }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        if (mine) {
            actions.addView(chip(AppLang.t("✏️ ویرایش", "✏️ Edit")) { startEdit(c) }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        if (mine || admin) {
            actions.addView(chip(AppLang.t("🗑 حذف", "🗑 Delete")) { confirmDelete(c) }, LinearLayout.LayoutParams(-2, -2))
        }
        col.addView(actions, lp(8))
        card.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        card.setOnLongClickListener {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("comment", c.text))
            toast(AppLang.t("متن نظر کپی شد", "Comment text copied"))
            true
        }
        return card
    }

    private fun requireLogin(msg: String): Boolean {
        if (AuthRepository.isSignedIn()) return true
        toast(msg)
        startActivity(Intent(this, AuthActivity::class.java))
        return false
    }

    // ─────────────────────────────────────────────────────────────
    // واکنش ایموجی و افکت متحرک
    // ─────────────────────────────────────────────────────────────

    private fun pickReactionFor(c: WordComment) {
        if (!requireLogin(AppLang.t("برای واکنش باید وارد حساب شوید.", "To react you must sign in."))) return
        EffectUi.pickReaction(this, REACTIONS) { reactTo(c, it) }
    }

    private fun reactTo(c: WordComment, emoji: String) {
        if (!requireLogin(AppLang.t("برای واکنش باید وارد حساب شوید.", "To react you must sign in."))) return
        val t = thread ?: return
        val mineNow = AuthRepository.currentUser()?.uid?.let { c.reactions[it] }
        lifecycleScope.launch {
            runSafely { WordSocial.reactComment(t, c.id, emoji, mineNow) }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    private fun openEffectPicker() {
        if (!requireLogin(AppLang.t("برای ارسال نظر باید وارد حساب شوید.", "To send a comment you must sign in."))) return
        if (editTarget != null) {
            toast(AppLang.t("افکت فقط برای نظر تازه است، نه ویرایش.", "Effects are for new comments, not edits."))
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
            AppLang.t("✨ افکت متحرک: $pendingEffect  (با ارسال، ایموجی کنار زمان نظر می‌نشیند)", "✨ Animated effect: $pendingEffect  (it appears next to the comment time)")
        )
        effectBar.visibility = View.VISIBLE
    }

    /**
     * افکتِ نظرهای تازه‌ای که در همین نشست رسیده‌اند: نظر خودم همیشه (پس از ارسال)، نظر دیگران اگر پخش خودکار روشن باشد.
     * بارِ اول (نظرهای قدیمی) خودکار پخش نمی‌شود؛ با لمس ایموجی افکت پخش می‌شود.
     */
    private fun autoPlayEffects(list: List<WordComment>) {
        val fresh = list.filter { knownIds.add(it.id) }
        if (!loaded) return
        val now = System.currentTimeMillis()
        val uid = AuthRepository.currentUser()?.uid
        val withFx = fresh.filter { it.effect.isNotEmpty() }
        if (withFx.isEmpty()) return
        val pick = withFx.firstOrNull {
            MessageEffects.shouldAutoPlay(it.effect, it.at, now, EffectPlayer.wasPlayed(this, it.id), false) &&
                ((uid != null && it.authorId == uid) || EffectPlayer.autoEnabled(this))
        }
        withFx.forEach { EffectPlayer.markPlayed(this, it.id) }
        if (pick != null) EffectPlayer.play(this, pick.effect)
    }

    private fun toggleLike(c: WordComment) {
        if (!requireLogin(AppLang.t("برای لایک‌کردن باید وارد حساب شوید.", "To like you must sign in."))) return
        val t = thread ?: return
        val was = likedCache[c.id] == true
        likedCache[c.id] = !was
        renderList()
        lifecycleScope.launch {
            runSafely {
                if (was) WordSocial.unlikeComment(t, c.id) else WordSocial.likeComment(t, c.id)
            }.onFailure {
                likedCache[c.id] = was
                renderList()
                toast(friendlyError(it))
            }
        }
    }

    private fun startReply(c: WordComment) {
        if (!requireLogin(AppLang.t("برای پاسخ‌دادن باید وارد حساب شوید.", "To reply you must sign in."))) return
        if (editTarget != null) box.setText("")
        editTarget = null
        replyTarget = c
        modeLabel.text = AppLang.t("↩ در پاسخ به ${c.author}", "↩ In reply to ${c.author}")
        modeBar.visibility = View.VISIBLE
        sendBtn.text = AppLang.t("ارسال پاسخ", "Send reply")
        box.hint = AppLang.t("پاسخ شما…", "Your reply…")
        focusBox()
        renderList()
    }

    private fun startEdit(c: WordComment) {
        replyTarget = null
        editTarget = c
        modeLabel.text = AppLang.t("✏️ ویرایش نظر شما", "✏️ Edit your comment")
        modeBar.visibility = View.VISIBLE
        sendBtn.text = AppLang.t("ذخیره ویرایش", "Save edit")
        box.hint = AppLang.t("متن جدید نظر…", "New comment text…")
        box.setText(c.text)
        box.setSelection(box.text.length)
        focusBox()
        renderList()
    }

    private fun focusBox() {
        box.requestFocus()
        // وقتی کیبورد اپلیکیشن باز است، کیبورد گوشی نباید باز شود
        if (kb.isAppKeyboardVisible()) return
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(box, InputMethodManager.SHOW_IMPLICIT)
    }

    /** پس از تغییر گزینهٔ فونت: کادر نوشتن و همهٔ نظرها دوباره با فونت انتخاب‌شده نشان داده می‌شوند. */
    private fun applyCommentFont() {
        DictFontPrefs.apply(box, 14f, 16f)
        EmojiText.refreshLive(box)
        renderList()
    }

    override fun onResume() {
        super.onResume()
        // اگر کاربر در «فونت‌های ایموجی» فونت را عوض کرده، نظرها و کادر نوشتن دوباره رسم می‌شوند
        val ev = EmojiFontManager.version.get()
        if (emojiVer != ev) {
            if (emojiVer != -1) {
                emojiBtn.typeface = EmojiFontManager.typeface(this)
                applyCommentFont()
            }
            emojiVer = ev
        }
    }

    private fun clearMode(clearText: Boolean) {
        val wasEdit = editTarget != null
        replyTarget = null
        editTarget = null
        modeBar.visibility = View.GONE
        sendBtn.text = AppLang.t("ارسال", "Send")
        box.hint = AppLang.t("نظر شما…", "Your comment…")
        if (clearText && wasEdit) box.setText("")
        renderList()
    }

    private fun submit() {
        val t = thread ?: return
        val text = box.text.toString().trim()
        if (text.isEmpty()) return
        if (!requireLogin(AppLang.t("برای ارسال نظر باید وارد حساب شوید.", "To send a comment you must sign in."))) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastSentAt < 3_000L) {
            toast(AppLang.t("کمی صبر کنید و دوباره بفرستید.", "Wait a moment and send again."))
            return
        }
        lastSentAt = now
        val edit = editTarget
        val reply = replyTarget
        val effect = if (edit == null) pendingEffect else ""
        if (edit != null && edit.text == text) {
            box.setText("")
            clearMode(clearText = false)
            return
        }
        // کادر فوراً خالی می‌شود (نظر در فهرست لحظه‌ای می‌آید)؛ اگر خطا شد متن برمی‌گردد.
        box.setText("")
        clearMode(clearText = false)
        if (effect.isNotEmpty()) setEffect("")
        lifecycleScope.launch {
            runSafely {
                if (edit != null) {
                    WordSocial.editComment(t, edit.id, text)
                } else {
                    WordSocial.addComment(
                        t, text,
                        parentId = reply?.let { it.parentId ?: it.id },
                        replyToName = reply?.author,
                        replyToId = reply?.authorId,
                        effect = effect
                    )
                }
            }.onSuccess {
                if (edit != null) toast(AppLang.t("نظر ویرایش شد.", "The comment was edited."))
            }.onFailure {
                if (box.text.isNullOrEmpty()) box.setText(text)
                if (effect.isNotEmpty() && pendingEffect.isEmpty()) setEffect(effect)
                toast(friendlyError(it))
            }
        }
    }

    private fun confirmDelete(c: WordComment) {
        val t = thread ?: return
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این نظر حذف شود؟", "Delete this comment?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { WordSocial.deleteComment(t, c.id) }
                        .onSuccess { if (editTarget?.id == c.id) clearMode(clearText = true) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** «۵ دقیقه پیش» و مانند آن؛ برای قدیمی‌ترها تاریخ شمسی. */
    private fun ago(ms: Long): String {
        if (ms <= 0L) return ""
        val m = (System.currentTimeMillis() - ms) / 60_000L
        return when {
            m < 1 -> AppLang.t("اکنون", "Now")
            m < 60 -> AppLang.t("$m دقیقه پیش", "$m minutes ago")
            m < 1440 -> AppLang.t("${m / 60} ساعت پیش", "${m / 60} hours ago")
            m < 43_200 -> AppLang.t("${m / 1440} روز پیش", "${m / 1440} days ago")
            else -> TehranTime.jalaliDate(ms)
        }
    }
}
