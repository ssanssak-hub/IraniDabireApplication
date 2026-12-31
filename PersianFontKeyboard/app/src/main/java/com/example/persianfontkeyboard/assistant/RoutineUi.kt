package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.text.InputType
import android.widget.*
import androidx.appcompat.app.AlertDialog

/** فهرست و ویرایشگر دستورالعمل‌ها. */
object RoutineUi {
    /** نام کلاس (کامل نسبت به بسته) ← نام فارسی. */
    val PAGES: List<Pair<String, String>> =
        (listOf("MainActivity" to "صفحه اصلی") + SCREENS.map { it.cls to it.name } +
            DESTINATIONS.map { it.value to it.key }).distinctBy { it.first }

    fun show(act: Activity, commands: List<String>, labels: List<String>) {
        val all = RoutineStore.all(act)
        val top = listOf("⏺ ضبط دستورالعمل (انجام بده تا یاد بگیرم)", "➕ ساخت دستی", "💾 پشتیبان و اشتراک")
        val rows = all.map { r ->
            r.name + (if (r.aliases.isEmpty()) "" else "  (${r.aliases.joinToString("، ")})") +
                if (r.time < 0) "" else "  ⏰ ${Routines.formatTime(r.time)}"
        }
        AlertDialog.Builder(act).setTitle("دستورالعمل‌های من").setItems((top + rows).toTypedArray()) { _, i ->
            when (i) {
                0 -> RoutineRecorder.start(act)
                1 -> edit(act, null, commands, labels)
                2 -> RoutineTransferActivity.menu(act)
                else -> actions(act, all[i - top.size], commands, labels)
            }
        }.setNegativeButton("بستن", null).showPersian()
    }

    private fun actions(act: Activity, r: Routine, commands: List<String>, labels: List<String>) {
        AlertDialog.Builder(act).setTitle(r.name)
            .setItems(arrayOf("▶ اجرا", "🐞 آزمایش قدم‌به‌قدم", "✏ ویرایش", "💾 اشتراک", "🗑 حذف")) { _, what ->
                when (what) {
                    0 -> AssistantHost.runRoutine(act, r)
                    1 -> AssistantHost.runRoutine(act, r, stepByStep = true)
                    2 -> edit(act, r, commands, labels)
                    3 -> RoutineTransferActivity.menu(act, r.name)
                    else -> AlertDialog.Builder(act).setMessage("«${r.name}» حذف شود؟")
                        .setPositiveButton("بله") { _, _ -> RoutineStore.remove(act, r.name); show(act, commands, labels) }
                        .setNegativeButton("نه", null).showPersian()
                }
            }.showPersian()
    }

    fun edit(act: Activity, old: Routine?, commands: List<String>, labels: List<String>, draft: Routine? = old) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun field(hintText: String, value: String, lines: Int = 1) = EditText(act).apply {
            hint = hintText; setText(value)
            if (lines > 1) { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE; minLines = lines }
            box.addView(this)
        }
        val name = field("نام (مثلاً: رادیو یا سلام به {اسم})", draft?.name.orEmpty())
        val aliases = field("میانبرها، با ویرگول جدا کنید", draft?.aliases?.joinToString("، ").orEmpty())
        box.addView(TextView(act).apply { text = "کدام صفحه؟" })
        val page = Spinner(act).apply {
            adapter = ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, listOf("همان صفحه‌ای که هستم") + PAGES.map { it.second })
            setSelection(PAGES.indexOfFirst { it.first == draft?.page } + 1)
        }
        box.addView(page)
        val steps = field("هر خط یک قدم", draft?.steps?.joinToString("\n").orEmpty(), 4)
        fun add(step: String) {
            val before = steps.text.toString().trimEnd()
            steps.setText(if (before.isEmpty()) step else "$before\n$step")
        }
        fun pick(title: String, items: List<String>, use: (String) -> Unit) =
            AlertDialog.Builder(act).setTitle(title).setItems(items.toTypedArray()) { _, i -> use(items[i]) }.showPersian()
        fun ask(title: String, use: (String) -> Unit) {
            val input = EditText(act)
            AlertDialog.Builder(act).setTitle(title).setView(input).setPositiveButton("افزودن") { _, _ ->
                input.text.toString().trim().takeIf { it.isNotEmpty() }?.let(use)
            }.showPersian()
        }
        box.addView(Button(act).apply {
            text = "➕ افزودن قدم"
            setOnClickListener {
                pick("نوع قدم", listOf("رفتن به صفحه", "زدن دکمه", "دستور آماده", "نوشتن متن", "گفتن متن", "صبر")) { kind ->
                    when (kind) {
                        "رفتن به صفحه" -> pick(kind, PAGES.map { it.second }) { add("برو به $it") }
                        "زدن دکمه" -> pick(kind, labels + "نام دیگر…") { if (it == "نام دیگر…") ask("نام دکمه") { n -> add("$n را بزن") } else add("$it را بزن") }
                        "دستور آماده" -> pick(kind, commands) { add(it) }
                        "نوشتن متن" -> ask(kind) { add("بنویس $it") }
                        "گفتن متن" -> ask(kind) { add("بگو $it") }
                        else -> ask("چند ثانیه؟") { add("صبر کن $it ثانیه") }
                    }
                }
            }
        })
        val onOpen = CheckBox(act).apply { text = "هنگام ورود به همان صفحه خودکار اجرا شود"; isChecked = draft?.onOpen == true }
        box.addView(onOpen)
        val time = field("اجرای روزانه، مثلاً 21:30 (اختیاری)", draft?.time?.takeIf { it >= 0 }?.let(Routines::formatTime).orEmpty())
        val d = AlertDialog.Builder(act).setTitle(if (old == null) "دستورالعمل جدید" else "ویرایش")
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("ذخیره", null).setNegativeButton("لغو", null).showPersian()
        d.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val n = name.text.toString().trim()
            val list = steps.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
            val cls = PAGES.getOrNull(page.selectedItemPosition - 1)?.first.orEmpty()
            val at = time.text.toString().trim().let { if (it.isEmpty()) -1 else Routines.parseTime(it) }
            when {
                at == null -> Toast.makeText(act, "ساعت را به شکل 21:30 بنویسید", Toast.LENGTH_SHORT).show()
                n.isEmpty() || list.isEmpty() -> Toast.makeText(act, "نام و دست‌کم یک قدم لازم است", Toast.LENGTH_SHORT).show()
                onOpen.isChecked && cls.isEmpty() -> Toast.makeText(act, "برای اجرای خودکار صفحه را انتخاب کنید", Toast.LENGTH_SHORT).show()
                else -> {
                    val others = aliases.text.toString().split('،', ',').map { it.trim() }.filter { it.isNotEmpty() }
                    RoutineStore.put(act, Routine(n, others, cls, list, onOpen.isChecked, at), old?.name ?: n)
                    d.dismiss()
                    if (at >= 0 && android.os.Build.VERSION.SDK_INT >= 33)
                        androidx.core.app.ActivityCompat.requestPermissions(act, arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7432)
                    show(act, commands, labels)
                }
            }
        }
    }
}
