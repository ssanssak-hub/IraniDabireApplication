package com.example.persianfontkeyboard

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ReplacementSpan
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import java.util.WeakHashMap

/**
 * افزودنی‌های صفحهٔ «تبدیل متن به دبیره‌های باستانی» ([ScriptConverterActivity]) که بدون دست‌زدن به
 * کد حجیم آن صفحه، از راه چرخهٔ عمر Activity (مثل KeyboardSizeHook) نصب می‌شوند:
 *
 *  ۱) کادر «متن فارسی / لاتین»: وقتی «نمایش با فونت پیش‌فرض اپلیکیشن» روشن است، حرف x با 𝐱 نشان داده می‌شود
 *     (فقط نمایش؛ متن واقعی و تبدیل دبیره همان x می‌ماند).
 *  ۲) دکمهٔ «مخفی‌کردن / نمایش توضیحات دبیره» درست زیر «ثبت این واژه در فرهنگ واژگان».
 *  ۳) گزینه‌های منبع ترجمهٔ زنده (دیکشنری آنلاین / موتور ترجمه / هوش مصنوعی) زیر کادر ترجمه.
 *  ۴) دریافت نتیجهٔ مرحلهٔ دوم ترجمهٔ زنده ([LiveTranslator.Sink]) و نمایش آن در کادرهای فارسی و انگلیسی.
 *
 * هر بخش جدا در try/catch است تا خطای احتمالی هیچ‌وقت صفحهٔ اصلی را از کار نیندازد.
 */
object ConverterHook {

    // همان کلیدهای private در ScriptConverterActivity
    private const val CONVERTER_PREFS = "converter_prefs"
    private const val KEY_INPUT_APP_FONT = "input_use_app_font"
    private const val KEY_NOTE_HIDDEN = "converter_note_hidden"

    private class Attached(
        val prefs: SharedPreferences,
        val listener: SharedPreferences.OnSharedPreferenceChangeListener?
    )

    private val attached = WeakHashMap<Activity, Attached>()

    fun install(app: Application) {
        // گزینه‌های مبدل خط به خط برای دبیره ایرانیِ همهٔ برنامه
        runCatching { com.example.persianfontkeyboard.wordgame.learn.LearnSettings.loadKnown(app) }
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            // onStart بعد از پایان onCreate است؛ پس همهٔ View ها (و کنترل‌های برنامه‌نویسی‌شده) آماده‌اند
            override fun onActivityStarted(activity: Activity) {
                if (activity is ScriptConverterActivity) attach(activity)
            }

            override fun onActivityDestroyed(activity: Activity) {
                if (activity is ScriptConverterActivity) detach(activity)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
    }

    private fun attach(a: ScriptConverterActivity) {
        synchronized(attached) { if (attached.containsKey(a)) return }
        val prefs = a.getSharedPreferences(CONVERTER_PREFS, Context.MODE_PRIVATE)
        var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null
        try {
            val input = a.findViewById<EditText>(R.id.converterInput)
            if (input != null) {
                val bold = BoldXDisplay(input) { input.typeface ?: Typeface.DEFAULT }
                bold.enabled = prefs.getBoolean(KEY_INPUT_APP_FONT, false)
                val l = SharedPreferences.OnSharedPreferenceChangeListener { sp, key ->
                    if (key == KEY_INPUT_APP_FONT) bold.enabled = sp.getBoolean(KEY_INPUT_APP_FONT, false)
                }
                prefs.registerOnSharedPreferenceChangeListener(l)
                listener = l
            }
        } catch (_: Throwable) {
        }
        try { addNoteToggle(a, prefs) } catch (_: Throwable) {}
        try { addLiveSourceOptions(a) } catch (_: Throwable) {}
        try { bindLiveSink(a) } catch (_: Throwable) {}
        synchronized(attached) { attached[a] = Attached(prefs, listener) }
    }

    private fun detach(a: Activity) {
        val at = synchronized(attached) { attached.remove(a) }
        try {
            at?.listener?.let { at.prefs.unregisterOnSharedPreferenceChangeListener(it) }
        } catch (_: Throwable) {
        }
        LiveTranslator.unregisterSink(a)
    }

    // ───────── ۲) مخفی/آشکار کردن توضیحات دبیره ─────────

    private fun addNoteToggle(a: Activity, prefs: SharedPreferences) {
        val note = a.findViewById<View>(R.id.converterNote) ?: return
        val parent = note.parent as? ViewGroup ?: return
        var hidden = prefs.getBoolean(KEY_NOTE_HIDDEN, false)
        val toggle = TextView(a).apply {
            textSize = 12f
            typeface = Typeface.DEFAULT
            setTextColor(ThemeManager.themeColor(a, R.attr.appPrimary))
            val d = resources.displayMetrics.density
            setPadding((4 * d).toInt(), (6 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
            textDirection = AppLang.textDirection
        }
        fun apply() {
            note.visibility = if (hidden) View.GONE else View.VISIBLE
            toggle.text = if (hidden) AppLang.t("▾ نمایش توضیحات دبیره", "▾ Show script notes")
            else AppLang.t("▴ مخفی‌کردن توضیحات دبیره", "▴ Hide script notes")
        }
        toggle.setOnClickListener {
            hidden = !hidden
            prefs.edit().putBoolean(KEY_NOTE_HIDDEN, hidden).apply()
            apply()
        }
        apply()
        // درست پیش از توضیحات؛ یعنی زیر دکمهٔ «ثبت این واژه در فرهنگ واژگان»
        parent.addView(toggle, parent.indexOfChild(note))
    }

    // ───────── ۳) گزینه‌های منبع ترجمهٔ زنده ─────────

    private fun addLiveSourceOptions(a: Activity) {
        val liveNote = a.findViewById<View>(R.id.liveNote) ?: return
        val parent = liveNote.parent as? ViewGroup ?: return
        val d = a.resources.displayMetrics.density
        val color = ThemeManager.themeColor(a, R.attr.appText)
        val opts = LiveTranslator.smartOptions(a)

        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, (6 * d).toInt(), 0, (6 * d).toInt())
        }
        box.addView(TextView(a).apply {
            text = AppLang.t(
                "منبع ترجمه به ترتیب اولویت: ۱) دیکشنری‌های آفلاین (همیشه) ← ۲) دیکشنری آنلاین ← ۳) موتور ترجمه ← ۴) هوش مصنوعی",
                "Translation sources in priority order: 1) offline dictionaries (always) → 2) online dictionary → 3) translation engine → 4) AI"
            )
            textSize = 11.5f
            typeface = Typeface.DEFAULT
            setTextColor(color)
            textDirection = AppLang.textDirection
        })

        fun option(fa: String, en: String, key: String, on: Boolean) {
            box.addView(CheckBox(a).apply {
                text = AppLang.t(fa, en)
                textSize = 12f
                typeface = Typeface.DEFAULT
                setTextColor(color)
                isChecked = on
                setOnCheckedChangeListener { _, checked ->
                    LiveTranslator.setSmartOption(a, key, checked)
                    // دو بار زدن دکمهٔ «ترجمه زنده» (خاموش و روشن) ترجمه را دوباره اجرا می‌کند
                    a.findViewById<View>(R.id.btnLiveTranslate)?.let { it.performClick(); it.performClick() }
                }
            })
        }
        option("دیکشنری آنلاین", "Online dictionary", LiveTranslator.OPT_ONLINE_DICT, opts.onlineDict)
        option("موتور ترجمه (برای متن فارسی/لاتین شما)", "Translation engine (for your Persian/Latin text)", LiveTranslator.OPT_ENGINE, opts.engine)
        option("هوش مصنوعی (نیاز به ورود به حساب)", "AI (requires signing in)", LiveTranslator.OPT_AI, opts.ai)

        parent.addView(box, parent.indexOfChild(liveNote))
    }

    // ───────── ۴) نتیجهٔ مرحلهٔ دوم ترجمهٔ زنده ─────────

    private fun bindLiveSink(a: Activity) {
        val fa = a.findViewById<TextView>(R.id.liveFaText) ?: return
        val en = a.findViewById<TextView>(R.id.liveEnText) ?: return
        val note = a.findViewById<TextView>(R.id.liveNote) ?: return
        val panel = a.findViewById<View>(R.id.liveTranslatePanel) ?: return
        LiveTranslator.registerSink(a) { r ->
            if (panel.visibility == View.VISIBLE && !a.isFinishing && !a.isDestroyed) {
                fa.text = r.persian
                en.text = r.english
                note.text = LiveTranslator.describe(r)
            }
        }
    }
}

/**
 * نمایش حرف x با 𝐱 (U+1D431) در یک EditText، بدون تغییر متن واقعی.
 * با ReplacementSpan روی هر x کشیده می‌شود؛ پس تبدیل دبیره و کپی همان x را می‌بینند.
 * اگر فونت کادر آن نویسه را نداشته باشد، به فونت سیستم و در نهایت به x ضخیم برمی‌گردد.
 */
class BoldXDisplay(
    private val edit: EditText,
    private val face: () -> Typeface
) : TextWatcher {

    private val map: Map<Char, String> = mapOf('x' to "\uD835\uDC31")

    var enabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                refresh(edit.text)
            }
        }

    init {
        edit.addTextChangedListener(this)
    }

    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
    override fun afterTextChanged(s: Editable?) {
        if (enabled && s != null) refresh(s)
    }

    private fun refresh(e: Editable) {
        for (sp in e.getSpans(0, e.length, GlyphSpan::class.java)) e.removeSpan(sp)
        if (!enabled) return
        for (i in 0 until e.length) {
            val g = map[e[i]] ?: continue
            e.setSpan(GlyphSpan(g, face), i, i + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private class GlyphSpan(
        private val shown: String,
        private val face: () -> Typeface
    ) : ReplacementSpan() {

        /** رنگ و اندازهٔ همان کادر؛ فونت و متنِ قابل‌نمایش بر پایهٔ آنچه واقعاً نویسه را دارد. */
        private fun resolve(base: Paint): Pair<Paint, String> {
            val p = Paint(base)
            fun has(tf: Typeface): Boolean {
                p.typeface = tf
                return Build.VERSION.SDK_INT < 23 || p.hasGlyph(shown)
            }
            val app = face()
            if (has(app)) return Pair(p, shown)
            if (has(Typeface.DEFAULT)) return Pair(p, shown)
            p.typeface = Typeface.DEFAULT_BOLD
            return Pair(p, if (p.hasGlyph(shown)) shown else "x")
        }

        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val (p, t) = resolve(paint)
            return Math.round(p.measureText(t))
        }

        override fun draw(
            canvas: Canvas, text: CharSequence?, start: Int, end: Int,
            x: Float, top: Int, y: Int, bottom: Int, paint: Paint
        ) {
            val (p, t) = resolve(paint)
            canvas.drawText(t, x, y.toFloat(), p)
        }
    }
}
