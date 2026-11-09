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

/**
 * «ارسال‌های من»: صف ارسال آفلاین، وضعیت واژه‌های ارسالی (با دلیل رد) و وضعیت دیکشنری‌های منتشرشده.
 */
class MySubmissionsActivity : AdminListActivityBase() {

    override fun screenTitle(): String = "ارسال‌های من"

    override suspend fun load() {
        list.removeAllViews()
        if (!AuthRepository.isSignedIn()) {
            status.text = "برای دیدن ارسال‌ها وارد حساب شوید."
            list.addView(button("ورود / ثبت‌نام") { startActivity(Intent(this, AuthActivity::class.java)) }, lp(10))
            return
        }
        val uid = AuthRepository.currentUser()!!.uid
        status.text = ""

        // ۱) صف ارسال آفلاین
        val queued = SyncQueue.list(this).filter { it.uid == uid }
        if (queued.isNotEmpty()) {
            list.addView(label("در صف ارسال (${queued.size})", 14f, bold = true), lp(4))
            for (q in queued) {
                val c = card()
                c.addView(wordLine(q.word))
                c.addView(
                    label(
                        if (q.failed.isEmpty()) "منتظر اینترنت؛ خودکار ارسال می‌شود"
                        else "ارسال ناموفق: ${q.failed}",
                        11.5f, secondary = true
                    ),
                    lp(3)
                )
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button("ارسال حالا", filled = q.failed.isNotEmpty()) {
                    SyncQueue.retry(this, q.word.id)
                    SyncQueue.schedule(this)
                    toast("ارسال در پس‌زمینه انجام می‌شود")
                    reloadNow()
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button("لغو", filled = false) {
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
        list.addView(label("واژه‌های ارسال‌شده", 14f, bold = true), lp(14))
        mine.onFailure { list.addView(label(friendlyError(it), 12f, secondary = true), lp(4)) }
        mine.onSuccess { items ->
            if (items.isEmpty()) list.addView(label("هنوز واژه‌ای ارسال نکرده‌اید.", 12f, secondary = true), lp(4))
            for (m in items) {
                val c = card()
                c.addView(wordLine(m.word))
                val st = when (m.status) {
                    "approved" -> "✅ تأییدشده"
                    "rejected" -> "❌ ردشده"
                    else -> "⏳ در انتظار بررسی"
                }
                c.addView(label(st, 12.5f, bold = true), lp(3))
                c.addView(
                    label(
                        if (m.target.isBlank()) "مقصد: استخر مشترک" else "مقصد: ${dictNames[m.target] ?: "یک دیکشنری عمومی"}",
                        11.5f, secondary = true
                    ),
                    lp(2)
                )
                if (m.status == "rejected") {
                    c.addView(label("دلیل: ${m.reason.ifBlank { "دلیلی ثبت نشده است" }}", 12f), lp(2))
                }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                if (m.status == "rejected") {
                    row.addView(button("اصلاح و ارسال دوباره") {
                        startActivity(
                            Intent(this, AddEditWordActivity::class.java)
                                .putExtra(AddEditWordActivity.EXTRA_PREFILL_JSON, Gson().toJson(m.word))
                        )
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                if (m.status == "pending") {
                    row.addView(button("ویرایش", filled = false) {
                        WordEditDialog.show(this, m.word, "ویرایش ارسال", null) { edited, _ ->
                            lifecycleScope.launch {
                                runSafely { DictionaryRemote.updateWord(m.docId, edited) }
                                    .onSuccess { toast("ویرایش ذخیره شد"); reloadNow() }
                                    .onFailure { toast(friendlyError(it)) }
                            }
                        }
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                if (m.status != "approved") {
                    row.addView(button("حذف", filled = false) { confirmDelete(m) }, LinearLayout.LayoutParams(0, -2, 1f))
                }
                if (row.childCount > 0) c.addView(row, lp(6))
                list.addView(c, lp(6))
            }
        }

        // ۳) دیکشنری‌های منتشرشده
        val published = DictionaryPublisher.allRemoteIds(this)
        if (published.isNotEmpty()) {
            list.addView(label("دیکشنری‌های منتشرشده", 14f, bold = true), lp(14))
            val repo = DictionaryRepository.get(this)
            for ((localId, _) in published) {
                val name = repo.dictionary(localId)?.name ?: localId
                val st = runSafely { DictionaryPublisher.remoteStatus(this, localId) }.getOrNull()
                val c = card()
                c.addView(label(name, 14f, bold = true))
                val text = when (st?.first) {
                    "approved" -> "✅ منتشر شده"
                    "rejected" -> "❌ رد شده — دلیل: ${st?.second.orEmpty().ifBlank { "ثبت نشده" }}"
                    "pending" -> "⏳ در انتظار بررسی ادمین"
                    else -> "وضعیت نامشخص (احتمالاً پس گرفته شده)"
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
            .setMessage("این ارسال حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                lifecycleScope.launch {
                    runSafely { DictionaryRemote.deleteWord(m.docId) }
                        .onSuccess { reloadNow() }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
