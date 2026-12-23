package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.MetricAffectingSpan
import android.widget.EditText
import android.widget.TextView

/**
 * قلب «سیستم ایموجی»: تشخیص ایموجی در متن و نمایش آن‌ها فقط با «فونت ایموجی».
 *
 * قاعدهٔ اصلی: هر چه ایموجی شناخته شود (حتی اگر فونت پیش‌فرض برنامه یا فونت واردشدهٔ کاربر برای آن
 * گلیف داشته باشد) با فونت ایموجی انتخاب‌شده (پیش‌فرض: فونت ایموجی خود اندروید/گوشی) رسم می‌شود،
 * و برعکس: فونت ایموجی هرگز برای حروف و نوشتهٔ معمولی استفاده نمی‌شود. این کار با یک Span روی
 * بازهٔ هر ایموجی انجام می‌شود، پس فونتِ بقیهٔ متن دست‌نخورده می‌ماند.
 */
object EmojiText {

    /** یک بازه از متن (اندیس‌های UTF-16)؛ [emoji] true یعنی این بازه یک ایموجی کامل است. */
    class Run(val start: Int, val end: Int, val emoji: Boolean)

    /** فونت را فقط روی بازهٔ ایموجی می‌گذارد. */
    class EmojiTypefaceSpan(private val face: Typeface) : MetricAffectingSpan() {
        override fun updateDrawState(ds: TextPaint) = applyFace(ds)
        override fun updateMeasureState(ds: TextPaint) = applyFace(ds)
        private fun applyFace(p: TextPaint) {
            p.typeface = face
        }
    }

    private const val ZWJ = 0x200D
    private const val VS16 = 0xFE0F
    private const val VS15 = 0xFE0E
    private const val KEYCAP = 0x20E3

    // ------------------------------------------------------------------ دسته‌بندی کدپوینت‌ها

    private fun isRegionalIndicator(cp: Int) = cp in 0x1F1E6..0x1F1FF
    private fun isSkinModifier(cp: Int) = cp in 0x1F3FB..0x1F3FF
    private fun isTag(cp: Int) = cp in 0xE0020..0xE007F

    /** ایموجی‌هایی که به‌طور پیش‌فرض شکل ایموجی دارند (بدون نیاز به VS16). */
    private fun isPictographic(cp: Int): Boolean = when (cp) {
        in 0x1F300..0x1F64F, in 0x1F680..0x1F6FF, in 0x1F7E0..0x1F7EB,
        in 0x1F90C..0x1F9FF, in 0x1FA70..0x1FAFF -> true
        0x1F004, 0x1F0CF, 0x1F18E, 0x1F201, 0x1F21A, 0x1F22F -> true
        in 0x1F191..0x1F19A, in 0x1F232..0x1F236, in 0x1F238..0x1F23A, 0x1F250, 0x1F251 -> true
        0x1F170, 0x1F171, 0x1F17E, 0x1F17F, 0x1F202, 0x1F237 -> true
        in 0x231A..0x231B, in 0x23E9..0x23EC, 0x23F0, 0x23F3, in 0x25FD..0x25FE,
        in 0x2614..0x2615, in 0x2648..0x2653, 0x267F, 0x2693, 0x26A1, in 0x26AA..0x26AB,
        in 0x26BD..0x26BE, in 0x26C4..0x26C5, 0x26CE, 0x26D4, 0x26EA, in 0x26F2..0x26F3,
        0x26F5, 0x26FA, 0x26FD, 0x2705, in 0x270A..0x270B, 0x2728, 0x274C, 0x274E,
        in 0x2753..0x2755, 0x2757, in 0x2795..0x2797, 0x27B0, 0x27BF, in 0x2B1B..0x2B1C,
        0x2B50, 0x2B55 -> true
        else -> false
    }

    /** نمادهایی که پیش‌فرض متن‌اند و فقط با VS16 (یا داخل ZWJ) ایموجی می‌شوند. */
    private fun isTextDefaultEmoji(cp: Int): Boolean = when (cp) {
        0xA9, 0xAE, 0x203C, 0x2049, 0x2122, 0x2139, in 0x2194..0x2199, 0x21A9, 0x21AA,
        0x2328, 0x23CF, in 0x23ED..0x23EF, in 0x23F1..0x23F2, in 0x23F8..0x23FA, 0x24C2,
        0x25AA, 0x25AB, 0x25B6, 0x25C0, in 0x25FB..0x25FC, in 0x2600..0x2604, 0x260E,
        0x2611, 0x2618, 0x261D, 0x2620, 0x2622, 0x2623, 0x2626, 0x262A, 0x262E, 0x262F,
        in 0x2638..0x263A, 0x2640, 0x2642, 0x265F, 0x2660, 0x2663, 0x2665, 0x2666, 0x2668,
        0x267B, 0x267E, 0x2692, in 0x2694..0x2697, 0x2699, 0x269B, 0x269C,
        0x26A0, 0x26A7, 0x26B0, 0x26B1, 0x26C8, 0x26CF, 0x26D1, 0x26D3, 0x26E9, 0x26F0,
        0x26F1, 0x26F4, in 0x26F7..0x26F9, 0x2702, 0x2708, 0x2709, 0x270C, 0x270D, 0x270F,
        0x2712, 0x2714, 0x2716, 0x271D, 0x2721, 0x2733, 0x2734, 0x2744, 0x2747, 0x2763,
        0x2764, 0x27A1, 0x2934, 0x2935, in 0x2B05..0x2B07, 0x3030, 0x303D, 0x3297, 0x3299,
        0x1F321, 0x1F324, 0x1F325, 0x1F326, 0x1F327 -> true
        else -> false
    }

    private fun isKeycapBase(cp: Int) = cp == '#'.code || cp == '*'.code || cp in '0'.code..'9'.code

    private fun cpAt(s: CharSequence, i: Int): Int = Character.codePointAt(s, i)

    private fun nextIs(s: CharSequence, i: Int, target: Int): Boolean =
        i < s.length && cpAt(s, i) == target

    // ------------------------------------------------------------------ تقسیم متن

    /** آیا متن اصلاً کاراکتری دارد که ممکن است ایموجی باشد؟ (مسیر سریع برای متن‌های معمولی) */
    fun mayContainEmoji(text: CharSequence): Boolean {
        for (i in text.indices) {
            val c = text[i]
            if (c.code >= 0xA9 && (c.code == 0xA9 || c.code == 0xAE || c.code >= 0x203C)) return true
            if (c == '\u20E3') return true
        }
        return false
    }

    /** متن را به بازه‌های «ایموجی» و «غیرایموجی» می‌شکند. بازه‌های متوالیِ هم‌نوع یکی می‌شوند. */
    fun segments(text: CharSequence): List<Run> {
        val out = ArrayList<Run>()
        if (text.isEmpty()) return out
        var i = 0
        var plainStart = 0
        while (i < text.length) {
            val end = emojiEndAt(text, i)
            if (end > i) {
                if (plainStart < i) out.add(Run(plainStart, i, false))
                out.add(Run(i, end, true))
                i = end
                plainStart = end
            } else {
                i += Character.charCount(cpAt(text, i))
            }
        }
        if (plainStart < text.length) out.add(Run(plainStart, text.length, false))
        return out
    }

    /** اگر در اندیس [start] یک ایموجی کامل شروع می‌شود، اندیسِ پایان آن؛ وگرنه [start]. */
    private fun emojiEndAt(s: CharSequence, start: Int): Int {
        val cp = cpAt(s, start)
        var i = start + Character.charCount(cp)

        // keycap: 1️⃣ #️⃣ *️⃣
        if (isKeycapBase(cp)) {
            var j = i
            if (nextIs(s, j, VS16)) j++
            return if (nextIs(s, j, KEYCAP)) j + 1 else start
        }
        // پرچم: دو نشانگر منطقه‌ای
        if (isRegionalIndicator(cp)) {
            if (i < s.length && isRegionalIndicator(cpAt(s, i))) i += Character.charCount(cpAt(s, i))
            return i
        }

        val pictographic = isPictographic(cp)
        val textDefault = isTextDefaultEmoji(cp)
        if (!pictographic && !textDefault) return start
        // VS15 یعنی «نمایش متنی»؛ ایموجی حسابش نمی‌کنیم
        if (nextIs(s, i, VS15)) return start
        if (!pictographic && !nextIs(s, i, VS16)) return start

        i = consumeTail(s, i)
        // دنبالهٔ ZWJ (مثل 👨‍👩‍👧 یا 🏳️‍🌈)
        while (nextIs(s, i, ZWJ) && i + 1 < s.length) {
            val nextCp = cpAt(s, i + 1)
            if (!(isPictographic(nextCp) || isTextDefaultEmoji(nextCp) || isRegionalIndicator(nextCp))) break
            i += 1 + Character.charCount(nextCp)
            i = consumeTail(s, i)
        }
        return i
    }

    /** VS16، رنگ پوست و برچسب‌های پرچم‌های زیرمجموعه (🏴󠁧󠁢󠁥󠁮󠁧󠁿) را بعد از یک پایه می‌خورد. */
    private fun consumeTail(s: CharSequence, from: Int): Int {
        var i = from
        while (i < s.length) {
            val c = cpAt(s, i)
            if (c == VS16 || isSkinModifier(c) || isTag(c)) i += Character.charCount(c) else break
        }
        return i
    }

    // ------------------------------------------------------------------ نمایش

    /**
     * رونوشتی از متن می‌دهد که بازهٔ هر ایموجی‌اش فونت ایموجی دارد.
     * Spanهای دیگر (رنگ منشن و ...) حفظ می‌شوند. اگر ایموجی نبود، همان متن برمی‌گردد.
     */
    fun render(context: Context, text: CharSequence?, animate: Boolean = true): CharSequence {
        if (text.isNullOrEmpty()) return text ?: ""
        if (!mayContainEmoji(text)) return text
        val runs = segments(text).filter { it.emoji }
        if (runs.isEmpty()) return text
        val sb = SpannableStringBuilder(text)
        addSpans(context, sb, runs, animate)
        return sb
    }

    /**
     * روی هر بازهٔ ایموجی: اگر ایموجی سفارشی (پک متحرک/ثابت) و پکش در گوشی باشد، [AnimEmojiSpan]؛
     * وگرنه ایموجی معمولی (یا ایموجی جایگزین) با فونت ایموجی.
     */
    private fun addSpans(
        context: Context, sp: Spannable, runs: List<Run>, animate: Boolean,
        reuse: MutableMap<String, MutableList<AnimEmojiDrawable>>? = null
    ) {
        val face = EmojiFontManager.typeface(context)
        val scale = AnimEmojiStore.sizePercent(context) / 100f
        val wantAnim = animate && AnimEmojiRender.allowAnimation(context)
        for (r in runs) {
            val gif = if (r.end - r.start > 2) GifInline.decode(sp.subSequence(r.start, r.end)) else null
            val gifSpan = gif?.let { GifInline.spanFor(context, it) }
            if (gifSpan != null) {
                sp.setSpan(gifSpan, r.start, r.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                continue
            }
            val ref = if (r.end - r.start > 2) AnimEmojiToken.decode(sp.subSequence(r.start, r.end)) else null
            if (ref != null) {
                if (AnimEmojiStore.find(context, ref.packId, ref.index) != null) {
                    // در کادر نوشتن، با هر حرفی که تایپ می‌شود Spanها دوباره ساخته می‌شوند؛ Drawableِ در حال پخش
                    // دوباره به کار می‌رود تا انیمیشن از اول شروع نشود و سقف همزمانی بی‌جهت پر نشود.
                    val reused = if (wantAnim) reuse?.get(ref.packId + ":" + ref.index)?.let { if (it.isEmpty()) null else it.removeAt(0) } else null
                    val dr = reused ?: AnimEmojiDrawable(context, ref.packId, ref.index, wantAnim)
                    sp.setSpan(AnimEmojiSpan(dr, scale, ref.sticker), r.start, r.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                    continue
                }
                AnimEmojiRender.fetchMissing(context, ref.packId, ref.sticker)
            }
            sp.setSpan(EmojiTypefaceSpan(face), r.start, r.end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private val sources = java.util.WeakHashMap<TextView, CharSequence>()

    /** مثل [render] ولی مستقیم روی TextView می‌گذارد و ایموجی‌های متحرک را به آن وصل می‌کند. */
    fun setText(tv: TextView, text: CharSequence?) {
        tv.text = render(tv.context, text)
        if (!text.isNullOrEmpty() && mayContainEmoji(text)) {
            synchronized(sources) { sources[tv] = text }
            AnimEmojiRender.bind(tv)
        }
    }

    /** وقتی پکی اضافه/حذف شد یا تنظیمات عوض شد، متن‌های رسم‌شده را دوباره می‌سازد. */
    fun rerenderAll() {
        val copy = synchronized(sources) { sources.entries.map { it.key to it.value } }
        for ((tv, src) in copy) if (tv.isAttachedToWindow) setText(tv, src)
    }

    /** Spanهای ایموجی را (دوباره) روی یک Editable می‌گذارد. */
    fun applySpans(context: Context, ed: Editable) {
        for (old in ed.getSpans(0, ed.length, EmojiTypefaceSpan::class.java)) ed.removeSpan(old)
        for (old in ed.getSpans(0, ed.length, GifSpan::class.java)) ed.removeSpan(old)
        // Drawableهای قبلی را برای استفادهٔ دوباره نگه می‌داریم (کلید = «پک:شماره»)
        val pool = HashMap<String, MutableList<AnimEmojiDrawable>>()
        for (old in ed.getSpans(0, ed.length, AnimEmojiSpan::class.java)) {
            ed.removeSpan(old)
            pool.getOrPut(old.drawable.packId + ":" + old.drawable.index) { ArrayList() }.add(old.drawable)
        }
        fun stopUnused() { for (l in pool.values) for (d in l) d.stop() }
        if (ed.isEmpty() || ed.length > 6000 || !mayContainEmoji(ed)) { stopUnused(); return }
        val runs = segments(ed).filter { it.emoji }
        if (runs.isEmpty()) { stopUnused(); return }
        // قبلاً animate = false بود و ایموجی/استیکر متحرک در کادر نوشتن فقط ثابت دیده می‌شد.
        // اکنون مثل متن‌های دیگر متحرک است (به تنظیمات «متحرک»، صرفه‌جویی باتری و سقف همزمانی احترام می‌گذارد).
        addSpans(context, ed, runs, animate = true, reuse = pool)
        stopUnused() // Drawableهایی که دیگر در متن نیستند (پاک‌شده‌ها) متوقف شوند
    }

    /**
     * کادر نوشتن را «ایموجی‌آگاه» می‌کند: هر ایموجی که تایپ، چسبانده یا از انتخاب‌گر وارد شود،
     * با فونت ایموجی نمایش داده می‌شود. چند بار صدا زدن روی یک کادر بی‌خطر است.
     */
    fun attachLive(edit: EditText) {
        synchronized(attached) {
            if (attached.containsKey(edit)) return
            attached[edit] = true
        }
        edit.addTextChangedListener(object : TextWatcher {
            /** بازه‌هایی (بعد از حذف) که باقی‌ماندهٔ نیمه‌پاک‌شدهٔ یک ایموجی/استیکر سفارشی‌اند و باید کامل پاک شوند. */
            private var heal: List<IntArray> = emptyList()
            private var healing = false

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                // کیبورد گوشی یا هر مسیر دیگری که «یک کاراکتر» پاک می‌کند، فقط یک نویسهٔ نامرئی از توکن را برمی‌دارد؛
                // بدون این اصلاح، استیکر به ایموجی ثابت تبدیل می‌شد و هر بار فقط یک نویسهٔ نامرئی کم می‌شد.
                heal = if (!healing && s != null && after == 0 && count > 0) damagedTokens(s, start, count) else emptyList()
            }

            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit

            override fun afterTextChanged(s: Editable?) {
                if (s == null) return
                if (heal.isNotEmpty()) {
                    val list = heal
                    heal = emptyList()
                    healing = true
                    try {
                        for (r in list.sortedByDescending { it[0] }) {
                            val a = r[0].coerceIn(0, s.length)
                            val b = r[1].coerceIn(a, s.length)
                            if (b > a) s.delete(a, b)
                        }
                    } finally {
                        healing = false
                    }
                }
                applySpans(edit.context, s)
                AnimEmojiRender.bind(edit)
            }
        })
        edit.text?.let { applySpans(edit.context, it); AnimEmojiRender.bind(edit) }
    }

    /**
     * پیش از یک «حذف خالص» بازهٔ start تا start+count صدا زده می‌شود. توکن‌های سفارشی (ایموجی + نویسه‌های نامرئی Tag)
     * که حذف فقط بخشی از آن‌ها را برداشته باشد پیدا می‌کند و بازهٔ باقی‌ماندهٔ آن‌ها را (در مختصات پس از حذف) می‌دهد.
     */
    internal fun damagedTokens(s: CharSequence, start: Int, count: Int): List<IntArray> {
        val end = start + count
        if (start < 0 || end > s.length) return emptyList()
        val from = maxOf(0, start - 400)
        val to = minOf(s.length, end + 400)
        var hasTag = false
        for (i in from until to) if (s[i] == '\uDB40') { hasTag = true; break }   // نیم‌اول جفت جایگزین نویسه‌های Tag
        if (!hasTag) return emptyList()
        val win = s.subSequence(from, to)
        val out = ArrayList<IntArray>()
        for (r in segments(win)) {
            if (!r.emoji) continue
            val rs = r.start + from
            val re = r.end + from
            if (re <= start || rs >= end) continue            // دست‌نخورده
            if (rs >= start && re <= end) continue            // کامل پاک شده
            val whole = win.subSequence(r.start, r.end)
            if (AnimEmojiToken.decode(whole) == null && GifInline.decode(whole) == null) continue
            val overlap = minOf(re, end) - maxOf(rs, start)
            val newStart = if (rs <= start) rs else start
            out.add(intArrayOf(newStart, newStart + (re - rs) - overlap))
        }
        return out
    }

    /** اگر درست پیش از [pos] یک ایموجی/استیکر کامل (با دنبالهٔ نامرئی‌اش) تمام می‌شود، شروع آن؛ وگرنه ‎-1. */
    fun emojiRunStartBefore(text: CharSequence, pos: Int): Int {
        if (pos <= 0 || pos > text.length) return -1
        val from = maxOf(0, pos - 200)
        val win = text.subSequence(from, pos)
        val r = segments(win).lastOrNull { it.emoji && it.end == win.length } ?: return -1
        return r.start + from
    }

    /** بعد از تغییر فونت ایموجی یا فونت متن صدا بزنید تا Spanها با Typeface جدید ساخته شوند. */
    fun refreshLive(edit: EditText) {
        val sel = edit.selectionStart
        edit.text?.let { applySpans(edit.context, it) }
        AnimEmojiRender.bind(edit)
        if (sel in 0..edit.length()) edit.setSelection(sel)
    }

    private val attached = java.util.WeakHashMap<EditText, Boolean>()

    // ------------------------------------------------------------------ ویرایش

    /** ایموجی را در جای مکان‌نما (یا جایگزین بخش انتخاب‌شده) می‌گذارد. false اگر محدودیت طول اجازه نداد. */
    fun insertAtCursor(edit: EditText, emoji: String): Boolean {
        val ed = edit.text ?: return false
        val before = ed.length
        val s = maxOf(0, edit.selectionStart)
        val e = maxOf(s, edit.selectionEnd)
        ed.replace(s, e, emoji)
        val inserted = ed.length - before + (e - s) >= emoji.length
        if (inserted) edit.setSelection(minOf(ed.length, s + emoji.length))
        return inserted
    }

    /** پاک‌کردن پیش از مکان‌نما: اگر یک ایموجی کامل باشد، یکجا؛ وگرنه یک کاراکتر. */
    fun backspace(edit: EditText) {
        val ed = edit.text ?: return
        val selStart = edit.selectionStart
        val selEnd = edit.selectionEnd
        if (selStart < 0) return
        if (selStart != selEnd) {
            ed.delete(minOf(selStart, selEnd), maxOf(selStart, selEnd))
            return
        }
        if (selStart == 0) return
        val run = segments(ed).firstOrNull { it.emoji && it.end == selStart }
        val from = run?.start ?: (selStart - Character.charCount(Character.codePointBefore(ed, selStart)))
        ed.delete(from, selStart)
    }

    // ------------------------------------------------------------------ رنگ پوست

    private val toneBases: Set<Int> = (
        "👋🤚🖐✋🖖👌🤌🤏✌🤞🤟🤘🤙👈👉👆🖕👇☝👍👎✊👊🤛🤜👏🙌👐🤲🤝🙏✍💅🤳💪🦵🦶👂🦻👃" +
            "👶🧒👦👧🧑👱👨👩🧓👴👵🙍🙎🙅🙆💁🙋🧏🙇🤦🤷👮🕵💂🥷👷🤴👸👳👲🧕🤵👰🤰🤱👼🎅🤶🦸🦹🧙🧚🧛🧜🧝" +
            "💆💇🚶🏃💃🕺🧖🧗🏇🏂🏌🏄🚣🏊⛹🏋🚴🚵🤸🤽🤾🤹🧘🛀🛌"
        ).codePoints().toArray().toSet()

    /** آیا این ایموجی رنگ پوست می‌پذیرد؟ */
    fun supportsTone(emoji: String): Boolean =
        emoji.isNotEmpty() && toneBases.contains(emoji.codePointAt(0)) &&
            emoji.codePoints().toArray().none { isSkinModifier(it) }

    /** رنگ پوستِ [tone] (۰ = پیش‌فرض، ۱..۵ = از روشن تا تیره) را روی ایموجی اعمال می‌کند. */
    fun withTone(emoji: String, tone: Int): String {
        if (tone !in 1..5 || !supportsTone(emoji)) return emoji
        val first = emoji.codePointAt(0)
        val firstLen = Character.charCount(first)
        var rest = emoji.substring(firstLen)
        if (rest.startsWith(VS16.toChar())) rest = rest.substring(1)
        return String(Character.toChars(first)) + String(Character.toChars(0x1F3FB + tone - 1)) + rest
    }

    // ------------------------------------------------------------------ پشتیبانی فونت

    /** آیا این فونت (یا فونت‌های جایگزین سیستم) برای ایموجی گلیف دارد؟ برای پنهان‌کردن ایموجی‌های جدیدِ ناپشتیبانی‌شده. */
    fun hasGlyph(face: Typeface, emoji: String): Boolean = try {
        Paint().apply { typeface = face }.hasGlyph(emoji)
    } catch (_: Exception) {
        true
    }
}
