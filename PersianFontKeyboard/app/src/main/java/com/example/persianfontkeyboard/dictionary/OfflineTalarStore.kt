package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * ذخیرهٔ محلی «تالار عمومی آفلاین»:
 *  • پیام‌ها در فایل offline_talar.jsonl (هر خط یک پیام)، حداکثر [MAX_KEEP] پیام اخیر
 *  • واکنش‌ها در offline_talar_reactions.jsonl (آخرین وضعیت هر فرستنده روی هر پیام)
 *  • «پیام‌های ذخیره‌شده» (نشان‌گذاری‌شده‌ها) در offline_talar_saved.jsonl، حداکثر [MAX_SAVED] پیام
 *  • تنظیمات (شناسهٔ دستگاه، نام مستعار، عضویت، فهرست مسدودها) در offline_talar_prefs
 *
 * تاریخچه، واکنش‌ها و تنظیمات از پشتیبان‌گیری خودکار گوگل کنار گذاشته شده‌اند (res/xml/security_*_rules.xml)؛
 * وگرنه بعد از بازیابی روی گوشی دیگر، دو دستگاه شناسهٔ یکسان می‌گرفتند.
 */
object OfflineTalarStore {

    private const val PREFS = "offline_talar_prefs"
    private const val FILE = "offline_talar.jsonl"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_NICK = "nick"
    private const val KEY_JOINED = "joined"
    private const val KEY_BLOCKED = "blocked"
    private const val KEY_DELIVERED = "delivered"
    private const val MAX_DELIVERED = 600
    private const val KEY_DELETED = "deleted_ids"
    private const val MAX_DELETED = 800
    private const val KEY_SEARCH_MIN = "search_timeout_min"
    const val DEFAULT_SEARCH_MIN = 3

    private const val RFILE = "offline_talar_reactions.jsonl"
    private const val STFILE = "offline_talar_state.jsonl"
    private const val KEY_DERIVED = "derived"
    private const val MAX_DERIVED = 250
    private const val KEY_SHOW_ORIGINAL = "show_original"
    private const val KEY_SHOW_TRANSLATION = "show_translation"
    private const val KEY_AUTO_TRANSLATE = "auto_translate_stt"
    private const val KEY_SEND_ORIGINAL = "send_original_with_voice"
    private const val KEY_AUTO_FILES = "auto_files"
    private const val SFILE = "offline_talar_saved.jsonl"

    private const val MAX_KEEP = 500
    private const val COMPACT_AT = 650
    private const val MAX_SAVED = 300
    private const val REACTION_COMPACT_LINES = 6000

    private lateinit var app: Context
    private val lock = Any()
    private var loaded = false
    private val messages = ArrayList<OfflineMsg>()
    private val ids = HashSet<String>()
    private val reactions = OfflineTalarProtocol.ReactionBook()
    private val states = OfflineTalarProtocol.StateBook()
    private var stateLines = 0
    private var reactionLines = 0
    private val savedList = ArrayList<OfflineMsg>()   // قدیمی‌ترین ... تازه‌ترین ذخیره
    /** پیام‌های خودم که دست‌کم به یک گوشی رسیده‌اند (دو تیک)؛ قدیمی‌ترین ... تازه‌ترین. */
    private val delivered = LinkedHashSet<String>()
    /** شناسهٔ پیام‌هایی که کاربر حذف کرده؛ تا با همگام‌سازی گوشی‌های دیگر دوباره برنگردند. */
    private val deleted = LinkedHashSet<String>()
    @Volatile private var blockedCache: Map<String, String>? = null
    private val io = Executors.newSingleThreadExecutor()

    fun init(context: Context) {
        synchronized(lock) {
            if (loaded) return
            app = context.applicationContext
            loadLocked()
            loaded = true
        }
    }

    private fun prefs() = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun file() = File(app.filesDir, FILE)

    // ------------------------------------------------------------------ پیام‌ها

    private fun loadLocked() {
        prefs().getString(KEY_DELIVERED, null)?.split(' ')?.forEach { if (it.isNotEmpty()) delivered.add(it) }
        prefs().getString(KEY_DELETED, null)?.split(' ')?.forEach { if (it.isNotEmpty()) deleted.add(it) }
        loadReactionsAndSavedLocked()
        val f = file()
        if (!f.exists()) return
        val now = System.currentTimeMillis()
        try {
            f.forEachLine(Charsets.UTF_8) { line ->
                val m = OfflineTalarProtocol.decode(line.toByteArray(Charsets.UTF_8), now)
                if (m != null && ids.add(m.id)) messages.add(m)
            }
        } catch (_: Exception) {
            // فایل خراب: آنچه خوانده شد نگه داشته می‌شود
        }
        if (deleted.isNotEmpty()) {
            messages.removeAll { deleted.contains(it.id) }
            ids.removeAll(deleted)
        }
        messages.sortBy { it.ts }
        if (messages.size > MAX_KEEP) {
            val drop = messages.size - MAX_KEEP
            for (i in 0 until drop) ids.remove(messages[i].id)
            messages.subList(0, drop).clear()
        }
    }

    private fun loadReactionsAndSavedLocked() {
        val now = System.currentTimeMillis()
        try {
            val rf = File(app.filesDir, RFILE)
            if (rf.exists()) {
                rf.forEachLine(Charsets.UTF_8) { line ->
                    reactionLines++
                    val p = OfflineTalarProtocol.decodePacket(line.toByteArray(Charsets.UTF_8), now)
                    if (p is OfflinePacket.Reactions) p.items.forEach { reactions.apply(it) }
                }
            }
        } catch (_: Exception) {
        }
        try {
            val stf = File(app.filesDir, STFILE)
            if (stf.exists()) {
                stf.forEachLine(Charsets.UTF_8) { line ->
                    stateLines++
                    val p = OfflineTalarProtocol.decodePacket(line.toByteArray(Charsets.UTF_8), now)
                    if (p is OfflinePacket.States) p.items.forEach { states.apply(it) }
                }
            }
        } catch (_: Exception) {
        }
        try {
            val sf = File(app.filesDir, SFILE)
            if (sf.exists()) {
                val seenIds = HashSet<String>()
                sf.forEachLine(Charsets.UTF_8) { line ->
                    val m = OfflineTalarProtocol.decode(line.toByteArray(Charsets.UTF_8), now)
                    if (m != null && seenIds.add(m.id)) savedList.add(m)
                }
            }
        } catch (_: Exception) {
        }
    }

    /** همهٔ پیام‌ها به ترتیب زمان. */
    fun all(): List<OfflineMsg> = synchronized(lock) { ArrayList(messages) }

    fun has(id: String): Boolean = synchronized(lock) { ids.contains(id) }

    /** true = پیام تازه بود و ذخیره شد. */
    fun add(m: OfflineMsg): Boolean {
        var compactSnapshot: List<OfflineMsg>? = null
        synchronized(lock) {
            if (deleted.contains(m.id)) return false
            if (!ids.add(m.id)) return false
            // درج مرتب بر پایهٔ زمان (پیام‌های همگام‌سازی‌شده ممکن است قدیمی باشند)
            var i = messages.size
            while (i > 0 && messages[i - 1].ts > m.ts) i--
            messages.add(i, m)
            if (messages.size > COMPACT_AT) {
                val drop = messages.size - MAX_KEEP
                for (k in 0 until drop) ids.remove(messages[k].id)
                messages.subList(0, drop).clear()
                compactSnapshot = ArrayList(messages)
            }
        }
        val snap = compactSnapshot
        io.execute {
            try {
                if (snap != null) {
                    rewrite(snap)
                    OfflineTalarFiles.cleanOrphans(app, referencedFileIds())
                } else {
                    FileOutputStream(file(), true).use { out ->
                        out.write(OfflineTalarProtocol.encode(m))
                        out.write('\n'.code)
                    }
                }
            } catch (_: Exception) {
                // ذخیرهٔ دیسک ناموفق؛ پیام در حافظه می‌ماند
            }
        }
        return true
    }

    /**
     * پیام ویرایش‌شده (مثلاً متن → وویس) جای نسخهٔ قبلی می‌نشیند. فقط اگر نسخهٔ تازه‌تر و از همان فرستنده باشد.
     * true = جایگزین شد.
     */
    fun replace(m: OfflineMsg): Boolean {
        val snap: List<OfflineMsg> = synchronized(lock) {
            val i = messages.indexOfFirst { it.id == m.id }
            if (i < 0) return false
            if (!OfflineTalarProtocol.isNewerEdit(messages[i], m)) return false
            messages[i] = m
            for (k in savedList.indices) if (savedList[k].id == m.id) savedList[k] = m
            ArrayList(messages)
        }
        io.execute {
            try { rewrite(snap) } catch (_: Exception) { }
            try { rewriteLines(SFILE, synchronized(lock) { ArrayList(savedList) }.map { OfflineTalarProtocol.encode(it) }) } catch (_: Exception) { }
        }
        return true
    }

    fun find(id: String): OfflineMsg? = synchronized(lock) { messages.firstOrNull { it.id == id } }

    /** پیام (از تاریخچه یا ذخیره‌شده‌ها) که این فایل را دارد. */
    fun findByFileId(fid: String): OfflineMsg? = synchronized(lock) {
        messages.firstOrNull { it.att?.fid == fid } ?: savedList.firstOrNull { it.att?.fid == fid }
    }

    /** شناسهٔ همهٔ فایل‌هایی که هنوز پیامی به آن‌ها اشاره می‌کند (تاریخچه + ذخیره‌شده‌ها). */
    fun referencedFileIds(): Set<String> = synchronized(lock) {
        val out = HashSet<String>()
        messages.forEach { m -> m.att?.takeIf { it.hasFile }?.let { out.add(it.fid) } }
        savedList.forEach { m -> m.att?.takeIf { it.hasFile }?.let { out.add(it.fid) } }
        out
    }

    private fun rewrite(list: List<OfflineMsg>) {
        rewriteLines(FILE, list.map { OfflineTalarProtocol.encode(it) })
    }

    private fun rewriteLines(name: String, lines: List<ByteArray>) {
        val target = File(app.filesDir, name)
        val tmp = File(app.filesDir, "$name.tmp")
        FileOutputStream(tmp).use { out ->
            for (b in lines) {
                out.write(b)
                out.write('\n'.code)
            }
        }
        if (!tmp.renameTo(target)) {
            target.delete()
            tmp.renameTo(target)
        }
    }

    // ------------------------------------------------------------------ حذف پیام

    /**
     * پیام را فقط از روی همین گوشی حذف می‌کند و شناسه‌اش را به فهرست «حذف‌شده‌ها» می‌افزاید
     * تا وقتی گوشی‌های دیگر پیام‌های ۲۴ ساعت اخیر را همگام می‌کنند، دوباره برنگردد.
     * پیام‌های «ذخیره‌شده» دست‌نخورده می‌مانند. true = پیام وجود داشت و حذف شد.
     */
    fun delete(id: String): Boolean {
        val result: Triple<List<OfflineMsg>, String, Boolean> = synchronized(lock) {
            val removed = messages.removeAll { it.id == id }
            ids.remove(id)
            delivered.remove(id)
            deleted.add(id)
            while (deleted.size > MAX_DELETED) deleted.remove(deleted.first())
            Triple(ArrayList(messages), deleted.joinToString(" "), removed)
        }
        prefs().edit().putString(KEY_DELETED, result.second).apply()
        io.execute { try { OfflineTalarFiles.cleanOrphans(app, referencedFileIds()) } catch (_: Exception) { } }
        if (result.third) {
            val snap = result.first
            io.execute {
                try { rewrite(snap) } catch (_: Exception) { }
            }
        }
        return result.third
    }

    // ------------------------------------------------------------------ وضعیت تحویل (تیک)

    fun isDelivered(id: String): Boolean = synchronized(lock) { delivered.contains(id) }

    /** true = تازه «تحویل‌شده» ثبت شد. */
    fun markDelivered(id: String): Boolean {
        val snap = synchronized(lock) {
            if (!delivered.add(id)) return false
            while (delivered.size > MAX_DELIVERED) delivered.remove(delivered.first())
            delivered.joinToString(" ")
        }
        prefs().edit().putString(KEY_DELIVERED, snap).apply()
        return true
    }

    /** تاریخچه و واکنش‌ها را پاک می‌کند (پیام‌های ذخیره‌شده دست‌نخورده می‌مانند). */
    fun clear() {
        synchronized(lock) {
            messages.clear()
            ids.clear()
            reactions.clear()
            reactionLines = 0
            states.clear()
            stateLines = 0
            delivered.clear()
        }
        prefs().edit().remove(KEY_DELIVERED).remove(KEY_DERIVED).apply()
        io.execute {
            try { file().delete() } catch (_: Exception) { }
            try { File(app.filesDir, RFILE).delete() } catch (_: Exception) { }
            try { File(app.filesDir, STFILE).delete() } catch (_: Exception) { }
            try { OfflineTalarFiles.cleanOrphans(app, referencedFileIds()) } catch (_: Exception) { }
        }
    }

    // ------------------------------------------------------------------ واکنش‌ها

    /** true = وضعیت واکنش عوض شد (تازه‌تر از قبلی بود) و ذخیره شد. */
    fun applyReaction(r: OfflineReaction): Boolean {
        var compact: List<OfflineReaction>? = null
        val changed = synchronized(lock) {
            if (!reactions.apply(r)) {
                false
            } else {
                reactionLines++
                if (reactionLines > REACTION_COMPACT_LINES) {
                    compact = reactions.all()
                    reactionLines = compact.size
                }
                true
            }
        }
        if (!changed) return false
        val snap = compact
        io.execute {
            try {
                if (snap != null) {
                    rewriteLines(RFILE, snap.map { OfflineTalarProtocol.encodeReactions(listOf(it), 0) })
                } else {
                    FileOutputStream(File(app.filesDir, RFILE), true).use { out ->
                        out.write(OfflineTalarProtocol.encodeReactions(listOf(r), 0))
                        out.write('\n'.code)
                    }
                }
            } catch (_: Exception) {
            }
        }
        return true
    }

    /** ایموجی ← تعداد، بدون واکنش‌های فرستنده‌های مسدودشده. */
    fun reactionCounts(targetId: String): Map<String, Int> =
        reactions.counts(targetId) { !isBlocked(it) }

    fun myReaction(targetId: String): String = reactions.mine(targetId, deviceId())

    fun reactionOf(targetId: String, senderId: String): OfflineReaction? = reactions.get(targetId, senderId)

    fun reactionsFor(ids: Set<String>): List<OfflineReaction> = reactions.forTargets(ids)

    // ------------------------------------------------------------------ رأی‌ها و تیک‌ها

    /** true = وضعیت عوض شد (تازه‌تر از قبلی بود) و ذخیره شد. */
    fun applyState(s: OfflineState): Boolean {
        var compact: List<OfflineState>? = null
        val changed = synchronized(lock) {
            if (!states.apply(s)) {
                false
            } else {
                stateLines++
                if (stateLines > 6000) {
                    compact = states.all()
                    stateLines = compact.size
                }
                true
            }
        }
        if (!changed) return false
        val snap = compact
        io.execute {
            try {
                if (snap != null) {
                    rewriteLines(STFILE, snap.map { OfflineTalarProtocol.encodeStates(listOf(it), 0) })
                } else {
                    FileOutputStream(File(app.filesDir, STFILE), true).use { out ->
                        out.write(OfflineTalarProtocol.encodeStates(listOf(s), 0))
                        out.write('\n'.code)
                    }
                }
            } catch (_: Exception) {
            }
        }
        return true
    }

    fun statesFor(ids: Set<String>): List<OfflineState> = states.forTargets(ids)

    /** رأی‌های یک نظرسنجی (بدون فرستنده‌های مسدود). */
    fun pollVotes(targetId: String): Map<String, List<Int>> = states.votes(targetId) { !isBlocked(it) }

    fun myVote(targetId: String): List<Int> = states.myVote(targetId, deviceId())

    /** رأی‌های خام یک نظرسنجی با زمان (بدون فرستنده‌های مسدود)، برای شمارش با [OfflinePollLogic]. */
    fun pollVoteStates(targetId: String): List<OfflineState> =
        states.voteStates(targetId).filter { !isBlocked(it.slot) }

    /** زمانی که فرستندهٔ پیام نظرسنجی را بسته؛ null = باز است. */
    fun pollClosedAt(m: OfflineMsg): Long? =
        states.closeState(m.id, m.senderId)?.takeIf { it.value == "1" }?.ts

    fun checkState(targetId: String, index: Int): OfflineState? = states.check(targetId, index)

    // ------------------------------------------------------------------ متن و ترجمهٔ وویس/موسیقی (فقط روی همین گوشی)

    /** نتیجهٔ «تبدیل صدا به متن» و «ترجمه» برای یک پیام؛ این‌ها هرگز برای دیگران فرستاده نمی‌شوند. */
    data class Derived(val transcript: String = "", val translation: String = "", val toLang: String = "", val hidden: Boolean = false)

    private fun derivedMap(): JsonObject = try {
        JsonParser.parseString(prefs().getString(KEY_DERIVED, "{}") ?: "{}").asJsonObject
    } catch (_: Exception) {
        JsonObject()
    }

    fun derived(id: String): Derived {
        val o = derivedMap().get(id)?.takeIf { it.isJsonObject }?.asJsonObject ?: return Derived()
        fun str(k: String) = o.get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
        return Derived(str("t"), str("l"), str("g"), o.get("x")?.takeIf { it.isJsonPrimitive }?.asBoolean == true)
    }

    fun setDerived(id: String, d: Derived) {
        synchronized(lock) {
            val all = derivedMap()
            val o = JsonObject()
            o.addProperty("t", d.transcript.take(4000))
            o.addProperty("l", d.translation.take(4000))
            o.addProperty("g", d.toLang)
            o.addProperty("x", d.hidden)
            all.remove(id)
            all.add(id, o)
            while (all.size() > MAX_DERIVED) all.remove(all.keySet().first())
            prefs().edit().putString(KEY_DERIVED, all.toString()).apply()
        }
    }

    // ------------------------------------------------------------------ گزینه‌های نمایش (اختیاری، دست کاربر)

    /** نمایش متن اصلی زیر وویسی که از متن ساخته شده. */
    fun showOriginal(): Boolean = prefs().getBoolean(KEY_SHOW_ORIGINAL, true)
    fun setShowOriginal(v: Boolean) { prefs().edit().putBoolean(KEY_SHOW_ORIGINAL, v).apply() }

    /** نمایش ترجمه (و متن تبدیل‌شده) وقتی ساخته شده است. */
    fun showTranslation(): Boolean = prefs().getBoolean(KEY_SHOW_TRANSLATION, true)
    fun setShowTranslation(v: Boolean) { prefs().edit().putBoolean(KEY_SHOW_TRANSLATION, v).apply() }

    /** بعد از «تبدیل صدا به متن»، خودکار ترجمه هم انجام شود. */
    fun autoTranslateAfterStt(): Boolean = prefs().getBoolean(KEY_AUTO_TRANSLATE, false)
    fun setAutoTranslateAfterStt(v: Boolean) { prefs().edit().putBoolean(KEY_AUTO_TRANSLATE, v).apply() }

    /** هنگام تبدیل متن به وویس، متن اصلی هم همراه پیام فرستاده شود. */
    fun sendOriginalWithVoice(): Boolean = prefs().getBoolean(KEY_SEND_ORIGINAL, true)
    fun setSendOriginalWithVoice(v: Boolean) { prefs().edit().putBoolean(KEY_SEND_ORIGINAL, v).apply() }

    /** دریافت خودکار فایل‌های دریافتی (عکس، وویس، موسیقی، ...) تا سقف [OfflineTalarProtocol.AUTO_PUSH_BYTES]. */
    fun autoFiles(): Boolean = prefs().getBoolean(KEY_AUTO_FILES, true)
    fun setAutoFiles(v: Boolean) { prefs().edit().putBoolean(KEY_AUTO_FILES, v).apply() }

    // ------------------------------------------------------------------ پیام‌های ذخیره‌شده

    /** تازه‌ترین ذخیره اول. */
    fun saved(): List<OfflineMsg> = synchronized(lock) { savedList.asReversed().toList() }

    fun isSaved(id: String): Boolean = synchronized(lock) { savedList.any { it.id == id } }

    fun save(m: OfflineMsg): Boolean {
        val snap = synchronized(lock) {
            if (savedList.any { it.id == m.id }) return false
            savedList.add(m)
            while (savedList.size > MAX_SAVED) savedList.removeAt(0)
            ArrayList(savedList)
        }
        persistSaved(snap)
        return true
    }

    fun unsave(id: String) {
        val snap = synchronized(lock) {
            if (!savedList.removeAll { it.id == id }) return
            ArrayList(savedList)
        }
        persistSaved(snap)
        io.execute { try { OfflineTalarFiles.cleanOrphans(app, referencedFileIds()) } catch (_: Exception) { } }
    }

    private fun persistSaved(list: List<OfflineMsg>) {
        io.execute {
            try {
                rewriteLines(SFILE, list.map { OfflineTalarProtocol.encode(it) })
            } catch (_: Exception) {
            }
        }
    }

    // ------------------------------------------------------------------ تنظیمات

    /** پیام خودم را امضا می‌کند (کلید یک‌بار ساخته می‌شود و در پشتیبان گوگل نیست). */
    fun sign(m: OfflineMsg): OfflineMsg = synchronized(lock) {
        try {
            val p = prefs()
            var priv = p.getString("sign_priv", null)
            var pub = p.getString("sign_pub", null)
            if (priv == null || pub == null) {
                val keys = OfflineTalarSign.newKeys()
                priv = OfflineTalarSign.hex(keys.private.encoded)
                pub = OfflineTalarSign.hex(keys.public.encoded)
                p.edit().putString("sign_priv", priv).putString("sign_pub", pub).apply()
            }
            OfflineTalarSign.sign(m, OfflineTalarSign.privateKey(priv), pub, System.currentTimeMillis())
        } catch (_: Exception) {
            m
        }
    }

    /** آیا پیام دریافتی واقعاً از صاحب آن شناسه است؟ */
    fun accept(m: OfflineMsg): Boolean = synchronized(lock) {
        val key = "pin_" + m.senderId
        val pinned = prefs().getString(key, null)
        val ok = OfflineTalarSign.allowed(m, pinned)
        if (ok && pinned == null && m.sg.isNotEmpty()) prefs().edit().putString(key, m.pk).apply()
        ok
    }

    /** شناسهٔ ۸ نویسه‌ای این دستگاه (یک‌بار ساخته می‌شود). */
    fun deviceId(): String {
        val p = prefs()
        val cur = p.getString(KEY_DEVICE_ID, null)
        if (cur != null && OfflineTalarProtocol.parseEndpointName("$cur|x") != null) return cur
        val id = OfflineTalarProtocol.newDeviceId()
        p.edit().putString(KEY_DEVICE_ID, id).apply()
        return id
    }

    /**
     * نام مستعار. عمداً از نام حساب کاربری گرفته نمی‌شود چون برای هر گوشی در اطراف پخش می‌شود.
     */
    fun nickname(): String {
        val saved = OfflineTalarProtocol.cleanNick(prefs().getString(KEY_NICK, "").orEmpty())
        if (saved.isNotEmpty()) return saved
        return AppLang.t("کاربر", "User") + "-" + deviceId().takeLast(4)
    }

    fun setNickname(raw: String) {
        prefs().edit().putString(KEY_NICK, OfflineTalarProtocol.cleanNick(raw)).apply()
    }

    fun joined(): Boolean = prefs().getBoolean(KEY_JOINED, false)
    fun setJoined(v: Boolean) { prefs().edit().putBoolean(KEY_JOINED, v).apply() }

    /**
     * مدت جستجو (دقیقه) تا وقتی هیچ گوشی‌ای وصل نیست؛ بعد از آن تالار خودکار بسته می‌شود.
     * ۰ = تایمر خاموش.
     */
    fun searchTimeoutMin(): Int = prefs().getInt(KEY_SEARCH_MIN, DEFAULT_SEARCH_MIN).coerceIn(0, 60)
    fun setSearchTimeoutMin(v: Int) { prefs().edit().putInt(KEY_SEARCH_MIN, v.coerceIn(0, 60)).apply() }

    // ------------------------------------------------------------------ مسدودها

    /** شناسهٔ دستگاه ← آخرین نام مستعارش. */
    fun blocked(): Map<String, String> {
        blockedCache?.let { return it }
        val raw = prefs().getString(KEY_BLOCKED, null)
        val out: Map<String, String> = if (raw == null) {
            emptyMap()
        } else {
            try {
                val o = JsonParser.parseString(raw).asJsonObject
                val m = LinkedHashMap<String, String>()
                for ((k, v) in o.entrySet()) m[k] = if (v.isJsonPrimitive) v.asString else ""
                m
            } catch (_: Exception) {
                emptyMap()
            }
        }
        blockedCache = out
        return out
    }

    fun isBlocked(deviceId: String): Boolean = blocked().containsKey(deviceId)

    fun block(deviceId: String, nick: String) {
        val m = LinkedHashMap(blocked())
        m[deviceId] = nick
        saveBlocked(m)
    }

    fun unblock(deviceId: String) {
        val m = LinkedHashMap(blocked())
        m.remove(deviceId)
        saveBlocked(m)
    }

    private fun saveBlocked(m: Map<String, String>) {
        val o = JsonObject()
        for ((k, v) in m) o.addProperty(k, v)
        prefs().edit().putString(KEY_BLOCKED, o.toString()).apply()
        blockedCache = null
    }
}
