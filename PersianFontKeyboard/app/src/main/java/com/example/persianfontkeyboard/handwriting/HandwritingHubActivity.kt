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

/** صفحهٔ اصلی «واژه با دست‌خط» (آیتم منوی اصلی). */
class HandwritingHubActivity : BaseDictActivity() {

    private lateinit var countLabel: android.widget.TextView

    override fun screenTitle(): String = "واژه با دست‌خط"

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

        c.addView(label("واژه را با دست‌خط خودت بنویس؛ برنامه شکل نوشته‌شده را (نه عکس) نگه می‌دارد و کنار واژه‌ها نشان می‌دهد.", 12.5f, secondary = true))
        c.addView(button("✍ ساخت واژه با دست‌خط") {
            startActivity(Intent(this, HandwritingWordActivity::class.java))
        }, lp(14))
        c.addView(button("📚 لیست واژگان ساخته‌شده با دست‌خط", filled = false) {
            startActivity(Intent(this, HandwritingListActivity::class.java))
        }, lp(6))
        countLabel = label("", 11.5f, secondary = true, center = true)
        c.addView(countLabel, lp(2))
        c.addView(button("🎨 دریافت دست‌خط از طراحی آزاد", filled = false) {
            if (!HandwritingSettings.allowFreeDesign(this)) {
                toast("دریافت دست‌خط از طراحی آزاد در تنظیمات خاموش است.")
            } else {
                designLauncher.launch(Intent(this, FreeDesignActivity::class.java)
                    .putExtra(FreeDesignActivity.EXTRA_HANDWRITING_WORD, ""))
            }
        }, lp(10))
        c.addView(button("☁ ارسال همهٔ دست‌خط‌ها به دیکشنری", filled = false) { sendAll() }, lp(6))
        c.addView(button("⚙ تنظیمات نمایش و اجازه‌ها", filled = false) {
            HandwritingUi.showSettingsDialog(this)
        }, lp(6))
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch {
            countLabel.text = "${HandwritingRepository.get(this@HandwritingHubActivity).mineCount()} دست‌خط ذخیره شده"
        }
    }

    private fun sendAll() {
        if (!HandwritingSettings.allowSendToDictionary(this)) { toast("ارسال به دیکشنری در تنظیمات خاموش است."); return }
        if (!AuthRepository.isSignedIn()) { toast("اول وارد حساب کاربری شوید (فرهنگ واژگان ← حساب)."); return }
        lifecycleScope.launch {
            val repo = HandwritingRepository.get(this@HandwritingHubActivity)
            val todo = repo.mine().filter { it.cloudStatus == HwCloud.NONE || it.cloudStatus == HwCloud.REJECTED }
            if (todo.isEmpty()) { toast("دست‌خط ارسال‌نشده‌ای نیست."); return@launch }
            var ok = 0
            var err = ""
            for (h in todo) {
                runSafely { HandwritingRemote.submit(h) }
                    .onSuccess { st -> repo.update(h.copy(cloudId = h.id, cloudStatus = st, updatedAt = System.currentTimeMillis())); ok++ }
                    .onFailure { err = friendlyError(it) }
                if (err.isNotEmpty()) break
            }
            toast("$ok از ${todo.size} دست‌خط ارسال شد." + if (err.isNotEmpty()) " ($err)" else "")
        }
    }
}
