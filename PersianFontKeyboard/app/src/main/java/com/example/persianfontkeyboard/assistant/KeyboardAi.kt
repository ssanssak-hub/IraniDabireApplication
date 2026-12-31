package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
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
    private const val TRANSLATE = "اگر این متن فارسی است به انگلیسی و اگر نه به فارسی ترجمه کن."

    val ORDERS = listOf(
        "غلط‌گیری" to "غلط‌های املایی و نگارشی این متن را درست کن.",
        "رسمی کن" to "این متن را رسمی کن.",
        "دوستانه کن" to "این متن را دوستانه کن.",
        "ترجمه" to TRANSLATE,
        "خلاصه کن" to "این متن را خلاصه کن.",
        "ادامه بده" to "این متن را همراه با ادامه‌اش بنویس.",
    )

    /** جدا از [ORDERS] تا شمارهٔ دستورهای انتخاب‌شدهٔ کاربر جابه‌جا نشود. */
    private val TOOLS = listOf(
        "💬 پاسخ به این پیام" to "برای این پیام یک پاسخ مناسب و کوتاه به همان زبان بنویس.",
        "🏷 عنوان بساز" to "برای این متن سه عنوان کوتاه و جذاب پیشنهاد بده، هر کدام در یک خط.",
        "📋 نکته‌وار کن" to "این متن را به فهرست نکته‌های کوتاه تبدیل کن.",
        "🪶 ساده و روان کن" to "این متن را ساده و روان بازنویسی کن.",
        "✂️ کوتاه‌تر کن" to "این متن را بدون حذف نکته‌های مهم کوتاه‌تر کن.",
        "😊 ایموجی اضافه کن" to "بدون تغییر واژه‌ها، چند ایموجی مناسب به این متن اضافه کن.",
    )

    /** نام زبان و دستور آن؛ اولی همان رفتار خودکار قبلی است. */
    val LANGUAGES = listOf("خودکار (فارسی ⇄ انگلیسی)" to TRANSLATE) + listOf(
        "فارسی" to "فارسی", "انگلیسی" to "انگلیسی", "عربی" to "عربی", "ترکی استانبولی" to "ترکی استانبولی",
        "کردی" to "کردی", "فرانسوی" to "فرانسوی", "آلمانی" to "آلمانی", "اسپانیایی" to "اسپانیایی",
        "روسی" to "روسی", "چینی" to "چینی",
    ).map { (name, language) -> name to "این متن را به $language ترجمه کن." }

    /** عنوان تنظیم، کلید، و دستور پیش‌فرض (شماره در [StarStore.all]؛ ‎-1 یعنی هیچ). */
    val SWIPES = listOf(
        Triple("کشیدن ✨ به بالا", "swipeUp", 0),
        Triple("کشیدن ✨ به چپ", "swipeLeft", 3),
        Triple("کشیدن ✨ به راست", "swipeRight", 1),
    )

    /** جداکنندهٔ مرحله‌های یک دستور زنجیره‌ای. */
    const val STEP = "\u001F"

    val TIMEOUTS = listOf(0, 30, 60, 120, 300)
    fun timeout(c: Context) = ChatSettings.int(c, "starTimeout", 60)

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
                lastUndo = java.lang.ref.WeakReference(edit) to { edit.text.replace(0, edit.text.length, old); Unit }
                if (quiet(act)) { notice(act) { edit.text.replace(0, edit.text.length, old) }; return }
                AlertDialog.Builder(act).setMessage("متن ویرایشگر جایگزین شد.")
                    .setPositiveButton("خوب", null)
                    .setNegativeButton("↩ بازگرداندن متن قبلی") { _, _ -> edit.text.replace(0, edit.text.length, old) }.showPersian()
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
        highlight(edit, start + added.length - answer.length, old, answer)
        val undo: () -> Unit = {
            val end = start + added.length
            if (end <= edit.text.length && edit.text.substring(start, end) == added) edit.text.replace(start, end, removed)
        }
        lastUndo = java.lang.ref.WeakReference(edit) to undo
        return undo
    }

    private class Fresh : android.text.style.BackgroundColorSpan(0x6643A047)

    /** کلمه‌های تازهٔ پاسخ (که از [at] شروع می‌شود) چند ثانیه سبز می‌مانند. */
    private fun highlight(edit: EditText, at: Int, old: String, answer: String) {
        if (!ChatSettings.flag(edit.context, "starHighlight", true)) return
        val parts = TextDiff.diff(old, answer) ?: return
        var position = at
        val spans = ArrayList<Fresh>()
        for (part in parts) {
            if (part.kind == TextDiff.REMOVED) continue
            val end = position + part.text.length
            if (part.kind == TextDiff.ADDED && part.text.isNotBlank() && position >= 0 && end <= edit.text.length) {
                val span = Fresh()
                edit.text.setSpan(span, position, end, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                spans.add(span)
            }
            position = end
        }
        if (spans.isNotEmpty()) edit.postDelayed({ spans.forEach { edit.text.removeSpan(it) } }, 6000)
    }

    private fun buzz(view: View) {
        if (ChatSettings.flag(view.context, "starVibrate", true))
            view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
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
        StarStore.chains(act).forEach { (label, order) -> item("⛓ $label") { run(act, edit, order, openChat) } }
        item("🎭 سه نسخه (کوتاه، رسمی، صمیمی)") { versions(act, edit) }
        item("🌐 ترجمه به…") {
            AlertDialog.Builder(act).setTitle("ترجمه به کدام زبان؟")
                .setItems(LANGUAGES.map { it.first }.toTypedArray()) { _, i ->
                    ChatSettings.set(act, "starLang", i)
                    run(act, edit, TRANSLATE, openChat)
                }.showPersian()
        }
        item("🧰 ابزارهای بیشتر…") {
            AlertDialog.Builder(act).setTitle("ابزارهای بیشتر")
                .setItems(TOOLS.map { it.first }.toTypedArray()) { _, i -> run(act, edit, TOOLS[i].second, openChat) }.showPersian()
        }
        item("🏺 به خط باستانی") { ancient(act, edit) }
        item("✏️ دستور دلخواه…") {
            val box = EditText(act).apply { hint = "مثلاً: این متن را شعرگونه کن" }
            AlertDialog.Builder(act).setTitle("با متن چه کنم؟").setView(box)
                .setPositiveButton("ارسال") { _, _ -> box.text.toString().trim().takeIf { it.isNotEmpty() }?.let { run(act, edit, it, openChat) } }
                .setNegativeButton("لغو", null).showPersian()
        }
        item("💬 پرسش از متن") { run(act, edit, "", openChat) }
        item("➕ دستورهای من") { commands(act) }
        item("⛓ دستورهای زنجیره‌ای") { chains(act) }
        item("🛡 کلمه‌های محافظت‌شده") { protect(act) }
        item("🕘 تاریخچهٔ تغییرها") { history(act, edit) }
        item("❓ راهنمای ✨") { guide(act) }
        item("⚙ تنظیمات ✨") { ChatSettings.star(act) }
        menu.show()
    }

    /** لمس کوتاه: دستور پیش‌فرض اگر تعیین شده، وگرنه فهرست. */
    /** راهنمای حرکت‌ها؛ متن آن از انتخاب‌های فعلی کاربر ساخته می‌شود. */
    private fun guide(act: Activity, closed: () -> Unit = {}) {
        val all = StarStore.all(act)
        val lines = mutableListOf("• لمس: دستور پیش‌فرض یا فهرست", "• نگه‌داشتن: فهرست همهٔ دستورها")
        if (ChatSettings.flag(act, "starDoubleTap", true)) lines.add("• دو بار زدن: تکرار آخرین دستور")
        val arrows = listOf("swipeUp" to "بالا ⬆", "swipeLeft" to "چپ ⬅", "swipeRight" to "راست ➡").toMap()
        SWIPES.forEach { (_, key, default) ->
            all.getOrNull(ChatSettings.int(act, key, default))?.let { lines.add("• کشیدن به ${arrows[key]}: ${it.first}") }
        }
        if (ChatSettings.flag(act, "starSwipeDown", true)) lines.add("• کشیدن به پایین ⬇: برگرداندن آخرین تغییر")
        AlertDialog.Builder(act).setTitle("✨ چطور کار می‌کند؟").setMessage(lines.joinToString("\n\n"))
            .setPositiveButton("فهمیدم", null).setOnDismissListener { closed() }.showPersian()
    }

    fun tap(act: Activity, edit: EditText, anchor: View, openChat: (Int, Int, String, String) -> Unit) {
        // فقط بار اول
        if (!ChatSettings.flag(act, "starGuideSeen", false)) {
            ChatSettings.set(act, "starGuideSeen", true)
            guide(act) { if (!act.isFinishing && !act.isDestroyed) single(act, edit, anchor, openChat) }
            return
        }
        if (!ChatSettings.flag(act, "starDoubleTap", true)) { single(act, edit, anchor, openChat); return }
        val waiting = pendingTap
        if (waiting != null) {
            // لمس دوم
            anchor.removeCallbacks(waiting)
            pendingTap = null
            val last = ChatSettings.text(act, "lastOrder")
            if (last.isEmpty()) Toast.makeText(act, "هنوز دستوری اجرا نشده", Toast.LENGTH_SHORT).show()
            else run(act, edit, last, openChat)
            return
        }
        val next = Runnable {
            pendingTap = null
            if (!act.isFinishing && !act.isDestroyed) single(act, edit, anchor, openChat)
        }
        pendingTap = next
        anchor.postDelayed(next, android.view.ViewConfiguration.getDoubleTapTimeout().toLong())
    }

    private var pendingTap: Runnable? = null

    fun swipe(act: Activity, edit: EditText, key: String, openChat: (Int, Int, String, String) -> Unit) {
        if (key == "swipeDown") {
            if (ChatSettings.flag(act, "starSwipeDown", true)) undoLast(act, edit)
            return
        }
        val default = SWIPES.first { it.second == key }.third
        StarStore.all(act).getOrNull(ChatSettings.int(act, key, default))?.let { run(act, edit, it.second, openChat) }
    }

    private fun single(act: Activity, edit: EditText, anchor: View, openChat: (Int, Int, String, String) -> Unit) {
        val order = StarStore.all(act).getOrNull(ChatSettings.int(act, "starDefault", -1))
        if (order == null) menu(act, edit, anchor, openChat) else run(act, edit, order.second, openChat)
    }

    private fun commands(act: Activity) {
        val list = StarStore.commands(act)
        AlertDialog.Builder(act).setTitle("دستورهای من (برای ویرایش یا حذف لمس کنید)")
            .setItems(list.map { it.first }.toTypedArray()) { _, i -> editCommand(act, i) }
            .setPositiveButton("➕ دستور تازه") { _, _ -> editCommand(act, -1) }
            .setNegativeButton("بستن", null).showPersian()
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
        }
        dialog.showPersian()
    }

    private fun chains(act: Activity) {
        val list = StarStore.chains(act)
        AlertDialog.Builder(act).setTitle("دستورهای زنجیره‌ای (برای حذف لمس کنید)")
            .setItems(list.map { it.first }.toTypedArray()) { _, i ->
                AlertDialog.Builder(act).setMessage("«${list[i].first}» حذف شود؟")
                    .setPositiveButton("حذف") { _, _ -> StarStore.saveChains(act, list.filterIndexed { n, _ -> n != i }) }
                    .setNegativeButton("لغو", null).showPersian()
            }
            .setPositiveButton("➕ زنجیرهٔ تازه") { _, _ -> newChain(act) }
            .setNegativeButton("بستن", null).showPersian()
    }

    private fun newChain(act: Activity) {
        val orders = ORDERS + StarStore.commands(act)
        val names = listOf("—") + orders.map { it.first }
        val box = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        val steps = listOf("مرحلهٔ اول", "مرحلهٔ دوم", "مرحلهٔ سوم").map { label ->
            box.addView(TextView(act).apply { text = label; setPadding(0, 24, 0, 0) })
            android.widget.Spinner(act).also {
                it.adapter = android.widget.ArrayAdapter(act, android.R.layout.simple_spinner_dropdown_item, names)
                box.addView(it)
            }
        }
        AlertDialog.Builder(act).setTitle("زنجیرهٔ تازه").setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("ذخیره") { _, _ ->
                val chosen = steps.mapNotNull { orders.getOrNull(it.selectedItemPosition - 1) }
                if (chosen.size < 2) Toast.makeText(act, "دست‌کم دو مرحله انتخاب کنید", Toast.LENGTH_SHORT).show()
                else StarStore.saveChains(act, StarStore.chains(act) +
                    (chosen.joinToString(" ← ") { it.first } to chosen.joinToString(STEP) { it.second }))
            }
            .setNegativeButton("لغو", null).showPersian()
    }

    private fun protectedWords(c: Context) =
        ChatSettings.text(c, "starProtected").split('\n', '،', ',').map { it.trim() }.filter { it.isNotEmpty() }

    private fun protect(act: Activity) {
        val box = EditText(act).apply {
            hint = "هر کلمه در یک خط، مثلاً نام‌ها"
            minLines = 4
            setText(ChatSettings.text(act, "starProtected"))
        }
        AlertDialog.Builder(act).setTitle("🛡 این کلمه‌ها تغییر نکنند").setView(box)
            .setPositiveButton("ذخیره") { _, _ -> ChatSettings.set(act, "starProtected", box.text.toString().trim()) }
            .setNegativeButton("لغو", null).showPersian()
    }

    private var lastUndo: Pair<java.lang.ref.WeakReference<EditText>, () -> Unit>? = null

    private fun undoLast(act: Activity, edit: EditText) {
        val last = lastUndo?.takeIf { it.first.get() === edit }
        val before = edit.text.toString()
        last?.second?.invoke()
        lastUndo = null
        val message = when {
            last == null -> "تغییری برای برگرداندن نیست"
            edit.text.toString() == before -> "متن بعد از آن تغییر کرده و برگردانده نشد"
            else -> "↩ برگردانده شد"
        }
        Toast.makeText(act, message, Toast.LENGTH_SHORT).show()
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
                    .setNegativeButton("بستن", null).showPersian()
            }
            .setNeutralButton("پاک کردن همه") { _, _ -> StarStore.clear(act) }
            .setNegativeButton("بستن", null).showPersian()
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

    fun quiet(c: Context) = ChatSettings.flag(c, "starQuiet", false)

    /** حالت بدون پنجره: فقط در صورت خواست کاربر، «بازگرداندن» گذرا. */
    private fun notice(act: Activity, undo: () -> Unit) {
        if (ChatSettings.flag(act, "starQuietUndo", false)) StarPill.undo(act, undo = undo)
    }

    fun applied(act: Activity, undo: () -> Unit, message: String = "در متن نوشته شد.") {
        if (quiet(act)) notice(act, undo)
        else AlertDialog.Builder(act).setMessage(message).setPositiveButton("خوب", null)
            .setNegativeButton("↩ بازگرداندن") { _, _ -> undo() }.showPersian()
    }

    /** یک درخواستِ بدون پنجره در هر لحظه؛ بقیه در صف می‌مانند. */
    private var busy: AtomicBoolean? = null
    private var busyPill: StarPill? = null
    /** دستور و متن انتخاب‌شده (تهی یعنی کل متن). */
    private val queue = ArrayDeque<Pair<String, String?>>()

    private fun limit(c: Context, order: String) = timeout(c) * 1000L * order.split(STEP).size

    private fun ask(app: Context, order: String, text: String, cancel: AtomicBoolean, part: (String) -> Unit) =
        runCatching {
            val words = protectedWords(app).filter { it in text }
            val keep = if (words.isEmpty()) "" else " این کلمه‌ها را دقیقاً همین‌طور نگه دار: ${words.joinToString("، ")}."
            var current = text
            for (step in order.split(STEP)) {
                if (cancel.get()) break
                current = Markdown.parse(ChatLogic.clean(AiOnline.ask(app, ChatLogic.SYSTEM + ChatSettings.system(app),
                    "$step$keep فقط متن نهایی را بده:\n$current", { cancel.get() }, part, emptyList()))).text.trim()
                if (current.isEmpty()) break
            }
            val lost = words.firstOrNull { current.isNotEmpty() && current.split(it).size < text.split(it).size }
            if (lost != null) error("مدل کلمهٔ محافظت‌شدهٔ «$lost» را تغییر داد؛ متن شما دست نخورد")
            current
        }

    /** پایان یا لغو درخواست جاری و رفتن سراغ صف. */
    private fun finish(act: Activity, edit: EditText, job: AtomicBoolean) {
        if (busy !== job) return
        busy = null
        busyPill = null
        if (act.isDestroyed || act.isFinishing) { queue.clear(); return }
        while (busy == null) {
            val (order, selected) = queue.removeFirstOrNull() ?: return
            val from = if (selected == null) 0 else edit.text.indexOf(selected)
            val to = if (selected == null) edit.text.length else from + selected.length
            if (from < 0 || from == to) continue
            silent(act, edit, from, to, edit.text.substring(from, to), order)
        }
    }

    private fun silent(act: Activity, edit: EditText, from: Int, to: Int, text: String, order: String) {
        if (busy != null) {
            if (queue.size >= 3) Toast.makeText(act, "صف پر است", Toast.LENGTH_SHORT).show()
            else {
                queue.addLast(order to if (from == 0 && to == edit.text.length) null else text)
                busyPill?.waiting = queue.size
            }
            return
        }
        val app: Context = act.applicationContext
        val cancel = AtomicBoolean(false)
        busy = cancel
        val handler = Handler(Looper.getMainLooper())
        var pill: StarPill? = null
        val expire = Runnable {
            cancel.set(true)
            pill?.close()
            if (!act.isDestroyed) Toast.makeText(act, "جواب در زمان تعیین‌شده نرسید؛ متن شما دست نخورد", Toast.LENGTH_LONG).show()
            finish(act, edit, cancel)
        }
        pill = StarPill.timer(act) { cancel.set(true); handler.removeCallbacks(expire); finish(act, edit, cancel) }
        busyPill = pill
        pill?.waiting = queue.size
        if (timeout(app) > 0) handler.postDelayed(expire, limit(app, order))
        val preview = ChatSettings.flag(app, "starPreview", true)
        AiRuntime.executor.execute {
            val result = ask(app, order, text, cancel) { part ->
                if (preview) act.runOnUiThread {
                    pill?.preview = ChatLogic.clean(part).trim().split(Regex("\\s+")).takeLast(5).joinToString(" ").takeLast(40)
                }
            }
            act.runOnUiThread {
                handler.removeCallbacks(expire)
                if (cancel.get() || act.isDestroyed) { finish(act, edit, cancel); return@runOnUiThread }
                pill?.close()
                val answer = result.getOrDefault("")
                if (answer.isEmpty()) {
                    // متن کاربر دست نمی‌خورد
                    Toast.makeText(act, result.exceptionOrNull()?.message ?: "مدل جوابی نداد.", Toast.LENGTH_LONG).show()
                } else {
                    // پرسیدن پنجره می‌خواهد؛ پس «بپرس» در این حالت یعنی جایگزینی
                    val keep = ChatSettings.int(app, "apply", ChatSettings.APPLY_ASK) == ChatSettings.APPLY_KEEP
                    val undo = apply(edit, from, to, text, answer, keep)
                    StarStore.record(app, text, answer)
                    buzz(edit)
                    // پیام‌ها روی هم نیفتند
                    var lift = if (queue.isEmpty()) 0 else 1
                    if (ChatSettings.flag(act, "starQuietUndo", false)) { StarPill.undo(act, lift, undo); lift++ }
                    if (ChatSettings.flag(act, "starReport", true)) StarPill.report(act, summary(text, answer), lift)
                }
                finish(act, edit, cancel)
            }
        }
    }

    private fun summary(old: String, new: String): String {
        val parts = TextDiff.diff(old, new) ?: return "✅ متن تغییر کرد"
        fun count(kind: Int) = parts.filter { it.kind == kind }.sumOf { p -> p.text.split(Regex("\\s+")).count { it.isNotEmpty() } }
        val changed = maxOf(count(TextDiff.ADDED), count(TextDiff.REMOVED))
        return if (changed == 0) "✅ بدون تغییر در واژه‌ها" else "✅ ${StarPill.digits(changed.toLong())} کلمه تغییر کرد"
    }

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
            dialog.showPersian()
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
        // «ترجمه» به زبان مقصدی که در تنظیمات ✨ انتخاب شده
        val real = if (order == TRANSLATE) LANGUAGES.getOrNull(ChatSettings.int(act, "starLang", 0))?.second ?: TRANSLATE else order
        ChatSettings.requireName(act) {
            // برای «دو بار زدن = تکرار آخرین دستور»
            if (order.isNotEmpty()) ChatSettings.set(act, "lastOrder", order)
            // «پرسش از متن» همیشه گفت‌وگو لازم دارد
            if (order.isEmpty() || ChatSettings.int(act, "starMode", ChatSettings.STAR_HERE) == ChatSettings.STAR_CHAT)
                openChat(from, to, text, real.replace(STEP, "\nسپس "))
            else inPlace(act, edit, from, to, text, real, openChat)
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
        if (quiet(act)) { silent(act, edit, from, to, text, order); return }
        val cancel = AtomicBoolean(false)
        val view = TextView(act).apply { textSize = 16f; setPadding(48, 24, 48, 24); setTextIsSelectable(true); this.text = if (AiOnline.enabled(app)) "☁ در حال پرسیدن از ${AiOnline.host(app)}…" else "در حال فکر کردن…" }
        val box = android.widget.LinearLayout(act).apply { orientation = android.widget.LinearLayout.VERTICAL; addView(view) }
        val dialog = AlertDialog.Builder(act).setTitle("✨ در حال نوشتن…")
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("توقف", null).setNegativeButton("توقف", null).setNeutralButton("در گفت‌وگو", null)
            .setCancelable(false).create()
        dialog.showPersian()
        val positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        val negative = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
        val neutral = dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
        positive.visibility = View.GONE
        negative.setOnClickListener { cancel.set(true); dialog.dismiss() }
        neutral.setOnClickListener { cancel.set(true); dialog.dismiss(); openChat(from, to, text, order.replace(STEP, "\nسپس ")) }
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
        val expire = Runnable {
            if (done || cancel.get() || !dialog.isShowing) return@Runnable
            done = true
            cancel.set(true)
            dialog.setTitle("⌛ زمان تمام شد")
            view.text = "جواب در زمان تعیین‌شده نرسید. سقف انتظار در تنظیمات ✨ قابل تغییر است."
            negative.text = "بستن"
            dialog.setCancelable(true)
        }
        if (timeout(app) > 0) handler.postDelayed(expire, limit(app, order))
        AiRuntime.executor.execute {
            val result = ask(app, order, text, cancel) { part ->
                act.runOnUiThread { if (!cancel.get()) view.text = ChatLogic.clean(part) }
            }
            act.runOnUiThread {
                done = true
                handler.removeCallbacks(expire)
                if (cancel.get() || act.isDestroyed || !dialog.isShowing) return@runOnUiThread
                negative.text = "بستن"
                // دکمهٔ برگشت گوشی هم پنجره را می‌بندد
                dialog.setCancelable(true)
                dialog.setCanceledOnTouchOutside(false)
                val answer = result.getOrDefault("")
                if (answer.isEmpty()) {
                    // متن کاربر دست نمی‌خورد
                    dialog.setTitle("پاسخی ساخته نشد")
                    view.text = result.exceptionOrNull()?.message ?: "مدل جوابی نداد."
                    return@runOnUiThread
                }
                view.text = answer
                buzz(edit)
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
                box.addView(android.widget.Button(act).apply {
                    this.text = "🔕 دیگر این پنجره را نشان نده"
                    setOnClickListener {
                        ChatSettings.set(app, "starQuiet", true)
                        isEnabled = false
                        Toast.makeText(act, "از دفعهٔ بعد فقط ثانیه‌شمار می‌آید (برگشت: نگه‌داشتن ✨ ← تنظیمات)", Toast.LENGTH_LONG).show()
                    }
                })
                var undo: (() -> Unit)? = null
                fun put(keep: Boolean) {
                    undo = apply(edit, from, to, text, answer, keep)
                    StarStore.record(app, text, answer)
                    dialog.setTitle(if (keep) "زیر متن شما اضافه شد" else "جایگزین شد")
                    // این دکمه هنگام انتظار مخفی است؛ در جایگزینی خودکار باید دوباره دیده شود
                    positive.visibility = View.VISIBLE
                    dialog.setCanceledOnTouchOutside(true)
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
