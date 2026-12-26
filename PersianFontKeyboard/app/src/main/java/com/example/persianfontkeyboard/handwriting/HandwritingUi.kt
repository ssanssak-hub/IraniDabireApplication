package com.example.persianfontkeyboard.handwriting

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.SttQuietPolicy
import com.example.persianfontkeyboard.dictionary.runSafely
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.persianfontkeyboard.dictionary.FontResolver
import com.example.persianfontkeyboard.glyphrender.GlyphRenderEngine
import com.example.persianfontkeyboard.glyphrender.GlyphRenderUi
import com.example.persianfontkeyboard.glyphrender.RenderScript
import kotlinx.coroutines.withTimeoutOrNull
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** اسپن فونت: بخشی از متن را با فونتِ داده‌شده (فونت پیش‌فرض اپلیکیشن) نشان می‌دهد. */
class AppFontSpan(private val tf: Typeface) : android.text.style.MetricAffectingSpan() {
    override fun updateDrawState(tp: android.text.TextPaint) { tp.typeface = tf }
    override fun updateMeasureState(tp: android.text.TextPaint) { tp.typeface = tf }
}

/** ابزارهای نمایشِ مشترک دست‌خط در همهٔ صفحه‌های برنامه + پنجرهٔ تنظیمات. */
object HandwritingUi {

    /**
     * «برچسب: واژه» که برچسب با فونت گوشی و خودِ واژه با فونت پیش‌فرض اپلیکیشن نوشته می‌شود.
     */
    fun labelWithAppFontWord(ctx: Context, prefix: String, word: String): CharSequence {
        val tf = com.example.persianfontkeyboard.AncientGlyphs.baseTypeface(ctx) ?: Typeface.DEFAULT
        val sb = android.text.SpannableStringBuilder(prefix)
        val start = sb.length
        sb.append(word)
        sb.setSpan(AppFontSpan(tf), start, sb.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return sb
    }

    /** واژه‌هایی که در این اجرای برنامه از فضای آنلاین برایشان جستجو شده (تا هر بار شبکه نخواهیم). */
    private val cloudTried = HashSet<String>()

    private fun dp(c: Context, v: Int) = (v * c.resources.displayMetrics.density).toInt()

    private fun bg(c: Context, fill: Int, stroke: Int, radiusDp: Int = 12) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(c, radiusDp).toFloat()
        setStroke(dp(c, 1), stroke)
    }

    /**
     * کارت دست‌خط: عنوان کوچک + کادر شکل برداری. لمس کارت، دست‌خط را مثل نوشتن زنده پخش می‌کند.
     * [caption] زیر کادر (مثلاً توضیح) نمایش داده می‌شود.
     */
    fun card(
        ctx: Context,
        shape: HandwritingShape,
        heightDp: Int = 110,
        title: String = AppLang.t("✍ دست‌خط", "✍ Handwriting"),
        caption: String = ""
    ): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(ctx, ThemeManager.themeColor(ctx, R.attr.appSurface), ThemeManager.themeColor(ctx, R.attr.appSecondaryText))
            setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 8))
        }
        if (title.isNotEmpty()) {
            box.addView(TextView(ctx).apply {
                text = title
                textSize = 11.5f
                setTextColor(ThemeManager.themeColor(ctx, R.attr.appSecondaryText))
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            })
        }
        val hv = HandwritingView(ctx).apply {
            useOriginalColors = HandwritingSettings.originalColors(ctx)
            setShape(shape)
        }
        box.addView(hv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, heightDp)))
        if (caption.isNotEmpty()) {
            box.addView(TextView(ctx).apply {
                text = caption
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(ThemeManager.themeColor(ctx, R.attr.appSecondaryText))
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            })
        }
        box.setOnClickListener { hv.play() }
        hv.setOnClickListener { hv.play() }
        return box
    }

    /**
     * اگر [term] دست‌خط داشته باشد (و کاربر نمایش در [place] را اجازه داده باشد) کارت آن را در [holder] می‌گذارد.
     * اگر دست‌خط محلی نبود و اجازه داده شده باشد، دست‌خط تأییدشدهٔ آنلاین هم جستجو و برای دفعهٔ بعد ذخیره می‌شود.
     * اگر چیزی پیدا نشود holder خالی و نامرئی (GONE) می‌ماند؛ پس فضای اضافه نمی‌گیرد.
     */
    fun fill(
        act: AppCompatActivity,
        holder: ViewGroup,
        term: String,
        place: HandwritingSettings.Place,
        heightDp: Int = 110,
        caption: String = ""
    ) = fillText(act, holder, listOf(term), place, heightDp, caption, false)

    /**
     * مثل [fill] ولی چند متن نامزد می‌گیرد (مثلاً متن تبدیل‌شده و متن اصلی). برای هر نامزد اول کل متن،
     * و اگر [tryWords] درست باشد تک‌تک واژه‌هایش جستجو می‌شود؛ اولین دست‌خطِ پیدا‌شده نمایش داده می‌شود.
     */
    fun fillText(
        act: AppCompatActivity,
        holder: ViewGroup,
        candidates: List<String>,
        place: HandwritingSettings.Place,
        heightDp: Int = 110,
        caption: String = "",
        tryWords: Boolean = true
    ) {
        holder.removeAllViews()
        holder.visibility = View.GONE
        if (!HandwritingSettings.enabled(act, place)) return
        val terms = LinkedHashSet<String>()
        for (c in candidates) {
            val t = c.trim()
            if (t.isEmpty() || t.length > 400) continue
            terms.add(t)
            if (tryWords) for (w in t.split(Regex("\\s+"))) if (w.isNotBlank()) terms.add(w)
        }
        if (terms.isEmpty()) return
        val gen = System.nanoTime()
        holder.tag = gen
        act.lifecycleScope.launch {
            val repo = HandwritingRepository.get(act)
            var h: HandwritingEntity? = null
            for (t in terms) {
                h = runSafely { repo.forTerm(t) }.getOrNull()
                if (h != null) break
            }
            if (h == null && HandwritingSettings.cloudLookup(act)) {
                for (t in terms.take(3)) {
                    val key = WordForms.termKey(t)
                    if (key.isEmpty() || !cloudTried.add(key)) continue
                    val got = withTimeoutOrNull(6_000L) {
                        runSafely { HandwritingRemote.approvedFor(key) }.getOrNull()
                    }
                    if (!got.isNullOrEmpty()) {
                        runSafely { repo.cacheCloud(got) }
                        h = runSafely { repo.forTerm(t) }.getOrNull()
                        if (h != null) break
                    }
                }
            }
            val shape = h?.let { repo.shapeOf(it) }
            // رندر خودکار حروف (پیش‌فرض خاموش): برای همهٔ واژه‌ها، حتی بدون دست‌خط، کنار دست‌خط نشان داده می‌شود
            val auto = buildAuto(act, terms, h?.term, place, heightDp)
            if (shape == null && auto == null) return@launch
            if (act.isFinishing || act.isDestroyed || holder.tag != gen) return@launch
            holder.removeAllViews()
            val hwCard = shape?.let { card(act, it, heightDp, caption = caption) }
            if (hwCard != null && auto != null) {
                val rowBox = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
                rowBox.addView(hwCard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(act, 4) })
                rowBox.addView(auto, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(act, 4) })
                holder.addView(rowBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            } else {
                holder.addView(
                    (hwCard ?: auto)!!,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                )
            }
            holder.visibility = View.VISIBLE
        }
    }

    /** کارت رندر خودکار حروف برای یکی از [terms] (اولویت با [preferred])؛ null اگر خاموش است یا چیزی رندر نشد. */
    private suspend fun buildAuto(
        act: AppCompatActivity, terms: Collection<String>, preferred: String?,
        place: HandwritingSettings.Place, heightDp: Int
    ): View? {
        if (!HandwritingSettings.autoRenderShownFor(act, place)) return null
        val term = preferred ?: terms.firstOrNull { it.length <= 48 } ?: return null
        val info = runSafely { WordForms.resolve(act, term, "", "") }.getOrNull()
        val script = RenderScript.forTerm(term, info?.scriptTitle) ?: return null
        val tf = if (script.isAncient) null
        else info?.word?.let { FontResolver.forWord(act, it, null, script.typeface(act)) }
        val w = withContext(Dispatchers.Default) { GlyphRenderEngine.render(act, term, script, tf) } ?: return null
        return GlyphRenderUi.autoCard(act, w, heightDp)
    }

    /** پنجرهٔ تنظیمات: نمایش در بخش‌ها، رنگ، دریافت از طراحی آزاد، ارسال به دیکشنری. */
    fun showSettingsDialog(act: AppCompatActivity) {
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18), dp(act, 8), dp(act, 18), dp(act, 4))
        }
        fun head(t: String) = col.addView(TextView(act).apply {
            text = t
            textSize = 13f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(act, 12), 0, dp(act, 2))
        })
        fun note(t: String) = col.addView(TextView(act).apply {
            text = t
            textSize = 11.5f
            alpha = 0.75f
            setPadding(0, 0, 0, dp(act, 4))
        })
        fun check(t: String, on: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit): CheckBox {
            val cb = CheckBox(act).apply {
                text = t
                textSize = 13f
                isChecked = on
                isEnabled = enabled
                setOnCheckedChangeListener { _, v -> change(v) }
            }
            col.addView(cb)
            return cb
        }
        check(
            AppLang.t("نوشتن با دست‌خط فعال باشد (خاموش = دکمه‌های ✍ پنهان)", "Handwriting input is on (off hides the ✍ buttons)"),
            HandwritingSettings.handwritingEnabled(act)
        ) { HandwritingSettings.setHandwritingEnabled(act, it) }
        /** دکمه‌ای که با لمس، فهرست تک‌انتخابی نشان می‌دهد و برچسب «پیشوند + گزینهٔ فعلی» دارد. */
        fun choice(title: String, prefix: String, names: List<String>, get: () -> Int, set: (Int) -> Unit): android.widget.Button {
            val b = android.widget.Button(act).apply {
                isAllCaps = false
                textSize = 12.5f
            }
            fun label() = prefix + names[get().coerceIn(0, names.size - 1)]
            b.text = label()
            b.setOnClickListener {
                AlertDialog.Builder(act)
                    .setTitle(title)
                    .setSingleChoiceItems(names.toTypedArray(), get()) { dlg, which ->
                        set(which)
                        b.text = label()
                        dlg.dismiss()
                    }
                    .show()
            }
            col.addView(b)
            return b
        }

        val places = ArrayList<CheckBox>()
        head(AppLang.t("نمایش دست‌خط (اگر واژه دست‌خط داشت)", "Show handwriting (if the word has one)"))
        check(AppLang.t("نمایش دست‌خط در بخش‌های برنامه", "Show handwriting in app sections"), HandwritingSettings.masterEnabled(act)) { v ->
            HandwritingSettings.setMaster(act, v)
            for (p in places) p.isEnabled = v
        }
        for (p in HandwritingSettings.Place.values()) {
            // مقدار ذخیره‌شدهٔ خودِ این بخش (جدا از کلید اصلی) نشان داده می‌شود
            val saved = act.getSharedPreferences("handwriting_prefs", Context.MODE_PRIVATE).getBoolean("place_" + p.key, true)
            val cb = check("${p.title} — ${p.hint}", saved, HandwritingSettings.masterEnabled(act)) { v ->
                HandwritingSettings.setEnabled(act, p, v)
            }
            places.add(cb)
        }
        check(AppLang.t("رنگ اصلی قلم (به‌جای رنگ تم برنامه)", "Main pen color (instead of the app theme color)"), HandwritingSettings.originalColors(act)) {
            HandwritingSettings.setOriginalColors(act, it)
        }
        check(AppLang.t("اگر دست‌خط محلی نبود، از دست‌خط‌های تأییدشدهٔ آنلاین بگیر", "If there's no local handwriting, take it from approved online handwritings"), HandwritingSettings.cloudLookup(act)) {
            HandwritingSettings.setCloudLookup(act, it)
        }

        // ------------------------------------------------------------- پنجرهٔ نوشتن با دست‌خط
        head(AppLang.t("پنجرهٔ «نوشتن با دست‌خط» (✍)", "The “Write by handwriting” window (✍)"))
        val padPlaceBoxes = ArrayList<CheckBox>()
        check(
            AppLang.t(
                "نمایش پنجرهٔ کامل با لمس آیکون ✍",
                "Show the full window when tapping the ✍ icon"
            ),
            HandwritingSettings.padWindowEnabled(act)
        ) { v ->
            HandwritingSettings.setPadWindowEnabled(act, v)
            for (b in padPlaceBoxes) b.isEnabled = v
        }
        note(AppLang.t("نمایش پنجره در هر بخش (فقط وقتی کلید بالا روشن است اثر دارد):", "Show the window in each place (only applies while the switch above is on):"))
        for (pl in HandwritingSettings.padPlaces()) {
            padPlaceBoxes.add(
                check(pl.title, HandwritingSettings.padPlaceEnabled(act, pl.source), HandwritingSettings.padWindowEnabled(act)) { v ->
                    HandwritingSettings.setPadPlaceEnabled(act, pl.source, v)
                }
            )
        }

        head(AppLang.t("وقتی پنجره غیرفعال است", "When the window is disabled"))
        choice(
            AppLang.t("لمس آیکون ✍", "Tapping the ✍ icon"),
            AppLang.t("لمس آیکون: ", "Tapping the icon: "),
            HandwritingSettings.offModeTitles(),
            { HandwritingSettings.padOffMode(act) },
            { HandwritingSettings.setPadOffMode(act, it) }
        )
        note(AppLang.t("«نوار کوچک» فقط بوم نوشتن و نتیجه‌ها را دارد؛ ارسال به فرهنگ و تنظیمات پیشرفته در پنجرهٔ کامل است.", "The “small bar” only has the writing canvas and results; sending to the dictionary and advanced options are in the full window."))
        choice(
            AppLang.t("نتیجه در نوشتن روی صفحه و نوار کوچک", "Result in screen writing and the small bar"),
            AppLang.t("نتیجه: ", "Result: "),
            listOf(
                AppLang.t("فهرست کوچک برای انتخاب", "A small list to choose from"),
                AppLang.t("نوشتن خودکار اگر مطابقت کافی بود، وگرنه فهرست", "Write automatically if the match is high enough, otherwise show the list"),
                AppLang.t("همیشه بهترین نتیجه خودکار نوشته شود (پیش‌فرض)", "Always write the best result automatically (default)")
            ),
            { HandwritingSettings.padQuietMode(act) },
            { HandwritingSettings.setPadQuietMode(act, it) }
        )
        val levels = SttQuietPolicy.AUTO_LEVELS
        choice(
            AppLang.t("کمترین مطابقت برای نوشتن خودکار", "Minimum match for automatic writing"),
            AppLang.t("کمترین مطابقت برای نوشتن خودکار: ", "Minimum match for automatic writing: "),
            levels.map { "$it%" },
            {
                val cur = HandwritingSettings.padQuietMinAuto(act)
                val i = levels.indexOfFirst { it >= cur }
                if (i >= 0) i else levels.lastIndex
            },
            { HandwritingSettings.setPadQuietMinAuto(act, levels[it]) }
        )
        check(
            AppLang.t("پنجره بعد از درج یک واژه خودش بسته شود", "Close the window automatically after a word is inserted"),
            HandwritingSettings.padAutoClose(act)
        ) { HandwritingSettings.setPadAutoClose(act, it) }

        head(AppLang.t("نوشتن روی صفحه (وقتی پنجره خاموش است)", "Screen writing (while the window is off)"))
        note(AppLang.t(
            "با لمس ✍ در کل صفحه (به‌جز کیبورد) بنویسید. لمس کوتاه همان کلیک است، ✋ برای پیمایش و ✕ برای بستن.",
            "Tap ✍, then write anywhere except the keyboard. A short tap still clicks, ✋ lets you scroll and ✕ closes."
        ))
        val idle = HandwritingSettings.SCREEN_IDLE_LEVELS
        val idleTitle = AppLang.t("مکث پیش از نوشتن واژه", "Pause before the word is written")
        choice(
            idleTitle,
            "$idleTitle: ",
            listOf(
                AppLang.t("کوتاه", "Short"), AppLang.t("معمولی", "Normal"),
                AppLang.t("بلند", "Long"), AppLang.t("خیلی بلند", "Very long")
            ),
            { idle.indexOfFirst { it >= HandwritingSettings.screenIdleMs(act) }.let { if (it >= 0) it else idle.lastIndex } },
            { HandwritingSettings.setScreenIdleMs(act, idle[it]) }
        )
        check(
            AppLang.t("فقط با قلم نوری بنویسد (انگشت مثل همیشه)", "Write with the stylus only (fingers work as usual)"),
            HandwritingSettings.screenPenOnly(act)
        ) { HandwritingSettings.setScreenPenOnly(act, it) }
        check(
            AppLang.t("فاصلهٔ خودکار بین واژه‌ها", "Add spaces between words automatically"),
            HandwritingSettings.screenAutoSpace(act)
        ) { HandwritingSettings.setScreenAutoSpace(act, it) }
        check(
            AppLang.t("خط‌خطی رفت‌وبرگشتی، آخرین واژه را پاک کند", "Scribbling back and forth deletes the last word"),
            HandwritingSettings.screenScribble(act)
        ) { HandwritingSettings.setScreenScribble(act, it) }
        check(
            AppLang.t("دکمهٔ شناور ✍", "Floating ✍ button"),
            HandwritingSettings.screenFab(act)
        ) { HandwritingSettings.setScreenFab(act, it) }
        check(
            AppLang.t("یادگیری از انتخاب‌های من", "Learn from my choices"),
            HandwritingSettings.screenLearn(act)
        ) { HandwritingSettings.setScreenLearn(act, it) }
        val colorTitle = AppLang.t("رنگ قلم", "Pen color")
        choice(
            colorTitle, "$colorTitle: ",
            listOf(
                AppLang.t("رنگ برنامه", "App color"), AppLang.t("رنگ متن", "Text color"),
                AppLang.t("آبی", "Blue"), AppLang.t("قرمز", "Red"), AppLang.t("سبز", "Green")
            ),
            { HandwritingSettings.screenPenColor(act) },
            { HandwritingSettings.setScreenPenColor(act, it) }
        )
        val widthTitle = AppLang.t("ضخامت قلم", "Pen width")
        choice(
            widthTitle, "$widthTitle: ",
            listOf(AppLang.t("نازک", "Thin"), AppLang.t("معمولی", "Normal"), AppLang.t("کلفت", "Thick")),
            { HandwritingSettings.screenPenWidth(act) },
            { HandwritingSettings.setScreenPenWidth(act, it) }
        )
        val gapTitle = AppLang.t("نوشتن پشت‌سرهم (فاصلهٔ جداکنندهٔ واژه‌ها)", "Continuous writing (gap that separates words)")
        choice(
            gapTitle, AppLang.t("نوشتن پشت‌سرهم: ", "Continuous writing: "),
            listOf(AppLang.t("خاموش", "Off"), AppLang.t("فاصلهٔ کم", "Small gap"), AppLang.t("معمولی", "Normal"), AppLang.t("فاصلهٔ زیاد", "Large gap")),
            { HandwritingSettings.screenGap(act) },
            { HandwritingSettings.setScreenGap(act, it) }
        )
        check(
            AppLang.t("پیش‌بینی واژهٔ بعد", "Predict the next word"),
            HandwritingSettings.screenPredict(act)
        ) { HandwritingSettings.setScreenPredict(act, it) }
        check(
            AppLang.t("ژست‌ها: دایره دور واژه = انتخاب؛ پایین و چپ = خط بعد", "Gestures: circle a word to select; down then left for a new line"),
            HandwritingSettings.screenGestures(act)
        ) { HandwritingSettings.setScreenGestures(act, it) }
        check(
            AppLang.t("تبدیل هنگام نوشتن (فقط ویرایشگر، کیبورد و تبدیل متن)", "Convert while writing (editor, keyboard and converter only)"),
            HandwritingSettings.screenConvert(act)
        ) { HandwritingSettings.setScreenConvert(act, it) }
        val scripts = com.example.persianfontkeyboard.AncientScript.values()
        val scriptTitle = AppLang.t("دبیرهٔ تبدیل", "Target script")
        choice(
            scriptTitle, "$scriptTitle: ",
            scripts.map { it.title },
            { HandwritingSettings.screenConvertScript(act).ordinal },
            { HandwritingSettings.setScreenConvertScript(act, scripts[it]) }
        )
        check(
            AppLang.t("خواندن واژه پس از نوشتن", "Read the word aloud after writing"),
            HandwritingSettings.screenSpeak(act)
        ) { HandwritingSettings.setScreenSpeak(act, it) }
        fun tool(label: String, onClick: () -> Unit) = col.addView(android.widget.Button(act).apply {
            isAllCaps = false
            textSize = 12.5f
            text = label
            setOnClickListener { onClick() }
        })
        check(
            AppLang.t("حالت چپ‌دست (✕ و دکمه‌ها قرینه)", "Left-handed layout (mirrored ✕ and buttons)"),
            HandwritingSettings.screenLeftHanded(act)
        ) { HandwritingSettings.setScreenLeftHanded(act, it) }
        tool(AppLang.t("انتخاب دکمه‌های نوار", "Choose the bar buttons")) { ScreenInkBar.chooseButtons(act) }
        tool(AppLang.t("راهنمای نوشتن روی صفحه", "Screen-writing guide")) { ScreenInkBar.showGuide(act) }
        tool(AppLang.t("گزارش تمرین", "Practice report")) { ScreenInkTools.showReport(act) }
        tool(AppLang.t("پشتیبان‌گیری از آموخته‌ها", "Back up learned data")) { ScreenInkTools.export(act) }
        tool(AppLang.t("بازیابی آموخته‌ها", "Restore learned data")) { ScreenInkTools.import(act) }
        col.addView(android.widget.Button(act).apply {
            isAllCaps = false
            textSize = 12.5f
            text = AppLang.t("تمرین دست‌خط پهلوی کتابی", "Practice Book Pahlavi handwriting")
            setOnClickListener { PahlaviPractice.show(act) }
        })
        col.addView(android.widget.Button(act).apply {
            isAllCaps = false
            textSize = 12.5f
            text = AppLang.t("پاک کردن آموخته‌ها", "Clear what was learned")
            setOnClickListener {
                val n = ScreenInkMemory.count(act)
                androidx.appcompat.app.AlertDialog.Builder(act)
                    .setMessage(AppLang.t("$n نمونهٔ آموخته‌شده پاک شود؟", "Clear $n learned samples?"))
                    .setPositiveButton(AppLang.t("پاک کن", "Clear")) { _, _ ->
                        ScreenInkMemory.clear(act)
                        ScreenInkData.clear(act)
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
        })

        // ------------------------------------------------------------- تطبیق و پیشنهاد واژه
        head(AppLang.t("تطبیق دست‌خط و پیشنهاد واژه", "Handwriting matching and word suggestions"))
        val onlineBox = ArrayList<CheckBox>()
        check(AppLang.t("پیشنهاد واژه با تطبیق شکل نوشته‌شده با دست‌خط‌های موجود", "Suggest words by matching the written shape with existing handwritings"), HandwritingSettings.padMatch(act)) { v ->
            HandwritingSettings.setPadMatch(act, v)
            for (b in onlineBox) b.isEnabled = v
        }
        onlineBox.add(check(AppLang.t("در تطبیق، دست‌خط‌ها و واژه‌های آنلاین هم دیده شوند", "Include online handwritings and words in matching"), HandwritingSettings.padMatchOnline(act), HandwritingSettings.padMatch(act)) {
            HandwritingSettings.setPadMatchOnline(act, it)
        })

        check(AppLang.t("تطبیق با نگارش همهٔ واژه‌های فرهنگ (هر زبان و دبیره، حتی بدون دست‌خط ذخیره‌شده)", "Match against the written forms of all dictionary words (any language or script, even without a saved handwriting)"), HandwritingSettings.padGlyph(act)) {
            HandwritingSettings.setPadGlyph(act, it)
        }
        val sensNames = arrayOf(
            AppLang.t("سخت‌گیر (پیشنهاد کم و دقیق‌تر)", "Strict (fewer, more precise)"),
            AppLang.t("متعادل", "Balanced"),
            AppLang.t("آسان‌گیر (پیشنهاد بیشتر)", "Loose (more suggestions)")
        )
        val sensBtn = android.widget.Button(act).apply {
            isAllCaps = false
            textSize = 12.5f
        }
        fun sensLabel() = AppLang.t("حساسیت تطبیق: ", "Matching sensitivity: ") + sensNames[HandwritingSettings.padSensitivity(act)]
        sensBtn.text = sensLabel()
        sensBtn.setOnClickListener {
            androidx.appcompat.app.AlertDialog.Builder(act)
                .setTitle(AppLang.t("حساسیت تطبیق", "Matching sensitivity"))
                .setSingleChoiceItems(sensNames, HandwritingSettings.padSensitivity(act)) { dlg, which ->
                    HandwritingSettings.setPadSensitivity(act, which)
                    sensBtn.text = sensLabel()
                    dlg.dismiss()
                }
                .show()
        }
        col.addView(sensBtn)

        // ------------------------------------------------------------- رندر خودکار حروف
        head(AppLang.t("رندر خودکار حروف", "Automatic letter render"))
        note(AppLang.t(
            "شکل برداریِ حرف‌های هر واژه (دبیره‌های باستانی، لاتین، فارسی/عربی) خودکار از فونت ساخته می‌شود و کنار دست‌خط نشان داده می‌شود؛ حتی برای واژه‌های بدون دست‌خط و واژه‌های پیش‌فرض دیکشنری.",
            "The vector shape of each word's letters (ancient scripts, Latin, Persian/Arabic) is built automatically from the font and shown beside the handwriting, even for words without handwriting and the dictionary's default words."
        ))
        val autoBoxes = ArrayList<CheckBox>()
        check(AppLang.t("نمایش رندر خودکار حروف کنار دست‌خط (پیش‌فرض خاموش)", "Show automatic letter render beside the handwriting (off by default)"), HandwritingSettings.autoRenderEnabled(act)) { v ->
            HandwritingSettings.setAutoRenderEnabled(act, v)
            for (b in autoBoxes) b.isEnabled = v
        }
        for (p in HandwritingSettings.Place.values()) {
            autoBoxes.add(check(p.title, HandwritingSettings.autoRenderPlaceSaved(act, p), HandwritingSettings.autoRenderEnabled(act)) { v ->
                HandwritingSettings.setAutoRenderPlace(act, p, v)
            })
        }
        check(AppLang.t("نمایش اولیهٔ حروف جدا از هم (یکی‌درمیان دو رنگ)؛ خاموش = واژهٔ متصل، و با لمس روی واژه جدا می‌شود", "Show letters separated at first (alternating two colors); off = connected word, and tapping the word separates it"), HandwritingSettings.autoRenderLetters(act)) {
            HandwritingSettings.setAutoRenderLetters(act, it)
        }
        check(AppLang.t("در ترجمه AR، عکس کتیبه و جستجو با عکس کتیبه: شکل حروف اسکن‌شده رندر و با رندر خودکار و دست‌خط من مقایسه شود", "In AR translation, inscription photo and inscription-photo search: render the scanned letter shapes and compare them with the automatic render and my handwriting"), HandwritingSettings.scanCompare(act)) {
            HandwritingSettings.setScanCompare(act, it)
        }

        col.addView(Button(act).apply {
            text = AppLang.t("📈 تاریخچهٔ مقایسه و تمرین حروف", "📈 Letter comparison and practice history")
            isAllCaps = false
            setOnClickListener { com.example.persianfontkeyboard.glyphrender.CompareHistoryUi.showAll(act) }
        })

        col.addView(Button(act).apply {
            text = AppLang.t("⚖ مقایسهٔ دو دست‌خط", "⚖ Compare two handwritings")
            isAllCaps = false
            setOnClickListener { com.example.persianfontkeyboard.glyphrender.HandwritingCompareUi.show(act) }
        })
        col.addView(Button(act).apply {
            text = AppLang.t("🧠 مرور فاصله‌دار حروف", "🧠 Spaced letter review")
            isAllCaps = false
            setOnClickListener { com.example.persianfontkeyboard.glyphrender.ReviewUi.start(act) }
        })

        head(AppLang.t("اجازه‌ها", "Permissions"))
        check(AppLang.t("دریافت دست‌خط از طراحی آزاد", "Take handwriting from Free Design"), HandwritingSettings.allowFreeDesign(act)) {
            HandwritingSettings.setAllowFreeDesign(act, it)
        }
        check(AppLang.t("ارسال دست‌خط به دیکشنری (ثبت در دیکشنری و فایربیس)", "Send handwriting to the dictionary (record in the dictionary and Firebase)"), HandwritingSettings.allowSendToDictionary(act)) {
            HandwritingSettings.setAllowSendToDictionary(act, it)
        }

        AlertDialog.Builder(act)
            .setTitle(AppLang.t("تنظیمات واژه با دست‌خط", "Word handwriting settings"))
            .setView(ScrollView(act).apply { addView(col) })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
