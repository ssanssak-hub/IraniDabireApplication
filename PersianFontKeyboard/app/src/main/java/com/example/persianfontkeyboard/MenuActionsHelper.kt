package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.Toast

object MenuActionsHelper {

    private const val WEBSITE_URL = "https://ssanssak-hub.github.io/WebIraniDabire/"
    private const val FEEDBACK_EMAIL = "sanssak1377@gmail.com"
    private const val DEVELOPER_NAME = "SanssAK"

    // ====================== درباره سازنده ======================
    fun showAboutDeveloperDialog(activity: Activity) {
        val message = "نام سازنده: $DEVELOPER_NAME\n" +
                "نسخه‌ی نرم‌افزار: ${AppInfo.fullVersion}\n\n" +
                "این نرم‌افزار توسط سَنس ساخته شده و تمامی حقوق مادی و معنوی آن متعلق به مؤلف است."

        AlertDialog.Builder(activity)
            .setTitle("اطلاعات سازنده و نرم‌افزار")
            .setMessage(message)
            .setPositiveButton("باشه", null)
            .show()
    }

    // ====================== سایت سازنده ======================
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

    // ====================== درباره اپلیکیشن ======================
    fun showAboutAppDialog(activity: Activity) {
        val message = "این نرم‌افزار از همه‌ی دبیره‌های کهن ایرانی و دبیره‌ی نو ایرانی پشتیبانی " +
                "می‌کند. دبیره‌هایی چون دبیره‌ی ایرانی، پارسی باستان (خط میخی هخامنشی)، پارتی، " +
                "آرامی، پهلوی زبوری، پهلوی کتابی، پهلوی سنگ‌نبشته‌ای، اوستایی، مانوی و ... پوشش داده شده است. " +
                "برای نوشتن با دبیره‌های باستانی ایران، با زدن روی دکمه‌ی «خط →←» در تخته‌کلید " +
                "به سایر خط‌ها و دبیره‌ی عربی بروید."

        AlertDialog.Builder(activity)
            .setTitle("درباره اپلیکیشن (${AppInfo.fullVersion})")
            .setMessage(message)
            .setPositiveButton("باشه", null)
            .show()
    }

    // ====================== بروزرسانی ======================

    /** بروزرسانی دستی: چک می‌کنه، دیالوگ نشون می‌ده، منتظر تأیید کاربر */
    fun openUpdatePage(activity: Activity) {
        showCheckingDialog(activity, silent = false, autoDownload = false)
    }

    /**
     * بروزرسانی خودکار: چک می‌کنه و اگه آپدیت بود، مستقیم دانلود می‌کنه
     * (بدون نیاز به تأیید کاربر)
     */
    fun autoUpdate(activity: Activity) {
        showCheckingDialog(activity, silent = true, autoDownload = true)
    }

    /** آیا Activity هنوز زنده است؟ (برای جلوگیری از کرش هنگام نمایش دیالوگ) */
    private fun Activity.isAlive(): Boolean = !isFinishing && !isDestroyed

    private fun showCheckingDialog(
        activity: Activity,
        silent: Boolean,
        autoDownload: Boolean
    ) {
        // توی حالت خودکار، دیالوگ چک رو نشون نده
        val dialog = if (!silent) {
            AlertDialog.Builder(activity)
                .setTitle("بررسی بروزرسانی")
                .setMessage("در حال بررسی آخرین نسخه...")
                .setCancelable(true)
                .create()
                .also { it.show() }
        } else null

        UpdateChecker.checkForUpdate(activity) { result ->
            try { if (dialog?.isShowing == true) dialog.dismiss() } catch (_: Exception) {}

            // اگر کاربر در این فاصله از صفحه خارج شده، هیچ دیالوگی نساز
            if (!activity.isAlive()) return@checkForUpdate

            when (result) {
                is UpdateChecker.CheckResult.UpToDate -> {
                    // اگه دستی چک شده بود، پیام بده
                    if (!silent) {
                        AlertDialog.Builder(activity)
                            .setTitle("بروزرسانی")
                            .setMessage("✅ شما از آخرین نسخه استفاده می‌کنید.\n\nنسخه فعلی: ${AppInfo.fullVersion}")
                            .setPositiveButton("باشه", null)
                            .show()
                    }
                }

                is UpdateChecker.CheckResult.UpdateAvailable -> {
                    if (autoDownload) {
                        // ✅ حالت خودکار: بدون دیالوگ، مستقیم دانلود کن
                        Toast.makeText(
                            activity,
                            "🔔 نسخه ${result.latestVersion} در حال دانلود است...",
                            Toast.LENGTH_LONG
                        ).show()
                        startDownload(activity, result.downloadUrl)
                    } else {
                        // حالت دستی: دیالوگ نشون بده
                        showUpdateAvailableDialog(activity, result)
                    }
                }

                is UpdateChecker.CheckResult.Error -> {
                    // توی حالت خودکار، خطاها رو نشون نده
                    if (!silent) {
                        AlertDialog.Builder(activity)
                            .setTitle("خطا")
                            .setMessage("❌ ${result.message}")
                            .setPositiveButton("باشه", null)
                            .show()
                    }
                }
            }
        }
    }

    private fun showUpdateAvailableDialog(
        activity: Activity,
        info: UpdateChecker.CheckResult.UpdateAvailable
    ) {
        val sizeText = if (info.fileSize > 0) {
            "\n📊 حجم دانلود: ${UpdateChecker.formatFileSize(info.fileSize)}"
        } else ""

        val message = "🔔 نسخه جدید موجود است!\n\n" +
                "نسخه فعلی شما: ${AppInfo.fullVersion}\n" +
                "نسخه جدید: ${info.latestVersion}" +
                sizeText + "\n\n" +
                "پس از دانلود، به‌طور خودکار نصب‌کننده باز می‌شود."

        AlertDialog.Builder(activity)
            .setTitle("بروزرسانی موجود است")
            .setMessage(message)
            .setCancelable(false)
            .setPositiveButton("دانلود و نصب") { _, _ ->
                startDownload(activity, info.downloadUrl)
            }
            .setNeutralButton("مشاهده تغییرات") { dialog, _ ->
                dialog.dismiss()
                // ✅ تغییرات نسخهٔ جدید (نه نسخهٔ نصب‌شدهٔ فعلی)
                ChangelogHelper.show(activity, "v${info.latestVersion}")
            }
            .setNegativeButton("بعداً", null)
            .show()
    }

    private fun startDownload(activity: Activity, downloadUrl: String) {
        UpdateChecker.downloadAndInstall(
            activity = activity,
            downloadUrl = downloadUrl,
            onStarted = {
                Toast.makeText(
                    activity.applicationContext,
                    "دانلود شروع شد. پس از اتمام، نصب‌کننده باز می‌شود.",
                    Toast.LENGTH_LONG
                ).show()
            },
            onError = { errorMsg ->
                if (activity.isAlive()) {
                    AlertDialog.Builder(activity)
                        .setTitle("دانلود ناموفق")
                        .setMessage("❌ $errorMsg\n\nمی‌توانید به‌صورت دستی از سایت دانلود کنید.")
                        .setPositiveButton("باز کردن سایت") { _, _ ->
                            openUrl(activity, WEBSITE_URL)
                        }
                        .setNegativeButton("باشه", null)
                        .show()
                } else {
                    // Activity بسته شده؛ فقط یک پیام کوتاه نشان بده
                    Toast.makeText(
                        activity.applicationContext,
                        "❌ $errorMsg",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }

    // ====================== اشتراک‌گذاری ======================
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

    // ====================== انتقادات و پیشنهادات ======================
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

    fun openWebVersion(activity: Activity) {
        openUrl(activity, WEBSITE_URL)
    }

    private fun openUrl(activity: Activity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(activity, "امکان باز کردن مرورگر وجود ندارد", Toast.LENGTH_SHORT).show()
        }
    }
}
