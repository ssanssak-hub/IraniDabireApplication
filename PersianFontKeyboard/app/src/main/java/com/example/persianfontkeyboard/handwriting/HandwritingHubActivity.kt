package com.example.persianfontkeyboard.handwriting

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.FreeDesignActivity
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.friendlyError
import com.example.persianfontkeyboard.dictionary.runSafely
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/** صفحهٔ اصلی «واژه با دست‌خط» (آیتم منوی اصلی). */
class HandwritingHubActivity : BaseDictActivity() {

    private lateinit var countLabel: android.widget.TextView

    override fun screenTitle(): String = AppLang.t("واژه با دست‌خط", "Word in handwriting")

    /** دریافت مستقیم دست‌خط از طراحی آزاد؛ بعد به صفحهٔ ساخت می‌رود تا واژه‌اش را بنویسی. */
    private val designLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val data = r.data?.getStringExtra(FreeDesignActivity.EXTRA_HANDWRITING_DATA)
            if (r.resultCode == RESULT_OK && data != null) {
                startActivity(Intent(this, HandwritingWordActivity::class.java).putExtra(HandwritingWordActivity.EXTRA_DATA, data))
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(c, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        c.addView(label(AppLang.t("واژه را با دست‌خط خودت بنویس؛ برنامه شکل نوشته‌شده را (نه عکس) نگه می‌دارد و کنار واژه‌ها نشان می‌دهد.", "Write the word in your own handwriting; the app keeps the written shape (not a photo) and shows it beside the words."), 12.5f, secondary = true))
        c.addView(button(AppLang.t("✍ ساخت واژه با دست‌خط", "✍ Create a word with handwriting")) {
            startActivity(Intent(this, HandwritingWordActivity::class.java))
        }, lp(14))
        c.addView(button(AppLang.t("📚 لیست واژگان ساخته‌شده با دست‌خط", "📚 List of words made with handwriting"), filled = false) {
            startActivity(Intent(this, HandwritingListActivity::class.java))
        }, lp(6))
        countLabel = label("", 11.5f, secondary = true, center = true)
        c.addView(countLabel, lp(2))
        c.addView(button(AppLang.t("⚡ دست‌خط‌های سریع ذخیره‌شده", "⚡ Saved quick handwritings"), filled = false) {
            startActivity(Intent(this, HandwritingQuickActivity::class.java))
        }, lp(6))
        c.addView(button(AppLang.t("🎨 دریافت دست‌خط از طراحی آزاد", "🎨 Take handwriting from Free Design"), filled = false) {
            if (!HandwritingSettings.allowFreeDesign(this)) {
                toast(AppLang.t("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.", "Taking handwriting from Free Design is off in settings."))
            } else {
                designLauncher.launch(Intent(this, FreeDesignActivity::class.java)
                    .putExtra(FreeDesignActivity.EXTRA_HANDWRITING_WORD, ""))
            }
        }, lp(10))
        c.addView(button(AppLang.t("☁ ارسال همهٔ دست‌خط‌ها به دیکشنری", "☁ Send all handwritings to the dictionary"), filled = false) { sendAll() }, lp(6))
        c.addView(button(AppLang.t("⚙ تنظیمات نمایش و اجازه‌ها", "⚙ Display settings and permissions"), filled = false) {
            HandwritingUi.showSettingsDialog(this)
        }, lp(6))
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            countLabel.text = AppLang.t("${HandwritingRepository.get(this@HandwritingHubActivity).mineCount()} دست‌خط ذخیره شده", "${HandwritingRepository.get(this@HandwritingHubActivity).mineCount()} handwritings saved")
        }
    }

    private fun sendAll() {
        if (!HandwritingSettings.allowSendToDictionary(this)) { toast(AppLang.t("ارسال به دیکشنری در تنظیمات خاموش است.", "Sending to the dictionary is off in settings.")); return }
        if (!AuthRepository.isSignedIn()) { toast(AppLang.t("اول وارد حساب کاربری شوید (فرهنگ واژگان ← حساب).", "First sign in to your account (Dictionary → Account).")); return }
        lifecycleScope.launch {
            val repo = HandwritingRepository.get(this@HandwritingHubActivity)
            val todo = repo.mine().filter { it.cloudStatus == HwCloud.NONE || it.cloudStatus == HwCloud.REJECTED }
            if (todo.isEmpty()) { toast(AppLang.t("دست‌خط ارسال‌نشده‌ای نیست.", "There is no unsent handwriting.")); return@launch }
            var ok = 0
            var err = ""
            for (h in todo) {
                runSafely { HandwritingRemote.submit(h) }
                    .onSuccess { st -> repo.update(h.copy(cloudId = h.id, cloudStatus = st, updatedAt = System.currentTimeMillis())); ok++ }
                    .onFailure { err = friendlyError(it) }
                if (err.isNotEmpty()) break
            }
            toast(AppLang.t("$ok از ${todo.size} دست‌خط ارسال شد.", "$ok of ${todo.size} handwritings were sent.") + if (err.isNotEmpty()) " ($err)" else "")
        }
    }
}
