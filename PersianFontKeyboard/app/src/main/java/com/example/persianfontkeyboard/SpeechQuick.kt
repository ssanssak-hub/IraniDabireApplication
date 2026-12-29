package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.example.persianfontkeyboard.dictionary.AudioHelper
import com.example.persianfontkeyboard.dictionary.PhoneticPrep
import com.example.persianfontkeyboard.dictionary.SpeechSettings
import com.example.persianfontkeyboard.dictionary.SttDialog
import com.example.persianfontkeyboard.translate.WordHighlight

/**
 * دسترسی سریع به «موتور گفتار» (تبدیل متن به صدا) و «موتور تبدیل صدا به متن» از هر جا:
 * دکمه‌های بالای صفحهٔ اصلی، صفحهٔ تبدیل دبیره و خود کیبورد اپلیکیشن.
 *
 * ▪ [speak]: متن را با تنظیمات «موتور گفتار» می‌خواند (فارسی/عربی با صدای فارسی، لاتین با زبان خواندن).
 *   اگر متن به خط باستانی باشد، ابتدا آوانویسی لاتین آن ساخته و خوانده می‌شود.
 * ▪ [listen]: پنجرهٔ «بگویید تا بنویسم» را باز می‌کند و نتیجهٔ انتخاب‌شده را به [onText] می‌دهد
 *   (تنظیمات «موتور تبدیل صدا به متن» از جمله «نوشتن واژه با خط خودش» اعمال می‌شود).
 */
object SpeechQuick {

    private const val MAX_CHARS = 3500
    private var helper: AudioHelper? = null

    /** Activity پشت یک Context (حتی اگر در ContextThemeWrapper پیچیده شده باشد). */
    fun activityOf(ctx: Context): Activity? {
        var c: Context? = ctx
        while (c is ContextWrapper) {
            if (c is Activity) return c
            c = c.baseContext
        }
        return null
    }

    // ─────────────────────────── متن به صدا ───────────────────────────

    /** متن انتخاب‌شده؛ اگر چیزی انتخاب نشده بود، همهٔ متن کادر. */
    fun textOf(edit: EditText?): String {
        edit ?: return ""
        val full = edit.text?.toString().orEmpty()
        val a = edit.selectionStart
        val b = edit.selectionEnd
        if (a >= 0 && b >= 0 && a != b) {
            val lo = minOf(a, b).coerceIn(0, full.length)
            val hi = maxOf(a, b).coerceIn(0, full.length)
            if (hi > lo) return full.substring(lo, hi)
        }
        return full
    }

    /** برنامهٔ خواندن متن؛ null یعنی چیز قابل‌خواندنی نیست. */
    /**
     * برای پیام‌های گفتگو: پرانتز و کروشه برداشته می‌شوند ولی متنِ داخلشان خوانده می‌شود
     * (آماده‌سازی واژه‌نامه‌ای، محتوای پرانتز را حذف می‌کند). طول متن تغییر نمی‌کند تا هایلایت درست بماند.
     */
    fun chatSafe(text: String): String = text.replace(Regex("[()\\[\\]\\{\\}<>]"), " ")

    fun planFor(ctx: Context, raw: String): SpeechSettings.Plan? {
        var t = com.example.persianfontkeyboard.assistant.DabirehWrite.forSpeech(ctx, raw).trim().take(MAX_CHARS)
        if (t.isEmpty()) return null

        // متن دبیرهٔ باستانی را موتور گفتار نمی‌خواند؛ آوانویسی لاتین آن خوانده می‌شود
        if (hasAncient(t)) {
            val latin = ancientToLatin(t)
            if (latin.isNotBlank()) t = latin
        }

        var arabic = 0
        var latin = 0
        for (ch in t) {
            when (Character.UnicodeScript.of(ch.code)) {
                Character.UnicodeScript.ARABIC -> arabic++
                Character.UnicodeScript.LATIN -> latin++
                else -> Unit
            }
        }
        if (arabic == 0 && latin == 0) return null
        return if (arabic >= latin) {
            val fa = PhoneticPrep.cleanFarsi(t)
            if (fa.isBlank()) null else SpeechSettings.Plan(fa, "fa", true)
        } else {
            val lang = SpeechSettings.readLang(ctx)
            val text = if (SpeechSettings.smartPrep(ctx)) PhoneticPrep.forTts(t, lang) else t
            if (text.isBlank()) null else SpeechSettings.Plan(text, lang, false)
        }
    }

    private fun hasAncient(t: String): Boolean {
        var i = 0
        while (i < t.length) {
            val cp = t.codePointAt(i)
            when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.ARABIC, Character.UnicodeScript.LATIN,
                Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED -> Unit
                else -> return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    private fun ancientToLatin(t: String): String {
        for (sc in AncientScript.values()) {
            try {
                val r = ScriptReverse.reverse(t, sc)
                if (r.unknown == 0 && r.latin.isNotBlank()) return r.latin
            } catch (_: Throwable) {
            }
        }
        return ""
    }

    // ─────────────────────────── خواندن با هایلایت کلمه ───────────────────────────

    private val main = Handler(Looper.getMainLooper())
    /** شمارندهٔ نشست خواندنِ هایلایت‌دار؛ با هر خواندن/توقف تازه عوض می‌شود تا تماس‌های کهنه بی‌اثر شوند. */
    private var session = 0
    private var sessionEnd: (() -> Unit)? = null

    /** نشست هایلایت جاری را تمام می‌کند و [onEnd]اش را (یک بار) صدا می‌زند. */
    private fun endSession() {
        val e = sessionEnd
        sessionEnd = null
        session++
        e?.invoke()
    }

    /**
     * مثل [speak] ولی کلمهٔ در حال خوانده‌شدن را هم خبر می‌دهد: [onWord] شمارهٔ کلمه (از ۰، جداشده با فاصله) در [raw] را
     * می‌گیرد و [onEnd] وقتی خواندن تمام یا قطع شد صدا زده می‌شود (برای برداشتن هایلایت). همه روی نخ اصلی.
     *
     * موتور گوشی بازهٔ کلمه را می‌دهد (دقیق)؛ موتورهای عصبی از زمان پخش فایل صدا برآورد می‌شوند؛ اگر موتور گوشی
     * هیچ بازه‌ای نداد، پس از کمی انتظار برآوردِ زمانی جایگزین می‌شود.
     */
    fun speakHighlighted(ctx: Context, raw: String, onWord: (Int) -> Unit, onEnd: () -> Unit) {
        val app = ctx.applicationContext
        val plan = planFor(app, raw)
        if (plan == null) {
            Toast.makeText(app, AppLang.t("متنی برای خواندن نیست.", "There's no text to read."), Toast.LENGTH_SHORT).show()
            onEnd()
            return
        }
        endSession()
        val my = session
        sessionEnd = onEnd
        val planWords = WordHighlight.wordRanges(plan.text)
        val rawCount = WordHighlight.wordRanges(raw).size
        var last = -1
        var gotPosition = false
        fun emit(planIdx: Int) {
            if (my != session) return
            val idx = SpeakHighlightMap.mapIndex(planIdx, planWords.size, rawCount)
            if (idx >= 0 && idx != last) { last = idx; onWord(idx) }
        }
        val hook = AudioHelper.SpeakHook(
            onRange = { start, _ -> gotPosition = true; emit(SpeakHighlightMap.wordAtChar(planWords, start)) },
            onTime = { pos, dur -> gotPosition = true; emit(SpeakHighlightMap.wordAtTime(planWords, pos, dur)) }
        )
        val h = helper ?: AudioHelper(app).also { helper = it }
        h.speakPlan(
            plan,
            onError = { msg -> Toast.makeText(app, msg, Toast.LENGTH_LONG).show() },
            slow = false,
            onDone = { if (my == session) endSession() },
            speakHook = hook
        )
        // موتور گوشیِ بدون بازهٔ کلمه: برآورد زمانی (فقط وقتی موتور عصبی نیست و پس از ۹۰۰ میلی‌ثانیه چیزی نرسیده)
        if (!SpeechSettings.isNeural(app)) {
            val t0 = System.currentTimeMillis() + 900L
            val dur = SpeakHighlightMap.estimateMs(plan.text.length, SpeechSettings.rate(app))
            val tick = object : Runnable {
                override fun run() {
                    if (my != session || gotPosition) return
                    emit(SpeakHighlightMap.wordAtTime(planWords, (System.currentTimeMillis() - t0).coerceAtLeast(0L).toInt(), dur.toInt()))
                    main.postDelayed(this, 90L)
                }
            }
            main.postDelayed(tick, 900L)
        }
    }

    /** متن را می‌خواند (آهنگ و سرعت از «موتور گفتار» می‌آید). */
    fun speak(ctx: Context, raw: String) {
        endSession()
        val app = ctx.applicationContext
        val plan = planFor(app, raw)
        if (plan == null) {
            Toast.makeText(
                app,
                AppLang.t("متنی برای خواندن نیست.", "There's no text to read."),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        val h = helper ?: AudioHelper(app).also { helper = it }
        h.speakPlan(plan, onError = { msg -> Toast.makeText(app, msg, Toast.LENGTH_LONG).show() })
    }

    /** خواندن را قطع می‌کند. */
    fun stop() {
        helper?.stop()
        endSession()
    }

    // ─────────────────────────── صدا به متن ───────────────────────────

    /**
     * پنجرهٔ ورودی صوتی را باز می‌کند. [dialog] اگر داده شود (ساخته‌شده هنگام ساخت صفحه) همان به کار می‌رود تا
     * درخواست اجازهٔ میکروفون درست انجام شود؛ وگرنه یکی ساخته می‌شود.
     */
    fun listen(ctx: Context, dialog: SttDialog? = null, ownScript: Boolean? = null, onText: (String) -> Unit) {
        val d = dialog ?: run {
            val act = activityOf(ctx) as? ComponentActivity
            if (act == null) {
                Toast.makeText(
                    ctx.applicationContext,
                    AppLang.t("ورودی صوتی در این صفحه ممکن نیست.", "Voice input isn't possible on this screen."),
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            SttDialog(act)
        }
        d.show(ownScript = ownScript) { pick ->
            if (pick.text.isNotEmpty()) {
                onText(pick.text)
                SpeakingVoice.onDictated(ctx, pick.text)
            }
        }
    }
}
