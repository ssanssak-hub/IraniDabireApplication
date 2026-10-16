package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * سیاست حریم خصوصی بخش فرهنگ واژگان (نسخهٔ داخل برنامه، آفلاین)
 * به‌همراه پیوند به نسخهٔ وب و صفحهٔ حذف حساب.
 */
class PrivacyPolicyActivity : BaseDictActivity() {

    override fun screenTitle(): String = "سیاست حریم خصوصی"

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
            label("آخرین به‌روزرسانی: ۱۴۰۵/۰۷/۲۰", 11f, secondary = true, center = true),
            lp(18)
        )

        // دکمهٔ باز کردن نسخهٔ وب
        if (DictionaryConfig.PRIVACY_URL.isNotBlank()) {
            box.addView(button("باز کردن نسخهٔ وب") {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(DictionaryConfig.PRIVACY_URL))
                )
            }, lp(18))
        }

        // دکمهٔ صفحهٔ حذف حساب
        if (DictionaryConfig.DELETE_ACCOUNT_URL.isNotBlank()) {
            box.addView(button("صفحهٔ حذف حساب در وب", filled = false) {
                startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(DictionaryConfig.DELETE_ACCOUNT_URL))
                )
            }, lp(8))
        }

        // دکمهٔ ایمیل به پشتیبانی
        if (DictionaryConfig.SUPPORT_EMAIL.isNotBlank()) {
            box.addView(button("ارسال ایمیل به پشتیبانی", filled = false) {
                startActivity(
                    Intent(
                        Intent.ACTION_SENDTO,
                        Uri.parse("mailto:${DictionaryConfig.SUPPORT_EMAIL}")
                    ).putExtra(
                        Intent.EXTRA_SUBJECT,
                        "حریم خصوصی — ${DictionaryConfig.APP_NAME}"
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
            "از طریق صفحهٔ برنامه در فروشگاه"
        }

        return listOf(
            "مقدمه" to
                "این سیاست توضیح می‌دهد بخش «فرهنگ واژگان» برنامهٔ ${DictionaryConfig.APP_NAME} و " +
                "وب‌سایت ssanssak.ir چه اطلاعاتی را ذخیره می‌کنند و چرا. استفاده از جستجو، مرور و " +
                "دیکشنری‌های محلی بدون ساخت حساب ممکن است.",

            "اطلاعاتی که روی گوشی شما می‌ماند" to
                "دیکشنری‌ها و واژه‌های شخصی، علاقه‌مندی‌ها، پیشرفت تمرین‌ها (جعبهٔ لایتنر)، " +
                "تاریخچهٔ جستجو و دانلود، و مدل رتبه‌بندی شخصی‌شدهٔ جستجو فقط روی گوشی شما ذخیره " +
                "می‌شوند و بیرون نمی‌روند، مگر اینکه خودتان پشتیبان ابری، انتشار یا ارسال عمومی " +
                "را بزنید.",

            "اطلاعاتی که با ساخت حساب ذخیره می‌شود" to
                "ایمیل، نام نمایشی و نقش حساب شما. این اطلاعات در سرویس Firebase گوگل " +
                "(Authentication و Firestore) نگهداری می‌شود. گذرواژه فقط نزد Firebase است و " +
                "ما آن را نمی‌بینیم.",

            "محتوایی که خودتان منتشر می‌کنید" to
                "واژه‌ها و دیکشنری‌هایی که برای نمایش عمومی می‌فرستید، نظرها، امتیازها (👍/👎) " +
                "و گزارش‌هایی که ثبت می‌کنید همراه با شناسهٔ حساب شما ذخیره می‌شوند. واژه‌ها و " +
                "دیکشنری‌های تأییدشده برای همهٔ کاربران قابل مشاهده‌اند و نام نمایشی شما در کنار " +
                "آن‌ها (و در جدول برترین‌ها) دیده می‌شود. با فرستادن محتوا تأیید می‌کنید حق " +
                "انتشارش را دارید.",

            "پشتیبان ابری" to
                "اگر «پشتیبان‌گیری در حساب» را بزنید، نسخهٔ دیکشنری شخصی شما به‌صورت خصوصی در " +
                "حسابتان ذخیره می‌شود و فقط خودتان به آن دسترسی دارید.",

            "اعلان‌ها" to
                "اعلان‌های فرهنگ واژگان اختیاری‌اند و با سوییچ داخل برنامه روشن/خاموش می‌شوند. " +
                "برای آن‌ها فقط وضعیت واژه‌ها و دیکشنری‌های خودتان و فهرست دیکشنری‌های عمومی " +
                "بررسی می‌شود.",

            "اشتراک با اشخاص ثالث (در برنامه)" to
                "اطلاعات شما فروخته نمی‌شود و برای تبلیغات استفاده نمی‌شود. داده‌های برنامه فقط " +
                "در زیرساخت Firebase (گوگل) پردازش می‌شوند. فایل‌هایی که با «اشتراک‌گذاری» " +
                "می‌فرستید به انتخاب خودتان به برنامهٔ مقصد می‌رسند.",

            "دربارهٔ وب‌سایت" to
                "وب‌سایت ssanssak.ir برای تحلیل بازدیدها از Google Analytics استفاده می‌کند. " +
                "این سرویس اطلاعات ناشناس مانند صفحات بازدیدشده، مدت بازدید و نوع دستگاه را " +
                "جمع می‌کند. این داده‌ها به حساب کاربری شما در برنامه ارتباطی ندارند و برای " +
                "شخصی‌سازی تبلیغات استفاده نمی‌شوند.",

            "حذف اطلاعات" to
                "از «حساب کاربری ← حذف حساب» می‌توانید حساب، پشتیبان‌های ابری و سند کاربری خود " +
                "را حذف کنید. جزئیات بیشتر در صفحهٔ وب حذف حساب " +
                "(ssanssak.ir/delete-account.html) آمده است. واژه‌ها و نظرهای عمومی‌ای که قبلاً " +
                "فرستاده‌اید ممکن است برای حفظ یکپارچگی فرهنگ باقی بمانند؛ برای حذف آن‌ها یا هر " +
                "پرسش دیگر با ما تماس بگیرید: $contact. با حذف حساب، داده‌های محلی گوشی با حذف " +
                "برنامه یا پاک‌کردن اطلاعات برنامه از بین می‌روند.",

            "کودکان" to
                "این بخش برای کاربران زیر ۱۳ سال طراحی نشده است و آگاهانه اطلاعات آن‌ها را جمع " +
                "نمی‌کند.",

            "تغییرات" to
                "هر تغییر در این سیاست در همین صفحه و در نسخهٔ وب اعلام می‌شود. استفادهٔ " +
                "ادامه‌دار به معنی پذیرش نسخهٔ جدید است."
        )
    }

    /** نسخهٔ HTML سیاست برای استفادهٔ احتمالی در وب‌ویو یا اشتراک‌گذاری. */
    fun html(): String {
        val sb = StringBuilder()
        sb.append("<!DOCTYPE html><html lang=\"fa\" dir=\"rtl\"><head><meta charset=\"utf-8\">")
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">")
        sb.append("<title>سیاست حریم خصوصی — ${DictionaryConfig.APP_NAME}</title></head>")
        sb.append("<body style=\"font-family:sans-serif;max-width:720px;margin:24px auto;padding:0 16px;line-height:1.9\">")
        sb.append("<h1>سیاست حریم خصوصی — ${DictionaryConfig.APP_NAME}</h1>")
        for ((t, b) in sections()) {
            sb.append("<h2>").append(t).append("</h2><p>").append(b).append("</p>")
        }
        sb.append("</body></html>")
        return sb.toString()
    }
}
