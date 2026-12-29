package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.MessageEffects
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.util.UUID

/**
 * پیام «تالار عمومی آفلاین».
 *
 * @param id       شناسهٔ یکتای پیام (برای حذف نسخه‌های تکراری هنگام عبور از چند گوشی)
 * @param senderId شناسهٔ ۸ نویسه‌ای دستگاه فرستنده
 * @param nick     نام مستعار فرستنده
 * @param ts       زمان ساخت پیام (میلی‌ثانیه، ساعت گوشی فرستنده)
 * @param hop      تعداد گوشی‌هایی که پیام را تا این‌جا جلو برده‌اند (۰ = مستقیم از فرستنده)
 */
data class OfflineMsg(
    val id: String,
    val senderId: String,
    val nick: String,
    val text: String,
    val ts: Long,
    val hop: Int,
    /** پاسخ به پیام: شناسهٔ پیام اصلی و یک نمونهٔ کوتاه از آن (تا بدون داشتن پیام اصلی هم نمایش داده شود). */
    val replyId: String = "",
    val replyNick: String = "",
    val replyText: String = "",
    /** شناسهٔ دستگاه‌هایی که در پیام نام برده شده‌اند (@منشن). */
    val mentions: List<String> = emptyList(),
    /** کارت واژه‌ای از فرهنگ واژگان که همراه پیام فرستاده شده. */
    val word: OfflineWord? = null,
    /** پیوست: عکس، فیلم، فایل، موسیقی، وویس، مکان، مخاطب، مقاله، چک‌لیست یا نظرسنجی. */
    val att: OfflineAttach? = null,
    /** شمارندهٔ ویرایش (۰ = ویرایش‌نشده)؛ فقط فرستندهٔ اصلی می‌تواند پیام را ویرایش کند. */
    val ev: Int = 0,
    /** افکت متحرک تمام‌صفحه (یک ایموجی)؛ خالی = بدون افکت. */
    val fx: String = "",
    /** کلید عمومی و امضای فرستنده (hex)؛ خالی = نسخهٔ قدیمی برنامه. */
    val pk: String = "",
    val sg: String = ""
)

/** کارت یک واژهٔ فرهنگ واژگان داخل پیام. */
data class OfflineWord(
    val id: String,
    val term: String,
    val meaning: String,
    val lang: String,
    val script: String
)

/** انواع پیوست پیام. */
object AttachKind {
    const val IMAGE = "image"
    const val VIDEO = "video"
    const val FILE = "file"
    const val AUDIO = "audio"        // موسیقی
    const val VOICE = "voice"        // وویس
    const val LOCATION = "location"
    const val CONTACT = "contact"
    const val ARTICLE = "article"    // مقاله
    const val CHECKLIST = "checklist"
    const val POLL = "poll"          // نظرسنجی

    val FILE_KINDS: Set<String> = setOf(IMAGE, VIDEO, FILE, AUDIO, VOICE)
    val ALL: Set<String> = FILE_KINDS + setOf(LOCATION, CONTACT, ARTICLE, CHECKLIST, POLL)

    fun hasFile(kind: String): Boolean = kind in FILE_KINDS
}

/**
 * پیوست یک پیام. فایل‌ها (عکس، فیلم، فایل، موسیقی، وویس) جدا از پیام و با بستهٔ جریانی فرستاده می‌شوند؛
 * اینجا فقط مشخصات آن‌ها می‌آید. مکان، مخاطب، مقاله، چک‌لیست و نظرسنجی کامل داخل خود پیام‌اند.
 *
 * @param fid   شناسهٔ فایل (برای نوع‌های فایل‌دار)
 * @param name  نام فایل | عنوان مقاله/چک‌لیست | پرسش نظرسنجی | نام مخاطب | نام مکان
 * @param body  متن مقاله | شمارهٔ مخاطب | توضیح مکان
 * @param items گزینه‌های نظرسنجی یا موردهای چک‌لیست
 * @param flags نظرسنجی: بیت‌ها در [PollFlags]؛ فیلم: بیت‌های ۸ تا ۱۲ = شمارهٔ شکل نمایش ([OfflineTalarShapes])
 *
 * نظرسنجی (برای سازگاری با نسخه‌های قبلی، همان فیلدهای موجود را به کار می‌برد):
 *  • w = بیت‌ماسک گزینه‌های درست (فقط حالت آزمون)  • h = بیشترین تعداد پاسخ در چندگزینه‌ای (۰ = بی‌حد)
 *  • dur = مهلت (زمان پایان، میلی‌ثانیهٔ epoch؛ ۰ = بی‌مهلت)  • body = توضیح پاسخ درست (آزمون)
 * @param thumb پیش‌نمایش بسیار کوچک (base64 از JPEG) برای عکس و فیلم
 */
data class OfflineAttach(
    val kind: String,
    val fid: String = "",
    val name: String = "",
    val mime: String = "",
    val size: Long = 0L,
    val dur: Long = 0L,
    val w: Int = 0,
    val h: Int = 0,
    val thumb: String = "",
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val body: String = "",
    val items: List<String> = emptyList(),
    val flags: Int = 0
) {
    val hasFile: Boolean get() = AttachKind.hasFile(kind) && fid.isNotEmpty()
    val multiChoice: Boolean get() = flags and PollFlags.MULTI != 0
    val anonymous: Boolean get() = flags and PollFlags.ANONYMOUS != 0

    // ---- ویژگی‌های نظرسنجی (فقط برای kind == POLL معنی دارند) ----
    val isQuiz: Boolean get() = kind == AttachKind.POLL && flags and PollFlags.QUIZ != 0
    /** رأی پس از ثبت قطعی است (در آزمون همیشه). */
    val voteLocked: Boolean get() = kind == AttachKind.POLL && flags and PollFlags.LOCKED != 0
    /** تا رأی نداده‌ای (و نظرسنجی بسته نشده) نتیجه نشان داده نمی‌شود. */
    val hideUntilVoted: Boolean get() = kind == AttachKind.POLL && flags and PollFlags.HIDE_RESULTS != 0
    /** ترتیب گزینه‌ها برای هر نفر جداگانه به‌هم می‌ریزد. */
    val shuffled: Boolean get() = kind == AttachKind.POLL && flags and PollFlags.SHUFFLE != 0
    val correctMask: Int get() = if (isQuiz) w else 0
    val maxChoices: Int get() = if (kind == AttachKind.POLL && multiChoice) h else 0
    val deadline: Long get() = if (kind == AttachKind.POLL) dur else 0L
    val explanation: String get() = if (isQuiz) body else ""
}

/** بیت‌های [OfflineAttach.flags] برای نظرسنجی. بیت‌های ۸ تا ۱۲ مال شکل فیلم است و اینجا استفاده نمی‌شود. */
object PollFlags {
    const val MULTI = 1          // چندگزینه‌ای
    const val ANONYMOUS = 2      // ناشناس
    const val QUIZ = 4           // آزمون (گزینهٔ درست دارد)
    const val LOCKED = 8         // رأی قطعی؛ پس‌گرفتن و تغییر ممنوع
    const val HIDE_RESULTS = 16  // نتیجه پس از رأی‌دادن
    const val SHUFFLE = 32       // ترتیب تصادفی برای هر نفر
    const val ALL = 63
}

/**
 * وضعیت مشترک پیام‌هایی مثل نظرسنجی (رأی هر دستگاه) و چک‌لیست (تیک هر مورد).
 * @param kind "p" = رأی نظرسنجی (slot = شناسهٔ رأی‌دهنده، value = شمارهٔ گزینه‌ها با کاما؛ خالی = پس‌گرفتن)
 *             "c" = تیک چک‌لیست (slot = شمارهٔ مورد، value = "1" یا "0")
 *             "x" = بستن نظرسنجی (slot = شناسهٔ بستنده که باید فرستندهٔ پیام باشد، value = "1" بسته | "0" باز)
 */
data class OfflineState(
    val target: String,
    val kind: String,
    val slot: String,
    val value: String,
    val ts: Long,
    val by: String
)

/** واکنش یک دستگاه به یک پیام؛ [emoji] خالی = برداشتن واکنش. */
data class OfflineReaction(
    val targetId: String,
    val senderId: String,
    val emoji: String,
    val ts: Long
)

/** بستهٔ خوانده‌شده از شبکه: یا یک پیام، یا چند واکنش (با تعداد پرش). */
sealed class OfflinePacket {
    data class Message(val msg: OfflineMsg) : OfflinePacket()
    data class Reactions(val items: List<OfflineReaction>, val hop: Int) : OfflinePacket()
    /** سرآیند فایل: بستهٔ جریانی با شناسهٔ [pid] همین فایل را می‌آورد. */
    data class FileHeader(val fid: String, val pid: Long, val size: Long) : OfflinePacket()
    /** درخواست یک فایل از همسایه‌ها. */
    data class FileRequest(val fid: String) : OfflinePacket()
    /** رأی نظرسنجی و تیک چک‌لیست. */
    data class States(val items: List<OfflineState>, val hop: Int) : OfflinePacket()
}

/** نام یک دستگاه که از روی نام اتصال Nearby خوانده می‌شود. */
data class OfflinePeerName(val id: String, val nick: String)

/**
 * منطق خالص (بدون وابستگی به اندروید) پروتکل تالار آفلاین؛ جدا شده تا با آزمون واحد بررسی شود.
 */
object OfflineTalarProtocol {

    /** شناسهٔ سرویس Nearby؛ فقط برنامه‌هایی با همین شناسه یکدیگر را می‌بینند. */
    const val SERVICE_ID = "irani.script.keyboards.offline_talar.v1"

    const val VERSION = 1
    const val MAX_TEXT = 3500
    const val MAX_NICK = 20

    /** بیشترین تعداد انتقال پیام از گوشی‌های میانی. */
    const val MAX_HOPS = 4

    /** بسته‌های بزرگ‌تر از این بی‌درنگ دور ریخته می‌شوند. */
    const val MAX_PAYLOAD_BYTES = 30 * 1024
    private const val SIGNATURE_ROOM = 600

    /** پیام با زمان بیش از این‌قدر در آینده، به «اکنون» تصحیح می‌شود. */
    const val CLOCK_SKEW_MS = 10 * 60 * 1000L

    /** پیام‌های قدیمی‌تر از این پذیرفته و پخش نمی‌شوند. */
    const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L

    /** هنگام اتصال یک دستگاه تازه، این تعداد پیام اخیر (تا ۲۴ ساعت) برایش فرستاده می‌شود. */
    const val SYNC_COUNT = 30
    const val SYNC_MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /** واکنش‌های مجاز (چیز دیگری پذیرفته نمی‌شود). */
    val REACTIONS: List<String> = listOf(
        "👍", "❤️", "😂", "😮", "😢", "🙏",
        "🔥", "🎉", "👏", "🤩", "😍", "👎", "💔", "🤔", "💯", "🥳"
    )

    /**
     * مقدار واکنش: «ثابت» (مثل نسخه‌های قبلی) یا «ثابت|متحرک»؛ هر کدام خالی یا یکی از [REACTIONS].
     * خالی = برداشتن واکنش. نسخه‌های قدیمی فقط شکل ساده را می‌پذیرند.
     */
    fun isValidReaction(value: String): Boolean {
        if (value.isEmpty() || value in REACTIONS) return true
        val parts = value.split('|')
        return parts.size == 2 && parts[1] in REACTIONS && (parts[0].isEmpty() || parts[0] in REACTIONS)
    }

    fun fixedReaction(value: String): String = value.substringBefore('|')
    fun animReaction(value: String): String = value.substringAfter('|', "")
    fun joinReaction(fixed: String, anim: String): String = if (anim.isEmpty()) fixed else "$fixed|$anim"

    const val MAX_QUOTE = 120
    const val MAX_MENTIONS = 5
    const val MAX_REACTIONS_PER_PACKET = 40
    const val MAX_WORD_TERM = 60
    const val MAX_WORD_MEANING = 200

    // ---- پیوست‌ها ----
    /** بزرگ‌ترین فایلی که پذیرفته می‌شود. */
    const val MAX_FILE_BYTES = 30L * 1024 * 1024
    /** فایل‌های کوچک‌تر از این خودکار برای همسایه‌ها فرستاده می‌شوند؛ بزرگ‌تر فقط با درخواست. */
    const val AUTO_PUSH_BYTES = 8L * 1024 * 1024
    const val MAX_ARTICLE_BODY = 6000
    const val MAX_TITLE = 120
    const val MAX_ITEM = 100
    const val MAX_POLL_OPTIONS = 20
    const val MAX_POLL_QUESTION = 255
    const val MAX_POLL_EXPLAIN = 200
    /** مهلت نظرسنجی: تا سال ۲۱۰۰ */
    const val MAX_POLL_DEADLINE_MS = 4_102_444_800_000L
    const val MAX_CHECK_ITEMS = 20
    const val MAX_THUMB_CHARS = 3200
    const val MAX_STATES_PER_PACKET = 40
    const val MAX_EDITS = 20
    const val MAX_VOICE_MS = 5L * 60 * 1000

    private val ID_REGEX = Regex("^[0-9a-f]{8}$")
    private val SIG_REGEX = Regex("^[0-9a-f]{100,200}$")
    private val MSG_ID_REGEX = Regex("^[A-Za-z0-9]{8,64}$")
    private val FID_REGEX = Regex("^[A-Za-z0-9]{8,64}$")
    private val MIME_REGEX = Regex("^[a-z0-9][a-z0-9.+-]{0,40}/[a-z0-9][a-z0-9.+-]{0,60}$")
    private val B64_REGEX = Regex("^[A-Za-z0-9+/=\\n]*$")
    private val WORD_ID_REGEX = Regex("^[A-Za-z0-9_.:\\-]{1,64}$")
    private val MENTION_REGEX = Regex("(?<![\\p{L}\\p{N}_])@([^\\s@]{1,24})")

    // ------------------------------------------------------------------ پاک‌سازی متن

    private fun isUnsafeChar(c: Char): Boolean =
        // نویسه‌های کنترلی (به‌جز خط تازه) و جهت‌دهندهٔ اجباری متن که برای جعل نمایش به کار می‌روند
        (c.isISOControl() && c != '\n') || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069'

    private fun takeCodePoints(s: String, n: Int): String {
        if (s.codePointCount(0, s.length) <= n) return s
        return s.substring(0, s.offsetByCodePoints(0, n))
    }

    /** متن پیام: بدون نویسهٔ خطرناک، حداکثر [MAX_TEXT] نویسه، خط‌های خالی پشت‌سرهم کم می‌شوند. */
    fun cleanText(raw: String): String {
        val noUnsafe = raw.filterNot { isUnsafeChar(it) }.replace("\r", "")
        val collapsed = noUnsafe.replace(Regex("\n{3,}"), "\n\n").trim()
        return takeCodePoints(collapsed, MAX_TEXT)
    }

    /** نام مستعار: بدون «|» و نویسهٔ خطرناک، حداکثر [MAX_NICK] نویسه؛ ممکن است خالی برگردد. */
    fun cleanNick(raw: String): String {
        val s = raw.filterNot { isUnsafeChar(it) || it == '\n' }
            .replace('|', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
        return takeCodePoints(s, MAX_NICK)
    }

    /** متن تک‌خطی کوتاه (برای نقل‌قول، معنی واژه و ...). */
    fun cleanLine(raw: String, maxCodePoints: Int): String =
        takeCodePoints(cleanText(raw).replace('\n', ' ').replace(Regex(" {2,}"), " ").trim(), maxCodePoints)

    /** متن بلند (مقاله): مثل [cleanText] ولی با سقف دلخواه. */
    fun cleanLong(raw: String, maxCodePoints: Int): String {
        val noUnsafe = raw.filterNot { isUnsafeChar(it) }.replace("\r", "")
        val collapsed = noUnsafe.replace(Regex("\n{3,}"), "\n\n").trim()
        return takeCodePoints(collapsed, maxCodePoints)
    }

    /** نام فایل امن: بدون مسیر و نویسهٔ خطرناک. */
    fun cleanFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\')
        val s = cleanLine(base, MAX_TITLE).replace(Regex("[\\u0000-\\u001F:*?\"<>|]"), "_").trim('.', ' ')
        return s.ifEmpty { "file" }
    }

    fun newFileId(): String = UUID.randomUUID().toString().replace("-", "")

    fun isValidFileId(s: String): Boolean = FID_REGEX.matches(s)

    /** پسوندهایی که نصب یا اجرا می‌شوند؛ برنامه هرگز خودش آن‌ها را باز نمی‌کند. */
    private val RISKY_EXT = setOf("apk", "apks", "xapk", "aab", "exe", "msi", "bat", "cmd", "scr", "jar", "dex", "sh", "vbs", "js", "lnk")

    fun isRiskyFile(name: String, mime: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in RISKY_EXT || mime == "application/vnd.android.package-archive"
    }

    private fun cleanMime(raw: String): String {
        val m = raw.trim().lowercase()
        return if (MIME_REGEX.matches(m)) m else "application/octet-stream"
    }

    private fun cleanThumb(raw: String): String =
        if (raw.length <= MAX_THUMB_CHARS && B64_REGEX.matches(raw)) raw else ""

    /**
     * پیوست را پاک‌سازی و اعتبارسنجی می‌کند؛ نامعتبر = null.
     * (فایل‌دار: شناسهٔ فایل و اندازه لازم است. مکان: مختصات درست. نظرسنجی: دست‌کم ۲ گزینه. چک‌لیست/مقاله: عنوان یا متن.)
     */
    fun cleanAttach(a: OfflineAttach): OfflineAttach? {
        if (a.kind !in AttachKind.ALL) return null
        val items = a.items.map { cleanLine(it, MAX_ITEM) }.filter { it.isNotEmpty() }
        return when (a.kind) {
            AttachKind.LOCATION -> {
                if (a.lat.isNaN() || a.lon.isNaN() || a.lat !in -90.0..90.0 || a.lon !in -180.0..180.0) return null
                OfflineAttach(a.kind, name = cleanLine(a.name, MAX_TITLE), body = cleanLine(a.body, 200), lat = a.lat, lon = a.lon)
            }
            AttachKind.CONTACT -> {
                val phone = a.body.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' || it == '(' || it == ')' }.trim().take(30)
                val nm = cleanLine(a.name, MAX_TITLE)
                if (nm.isEmpty() && phone.isEmpty()) return null
                OfflineAttach(a.kind, name = nm, body = phone)
            }
            AttachKind.ARTICLE -> {
                val body = cleanLong(a.body, MAX_ARTICLE_BODY)
                val title = cleanLine(a.name, MAX_TITLE)
                if (body.isEmpty()) return null
                OfflineAttach(a.kind, name = title, body = body)
            }
            AttachKind.CHECKLIST -> {
                val list = items.take(MAX_CHECK_ITEMS)
                if (list.isEmpty()) return null
                OfflineAttach(a.kind, name = cleanLine(a.name, MAX_TITLE), items = list)
            }
            AttachKind.POLL -> {
                val list = items.take(MAX_POLL_OPTIONS)
                val q = cleanLine(a.name, MAX_POLL_QUESTION)
                if (list.size < 2 || q.isEmpty()) return null
                var fl = a.flags and PollFlags.ALL
                // آزمون بی‌گزینهٔ درست معنی ندارد: به نظرسنجی ساده برمی‌گردد
                val correct = if (fl and PollFlags.QUIZ != 0) a.w and ((1 shl list.size) - 1) else 0
                if (correct == 0) fl = fl and PollFlags.QUIZ.inv()
                if (fl and PollFlags.QUIZ != 0) fl = fl or PollFlags.LOCKED
                val maxPick = if (fl and PollFlags.MULTI != 0 && a.h >= 2) a.h.coerceAtMost(list.size) else 0
                val end = if (a.dur in 1..MAX_POLL_DEADLINE_MS) a.dur else 0L
                val why = if (fl and PollFlags.QUIZ != 0) cleanLine(a.body, MAX_POLL_EXPLAIN) else ""
                OfflineAttach(a.kind, name = q, body = why, items = list, flags = fl, w = correct, h = maxPick, dur = end)
            }
            else -> { // فایل‌دار
                if (!FID_REGEX.matches(a.fid)) return null
                if (a.size <= 0L || a.size > MAX_FILE_BYTES) return null
                val dur = a.dur.coerceIn(0L, 6L * 60 * 60 * 1000)
                OfflineAttach(
                    a.kind, fid = a.fid, name = cleanFileName(a.name), mime = cleanMime(a.mime), size = a.size, dur = dur,
                    w = a.w.coerceIn(0, 20000), h = a.h.coerceIn(0, 20000), thumb = cleanThumb(a.thumb),
                    // برای موسیقی: نام هنرمند و عنوان در body
                    body = if (a.kind == AttachKind.AUDIO) cleanLine(a.body, MAX_TITLE) else "",
                    // برای فیلم: شکل نمایش (دایره، ستاره، …) در بیت‌های ۸ تا ۱۲
                    flags = if (a.kind == AttachKind.VIDEO) OfflineTalarShapes.withShape(0, OfflineTalarShapes.shapeOf(a.flags)) else 0
                )
            }
        }
    }

    /** آیکون و برچسب کوتاه یک پیوست (برای نقل‌قول، اعلان و فهرست). */
    fun attachLabel(a: OfflineAttach, fa: Boolean = true): String = when (a.kind) {
        AttachKind.IMAGE -> if (fa) "🖼 عکس" else "🖼 Photo"
        AttachKind.VIDEO -> if (fa) "🎬 فیلم" else "🎬 Video"
        AttachKind.FILE -> "📁 " + a.name
        AttachKind.AUDIO -> "🎵 " + a.name.ifEmpty { if (fa) "موسیقی" else "Music" }
        AttachKind.VOICE -> if (fa) "🎙 وویس" else "🎙 Voice message"
        AttachKind.LOCATION -> if (fa) "📍 مکان" else "📍 Location"
        AttachKind.CONTACT -> "👤 " + a.name
        AttachKind.ARTICLE -> "📰 " + a.name.ifEmpty { if (fa) "مقاله" else "Article" }
        AttachKind.CHECKLIST -> "✅ " + a.name.ifEmpty { if (fa) "چک‌لیست" else "Checklist" }
        AttachKind.POLL -> (if (a.isQuiz) "🧠 " else "📊 ") + a.name
        else -> ""
    }

    private fun attachToJson(a: OfflineAttach): JsonObject {
        val o = JsonObject()
        o.addProperty("k", a.kind)
        if (a.fid.isNotEmpty()) o.addProperty("f", a.fid)
        if (a.name.isNotEmpty()) o.addProperty("n", a.name)
        if (a.mime.isNotEmpty()) o.addProperty("mt", a.mime)
        if (a.size > 0) o.addProperty("sz", a.size)
        if (a.dur > 0) o.addProperty("d", a.dur)
        if (a.w > 0) o.addProperty("w", a.w)
        if (a.h > 0) o.addProperty("h", a.h)
        if (a.thumb.isNotEmpty()) o.addProperty("th", a.thumb)
        if (a.kind == AttachKind.LOCATION) {
            o.addProperty("la", a.lat)
            o.addProperty("lo", a.lon)
        }
        if (a.body.isNotEmpty()) o.addProperty("b", a.body)
        if (a.items.isNotEmpty()) {
            val arr = JsonArray()
            a.items.forEach { arr.add(it) }
            o.add("i", arr)
        }
        if (a.flags != 0) o.addProperty("fl", a.flags)
        return o
    }

    private fun attachFromJson(o: JsonObject): OfflineAttach? {
        val kind = o.str("k") ?: return null
        val items = ArrayList<String>()
        val arr = o.get("i")
        if (arr != null && arr.isJsonArray) {
            for (e in arr.asJsonArray) {
                if (items.size >= MAX_CHECK_ITEMS) break
                if (e.isJsonPrimitive && e.asJsonPrimitive.isString) items.add(e.asString)
            }
        }
        fun dbl(key: String): Double {
            val e = o.get(key) ?: return Double.NaN
            return if (e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asDouble else Double.NaN
        }
        return cleanAttach(
            OfflineAttach(
                kind = kind,
                fid = o.str("f").orEmpty(),
                name = o.str("n").orEmpty(),
                mime = o.str("mt").orEmpty(),
                size = o.num("sz") ?: 0L,
                dur = o.num("d") ?: 0L,
                w = (o.num("w") ?: 0L).toInt(),
                h = (o.num("h") ?: 0L).toInt(),
                thumb = o.str("th").orEmpty(),
                lat = dbl("la"),
                lon = dbl("lo"),
                body = o.str("b").orEmpty(),
                items = items,
                flags = (o.num("fl") ?: 0L).toInt()
            )
        )
    }

    /** کارت واژه؛ اگر خودِ واژه خالی بود null. */
    fun newWord(id: String, term: String, meaning: String, lang: String, script: String): OfflineWord? {
        val t = cleanLine(term, MAX_WORD_TERM)
        if (t.isEmpty()) return null
        val safeId = if (WORD_ID_REGEX.matches(id)) id else ""
        return OfflineWord(
            safeId, t, cleanLine(meaning, MAX_WORD_MEANING), cleanLine(lang, 40), cleanLine(script, 40)
        )
    }

    // ------------------------------------------------------------------ @منشن

    /** نشانهٔ منشن برای یک نام مستعار: فاصله‌ها به «_» تبدیل می‌شوند تا یک واژه بماند. */
    fun mentionToken(nick: String): String = "@" + cleanNick(nick).replace(' ', '_')

    private fun normNick(s: String): String = s.replace(' ', '_').lowercase()

    /** بازهٔ هر @نام در متن (با خود @، بدون علامت‌های انتهایی مثل «،» یا «.»). */
    fun mentionRanges(text: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        for (mt in MENTION_REGEX.findAll(text)) {
            val g = mt.groups[1] ?: continue
            var end = g.range.last
            while (end >= g.range.first && !(text[end].isLetterOrDigit() || text[end] == '_')) end--
            if (end < g.range.first) continue
            out.add((g.range.first - 1)..end)
        }
        return out
    }

    fun mentionsNick(text: String, nick: String): Boolean {
        val want = normNick(cleanNick(nick))
        if (want.isEmpty()) return false
        return mentionRanges(text).any { normNick(text.substring(it.first + 1, it.last + 1)) == want }
    }

    /** آیا این پیام مرا نام برده؟ (با شناسهٔ دستگاه، یا با @نامِ مستعار) */
    fun isMentioned(m: OfflineMsg, myId: String, myNick: String): Boolean =
        m.senderId != myId && (myId in m.mentions || mentionsNick(m.text, myNick))

    /** نمونهٔ کوتاهی از یک پیام برای نقل‌قول در پاسخ. */
    fun quotePreview(m: OfflineMsg): String {
        val t = cleanLine(m.text, MAX_QUOTE)
        if (t.isNotEmpty()) return t
        m.att?.let { return attachLabel(it) }
        return m.word?.let { "📚 " + it.term } ?: ""
    }

    // ------------------------------------------------------------------ نام اتصال

    fun newDeviceId(): String = UUID.randomUUID().toString().replace("-", "").substring(0, 8)

    /** نامی که هر دستگاه با آن تبلیغ می‌کند: «شناسه|نام مستعار». */
    fun buildEndpointName(id: String, nick: String): String = "$id|${cleanNick(nick)}"

    fun parseEndpointName(name: String?): OfflinePeerName? {
        if (name == null) return null
        val i = name.indexOf('|')
        if (i != 8) return null
        val id = name.substring(0, i)
        if (!ID_REGEX.matches(id)) return null
        return OfflinePeerName(id, cleanNick(name.substring(i + 1)))
    }

    /**
     * فقط یکی از دو دستگاه درخواست اتصال می‌دهد (شناسهٔ بزرگ‌تر)، تا هر دو هم‌زمان درخواست نفرستند
     * و اتصال‌ها با هم برخورد نکنند.
     */
    fun shouldInitiate(myId: String, theirId: String): Boolean = myId > theirId

    // ------------------------------------------------------------------ ساخت و رمزگذاری پیام

    fun newMessage(
        senderId: String,
        nick: String,
        text: String,
        now: Long,
        reply: OfflineMsg? = null,
        mentions: List<String> = emptyList(),
        word: OfflineWord? = null,
        att: OfflineAttach? = null,
        fx: String = ""
    ): OfflineMsg? {
        val clean = cleanText(text)
        val safeAtt = att?.let { cleanAttach(it) }
        if (clean.isEmpty() && word == null && safeAtt == null) return null
        return fit(OfflineMsg(
            id = UUID.randomUUID().toString().replace("-", ""),
            senderId = senderId,
            nick = cleanNick(nick),
            text = clean,
            ts = now,
            hop = 0,
            replyId = reply?.id.orEmpty(),
            replyNick = reply?.let { cleanNick(it.nick) }.orEmpty(),
            replyText = reply?.let { quotePreview(it) }.orEmpty(),
            mentions = mentions.filter { ID_REGEX.matches(it) && it != senderId }.distinct().take(MAX_MENTIONS),
            word = word,
            att = safeAtt,
            fx = MessageEffects.sanitize(fx)
        ))
    }

    /** اگر بسته از سقف Nearby بزرگ‌تر شد (مثلاً متن بلند همراه مقاله)، متن کوتاه می‌شود تا گیرنده آن را دور نریزد. */
    private fun fit(m: OfflineMsg): OfflineMsg {
        var out = m
        while (out.text.isNotEmpty() && encode(out).size > MAX_PAYLOAD_BYTES - SIGNATURE_ROOM) {
            out = out.copy(text = takeCodePoints(out.text, out.text.codePointCount(0, out.text.length) * 3 / 4))
        }
        return out
    }

    /** ویرایش پیام خودم (مثلاً تبدیل متن به وویس): همان شناسه با شمارندهٔ ویرایش بیشتر. */
    fun editedCopy(old: OfflineMsg, text: String, att: OfflineAttach?): OfflineMsg? {
        val clean = cleanText(text)
        val safeAtt = att?.let { cleanAttach(it) }
        if (clean.isEmpty() && old.word == null && safeAtt == null) return null
        return fit(old.copy(text = clean, att = safeAtt, ev = minOf(old.ev + 1, MAX_EDITS), hop = 0))
    }

    /** آیا [incoming] نسخهٔ ویرایش‌شدهٔ معتبرِ [stored] است؟ (فقط از همان فرستنده و با شمارندهٔ بزرگ‌تر) */
    fun isNewerEdit(stored: OfflineMsg, incoming: OfflineMsg): Boolean =
        stored.id == incoming.id && stored.senderId == incoming.senderId && incoming.ev > stored.ev

    fun encode(m: OfflineMsg): ByteArray {
        val o = JsonObject()
        o.addProperty("v", VERSION)
        o.addProperty("k", "m")
        o.addProperty("id", m.id)
        o.addProperty("s", m.senderId)
        o.addProperty("n", m.nick)
        o.addProperty("x", m.text)
        o.addProperty("t", m.ts)
        o.addProperty("h", m.hop)
        if (m.replyId.isNotEmpty()) {
            o.addProperty("r", m.replyId)
            o.addProperty("rn", m.replyNick)
            o.addProperty("rx", m.replyText)
        }
        if (m.mentions.isNotEmpty()) {
            val a = JsonArray()
            m.mentions.forEach { a.add(it) }
            o.add("mn", a)
        }
        m.word?.let { w ->
            val wo = JsonObject()
            wo.addProperty("i", w.id)
            wo.addProperty("t", w.term)
            wo.addProperty("m", w.meaning)
            wo.addProperty("l", w.lang)
            wo.addProperty("s", w.script)
            o.add("w", wo)
        }
        m.att?.let { o.add("a", attachToJson(it)) }
        if (m.ev > 0) o.addProperty("ev", m.ev)
        if (m.fx.isNotEmpty()) o.addProperty("fx", m.fx)
        if (m.sg.isNotEmpty()) {
            o.addProperty("pk", m.pk)
            o.addProperty("sg", m.sg)
        }
        return o.toString().toByteArray(Charsets.UTF_8)
    }

    /** سرآیند فایل: پیش از بستهٔ جریانی فرستاده می‌شود تا گیرنده بداند آن بسته کدام فایل است. */
    fun encodeFileHeader(fid: String, pid: Long, size: Long): ByteArray {
        val o = JsonObject()
        o.addProperty("v", VERSION)
        o.addProperty("k", "f")
        o.addProperty("h", 0)
        o.addProperty("f", fid)
        o.addProperty("p", pid)
        o.addProperty("sz", size)
        return o.toString().toByteArray(Charsets.UTF_8)
    }

    fun encodeFileRequest(fid: String): ByteArray {
        val o = JsonObject()
        o.addProperty("v", VERSION)
        o.addProperty("k", "q")
        o.addProperty("h", 0)
        o.addProperty("f", fid)
        return o.toString().toByteArray(Charsets.UTF_8)
    }

    /** چند وضعیت (رأی/تیک) در یک بسته: هر مورد [پیام، نوع، جایگاه، مقدار، زمان، فرستنده]. */
    fun encodeStates(items: List<OfflineState>, hop: Int): ByteArray {
        val o = JsonObject()
        o.addProperty("v", VERSION)
        o.addProperty("k", "s")
        o.addProperty("h", hop)
        val arr = JsonArray()
        for (r in items.take(MAX_STATES_PER_PACKET)) {
            val e = JsonArray()
            e.add(r.target)
            e.add(r.kind)
            e.add(r.slot)
            e.add(r.value)
            e.add(r.ts)
            e.add(r.by)
            arr.add(e)
        }
        o.add("l", arr)
        return o.toString().toByteArray(Charsets.UTF_8)
    }

    /** چند واکنش در یک بسته: هر واکنش [شناسهٔ پیام، فرستنده، ایموجی، زمان]. */
    fun encodeReactions(items: List<OfflineReaction>, hop: Int): ByteArray {
        val o = JsonObject()
        o.addProperty("v", VERSION)
        o.addProperty("k", "e")
        o.addProperty("h", hop)
        val arr = JsonArray()
        for (r in items.take(MAX_REACTIONS_PER_PACKET)) {
            val e = JsonArray()
            e.add(r.targetId)
            e.add(r.senderId)
            e.add(r.emoji)
            e.add(r.ts)
            arr.add(e)
        }
        o.add("l", arr)
        return o.toString().toByteArray(Charsets.UTF_8)
    }

    private fun JsonObject.str(key: String): String? {
        val e = get(key) ?: return null
        return if (e.isJsonPrimitive && e.asJsonPrimitive.isString) e.asString else null
    }

    private fun JsonObject.num(key: String): Long? {
        val e = get(key) ?: return null
        return if (e.isJsonPrimitive && e.asJsonPrimitive.isNumber) e.asLong else null
    }

    private fun JsonObject.obj(key: String): JsonObject? {
        val e = get(key) ?: return null
        return if (e.isJsonObject) e.asJsonObject else null
    }

    private fun clampTs(ts: Long, now: Long): Long = if (ts > now + CLOCK_SKEW_MS) now else ts

    /** بسته را می‌خواند و اعتبارسنجی می‌کند؛ اگر نامعتبر بود null. */
    fun decodePacket(bytes: ByteArray, now: Long): OfflinePacket? {
        if (bytes.isEmpty() || bytes.size > MAX_PAYLOAD_BYTES) return null
        return try {
            val o = JsonParser.parseString(String(bytes, Charsets.UTF_8)).asJsonObject
            if (o.num("v") != VERSION.toLong()) return null
            val hop = (o.num("h") ?: return null).toInt()
            if (hop < 0 || hop > MAX_HOPS) return null
            when (o.str("k") ?: "m") {
                "m" -> decodeMessage(o, hop, now)?.let { OfflinePacket.Message(it) }
                "e" -> decodeReactions(o, now)?.let { OfflinePacket.Reactions(it, hop) }
                "s" -> decodeStates(o, now)?.let { OfflinePacket.States(it, hop) }
                "f" -> {
                    val fid = o.str("f") ?: return null
                    val pid = o.num("p") ?: return null
                    val size = o.num("sz") ?: return null
                    if (!FID_REGEX.matches(fid) || size <= 0L || size > MAX_FILE_BYTES) null
                    else OfflinePacket.FileHeader(fid, pid, size)
                }
                "q" -> o.str("f")?.takeIf { FID_REGEX.matches(it) }?.let { OfflinePacket.FileRequest(it) }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** فقط پیام (برای خواندن فایل‌های ذخیره). */
    fun decode(bytes: ByteArray, now: Long): OfflineMsg? =
        (decodePacket(bytes, now) as? OfflinePacket.Message)?.msg

    private fun decodeMessage(o: JsonObject, hop: Int, now: Long): OfflineMsg? {
        val id = o.str("id") ?: return null
        if (!MSG_ID_REGEX.matches(id)) return null
        val sender = o.str("s") ?: return null
        if (!ID_REGEX.matches(sender)) return null
        val text = cleanText(o.str("x").orEmpty())

        val word = o.obj("w")?.let { w ->
            newWord(
                w.str("i").orEmpty(), w.str("t").orEmpty(), w.str("m").orEmpty(),
                w.str("l").orEmpty(), w.str("s").orEmpty()
            )
        }
        val att = o.obj("a")?.let { attachFromJson(it) }
        if (text.isEmpty() && word == null && att == null) return null

        val replyId = o.str("r")?.takeIf { MSG_ID_REGEX.matches(it) }.orEmpty()
        val mentions = ArrayList<String>()
        val mn = o.get("mn")
        if (mn != null && mn.isJsonArray) {
            for (e in mn.asJsonArray) {
                if (mentions.size >= MAX_MENTIONS) break
                if (e.isJsonPrimitive && e.asJsonPrimitive.isString) {
                    val v = e.asString
                    if (ID_REGEX.matches(v) && v !in mentions) mentions.add(v)
                }
            }
        }
        return OfflineMsg(
            id = id,
            senderId = sender,
            nick = cleanNick(o.str("n").orEmpty()),
            text = text,
            ts = clampTs(o.num("t") ?: return null, now),
            hop = hop,
            replyId = replyId,
            replyNick = if (replyId.isEmpty()) "" else cleanNick(o.str("rn").orEmpty()),
            replyText = if (replyId.isEmpty()) "" else cleanLine(o.str("rx").orEmpty(), MAX_QUOTE),
            mentions = mentions,
            word = word,
            att = att,
            ev = (o.num("ev") ?: 0L).toInt().coerceIn(0, MAX_EDITS),
            fx = MessageEffects.sanitize(o.str("fx")),
            pk = o.str("pk")?.takeIf { SIG_REGEX.matches(it) }.orEmpty(),
            sg = o.str("sg")?.takeIf { SIG_REGEX.matches(it) }.orEmpty()
        )
    }

    private fun decodeStates(o: JsonObject, now: Long): List<OfflineState>? {
        val arr = o.get("l")
        if (arr == null || !arr.isJsonArray) return null
        val out = ArrayList<OfflineState>()
        for (e in arr.asJsonArray) {
            if (out.size >= MAX_STATES_PER_PACKET) break
            if (!e.isJsonArray || e.asJsonArray.size() != 6) continue
            val a = e.asJsonArray
            fun strAt(i: Int): String? =
                a[i].takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            val target = strAt(0) ?: continue
            val kind = strAt(1) ?: continue
            val slot = strAt(2) ?: continue
            val value = strAt(3) ?: continue
            val by = strAt(5) ?: continue
            val tsEl = a[4]
            if (!tsEl.isJsonPrimitive || !tsEl.asJsonPrimitive.isNumber) continue
            if (!MSG_ID_REGEX.matches(target) || !ID_REGEX.matches(by)) continue
            when (kind) {
                "p" -> {
                    if (!ID_REGEX.matches(slot)) continue
                    // «۰,۲» ... فقط رقم و کاما، حداکثر ۲۰ گزینه
                    if (!Regex("^(\\d{1,2}(,\\d{1,2}){0,19})?$").matches(value)) continue
                    if (value.split(',').any { it.isNotEmpty() && it.toInt() >= MAX_POLL_OPTIONS }) continue
                }
                "x" -> {
                    // بستن/بازکردن نظرسنجی؛ slot همان شناسهٔ بستنده است تا کس دیگری نتواند جای او بنویسد
                    if (!ID_REGEX.matches(slot) || slot != by || (value != "0" && value != "1")) continue
                }
                "c" -> {
                    val idx = slot.toIntOrNull() ?: continue
                    if (idx !in 0 until MAX_CHECK_ITEMS || (value != "0" && value != "1")) continue
                }
                else -> continue
            }
            out.add(OfflineState(target, kind, slot, value, clampTs(tsEl.asLong, now), by))
        }
        return if (out.isEmpty()) null else out
    }

    private fun decodeReactions(o: JsonObject, now: Long): List<OfflineReaction>? {
        val arr = o.get("l")
        if (arr == null || !arr.isJsonArray) return null
        val out = ArrayList<OfflineReaction>()
        for (e in arr.asJsonArray) {
            if (out.size >= MAX_REACTIONS_PER_PACKET) break
            if (!e.isJsonArray || e.asJsonArray.size() != 4) continue
            val a = e.asJsonArray
            fun strAt(i: Int): String? =
                a[i].takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            val target = strAt(0) ?: continue
            val sender = strAt(1) ?: continue
            val emoji = strAt(2) ?: continue
            val tsEl = a[3]
            if (!tsEl.isJsonPrimitive || !tsEl.asJsonPrimitive.isNumber) continue
            if (!MSG_ID_REGEX.matches(target) || !ID_REGEX.matches(sender)) continue
            if (!isValidReaction(emoji)) continue
            out.add(OfflineReaction(target, sender, emoji, clampTs(tsEl.asLong, now)))
        }
        return if (out.isEmpty()) null else out
    }

    fun isFresh(ts: Long, now: Long): Boolean = now - ts <= MAX_AGE_MS

    // ------------------------------------------------------------------ عبور پیام از گوشی‌های میانی

    fun shouldRelay(received: OfflineMsg): Boolean = received.hop < MAX_HOPS

    /** نسخه‌ای که برای ارسال به دیگران ساخته می‌شود (یک پرش بیشتر). */
    fun relayCopy(m: OfflineMsg): OfflineMsg = m.copy(hop = minOf(m.hop + 1, MAX_HOPS))

    /** پیام‌های اخیری که به دستگاه تازه‌متصل‌شده فرستاده می‌شود. */
    fun syncBatch(all: List<OfflineMsg>, now: Long): List<OfflineMsg> =
        all.filter { now - it.ts <= SYNC_MAX_AGE_MS }.sortedBy { it.ts }.takeLast(SYNC_COUNT)

    // ------------------------------------------------------------------ ابزارهای محافظ

    /**
     * وضعیت واکنش‌ها: برای هر (پیام، فرستنده) فقط آخرین واکنش (بر پایهٔ زمان) نگه داشته می‌شود.
     * [apply] فقط وقتی true می‌دهد که وضعیت واقعاً عوض شده باشد؛ همین جلوی چرخش بی‌پایان واکنش‌ها را می‌گیرد.
     * واکنشِ «برداشته‌شده» (ایموجی خالی) نگه داشته می‌شود تا واکنش قدیمی‌تر دوباره زنده نشود.
     */
    class ReactionBook(private val maxEntries: Int = 3000) {
        private val byTarget = HashMap<String, HashMap<String, OfflineReaction>>()
        private var total = 0

        @Synchronized
        fun apply(r: OfflineReaction): Boolean {
            val m = byTarget.getOrPut(r.targetId) { HashMap() }
            val old = m[r.senderId]
            if (old != null) {
                val newer = r.ts > old.ts || (r.ts == old.ts && r.emoji > old.emoji)
                if (!newer) return false
            } else {
                total++
            }
            m[r.senderId] = r
            if (total > maxEntries) trim()
            return true
        }

        private fun trim() {
            val all = byTarget.values.flatMap { it.values }.sortedBy { it.ts }
            val drop = total - (maxEntries * 9 / 10)
            for (r in all.take(drop)) {
                byTarget[r.targetId]?.remove(r.senderId)
                total--
            }
            byTarget.entries.removeAll { it.value.isEmpty() }
        }

        @Synchronized
        fun get(target: String, sender: String): OfflineReaction? = byTarget[target]?.get(sender)

        /** ایموجی ← تعداد (به ترتیب [REACTIONS])؛ [include] برای کنار گذاشتن فرستنده‌های مسدود. */
        @Synchronized
        fun counts(target: String, include: (String) -> Boolean = { true }): Map<String, Int> {
            val m = byTarget[target] ?: return emptyMap()
            val out = LinkedHashMap<String, Int>()
            for (e in REACTIONS) {
                val n = m.values.sumOf {
                    if (!include(it.senderId)) 0
                    else (if (fixedReaction(it.emoji) == e) 1 else 0) + (if (animReaction(it.emoji) == e) 1 else 0)
                }
                if (n > 0) out[e] = n
            }
            return out
        }

        @Synchronized
        fun mine(target: String, myId: String): String = byTarget[target]?.get(myId)?.emoji.orEmpty()

        @Synchronized
        fun all(): List<OfflineReaction> = byTarget.values.flatMap { it.values }

        /** واکنش‌های (از جمله برداشته‌شده‌های) مربوط به این پیام‌ها؛ برای همگام‌سازی. */
        @Synchronized
        fun forTargets(ids: Set<String>): List<OfflineReaction> =
            ids.flatMap { byTarget[it]?.values ?: emptyList() }

        @Synchronized
        fun clear() {
            byTarget.clear()
            total = 0
        }
    }

    /**
     * وضعیت رأی‌ها و تیک‌ها: برای هر (پیام، نوع، جایگاه) فقط آخرین مقدار (بر پایهٔ زمان) نگه داشته می‌شود.
     * [apply] فقط وقتی true می‌دهد که وضعیت واقعاً عوض شده باشد (جلوی چرخش بی‌پایان را می‌گیرد).
     */
    class StateBook(private val maxEntries: Int = 4000) {
        private val map = LinkedHashMap<String, OfflineState>()

        private fun key(s: OfflineState) = s.target + "|" + s.kind + "|" + s.slot

        @Synchronized
        fun apply(s: OfflineState): Boolean {
            val k = key(s)
            val old = map[k]
            if (old != null) {
                val newer = s.ts > old.ts || (s.ts == old.ts && s.value > old.value)
                if (!newer) return false
            }
            map[k] = s
            if (map.size > maxEntries) {
                val drop = map.values.sortedBy { it.ts }.take(map.size - maxEntries * 9 / 10).map { key(it) }
                drop.forEach { map.remove(it) }
            }
            return true
        }

        @Synchronized
        fun all(): List<OfflineState> = map.values.toList()

        @Synchronized
        fun forTargets(ids: Set<String>): List<OfflineState> = map.values.filter { it.target in ids }

        /** رأی‌های یک نظرسنجی: شناسهٔ رأی‌دهنده ← شمارهٔ گزینه‌ها (بدون رأی‌های پس‌گرفته‌شده). */
        @Synchronized
        fun votes(target: String, include: (String) -> Boolean = { true }): Map<String, List<Int>> {
            val out = LinkedHashMap<String, List<Int>>()
            for (s in map.values) {
                if (s.target != target || s.kind != "p" || s.value.isEmpty() || !include(s.slot)) continue
                out[s.slot] = s.value.split(',').mapNotNull { it.toIntOrNull() }.distinct()
            }
            return out
        }

        /** همهٔ حالت‌های رأی یک نظرسنجی (با زمانشان؛ رأی‌های پس‌گرفته‌شده هم هستند). */
        @Synchronized
        fun voteStates(target: String): List<OfflineState> =
            map.values.filter { it.target == target && it.kind == "p" }

        /** حالت «بسته‌شدن» نظرسنجی توسط [by]؛ null = هرگز بسته نشده. */
        @Synchronized
        fun closeState(target: String, by: String): OfflineState? = map[target + "|x|" + by]

        @Synchronized
        fun myVote(target: String, myId: String): List<Int> =
            map[target + "|p|" + myId]?.value?.split(',')?.mapNotNull { it.toIntOrNull() }?.distinct().orEmpty()

        /** مورد چک‌لیست: آخرین تیک (هر کس)؛ null = هرگز تیک نخورده. */
        @Synchronized
        fun check(target: String, index: Int): OfflineState? = map[target + "|c|" + index]?.takeIf { it.value == "1" }

        @Synchronized
        fun clear() = map.clear()
    }

    /** حافظهٔ کوتاه‌مدت شناسهٔ پیام‌های دیده‌شده (LRU) برای جلوگیری از چرخش بی‌پایان پیام. */
    class SeenCache(private val capacity: Int = 2000) {
        private val map = object : LinkedHashMap<String, Boolean>(256, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean =
                size > capacity
        }

        /** true = تازه بود و ثبت شد؛ false = قبلاً دیده شده. */
        @Synchronized
        fun add(id: String): Boolean = map.put(id, true) == null

        @Synchronized
        fun contains(id: String): Boolean = map.containsKey(id)
    }

    /** حداقل فاصلهٔ بین دو ارسال کاربر. */
    class RateLimiter(private val minGapMs: Long) {
        private var last: Long? = null

        @Synchronized
        fun tryAcquire(now: Long): Boolean {
            val l = last
            if (l != null && now - l < minGapMs) return false
            last = now
            return true
        }
    }

    /** حداکثر [max] رویداد در هر پنجرهٔ [windowMs]؛ برای مهار گوشی‌ای که پیام‌های انبوه می‌فرستد. */
    class BurstLimiter(private val max: Int, private val windowMs: Long) {
        private val times = ArrayDeque<Long>()

        @Synchronized
        fun tryAcquire(now: Long): Boolean {
            while (times.isNotEmpty() && now - times.first() >= windowMs) times.removeFirst()
            if (times.size >= max) return false
            times.addLast(now)
            return true
        }
    }
}
