package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog

/**
 * جدول آموزشی دبیره‌ها: برای هر دبیره یک توضیح کوتاه تاریخی و سپس نشانه‌ها
 * همراه با معادل لاتین و فارسی. با لمس هر سطر، آن نشانه کپی می‌شود.
 */
class AlphabetTableActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_SCRIPT_INDEX = "script_index"
        const val EXTRA_START_SEARCH = "start_search"
    }

    private lateinit var content: LinearLayout
    // فونت پایه‌ی همراه برنامه گلیف‌های Unicode دبیره‌های باستانی را دارد؛
    // فونت انتخابی کاربر ممکن است این محدوده‌ها را نداشته باشد.
    private var glyphTypeface: Typeface = Typeface.DEFAULT

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)

    /** رنگ متنی که کاربر با دکمه‌ی «رنگ متن» انتخاب کرده؛ روی همه‌ی متن‌های جدول اعمال می‌شود. */
    private fun userTextColor(): Int = TextColorManager.getColor(this)

    private var shownScript: AncientScript? = null
    private var searchQuery = ""
    private lateinit var searchBox: android.widget.EditText

    override fun onResume() {
        super.onResume()
        // اگر رنگ متن عوض شده باشد، جدول دوباره با رنگ جدید ساخته می‌شود
        if (::content.isInitialized) refreshContent()
    }

    
    private var currentScript: AncientScript = AncientScript.OLD_PERSIAN

    private val glyphMatchLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri == null) return@registerForActivityResult
            Toast.makeText(this, "در حال مقایسه با جدول حروف…", Toast.LENGTH_SHORT).show()
            val tf = glyphTypeface
            val script = currentScript
            val appCtx = applicationContext
            Thread {
                val matches = GlyphPhotoMatcher.matchFromUri(
                    appCtx, uri, tf, script, topK = 6
                )
                runOnUiThread {
                    if (isFinishing) return@runOnUiThread
                    showGlyphMatches(matches)
                }
            }.start()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)

        glyphTypeface = try {
            Typeface.createFromAsset(assets, "fonts/irani_dAbirI.ttf")
        } catch (_: Exception) {
            Typeface.DEFAULT
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }

        // نوار بالا
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        val back = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundResource(android.R.color.transparent)
            contentDescription = "بازگشت"
            setOnClickListener { finish() }
        }
        bar.addView(back, LinearLayout.LayoutParams(dp(34), dp(34)))
        bar.addView(
            TextView(this).apply {
                text = "جدول آموزشی دبیره‌ها"
                tag = MainMenuApply.KEEP_COLOR
                setTextColor(color(R.attr.appToolbarText))
                textSize = 13f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, 0, 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        bar.addView(
            TextView(this).apply {
                text = "عکس→نویسه"
                tag = MainMenuApply.KEEP_COLOR
                setTextColor(color(R.attr.appToolbarText))
                textSize = 11f
                setPadding(dp(8), dp(6), dp(8), dp(6))
                setOnClickListener {
                    AlertDialog.Builder(this@AlphabetTableActivity)
                        .setTitle("تشخیص نویسه از عکس")
                        .setMessage("عکس واضح از یک نویسه بگیرید یا از گالری انتخاب کنید. مقایسه با جدول دبیرهٔ فعلی انجام می‌شود (تشخیص تقریبی است).")
                        .setPositiveButton("انتخاب عکس") { _, _ ->
                            glyphMatchLauncher.launch("image/*")
                        }
                        .setNegativeButton("انصراف", null)
                        .show()
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // انتخاب دبیره
        val scripts = AncientScript.values()
        val spinner = Spinner(this)
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, scripts.map { it.title })
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        spinner.adapter = adapter
        val startIndex = intent.getIntExtra(EXTRA_SCRIPT_INDEX, 0).coerceIn(0, scripts.size - 1)
        spinner.setSelection(startIndex)
        val spinnerParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        spinnerParams.setMargins(dp(10), dp(8), dp(10), dp(4))
        root.addView(spinner, spinnerParams)

        // جست‌وجو در همهٔ دبیره‌ها (حرف لاتین یا فارسی، نام نشانه، یا خودِ نشانه) و واژگان
        searchBox = android.widget.EditText(this).apply {
            hint = "جست‌وجو در همهٔ دبیره‌ها: ش، sh، alef، یا خود نشانه"
            textDirection = View.TEXT_DIRECTION_RTL
            textSize = 13f
            setSingleLine(true)
            setTextColor(userTextColor())
            setHintTextColor(color(R.attr.appSecondaryText))
            setBackgroundColor(color(R.attr.appSurface))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        root.addView(
            searchBox,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { setMargins(dp(10), 0, dp(10), dp(4)) }
        )

        // محتوای اسکرول‌شونده
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(4), dp(10), dp(16))
        }
        val scroll = ScrollView(this)
        scroll.addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        // کادر جست‌وجو هم ظاهر کامل منو را می‌گیرد (فونت، اندازه، رنگ، جعبه)
        MainMenuApply.markFull(searchBox, animate = false)
        MainMenuApply.attach(this, MenuTarget.ALPHABET_TABLE)

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                currentScript = scripts[position]
                showScript(scripts[position])
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        searchBox.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                searchQuery = s?.toString().orEmpty().trim()
                refreshContent()
            }
        })
        showScript(scripts[startIndex])
        if (intent.getBooleanExtra(EXTRA_START_SEARCH, false)) searchBox.requestFocus()
    }

    private fun refreshContent() {
        if (searchQuery.isNotEmpty()) showSearch(searchQuery) else shownScript?.let { showScript(it) }
    }

    private fun tokens(s: String): List<String> =
        s.lowercase().split(Regex("[\\s/،,()·]+")).filter { it.isNotEmpty() && it != "—" }

    /** آیا یک ردیف جدول با عبارت جست‌وجو می‌خواند؟ توکن دقیق، یا (برای عبارت‌های دوحرفی به بالا) شامل‌بودن. */
    private fun entryMatches(e: AlphaEntry, q: String): Boolean {
        val ql = q.lowercase()
        if (e.text == q || (q.length >= 1 && e.text.contains(q))) return true
        if (tokens(e.latin).contains(ql) || tokens(e.persian).contains(ql)) return true
        if (ql.length >= 2) {
            if (e.latin.lowercase().contains(ql) || e.persian.contains(q)) return true
            if (e.note.lowercase().contains(ql)) return true
        }
        return false
    }

    private fun showSearch(q: String) {
        content.removeAllViews()
        var total = 0
        for (script in AncientScript.values()) {
            val hits = ScriptConverter.alphabet(script).filter { it.show == null && entryMatches(it, q) }
            if (hits.isEmpty()) continue
            total += hits.size
            content.addView(
                TextView(this).apply {
                    text = script.title
                    setTextColor(userTextColor())
                    textSize = 12f
                    setTypeface(Typeface.DEFAULT_BOLD)
                    textDirection = View.TEXT_DIRECTION_RTL
                    setPadding(dp(8), dp(12), dp(8), dp(4))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            for (e in hits) {
                content.addView(buildRow(e.display, e.latin, e.persian, e.note, header = false, cp = e.text))
            }
        }

        // واژگان کاربردی که لاتین یا معنی‌شان با عبارت می‌خواند (حداکثر ۳۰ مورد)
        val words = ArrayList<CommonWord>()
        val ql = q.lowercase()
        if (ql.length >= 2) {
            for (script in AncientScript.values()) {
                for (w in CommonWords.forScript(script)) {
                    if (w.latin.lowercase().contains(ql) || w.meaning.contains(q)) words.add(w)
                    if (words.size >= 30) break
                }
                if (words.size >= 30) break
            }
        }
        if (words.isNotEmpty()) {
            total += words.size
            content.addView(
                TextView(this).apply {
                    text = "واژگان کاربردی"
                    setTextColor(userTextColor())
                    textSize = 12f
                    setTypeface(Typeface.DEFAULT_BOLD)
                    textDirection = View.TEXT_DIRECTION_RTL
                    setPadding(dp(8), dp(12), dp(8), dp(4))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            for (w in words) {
                val glyph = w.converted()
                content.addView(buildRow(glyph, w.latin, w.meaning, w.script.title, header = false, cp = glyph))
            }
        }

        if (total == 0) {
            content.addView(
                TextView(this).apply {
                    text = "چیزی پیدا نشد. یک حرف (مثل ش یا sh)، نام نشانه (مثل alef) یا خود نشانه را امتحان کنید."
                    setTextColor(userTextColor())
                    textSize = 12.5f
                    textDirection = View.TEXT_DIRECTION_RTL
                    setPadding(dp(8), dp(16), dp(8), 0)
                }
            )
        }
        applyMenuLookToContent()
    }

    /**
     * جدول با هر تغییر دبیره/جست‌وجو از نو ساخته می‌شود؛ ظاهر «تنظیمات منو اصلی» همان لحظه روی
     * ردیف‌های تازه می‌نشیند (نه با تأخیر، تا ردیف‌ها ابتدا با ظاهر پیش‌فرض نپرند).
     */
    private fun applyMenuLookToContent() {
        if (!::content.isInitialized) return
        MainMenuApply.restyle(content, MenuTarget.ALPHABET_TABLE)
    }

    private fun showScript(script: AncientScript) {
        shownScript = script
        content.removeAllViews()

        // توضیح تاریخی
        content.addView(
            TextView(this).apply {
                text = script.history
                setTextColor(userTextColor())
                textSize = 12f
                setLineSpacing(0f, 1.25f)
                textDirection = View.TEXT_DIRECTION_RTL
                setPadding(dp(8), dp(8), dp(8), dp(10))
                setBackgroundColor(color(R.attr.appSurface))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // سرستون‌ها
        content.addView(buildRow("نشانه", "لاتین", "فارسی (تقریبی)", "توضیح", header = true, cp = null))

        for (entry in ScriptConverter.alphabet(script)) {
            if (entry.section != null) {
                content.addView(
                    TextView(this).apply {
                        text = entry.section
                        setTextColor(userTextColor())
                        textSize = 12f
                        setTypeface(Typeface.DEFAULT_BOLD)
                        textDirection = View.TEXT_DIRECTION_RTL
                        setPadding(dp(8), dp(12), dp(8), dp(4))
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
            }
            content.addView(
                buildRow(
                    entry.display,
                    entry.latin,
                    entry.persian,
                    entry.note,
                    header = false,
                    cp = entry.text
                )
            )
        }

        if (script == AncientScript.OLD_PERSIAN) {
            content.addView(
                TextView(this).apply {
                    text = "قانون واکه‌ها در پارسی باستان: a کوتاه معمولاً در نشانهٔ همخوان نهفته است؛ بنابراین k معمولاً ka خوانده می‌شود و برای ka نشانهٔ جداگانهٔ a نمی‌آید. واکه‌های مستقل a، i و u نشانه‌های جدا دارند. تنها برخی همخوان‌ها نشانه‌های ویژهٔ i یا u دارند (مانند di/du، ji، mi/mu، vi، ku، gu، tu، nu و ru). در بقیهٔ موارد، i یا u پس از همخوان با نشانهٔ واکهٔ جدا نوشته می‌شود. u واکه است و با v همخوان یکی نیست؛ w، e و o در این آوانویسی نشانهٔ مستقل پارسی باستان ندارند. این توضیح قاعده‌ای آموزشی است؛ املای واژه‌های تاریخی باید جداگانه بررسی شود. نکته اگر حرف 𐏃  پیش از حرف 𐎢 بکار برود حرف 𐏃 حذف می‌شود . برای حروف صامت که دارای حرف مصوت ویژه هستند ابتدا حرف را ساده بنویسید سپس مصوت رو بنویسید اگر پس از حرف مصوت بخواهید دوباره همان مصوت را بنویسید باید دوبار آن را بنویسید یا از حالت bar استفاده کنید. برای مثال برای نوشتن نام کوروش دو شکل کلی نوشتار دارد: kuuuruuush /kuūruūsh / kuuuruuuš /kuūruūš. حالت بار با تکرار مصوت های خط میخی پارسی باستان: ā=aa, ī=ii, ū=uu"
                    setTextColor(userTextColor())
                    textSize = 12f
                    setLineSpacing(0f, 1.2f)
                    textDirection = View.TEXT_DIRECTION_RTL
                    setPadding(dp(10), dp(12), dp(10), dp(10))
                    setBackgroundColor(color(R.attr.appSurface))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            )
        }

        if (script == AncientScript.BOOK_PAHLAVI) {
            content.addView(
                TextView(this).apply {
                    text = "راهنمای پهلوی کتابی: نشانه‌ها روی جای حرف‌های عبری (U+05C6 و U+05D0 تا U+05F2) و نشانه‌های ترکیبی عبری ساخته شده‌اند و چون این بلوک ذاتاً راست‌به‌چپ است، متن از راست به چپ نمایش داده می‌شود. نشانهٔ U+05C7 از آنِ خط عبری است و در این جدول نیست. ستون‌های «لاتین» و «فارسی» کاربرد حرف را نشان می‌دهند و ستون «توضیح» نام حرف و اینکه در تبدیل متن به کار می‌رود یا نه. تبدیل متن فقط از حرف‌های «✓ در تبدیل» استفاده می‌کند؛ از نشانه‌های هم‌شکل فقط نخستین به کار می‌رود. حرف‌های ساخته‌شده (حرف + نشانه) و نشانه‌های دستی برای نمایش و تایپ دستی‌اند و در تبدیل خودکار نمی‌آیند. با لمس هر سطر، همان نویسه یا دنبالهٔ نویسه‌ها کپی می‌شود (نشانه‌های دستی بدون دایرهٔ نقطه‌چین کپی می‌شوند). این دبیره دستورمند نیست؛ نشانه‌ها جدا از هم دیده می‌شوند و پیوستگی خودکار ندارند."
                    setTextColor(userTextColor())
                    textSize = 12f
                    setLineSpacing(0f, 1.2f)
                    textDirection = View.TEXT_DIRECTION_RTL
                    setPadding(dp(10), dp(12), dp(10), dp(10))
                    setBackgroundColor(color(R.attr.appSurface))
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    topMargin = dp(10)
                }
            )
        }

        content.addView(
            TextView(this).apply {
                text = "معادل فارسی تقریبی است و برای یادگیری و نمایش ساخته شده؛ آوانویسی دقیق تاریخی نیست. با لمس هر سطر، نشانه کپی می‌شود."
                setTextColor(userTextColor())
                textSize = 10f
                textDirection = View.TEXT_DIRECTION_RTL
                setPadding(dp(8), dp(12), dp(8), 0)
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        applyMenuLookToContent()
    }

    private fun cell(text: String, weight: Float, size: Float, bold: Boolean, useFont: Boolean, attr: Int): TextView =
        TextView(this).apply {
            this.text = text
            // سرستون روی نوار تیره است و رنگ تم را نگه می‌دارد؛ بقیه‌ی سلول‌ها رنگ متن انتخاب‌شده را می‌گیرند
            setTextColor(if (attr == R.attr.appToolbarText) color(attr) else userTextColor())
            // سرستون روی نوار رنگی است؛ رنگ منو رویش نمی‌نشیند (فونت، اندازه و جلوه‌ها می‌نشینند)
            if (attr == R.attr.appToolbarText) tag = MainMenuApply.KEEP_COLOR
            textSize = size
            gravity = Gravity.CENTER
            if (useFont) {
                setTypeface(glyphTypeface)
            } else if (bold) {
                setTypeface(Typeface.DEFAULT_BOLD)
            }
            textDirection = if (useFont) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
            setPadding(dp(4), dp(6), dp(4), dp(6))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
        }

    private fun buildRow(
        glyph: String,
        latin: String,
        persian: String,
        note: String,
        header: Boolean,
        cp: String?
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setBackgroundColor(if (header) color(R.attr.appToolbar) else color(R.attr.appSurface))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(2) }
        }

        val textAttr = if (header) R.attr.appToolbarText else R.attr.appText
        row.addView(cell(glyph, 0.9f, if (header) 11f else 28f, header, !header, textAttr))
        row.addView(cell(latin, 1.1f, if (header) 11f else 14f, header, false, textAttr))
        row.addView(cell(persian, 1.2f, if (header) 11f else 15f, header, false, textAttr))
        row.addView(cell(note, 1.4f, if (header) 11f else 10f, header, false, if (header) textAttr else R.attr.appSecondaryText))

        if (!header && cp != null) {
            row.setOnClickListener {
                val clip = ClipData.newPlainText("dabireh", cp)
                (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
                Toast.makeText(this, "نشانه کپی شد", Toast.LENGTH_SHORT).show()
            }
        }
        return row
    }

    private fun showGlyphMatches(matches: List<GlyphPhotoMatcher.Match>) {
        if (matches.isEmpty()) {
            Toast.makeText(this, "نتیجه‌ای پیدا نشد", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = matches.map { m ->
            val pct = (m.score * 100).toInt()
            "${m.entry.display}  |  ${m.entry.latin} / ${m.entry.persian}  (${pct}٪) — ${m.script.title}"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("نزدیک‌ترین نویسه‌ها")
            .setItems(labels) { _, which ->
                val m = matches[which]
                val clip = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                clip.setPrimaryClip(ClipData.newPlainText("glyph", m.entry.text))
                Toast.makeText(this, "کپی شد: ${m.entry.display}", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("بستن", null)
            .show()
    }

}
