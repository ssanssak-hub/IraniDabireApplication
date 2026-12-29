package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.text.DateFormat
import java.util.Date

/** گزینه‌های تازهٔ کارت‌های «اطلاعات سازنده»، «نسخه وب»، «سازندگان و مخلفات» و «درباره اپلیکیشن». */
object InfoExtras {

    fun developer(act: Activity, body: LinearLayout, email: String) {
        body.button(AppLang.t("📋 رونوشت ایمیل پشتیبانی", "📋 Copy support email")) { copy(act, email) }
        body.button(AppLang.t("✉️ ایمیل به پشتیبانی", "✉️ Email support")) {
            start(act, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")))
        }
        body.button(AppLang.t("📊 مشخصات فنی برنامه و گوشی", "📊 App and phone details")) {
            val info = technical(act)
            AlertDialog.Builder(act).setMessage(info)
                .setPositiveButton(AppLang.t("رونوشت", "Copy")) { _, _ -> copy(act, info) }
                .setNegativeButton(AppLang.t("بستن", "Close"), null).show()
        }
        body.button(AppLang.t("🔐 مجوزها و تنظیمات برنامه", "🔐 Permissions and app settings")) {
            start(act, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${act.packageName}")))
        }
        body.button(AppLang.t("🛡 سیاست حریم خصوصی", "🛡 Privacy policy")) {
            start(act, Intent(act, com.example.persianfontkeyboard.dictionary.PrivacyPolicyActivity::class.java))
        }
    }

    fun web(act: Activity, body: LinearLayout, url: String) {
        val online = runCatching {
            val cm = act.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        }.getOrNull()
        if (online == false) body.addView(TextView(act).apply {
            text = AppLang.t("⚠️ گوشی به اینترنت وصل نیست", "⚠️ The phone is offline")
        })
        body.button(AppLang.t("📋 رونوشت پیوند", "📋 Copy link")) { copy(act, url) }
        body.button(AppLang.t("📤 فرستادن پیوند", "📤 Share link")) { share(act, url) }
        body.button(AppLang.t("🔳 کد QR برای باز کردن در دستگاه دیگر", "🔳 QR code for another device")) { qr(act, url) }
        body.button(AppLang.t("➕ میان‌بر نسخه وب در صفحهٔ اصلی گوشی", "➕ Add web shortcut to home screen")) {
            val shortcut = ShortcutInfoCompat.Builder(act, "web_version")
                .setShortLabel(AppLang.t("دبیره وب", "Script web"))
                .setIcon(IconCompat.createWithResource(act, R.mipmap.ic_launcher))
                .setIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                .build()
            val ok = runCatching { ShortcutManagerCompat.requestPinShortcut(act, shortcut, null) }.getOrDefault(false)
            if (!ok) toast(act, AppLang.t("صفحهٔ اصلی گوشی این کار را پشتیبانی نمی‌کند", "Your launcher doesn't support this"))
        }
    }

    fun creators(act: Activity, body: LinearLayout, repo: String) {
        body.button(AppLang.t("📦 نسخه‌های منتشرشده", "📦 Releases")) { open(act, "$repo/releases") }
        body.button(AppLang.t("🐞 گزارش و پیگیری مشکل در گیت‌هاب", "🐞 Issues on GitHub")) { open(act, "$repo/issues") }
        body.button(AppLang.t("🧩 مخلفات: کتابخانه‌های متن‌باز", "🧩 Open-source libraries")) {
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("برخی کتابخانه‌های به‌کاررفته", "Some libraries used"))
                .setMessage(
                    "AndroidX / Jetpack Compose\nMaterial Components\nKotlin Coroutines\nOkHttp & Retrofit\nGson\nZXing\n" +
                        "Vosk\nONNX Runtime\nFFmpegKit\nMedia3\nPdfBox-Android\nLottie\nApache Commons Compress\nML Kit\nFirebase"
                )
                .setPositiveButton(AppLang.t("بستن", "Close"), null).show()
        }
        body.button(AppLang.t("🤝 پیشنهاد همکاری یا ایده", "🤝 Suggest an idea or collaborate")) {
            MenuActionsHelper.showFeedbackDialog(act)
        }
    }

    fun about(act: Activity, body: LinearLayout) {
        body.button(AppLang.t("🔄 بررسی نسخهٔ جدید", "🔄 Check for updates")) { MenuActionsHelper.openUpdatePage(act) }
        body.button(AppLang.t("🗂 تغییرات نسخه‌ها", "🗂 Version history")) { ChangelogHelper.showHistory(act) }
        body.button(AppLang.t("🎓 تور آموزشی", "🎓 Intro tour")) {
            start(act, Intent(act, com.example.persianfontkeyboard.onboarding.OnboardingActivity::class.java))
        }
        body.button(AppLang.t("❓ پرسش‌های پرتکرار", "❓ FAQ")) { faq(act) }
        body.button(AppLang.t("📤 معرفی برنامه به دیگران", "📤 Share the app")) { MenuActionsHelper.shareApp(act) }
        val page = StoreLinks.pageUrl(act)
        if (page != null) body.button(AppLang.t("⭐ امتیاز در فروشگاه", "⭐ Rate in the store")) { open(act, page) }
    }

    private fun faq(act: Activity) {
        val items = listOf(
            AppLang.t("چگونه دبیره را عوض کنم؟", "How do I change the script?") to
                AppLang.t("با کلیدهای «دبیرهٔ بعدی/قبلی» روی کیبورد برنامه.", "Use the next/previous script keys on the app keyboard."),
            AppLang.t("چگونه با صدا بنویسم؟", "How do I type by voice?") to
                AppLang.t("دکمه یا کلید میکروفون را بزنید. فرمان‌های صوتی در «اپلیکیشن سخنگو» هستند.", "Tap the microphone. Voice commands are under Talking app."),
            AppLang.t("متن درشت‌تر می‌خواهم.", "I want larger text.") to
                AppLang.t("«تنظیمات نوشته، میان‌برها و کیبورد» ← «حالت دسترسی‌پذیر».", "Text, Shortcut and Keyboard Settings → Accessible mode."),
            AppLang.t("مشکل را چگونه گزارش کنم؟", "How do I report a problem?") to
                AppLang.t("از «انتقادات و پیشنهادات»؛ می‌توانید تصویر و صدا پیوست کنید.", "Use Feedback and suggestions; you can attach an image and voice.")
        )
        AlertDialog.Builder(act).setTitle(AppLang.t("پرسش‌های پرتکرار", "FAQ"))
            .setItems(items.map { it.first }.toTypedArray()) { _, i ->
                AlertDialog.Builder(act).setTitle(items[i].first).setMessage(items[i].second)
                    .setPositiveButton(AppLang.t("باشه", "OK"), null).show()
            }.show()
    }

    private fun technical(act: Activity): String {
        val pkg = act.packageManager.getPackageInfo(act.packageName, 0)
        fun date(t: Long) = DateFormat.getDateInstance().format(Date(t))
        val store = StoreLinks.detect(act)
        return "App: ${AppInfo.fullVersion}\nAndroid: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}\nABI: ${Build.SUPPORTED_ABIS.firstOrNull().orEmpty()}\n" +
            "Installed: ${date(pkg.firstInstallTime)}\nUpdated: ${date(pkg.lastUpdateTime)}\nSource: ${store.faName}"
    }

    private fun qr(act: Activity, url: String) {
        val size = 600
        val bits = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { if (bits.get(it % size, it / size)) Color.BLACK else Color.WHITE }
        val image = ImageView(act).apply {
            setImageBitmap(Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888))
            adjustViewBounds = true
            contentDescription = AppLang.t("کد QR نسخه وب", "QR code of the web version")
        }
        AlertDialog.Builder(act).setView(image).setPositiveButton(AppLang.t("بستن", "Close"), null).show()
    }

    private fun LinearLayout.button(label: String, onClick: () -> Unit) {
        addView(Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 12.5f
            setOnClickListener { onClick() }
        }, LinearLayout.LayoutParams(-1, -2))
    }

    private fun copy(act: Activity, text: String) {
        (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
            .setPrimaryClip(ClipData.newPlainText("info", text))
        toast(act, AppLang.t("رونوشت شد", "Copied"))
    }

    private fun share(act: Activity, text: String) =
        start(act, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))

    private fun open(act: Activity, url: String) = start(act, Intent(Intent.ACTION_VIEW, Uri.parse(url)))

    private fun start(act: Activity, intent: Intent) {
        runCatching { act.startActivity(intent) }
            .onFailure { toast(act, AppLang.t("برنامه‌ای برای این کار پیدا نشد", "No app can do this")) }
    }

    private fun toast(act: Activity, t: String) = Toast.makeText(act, t, Toast.LENGTH_SHORT).show()
}
