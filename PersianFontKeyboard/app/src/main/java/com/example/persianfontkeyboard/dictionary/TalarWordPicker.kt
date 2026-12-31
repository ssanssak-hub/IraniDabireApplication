package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.app.AlertDialog
import android.text.Editable
import android.text.TextWatcher
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** «واژه از فرهنگ» برای تالار آنلاین: واژه و معنی به‌صورت متن در کادر نوشتن قرار می‌گیرد. */
object TalarWordPicker {
    fun show(act: AppCompatActivity, onPick: (String) -> Unit) {
        val density = act.resources.displayMetrics.density
        val items = ArrayList<String>()
        val adapter = ArrayAdapter(act, android.R.layout.simple_list_item_1, items)
        val query = EditText(act).apply { hint = AppLang.t("جستجوی واژه…", "Search a word…") }
        val list = ListView(act).apply { this.adapter = adapter }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            val p = (16 * density).toInt()
            setPadding(p, p / 2, p, 0)
            addView(query, LinearLayout.LayoutParams(-1, -2))
            addView(list, LinearLayout.LayoutParams(-1, (300 * density).toInt()))
        }
        val dialog = AlertDialog.Builder(act)
            .setTitle(AppLang.t("واژه از فرهنگ", "Dictionary word"))
            .setView(box)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        list.setOnItemClickListener { _, _, i, _ ->
            items.getOrNull(i)?.let(onPick)
            dialog.dismiss()
        }
        var job: Job? = null
        query.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                job?.cancel()
                val q = s?.toString()?.trim().orEmpty()
                job = act.lifecycleScope.launch {
                    delay(250)
                    val found = if (q.isEmpty()) emptyList() else try {
                        DictionaryRepository.get(act).search(q, "", "", "", 20, 0)
                    } catch (_: Exception) {
                        emptyList()
                    }
                    items.clear()
                    for (w in found) {
                        val meaning = w.farsi.ifBlank { w.english }
                        items.add(if (meaning.isBlank()) "📚 " + w.term else "📚 " + w.term + " — " + meaning)
                    }
                    adapter.notifyDataSetChanged()
                }
            }
        })
        dialog.showPersian()
    }
}
