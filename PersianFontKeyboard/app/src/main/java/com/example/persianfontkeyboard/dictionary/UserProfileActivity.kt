package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.TehranTime
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.AppLang

/** نمایهٔ عمومی یک کاربر: آواتار، آیدی، معرفی و فقط راه‌های ارتباطی که خودش «نمایش» کرده است. */
class UserProfileActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_UID = "uid"
        const val EXTRA_HANDLE = "handle"

        fun intent(ctx: Context, uid: String = "", handle: String = ""): Intent =
            Intent(ctx, UserProfileActivity::class.java)
                .putExtra(EXTRA_UID, uid)
                .putExtra(EXTRA_HANDLE, handle)
    }

    private lateinit var content: LinearLayout

    override fun screenTitle(): String = AppLang.t("نمایهٔ کاربر", "User profile")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(28))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        content.removeAllViews()
        if (!AuthRepository.isSignedIn()) {
            content.addView(label(AppLang.t("برای دیدن نمایهٔ کاربران باید وارد حساب شوید.", "To see users' profiles you must sign in."), 13f, center = true, secondary = true), lp(24))
            content.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) { startActivity(Intent(this, AuthActivity::class.java)) }, lp(10))
            return
        }
        content.addView(label(AppLang.t("در حال دریافت…", "Receiving…"), 12f, center = true, secondary = true), lp(24))
        val uid = intent.getStringExtra(EXTRA_UID).orEmpty()
        val handle = intent.getStringExtra(EXTRA_HANDLE).orEmpty()
        lifecycleScope.launch {
            runSafely {
                when {
                    uid.isNotBlank() -> ProfileRepository.publicByUid(uid)
                    handle.isNotBlank() -> ProfileRepository.publicByHandle(handle)
                    else -> null
                }
            }.onSuccess { render(it) }
                .onFailure {
                    content.removeAllViews()
                    content.addView(label(friendlyError(it), 12.5f, center = true, secondary = true), lp(24))
                }
        }
    }

    private fun render(p: UserProfile?) {
        content.removeAllViews()
        if (p == null) {
            content.addView(label(AppLang.t("این کاربر هنوز نمایه‌ای نساخته است.", "This user hasn't created a profile yet."), 13f, center = true, secondary = true), lp(24))
            return
        }
        val mine = p.uid == AuthRepository.currentUser()?.uid
        content.addView(
            AvatarFactory.view(this, p.name, p.emoji, p.color, 88),
            LinearLayout.LayoutParams(dp(88), dp(88)).apply { gravity = Gravity.CENTER_HORIZONTAL }
        )
        content.addView(label(p.name, 19f, bold = true, center = true), lp(10))
        content.addView(
            label("@${p.handle}", 14f, center = true, secondary = true).apply {
                setOnClickListener { copy("@${p.handle}", AppLang.t("آیدی کپی شد", "ID copied")) }
            },
            lp(2)
        )
        if (p.bio.isNotBlank()) content.addView(label(p.bio, 13.5f, center = true), lp(10))
        if (p.joinedAt > 0L) {
            content.addView(label(AppLang.t("عضو از ${TehranTime.jalaliDate(p.joinedAt)}", "Member since ${TehranTime.jalaliDate(p.joinedAt)}"), 11f, center = true, secondary = true), lp(6))
        }
        val stats = label("", 12f, center = true, secondary = true)
        content.addView(stats, lp(6))
        lifecycleScope.launch {
            val n = runSafely {
                Counts.of(
                    FirebaseFirestore.getInstance().collection("words")
                        .whereEqualTo("contributorId", p.uid).whereEqualTo("status", "approved")
                )
            }.getOrNull()
            if (n != null && n > 0) stats.text = AppLang.t("📖 $n واژهٔ تأییدشده در فضای عمومی", "📖 $n approved words in the public space")
        }

        content.addView(label(AppLang.t("راه‌های ارتباطی", "Contact methods"), 14f, bold = true), lp(20))
        val shown = ContactFields.all.filter { p.contacts[it.key].orEmpty().isNotBlank() }
        if (shown.isEmpty()) {
            content.addView(
                label(
                    if (mine) AppLang.t("هنوز هیچ راه ارتباطی را عمومی نکرده‌اید.", "You haven't made any contact method public yet.") else AppLang.t("این کاربر راه ارتباطی عمومی ندارد.", "This user has no public contact method."),
                    12.5f, secondary = true
                ),
                lp(6)
            )
        }
        for (f in shown) {
            val v = p.contacts[f.key].orEmpty()
            val title = if (f.key == "other") p.contacts[ContactFields.OTHER_LABEL].orEmpty().ifBlank { f.title } else f.title
            val c = card()
            c.addView(label("${f.icon}  $title", 12f, secondary = true))
            c.addView(
                label(v, 15f, bold = true).apply { textDirection = View.TEXT_DIRECTION_LTR },
                lp(2)
            )
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val open = ContactFields.openIntent(f.key, v)
            if (open != null) {
                row.addView(button(AppLang.t("باز کردن", "Open")) {
                    runCatching { startActivity(open) }.onFailure { toast(AppLang.t("برنامه‌ای برای باز کردن پیدا نشد.", "No app was found to open it.")) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            row.addView(button(AppLang.t("کپی", "Copy"), filled = false) { copy(v, AppLang.t("کپی شد", "Copied")) }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            content.addView(c, lp(8))
        }
        if (shown.isNotEmpty() && !mine) {
            content.addView(
                label(AppLang.t("اطلاعات بالا را خود کاربر عمومی کرده است؛ لطفاً محترمانه و فقط برای موضوعات مرتبط تماس بگیرید.", "The information above was made public by the user themselves; please contact them respectfully and only about related topics."), 10.5f, secondary = true),
                lp(10)
            )
        }
        if (mine) {
            content.addView(label(AppLang.t("این همان چیزی است که دیگران از نمایهٔ شما می‌بینند.", "This is what others see from your profile."), 11f, secondary = true), lp(12))
            content.addView(button(AppLang.t("ویرایش پروفایل", "Edit profile")) {
                startActivity(Intent(this, ProfileEditActivity::class.java))
            }, lp(8))
        }
    }

    private fun copy(text: String, msg: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("profile", text))
        toast(msg)
    }
}
