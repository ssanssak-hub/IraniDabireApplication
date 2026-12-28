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
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** جزئیات کامل یک واژه + کپی، اشتراک، ذخیره در دیکشنری من، ویرایش، حذف و گزارش. */
class WordDetailActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_WORD_ID = "word_id"
    }

    private lateinit var content: LinearLayout
    private lateinit var repo: DictionaryRepository
    private var wordId = ""
    private val audio by lazy { AudioHelper(this) }
    private val stt = SttDialog(this)
    private var autoPlayed = false
    private var revealIranian = false

    override fun screenTitle(): String = AppLang.t("جزئیات واژه", "Word details")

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
        content.addView(label(AppLang.t("منبع", "Source"), 11.5f, secondary = true), lp(12))
        val page = if (w.sourcePage > 0) AppLang.t("  ·  صفحهٔ ${w.sourcePage}", "  ·  page ${w.sourcePage}") else ""
        content.addView(label("📖 ${w.sourceBook}$page", 14.5f), lp(2))
        val text = if (w.sourcePage > 0) AppLang.t("باز کردن در کتابخانه (صفحهٔ ${w.sourcePage})", "Open in the library (page ${w.sourcePage})") else AppLang.t("باز کردن در کتابخانه", "Open in the library")
        content.addView(button(text, filled = false) { openSource(w) }, lp(4))
    }

    private fun openSource(w: WordEntity) {
        lifecycleScope.launch {
            runSafely { LibraryBridge.open(this@WordDetailActivity, w.sourceBook, w.sourceKey, w.sourcePage) }
                .onSuccess { opened ->
                    if (!opened) toast(AppLang.t("این کتاب هنوز در کتابخانهٔ شما نیست؛ از تب «مخزن گیت‌هاب» دانلودش کنید: «${w.sourceBook}»", "This book isn't in your library yet; download it from the “GitHub repository” tab: “${w.sourceBook}”"))
                }
                .onFailure { toast(AppLang.t("باز کردن کتاب ممکن نشد: ${it.message ?: friendlyError(it)}", "Opening the book wasn't possible: ${it.message ?: friendlyError(it)}")) }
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
                box.addView(label(AppLang.t("هم‌ریشه‌ها و سیر تاریخی", "Cognates and historical development"), 11.5f, secondary = true), lp(12))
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
                box.addView(label(AppLang.t("هم‌معنی در زبان‌های دیگر (پیشنهاد خودکار)", "Equivalents in other languages (automatic suggestion)"), 11.5f, secondary = true), lp(12))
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
        if (w.phonetic.isNotBlank()) content.addView(label(w.phonetic, 16f, center = true, secondary = true).apply { typeface = android.graphics.Typeface.DEFAULT }, lp(4))
        // واج‌نویسی (لاتین) کنار آوانگاری، با فونت پیش‌فرض گوشی
        if (w.phonemic.isNotBlank()) content.addView(label(AppLang.t("واج‌نویسی: ", "Phonemic spelling: ") + w.phonemic, 16f, center = true, secondary = true), lp(2))
        if (w.english.isNotBlank()) content.addView(label(w.english, 14f, center = true, secondary = true).apply { typeface = android.graphics.Typeface.DEFAULT }, lp(2))
        com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.statusView(this, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_DICT, w.script, w.term)?.let { content.addView(it, lp(8)) }

        // نگارش با دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض برنامه
        if (w.iranianWriting.isNotBlank()) {
            if (w.showIranian || revealIranian) {
                content.addView(label(AppLang.t("نگارش با دبیرهٔ ایرانی", "Writing in Iranian script"), 11.5f, secondary = true, center = true), lp(12))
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
                content.addView(button(AppLang.t("نمایش نگارش با دبیرهٔ ایرانی", "Show writing in Iranian script"), filled = false) {
                    revealIranian = true
                    render(w, dict)
                }, lp(12))
            }
        }

        // نگارش به خط لاتین و عربی (اگر ثبت یا تصحیح شده)، با فونت پیش‌فرض گوشی
        for ((title, value) in listOf(AppLang.t("نگارش به خط لاتین", "Writing in Latin script") to w.latinWriting, AppLang.t("نگارش به خط عربی", "Writing in Arabic script") to w.arabicWriting)) {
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
            row.addView(button(AppLang.t("🔊 پخش تلفظ", "🔊 Play pronunciation")) { audio.playWord(w, { toast(it) }) }, LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(button(AppLang.t("🐢 پخش آهسته", "🐢 Play slowly"), filled = false) { audio.playWord(w, { toast(it) }, slow = true) }, LinearLayout.LayoutParams(0, -2, 1f))
            content.addView(row, lp(12))
        }
        if (w.phonetic.isNotBlank() || w.farsi.isNotBlank()) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(AppLang.t("🔈 تلفظ تقریبی (موتور گفتار)", "🔈 Approximate pronunciation (speech engine)"), filled = false) { audio.speakWord(w, { toast(it) }) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                button(AppLang.t("⚙ موتور گفتار", "⚙ Speech engine"), filled = false) {
                    startActivity(Intent(this, SpeechEngineActivity::class.java))
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            content.addView(row, lp(if (hasVoice) 2 else 12))
        }
        if (hasVoice || w.phonetic.isNotBlank() || w.farsi.isNotBlank()) {
            // تمرین تلفظ: تلفظ خودتان را با تلفظ واژه (صدای ضبط‌شده یا ماشینی) بسنجید
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(
                button(AppLang.t("🎤 تلفظ خودم را بسنجم", "🎤 Check my pronunciation"), filled = false) { stt.show(practiceWord = w) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            row.addView(
                button(AppLang.t("⚙ تبدیل صدا به متن", "⚙ Speech to text"), filled = false) {
                    startActivity(Intent(this, SttEngineActivity::class.java))
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            content.addView(row, lp(2))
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
        if (com.example.persianfontkeyboard.handwriting.HandwritingSettings.enabled(
                this, com.example.persianfontkeyboard.handwriting.HandwritingSettings.Place.DETAIL)
        ) {
            val plus = label("+", 28f, center = true).apply {
                contentDescription = AppLang.t("افزودن دست‌خط شخصی", "Add personal handwriting")
                setOnClickListener {
                    startActivity(
                        Intent(this@WordDetailActivity, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_WORD_ID, w.id)
                            .putExtra(AddEditWordActivity.EXTRA_FOCUS_HANDWRITING, true)
                    )
                }
            }
            content.addView(plus, lp(4))
            // وقتی کارت دست‌خط پیدا و چیده شد، «+» کنار می‌رود
            hwHolder.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (v.visibility == View.VISIBLE) plus.post { plus.visibility = View.GONE }
            }
        }
        content.addView(
            button(AppLang.t("🖊 تمرین دست‌خط", "🖊 Practise handwriting"), filled = false) {
                lifecycleScope.launch {
                    val shape = runSafely {
                        com.example.persianfontkeyboard.handwriting.HandwritingRepository.get(this@WordDetailActivity).forWord(w)
                    }.getOrNull()?.let { com.example.persianfontkeyboard.handwriting.HandwritingCodec.decode(it.data) }
                    if (shape == null) toast(AppLang.t("اول برای این واژه دست‌خط اضافه کنید.", "Add handwriting for this word first."))
                    else com.example.persianfontkeyboard.handwriting.HandwritingPractice.show(this@WordDetailActivity, shape)
                }
            },
            lp(4)
        )
        content.addView(
            button(AppLang.t("✍ دست‌خط من برای این واژه", "✍ My handwriting for this word"), filled = false) {
                startActivity(
                    Intent(this, com.example.persianfontkeyboard.handwriting.HandwritingWordActivity::class.java)
                        .putExtra(com.example.persianfontkeyboard.handwriting.HandwritingWordActivity.EXTRA_WORD_ID, w.id)
                )
            },
            lp(4)
        )

        section(AppLang.t("زبان", "Language"), LanguageCatalog.displayName(w.language))
        section(AppLang.t("دبیره (خط)", "Script"), w.script)
        section(AppLang.t("نوع واژه", "Word type"), w.partOfSpeech)
        section(AppLang.t("ریشه‌شناسی", "Etymology"), w.etymology)
        addCognateSection(w)
        addSourceSection(w)
        section(AppLang.t("یادداشت", "Note"), w.notes)
        section(AppLang.t("مثال‌ها", "Examples"), w.examples.joinToString("\n") { "• $it" })
        section(AppLang.t("مترادف‌ها", "Synonyms"), w.synonyms.joinToString(AppLang.t("، ", ", ")))
        section(AppLang.t("متضادها", "Antonyms"), w.antonyms.joinToString(AppLang.t("، ", ", ")))
        section(AppLang.t("برچسب‌ها", "Tags"), w.tags.joinToString(AppLang.t("، ", ", ")))
        for (f in CustomFieldsJson.parseFields(dict?.customFields)) {
            section(f.name, w.customValues()[f.name].orEmpty())
        }
        // مقدارهایی که تعریف فیلدشان در دیکشنری نیست (مثلاً از فایل وارد شده)
        val declared = CustomFieldsJson.parseFields(dict?.customFields).map { it.name }.toSet()
        for ((k, v) in w.customValues()) if (k !in declared) section(k, v)
        section(AppLang.t("دیکشنری", "Dictionary"), dict?.name.orEmpty())
        when (w.status) {
            "pending" -> section(AppLang.t("وضعیت", "Status"), "در انتظار بررسی")
            "rejected" -> section(AppLang.t("وضعیت", "Status"), "ردشده")
        }

        lifecycleScope.launch {
            val fav = repo.isFavorite(w.id)
            val b = button(if (fav) AppLang.t("★ حذف از علاقه‌مندی‌ها", "★ Remove from favorites") else AppLang.t("☆ افزودن به علاقه‌مندی‌ها", "☆ Add to favorites"), filled = !fav) {
                lifecycleScope.launch {
                    repo.setFavorite(w.id, !fav)
                    load()
                }
            }
            content.addView(b, 5)
        }
        // نظرها: برای همهٔ واژه‌ها (دیکشنری برنامه، ساخته‌شده، دانلودشده و عمومی)
        val commentsBtn = button(AppLang.t("💬 ارسال نظر و مشاهدهٔ نظرها", "💬 Send a comment and see comments")) {
            startActivity(WordCommentsActivity.intentForWord(this, w.id))
        }
        content.addView(commentsBtn, lp(18))
        lifecycleScope.launch {
            val n = runSafely { WordSocial.count(WordThreads.of(w)) }.getOrNull() ?: 0L
            if (n > 0L) commentsBtn.text = AppLang.t("💬 نظرها ($n) و ارسال نظر", "💬 Comments ($n) and send a comment")
        }
        content.addView(button(AppLang.t("کپی واژه", "Copy word")) { copyTerm(w) }, lp(6))
        content.addView(button(AppLang.t("اشتراک‌گذاری", "Share"), filled = false) { share(w) }, lp(6))
        content.addView(button(AppLang.t("QR / لینک این واژه", "QR / link of this word"), filled = false) {
            runCatching { DictionaryLink.forWord(w) }
                .onSuccess { startActivity(DictionaryQrActivity.intent(this, w.term, it.link, it.note)) }
                .onFailure { toast(it.message ?: AppLang.t("ساخت QR ممکن نشد.", "Creating the QR wasn't possible.")) }
        }, lp(6))

        val editable = dict?.canEdit() == true
        if (dict != null && dict.isCollab()) {
            content.addView(button(AppLang.t("ذخیره در دیکشنری من", "Save in my dictionary"), filled = false) { saveToMine(w) }, lp(6))
            val collabBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(collabBox, lp(6))
            renderCollabActions(collabBox, w, dict)
        } else if (!editable) {
            content.addView(button(AppLang.t("ذخیره در دیکشنری من", "Save in my dictionary")) { saveToMine(w) }, lp(6))
        } else {
            content.addView(
                button(AppLang.t("ویرایش واژه", "Edit word")) {
                    startActivity(
                        Intent(this, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_WORD_ID, w.id)
                    )
                },
                lp(6)
            )
            content.addView(button(AppLang.t("حذف واژه", "Delete word"), filled = false) { confirmDelete(w) }, lp(6))
        }
        val similarBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(similarBox, lp(16))
        lifecycleScope.launch {
            val sims = runSafely { SimilarWords.find(repo, w) }.getOrNull().orEmpty()
            if (sims.isNotEmpty()) {
                similarBox.addView(label(AppLang.t("واژه‌های مشابه (شباهت متنی)", "Similar words (text similarity)"), 14f, bold = true))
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
        content.addView(button(AppLang.t("🖼 کارت تصویری برای اشتراک", "🖼 Image card to share"), filled = false) {
            WordShare.showDialog(this, ShareOptionsStore.KIND_CARD) { ShareContent.fromWord(this@WordDetailActivity, w) }
        }, lp(6))
        content.addView(button(AppLang.t("📄 PDF برای اشتراک", "📄 PDF to share"), filled = false) {
            WordShare.showDialog(this, ShareOptionsStore.KIND_PDF) { ShareContent.fromWord(this@WordDetailActivity, w) }
        }, lp(6))
        val remote = w.remoteDocId()
        if (remote != null) {
            content.addView(button(AppLang.t("✏️ پیشنهاد اصلاح این واژه", "✏️ Suggest a correction for this word"), filled = false) { proposeCorrection(w, remote) }, lp(6))
            content.addView(button(AppLang.t("🕘 تاریخچهٔ تغییرات", "🕘 Change history"), filled = false) { showHistory(remote) }, lp(4))
            content.addView(button(AppLang.t("گزارش مشکل این واژه", "Report a problem with this word"), filled = false) { report(w) }, lp(4))
            val social = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(social, lp(18))
            loadSocial(social, remote)
        }
    }

    override fun onDestroy() {
        audio.release()
        super.onDestroy()
    }

    /** امتیاز (👍/👎) واژهٔ عمومی؛ نظرها برای همهٔ واژه‌ها در صفحهٔ جداگانهٔ «نظرات واژه» است. */
    private fun loadSocial(box: LinearLayout, docId: String) {
        box.removeAllViews()
        box.addView(label(AppLang.t("امتیاز واژه", "Word rating"), 14f, bold = true))
        val votesBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(votesBox, lp(6))
        loadVotes(votesBox, docId)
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
                            toast(AppLang.t("برای رأی‌دادن باید وارد حساب شوید.", "You must sign in to vote."))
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

    private fun copyTerm(w: WordEntity) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("term", w.term))
        toast(AppLang.t("واژه کپی شد", "Word copied"))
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
                AppLang.t("اشتراک‌گذاری واژه", "Share word")
            )
        )
    }

    /** دکمه‌های دیکشنری مشارکتی: ویرایش، حذف، قفل/برداشتن قفل (طبق نقش کاربر)، و اطلاعات افزاینده. */
    private fun renderCollabActions(box: LinearLayout, w: WordEntity, dict: DictionaryEntity) {
        box.removeAllViews()
        val by = listOf(
            if (w.collabAuthorName.isNotBlank()) AppLang.t("افزوده‌شده توسط ${w.collabAuthorName}", "Added by ${w.collabAuthorName}") else "",
            if (w.collabEditorName.isNotBlank()) AppLang.t("آخرین ویرایش: ${w.collabEditorName}", "Last edit: ${w.collabEditorName}") else ""
        ).filter { it.isNotBlank() }.joinToString("  ·  ")
        if (by.isNotBlank()) box.addView(label(by, 11f, secondary = true), lp(0))
        if (w.collabLocked) {
            val who = if (w.collabLockRole == CollabLockRole.SUPER) AppLang.t("ادمین اصلی", "the main admin") else AppLang.t("سازندهٔ دیکشنری", "the dictionary owner")
            box.addView(label(AppLang.t("🔒 این واژه توسط $who قفل شده است.", "🔒 This word was locked by $who."), 12f, bold = true), lp(4))
        }
        lifecycleScope.launch {
            val actor = runSafely { CollabRemote.actor(dict.ownerId) }.getOrNull() ?: return@launch
            if (CollabPermissions.canEditWord(dict.collabOpen, w.collabLocked, w.collabLockRole, actor)) {
                box.addView(button(AppLang.t("ویرایش واژه", "Edit word")) {
                    startActivity(Intent(this@WordDetailActivity, AddEditWordActivity::class.java).putExtra(AddEditWordActivity.EXTRA_WORD_ID, w.id))
                }, lp(6))
            }
            if (CollabPermissions.canDeleteWord(dict.collabOpen, w.collabLocked, w.collabLockRole, w.contributorId, actor)) {
                box.addView(button(AppLang.t("حذف واژه", "Delete word"), filled = false) { confirmCollabDelete(w, dict) }, lp(6))
            }
            if (!w.collabLocked && CollabPermissions.canLock(false, "", actor)) {
                box.addView(button(AppLang.t("🔒 قفل کردن واژه (تأییدشده)", "🔒 Lock the word (verified)"), filled = false) { toggleLock(w, dict, true, box) }, lp(6))
            } else if (w.collabLocked && CollabPermissions.canUnlock(w.collabLockRole, actor)) {
                box.addView(button(AppLang.t("🔓 برداشتن قفل", "🔓 Remove the lock"), filled = false) { toggleLock(w, dict, false, box) }, lp(6))
            }
        }
    }

    private fun toggleLock(w: WordEntity, dict: DictionaryEntity, lock: Boolean, box: LinearLayout) {
        lifecycleScope.launch {
            runSafely { CollabRemote.setLock(dict.remoteId, dict.id, w.id, lock) }
                .onSuccess { fresh ->
                    val keep = fresh.copy(audioPath = w.audioPath)
                    repo.saveWord(keep)
                    toast(if (lock) AppLang.t("واژه قفل شد؛ دیگران نمی‌توانند ویرایشش کنند.", "The word is locked; others can't edit it.")
                    else AppLang.t("قفل برداشته شد.", "The lock was removed."))
                    render(keep, dict)
                }
                .onFailure { toast(CollabRemote.errorText(it)) }
        }
    }

    private fun confirmCollabDelete(w: WordEntity, dict: DictionaryEntity) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این واژه از دیکشنری مشارکتی برای همه حذف شود؟", "Delete this word from the collaborative dictionary for everyone?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { CollabRemote.deleteWord(dict.remoteId, w.id) }
                        .onSuccess { repo.deleteWord(w.id); finish() }
                        .onFailure { toast(CollabRemote.errorText(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun saveToMine(w: WordEntity) {
        lifecycleScope.launch {
            val dicts = repo.editableDictionaries()
            val names = dicts.map { it.name }.toTypedArray()
            AlertDialog.Builder(this@WordDetailActivity)
                .setTitle(AppLang.t("ذخیره در کدام دیکشنری؟", "Save in which dictionary?"))
                .setItems(names) { _, i ->
                    lifecycleScope.launch {
                        val ok = repo.copyWordTo(w, dicts[i].id)
                        toast(if (ok) AppLang.t("ذخیره شد", "Saved") else AppLang.t("این واژه از قبل در آن دیکشنری هست", "This word is already in that dictionary"))
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }

    private fun confirmDelete(w: WordEntity) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این واژه حذف شود؟", "Delete this word?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    repo.deleteWord(w.id)
                    finish()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** کاربر اصلاح پیشنهاد می‌دهد؛ تا تأیید ادمین، واژه عوض نمی‌شود. */
    private fun proposeCorrection(w: WordEntity, docId: String) {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای پیشنهاد اصلاح باید وارد حساب شوید.", "You must sign in to suggest a correction."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        WordEditDialog.show(this, w, AppLang.t("پیشنهاد اصلاح", "Suggest a correction"), null) { edited, _ ->
            val note = android.widget.EditText(this).apply { hint = AppLang.t("دلیل اصلاح یا منبع (اختیاری)", "Reason for the correction or source (optional)") }
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("ارسال پیشنهاد", "Send suggestion"))
                .setMessage(AppLang.t("تغییر شما برای بازبینی ادمین فرستاده می‌شود و پس از تأیید اعمال می‌شود.", "Your change is sent to the admin for review and applied after approval."))
                .setView(note)
                .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                    lifecycleScope.launch {
                        runSafely { Corrections.submit(docId, w, edited, note.text.toString()) }
                            .onSuccess { toast(AppLang.t("پیشنهاد ثبت شد. سپاس!", "Suggestion recorded. Thank you!")) }
                            .onFailure { toast(it.message ?: friendlyError(it)) }
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }

    /** تاریخچهٔ نسخه‌های واژه؛ ادمین می‌تواند هر نسخه را بازگرداند. */
    private fun showHistory(docId: String) {
        lifecycleScope.launch {
            val items = runSafely { Corrections.history(docId) }.getOrElse {
                toast(friendlyError(it)); return@launch
            }
            if (items.isEmpty()) {
                toast(AppLang.t("هنوز تغییری در تاریخچهٔ این واژه ثبت نشده است.", "No change has been recorded in this word's history yet."))
                return@launch
            }
            val admin = AuthRepository.isAdmin()
            val labels = items.map { e ->
                val time = if (e.at > 0) Corrections.formatTime(e.at) else "—"
                "$time  ·  ${e.kindLabel}  ·  ${e.byName}\n" +
                    (if (e.changed.isNotEmpty()) AppLang.t("تغییر: ", "Change: ") + e.changed.joinToString(AppLang.t("، ", ", ")) else e.note)
            }.toTypedArray()
            AlertDialog.Builder(this@WordDetailActivity)
                .setTitle(AppLang.t("تاریخچهٔ تغییرات (نسخه‌های قبلی)", "Change history (previous versions)"))
                .setItems(labels) { _, i ->
                    val e = items[i]
                    val body = AppLang.t("واژه: ${e.word.term}\nفارسی: ${e.word.farsi}\nآوانگاری: ${e.word.phonetic}", "Word: ${e.word.term}\nPersian: ${e.word.farsi}\nPhonetic: ${e.word.phonetic}") +
                        (if (e.word.etymology.isNotBlank()) AppLang.t("\nریشه: ${e.word.etymology}", "\nRoot: ${e.word.etymology}") else "")
                    val b = AlertDialog.Builder(this@WordDetailActivity)
                        .setTitle(AppLang.t("نسخهٔ ${if (e.at > 0) Corrections.formatTime(e.at) else ""}", "Version ${if (e.at > 0) Corrections.formatTime(e.at) else ""}"))
                        .setMessage(body)
                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                    if (admin) b.setPositiveButton(AppLang.t("بازگردانی به این نسخه", "Restore this version")) { _, _ ->
                        lifecycleScope.launch {
                            runSafely { Corrections.revert(docId, e) }
                                .onSuccess { toast(AppLang.t("بازگردانی شد؛ واژه را دوباره باز کنید.", "Restored; open the word again.")); finish() }
                                .onFailure { toast(it.message ?: friendlyError(it)) }
                        }
                    }
                    b.showStyled()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
    }

    private fun report(w: WordEntity) {
        if (!AuthRepository.isSignedIn()) {
            toast(AppLang.t("برای گزارش باید وارد حساب شوید.", "You must sign in to report."))
            startActivity(Intent(this, AuthActivity::class.java))
            return
        }
        val reasons = arrayOf("اشتباه در معنی", "اشتباه در خط یا نگارش", "محتوای نامناسب", "واژهٔ تکراری", "سایر")
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("دلیل گزارش", "Reason for the report"))
            .setItems(reasons) { _, i ->
                lifecycleScope.launch {
                    val docId = w.remoteDocId() ?: return@launch
                    runSafely { DictionaryRemote.report(docId, reasons[i]) }
                        .onSuccess { toast(AppLang.t("گزارش ثبت شد. سپاس!", "Report recorded. Thank you!")) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
