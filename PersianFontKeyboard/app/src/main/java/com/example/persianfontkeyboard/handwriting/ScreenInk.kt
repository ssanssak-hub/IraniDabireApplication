package com.example.persianfontkeyboard.handwriting

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AncientGlyphs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.BookPahlavi
import com.example.persianfontkeyboard.CustomKeyboardView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.ScriptConverter
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.DictionaryRepository
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.dictionary.runSafely
import com.example.persianfontkeyboard.stylus.InkPoint
import com.example.persianfontkeyboard.stylus.StylusRecognizer
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.WeakHashMap
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

/**
 * «نوشتن روی صفحه»: همان قلمِ کادر دست‌خط، ولی روی کل صفحهٔ برنامه و بدون هیچ پنجره‌ای.
 *
 * - کشیدن انگشت/قلم = نوشتن؛ پس از مکث کوتاه، طبق تنظیمات کاربر بهترین نتیجه نوشته می‌شود.
 * - لمس کوتاه و نگه‌داشتن (وقتی چیزی در حال نوشته‌شدن نیست) به خودِ صفحه می‌رسد.
 * - روی کیبورد اپلیکیشن کار نمی‌کند؛ کیبورد گوشی هم پنجرهٔ جداست و لمس‌هایش به اینجا نمی‌آید.
 * - نوار کوچک: ✕ بستن، فاصله، پاک‌کردن، نشانه‌ها، برگرداندن، زبان، توقف برای پیمایش، تنظیمات.
 */
object ScreenInk {

    /** نمایی با این برچسب (پنل کیبورد) از نوشتن بیرون است. */
    const val KEYBOARD_TAG = "screen_ink_keyboard"

    private val sessions = WeakHashMap<View, Session>()

    fun isActive(root: View): Boolean = sessions.containsKey(root)

    fun penColor(c: Context): Int = when (HandwritingSettings.screenPenColor(c)) {
        1 -> TextColorManager.getColor(c)
        2 -> 0xFF1E88E5.toInt()
        3 -> 0xFFE53935.toInt()
        4 -> 0xFF43A047.toInt()
        else -> ThemeManager.themeColor(c, R.attr.appAccent)
    }

    fun toggle(act: AppCompatActivity, target: HandwritingPad.Target) {
        val root = rootOf(act, target) ?: return
        val old = sessions[root]
        if (old != null) {
            old.stop()
            if (old.target.source == target.source) return
        }
        start(act, target)
    }

    fun start(act: AppCompatActivity, target: HandwritingPad.Target) {
        if (!HandwritingSettings.handwritingEnabled(act)) return
        val root = rootOf(act, target) ?: return
        sessions[root]?.stop()
        sessions[root] = Session(act, target, root).also { it.start() }
    }

    private fun rootOf(act: AppCompatActivity, target: HandwritingPad.Target): FrameLayout? =
        (target.anchor()?.rootView ?: act.window.decorView) as? FrameLayout

    /** آخرین درجِ قابل برگشت در یک کادر متن. */
    private class Edit(val field: EditText, val before: String, val after: String, val selStart: Int, val selEnd: Int)

    private class Session(
        val act: AppCompatActivity,
        val target: HandwritingPad.Target,
        val root: FrameLayout
    ) {
        private val d = act.resources.displayMetrics.density
        private fun dp(v: Int) = (v * d).toInt()
        private val ui = Handler(Looper.getMainLooper())

        private val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        private val surface = ThemeManager.themeColor(act, R.attr.appSurface)
        private val secondary = ThemeManager.themeColor(act, R.attr.appSecondaryText)
        private val textCol = TextColorManager.getColor(act)
        private val glyphTf: Typeface = AncientGlyphs.baseTypeface(act) ?: Typeface.DEFAULT

        private val ink = InkOverlay(act)
        private val bar = LinearLayout(act)
        private val status = TextView(act)
        private val chips = LinearLayout(act)
        private val chipScroll = HorizontalScrollView(act)
        private lateinit var langKey: TextView
        private lateinit var pauseKey: TextView

        private var lang = HandwritingPad.lastLang(act)
        private var recognizer: StylusRecognizer? = null
        private var ready = false
        private var alive = true
        private var paused = false
        private var userDy = 0f

        /** همهٔ کارهای درج پشت‌سرهم اجرا می‌شوند تا ترتیب واژه‌ها و نشانه‌ها به هم نخورد. */
        private var queue: Job? = null
        private var lastEdit: Edit? = null
        private var lastQuickIds: List<String> = emptyList()
        private var lastStrokes: List<List<InkPoint>> = emptyList()
        private var lastShape: List<FloatArray> = emptyList()
        private var lastLang = ""
        /** واژه‌ای که همین الان از روی آموخته‌ها نوشته شده؛ برگرداندنش یعنی اشتباه بوده. */
        private var fromMemory: String? = null
        /** دو واژهٔ آخرِ نوشته‌شده (پیش از تبدیل)، برای پیش‌بینی. */
        /** واژه‌ای که خودکار نوشته شد و هنوز اصلاح نشده (برای گزارش تمرین). */
        private var autoWord: String? = null
        private var previousWord: String? = null
        private var currentWord: String? = null
        private val nextRow = LinearLayout(act)
        private val nextScroll = HorizontalScrollView(act)
        private val speaker by lazy { AudioHelper(act.applicationContext) }
        private var spoke = false
        private val topRow = LinearLayout(act)
        private val keyRow = LinearLayout(act)
        private val keyScroll = HorizontalScrollView(act)
        private val keyViews = ArrayList<Pair<String, View>>()
        private lateinit var collapseKey: TextView
        /** وضعیت اعمال‌شدهٔ چیدمان نوار؛ با تغییر تنظیمات دوباره اعمال می‌شود. */
        private var barState = ""

        private val recRunnable = Runnable { flush() }
        private val preDraw = ViewTreeObserver.OnPreDrawListener { layoutOverlay(); true }
        private val lifecycle = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) = stop()
            override fun onStop(owner: LifecycleOwner) = ScreenInkData.save(act)
        }
        private val back = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = stop()
        }
        private val detach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) = stop()
        }

        fun start() {
            root.addView(ink, FrameLayout.LayoutParams(-1, -1))
            buildBar()
            root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
                leftMargin = dp(6); rightMargin = dp(6); bottomMargin = dp(4)
            })
            ink.addOnAttachStateChangeListener(detach)
            root.viewTreeObserver.addOnPreDrawListener(preDraw)
            act.lifecycle.addObserver(lifecycle)
            if (root === act.window.decorView) act.onBackPressedDispatcher.addCallback(act, back)
            (act.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .hideSoftInputFromWindow(root.windowToken, 0)
            prepare()
            applyBar()
            if (!HandwritingSettings.screenGuideSeen(act)) {
                HandwritingSettings.setScreenGuideSeen(act)
                ScreenInkBar.showGuide(act)
            }
        }

        /** جمع بودن نوار، دکمه‌های پنهان و حالت چپ‌دست. */
        private fun applyBar() {
            val collapsed = HandwritingSettings.screenCollapsed(act)
            val lefty = HandwritingSettings.screenLeftHanded(act)
            val hidden = HandwritingSettings.screenHiddenKeys(act)
            val state = "$collapsed|$lefty|$hidden"
            if (state == barState) return
            barState = state
            val direction = if (lefty) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
            for (v in listOf<View>(topRow, keyScroll, keyRow, chipScroll, chips, nextScroll, nextRow)) v.layoutDirection = direction
            for ((id, v) in keyViews) v.visibility = if (id in hidden) View.GONE else View.VISIBLE
            keyScroll.visibility = if (collapsed) View.GONE else View.VISIBLE
            // اگر دکمهٔ ✋ در دسترس نیست، نوشتن نباید متوقف بماند
            if (paused && (collapsed || ScreenInkBar.PAUSE in hidden)) {
                paused = false
                pauseKey.background = bg(surface, secondary, 8)
                status.text = AppLang.t("روی صفحه بنویسید ✍", "Write anywhere on the screen ✍")
            }
            collapseKey.text = if (collapsed) "▴" else "▾"
            collapseKey.contentDescription =
                if (collapsed) AppLang.t("باز کردن نوار", "Expand the bar") else AppLang.t("کوچک کردن نوار", "Shrink the bar")
        }

        fun stop() {
            if (!alive) return
            alive = false
            ui.removeCallbacksAndMessages(null)
            ink.removeOnAttachStateChangeListener(detach)
            if (root.viewTreeObserver.isAlive) root.viewTreeObserver.removeOnPreDrawListener(preDraw)
            act.lifecycle.removeObserver(lifecycle)
            back.remove()
            recognizer?.close()
            recognizer = null
            if (spoke) speaker.release()
            ScreenInkData.save(act)
            if (sessions[root] === this) sessions.remove(root)
            root.invalidate()
            // حذف نما ممکن است وسط پخش لمس یا رسم باشد
            root.post {
                root.removeView(ink)
                root.removeView(bar)
            }
        }

        // ------------------------------------------------------------------ زبان و تشخیص

        private val pahlavi get() = lang == HandwritingPad.PAHLAVI_LANG

        private fun langLabel() = when (lang) {
            StylusRecognizer.FA -> AppLang.t("فا", "FA")
            StylusRecognizer.EN -> "EN"
            StylusRecognizer.AR -> "ع"
            HandwritingPad.PAHLAVI_LANG -> AppLang.t("پهلوی", "Pahlavi")
            else -> lang.substringBefore('-').uppercase()
        }

        private fun prepare() {
            ready = false
            recognizer?.close()
            recognizer = null
            langKey.text = "🌐 " + langLabel()
            val hint = AppLang.t("روی صفحه بنویسید ✍", "Write anywhere on the screen ✍")
            if (pahlavi) {
                // پهلوی کتابی مدل متنی ندارد؛ فقط تطبیق شکل با واژه‌های همین خط
                status.text = AppLang.t("پهلوی کتابی: ", "Book Pahlavi: ") + hint
                return
            }
            val r = StylusRecognizer(lang)
            recognizer = r
            status.text = hint
            r.prepare(
                onDownloading = {
                    if (alive && recognizer === r) status.text = AppLang.t("دانلود مدل زبان (فقط بار اول)…", "Downloading the language model (first time only)…")
                },
                onReady = {
                    if (alive && recognizer === r) {
                        ready = true
                        status.text = hint
                    }
                },
                onError = {
                    if (alive && recognizer === r) status.text = AppLang.t(
                        "تشخیص متن آماده نیست؛ فقط تطبیق شکل کار می‌کند.",
                        "Text recognition isn't available; only shape matching works."
                    )
                }
            )
        }

        private suspend fun recognize(strokes: List<List<InkPoint>>): List<String> {
            val r = recognizer
            if (r == null || !ready) return emptyList()
            // ناحیهٔ نوشتن = کادر خودِ دست‌خط (نه کل صفحه) تا دقت تشخیص کم نشود
            val all = strokes.flatten()
            val x0 = all.minOf { it.x }
            val y0 = all.minOf { it.y }
            val moved = strokes.map { s -> s.map { InkPoint(it.x - x0, it.y - y0, it.pressure, it.t) } }
            val w = max((all.maxOf { it.x } - x0).toInt(), dp(120))
            val h = max(((all.maxOf { it.y } - y0) * 1.2f).toInt(), dp(130))
            return withTimeoutOrNull(8_000L) {
                suspendCancellableCoroutine<List<String>> { c ->
                    r.recognize(moved, w, h,
                        onResult = { if (c.isActive) c.resume(it) },
                        onError = { if (c.isActive) c.resume(emptyList()) })
                }
            }.orEmpty()
        }

        private fun enqueue(work: suspend () -> Unit) {
            val prev = queue
            queue = act.lifecycleScope.launch {
                prev?.join()
                if (alive) runSafely { work() }
            }
        }

        /** دست‌خطِ روی صفحه را برمی‌دارد و برای تشخیص در صف می‌گذارد. */
        fun flush() {
            ui.removeCallbacks(recRunnable)
            val strokes = ink.take()
            if (strokes.isEmpty()) return
            val isPahlavi = pahlavi
            val usedLang = lang
            enqueue {
                status.text = "…"
                val texts = recognize(strokes)
                val matches: List<HwSuggestion> =
                    if (HandwritingSettings.padMatch(act) || isPahlavi) {
                        val shape = HandwritingCodec.fromInk(strokes, 3.2f * d, textCol)
                        if (shape == null) emptyList() else HandwritingMatcher.match(
                            act, shape, texts, HandwritingSettings.padMatchOnline(act),
                            scriptFilter = if (isPahlavi) HandwritingPad.PAHLAVI_SCRIPT else ""
                        )
                    } else emptyList()
                if (!alive) return@enqueue
                val scored = matches.map { it.term to it.score }
                val mode = HandwritingSettings.padQuietMode(act)
                val shapeNow = ScreenInkMemory.featureOf(strokes)
                val learned = if (HandwritingSettings.screenLearn(act)) ScreenInkMemory.find(act, usedLang, shapeNow) else null
                val auto = if (learned != null && mode != ScreenInkLogic.MODE_ASK) learned
                else ScreenInkLogic.pick(mode, HandwritingSettings.padQuietMinAuto(act), texts, scored)
                val options = (listOfNotNull(learned) + ScreenInkLogic.candidates(texts, scored)).distinct()
                lastEdit = null
                lastQuickIds = emptyList()
                lastStrokes = strokes
                lastShape = shapeNow
                lastLang = usedLang
                autoWord = null
                fromMemory = if (auto != null && auto == learned) auto else null
                if (auto != null) {
                    ScreenInkData.hit(act, auto)
                    autoWord = auto
                    commit(auto)
                    if (target.once) { stop(); return@enqueue }
                    status.text = AppLang.t("«$auto» نوشته شد", "“$auto” written")
                    // پیشنهادهای دیگر فقط وقتی نشان داده می‌شوند که بشود واژه را جایگزین کرد
                    showChips(if (lastEdit != null) options.filter { it != auto } else emptyList())
                } else {
                    showChips(options)
                    status.text = if (options.isEmpty()) AppLang.t("تشخیص داده نشد؛ دوباره بنویسید.", "Not recognized; write again.")
                    else AppLang.t("یکی را لمس کنید:", "Tap one:")
                }
            }
        }

        // ------------------------------------------------------------------ نوشتن در کادر

        private fun field(): EditText? {
            val all = target.fields()
            return all.firstOrNull { it.hasFocus() } ?: all.firstOrNull { it === lastEdit?.field } ?: all.firstOrNull()
        }

        /** فاصله، با «قانون ه پایانی» پهلوی کتابی اگر روشن باشد. */
        private fun spaceText(): String {
            val e = field() ?: return " "
            val i = e.selectionStart
            return if (BookPahlavi.rulesEnabled(act) && i > 0 && BookPahlavi.needsFinalLetter(e.text[i - 1]))
                BookPahlavi.finalLetter(act) + " " else " "
        }

        /** متن را درج می‌کند و اگر کادری عوض شد، آن را برای برگرداندن برمی‌گرداند. */
        private fun insert(text: String): Edit? {
            val fields = target.fields()
            val before = fields.map { it.text.toString() }
            val sel = fields.map { it.selectionStart to it.selectionEnd }
            target.insert(text)
            val i = fields.indices.firstOrNull { fields[it].text.toString() != before[it] } ?: return null
            return Edit(fields[i], before[i], fields[i].text.toString(), sel[i].first, sel[i].second)
        }

        private fun undo(): Boolean {
            val e = lastEdit ?: return false
            lastEdit = null
            if (e.field.text.toString() != e.after) return false
            fromMemory?.let { ScreenInkMemory.forget(act, lastLang, lastShape, it) }
            fromMemory = null
            autoWord?.let { ScreenInkData.hit(act, it, -1); ScreenInkData.miss(act, it) }
            autoWord = null
            val r = ScreenInkLogic.restore(e.before, e.after)
            e.field.text.replace(r.start, r.end, r.text)
            val n = e.field.length()
            if (e.selStart >= 0) e.field.setSelection(e.selStart.coerceAtMost(n), e.selEnd.coerceIn(0, n))
            return true
        }

        /** تبدیل هنگام نوشتن، فقط جایی که متن دبیره‌ای معنا دارد (نه جستجو و پاسخ بازی). */
        private fun converted(word: String): String {
            val textTarget = target.source == HandwritingQuick.SRC_EDITOR ||
                target.source == HandwritingQuick.SRC_KEYBOARD || target.source == HandwritingQuick.SRC_CONVERTER
            if (!textTarget || !HandwritingSettings.screenConvert(act)) return HandwritingPad.forField(target, word)
            if (!WordForms.hasArabicScript(word) && !WordForms.hasLatin(word)) return HandwritingPad.forField(target, word)
            val result = ScriptConverter.convert(word, HandwritingSettings.screenConvertScript(act))
            return BookPahlavi.forInsert(result.ifBlank { word })
        }

        /** [replacing] = جایگزینیِ واژهٔ همین الان نوشته‌شده. */
        private suspend fun commit(word: String, replacing: Boolean = false) {
            var out = converted(word)
            val f = field()
            val at = if (f == null) 0 else min(f.selectionStart, f.selectionEnd).coerceAtLeast(0)
            val context = f?.text?.substring(0, at).orEmpty()
            if (f != null && HandwritingSettings.screenAutoSpace(act) && ScreenInkLogic.needsSpace(f.text, at)) {
                out = spaceText() + out
            }
            lastEdit = insert(out)
            remember(word, replacing, context)
            speak(word)
            val ids = HandwritingQuick.saveWritten(act, word, lastStrokes, 3.2f * d, textCol, target.source, lastQuickIds)
            if (ids.isNotEmpty()) lastQuickIds = ids
            showNext()
        }

        private fun remember(word: String, replacing: Boolean, context: String) {
            val old = currentWord
            if (replacing) {
                val p = previousWord
                if (p != null && old != null) ScreenInkData.pair(act, p, old, -1)
            } else {
                // پس از نقطه و مانند آن جمله تازه است
                val end = context.trimEnd().lastOrNull()
                previousWord = if (end != null && end in ".!?؟") null
                else currentWord ?: ScreenInkEditing.lastWord(context)
            }
            previousWord?.let { ScreenInkData.pair(act, it, word) }
            currentWord = word
        }

        private suspend fun speak(word: String) {
            if (!HandwritingSettings.screenSpeak(act)) return
            val entry = runSafely { DictionaryRepository.get(act).suggestWords(word, 1) }.getOrNull()?.firstOrNull { it.term == word }
            val plan = when {
                entry != null -> SpeechSettings.plan(act, entry.phonetic, entry.farsi)
                WordForms.hasArabicScript(word) -> SpeechSettings.Plan(word, "fa", true)
                WordForms.hasLatin(word) -> SpeechSettings.Plan(word, "en", false)
                else -> null
            } ?: return
            if (!alive) return
            spoke = true
            speaker.speakPlan(plan, { message -> status.text = message })
        }

        private fun showNext() {
            val word = currentWord
            val list = if (word == null || !HandwritingSettings.screenPredict(act) || target.once || target.fields().isEmpty()) emptyList()
            else ScreenInkEditing.predict(ScreenInkData.nextOf(act, word), word, field()?.text ?: "")
            fillNext(list)
        }

        private fun fillNext(list: List<String>) {
            nextRow.removeAllViews()
            for (w in list) {
                val chip = key(w) {
                    enqueue {
                        showChips(emptyList())
                        lastStrokes = emptyList()
                        lastShape = emptyList()
                        lastQuickIds = emptyList()
                        fromMemory = null
                        autoWord = null
                        commit(w)
                    }
                }
                chip.typeface = if (WordForms.hasLatin(w) || WordForms.hasArabicScript(w)) Typeface.DEFAULT else glyphTf
                chip.setTextColor(accent)
                nextRow.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
            }
            nextScroll.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        }

        /** متن کادر جز از راه نوشتن واژه عوض شد. */
        private fun forgetContext() {
            previousWord = null
            currentWord = null
            autoWord = null
            fillNext(emptyList())
        }

        /** فاصله جمله را قطع نمی‌کند؛ پیشنهادها می‌مانند. */
        private fun fillNextAfterSpace() = showNext()

        /** دایره دور یک واژه در کادر متن: همان واژه انتخاب می‌شود. */
        private fun selectCircled(box: RectF): Boolean {
            val origin = IntArray(2)
            ink.getLocationOnScreen(origin)
            for (f in target.fields()) {
                val at = IntArray(2)
                f.getLocationOnScreen(at)
                val left = (at[0] - origin[0]).toFloat()
                val top = (at[1] - origin[1]).toFloat()
                if (!RectF(left, top, left + f.width, top + f.height).contains(box.centerX(), box.centerY())) continue
                val layout = f.layout ?: continue
                val text = f.text
                var a = f.getOffsetForPosition(box.centerX() - left, box.centerY() - top).coerceIn(0, text.length)
                var b = a
                while (a > 0 && !text[a - 1].isWhitespace()) a--
                while (b < text.length && !text[b].isWhitespace()) b++
                if (a == b || layout.getLineForOffset(a) != layout.getLineForOffset(b)) continue
                // فقط وقتی دایره واقعاً کل واژه را در بر گرفته باشد (تا با حرف‌های گرد اشتباه نشود)
                val shift = left + f.totalPaddingLeft - f.scrollX
                val xa = layout.getPrimaryHorizontal(a) + shift
                val xb = layout.getPrimaryHorizontal(b) + shift
                if (min(xa, xb) < box.left - 8 * d || max(xa, xb) > box.right + 8 * d) continue
                f.requestFocus()
                f.setSelection(a, b)
                forgetContext()
                status.text = AppLang.t("انتخاب شد؛ بنویسید تا جایگزین شود.", "Selected; write to replace it.")
                return true
            }
            return false
        }

        /** ژست ویرایش (فقط وقتی نوشتهٔ نیمه‌کاره‌ای نیست). */
        private fun gesture(xy: FloatArray, box: RectF): Boolean {
            if (!HandwritingSettings.screenGestures(act)) return false
            if (ScreenInkEditing.isReturn(xy, 60f * d)) {
                val f = field() ?: return false
                if (f.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE == 0) return false
                typeMark { "\n" }
                return true
            }
            return ScreenInkEditing.isCircle(xy, 80f * d) && selectCircled(box)
        }

        private fun showChips(list: List<String>) {
            chips.removeAllViews()
            for (t in list) {
                val chip = key(t) {
                    enqueue {
                        fromMemory?.takeIf { it != t }?.let { ScreenInkMemory.forget(act, lastLang, lastShape, it) }
                        fromMemory = null
                        // این انتخاب جای واژهٔ قبلی را می‌گیرد: آمار و جفت‌واژه هم اصلاح می‌شوند
                        val wrong = autoWord
                        autoWord = null
                        if (wrong != null) ScreenInkData.hit(act, wrong, -1)
                        if (wrong != null && wrong != t) ScreenInkData.miss(act, t)
                        val replaced = undo()
                        if (HandwritingSettings.screenLearn(act)) ScreenInkMemory.add(act, lastLang, lastShape, t)
                        commit(t, replaced)
                        if (target.once) stop() else {
                            showChips(emptyList())
                            status.text = AppLang.t("«$t» نوشته شد", "“$t” written")
                        }
                    }
                }
                chip.textSize = 17f
                chip.typeface = if (WordForms.hasLatin(t) || WordForms.hasArabicScript(t)) Typeface.DEFAULT else glyphTf
                chips.addView(chip, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
            }
            chipScroll.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        }

        /** فاصله یا نشانه: اول دست‌خطِ مانده نوشته می‌شود، بعد نشانه. */
        private fun typeMark(mark: () -> String) {
            flush()
            enqueue {
                showChips(emptyList())
                fromMemory = null
                autoWord = null
                val m = mark()
                lastEdit = insert(m)
                if (m.isBlank() && '\n' !in m) fillNextAfterSpace() else forgetContext()
                if (target.once) stop()
            }
        }

        private fun backspace() {
            // اگر چیزی هنوز روی صفحه است، آخرین خط قلم پاک می‌شود
            if (ink.undoStroke()) {
                ui.removeCallbacks(recRunnable)
                if (ink.hasInk) ui.postDelayed(recRunnable, HandwritingSettings.screenIdleMs(act))
                return
            }
            enqueue {
                val e = field() ?: return@enqueue
                showChips(emptyList())
                forgetContext()
                lastEdit = null
                val a = e.selectionStart.coerceAtLeast(0)
                val b = e.selectionEnd.coerceAtLeast(0)
                if (a != b) e.text.delete(min(a, b), max(a, b))
                else if (a > 0) {
                    val book = BookPahlavi.deleteStart(e.text, a)
                    e.text.delete(if (book >= 0) book else Character.offsetByCodePoints(e.text, a, -1), a)
                }
            }
        }

        /** خط‌خطی بیرون از دست‌خطِ در حال نوشتن: آخرین واژه پاک می‌شود. */
        private fun deleteWord() {
            enqueue {
                showChips(emptyList())
                val undone = undo()
                forgetContext()
                if (undone) return@enqueue
                val e = field() ?: return@enqueue
                val end = max(e.selectionStart, e.selectionEnd)
                if (end <= 0) return@enqueue
                e.text.delete(ScreenInkGestures.wordStart(e.text, end), end)
            }
        }

        // ------------------------------------------------------------------ نوار کوچک

        private fun bg(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), stroke)
        }

        private fun key(label: String, onClick: () -> Unit) = TextView(act).apply {
            text = label
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(textCol)
            minWidth = dp(40)
            minHeight = dp(38)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            background = bg(surface, secondary, 8)
            textDirection = View.TEXT_DIRECTION_LTR
            isFocusable = false
            setOnClickListener { onClick() }
        }

        private fun buildBar() {
            bar.orientation = LinearLayout.VERTICAL
            bar.layoutDirection = View.LAYOUT_DIRECTION_LTR
            bar.background = bg(surface, accent, 14)
            bar.elevation = dp(8).toFloat()
            bar.isClickable = true
            bar.setPadding(dp(6), dp(4), dp(6), dp(6))

            val top = topRow.apply { gravity = Gravity.CENTER_VERTICAL }
            val handle = TextView(act).apply {
                text = "⠿"
                textSize = 18f
                setTextColor(secondary)
                setPadding(dp(6), 0, dp(10), 0)
                contentDescription = AppLang.t("جابه‌جایی نوار", "Move the bar")
            }
            var lastY = 0f
            handle.setOnTouchListener { _, e ->
                if (e.actionMasked == MotionEvent.ACTION_MOVE) userDy += e.rawY - lastY
                lastY = e.rawY
                root.invalidate()
                true
            }
            status.textSize = 12f
            status.setTextColor(secondary)
            status.maxLines = 2
            status.textDirection = AppLang.textDirection
            val close = key("✕") { stop() }
            close.contentDescription = AppLang.t("بستن نوشتن روی صفحه", "Close screen writing")
            top.addView(handle)
            top.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
            collapseKey = key("▾") {
                HandwritingSettings.setScreenCollapsed(act, !HandwritingSettings.screenCollapsed(act))
                applyBar()
            }
            collapseKey.minWidth = 0
            collapseKey.minHeight = 0
            collapseKey.setPadding(0, 0, 0, 0)
            top.addView(collapseKey, LinearLayout.LayoutParams(dp(36), dp(32)).apply { marginStart = dp(4); marginEnd = dp(4) })
            top.addView(close, LinearLayout.LayoutParams(dp(36), dp(32)))
            close.minWidth = 0
            close.minHeight = 0
            close.setPadding(0, 0, 0, 0)
            bar.addView(top)

            chipScroll.isHorizontalScrollBarEnabled = false
            chipScroll.addView(chips)
            chipScroll.visibility = View.GONE
            bar.addView(chipScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
            nextScroll.isHorizontalScrollBarEnabled = false
            nextScroll.addView(nextRow)
            nextScroll.visibility = View.GONE
            bar.addView(nextScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })

            fun add(id: String, v: TextView, desc: String? = null) {
                if (desc != null) v.contentDescription = desc
                keyViews.add(id to v)
                keyRow.addView(v, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(4) })
            }
            val hasField = target.fields().isNotEmpty()
            if (hasField) {
                add(ScreenInkBar.SPACE, key("␣") { typeMark { spaceText() } }, AppLang.t("فاصله", "Space"))
                add(ScreenInkBar.DELETE, key("⌫") { backspace() }, AppLang.t("پاک کردن", "Delete"))
                for (m in HandwritingPad.MARKS) add(ScreenInkBar.MARKS, key(m) { typeMark { m } })
                add(ScreenInkBar.NEWLINE, key("⏎") {
                    val f = field()
                    if (f != null && f.inputType and android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) typeMark { "\n" }
                }, AppLang.t("خط بعد", "New line"))
                add(ScreenInkBar.UNDO, key("↶") { enqueue { if (undo()) { showChips(emptyList()); forgetContext() } } }, AppLang.t("برگرداندن آخرین درج", "Undo last insert"))
            }
            langKey = key("🌐") {
                flush()
                val cycle = listOf(StylusRecognizer.FA, StylusRecognizer.EN, StylusRecognizer.AR, HandwritingPad.PAHLAVI_LANG)
                // پس از کارهای در صف عوض شود تا تشخیصِ در حال انجام قطع نشود
                enqueue {
                    lang = cycle[(cycle.indexOf(lang) + 1) % cycle.size]
                    HandwritingPad.saveLang(act, lang)
                    showChips(emptyList())
                    prepare()
                }
            }
            add(ScreenInkBar.LANG, langKey, AppLang.t("زبان دست‌خط", "Handwriting language"))
            fun toggleKey(id: String, label: String, desc: String, get: () -> Boolean, set: (Boolean) -> Unit) {
                lateinit var k: TextView
                fun paint() { k.background = bg(if (get()) accent else surface, secondary, 8) }
                k = key(label) {
                    set(!get())
                    paint()
                    status.text = desc + AppLang.t(if (get()) ": روشن" else ": خاموش", if (get()) ": on" else ": off")
                }
                paint()
                add(id, k, desc)
            }
            if (hasField) toggleKey(
                ScreenInkBar.CONVERT, "⇄", AppLang.t("تبدیل هنگام نوشتن", "Convert while writing"),
                { HandwritingSettings.screenConvert(act) }, { HandwritingSettings.setScreenConvert(act, it) }
            )
            toggleKey(
                ScreenInkBar.SPEAK, "🔊", AppLang.t("خواندن واژه", "Read aloud"),
                { HandwritingSettings.screenSpeak(act) }, { HandwritingSettings.setScreenSpeak(act, it) }
            )
            pauseKey = key("✋") {
                flush()
                paused = !paused
                pauseKey.background = bg(if (paused) accent else surface, secondary, 8)
                status.text = if (paused) AppLang.t("نوشتن متوقف است؛ صفحه عادی کار می‌کند.", "Writing is paused; the screen works normally.")
                else AppLang.t("روی صفحه بنویسید ✍", "Write anywhere on the screen ✍")
            }
            add(ScreenInkBar.PAUSE, pauseKey, AppLang.t("توقف برای پیمایش صفحه", "Pause to scroll the screen"))
            add(ScreenInkBar.SETTINGS, key("⚙") { HandwritingUi.showSettingsDialog(act) }, AppLang.t("تنظیمات دست‌خط", "Handwriting settings"))
            keyScroll.isHorizontalScrollBarEnabled = false
            keyScroll.addView(keyRow)
            bar.addView(keyScroll, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
        }

        // ------------------------------------------------------------------ جای لایه و نوار

        /** محتوای اصلی پنجره (زیر لایهٔ نوشتن). */
        private fun content(): ViewGroup? {
            for (i in 0 until root.childCount) {
                val c = root.getChildAt(i)
                if (c is ViewGroup && c !== bar && c.tag !== BAR_OR_INK) return c
            }
            return null
        }

        private fun keyboards(v: View, out: MutableList<Rect>) {
            if (v.visibility != View.VISIBLE) return
            if (v.tag == KEYBOARD_TAG || v is CustomKeyboardView || v.id == R.id.keyboardPanel) {
                val at = IntArray(2)
                v.getLocationOnScreen(at)
                if (v.width > 0 && v.height > 0) out.add(Rect(at[0], at[1], at[0] + v.width, at[1] + v.height))
                return
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) keyboards(v.getChildAt(i), out)
        }

        private fun keyboardRects(): List<Rect> =
            ArrayList<Rect>().also { out -> content()?.let { keyboards(it, out) } }

        @Suppress("DEPRECATION")
        private fun layoutOverlay() {
            if (!alive) return
            if (!target.alive() || !HandwritingSettings.handwritingEnabled(act)) { stop(); return }
            applyBar()
            // در پنجره‌های کوچک (دیالوگ) لایه اندازهٔ پنجره را تعیین نمی‌کند و خودمان جایش می‌دهیم
            if (ink.width != root.width || ink.height != root.height || ink.left != 0 || ink.top != 0) {
                ink.layout(0, 0, root.width, root.height)
            }
            val at = IntArray(2)
            root.getLocationOnScreen(at)
            var bottom = root.rootWindowInsets?.systemWindowInsetBottom ?: 0
            for (r in keyboardRects()) bottom = max(bottom, at[1] + root.height - r.top)
            val lowest = -bottom.toFloat()
            val highest = min(lowest, -(root.height - bar.height - dp(40)).toFloat())
            userDy = userDy.coerceIn(highest - lowest, 0f)
            val y = lowest + userDy
            if (bar.translationY != y) bar.translationY = y
        }

        // ------------------------------------------------------------------ لایهٔ قلم

        private inner class InkOverlay(context: Context) : View(context) {
            private val strokes = ArrayList<List<InkPoint>>()
            private var current: ArrayList<InkPoint>? = null
            private var down: MotionEvent? = null
            private var drawing = false
            private var forwarding = false
            private var downX = 0f
            private var downY = 0f
            private var penId = 0
            // پیمایش دوانگشتی: یک لمسِ ساختگیِ تک‌انگشتی در میانگاه دو انگشت به صفحه داده می‌شود
            private var scrolling = false
            private var scrollSent = false
            private var scrollTime = 0L
            private var scrollX = 0f
            private var scrollY = 0f
            private var lastX = 0f
            private var lastY = 0f
            private var fading: List<List<InkPoint>> = emptyList()
            private var fader: ValueAnimator? = null
            private val slop = ViewConfiguration.get(context).scaledTouchSlop
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            private val longPress = Runnable {
                val e = down
                if (e != null && !drawing && alive) {
                    forwarding = true
                    current = null
                    forward(e)
                }
            }

            init {
                tag = BAR_OR_INK
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }

            val hasInk: Boolean get() = strokes.isNotEmpty()

            fun take(): List<List<InkPoint>> {
                val out = strokes.toList()
                strokes.clear()
                fade(out)
                invalidate()
                return out
            }

            /** دست‌خطِ برداشته‌شده نرم محو می‌شود. */
            private fun fade(old: List<List<InkPoint>>) {
                if (old.isEmpty()) return
                fader?.cancel()
                fading = old
                fader = ValueAnimator.ofInt(200, 0).apply {
                    duration = 450L
                    addUpdateListener {
                        if (it.animatedFraction >= 1f) fading = emptyList()
                        invalidate()
                    }
                    start()
                }
            }

            private fun sendScroll(action: Int, x: Float, y: Float, time: Long) {
                val ev = MotionEvent.obtain(scrollTime, time, action, x, y, 0)
                forward(ev)
                ev.recycle()
            }

            private fun endScroll(time: Long) {
                if (scrollSent) sendScroll(MotionEvent.ACTION_UP, lastX, lastY, time)
                scrolling = false
                scrollSent = false
            }

            private fun middleX(e: MotionEvent) = (e.getX(0) + e.getX(1)) / 2f
            private fun middleY(e: MotionEvent) = (e.getY(0) + e.getY(1)) / 2f

            /** خط تمام‌شده: خط‌خطی = پاک کردن، وگرنه بخشی از دست‌خط. */
            private fun finishStroke(s: List<InkPoint>) {
                val xy = FloatArray(s.size * 2) { if (it % 2 == 0) s[it / 2].x else s[it / 2].y }
                if (!HandwritingSettings.screenScribble(act) || !ScreenInkGestures.isScribble(xy, 48f * d)) {
                    if (strokes.isEmpty()) {
                        if (gesture(xy, bounds(s))) { invalidate(); return }
                    } else {
                        val gap = floatArrayOf(0f, 48f, 80f, 130f)[HandwritingSettings.screenGap(act)] * d
                        if (gap > 0f && ScreenInkEditing.isSeparate(edges(strokes.flatten()), edges(s), gap, 110f * d)) flush()
                    }
                    strokes.add(s)
                    return
                }
                val box = bounds(s)
                val hit = strokes.filter { RectF.intersects(bounds(it), box) }
                if (hit.isNotEmpty()) strokes.removeAll(hit.toSet())
                else if (strokes.isEmpty()) deleteWord()
                invalidate()
            }

            private fun edges(s: List<InkPoint>): FloatArray =
                floatArrayOf(s.minOf { it.x }, s.minOf { it.y }, s.maxOf { it.x }, s.maxOf { it.y })

            private fun bounds(s: List<InkPoint>): RectF =
                RectF(s.minOf { it.x } - d, s.minOf { it.y } - d, s.maxOf { it.x } + d, s.maxOf { it.y } + d)

            fun undoStroke(): Boolean {
                if (strokes.isEmpty()) return false
                strokes.removeAt(strokes.lastIndex)
                invalidate()
                return true
            }

            override fun onMeasure(w: Int, h: Int) {
                if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY && MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) {
                    super.onMeasure(w, h)
                } else setMeasuredDimension(0, 0)
            }

            private fun forward(e: MotionEvent) {
                val c = content() ?: return
                val copy = MotionEvent.obtain(e)
                copy.offsetLocation((left - c.left).toFloat(), (top - c.top).toFloat())
                c.dispatchTouchEvent(copy)
                copy.recycle()
            }

            private fun point(e: MotionEvent) = InkPoint(e.x, e.y, e.pressure.coerceIn(0f, 1f), e.eventTime)

            /** آیا لمس نزدیک دست‌خط فعلی است (نقطهٔ حرف‌ها)؟ */
            private fun nearInk(x: Float, y: Float): Boolean {
                val all = strokes.flatten()
                if (all.isEmpty()) return false
                val r = RectF(all.minOf { it.x }, all.minOf { it.y }, all.maxOf { it.x }, all.maxOf { it.y })
                r.inset(-64f * d, -64f * d)
                return r.contains(x, y)
            }

            private fun reset() {
                ui.removeCallbacks(longPress)
                down?.recycle()
                down = null
                current = null
                drawing = false
                forwarding = false
                invalidate()
            }

            private fun resumeIdle() {
                ui.removeCallbacks(recRunnable)
                if (hasInk) ui.postDelayed(recRunnable, HandwritingSettings.screenIdleMs(act))
            }

            override fun onTouchEvent(e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        reset()
                        scrolling = false
                        scrollSent = false
                        penId = e.getPointerId(0)
                        if (paused) return false
                        val tool = e.getToolType(0)
                        if (HandwritingSettings.screenPenOnly(act) &&
                            tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER
                        ) return false
                        val x = e.rawX.toInt()
                        val y = e.rawY.toInt()
                        if (keyboardRects().any { it.contains(x, y) }) {
                            flush()
                            return false
                        }
                        ui.removeCallbacks(recRunnable)
                        down = MotionEvent.obtain(e)
                        downX = e.x
                        downY = e.y
                        current = arrayListOf(point(e))
                        if (!hasInk) ui.postDelayed(longPress, ViewConfiguration.getLongPressTimeout() * 3L / 4)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (scrolling) {
                            if (e.pointerCount < 2) return true
                            lastX = middleX(e)
                            lastY = middleY(e)
                            if (!scrollSent && (kotlin.math.abs(lastX - scrollX) > slop || kotlin.math.abs(lastY - scrollY) > slop)) {
                                scrollSent = true
                                sendScroll(MotionEvent.ACTION_DOWN, scrollX, scrollY, scrollTime)
                            }
                            if (scrollSent) sendScroll(MotionEvent.ACTION_MOVE, lastX, lastY, e.eventTime)
                            return true
                        }
                        if (forwarding) { forward(e); return true }
                        val s = current ?: return true
                        val i = e.findPointerIndex(penId)
                        if (i < 0) return true
                        for (h in 0 until e.historySize) {
                            s.add(InkPoint(e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalPressure(i, h).coerceIn(0f, 1f), e.getHistoricalEventTime(h)))
                        }
                        s.add(InkPoint(e.getX(i), e.getY(i), e.getPressure(i).coerceIn(0f, 1f), e.eventTime))
                        if (!drawing && (kotlin.math.abs(e.getX(i) - downX) > slop || kotlin.math.abs(e.getY(i) - downY) > slop)) {
                            drawing = true
                            ui.removeCallbacks(longPress)
                            showChips(emptyList())
                            fillNext(emptyList())
                        }
                        invalidate()
                    }
                    // انگشت دوم: پیمایش. اگر وسط نوشتن باشد کف دست حساب و نادیده گرفته می‌شود
                    MotionEvent.ACTION_POINTER_DOWN -> {
                        val first = down
                        if (forwarding || scrolling || first == null) return true
                        if (drawing && e.eventTime - first.eventTime > 300L) return true
                        reset()
                        scrolling = true
                        scrollSent = false
                        scrollTime = e.eventTime
                        scrollX = middleX(e)
                        scrollY = middleY(e)
                        lastX = scrollX
                        lastY = scrollY
                    }
                    MotionEvent.ACTION_POINTER_UP -> {
                        if (scrolling) {
                            endScroll(e.eventTime)
                            resumeIdle()
                        } else if (!forwarding && e.getPointerId(e.actionIndex) == penId) {
                            current?.let { finishStroke(it) }
                            reset()
                            resumeIdle()
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        if (scrolling) {
                            endScroll(e.eventTime)
                            resumeIdle()
                            return true
                        }
                        if (forwarding) {
                            forward(e)
                            reset()
                            resumeIdle()
                            return true
                        }
                        val s = current
                        val first = down
                        if (s != null && first != null) {
                            if (drawing || nearInk(e.x, e.y)) {
                                s.add(point(e))
                                reset()
                                finishStroke(s)
                                resumeIdle()
                            } else {
                                // لمس کوتاه: کلیک عادی روی صفحه
                                flush()
                                forward(first)
                                forward(e)
                                reset()
                            }
                        } else resumeIdle()
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        if (scrolling) endScroll(e.eventTime)
                        if (forwarding) forward(e)
                        reset()
                        resumeIdle()
                    }
                }
                return true
            }

            private fun draw(c: Canvas, pts: List<InkPoint>) {
                if (pts.isEmpty()) return
                val path = Path()
                path.moveTo(pts[0].x, pts[0].y)
                if (pts.size == 1) path.lineTo(pts[0].x + 0.1f, pts[0].y)
                for (i in 1 until pts.size) path.lineTo(pts[i].x, pts[i].y)
                c.drawPath(path, paint)
            }

            override fun onDraw(c: Canvas) {
                paint.strokeWidth = floatArrayOf(2.5f, 4f, 6.5f)[HandwritingSettings.screenPenWidth(act)] * d
                paint.color = penColor(act)
                val alpha = paint.alpha
                paint.alpha = (fader?.animatedValue as? Int) ?: 0
                for (s in fading) draw(c, s)
                paint.alpha = alpha
                for (s in strokes) draw(c, s)
                if (drawing) current?.let { draw(c, it) }
            }
        }
    }

    private val BAR_OR_INK = Any()
}
