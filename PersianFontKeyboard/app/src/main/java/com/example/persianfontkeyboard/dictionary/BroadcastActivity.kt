package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** صفحهٔ ارسال اعلان همگانی از داخل اپ (فقط ادمین). */
class BroadcastActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private lateinit var sendBtn: Button

    override fun screenTitle(): String = "ارسال اعلان همگانی"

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
                "این پیام برای همهٔ کاربرانی که اعلان‌های همگانی را روشن کرده‌اند ارسال می‌شود.",
                12.5f, secondary = true
            ),
            lp(6)
        )

        content.addView(label("عنوان اعلان", 12f, bold = true, secondary = true), lp(16))
        val titleBox = input("مثلاً: واژهٔ روز جدید")
        content.addView(titleBox, lp(6))

        content.addView(label("متن اعلان", 12f, bold = true, secondary = true), lp(14))
        val bodyBox = input("مثلاً: واژهٔ جدید «دبیره» اضافه شد", 3)
        content.addView(bodyBox, lp(6))

        content.addView(
            label(
                "پیشنهاد: عنوان کوتاه (زیر ۶۰ نویسه) و متن واضح (زیر ۲۰۰ نویسه).",
                11f, secondary = true
            ),
            lp(10)
        )

        sendBtn = button("📢 ارسال به همه کاربران") {
            val title = titleBox.text.toString().trim()
            val body = bodyBox.text.toString().trim()

            if (title.isEmpty()) {
                titleBox.error = "عنوان را وارد کنید"
                return@button
            }
            if (body.isEmpty()) {
                bodyBox.error = "متن را وارد کنید"
                return@button
            }
            if (!AuthRepository.isSignedIn()) {
                toast("ابتدا وارد حساب شوید.")
                return@button
            }

            lifecycleScope.launch {
                val prevText = sendBtn.text?.toString().orEmpty()
                sendBtn.isEnabled = false
                sendBtn.text = "در حال ارسال..."

                val result = runSafely {
                    AuthRepository.sendBroadcastNotification(title, body)
                }

                sendBtn.isEnabled = true
                sendBtn.text = prevText.ifBlank { "📢 ارسال به همه کاربران" }

                result
                    .onSuccess {
                        toast("✅ اعلان برای همه کاربران ارسال شد")
                        titleBox.setText("")
                        bodyBox.setText("")
                    }
                    .onFailure {
                        toast("خطا: ${friendlyError(it)}")
                    }
            }
        }
        content.addView(sendBtn, lp(20))

        content.addView(
            label(
                "⚠ توجه: این اعلان فقط برای کاربرانی می‌رسد که اپ را نصب دارند و اعلان‌ها را روشن کرده‌اند.",
                11f, secondary = true
            ),
            lp(14)
        )
    }
}
