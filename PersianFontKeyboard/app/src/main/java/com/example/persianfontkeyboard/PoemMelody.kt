package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.*

/** «شعر به آهنگ»: ریتم از هجاهای تقریبی شعر، نت‌ها از دستگاه انتخاب‌شده، و نمای شعر به دبیرهٔ باستانی. */
object PoemMelody {
    /** هجاهای هر مصرع؛ true یعنی کشیده. تقریبی است، چون مصوت‌های کوتاه نوشته نمی‌شوند. */
    fun syllables(line: String): List<Boolean> = line.split(Regex("[\\s\u200c،؛,.!؟]+")).filter { it.isNotEmpty() }.flatMap { word ->
        val long = word.drop(1).count { it in "اوی" } + if (word.startsWith("آ")) 1 else 0
        val count = maxOf(1, long, (word.length + 1) / 3)
        List(count) { it >= count - long }
    }

    /** ملودی پله‌پله بالا و پایین می‌رود و هر مصرع روی نت پایه فرود می‌آید. */
    fun notes(poem: String, pitches: List<Float>, inst: Inst, step: Long): List<Note> {
        var frame = 0L
        val moves = intArrayOf(1, 1, -1, 2, -1, -1, 1, -2)
        return poem.lines().filter { it.isNotBlank() }.flatMap { line ->
            var degree = 0
            val parts = syllables(line)
            val out = parts.mapIndexed { i, long ->
                degree = if (i == parts.lastIndex) 0 else (degree + moves[i % moves.size]).coerceIn(0, 7)
                val len = if (long || i == parts.lastIndex) 4 else 2
                Note(frame, inst, pitches[degree], len = len).also { frame += len * step }
            }
            frame += 4 * step
            out
        }
    }

    fun dialog(act: Activity, compose: (String) -> List<Note>) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(40, 16, 40, 0) }
        val poem = EditText(act).apply { hint = "هر مصرع در یک سطر"; minLines = 4 }
        val scripts = AncientScript.values()
        val pick = Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, scripts.map { it.title })
        }
        box.addView(poem); box.addView(pick)
        AlertDialog.Builder(act).setTitle("شعر به آهنگ").setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("بساز") { _, _ ->
                val text = poem.text.toString().trim()
                if (text.isEmpty()) return@setPositiveButton
                val notes = compose(text)
                val shown = ScriptConverter.convert(text, scripts[pick.selectedItemPosition])
                AlertDialog.Builder(act).setTitle("نمای شعر").setMessage(shown)
                    .setPositiveButton("کپی") { _, _ ->
                        (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("poem", shown))
                    }.setNeutralButton("ساخت ویدیو") { _, _ ->
                        if (notes.isNotEmpty()) {
                            PoemVideoActivity.job = PoemVideoActivity.Job(text, notes, scripts[pick.selectedItemPosition])
                            act.startActivity(android.content.Intent(act, PoemVideoActivity::class.java))
                        }
                    }.setNegativeButton("بستن", null).showPersian()
            }.setNegativeButton("لغو", null).showPersian()
    }
}
