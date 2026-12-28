package com.example.persianfontkeyboard

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.dictionary.AuthActivity
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.AvatarFactory
import com.example.persianfontkeyboard.dictionary.InboxActivity
import com.example.persianfontkeyboard.dictionary.NotificationRepository
import com.example.persianfontkeyboard.dictionary.ProfileEditActivity
import com.example.persianfontkeyboard.dictionary.ProfileRepository
import com.example.persianfontkeyboard.dictionary.runSafely
import com.google.android.material.navigation.NavigationView
import kotlinx.coroutines.launch

/**
 * کارت حساب کاربری بالای منوی اصلی: آواتار، نام ثبت‌نام، آیدی، وضعیت ایمیل و صندوق ورودی.
 * لمس کارت صفحهٔ «حساب کاربری» (فرهنگ واژگان، تالارها و موتورها) را باز می‌کند.
 */
object ProfileHeader {

    /** داده‌های شبکه‌ای آخرین کاربر؛ تا کارت هنگام باز شدن منو چشمک نزند. */
    private class Extra(val uid: String) {
        var handle = ""
        var emoji = ""
        var color: Int? = null
        var unread = 0L
    }

    private var extra: Extra? = null

    fun install(act: AppCompatActivity, nav: NavigationView, drawer: DrawerLayout) {
        val card = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val holder = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            tag = MainMenuStyler.HEADER_TAG
            setPadding(dp(act, 12), dp(act, 12), dp(act, 12), 0)
            addView(card, LinearLayout.LayoutParams(-1, -2))
        }
        // NavigationView فاصلهٔ نوار وضعیت را به سرصفحه می‌سپارد؛ بدون این، بالای کارت بریده می‌شود
        ViewCompat.setOnApplyWindowInsetsListener(holder) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            v.setPadding(dp(act, 12), dp(act, 12) + top, dp(act, 12), 0)
            insets
        }
        nav.addHeaderView(holder)
        ViewCompat.requestApplyInsets(nav)

        fun open(target: Intent) {
            drawer.closeDrawer(nav)
            act.startActivity(target)
        }
        render(act, card, ::open)
        drawer.addDrawerListener(object : DrawerLayout.SimpleDrawerListener() {
            override fun onDrawerStateChanged(newState: Int) {
                // پیش از دیده شدن منو، وضعیت ورود/خروج تازه شود
                if (newState != DrawerLayout.STATE_IDLE) render(act, card, ::open)
            }

            override fun onDrawerOpened(drawerView: View) {
                render(act, card, ::open)
                load(act) { render(act, card, ::open) }
            }
        })
    }

    private fun dp(act: AppCompatActivity, v: Int) = (v * act.resources.displayMetrics.density).toInt()

    /** اگر Firebase در این ساخت پیکربندی نشده باشد، کاربر «ثبت‌نام‌نکرده» دیده می‌شود. */
    private fun signedUid(): String? = runCatching { AuthRepository.currentUser()?.uid }.getOrNull()

    private fun load(act: AppCompatActivity, done: () -> Unit) {
        val uid = signedUid() ?: return
        val data = extra?.takeIf { it.uid == uid } ?: Extra(uid).also { extra = it }
        act.lifecycleScope.launch {
            runSafely { ProfileRepository.currentHandle() }.onSuccess { data.handle = it }
            runSafely { ProfileRepository.publicByUid(uid) }.getOrNull()?.let {
                data.emoji = it.emoji
                data.color = it.color
            }
            runSafely { NotificationRepository.unreadCount(uid) }.onSuccess { data.unread = it }
            done()
        }
    }

    /** ایمیل روی منو کامل نشان داده نمی‌شود (منو ممکن است جلوی دیگران باز باشد). */
    private fun mask(email: String): String {
        val at = email.indexOf('@')
        return if (at <= 0) email else email.take(minOf(2, at)) + "•••" + email.substring(at)
    }

    private fun render(act: AppCompatActivity, card: LinearLayout, open: (Intent) -> Unit) {
        card.removeAllViews()
        val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        val textColor = ThemeManager.themeColor(act, R.attr.appText)
        val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)
        card.layoutDirection = AppLang.layoutDirection
        card.setPadding(dp(act, 12), dp(act, 12), dp(act, 12), dp(act, 10))
        card.background = GradientDrawable().apply {
            cornerRadius = dp(act, 16).toFloat()
            setColor(ColorUtils.compositeColors(ColorUtils.setAlphaComponent(accent, 30), ThemeManager.themeColor(act, R.attr.appSurface)))
            setStroke(dp(act, 1), ColorUtils.setAlphaComponent(accent, 110))
        }

        fun line(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(act).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) paint.isFakeBoldText = true
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }

        fun chip(label: String, filled: Boolean, onClick: () -> Unit) = TextView(act).apply {
            text = label
            textSize = 12f
            gravity = Gravity.CENTER
            minHeight = dp(act, 36)
            setPadding(dp(act, 8), dp(act, 6), dp(act, 8), dp(act, 6))
            setTextColor(if (filled) ThemeManager.themeColor(act, R.attr.appOnAccent) else textColor)
            background = GradientDrawable().apply {
                cornerRadius = dp(act, 18).toFloat()
                setColor(if (filled) accent else Color.TRANSPARENT)
                setStroke(dp(act, 1), accent)
            }
            setOnClickListener { onClick() }
        }

        fun chips(vararg views: View) = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(act, 10), 0, 0)
            for (v in views) addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(act, 3), 0, dp(act, 3), 0) })
        }

        val account = Intent(act, AuthActivity::class.java)
        val uid = signedUid()
        val data = extra?.takeIf { it.uid == uid }

        val avatar: TextView
        val info = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 10), 0, dp(act, 10), 0)
        }
        if (uid != null) {
            val user = AuthRepository.currentUser()
            val email = AuthRepository.email()
            // نامی که هنگام ساخت حساب وارد شده
            val name = user?.displayName?.takeIf { it.isNotBlank() } ?: mask(email)
            avatar = AvatarFactory.view(act, name, data?.emoji.orEmpty(), data?.color ?: AvatarFactory.colorIndexFor(uid), 48)
            info.addView(line(name, 16f, textColor, bold = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            val id = data?.handle.orEmpty()
            info.addView(line(if (id.isNotBlank()) "@$id" else mask(email), 12f, secondary))
            val verified = user?.isEmailVerified == true
            info.addView(
                line(
                    if (verified) AppLang.t("✓ ایمیل تأییدشده", "✓ Email verified")
                    else AppLang.t("ایمیل تأیید نشده", "Email not verified"),
                    11f, if (verified) accent else secondary
                )
            )
        } else {
            avatar = AvatarFactory.view(act, "", "👤", 11, 48)
            info.addView(line(AppLang.t("ثبت‌نام نکرده‌اید", "You haven't signed up"), 15f, textColor, bold = true))
            info.addView(
                line(
                    AppLang.t("حساب رایگان بسازید: واژه بفرستید، در تالارها گفتگو کنید و آیدی خودتان را داشته باشید.",
                        "Create a free account: send words, chat in the halls and get your own ID."),
                    11.5f, secondary
                )
            )
        }

        card.addView(LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(avatar, LinearLayout.LayoutParams(dp(act, 48), dp(act, 48)))
            addView(info, LinearLayout.LayoutParams(0, -2, 1f))
        })

        if (uid != null) {
            val unread = data?.unread ?: 0L
            card.addView(chips(
                chip(AppLang.t("ویرایش پروفایل", "Edit profile"), false) { open(Intent(act, ProfileEditActivity::class.java)) },
                chip(
                    if (unread > 0) AppLang.t("📬 صندوق ($unread)", "📬 Inbox ($unread)")
                    else AppLang.t("📬 صندوق", "📬 Inbox"),
                    unread > 0
                ) { open(Intent(act, InboxActivity::class.java)) }
            ))
        } else {
            card.addView(chips(
                chip(AppLang.t("ثبت‌نام", "Sign up"), true) {
                    open(Intent(act, AuthActivity::class.java).putExtra(AuthActivity.EXTRA_REGISTER, true))
                },
                chip(AppLang.t("ورود", "Sign in"), false) { open(account) }
            ))
        }
        card.isClickable = true
        card.contentDescription = AppLang.t("حساب کاربری", "User account")
        card.setOnClickListener { open(account) }
    }
}
