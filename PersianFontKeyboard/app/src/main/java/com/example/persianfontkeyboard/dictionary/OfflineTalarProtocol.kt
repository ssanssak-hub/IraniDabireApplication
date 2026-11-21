package com.example.persianfontkeyboard.dictionary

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
    val word: OfflineWord? = null
)

/** کارت یک واژهٔ فرهنگ واژگان داخل پیام. */
data class OfflineWord(
    val id: String,
    val term: String,
    val meaning: String,
    val lang: String,
    val script: String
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
    const val MAX_TEXT = 500
    const val MAX_NICK = 20

    /** بیشترین تعداد انتقال پیام از گوشی‌های میانی. */
    const val MAX_HOPS = 4

    /** بسته‌های بزرگ‌تر از این بی‌درنگ دور ریخته می‌شوند. */
    const val MAX_PAYLOAD_BYTES = 8 * 1024

    /** پیام با زمان بیش از این‌قدر در آینده، به «اکنون» تصحیح می‌شود. */
    const val CLOCK_SKEW_MS = 10 * 60 * 1000L

    /** پیام‌های قدیمی‌تر از این پذیرفته و پخش نمی‌شوند. */
    const val MAX_AGE_MS = 7 * 24 * 60 * 60 * 1000L

    /** هنگام اتصال یک دستگاه تازه، این تعداد پیام اخیر (تا ۲۴ ساعت) برایش فرستاده می‌شود. */
    const val SYNC_COUNT = 30
    const val SYNC_MAX_AGE_MS = 24 * 60 * 60 * 1000L

    /** واکنش‌های مجاز (چیز دیگری پذیرفته نمی‌شود). */
    val REACTIONS: List<String> = listOf("👍", "❤️", "😂", "😮", "😢", "🙏")

    const val MAX_QUOTE = 120
    const val MAX_MENTIONS = 5
    const val MAX_REACTIONS_PER_PACKET = 40
    const val MAX_WORD_TERM = 60
    const val MAX_WORD_MEANING = 200

    private val ID_REGEX = Regex("^[0-9a-f]{8}$")
    private val MSG_ID_REGEX = Regex("^[A-Za-z0-9]{8,64}$")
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
        word: OfflineWord? = null
    ): OfflineMsg? {
        val clean = cleanText(text)
        if (clean.isEmpty() && word == null) return null
        return OfflineMsg(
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
            word = word
        )
    }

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
        if (text.isEmpty() && word == null) return null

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
            word = word
        )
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
            if (emoji.isNotEmpty() && emoji !in REACTIONS) continue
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
                val n = m.values.count { it.emoji == e && include(it.senderId) }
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
