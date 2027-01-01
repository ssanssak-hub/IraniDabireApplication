package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationManagerCompat

/** گزینه‌های تازهٔ «استعلام نسخه جدید»: آخرین بررسی، فاصلهٔ بررسی، فقط وای‌فای، اعلان‌ها و نادیده‌گرفتن نسخه. */
object UpdateExtras {

    private fun prefs(c: Context) = c.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)

    fun intervalHours(c: Context): Long = prefs(c).getLong("update_interval_h", 6L)
    fun wifiOnly(c: Context): Boolean = prefs(c).getBoolean("update_wifi_only", false)

    /** نتیجهٔ هر بررسی (دستی یا خودکار) برای نمایش «آخرین بررسی». */
    fun record(c: Context, result: UpdateChecker.CheckResult) {
        val outcome = when (result) {
            is UpdateChecker.CheckResult.UpToDate -> if (result.aheadOfStable) "ahead" else "ok"
            is UpdateChecker.CheckResult.UpdateAvailable -> "new:${result.latestVersion}"
            is UpdateChecker.CheckResult.Error -> "error"
        }
        prefs(c).edit().putLong("update_last_at", System.currentTimeMillis()).putString("update_last", outcome).apply()
    }

    private fun lastCheck(c: Context): String {
        val at = prefs(c).getLong("update_last_at", 0L)
        if (at == 0L) return AppLang.t("هنوز بررسی نشده است", "Not checked yet")
        val outcome = prefs(c).getString("update_last", "").orEmpty()
        val text = when {
            outcome == "ahead" -> AppLang.t("نسخهٔ پایدار نصب نیست", "not on the stable version")
            outcome == "ok" -> AppLang.t("به‌روز بود", "up to date")
            outcome.startsWith("new:") -> AppLang.t("نسخهٔ تازه: ", "new version: ") + outcome.removePrefix("new:")
            else -> AppLang.t("ناموفق", "failed")
        }
        return AppLang.t("آخرین بررسی: ", "Last check: ") + TehranTime.full(at) + " — " + text
    }

    fun addTo(act: Activity, body: LinearLayout) {
        body.addView(TextView(act).apply { text = lastCheck(act); textSize = 12f })

        val hours = listOf(6L, 24L, 168L)
        val names = listOf(AppLang.t("هر ۶ ساعت", "Every 6 hours"), AppLang.t("روزانه", "Daily"), AppLang.t("هفتگی", "Weekly"))
        fun intervalLabel() = AppLang.t("⏱ فاصلهٔ بررسی خودکار: ", "⏱ Automatic check interval: ") +
            names[hours.indexOf(intervalHours(act)).coerceAtLeast(0)]
        lateinit var interval: Button
        interval = button(act, body, intervalLabel()) {
            AlertDialog.Builder(act).setItems(names.toTypedArray()) { _, i ->
                prefs(act).edit().putLong("update_interval_h", hours[i]).apply()
                UpdateAutoCheck.reschedule(act)
                interval.text = intervalLabel()
            }.show()
        }
        body.addView(CheckBox(act).apply {
            text = AppLang.t("بررسی خودکار فقط با وای‌فای", "Automatic check on Wi-Fi only")
            isChecked = wifiOnly(act)
            setOnCheckedChangeListener { _, on ->
                prefs(act).edit().putBoolean("update_wifi_only", on).apply()
                UpdateAutoCheck.reschedule(act)
            }
        })
        if (!NotificationManagerCompat.from(act).areNotificationsEnabled()) {
            button(act, body, AppLang.t("⚠️ اعلان‌ها خاموش‌اند؛ روشن‌کردن", "⚠️ Notifications are off; turn on")) {
                runCatching {
                    act.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${act.packageName}")))
                }
            }
        }
    }

    /** دکمه‌های کارت «بروزرسانی موجود است». */
    fun addAvailable(act: Activity, body: LinearLayout, info: UpdateChecker.CheckResult.UpdateAvailable) {
        button(act, body, AppLang.t("📋 رونوشت مشخصات بروزرسانی", "📋 Copy update details")) {
            val text = "${AppInfo.fullVersion} → ${info.latestVersion}\n${info.releaseUrl}"
            (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("update", text))
            Toast.makeText(act, AppLang.t("رونوشت شد", "Copied"), Toast.LENGTH_SHORT).show()
        }
        button(act, body, AppLang.t("🔕 برای این نسخه اعلان نده", "🔕 Don't notify me about this version")) {
            UpdateAutoCheck.skip(act, info.latestVersion)
            Toast.makeText(act, AppLang.t("برای این نسخه اعلان نمی‌گیرید", "You won't be notified about this version"), Toast.LENGTH_SHORT).show()
        }
    }

    private fun button(act: Activity, body: LinearLayout, label: String, onClick: () -> Unit) = Button(act).apply {
        text = label
        isAllCaps = false
        textSize = 12.5f
        setOnClickListener { onClick() }
        body.addView(this, LinearLayout.LayoutParams(-1, -2))
    }
}
