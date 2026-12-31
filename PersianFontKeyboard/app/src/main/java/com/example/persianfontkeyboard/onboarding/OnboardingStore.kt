package com.example.persianfontkeyboard.onboarding

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.security.MessageDigest

/** یک پیام تور برای یک آیتم (کلید = نام منبع آیتم مثل nav_text_settings، یا کلید دکمه‌های همین بخش). */
data class TourEntry(
    val key: String,
    val title: String,
    val text: String,
    val icon: String = ""
)

/** فایل تور از کجا آمده: همراه برنامه (داخل APK) یا دانلودشده از مخزن. */
enum class TourSource { BUNDLED, DOWNLOADED }

/**
 * فایل تور پس از خواندن؛ [raw] متن خام JSON است (برای مقایسه و نصب).
 *
 * [fileId] شناسهٔ ثابت فایل، [revisionId] شناسهٔ یکتای هر ویرایش (با هر تغییر عوض می‌شود) و
 * [contentHash] هش محتوای معنایی است؛ هر سه را اسکریپت `onboarding_manifest.py` می‌سازد.
 */
class TourFile(
    val version: Int,
    val updated: String,
    val notes: String,
    val entries: Map<String, TourEntry>,
    val raw: String,
    val fileId: String = "",
    val revisionId: String = "",
    val contentHash: String = "",
    val source: TourSource = TourSource.DOWNLOADED
) {
    /** SHA-256 بایت‌های فایل (برای سنجش سلامت دانلود). */
    val fileHash: String by lazy { OnboardingStore.sha256Hex(raw) }
}

/**
 * فایل تور آموزشی (onboarding.json).
 *
 * دو منبع دارد:
 *  ۱) **نسخهٔ داخلی** همراه خود برنامه (assets/onboarding/onboarding.json)؛ همیشه هست و تور بدون
 *     هیچ دانلودی از همان لحظهٔ نصب کار می‌کند.
 *  ۲) **نسخهٔ دانلودشده** از مخزن عمومی گیت‌هاب که در حافظهٔ خصوصی برنامه
 *     (files/onboarding/onboarding.json) نگه داشته می‌شود.
 * فایل فعال، نسخهٔ دانلودشده است اگر سالم باشد و شمارهٔ نسخه‌اش کمتر از نسخهٔ داخلی نباشد
 * (بعد از بروزرسانی برنامه، نسخهٔ داخلیِ جدیدتر خودبه‌خود از دانلودیِ قدیمی جلو می‌افتد).
 *
 * ساختار فایل (هر پیام = یک آیتم با نام و متن):
 *   { "schema": 2, "file_id": "...", "revision_id": "...", "version": 3, "content_hash": "...",
 *     "updated": "...", "notes": "...",
 *     "tours": [ { "item": "nav_text_settings", "title": "...", "icon": "🎨", "text": "..." } ] }
 * «item» می‌تواند نام منبع آیتم (nav_text_settings یا فقط text_settings) یا همان عنوانی باشد که
 * در منو دیده می‌شود (مثل «تنظیمات متن»).
 */
object OnboardingStore {

    const val FILE_NAME = "onboarding.json"
    private const val DIR = "onboarding"

    /** مسیر نسخهٔ داخلی در assets؛ همان فایلی که CI به مخزن دانلود هم می‌فرستد. */
    private const val ASSET_PATH_FA = "onboarding/onboarding.json"
    private const val ASSET_PATH_EN = "onboarding/onboarding_en.json"
    private val ASSET_PATH: String
        get() = if (AppLang.isEnglish) ASSET_PATH_EN else ASSET_PATH_FA
    private const val MAX_TITLE = 80
    const val MAX_TEXT = 1000
    private const val MAX_ICON = 8
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    @Volatile
    private var menuCache: Map<String, String>? = null

    @Volatile
    private var fileCache: Pair<String, TourFile>? = null

    @Volatile
    private var bundledCache: TourFile? = null

    // ------------------------------------------------------------ آیتم‌های منوی اصلی

    /** نام منبع هر آیتم منوی اصلی ← عنوان آن (از drawer_menu.xml خوانده می‌شود). */
    fun menuTitles(ctx: Context): Map<String, String> {
        menuCache?.let { return it }
        val out = LinkedHashMap<String, String>()
        try {
            val res = AppLang.wrap(ctx.applicationContext).resources
            val p = res.getXml(R.menu.drawer_menu)
            try {
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    if (ev == XmlPullParser.START_TAG && p.name == "item") {
                        val idRes = p.getAttributeResourceValue(ANDROID_NS, "id", 0)
                        if (idRes != 0) {
                            val name = res.getResourceEntryName(idRes)
                            val tRes = p.getAttributeResourceValue(ANDROID_NS, "title", 0)
                            val title = if (tRes != 0) {
                                res.getString(tRes)
                            } else {
                                p.getAttributeValue(ANDROID_NS, "title") ?: ""
                            }
                            out[name] = title
                        }
                    }
                    ev = p.next()
                }
            } finally {
                p.close()
            }
        } catch (_: Exception) {
        }
        if (out.isNotEmpty()) menuCache = out
        return out
    }

    fun titleOfKey(ctx: Context, key: String): String = menuTitles(ctx)[key] ?: key

    /** برای مقایسهٔ نام‌ها: فاصله، نیم‌فاصله، خط‌تیره و علامت‌ها حذف و «ي/ك» عربی یکی می‌شود. */
    fun norm(s: String): String {
        val sb = StringBuilder()
        for (c in s.trim()) {
            when {
                c == 'ي' -> sb.append('ی')
                c == 'ك' -> sb.append('ک')
                c.isLetterOrDigit() -> sb.append(c.lowercaseChar())
            }
        }
        return sb.toString()
    }

    /** نام وارد‌شده در فایل ← کلید آیتم (نام منبع، با/بی «nav_»، یا عنوان نمایش‌داده‌شده در منو). */
    fun resolveKey(ctx: Context, raw: String): String {
        val r = raw.trim()
        if (r.isEmpty()) return ""
        val menu = menuTitles(ctx)
        if (menu.containsKey(r)) return r
        if (menu.containsKey("nav_$r")) return "nav_$r"
        val n = norm(r)
        for ((id, title) in menu) {
            if (norm(title) == n || norm(id) == n) return id
        }
        return r
    }

    // ------------------------------------------------------------ خواندن و ذخیره

    fun file(ctx: Context): File = File(File(ctx.applicationContext.filesDir, DIR), FILE_NAME)

    /** SHA-256 متن (به‌صورت UTF-8) با رقم‌های کوچک هگز. */
    fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** فایل را می‌خواند؛ اگر ساختارش نامعتبر باشد [IllegalArgumentException]. */
    fun parse(ctx: Context, raw: String, source: TourSource = TourSource.DOWNLOADED): TourFile {
        val text = raw.removePrefix("\uFEFF")
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("ساختار JSON فایل درست نیست")
        }
        val arr = root.optJSONArray("tours")
            ?: throw IllegalArgumentException("بخش «tours» در فایل نیست")
        val map = LinkedHashMap<String, TourEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.optBoolean("enabled", true)) continue
            val item = o.optString("item").trim()
            val body = o.optString("text").trim()
            if (item.isEmpty() || body.isEmpty()) continue
            val key = resolveKey(ctx, item)
            if (key.isEmpty()) continue
            val title = o.optString("title").trim().ifEmpty { menuTitles(ctx)[key] ?: item }
            map[key] = TourEntry(
                key = key,
                title = title.take(MAX_TITLE),
                text = body.take(MAX_TEXT),
                icon = o.optString("icon").trim().take(MAX_ICON)
            )
        }
        if (map.isEmpty()) throw IllegalArgumentException("هیچ پیام معتبری در فایل نیست")
        return TourFile(
            version = root.optInt("version", 1),
            updated = root.optString("updated").trim(),
            notes = root.optString("notes").trim(),
            entries = map,
            raw = text,
            fileId = root.optString("file_id").trim(),
            revisionId = root.optString("revision_id").trim(),
            contentHash = root.optString("content_hash").trim(),
            source = source
        )
    }

    /** نسخهٔ داخلی همراه برنامه (یا null اگر به‌هر دلیل در APK نبود/خراب بود). */
    fun loadBundled(ctx: Context): TourFile? {
        bundledCache?.let { return it }
        return try {
            val text = ctx.applicationContext.assets.open(ASSET_PATH).use {
                it.readBytes().toString(Charsets.UTF_8)
            }
            val tf = parse(ctx, text, TourSource.BUNDLED)
            bundledCache = tf
            tf
        } catch (_: Exception) {
            null
        }
    }

    /** نسخهٔ دانلودشده (یا null اگر نیست/خراب است). */
    fun loadDownloaded(ctx: Context): TourFile? {
        val f = file(ctx)
        if (!f.isFile) {
            fileCache = null
            return null
        }
        val stamp = "${f.lastModified()}:${f.length()}"
        fileCache?.let { if (it.first == stamp) return it.second }
        return try {
            val tf = parse(ctx, f.readText(Charsets.UTF_8), TourSource.DOWNLOADED)
            fileCache = stamp to tf
            tf
        } catch (_: Exception) {
            null
        }
    }

    /**
     * فایل فعال تور: نسخهٔ دانلودشده اگر سالم و دست‌کم هم‌نسخهٔ نسخهٔ داخلی باشد، وگرنه نسخهٔ داخلی.
     * (null فقط وقتی است که هر دو در دسترس نباشند.)
     */
    fun load(ctx: Context): TourFile? {
        val bundled = loadBundled(ctx)
        // نسخهٔ انگلیسی فقط از فایل داخلی برنامه می‌آید (فایل مخزن فارسی است)
        if (AppLang.isEnglish) return bundled
        val downloaded = loadDownloaded(ctx)
        return when {
            downloaded == null -> bundled
            bundled == null -> downloaded
            downloaded.version >= bundled.version -> downloaded
            else -> bundled
        }
    }

    /** تور فایلی برای کار دارد؟ (با وجود نسخهٔ داخلی، عملاً همیشه بله.) */
    fun isInstalled(ctx: Context): Boolean = load(ctx) != null

    /** کاربر نسخه‌ای از مخزن دانلود کرده و در حال استفاده است؟ */
    fun hasDownloaded(ctx: Context): Boolean = load(ctx)?.source == TourSource.DOWNLOADED

    /** در مخزن نسخهٔ تازه‌تری (یا همان نسخه با شناسهٔ متفاوت) دیده شده که هنوز نصب نشده؟ */
    fun updateAvailable(ctx: Context): Boolean {
        if (AppLang.isEnglish) return false // مخزن فقط فایل فارسی دارد
        val l = load(ctx) ?: return false
        val rv = OnboardingSettings.remoteVersion(ctx)
        if (rv == 0) return false
        if (rv > l.version) return true
        val rid = OnboardingSettings.remoteRevisionId(ctx)
        return rv == l.version && rid.isNotEmpty() && l.revisionId.isNotEmpty() && rid != l.revisionId
    }

    /**
     * متن خام را اعتبارسنجی و به‌صورت اتمی به‌عنوان نسخهٔ دانلودشده ذخیره می‌کند.
     * [auto] یعنی نصب را بروزرسانی خودکار انجام داده (برای نمایش در «اطلاعات نسخه»).
     */
    fun install(ctx: Context, raw: String, auto: Boolean = false): TourFile {
        val tf = parse(ctx, raw, TourSource.DOWNLOADED)
        val dir = File(ctx.applicationContext.filesDir, DIR)
        if (!dir.exists()) dir.mkdirs()
        val tmp = File(dir, "$FILE_NAME.tmp")
        tmp.writeText(tf.raw, Charsets.UTF_8)
        val dst = file(ctx)
        if (dst.exists()) dst.delete()
        if (!tmp.renameTo(dst)) {
            dst.writeText(tf.raw, Charsets.UTF_8)
            tmp.delete()
        }
        fileCache = null
        OnboardingSettings.noteInstalled(ctx, tf.version, auto)
        return tf
    }

    /** نسخهٔ دانلودشده را پاک می‌کند؛ تور به نسخهٔ داخلی برمی‌گردد (خاموش نمی‌شود). */
    fun delete(ctx: Context) {
        try {
            file(ctx).delete()
        } catch (_: Exception) {
        }
        fileCache = null
    }

    // ------------------------------------------------------------ پیام نهایی (فایل + ویرایش کاربر)

    /** پیام نهایی یک آیتم: متن فایل، با ویرایش کاربر روی آن؛ یا پیام سفارشی کاربر. */
    fun effectiveEntry(ctx: Context, key: String): TourEntry? {
        val base = load(ctx)?.entries?.get(key)
        val ov = OnboardingSettings.override(ctx, key)
        val entry = when {
            ov != null && (base != null || ov.custom) -> TourEntry(
                key = key,
                title = ov.title.ifBlank { base?.title ?: titleOfKey(ctx, key) },
                text = ov.text.ifBlank { base?.text ?: "" },
                icon = base?.icon ?: ""
            )
            else -> base
        }
        return if (entry != null && entry.text.isNotBlank()) entry else null
    }

    /** همهٔ پیام‌ها: اول پیام‌های فایل، بعد پیام‌های سفارشی کاربر. */
    fun allEntries(ctx: Context): List<TourEntry> {
        val out = ArrayList<TourEntry>()
        val seen = HashSet<String>()
        load(ctx)?.entries?.keys?.forEach { k ->
            effectiveEntry(ctx, k)?.let {
                out.add(it)
                seen.add(k)
            }
        }
        for ((k, ov) in OnboardingSettings.allOverrides(ctx)) {
            if (ov.custom && k !in seen) effectiveEntry(ctx, k)?.let { out.add(it) }
        }
        return out
    }
}
