package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.FontManager
import com.example.persianfontkeyboard.FreeDesignActivity
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.TextNormalizer
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch

/** تبدیل متن به دبیرهٔ باستانی؛ اگر بخواهید واژه‌ها اول از فرهنگ واژگان برنامه برداشته می‌شوند. */
object AncientWrite {
    private val word = Regex("[\\p{L}\\p{M}\u200c]+")
    private val separators = Regex("[،,؛;/()\\[\\]\\n]+")

    class Result(val text: String, val found: List<Pair<String, String>>)

    private suspend fun convert(c: Context, text: String, script: AncientScript, dictionary: Boolean): Result {
        if (!dictionary) return Result(ScriptConverter.convert(text, script), emptyList())
        val repo = DictionaryRepository.get(c.applicationContext)
        val language = repo.languageIdFor(script)
        val cache = HashMap<String, String?>()
        val found = LinkedHashMap<String, String>()
        val out = StringBuilder()
        var last = 0
        for (m in word.findAll(text).toList()) {
            out.append(ScriptConverter.convert(text.substring(last, m.range.first), script))
            val w = TextNormalizer.normalize(m.value)
            if (w !in cache) {
                val entry = runCatching { repo.search(w, language, "", "", 30, 0) }.getOrDefault(emptyList())
                    // فقط وقتی معنی فارسی دقیقاً همین واژه باشد
                    .filter { e -> e.farsi.split(separators).any { TextNormalizer.normalize(it.trim()) == w } }
                    .sortedByDescending { it.script == script.title }.firstOrNull()
                cache[w] = entry?.let { e ->
                    val latin = e.phonetic.split(separators).firstOrNull().orEmpty().trim()
                    val native = e.script == script.title && e.term.any { it.code in 0x0590..0x05FF || it.isSurrogate() }
                    val written = when {
                        native -> e.term
                        latin.isNotEmpty() -> ScriptConverter.convert(latin, script)
                        else -> null
                    }
                    if (written != null) found[m.value] = latin.ifEmpty { e.term }
                    written
                }
            }
            out.append(cache[w] ?: ScriptConverter.convert(m.value, script))
            last = m.range.last + 1
        }
        out.append(ScriptConverter.convert(text.substring(last), script))
        return Result(out.toString(), found.toList())
    }

    private fun typeface(c: Context) = listOfNotNull(FontManager.getSelectedFontFile(c), "irani_dAbirI.ttf")
        .firstNotNullOfOrNull { FontManager.createTypefaceOrNull(c, it) }

    /** [actions]: دکمه‌های «نام ← کار با متن تبدیل‌شده» برای رساندن نتیجه به مقصد. */
    fun show(act: Activity, text: String, actions: List<Pair<String, (String) -> Unit>>) {
        if (text.isBlank()) { Toast.makeText(act, "متنی نیست", Toast.LENGTH_SHORT).show(); return }
        val source = text.take(2000)
        val scripts = AncientScript.values()
        AlertDialog.Builder(act).setTitle("کدام دبیره؟")
            .setItems(scripts.map { it.title }.toTypedArray()) { _, i ->
                AlertDialog.Builder(act).setTitle(scripts[i].title)
                    .setItems(arrayOf("با کمک فرهنگ واژگان (واژه‌به‌واژه)", "فقط نوشتن همین متن با این دبیره")) { _, mode ->
                        MainScope().launch {
                            val result = runCatching { convert(act, source, scripts[i], mode == 0) }.getOrNull()
                            if (act.isDestroyed) return@launch
                            if (result == null) Toast.makeText(act, "تبدیل نشد", Toast.LENGTH_SHORT).show()
                            else preview(act, scripts[i], result, mode == 0, actions)
                        }
                    }.show()
            }.show()
    }

    private fun preview(act: Activity, script: AncientScript, result: Result, dictionary: Boolean,
                        actions: List<Pair<String, (String) -> Unit>>) {
        val box = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
        box.addView(TextView(act).apply {
            this.text = result.text; textSize = 24f; setTextIsSelectable(true)
            typeface(act)?.let { typeface = it }
        })
        if (dictionary) box.addView(TextView(act).apply {
            textSize = 13f
            this.text = if (result.found.isEmpty()) "\nهیچ واژه‌ای در فرهنگ این زبان پیدا نشد؛ متن فارسی حرف‌نویسی شد."
                else "\nاز فرهنگ واژگان (بقیه حرف‌نویسی شده؛ دستور زبان رعایت نمی‌شود):\n" + result.found.joinToString("\n") { "${it.first} ← ${it.second}" }
        })
        val dialog = AlertDialog.Builder(act).setTitle(script.title).setView(ScrollView(act).apply { addView(box) })
            .setNegativeButton("بستن", null).create()
        fun button(label: String, run: () -> Unit) = box.addView(android.widget.Button(act).apply {
            this.text = label; setOnClickListener { dialog.dismiss(); run() }
        })
        actions.forEach { (label, run) -> button(label) { run(result.text) } }
        button("🎨 باز کردن در طراحی آزاد") {
            act.startActivity(Intent(act, FreeDesignActivity::class.java)
                .putExtra(FreeDesignActivity.EXTRA_TEXT, result.text).putExtra(FreeDesignActivity.EXTRA_SCRIPT, script.name))
        }
        button("📋 کپی") {
            (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("script", result.text))
            Toast.makeText(act, "کپی شد", Toast.LENGTH_SHORT).show()
        }
        dialog.show()
    }
}
