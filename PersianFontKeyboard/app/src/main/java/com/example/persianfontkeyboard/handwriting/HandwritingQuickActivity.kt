package com.example.persianfontkeyboard.handwriting

import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.dictionary.AddEditWordActivity
import com.example.persianfontkeyboard.dictionary.BaseDictActivity
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/**
 * «دست‌خط‌های سریع ذخیره‌شده» در فرهنگ واژگان: هر واژه‌ای که با دست‌خط نوشته شده (ویرایشگر اصلی، تبدیل متن،
 * قلم نوری، واژه با دست‌خط ...) خودکار این‌جاست. از این‌جا می‌توان آن را به واژه‌های دیکشنری‌ها اضافه کرد.
 * همین دست‌خط‌ها هنگام ساخت و ویرایش واژه و برای پیشنهاد واژه در کادر نوشتن و قلم نوری هم منبع‌اند.
 */
class HandwritingQuickActivity : BaseDictActivity() {

    private lateinit var repo: HandwritingRepository
    private lateinit var list: LinearLayout
    private lateinit var search: EditText
    private lateinit var countLabel: android.widget.TextView
    private val glyphTf: Typeface by lazy { AncientGlyphs.baseTypeface(this) ?: Typeface.DEFAULT }

    override fun screenTitle(): String = AppLang.t("دست‌خط‌های سریع ذخیره‌شده", "Saved quick handwritings")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = HandwritingRepository.get(this)
        addBarAction(AppLang.t("🗑 پاک‌کردن همه", "🗑 Clear all")) { confirmClear() }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        top.addView(label(
            AppLang.t(
                "هر واژه‌ای که با دست‌خط می‌نویسید خودکار این‌جا نگه داشته می‌شود. این دست‌خط‌ها را می‌توانید به واژه‌های دیکشنری‌ها اضافه کنید؛ هنگام ساخت و ویرایش واژه، و برای پیشنهاد واژه در ویرایشگر اصلی، تبدیل متن و قلم نوری هم به کار می‌روند.",
                "Every word you write by hand is kept here automatically. You can add these handwritings to dictionary words; they are also used when creating and editing words, and to suggest words in the main editor, the converter and the stylus."
            ), 12f, secondary = true
        ))
        countLabel = label("", 11.5f, secondary = true)
        top.addView(countLabel, lp(4))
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
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    private fun reload() {
        lifecycleScope.launch {
            val all = runSafely { repo.quick() }.getOrNull().orEmpty()
            HandwritingQuickPrefs.prune(this@HandwritingQuickActivity, all.map { it.id })
            val q = search.text.toString().trim()
            val shown = if (q.isEmpty()) all else all.filter { it.term.contains(q, true) }
            countLabel.text = AppLang.t("${all.size} دست‌خط سریع ذخیره شده", "${all.size} quick handwritings saved")
            render(shown)
        }
    }

    private fun render(items: List<HandwritingEntity>) {
        list.removeAllViews()
        if (items.isEmpty()) {
            list.addView(label(AppLang.t("هنوز دست‌خط سریعی ذخیره نشده است. با ✍ در ویرایشگر اصلی، تبدیل متن یا قلم نوری بنویسید.", "No quick handwriting has been saved yet. Write with ✍ in the main editor, the converter or the stylus."), 13f, secondary = true, center = true), lp(24))
            return
        }
        val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        for (h in items) {
            val card = card()
            card.addView(label(h.term, 20f).apply {
                typeface = if (WordForms.hasLatin(h.term) || WordForms.hasArabicScript(h.term)) Typeface.DEFAULT else glyphTf
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            })
            card.addView(label(HandwritingQuick.sourceLabel(h.dictionaryName) + "  •  " + df.format(Date(h.updatedAt)), 11f, secondary = true), lp(1))
            val hv = HandwritingView(this).apply {
                useOriginalColors = HandwritingSettings.originalColors(this@HandwritingQuickActivity)
                setShape(HandwritingCodec.decode(h.data))
                setOnClickListener { play() }
            }
            card.addView(hv, LinearLayout.LayoutParams(-1, dp(100)).apply { topMargin = dp(4) })
            val enabled = HandwritingQuickPrefs.isEnabled(this, h.id)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
            }
            row.addView(SwitchCompat(this).apply {
                isChecked = enabled
                text = AppLang.t("فعال", "On")
                contentDescription = AppLang.t("فعال یا غیرفعال کردن این دست‌خط سریع", "Enable or disable this quick handwriting")
                setOnCheckedChangeListener { _, on ->
                    HandwritingQuickPrefs.setEnabled(this@HandwritingQuickActivity, h.id, on)
                    card.alpha = if (on) 1f else 0.5f
                }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(8) })
            row.addView(button(AppLang.t("📚 افزودن به واژه", "📚 Add to a word")) { addToWord(h) }, lp(0, 1f))
            row.addView(button("⋯", filled = false) { menu(h) }, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
            card.addView(row, lp(4))
            card.setOnLongClickListener { menu(h); true }
            card.alpha = if (enabled) 1f else 0.5f
            list.addView(card, lp(8))
        }
    }

    /** عنوان پنجره‌ها: واژه با فونت پیش‌فرض اپلیکیشن (فونت دبیره‌ها) نوشته می‌شود، نه فونت گوشی. */
    private fun appFontTitle(term: String): CharSequence {
        if (WordForms.hasLatin(term) || WordForms.hasArabicScript(term)) return term
        return HandwritingUi.labelWithAppFontWord(this, "", term)
    }

    /** انتخاب نحوهٔ افزودن: فرم ساخت/ویرایش واژه، یا ثبت مستقیم در فرهنگ. */
    private fun addToWord(h: HandwritingEntity) {
        val items = arrayOf(
            AppLang.t("➕ ساخت واژهٔ تازه با این دست‌خط (فرم کامل)", "➕ Create a new word with this handwriting (full form)"),
            AppLang.t("📚 ثبت مستقیم (وصل به واژهٔ موجود یا ساخت واژهٔ تازه)", "📚 Record directly (attach to an existing word or create a new one)")
        )
        AlertDialog.Builder(this)
            .setTitle(appFontTitle(h.term))
            .setItems(items) { _, w ->
                if (w == 0) {
                    startActivity(
                        Intent(this, AddEditWordActivity::class.java)
                            .putExtra(AddEditWordActivity.EXTRA_TERM, h.term)
                            .putExtra(AddEditWordActivity.EXTRA_HANDWRITING_DATA, h.data)
                    )
                } else {
                    lifecycleScope.launch {
                        val w2 = HandwritingQuick.addToDictionary(this@HandwritingQuickActivity, h.term, h.data)
                        if (w2 == null) toast(AppLang.t("ثبت ناموفق بود.", "Recording failed."))
                        else toast(AppLang.t("دست‌خط به واژهٔ «${w2.term}» در فرهنگ واژگان وصل شد.", "The handwriting was attached to “${w2.term}” in the dictionary."))
                    }
                }
            }
            .showStyled()
    }

    private fun menu(h: HandwritingEntity) {
        val items = arrayOf(
            AppLang.t("📝 ارسال به «واژه با دست‌خط»", "📝 Send to “Word in handwriting”"),
            AppLang.t("✏ تغییر املای واژه", "✏ Change the word's spelling"),
            AppLang.t("🗑 حذف", "🗑 Delete")
        )
        AlertDialog.Builder(this)
            .setTitle(appFontTitle(h.term))
            .setItems(items) { _, w ->
                when (w) {
                    0 -> startActivity(
                        Intent(this, HandwritingWordActivity::class.java)
                            .putExtra(HandwritingWordActivity.EXTRA_TERM, h.term)
                            .putExtra(HandwritingWordActivity.EXTRA_DATA, h.data)
                    )
                    1 -> rename(h)
                    else -> lifecycleScope.launch { repo.delete(h.id); HandwritingQuickPrefs.setEnabled(this@HandwritingQuickActivity, h.id, true); reload() }
                }
            }
            .showStyled()
    }

    private fun rename(h: HandwritingEntity) {
        val box = EditText(this).apply {
            setText(h.term)
            setSelection(text.length)
            textSize = 20f
            typeface = glyphTf
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        val wrap = LinearLayout(this).apply {
            setPadding(dp(20), dp(10), dp(20), dp(4))
            addView(box, LinearLayout.LayoutParams(-1, -2))
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("املای واژه", "Word spelling"))
            .setView(wrap)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val t = box.text.toString().trim()
                val key = WordForms.termKey(t)
                if (key.isEmpty()) return@setPositiveButton
                lifecycleScope.launch {
                    repo.update(h.copy(term = t, termKey = key, updatedAt = System.currentTimeMillis()))
                    reload()
                }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun confirmClear() {
        AlertDialog.Builder(this)
            .setMessage(AppLang.t("همهٔ دست‌خط‌های سریع ذخیره‌شده پاک شود؟ دست‌خط واژه‌های ثبت‌شده در دیکشنری‌ها دست نمی‌خورد.", "Delete all saved quick handwritings? Handwritings already attached to dictionary words are not touched."))
            .setPositiveButton(AppLang.t("پاک شود", "Delete")) { _, _ -> lifecycleScope.launch { repo.clearQuick(); reload() } }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
