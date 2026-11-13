package com.example.persianfontkeyboard.dictionary

import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * «مدیریت دیکشنری» (فقط ادمین): همهٔ دیکشنری‌هایی که در گیت‌هاب منتشر شده‌اند (از خود ادمین یا کاربران)
 * با امکان حذف از مخزن گیت‌هاب. دو حالت حذف:
 *  • «حذف از گیت‌هاب» — فایل‌ها پاک می‌شوند ولی اطلاعات سند در Firestore می‌ماند.
 *  • «حذف کامل» — فایل‌ها و سند Firestore هر دو پاک می‌شوند.
 */
class AdminDictionaryManagerActivity : AdminListActivity() {

    override fun screenTitle(): String = AppLang.t("مدیریت دیکشنری (گیت‌هاب)", "Dictionary management (GitHub)")

    private class Item(
        val id: String,
        val name: String,
        val author: String,
        val language: String,
        val status: String,
        val path: String,
        val size: Long,
        val words: Long,
        val updated: Long
    ) {
        val onGithub: Boolean get() = path.isNotBlank()
    }

    private var items: List<Item> = emptyList()

    override suspend fun load() {
        val snap = FirebaseFirestore.getInstance()
            .collection(PublishedFiles.COLLECTION)
            .whereEqualTo("source", PublishedFiles.SOURCE)
            .limit(500)
            .get().await()

        items = snap.documents.map { d ->
            val updated = try { d.getTimestamp("updatedAt")?.toDate()?.time ?: 0L } catch (e: Exception) { 0L }
            Item(
                id = d.id,
                name = d.getString("name").orEmpty().ifBlank { AppLang.t("(بدون نام)", "(no name)") },
                author = d.getString("authorName").orEmpty().ifBlank { "—" },
                language = d.getString("language").orEmpty(),
                status = d.getString("status") ?: "pending",
                path = d.getString("githubPath").orEmpty(),
                size = d.getLong("sizeBytes") ?: 0L,
                words = d.getLong("wordCount") ?: 0L,
                updated = updated
            )
        }.sortedByDescending { it.updated }

        val live = items.count { it.onGithub }
        status.text = if (items.isEmpty()) AppLang.t("هنوز دیکشنری‌ای در گیت‌هاب منتشر نشده است.", "No dictionary has been published on GitHub yet.")
        else AppLang.t("${items.size} مورد  ·  $live فایل در گیت‌هاب  ·  ${items.size - live} حذف‌شده از گیت‌هاب", "${items.size} items  ·  $live files on GitHub  ·  ${items.size - live} deleted from GitHub")

        val liveIds = items.filter { it.onGithub }.map { it.id }
        if (liveIds.isNotEmpty()) {
            list.addView(
                bulkBar(
                    liveIds,
                    listOf(BulkAction(AppLang.t("حذف انتخاب‌شده‌ها از گیت‌هاب", "Delete selected from GitHub")) { askRemove(it, deleteDoc = false) })
                ),
                lp()
            )
        }

        for (item in items) list.addView(itemCard(item), lp(8))
    }

    private fun statusLabel(i: Item): String = when {
        !i.onGithub && i.status == "withdrawn" -> AppLang.t("🗑 از گیت‌هاب حذف شده (اطلاعات در Firestore مانده)", "🗑 Deleted from GitHub (data stays in Firestore)")
        i.status == "approved" -> AppLang.t("✅ تأییدشده", "✅ Approved")
        i.status == "rejected" -> AppLang.t("❌ ردشده", "❌ Rejected")
        i.status == "withdrawn" -> AppLang.t("🗑 خارج‌شده از فهرست", "🗑 Removed from the list")
        else -> AppLang.t("⏳ در انتظار تأیید", "⏳ Waiting for approval")
    }

    private fun itemCard(i: Item): LinearLayout {
        val c = card()
        if (i.onGithub) c.addView(selectBox(i.id))
        c.addView(label(i.name, 14.5f, bold = true))
        val kb = (i.size + 1023) / 1024
        c.addView(
            label(
                AppLang.t("${i.author}  ·  ${i.language}  ·  ${i.words} واژه", "${i.author}  ·  ${i.language}  ·  ${i.words} words") + if (i.onGithub) AppLang.t("  ·  $kb کیلوبایت", "  ·  $kb KB") else "",
                11.5f, secondary = true
            ),
            lp(2)
        )
        c.addView(label(statusLabel(i), 12f, bold = true), lp(4))
        if (i.onGithub) c.addView(label(i.path, 10.5f, secondary = true).apply {
            textDirection = android.view.View.TEXT_DIRECTION_LTR
        }, lp(2))

        if (i.onGithub) {
            c.addView(button(AppLang.t("حذف از گیت‌هاب (اطلاعات Firestore بماند)", "Delete from GitHub (keep Firestore data)"), filled = false) {
                askRemove(listOf(i.id), deleteDoc = false)
            }, lp(6))
            c.addView(button(AppLang.t("حذف کامل (گیت‌هاب + Firestore)", "Delete completely (GitHub + Firestore)"), filled = false) {
                askRemove(listOf(i.id), deleteDoc = true)
            }, lp(4))
        } else {
            c.addView(button(AppLang.t("حذف کامل سند از Firestore", "Delete the document completely from Firestore"), filled = false) {
                askRemove(listOf(i.id), deleteDoc = true)
            }, lp(6))
        }
        return c
    }

    private fun askRemove(ids: List<String>, deleteDoc: Boolean) {
        val names = ids.mapNotNull { id -> items.firstOrNull { it.id == id }?.name }
        val shown = names.take(5).joinToString("\n") { "• $it" } +
            if (names.size > 5) AppLang.t("\n… و ${names.size - 5} مورد دیگر", "\n… and ${names.size - 5} more") else ""
        val msg = if (deleteDoc) {
            AppLang.t("فایل‌های این دیکشنری‌ها از مخزن گیت‌هاب پاک می‌شوند و سند آن‌ها در Firestore هم برای همیشه حذف می‌شود.\n", "The files of these dictionaries are erased from the GitHub repository and their documents are permanently deleted from Firestore too.\n") +
                AppLang.t("(دیکشنری محلی و پشتیبان ابری خودِ کاربر دست‌نخورده می‌ماند.)\n\n$shown", "(The user's own local dictionary and cloud backup stay untouched.)\n\n$shown")
        } else {
            AppLang.t("فایل‌ها از مخزن گیت‌هاب پاک می‌شوند و از فهرست‌های اپ خارج می‌شوند، ولی اطلاعات ثبت‌شده در Firestore ", "The files are erased from the GitHub repository and removed from the app's lists, but the information recorded in Firestore ") +
                AppLang.t("(نام، توضیح، تعداد واژه، سازنده) می‌ماند.\n\n$shown", "(name, description, word count, author) stays.\n\n$shown")
        }
        AlertDialog.Builder(this)
            .setTitle(if (deleteDoc) AppLang.t("حذف کامل", "Delete completely") else AppLang.t("حذف از گیت‌هاب", "Delete from GitHub"))
            .setMessage(msg)
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> runRemove(ids, deleteDoc) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runRemove(ids: List<String>, deleteDoc: Boolean) {
        val msg = label(AppLang.t("در حال آماده‌سازی…", "Preparing…"), 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setTitle(AppLang.t("در حال حذف", "Deleting")).setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            var ok = 0
            val errors = ArrayList<String>()
            for ((n, id) in ids.withIndex()) {
                val name = items.firstOrNull { it.id == id }?.name ?: id
                msg.text = AppLang.t("(${n + 1} از ${ids.size})  $name", "(${n + 1} of ${ids.size})  $name")
                val doc = items.firstOrNull { it.id == id }
                runSafely {
                    if (doc != null && !doc.onGithub && !deleteDoc) {
                        return@runSafely // چیزی برای حذف از گیت‌هاب نیست
                    }
                    GithubRemoval.remove(id, deleteDocToo = deleteDoc)
                }.onSuccess { ok++ }
                    .onFailure { errors.add("$name: ${it.message ?: friendlyError(it)}") }
            }
            dlg.dismiss()
            val text = AppLang.t("$ok مورد حذف شد.", "$ok items deleted.") +
                if (errors.isNotEmpty()) AppLang.t("\n${errors.size} خطا:\n", "\n${errors.size} errors:\n") + errors.take(3).joinToString("\n") else ""
            AlertDialog.Builder(this@AdminDictionaryManagerActivity)
                .setTitle(AppLang.t("نتیجه", "Result"))
                .setMessage(text + AppLang.t("\n\nکاربران با «تازه‌سازی» در کتابخانه/دانلود تغییر را می‌بینند.", "\n\nUsers see the change in the library/download with “Refresh”."))
                .setPositiveButton(AppLang.t("باشه", "OK"), null)
                .showStyled()
            reloadNow()
        }
    }
}
