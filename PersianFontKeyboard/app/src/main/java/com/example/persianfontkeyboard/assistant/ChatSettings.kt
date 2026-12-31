package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView

/** تنظیمات پیشرفتهٔ گفت‌وگو و ستارهٔ صفحهٔ اصلی؛ همه روی گوشی می‌ماند. */
object ChatSettings {
    const val STAR_HERE = 0
    const val STAR_CHAT = 1
    const val APPLY_ASK = 0
    const val APPLY_REPLACE = 1
    const val APPLY_KEEP = 2

    fun prefs(c: Context) = c.getSharedPreferences("assistant_extras", Context.MODE_PRIVATE)
    fun int(c: Context, key: String, default: Int) = prefs(c).getInt(key, default)
    fun flag(c: Context, key: String, default: Boolean) = prefs(c).getBoolean(key, default)
    fun text(c: Context, key: String) = prefs(c).getString(key, "").orEmpty()
    fun set(c: Context, key: String, value: Any) = prefs(c).edit().apply {
        when (value) {
            is Int -> putInt(key, value)
            is Boolean -> putBoolean(key, value)
            else -> putString(key, value.toString())
        }
    }.apply()

    fun name(c: Context) = text(c, "userName")
    fun sources(c: Context) = int(c, "sources", 20)

    private var asking = false

    /** بدون نام، هیچ بخشی از هوش مصنوعی کار نمی‌کند. */
    fun requireName(act: Activity, cancelled: () -> Unit = {}, then: () -> Unit) {
        if (name(act).isNotBlank()) { then(); return }
        if (asking || act.isFinishing) { cancelled(); return }
        asking = true
        var saved = false
        val box = EditText(act).apply { hint = "نام شما"; inputType = InputType.TYPE_CLASS_TEXT; maxLines = 1 }
        val dialog = AlertDialog.Builder(act).setTitle("اول یک نام برای خودتان بگذارید")
            .setMessage("برای استفاده از هوش مصنوعی لازم است. بعداً از «تنظیمات گفت‌وگو» عوض می‌شود.")
            .setView(box).setPositiveButton("ذخیره", null).setNegativeButton("لغو", null)
            .setOnDismissListener { asking = false; if (!saved) cancelled() }.create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = box.text.toString().trim().take(30)
                if (value.length < 2) box.error = "دست‌کم دو حرف بنویسید"
                else { set(act, "userName", value); saved = true; asking = false; dialog.dismiss(); then() }
            }
        }
        dialog.showPersian()
    }

    /** دستورهایی که تنظیمات کاربر به دستور سیستمی مدل می‌افزاید. */
    fun system(c: Context): String = buildString {
        if (name(c).isNotBlank()) append(" نام کاربر «${name(c)}» است.")
        append(listOf("", " همیشه به فارسی جواب بده.", " Always answer in English.")[int(c, "lang", 0).coerceIn(0, 2)])
        append(listOf("", " لحن رسمی داشته باش.", " لحن صمیمی داشته باش.", " دقیق و تخصصی جواب بده.")[int(c, "tone", 0).coerceIn(0, 3)])
        append(" هرجا متن آمادهٔ کپی (پرامپت، کد، نامه، فرمان) می‌دهی، آن را داخل ``` بگذار.")
        text(c, "custom").takeIf { it.isNotBlank() }?.let { append(" خواستهٔ کاربر: ${it.take(500)}") }
    }

    private fun box(act: Activity) = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 16) }
    private fun title(act: Activity, into: LinearLayout, t: String) =
        into.addView(TextView(act).apply { text = t; textSize = 15f; setPadding(0, 28, 0, 6) })

    private fun choice(act: Activity, into: LinearLayout, label: String, names: List<String>, selected: Int, save: (Int) -> Unit) {
        title(act, into, label)
        val group = RadioGroup(act)
        names.forEachIndexed { i, n ->
            val radio = RadioButton(act).apply { text = n; id = android.view.View.generateViewId(); setOnClickListener { save(i) } }
            group.addView(radio)
            if (i == selected) group.check(radio.id)
        }
        into.addView(group)
    }

    private fun check(act: Activity, into: LinearLayout, label: String, key: String, default: Boolean) =
        into.addView(CheckBox(act).apply {
            text = label; isChecked = flag(act, key, default)
            setOnCheckedChangeListener { _, on -> set(act, key, on) }
        })

    private fun heading(act: Activity, into: LinearLayout, t: String) =
        into.addView(TextView(act).apply {
            text = t; textSize = 17f; setTypeface(typeface, android.graphics.Typeface.BOLD); setPadding(0, 48, 0, 8)
        })

    private fun starSection(act: Activity, into: LinearLayout) {
        heading(act, into, "⚙ رفتار")
        choice(act, into, "با زدن ✨ در صفحهٔ اصلی", listOf("همان‌جا اجرا شود", "صفحهٔ گفت‌وگو باز شود"), int(act, "starMode", STAR_HERE)) { set(act, "starMode", it) }
        choice(act, into, "وقتی جواب آماده شد", listOf("نشان بده و بپرس", "خودکار جایگزین متن من شود", "متن من بماند و جواب زیر آن اضافه شود"), int(act, "apply", APPLY_ASK)) { set(act, "apply", it) }
        check(act, into, "در صفحهٔ گفت‌وگو، پیام خودکار ارسال شود", "starAutoSend", true)
        check(act, into, "لرزش کوتاه وقتی جواب آماده شد", "starVibrate", true)
        check(act, into, "کلمه‌های تازه چند ثانیه در متن سبز شوند", "starHighlight", true)
        val limits = KeyboardAi.TIMEOUTS
        choice(act, into, "سقف انتظار برای جواب (مدل روی گوشی ممکن است کندتر باشد)",
            limits.map { if (it == 0) "بدون سقف" else "${StarPill.digits(it.toLong())} ثانیه" },
            limits.indexOf(KeyboardAi.timeout(act))) { set(act, "starTimeout", limits[it]) }
        choice(act, into, "مقصد ترجمه", KeyboardAi.LANGUAGES.map { it.first }, int(act, "starLang", 0)) { set(act, "starLang", it) }

        heading(act, into, "🔕 حالت بدون پنجره")
        check(act, into, "بدون پنجره: فقط ثانیه‌شمار پایین صفحه (جواب خودکار نوشته می‌شود)", "starQuiet", false)
        check(act, into, "چند واژهٔ آخر جواب دیده شود", "starPreview", true)
        check(act, into, "گزارش تعداد تغییرها (با لمس بسته می‌شود)", "starReport", true)
        check(act, into, "دکمهٔ «بازگرداندن» ۵ ثانیه نشان داده شود", "starQuietUndo", false)

        heading(act, into, "👆 حرکت‌ها")
        val names = listOf("نشان دادن فهرست دستورها") + StarStore.all(act).map { "ارسال فوری: ${it.first}" }
        choice(act, into, "لمس ✨ (نگه‌داشتن همیشه فهرست را باز می‌کند)", names, int(act, "starDefault", -1) + 1) { set(act, "starDefault", it - 1) }
        check(act, into, "دو بار زدن ✨ = تکرار آخرین دستور", "starDoubleTap", true)
        val swipes = listOf("هیچ") + StarStore.all(act).map { it.first }
        KeyboardAi.SWIPES.forEach { (label, key, default) ->
            choice(act, into, label, swipes, int(act, key, default) + 1) { set(act, key, it - 1) }
        }
        check(act, into, "کشیدن ✨ به پایین = برگرداندن آخرین تغییر", "starSwipeDown", true)
    }

    /** فقط گزینه‌های ✨؛ دستورها، زنجیره‌ها، کلمه‌های محافظت‌شده و تاریخچه می‌مانند. */
    private fun resetStar(c: Context) = prefs(c).edit().apply {
        listOf("starMode", "apply", "starAutoSend", "starVibrate", "starHighlight", "starTimeout", "starLang",
            "starQuiet", "starPreview", "starReport", "starQuietUndo", "starDefault", "starDoubleTap", "starSwipeDown")
            .forEach { remove(it) }
        KeyboardAi.SWIPES.forEach { remove(it.second) }
    }.apply()

    fun star(act: Activity) {
        val box = box(act)
        starSection(act, box)
        AlertDialog.Builder(act).setTitle("تنظیمات ✨").setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("بستن", null)
            .setNeutralButton("↺ بازنشانی") { _, _ ->
                AlertDialog.Builder(act).setMessage("تنظیمات ✨ به حالت اول برگردد؟ دستورها و کلمه‌های شما پاک نمی‌شوند.")
                    .setPositiveButton("بازنشانی") { _, _ -> resetStar(act); star(act) }
                    .setNegativeButton("لغو", null).showPersian()
            }.showPersian()
    }

    fun show(act: Activity, removeFile: () -> Unit, changed: () -> Unit) {
        val box = box(act)
        fun field(label: String, value: String, tip: String, lines: Int) = EditText(act).apply {
            hint = tip; setText(value)
            inputType = InputType.TYPE_CLASS_TEXT or (if (lines > 1) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
            minLines = lines; title(act, box, label); box.addView(this)
        }
        val name = field("نام شما (ضروری)", name(act), "مثلاً: سارا", 1)
        val custom = field("دستور همیشگی به دستیار", text(act, "custom"), "مثلاً: همیشه با مثال توضیح بده", 2)
        val memory = field("حافظهٔ ماندگار (در همهٔ گفت‌وگوها)", ChatStore.memory(act), "چیزهایی که باید یادش بماند", 3)
        choice(act, box, "طول پاسخ", listOf("کوتاه", "معمولی", "کامل"), ChatStore.style(act)) { ChatStore.setStyle(act, it) }
        choice(act, box, "لحن", listOf("معمولی", "رسمی", "صمیمی", "تخصصی"), int(act, "tone", 0)) { set(act, "tone", it) }
        choice(act, box, "زبان پاسخ", listOf("خودکار", "فارسی", "English"), int(act, "lang", 0)) { set(act, "lang", it) }
        choice(act, box, "حافظهٔ گفت‌وگو (بیشتر = کندتر)", listOf("کم", "متوسط", "زیاد"), ChatStore.memoryLevel(act)) { ChatStore.setMemoryLevel(act, it) }
        val counts = listOf(10, 20, 30)
        choice(act, box, "تعداد منابع وب", counts.map { "تا $it منبع" }, counts.indexOf(sources(act))) { set(act, "sources", counts[it]) }
        choice(act, box, "پیشنهاد آخر پاسخ", listOf("خاموش", "فوری", "هوشمند (با مدل، کمی کندتر)"), int(act, "suggest", 1)) { set(act, "suggest", it) }
        choice(act, box, "چیدمان پیشنهادها", listOf("عمودی", "افقی (قابل اسکرول)"), int(act, "suggestLayout", 0)) { set(act, "suggestLayout", it) }
        choice(act, box, "اندازهٔ متن گفت‌وگو", listOf("کوچک", "معمولی", "بزرگ"), int(act, "textSize", 1)) { set(act, "textSize", it) }
        title(act, box, "ابزارها")
        check(act, box, "نمایش مراحل و زمان", "showSteps", true)
        check(act, box, "مراحل از اول باز باشند (وگرنه با لمس باز می‌شوند)", "stepsOpen", false)
        check(act, box, "جستجوی وب", "web", false)
        check(act, box, "پژوهش عمیق", "deep", false)
        check(act, box, "اجرای دستورهای برنامه از گفت‌وگو", "actions", true)
        title(act, box, "ستارهٔ صفحهٔ اصلی")
        starSection(act, box)
        box.addView(Button(act).apply { text = "☁ مدل آنلاین (کلید شخصی)"; setOnClickListener { AiOnline.settings(act) } })
        box.addView(Button(act).apply { text = "برداشتن فایل پیوست"; setOnClickListener { removeFile() } })
        AlertDialog.Builder(act).setTitle("تنظیمات گفت‌وگو").setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton("ذخیره") { _, _ ->
                name.text.toString().trim().take(30).takeIf { it.length >= 2 }?.let { set(act, "userName", it) }
                set(act, "custom", custom.text.toString().trim())
                ChatStore.setMemory(act, memory.text.toString().trim())
            }
            .setOnDismissListener { changed() }.showPersian()
    }
}
