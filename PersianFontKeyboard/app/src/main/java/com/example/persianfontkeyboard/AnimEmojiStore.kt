package com.example.persianfontkeyboard

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * انبار «پک‌های ایموجی سفارشی» (متحرک و ثابت) مثل ایموجی‌های سفارشی تلگرام.
 *
 * هر پک یک پوشه در filesDir/anim_emoji/<id> است با pack.json و فایل‌های ایموجی (tgs، lottie json، webp، gif، png...).
 * پک‌های پیش‌فرض ندارد؛ کاربر پک را از تلگرام (با ربات خودش) یا از فایل اضافه می‌کند ([AnimEmojiImporter]).
 */
object AnimEmojiStore {

    class Item(val index: Int, val file: String, val fmt: String, val animated: Boolean, val emoji: String)

    class Pack(
        val id: String,
        val title: String,
        val source: String,       // "telegram" | "local"
        val items: List<Item>,
        val addedAt: Long,
        val enabled: Boolean,
        /** شناسهٔ نسخهٔ مخزن (sha256 یا git) برای تشخیص نسخهٔ جدید؛ برای پک‌های غیرمخزنی خالی. */
        val tag: String = "",
        /** "emoji" (پیش‌فرض) یا "sticker" (سامانه استیکر؛ در انتخاب‌گر ایموجی نمایش داده نمی‌شود). */
        val kind: String = KIND_EMOJI
    ) {
        val animated: Boolean get() = items.any { it.animated }
        val telegramLink: String? get() = if (source == "telegram") "https://t.me/addemoji/$id" else null
    }

    const val KIND_EMOJI = "emoji"
    const val KIND_STICKER = "sticker"

    /** آدرس و کلید پیش‌فرض ربات مرکزی (کاربر می‌تواند در تنظیمات عوضش کند). */
    const val DEFAULT_SERVER_BASE = "https://fancy-morning-eece.ssanssak.workers.dev"
    const val DEFAULT_SERVER_KEY = "Dabire_Emoji_Key_x8K2pM9vL4qR7wT1nB6zC3"

    private const val DIR = "anim_emoji"
    private const val PREFS = "anim_emoji_prefs"
    private const val MAX_RECENTS = 30

    @Volatile private var cache: List<Pack>? = null
    private val lock = Any()

    fun root(c: Context): File = File(c.applicationContext.filesDir, DIR).apply { mkdirs() }
    fun packDir(c: Context, id: String): File = File(root(c), id)
    fun fileOf(c: Context, pack: Pack, item: Item): File = File(packDir(c, pack.id), item.file)

    fun normalizeId(raw: String): String = raw.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_]"), "_").take(64)

    // ------------------------------------------------------------------ خواندن / نوشتن

    fun packs(c: Context): List<Pack> {
        cache?.let { return it }
        synchronized(lock) {
            cache?.let { return it }
            val out = ArrayList<Pack>()
            root(c).listFiles()?.filter { it.isDirectory }?.forEach { d ->
                try {
                    val f = File(d, "pack.json")
                    if (!f.isFile) return@forEach
                    val o = JSONObject(f.readText(Charsets.UTF_8))
                    val arr = o.getJSONArray("items")
                    val items = (0 until arr.length()).map {
                        val i = arr.getJSONObject(it)
                        Item(i.getInt("i"), i.getString("file"), i.optString("fmt"), i.optBoolean("anim"), i.optString("emoji", "🙂"))
                    }.filter { File(d, it.file).isFile }
                    if (items.isNotEmpty()) {
                        out.add(Pack(o.optString("id", d.name), o.optString("title", d.name), o.optString("source", "local"),
                            items, o.optLong("added", 0L), o.optBoolean("enabled", true), o.optString("tag", ""), o.optString("kind", KIND_EMOJI)))
                    }
                } catch (_: Exception) { }
            }
            val sorted = out.sortedBy { it.addedAt }
            cache = sorted
            return sorted
        }
    }

    /** پک‌های ایموجی فعال (برای انتخاب‌گر ایموجی؛ پک‌های استیکر جدا هستند). */
    fun enabledPacks(c: Context): List<Pack> = packs(c).filter { it.enabled && it.kind != KIND_STICKER }

    /** پک‌های استیکرِ فعال (تب «استیکر» در انتخاب‌گر ایموجی). */
    fun enabledStickerPacks(c: Context): List<Pack> = packs(c).filter { it.enabled && it.kind == KIND_STICKER }

    fun emojiPacks(c: Context): List<Pack> = packs(c).filter { it.kind != KIND_STICKER }
    fun stickerPacks(c: Context): List<Pack> = packs(c).filter { it.kind == KIND_STICKER }

    fun pack(c: Context, id: String): Pack? = packs(c).firstOrNull { it.id.equals(id, ignoreCase = true) }

    fun find(c: Context, id: String, index: Int): Pair<Pack, Item>? {
        val p = pack(c, id) ?: return null
        val it = p.items.firstOrNull { x -> x.index == index } ?: return null
        return p to it
    }

    /** پوشهٔ ساخته‌شده را به‌صورت اتمیک جایگزین پک قبلی (هم‌نام) می‌کند. */
    fun commit(c: Context, tmpDir: File, pack: Pack) {
        synchronized(lock) {
            writePackJson(tmpDir, pack)
            val target = packDir(c, pack.id)
            val old = File(root(c), pack.id + ".old")
            if (target.exists()) { old.deleteRecursively(); target.renameTo(old) }
            if (!tmpDir.renameTo(target)) {
                tmpDir.copyRecursively(target, overwrite = true); tmpDir.deleteRecursively()
            }
            old.deleteRecursively()
            cache = null
        }
        changed(c)
    }

    private fun writePackJson(dir: File, pack: Pack) {
        val arr = JSONArray()
        for (i in pack.items) arr.put(JSONObject().put("i", i.index).put("file", i.file).put("fmt", i.fmt).put("anim", i.animated).put("emoji", i.emoji))
        File(dir, "pack.json").writeText(
            JSONObject().put("id", pack.id).put("title", pack.title).put("source", pack.source)
                .put("added", pack.addedAt).put("enabled", pack.enabled).put("tag", pack.tag).put("kind", pack.kind).put("items", arr).toString(), Charsets.UTF_8
        )
    }

    /** یک ایموجی تازه به پک محلی اضافه می‌کند (اگر packId خالی/نامعتبر باشد پک تازه‌ای با [newTitle] می‌سازد). */
    fun appendItem(c: Context, packId: String?, newTitle: String, bytes: ByteArray, fmt: String, animated: Boolean, emoji: String): Pack? {
        synchronized(lock) {
            val existing = packId?.let { id -> pack(c, id)?.takeIf { it.source == "local" } }
            val id = existing?.id ?: ("local_" + System.currentTimeMillis().toString(36))
            val dir = packDir(c, id).apply { mkdirs() }
            val index = (existing?.items?.maxOfOrNull { it.index } ?: -1) + 1
            val file = "$index.$fmt"
            File(dir, file).writeBytes(bytes)
            val item = Item(index, file, fmt, animated, emoji.ifBlank { "🙂" })
            val p = Pack(id, existing?.title ?: newTitle.ifBlank { "پک من" }, "local", (existing?.items ?: emptyList()) + item,
                existing?.addedAt ?: System.currentTimeMillis(), existing?.enabled ?: true, "")
            writePackJson(dir, p)
            cache = null
            evictAndNotify(c, id)
            return p
        }
    }

    private fun evictAndNotify(c: Context, id: String) { AnimEmojiRender.evictPack(id); changed(c) }

    fun removeItem(c: Context, packId: String, index: Int): Boolean {
        synchronized(lock) {
            val p = pack(c, packId) ?: return false
            val left = p.items.filter { it.index != index }
            val gone = p.items.firstOrNull { it.index == index } ?: return false
            File(packDir(c, packId), gone.file).delete()
            if (left.isEmpty()) { packDir(c, packId).deleteRecursively() } else writePackJson(packDir(c, packId), Pack(p.id, p.title, p.source, left, p.addedAt, p.enabled, p.tag, p.kind))
            cache = null
        }
        evictAndNotify(c, packId)
        return true
    }

    /** حجم فایل‌های پک روی حافظه (بایت). */
    fun sizeOf(c: Context, packId: String): Long = packDir(c, packId).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun totalSize(c: Context): Long = root(c).walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ------------------------------------------------------------------ علاقه‌مندی‌ها

    fun favorites(c: Context): List<String> = try {
        val a = JSONArray(prefs(c).getString("favorites", "[]")); (0 until a.length()).map { a.getString(it) }
    } catch (_: Exception) { emptyList() }

    fun isFavorite(c: Context, packId: String, index: Int) = favorites(c).contains("$packId:$index")

    fun toggleFavorite(c: Context, packId: String, index: Int): Boolean {
        val k = "$packId:$index"
        val l = favorites(c).toMutableList()
        val now = if (l.remove(k)) false else { l.add(0, k); true }
        prefs(c).edit().putString("favorites", JSONArray(l).toString()).apply()
        return now
    }

    fun setFavorites(c: Context, list: List<String>) = prefs(c).edit().putString("favorites", JSONArray(list).toString()).apply()

    fun setEnabled(c: Context, id: String, on: Boolean) {
        val p = pack(c, id) ?: return
        val dir = packDir(c, id)
        try {
            val f = File(dir, "pack.json")
            val o = JSONObject(f.readText(Charsets.UTF_8)).put("enabled", on)
            f.writeText(o.toString(), Charsets.UTF_8)
        } catch (_: Exception) { return }
        synchronized(lock) { cache = null }
        if (p.enabled != on) changed(c)
    }

    fun delete(c: Context, id: String): Boolean {
        val ok = packDir(c, id).deleteRecursively()
        synchronized(lock) { cache = null }
        AnimEmojiRender.evictPack(id)
        changed(c)
        return ok
    }

    private fun changed(c: Context) {
        EmojiFontManager.version.incrementAndGet()
        AnimEmojiRender.onPacksChanged()
    }

    // ------------------------------------------------------------------ تنظیمات

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * توکن ربات محرمانه است: رمزنگاری‌شده (AES-GCM با کلید Android Keystore، همان [FontCrypto]) ذخیره می‌شود،
     * نه متن ساده. توکنِ متن‌سادهٔ نسخه‌های قبلی در اولین خواندن مهاجرت داده و پاک می‌شود.
     */
    fun botToken(c: Context): String {
        val p = prefs(c)
        p.getString("bot_token", null)?.takeIf { it.isNotBlank() }?.let { legacy -> setBotToken(c, legacy); return cleanToken(legacy) }
        val enc = p.getString("bot_token_enc", null) ?: return ""
        return try {
            String(FontCrypto.decrypt(c.applicationContext, android.util.Base64.decode(enc, android.util.Base64.NO_WRAP), "bot-token"), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    /** فاصله و نویسه‌های نامرئی (که هنگام کپی/پیست می‌آیند) را برمی‌دارد. */
    fun cleanToken(v: String): String = v.filter { it.code in 33..126 }

    fun setBotToken(c: Context, v: String) {
        val t = cleanToken(v)
        val e = prefs(c).edit().remove("bot_token")
        if (t.isEmpty()) e.remove("bot_token_enc")
        else try {
            e.putString("bot_token_enc", android.util.Base64.encodeToString(FontCrypto.encrypt(c.applicationContext, t.toByteArray(Charsets.UTF_8), "bot-token"), android.util.Base64.NO_WRAP))
        } catch (_: Exception) { e.remove("bot_token_enc") }
        e.apply()
    }

    /** آدرس ربات مرکزی (Cloudflare Worker پوشهٔ central-bot)؛ خالی = آدرس پیش‌فرض [DEFAULT_SERVER_BASE]. */
    fun serverBase(c: Context): String = (prefs(c).getString("server_base", "") ?: "").trim().ifBlank { DEFAULT_SERVER_BASE }.trimEnd('/')
    fun setServerBase(c: Context, v: String) = prefs(c).edit().putString("server_base", v.trim()).apply()
    /** کلید اختیاری APP_KEY سرور (هدر X-App-Key). */
    fun serverKey(c: Context): String = (prefs(c).getString("server_key", "") ?: "").trim().ifBlank { DEFAULT_SERVER_KEY }
    fun setServerKey(c: Context, v: String) = prefs(c).edit().putString("server_key", v.trim()).apply()

    /** دانلود با توکن شخصی یا با آدرس API سفارشیِ سرور (که توکن را خودش دارد) ممکن است. */
    fun canFetchFromTelegram(c: Context): Boolean = botToken(c).isNotBlank() || apiBase(c) != "https://api.telegram.org"

    // ------------------------------------------------------------------ تلاش‌های دانلود خودکار (با cooldown ماندگار)

    /** true = اجازهٔ تلاش (۶ ساعت از تلاش قبلی گذشته) و ثبت می‌شود. */
    fun tryMarkFetchAttempt(c: Context, packId: String): Boolean = synchronized(lock) {
        val p = prefs(c)
        val o = try { JSONObject(p.getString("fetch_attempts", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        val now = System.currentTimeMillis()
        if (now - o.optLong(packId, 0L) < 6 * 3600_000L) return false
        // پاک‌سازی ورودی‌های قدیمی
        val it = o.keys(); val old = ArrayList<String>()
        while (it.hasNext()) { val k = it.next(); if (now - o.optLong(k) > 24 * 3600_000L) old.add(k) }
        old.forEach { o.remove(it) }
        o.put(packId, now)
        p.edit().putString("fetch_attempts", o.toString()).apply()
        true
    }
    fun apiBase(c: Context): String = (prefs(c).getString("api_base", "") ?: "").ifBlank { "https://api.telegram.org" }.trimEnd('/')
    fun setApiBase(c: Context, v: String) = prefs(c).edit().putString("api_base", v.trim()).apply()

    /** نمایش متحرک (خاموش = همه ثابت). */
    fun animate(c: Context): Boolean = prefs(c).getBoolean("animate", true)
    fun setAnimate(c: Context, v: Boolean) { prefs(c).edit().putBoolean("animate", v).apply(); EmojiFontManager.version.incrementAndGet() }
    fun animateInPicker(c: Context): Boolean = prefs(c).getBoolean("animate_picker", true)
    fun setAnimateInPicker(c: Context, v: Boolean) = prefs(c).edit().putBoolean("animate_picker", v).apply()
    fun pauseOnPowerSave(c: Context): Boolean = prefs(c).getBoolean("pause_power_save", true)
    fun setPauseOnPowerSave(c: Context, v: Boolean) = prefs(c).edit().putBoolean("pause_power_save", v).apply()
    fun loopForever(c: Context): Boolean = prefs(c).getBoolean("loop", true)
    fun setLoopForever(c: Context, v: Boolean) { prefs(c).edit().putBoolean("loop", v).apply(); EmojiFontManager.version.incrementAndGet() }
    fun maxConcurrent(c: Context): Int = prefs(c).getInt("max_concurrent", 12).coerceIn(1, 60)
    fun setMaxConcurrent(c: Context, v: Int) = prefs(c).edit().putInt("max_concurrent", v).apply()
    /** اندازهٔ ایموجی سفارشی نسبت به اندازهٔ متن (درصد). */
    fun sizePercent(c: Context): Int = prefs(c).getInt("size_percent", 130).coerceIn(80, 250)
    fun setSizePercent(c: Context, v: Int) { prefs(c).edit().putInt("size_percent", v).apply(); EmojiFontManager.version.incrementAndGet() }
    /** دانلود خودکار پکی که در پیام دیگران دیده شده و در گوشی نیست (نیاز به توکن ربات). */
    fun autoFetch(c: Context): Boolean = prefs(c).getBoolean("auto_fetch", true)
    fun setAutoFetch(c: Context, v: Boolean) = prefs(c).edit().putBoolean("auto_fetch", v).apply()

    /** آدرس پوشهٔ پک‌ها در مخزن (خالی = پیش‌فرض). باید به «/» ختم شود و catalog.json داشته باشد. */
    fun repoBase(c: Context): String = (prefs(c).getString("repo_base", "") ?: "").trim()
    fun setRepoBase(c: Context, v: String) = prefs(c).edit().putString("repo_base", v.trim()).apply()

    /** دسته‌های ایموجی ثابتِ پنهان‌شده در انتخاب‌گر (اندیس دسته). */
    fun hiddenCategories(c: Context): Set<Int> =
        (prefs(c).getStringSet("hidden_cats", emptySet()) ?: emptySet()).mapNotNull { it.toIntOrNull() }.toSet()

    fun setCategoryHidden(c: Context, idx: Int, hidden: Boolean) {
        val set = HashSet(prefs(c).getStringSet("hidden_cats", emptySet()) ?: emptySet())
        if (hidden) set.add(idx.toString()) else set.remove(idx.toString())
        prefs(c).edit().putStringSet("hidden_cats", set).apply()
    }

    // ------------------------------------------------------------------ اخیرها

    fun recents(c: Context): List<String> = try {
        val a = JSONArray(prefs(c).getString("recents", "[]")); (0 until a.length()).map { a.getString(it) }
    } catch (_: Exception) { emptyList() }

    fun addRecent(c: Context, packId: String, index: Int) {
        val key = "$packId:$index"
        val l = recents(c).toMutableList(); l.remove(key); l.add(0, key)
        while (l.size > MAX_RECENTS) l.removeAt(l.size - 1)
        prefs(c).edit().putString("recents", JSONArray(l).toString()).apply()
    }

    fun clearRecents(c: Context) = prefs(c).edit().remove("recents").apply()
}

/**
 * قالب ذخیره در متن: «ایموجی جایگزین» + دنبالهٔ نویسه‌های نامرئی Tag یونیکد که «شناسهٔ پک:شماره» را می‌رساند.
 * در برنامه‌هایی که این سامانه را ندارند فقط ایموجی جایگزین دیده می‌شود (مثل ایموجی سفارشی تلگرام).
 */
object AnimEmojiToken {

    /**
     * [sticker] = true یعنی استیکر (نه ایموجی): داخل متن بزرگ رسم می‌شود و هنگام دانلود خودکارِ پکِ گم‌شده
     * به‌عنوان «استیکر» نصب می‌شود. نسخه‌های قدیمی برنامه این نوع را فقط به‌صورت ایموجی جایگزین می‌بینند.
     */
    class Ref(val packId: String, val index: Int, val sticker: Boolean = false)

    private val ID_RE = Regex("[a-z0-9_]{1,64}")
    private const val STICKER_SUFFIX = ":s"

    fun encode(fallback: String, ref: Ref): String {
        val fb = fallback.takeIf { f ->
            val s = EmojiText.segments(f)
            s.size == 1 && s[0].emoji
        } ?: "🙂"
        val sb = StringBuilder(fb)
        val payload = "${ref.packId}:${ref.index}" + if (ref.sticker) STICKER_SUFFIX else ""
        for (ch in payload) sb.appendCodePoint(0xE0000 + ch.code)
        return sb.toString()
    }

    /** اگر این بازهٔ ایموجی یک ایموجی/استیکر سفارشی است، مرجعش را می‌دهد. */
    fun decode(run: CharSequence): Ref? {
        var i = 0
        var payload: StringBuilder? = null
        while (i < run.length) {
            val cp = Character.codePointAt(run, i)
            i += Character.charCount(cp)
            if (cp in 0xE0020..0xE007E) {
                if (payload == null) payload = StringBuilder()
                payload.append((cp - 0xE0000).toChar())
            }
        }
        var p = payload?.toString() ?: return null
        val sticker = p.endsWith(STICKER_SUFFIX)
        if (sticker) p = p.substring(0, p.length - STICKER_SUFFIX.length)
        val k = p.lastIndexOf(':')
        if (k <= 0) return null
        val id = p.substring(0, k)
        val idx = p.substring(k + 1).toIntOrNull() ?: return null
        return if (ID_RE.matches(id)) Ref(id, idx, sticker) else null
    }
}
