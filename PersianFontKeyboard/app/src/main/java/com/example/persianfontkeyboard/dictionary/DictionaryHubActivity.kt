package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** صفحهٔ اصلی «فرهنگ واژگان». */
class DictionaryHubActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private lateinit var accountCard: LinearLayout

    override fun screenTitle(): String = AppLang.t("فرهنگ واژگان", "Dictionary")

    private var notifySwitch: androidx.appcompat.widget.SwitchCompat? = null

    private val notifPermission =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) {
                DictionaryNotifications.setEnabled(this, true)
            } else {
                toast(AppLang.t("بدون اجازهٔ اعلان نمی‌توان اعلان فرستاد.", "Notifications can't be sent without notification permission."))
                notifySwitch?.isChecked = false
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        accountCard = card()
        content.addView(accountCard, lp())

        fun tile(icon: String, title: String, sub: String, soon: Boolean = false, go: () -> Unit) {
            val c = card()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            row.addView(label(icon, 24f), LinearLayout.LayoutParams(dp(44), -2))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(label(title + if (soon) AppLang.t("  (به‌زودی)", "  (coming soon)") else "", 15f, bold = true))
            col.addView(label(sub, 11.5f, secondary = true), lp(2))
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row)
            c.setOnClickListener {
                if (soon) toast(AppLang.t("«$title» در نسخهٔ بعدی اضافه می‌شود.", "“$title” will be added in the next version.")) else go()
            }
            c.alpha = if (soon) 0.6f else 1f
            content.addView(c, lp(8))
        }

        tile("🔍", AppLang.t("جستجوی واژگان", "Word search"), AppLang.t("جستجو با خط باستانی، فارسی، انگلیسی یا آوانگاری", "Search by ancient script, Persian, English or transcription")) {
            startActivity(Intent(this, WordSearchActivity::class.java))
        }
        tile("💬", AppLang.t("ارسال نظر برای واژگان", "Send a comment on words"), AppLang.t("برای هر واژه نظر بنویسید، پاسخ دهید، ویرایش یا حذف کنید و تازه‌ترین نظرها را ببینید", "Write a comment on any word, reply, edit or delete, and see the latest comments")) {
            startActivity(Intent(this, CommentsHubActivity::class.java))
        }
        tile("🗨", AppLang.t("تالار گفتگو", "Public forum"), AppLang.t("چت عمومی لحظه‌ای با کاربران و Claude؛ پاسخ به پیام‌ها، واکنش، @منشن و نمایهٔ کاربران", "Real-time public chat with users and Claude; replies, reactions, @mentions and user profiles")) {
            startActivity(Intent(this, TalarActivity::class.java))
        }
        tile("📡", AppLang.t("تالار عمومی آفلاین", "Offline public hall"), AppLang.t("چت گروهی بدون اینترنت با گوشی‌های اطراف از راه بلوتوث و وای‌فای دایرکت؛ پیام‌ها از گوشی‌های میانی هم عبور می‌کنند", "Group chat with nearby phones without internet over Bluetooth and Wi-Fi Direct; messages hop through intermediate phones")) {
            startActivity(Intent(this, OfflineTalarActivity::class.java))
        }
        tile("🔖", AppLang.t("پیام‌های ذخیره‌شدهٔ من", "My saved messages"), AppLang.t("چت خصوصی با خودتان: یادداشت بنویسید و پیام‌های تالار گفتگو را به آن فروارد کنید", "A private chat with yourself: write notes and forward forum messages to it")) {
            startActivity(Intent(this, SavedMessagesActivity::class.java))
        }
        tile("📷", AppLang.t("ترجمه با واقعیت افزوده (AR)", "Augmented reality (AR) translation"), AppLang.t("دوربین را روی حروف، واژه‌ها یا کتیبه بگیرید؛ ترجمه همان لحظه روی تصویر می‌آید", "Point the camera at letters, words or an inscription; the translation appears on the image instantly")) {
            startActivity(Intent(this, ArTranslateActivity::class.java))
        }
        tile("🥽", AppLang.t("تالار کتیبه‌ها (VR)", "Inscription hall (VR)"), AppLang.t("در یک کتابخانهٔ باستانی سه‌بعدی راه بروید و کتیبه‌ها را از نزدیک بخوانید؛ برای گوشی، عینک گوشی‌محور و هدست‌ها", "Walk through a 3D ancient library and read inscriptions up close; for phones, phone-based headsets and standalone headsets")) {
            startActivity(Intent(this, VrLobbyActivity::class.java))
        }
        tile("🗿", AppLang.t("جستجو با عکس کتیبه", "Search by inscription photo"), AppLang.t("عکس کتیبه را بدهید؛ نشانه‌ها خوانده می‌شوند و واژه‌های نزدیک پیشنهاد می‌شوند (با انتخاب منبع و یادگیری)", "Give an inscription photo; the signs are read and nearby words are suggested (with source choice and learning)")) {
            startActivity(
                Intent(this, InscriptionSearchActivity::class.java)
                    .putExtra(InscriptionSearchActivity.EXTRA_MODE, ScanFeature.INSCRIPTION_SEARCH.key)
            )
        }
        tile("💡", AppLang.t("پیشنهاد واژه هنگام تایپ", "Word suggestions while typing"), AppLang.t("نوار پیشنهاد (همراه معنی) بالای کیبورد اپ؛ روشن یا خاموش", "A suggestion bar (with meaning) above the app keyboard; on or off")) {
            val on = KeyboardSuggest.enabled(this)
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(AppLang.t("پیشنهاد واژه هنگام تایپ", "Word suggestions while typing"))
                .setSingleChoiceItems(arrayOf(AppLang.t("روشن", "On"), AppLang.t("خاموش", "Off")), if (on) 0 else 1) { d, i ->
                    KeyboardSuggest.setEnabled(this, i == 0)
                    d.dismiss()
                    toast(if (i == 0) AppLang.t("پیشنهاد واژه روشن شد.", "Word suggestions turned on.") else AppLang.t("پیشنهاد واژه خاموش شد.", "Word suggestions turned off."))
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
        tile("⬇️", AppLang.t("دانلود دیکشنری", "Download dictionary"), AppLang.t("دریافت دیکشنری‌های آماده برای استفادهٔ آفلاین", "Get ready-made dictionaries for offline use")) {
            startActivity(Intent(this, DownloadActivity::class.java))
        }
        tile("📚", AppLang.t("دیکشنری‌های من", "My dictionaries"), AppLang.t("رسمی، شخصی، واردشده و اشتراکی", "Official, personal, imported and shared")) {
            startActivity(Intent(this, MyDictionariesActivity::class.java))
        }
        tile("🌐", AppLang.t("لیست زبان‌ها", "Language list"), AppLang.t("زبان‌های باستانی و امروزی ایران و خاور نزدیک", "Ancient and modern languages of Iran and the Near East")) {
            startActivity(Intent(this, LanguagesActivity::class.java))
        }
        tile("📖", AppLang.t("کتابخانه اپلیکیشن", "App library"), AppLang.t("مطالعهٔ کتاب‌ها و جزوه‌های PDF دبیره‌ها با هایلایت مجازی و ذخیرهٔ آخرین صفحه", "Read PDF books and booklets of the scripts with virtual highlight and last-page saving")) {
            startActivity(com.example.persianfontkeyboard.library.presentation.LibraryActivity.intent(this))
        }
        tile("⚡", AppLang.t("واژگان سریع ذخیره‌شده", "Saved quick words"), AppLang.t("واژه‌هایی که با تایپ کشیدنی ذخیره شده‌اند؛ تکمیل و ثبت در دیکشنری من", "Words saved with swipe typing; complete them and record them in my dictionary")) {
            startActivity(Intent(this, QuickWordsActivity::class.java))
        }
        tile("✍", AppLang.t("دست‌خط‌های سریع ذخیره‌شده", "Saved quick handwritings"), AppLang.t("هر واژه‌ای که با دست‌خط نوشته‌اید؛ منبعی برای دست‌خط واژه‌ها هنگام ساخت و ویرایش و برای پیشنهاد واژه", "Every word you wrote by hand; a source of handwriting for words when creating and editing and for word suggestions")) {
            startActivity(Intent(this, com.example.persianfontkeyboard.handwriting.HandwritingQuickActivity::class.java))
        }
        tile("➕", AppLang.t("ساخت دیکشنری جدید", "Create a new dictionary"), AppLang.t("دیکشنری شخصی خودتان را بسازید و واژه اضافه کنید", "Create your own personal dictionary and add words")) {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_CREATE)
            )
        }
        tile("📄", AppLang.t("ساخت PDF", "Create PDF"), AppLang.t("خروجی PDF با ستون دبیرهٔ ایرانی و QR نسخهٔ زنده", "PDF output with an Iranian-script column and a QR for the live version")) {
            startActivity(Intent(this, PdfExportActivity::class.java))
        }
        tile("📤", AppLang.t("ارسال‌های من", "My submissions"), AppLang.t("صف ارسال، وضعیت تأیید و دلیل رد واژه‌ها", "Submission queue, approval status and the reason for rejected words")) {
            startActivity(Intent(this, MySubmissionsActivity::class.java))
        }
        tile("⭐", AppLang.t("علاقه‌مندی‌ها", "Favorites"), AppLang.t("واژه‌هایی که نشان کرده‌اید", "Words you've marked")) {
            startActivity(
                Intent(this, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_FAV_ONLY, true)
            )
        }
        tile("🎓", AppLang.t("تمرین و یادگیری", "Practice and learning"), AppLang.t("فلش‌کارت با مرور فاصله‌دار، آزمون و تمرین ترجمه", "Flashcards with spaced review, quizzes and translation practice")) {
            startActivity(Intent(this, StudyActivity::class.java))
        }
        tile("🏅", AppLang.t("آمار و نشان‌های من", "My statistics and badges"), AppLang.t("تعداد واژه‌ها، رتبه، نشان‌ها و جدول برترین‌ها", "Number of words, rank, badges and the leaderboard")) {
            startActivity(Intent(this, MyStatsActivity::class.java))
        }
        tile("📷", AppLang.t("اسکن QR / ورود با لینک", "Scan QR / sign in with link"), AppLang.t("دریافت دیکشنری با QR، لینک مستقیم یا تصویر QR", "Get a dictionary with a QR, a direct link or a QR image")) {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_LINK_MENU)
            )
        }
        tile("🎙", AppLang.t("ضبط گروهی صدا", "Batch audio recording"), AppLang.t("واژه‌های بی‌صدای یک دیکشنری را پشت‌سرهم و با یک دکمه صداگذاری کنید", "Voice the silent words of a dictionary one after another with a single button")) {
            startActivity(Intent(this, BatchRecordActivity::class.java))
        }
        tile("🔊", AppLang.t("واژه‌های دارای صدا", "Words with audio"), AppLang.t("فقط تلفظ‌های ضبط‌شده را مرور کنید یا پشت‌سرهم گوش دهید", "Only review the recorded pronunciations or listen to them one after another")) {
            startActivity(
                Intent(this, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_VOICE_ONLY, true)
            )
        }
        tile("🧩", AppLang.t("ادغام و واژه‌های تکراری", "Merge and duplicate words"), AppLang.t("ادغام دو دیکشنری و پیدا کردن واژه‌های تکراری با پیشنهاد حذف یا ادغام", "Merge two dictionaries and find duplicate words with a delete or merge suggestion")) {
            startActivity(Intent(this, DictionaryMergeActivity::class.java))
        }
        tile("🗣", AppLang.t("موتور گفتار", "Speech engine"), AppLang.t("تغییر صدا، سرعت و زبان تلفظ ماشینی واژه‌ها", "Change the voice, speed and language of the machine pronunciation of words")) {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }
        tile("🎤", AppLang.t("موتور تبدیل صدا به متن", "Speech-to-text engine"), AppLang.t("واژه را بگویید تا متنش نوشته شود؛ با صدای دیکشنری‌ها، مدل، موتور گفتار و هوش مصنوعی", "Say a word and its text is written; using the dictionary voices, a model, the speech engine and AI")) {
            startActivity(Intent(this, SttEngineActivity::class.java))
        }
        tile("🌐", AppLang.t("موتور ترجمه", "Translation engine"), AppLang.t("ترجمهٔ آفلاین و آنلاین با دیکشنری‌ها، ML Kit، سرور شخصی و هوش مصنوعی؛ آیکون ترجمه در همهٔ بخش‌ها با همین تنظیمات", "Offline and online translation with the dictionaries, ML Kit, a personal server and AI; the translate icon everywhere follows these settings")) {
            startActivity(Intent(this, com.example.persianfontkeyboard.translate.TranslateEngineActivity::class.java))
        }
        tile("💾", AppLang.t("ذخیره / دریافت از حافظه", "Save / import from storage"), AppLang.t("ورود و خروجی فایل JSON، CSV، Excel (XLSX)، Word (DOCX) و SQLite", "JSON, CSV, Excel (XLSX), Word (DOCX) and SQLite file import and export")) {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_STORAGE)
            )
        }
        addNotifySwitch()
        content.addView(button(AppLang.t("سیاست حریم خصوصی", "Privacy policy"), filled = false) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, lp(16))
        content.addView(button(AppLang.t("تنظیمات تیک واژه‌ها (درست ✓ / خطا ✗)", "Word tick settings (correct ✓ / wrong ✗)"), filled = false) {
            com.example.persianfontkeyboard.wordgame.ui.WordMarkSettingsDialog.show(this)
        }, lp(8))
    }

    private fun addNotifySwitch() {
        val sw = androidx.appcompat.widget.SwitchCompat(this).apply {
            text = AppLang.t("اعلان‌های فرهنگ واژگان (نتیجهٔ بررسی واژه‌ها، دیکشنری جدید، نسخهٔ تازه)", "Dictionary notifications (word check results, new dictionary, new version)")
            textSize = 12.5f
            setTextColor(textColor())
            isChecked = DictionaryNotifications.isEnabled(this@DictionaryHubActivity)
            setOnCheckedChangeListener { _, on ->
                if (!on) {
                    DictionaryNotifications.setEnabled(this@DictionaryHubActivity, false)
                } else if (android.os.Build.VERSION.SDK_INT >= 33 &&
                    androidx.core.content.ContextCompat.checkSelfPermission(
                        this@DictionaryHubActivity, android.Manifest.permission.POST_NOTIFICATIONS
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    DictionaryNotifications.setEnabled(this@DictionaryHubActivity, true)
                }
            }
        }
        notifySwitch = sw
        content.addView(sw, lp(16))
        content.addView(
            label(AppLang.t("بررسی هر چند ساعت یک‌بار و فقط با اینترنت انجام می‌شود.", "The check runs every few hours and only with internet."), 10.5f, secondary = true),
            lp(2)
        )
    }

    override fun onResume() {
        super.onResume()
        refreshAccount()
        // کاربرانی که از قبل وارد بوده‌اند هم توکن FCM می‌گیرند (حداکثر روزی یک‌بار)
        AuthRepository.registerForPushInBackground(this)
        if (SyncQueue.pendingCount(this) > 0) SyncQueue.schedule(this)
        lifecycleScope.launch { runSafely { LanguageCatalog.refresh(this@DictionaryHubActivity) } }
        lifecycleScope.launch {
            val r = DictionaryRepository.get(this@DictionaryHubActivity)
            r.ensureSeeded()
            runSafely { r.cleanupAudio() }
        }
    }

    private fun refreshAccount() {
        accountCard.removeAllViews()
        accountCard.setOnClickListener { startActivity(Intent(this, AuthActivity::class.java)) }
        if (AuthRepository.isSignedIn()) {
            accountCard.addView(label("👤 ${AuthRepository.displayName()}", 14f, bold = true))
            accountCard.addView(label(AppLang.t("برای مدیریت حساب لمس کنید", "Tap to manage your account"), 11f, secondary = true), lp(2))
            val handleLabel = label("", 12.5f, bold = true, secondary = true)
            accountCard.addView(handleLabel, lp(2))
            lifecycleScope.launch {
                val h = runSafely { ProfileRepository.currentHandle() }.getOrDefault("")
                if (h.isNotBlank()) handleLabel.text = "@$h"
            }
            accountCard.addView(button(AppLang.t("👤 پروفایل و آیدی اختصاصی من", "👤 My profile and personal ID"), filled = false) {
                startActivity(Intent(this@DictionaryHubActivity, ProfileEditActivity::class.java))
            }, lp(6))
            lifecycleScope.launch {
                // پیام‌های نخوانده‌ٔ صندوق ورودی
                val uid = AuthRepository.currentUser()?.uid.orEmpty()
                val unread = runSafely { NotificationRepository.unreadCount(uid) }.getOrNull() ?: 0L
                if (unread > 0) {
                    accountCard.addView(
                        button(AppLang.t("📬 صندوق ورودی ($unread نخوانده)", "📬 Inbox ($unread unread)")) {
                            startActivity(Intent(this@DictionaryHubActivity, InboxActivity::class.java))
                        },
                        lp(8)
                    )
                }
                if (AuthRepository.isAdmin()) {
                    accountCard.addView(
                        button(AppLang.t("پنل ادمین", "Admin panel")) {
                            startActivity(Intent(this@DictionaryHubActivity, AdminPanelActivity::class.java))
                        },
                        lp(8)
                    )
                }
            }
        } else {
            accountCard.addView(label(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up"), 14f, bold = true))
            accountCard.addView(
                label(AppLang.t("برای ارسال واژه به فضای عمومی لازم است؛ جستجو بدون ورود هم کار می‌کند.", "Needed to send words to the public space; search works without signing in."), 11f, secondary = true),
                lp(2)
            )
        }
    }
}
