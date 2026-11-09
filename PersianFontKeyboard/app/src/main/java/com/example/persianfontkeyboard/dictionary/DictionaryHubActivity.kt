package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/** صفحهٔ اصلی «فرهنگ واژگان». */
class DictionaryHubActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private lateinit var accountCard: LinearLayout

    override fun screenTitle(): String = "فرهنگ واژگان"

    private var notifySwitch: androidx.appcompat.widget.SwitchCompat? = null

    private val notifPermission =
        registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) {
                DictionaryNotifications.setEnabled(this, true)
            } else {
                toast("بدون اجازهٔ اعلان نمی‌توان اعلان فرستاد.")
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
            col.addView(label(title + if (soon) "  (به‌زودی)" else "", 15f, bold = true))
            col.addView(label(sub, 11.5f, secondary = true), lp(2))
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row)
            c.setOnClickListener {
                if (soon) toast("«$title» در نسخهٔ بعدی اضافه می‌شود.") else go()
            }
            c.alpha = if (soon) 0.6f else 1f
            content.addView(c, lp(8))
        }

        tile("🔍", "جستجوی واژگان", "جستجو با خط باستانی، فارسی، انگلیسی یا آوانگاری") {
            startActivity(Intent(this, WordSearchActivity::class.java))
        }
        tile("💬", "ارسال نظر برای واژگان", "برای هر واژه نظر بنویسید، پاسخ دهید، ویرایش یا حذف کنید و تازه‌ترین نظرها را ببینید") {
            startActivity(Intent(this, CommentsHubActivity::class.java))
        }
        tile("🗨", "تالار گفتگو", "چت عمومی لحظه‌ای با کاربران و Claude؛ پاسخ به پیام‌ها، واکنش، @منشن و نمایهٔ کاربران") {
            startActivity(Intent(this, TalarActivity::class.java))
        }
        tile("📷", "ترجمه با واقعیت افزوده (AR)", "دوربین را روی حروف، واژه‌ها یا کتیبه بگیرید؛ ترجمه همان لحظه روی تصویر می‌آید") {
            startActivity(Intent(this, ArTranslateActivity::class.java))
        }
        tile("🗿", "جستجو با عکس کتیبه", "عکس کتیبه را بدهید؛ نشانه‌ها خوانده می‌شوند و واژه‌های نزدیک پیشنهاد می‌شوند (با انتخاب منبع و یادگیری)") {
            startActivity(
                Intent(this, InscriptionSearchActivity::class.java)
                    .putExtra(InscriptionSearchActivity.EXTRA_MODE, ScanFeature.INSCRIPTION_SEARCH.key)
            )
        }
        tile("💡", "پیشنهاد واژه هنگام تایپ", "نوار پیشنهاد (همراه معنی) بالای کیبورد اپ؛ روشن یا خاموش") {
            val on = KeyboardSuggest.enabled(this)
            androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("پیشنهاد واژه هنگام تایپ")
                .setSingleChoiceItems(arrayOf("روشن", "خاموش"), if (on) 0 else 1) { d, i ->
                    KeyboardSuggest.setEnabled(this, i == 0)
                    d.dismiss()
                    toast(if (i == 0) "پیشنهاد واژه روشن شد." else "پیشنهاد واژه خاموش شد.")
                }
                .setNegativeButton("بستن", null)
                .showStyled()
        }
        tile("⬇️", "دانلود دیکشنری", "دریافت دیکشنری‌های آماده برای استفادهٔ آفلاین") {
            startActivity(Intent(this, DownloadActivity::class.java))
        }
        tile("📚", "دیکشنری‌های من", "رسمی، شخصی، واردشده و اشتراکی") {
            startActivity(Intent(this, MyDictionariesActivity::class.java))
        }
        tile("🌐", "لیست زبان‌ها", "زبان‌های باستانی و امروزی ایران و خاور نزدیک") {
            startActivity(Intent(this, LanguagesActivity::class.java))
        }
        tile("📖", "کتابخانه اپلیکیشن", "مطالعهٔ کتاب‌ها و جزوه‌های PDF دبیره‌ها با هایلایت مجازی و ذخیرهٔ آخرین صفحه") {
            startActivity(com.example.persianfontkeyboard.library.presentation.LibraryActivity.intent(this))
        }
        tile("⚡", "واژگان سریع ذخیره‌شده", "واژه‌هایی که با تایپ کشیدنی ذخیره شده‌اند؛ تکمیل و ثبت در دیکشنری من") {
            startActivity(Intent(this, QuickWordsActivity::class.java))
        }
        tile("➕", "ساخت دیکشنری جدید", "دیکشنری شخصی خودتان را بسازید و واژه اضافه کنید") {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_CREATE)
            )
        }
        tile("📄", "ساخت PDF", "خروجی PDF با ستون دبیرهٔ ایرانی و QR نسخهٔ زنده") {
            startActivity(Intent(this, PdfExportActivity::class.java))
        }
        tile("📤", "ارسال‌های من", "صف ارسال، وضعیت تأیید و دلیل رد واژه‌ها") {
            startActivity(Intent(this, MySubmissionsActivity::class.java))
        }
        tile("⭐", "علاقه‌مندی‌ها", "واژه‌هایی که نشان کرده‌اید") {
            startActivity(
                Intent(this, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_FAV_ONLY, true)
            )
        }
        tile("🎓", "تمرین و یادگیری", "فلش‌کارت با مرور فاصله‌دار، آزمون و تمرین ترجمه") {
            startActivity(Intent(this, StudyActivity::class.java))
        }
        tile("🏅", "آمار و نشان‌های من", "تعداد واژه‌ها، رتبه، نشان‌ها و جدول برترین‌ها") {
            startActivity(Intent(this, MyStatsActivity::class.java))
        }
        tile("📷", "اسکن QR / ورود با لینک", "دریافت دیکشنری با QR، لینک مستقیم یا تصویر QR") {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_LINK_MENU)
            )
        }
        tile("🎙", "ضبط گروهی صدا", "واژه‌های بی‌صدای یک دیکشنری را پشت‌سرهم و با یک دکمه صداگذاری کنید") {
            startActivity(Intent(this, BatchRecordActivity::class.java))
        }
        tile("🔊", "واژه‌های دارای صدا", "فقط تلفظ‌های ضبط‌شده را مرور کنید یا پشت‌سرهم گوش دهید") {
            startActivity(
                Intent(this, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_VOICE_ONLY, true)
            )
        }
        tile("🧩", "ادغام و واژه‌های تکراری", "ادغام دو دیکشنری و پیدا کردن واژه‌های تکراری با پیشنهاد حذف یا ادغام") {
            startActivity(Intent(this, DictionaryMergeActivity::class.java))
        }
        tile("🗣", "موتور گفتار", "تغییر صدا، سرعت و زبان تلفظ ماشینی واژه‌ها") {
            startActivity(Intent(this, SpeechEngineActivity::class.java))
        }
        tile("💾", "ذخیره / دریافت از حافظه", "ورود و خروجی فایل JSON و CSV") {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_IMPORT)
            )
        }
        addNotifySwitch()
        content.addView(button("سیاست حریم خصوصی", filled = false) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, lp(16))
        content.addView(button("تنظیمات تیک واژه‌ها (درست ✓ / خطا ✗)", filled = false) {
            com.example.persianfontkeyboard.wordgame.ui.WordMarkSettingsDialog.show(this)
        }, lp(8))
    }

    private fun addNotifySwitch() {
        val sw = androidx.appcompat.widget.SwitchCompat(this).apply {
            text = "اعلان‌های فرهنگ واژگان (نتیجهٔ بررسی واژه‌ها، دیکشنری جدید، نسخهٔ تازه)"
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
            label("بررسی هر چند ساعت یک‌بار و فقط با اینترنت انجام می‌شود.", 10.5f, secondary = true),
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
            accountCard.addView(label("برای مدیریت حساب لمس کنید", 11f, secondary = true), lp(2))
            val handleLabel = label("", 12.5f, bold = true, secondary = true)
            accountCard.addView(handleLabel, lp(2))
            lifecycleScope.launch {
                val h = runSafely { ProfileRepository.currentHandle() }.getOrDefault("")
                if (h.isNotBlank()) handleLabel.text = "@$h"
            }
            accountCard.addView(button("👤 پروفایل و آیدی اختصاصی من", filled = false) {
                startActivity(Intent(this@DictionaryHubActivity, ProfileEditActivity::class.java))
            }, lp(6))
            lifecycleScope.launch {
                // پیام‌های نخوانده‌ٔ صندوق ورودی
                val uid = AuthRepository.currentUser()?.uid.orEmpty()
                val unread = runSafely { NotificationRepository.unreadCount(uid) }.getOrNull() ?: 0L
                if (unread > 0) {
                    accountCard.addView(
                        button("📬 صندوق ورودی ($unread نخوانده)") {
                            startActivity(Intent(this@DictionaryHubActivity, InboxActivity::class.java))
                        },
                        lp(8)
                    )
                }
                if (AuthRepository.isAdmin()) {
                    accountCard.addView(
                        button("پنل ادمین") {
                            startActivity(Intent(this@DictionaryHubActivity, AdminPanelActivity::class.java))
                        },
                        lp(8)
                    )
                }
            }
        } else {
            accountCard.addView(label("ورود / ثبت‌نام", 14f, bold = true))
            accountCard.addView(
                label("برای ارسال واژه به فضای عمومی لازم است؛ جستجو بدون ورود هم کار می‌کند.", 11f, secondary = true),
                lp(2)
            )
        }
    }
}
