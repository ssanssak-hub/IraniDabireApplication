package com.example.persianfontkeyboard.dictionary

import androidx.appcompat.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import kotlinx.coroutines.launch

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
        if (w.english.isNotBlank()) content.addView(label(w.english, 14f, center = true, secondary = true), lp(2))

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

        section("زبان", LanguageCatalog.displayName(w.language))
        section("دبیره (خط)", w.script)
        section("نوع واژه", w.partOfSpeech)
        section("ریشه‌شناسی", w.etymology)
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
        val remote = w.remoteDocId()
        if (remote != null) {
            content.addView(button("گزارش مشکل این واژه", filled = false) { report(w) }, lp(6))
            val social = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            content.addView(social, lp(18))
            loadSocial(social, remote)
        }
    }

    override fun onDestroy() {
        audio.release()
        super.onDestroy()
    }

    /** لایک/دیزلایک و نظرات واژهٔ عمومی. */
    private fun loadSocial(box: LinearLayout, docId: String) {
        lifecycleScope.launch {
            box.removeAllViews()
            box.addView(label("امتیاز و نظرات", 14f, bold = true))
            val sum = runSafely { WordSocial.summary(docId) }
            val comments = runSafely { WordSocial.comments(docId) }
            if (sum.isFailure && comments.isFailure) {
                box.addView(label(friendlyError(sum.exceptionOrNull()!!), 11.5f, secondary = true), lp(4))
                return@launch
            }
            sum.onSuccess { (up, down, mine) ->
                val row = LinearLayout(this@WordDetailActivity).apply { orientation = LinearLayout.HORIZONTAL }
                fun voteBtn(title: String, v: Int, active: Boolean) = button(title, filled = active) {
                    if (!AuthRepository.isSignedIn()) {
                        toast("برای رأی‌دادن باید وارد حساب شوید.")
                        startActivity(Intent(this@WordDetailActivity, AuthActivity::class.java))
                    } else {
                        lifecycleScope.launch {
                            runSafely { WordSocial.vote(docId, v, mine) }
                                .onSuccess { loadSocial(box, docId) }
                                .onFailure { toast(friendlyError(it)) }
                        }
                    }
                }
                row.addView(voteBtn("👍 $up", 1, mine == 1), LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(voteBtn("👎 $down", -1, mine == -1), LinearLayout.LayoutParams(0, -2, 1f))
                box.addView(row, lp(6))
            }
            val uid = AuthRepository.currentUser()?.uid
            val admin = AuthRepository.isAdmin()
            comments.onSuccess { list ->
                if (list.isEmpty()) box.addView(label("هنوز نظری ثبت نشده است.", 12f, secondary = true), lp(8))
                for (c in list) {
                    val card = card()
                    card.addView(label(c.author, 11.5f, bold = true, secondary = true))
                    card.addView(label(c.text, 13f), lp(2))
                    if (admin || (uid != null && uid == c.authorId)) {
                        card.addView(button("حذف", filled = false) {
                            lifecycleScope.launch {
                                runSafely { WordSocial.deleteComment(docId, c.id) }
                                    .onSuccess { loadSocial(box, docId) }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }, lp(4))
                    }
                    box.addView(card, lp(6))
                }
            }
            val input = input("نظر شما (حداکثر ۵۰۰ نویسه)", 2)
            box.addView(input, lp(10))
            box.addView(button("ارسال نظر") {
                val t = input.text.toString().trim()
                if (t.isEmpty()) return@button
                if (!AuthRepository.isSignedIn()) {
                    toast("برای ارسال نظر باید وارد حساب شوید.")
                    startActivity(Intent(this@WordDetailActivity, AuthActivity::class.java))
                    return@button
                }
                lifecycleScope.launch {
                    runSafely { WordSocial.addComment(docId, t) }
                        .onSuccess { loadSocial(box, docId) }
                        .onFailure { toast(friendlyError(it)) }
                }
            }, lp(6))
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
