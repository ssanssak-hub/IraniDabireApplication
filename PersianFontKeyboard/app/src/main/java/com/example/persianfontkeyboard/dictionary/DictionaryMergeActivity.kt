package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * ادغام دو دیکشنری و پیدا کردن واژه‌های تکراری بین دیکشنری‌های شخصی، با پیشنهاد «حذف» (وقتی محتوای
 * نسخه‌ها یکی است) یا «ادغام» (وقتی هر نسخه چیزی دارد که دیگری ندارد: صدا، نگارش ایرانی، مثال…).
 */
class DictionaryMergeActivity : BaseDictActivity() {

    private lateinit var repo: DictionaryRepository
    private lateinit var content: LinearLayout
    private lateinit var resultBox: LinearLayout
    private var all: List<DictionaryWithCount> = emptyList()
    private var editable: List<DictionaryWithCount> = emptyList()
    private var fonts: Map<String, String> = emptyMap()
    private var groups: MutableList<DuplicateGroup> = ArrayList()
    private val keepChoice = HashMap<String, String>()
    private var scanTitle = ""

    override fun screenTitle(): String = AppLang.t("ادغام و واژه‌های تکراری", "Merge and duplicate words")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        lifecycleScope.launch { reload() }
    }

    private suspend fun reload() {
        repo.ensureSeeded()
        repo.editableDictionaries()
        all = repo.allDictionaries().filter { it.wordCount > 0 }
        editable = repo.allDictionaries().filter { it.dictionary.canEdit() }
        fonts = repo.dictionaryFonts()
        build()
    }

    private fun build() {
        content.removeAllViews()

        // ---------------------------------------------------------------- ادغام دو دیکشنری
        val mergeCard = card()
        mergeCard.addView(label(AppLang.t("ادغام دو دیکشنری", "Merge two dictionaries"), 15f, bold = true))
        mergeCard.addView(
            label(
                AppLang.t("واژه‌های دیکشنری مبدأ به مقصد افزوده می‌شود. واژهٔ هم‌شکل با یک واژهٔ مقصد، با آن ادغام می‌شود ", "The words of the source dictionary are added to the target. A word identical to a target word is merged with it ") +
                    AppLang.t("(فیلدهای خالی پر می‌شوند و صدا و نگارش ایرانی حفظ می‌شود).", "(empty fields are filled, and the audio and Iranian-script writing are kept)."),
                11.5f, secondary = true
            ),
            lp(4)
        )
        if (all.isEmpty() || editable.isEmpty()) {
            mergeCard.addView(label(AppLang.t("برای ادغام دست‌کم یک دیکشنری شخصی لازم است.", "At least one personal dictionary is needed to merge."), 12f, center = true), lp(10))
        } else {
            val src: Spinner = spinner(all.map { "${it.dictionary.name} (${it.wordCount})" })
            val dst: Spinner = spinner(editable.map { "${it.dictionary.name} (${it.wordCount})" })
            val delSrc = CheckBox(this).apply {
                text = AppLang.t("پس از ادغام، دیکشنری مبدأ حذف شود", "Delete the source dictionary after merging")
                textSize = 12.5f
                setTextColor(textColor())
            }
            mergeCard.addView(label(AppLang.t("مبدأ (واژه‌ها از این‌جا می‌آیند)", "Source (the words come from here)"), 11.5f, secondary = true), lp(10))
            mergeCard.addView(src, lp(3))
            mergeCard.addView(label(AppLang.t("مقصد (باید شخصی یا واردشده باشد)", "Target (must be personal or imported)"), 11.5f, secondary = true), lp(8))
            mergeCard.addView(dst, lp(3))
            mergeCard.addView(delSrc, lp(6))
            mergeCard.addView(
                button(AppLang.t("ادغام", "Merge")) {
                    val s = all[src.selectedItemPosition].dictionary
                    val d = editable[dst.selectedItemPosition].dictionary
                    when {
                        s.id == d.id -> toast(AppLang.t("مبدأ و مقصد باید دو دیکشنری متفاوت باشند.", "The source and target must be two different dictionaries."))
                        else -> confirmMerge(s, d, delSrc.isChecked && s.canEdit())
                    }
                },
                lp(8)
            )
        }
        content.addView(mergeCard, lp())

        // ---------------------------------------------------------------- یافتن تکراری‌ها
        val dupCard = card()
        dupCard.addView(label(AppLang.t("یافتن واژه‌های تکراری", "Find duplicate words"), 15f, bold = true))
        dupCard.addView(
            label(AppLang.t("واژه‌های هم‌شکل را داخل یک دیکشنری یا بین همهٔ دیکشنری‌های شخصی پیدا می‌کند و برای هر مورد یک پیشنهاد می‌دهد.", "Finds identical words within one dictionary or across all personal dictionaries and gives a suggestion for each case."), 11.5f, secondary = true),
            lp(4)
        )
        if (editable.isEmpty()) {
            dupCard.addView(label(AppLang.t("دیکشنری شخصی‌ای نیست.", "There is no personal dictionary."), 12f, center = true), lp(10))
        } else {
            val scope: Spinner = spinner(listOf(AppLang.t("همهٔ دیکشنری‌های شخصی (بین‌دیکشنری‌ها)", "All personal dictionaries (across dictionaries)")) + editable.map { it.dictionary.name })
            dupCard.addView(scope, lp(10))
            dupCard.addView(
                button(AppLang.t("بررسی تکراری‌ها", "Check duplicates")) {
                    val p = scope.selectedItemPosition
                    val ids = if (p == 0) editable.map { it.dictionary.id } else listOf(editable[p - 1].dictionary.id)
                    scanTitle = if (p == 0) AppLang.t("همهٔ دیکشنری‌های شخصی", "All personal dictionaries") else editable[p - 1].dictionary.name
                    scan(ids)
                },
                lp(8)
            )
        }
        content.addView(dupCard, lp(10))

        resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(resultBox, lp(10))
    }

    // ------------------------------------------------------------------ ادغام

    private fun confirmMerge(s: DictionaryEntity, d: DictionaryEntity, deleteSource: Boolean) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ادغام «${s.name}» در «${d.name}»؟", "Merge “${s.name}” into “${d.name}”?"))
            .setMessage(
                AppLang.t("واژه‌های جدید به «${d.name}» اضافه و واژه‌های هم‌شکل ادغام می‌شوند.", "New words are added to “${d.name}” and identical words are merged.") +
                    if (deleteSource) AppLang.t("\n\nدیکشنری «${s.name}» پس از ادغام حذف می‌شود.", "\n\nThe dictionary “${s.name}” is deleted after merging.") else ""
            )
            .setPositiveButton(AppLang.t("ادغام", "Merge")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { repo.mergeDictionaries(s.id, d.id, deleteSource) }
                        .onSuccess {
                            toast(AppLang.t("ادغام شد: ${it.added} واژهٔ جدید، ${it.merged} واژهٔ ادغام‌شده.", "Merged: ${it.added} new words, ${it.merged} merged words."))
                            reload()
                        }
                        .onFailure { toast(it.message ?: AppLang.t("ادغام ناموفق بود.", "Merging failed.")) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ تکراری‌ها

    private fun scan(ids: List<String>) {
        resultBox.removeAllViews()
        resultBox.addView(label(AppLang.t("در حال بررسی…", "Checking…"), 12f, secondary = true, center = true))
        lifecycleScope.launch {
            runSafely { repo.findDuplicateGroups(ids) }
                .onSuccess {
                    groups = it.toMutableList()
                    keepChoice.clear()
                    renderGroups()
                }
                .onFailure {
                    resultBox.removeAllViews()
                    resultBox.addView(label(it.message ?: AppLang.t("بررسی ناموفق بود.", "The check failed."), 12f, center = true))
                }
        }
    }

    private fun renderGroups() {
        resultBox.removeAllViews()
        if (groups.isEmpty()) {
            resultBox.addView(label(AppLang.t("واژهٔ تکراری‌ای در «$scanTitle» پیدا نشد. ✓", "No duplicate word was found in “$scanTitle”. ✓"), 13f, bold = true, center = true))
            return
        }
        val extra = groups.sumOf { it.words.size - 1 }
        resultBox.addView(label(AppLang.t("${groups.size} گروه تکراری  ·  $extra واژهٔ اضافه  (در «$scanTitle»)", "${groups.size} duplicate groups  ·  $extra extra words  (in “$scanTitle”)"), 13f, bold = true, center = true))
        resultBox.addView(
            button(AppLang.t("اعمال پیشنهاد برای همهٔ گروه‌ها", "Apply the suggestion to all groups")) { confirmApplyAll() },
            lp(8)
        )
        val names = all.associate { it.dictionary.id to it.dictionary.name }
        for (g in groups.take(60)) resultBox.addView(groupCard(g, names), lp(8))
        if (groups.size > 60) {
            resultBox.addView(
                label(AppLang.t("۶۰ گروه اول نشان داده شد؛ «اعمال پیشنهاد برای همه» همهٔ گروه‌ها را شامل می‌شود.", "The first 60 groups are shown; “Apply the suggestion to all” covers all groups."), 10.5f, secondary = true, center = true),
                lp(8)
            )
        }
    }

    private fun keepOf(g: DuplicateGroup): WordEntity =
        g.words.firstOrNull { it.id == keepChoice[g.key] } ?: g.best

    private fun groupCard(g: DuplicateGroup, names: Map<String, String>): View {
        val c = card()
        val keep = keepOf(g)
        val head = g.best
        c.addView(
            TextView(this).apply {
                text = head.term
                typeface = FontResolver.forWord(this@DictionaryMergeActivity, head, fonts[head.dictionaryId], glyphTypeface)
                textSize = 24f
                setTextColor(textColor())
                gravity = Gravity.CENTER
                textDirection = if (WordFormat.isRtl(head)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            }
        )
        val sub = listOf(head.phonetic, head.farsi).filter { it.isNotBlank() }.joinToString("  ·  ")
        if (sub.isNotBlank()) c.addView(label(sub, 12f, secondary = true, center = true), lp(2))

        c.addView(label(AppLang.t("نسخه‌ها (برای انتخاب نسخهٔ ماندنی، لمس کنید):", "Versions (tap to choose which version stays):"), 11f, secondary = true), lp(8))
        for (w in g.words) {
            val isKeep = w.id == keep.id
            val tags = ArrayList<String>()
            if (w.audioPath.isNotBlank() || w.audioUrl.startsWith("https://")) tags.add(AppLang.t("🔊 صدا", "🔊 Audio"))
            if (w.iranianWriting.isNotBlank()) tags.add(AppLang.t("دبیرهٔ ایرانی", "Iranian script"))
            if (w.examples.isNotEmpty()) tags.add(AppLang.t("${w.examples.size} مثال", "${w.examples.size} examples"))
            val line = (if (isKeep) AppLang.t("● می‌ماند  ", "● stays  ") else "○  ") +
                "«${names[w.dictionaryId] ?: AppLang.t("دیکشنری", "Dictionary")}»" +
                (if (w.farsi.isNotBlank()) "  —  ${w.farsi}" else "") +
                (if (tags.isNotEmpty()) "   [${tags.joinToString("، ")}]" else "")
            c.addView(
                label(line, 12f, bold = isKeep).apply {
                    setPadding(dp(6), dp(6), dp(6), dp(6))
                    setOnClickListener {
                        keepChoice[g.key] = w.id
                        renderGroups()
                    }
                },
                lp(2)
            )
        }
        val advice = if (g.identical) AppLang.t("پیشنهاد: حذف نسخه‌های اضافه (محتوای نسخه‌ها یکی است)", "Suggestion: delete the extra versions (the versions' content is the same)")
        else AppLang.t("پیشنهاد: ادغام در نسخهٔ انتخاب‌شده (فیلدهای خالی، صدا و مثال‌های دیگر نسخه‌ها به آن اضافه می‌شود)", "Suggestion: merge into the selected version (empty fields, audio and other examples of the other versions are added to it)")
        c.addView(label(advice, 11.5f, secondary = true), lp(6))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(
            button(if (g.identical) AppLang.t("حذف تکراری‌ها", "Delete duplicates") else AppLang.t("ادغام", "Merge")) {
                applyGroups(listOf(g to g.identical.not()))
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        if (!g.identical) {
            row.addView(
                button(AppLang.t("فقط حذف اضافی‌ها", "Only delete the extras"), filled = false) { applyGroups(listOf(g to false)) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }
        row.addView(
            button(AppLang.t("نگه‌داشتن همه", "Keep all"), filled = false) {
                groups.remove(g)
                renderGroups()
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        c.addView(row, lp(6))
        return c
    }

    private fun confirmApplyAll() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("اعمال پیشنهاد برای ${groups.size} گروه؟", "Apply the suggestion to ${groups.size} groups?"))
            .setMessage(
                AppLang.t("برای هر گروه، بهترین نسخه می‌ماند (یا نسخه‌ای که خودتان انتخاب کرده‌اید). اگر محتوا یکسان است نسخه‌های اضافه حذف می‌شوند، ", "For each group the best version stays (or the one you selected). If the content is the same, the extra versions are deleted, ") +
                    AppLang.t("وگرنه قبل از حذف، اطلاعات آن‌ها در نسخهٔ مانده ادغام می‌شود. این کار برگشت‌پذیر نیست.", "otherwise their information is merged into the remaining version before deletion. This can't be undone.")
            )
            .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ -> applyGroups(groups.map { it to !it.identical }) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** هر جفت: (گروه، آیا فیلدها ادغام شوند؟). */
    private fun applyGroups(items: List<Pair<DuplicateGroup, Boolean>>) {
        lifecycleScope.launch {
            var removed = 0
            var failed = 0
            for ((g, merge) in items) {
                runSafely { repo.resolveDuplicates(g, keepOf(g).id, merge) }
                    .onSuccess { removed += it; groups.remove(g) }
                    .onFailure { failed++ }
            }
            toast(
                AppLang.t("$removed واژهٔ تکراری حل شد.", "$removed duplicate words resolved.") + if (failed > 0) AppLang.t(" ($failed گروه ناموفق بود.)", " ($failed groups failed.)") else ""
            )
            renderGroups()
            all = repo.allDictionaries().filter { it.wordCount > 0 }
            editable = repo.allDictionaries().filter { it.dictionary.canEdit() }
        }
    }
}
