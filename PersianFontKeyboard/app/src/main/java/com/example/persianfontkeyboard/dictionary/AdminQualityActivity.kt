package com.example.persianfontkeyboard.dictionary

import android.text.InputType
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * «گزارش کیفیت و ویرایش گروهی» (ادمین) روی واژه‌های تأییدشدهٔ استخر مشترک:
 *  • واژه‌های بدون صدا، بدون منبع، بدون ریشه‌شناسی یا بدون آوانگاری را فهرست می‌کند؛
 *  • ویرایش تک‌واژه؛
 *  • ویرایش گروهی روی واژه‌های انتخاب‌شده: تعیین منبع (کتاب/صفحه)، افزودن برچسب، تعیین دبیره.
 * پیش از هر تغییر، نسخهٔ قبلی هر واژه در تاریخچه ثبت می‌شود (قابل بازگردانی).
 */
class AdminQualityActivity : AdminListActivity() {

    override fun screenTitle(): String = AppLang.t("گزارش کیفیت و ویرایش گروهی", "Quality report and bulk editing")

    private var all: List<RemoteWord> = emptyList()
    private var needAudio = true
    private var needSource = true
    private var needEtym = false
    private var needPhonetic = false
    private var langFilter = ""

    override suspend fun load() {
        all = DictionaryRemote.approvedBatch(500)
        render()
    }

    private fun missing(w: WordEntity): List<String> = buildList {
        if (w.audioUrl.isBlank()) add(AppLang.t("🔇 بی‌صدا", "🔇 No audio"))
        if (w.sourceBook.isBlank()) add(AppLang.t("📖 بی‌منبع", "📖 No source"))
        if (w.etymology.isBlank()) add(AppLang.t("🌿 بی‌ریشه‌شناسی", "🌿 No etymology"))
        if (w.phonetic.isBlank()) add(AppLang.t("🔤 بی‌آوانگاری", "🔤 No transcription"))
    }

    private fun render() {
        list.removeAllViews()
        val total = all.size
        val noAudio = all.count { it.word.audioUrl.isBlank() }
        val noSource = all.count { it.word.sourceBook.isBlank() }
        val noEtym = all.count { it.word.etymology.isBlank() }
        val noPhon = all.count { it.word.phonetic.isBlank() }

        val summary = card()
        summary.addView(label(AppLang.t("خلاصهٔ ${total} واژهٔ تأییدشده (حداکثر ۵۰۰ واژهٔ اخیر)", "Summary of ${total} approved words (at most the latest 500 words)"), 13.5f, bold = true))
        summary.addView(label(AppLang.t("بی‌صدا: $noAudio  ·  بی‌منبع: $noSource  ·  بی‌ریشه‌شناسی: $noEtym  ·  بی‌آوانگاری: $noPhon", "No audio: $noAudio  ·  No source: $noSource  ·  No etymology: $noEtym  ·  No transcription: $noPhon"), 12f, secondary = true), lp(4))
        list.addView(summary, lp(0))

        val filters = card()
        filters.addView(label(AppLang.t("نمایش واژه‌هایی که یکی از موارد زیر را ندارند:", "Show words that lack any of the following:"), 12f, secondary = true))
        fun check(text: String, on: Boolean, set: (Boolean) -> Unit): CheckBox = CheckBox(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(textColor())
            isChecked = on
            setOnCheckedChangeListener { _, v -> set(v); render() }
        }
        filters.addView(check(AppLang.t("بدون صدا", "Without audio"), needAudio) { needAudio = it })
        filters.addView(check(AppLang.t("بدون منبع", "Without source"), needSource) { needSource = it })
        filters.addView(check(AppLang.t("بدون ریشه‌شناسی", "Without etymology"), needEtym) { needEtym = it })
        filters.addView(check(AppLang.t("بدون آوانگاری", "Without transcription"), needPhonetic) { needPhonetic = it })
        filters.addView(button(if (langFilter.isBlank()) AppLang.t("زبان: همه", "Language: all") else AppLang.t("زبان: ${LanguageCatalog.displayName(langFilter)}", "Language: ${LanguageCatalog.displayName(langFilter)}"), filled = false) { pickLanguage() }, lp(4))
        list.addView(filters, lp(8))

        val anyCriterion = needAudio || needSource || needEtym || needPhonetic
        val filtered = all.filter { rw ->
            val w = rw.word
            val byLang = langFilter.isBlank() || w.language == langFilter
            val byMissing = !anyCriterion ||
                (needAudio && w.audioUrl.isBlank()) || (needSource && w.sourceBook.isBlank()) ||
                (needEtym && w.etymology.isBlank()) || (needPhonetic && w.phonetic.isBlank())
            byLang && byMissing
        }
        val shown = filtered.take(150)
        status.text = AppLang.t("${filtered.size} واژه با این شرط", "${filtered.size} words match") + if (filtered.size > shown.size) AppLang.t(" (۱۵۰ مورد نشان داده می‌شود)", " (150 items shown)") else ""
        if (shown.isEmpty()) return

        list.addView(
            bulkBar(
                shown.map { it.docId },
                listOf(
                    BulkAction(AppLang.t("تعیین منبع (کتاب و صفحه)", "Set source (book and page)")) { askSource(it) },
                    BulkAction(AppLang.t("افزودن برچسب", "Add tag")) { askTag(it) },
                    BulkAction(AppLang.t("تعیین دبیره", "Set script")) { askScript(it) }
                )
            ),
            lp(8)
        )
        for (rw in shown) list.addView(wordCard(rw), lp(8))
    }

    private fun pickLanguage() {
        val langs = LanguageCatalog.all
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("زبان", "Language"))
            .setItems((listOf(AppLang.t("همه", "All")) + langs.map { it.fa }).toTypedArray()) { _, i ->
                langFilter = if (i == 0) "" else langs[i - 1].id
                render()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun wordCard(rw: RemoteWord): LinearLayout {
        val w = rw.word
        val c = card()
        c.addView(selectBox(rw.docId))
        c.addView(TextView(this).apply {
            text = w.term
            typeface = glyphTypeface
            textSize = 22f
            setTextColor(textColor())
            textDirection = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        })
        c.addView(label(w.farsi.ifBlank { w.english }, 14f, bold = true), lp(2))
        c.addView(label(LanguageCatalog.displayName(w.language) + if (w.script.isNotBlank()) "  ·  ${w.script}" else "", 11.5f, secondary = true), lp(2))
        val m = missing(w)
        if (m.isNotEmpty()) c.addView(label(m.joinToString("   "), 11.5f), lp(4))
        c.addView(button(AppLang.t("ویرایش این واژه", "Edit this word"), filled = false) { editOne(rw) }, lp(6))
        return c
    }

    // ───────────────────────── ویرایش تک‌واژه ─────────────────────────

    private fun editOne(rw: RemoteWord) {
        WordEditDialog.show(this, rw.word, AppLang.t("ویرایش واژه", "Edit word"), null) { edited, _ ->
            lifecycleScope.launch {
                runSafely {
                    val changed = Corrections.diff(rw.word, edited).map { it.first }
                    if (changed.isEmpty()) throw IllegalStateException(AppLang.t("تغییری نداده‌اید.", "You haven't changed anything."))
                    Corrections.writeHistory(rw.docId, rw.word, "admin-edit", AppLang.t("ویرایش ادمین", "Admin edit"), changed)
                    DictionaryRemote.updateWord(rw.docId, edited)
                }.onSuccess { toast(AppLang.t("ذخیره شد؛ نسخهٔ قبلی در تاریخچه ماند.", "Saved; the previous version stays in history.")); reloadNow() }
                    .onFailure { toast(it.message ?: friendlyError(it)) }
            }
        }
    }

    // ───────────────────────── ویرایش گروهی ─────────────────────────

    private fun applyBulk(ids: List<String>, note: String, fields: Map<String, Any>) {
        val msg = label(AppLang.t("در حال آماده‌سازی…", "Preparing…"), 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setTitle(AppLang.t("ویرایش گروهی", "Bulk edit")).setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            runSafely {
                val byId = all.associateBy { it.docId }
                for ((n, id) in ids.withIndex()) {
                    msg.text = AppLang.t("ثبت نسخهٔ قبلی (${n + 1} از ${ids.size})…", "Recording the previous version (${n + 1} of ${ids.size})…")
                    byId[id]?.let { Corrections.writeHistory(id, it.word, "bulk", note) }
                }
                msg.text = AppLang.t("در حال اعمال تغییر…", "Applying the change…")
                DictionaryRemote.bulkUpdate(ids, fields)
            }.onSuccess {
                dlg.dismiss()
                toast(AppLang.t("روی ${ids.size} واژه اعمال شد.", "Applied to ${ids.size} words."))
                reloadNow()
            }.onFailure {
                dlg.dismiss()
                toast(it.message ?: friendlyError(it))
            }
        }
    }

    private fun confirmBulk(ids: List<String>, what: String, run: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("اعمال روی ${ids.size} واژه", "Apply to ${ids.size} words"))
            .setMessage(AppLang.t("$what\n\nنسخهٔ قبلی هر واژه در تاریخچه می‌ماند و قابل بازگردانی است.", "$what\n\nThe previous version of each word stays in history and can be restored."))
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ -> run() }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun editBox(hint: String, number: Boolean = false): EditText = EditText(this).apply {
        this.hint = hint
        if (number) inputType = InputType.TYPE_CLASS_NUMBER
    }

    private fun askSource(ids: List<String>) {
        val book = editBox(AppLang.t("نام کتاب یا منبع", "Book or source name"))
        val page = editBox(AppLang.t("شمارهٔ صفحه (اختیاری)", "Page number (optional)"), number = true)
        var key = ""
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(book)
            addView(page)
            addView(button(AppLang.t("📚 انتخاب از کتابخانه", "📚 Choose from the library"), filled = false) {
                lifecycleScope.launch {
                    val choices = runSafely { LibraryBridge.choices(this@AdminQualityActivity) }.getOrDefault(emptyList())
                    if (choices.isEmpty()) { toast(AppLang.t("کتابخانه خالی است.", "The library is empty.")); return@launch }
                    AlertDialog.Builder(this@AdminQualityActivity)
                        .setTitle(AppLang.t("کتاب منبع", "Source book"))
                        .setItems(choices.map { (if (it.downloaded) "📗 " else "☁ ") + it.title }.toTypedArray()) { _, i ->
                            book.setText(choices[i].title)
                            key = choices[i].key
                        }
                        .showStyled()
                }
            })
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تعیین منبع برای ${ids.size} واژه", "Set the source for ${ids.size} words"))
            .setView(box)
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val name = book.text.toString().trim()
                if (name.isEmpty()) { toast(AppLang.t("نام کتاب را بنویسید.", "Write the book name.")); return@setPositiveButton }
                val pg = page.text.toString().trim().toIntOrNull()?.coerceIn(0, 100000) ?: 0
                confirmBulk(ids, AppLang.t("منبع «$name»", "Source “$name”") + if (pg > 0) AppLang.t("، صفحهٔ $pg", ", page $pg") else "") {
                    applyBulk(ids, AppLang.t("تعیین منبع: $name", "Set source: $name"), mapOf("sourceBook" to name, "sourceKey" to key, "sourcePage" to pg))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun askTag(ids: List<String>) {
        val tag = editBox(AppLang.t("برچسب (مثلاً هخامنشی)", "Tag (for example Achaemenid)"))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن برچسب به ${ids.size} واژه", "Add a tag to ${ids.size} words"))
            .setView(LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(tag, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val t = tag.text.toString().trim()
                if (t.isEmpty()) { toast(AppLang.t("برچسب را بنویسید.", "Write the tag.")); return@setPositiveButton }
                confirmBulk(ids, AppLang.t("برچسب «$t» اضافه می‌شود.", "The tag “$t” is added.")) {
                    applyBulk(
                        ids, AppLang.t("افزودن برچسب: $t", "Add tag: $t"),
                        mapOf(
                            "tags" to FieldValue.arrayUnion(t),
                            "searchTerms" to FieldValue.arrayUnion(TextNormalizer.normalize(t))
                        )
                    )
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun askScript(ids: List<String>) {
        val script = editBox(AppLang.t("نام دبیره (مثلاً پارسی باستان (میخی هخامنشی))", "Script name (for example Old Persian (Achaemenid cuneiform))"))
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("تعیین دبیره برای ${ids.size} واژه", "Set the script for ${ids.size} words"))
            .setView(LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(script, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton(AppLang.t("ادامه", "Continue")) { _, _ ->
                val s = script.text.toString().trim()
                if (s.isEmpty()) { toast(AppLang.t("نام دبیره را بنویسید.", "Write the script name.")); return@setPositiveButton }
                confirmBulk(ids, AppLang.t("دبیرهٔ این واژه‌ها «$s» می‌شود.", "The script of these words becomes “$s”.")) {
                    applyBulk(ids, AppLang.t("تعیین دبیره: $s", "Set script: $s"), mapOf("script" to s))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
