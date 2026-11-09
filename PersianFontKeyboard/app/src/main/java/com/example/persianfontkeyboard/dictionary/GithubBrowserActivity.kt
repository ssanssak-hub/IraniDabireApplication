package com.example.persianfontkeyboard.dictionary

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/**
 * مرور پوشه‌های گیت‌هاب داخل اپ: زبان‌ها ← کاربران ← فایل‌ها.
 * با انتخاب یک فایل می‌شود آن را وارد کرد، لینک مستقیمش را کپی یا ارسال کرد.
 * ورود از همان مسیر «لینک مستقیم» در MyDictionariesActivity انجام می‌شود (پیش‌نمایش، ادغام/جایگزینی و …).
 */
class GithubBrowserActivity : BaseDictActivity() {

    private lateinit var crumb: android.widget.TextView
    private lateinit var list: LinearLayout

    /** پشتهٔ مسیرها؛ اولین عنصر ریشه است. */
    private val stack = ArrayList<String>().apply { add(GithubConfig.ROOT) }

    override fun screenTitle(): String = "دیکشنری‌های گیت‌هاب"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        addBarAction("بازخوانی") { load(force = true) }

        crumb = label("", 12f, secondary = true).apply { setPadding(dp(14), dp(10), dp(14), dp(4)) }
        root.addView(crumb, lp())

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(24))
        }
        val scroll = ScrollView(this)
        scroll.addView(list, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        onBackPressedDispatcher.addCallback(this) {
            if (stack.size > 1) {
                stack.removeAt(stack.lastIndex)
                load()
            } else {
                finish()
            }
        }
        load()
    }

    private fun depth() = stack.size - 1

    private fun titleOf(e: GhEntry): String =
        if (e.isDir && depth() == 0) {
            LanguageCatalog.find(e.name)?.let { "${it.fa} (${it.en})" } ?: e.name
        } else e.name

    private fun load(force: Boolean = false) {
        val path = stack.last()
        crumb.text = when (depth()) {
            0 -> "زبان‌ها"
            1 -> "زبان: " + (LanguageCatalog.find(path.substringAfterLast('/'))?.fa ?: path.substringAfterLast('/'))
            else -> "کاربر: " + path.substringAfterLast('/')
        }
        list.removeAllViews()
        list.addView(label("در حال دریافت از گیت‌هاب…", 13f, center = true, secondary = true), lp(24))
        lifecycleScope.launch {
            runSafely { GithubApi.list(path, force) }
                .onSuccess { render(it) }
                .onFailure { showError(it) }
        }
    }

    private fun showError(e: Throwable) {
        list.removeAllViews()
        list.addView(label("دریافت فهرست ناموفق بود:\n${e.message ?: friendlyError(e)}", 13f, center = true), lp(24))
        list.addView(button("تلاش دوباره") { load(force = true) }, lp(12))
    }

    private fun render(entries: List<GhEntry>) {
        list.removeAllViews()
        // فایل‌های صوتی همراه جداگانه نشان داده نمی‌شوند؛ با فایل دیکشنری وارد می‌شوند.
        val shown = entries.filter { it.isDir || it.isDictionaryFile }
        if (shown.isEmpty()) {
            list.addView(label("هنوز چیزی اینجا نیست.", 13f, center = true, secondary = true), lp(24))
            return
        }
        for (e in shown) {
            val c = card()
            c.addView(label(titleOf(e), 14f, bold = true))
            if (!e.isDir) {
                val kb = (e.size + 1023) / 1024
                val badge = when (e.status) {
                    "approved" -> ""
                    "rejected" -> "  ·  ردشده"
                    else -> "  ·  در انتظار تأیید" + if (e.mine) " (فقط برای شما)" else ""
                }
                c.addView(label("${e.ext.uppercase()}  ·  $kb کیلوبایت$badge", 11.5f, secondary = true), lp(2))
            }
            c.setOnClickListener { if (e.isDir) open(e) else showFileMenu(e) }
            list.addView(c, lp(8))
        }
    }

    private fun open(dir: GhEntry) {
        stack.add(dir.path)
        load()
    }

    private fun showFileMenu(e: GhEntry) {
        val url = e.downloadUrl
        if (url == null) {
            toast("لینک این فایل در دسترس نیست.")
            return
        }
        val items = arrayOf("ورود به دیکشنری‌های من", "کپی لینک مستقیم", "ارسال لینک")
        AlertDialog.Builder(this)
            .setTitle(e.name)
            .setItems(items) { _, i ->
                when (i) {
                    0 -> startActivity(
                        Intent(this, MyDictionariesActivity::class.java)
                            .putExtra(MyDictionariesActivity.EXTRA_ACTION, MyDictionariesActivity.ACTION_IMPORT_LINK)
                            .putExtra(MyDictionariesActivity.EXTRA_LINK, url)
                    )
                    1 -> {
                        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager)
                            .setPrimaryClip(ClipData.newPlainText("dictionary link", url))
                        toast("لینک کپی شد.")
                    }
                    else -> startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, url),
                            "ارسال لینک"
                        )
                    )
                }
            }
            .setNegativeButton("بستن", null)
            .showStyled()
    }
}
