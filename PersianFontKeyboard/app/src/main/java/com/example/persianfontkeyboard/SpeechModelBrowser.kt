package com.example.persianfontkeyboard

import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * مرورگر همهٔ نسخه‌های مدل‌ها (جدیدترین و قدیمی) با جست‌وجو و فیلتر.
 * انتخاب یک مدل فقط آن را به صفحهٔ صاحب‌فرمان برمی‌گرداند؛ دانلود و نصب همان مسیر معمولیِ اپ است.
 */
object SpeechModelBrowser {

    fun show(
        act: AppCompatActivity,
        engine: SpeechModels.Engine,
        currentId: String?,
        onPick: (SpeechModels.Model) -> Unit
    ) {
        fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

        var onlyInstalled = false
        var onlyFit = false
        var onlyLatest = false
        var query = ""
        var shown: List<SpeechModels.Model> = emptyList()

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
        }
        val info = TextView(act).apply { textSize = 11.5f }
        val search = EditText(act).apply {
            hint = AppLang.t("جست‌وجو (مثلاً fa، de، large، small)…", "Search (e.g. fa, de, large, small)…")
            setSingleLine()
        }
        val cbInstalled = CheckBox(act).apply { text = AppLang.t("فقط نصب‌شده‌ها", "Installed only") }
        val cbFit = CheckBox(act).apply { text = AppLang.t("فقط سازگار با این دستگاه", "Compatible with this device only") }
        val cbLatest = CheckBox(act).apply { text = AppLang.t("فقط جدیدترین نسخه‌ها", "Latest versions only") }
        val list = ListView(act)
        val refresh = Button(act).apply { text = AppLang.t("⟳ به‌روزرسانی فهرست از اینترنت", "⟳ Refresh the list from the internet") }

        box.addView(info)
        box.addView(search)
        box.addView(cbInstalled)
        box.addView(cbFit)
        box.addView(cbLatest)
        box.addView(refresh)
        box.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(330)))

        fun label(m: SpeechModels.Model): String {
            val sb = StringBuilder()
            if (SpeechModels.isInstalled(act, m)) sb.append("✓ ")
            sb.append(m.title).append('\n').append(m.sizeMb).append(" MB")
            val l = SpeechModels.langOf(m)
            if (l.isNotBlank()) sb.append(" · ").append(l)
            if (SpeechCatalog.isLatest(m)) sb.append(" · ★ ").append(AppLang.t("جدیدترین", "latest"))
            if (m.obsolete) sb.append(" · ").append(AppLang.t("قدیمی", "old"))
            if (m.id == currentId) sb.append(" · ").append(AppLang.t("انتخاب فعلی", "current"))
            val fit = ModelFit.check(act, m)
            if (fit.level != ModelFit.Level.OK) sb.append("\n⚠ ").append(fit.reason)
            SpeechCatalog.newerVersion(m)?.let { sb.append("\n⬆ ").append(AppLang.t("نسخهٔ جدیدتر: ", "Newer version: ")).append(it.title) }
            return sb.toString()
        }

        fun rebuild() {
            val all = SpeechModels.forEngine(engine)
            val q = query.trim().lowercase()
            shown = all.filter { m ->
                (!onlyInstalled || SpeechModels.isInstalled(act, m)) &&
                    (!onlyFit || ModelFit.check(act, m).level != ModelFit.Level.BLOCKED) &&
                    (!onlyLatest || SpeechCatalog.isLatest(m)) &&
                    (q.isEmpty() || (m.title + " " + m.id + " " + SpeechModels.langOf(m) + " " + m.note).lowercase().contains(q))
            }.sortedWith(
                compareByDescending<SpeechModels.Model> { SpeechModels.isInstalled(act, it) }
                    .thenByDescending { it.builtIn }
                    .thenBy { if (SpeechModels.langOf(it) == "fa") 0 else if (SpeechModels.langOf(it) == "en") 1 else 2 }
                    .thenBy { it.title }
            )
            val updated = SpeechCatalog.lastUpdated(act)
            info.text = AppLang.t(
                "${shown.size} مدل از ${all.size}" + if (updated > 0) " · فهرست آنلاین ذخیره شده" else " · هنوز فهرست آنلاین دانلود نشده",
                "${shown.size} models of ${all.size}" + if (updated > 0) " · online list saved" else " · the online list hasn't been downloaded yet"
            )
            list.adapter = ArrayAdapter(act, android.R.layout.simple_list_item_1, shown.map { label(it) })
        }

        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                query = s?.toString().orEmpty()
                rebuild()
            }
        })
        cbInstalled.setOnCheckedChangeListener { _, v -> onlyInstalled = v; rebuild() }
        cbFit.setOnCheckedChangeListener { _, v -> onlyFit = v; rebuild() }
        cbLatest.setOnCheckedChangeListener { _, v -> onlyLatest = v; rebuild() }

        val dialog = AlertDialog.Builder(act)
            .setTitle(if (engine == SpeechModels.Engine.VOSK) AppLang.t("همهٔ نسخه‌های Vosk", "All Vosk versions") else AppLang.t("همهٔ نسخه‌های Whisper", "All Whisper versions"))
            .setView(box)
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()

        list.setOnItemClickListener { _, _, pos, _ ->
            shown.getOrNull(pos)?.let {
                dialog.dismiss()
                onPick(it)
            }
        }
        refresh.setOnClickListener {
            refresh.isEnabled = false
            SpeechCatalog.refresh(act, force = true) { ok ->
                refresh.isEnabled = true
                Toast.makeText(
                    act,
                    if (ok) AppLang.t("فهرست به‌روز شد ✓", "List updated ✓") else AppLang.t("اتصال به منبع ممکن نشد؛ فهرست ذخیره‌شده نمایش داده می‌شود", "Couldn't reach the source; showing the saved list"),
                    Toast.LENGTH_LONG
                ).show()
                rebuild()
            }
        }
        rebuild()
        // اگر فهرست آنلاین تازه نیست، همان لحظه به‌روز می‌شود
        SpeechCatalog.refresh(act) { rebuild() }
    }
}
