package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ArrayAdapter
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.InscriptionReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * «جستجو با عکس کتیبه»: عکس کتیبه یا متن باستانی را انتخاب کنید، نشانه‌ها شناسایی می‌شوند،
 * هر نشانه را می‌شود اصلاح یا حذف کرد، و واژه‌های نزدیک در فرهنگ‌ها پیشنهاد می‌شوند.
 * اگر واژه‌ای نبود، با یک لمس به‌عنوان واژهٔ تازه (با متن و آوانگاریِ پر شده) اضافه می‌شود.
 */
class InscriptionSearchActivity : BaseDictActivity() {

    override fun screenTitle(): String = "جستجو با عکس کتیبه"

    private lateinit var repo: DictionaryRepository
    private lateinit var tf: Typeface
    private lateinit var scriptBtn: android.widget.Button
    private lateinit var out: LinearLayout

    private var script = AncientScript.OLD_PERSIAN
    private var result: InscriptionReader.Result? = null
    private var sel = IntArray(0)
    private val removed = HashSet<Int>()
    private var words: List<WordEntity> = emptyList()

    private val pickImage =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) analyze(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = DictionaryRepository.get(this)
        tf = AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT
        val saved = getSharedPreferences("dictionary_prefs", MODE_PRIVATE).getString(PREF_SCRIPT, null)
        AncientScript.values().firstOrNull { it.name == saved }?.let { script = it }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(
            label(
                "دبیرهٔ کتیبه را انتخاب کنید و عکس را بدهید. بهترین نتیجه: عکس نزدیک، نور یکنواخت و فقط یک یا چند سطر نوشته.",
                12.5f, secondary = true
            ),
            lp(0)
        )
        scriptBtn = button("دبیره: ${script.title}", filled = false) { chooseScript() }
        content.addView(scriptBtn, lp(8))
        content.addView(button("🖼 انتخاب عکس کتیبه") { pickImage.launch("image/*") }, lp(6))
        out = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(out, lp(10))
    }

    private fun chooseScript() {
        val all = AncientScript.values()
        AlertDialog.Builder(this)
            .setTitle("دبیرهٔ کتیبه")
            .setItems(all.map { it.title }.toTypedArray()) { _, i ->
                script = all[i]
                scriptBtn.text = "دبیره: ${script.title}"
                getSharedPreferences("dictionary_prefs", MODE_PRIVATE).edit().putString(PREF_SCRIPT, script.name).apply()
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    // ───────────────────────── تحلیل عکس ─────────────────────────

    private fun analyze(uri: android.net.Uri) {
        out.removeAllViews()
        out.addView(label("در حال خواندن نشانه‌ها از عکس…", 13f, center = true, secondary = true), lp(16))
        val sc = script
        lifecycleScope.launch {
            val res = runSafely {
                withContext(Dispatchers.Default) { InscriptionReader.read(applicationContext, uri, tf, sc) }
            }.getOrNull()
            if (res == null) {
                out.removeAllViews()
                out.addView(label("عکس خوانده نشد؛ عکس دیگری را امتحان کنید.", 13f, center = true), lp(16))
                return@launch
            }
            words = runSafely { repo.wordsForScript(sc) }.getOrNull().orEmpty()
            result = res
            sel = IntArray(res.items.size)
            removed.clear()
            render()
        }
    }

    // ───────────────────────── گروه‌بندی و متن ─────────────────────────

    private fun chosenText(i: Int): String {
        val r = result ?: return ""
        return r.items[i].cands[sel[i]].entry.text
    }

    private fun isDivider(i: Int) = chosenText(i) == "\uD800\uDFD0"

    /** واژه‌ها به ترتیب خواندن (راست‌به‌چپ برای دبیره‌های RTL)؛ هر واژه فهرست شمارهٔ نشانه‌هاست. */
    private fun groups(): List<List<Int>> {
        val r = result ?: return emptyList()
        val visual = ArrayList<MutableList<Int>>()
        var cur: MutableList<Int>? = null
        var prevLine = -1
        for (i in r.items.indices) {
            if (i in removed) continue
            val item = r.items[i]
            if (isDivider(i)) { cur = null; prevLine = item.line; continue }
            if (cur == null || item.line != prevLine || item.gapBefore) {
                cur = ArrayList()
                visual.add(cur)
            }
            cur.add(i)
            prevLine = item.line
        }
        val byLine = LinkedHashMap<Int, MutableList<List<Int>>>()
        for (g in visual) byLine.getOrPut(r.items[g[0]].line) { ArrayList() }.add(g)
        val out = ArrayList<List<Int>>()
        for ((_, gs) in byLine) {
            val ordered = if (script.rtl) gs.reversed() else gs
            for (g in ordered) out.add(if (script.rtl) g.reversed() else g)
        }
        return out
    }

    private fun textOf(g: List<Int>) = g.joinToString("") { chosenText(it) }
    private fun latinOf(g: List<Int>): String {
        val r = result ?: return ""
        return g.joinToString("") { r.items[it].cands[sel[it]].entry.latin }
    }

    // ───────────────────────── نمایش ─────────────────────────

    private fun render() {
        val r = result ?: return
        out.removeAllViews()
        out.addView(ImageView(this).apply {
            setImageBitmap(r.preview)
            adjustViewBounds = true
            maxHeight = dp(180)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(-1, -2))

        if (r.items.isEmpty()) {
            out.addView(
                label("نشانه‌ای شناسایی نشد. عکس نزدیک‌تر و با نور یکنواخت‌تر بگیرید و فقط خود نوشته را در کادر بگذارید.", 13f, center = true),
                lp(14)
            )
            return
        }

        out.addView(label("نشانه‌های شناسایی‌شده (برای اصلاح یا حذف، هر نشانه را لمس کنید)", 11.5f, secondary = true), lp(10))
        val lines = r.items.indices.filter { it !in removed }.groupBy { r.items[it].line }
        for ((_, idxs) in lines) {
            val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = View.LAYOUT_DIRECTION_LTR
            }
            for (i in idxs) row.addView(chip(i), LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(3), 0, dp(3), 0) })
            hs.addView(row)
            out.addView(hs, lp(6))
        }

        val gs = groups()
        if (gs.isEmpty()) return
        val fullText = gs.joinToString("  ") { textOf(it) }
        val fullLatin = gs.joinToString("  ") { latinOf(it) }
        out.addView(label("متن خوانده‌شده", 11.5f, secondary = true), lp(14))
        out.addView(TextView(this).apply {
            text = fullText
            typeface = tf
            textSize = 28f
            textDirection = if (script.rtl) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
            setTextColor(color(com.example.persianfontkeyboard.R.attr.appText))
        }, lp(2))
        out.addView(label(fullLatin, 13f, secondary = true).apply { textDirection = View.TEXT_DIRECTION_LTR }, lp(2))
        out.addView(button("کپی متن", filled = false) {
            val cm = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("inscription", fullText))
            toast("کپی شد.")
        }, lp(4))

        for ((n, g) in gs.withIndex()) {
            val text = textOf(g)
            out.addView(label("واژهٔ ${n + 1}:  $text   ${latinOf(g)}", 13.5f, bold = true).apply {
                typeface = tf
            }, lp(14))
            val slots = g.map { i ->
                val cands = result!!.items[i].cands
                val order = listOf(sel[i]) + cands.indices.filter { it != sel[i] }
                order.take(4).map { cands[it].entry.text.codePointAt(0) }.toIntArray()
            }
            val hits = InscriptionSearch.rank(words, slots)
            if (hits.isEmpty()) {
                out.addView(label("در فرهنگ‌های شما چیزی شبیه این نیست.", 12f, secondary = true), lp(4))
                out.addView(button("➕ افزودن این واژه به فرهنگ", filled = false) {
                    startActivity(
                        Intent(this, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_TERM, text)
                            .putExtra(AddEditWordActivity.EXTRA_PHONETIC, latinOf(g))
                            .putExtra(AddEditWordActivity.EXTRA_SCRIPT_INDEX, AncientScript.values().indexOf(script))
                    )
                }, lp(4))
            } else {
                for (h in hits) {
                    val w = h.word
                    val t = "${w.term}   ${w.farsi}   (${h.percent}٪ شباهت)"
                    out.addView(button(t, filled = false) {
                        startActivity(Intent(this, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
                    }, lp(4))
                }
            }
        }
    }

    private fun chip(i: Int): LinearLayout {
        val r = result!!
        val item = r.items[i]
        val best = item.cands[sel[i]]
        val c = card()
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(ImageView(this).apply {
            setImageBitmap(item.crop)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }, LinearLayout.LayoutParams(dp(44), dp(44)))
        c.addView(TextView(this).apply {
            text = best.entry.display
            typeface = tf
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(color(com.example.persianfontkeyboard.R.attr.appText))
        }, LinearLayout.LayoutParams(-2, -2))
        c.addView(label("${best.entry.latin} · ${(best.score * 100).toInt()}٪", 9.5f, secondary = true, center = true), LinearLayout.LayoutParams(-2, -2))
        c.setOnClickListener { showAlternatives(i) }
        return c
    }

    private fun showAlternatives(i: Int) {
        val cands = result!!.items[i].cands
        val adapter = object : ArrayAdapter<InscriptionReader.Cand>(this, android.R.layout.simple_list_item_1, cands) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View {
                val c = getItem(position)!!
                val row = LinearLayout(parent.context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                }
                row.addView(TextView(parent.context).apply {
                    text = c.entry.display
                    typeface = tf
                    textSize = 28f
                    gravity = Gravity.CENTER
                }, LinearLayout.LayoutParams(dp(56), -2))
                row.addView(TextView(parent.context).apply {
                    text = "${c.entry.latin} / ${c.entry.persian}   (${(c.score * 100).toInt()}٪)" +
                        if (position == sel[i]) "  ✓" else ""
                    textSize = 14f
                    textDirection = View.TEXT_DIRECTION_RTL
                }, LinearLayout.LayoutParams(0, -2, 1f))
                return row
            }
        }
        AlertDialog.Builder(this)
            .setTitle("این نشانه کدام است؟")
            .setAdapter(adapter) { _, which -> sel[i] = which; render() }
            .setNeutralButton("حذف این نشانه") { _, _ -> removed.add(i); render() }
            .setNegativeButton("انصراف", null)
            .show()
    }

    companion object {
        private const val PREF_SCRIPT = "insc_script"
    }
}
