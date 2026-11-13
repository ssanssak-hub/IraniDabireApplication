package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import com.example.persianfontkeyboard.AppLang

/**
 * سیاست حریم خصوصی بخش فرهنگ واژگان (نسخهٔ داخل برنامه، آفلاین)
 * به‌همراه پیوند به نسخهٔ وب و صفحهٔ حذف حساب.
 */
class PrivacyPolicyActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("سیاست حریم خصوصی", "Privacy policy")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(28))
        }
        val scroll = ScrollView(this)
        scroll.addView(box, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        // متن بخش‌به‌بخش سیاست
        for ((title, body) in PrivacyText.sections()) {
            box.addView(label(title, 14.5f, bold = true), lp(14))
            box.addView(label(body, 13f), lp(4))
        }

        // تاریخ به‌روزرسانی
        box.addView(
            label(AppLang.t("آخرین به‌روزرسانی: ۱۴۰۵/۰۷/۲۰", "Last updated: 1405/07/20 (Solar Hijri) — 12 Oct 2026"), 11f, secondary = true, center = true),
            lp(18)
        )

        // دکمهٔ باز کردن نسخهٔ وب
        if (DictionaryConfig.PRIVACY_URL.isNotBlank()) {
            box.addView(button(AppLang.t("باز کردن نسخهٔ وب", "Open the web version")) {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(DictionaryConfig.PRIVACY_URL))
                )
            }, lp(18))
        }

        // دکمهٔ صفحهٔ حذف حساب
        if (DictionaryConfig.DELETE_ACCOUNT_URL.isNotBlank()) {
            box.addView(button(AppLang.t("صفحهٔ حذف حساب در وب", "Account deletion page on the web"), filled = false) {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(DictionaryConfig.DELETE_ACCOUNT_URL))
                )
            }, lp(8))
        }

        // دکمهٔ ایمیل به پشتیبانی
        if (DictionaryConfig.SUPPORT_EMAIL.isNotBlank()) {
            box.addView(button(AppLang.t("ارسال ایمیل به پشتیبانی", "Email support"), filled = false) {
                startActivity(
                    Intent(
                        Intent.ACTION_SENDTO,
                        Uri.parse("mailto:${DictionaryConfig.SUPPORT_EMAIL}")
                    ).putExtra(
                        Intent.EXTRA_SUBJECT,
                        AppLang.t("حریم خصوصی — ${DictionaryConfig.APP_NAME}", "Privacy — ${DictionaryConfig.APP_NAME}")
                    )
                )
            }, lp(8))
        }
    }
}

/**
 * متن سیاست حریم خصوصی که هم در نسخهٔ آفلاین برنامه و هم در نسخهٔ HTML (وب) استفاده می‌شود.
 * با تغییر [DictionaryConfig] این متن‌ها به‌طور خودکار به‌روز می‌شوند.
 */
object PrivacyText {

    fun sections(): List<Pair<String, String>> {
        val contact = if (DictionaryConfig.SUPPORT_EMAIL.isNotBlank()) {
            DictionaryConfig.SUPPORT_EMAIL
        } else {
            AppLang.t("از طریق صفحهٔ برنامه در فروشگاه", "Through the app page in the store")
        }

        return listOf(
            AppLang.t("مقدمه", "Introduction") to
                AppLang.t("این سیاست توضیح می‌دهد بخش «فرهنگ واژگان» برنامهٔ ${DictionaryConfig.APP_NAME} و ", "This policy explains what information the “Dictionary” section of the ${DictionaryConfig.APP_NAME} app and ") +
                AppLang.t("وب‌سایت ssanssak.ir چه اطلاعاتی را ذخیره می‌کنند و چرا. استفاده از جستجو، مرور و ", "the ssanssak.ir website store and why. Searching, browsing and ") +
                AppLang.t("دیکشنری‌های محلی بدون ساخت حساب ممکن است.", "local dictionaries can be used without creating an account."),

            AppLang.t("اطلاعاتی که روی گوشی شما می‌ماند", "Information that stays on your phone") to
                AppLang.t("دیکشنری‌ها و واژه‌های شخصی، علاقه‌مندی‌ها، پیشرفت تمرین‌ها (جعبهٔ لایتنر)، ", "Personal dictionaries and words, favorites, practice progress (Leitner box), ") +
                AppLang.t("تاریخچهٔ جستجو و دانلود، و مدل رتبه‌بندی شخصی‌شدهٔ جستجو فقط روی گوشی شما ذخیره ", "search and download history, and the personalized search-ranking model are stored only on your phone ") +
                AppLang.t("می‌شوند و بیرون نمی‌روند، مگر اینکه خودتان پشتیبان ابری، انتشار یا ارسال عمومی ", "and don't leave it, unless you yourself tap cloud backup, publish or public sending.") +
                AppLang.t("را بزنید.", ""),

            AppLang.t("اطلاعاتی که با ساخت حساب ذخیره می‌شود", "Information stored when you create an account") to
                AppLang.t("ایمیل، نام نمایشی و نقش حساب شما. این اطلاعات در سرویس Firebase گوگل ", "Your email, display name and account role. This information is kept in Google's Firebase service ") +
                AppLang.t("(Authentication و Firestore) نگهداری می‌شود. گذرواژه فقط نزد Firebase است و ", "(Authentication and Firestore). The password is only with Firebase and ") +
                AppLang.t("ما آن را نمی‌بینیم.", "we can't see it."),

            AppLang.t("محتوایی که خودتان منتشر می‌کنید", "Content you publish yourself") to
                AppLang.t("واژه‌ها و دیکشنری‌هایی که برای نمایش عمومی می‌فرستید، نظرها، امتیازها (👍/👎) ", "Words and dictionaries you send for public display, comments, ratings (👍/👎) ") +
                AppLang.t("و گزارش‌هایی که ثبت می‌کنید همراه با شناسهٔ حساب شما ذخیره می‌شوند. واژه‌ها و ", "and reports you submit are stored together with your account ID. Approved words and ") +
                AppLang.t("دیکشنری‌های تأییدشده برای همهٔ کاربران قابل مشاهده‌اند و نام نمایشی شما در کنار ", "dictionaries are visible to all users and your display name is shown next to ") +
                AppLang.t("آن‌ها (و در جدول برترین‌ها) دیده می‌شود. با فرستادن محتوا تأیید می‌کنید حق ", "them (and in the leaderboard). By sending content you confirm you have the right to publish it.") +
                AppLang.t("انتشارش را دارید.", ""),

            AppLang.t("پشتیبان ابری", "Cloud backup") to
                AppLang.t("اگر «پشتیبان‌گیری در حساب» را بزنید، نسخهٔ دیکشنری شخصی شما به‌صورت خصوصی در ", "If you tap “Back up to the account”, a copy of your personal dictionary is stored privately in ") +
                AppLang.t("حسابتان ذخیره می‌شود و فقط خودتان به آن دسترسی دارید.", "your account and only you can access it."),

            AppLang.t("اعلان‌ها", "Notifications") to
                AppLang.t("اعلان‌های فرهنگ واژگان اختیاری‌اند و با سوییچ داخل برنامه روشن/خاموش می‌شوند. ", "Dictionary notifications are optional and are turned on/off with the switch inside the app. ") +
                AppLang.t("برای آن‌ها فقط وضعیت واژه‌ها و دیکشنری‌های خودتان و فهرست دیکشنری‌های عمومی ", "For them only the status of your own words and dictionaries and the list of public dictionaries ") +
                AppLang.t("بررسی می‌شود.", "is checked."),

            AppLang.t("اشتراک با اشخاص ثالث (در برنامه)", "Sharing with third parties (in the app)") to
                AppLang.t("اطلاعات شما فروخته نمی‌شود و برای تبلیغات استفاده نمی‌شود. داده‌های برنامه فقط ", "Your information isn't sold and isn't used for advertising. The app's data is only ") +
                AppLang.t("در زیرساخت Firebase (گوگل) پردازش می‌شوند. فایل‌هایی که با «اشتراک‌گذاری» ", "processed on Firebase (Google) infrastructure. Files you send with “Share” ") +
                AppLang.t("می‌فرستید به انتخاب خودتان به برنامهٔ مقصد می‌رسند.", "reach the target app of your choice."),

            AppLang.t("دربارهٔ وب‌سایت", "About the website") to
                AppLang.t("وب‌سایت ssanssak.ir برای تحلیل بازدیدها از Google Analytics استفاده می‌کند. ", "The ssanssak.ir website uses Google Analytics to analyze visits. ") +
                AppLang.t("این سرویس اطلاعات ناشناس مانند صفحات بازدیدشده، مدت بازدید و نوع دستگاه را ", "This service collects anonymous information such as pages visited, visit duration and device type. ") +
                AppLang.t("جمع می‌کند. این داده‌ها به حساب کاربری شما در برنامه ارتباطی ندارند و برای ", "This data isn't linked to your account in the app and isn't used to ") +
                AppLang.t("شخصی‌سازی تبلیغات استفاده نمی‌شوند.", "personalize ads."),

            AppLang.t("حذف اطلاعات", "Deleting information") to
                AppLang.t("از «حساب کاربری ← حذف حساب» می‌توانید حساب، پشتیبان‌های ابری و سند کاربری خود ", "From “User account → Delete account” you can delete your account, cloud backups and user document. ") +
                AppLang.t("را حذف کنید. جزئیات بیشتر در صفحهٔ وب حذف حساب ", "More details are on the web account-deletion page ") +
                AppLang.t("(ssanssak.ir/delete-account.html) آمده است. واژه‌ها و نظرهای عمومی‌ای که قبلاً ", "(ssanssak.ir/delete-account.html). Public words and comments you have previously ") +
                AppLang.t("فرستاده‌اید ممکن است برای حفظ یکپارچگی فرهنگ باقی بمانند؛ برای حذف آن‌ها یا هر ", "sent may remain to keep the lexicon's integrity; to delete them or for any ") +
                AppLang.t("پرسش دیگر با ما تماس بگیرید: $contact. با حذف حساب، داده‌های محلی گوشی با حذف ", "other question, contact us: $contact. After the account is deleted, local data on the phone is removed when ") +
                AppLang.t("برنامه یا پاک‌کردن اطلاعات برنامه از بین می‌روند.", "you uninstall the app or clear the app's data."),

            AppLang.t("کودکان", "Children") to
                AppLang.t("این بخش برای کاربران زیر ۱۳ سال طراحی نشده است و آگاهانه اطلاعات آن‌ها را جمع ", "This section isn't designed for users under 13 and doesn't knowingly collect their information.") +
                AppLang.t("نمی‌کند.", ""),

            AppLang.t("تغییرات", "Changes") to
                AppLang.t("هر تغییر در این سیاست در همین صفحه و در نسخهٔ وب اعلام می‌شود. استفادهٔ ", "Any change to this policy is announced on this page and in the web version. Continued use ") +
                AppLang.t("ادامه‌دار به معنی پذیرش نسخهٔ جدید است.", "means acceptance of the new version.")
        )
    }

    /** نسخهٔ HTML سیاست برای استفادهٔ احتمالی در وب‌ویو یا اشتراک‌گذاری. */
    fun html(): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html lang=\"${AppLang.code}\" dir=\"${if (AppLang.isRtl) "rtl" else "ltr"}\"><head><meta charset=\"utf-8\">")
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        sb.append(AppLang.t("<title>سیاست حریم خصوصی — ${DictionaryConfig.APP_NAME}</title></head>", "<title>Privacy policy — ${DictionaryConfig.APP_NAME}</title></head>"))
        sb.append("<body style=\"font-family:sans-serif;max-width:720px;margin:24px auto;padding:0 16px;line-height:1.9\">")
        sb.append(AppLang.t("<h1>سیاست حریم خصوصی — ${DictionaryConfig.APP_NAME}</h1>", "<h1>Privacy policy — ${DictionaryConfig.APP_NAME}</h1>"))
        for ((t, b) in sections()) {
            sb.append("<h2>").append(t).append("</h2><p>").append(b).append("</p>")
        }
        sb.append("</body></html>")
        return sb.toString()
    }
}
