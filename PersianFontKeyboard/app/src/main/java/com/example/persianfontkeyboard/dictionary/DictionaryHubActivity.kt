package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** صفحهٔ اصلی «فرهنگ واژگان». */
class DictionaryHubActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private lateinit var accountCard: LinearLayout

    override fun screenTitle(): String = "فرهنگ واژگان"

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
        tile("⬇️", "دانلود دیکشنری", "دریافت دیکشنری‌های آماده برای استفادهٔ آفلاین") {
            startActivity(Intent(this, DownloadActivity::class.java))
        }
        tile("📚", "دیکشنری‌های من", "رسمی، شخصی، واردشده و اشتراکی") {
            startActivity(Intent(this, MyDictionariesActivity::class.java))
        }
        tile("🌐", "لیست زبان‌ها", "زبان‌های باستانی و امروزی ایران و خاور نزدیک") {
            startActivity(Intent(this, LanguagesActivity::class.java))
        }
        tile("➕", "ساخت دیکشنری جدید", "دیکشنری شخصی خودتان را بسازید و واژه اضافه کنید") {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_CREATE)
            )
        }
        tile("📄", "ساخت PDF", "خروجی PDF از دیکشنری با فونت باستانی") {
            startActivity(Intent(this, PdfExportActivity::class.java))
        }
        tile("💾", "ذخیره / دریافت از حافظه", "ورود و خروجی فایل JSON و CSV") {
            startActivity(
                Intent(this, MyDictionariesActivity::class.java)
                    .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_IMPORT)
            )
        }
    }

    override fun onResume() {
        super.onResume()
        refreshAccount()
        lifecycleScope.launch { DictionaryRepository.get(this@DictionaryHubActivity).ensureSeeded() }
    }

    private fun refreshAccount() {
        accountCard.removeAllViews()
        accountCard.setOnClickListener { startActivity(Intent(this, AuthActivity::class.java)) }
        if (AuthRepository.isSignedIn()) {
            accountCard.addView(label("👤 ${AuthRepository.displayName()}", 14f, bold = true))
            accountCard.addView(label("برای مدیریت حساب لمس کنید", 11f, secondary = true), lp(2))
            lifecycleScope.launch {
                if (AuthRepository.isAdmin()) {
                    accountCard.addView(
                        button("پنل ادمین: واژه‌های در انتظار") {
                            startActivity(Intent(this@DictionaryHubActivity, PendingWordsActivity::class.java))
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
