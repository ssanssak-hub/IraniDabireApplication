package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.credentials.exceptions.GetCredentialCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** ورود (ایمیل/گذرواژه یا گوگل)، ثبت‌نام، بازیابی گذرواژه، صندوق ورودی، پیام به ادمین، خروج و حذف حساب. */
class AuthActivity : BaseDictActivity() {

    private lateinit var content: LinearLayout
    private var registerMode = false

    companion object {
        /** true = فرم «ثبت‌نام» از همان ابتدا باز شود. */
        const val EXTRA_REGISTER = "register"
    }
    private var busy = false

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
        registerMode = intent.getBooleanExtra(EXTRA_REGISTER, false)
        AuthRepository.askCode = { askTotpCode() }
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
        val adminBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(adminBox, lp(4))
        lifecycleScope.launch {
            // اگر ادمین این حساب را غیرفعال/حذف کرده باشد، همین‌جا خارج می‌شود
            val blocked = runSafely { AuthRepository.enforceAccountState(this@AuthActivity) }.exceptionOrNull()
            if (blocked != null) {
                toast(friendlyError(blocked))
                render()
                return@launch
            }
            if (AuthRepository.isAdmin()) {
                adminBox.addView(label(AppLang.t("نقش: ادمین", "Role: admin"), 12.5f, center = true), lp(4))
                adminBox.addView(button(AppLang.t("🛠 پنل ادمین", "🛠 Admin panel")) {
                    startActivity(Intent(this@AuthActivity, AdminPanelActivity::class.java))
                }, lp(6))
                adminBox.addView(button(AppLang.t("🔐 ورود دومرحله‌ای", "🔐 Two-step sign-in"), filled = false) { twoStep() }, lp(6))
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

        content.addView(button(AppLang.t("📋 کپی آیدی من", "📋 Copy my ID"), filled = false) { withHandle { h ->
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("id", "@$h"))
            toast(AppLang.t("آیدی کپی شد", "ID copied"))
        } }, lp(6))
        content.addView(button(AppLang.t("📤 اشتراک‌گذاری آیدی", "📤 Share my ID"), filled = false) { withHandle { h ->
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "@$h")
            startActivity(Intent.createChooser(send, null))
        } }, lp(6))

        val badge = label("", 13f, bold = true, center = true)
        content.addView(badge, lp(6))
        lifecycleScope.launch {
            val me = AuthRepository.currentUser()?.uid ?: return@launch
            val n = runSafely {
                Counts.of(com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("words")
                    .whereEqualTo("contributorId", me).whereEqualTo("status", "approved"))
            }.getOrNull() ?: return@launch
            val name = when {
                n >= 200 -> AppLang.t("🏆 استاد دبیره", "🏆 Script master")
                n >= 50 -> AppLang.t("🥇 پژوهشگر", "🥇 Researcher")
                n >= 10 -> AppLang.t("🥈 همیار", "🥈 Helper")
                n >= 1 -> AppLang.t("🥉 نوآموز", "🥉 Beginner")
                else -> AppLang.t("هنوز نشانی ندارید", "No badge yet")
            }
            badge.text = AppLang.t("$name · امتیاز: ${n * 10}", "$name · Points: ${n * 10}")
        }
        content.addView(button(AppLang.t("🔳 کد QR آیدی من", "🔳 My ID QR code"), filled = false) { withHandle { showQr("@$it") } }, lp(6))
        content.addView(button(AppLang.t("📦 خروجی اطلاعات من", "📦 Export my data"), filled = false) { exportData() }, lp(6))

        // ─── امنیت: تأیید ایمیل و تغییر گذرواژه ───
        if (AuthRepository.hasPassword()) {
            val verifyBtn = button(AppLang.t("✅ ارسال ایمیل تأیید", "✅ Send verification email"), filled = false) {
                once {
                    if (AuthRepository.emailVerified()) toast(AppLang.t("ایمیل شما تأیید شده است.", "Your email is verified."))
                    else {
                        AuthRepository.sendEmailVerification()
                        toast(AppLang.t("ایمیل تأیید فرستاده شد؛ پوشهٔ هرزنامه را هم ببینید.", "Verification email sent; check spam too."))
                    }
                }
            }
            content.addView(verifyBtn, lp(8))
            lifecycleScope.launch {
                if (AuthRepository.emailVerified()) verifyBtn.visibility = View.GONE
            }
            content.addView(button(AppLang.t("🔑 تغییر گذرواژه", "🔑 Change password"), filled = false) { changePassword() }, lp(8))
        }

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
        content.addView(button(AppLang.t("✉ ارسال پیام به ادمین", "✉ Send a message to admin"), filled = false) {
            val kinds = arrayOf(AppLang.t("گزارش باگ", "Bug report"), AppLang.t("پیشنهاد", "Suggestion"), AppLang.t("پرسش", "Question"))
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("موضوع پیام", "Message type"))
                .setItems(kinds) { _, i -> composeAdminMessage(kinds[i]) }
                .showStyled()
        }, lp(8))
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
            AlertDialog.Builder(this)
                .setTitle(AppLang.t("خروج از حساب", "Sign out"))
                .setMessage(AppLang.t("از حساب خارج می‌شوید؟", "Sign out of your account?"))
                .setPositiveButton(AppLang.t("خروج", "Sign out")) { _, _ ->
                    once { AuthRepository.logout(this@AuthActivity); render() }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }, lp(18))

        content.addView(button(AppLang.t("📵 خروج از همهٔ دستگاه‌ها", "📵 Sign out of all devices"), filled = false) {
            AlertDialog.Builder(this)
                .setMessage(AppLang.t("همهٔ دستگاه‌ها (از جمله این گوشی) خارج می‌شوند. دستگاه‌های دیگر ممکن است تا یک ساعت طول بکشد.", "All devices, including this one, will be signed out. Others may take up to an hour."))
                .setPositiveButton(AppLang.t("خروج", "Sign out")) { _, _ ->
                    once {
                        ServerApi.call("account", org.json.JSONObject().put("action", "revoke"))
                        AuthRepository.logout(this@AuthActivity)
                        render()
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }, lp(8))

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

        val pass2Box = input(AppLang.t("تکرار گذرواژه", "Repeat password")).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        if (registerMode) content.addView(nameBox, lp(14))
        content.addView(emailBox, lp(if (registerMode) 8 else 14))
        content.addView(passBox, lp(8))
        if (registerMode) content.addView(pass2Box, lp(8))
        content.addView(CheckBox(this).apply {
            text = AppLang.t("نمایش گذرواژه", "Show password")
            textSize = 12.5f
            setTextColor(textColor())
            setOnCheckedChangeListener { _, show ->
                val type = InputType.TYPE_CLASS_TEXT or
                    if (show) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD
                for (box in listOf(passBox, pass2Box)) { box.inputType = type; box.setSelection(box.text.length) }
            }
        }, lp(4))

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
            } else if (registerMode && passBox.text.toString() != pass2Box.text.toString()) {
                pass2Box.error = AppLang.t("دو گذرواژه یکسان نیستند", "Passwords don't match")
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
                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    emailBox.error = AppLang.t("یک ایمیل درست بنویسید", "Write a valid email")
                } else {
                    once {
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
        if (registerMode && name.length > 40) { nameBox.error = AppLang.t("حداکثر ۴۰ نویسه", "At most 40 characters"); return }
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
        busy = true
        lifecycleScope.launch {
            // Credential Manager: پنل انتخاب حساب گوگل → توکن هویت → ورود به Firebase
            val r = runSafely {
                val idToken = AuthRepository.requestGoogleIdToken(this@AuthActivity)
                AuthRepository.signInWithGoogle(idToken)
            }
            busy = false
            r.onSuccess { afterLogin(AppLang.t("با حساب گوگل وارد شدید", "You signed in with a Google account")) }
                .onFailure { e ->
                    // منصرف‌شدن کاربر خطا نیست
                    if (e !is GetCredentialCancellationException) toast(friendlyError(e))
                }
        }
    }

    // [[ADMINMSG-BEGIN]]
    // ─────────────────────────────────────────────────────────────
    // پیام مستقیم به ادمین
    // ─────────────────────────────────────────────────────────────
    private fun composeAdminMessage(category: String) {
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
                        runSafely { AdminMessages.send(t, category) }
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
                // اول تأیید هویت؛ وگرنه داده‌ها پاک می‌شد ولی خود حساب می‌ماند
                if (AuthRepository.hasPassword()) {
                    askPasswords(AppLang.t("گذرواژه برای حذف حساب", "Password to delete account"),
                        listOf(AppLang.t("گذرواژه", "Password"))) { v -> deleteAfter { AuthRepository.reauthWithPassword(v[0]) } }
                } else {
                    deleteAfter { AuthRepository.reauthWithGoogle(this) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun deleteAfter(reauth: suspend () -> Unit) = once {
        reauth()
        securityAlert("delete")
        AuthRepository.deleteAccount()
        AuthRepository.unsubscribeFromAllUsersTopic()
        runSafely { AuthRepository.clearGoogleCredentialState(this) }
        toast(AppLang.t("حساب حذف شد", "Account deleted"))
        render()
    }

    /** یک کار شبکه‌ای در هر لحظه (جلوگیری از چندبار لمس) با نمایش خطا. */
    private fun once(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            val r = runSafely { block() }
            busy = false
            r.onFailure { if (it !is GetCredentialCancellationException) toast(friendlyError(it)) }
        }
    }

    private suspend fun securityAlert(kind: String) {
        runSafely { ServerApi.call("account", org.json.JSONObject().put("action", "alert").put("kind", kind)) }
    }

    private fun showQr(text: String) {
        val size = 600
        val bits = com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { if (bits.get(it % size, it / size)) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val image = android.widget.ImageView(this).apply {
            setImageBitmap(android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888))
            adjustViewBounds = true
        }
        AlertDialog.Builder(this).setTitle(text).setView(image).setPositiveButton("OK", null).showStyled()
    }

    private fun exportData() = once {
        val mine = ProfileRepository.loadMine()
        val messages = org.json.JSONArray()
        for (m in AdminMessages.mine()) {
            messages.put(org.json.JSONObject().put("text", m.text).put("reply", m.reply).put("at", m.createdAt)
                .put("thread", org.json.JSONArray(m.thread.map { (if (it.first) "admin: " else "me: ") + it.second })))
        }
        val json = org.json.JSONObject()
            .put("email", AuthRepository.email())
            .put("name", AuthRepository.displayName())
            .put("handle", mine.profile?.handle.orEmpty())
            .put("bio", mine.profile?.bio.orEmpty())
            .put("contacts", org.json.JSONObject(mine.values))
            .put("adminMessages", messages)
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, json.toString(2))
        startActivity(Intent.createChooser(send, null))
    }

    override fun onDestroy() {
        AuthRepository.askCode = null
        super.onDestroy()
    }

    private suspend fun askTotpCode(): String? = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        val box = input(AppLang.t("کد ۶ رقمی برنامهٔ احراز هویت", "6-digit authenticator code")).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        var code: String? = null
        val dialog = AlertDialog.Builder(this)
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ ->
                code = ContactFields.toAsciiDigits(box.text.toString().trim())
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dialog.setOnDismissListener { if (cont.isActive) cont.resumeWith(Result.success(code)) }
        cont.invokeOnCancellation { dialog.dismiss() }
        dialog.showPersian()
    }

    /** فعال یا غیرفعال‌کردن TOTP؛ هر دو اول تأیید هویت می‌خواهند. */
    private fun twoStep() {
        val go: (suspend () -> Unit) -> Unit = { reauth ->
            once {
                reauth()
                val user = AuthRepository.currentUser() ?: return@once
                val factor = user.multiFactor.enrolledFactors.firstOrNull()
                if (factor != null) confirmDisable(factor) else enroll(user)
            }
        }
        if (AuthRepository.hasPassword()) {
            askPasswords(AppLang.t("گذرواژه", "Password"), listOf(AppLang.t("گذرواژه", "Password"))) { v ->
                go { AuthRepository.reauthWithPassword(v[0]) }
            }
        } else {
            go { AuthRepository.reauthWithGoogle(this) }
        }
    }

    private fun confirmDisable(factor: com.google.firebase.auth.MultiFactorInfo) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("ورود دومرحله‌ای روشن است. خاموش شود؟", "Two-step sign-in is on. Turn it off?"))
            .setPositiveButton(AppLang.t("خاموش کن", "Turn off")) { _, _ ->
                once {
                    AuthRepository.currentUser()?.multiFactor?.unenroll(factor)?.await()
                    toast(AppLang.t("خاموش شد", "Turned off"))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private suspend fun enroll(user: com.google.firebase.auth.FirebaseUser) {
        if (!AuthRepository.emailVerified()) {
            toast(AppLang.t("اول ایمیل را تأیید کنید.", "Verify your email first."))
            return
        }
        val session = user.multiFactor.session.await()
        val secret = com.google.firebase.auth.TotpMultiFactorGenerator.generateSecret(session).await()
        val box = input(AppLang.t("کد ۶ رقمی", "6-digit code")).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(label(AppLang.t("این کلید را در Google Authenticator وارد کنید:", "Add this key to Google Authenticator:"), 13f))
            addView(label(secret.sharedSecretKey, 14f, bold = true).apply { setTextIsSelectable(true) }, lp(6))
            addView(button(AppLang.t("باز کردن برنامهٔ احراز هویت", "Open authenticator app"), filled = false) {
                runCatching { secret.openInOtpApp(secret.generateQrCodeUrl(AuthRepository.email(), "Dabire")) }
                    .onFailure { toast(AppLang.t("برنامه‌ای پیدا نشد؛ کلید را دستی وارد کنید.", "No app found; type the key.")) }
            }, lp(6))
            addView(box, lp(8))
        }
        AlertDialog.Builder(this)
            .setView(wrap)
            .setCancelable(false)
            .setPositiveButton(AppLang.t("فعال کن", "Enable")) { _, _ ->
                once {
                    val code = ContactFields.toAsciiDigits(box.text.toString().trim())
                    val assertion = com.google.firebase.auth.TotpMultiFactorGenerator.getAssertionForEnrollment(secret, code)
                    user.multiFactor.enroll(assertion, "TOTP").await()
                    toast(AppLang.t("ورود دومرحله‌ای فعال شد", "Two-step sign-in enabled"))
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun withHandle(use: (String) -> Unit) {
        lifecycleScope.launch {
            val h = ProfileRepository.currentHandle()
            if (h.isBlank()) toast(AppLang.t("آیدی هنوز آماده نیست؛ اینترنت را بررسی کنید.", "Your ID isn't ready; check the internet."))
            else use(h)
        }
    }

    private fun askPasswords(title: String, hints: List<String>, onOk: (List<String>) -> Unit) {
        val boxes = hints.map { hint ->
            input(hint).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD }
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            boxes.forEach { addView(it, lp(6)) }
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ ->
                val v = boxes.map { it.text.toString() }
                if (v.any { it.isEmpty() }) toast(AppLang.t("همهٔ خانه‌ها را پر کنید.", "Fill in all fields."))
                else onOk(v)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun changePassword() = askPasswords(
        AppLang.t("تغییر گذرواژه", "Change password"),
        listOf(
            AppLang.t("گذرواژهٔ فعلی", "Current password"),
            AppLang.t("گذرواژهٔ تازه (دست‌کم ۶ نویسه)", "New password (6+ characters)"),
            AppLang.t("تکرار گذرواژهٔ تازه", "Repeat new password")
        )
    ) { (old, new, again) ->
        when {
            new.length < 6 -> toast(AppLang.t("دست‌کم ۶ نویسه", "At least 6 characters"))
            new != again -> toast(AppLang.t("دو گذرواژه یکسان نیستند", "Passwords don't match"))
            else -> once {
                AuthRepository.changePassword(old, new)
                securityAlert("password")
                toast(AppLang.t("گذرواژه عوض شد", "Password changed"))
            }
        }
    }
}
