package com.example.persianfontkeyboard.dictionary

import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.example.persianfontkeyboard.showStyled

/**
 * «مدیریت دیکشنری» (فقط ادمین): همهٔ دیکشنری‌هایی که در گیت‌هاب منتشر شده‌اند (از خود ادمین یا کاربران)
 * با امکان حذف از مخزن گیت‌هاب. دو حالت حذف:
 *  • «حذف از گیت‌هاب» — فایل‌ها پاک می‌شوند ولی اطلاعات سند در Firestore می‌ماند.
 *  • «حذف کامل» — فایل‌ها و سند Firestore هر دو پاک می‌شوند.
 */
class AdminDictionaryManagerActivity : AdminListActivity() {

    override fun screenTitle(): String = "مدیریت دیکشنری (گیت‌هاب)"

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
                name = d.getString("name").orEmpty().ifBlank { "(بدون نام)" },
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
        status.text = if (items.isEmpty()) "هنوز دیکشنری‌ای در گیت‌هاب منتشر نشده است."
        else "${items.size} مورد  ·  $live فایل در گیت‌هاب  ·  ${items.size - live} حذف‌شده از گیت‌هاب"

        val liveIds = items.filter { it.onGithub }.map { it.id }
        if (liveIds.isNotEmpty()) {
            list.addView(
                bulkBar(
                    liveIds,
                    listOf(BulkAction("حذف انتخاب‌شده‌ها از گیت‌هاب") { askRemove(it, deleteDoc = false) })
                ),
                lp()
            )
        }

        for (item in items) list.addView(itemCard(item), lp(8))
    }

    private fun statusLabel(i: Item): String = when {
        !i.onGithub && i.status == "withdrawn" -> "🗑 از گیت‌هاب حذف شده (اطلاعات در Firestore مانده)"
        i.status == "approved" -> "✅ تأییدشده"
        i.status == "rejected" -> "❌ ردشده"
        i.status == "withdrawn" -> "🗑 خارج‌شده از فهرست"
        else -> "⏳ در انتظار تأیید"
    }

    private fun itemCard(i: Item): LinearLayout {
        val c = card()
        if (i.onGithub) c.addView(selectBox(i.id))
        c.addView(label(i.name, 14.5f, bold = true))
        val kb = (i.size + 1023) / 1024
        c.addView(
            label(
                "${i.author}  ·  ${i.language}  ·  ${i.words} واژه" + if (i.onGithub) "  ·  $kb کیلوبایت" else "",
                11.5f, secondary = true
            ),
            lp(2)
        )
        c.addView(label(statusLabel(i), 12f, bold = true), lp(4))
        if (i.onGithub) c.addView(label(i.path, 10.5f, secondary = true).apply {
            textDirection = android.view.View.TEXT_DIRECTION_LTR
        }, lp(2))

        if (i.onGithub) {
            c.addView(button("حذف از گیت‌هاب (اطلاعات Firestore بماند)", filled = false) {
                askRemove(listOf(i.id), deleteDoc = false)
            }, lp(6))
            c.addView(button("حذف کامل (گیت‌هاب + Firestore)", filled = false) {
                askRemove(listOf(i.id), deleteDoc = true)
            }, lp(4))
        } else {
            c.addView(button("حذف کامل سند از Firestore", filled = false) {
                askRemove(listOf(i.id), deleteDoc = true)
            }, lp(6))
        }
        return c
    }

    private fun askRemove(ids: List<String>, deleteDoc: Boolean) {
        val names = ids.mapNotNull { id -> items.firstOrNull { it.id == id }?.name }
        val shown = names.take(5).joinToString("\n") { "• $it" } +
            if (names.size > 5) "\n… و ${names.size - 5} مورد دیگر" else ""
        val msg = if (deleteDoc) {
            "فایل‌های این دیکشنری‌ها از مخزن گیت‌هاب پاک می‌شوند و سند آن‌ها در Firestore هم برای همیشه حذف می‌شود.\n" +
                "(دیکشنری محلی و پشتیبان ابری خودِ کاربر دست‌نخورده می‌ماند.)\n\n$shown"
        } else {
            "فایل‌ها از مخزن گیت‌هاب پاک می‌شوند و از فهرست‌های اپ خارج می‌شوند، ولی اطلاعات ثبت‌شده در Firestore " +
                "(نام، توضیح، تعداد واژه، سازنده) می‌ماند.\n\n$shown"
        }
        AlertDialog.Builder(this)
            .setTitle(if (deleteDoc) "حذف کامل" else "حذف از گیت‌هاب")
            .setMessage(msg)
            .setPositiveButton("حذف") { _, _ -> runRemove(ids, deleteDoc) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun runRemove(ids: List<String>, deleteDoc: Boolean) {
        val msg = label("در حال آماده‌سازی…", 13f).apply { setPadding(dp(20), dp(16), dp(20), dp(8)) }
        val dlg = AlertDialog.Builder(this).setTitle("در حال حذف").setView(msg).setCancelable(false).showStyled()
        lifecycleScope.launch {
            var ok = 0
            val errors = ArrayList<String>()
            for ((n, id) in ids.withIndex()) {
                val name = items.firstOrNull { it.id == id }?.name ?: id
                msg.text = "(${n + 1} از ${ids.size})  $name"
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
            val text = "$ok مورد حذف شد." +
                if (errors.isNotEmpty()) "\n${errors.size} خطا:\n" + errors.take(3).joinToString("\n") else ""
            AlertDialog.Builder(this@AdminDictionaryManagerActivity)
                .setTitle("نتیجه")
                .setMessage(text + "\n\nکاربران با «تازه‌سازی» در کتابخانه/دانلود تغییر را می‌بینند.")
                .setPositiveButton("باشه", null)
                .showStyled()
            reloadNow()
        }
    }
}
