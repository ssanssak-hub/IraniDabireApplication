package com.example.persianfontkeyboard.assistant

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.EditText
import android.widget.PopupMenu
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.example.persianfontkeyboard.security.AppLock
import java.util.concurrent.atomic.AtomicBoolean

/** دکمهٔ ✨ صفحهٔ اصلی: اجرای مدل همان‌جا، و رساندن پاسخ‌ها به ویرایشگر. */
object KeyboardAi {
    val ORDERS = listOf(
        "غلط‌گیری" to "غلط‌های املایی و نگارشی این متن را درست کن.",
        "رسمی کن" to "این متن را رسمی کن.",
        "دوستانه کن" to "این متن را دوستانه کن.",
        "ترجمه" to "اگر این متن فارسی است به انگلیسی و اگر نه به فارسی ترجمه کن.",
        "خلاصه کن" to "این متن را خلاصه کن.",
        "ادامه بده" to "این متن را همراه با ادامه‌اش بنویس.",
    )

    const val AT_CURSOR = 0
    const val AT_END = 1
    const val REPLACE_ALL = 2

    /** متنی که گفت‌وگو برای ویرایشگر اصلی فرستاده و هنوز درج نشده. */
    private var pending: Pair<Int, String>? = null

    fun send(from: Activity, mode: Int, text: String) {
        pending = mode to text
        from.startActivity(Intent().setClassName(from, "com.example.persianfontkeyboard.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    /** صفحهٔ اصلی در onResume صدا می‌زند. */
    fun consume(act: Activity, edit: EditText) {
        val (mode, text) = pending ?: return
        if (AppLock.isLocked(act)) return
        pending = null
        val length = edit.text.length
        val cursor = edit.selectionEnd.coerceIn(0, length)
        when (mode) {
            REPLACE_ALL -> {
                val old = edit.text.toString()
                edit.text.replace(0, length, text)
                AlertDialog.Builder(act).setMessage("متن ویرایشگر جایگزین شد.")
                    .setPositiveButton("خوب", null)
                    .setNegativeButton("↩ بازگرداندن متن قبلی") { _, _ -> edit.text.replace(0, edit.text.length, old) }.show()
                return
            }
            AT_END -> edit.text.append(if (length == 0) text else "\n$text")
            else -> edit.text.insert(cursor, text)
        }
        Toast.makeText(act, "در ویرایشگر نوشته شد", Toast.LENGTH_SHORT).show()
    }

    /**
     * پاسخ را روی تکهٔ [from, to) می‌گذارد. اگر متن در این فاصله عوض شده باشد چیزی پاک نمی‌شود.
     * خروجی: تابع بازگرداندن.
     */
    fun apply(edit: EditText, from: Int, to: Int, old: String, answer: String, keep: Boolean): () -> Unit {
        val intact = from >= 0 && to <= edit.text.length && from <= to && edit.text.substring(from, to) == old
        val start = if (!intact) edit.selectionEnd.coerceIn(0, edit.text.length) else if (keep) to else from
        val removed = if (intact && !keep) old else ""
        val added = if (intact && keep) "\n\n$answer" else answer
        edit.text.replace(start, start + removed.length, added)
        return {
            val end = start + added.length
            if (end <= edit.text.length && edit.text.substring(start, end) == added) edit.text.replace(start, end, removed)
        }
    }

    /** بازهٔ انتخاب‌شده، وگرنه کل متن. */
    private fun range(edit: EditText): Pair<Int, Int> {
        val a = minOf(edit.selectionStart, edit.selectionEnd).coerceAtLeast(0)
        val b = maxOf(edit.selectionStart, edit.selectionEnd).coerceAtLeast(0)
        return if (a == b) 0 to edit.text.length else a to b
    }

    fun menu(act: Activity, edit: EditText, anchor: View, openChat: (Int, Int, String, String) -> Unit) {
        val menu = PopupMenu(act, anchor)
        fun item(title: String, action: () -> Unit) = menu.menu.add(title).setOnMenuItemClickListener { action(); true }
        ORDERS.forEach { (label, order) -> item(label) { run(act, edit, order, openChat) } }
        StarStore.commands(act).forEach { (label, order) -> item("⭐ $label") { run(act, edit, order, openChat) } }
        item("🎭 سه نسخه (کوتاه، رسمی، صمیمی)") { versions(act, edit) }
        item("🏺 به خط باستانی") { ancient(act, edit) }
        item("✏️ دستور دلخواه…") {
            val box = EditText(act).apply { hint = "مثلاً: این متن را شعرگونه کن" }
            AlertDialog.Builder(act).setTitle("با متن چه کنم؟").setView(box)
                .setPositiveButton("ارسال") { _, _ -> box.text.toString().trim().takeIf { it.isNotEmpty() }?.let { run(act, edit, it, openChat) } }
                .setNegativeButton("لغو", null).show()
        }
        item("💬 پرسش از متن") { run(act, edit, "", openChat) }
        item("➕ دستورهای من") { commands(act) }
        item("🕘 تاریخچهٔ تغییرها") { history(act, edit) }
        item("⚙ تنظیمات ✨") { ChatSettings.star(act) }
        menu.show()
    }

    /** لمس کوتاه: دستور پیش‌فرض اگر تعیین شده، وگرنه فهرست. */
    fun tap(act: Activity, edit: EditText, anchor: View, openChat: (Int, Int, String, String) -> Unit) {
        val order = StarStore.all(act).getOrNull(ChatSettings.int(act, "starDefault", -1))
        if (order == null) menu(act, edit, anchor, openChat) else run(act, edit, order.second, openChat)
    }

    private fun commands(act: Activity) {
        val list = StarStore.commands(act)
        AlertDialog.Builder(act).setTitle("دستورهای من (برای ویرایش یا حذف لمس کنید)")
            .setItems(list.map { it.first }.toTypedArray()) { _, i -> editCommand(act, i) }
            .setPositiveButton("➕ دستور تازه") { _, _ -> editCommand(act, -1) }
            .setNegativeButton("بستن", null).show()
    }

    private fun editCommand(act: Activity, index: Int) {
        val list = StarStore.commands(act).toMutableList()
        val old = list.getOrNull(index)
        val box = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        val name = EditText(act).apply { hint = "نام، مثلاً: ایمیل اداری"; setText(old?.first.orEmpty()); box.addView(this) }
        val order = EditText(act).apply { hint = "دستور، مثلاً: این متن را به ایمیل اداری تبدیل کن"; setText(old?.second.orEmpty()); box.addView(this) }
        val dialog = AlertDialog.Builder(act).setTitle(if (old == null) "دستور تازه" else "ویرایش دستور").setView(box)
            .setPositiveButton("ذخیره") { _, _ ->
                val item = name.text.toString().trim().take(30) to order.text.toString().trim().take(500)
                if (item.first.isEmpty() || item.second.isEmpty()) return@setPositiveButton
                if (old == null) list.add(item) else list[index] = item
                StarStore.saveCommands(act, list)
            }
            .setNegativeButton("لغو", null)
        if (old != null) dialog.setNeutralButton("حذف") { _, _ ->
            list.removeAt(index)
            StarStore.saveCommands(act, list)
            // شمارهٔ دستورها جابه‌جا شده است
            ChatSettings.set(act, "starDefault", -1)
        }
        dialog.show()
    }

    private fun history(act: Activity, edit: EditText) {
        val list = StarStore.history(act)
        if (list.isEmpty()) { Toast.makeText(act, "هنوز تغییری ثبت نشده", Toast.LENGTH_SHORT).show(); return }
        val format = java.text.SimpleDateFormat("MM/dd HH:mm", java.util.Locale.US)
        AlertDialog.Builder(act).setTitle("تاریخچهٔ ✨")
            .setItems(list.map { "${format.format(java.util.Date(it.time))}  ${it.after.take(40).replace('\n', ' ')}" }.toTypedArray()) { _, i ->
                val change = list[i]
                AlertDialog.Builder(act).setTitle("تغییرها").setMessage(colored(change.before, change.after) ?: change.after)
                    .setPositiveButton("برگرداندن متن قبلی") { _, _ ->
                        val at = edit.text.indexOf(change.after)
                        if (at >= 0) edit.text.replace(at, at + change.after.length, change.before)
                        else edit.text.insert(edit.selectionEnd.coerceIn(0, edit.text.length), change.before)
                    }
                    .setNeutralButton("کپی متن قبلی") { _, _ -> copy(act, change.before) }
                    .setNegativeButton("بستن", null).show()
            }
            .setNeutralButton("پاک کردن همه") { _, _ -> StarStore.clear(act) }
            .setNegativeButton("بستن", null).show()
    }

    private fun copy(act: Activity, text: String) {
        (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ai", text))
        Toast.makeText(act, "کپی شد", Toast.LENGTH_SHORT).show()
    }

    /** حذف‌شده‌ها سرخ و خط‌خورده، افزوده‌ها سبز. */
    fun colored(old: String, new: String): CharSequence? {
        val parts = TextDiff.diff(old, new) ?: return null
        val out = android.text.SpannableStringBuilder()
        for (p in parts) {
            val from = out.length
            out.append(p.text)
            fun span(what: Any) = out.setSpan(what, from, out.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (p.kind == TextDiff.REMOVED) { span(android.text.style.BackgroundColorSpan(0x55E53935)); span(android.text.style.StrikethroughSpan()) }
            if (p.kind == TextDiff.ADDED) span(android.text.style.BackgroundColorSpan(0x5543A047))
        }
        return out
    }

    private fun applied(act: Activity, undo: () -> Unit) =
        AlertDialog.Builder(act).setMessage("در متن نوشته شد.").setPositiveButton("خوب", null)
            .setNegativeButton("↩ بازگرداندن") { _, _ -> undo() }.show()

    private fun ancient(act: Activity, edit: EditText) {
        val (from, to) = range(edit)
        val text = edit.text.substring(from, to)
        if (text.length > 2000) { Toast.makeText(act, "حداکثر ۲۰۰۰ نویسه انتخاب کنید", Toast.LENGTH_SHORT).show(); return }
        fun put(result: String, keep: Boolean) {
            val undo = apply(edit, from, to, text, result, keep)
            StarStore.record(act, text, result)
            applied(act, undo)
        }
        AncientWrite.show(act, text, listOf("جایگزین متن من" to { r: String -> put(r, false); Unit },
            "زیر متن اضافه کن" to { r: String -> put(r, true); Unit }))
    }

    private fun versions(act: Activity, edit: EditText) {
        val (from, to) = range(edit)
        val text = edit.text.substring(from, to)
        if (text.isBlank() || text.length > 4000) {
            Toast.makeText(act, "متنی بنویسید (حداکثر ۴۰۰۰ نویسه)", Toast.LENGTH_SHORT).show(); return
        }
        ChatSettings.requireName(act) {
            val app = act.applicationContext
            if (!AiOnline.ready(app)) {
                Toast.makeText(act, "اول یک مدل نصب کنید یا مدل آنلاین را تنظیم کنید", Toast.LENGTH_LONG).show()
                return@requireName
            }
            val cancel = AtomicBoolean(false)
            val box = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
            val status = TextView(act).also { box.addView(it) }
            val dialog = AlertDialog.Builder(act).setTitle("🎭 سه نسخه").setView(ScrollView(act).apply { addView(box) })
                .setNegativeButton("بستن", null).setOnDismissListener { cancel.set(true) }.create()
            dialog.show()
            val styles = listOf("کوتاه" to "کوتاه‌تر", "رسمی" to "رسمی", "صمیمی" to "صمیمی و دوستانه")
            AiRuntime.executor.execute {
                for ((label, style) in styles) {
                    if (cancel.get()) break
                    act.runOnUiThread { status.text = "در حال نوشتن نسخهٔ $label…" }
                    val result = runCatching {
                        Markdown.parse(ChatLogic.clean(AiOnline.ask(app, ChatLogic.SYSTEM + ChatSettings.system(app),
                            "این متن را $style بازنویسی کن. فقط متن نهایی را بده:\n$text", { cancel.get() }))).text.trim()
                    }
                    act.runOnUiThread {
                        if (cancel.get()) return@runOnUiThread
                        val answer = result.getOrDefault("")
                        box.addView(TextView(act).apply {
                            textSize = 16f; setPadding(0, 24, 0, 0); setTextIsSelectable(true)
                            this.text = "— $label —\n" + answer.ifEmpty { result.exceptionOrNull()?.message ?: "جوابی نیامد" }
                        })
                        if (answer.isEmpty()) return@runOnUiThread
                        fun button(name: String, run: () -> Unit) =
                            box.addView(android.widget.Button(act).apply { this.text = name; setOnClickListener { run() } })
                        fun put(keep: Boolean) {
                            val undo = apply(edit, from, to, text, answer, keep)
                            StarStore.record(app, text, answer)
                            dialog.dismiss()
                            applied(act, undo)
                        }
                        button("جایگزین با «$label»") { put(false) }
                        button("زیر متن اضافه کن") { put(true) }
                    }
                }
                act.runOnUiThread { status.text = "" }
            }
        }
    }

    fun run(act: Activity, edit: EditText, order: String, openChat: (Int, Int, String, String) -> Unit) {
        val (from, to) = range(edit)
        val text = edit.text.substring(from, to)
        if (text.isBlank() || text.length > 6000) {
            Toast.makeText(act, "متنی بنویسید (حداکثر ۶۰۰۰ نویسه)", Toast.LENGTH_SHORT).show(); return
        }
        ChatSettings.requireName(act) {
            // «پرسش از متن» همیشه گفت‌وگو لازم دارد
            if (order.isEmpty() || ChatSettings.int(act, "starMode", ChatSettings.STAR_HERE) == ChatSettings.STAR_CHAT) openChat(from, to, text, order)
            else inPlace(act, edit, from, to, text, order, openChat)
        }
    }

    private fun inPlace(act: Activity, edit: EditText, from: Int, to: Int, text: String, order: String,
                        openChat: (Int, Int, String, String) -> Unit) {
        val app: Context = act.applicationContext
        if (!AiOnline.ready(app)) {
            Toast.makeText(act, "اول یک مدل هوش مصنوعی نصب کنید", Toast.LENGTH_LONG).show()
            (act as? androidx.activity.ComponentActivity)?.let { AiModelUi.show(it) }
            return
        }
        val cancel = AtomicBoolean(false)
        val view = TextView(act).apply { textSize = 16f; setPadding(48, 24, 48, 24); setTextIsSelectable(true); this.text = if (AiOnline.enabled(app)) "☁ در حال پرسیدن از ${AiOnline.host(app)}…" else "در حال فکر کردن…" }
        val box = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.VERTICAL; addView(view) }
        val dialog = AlertDialog.Builder(act).setTitle("✨ در حال نوشتن…")
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("توقف", null).setNegativeButton("توقف", null).setNeutralButton("در گفت‌وگو", null)
            .setCancelable(false).create()
        dialog.show()
        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
        positive.visibility = View.GONE
        negative.setOnClickListener { cancel.set(true); dialog.dismiss() }
        neutral.setOnClickListener { cancel.set(true); dialog.dismiss(); openChat(from, to, text, order) }
        val start = System.currentTimeMillis()
        fun seconds() = (System.currentTimeMillis() - start) / 1000
        val handler = Handler(Looper.getMainLooper())
        var done = false
        handler.post(object : Runnable {
            override fun run() {
                if (done || !dialog.isShowing) return
                dialog.setTitle("✨ در حال نوشتن… ⏱ ${seconds()} ثانیه")
                handler.postDelayed(this, 1000)
            }
        })
        AiRuntime.executor.execute {
            val result = runCatching {
                Markdown.parse(ChatLogic.clean(AiOnline.ask(app, ChatLogic.SYSTEM + ChatSettings.system(app),
                    "$order فقط متن نهایی را بده:\n$text", { cancel.get() }, { part ->
                        act.runOnUiThread { view.text = ChatLogic.clean(part) }
                    }, emptyList()))).text.trim()
            }
            act.runOnUiThread {
                done = true
                if (cancel.get() || act.isDestroyed || !dialog.isShowing) return@runOnUiThread
                negative.text = "بستن"
                val answer = result.getOrDefault("")
                if (answer.isEmpty()) {
                    // متن کاربر دست نمی‌خورد
                    dialog.setTitle("پاسخی ساخته نشد")
                    view.text = result.exceptionOrNull()?.message ?: "مدل جوابی نداد."
                    return@runOnUiThread
                }
                view.text = answer
                // دکمهٔ مقایسه: متن نهایی ⇄ تغییرها
                colored(text, answer)?.let { changes ->
                    var shown = false
                    box.addView(android.widget.Button(act).apply {
                        this.text = "🔍 نمایش تغییرها"
                        setOnClickListener {
                            shown = !shown
                            view.text = if (shown) changes else answer
                            this.text = if (shown) "متن نهایی" else "🔍 نمایش تغییرها"
                        }
                        // غلط‌گیری بدون دیدن تغییرها معنی ندارد
                        if ("غلط" in order) performClick()
                    })
                }
                dialog.setTitle("✅ آماده شد در ${seconds()} ثانیه")
                var undo: (() -> Unit)? = null
                fun put(keep: Boolean) {
                    undo = apply(edit, from, to, text, answer, keep)
                    StarStore.record(app, text, answer)
                    dialog.setTitle(if (keep) "زیر متن شما اضافه شد" else "جایگزین شد")
                    positive.text = "خوب"; positive.setOnClickListener { dialog.dismiss() }
                    negative.text = "↩ بازگرداندن"; negative.setOnClickListener { undo?.invoke(); dialog.dismiss() }
                    neutral.visibility = View.GONE
                }
                when (ChatSettings.int(app, "apply", ChatSettings.APPLY_ASK)) {
                    ChatSettings.APPLY_REPLACE -> put(false)
                    ChatSettings.APPLY_KEEP -> put(true)
                    else -> {
                        positive.visibility = View.VISIBLE; positive.text = "جایگزین متن"
                        positive.setOnClickListener { put(false) }
                        neutral.text = "زیر متن اضافه کن"
                        neutral.setOnClickListener { put(true) }
                        view.setOnLongClickListener {
                            (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ai", answer))
                            false
                        }
                    }
                }
            }
        }
    }
}
