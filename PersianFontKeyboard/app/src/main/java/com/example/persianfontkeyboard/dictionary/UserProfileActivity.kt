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

    override fun screenTitle(): String = "نمایهٔ کاربر"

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
            content.addView(label("برای دیدن نمایهٔ کاربران باید وارد حساب شوید.", 13f, center = true, secondary = true), lp(24))
            content.addView(button("ورود / ثبت‌نام") { startActivity(Intent(this, AuthActivity::class.java)) }, lp(10))
            return
        }
        content.addView(label("در حال دریافت…", 12f, center = true, secondary = true), lp(24))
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
            content.addView(label("این کاربر هنوز نمایه‌ای نساخته است.", 13f, center = true, secondary = true), lp(24))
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
                setOnClickListener { copy("@${p.handle}", "آیدی کپی شد") }
            },
            lp(2)
        )
        if (p.bio.isNotBlank()) content.addView(label(p.bio, 13.5f, center = true), lp(10))
        if (p.joinedAt > 0L) {
            content.addView(label("عضو از ${TehranTime.jalaliDate(p.joinedAt)}", 11f, center = true, secondary = true), lp(6))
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
            if (n != null && n > 0) stats.text = "📖 $n واژهٔ تأییدشده در فضای عمومی"
        }

        content.addView(label("راه‌های ارتباطی", 14f, bold = true), lp(20))
        val shown = ContactFields.all.filter { p.contacts[it.key].orEmpty().isNotBlank() }
        if (shown.isEmpty()) {
            content.addView(
                label(
                    if (mine) "هنوز هیچ راه ارتباطی را عمومی نکرده‌اید." else "این کاربر راه ارتباطی عمومی ندارد.",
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
                row.addView(button("باز کردن") {
                    runCatching { startActivity(open) }.onFailure { toast("برنامه‌ای برای باز کردن پیدا نشد.") }
                }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            row.addView(button("کپی", filled = false) { copy(v, "کپی شد") }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row, lp(6))
            content.addView(c, lp(8))
        }
        if (shown.isNotEmpty() && !mine) {
            content.addView(
                label("اطلاعات بالا را خود کاربر عمومی کرده است؛ لطفاً محترمانه و فقط برای موضوعات مرتبط تماس بگیرید.", 10.5f, secondary = true),
                lp(10)
            )
        }
        if (mine) {
            content.addView(label("این همان چیزی است که دیگران از نمایهٔ شما می‌بینند.", 11f, secondary = true), lp(12))
            content.addView(button("ویرایش پروفایل") {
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
