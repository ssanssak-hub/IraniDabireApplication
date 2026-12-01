package com.example.persianfontkeyboard.stylus

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.showStyled

/**
 * نوشتن با دست‌خط در فرهنگ واژگان (و هر جای دیگری که کادر متنی دارد):
 *  • [showPad]: پنجرهٔ بوم کوچک؛ با قلم نوری یا انگشت بنویسید، بعد از مکث کوتاه تشخیص داده می‌شود و
 *    با لمس هر پیشنهاد، همان متن در کادر درج می‌شود. پنجره باز می‌ماند تا چند واژه پشت‌سرهم بنویسید.
 *  • [recognizeStrokes]: تشخیص دست‌خطی که از قبل کشیده شده (مثلاً دست‌خط واژه در «ساخت واژه با دست‌خط»).
 * تشخیص با ML Kit است (فارسی، انگلیسی، عربی)؛ مدل هر زبان بار اول دانلود می‌شود و بعد آفلاین کار می‌کند.
 * دبیره‌های باستانی (اوستایی، پهلوی و …) را تشخیص نمی‌دهد؛ برایشان از کیبورد اپلیکیشن استفاده کنید.
 */
object StylusHandwriting {

    private const val K_LANG = "hw_lang"

    private fun langs(): List<Pair<String, String>> = listOf(
        AppLang.t("فارسی", "Persian") to StylusRecognizer.FA,
        "English" to StylusRecognizer.EN,
        AppLang.t("عربی", "Arabic") to StylusRecognizer.AR
    )

    private fun lastLang(ctx: Context): String =
        StylusPrefs.prefs(ctx).getString(K_LANG, StylusRecognizer.FA) ?: StylusRecognizer.FA

    private fun saveLang(ctx: Context, tag: String) {
        StylusPrefs.prefs(ctx).edit().putString(K_LANG, tag).apply()
    }

    private fun toast(ctx: Context, fa: String, en: String, long: Boolean = false) =
        Toast.makeText(ctx, AppLang.t(fa, en), if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------------ پنجرهٔ نوشتن

    fun showPad(act: AppCompatActivity, onText: (String) -> Unit) {
        val density = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val handler = Handler(Looper.getMainLooper())

        var lang = lastLang(act)
        var recognizer: StylusRecognizer? = null
        var ready = false
        var alive = true
        var seq = 0
        var pad: HwPad? = null

        val accent = ThemeManager.themeColor(act, R.attr.appAccent)
        val onAccent = ThemeManager.themeColor(act, R.attr.appOnAccent)
        val surface = ThemeManager.themeColor(act, R.attr.appSurface)
        val textCol = TextColorManager.getColor(act)

        val status = TextView(act).apply {
            textSize = 12f
            setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            setPadding(0, dp(8), 0, dp(4))
            textDirection = AppLang.textDirection
        }
        val candidates = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }

        fun smallButton(text: String, on: Boolean = false, onClick: () -> Unit) = Button(act).apply {
            this.text = text
            textSize = 12f
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setTextColor(if (on) onAccent else textCol)
            backgroundTintList = ColorStateList.valueOf(if (on) accent else surface)
            setOnClickListener { onClick() }
        }

        fun showCandidates(list: List<String>) {
            candidates.removeAllViews()
            if (list.isEmpty()) {
                status.text = AppLang.t("متنی تشخیص داده نشد؛ خواناتر بنویسید.", "Nothing recognized; try writing more clearly.")
                return
            }
            status.text = AppLang.t("یکی را لمس کنید تا درج شود:", "Tap one to insert it:")
            for (t in list.take(6)) {
                candidates.addView(
                    smallButton(t) {
                        onText(t)
                        pad?.clear()
                        candidates.removeAllViews()
                        status.text = AppLang.t("درج شد. واژهٔ بعدی را بنویسید.", "Inserted. Write the next word.")
                    },
                    LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
                )
            }
        }

        fun recognizeNow() {
            val p = pad ?: return
            val r = recognizer ?: return
            if (!ready || !p.hasInk) return
            status.text = AppLang.t("در حال تشخیص…", "Recognizing…")
            val token = ++seq
            r.recognize(
                p.snapshot(), p.width.coerceAtLeast(1), p.height.coerceAtLeast(1),
                onResult = { list -> if (alive && token == seq) showCandidates(list) },
                onError = {
                    if (alive && token == seq) {
                        status.text = AppLang.t("تشخیص ممکن نشد. ($it)", "Recognition failed. ($it)")
                    }
                }
            )
        }

        val recRunnable = Runnable { recognizeNow() }

        fun prepare() {
            ready = false
            seq++
            recognizer?.close()
            val r = StylusRecognizer(lang)
            recognizer = r
            candidates.removeAllViews()
            status.text = AppLang.t("در حال آماده‌سازی…", "Preparing…")
            r.prepare(
                onDownloading = {
                    if (alive) {
                        status.text = AppLang.t(
                            "دانلود مدل زبان (فقط بار اول، به اینترنت نیاز دارد)…",
                            "Downloading the language model (first time only, needs internet)…"
                        )
                    }
                },
                onReady = {
                    if (alive && recognizer === r) {
                        ready = true
                        status.text = AppLang.t(
                            "بنویسید؛ بعد از کمی مکث تشخیص داده می‌شود.",
                            "Write; it is recognized after a short pause."
                        )
                        if (pad?.hasInk == true) recognizeNow()
                    }
                },
                onError = {
                    if (alive && recognizer === r) {
                        status.text = AppLang.t(
                            "آماده‌سازی نشد. برای بار اول اینترنت لازم است. ($it)",
                            "Couldn't prepare. Internet is needed the first time. ($it)"
                        )
                    }
                }
            )
        }

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(4))
        }

        // زبان
        val langRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val langButtons = ArrayList<Pair<String, Button>>()
        fun styleLangs() {
            for ((tag, b) in langButtons) {
                val on = tag == lang
                b.setTextColor(if (on) onAccent else textCol)
                b.backgroundTintList = ColorStateList.valueOf(if (on) accent else surface)
            }
        }
        for ((title, tag) in langs()) {
            val b = smallButton(title) {
                lang = tag
                saveLang(act, tag)
                styleLangs()
                prepare()
            }
            langButtons += tag to b
            langRow.addView(b, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
        styleLangs()
        box.addView(langRow)

        // بوم
        val hwPad = HwPad(
            act,
            inkColor = textCol,
            lineColor = ThemeManager.themeColor(act, R.attr.appSecondaryText),
            hint = AppLang.t("اینجا بنویسید", "Write here")
        ).apply {
            setBackgroundColor(surface)
            onStrokeStart = { handler.removeCallbacks(recRunnable) }
            onStrokeEnd = { handler.postDelayed(recRunnable, 900L) }
        }
        pad = hwPad
        box.addView(hwPad, LinearLayout.LayoutParams(-1, dp(170)).apply { topMargin = dp(8) })

        // دکمه‌ها
        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun gap() = LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
        actions.addView(smallButton("↶") { hwPad.undo(); candidates.removeAllViews() }, gap())
        actions.addView(smallButton("🗑") { hwPad.clear(); candidates.removeAllViews() }, gap())
        actions.addView(smallButton("␣ " + AppLang.t("فاصله", "Space")) { onText(" ") }, gap())
        actions.addView(smallButton("🔍 " + AppLang.t("تشخیص", "Recognize")) {
            handler.removeCallbacks(recRunnable)
            recognizeNow()
        }, gap())
        box.addView(actions, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(8) })

        box.addView(status)
        box.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(candidates)
        })
        box.addView(TextView(act).apply {
            textSize = 11f
            setTextColor(ThemeManager.themeColor(act, R.attr.appSecondaryText))
            setPadding(0, dp(10), 0, 0)
            textDirection = AppLang.textDirection
            text = AppLang.t(
                "فقط فارسی، انگلیسی و عربی تشخیص داده می‌شود. برای دبیره‌های باستانی از کیبورد اپلیکیشن استفاده کنید.",
                "Only Persian, English and Arabic are recognized. For ancient scripts use the app keyboard."
            )
        })

        val dialog = AlertDialog.Builder(act)
            .setTitle("✍️ " + AppLang.t("نوشتن با دست‌خط", "Write by handwriting"))
            .setView(ScrollView(act).apply { addView(box) })
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .create()
        dialog.setOnDismissListener {
            alive = false
            handler.removeCallbacks(recRunnable)
            recognizer?.close()
            recognizer = null
        }
        dialog.showStyled()
        prepare()
    }

    // ------------------------------------------------------------------ تشخیص دست‌خط آماده

    /**
     * دست‌خطی که از قبل کشیده شده را تشخیص می‌دهد: زبان را می‌پرسد، فهرست پیشنهادها را نشان می‌دهد و
     * با انتخاب یکی، [onText] صدا زده می‌شود. [w]×[h] اندازهٔ ناحیهٔ نوشتن است.
     */
    fun recognizeStrokes(
        act: AppCompatActivity,
        strokes: List<List<InkPoint>>,
        w: Int,
        h: Int,
        onText: (String) -> Unit
    ) {
        if (strokes.isEmpty() || strokes.all { it.isEmpty() }) {
            toast(act, "هنوز دست‌خطی نیست", "There is no handwriting yet")
            return
        }
        val list = langs()
        // متنِ انتخاب‌شده همراه خودِ دست‌خط، در «دست‌خط‌های سریع ذخیره‌شده» هم می‌ماند
        val saving: (String) -> Unit = { text ->
            com.example.persianfontkeyboard.handwriting.HandwritingQuick.saveWrittenAsync(
                act, text, strokes, (kotlin.math.max(w, h) / 120f).coerceAtLeast(2f), android.graphics.Color.BLACK,
                com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_WORD_HW
            )
            onText(text)
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("زبان دست‌خط", "Handwriting language"))
            .setItems(list.map { it.first }.toTypedArray()) { _, i ->
                saveLang(act, list[i].second)
                runOnce(act, list[i].second, strokes, w, h, saving)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runOnce(
        act: AppCompatActivity,
        tag: String,
        strokes: List<List<InkPoint>>,
        w: Int,
        h: Int,
        onText: (String) -> Unit
    ) {
        val rec = StylusRecognizer(tag)
        val progress = AlertDialog.Builder(act)
            .setMessage(AppLang.t("در حال آماده‌سازی…", "Preparing…"))
            .setCancelable(false)
            .create()
        progress.showStyled()

        fun alive() = !act.isFinishing && !act.isDestroyed

        fun fail(msg: String) {
            rec.close()
            if (!alive()) return
            progress.dismiss()
            toast(
                act,
                "تشخیص ممکن نشد. برای بار اول اینترنت لازم است. ($msg)",
                "Recognition failed. Internet is needed the first time. ($msg)",
                true
            )
        }

        rec.prepare(
            onDownloading = {
                if (alive()) {
                    progress.setMessage(
                        AppLang.t(
                            "در حال دانلود مدل زبان (فقط بار اول، چند مگابایت)…",
                            "Downloading the language model (first time only, a few MB)…"
                        )
                    )
                }
            },
            onReady = {
                if (alive()) {
                    progress.setMessage(AppLang.t("در حال تشخیص دست‌خط…", "Recognizing handwriting…"))
                    rec.recognize(
                        strokes, w, h,
                        onResult = { cands ->
                            rec.close()
                            if (alive()) {
                                progress.dismiss()
                                if (cands.isEmpty()) {
                                    toast(act, "متنی تشخیص داده نشد", "No text was recognized")
                                } else {
                                    AlertDialog.Builder(act)
                                        .setTitle(AppLang.t("متن تشخیص‌داده‌شده", "Recognized text"))
                                        .setItems(cands.take(6).toTypedArray()) { _, i -> onText(cands[i]) }
                                        .setNegativeButton(AppLang.t("بستن", "Close"), null)
                                        .showStyled()
                                }
                            }
                        },
                        onError = { fail(it) }
                    )
                } else {
                    rec.close()
                }
            },
            onError = { fail(it) }
        )
    }

    // ------------------------------------------------------------------ بوم کوچک نوشتن

    /** بوم سادهٔ نوشتن (خط‌ها در مختصات خود نما؛ برای تشخیص نقطه‌ها زمان دارند). */
    private class HwPad(
        context: Context,
        private val inkColor: Int,
        private val lineColor: Int,
        private val hint: String
    ) : View(context) {

        private val strokes = ArrayList<ArrayList<InkPoint>>()
        private var current: ArrayList<InkPoint>? = null
        private val d = resources.displayMetrics.density

        var onStrokeStart: (() -> Unit)? = null
        var onStrokeEnd: (() -> Unit)? = null

        val hasInk: Boolean get() = strokes.isNotEmpty()

        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 2.8f * d
            color = inkColor
        }
        private val guide = Paint().apply {
            color = lineColor
            alpha = 90
            strokeWidth = 1.5f * d
        }
        private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = lineColor
            alpha = 140
            textAlign = Paint.Align.CENTER
            textSize = 16f * resources.displayMetrics.scaledDensity
        }

        fun snapshot(): List<List<InkPoint>> = strokes.map { it.toList() }

        fun clear() {
            strokes.clear()
            current = null
            invalidate()
        }

        fun undo() {
            if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex)
            invalidate()
        }

        private fun point(e: MotionEvent, h: Int): InkPoint {
            val hist = h >= 0
            val x = if (hist) e.getHistoricalX(0, h) else e.x
            val y = if (hist) e.getHistoricalY(0, h) else e.y
            val t = if (hist) e.getHistoricalEventTime(h) else e.eventTime
            val p = if (hist) e.getHistoricalPressure(0, h) else e.pressure
            return InkPoint(x, y, p.coerceIn(0f, 1f), t)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val s = ArrayList<InkPoint>()
                    s.add(point(e, -1))
                    current = s
                    onStrokeStart?.invoke()
                }
                MotionEvent.ACTION_MOVE -> {
                    val s = current ?: return true
                    for (h in 0 until e.historySize) s.add(point(e, h))
                    s.add(point(e, -1))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val s = current
                    if (s != null) {
                        if (e.actionMasked == MotionEvent.ACTION_UP) s.add(point(e, -1))
                        strokes.add(s)
                    }
                    current = null
                    onStrokeEnd?.invoke()
                }
            }
            invalidate()
            return true
        }

        private fun pathOf(pts: List<InkPoint>): Path {
            val path = Path()
            if (pts.isEmpty()) return path
            path.moveTo(pts[0].x, pts[0].y)
            if (pts.size == 1) {
                path.lineTo(pts[0].x + 0.1f, pts[0].y)
                return path
            }
            for (i in 1 until pts.size - 1) {
                val mx = (pts[i].x + pts[i + 1].x) / 2f
                val my = (pts[i].y + pts[i + 1].y) / 2f
                path.quadTo(pts[i].x, pts[i].y, mx, my)
            }
            path.lineTo(pts.last().x, pts.last().y)
            return path
        }

        override fun onDraw(c: Canvas) {
            val gy = height * 0.72f
            c.drawLine(12f * d, gy, width - 12f * d, gy, guide)
            if (strokes.isEmpty() && current == null) {
                c.drawText(hint, width / 2f, height / 2f, hintPaint)
            }
            for (s in strokes) c.drawPath(pathOf(s), ink)
            current?.let { c.drawPath(pathOf(it), ink) }
        }
    }
}
