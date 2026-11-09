package com.example.persianfontkeyboard.onboarding

import android.content.Context
import com.example.persianfontkeyboard.R
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File

/** یک پیام تور برای یک آیتم (کلید = نام منبع آیتم مثل nav_text_settings، یا کلید دکمه‌های همین بخش). */
data class TourEntry(
    val key: String,
    val title: String,
    val text: String,
    val icon: String = ""
)

/** فایل تور پس از خواندن؛ [raw] متن خام JSON است (برای مقایسهٔ نسخه). */
class TourFile(
    val version: Int,
    val updated: String,
    val notes: String,
    val entries: Map<String, TourEntry>,
    val raw: String
)

/**
 * فایل تور آموزشی (onboarding.json).
 *
 * این فایل داخل APK نیست؛ از مخزن عمومی گیت‌هاب دانلود و در حافظهٔ خصوصی برنامه
 * (files/onboarding/onboarding.json) نگه داشته می‌شود. تا دانلود نشود، تور فعال نمی‌شود.
 *
 * ساختار فایل (هر پیام = یک آیتم با نام و متن):
 *   { "version": 1, "updated": "...", "notes": "...",
 *     "tours": [ { "item": "nav_text_settings", "title": "...", "icon": "🎨", "text": "..." } ] }
 * «item» می‌تواند نام منبع آیتم (nav_text_settings یا فقط text_settings) یا همان عنوانی باشد که
 * در منو دیده می‌شود (مثل «تنظیمات متن»).
 */
object OnboardingStore {

    const val FILE_NAME = "onboarding.json"
    private const val DIR = "onboarding"
    private const val MAX_TITLE = 80
    const val MAX_TEXT = 1000
    private const val MAX_ICON = 8
    private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"

    @Volatile
    private var menuCache: Map<String, String>? = null

    @Volatile
    private var fileCache: Pair<String, TourFile>? = null

    // ------------------------------------------------------------ آیتم‌های منوی اصلی

    /** نام منبع هر آیتم منوی اصلی ← عنوان آن (از drawer_menu.xml خوانده می‌شود). */
    fun menuTitles(ctx: Context): Map<String, String> {
        menuCache?.let { return it }
        val out = LinkedHashMap<String, String>()
        try {
            val res = ctx.applicationContext.resources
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

    /** فایل را می‌خواند؛ اگر ساختارش نامعتبر باشد [IllegalArgumentException]. */
    fun parse(ctx: Context, raw: String): TourFile {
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
            raw = text
        )
    }

    /** فایل دانلودشده (یا null اگر نیست/خراب است). */
    fun load(ctx: Context): TourFile? {
        val f = file(ctx)
        if (!f.isFile) {
            fileCache = null
            return null
        }
        val stamp = "${f.lastModified()}:${f.length()}"
        fileCache?.let { if (it.first == stamp) return it.second }
        return try {
            val tf = parse(ctx, f.readText(Charsets.UTF_8))
            fileCache = stamp to tf
            tf
        } catch (_: Exception) {
            null
        }
    }

    fun isInstalled(ctx: Context): Boolean = load(ctx) != null

    /** متن خام را اعتبارسنجی و به‌صورت اتمی ذخیره می‌کند. */
    fun install(ctx: Context, raw: String): TourFile {
        val tf = parse(ctx, raw)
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
        return tf
    }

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
