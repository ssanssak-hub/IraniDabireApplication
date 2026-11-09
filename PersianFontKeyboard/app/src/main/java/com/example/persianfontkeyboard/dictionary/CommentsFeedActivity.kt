package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.TehranTime
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/** صفحهٔ «ارسال نظر برای واژگان» در فرهنگ واژگان: جستجوی واژه، تازه‌ترین نظرها و نظرهای من. */
class CommentsHubActivity : BaseDictActivity() {

    override fun screenTitle(): String = "ارسال نظر برای واژگان"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        content.addView(
            label(
                "برای هر واژه (دیکشنری برنامه، دیکشنری‌های ساخته‌شده یا دانلودشده و واژه‌های عمومی) می‌توانید " +
                    "نظر بنویسید، به نظر دیگران پاسخ دهید، لایک کنید و نظر خودتان را ویرایش یا حذف کنید.",
                12.5f, secondary = true
            ),
            lp(0)
        )

        fun tile(icon: String, title: String, sub: String, go: () -> Unit) {
            val c = card()
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            row.addView(label(icon, 24f), LinearLayout.LayoutParams(dp(44), -2))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            col.addView(label(title, 15f, bold = true))
            col.addView(label(sub, 11.5f, secondary = true), lp(2))
            row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(row)
            c.setOnClickListener { go() }
            content.addView(c, lp(10))
        }

        tile("🔍", "جستجوی واژه و ارسال نظر", "واژه را پیدا کنید و روی آن بزنید تا گفتگوی واژه باز شود") {
            startActivity(
                Intent(this, WordSearchActivity::class.java).putExtra(WordSearchActivity.EXTRA_COMMENT_MODE, true)
            )
        }
        tile("🆕", "تازه‌ترین نظرها", "آخرین نظرهایی که کاربران زیر واژه‌ها نوشته‌اند") {
            startActivity(Intent(this, CommentsFeedActivity::class.java))
        }
        tile("✏️", "نظرهای من", "نظرهای خودتان را ببینید، ویرایش یا حذف کنید") {
            startActivity(Intent(this, CommentsFeedActivity::class.java).putExtra(CommentsFeedActivity.EXTRA_MINE, true))
        }
    }
}

/** فهرست سراسری نظرها: تازه‌ترین نظرهای همه یا نظرهای خودم (با ویرایش و حذف). */
class CommentsFeedActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_MINE = "mine"
    }

    private lateinit var listBox: LinearLayout
    private val mine: Boolean get() = intent.getBooleanExtra(EXTRA_MINE, false)

    override fun screenTitle(): String =
        if (intent.getBooleanExtra(EXTRA_MINE, false)) "نظرهای من" else "تازه‌ترین نظرها"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        listBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(24))
        }
        // نظرهای کاربران: پیش‌فرض با فونت اپلیکیشن؛ با این گزینه با فونت گوشی
        root.addView(
            DictFontPrefs.checkBox(this) { load() }.apply { setPadding(dp(12), dp(4), dp(12), dp(0)) },
            LinearLayout.LayoutParams(-1, -2)
        )
        val scroll = ScrollView(this)
        scroll.addView(listBox, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        addBarAction("بازخوانی") { load() }
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        listBox.removeAllViews()
        if (mine && !AuthRepository.isSignedIn()) {
            listBox.addView(label("برای دیدن نظرهای خودتان باید وارد حساب شوید.", 13f, center = true, secondary = true), lp(24))
            listBox.addView(button("ورود / ثبت‌نام") { startActivity(Intent(this, AuthActivity::class.java)) }, lp(10))
            return
        }
        listBox.addView(label("در حال دریافت…", 12f, center = true, secondary = true), lp(24))
        lifecycleScope.launch {
            runSafely { if (mine) WordSocial.myComments() else WordSocial.recent() }
                .onSuccess { render(it) }
                .onFailure {
                    listBox.removeAllViews()
                    listBox.addView(label(friendlyError(it), 12.5f, center = true, secondary = true), lp(24))
                }
        }
    }

    private fun render(items: List<FeedComment>) {
        listBox.removeAllViews()
        if (items.isEmpty()) {
            listBox.addView(
                label(if (mine) "هنوز نظری نفرستاده‌اید." else "هنوز نظری ثبت نشده است.", 13f, center = true, secondary = true),
                lp(24)
            )
            return
        }
        for (f in items) {
            val c = f.comment
            val t = f.thread
            val card = card()
            val title = t.term.ifBlank { "واژهٔ عمومی" }
            card.addView(label("💬 $title" + if (t.farsi.isNotBlank()) "   ·   ${t.farsi}" else "", 13.5f, bold = true))
            if (!c.parentId.isNullOrBlank()) {
                card.addView(label("↩ پاسخ" + if (!c.replyToName.isNullOrBlank()) " به ${c.replyToName}" else "", 11f, secondary = true), lp(2))
            }
            card.addView(label(c.text, 13f).apply { DictFontPrefs.apply(this, 13f, 15f) }, lp(4))
            val meta = listOf(
                c.author,
                if (c.at > 0) TehranTime.short(c.at) else "",
                if (c.editedAt > 0) "ویرایش‌شده" else "",
                "👍 ${c.likeCount}"
            ).filter { it.isNotBlank() }.joinToString("  ·  ")
            card.addView(label(meta, 11f, secondary = true), lp(4))
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(button("مشاهدهٔ گفتگو") {
                startActivity(WordCommentsActivity.intentForThread(this, t))
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (mine) {
                row.addView(button("✏️ ویرایش", filled = false) {
                    startActivity(WordCommentsActivity.intentForThread(this, t, c.id))
                }, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(button("🗑 حذف", filled = false) { confirmDelete(f) }, LinearLayout.LayoutParams(0, -2, 1f))
            }
            card.addView(row, lp(6))
            listBox.addView(card, lp(8))
        }
    }

    private fun confirmDelete(f: FeedComment) {
        AlertDialog.Builder(this)
            .setMessage("این نظر حذف شود؟")
            .setPositiveButton("حذف") { _, _ ->
                lifecycleScope.launch {
                    runSafely { WordSocial.deleteComment(f.thread, f.comment.id) }
                        .onSuccess { load() }
                        .onFailure { toast(friendlyError(it)) }
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
