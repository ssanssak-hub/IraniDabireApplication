package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Typeface
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * انبار فونت‌های دانلودشده — همیشه رمزنگاری‌شده (AES-256-GCM).
 *
 *  - فایل‌ها در noBackupFilesDir/secure_fonts ذخیره می‌شوند (نه در پشتیبان‌گیری خودکار؛ چون کلید Keystore
 *    هم هرگز پشتیبان‌گیری نمی‌شود و فایلِ بازیابی‌شده روی گوشی دیگر بی‌استفاده می‌بود).
 *  - نام فایل روی دیسک نام فونت نیست (هش است) و پسوند .dfe دارد؛ هیچ فایل TTF/OTF خامی ذخیره نمی‌شود.
 *  - کاربر هیچ راهی برای ویرایش یا خروجی‌گرفتن از این فونت‌ها ندارد؛ فقط «نصب»، «حذف» و «استفاده».
 *  - کلید نام‌ها بدون حساسیت به بزرگی/کوچکی حروف است ("Vazir.ttf" و "vazir.ttf" یکی‌اند).
 */
object SecureFontStore {

    class Entry(
        val name: String,
        val family: String,
        val revisionMilli: Long,
        val sha256: String,
        val size: Long,
        val installedAt: Long
    )

    private const val DIR = "secure_fonts"
    private const val INDEX = "index.json"

    private val lock = Any()
    private var index: LinkedHashMap<String, Entry>? = null
    private val typefaces = HashMap<String, Typeface>()

    private fun key(name: String): String = name.lowercase(Locale.ROOT)

    private fun dir(context: Context): File =
        File(context.applicationContext.noBackupFilesDir, DIR).apply { mkdirs() }

    private fun blobFile(context: Context, name: String): File =
        File(dir(context), FontMeta.sha256OfText("dabire-font:" + key(name)).take(32) + ".dfe")

    // ---------------------------------------------------------------- فهرست

    private fun loadIndex(context: Context): LinkedHashMap<String, Entry> {
        index?.let { return it }
        val map = LinkedHashMap<String, Entry>()
        try {
            val f = File(dir(context), INDEX)
            if (f.isFile) {
                val arr = JSONObject(f.readText(Charsets.UTF_8)).getJSONArray("fonts")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val name = o.getString("name")
                    map[key(name)] = Entry(
                        name = name,
                        family = o.optString("family", name),
                        revisionMilli = o.optLong("rev", 0L),
                        sha256 = o.optString("sha", ""),
                        size = o.optLong("size", 0L),
                        installedAt = o.optLong("at", 0L)
                    )
                }
            }
        } catch (_: Exception) {
            map.clear()
        }
        index = map
        return map
    }

    private fun saveIndex(context: Context, map: Map<String, Entry>) {
        val arr = JSONArray()
        for (e in map.values) {
            arr.put(
                JSONObject()
                    .put("name", e.name)
                    .put("family", e.family)
                    .put("rev", e.revisionMilli)
                    .put("sha", e.sha256)
                    .put("size", e.size)
                    .put("at", e.installedAt)
            )
        }
        val d = dir(context)
        val tmp = File(d, "$INDEX.tmp")
        tmp.writeText(JSONObject().put("fonts", arr).toString(), Charsets.UTF_8)
        val target = File(d, INDEX)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
    }

    // ---------------------------------------------------------------- پرس‌وجو

    fun list(context: Context): List<Entry> = synchronized(lock) {
        val map = loadIndex(context)
        // ورودی‌ای که فایلش نیست (مثلاً پاک‌شدن دستی) از فهرست حذف می‌شود
        val missing = map.entries.filter { !blobFile(context, it.value.name).isFile }.map { it.key }
        if (missing.isNotEmpty()) {
            for (k in missing) map.remove(k)
            try { saveIndex(context, map) } catch (_: Exception) { }
        }
        map.values.toList()
    }

    fun get(context: Context, name: String): Entry? = synchronized(lock) {
        val e = loadIndex(context)[key(name)] ?: return@synchronized null
        if (blobFile(context, e.name).isFile) e else null
    }

    fun has(context: Context, name: String): Boolean = get(context, name) != null

    // ---------------------------------------------------------------- نصب و حذف

    /**
     * بایت‌های فونتِ تأییدشده را رمزنگاری و جایگزین نسخهٔ قبلی می‌کند.
     * نوشتن اتمیک است: اگر وسط کار قطع شود، نسخهٔ قبلی سالم می‌ماند.
     */
    fun install(context: Context, name: String, bytes: ByteArray, info: FontMeta.Info): Entry = synchronized(lock) {
        val map = loadIndex(context)
        val blob = FontCrypto.encrypt(context, bytes, key(name))
        val target = blobFile(context, name)
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(blob)
        if (!tmp.renameTo(target)) {
            tmp.copyTo(target, overwrite = true)
            tmp.delete()
        }
        val entry = Entry(
            name = name,
            family = info.family,
            revisionMilli = info.revisionMilli,
            sha256 = FontMeta.sha256(bytes),
            size = bytes.size.toLong(),
            installedAt = System.currentTimeMillis()
        )
        map[key(name)] = entry
        saveIndex(context, map)
        typefaces.remove(key(name))
        entry
    }

    fun delete(context: Context, name: String): Boolean = synchronized(lock) {
        val map = loadIndex(context)
        val e = map.remove(key(name)) ?: return@synchronized false
        blobFile(context, e.name).delete()
        typefaces.remove(key(name))
        try { saveIndex(context, map) } catch (_: Exception) { }
        true
    }

    fun evict(name: String) {
        synchronized(lock) { typefaces.remove(key(name)) }
    }

    /**
     * آیا اندروید می‌تواند این بایت‌ها را به‌عنوان فونت باز کند؟ پیش از نصب صدا زده می‌شود تا
     * فایل ناسازگار هرگز جای نسخهٔ سالمِ قبلی را نگیرد.
     */
    fun canLoad(context: Context, bytes: ByteArray): Boolean {
        val tmp = try {
            File.createTempFile("fnt", ".tmp", context.applicationContext.cacheDir)
        } catch (_: Exception) {
            return false
        }
        return try {
            tmp.writeBytes(bytes)
            val tf = Typeface.createFromFile(tmp)
            tf != null && tf !== Typeface.DEFAULT
        } catch (_: Exception) {
            false
        } finally {
            tmp.delete()
        }
    }

    // ---------------------------------------------------------------- خواندن

    /** بایت‌های رمزگشایی‌شده (فقط در حافظه). در صورت خرابی، آن فونت حذف و استثنا پرتاب می‌شود. */
    fun readBytes(context: Context, name: String): ByteArray {
        val file = synchronized(lock) {
            val e = loadIndex(context)[key(name)] ?: throw IllegalStateException("font not installed")
            blobFile(context, e.name)
        }
        try {
            return FontCrypto.decrypt(context, file.readBytes(), key(name))
        } catch (e: Exception) {
            // فایل دست‌کاری‌شده یا کلید گم‌شده: فونتِ غیرقابل‌استفاده را پاک می‌کنیم تا برنامه به فونت‌های داخلی برگردد.
            delete(context, name)
            throw IllegalStateException("font decrypt failed", e)
        }
    }

    /**
     * Typeface را از نسخهٔ رمزگشایی‌شده می‌سازد. اندروید فقط از روی فایل می‌تواند Typeface بسازد؛ بنابراین
     * یک فایل موقتِ چند میلی‌ثانیه‌ای در کش خصوصی برنامه نوشته و بلافاصله پاک می‌شود
     * (Typeface خودش فایل را در حافظه map کرده و بعد از پاک‌شدن هم سالم می‌ماند).
     */
    fun typeface(context: Context, name: String): Typeface? {
        synchronized(lock) { typefaces[key(name)]?.let { return it } }
        val bytes = try { readBytes(context, name) } catch (_: Exception) { return null }
        val tmp = try {
            File.createTempFile("fnt", ".tmp", context.applicationContext.cacheDir)
        } catch (_: Exception) {
            return null
        }
        try {
            tmp.writeBytes(bytes)
            val tf = Typeface.createFromFile(tmp)
            if (tf == null || tf === Typeface.DEFAULT) return null
            synchronized(lock) { typefaces[key(name)] = tf }
            return tf
        } catch (_: Exception) {
            return null
        } finally {
            tmp.delete()
        }
    }
}
