package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** ورود (ایمیل/گذرواژه یا گوگل)، ثبت‌نام، بازیابی گذرواژه، صندوق ورودی، پیام به ادمین، خروج و حذف حساب. */
class AuthActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private var registerMode = false
    private var busy = false

    // ورود با گوگل (Activity Result API؛ جایگزین startActivityForResult منسوخ)
    private val googleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            onGoogleResult(res.resultCode, res.data)
        }

    // اجازهٔ اعلان (اندروید ۱۳+) برای اعلان‌های همگانی
    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun screenTitle(): String = AppLang.t("حساب کاربری", "User account")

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
        content.addView(label(AppLang.t("وارد شده‌اید", "You're signed in"), 12f, secondary = true, center = true))
        content.addView(
            label(AuthRepository.displayName(), 17f, bold = true, center = true),
            lp(6)
        )
        content.addView(
            label(AuthRepository.email(), 12.5f, secondary = true, center = true),
            lp(2)
        )
        lifecycleScope.launch {
            // اگر ادمین این حساب را غیرفعال/حذف کرده باشد، همین‌جا خارج می‌شود
            val blocked = runSafely { AuthRepository.enforceAccountState(this@AuthActivity) }.exceptionOrNull()
            if (blocked != null) {
                toast(friendlyError(blocked))
                render()
                return@launch
            }
            if (AuthRepository.isAdmin()) {
                content.addView(
                    label(AppLang.t("نقش: ادمین", "Role: admin"), 12.5f, center = true),
                    lp(8)
                )
            }
        }
        content.addView(
            label(
                AppLang.t("واژه‌هایی که برای نمایش عمومی می‌فرستید پس از بررسی ادمین منتشر می‌شوند.", "Words you send for public display are published after admin review."),
                11.5f, secondary = true, center = true
            ),
            lp(10)
        )

        // ─── آیدی اختصاصی و پروفایل ───
        val handleLabel = label("", 13f, bold = true, center = true)
        content.addView(handleLabel, lp(4))
        lifecycleScope.launch {
            val h = runSafely { ProfileRepository.currentHandle() }.getOrDefault("")
            if (h.isNotBlank()) handleLabel.text = AppLang.t("آیدی شما: @$h", "Your ID: @$h")
        }
        content.addView(button(AppLang.t("👤 پروفایل و آیدی اختصاصی من", "👤 My profile and personal ID")) {
            startActivity(Intent(this, ProfileEditActivity::class.java))
        }, lp(14))

        // ─── صندوق ورودی با شمارندهٔ نخوانده‌ها ───
        val uid = AuthRepository.currentUser()?.uid.orEmpty()
        val inboxBtn = button(AppLang.t("📬 صندوق ورودی", "📬 Inbox")) {
            startActivity(Intent(this, InboxActivity::class.java))
        }
        content.addView(inboxBtn, lp(16))
        lifecycleScope.launch {
            val n = runSafely { NotificationRepository.unreadCount(uid) }.getOrNull()
            if (n != null && n > 0) inboxBtn.text = AppLang.t("📬 صندوق ورودی ($n نخوانده)", "📬 Inbox ($n unread)")
        }

        // [[ADMINMSG-BEGIN]]
        content.addView(button(AppLang.t("✉ ارسال پیام به ادمین", "✉ Send a message to admin"), filled = false) { composeAdminMessage() }, lp(8))
        content.addView(button(AppLang.t("پیام‌های من به ادمین", "My messages to admin"), filled = false) {
            startActivity(Intent(this, MyAdminMessagesActivity::class.java))
        }, lp(8))
        // [[ADMINMSG-END]]

        // ─── اعلان‌های همگانی (FCM) ───
        content.addView(
            SwitchCompat(this).apply {
                text = AppLang.t("دریافت اعلان‌های همگانی برنامه", "Receive the app's public notifications")
                textSize = 12.5f
                setTextColor(textColor())
                isChecked = AuthRepository.pushEnabled(this@AuthActivity)
                setOnCheckedChangeListener { _, on ->
                    AuthRepository.setPushEnabled(this@AuthActivity, on)
                    if (on) askNotifPermission()
                }
            },
            lp(14)
        )

        content.addView(button(AppLang.t("خروج از حساب", "Sign out")) {
            lifecycleScope.launch {
                AuthRepository.logout(this@AuthActivity)
                render()
            }
        }, lp(18))

        content.addView(button(AppLang.t("حذف حساب کاربری", "Delete account"), filled = false) {
            confirmDelete()
        }, lp(8))

        content.addView(button(AppLang.t("سیاست حریم خصوصی", "Privacy policy"), filled = false) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, lp(8))
    }

    // ─────────────────────────────────────────────────────────────
    // فرم ورود / ثبت‌نام
    // ─────────────────────────────────────────────────────────────
    private fun renderForm() {
        content.addView(
            label(if (registerMode) AppLang.t("ثبت‌نام", "Sign up") else AppLang.t("ورود", "Sign in"), 18f, bold = true, center = true)
        )

        val nameBox = input(AppLang.t("نام نمایشی", "Display name"))
        val emailBox = input(AppLang.t("ایمیل", "Email")).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val passBox = input(AppLang.t("گذرواژه (دست‌کم ۶ نویسه)", "Password (at least 6 characters)")).apply {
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

            val full = AppLang.t("با سیاست حریم خصوصی موافقم", "I agree to the privacy policy")
            val sp = SpannableString(full)
            val target = AppLang.t("سیاست حریم خصوصی", "Privacy policy")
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

        content.addView(button(AppLang.t("سیاست حریم خصوصی را بخوانید", "Read the privacy policy"), filled = false) {
            startActivity(Intent(this, PrivacyPolicyActivity::class.java))
        }, lp(4))

        content.addView(button(if (registerMode) AppLang.t("ساخت حساب", "Create account") else AppLang.t("ورود", "Sign in")) {
            if (registerMode && !agree.isChecked) {
                toast(AppLang.t("برای ساخت حساب باید سیاست حریم خصوصی را بپذیرید.", "To create an account you must accept the privacy policy."))
            } else {
                submit(nameBox, emailBox, passBox)
            }
        }, lp(14))

        content.addView(button(AppLang.t("ورود با گوگل", "Sign in with Google"), filled = false) {
            if (registerMode && !agree.isChecked) {
                toast(AppLang.t("برای ساخت حساب باید سیاست حریم خصوصی را بپذیرید.", "To create an account you must accept the privacy policy."))
            } else {
                startGoogleSignIn()
            }
        }, lp(8))

        content.addView(
            button(if (registerMode) AppLang.t("حساب دارم؛ ورود", "I have an account; sign in") else AppLang.t("حساب ندارم؛ ثبت‌نام", "I don't have an account; sign up"), filled = false) {
                registerMode = !registerMode
                render()
            },
            lp(6)
        )

        if (!registerMode) {
            content.addView(button(AppLang.t("فراموشی گذرواژه", "Forgot password"), filled = false) {
                val email = emailBox.text.toString().trim()
                if (email.isEmpty()) {
                    emailBox.error = AppLang.t("ایمیل را بنویسید", "Write the email")
                } else {
                    lifecycleScope.launch {
                        runSafely { AuthRepository.resetPassword(email) }
                            .onSuccess {
                                toast(AppLang.t("اگر حسابی با این ایمیل ثبت کرده باشید، پیوند بازیابی گذرواژه برایتان ارسال شد .", "If you've registered an account with this email, a password recovery link has been sent."))
                            }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }, lp(6))
        }

        // ─── توضیح: بدون ورود هم می‌توان از واژگان استفاده کرد ───
        content.addView(
            label(
                AppLang.t("برای جستجو و استفاده از واژگان لازم نیست وارد شوید؛ ", "You don't need to sign in to search and use words; ") +
                AppLang.t("ورود فقط برای ارسال واژه به فضای عمومی است.", "signing in is only for sending words to the public space."),
                11f, secondary = true, center = true
            ),
            lp(14)
        )

        // ─── توضیح جداگانه: نیاز به فیلترشکن برای ثبت گذرواژه نو ───
        content.addView(
            label(
                AppLang.t("ممکن است برای ثبت گذرواژه جدید در فراموشی گذرواژه نیاز به روشن بودن فیلترشکن داشته باشید.", "You may need a VPN to be on to set a new password in “Forgot password”."),
                11f, secondary = true, center = true
            ),
            lp(4)
        )
        content.addView(
            label(
                AppLang.t("برای ورود با گوگل ، ورود دستی / حساب ندارم، ثبت نام و فراموشی رمز و ارسال دیکشنری به مخزن اپلیکیشن و ... نیاز به روشن بودن فیلترشکن دارید.", "For signing in with Google, manual sign-in / sign-up, password reset, and sending a dictionary to the app repository and so on, a VPN must be on."),
                11f, secondary = true, center = true
            ),
            lp(4)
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

        if (email.isEmpty()) { emailBox.error = AppLang.t("ایمیل را بنویسید", "Write the email"); return }
        if (pass.length < 6) { passBox.error = AppLang.t("دست‌کم ۶ نویسه", "At least 6 characters"); return }
        if (registerMode && name.isEmpty()) { nameBox.error = AppLang.t("نام را بنویسید", "Write the name"); return }

        busy = true
        lifecycleScope.launch {
            val r = runSafely {
                if (registerMode) AuthRepository.register(email, pass, name)
                else AuthRepository.login(email, pass)
            }
            busy = false
            r.onSuccess {
                afterLogin(if (registerMode) AppLang.t("حساب ساخته شد", "Account created") else AppLang.t("وارد شدید", "You're signed in"))
            }.onFailure { toast(friendlyError(it)) }
        }
    }

    /** کارهای مشترک بعد از هر ورود موفق: صف ارسال، اجازهٔ اعلان، توکن FCM و تاپیک همگانی. */
    private fun afterLogin(message: String) {
        toast(message)
        if (SyncQueue.pendingCount(this) > 0) SyncQueue.schedule(this)
        askNotifPermission()
        AuthRepository.registerForPushInBackground(this, force = true)
        render()
    }

    private fun askNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ─────────────────────────────────────────────────────────────
    // ورود با گوگل
    // ─────────────────────────────────────────────────────────────
    private fun startGoogleSignIn() {
        if (busy) return
        val client = AuthRepository.getGoogleSignInClient(this)
        // اول signOut تا همیشه فهرست انتخاب حساب نشان داده شود
        client.signOut().addOnCompleteListener { googleLauncher.launch(client.signInIntent) }
    }

    private fun onGoogleResult(resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK && data == null) return   // کاربر منصرف شد
        val account = try {
            GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
        } catch (e: ApiException) {
            if (e.statusCode != GoogleSignInStatusCodes.SIGN_IN_CANCELLED) toast(friendlyError(e))
            return
        }
        busy = true
        lifecycleScope.launch {
            val r = runSafely { AuthRepository.signInWithGoogle(account) }
            busy = false
            r.onSuccess { afterLogin(AppLang.t("با حساب گوگل وارد شدید", "You signed in with a Google account")) }
                .onFailure { toast(friendlyError(it)) }
        }
    }

    // [[ADMINMSG-BEGIN]]
    // ─────────────────────────────────────────────────────────────
    // پیام مستقیم به ادمین
    // ─────────────────────────────────────────────────────────────
    private fun composeAdminMessage() {
        val box = input(AppLang.t("پیام شما به ادمین (حداکثر ۱۰۰۰ نویسه)", "Your message to admin (at most 1000 characters)"), 3)
        val wrap = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(box)
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پیام به ادمین", "Message to admin"))
            .setView(wrap)
            .setPositiveButton(AppLang.t("ارسال", "Send")) { _, _ ->
                val t = box.text.toString().trim()
                if (t.isEmpty()) {
                    toast(AppLang.t("متن پیام خالی است.", "The message text is empty."))
                } else {
                    lifecycleScope.launch {
                        runSafely { AdminMessages.send(t) }
                            .onSuccess {
                                toast(
                                    if (it) AppLang.t("پیام شما برای ادمین ارسال شد.", "Your message was sent to the admin.")
                                    else AppLang.t("اینترنت ضعیف است؛ پیام با برقراری اینترنت خودکار ارسال می‌شود.", "The internet is weak; the message is sent automatically when the internet is connected.")
                                )
                            }
                            .onFailure { toast(friendlyError(it)) }
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // [[ADMINMSG-END]]

    // ─────────────────────────────────────────────────────────────
    // تأیید و اجرای حذف حساب
    // ─────────────────────────────────────────────────────────────
    private fun confirmDelete() {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("حذف حساب", "Delete account"))
            .setMessage(
                AppLang.t("حساب و اطلاعات کاربری شما حذف می‌شود. این کار برگشت‌پذیر نیست. ادامه می‌دهید؟", "Your account and user information will be deleted. This can't be undone. Continue?")
            )
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { AuthRepository.deleteAccount() }
                        .onSuccess {
                            toast(AppLang.t("حساب حذف شد", "Account deleted"))
                            render()
                        }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
