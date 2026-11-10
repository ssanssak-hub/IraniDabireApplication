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

/**
 * «فایل‌های یادگیری» در پنل ادمین: گزارش‌های باز (هر فایل با گزارش‌هایش)، تصمیم ادمین
 * (فایل سالم است / حذف فایل / حذف و مسدود کردن فرستنده) و فهرست مسدودشدگان با امکان رفع مسدودیت.
 * تصمیم‌ها از راه Worker اجرا می‌شود؛ صاحب فایل هم اعلان می‌گیرد.
 */
class AdminLearningActivity : BaseDictActivity() {

    override fun screenTitle(): String = "فایل‌های یادگیری (ادمین)"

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
        addBarAction("مسدودشدگان") { showBans() }
        addBarAction("بازخوانی") { load() }
        load()
    }

    private fun load() {
        listBox.removeAllViews()
        listBox.addView(label("در حال بارگیری…", 13f, secondary = true))
        lifecycleScope.launch {
            if (!(try { AuthRepository.isAdmin() } catch (_: Throwable) { false })) {
                listBox.removeAllViews()
                listBox.addView(label("این بخش فقط برای ادمین است.", 13f, center = true))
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
                if (shown == 0) listBox.addView(label("گزارش بازی وجود ندارد. 🎉", 13f, secondary = true, center = true))
            } catch (e: Throwable) {
                listBox.removeAllViews()
                listBox.addView(label("بارگیری ناموفق بود: ${e.message ?: "خطای نامشخص"}", 13f, secondary = true))
            }
        }
    }

    private fun groupCard(f: LearningFile, reports: List<LearningReport>): LinearLayout {
        val fmt = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
        val c = card()
        val state = if (f.status == "flagged") "⚠️ پنهان تا بررسی" else "فعال"
        c.addView(label("@${f.ownerHandle} — ${LearningExchange.scopeLabel(f.scope)}", 15f, bold = true))
        c.addView(
            label(
                "نسخهٔ ${f.version} • ${f.translations} ترجمه • ${f.glyphs} نمونه شکل • وضعیت: $state\n" +
                    "${reports.size} گزارش باز",
                11.5f, secondary = true
            ),
            lp(3)
        )
        reports.take(6).forEach { r ->
            val line = "• ${LearningReasons.label(r.reason)} (${fmt.format(Date(r.createdAt))})" +
                if (r.note.isNotBlank()) ": ${r.note}" else ""
            c.addView(label(line, 12f), lp(3))
        }
        c.addView(button("✅ فایل سالم است (رد گزارش‌ها)", filled = true) { decide(f, "dismiss", "فایل سالم است") }, lp(8))
        c.addView(button("🗑 حذف فایل", filled = false) { decide(f, "remove", "حذف فایل") }, lp(4))
        c.addView(button("⛔ حذف و مسدود کردن فرستنده", filled = false) { decide(f, "remove_ban", "حذف و مسدودسازی") }, lp(4))
        return c
    }

    private fun decide(f: LearningFile, decision: String, title: String) {
        if (busy) return
        val note = input("دلیل (برای صاحب فایل ارسال می‌شود؛ اختیاری)")
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), 0)
            addView(note)
        }
        AlertDialog.Builder(this)
            .setTitle("$title — @${f.ownerHandle}")
            .setMessage(
                when (decision) {
                    "dismiss" -> "گزارش‌ها بسته می‌شوند و فایل دوباره برای همه نمایان می‌شود."
                    "remove" -> "فایل از گیت‌هاب حذف و گزارش‌ها بسته می‌شود."
                    else -> "فایل حذف می‌شود و این کاربر دیگر نمی‌تواند فایل یادگیری آپلود یا به‌روزرسانی کند."
                }
            )
            .setView(box)
            .setPositiveButton("تأیید") { _, _ ->
                busy = true
                lifecycleScope.launch {
                    try {
                        val reason = note.text.toString().trim()
                        LearningCloud.adminResolve(f.id, decision, reason)
                        notifyOwner(f, decision, reason)
                        toast("انجام شد.")
                        load()
                    } catch (e: Throwable) {
                        toast(e.message ?: "انجام نشد.")
                    } finally {
                        busy = false
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    /** اعلان به صاحب فایل (اگر فایل سالم شناخته شد، چیزی فرستاده نمی‌شود). شکست آن مهم نیست. */
    private suspend fun notifyOwner(f: LearningFile, decision: String, reason: String) {
        if (decision == "dismiss") return
        val scope = LearningExchange.scopeLabel(f.scope)
        val title = if (decision == "remove_ban") "فایل یادگیری شما حذف و اشتراک‌گذاری مسدود شد" else "فایل یادگیری شما حذف شد"
        val body = "فایل «$scope» پس از گزارش کاربران توسط ادمین حذف شد." + if (reason.isNotBlank()) " دلیل: $reason" else ""
        try {
            NotificationRepository.create(f.ownerUid, NotificationRepository.TYPE_ADMIN_MESSAGE, title, body, f.id)
        } catch (_: Throwable) {
        }
    }

    private fun showBans() {
        lifecycleScope.launch {
            val bans = try { LearningCloud.bans() } catch (e: Throwable) { toast(e.message ?: "بارگیری نشد."); return@launch }
            if (bans.isEmpty()) { toast("کاربر مسدودشده‌ای نیست."); return@launch }
            val fmt = SimpleDateFormat("yyyy/MM/dd", Locale.US)
            val items = bans.map {
                "@${it.handle.ifBlank { it.uid.take(8) }} • ${fmt.format(Date(it.at))}" +
                    if (it.reason.isNotBlank()) "\n${it.reason}" else ""
            }.toTypedArray()
            AlertDialog.Builder(this@AdminLearningActivity)
                .setTitle("مسدودشدگان (برای رفع مسدودی بزنید)")
                .setItems(items) { _, i ->
                    val b = bans[i]
                    AlertDialog.Builder(this@AdminLearningActivity)
                        .setTitle("رفع مسدودی")
                        .setMessage("@${b.handle.ifBlank { b.uid.take(8) }} دوباره می‌تواند فایل یادگیری آپلود کند. انجام شود؟")
                        .setPositiveButton("رفع مسدودی") { _, _ ->
                            lifecycleScope.launch {
                                try { LearningCloud.adminUnban(b.uid); toast("رفع مسدودی شد.") }
                                catch (e: Throwable) { toast(e.message ?: "انجام نشد.") }
                            }
                        }
                        .setNegativeButton("انصراف", null)
                        .showStyled()
                }
                .setNegativeButton("بستن", null)
                .showStyled()
        }
    }
}
