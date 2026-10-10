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
                typeface = glyphTypeface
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

        section("زبان", LanguageCatalog.displayName(w.language))
        section("دبیره (خط)", w.script)
        section("نوع واژه", w.partOfSpeech)
        section("ریشه‌شناسی", w.etymology)
        section("یادداشت", w.notes)
        section("مثال‌ها", w.examples.joinToString("\n") { "• $it" })
        section("مترادف‌ها", w.synonyms.joinToString("، "))
        section("متضادها", w.antonyms.joinToString("، "))
        section("برچسب‌ها", w.tags.joinToString("، "))
        section("دیکشنری", dict?.name.orEmpty())
        when (w.status) {
            "pending" -> section("وضعیت", "در انتظار بررسی")
            "rejected" -> section("وضعیت", "ردشده")
        }

        content.addView(button("کپی واژه") { copyTerm(w) }, lp(18))
        content.addView(button("اشتراک‌گذاری", filled = false) { share(w) }, lp(6))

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
        if (w.remoteDocId() != null) {
            content.addView(button("گزارش مشکل این واژه", filled = false) { report(w) }, lp(6))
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
