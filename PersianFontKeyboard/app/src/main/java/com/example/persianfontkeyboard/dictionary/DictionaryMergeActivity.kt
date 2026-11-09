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

    override fun screenTitle(): String = "ادغام و واژه‌های تکراری"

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
        mergeCard.addView(label("ادغام دو دیکشنری", 15f, bold = true))
        mergeCard.addView(
            label(
                "واژه‌های دیکشنری مبدأ به مقصد افزوده می‌شود. واژهٔ هم‌شکل با یک واژهٔ مقصد، با آن ادغام می‌شود " +
                    "(فیلدهای خالی پر می‌شوند و صدا و نگارش ایرانی حفظ می‌شود).",
                11.5f, secondary = true
            ),
            lp(4)
        )
        if (all.isEmpty() || editable.isEmpty()) {
            mergeCard.addView(label("برای ادغام دست‌کم یک دیکشنری شخصی لازم است.", 12f, center = true), lp(10))
        } else {
            val src: Spinner = spinner(all.map { "${it.dictionary.name} (${it.wordCount})" })
            val dst: Spinner = spinner(editable.map { "${it.dictionary.name} (${it.wordCount})" })
            val delSrc = CheckBox(this).apply {
                text = "پس از ادغام، دیکشنری مبدأ حذف شود"
                textSize = 12.5f
                setTextColor(textColor())
            }
            mergeCard.addView(label("مبدأ (واژه‌ها از این‌جا می‌آیند)", 11.5f, secondary = true), lp(10))
            mergeCard.addView(src, lp(3))
            mergeCard.addView(label("مقصد (باید شخصی یا واردشده باشد)", 11.5f, secondary = true), lp(8))
            mergeCard.addView(dst, lp(3))
            mergeCard.addView(delSrc, lp(6))
            mergeCard.addView(
                button("ادغام") {
                    val s = all[src.selectedItemPosition].dictionary
                    val d = editable[dst.selectedItemPosition].dictionary
                    when {
                        s.id == d.id -> toast("مبدأ و مقصد باید دو دیکشنری متفاوت باشند.")
                        else -> confirmMerge(s, d, delSrc.isChecked && s.canEdit())
                    }
                },
                lp(8)
            )
        }
        content.addView(mergeCard, lp())

        // ---------------------------------------------------------------- یافتن تکراری‌ها
        val dupCard = card()
        dupCard.addView(label("یافتن واژه‌های تکراری", 15f, bold = true))
        dupCard.addView(
            label("واژه‌های هم‌شکل را داخل یک دیکشنری یا بین همهٔ دیکشنری‌های شخصی پیدا می‌کند و برای هر مورد یک پیشنهاد می‌دهد.", 11.5f, secondary = true),
            lp(4)
        )
        if (editable.isEmpty()) {
            dupCard.addView(label("دیکشنری شخصی‌ای نیست.", 12f, center = true), lp(10))
        } else {
            val scope: Spinner = spinner(listOf("همهٔ دیکشنری‌های شخصی (بین‌دیکشنری‌ها)") + editable.map { it.dictionary.name })
            dupCard.addView(scope, lp(10))
            dupCard.addView(
                button("بررسی تکراری‌ها") {
                    val p = scope.selectedItemPosition
                    val ids = if (p == 0) editable.map { it.dictionary.id } else listOf(editable[p - 1].dictionary.id)
                    scanTitle = if (p == 0) "همهٔ دیکشنری‌های شخصی" else editable[p - 1].dictionary.name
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
            .setTitle("ادغام «${s.name}» در «${d.name}»؟")
            .setMessage(
                "واژه‌های جدید به «${d.name}» اضافه و واژه‌های هم‌شکل ادغام می‌شوند." +
                    if (deleteSource) "\n\nدیکشنری «${s.name}» پس از ادغام حذف می‌شود." else ""
            )
            .setPositiveButton("ادغام") { _, _ ->
                lifecycleScope.launch {
                    runSafely { repo.mergeDictionaries(s.id, d.id, deleteSource) }
                        .onSuccess {
                            toast("ادغام شد: ${it.added} واژهٔ جدید، ${it.merged} واژهٔ ادغام‌شده.")
                            reload()
                        }
                        .onFailure { toast(it.message ?: "ادغام ناموفق بود.") }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    // ------------------------------------------------------------------ تکراری‌ها

    private fun scan(ids: List<String>) {
        resultBox.removeAllViews()
        resultBox.addView(label("در حال بررسی…", 12f, secondary = true, center = true))
        lifecycleScope.launch {
            runSafely { repo.findDuplicateGroups(ids) }
                .onSuccess {
                    groups = it.toMutableList()
                    keepChoice.clear()
                    renderGroups()
                }
                .onFailure {
                    resultBox.removeAllViews()
                    resultBox.addView(label(it.message ?: "بررسی ناموفق بود.", 12f, center = true))
                }
        }
    }

    private fun renderGroups() {
        resultBox.removeAllViews()
        if (groups.isEmpty()) {
            resultBox.addView(label("واژهٔ تکراری‌ای در «$scanTitle» پیدا نشد. ✓", 13f, bold = true, center = true))
            return
        }
        val extra = groups.sumOf { it.words.size - 1 }
        resultBox.addView(label("${groups.size} گروه تکراری  ·  $extra واژهٔ اضافه  (در «$scanTitle»)", 13f, bold = true, center = true))
        resultBox.addView(
            button("اعمال پیشنهاد برای همهٔ گروه‌ها") { confirmApplyAll() },
            lp(8)
        )
        val names = all.associate { it.dictionary.id to it.dictionary.name }
        for (g in groups.take(60)) resultBox.addView(groupCard(g, names), lp(8))
        if (groups.size > 60) {
            resultBox.addView(
                label("۶۰ گروه اول نشان داده شد؛ «اعمال پیشنهاد برای همه» همهٔ گروه‌ها را شامل می‌شود.", 10.5f, secondary = true, center = true),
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

        c.addView(label("نسخه‌ها (برای انتخاب نسخهٔ ماندنی، لمس کنید):", 11f, secondary = true), lp(8))
        for (w in g.words) {
            val isKeep = w.id == keep.id
            val tags = ArrayList<String>()
            if (w.audioPath.isNotBlank() || w.audioUrl.startsWith("https://")) tags.add("🔊 صدا")
            if (w.iranianWriting.isNotBlank()) tags.add("دبیرهٔ ایرانی")
            if (w.examples.isNotEmpty()) tags.add("${w.examples.size} مثال")
            val line = (if (isKeep) "● می‌ماند  " else "○  ") +
                "«${names[w.dictionaryId] ?: "دیکشنری"}»" +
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
        val advice = if (g.identical) "پیشنهاد: حذف نسخه‌های اضافه (محتوای نسخه‌ها یکی است)"
        else "پیشنهاد: ادغام در نسخهٔ انتخاب‌شده (فیلدهای خالی، صدا و مثال‌های دیگر نسخه‌ها به آن اضافه می‌شود)"
        c.addView(label(advice, 11.5f, secondary = true), lp(6))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(
            button(if (g.identical) "حذف تکراری‌ها" else "ادغام") {
                applyGroups(listOf(g to g.identical.not()))
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        if (!g.identical) {
            row.addView(
                button("فقط حذف اضافی‌ها", filled = false) { applyGroups(listOf(g to false)) },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }
        row.addView(
            button("نگه‌داشتن همه", filled = false) {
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
            .setTitle("اعمال پیشنهاد برای ${groups.size} گروه؟")
            .setMessage(
                "برای هر گروه، بهترین نسخه می‌ماند (یا نسخه‌ای که خودتان انتخاب کرده‌اید). اگر محتوا یکسان است نسخه‌های اضافه حذف می‌شوند، " +
                    "وگرنه قبل از حذف، اطلاعات آن‌ها در نسخهٔ مانده ادغام می‌شود. این کار برگشت‌پذیر نیست."
            )
            .setPositiveButton("اعمال") { _, _ -> applyGroups(groups.map { it to !it.identical }) }
            .setNegativeButton("انصراف", null)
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
                "$removed واژهٔ تکراری حل شد." + if (failed > 0) " ($failed گروه ناموفق بود.)" else ""
            )
            renderGroups()
            all = repo.allDictionaries().filter { it.wordCount > 0 }
            editable = repo.allDictionaries().filter { it.dictionary.canEdit() }
        }
    }
}
