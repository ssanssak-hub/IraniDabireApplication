package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.GlideSettings
import com.example.persianfontkeyboard.GlideSettingsDialog
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled

/**
 * واژگان سریع ذخیره‌شده: واژه‌هایی که با تایپ کشیدنی نوشته شده‌اند و فقط نوشتار، زبان و خط دارند.
 * تا اطلاعاتشان کامل و در «دیکشنری من» ثبت نشود، فقط منبع تایپ کشیدنی‌اند و به هیچ‌جا ارسال نمی‌شوند.
 */
class QuickWordsActivity : BaseDictActivity() {

    private lateinit var list: LinearLayout
    private lateinit var info: android.widget.TextView

    override fun screenTitle(): String = "واژگان سریع ذخیره‌شده"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addBarAction("تنظیمات") { GlideSettingsDialog.show(this) { render() } }
        addBarAction("حذف همه") { confirmClear() }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(24))
        }
        info = label("", 11.5f, secondary = true)
        content.addView(info, lp(0))
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(list, lp(8))
        val scroll = ScrollView(this)
        scroll.addView(content, -1, -2)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        lifecycleScope.launch {
            val items = runSafely { QuickWords.all(this@QuickWordsActivity) }.getOrDefault(emptyList())
            val on = GlideSettings.quickSave(this@QuickWordsActivity)
            info.text = "ذخیره‌سازی سریع هنگام تایپ کشیدنی: " + (if (on) "روشن" else "خاموش") +
                "\nاین واژه‌ها فقط نوشتار، زبان و خط دارند. برای اینکه کامل ثبت شوند و به «دیکشنری من»، ارسال واژه، " +
                "استخر مشترک و… برسند، «تکمیل و ثبت» را بزنید و فیلدهای ضروری را پر کنید. " +
                "تا آن زمان فقط منبعی برای تایپ کشیدنی هستند."
            list.removeAllViews()
            if (items.isEmpty()) {
                list.addView(label("هنوز واژه‌ای ذخیره نشده است.", 13f, secondary = true, center = true), lp(24))
                return@launch
            }
            for (q in items) {
                val c = card()
                // املای واژه با فونت پیش‌فرض اپلیکیشن
                c.addView(label(q.term, 24f).apply {
                    typeface = glyphTypeface
                    textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                })
                val lang = if (q.language.isBlank()) "نامشخص" else LanguageCatalog.displayName(q.language)
                c.addView(label("زبان: $lang   ·   خط: ${q.script.ifBlank { "نامشخص" }}", 12f, secondary = true), lp(2))
                c.addView(label("ناقص — فقط منبع تایپ کشیدنی", 11f, secondary = true), lp(2))
                val row = LinearLayout(this@QuickWordsActivity).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(button("تکمیل و ثبت") { complete(q) }, lp(0, 1f))
                row.addView(button("🗑 حذف", filled = false) { remove(q) }, lp(0, 1f))
                c.addView(row, lp(6))
                list.addView(c, lp(8))
            }
        }
    }

    /** فرم افزودن واژه با نوشتار، زبان و خط پرشده؛ با ذخیرهٔ کامل، نسخهٔ سریع خودکار برداشته می‌شود. */
    private fun complete(q: QuickWordEntity) {
        startActivity(
            Intent(this, AddEditWordActivity::class.java)
                .putExtra(AddEditWordActivity.EXTRA_TERM, q.term)
                .putExtra(AddEditWordActivity.EXTRA_SCRIPT_TEXT, q.script)
                .putExtra(AddEditWordActivity.EXTRA_LANG_ID, q.language)
        )
    }

    private fun remove(q: QuickWordEntity) {
        lifecycleScope.launch {
            runSafely { QuickWords.delete(this@QuickWordsActivity, q.id) }
            render()
        }
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setMessage("همهٔ واژگان سریع ذخیره‌شده حذف شوند؟ (واژه‌های دیکشنری‌ها دست نمی‌خورند)")
            .setPositiveButton("حذف همه") { _, _ ->
                lifecycleScope.launch {
                    runSafely { QuickWords.clear(this@QuickWordsActivity) }
                    render()
                }
            }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }
}
