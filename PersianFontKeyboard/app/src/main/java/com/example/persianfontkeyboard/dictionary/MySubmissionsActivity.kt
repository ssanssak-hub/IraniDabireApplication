package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.google.gson.Gson
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/**
 * «ارسال‌های من»: صف ارسال آفلاین، وضعیت واژه‌های ارسالی (با دلیل رد) و وضعیت دیکشنری‌های منتشرشده.
 */
class MySubmissionsActivity : AdminListActivityBase() {

    override fun screenTitle(): String = AppLang.t("ارسال‌های من", "My submissions")

    override suspend fun load() {
        list.removeAllViews()
        if (!AuthRepository.isSignedIn()) {
            status.text = AppLang.t("برای دیدن ارسال‌ها وارد حساب شوید.", "To see your submissions, sign in.")
            list.addView(button(AppLang.t("ورود / ثبت‌نام", "Sign in / Sign up")) { startActivity(Intent(this, AuthActivity::class.java)) }, lp(10))
            return
        }
        val uid = AuthRepository.currentUser()!!.uid
        status.text = ""

        // ۱) صف ارسال آفلاین
        val queued = SyncQueue.list(this).filter { it.uid == uid }
        if (queued.isNotEmpty()) {
            list.addView(label(AppLang.t("در صف ارسال (${queued.size})", "In the sending queue (${queued.size})"), 14f, bold = true), lp(4))
            for (q in queued) {
                val c = card()
                c.addView(wordLine(q.word))
                c.addView(
                    label(
                        if (q.failed.isEmpty()) AppLang.t("منتظر اینترنت؛ خودکار ارسال می‌شود", "Waiting for internet; it's sent automatically")
                        else AppLang.t("ارسال ناموفق: ${q.failed}", "Sending failed: ${q.failed}"),
                        11.5f, secondary = true
                    ),
                    lp(3)
                )
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button(AppLang.t("ارسال حالا", "Send now"), filled = q.failed.isNotEmpty()) {
                    SyncQueue.retry(this, q.word.id)
                    SyncQueue.schedule(this)
                    toast(AppLang.t("ارسال در پس‌زمینه انجام می‌شود", "Sending happens in the background"))
                    reloadNow()
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button(AppLang.t("لغو", "Cancel"), filled = false) {
                    SyncQueue.remove(this, q.word.id)
                    reloadNow()
                }, LinearLayout.LayoutParams(0, -2, 1f))
                c.addView(row, lp(6))
                list.addView(c, lp(6))
            }
        }

        // ۲) واژه‌های ارسال‌شده
        val dictNames = runSafely { RemoteDictionaries.list() }.getOrNull()?.associate { it.id to it.name } ?: emptyMap()
        val mine = runSafely { DictionaryRemote.mine() }
        list.addView(label(AppLang.t("واژه‌های ارسال‌شده", "Submitted words"), 14f, bold = true), lp(14))
        mine.onFailure { list.addView(label(friendlyError(it), 12f, secondary = true), lp(4)) }
        mine.onSuccess { items ->
            if (items.isEmpty()) list.addView(label(AppLang.t("هنوز واژه‌ای ارسال نکرده‌اید.", "You haven't submitted any word yet."), 12f, secondary = true), lp(4))
            for (m in items) {
                val c = card()
                c.addView(wordLine(m.word))
                val st = when (m.status) {
                    "approved" -> AppLang.t("✅ تأییدشده", "✅ Approved")
                    "rejected" -> AppLang.t("❌ ردشده", "❌ Rejected")
                    else -> AppLang.t("⏳ در انتظار بررسی", "⏳ Waiting for review")
                }
                c.addView(label(st, 12.5f, bold = true), lp(3))
                c.addView(
                    label(
                        if (m.target.isBlank()) AppLang.t("مقصد: استخر مشترک", "Target: shared pool") else AppLang.t("مقصد: ${dictNames[m.target] ?: "یک دیکشنری عمومی"}", "Target: ${dictNames[m.target] ?: "a public dictionary"}"),
                        11.5f, secondary = true
                    ),
                    lp(2)
                )
                if (m.status == "rejected") {
                    c.addView(label(AppLang.t("دلیل: ${m.reason.ifBlank { "دلیلی ثبت نشده است" }}", "Reason: ${m.reason.ifBlank { "no reason recorded" }}"), 12f), lp(2))
                }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                if (m.status == "rejected") {
                    row.addView(button(AppLang.t("اصلاح و ارسال دوباره", "Correct and send again")) {
                        startActivity(
                            Intent(this, AddEditWordActivity::class.java)
                                .putExtra(AddEditWordActivity.EXTRA_PREFILL_JSON, Gson().toJson(m.word))
                        )
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                if (m.status == "pending") {
                    row.addView(button(AppLang.t("ویرایش", "Edit"), filled = false) {
                        WordEditDialog.show(this, m.word, AppLang.t("ویرایش ارسال", "Edit submission"), null) { edited, _ ->
                            lifecycleScope.launch {
                                runSafely { DictionaryRemote.updateWord(m.docId, edited) }
                                    .onSuccess { toast(AppLang.t("ویرایش ذخیره شد", "Edit saved")); reloadNow() }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                if (m.status != "approved") {
                    row.addView(button(AppLang.t("حذف", "Delete"), filled = false) { confirmDelete(m) }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                if (row.childCount > 0) c.addView(row, lp(6))
                list.addView(c, lp(6))
            }
        }

        // ۳) دیکشنری‌های منتشرشده
        val published = DictionaryPublisher.allRemoteIds(this)
        if (published.isNotEmpty()) {
            list.addView(label(AppLang.t("دیکشنری‌های منتشرشده", "Published dictionaries"), 14f, bold = true), lp(14))
            val repo = DictionaryRepository.get(this)
            for ((localId, _) in published) {
                val name = repo.dictionary(localId)?.name ?: localId
                val st = runSafely { DictionaryPublisher.remoteStatus(this, localId) }.getOrNull()
                val c = card()
                c.addView(label(name, 14f, bold = true))
                val text = when (st?.first) {
                    "approved" -> AppLang.t("✅ منتشر شده", "✅ Published")
                    "rejected" -> AppLang.t("❌ رد شده — دلیل: ${st?.second.orEmpty().ifBlank { "ثبت نشده" }}", "❌ Rejected — reason: ${st?.second.orEmpty().ifBlank { "not recorded" }}")
                    "pending" -> AppLang.t("⏳ در انتظار بررسی ادمین", "⏳ Waiting for admin review")
                    else -> AppLang.t("وضعیت نامشخص (احتمالاً پس گرفته شده)", "Status unknown (probably withdrawn)")
                }
                c.addView(label(text, 12.5f), lp(3))
                list.addView(c, lp(6))
            }
        }
    }

    private fun wordLine(w: WordEntity): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(TextView(this).apply {
            text = w.term
            typeface = glyphTypeface
            textSize = 24f
            setTextColor(textColor())
            textDirection = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        })
        box.addView(label(w.farsi.ifBlank { w.english }, 14f, bold = true))
        return box
    }

    private fun confirmDelete(m: MineWord) {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("این ارسال حذف شود؟", "Delete this submission?"))
            .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                lifecycleScope.launch {
                    runSafely { DictionaryRemote.deleteWord(m.docId) }
                        .onSuccess { reloadNow() }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
