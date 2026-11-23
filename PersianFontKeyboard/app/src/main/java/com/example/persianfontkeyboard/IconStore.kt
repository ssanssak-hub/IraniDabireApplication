package com.example.persianfontkeyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.max

/**
 * آیکون‌های دانلود/وارد‌شده روی گوشی: filesDir/app_icons_dl/<id>.png + index.json
 * (همه PNG ۵۱۲×۵۱۲ کم‌حجم؛ بعد از پردازش [IconProcessor]).
 */
object IconStore {

    class Local(
        val id: String,
        val title: String,
        val file: String,
        val version: Int,
        /** امضای محتوا در مخزن (sha256 یا git:blob) برای تشخیص نسخهٔ جدید. */
        val sig: String,
        val remoteFile: String,
        val packId: String,
        val packSig: String,
        /** online | zip | file */
        val source: String,
        val bytes: Long,
        val installedAt: Long
    )

    private const val DIR = "app_icons_dl"
    private const val INDEX = "index.json"
    private val lock = Any()
    @Volatile private var cache: List<Local>? = null

    private val thumbs = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 16).toInt().coerceAtLeast(2 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun dir(ctx: Context): File = File(ctx.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun file(ctx: Context, l: Local): File = File(dir(ctx), l.file)

    // ---------------------------------------------------------------- نام

    /** همان قاعدهٔ build_icons_manifest.py: نام بدون پسوند، حروف کوچک، غیر از حرف/عدد/-/_ ← «_». */
    fun safeId(name: String): String {
        var n = name.replace('\\', '/').substringAfterLast('/')
        val dot = n.lastIndexOf('.')
        if (dot > 0) n = n.substring(0, dot)
        val sb = StringBuilder()
        for (c in n.trim()) sb.append(if (c.isLetterOrDigit() || c == '-' || c == '_') c else '_')
        var s = sb.toString().trim('_')
        if (s.isEmpty()) s = "icon"
        return s.take(60).lowercase(Locale.ROOT)
    }

    fun uniqueId(base: String, used: MutableSet<String>): String {
        if (used.add(base)) return base
        var n = 2
        while (!used.add("${base}_$n")) n++
        return "${base}_$n"
    }

    fun sha256Hex(b: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------- فهرست

    fun list(ctx: Context, force: Boolean = false): List<Local> {
        if (!force) cache?.let { return it }
        synchronized(lock) {
            if (!force) cache?.let { return it }
            val out = ArrayList<Local>()
            try {
                val f = File(dir(ctx), INDEX)
                if (f.isFile) {
                    val arr = JSONObject(f.readText(Charsets.UTF_8)).optJSONArray("icons") ?: JSONArray()
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val id = o.optString("id")
                        val file = o.optString("file")
                        if (id.isEmpty() || file.isEmpty() || file.contains('/') || file.contains("..")) continue
                        if (!File(dir(ctx), file).isFile) continue
                        out += Local(
                            id, o.optString("title", id), file, o.optInt("version", 1), o.optString("sig"),
                            o.optString("remote_file"), o.optString("pack_id"), o.optString("pack_sig"),
                            o.optString("source", "online"), o.optLong("bytes"), o.optLong("installed_at")
                        )
                    }
                }
            } catch (_: Exception) {
            }
            val sorted = out.sortedBy { it.id }
            cache = sorted
            return sorted
        }
    }

    fun get(ctx: Context, id: String): Local? = list(ctx).firstOrNull { it.id == id }

    private fun writeIndex(ctx: Context, items: List<Local>) {
        val arr = JSONArray()
        for (l in items) {
            arr.put(
                JSONObject().put("id", l.id).put("title", l.title).put("file", l.file).put("version", l.version)
                    .put("sig", l.sig).put("remote_file", l.remoteFile).put("pack_id", l.packId)
                    .put("pack_sig", l.packSig).put("source", l.source).put("bytes", l.bytes)
                    .put("installed_at", l.installedAt)
            )
        }
        val f = File(dir(ctx), INDEX)
        val tmp = File(dir(ctx), "$INDEX.tmp")
        tmp.writeText(JSONObject().put("schema", 1).put("icons", arr).toString(), Charsets.UTF_8)
        if (!tmp.renameTo(f)) {
            f.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    /** آیکون را (جایگزین هم‌نام) ذخیره می‌کند. */
    fun save(
        ctx: Context, id: String, title: String, png: ByteArray, version: Int, sig: String,
        remoteFile: String, packId: String, packSig: String, source: String
    ): Local {
        synchronized(lock) {
            val name = "$id.png"
            val target = File(dir(ctx), name)
            val tmp = File(dir(ctx), "$name.tmp")
            tmp.writeBytes(png)
            if (!tmp.renameTo(target)) {
                target.writeBytes(png)
                tmp.delete()
            }
            val l = Local(id, title.ifBlank { id }, name, version, sig, remoteFile, packId, packSig, source, png.size.toLong(), System.currentTimeMillis())
            val items = list(ctx, force = true).filter { it.id != id } + l
            writeIndex(ctx, items.sortedBy { it.id })
            cache = null
            thumbs.evictAll()
            return l
        }
    }

    fun delete(ctx: Context, id: String) {
        synchronized(lock) {
            val items = list(ctx, force = true)
            items.firstOrNull { it.id == id }?.let { File(dir(ctx), it.file).delete() }
            writeIndex(ctx, items.filter { it.id != id })
            cache = null
            thumbs.evictAll()
        }
    }

    // ---------------------------------------------------------------- تصویر

    fun cachedThumb(l: Local, px: Int): Bitmap? = thumbs.get(key(l, px))

    fun thumb(ctx: Context, l: Local, px: Int): Bitmap? {
        val k = key(l, px)
        thumbs.get(k)?.let { return it }
        val f = file(ctx, l)
        val bmp = try {
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, b)
            var sample = 1
            while (max(b.outWidth, b.outHeight) / (sample * 2) >= px) sample *= 2
            BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Throwable) {
            null
        } ?: return null
        thumbs.put(k, bmp)
        return bmp
    }

    private fun key(l: Local, px: Int) = "${l.id}:${l.version}:${l.sig.takeLast(8)}:${l.installedAt}@$px"

    // ---------------------------------------------------------------- تنظیمات

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences("app_icon_dl", Context.MODE_PRIVATE)

    fun autoUpdate(ctx: Context): Boolean = prefs(ctx).getBoolean("auto_update", true)
    fun setAutoUpdate(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("auto_update", on).apply() }
}
