package com.example.persianfontkeyboard.translate

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.dictionary.AppFeatures
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.SttDialog
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * «موتور ترجمه» در فرهنگ واژگان: مترجم کامل + همهٔ تنظیمات.
 * آیکون‌های ترجمهٔ بقیهٔ صفحه‌ها (تالار، نظرها، ویرایشگر اصلی، AR، کتابخانه …) همین تنظیمات را می‌خوانند.
 */
class TranslateEngineActivity : BaseDictActivity() {

    private val speechInput = SttDialog(this)
    private lateinit var scroll: ScrollView
    private lateinit var settingsBox: LinearLayout
    private var pad: TranslatePad? = null
    private var packJob: Job? = null

    override fun screenTitle(): String = AppLang.t("موتور ترجمه", "Translation engine")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction(AppLang.t("راهنما", "Help")) { showHelp() }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // مترجم
        val padCard = card()
        val p = TranslatePad(this, lifecycleScope, "engine", null, speechInput, saveLangChoice = true)
        pad = p
        padCard.addView(p)
        content.addView(padCard, lp())

        settingsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(settingsBox, lp(6))
        rebuild()
    }

    override fun onDestroy() {
        pad?.cancelAll()
        super.onDestroy()
    }

    override fun onRestart() {
        super.onRestart()
        // برگشت از «بسته‌ها و فایل‌های زبان»: شمارنده‌ها تازه شوند
        if (::settingsBox.isInitialized) rebuild()
    }

    // ───────────────────────── ابزارهای ساخت صفحه ─────────────────────────

    private fun header(t: String): TextView = label(t, 15f, bold = true).apply { setTextColor(color(R.attr.appAccent)) }

    private fun note(t: String): TextView = label(t, 11.5f, secondary = true)

    private fun sw(text: String, on: Boolean, change: (Boolean) -> Unit): SwitchCompat = SwitchCompat(this).apply {
        this.text = text
        textSize = 12.5f
        setTextColor(textColor())
        isChecked = on
        setOnCheckedChangeListener { _, v -> change(v) }
    }

    private fun valueRow(title: String, value: String, click: () -> Unit): LinearLayout = card().apply {
        addView(label(title, 12.5f, secondary = true))
        addView(label(value, 14f, bold = true), lp(2))
        setOnClickListener { click() }
    }

    private fun pick(title: String, items: List<String>, cur: Int, onPick: (Int) -> Unit) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setSingleChoiceItems(items.toTypedArray(), cur) { d, i ->
                onPick(i)
                d.dismiss()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun askText(title: String, hint: String, cur: String, secret: Boolean = false, onOk: (String) -> Unit) {
        val box = input(hint).apply {
            setText(cur)
            if (secret) inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(box, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                onOk(box.text.toString().trim())
                rebuild()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun mask(s: String): String = if (s.isBlank()) AppLang.t("تنظیم نشده", "Not set") else "••••••••  " + AppLang.t("(تنظیم شده)", "(set)")

    private fun orNot(s: String): String = s.ifBlank { AppLang.t("تنظیم نشده", "Not set") }

    // ───────────────────────── ساخت صفحهٔ تنظیمات ─────────────────────────

    private fun rebuild() {
        settingsBox.removeAllViews()
        buildTools()
        buildGeneral()
        buildEngines()
        buildPlaces()
        buildData()
    }

    private fun add(v: View, top: Int = 8) = settingsBox.addView(v, lp(top))

    // ───────────────────────── ابزارهای ترجمه، واژه‌نامه، تصحیح‌های جامعه ─────────────────────────

    private fun buildTools() {
        add(header(AppLang.t("🧰 ابزارهای ترجمه", "🧰 Translation tools")), 16)
        val c = card()
        c.addView(button(AppLang.t("📂 وارد کردن هر فایل مدل یا ترجمه", "📂 Import any model or translation file"), filled = false) {
            startActivity(Intent(this, TinyTranslateActivity::class.java))
        })
        c.addView(button(AppLang.t("🎙 مترجم مکالمهٔ صوتی دوطرفه", "🎙 Two-way voice conversation translator"), filled = false) {
            startActivity(Intent(this, TranslateConversationActivity::class.java))
        })
        c.addView(button(AppLang.t("📷 ترجمهٔ عکس و دوربین (OCR)", "📷 Photo and camera translation (OCR)"), filled = false) {
            startActivity(Intent(this, TranslateCameraActivity::class.java))
        }, lp(4))
        c.addView(button(AppLang.t("📄 ترجمهٔ فایل‌ها (تا ۱۰۰ فایل، چند زبان، ادغام هم‌فرمت‌ها)", "📄 Translate files (up to 100, several languages, merge same-format)"), filled = false) {
            startActivity(Intent(this, TranslateFileActivity::class.java))
        }, lp(4))
        c.addView(button(AppLang.t("🧩 بسته‌ها و فایل‌های زبان من — گوشی / GitHub / Hugging Face (${TranslatePacks.count(this)})", "🧩 My packs and language files — phone / GitHub / Hugging Face (${TranslatePacks.count(this)})"), filled = false) {
            startActivity(Intent(this, TranslatePacksActivity::class.java))
        }, lp(4))
        c.addView(button(AppLang.t("📖 واژه‌نامهٔ اصطلاحات (${TranslateGlossary.all(this).size})", "📖 Term glossary (${TranslateGlossary.all(this).size})"), filled = false) {
            showGlossary()
        }, lp(4))
        val adminSlot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        c.addView(adminSlot, lp(0))
        lifecycleScope.launch {
            val admin = try { AuthRepository.isAdmin() } catch (_: Throwable) { false }
            if (admin) {
                adminSlot.addView(button(AppLang.t("🛡 بازبینی تصحیح‌های پیشنهادی کاربران", "🛡 Review users' suggested corrections"), filled = false) { reviewFixes() }, lp(4))
            }
        }
        add(c)
    }

    private fun showGlossary() {
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun render() {
            list.removeAllViews()
            val all = TranslateGlossary.all(this)
            if (all.isEmpty()) list.addView(note(AppLang.t("هنوز اصطلاحی ثبت نشده.", "No terms yet.")))
            for (t in all) {
                val c = card()
                c.addView(label(t.src + "  →  " + t.dst, 13.5f, bold = true))
                c.addView(note(AppLang.t("زبان مقصد: ", "Target: ") + TranslateLangs.nameOf(t.to) + "   (" + AppLang.t("لمس: حذف", "tap: delete") + ")"), lp(2))
                c.setOnClickListener {
                    TranslateGlossary.remove(this, t)
                    render()
                }
                list.addView(c, lp(6))
            }
        }
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        outer.addView(note(AppLang.t("اصطلاح‌های ثابت: هر جا در متن باشند، همیشه با معادل شما ترجمه می‌شوند (مثلاً نام‌های باستانی).", "Fixed terms: wherever they appear they're always translated with your equivalent (e.g. ancient names).")))
        outer.addView(button(AppLang.t("➕ افزودن اصطلاح", "➕ Add a term"), filled = false) { addTermDialog { render() } }, lp(6))
        outer.addView(button(AppLang.t("📥 ورود گروهی (هر خط: اصطلاح = معادل)", "📥 Bulk import (each line: term = equivalent)"), filled = false) { importTermsDialog { render() } }, lp(4))
        outer.addView(list, lp(6))
        render()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("📖 واژه‌نامهٔ اصطلاحات", "📖 Term glossary"))
            .setView(ScrollView(this).apply { addView(outer) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .setOnDismissListener { rebuild() }
            .showStyled()
    }

    private fun addTermDialog(done: () -> Unit) {
        val codes = TranslateLangs.targetCodes()
        val src = input(AppLang.t("اصطلاح در متن مبدأ", "Term in the source text"))
        val dst = input(AppLang.t("معادل ثابت", "Fixed equivalent"))
        val sp = spinner(codes.map { TranslateLangs.nameOf(it) })
        sp.setSelection(codes.indexOf(TranslateSettings.to(this)).coerceAtLeast(0))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
            addView(src)
            addView(dst)
            addView(label(AppLang.t("زبان مقصد", "Target language"), 11.5f, secondary = true), lp(8))
            addView(sp)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("افزودن اصطلاح", "Add a term"))
            .setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                TranslateGlossary.add(this, src.text.toString(), dst.text.toString(), codes[sp.selectedItemPosition.coerceIn(0, codes.size - 1)])
                done()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun importTermsDialog(done: () -> Unit) {
        val box = input(AppLang.t("Cyrus = کوروش\nDarius = داریوش", "Cyrus = کوروش\nDarius = داریوش"), 6)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ورود گروهی (برای زبان مقصد پیش‌فرض)", "Bulk import (for the default target language)"))
            .setView(LinearLayout(this).apply { setPadding(dp(18), dp(8), dp(18), 0); addView(box, LinearLayout.LayoutParams(-1, -2)) })
            .setPositiveButton(AppLang.t("وارد کن", "Import")) { _, _ ->
                val n = TranslateGlossary.importLines(this, box.text.toString(), TranslateSettings.to(this))
                toast(AppLang.t("$n اصطلاح وارد شد.", "$n terms imported."))
                done()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun reviewFixes() {
        toast(AppLang.t("در حال دریافت پیشنهادها…", "Fetching suggestions…"))
        lifecycleScope.launch {
            val fixes = CommunityFixes.pending()
            val box = LinearLayout(this@TranslateEngineActivity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }
            if (fixes.isEmpty()) box.addView(note(AppLang.t("پیشنهاد در انتظاری نیست.", "No pending suggestions.")))
            for (f in fixes) {
                val c = card()
                c.addView(note(TranslateLangs.nameOf(f.from) + " → " + TranslateLangs.nameOf(f.to)))
                c.addView(label(f.src, 13f), lp(2))
                c.addView(label("⇣ " + f.out, 14f, bold = true), lp(2))
                val row = LinearLayout(this@TranslateEngineActivity).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button(AppLang.t("✔ تأیید", "✔ Approve")) {
                    lifecycleScope.launch {
                        if (CommunityFixes.decide(f.id, true)) box.removeView(c) else toast(AppLang.t("انجام نشد.", "Failed."))
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button(AppLang.t("✖ رد", "✖ Reject"), filled = false) {
                    lifecycleScope.launch {
                        if (CommunityFixes.decide(f.id, false)) box.removeView(c) else toast(AppLang.t("انجام نشد.", "Failed."))
                    }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(row, lp(4))
                box.addView(c, lp(6))
            }
            AlertDialog.Builder(this@TranslateEngineActivity)
                .setTitle(AppLang.t("🛡 پیشنهادهای در انتظار", "🛡 Pending suggestions"))
                .setView(ScrollView(this@TranslateEngineActivity).apply { addView(box) })
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
    }

    private fun buildGeneral() {
        add(header(AppLang.t("⚙ تنظیمات کلی", "⚙ General settings")), 4)
        add(valueRow(AppLang.t("حالت کار موتور", "Engine mode"), TranslateSettings.MODE_TITLES[TranslateSettings.mode(this)]) {
            pick(AppLang.t("حالت کار موتور", "Engine mode"), TranslateSettings.MODE_TITLES, TranslateSettings.mode(this)) {
                TranslateSettings.setMode(this, it)
                rebuild()
            }
        })
        add(valueRow(AppLang.t("زبان مبدأ پیش‌فرض", "Default source language"), TranslateLangs.nameOf(TranslateSettings.from(this))) {
            val codes = TranslateLangs.sourceCodes()
            pick(AppLang.t("زبان مبدأ", "Source language"), codes.map { TranslateLangs.nameOf(it) }, codes.indexOf(TranslateSettings.from(this))) {
                TranslateSettings.setFrom(this, codes[it])
                rebuild()
            }
        })
        add(valueRow(AppLang.t("زبان مقصد پیش‌فرض", "Default target language"), TranslateLangs.nameOf(TranslateSettings.to(this))) {
            val codes = TranslateLangs.targetCodes()
            pick(AppLang.t("زبان مقصد", "Target language"), codes.map { TranslateLangs.nameOf(it) }, codes.indexOf(TranslateSettings.to(this))) {
                TranslateSettings.setTo(this, codes[it])
                rebuild()
            }
        })
        val pc = card()
        pc.addView(sw(
            AppLang.t("نمایش پنجرهٔ ترجمه در همهٔ جاها (معنی، زبان مبدأ و مقصد، کپی، اصلاح، مقایسه)", "Show the translation window everywhere (meaning, source and target language, copy, correct, compare)"),
            TranslateSettings.popupEnabled(this)
        ) {
            TranslateSettings.setPopupEnabled(this, it)
            rebuild()
        })
        if (TranslateSettings.popupEnabled(this)) {
            pc.addView(note(AppLang.t(
                "با لمس آیکون 🌐 پنجرهٔ ترجمه باز می‌شود و از آن‌جا می‌توانید جایگزین یا اضافه کنید. برای ترجمهٔ مستقیم، این گزینه را خاموش کنید.",
                "Tapping the 🌐 icon opens the translation window, where you can replace or append. Turn this off to translate directly."
            )), lp(2))
        } else {
            pc.addView(note(AppLang.t(
                "پنجره خاموش است: ترجمه مستقیم نشان داده می‌شود. در کادرهای متنی همان‌جا نوشته می‌شود و برای متن‌های ثابت (پیام، کتاب، AR …) در کارت کوچک پایین صفحه دیده می‌شود. ضربهٔ طولانی روی 🌐 همچنان پنجرهٔ کامل را باز می‌کند.",
                "The window is off: the translation is shown directly. In text boxes it is written in place; for fixed text (messages, books, AR …) it appears in a small card at the bottom. A long-press on 🌐 still opens the full window."
            )), lp(2))
            pc.addView(sw(
                AppLang.t("حفظ متن اصلی (ترجمه زیر متن اصلی بیاید؛ خاموش = متن اصلی حذف و با ترجمه جایگزین شود)", "Keep the original text (translation goes below it; off = the original is removed and replaced)"),
                TranslateSettings.keepOriginal(this)
            ) { TranslateSettings.setKeepOriginal(this, it) }, lp(6))
        }
        add(pc)
        add(valueRow(
            AppLang.t("ترتیب موتورها", "Engine order"),
            TranslateSettings.order(this).joinToString(" ‹ ") { TEngineIds.title(it).substringBefore(" (") }
        ) { showOrderDialog() })
        val c = card()
        c.addView(sw(AppLang.t("استفاده از ترجمه‌های قبلی و اصلاح‌های من (سریع و آفلاین)", "Reuse previous translations and my corrections (fast, offline)"), TranslateSettings.reuseHistory(this)) { TranslateSettings.setReuseHistory(this, it) })
        c.addView(sw(AppLang.t("ذخیرهٔ تاریخچهٔ ترجمه‌ها", "Save the translation history"), TranslateSettings.saveHistory(this)) { TranslateSettings.setSaveHistory(this, it) }, lp(4))
        c.addView(sw(AppLang.t("خواندن خودکار ترجمه (موتور گفتار)", "Read the translation aloud automatically (speech engine)"), TranslateSettings.autoSpeak(this)) { TranslateSettings.setAutoSpeak(this, it) }, lp(4))
        c.addView(sw(AppLang.t("نمایش نام موتور و زمان ترجمه", "Show the engine name and time"), TranslateSettings.showEngineInfo(this)) { TranslateSettings.setShowEngineInfo(this, it) }, lp(4))
        c.addView(sw(AppLang.t("ترجمهٔ خودکار پیام‌های غیرهمزبان زیر خود پیام (تالار، تالار آفلاین، پیام‌های ذخیره‌شده)", "Auto-translate foreign-language messages under the message (forum, offline hall, saved messages)"), TranslateSettings.autoMessages(this)) { TranslateSettings.setAutoMessages(this, it) }, lp(4))
        c.addView(sw(AppLang.t("استفاده از تصحیح‌های تأییدشدهٔ جامعه (نیازمند ورود و اینترنت)", "Use community-approved corrections (needs sign-in and internet)"), TranslateSettings.communityEnabled(this)) { TranslateSettings.setCommunityEnabled(this, it) }, lp(4))
        add(c)
    }

    private fun engineDesc(id: String): String = when (id) {
        TEngineIds.DICT -> AppLang.t("واژه‌ها و عبارت‌های کوتاه فارسی ⇄ انگلیسی را از دیکشنری‌های خود برنامه (رسمی، شخصی و واردشده) پیدا می‌کند. کاملاً آفلاین.", "Finds short Persian ⇄ English words and phrases in the app's own dictionaries (official, personal and imported). Fully offline.")
        TEngineIds.USERPACK -> AppLang.t("از فایل‌هایی که خودتان اضافه کرده‌اید یا از GitHub / Hugging Face گرفته‌اید (دیکشنری، حافظهٔ ترجمه TMX، PO، فایل‌های زبان پروژه‌های دیگر) ترجمه می‌دهد؛ کاملاً آفلاین، برای جمله یا واژهٔ دقیق.", "Translates from files you added yourself or fetched from GitHub / Hugging Face (dictionaries, TMX translation memory, PO, language files of other projects); fully offline, for exact sentences or words.")
        TEngineIds.TINY -> AppLang.t("مدل سبک و سریع tinytranslate برای ۸۲ زبان؛ ترجمهٔ مستقیم و کاملاً آفلاین. اولین جفت‌زبان حدود ۶۰ مگابایت است.", "The light, fast tinytranslate model for 82 languages; direct and fully offline. The first language pair is about 60 MB.")
        TEngineIds.MLKIT -> AppLang.t("ترجمهٔ عصبی کامل روی خود گوشی برای ۵۹ زبان؛ هر زبان یک‌بار (حدود ۳۰ مگابایت) دانلود می‌شود و بعد بدون اینترنت کار می‌کند.", "Full neural translation on the phone for 59 languages; each language is downloaded once (about 30 MB) and then works without internet.")
        TEngineIds.MICROSOFT -> AppLang.t("مایکروسافت ترنسلیتور (Azure): کیفیت بالا برای بیش از ۱۰۰ زبان. یا کلید Azure بدهید، یا نشانی ورکر کلودفلر خودتان را وارد کنید تا کلید در برنامه نماند.", "Microsoft Translator (Azure): high quality for 100+ languages. Either enter an Azure key, or enter your own Cloudflare Worker address so no key stays in the app.")
        TEngineIds.MYMEMORY -> AppLang.t("سرویس آنلاین رایگان و بدون کلید؛ برای متن‌های کوتاه و متوسط. سقف روزانه دارد.", "A free online service without a key; for short and medium texts. It has a daily limit.")
        TEngineIds.LIBRE -> AppLang.t("به سرور LibreTranslate خودتان (یا هر سرور هم‌پروتکل) وصل می‌شود؛ کنترل کامل و بدون سقف.", "Connects to your own LibreTranslate server (or any compatible one); full control with no limits.")
        TEngineIds.AI_CUSTOM -> AppLang.t("هر هوش مصنوعی سازگار با OpenAI را وصل کنید: OpenAI، OpenRouter، DeepSeek، Gemini، یا مدل خودتان با Ollama / LM Studio. بهترین کیفیت برای متن‌های ادبی و تخصصی.", "Connect any OpenAI-compatible AI: OpenAI, OpenRouter, DeepSeek, Gemini, or your own model via Ollama / LM Studio. Best quality for literary and specialist text.")
        TEngineIds.AI_LOCAL -> AppLang.t("از مدلی که در «دستیار هوشمند ← مدل‌ها» دانلود یا وارد کرده‌اید استفاده می‌کند؛ کاملاً آفلاین.", "Uses the model you downloaded or imported in the AI assistant; fully offline.")
        TEngineIds.AI_APP -> AppLang.t("هوش مصنوعی خود برنامه (نیازمند ورود به حساب). سرور باید حالت translate را پشتیبانی کند (docs/TRANSLATE_AI_SERVER.md).", "The app's own AI (requires sign-in). The server must support the translate mode (docs/TRANSLATE_AI_SERVER.md).")
        else -> ""
    }

    private fun buildEngines() {
        add(header(AppLang.t("🧠 موتورهای ترجمه", "🧠 Translation engines")), 16)
        for (id in TranslateSettings.order(this)) add(engineCard(id))
    }

    private fun engineCard(id: String): LinearLayout {
        val c = card()
        c.addView(sw(TEngineIds.title(id), TranslateSettings.enabled(this, id)) { TranslateSettings.setEnabled(this, id, it) })
        c.addView(note(engineDesc(id)), lp(2))
        when (id) {
            TEngineIds.USERPACK -> {
                val st = note("")
                c.addView(st, lp(4))
                lifecycleScope.launch {
                    val n = withContext(Dispatchers.IO) { TranslatePacks.count(this@TranslateEngineActivity) }
                    st.text = AppLang.t("بسته‌های نصب‌شده: $n", "Installed packs: $n")
                }
                c.addView(button(AppLang.t("🧩 مدیریت بسته‌ها و دانلود از GitHub / Hugging Face", "🧩 Manage packs and download from GitHub / Hugging Face"), filled = false) {
                    startActivity(Intent(this, TranslatePacksActivity::class.java))
                }, lp(6))
            }
            TEngineIds.AI_LOCAL -> {
                fun open(label: String, voice: Boolean) = c.addView(android.widget.Button(this).apply {
                    text = label; isAllCaps = false
                    setOnClickListener { startActivity(Intent(context, com.example.persianfontkeyboard.assistant.AssistantChatActivity::class.java).putExtra("start_voice", voice)) }
                }, lp(6))
                open(AppLang.t("دانلود یا وارد کردن مدل (دکمهٔ «مدل‌ها»)", "Download or import a model"), false)
                open(AppLang.t("ترجمه با دستیار صوتی (بگویید «ترجمه کن …»)", "Translate by voice"), true)
            }
            TEngineIds.AI_APP -> {
                val slot = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                c.addView(slot, lp(4))
                lifecycleScope.launch {
                    val state = try { AppFeatures.state(force = true) } catch (_: Throwable) { null }
                    val on = state == null || (state.ai && state.translateAi)
                    slot.addView(note(if (on) AppLang.t("وضعیت سراسری: روشن برای همه", "Global status: on for everyone") else AppLang.t("⛔ ادمین اصلی ترجمهٔ هوش مصنوعی برنامه را برای همه خاموش کرده است.", "⛔ The main admin turned off app AI translation for everyone.")))
                    val sup = try { AppFeatures.isSuperAdmin() } catch (_: Throwable) { false }
                    if (sup && state != null) {
                        val turnOn = !state.translateAi
                        slot.addView(button(
                            if (turnOn) AppLang.t("🛡 روشن کردن ترجمهٔ هوش مصنوعی برنامه برای همه", "🛡 Turn app AI translation on for everyone")
                            else AppLang.t("🛡 خاموش کردن ترجمهٔ هوش مصنوعی برنامه برای همه", "🛡 Turn app AI translation off for everyone"),
                            filled = false
                        ) {
                            AlertDialog.Builder(this@TranslateEngineActivity)
                                .setMessage(if (turnOn) AppLang.t("ترجمهٔ هوش مصنوعی برنامه دوباره برای همه روشن شود؟", "Turn app AI translation back on for everyone?") else AppLang.t("ترجمهٔ هوش مصنوعی برنامه برای همهٔ کاربران خاموش شود؟ (موتورهای دیگر کار می‌کنند.)", "Turn app AI translation off for all users? (Other engines keep working.)"))
                                .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ ->
                                    lifecycleScope.launch {
                                        try {
                                            AppFeatures.set(ai = null, chat = null, translateAi = turnOn)
                                            toast(AppLang.t("انجام شد.", "Done."))
                                        } catch (e: Throwable) {
                                            toast(e.message ?: AppLang.t("انجام نشد.", "It wasn't done."))
                                        }
                                        rebuild()
                                    }
                                }
                                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                                .showStyled()
                        }, lp(4))
                    }
                }
            }
            TEngineIds.TINY -> {
                val langs = TinyTranslatePacks.installedLanguages(this)
                c.addView(note(
                    if (!TinyTranslateNative.available) AppLang.t("⚠ موتور بومی در این نسخه ساخته نشده یا دستگاه ARM64 نیست.", "⚠ The native engine isn't in this build, or the device isn't ARM64.")
                    else if (langs.isEmpty()) AppLang.t("هنوز زبانی دانلود نشده است.", "No language is downloaded yet.")
                    else AppLang.t("زبان‌های دانلودشده: ", "Downloaded languages: ") + langs.joinToString(AppLang.t("، ", ", ")) { TranslateLangs.nameOf(it) }
                ), lp(4))
                c.addView(button(AppLang.t("⬇ دانلود و مدیریت زبان‌ها", "⬇ Download and manage languages"), filled = false) {
                    startActivity(Intent(this, TinyTranslateActivity::class.java))
                }, lp(6))
            }
            TEngineIds.MLKIT -> {
                val status = note(AppLang.t("در حال بررسی بسته‌ها…", "Checking packs…"))
                c.addView(status, lp(4))
                lifecycleScope.launch {
                    val inst = MlKitEngine.installed()
                    status.text = if (inst.isEmpty()) AppLang.t("هنوز هیچ بسته‌ای نصب نیست؛ دکمهٔ زیر را بزنید.", "No pack is installed yet; tap the button below.")
                    else AppLang.t("بسته‌های نصب‌شده: ", "Installed packs: ") + inst.sorted().joinToString(", ")
                }
                c.addView(button(AppLang.t("📦 مدیریت بسته‌های زبان (دانلود / حذف)", "📦 Manage language packs (download / delete)"), filled = false) { managePacks() }, lp(6))
                c.addView(button(AppLang.t("🩺 عیب‌یابی دانلود (چرا دانلود نمی‌شود؟)", "🩺 Download diagnostics (why doesn't it download?)"), filled = false) { runDiagnostics() }, lp(4))
                c.addView(sw(AppLang.t("اگر بسته نصب نبود، خودکار دانلود شود", "Download a missing pack automatically"), TranslateSettings.autoDownload(this)) { TranslateSettings.setAutoDownload(this, it) }, lp(4))
                c.addView(sw(AppLang.t("دانلود فقط با Wi-Fi", "Download only on Wi-Fi"), TranslateSettings.wifiOnly(this)) { TranslateSettings.setWifiOnly(this, it) }, lp(2))
            }
            TEngineIds.MICROSOFT -> {
                c.addView(valueRow(AppLang.t("نشانی ورکر کلودفلر / سرور (خالی = سرویس رسمی Azure)", "Cloudflare Worker / server address (empty = official Azure)"), orNot(TranslateSettings.msUrl(this))) {
                    askText(AppLang.t("نشانی ورکر یا سرور", "Worker or server address"), "https://translate.your-name.workers.dev", TranslateSettings.msUrl(this)) { TranslateSettings.setMsUrl(this, it) }
                }, lp(6))
                c.addView(valueRow(AppLang.t("کلید Azure (با ورکر لازم نیست)", "Azure key (not needed with a worker)"), mask(TranslateSettings.msKey(this))) {
                    askText(AppLang.t("کلید Azure Translator", "Azure Translator key"), "KEY", "", secret = true) { TranslateSettings.setMsKey(this, it) }
                }, lp(6))
                c.addView(valueRow(AppLang.t("ناحیهٔ منبع Azure (مثلاً westeurope؛ برای منبع global خالی بگذارید)", "Azure resource region (e.g. westeurope; leave empty for a global resource)"), orNot(TranslateSettings.msRegion(this))) {
                    askText(AppLang.t("ناحیهٔ منبع", "Resource region"), "westeurope", TranslateSettings.msRegion(this)) { TranslateSettings.setMsRegion(this, it) }
                }, lp(6))
                c.addView(note(AppLang.t(
                    "مصرف تقریبی این ماه: ${TranslateUsage.month(this, TEngineIds.MICROSOFT)} از ${TranslateUsage.MS_FREE_MONTHLY} نویسهٔ سهمیهٔ رایگان (فقط ترجمه‌های همین گوشی شمرده می‌شود).",
                    "Approximate use this month: ${TranslateUsage.month(this, TEngineIds.MICROSOFT)} of the ${TranslateUsage.MS_FREE_MONTHLY}-character free quota (only translations from this phone are counted)."
                )), lp(4))
                c.addView(note(AppLang.t(
                    "فقط وقتی فعال می‌شود که کلید یا نشانی ورکر تنظیم شده باشد. نشانی باید https باشد. نمونهٔ آمادهٔ ورکر در پوشهٔ cloudflare-worker پروژه است.",
                    "It only activates once a key or a worker address is set. The address must be https. A ready-made worker is in the project's cloudflare-worker folder."
                )), lp(4))
            }
            TEngineIds.MYMEMORY -> {
                c.addView(valueRow(AppLang.t("ایمیل (اختیاری؛ سقف روزانه را بالاتر می‌برد)", "Email (optional; raises the daily limit)"), orNot(TranslateSettings.myMemoryEmail(this))) {
                    askText(AppLang.t("ایمیل MyMemory", "MyMemory email"), "name@example.com", TranslateSettings.myMemoryEmail(this)) { TranslateSettings.setMyMemoryEmail(this, it) }
                }, lp(6))
            }
            TEngineIds.LIBRE -> {
                c.addView(valueRow(AppLang.t("نشانی سرور (HTTPS)", "Server address (HTTPS)"), orNot(TranslateSettings.libreUrl(this))) {
                    askText(AppLang.t("نشانی سرور LibreTranslate", "LibreTranslate server address"), "https://translate.example.com", TranslateSettings.libreUrl(this)) { TranslateSettings.setLibreUrl(this, it) }
                }, lp(6))
                c.addView(valueRow(AppLang.t("کلید API (اگر سرور می‌خواهد)", "API key (if the server needs one)"), mask(TranslateSettings.libreKey(this))) {
                    askText(AppLang.t("کلید API", "API key"), "API key", "", secret = true) { TranslateSettings.setLibreKey(this, it) }
                }, lp(6))
            }
            TEngineIds.AI_CUSTOM -> {
                c.addView(button(AppLang.t("🧩 انتخاب سریع سرویس (پیش‌تنظیم)", "🧩 Quick service preset"), filled = false) { showAiPresets() }, lp(6))
                c.addView(valueRow(AppLang.t("نشانی API (پایهٔ سازگار با OpenAI)", "API base address (OpenAI-compatible)"), orNot(TranslateSettings.aiUrl(this))) {
                    askText(AppLang.t("نشانی API", "API address"), "https://api.openai.com/v1", TranslateSettings.aiUrl(this)) { TranslateSettings.setAiUrl(this, it) }
                }, lp(6))
                c.addView(valueRow(AppLang.t("نام مدل", "Model name"), orNot(TranslateSettings.aiModel(this))) {
                    askText(AppLang.t("نام مدل", "Model name"), "gpt-4o-mini", TranslateSettings.aiModel(this)) { TranslateSettings.setAiModel(this, it) }
                }, lp(6))
                c.addView(valueRow(AppLang.t("کلید API", "API key"), mask(TranslateSettings.aiKey(this))) {
                    askText(AppLang.t("کلید API", "API key"), "sk-…", "", secret = true) { TranslateSettings.setAiKey(this, it) }
                }, lp(6))
                c.addView(valueRow(AppLang.t("دستور اضافه برای مترجم (اختیاری)", "Extra instruction for the translator (optional)"), orNot(TranslateSettings.aiExtra(this))) {
                    askText(AppLang.t("دستور اضافه", "Extra instruction"), AppLang.t("مثلاً: لحن رسمی و نام‌های باستانی را آوانویسی کن", "e.g. use a formal tone and transliterate ancient names"), TranslateSettings.aiExtra(this)) { TranslateSettings.setAiExtra(this, it) }
                }, lp(6))
                c.addView(note(AppLang.t("کلید در حافظهٔ رمزنگاری‌شدهٔ گوشی می‌ماند و فقط به همان سرویس فرستاده می‌شود. برای سرور محلی (Ollama / LM Studio) آدرس باید HTTPS باشد یا اندروید اجازهٔ HTTP ساده نمی‌دهد.", "The key stays in the phone's encrypted storage and is sent only to that service. For a local server (Ollama / LM Studio) the address must be HTTPS, because Android blocks plain HTTP.")), lp(4))
            }
        }
        c.addView(button(AppLang.t("🧪 آزمایش این موتور", "🧪 Test this engine"), filled = false) { runTest(id) }, lp(6))
        return c
    }

    private fun showAiPresets() {
        val presets = listOf(
            Triple("OpenAI", "https://api.openai.com/v1", "gpt-4o-mini"),
            Triple("OpenRouter", "https://openrouter.ai/api/v1", "openai/gpt-4o-mini"),
            Triple("DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat"),
            Triple("Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.0-flash"),
            Triple("Ollama / LM Studio (" + AppLang.t("سرور خودتان", "your server") + ")", "https://your-server.example.com/v1", "llama3.1")
        )
        pick(AppLang.t("پیش‌تنظیم سرویس (نام مدل را با سرویس خودتان هماهنگ کنید)", "Service preset (match the model name to your service)"), presets.map { it.first }, -1) {
            TranslateSettings.setAiUrl(this, presets[it].second)
            TranslateSettings.setAiModel(this, presets[it].third)
            rebuild()
        }
    }

    private fun runTest(id: String) {
        toast(AppLang.t("در حال آزمایش…", "Testing…"))
        lifecycleScope.launch {
            val msg: String = try {
                val r = TranslateEngine.test(this@TranslateEngineActivity, id)
                "✔ " + AppLang.t("کار می‌کند", "Works") + " (${r.ms} ms)\n\n" + r.text
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                "✖ " + f.message + (if (f.details.isNotEmpty()) "\n\n" + f.details.joinToString("\n") else "")
            } catch (e: Throwable) {
                "✖ " + (e.message ?: e.javaClass.simpleName)
            }
            AlertDialog.Builder(this@TranslateEngineActivity)
                .setTitle(TEngineIds.title(id))
                .setMessage(msg)
                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                .showStyled()
        }
    }

    // ───────────────────────── بسته‌های آفلاین ML Kit ─────────────────────────

    private fun managePacks() {
        lifecycleScope.launch {
            val langs = TranslateLangs.offlinePackLanguages()
            val inst = MlKitEngine.installed()
            val labels = langs.map { it.name + " (" + it.code + ")" + if (it.code in inst) "  ✓" else "" }.toTypedArray()
            val checked = BooleanArray(langs.size) { langs[it].code in inst }
            val orig = checked.clone()
            AlertDialog.Builder(this@TranslateEngineActivity)
                .setTitle(AppLang.t("بسته‌های زبان آفلاین (تیک = نصب)", "Offline language packs (checked = installed)"))
                .setMultiChoiceItems(labels, checked) { _, i, c -> checked[i] = c }
                .setPositiveButton(AppLang.t("اعمال", "Apply")) { _, _ -> applyPacks(langs, orig, checked, inst) }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
    }

    private fun applyPacks(langs: List<TLang>, orig: BooleanArray, checked: BooleanArray, inst: Set<String>) {
        val get = ArrayList<String>()
        val del = ArrayList<String>()
        for (i in langs.indices) {
            if (checked[i] && !orig[i]) get.add(langs[i].code) else if (!checked[i] && orig[i]) del.add(langs[i].code)
        }
        // ترجمه بین دو زبان غیرانگلیسی از انگلیسی عبور می‌کند
        if (get.isNotEmpty() && "en" !in inst && "en" !in get) get.add(0, "en")
        if (get.isEmpty() && del.isEmpty()) return
        if (get.isEmpty()) {
            runPackJob(get, del, TranslateSettings.wifiOnly(this), emptyList())
            return
        }
        lifecycleScope.launch {
            val wifi = TranslateSettings.wifiOnly(this@TranslateEngineActivity)
            val pf = MlKitEngine.preflight(this@TranslateEngineActivity, wifi)
            if (pf.blockers.isNotEmpty()) {
                AlertDialog.Builder(this@TranslateEngineActivity)
                    .setTitle(AppLang.t("دانلود شروع نشد", "The download didn't start"))
                    .setMessage(pf.blockers.joinToString("\n"))
                    .setPositiveButton(AppLang.t("باشه", "OK"), null)
                    .showStyled()
                return@launch
            }
            if (pf.wifiBlocked) {
                AlertDialog.Builder(this@TranslateEngineActivity)
                    .setTitle(AppLang.t("گوشی روی داده موبایل است", "The phone is on mobile data"))
                    .setMessage(
                        AppLang.t(
                            "گزینهٔ «دانلود فقط با Wi-Fi» روشن است، پس ML Kit بدون هیچ پیامی منتظر Wi-Fi می‌ماند و نوار پیشرفتی دیده نمی‌شود (دلیل رایج دانلود نشدن). بستهٔ هر زبان حدود ۳۰ مگابایت است.\n\nهمین‌بار با داده موبایل دانلود شود؟",
                            "“Download only on Wi-Fi” is on, so ML Kit silently waits for Wi-Fi and no progress shows (a common reason downloads never start). Each language pack is about 30 MB.\n\nDownload over mobile data this once?"
                        )
                    )
                    .setPositiveButton(AppLang.t("با داده موبایل", "Use mobile data")) { _, _ -> runPackJob(get, del, false, pf.warnings) }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
                return@launch
            }
            runPackJob(get, del, wifi, pf.warnings)
        }
    }

    /** مجموع حجم پوشه‌های ML Kit در حافظهٔ برنامه (برآورد تقریبی پیشرفت؛ ML Kit خودش درصد نمی‌دهد). */
    private fun mlkitBytes(): Long {
        fun size(f: File): Long = if (f.isFile) f.length() else (f.listFiles()?.sumOf { size(it) } ?: 0L)
        var total = 0L
        val roots = listOfNotNull(noBackupFilesDir, filesDir, cacheDir, getExternalFilesDir(null))
        for (r in roots) r.listFiles()?.forEach { if (it.name.contains("mlkit", ignoreCase = true)) total += size(it) }
        return total
    }

    private fun runPackJob(get: List<String>, del: List<String>, wifiOnly: Boolean, warnings: List<String>) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(6))
        }
        val status = label("", 13f)
        val overall = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = get.size.coerceAtLeast(1) * 100
            progress = 0
        }
        val current = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true }
        val info = note("")
        if (warnings.isNotEmpty()) box.addView(note("⚠ " + warnings.joinToString("\n⚠ ")))
        box.addView(status, lp(6))
        if (get.isNotEmpty()) {
            box.addView(note(AppLang.t("کل بسته‌ها", "All packs")), lp(8))
            box.addView(overall)
            box.addView(note(AppLang.t("بستهٔ فعلی (ML Kit درصد دقیق نمی‌دهد)", "Current pack (ML Kit gives no exact percentage)")), lp(8))
            box.addView(current)
        }
        box.addView(info, lp(6))
        val dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("بسته‌های زبان", "Language packs"))
            .setView(ScrollView(this).apply { addView(box) })
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> packJob?.cancel() }
            .create()
        dlg.showStyled()
        packJob = lifecycleScope.launch {
            val failures = ArrayList<String>()
            var ok = 0
            var canceled = false
            val ticker = launch {
                val t0 = System.currentTimeMillis()
                val base = withContext(Dispatchers.IO) { mlkitBytes() }
                var grown = 0L
                var sec = 0
                while (true) {
                    delay(1000)
                    sec++
                    if (sec % 2 == 0) grown = (withContext(Dispatchers.IO) { mlkitBytes() } - base).coerceAtLeast(0)
                    info.text = "⏱ " + ((System.currentTimeMillis() - t0) / 1000) + "s" +
                        (if (grown > 0) "  ·  " + AppLang.t("حدود ", "about ") + String.format("%.1f", grown / 1048576.0) + " MB" else "")
                }
            }
            try {
                for ((n, code) in get.withIndex()) {
                    val nm = TranslateLangs.nameOf(code)
                    var err: String? = null
                    for (attempt in 1..2) {
                        status.text = AppLang.t("در حال دانلود ", "Downloading ") + nm + " (${n + 1}/${get.size})" +
                            (if (attempt > 1) "  —  " + AppLang.t("تلاش دوم", "retry") else "") +
                            (if (wifiOnly) "\n" + AppLang.t("(فقط Wi-Fi)", "(Wi-Fi only)") else "")
                        err = MlKitEngine.downloadDetailed(code, wifiOnly, 6 * 60_000L)
                        if (err == null) break
                    }
                    if (err == null) {
                        ok++
                        overall.progress = (n + 1) * 100
                    } else {
                        failures.add("$nm: $err")
                    }
                }
                for (code in del) {
                    status.text = AppLang.t("در حال حذف ", "Deleting ") + TranslateLangs.nameOf(code) + "…"
                    MlKitEngine.delete(code)
                }
            } catch (ce: CancellationException) {
                canceled = true
                throw ce
            } finally {
                ticker.cancel()
                if (!isFinishing && !isDestroyed) {
                dlg.dismiss()
                rebuild()
                val summary = AppLang.t("دانلود موفق: $ok، ناموفق: ${failures.size}، حذف‌شده: ${del.size}", "Downloaded: $ok, failed: ${failures.size}, deleted: ${del.size}") +
                    (if (canceled) "\n" + AppLang.t("(لغو شد)", "(canceled)") else "")
                if (failures.isEmpty()) {
                    toast(summary)
                } else {
                    AlertDialog.Builder(this@TranslateEngineActivity)
                        .setTitle(AppLang.t("برخی دانلودها ناموفق بود", "Some downloads failed"))
                        .setMessage(summary + "\n\n" + failures.joinToString("\n\n") + "\n\n" + AppLang.t("راه جایگزین: «🧩 بسته‌ها و فایل‌های زبان من» (فایل از گوشی / GitHub / Hugging Face).", "Alternative: “🧩 My packs and language files” (phone file / GitHub / Hugging Face)."))
                        .setPositiveButton(AppLang.t("باشه", "OK"), null)
                        .showStyled()
                }
                }
            }
        }
    }

    private fun runDiagnostics() {
        toast(AppLang.t("در حال بررسی…", "Checking…"))
        lifecycleScope.launch {
            val wifi = TranslateSettings.wifiOnly(this@TranslateEngineActivity)
            val pf = MlKitEngine.preflight(this@TranslateEngineActivity, wifi)
            val inst = MlKitEngine.installed()
            val sb = StringBuilder()
            for (b in pf.blockers) sb.append("✖ ").append(b).append("\n\n")
            if (pf.wifiBlocked) {
                sb.append("⚠ ").append(AppLang.t(
                    "«دانلود فقط با Wi-Fi» روشن است ولی گوشی روی داده موبایل است؛ در این حالت ML Kit بی‌صدا منتظر می‌ماند و هیچ پیشرفتی دیده نمی‌شود. به Wi-Fi وصل شوید یا آن گزینه را خاموش کنید.",
                    "“Download only on Wi-Fi” is on but the phone is on mobile data; ML Kit then waits silently and shows no progress. Connect to Wi-Fi or turn that option off."
                )).append("\n\n")
            }
            for (w in pf.warnings) sb.append("⚠ ").append(w).append("\n\n")
            if (pf.blockers.isEmpty() && !pf.wifiBlocked && pf.warnings.isEmpty()) {
                sb.append("✔ ").append(AppLang.t("اینترنت، فضای خالی و سرور گوگل مشکلی ندارند.", "Internet, free space and Google's server look fine.")).append("\n\n")
            }
            sb.append(AppLang.t("بسته‌های نصب‌شده: ", "Installed packs: ")).append(if (inst.isEmpty()) "—" else inst.sorted().joinToString(", "))
            AlertDialog.Builder(this@TranslateEngineActivity)
                .setTitle(AppLang.t("عیب‌یابی دانلود", "Download diagnostics"))
                .setMessage(sb.toString())
                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                .showStyled()
        }
    }

    // ───────────────────────── ترتیب موتورها ─────────────────────────

    private fun showOrderDialog() {
        val cur = TranslateSettings.order(this).toMutableList()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }
        fun render() {
            box.removeAllViews()
            for ((i, id) in cur.withIndex()) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(label("${i + 1}. " + TEngineIds.title(id), 13f), LinearLayout.LayoutParams(0, -2, 1f))
                fun arrow(t: String, delta: Int) = label(t, 20f, bold = true).apply {
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    setOnClickListener {
                        val j = i + delta
                        if (j in cur.indices) {
                            cur.removeAt(i)
                            cur.add(j, id)
                            render()
                        }
                    }
                }
                row.addView(arrow("▲", -1))
                row.addView(arrow("▼", 1))
                box.addView(row, lp(2))
            }
        }
        render()
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("ترتیب موتورها (بالاتر = زودتر)", "Engine order (higher = earlier)"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                TranslateSettings.setOrder(this, cur)
                rebuild()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ───────────────────────── جاهای استفاده ─────────────────────────

    private fun buildPlaces() {
        add(header(AppLang.t("🌐 جاهایی که آیکون ترجمه دارند", "🌐 Where the translate icon appears")), 16)
        add(note(AppLang.t("برای هر بخش می‌توانید آیکون را خاموش کنید یا زبان مقصد جداگانه بدهید. تغییرها با باز شدن دوبارهٔ همان صفحه اعمال می‌شود.", "For each part you can turn the icon off or give it its own target language. Changes apply when that screen is opened again.")), 2)
        for (pl in TranslateSettings.PLACES) {
            val c = card()
            c.addView(sw(pl.title, TranslateSettings.placeEnabled(this, pl.id)) { TranslateSettings.setPlaceEnabled(this, pl.id, it) })
            val own = TranslateSettings.placeTarget(this, pl.id)
            c.addView(button(
                AppLang.t("زبان مقصد: ", "Target: ") + if (own.isBlank()) AppLang.t("پیش‌فرض کلی", "global default") else TranslateLangs.nameOf(own),
                filled = false
            ) {
                val codes = TranslateLangs.targetCodes()
                val items = listOf(AppLang.t("پیش‌فرض کلی", "Global default")) + codes.map { TranslateLangs.nameOf(it) }
                pick(pl.title, items, if (own.isBlank()) 0 else codes.indexOf(own) + 1) {
                    TranslateSettings.setPlaceTarget(this, pl.id, if (it == 0) "" else codes[it - 1])
                    rebuild()
                }
            }, lp(4))
            val pp = TranslateSettings.placePopup(this, pl.id)
            val ppTitles = listOf(AppLang.t("پیش‌فرض کلی", "Global default"), AppLang.t("پنجره روشن", "Window on"), AppLang.t("مستقیم (بدون پنجره)", "Direct (no window)"))
            c.addView(button(AppLang.t("پنجرهٔ ترجمه: ", "Translation window: ") + ppTitles[when (pp) { "1" -> 1; "0" -> 2; else -> 0 }], filled = false) {
                pick(pl.title, ppTitles, when (pp) { "1" -> 1; "0" -> 2; else -> 0 }) {
                    TranslateSettings.setPlacePopup(this, pl.id, when (it) { 1 -> "1"; 2 -> "0"; else -> "" })
                    rebuild()
                }
            }, lp(4))
            add(c, 6)
        }
    }

    // ───────────────────────── تاریخچه و بازنشانی ─────────────────────────

    private fun buildData() {
        add(header(AppLang.t("🗂 تاریخچه و داده‌ها", "🗂 History and data")), 16)
        add(button(AppLang.t("📜 تاریخچه و ⭐ علاقه‌مندی‌ها (${TranslateHistory.count(this)})", "📜 History and ⭐ favorites (${TranslateHistory.count(this)})"), filled = false) { showHistory() })
        add(button(AppLang.t("🧹 پاک کردن تاریخچه (⭐ و اصلاح‌های من می‌مانند)", "🧹 Clear history (⭐ and my corrections stay)"), filled = false) {
            TranslateHistory.clear(this, keepImportant = true)
            toast(AppLang.t("تاریخچه پاک شد.", "History cleared."))
            rebuild()
        })
        add(button(AppLang.t("♻ بازگشت تنظیمات به پیش‌فرض", "♻ Reset settings to default"), filled = false) {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("همهٔ تنظیمات موتور ترجمه به پیش‌فرض برمی‌گردد (آدرس‌ها و کلیدها می‌مانند). ادامه؟", "All translation-engine settings return to default (addresses and keys stay). Continue?"))
                .setPositiveButton(AppLang.t("بله", "Yes")) { _, _ ->
                    TranslateSettings.resetAll(this)
                    rebuild()
                }
                .setNegativeButton(AppLang.t("خیر", "No"), null)
                .showStyled()
        })
    }

    private fun showHistory() {
        var onlyFav = false
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var dlg: AlertDialog? = null
        fun render() {
            list.removeAllViews()
            val items = TranslateHistory.all(this).filter { !onlyFav || it.fav }.take(150)
            if (items.isEmpty()) list.addView(note(AppLang.t("چیزی نیست.", "Nothing here.")))
            for (e in items) {
                val c = card()
                c.addView(label(e.src.take(140), 13f, bold = true))
                c.addView(label(e.out.take(180), 12.5f, secondary = true), lp(2))
                c.addView(
                    note(
                        (if (e.fav) "⭐ " else "") + (if (e.user) "✏ " else "") +
                            TranslateLangs.nameOf(e.from) + " → " + TranslateLangs.nameOf(e.to)
                    ),
                    lp(2)
                )
                c.setOnClickListener {
                    pad?.showEntry(e)
                    scroll.smoothScrollTo(0, 0)
                    dlg?.dismiss()
                }
                c.setOnLongClickListener {
                    pick(AppLang.t("این مورد", "This entry"), listOf(
                        if (e.fav) AppLang.t("برداشتن ⭐", "Remove ⭐") else AppLang.t("⭐ علاقه‌مندی", "⭐ Favorite"),
                        AppLang.t("🗑 حذف", "🗑 Delete")
                    ), -1) { which ->
                        if (which == 0) TranslateHistory.setFav(this, e, !e.fav) else TranslateHistory.remove(this, e)
                        render()
                    }
                    true
                }
                list.addView(c, lp(6))
            }
        }
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
        }
        outer.addView(sw(AppLang.t("فقط ⭐ علاقه‌مندی‌ها", "Only ⭐ favorites"), false) {
            onlyFav = it
            render()
        })
        outer.addView(note(AppLang.t("لمس: نمایش در مترجم · نگه‌داشتن: ⭐ یا حذف", "Tap: show in the translator · hold: ⭐ or delete")), lp(2))
        outer.addView(list, lp(6))
        render()
        dlg = AlertDialog.Builder(this)
            .setTitle(AppLang.t("📜 تاریخچه", "📜 History"))
            .setView(ScrollView(this).apply { addView(outer) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dlg.showStyled()
    }

    private fun showHelp() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("راهنمای موتور ترجمه", "Translation engine help"))
            .setMessage(
                AppLang.t(
                    "• آیکون 🌐 در تالار، نظرها، پیام‌های ذخیره‌شده، افزودن واژه، ویرایشگر اصلی و… متن انتخاب‌شده (وگرنه همهٔ متن) را ترجمه می‌کند؛ ضربهٔ طولانی روی آیکون، مترجم کامل را باز می‌کند.\n" +
                        "• ترتیب پیش‌فرض: دیکشنری‌های برنامه ‹ ML Kit آفلاین ‹ MyMemory ‹ سرور شما ‹ هوش مصنوعی. اولین موتور موفق جواب می‌دهد.\n" +
                        "• متن به خط باستانی خودکار با دیکشنری‌های دبیره‌ها ترجمه می‌شود.\n" +
                        "• «مقایسهٔ موتورها» همهٔ موتورهای روشن را هم‌زمان اجرا می‌کند و می‌توانید بهترین ترجمه را برای همیشه ذخیره کنید.\n" +
                        "• «اصلاح ترجمه» ترجمهٔ شما را برای همان متن ذخیره می‌کند و دفعهٔ بعد اولویت دارد.\n" +
                        "• «بسته‌ها و فایل‌های زبان من» فایل دیکشنری/زبان را از گوشی یا GitHub و Hugging Face می‌گیرد و آفلاین ترجمه می‌دهد.\n" +
                        "• اگر دانلود ML Kit پیش نمی‌رود، «🩺 عیب‌یابی دانلود» دلیلش را نشان می‌دهد (معمولاً «فقط Wi-Fi» یا دسترسی نداشتن به سرور گوگل).\n" +
                        "• ادمین اصلی می‌تواند ترجمهٔ هوش مصنوعی برنامه و افزودن بسته را برای همه خاموش کند.",
                    "• The 🌐 icon in the forum, comments, saved messages, add-word, the main editor and more translates the selected text (or all of it); long-press the icon to open the full translator.\n" +
                        "• Default order: app dictionaries ‹ offline ML Kit ‹ MyMemory ‹ your server ‹ AI. The first engine that succeeds answers.\n" +
                        "• Text in an ancient script is translated automatically with the script dictionaries.\n" +
                        "• “Compare engines” runs all enabled engines at once and lets you keep the best translation permanently.\n" +
                        "• “Correct” saves your translation for that exact text and it takes priority next time.\n" +
                        "• “My packs and language files” takes dictionary/language files from the phone or GitHub and Hugging Face and translates offline.\n" +
                        "• If an ML Kit download doesn't progress, “🩺 Download diagnostics” shows why (usually “Wi-Fi only” or Google's server being unreachable).\n" +
                        "• The main admin can turn app AI translation and pack adding off for everyone."
                )
            )
            .setPositiveButton(AppLang.t("باشه", "OK"), null)
            .showStyled()
    }
}
