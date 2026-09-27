package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.Toast

/**
 * تمام واکنش‌های آیتم‌های منوی کناری (به‌جز باز کردن لیست فایل‌ها) اینجا
 * پیاده‌سازی شده تا MainActivity شلوغ نشود.
 */
object MenuActionsHelper {

    private const val WEBSITE_URL = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-"
    private const val FEEDBACK_EMAIL = "sanssak1377@gmail.com"
    private const val DEVELOPER_NAME = "SanssAK"

    /** اطلاعات سازنده و نرم‌افزار: نسخه به‌صورت خودکار از خود اپلیکیشن خوانده می‌شود */
    fun showAboutDeveloperDialog(activity: Activity) {
        val versionName = try {
            activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "-"
        } catch (e: Exception) {
            "-"
        }

        val message = "نام سازنده: $DEVELOPER_NAME\n" +
                "نسخه‌ی نرم‌افزار: $versionName\n\n" +
                "این نرم‌افزار توسط سَنس ساخته شده و تمامی حقوق آن متعلق به مؤلف است."

        AlertDialog.Builder(activity)
            .setTitle("اطلاعات سازنده و نرم‌افزار")
            .setMessage(message)
            .setPositiveButton("باشه", null)
            .show()
    }

    /** سایت سازنده و دانلود نسخه‌های اپلیکیشن */
    fun showWebsiteDialog(activity: Activity) {
        val message = "می‌توانید نسخه‌های جدیدتر این اپلیکیشن و نسخه‌های دیگر این اپلیکیشن را " +
                "برای پلتفرم‌های دیگر از وب‌سایت زیر دانلود کنید:\n\n$WEBSITE_URL"

        AlertDialog.Builder(activity)
            .setTitle("سایت سازنده و دانلود")
            .setMessage(message)
            .setPositiveButton("باز کردن سایت") { _, _ -> openUrl(activity, WEBSITE_URL) }
            .setNegativeButton("بستن", null)
            .show()
    }

    /** درباره اپلیکیشن: توضیح دبیره‌های پشتیبانی‌شده */
    fun showAboutAppDialog(activity: Activity) {
        val message = "این نرم‌افزار از همه‌ی دبیره‌های کهن ایرانی و دبیره‌ی نو ایرانی پشتیبانی " +
                "می‌کند. دبیره‌هایی چون دبیره‌ی ایرانی، پارسی باستان (خط میخی هخامنشی)، پارتی، " +
                "آرامی، پهلوی کتابی، پهلوی سنگ‌نبشته‌ای، اوستایی، مانوی و ... پوشش داده شده است. " +
                "برای نوشتن با دبیره‌های باستانی ایران، با زدن روی دکمه‌ی «خط →←» در تخته‌کلید " +
                "به سایر خط‌ها و دبیره‌ی عربی بروید."

        AlertDialog.Builder(activity)
            .setTitle("درباره اپلیکیشن")
            .setMessage(message)
            .setPositiveButton("باشه", null)
            .show()
    }

    /** بروزرسانی: بلافاصله کاربر را به سایت هدایت می‌کند */
    fun openUpdatePage(activity: Activity) {
        openUrl(activity, WEBSITE_URL)
    }

    /** پیشنهاد اضافه: اشتراک‌گذاری خود اپلیکیشن با دیگران */
    fun shareApp(activity: Activity) {
        val shareText = "دبیره ایرانی؛ کیبورد دبیره‌های باستانی و نوین ایرانی:\n$WEBSITE_URL"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری برنامه"))
        } catch (e: Exception) {
            Toast.makeText(activity, "اشتراک‌گذاری ممکن نشد", Toast.LENGTH_SHORT).show()
        }
    }

    /** انتقادات و پیشنهادات: نوع درخواست + متن، سپس ارسال ایمیل خودکار */
    fun showFeedbackDialog(activity: Activity) {
        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_feedback, null)
        val radioGroup = view.findViewById<RadioGroup>(R.id.radioFeedbackType)
        val editText = view.findViewById<EditText>(R.id.editFeedbackText)

        val dialog = AlertDialog.Builder(activity)
            .setTitle("انتقادات و پیشنهادات")
            .setView(view)
            .setPositiveButton("ارسال", null)
            .setNegativeButton("انصراف", null)
            .create()

        // با setOnShowListener جلوگیری می‌کنیم که با متن خالی دیالوگ بسته شود
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val typeLabel = when (radioGroup.checkedRadioButtonId) {
                    R.id.radioSuggestion -> "پیشنهاد"
                    R.id.radioComplaint -> "انتقاد"
                    R.id.radioBug -> "اعلام مشکل / باگ"
                    else -> "سایر"
                }
                val text = editText.text.toString().trim()
                if (text.isEmpty()) {
                    Toast.makeText(activity, "لطفاً متن پیام را وارد کنید", Toast.LENGTH_SHORT).show()
                } else {
                    sendFeedbackEmail(activity, typeLabel, text)
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun sendFeedbackEmail(activity: Activity, type: String, body: String) {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:")
            putExtra(Intent.EXTRA_EMAIL, arrayOf(FEEDBACK_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, "بازخورد دبیره ایرانی - $type")
            putExtra(Intent.EXTRA_TEXT, body)
        }
        try {
            activity.startActivity(Intent.createChooser(intent, "ارسال بازخورد از طریق ایمیل"))
        } catch (e: Exception) {
            Toast.makeText(activity, "برنامه‌ی ایمیل روی دستگاه پیدا نشد", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openUrl(activity: Activity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(activity, "امکان باز کردن مرورگر وجود ندارد", Toast.LENGTH_SHORT).show()
        }
    }
}
