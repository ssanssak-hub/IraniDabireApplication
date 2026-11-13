package com.example.persianfontkeyboard.handwriting

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.dictionary.AuthRepository
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.friendlyError
import com.example.persianfontkeyboard.dictionary.runSafely
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** فهرست واژگان ساخته‌شده با دست‌خط: ساختهٔ من، دریافتی‌های آنلاین، و (برای ادمین) صف تأیید. */
class HandwritingListActivity : BaseDictActivity() {

    private enum class Tab { MINE, CLOUD, PENDING }

    private lateinit var repo: HandwritingRepository
    private lateinit var list: LinearLayout
    private lateinit var search: EditText
    private var tab = Tab.MINE
    private var isAdmin = false
    private lateinit var tabRow: LinearLayout

    override fun screenTitle(): String = AppLang.t("واژگان با دست‌خط", "Words in handwriting")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = HandwritingRepository.get(this)
        addBarAction(AppLang.t("➕ جدید", "➕ New")) { startActivity(Intent(this, HandwritingWordActivity::class.java)) }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(tabRow, lp(0))
        search = input(AppLang.t("جستجو در واژه‌ها…", "Search words…"))
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) = reload()
        })
        top.addView(search, lp(6))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(4), dp(12), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(list, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        lifecycleScope.launch {
            isAdmin = runSafely { AuthRepository.isAdmin() }.getOrDefault(false)
            buildTabs()
        }
        buildTabs()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun buildTabs() {
        tabRow.removeAllViews()
        fun t(title: String, v: Tab) =
            tabRow.addView(button(title, filled = tab == v) { tab = v; buildTabs(); reload() }, lp(0, 1f))
        t(AppLang.t("من", "Mine"), Tab.MINE)
        t(AppLang.t("دریافتی‌ها", "Received"), Tab.CLOUD)
        if (isAdmin) t(AppLang.t("در انتظار تأیید", "Pending approval"), Tab.PENDING)
    }

    private fun reload() {
        lifecycleScope.launch {
            val q = search.text.toString().trim()
            val items: List<HandwritingEntity> = when (tab) {
                Tab.MINE -> repo.mine()
                Tab.CLOUD -> {
                    // دریافتی‌های ذخیره‌شده + (اگر وارد حساب است) ارسال‌های خودم و وضعیتشان
                    val local = repo.cloud()
                    local
                }
                Tab.PENDING -> runSafely { HandwritingRemote.pending() }.getOrElse {
                    toast(friendlyError(it)); emptyList()
                }
            }
            val shown = if (q.isEmpty()) items else items.filter {
                it.term.contains(q, true) || it.farsi.contains(q, true) || it.phonetic.contains(q, true) ||
                    it.phonemic.contains(q, true)
            }
            render(shown)
        }
    }

    private fun statusText(h: HandwritingEntity): String = when (h.cloudStatus) {
        HwCloud.PENDING -> AppLang.t("⏳ در انتظار تأیید", "⏳ Pending approval")
        HwCloud.APPROVED -> AppLang.t("☁ منتشر شده", "☁ Published")
        HwCloud.REJECTED -> AppLang.t("✖ ردشده", "✖ Rejected")
        else -> if (h.origin == HwOrigin.MINE) AppLang.t("فقط روی این گوشی", "Only on this phone") else ""
    }

    private fun render(items: List<HandwritingEntity>) {
        list.removeAllViews()
        if (items.isEmpty()) {
            list.addView(label(AppLang.t("موردی نیست.", "Nothing here."), 13f, secondary = true, center = true), lp(24))
            return
        }
        for (h in items) {
            val card = card()
            // املای واژه با فونت پیش‌فرض اپلیکیشن
            card.addView(label(h.term, 20f).apply {
                typeface = glyphTypeface
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            })
            if (h.farsi.isNotBlank()) card.addView(label(h.farsi, 13f, secondary = true), lp(1))
            val latinLine = listOf(h.phonetic, h.phonemic).filter { it.isNotBlank() }.joinToString("  ·  ")
            if (latinLine.isNotBlank()) card.addView(label(latinLine, 12f, secondary = true).apply { typeface = Typeface.DEFAULT }, lp(1))
            val hv = HandwritingView(this).apply {
                useOriginalColors = HandwritingSettings.originalColors(this@HandwritingListActivity)
                setShape(HandwritingCodec.decode(h.data))
                setOnClickListener { play() }
            }
            card.addView(hv, LinearLayout.LayoutParams(-1, dp(100)).apply { topMargin = dp(4) })
            card.addView(label(statusText(h), 11f, secondary = true), lp(2))
            if (tab == Tab.PENDING) {
                val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                r.addView(button(AppLang.t("✔ تأیید", "✔ Approve")) { moderate(h, "approved") }, lp(0, 1f))
                r.addView(button(AppLang.t("✖ رد", "✖ Reject"), filled = false) { moderate(h, "rejected") }, lp(0, 1f))
                card.addView(r, lp(4))
            } else {
                card.setOnClickListener {
                    startActivity(Intent(this, HandwritingWordActivity::class.java).putExtra(HandwritingWordActivity.EXTRA_ID, h.id))
                }
                card.setOnLongClickListener { menu(h); true }
            }
            list.addView(card, lp(8))
        }
    }

    private fun menu(h: HandwritingEntity) {
        AlertDialog.Builder(this)
            .setTitle(h.term)
            .setItems(arrayOf(AppLang.t("ویرایش", "Edit"), AppLang.t("حذف از این گوشی", "Delete from this phone"))) { _, w ->
                if (w == 0) startActivity(Intent(this, HandwritingWordActivity::class.java).putExtra(HandwritingWordActivity.EXTRA_ID, h.id))
                else AlertDialog.Builder(this).setMessage(AppLang.t("این دست‌خط حذف شود؟", "Delete this handwriting?"))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ -> lifecycleScope.launch { repo.delete(h.id); reload() } }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
            }.showStyled()
    }

    private fun moderate(h: HandwritingEntity, status: String) {
        lifecycleScope.launch {
            runSafely { HandwritingRemote.setStatus(h.cloudId.ifBlank { h.id }, status) }
                .onSuccess { toast(if (status == "approved") AppLang.t("تأیید شد.", "Approved.") else AppLang.t("رد شد.", "Rejected.")); reload() }
                .onFailure { toast(friendlyError(it)) }
        }
    }
}
