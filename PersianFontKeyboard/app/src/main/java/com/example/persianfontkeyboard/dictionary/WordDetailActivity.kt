package com.example.persianfontkeyboard.dictionary

import androidx.appcompat.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** جزئیات کامل یک واژه + کپی، اشتراک، ذخیره در دیکشنری من، ویرایش، حذف و گزارش. */
class WordDetailActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_WORD_ID = "word_id"
    }

    private lateinit var content: LinearLayout
    private lateinit var repo: DictionaryRepository
    private var wordId = ""
    private val audio by lazy { AudioHelper(this) }
    private var autoPlayed = false
    private var revealIranian = false

    // ─── بخش اجتماعی (نظرها، پاسخ، لایک، لحظه‌ای) ───
    private var socialListener: ListenerRegistration? = null
    private var socialGen = 0                       // برای باطل‌کردن راه‌اندازی‌های قدیمی
    private var socialDocId = ""
    private var socialAdmin = false
    private var replyTarget: WordComment? = null
    private var lastComments: List<WordComment> = emptyList()
    private val likedCache = HashMap<String, Boolean>()     // نظر ← آیا من لایک کرده‌ام
    private val likedFetching = HashSet<String>()
    private lateinit var commentsBox: LinearLayout
    private lateinit var replyBar: LinearLayout
    private lateinit var replyLabel: TextView
    private lateinit var commentInput: EditText
    private lateinit var sendButton: Button

    override fun screenTitle(): String = "جزئیات واژه"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        wordId = intent.getStringExtra(EXTRA_WORD_ID).orEmpty()
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        lifecycleScope.launch {
            val w = repo.word(wordId)
            if (w == null) {
                finish()
                return@launch
            }
            val dict = repo.dictionary(w.dictionaryId)
            render(w, dict)
        }
    }

    private fun section(title: String, value: String) {
        if (value.isBlank()) return
        content.addView(label(title, 11.5f, secondary = true), lp(12))
        content.addView(label(value, 14.5f), lp(2))
    }

    /** منبع واژه: نام کتاب + صفحه + دکمهٔ باز کردن مستقیم در کتابخانه. */
    private fun addSourceSection(w: WordEntity) {
        if (w.sourceBook.isBlank()) return
        content.addView(label("منبع", 11.5f, secondary = true), lp(12))
        val page = if (w.sourcePage > 0) "  ·  صفحهٔ ${w.sourcePage}" else ""
        content.addView(label("📖 ${w.sourceBook}$page", 14.5f), lp(2))
        val text = if (w.sourcePage > 0) "باز کردن در کتابخانه (صفحهٔ ${w.sourcePage})" else "باز کردن در کتابخانه"
        content.addView(button(text, filled = false) { openSource(w) }, lp(4))
    }

    private fun openSource(w: WordEntity) {
        lifecycleScope.launch {
            runSafely { LibraryBridge.open(this@WordDetailActivity, w.sourceBook, w.sourceKey, w.sourcePage) }
                .onSuccess { opened ->
                    if (!opened) toast("این کتاب هنوز در کتابخانهٔ شما نیست؛ از تب «مخزن گیت‌هاب» دانلودش کنید: «${w.sourceBook}»")
                }
                .onFailure { toast("باز کردن کتاب ممکن نشد: ${it.message ?: friendlyError(it)}") }
        }
    }

    private fun openWord(id: String) {
        startActivity(Intent(this, WordDetailActivity::class.java).putExtra(EXTRA_WORD_ID, id))
    }

    /**
     * هم‌ریشه‌ها: شکل‌هایی که کاربر ثبت کرده (با پیوند به واژهٔ خودش در صورت وجود)
     * + پیشنهاد خودکار از واژه‌های هم‌معنی در زبان‌های دیگر.
     */
    private fun addCognateSection(w: WordEntity) {
        val manual = w.cognateList()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(box, lp(0))
        lifecycleScope.launch {
            val same = runSafely { repo.sameMeaningElsewhere(w) }.getOrNull().orEmpty()
            if (manual.isEmpty() && same.isEmpty()) return@launch

            if (manual.isNotEmpty()) {
                box.addView(label("هم‌ریشه‌ها و سیر تاریخی", 11.5f, secondary = true), lp(12))
                box.addView(
                    label("${LanguageCatalog.displayName(w.language)}: ${w.term}", 13.5f, bold = true),
                    lp(4)
                )
                for (c in manual) {
                    val target = runSafely { repo.findCognateTarget(c, w.id) }.getOrNull()
                    val text = "↓  " + (if (c.language.isNotBlank()) "${c.language}: " else "") + c.form +
                        (if (c.note.isNotBlank()) "   (${c.note})" else "")
                    if (target != null) {
                        box.addView(button("$text   ›", filled = false) { openWord(target.id) }, lp(4))
                    } else {
                        box.addView(label(text, 14f), lp(6))
                    }
                }
            }
            if (same.isNotEmpty()) {
                box.addView(label("هم‌معنی در زبان‌های دیگر (پیشنهاد خودکار)", 11.5f, secondary = true), lp(12))
                for (s in same.take(12)) {
                    val t = "${LanguageCatalog.displayName(s.language)}: ${s.term}" +
                        if (s.phonetic.isNotBlank()) "   ${s.phonetic}" else ""
                    box.addView(button(t, filled = false) { openWord(s.id) }, lp(4))
                }
            }
        }
    }

    private fun render(w: WordEntity, dict: DictionaryEntity?) {
        content.removeAllViews()

        content.addView(
            TextView(this).apply {
                text = w.term
                typeface = FontResolver.forWord(this@WordDetailActivity, w, dict?.defaultFont, glyphTypeface)
                textSize = 48f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
                background = roundBg(color(R.attr.appSurface))
                setPadding(dp(10), dp(24), dp(10), dp(24))
            },
            lp(0)
        )
        content.addView(label(w.farsi, 20f, bold = true, center = true), lp(14))
        if (w.phonetic.isNotBlank()) content.addView(label(w.phonetic, 16f, center = true, secondary = true), lp(4))
        // واج‌نویسی (لاتین) کنار آوانگاری، با فونت پیش‌فرض گوشی
        if (w.phonemic.isNotBlank()) content.addView(label("واج‌نویسی: " + w.phonemic, 16f, center = true, secondary = true), lp(2))
        if (w.english.isNotBlank()) content.addView(label(w.english, 14f, center = true, secondary = true), lp(2))
        com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.statusView(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_DICT, w.script, w.term)?.let { content.addView(it, lp(8)) }

        // نگارش با دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض برنامه
        if (w.iranianWriting.isNotBlank()) {
            if (w.showIranian || revealIranian) {
                content.addView(label("نگارش با دبیرهٔ ایرانی", 11.5f, secondary = true, center = true), lp(12))
                content.addView(
                    TextView(this).apply {
                        text = w.iranianWriting
                        typeface = glyphTypeface
                        textSize = 32f
                        setTextColor(textColor())
                        gravity = Gravity.CENTER
                        textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
                        background = roundBg(color(R.attr.appSurface))
                        setPadding(dp(10), dp(14), dp(10), dp(14))
                    },
                    lp(4)
                )
            } else {
                content.addView(button("نمایش نگارش با دبیرهٔ ایرانی", filled = false) {
                    revealIranian = true
                    render(w, dict)
                }, lp(12))
            }
        }

        // نگارش به خط لاتین و عربی (اگر ثبت یا تصحیح شده)، با فونت پیش‌فرض گوشی
        for ((title, value) in listOf("نگارش به خط لاتین" to w.latinWriting, "نگارش به خط عربی" to w.arabicWriting)) {
            if (value.isBlank()) continue
            content.addView(label(title, 11.5f, secondary = true, center = true), lp(12))
            content.addView(
                TextView(this).apply {
                    text = value
                    typeface = android.graphics.Typeface.DEFAULT
                    textSize = 24f
                    setTextColor(textColor())
                    gravity = Gravity.CENTER
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                    background = roundBg(color(R.attr.appSurface))
                    setPadding(dp(10), dp(12), dp(10), dp(12))
                },
                lp(4)
            )
        }

        // تلفظ: صدای دستی / لینک صوتی، و تلفظ ماشینی با موتور گفتار
        val hasVoice = audio.hasVoice(w)
        if (hasVoice) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("🔊 پخش تلفظ") { audio.playWord(w, { toast(it) }) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button("🐢 پخش آهسته", filled = false) { audio.playWord(w, { toast(it) }, slow = true) }, LinearLayout.LayoutParams(0, -2, 1f))
            content.addView(row, lp(12))
        }
        if (w.phonetic.isNotBlank() || w.farsi.isNotBlank()) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button("🔈 تلفظ تقریبی (موتور گفتار)", filled = false) { audio.speakWord(w, { toast(it) }) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                button("⚙ موتور گفتار", filled = false) {
                    startActivity(Intent(this, SpeechEngineActivity::class.java))
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            content.addView(row, lp(if (hasVoice) 2 else 12))
        }
        if (!autoPlayed && SpeechSettings.autoPlay(this) && (hasVoice || w.phonetic.isNotBlank() || w.farsi.isNotBlank())) {
            autoPlayed = true
            audio.playWord(w, { })
        }
        if (w.imageUrl.isNotBlank()) {
            val iv = android.widget.ImageView(this).apply {
                adjustViewBounds = true
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                visibility = View.GONE
            }
            content.addView(iv, lp(12))
            lifecycleScope.launch {
                val bmp = AudioHelper.loadBitmap(w.imageUrl)
                if (bmp != null) {
                    iv.setImageBitmap(bmp)
                    iv.visibility = View.VISIBLE
                }
            }
        }

        // دست‌خط واژه (شکل برداری) + دکمهٔ افزودن/ویرایش دست‌خط من
        val hwHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(hwHolder, lp(12))
        com.example.persianfontkeyboard.handwriting.HandwritingUi.fill(
            this, hwHolder, w.term,
            com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.DETAIL, 130
        )
        content.addView(
            button("✍ دست‌خط من برای این واژه", filled = false) {
                startActivity(
                    Intent(this, com.example.persianfontkeyboard.handwriting.HandwritingWordActivity::class.java)
                        .putExtra(com.example.persianfontkeyboard.handwriting.HandwritingWordActivity.EXTRA_WORD_ID, w.id)
                )
            },
            lp(4)
        )

        section("زبان", LanguageCatalog.displayName(w.language))
        section("دبیره (خط)", w.script)
        section("نوع واژه", w.partOfSpeech)
        section("ریشه‌شناسی", w.etymology)
        addCognateSection(w)
        addSourceSection(w)
        section("یادداشت", w.notes)
        section("مثال‌ها", w.examples.joinToString("\n") { "• $it" })
        section("مترادف‌ها", w.synonyms.joinToString("، "))
        section("متضادها", w.antonyms.joinToString("، "))
        section("برچسب‌ها", w.tags.joinToString("، "))
        for (f in CustomFieldsJson.parseFields(dict?.customFields)) {
            section(f.name, w.customValues()[f.name].orEmpty())
        }
        // مقدارهایی که تعریف فیلدشان در دیکشنری نیست (مثلاً از فایل وارد شده)
        val declared = CustomFieldsJson.parseFields(dict?.customFields).map { it.name }.toSet()
        for ((k, v) in w.customValues()) if (k !in declared) section(k, v)
        section("دیکشنری", dict?.name.orEmpty())
        when (w.status) {
            "pending" -> section("وضعیت", "در انتظار بررسی")
            "rejected" -> section("وضعیت", "ردشده")
        }

        lifecycleScope.launch {
            val fav = repo.isFavorite(w.id)
            val b = button(if (fav) "★ حذف از علاقه‌مندی‌ها" else "☆ افزودن به علاقه‌مندی‌ها", filled = !fav) {
                lifecycleScope.launch {
                    repo.setFavorite(w.id, !fav)
                    load()
                }
            }
            content.addView(b, 5)
        }
        content.addView(button("کپی واژه") { copyTerm(w) }, lp(18))
        content.addView(button("اشتراک‌گذاری", filled = false) { share(w) }, lp(6))
        content.addView(button("QR / لینک این واژه", filled = false) {
            runCatching { DictionaryLink.forWord(w) }
                .onSuccess { startActivity(DictionaryQrActivity.intent(this, w.term, it.link, it.note)) }
                .onFailure { toast(it.message ?: "ساخت QR ممکن نشد.") }
        }, lp(6))

        val editable = dict?.canEdit() == true
        if (!editable) {
            content.addView(button("ذخیره در دیکشنری من") { saveToMine(w) }, lp(6))
        } else {
            content.addView(
                button("ویرایش واژه") {
                    startActivity(
                        Intent(this, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_WORD_ID, w.id)
                    )
                },
                lp(6)
            )
            content.addView(button("حذف واژه", filled = false) { confirmDelete(w) }, lp(6))
        }
        val similarBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(similarBox, lp(16))
        lifecycleScope.launch {
            val sims = runSafely { SimilarWords.find(repo, w) }.getOrNull().orEmpty()
            if (sims.isNotEmpty()) {
                similarBox.addView(label("واژه‌های مشابه (شباهت متنی)", 14f, bold = true))
                for (s in sims) {
                    similarBox.addView(
                        button("${s.term}   ${s.farsi.ifBlank { s.english }}", filled = false) {
                            startActivity(
                                Intent(this@WordDetailActivity, WordDetailActivity::class.java)
                                    .putExtra(EXTRA_WORD_ID, s.id)
                            )
                        },
                        lp(4)
                    )
                }
            }
        }
        // کارت تصویری و PDF: کاربر فیلدها و اندازه‌ها را خودش انتخاب می‌کند
        content.addView(button("🖼 کارت تصویری برای اشتراک", filled = false) {
            WordShare.showDialog(this, ShareOptionsStore.KIND_CARD) { ShareContent.fromWord(this@WordDetailActivity, w) }
        }, lp(6))
        content.addView(button("📄 PDF برای اشتراک", filled = false) {
            WordShare.showDialog(this, ShareOptionsStore.KIND_PDF) { ShareContent.fromWord(this@WordDetailActivity, w) }
        }, lp(6))
        val remote = w.remoteDocId()
        if (remote != null) {
            content.addView(button("✏️ پیشنهاد اصلاح این واژه", filled = false) { proposeCorrection(w, remote) }, lp(6))
            content.addView(button("🕘 تاریخچهٔ تغییرات", filled = false) { showHistory(remote) }, lp(4))
            content.addView(button("گزارش مشکل این واژه", filled = false) { report(w) }, lp(4))
            val social = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(social, lp(18))
            loadSocial(social, remote)
        }
    }

    override fun onStop() {
        // وقتی صفحه دیده نمی‌شود اتصال لحظه‌ای بسته می‌شود؛ onResume دوباره می‌بندد/می‌گشاید.
        socialListener?.remove()
        socialListener = null
        super.onStop()
    }

    override fun onDestroy() {
        socialGen++
        socialListener?.remove()
        socialListener = null
        audio.release()
        super.onDestroy()
    }

    /**
     * لایک/دیزلایک واژه + نظرها با پاسخ، لایک نظر و به‌روزرسانی لحظه‌ای (Snapshot Listener).
     * کل box پاک و از نو ساخته می‌شود؛ بخش نظرها بعد از آن خودش با هر تغییر سرور تازه می‌شود
     * و کادر نوشتن ثابت می‌ماند (متن نیمه‌نوشته با آمدن نظر تازهٔ دیگران پاک نمی‌شود).
     */
    private fun loadSocial(box: LinearLayout, docId: String) {
        socialListener?.remove()
        socialListener = null
        val gen = ++socialGen
        socialDocId = docId
        replyTarget = null
        lastComments = emptyList()
        likedCache.clear()
        likedFetching.clear()

        box.removeAllViews()
        box.addView(label("امتیاز و نظرات", 14f, bold = true))

        val votesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(votesBox, lp(6))
        loadVotes(votesBox, docId)

        commentsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(commentsBox, lp(6))
        commentsBox.addView(label("در حال دریافت نظرها…", 12f, secondary = true))

        // ─── کادر نوشتن (نظر یا پاسخ) ───
        replyBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent), 10)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            visibility = View.GONE
        }
        replyLabel = label("", 12f, bold = true)
        replyBar.addView(replyLabel, LinearLayout.LayoutParams(0, -2, 1f))
        replyBar.addView(
            label("✕ لغو پاسخ", 12f, secondary = true).apply { setOnClickListener { setReply(null) } },
            LinearLayout.LayoutParams(-2, -2)
        )
        box.addView(replyBar, lp(10))

        commentInput = input("نظر شما (حداکثر ۵۰۰ نویسه)", 2)
        box.addView(commentInput, lp(6))
        sendButton = button("ارسال نظر") { submitComment() }
        box.addView(sendButton, lp(6))

        // ─── شنونده‌ی لحظه‌ای ───
        lifecycleScope.launch {
            socialAdmin = AuthRepository.isAdmin()
            if (gen != socialGen) return@launch
            socialListener = WordSocial.listenComments(
                docId,
                onData = { list ->
                    if (gen == socialGen) onCommentsChanged(list)
                },
                onError = { e ->
                    if (gen == socialGen) {
                        commentsBox.removeAllViews()
                        commentsBox.addView(label(friendlyError(e), 11.5f, secondary = true))
                    }
                }
            )
        }
    }

    /** ردیف 👍/👎 واژه (جدا از نظرها تا با هر نظر تازه دوباره ساخته نشود). */
    private fun loadVotes(box: LinearLayout, docId: String) {
        lifecycleScope.launch {
            box.removeAllViews()
            runSafely { WordSocial.summary(docId) }
                .onSuccess { (up, down, mine) ->
                    val row = LinearLayout(this@WordDetailActivity).apply { orientation = LinearLayout.HORIZONTAL }
                    fun voteBtn(title: String, v: Int, active: Boolean) = button(title, filled = active) {
                        if (!AuthRepository.isSignedIn()) {
                            toast("برای رأی‌دادن باید وارد حساب شوید.")
                            startActivity(Intent(this@WordDetailActivity, AuthActivity::class.java))
                        } else {
                            lifecycleScope.launch {
                                runSafely { WordSocial.vote(docId, v, mine) }
                                    .onSuccess { loadVotes(box, docId) }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }
                    }
                    row.addView(voteBtn("👍 $up", 1, mine == 1), LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(voteBtn("👎 $down", -1, mine == -1), LinearLayout.LayoutParams(0, -2, 1f))
                    box.addView(row)
                }
                .onFailure { box.addView(label(friendlyError(it), 11.5f, secondary = true)) }
        }
    }

    /** با هر تغییر لحظه‌ای نظرها: رندر + گرفتن وضعیت «لایک من» برای نظرهای تازه. */
    private fun onCommentsChanged(list: List<WordComment>) {
        lastComments = list
        renderComments()
        if (!AuthRepository.isSignedIn()) return
        val unknown = list.map { it.id }.filter { it !in likedCache && it !in likedFetching }
        if (unknown.isEmpty()) return
        likedFetching.addAll(unknown)
        val gen = socialGen
        lifecycleScope.launch {
            val liked = WordSocial.likedAmong(socialDocId, unknown)
            likedFetching.removeAll(unknown.toSet())
            if (gen != socialGen) return@launch
            for (id in unknown) likedCache[id] = id in liked
            renderComments()
        }
    }

    /** نظرهای سطح اول (تازه‌ترین اول) و زیر هر کدام پاسخ‌ها (قدیمی‌ترین اول) با کمی تورفتگی. */
    private fun renderComments() {
        commentsBox.removeAllViews()
        val list = lastComments
        if (list.isEmpty()) {
            commentsBox.addView(label("هنوز نظری ثبت نشده است.", 12f, secondary = true))
            return
        }
        val ids = list.map { it.id }.toSet()
        // پاسخی که نظر والدش بین ۵۰ نظر آخر نیست، مثل نظر مستقل نمایش داده می‌شود.
        val tops = list.filter { it.parentId == null || it.parentId !in ids }
        val repliesByParent = list.filter { it.parentId != null && it.parentId in ids }
            .groupBy { it.parentId!! }
        for (c in tops) {
            commentsBox.addView(commentCard(c, isReply = false), lp(6))
            for (r in repliesByParent[c.id].orEmpty().sortedBy { it.at }) {
                commentsBox.addView(
                    commentCard(r, isReply = true),
                    lp(4).apply { marginStart = dp(22) }
                )
            }
        }
    }

    private fun commentCard(c: WordComment, isReply: Boolean): LinearLayout {
        val uid = AuthRepository.currentUser()?.uid
        val card = card()
        if (replyTarget?.id == c.id) {
            card.background = roundBg(color(R.attr.appSurface), color(R.attr.appAccent))
        }
        val head = listOf(c.author, ago(c.at)).filter { it.isNotBlank() }.joinToString("  ·  ")
        card.addView(label(head, 11.5f, bold = true, secondary = true))
        if (isReply && !c.replyToName.isNullOrBlank()) {
            card.addView(label("↩ در پاسخ به ${c.replyToName}", 11f, secondary = true), lp(2))
        }
        card.addView(label(c.text, 13f), lp(3))

        val liked = likedCache[c.id] == true
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(button("👍 ${c.likeCount}", filled = liked) { toggleLike(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(button("پاسخ", filled = false) { startReply(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        if (socialAdmin || (uid != null && uid == c.authorId)) {
            row.addView(button("حذف", filled = false) { confirmDeleteComment(c) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        card.addView(row, lp(4))
        return card
    }

    private fun toggleLike(c: WordComment) {
        if (!AuthRepository.isSignedIn()) {
            toast("برای لایک‌کردن باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val was = likedCache[c.id] == true
        likedCache[c.id] = !was                       // نمایش فوری حالت تازه؛ شمارنده با رویداد سرور می‌رسد
        renderComments()
        lifecycleScope.launch {
            runSafely {
                if (was) WordSocial.unlikeComment(socialDocId, c.id) else WordSocial.likeComment(socialDocId, c.id)
            }.onFailure {
                likedCache[c.id] = was
                renderComments()
                toast(friendlyError(it))
            }
        }
    }

    /** پاسخ به یک نظر؛ ساختار تخت: پاسخ به پاسخ هم زیر نظر سطح اول می‌رود و نام مخاطب را نشان می‌دهد. */
    private fun startReply(c: WordComment) {
        if (!AuthRepository.isSignedIn()) {
            toast("برای پاسخ‌دادن باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        setReply(c)
    }

    private fun setReply(c: WordComment?) {
        replyTarget = c
        if (c == null) {
            replyBar.visibility = View.GONE
            sendButton.text = "ارسال نظر"
            commentInput.hint = "نظر شما (حداکثر ۵۰۰ نویسه)"
        } else {
            replyLabel.text = "در پاسخ به ${c.author}"
            replyBar.visibility = View.VISIBLE
            sendButton.text = "ارسال پاسخ"
            commentInput.hint = "پاسخ شما (حداکثر ۵۰۰ نویسه)"
            commentInput.requestFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(commentInput, InputMethodManager.SHOW_IMPLICIT)
        }
        renderComments()
    }

    private fun submitComment() {
        val t = commentInput.text.toString().trim()
        if (t.isEmpty()) return
        if (!AuthRepository.isSignedIn()) {
            toast("برای ارسال نظر باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val target = replyTarget
        val docId = socialDocId
        // کادر فوراً خالی می‌شود (نظر با تأخیر شبکه هم در فهرست لحظه‌ای می‌آید)؛ اگر خطا شد متن برمی‌گردد.
        commentInput.setText("")
        setReply(null)
        lifecycleScope.launch {
            runSafely {
                WordSocial.addComment(
                    docId, t,
                    parentId = target?.let { it.parentId ?: it.id },
                    replyToName = target?.author,
                    replyToId = target?.authorId
                )
            }.onFailure {
                if (commentInput.text.isNullOrEmpty()) commentInput.setText(t)
                toast(friendlyError(it))
            }
        }
    }

    private fun confirmDeleteComment(c: WordComment) {
        AlertDialog.Builder(this)
            .setMessage("این نظر حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                lifecycleScope.launch {
                    runSafely { WordSocial.deleteComment(socialDocId, c.id) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    /** «۵ دقیقه پیش» و مانند آن؛ برای قدیمی‌ترها تاریخ. */
    private fun ago(ms: Long): String {
        if (ms <= 0L) return ""
        val m = (System.currentTimeMillis() - ms) / 60_000L
        return when {
            m < 1 -> "اکنون"
            m < 60 -> "$m دقیقه پیش"
            m < 1440 -> "${m / 60} ساعت پیش"
            m < 43_200 -> "${m / 1440} روز پیش"
            else -> SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(ms))
        }
    }

    private fun copyTerm(w: WordEntity) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("term", w.term))
        toast("واژه کپی شد")
    }

    private fun share(w: WordEntity) {
        val body = buildString {
            append(w.term).append('\n')
            if (w.iranianWriting.isNotBlank() && w.showIranian) append(w.iranianWriting).append('\n')
            if (w.phonetic.isNotBlank()) append(w.phonetic).append(" = ")
            append(w.farsi)
            if (w.english.isNotBlank()) append("\n").append(w.english)
            append("\n(").append(LanguageCatalog.displayName(w.language)).append(")")
        }
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, body)
                },
                "اشتراک‌گذاری واژه"
            )
        )
    }

    private fun saveToMine(w: WordEntity) {
        lifecycleScope.launch {
            val dicts = repo.editableDictionaries()
            val names = dicts.map { it.name }.toTypedArray()
            AlertDialog.Builder(this@WordDetailActivity)
                .setTitle("ذخیره در کدام دیکشنری؟")
                .setItems(names) { _, i ->
                    lifecycleScope.launch {
                        val ok = repo.copyWordTo(w, dicts[i].id)
                        toast(if (ok) "ذخیره شد" else "این واژه از قبل در آن دیکشنری هست")
                    }
                }
                .setNegativeButton("انصراف", null)
                .show()
        }
    }

    private fun confirmDelete(w: WordEntity) {
        AlertDialog.Builder(this)
            .setMessage("این واژه حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                lifecycleScope.launch {
                    repo.deleteWord(w.id)
                    finish()
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    /** کاربر اصلاح پیشنهاد می‌دهد؛ تا تأیید ادمین، واژه عوض نمی‌شود. */
    private fun proposeCorrection(w: WordEntity, docId: String) {
        if (!AuthRepository.isSignedIn()) {
            toast("برای پیشنهاد اصلاح باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        WordEditDialog.show(this, w, "پیشنهاد اصلاح", null) { edited, _ ->
            val note = android.widget.EditText(this).apply { hint = "دلیل اصلاح یا منبع (اختیاری)" }
            AlertDialog.Builder(this)
                .setTitle("ارسال پیشنهاد")
                .setMessage("تغییر شما برای بازبینی ادمین فرستاده می‌شود و پس از تأیید اعمال می‌شود.")
                .setView(note)
                .setPositiveButton("ارسال") { _, _ ->
                    lifecycleScope.launch {
                        runSafely { Corrections.submit(docId, w, edited, note.text.toString()) }
                            .onSuccess { toast("پیشنهاد ثبت شد. سپاس!") }
                            .onFailure { toast(it.message ?: friendlyError(it)) }
                    }
                }
                .setNegativeButton("انصراف", null)
                .show()
        }
    }

    /** تاریخچهٔ نسخه‌های واژه؛ ادمین می‌تواند هر نسخه را بازگرداند. */
    private fun showHistory(docId: String) {
        lifecycleScope.launch {
            val items = runSafely { Corrections.history(docId) }.getOrElse {
                toast(friendlyError(it)); return@launch
            }
            if (items.isEmpty()) {
                toast("هنوز تغییری در تاریخچهٔ این واژه ثبت نشده است.")
                return@launch
            }
            val admin = AuthRepository.isAdmin()
            val labels = items.map { e ->
                val time = if (e.at > 0) Corrections.formatTime(e.at) else "—"
                "$time  ·  ${e.kindLabel}  ·  ${e.byName}\n" +
                    (if (e.changed.isNotEmpty()) "تغییر: " + e.changed.joinToString("، ") else e.note)
            }.toTypedArray()
            AlertDialog.Builder(this@WordDetailActivity)
                .setTitle("تاریخچهٔ تغییرات (نسخه‌های قبلی)")
                .setItems(labels) { _, i ->
                    val e = items[i]
                    val body = "واژه: ${e.word.term}\nفارسی: ${e.word.farsi}\nآوانگاری: ${e.word.phonetic}" +
                        (if (e.word.etymology.isNotBlank()) "\nریشه: ${e.word.etymology}" else "")
                    val b = AlertDialog.Builder(this@WordDetailActivity)
                        .setTitle("نسخهٔ ${if (e.at > 0) Corrections.formatTime(e.at) else ""}")
                        .setMessage(body)
                        .setNegativeButton("بستن", null)
                    if (admin) b.setPositiveButton("بازگردانی به این نسخه") { _, _ ->
                        lifecycleScope.launch {
                            runSafely { Corrections.revert(docId, e) }
                                .onSuccess { toast("بازگردانی شد؛ واژه را دوباره باز کنید."); finish() }
                                .onFailure { toast(it.message ?: friendlyError(it)) }
                        }
                    }
                    b.show()
                }
                .setNegativeButton("بستن", null)
                .show()
        }
    }

    private fun report(w: WordEntity) {
        if (!AuthRepository.isSignedIn()) {
            toast("برای گزارش باید وارد حساب شوید.")
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val reasons = arrayOf("اشتباه در معنی", "اشتباه در خط یا نگارش", "محتوای نامناسب", "واژهٔ تکراری", "سایر")
        AlertDialog.Builder(this)
            .setTitle("دلیل گزارش")
            .setItems(reasons) { _, i ->
                lifecycleScope.launch {
                    val docId = w.remoteDocId() ?: return@launch
                    runSafely { DictionaryRemote.report(docId, reasons[i]) }
                        .onSuccess { toast("گزارش ثبت شد. سپاس!") }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
