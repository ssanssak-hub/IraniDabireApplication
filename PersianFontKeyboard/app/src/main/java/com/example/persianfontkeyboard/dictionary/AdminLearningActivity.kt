package com.example.persianfontkeyboard.dictionary

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/**
 * «فایل‌های یادگیری» در پنل ادمین: گزارش‌های باز (هر فایل با گزارش‌هایش)، تصمیم ادمین
 * (فایل سالم است / حذف فایل / حذف و مسدود کردن فرستنده) و فهرست مسدودشدگان با امکان رفع مسدودیت.
 * تصمیم‌ها از راه Worker اجرا می‌شود؛ صاحب فایل هم اعلان می‌گیرد.
 */
class AdminLearningActivity : BaseDictActivity() {

    override fun screenTitle(): String = AppLang.t("فایل‌های یادگیری (ادمین)", "Learning files (admin)")

    private lateinit var listBox: LinearLayout
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(listBox, lp(0))
        addBarAction(AppLang.t("مسدودشدگان", "Blocked users")) { showBans() }
        addBarAction(AppLang.t("بازخوانی", "Reload")) { load() }
        load()
    }

    private fun load() {
        listBox.removeAllViews()
        listBox.addView(label(AppLang.t("در حال بارگیری…", "Loading…"), 13f, secondary = true))
        lifecycleScope.launch {
            if (!(try { AuthRepository.isAdmin() } catch (_: Throwable) { false })) {
                listBox.removeAllViews()
                listBox.addView(label(AppLang.t("این بخش فقط برای ادمین است.", "This section is for admins only."), 13f, center = true))
                return@launch
            }
            try {
                val reports = LearningCloud.openReports()
                listBox.removeAllViews()
                val groups = reports.groupBy { it.fileId }
                var shown = 0
                for ((fileId, list) in groups) {
                    val f = LearningCloud.file(fileId) ?: continue
                    if (f.status != "active" && f.status != "flagged") continue   // قبلاً رسیدگی شده
                    listBox.addView(groupCard(f, list), lp(8))
                    shown++
                }
                if (shown == 0) listBox.addView(label(AppLang.t("گزارش بازی وجود ندارد. 🎉", "There is no game report. 🎉"), 13f, secondary = true, center = true))
            } catch (e: Throwable) {
                listBox.removeAllViews()
                listBox.addView(label(AppLang.t("بارگیری ناموفق بود: ${e.message ?: "خطای نامشخص"}", "Loading failed: ${e.message ?: "unknown error"}"), 13f, secondary = true))
            }
        }
    }

    private fun groupCard(f: LearningFile, reports: List<LearningReport>): LinearLayout {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val c = card()
        val state = if (f.status == "flagged") AppLang.t("⚠️ پنهان تا بررسی", "⚠️ Hidden until review") else AppLang.t("فعال", "Active")
        c.addView(label("@${f.ownerHandle} — ${LearningExchange.scopeLabel(f.scope)}", 15f, bold = true))
        c.addView(
            label(
                AppLang.t("نسخهٔ ${f.version} • ${f.translations} ترجمه • ${f.glyphs} نمونه شکل • وضعیت: $state\n", "Version ${f.version} • ${f.translations} translations • ${f.glyphs} shape samples • status: $state\n") +
                    AppLang.t("${reports.size} گزارش باز", "${reports.size} open reports"),
                11.5f, secondary = true
            ),
            lp(3)
        )
        reports.take(6).forEach { r ->
            val line = "• ${LearningReasons.label(r.reason)} (${fmt.format(Date(r.createdAt))})" +
                if (r.note.isNotBlank()) ": ${r.note}" else ""
            c.addView(label(line, 12f), lp(3))
        }
        c.addView(button(AppLang.t("✅ فایل سالم است (رد گزارش‌ها)", "✅ The file is fine (dismiss reports)"), filled = true) { decide(f, "dismiss", AppLang.t("فایل سالم است", "The file is fine")) }, lp(8))
        c.addView(button(AppLang.t("🗑 حذف فایل", "🗑 Delete file"), filled = false) { decide(f, "remove", AppLang.t("حذف فایل", "Delete file")) }, lp(4))
        c.addView(button(AppLang.t("⛔ حذف و مسدود کردن فرستنده", "⛔ Delete and block the sender"), filled = false) { decide(f, "remove_ban", AppLang.t("حذف و مسدودسازی", "Delete and block")) }, lp(4))
        return c
    }

    private fun decide(f: LearningFile, decision: String, title: String) {
        if (busy) return
        val note = input(AppLang.t("دلیل (برای صاحب فایل ارسال می‌شود؛ اختیاری)", "Reason (sent to the file's owner; optional)"))
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(note)
        }
        AlertDialog.Builder(this)
            .setTitle("$title — @${f.ownerHandle}")
            .setMessage(
                when (decision) {
                    "dismiss" -> AppLang.t("گزارش‌ها بسته می‌شوند و فایل دوباره برای همه نمایان می‌شود.", "The reports are closed and the file becomes visible to everyone again.")
                    "remove" -> AppLang.t("فایل از گیت‌هاب حذف و گزارش‌ها بسته می‌شود.", "The file is deleted from GitHub and the reports are closed.")
                    else -> AppLang.t("فایل حذف می‌شود و این کاربر دیگر نمی‌تواند فایل یادگیری آپلود یا به‌روزرسانی کند.", "The file is deleted and this user can no longer upload or update learning files.")
                }
            )
            .setView(box)
            .setPositiveButton(AppLang.t("تأیید", "Confirm")) { _, _ ->
                busy = true
                lifecycleScope.launch {
                    try {
                        val reason = note.text.toString().trim()
                        LearningCloud.adminResolve(f.id, decision, reason)
                        notifyOwner(f, decision, reason)
                        toast(AppLang.t("انجام شد.", "Done."))
                        load()
                    } catch (e: Throwable) {
                        toast(e.message ?: AppLang.t("انجام نشد.", "It wasn't done."))
                    } finally {
                        busy = false
                    }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** اعلان به صاحب فایل (اگر فایل سالم شناخته شد، چیزی فرستاده نمی‌شود). شکست آن مهم نیست. */
    private suspend fun notifyOwner(f: LearningFile, decision: String, reason: String) {
        if (decision == "dismiss") return
        val scope = LearningExchange.scopeLabel(f.scope)
        val title = if (decision == "remove_ban") AppLang.t("فایل یادگیری شما حذف و اشتراک‌گذاری مسدود شد", "Your learning file was deleted and sharing was blocked") else AppLang.t("فایل یادگیری شما حذف شد", "Your learning file was deleted")
        val body = AppLang.t("فایل «$scope» پس از گزارش کاربران توسط ادمین حذف شد.", "The file “$scope” was deleted by the admin after user reports.") + if (reason.isNotBlank()) AppLang.t(" دلیل: $reason", " Reason: $reason") else ""
        try {
            NotificationRepository.create(f.ownerUid, NotificationRepository.TYPE_ADMIN_MESSAGE, title, body, f.id)
        } catch (_: Throwable) {
        }
    }

    private fun showBans() {
        lifecycleScope.launch {
            val bans = try { LearningCloud.bans() } catch (e: Throwable) { toast(e.message ?: AppLang.t("بارگیری نشد.", "Loading failed.")); return@launch }
            if (bans.isEmpty()) { toast(AppLang.t("کاربر مسدودشده‌ای نیست.", "There is no blocked user.")); return@launch }
            val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
            val items = bans.map {
                "@${it.handle.ifBlank { it.uid.take(8) }} • ${fmt.format(Date(it.at))}" +
                    if (it.reason.isNotBlank()) "\n${it.reason}" else ""
            }.toTypedArray()
            AlertDialog.Builder(this@AdminLearningActivity)
                .setTitle(AppLang.t("مسدودشدگان (برای رفع مسدودی بزنید)", "Blocked users (tap to unblock)"))
                .setItems(items) { _, i ->
                    val b = bans[i]
                    AlertDialog.Builder(this@AdminLearningActivity)
                        .setTitle(AppLang.t("رفع مسدودی", "Unblock"))
                        .setMessage(AppLang.t("@${b.handle.ifBlank { b.uid.take(8) }} دوباره می‌تواند فایل یادگیری آپلود کند. انجام شود؟", "@${b.handle.ifBlank { b.uid.take(8) }} can upload learning files again. Do it?"))
                        .setPositiveButton(AppLang.t("رفع مسدودی", "Unblock")) { _, _ ->
                            lifecycleScope.launch {
                                try { LearningCloud.adminUnban(b.uid); toast(AppLang.t("رفع مسدودی شد.", "Unblocked.")) }
                                catch (e: Throwable) { toast(e.message ?: AppLang.t("انجام نشد.", "It wasn't done.")) }
                            }
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                        .showStyled()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled()
        }
    }
}
