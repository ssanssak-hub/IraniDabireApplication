package com.example.persianfontkeyboard

import android.content.Context
import android.net.Uri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipInputStream

/**
 * افزودن پک ایموجی سفارشی:
 *  ۱) از تلگرام، دقیقاً همان قالب‌ها: TGS (لاتی gzip)، WEBM (ویدیوی شفاف) و WEBP. چون تلگرام فایل پک را فقط
 *     از طریق Bot API می‌دهد، کاربر یک بار توکن رباتِ خودش (از @BotFather) را در «سامانه شکلک‌ها» می‌گذارد.
 *     ورودی می‌تواند لینک t.me/addemoji/NAME، t.me/addstickers/NAME، tg://addemoji?set=NAME یا خود NAME باشد.
 *  ۲) از فایل: TGS، لاتی JSON، WebP (ثابت/متحرک)، GIF، APNG/PNG، JPG، WEBM/MP4 و ZIP (چند فایل = یک پک).
 *
 * ویدیوهای WEBM/MP4 هنگام افزودن با FFmpeg به WebP متحرکِ شفاف تبدیل می‌شوند تا روی همهٔ گوشی‌ها
 * (و داخل متن) رسم شوند.
 */
object AnimEmojiImporter {

    sealed class Result {
        class Ok(val pack: AnimEmojiStore.Pack, val skipped: Int) : Result()
        class Fail(val message: String) : Result()
    }

    private const val MAX_FILE = 8L * 1024 * 1024
    private const val MAX_TOTAL = 80L * 1024 * 1024
    /** سقف JSON بازشدهٔ Lottie/TGS (تلگرام خودش خیلی کمتر مجاز می‌داند). */
    const val MAX_LOTTIE_JSON = 3L * 1024 * 1024
    private const val MAX_ITEMS = 250

    // ------------------------------------------------------------------ تلگرام

    fun parseSetName(input: String): String? {
        val s = input.trim()
        val m = Regex("(?:addemoji|addstickers)[/=?]+(?:set=)?([A-Za-z0-9_]{1,64})").find(s)
            ?: Regex("^@?([A-Za-z0-9_]{1,64})$").find(s)
        return m?.groupValues?.get(1)
    }

    fun importTelegram(c: Context, input: String, kind: String = AnimEmojiStore.KIND_EMOJI, progress: (Int, Int) -> Unit): Result {
        val app = c.applicationContext
        val name = parseSetName(input)
            ?: return Result.Fail(AppLang.t("لینک یا نام پک درست نیست. نمونه: https://t.me/addemoji/نام_پک", "The pack link or name isn't valid. Example: https://t.me/addemoji/PACK_NAME"))
        var token = AnimEmojiStore.botToken(app)
        if (token.isBlank()) {
            // آدرس API سفارشی (سرور مرکزی که توکن را خودش دارد) بدون توکن کاربر هم کار می‌کند
            if (!AnimEmojiStore.canFetchFromTelegram(app)) {
                return Result.Fail(AppLang.t("برای گرفتن پک از تلگرام، توکن ربات را در تنظیمات «سامانه شکلک‌ها» وارد کنید (از @BotFather).", "To get a pack from Telegram, enter your bot token in the “Emoji system” settings (from @BotFather)."))
            }
            token = "public"
        }
        val base = "${AnimEmojiStore.apiBase(app)}/bot$token"
        return try {
            val set = JSONObject(String(http("$base/getStickerSet?name=${URLEncoder.encode(name, "UTF-8")}", 2L * 1024 * 1024), Charsets.UTF_8))
            if (!set.optBoolean("ok")) {
                return Result.Fail(AppLang.t("تلگرام پک را نداد: ", "Telegram didn't return the pack: ") + set.optString("description", ""))
            }
            val res = set.getJSONObject("result")
            val stickers = res.getJSONArray("stickers")
            val total = minOf(stickers.length(), MAX_ITEMS)
            val tmp = File(AnimEmojiStore.root(app), ".tmp_${System.nanoTime()}").apply { mkdirs() }
            val pool = Executors.newFixedThreadPool(4)
            val done = java.util.concurrent.atomic.AtomicInteger(0)
            try {
                val jobs = (0 until total).map { i ->
                    Callable<AnimEmojiStore.Item?> {
                        val st = stickers.getJSONObject(i)
                        val fid = st.getString("file_id")
                        val info = JSONObject(String(http("$base/getFile?file_id=${URLEncoder.encode(fid, "UTF-8")}", 1024 * 1024), Charsets.UTF_8))
                        val path = info.getJSONObject("result").getString("file_path")
                        val bytes = http("${AnimEmojiStore.apiBase(app)}/file/bot$token/$path", MAX_FILE)
                        val item = saveItem(tmp, i, bytes, path.substringAfterLast('/'), st.optString("emoji", "🙂"))
                        progress(done.incrementAndGet(), total)
                        item
                    }
                }
                val items = pool.invokeAll(jobs).mapNotNull { f -> try { f.get() } catch (_: Exception) { null } }
                if (items.isEmpty()) { tmp.deleteRecursively(); return Result.Fail(AppLang.t("هیچ ایموجی‌ای از پک گرفته نشد", "No emoji could be fetched from the pack")) }
                val pack = AnimEmojiStore.Pack(AnimEmojiStore.normalizeId(name), res.optString("title", name), "telegram", items.sortedBy { it.index }, System.currentTimeMillis(), true, "", kind)
                AnimEmojiStore.commit(app, tmp, pack)
                Result.Ok(pack, total - items.size)
            } finally {
                pool.shutdownNow()
                if (tmp.exists()) tmp.deleteRecursively()
            }
        } catch (e: Exception) {
            Result.Fail(AppLang.t("اتصال به تلگرام ناموفق بود (اینترنت/فیلترشکن یا توکن را بررسی کنید): ", "Couldn't connect to Telegram (check your internet/VPN or the token): ") + redact(e.message ?: "", token))
        }
    }

    /** توکن را از هر متنی (پیام خطا، لاگ) پاک می‌کند: هم خود توکن، هم هر الگوی bot<عدد>:<کلید>. */
    fun redact(msg: String, token: String = ""): String {
        var s = msg
        if (token.length > 8) s = s.replace(token, "***")
        return s.replace(Regex("bot\\d+:[A-Za-z0-9_-]+"), "bot***")
    }

    // ------------------------------------------------------------------ فایل

    fun importFiles(c: Context, uris: List<Uri>, title: String, kind: String = AnimEmojiStore.KIND_EMOJI, progress: (Int, Int) -> Unit): Result {
        val app = c.applicationContext
        val blobs = ArrayList<Pair<String, ByteArray>>()
        var meta: JSONObject? = null
        try {
            for (u in uris) {
                val name = FontManager.queryDisplayName(app, u) ?: "file"
                val bytes = app.contentResolver.openInputStream(u)?.use { readLimited(it, 40L * 1024 * 1024) } ?: continue
                if (blobs.sumOf { it.second.size.toLong() } + bytes.size > MAX_TOTAL) break
                if (kindOf(bytes, name) == "zip") {
                    val (list, m) = unzip(bytes)
                    blobs.addAll(list.take(MAX_ITEMS - blobs.size))
                    if (m != null && meta == null) meta = m
                } else if (blobs.size < MAX_ITEMS) blobs.add(name to bytes)
            }
        } catch (e: Exception) {
            return Result.Fail(AppLang.t("خواندن فایل‌ها ممکن نشد", "Reading the files wasn't possible"))
        }
        val finalTitle = title.ifBlank { meta?.optString("title").orEmpty() }
        return importBlobs(app, blobs, "local_" + System.currentTimeMillis().toString(36), finalTitle, "local", "", meta, kind, progress)
    }

    /** پک مخزن (ZIP): فایل‌های ایموجی و در صورت وجود pack.json (عنوان و ایموجی جایگزین). شناسه همان نام پک است. */
    fun importZip(c: Context, bytes: ByteArray, id: String, title: String, source: String, tag: String, kind: String = AnimEmojiStore.KIND_EMOJI, progress: (Int, Int) -> Unit): Result {
        val (list, meta) = try { unzip(bytes) } catch (_: Exception) { return Result.Fail(AppLang.t("فایل ZIP پک خراب است", "The pack ZIP is damaged")) }
        return importBlobs(c.applicationContext, list, AnimEmojiStore.normalizeId(id), meta?.optString("title").orEmpty().ifBlank { title }, source, tag, meta, kind, progress)
    }

    /** برای اشتراک‌گذاری: پک را با pack.json و فایل‌هایش ZIP می‌کند. */
    fun exportZip(c: Context, pack: AnimEmojiStore.Pack, out: File) {
        java.util.zip.ZipOutputStream(out.outputStream().buffered()).use { z ->
            val items = org.json.JSONArray()
            for (i in pack.items) {
                items.put(JSONObject().put("file", i.file).put("emoji", i.emoji))
                z.putNextEntry(java.util.zip.ZipEntry(i.file))
                z.write(AnimEmojiStore.fileOf(c, pack, i).readBytes())
                z.closeEntry()
            }
            z.putNextEntry(java.util.zip.ZipEntry("pack.json"))
            z.write(JSONObject().put("id", pack.id).put("title", pack.title).put("items", items).toString().toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
    }

    private fun unzip(bytes: ByteArray): Pair<List<Pair<String, ByteArray>>, JSONObject?> {
        val blobs = ArrayList<Pair<String, ByteArray>>()
        var meta: JSONObject? = null
        var total = 0L
        ZipInputStream(bytes.inputStream()).use { zin ->
            var e = zin.nextEntry
            while (e != null && blobs.size < MAX_ITEMS && total < MAX_TOTAL) {
                val n = e.name.substringAfterLast('/')
                if (!e.isDirectory && !n.startsWith(".")) {
                    val data = runCatching { readLimited(zin, MAX_FILE) }.getOrNull()
                    if (data != null) {
                        total += data.size
                        if (n.equals("pack.json", true)) meta = runCatching { JSONObject(String(data, Charsets.UTF_8)) }.getOrNull()
                        else blobs.add(n to data)
                    }
                }
                e = zin.nextEntry
            }
        }
        return blobs to meta
    }

    internal fun importBlobs(
        app: Context, blobs: List<Pair<String, ByteArray>>, id: String, title: String, source: String, tag: String,
        meta: JSONObject?, kind: String = AnimEmojiStore.KIND_EMOJI, progress: (Int, Int) -> Unit
    ): Result {
        if (blobs.isEmpty()) return Result.Fail(AppLang.t("فایلی انتخاب نشد", "No file was chosen"))
        val emojiByFile = HashMap<String, String>()
        val order = ArrayList<String>()
        meta?.optJSONArray("items")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val f = o.optString("file"); if (f.isBlank()) continue
                order.add(f); emojiByFile[f] = o.optString("emoji", "🙂")
            }
        }
        val sorted = if (order.isNotEmpty()) blobs.sortedBy { val k = order.indexOf(it.first); if (k < 0) Int.MAX_VALUE else k }
        else blobs.sortedBy { it.first.lowercase(Locale.ROOT) }
        val tmp = File(AnimEmojiStore.root(app), ".tmp_${System.nanoTime()}").apply { mkdirs() }
        val items = ArrayList<AnimEmojiStore.Item>()
        for ((i, b) in sorted.withIndex()) {
            saveItem(tmp, i, b.second, b.first, emojiByFile[b.first] ?: "🙂")?.let { items.add(it) }
            progress(i + 1, sorted.size)
        }
        if (items.isEmpty()) {
            tmp.deleteRecursively()
            return Result.Fail(AppLang.t("هیچ‌کدام از فایل‌ها قالب پشتیبانی‌شده نبود (TGS، JSON، WebP، GIF، PNG، JPG، WEBM، MP4، ZIP)", "None of the files was a supported format (TGS, JSON, WebP, GIF, PNG, JPG, WEBM, MP4, ZIP)"))
        }
        val pack = AnimEmojiStore.Pack(id, title.ifBlank { AppLang.t("پک من", "My pack") }, source, items, System.currentTimeMillis(), true, tag, kind)
        AnimEmojiStore.commit(app, tmp, pack)
        return Result.Ok(pack, sorted.size - items.size)
    }

    // ------------------------------------------------------------------ ذخیرهٔ یک فایل

    /** نوع فایل از روی بایت‌های اول (نه پسوند): tgs | lottie | webp | gif | png | jpg | webm | mp4 | zip | null */
    fun kindOf(b: ByteArray, name: String): String? {
        if (b.size < 12) return null
        fun u(i: Int) = b[i].toInt() and 0xFF
        return when {
            u(0) == 0x1F && u(1) == 0x8B -> "tgs"
            u(0) == 0x50 && u(1) == 0x4B -> "zip"
            u(0) == 0x47 && u(1) == 0x49 && u(2) == 0x46 -> "gif"
            u(0) == 0x89 && u(1) == 0x50 && u(2) == 0x4E -> "png"
            u(0) == 0xFF && u(1) == 0xD8 -> "jpg"
            String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(b, 8, 4, Charsets.ISO_8859_1) == "WEBP" -> "webp"
            u(0) == 0x1A && u(1) == 0x45 && u(2) == 0xDF && u(3) == 0xA3 -> "webm"
            String(b, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> "mp4"
            u(0) == '{'.code || name.endsWith(".json", true) && String(b, 0, minOf(b.size, 64), Charsets.UTF_8).trimStart().startsWith("{") -> "lottie"
            else -> null
        }
    }

    private fun le32(b: ByteArray, o: Int): Long =
        (b[o].toLong() and 0xFF) or ((b[o + 1].toLong() and 0xFF) shl 8) or ((b[o + 2].toLong() and 0xFF) shl 16) or ((b[o + 3].toLong() and 0xFF) shl 24)

    private fun be32(b: ByteArray, o: Int): Long =
        ((b[o].toLong() and 0xFF) shl 24) or ((b[o + 1].toLong() and 0xFF) shl 16) or ((b[o + 2].toLong() and 0xFF) shl 8) or (b[o + 3].toLong() and 0xFF)

    private fun tag4(b: ByteArray, o: Int) = String(b, o, 4, Charsets.ISO_8859_1)

    /** WebP متحرک؟ با خواندن چانک‌های RIFF: پرچم انیمیشن در VP8X یا وجود چانک ANIM (نه جست‌وجوی بایت). */
    fun isAnimatedWebp(b: ByteArray): Boolean {
        var o = 12
        while (o + 8 <= b.size) {
            val t = tag4(b, o)
            val size = le32(b, o + 4)
            if (t == "ANIM" || t == "ANMF") return true
            if (t == "VP8X" && o + 9 <= b.size && (b[o + 8].toInt() and 0x02) != 0) return true
            if (t == "VP8 " || t == "VP8L") return false // تصویر ثابت ساده
            o += 8 + size.toInt().coerceAtLeast(0) + (size.toInt() and 1)
            if (size < 0 || o < 0) return false
        }
        return false
    }

    /** APNG؟ چانک acTL پیش از اولین IDAT (طبق مشخصهٔ APNG). */
    fun isApng(b: ByteArray): Boolean {
        var o = 8
        while (o + 8 <= b.size) {
            val len = be32(b, o)
            val t = tag4(b, o + 4)
            if (t == "acTL") return true
            if (t == "IDAT" || t == "IEND") return false
            o += 12 + len.toInt().coerceAtLeast(0)
            if (len < 0 || o < 0) return false
        }
        return false
    }

    /** بازکردن آزمایشی TGS/Lottie با سقف حجم؛ رد فایل خراب یا بمب فشرده. */
    private fun validLottie(b: ByteArray, gz: Boolean): Boolean = try {
        val raw = if (gz) java.util.zip.GZIPInputStream(b.inputStream()).use { readLimited(it, MAX_LOTTIE_JSON) } else { if (b.size > MAX_LOTTIE_JSON) throw IllegalStateException(); b }
        val head = String(raw, 0, minOf(raw.size, 64), Charsets.UTF_8).trimStart()
        head.startsWith("{")
    } catch (_: Exception) {
        false
    }

    private fun saveItem(dir: File, index: Int, bytes: ByteArray, name: String, emoji: String): AnimEmojiStore.Item? {
        var kind = kindOf(bytes, name) ?: return null
        var data = bytes
        var animated = when (kind) {
            "tgs", "lottie", "webm", "mp4", "gif" -> true
            "webp" -> isAnimatedWebp(bytes)
            "png" -> isApng(bytes)
            else -> false
        }
        if (kind == "tgs" && !validLottie(bytes, gz = true)) return null
        if (kind == "lottie" && !validLottie(bytes, gz = false)) return null
        if (kind == "zip") return null
        if (kind == "webm" || kind == "mp4") {
            data = convertVideo(dir, index, bytes, kind) ?: return null
            kind = "webp"
            animated = true
        }
        if (kind == "tgs") { /* gzip-شده نگه داشته می‌شود؛ هنگام رسم باز می‌شود */ }
        val fname = "$index.$kind"
        File(dir, fname).writeBytes(data)
        return AnimEmojiStore.Item(index, fname, kind, animated, emoji.ifBlank { "🙂" })
    }

    /** WEBM/MP4 (دارای آلفا) ← WebP متحرکِ شفاف با FFmpeg. در شکست null. */
    private fun convertVideo(dir: File, index: Int, bytes: ByteArray, kind: String): ByteArray? {
        val src = File(dir, "src_$index.$kind")
        val out = File(dir, "conv_$index.webp")
        return try {
            src.writeBytes(bytes)
            val vp9 = if (kind == "webm") "-c:v libvpx-vp9 " else ""
            val cmd = "-y ${vp9}-i \"${src.absolutePath}\" -an -vf \"fps=30,scale=192:192:force_original_aspect_ratio=decrease,format=yuva420p\" " +
                "-c:v libwebp -lossless 0 -q:v 70 -compression_level 4 -loop 0 \"${out.absolutePath}\""
            val s = FFmpegKit.execute(cmd)
            if (ReturnCode.isSuccess(s.returnCode) && out.length() > 64) out.readBytes() else null
        } catch (_: Throwable) {
            null
        } finally {
            src.delete(); out.delete()
        }
    }

    // ------------------------------------------------------------------ HTTP

    internal fun readLimited(input: InputStream, max: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw IllegalStateException("too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    internal fun http(url: String, max: Long, headers: Map<String, String> = emptyMap()): ByteArray {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "DabireIrani-App")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            val code = conn.responseCode
            if (code != 200) {
                val err = try { conn.errorStream?.use { String(readLimited(it, 64 * 1024), Charsets.UTF_8) } } catch (_: Exception) { null }
                val desc = err?.let { runCatching { JSONObject(it).let { j -> j.optString("description").ifBlank { j.optString("error") } } }.getOrNull() }
                throw IllegalStateException(if (!desc.isNullOrBlank()) desc else "HTTP $code")
            }
            return conn.inputStream.use { readLimited(it, max) }
        } finally {
            conn.disconnect()
        }
    }
}
