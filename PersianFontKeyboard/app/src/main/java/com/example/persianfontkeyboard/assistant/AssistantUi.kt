package com.example.persianfontkeyboard.assistant

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.text.InputType
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang

/** تنظیمات، راهنمای دستورها و دفترچهٔ نفهمیده‌ها (فقط روی گوشی). */
class PrefShortcuts(context: Context, name: String = "voice_shortcuts") : ShortcutStore {
    private val p = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    override fun all(): Map<String, String> = p.all.mapValues { it.value.toString() }
    override fun put(name: String, steps: String) = p.edit().putString(name, steps).apply()
    override fun remove(name: String) = p.edit().remove(name).apply()
}

object AssistantPrefs {
    private fun p(c: Context) = c.getSharedPreferences("voice_assistant", Context.MODE_PRIVATE)
    fun flag(c: Context, key: String, default: Boolean) = p(c).getBoolean(key, default)
    fun set(c: Context, key: String, value: Boolean) = p(c).edit().putBoolean(key, value).apply()
    fun log(c: Context) = p(c).getString("unknown", "").orEmpty()
    fun wakeWord(c: Context) = p(c).getString("wake", null)?.takeIf { it.isNotBlank() } ?: "دستیار"
    fun offMinutes(c: Context) = p(c).getInt("offMinutes", 2)
    fun save(c: Context, wake: String, minutes: Int) =
        p(c).edit().putString("wake", wake.trim()).putInt("offMinutes", minutes.coerceIn(1, 30)).apply()
    fun addUnknown(c: Context, text: String) {
        if (!flag(c, "keepUnknown", false)) return
        val lines = (log(c).lines() + text.replace('\n', ' ')).filter { it.isNotBlank() }.takeLast(100)
        p(c).edit().putString("unknown", lines.joinToString("\n")).apply()
    }
    fun clearLog(c: Context) = p(c).edit().remove("unknown").apply()
}

object AssistantUi {
    fun help(act: Activity, examples: List<String>) {
        AlertDialog.Builder(act).setTitle(AppLang.t("اینجا چی بگم؟", "What can I say?"))
            .setItems(examples.toTypedArray(), null).setPositiveButton(AppLang.t("باشه", "OK"), null).showPersian()
            // بدون لمس هم بسته شود تا گوش‌دادن ادامه پیدا کند
            .also { d -> d.window?.decorView?.postDelayed({ if (d.isShowing && !act.isFinishing) d.dismiss() }, 12_000) }
    }

    fun answer(act: Activity, text: String) {
        val d = AlertDialog.Builder(act).setTitle(AppLang.t("راهنما", "Guide")).setMessage(text)
            .setPositiveButton(AppLang.t("باشه", "OK"), null).showPersian()
        d.window?.decorView?.postDelayed({ if (d.isShowing && !act.isFinishing) d.dismiss() }, 12_000)
    }

    fun modelMissing(act: Activity) {
        AlertDialog.Builder(act).setTitle(AppLang.t("مدل گفتار فارسی نصب نیست", "No Persian speech model"))
            .setMessage(AppLang.t(
                "دستیار برای شنیدن فارسی به یک مدل روی گوشی نیاز دارد (en-fa، حدود ۳۰ مگابایت). از «نصب مدل» آن را دانلود یا اضافه کنید.",
                "The assistant needs an on-device Persian model (en-fa, about 30 MB). Download or add it from Install model."))
            .setPositiveButton(AppLang.t("نصب مدل", "Install model")) { _, _ ->
                act.startActivity(Intent().setClassName(act, "com.example.persianfontkeyboard.dictionary.SttEngineActivity"))
            }
            .setNegativeButton(AppLang.t("بعداً", "Later"), null).showPersian()
    }

    fun settings(act: Activity, examples: List<String>, tutorial: () -> Unit, testMic: () -> Unit,
        micSettings: () -> Unit, routines: () -> Unit, onClose: () -> Unit) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 16, 48, 0) }
        fun check(key: String, default: Boolean, fa: String, en: String) = box.addView(CheckBox(act).apply {
            text = AppLang.t(fa, en)
            isChecked = AssistantPrefs.flag(act, key, default)
            setOnCheckedChangeListener { _, on -> AssistantPrefs.set(act, key, on) }
        })
        box.addView(Button(act).apply {
            text = AppLang.t("🧠 مدل‌های هوش مصنوعی", "🧠 AI models")
            setOnClickListener { (act as? androidx.activity.ComponentActivity)?.let(AiModelUi::show) }
        })
        box.addView(Button(act).apply {
            text = AppLang.t("💬 گفت‌وگو با هوش مصنوعی", "💬 AI chat")
            setOnClickListener { act.startActivity(Intent(act, AssistantChatActivity::class.java)) }
        })
        box.addView(Button(act).apply { text = AppLang.t("🎙 جای آیکون و صفحه‌ها", "🎙 Mic button & pages"); setOnClickListener { micSettings() } })
        box.addView(Button(act).apply { text = AppLang.t("📋 دستورالعمل‌های من", "📋 My routines"); setOnClickListener { routines() } })
        box.addView(Button(act).apply { text = AppLang.t("🕘 تاریخچه و بازگردانی", "🕘 History"); setOnClickListener { AssistantHistory.show(act) } })
        check("history", true, "نگه‌داشتن تاریخچه (فقط روی گوشی)", "Keep history (on device)")
        check("autoDo", true, "انجام خودکار نزدیک‌ترین کار (حساس‌ها با تأیید)", "Run the closest action automatically")
        check("enabled", false, "دستیار روشن باشد", "Assistant on")
        check("iraniWrite", true, "نوشتن با دبیره ایرانی", "Write in Irani Dabireh")
        box.addView(Button(act).apply { text = AppLang.t("✍ جمله‌ها و تلفظ‌های دبیره", "✍ Dabireh phrases & pronunciations"); setOnClickListener { DabirehWrite.settings(act) } })
        check("continuous", false, "گوش‌دادن مداوم (با کلمهٔ بیدارباش)", "Continuous listening (with wake word)")
        check("speak", false, "پاسخ صوتی (مدل دانلودشده، وگرنه صدای گوشی)", "Spoken replies (downloaded voice, else phone)")
        check("confirm", true, "تأیید پیش از کارهای حساس", "Confirm sensitive actions")
        check("useModel", false, "استفاده از مدل برای جمله‌های نفهمیده", "Use the AI model for unrecognised sentences")
        check("keepUnknown", false, "ذخیرهٔ جمله‌های نفهمیده (فقط روی گوشی)", "Keep unrecognised sentences (on device)")
        fun field(label: String, value: String, type: Int): EditText {
            box.addView(TextView(act).apply { text = label })
            return EditText(act).apply { inputType = type; setText(value); box.addView(this) }
        }
        val wake = field(AppLang.t("کلمهٔ بیدارباش", "Wake word"), AssistantPrefs.wakeWord(act), InputType.TYPE_CLASS_TEXT)
        val off = field(AppLang.t("خاموشی خودکار پس از چند دقیقه سکوت", "Auto-off after silent minutes"),
            AssistantPrefs.offMinutes(act).toString(), InputType.TYPE_CLASS_NUMBER)
        box.addView(Button(act).apply { text = AppLang.t("آزمایش میکروفون", "Test microphone"); setOnClickListener { testMic() } })
        box.addView(Button(act).apply { text = AppLang.t("فهرست دستورها", "Commands"); setOnClickListener { help(act, examples) } })
        box.addView(Button(act).apply { text = AppLang.t("یادگرفته‌ها", "Learned"); setOnClickListener { learned(act) } })
        box.addView(Button(act).apply { text = AppLang.t("نفهمیده‌ها", "Unrecognised"); setOnClickListener { unknown(act) } })
        box.addView(Button(act).apply {
            text = AppLang.t("افزودن دستی مدل / انتخاب موتور", "Add model file / choose engine")
            setOnClickListener { act.startActivity(Intent().setClassName(act, "com.example.persianfontkeyboard.dictionary.SttEngineActivity")) }
        })
        var practise = false
        val d = AlertDialog.Builder(act).setTitle(AppLang.t("هوش مصنوعی و دستیار صوتی", "AI & voice assistant"))
            .setView(ScrollView(act).apply { addView(box) })
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNeutralButton(AppLang.t("آموزش", "Practice")) { _, _ -> practise = true }
            .create()
        d.setOnDismissListener {
            AssistantPrefs.save(act, wake.text.toString(), off.text.toString().toIntOrNull() ?: 2)
            onClose()
            val on = AssistantPrefs.flag(act, "enabled", false)
            if (on && (practise || !AssistantPrefs.flag(act, "tutorialDone", false))) tutorial()
        }
        d.showPersian()
    }

    private fun learned(act: Activity) {
        val store = PrefShortcuts(act, "voice_learned")
        val items = store.all().entries.toList()
        val d = AlertDialog.Builder(act).setTitle("برای حذف، روی جمله بزنید").setNegativeButton("بستن", null)
        if (items.isEmpty()) d.setMessage("هنوز جمله‌ای یاد نگرفته‌ام")
        else d.setItems(items.map { "${it.key} ← ${it.value}" }.toTypedArray()) { _, i -> store.remove(items[i].key); learned(act) }
        d.showPersian()
    }

    private fun unknown(act: Activity) {
        val log = AssistantPrefs.log(act)
        val d = AlertDialog.Builder(act).setTitle(AppLang.t("نفهمیده‌ها", "Unrecognised"))
            .setMessage(log.ifBlank { AppLang.t("خالی است", "Empty") })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
        if (log.isNotBlank()) d.setNegativeButton(AppLang.t("پاک کردن", "Clear")) { _, _ -> AssistantPrefs.clearLog(act) }
            .setNeutralButton(AppLang.t("فرستادن", "Send")) { _, _ ->
                act.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, log), null))
            }
        d.showPersian()
    }
}
