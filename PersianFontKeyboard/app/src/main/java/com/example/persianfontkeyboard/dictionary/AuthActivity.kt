package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.TextPaint
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

/** ورود، ثبت‌نام، بازیابی گذرواژه، خروج و حذف حساب (Email/Password). */
class AuthActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private var registerMode = false
    private var busy = false

    override fun screenTitle(): String = "حساب کاربری"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        render()
    }

    private fun render() {
        content.removeAllViews()
        if (AuthRepository.isSignedIn()) renderSignedIn() else renderForm()
    }

    // ─────────────────────────────────────────────────────────────
    // حالت کاربر وارد شده
    // ─────────────────────────────────────────────────────────────
    private fun renderSignedIn() {
        content.addView(label("وارد شده‌اید", 12f, secondary = true, center = true))
        content.addView(
            label(AuthRepository.displayName(), 17f, bold = true, center = true),
            lp(6)
        )
        content.addView(
            label(AuthRepository.email(), 12.5f, secondary = true, center = true),
            lp(2)
        )
        lifecycleScope.launch {
            if (AuthRepository.isAdmin()) {
                content.addView(
                    label("نقش: ادمین", 12.5f, center = true),
                    lp(8)
                )
            }
        }
        content.addView(
            label(
                "واژه‌هایی که برای نمایش عمومی می‌فرستید پس از بررسی ادمین منتشر می‌شوند.",
                11.5f, secondary = true, center = true
            ),
            lp(10)
        )

        content.addView(button("خروج از حساب") {
            AuthRepository.logout()
            render()
        }, lp(18))

        content.addView(button("حذف حساب کاربری", filled = false) {
            confirmDelete()
        }, lp(8))

        content.addView(button("سیاست حریم خصوصی", filled = false) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, lp(8))
    }

    // ─────────────────────────────────────────────────────────────
    // فرم ورود / ثبت‌نام
    // ─────────────────────────────────────────────────────────────
    private fun renderForm() {
        content.addView(
            label(if (registerMode) "ثبت‌نام" else "ورود", 18f, bold = true, center = true)
        )

        val nameBox = input("نام نمایشی")
        val emailBox = input("ایمیل").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val passBox = input("گذرواژه (دست‌کم ۶ نویسه)").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        if (registerMode) content.addView(nameBox, lp(14))
        content.addView(emailBox, lp(if (registerMode) 8 else 14))
        content.addView(passBox, lp(8))

        // ─── تیک موافقت با متن کلیک‌پذیر روی «سیاست حریم خصوصی» ───
        val agree = CheckBox(this).apply {
            textSize = 12.5f
            setTextColor(textColor())
            movementMethod = LinkMovementMethod.getInstance()

            val full = "با سیاست حریم خصوصی موافقم"
            val sp = SpannableString(full)
            val target = "سیاست حریم خصوصی"
            val start = full.indexOf(target)
            if (start >= 0) {
                val end = start + target.length
                val clickable = object : ClickableSpan() {
                    override fun onClick(widget: View) {
                        startActivity(
                            Intent(this@AuthActivity, PrivacyPolicyActivity::class.java)
                        )
                    }

                    override fun updateDrawState(ds: TextPaint) {
                        super.updateDrawState(ds)
                        ds.color = 0xFF1565C0.toInt()   // رنگ لینک (آبی تم)
                        ds.isUnderlineText = true
                    }
                }
                sp.setSpan(clickable, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            text = sp
        }
        if (registerMode) content.addView(agree, lp(10))

        content.addView(button("سیاست حریم خصوصی را بخوانید", filled = false) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, lp(4))

        content.addView(button(if (registerMode) "ساخت حساب" else "ورود") {
            if (registerMode && !agree.isChecked) {
                toast("برای ساخت حساب باید سیاست حریم خصوصی را بپذیرید.")
            } else {
                submit(nameBox, emailBox, passBox)
            }
        }, lp(14))

        content.addView(
            button(if (registerMode) "حساب دارم؛ ورود" else "حساب ندارم؛ ثبت‌نام", filled = false) {
                registerMode = !registerMode
                render()
            },
            lp(6)
        )

        if (!registerMode) {
            content.addView(button("فراموشی گذرواژه", filled = false) {
                val email = emailBox.text.toString().trim()
                if (email.isEmpty()) {
                    emailBox.error = "ایمیل را بنویسید"
                } else {
                    lifecycleScope.launch {
                        runSafely { AuthRepository.resetPassword(email) }
                            .onSuccess {
                                toast("اگر حسابی با این ایمیل باشد، پیوند بازیابی ارسال شد.")
                            }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }, lp(6))
        }

        content.addView(
            label(
                "برای جستجو و استفاده از واژگان لازم نیست وارد شوید؛ " +
                "ورود فقط برای ارسال واژه به فضای عمومی است.",
                11f, secondary = true, center = true
            ),
            lp(14)
        )
    }

    // ─────────────────────────────────────────────────────────────
    // ارسال فرم
    // ─────────────────────────────────────────────────────────────
    private fun submit(nameBox: EditText, emailBox: EditText, passBox: EditText) {
        if (busy) return
        val email = emailBox.text.toString().trim()
        val pass = passBox.text.toString()
        val name = nameBox.text.toString().trim()

        if (email.isEmpty()) { emailBox.error = "ایمیل را بنویسید"; return }
        if (pass.length < 6) { passBox.error = "دست‌کم ۶ نویسه"; return }
        if (registerMode && name.isEmpty()) { nameBox.error = "نام را بنویسید"; return }

        busy = true
        lifecycleScope.launch {
            val r = runSafely {
                if (registerMode) AuthRepository.register(email, pass, name)
                else AuthRepository.login(email, pass)
            }
            busy = false
            r.onSuccess {
                toast(if (registerMode) "حساب ساخته شد" else "وارد شدید")
                if (SyncQueue.pendingCount(this@AuthActivity) > 0) {
                    SyncQueue.schedule(this@AuthActivity)
                }
                render()
            }.onFailure { toast(friendlyError(it)) }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // تأیید و اجرای حذف حساب
    // ─────────────────────────────────────────────────────────────
    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle("حذف حساب")
            .setMessage(
                "حساب و اطلاعات کاربری شما حذف می‌شود. این کار برگشت‌پذیر نیست. ادامه می‌دهید؟"
            )
            .setPositiveButton("حذف") { _, _ ->
                lifecycleScope.launch {
                    runSafely { AuthRepository.deleteAccount() }
                        .onSuccess {
                            toast("حساب حذف شد")
                            render()
                        }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }
}
