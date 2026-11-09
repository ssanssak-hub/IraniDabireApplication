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

/**
 * «گزارش کیفیت و ویرایش گروهی» (ادمین) روی واژه‌های تأییدشدهٔ استخر مشترک:
 *  • واژه‌های بدون صدا، بدون منبع، بدون ریشه‌شناسی یا بدون آوانگاری را فهرست می‌کند؛
 *  • ویرایش تک‌واژه؛
 *  • ویرایش گروهی روی واژه‌های انتخاب‌شده: تعیین منبع (کتاب/صفحه)، افزودن برچسب، تعیین دبیره.
 * پیش از هر تغییر، نسخهٔ قبلی هر واژه در تاریخچه ثبت می‌شود (قابل بازگردانی).
 */
class AdminQualityActivity : AdminListActivity() {

    override fun screenTitle(): String = "گزارش کیفیت و ویرایش گروهی"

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
        if (w.audioUrl.isBlank()) add("🔇 بی‌صدا")
        if (w.sourceBook.isBlank()) add("📖 بی‌منبع")
        if (w.etymology.isBlank()) add("🌿 بی‌ریشه‌شناسی")
        if (w.phonetic.isBlank()) add("🔤 بی‌آوانگاری")
    }

    private fun render() {
        list.removeAllViews()
        val total = all.size
        val noAudio = all.count { it.word.audioUrl.isBlank() }
        val noSource = all.count { it.word.sourceBook.isBlank() }
        val noEtym = all.count { it.word.etymology.isBlank() }
        val noPhon = all.count { it.word.phonetic.isBlank() }

        val summary = card()
        summary.addView(label("خلاصهٔ ${total} واژهٔ تأییدشده (حداکثر ۵۰۰ واژهٔ اخیر)", 13.5f, bold = true))
        summary.addView(label("بی‌صدا: $noAudio  ·  بی‌منبع: $noSource  ·  بی‌ریشه‌شناسی: $noEtym  ·  بی‌آوانگاری: $noPhon", 12f, secondary = true), lp(4))
        list.addView(summary, lp(0))

        val filters = card()
        filters.addView(label("نمایش واژه‌هایی که یکی از موارد زیر را ندارند:", 12f, secondary = true))
        fun check(text: String, on: Boolean, set: (Boolean) -> Unit): CheckBox = CheckBox(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(textColor())
            isChecked = on
            setOnCheckedChangeListener { _, v -> set(v); render() }
        }
        filters.addView(check("بدون صدا", needAudio) { needAudio = it })
        filters.addView(check("بدون منبع", needSource) { needSource = it })
        filters.addView(check("بدون ریشه‌شناسی", needEtym) { needEtym = it })
        filters.addView(check("بدون آوانگاری", needPhonetic) { needPhonetic = it })
        filters.addView(button(if (langFilter.isBlank()) "زبان: همه" else "زبان: ${LanguageCatalog.displayName(langFilter)}", filled = false) { pickLanguage() }, lp(4))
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
        status.text = "${filtered.size} واژه با این شرط" + if (filtered.size > shown.size) " (۱۵۰ مورد نشان داده می‌شود)" else ""
        if (shown.isEmpty()) return

        list.addView(
            bulkBar(
                shown.map { it.docId },
                listOf(
                    BulkAction("تعیین منبع (کتاب و صفحه)") { askSource(it) },
                    BulkAction("افزودن برچسب") { askTag(it) },
                    BulkAction("تعیین دبیره") { askScript(it) }
                )
            ),
            lp(8)
        )
        for (rw in shown) list.addView(wordCard(rw), lp(8))
    }

    private fun pickLanguage() {
        val langs = LanguageCatalog.all
        AlertDialog.Builder(this)
            .setTitle("زبان")
            .setItems((listOf("همه") + langs.map { it.fa }).toTypedArray()) { _, i ->
                langFilter = if (i == 0) "" else langs[i - 1].id
                render()
            }
            .setNegativeButton("انصراف", null)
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
        c.addView(button("ویرایش این واژه", filled = false) { editOne(rw) }, lp(6))
        return c
    }

    // ───────────────────────── ویرایش تک‌واژه ─────────────────────────

    private fun editOne(rw: RemoteWord) {
        WordEditDialog.show(this, rw.word, "ویرایش واژه", null) { edited, _ ->
            lifecycleScope.launch {
                runSafely {
                    val changed = Corrections.diff(rw.word, edited).map { it.first }
                    if (changed.isEmpty()) throw IllegalStateException("تغییری نداده‌اید.")
                    Corrections.writeHistory(rw.docId, rw.word, "admin-edit", "ویرایش ادمین", changed)
                    DictionaryRemote.updateWord(rw.docId, edited)
                }.onSuccess { toast("ذخیره شد؛ نسخهٔ قبلی در تاریخچه ماند."); reloadNow() }
                    .onFailure { toast(it.message ?: friendlyError(it)) }
            }
        }
    }

    // ───────────────────────── ویرایش گروهی ─────────────────────────

    private fun applyBulk(ids: List<String>, note: String, fields: Map<String, Any>) {
        val msg = label("در حال آماده‌سازی…", 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setTitle("ویرایش گروهی").setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            runSafely {
                val byId = all.associateBy { it.docId }
                for ((n, id) in ids.withIndex()) {
                    msg.text = "ثبت نسخهٔ قبلی (${n + 1} از ${ids.size})…"
                    byId[id]?.let { Corrections.writeHistory(id, it.word, "bulk", note) }
                }
                msg.text = "در حال اعمال تغییر…"
                DictionaryRemote.bulkUpdate(ids, fields)
            }.onSuccess {
                dlg.dismiss()
                toast("روی ${ids.size} واژه اعمال شد.")
                reloadNow()
            }.onFailure {
                dlg.dismiss()
                toast(it.message ?: friendlyError(it))
            }
        }
    }

    private fun confirmBulk(ids: List<String>, what: String, run: () -> Unit) {
        AlertDialog.Builder(this)
            .setTitle("اعمال روی ${ids.size} واژه")
            .setMessage("$what\n\nنسخهٔ قبلی هر واژه در تاریخچه می‌ماند و قابل بازگردانی است.")
            .setPositiveButton("اعمال") { _, _ -> run() }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun editBox(hint: String, number: Boolean = false): EditText = EditText(this).apply {
        this.hint = hint
        if (number) inputType = InputType.TYPE_CLASS_NUMBER
    }

    private fun askSource(ids: List<String>) {
        val book = editBox("نام کتاب یا منبع")
        val page = editBox("شمارهٔ صفحه (اختیاری)", number = true)
        var key = ""
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(book)
            addView(page)
            addView(button("📚 انتخاب از کتابخانه", filled = false) {
                lifecycleScope.launch {
                    val choices = runSafely { LibraryBridge.choices(this@AdminQualityActivity) }.getOrDefault(emptyList())
                    if (choices.isEmpty()) { toast("کتابخانه خالی است."); return@launch }
                    AlertDialog.Builder(this@AdminQualityActivity)
                        .setTitle("کتاب منبع")
                        .setItems(choices.map { (if (it.downloaded) "📗 " else "☁ ") + it.title }.toTypedArray()) { _, i ->
                            book.setText(choices[i].title)
                            key = choices[i].key
                        }
                        .showStyled()
                }
            })
        }
        AlertDialog.Builder(this)
            .setTitle("تعیین منبع برای ${ids.size} واژه")
            .setView(box)
            .setPositiveButton("ادامه") { _, _ ->
                val name = book.text.toString().trim()
                if (name.isEmpty()) { toast("نام کتاب را بنویسید."); return@setPositiveButton }
                val pg = page.text.toString().trim().toIntOrNull()?.coerceIn(0, 100000) ?: 0
                confirmBulk(ids, "منبع «$name»" + if (pg > 0) "، صفحهٔ $pg" else "") {
                    applyBulk(ids, "تعیین منبع: $name", mapOf("sourceBook" to name, "sourceKey" to key, "sourcePage" to pg))
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun askTag(ids: List<String>) {
        val tag = editBox("برچسب (مثلاً هخامنشی)")
        AlertDialog.Builder(this)
            .setTitle("افزودن برچسب به ${ids.size} واژه")
            .setView(LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(tag, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton("ادامه") { _, _ ->
                val t = tag.text.toString().trim()
                if (t.isEmpty()) { toast("برچسب را بنویسید."); return@setPositiveButton }
                confirmBulk(ids, "برچسب «$t» اضافه می‌شود.") {
                    applyBulk(
                        ids, "افزودن برچسب: $t",
                        mapOf(
                            "tags" to FieldValue.arrayUnion(t),
                            "searchTerms" to FieldValue.arrayUnion(TextNormalizer.normalize(t))
                        )
                    )
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun askScript(ids: List<String>) {
        val script = editBox("نام دبیره (مثلاً پارسی باستان (میخی هخامنشی))")
        AlertDialog.Builder(this)
            .setTitle("تعیین دبیره برای ${ids.size} واژه")
            .setView(LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(script, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton("ادامه") { _, _ ->
                val s = script.text.toString().trim()
                if (s.isEmpty()) { toast("نام دبیره را بنویسید."); return@setPositiveButton }
                confirmBulk(ids, "دبیرهٔ این واژه‌ها «$s» می‌شود.") {
                    applyBulk(ids, "تعیین دبیره: $s", mapOf("script" to s))
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
