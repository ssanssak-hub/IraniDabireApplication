package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AncientScript
import com.example.persianfontkeyboard.LiveTranslator
import com.example.persianfontkeyboard.ScriptReverse
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.WordEntity

/** جدول واژه‌به‌واژهٔ یک متن باستانی: خود واژه، آوانگاری لاتین و فارسی، معنی فارسی و انگلیسی، و ردیف دیکشنری (اگر پیدا شد). */
object AncientWordTable {

    class Row(
        val word: String,
        val latin: String,
        val persian: String,
        val fa: String,
        val en: String,
        val entry: WordEntity?
    )

    class Table(val script: AncientScript, val rows: List<Row>)

    private val TRAIL = Regex("^(.*?)([.,;:!?،؛؟»)\\]]*)$")
    private val SEP = Regex("[,،;؛/|\\n]+")

    private fun first(s: String): String = s.split(SEP).map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()

    suspend fun build(ctx: Context, text: String): Table {
        val script = LiveTranslator.detect(text, AncientScript.OLD_PERSIAN).script
        val repo = DictionaryRepository.get(ctx.applicationContext)
        repo.ensureSeeded()
        val rows = ArrayList<Row>()
        for (raw in text.split(Regex("[\\s\\uD800\\uDFD0]+")).filter { it.isNotBlank() }) {
            val m = TRAIL.matchEntire(raw)
            val core = m?.groupValues?.get(1)?.ifEmpty { raw } ?: raw
            val rev = try { ScriptReverse.reverse(core, script) } catch (_: Exception) { null }
            val hit = repo.lookupToken(core, script)
            rows.add(
                Row(
                    core, rev?.latin.orEmpty(), rev?.persian.orEmpty(),
                    hit?.let { first(it.farsi) }.orEmpty(), hit?.let { first(it.english) }.orEmpty(), hit
                )
            )
        }
        return Table(script, rows)
    }
}
