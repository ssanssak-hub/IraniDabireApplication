package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/** صفحهٔ ارسال اعلان همگانی از داخل اپ (فقط ادمین). */
class BroadcastActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private lateinit var sendBtn: Button

    override fun screenTitle(): String = AppLang.t("ارسال اعلان همگانی", "Send public notification")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }

        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        render()
    }

    private fun render() {
        content.removeAllViews()

        content.addView(
            label(
                AppLang.t("این پیام برای همهٔ کاربرانی که اعلان‌های همگانی را روشن کرده‌اند ارسال می‌شود.", "This message is sent to all users who have turned on public notifications."),
                12.5f, secondary = true
            ),
            lp(6)
        )

        content.addView(label(AppLang.t("عنوان اعلان", "Notification title"), 12f, bold = true, secondary = true), lp(16))
        val titleBox = input(AppLang.t("مثلاً: واژهٔ روز جدید", "For example: New word of the day"))
        content.addView(titleBox, lp(6))

        content.addView(label(AppLang.t("متن اعلان", "Notification text"), 12f, bold = true, secondary = true), lp(14))
        val bodyBox = input(AppLang.t("مثلاً: واژهٔ جدید «دبیره» اضافه شد", "For example: The new word “Dabireh” was added"), 3)
        content.addView(bodyBox, lp(6))

        content.addView(
            label(
                AppLang.t("پیشنهاد: عنوان کوتاه (زیر ۶۰ نویسه) و متن واضح (زیر ۲۰۰ نویسه).", "Suggestion: a short title (under 60 characters) and clear text (under 200 characters)."),
                11f, secondary = true
            ),
            lp(10)
        )

        sendBtn = button(AppLang.t("📢 ارسال به همه کاربران", "📢 Send to all users")) {
            val title = titleBox.text.toString().trim()
            val body = bodyBox.text.toString().trim()

            if (title.isEmpty()) {
                titleBox.error = AppLang.t("عنوان را وارد کنید", "Enter the title")
                return@button
            }
            if (body.isEmpty()) {
                bodyBox.error = AppLang.t("متن را وارد کنید", "Enter the text")
                return@button
            }
            if (!AuthRepository.isSignedIn()) {
                toast(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
                return@button
            }

            lifecycleScope.launch {
                val prevText = sendBtn.text?.toString().orEmpty()
                sendBtn.isEnabled = false
                sendBtn.text = AppLang.t("در حال ارسال...", "Sending...")

                val result = runSafely {
                    AuthRepository.sendBroadcastNotification(title, body)
                }

                sendBtn.isEnabled = true
                sendBtn.text = prevText.ifBlank { AppLang.t("📢 ارسال به همه کاربران", "📢 Send to all users") }

                result
                    .onSuccess {
                        toast(AppLang.t("✅ اعلان برای همه کاربران ارسال شد", "✅ The notification was sent to all users"))
                        titleBox.setText("")
                        bodyBox.setText("")
                    }
                    .onFailure {
                        toast(AppLang.t("خطا: ${friendlyError(it)}", "Error: ${friendlyError(it)}"))
                    }
            }
        }
        content.addView(sendBtn, lp(20))

        content.addView(
            label(
                AppLang.t("⚠ توجه: این اعلان فقط برای کاربرانی می‌رسد که اپ را نصب دارند و اعلان‌ها را روشن کرده‌اند.", "⚠ Note: this notification only reaches users who have the app installed and notifications turned on."),
                11f, secondary = true
            ),
            lp(14)
        )
    }
}
