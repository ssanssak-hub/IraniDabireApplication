package com.example.persianfontkeyboard

import android.content.Context
import android.net.Uri
import com.airbnb.lottie.LottieCompositionFactory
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
    /**
     * سقف JSON بازشدهٔ Lottie/TGS. فایل TGS تلگرام تا ۶۴ کیلوبایت gzip است ولی بعد از بازشدن چند مگابایت JSON می‌شود
     * (استیکرهای پیچیده ۵–۱۵ مگابایت). سقف قبلی ۳ مگابایت بود و بیشترِ استیکرهای متحرک تلگرام را «ناپشتیبانی» رد می‌کرد.
     * خواندن جریانی است ([openLottie])، پس حافظهٔ زیادی نمی‌گیرد.
     */
    const val MAX_LOTTIE_JSON = 20L * 1024 * 1024
    private const val MAX_ITEMS = 250

    /** آخرین دلیل ردشدن یک فایل (برای پیام خطای روشن به‌جای «قالب پشتیبانی‌نشده»). */
    private val lastReason = java.util.concurrent.atomic.AtomicReference<String?>(null)
    private fun fail(reason: String): AnimEmojiStore.Item? { lastReason.set(reason); return null }
    private fun reasonSuffix(): String = lastReason.getAndSet(null)?.let { "\n" + AppLang.t("علت: ", "Reason: ") + it } ?: ""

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
                        val item = saveItem(tmp, i, bytes, path.substringAfterLast('/'), st.optString("emoji", "🙂"), kind)
                        progress(done.incrementAndGet(), total)
                        item
                    }
                }
                val items = pool.invokeAll(jobs).mapNotNull { f -> try { f.get() } catch (_: Exception) { null } }
                if (items.isEmpty()) { tmp.deleteRecursively(); return Result.Fail(AppLang.t("هیچ فایلی از پک گرفته یا پردازش نشد", "No file of the pack could be fetched or processed") + reasonSuffix()) }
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
            saveItem(tmp, i, b.second, b.first, emojiByFile[b.first] ?: "🙂", kind)?.let { items.add(it) }
            progress(i + 1, sorted.size)
        }
        if (items.isEmpty()) {
            tmp.deleteRecursively()
            return Result.Fail(AppLang.t("هیچ‌کدام از فایل‌ها پردازش نشد (قالب‌های مجاز: TGS، JSON، WebP، GIF، PNG، JPG، WEBM، MP4، ZIP)", "None of the files could be processed (allowed: TGS, JSON, WebP, GIF, PNG, JPG, WEBM, MP4, ZIP)") + reasonSuffix())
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

    /** جریانی که بیش از [left] بایت نمی‌خواند (جلوگیری از «بمب فشرده» بدون نگه‌داشتن همه‌چیز در حافظه). */
    private class LimitedStream(private val src: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return eofOrFail()
            val b = src.read()
            if (b >= 0) left--
            return b
        }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return eofOrFail()
            val n = src.read(b, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }
        private fun eofOrFail(): Int {
            // سقف پر شده: اگر فایل همین‌جا تمام می‌شود درست است، اگر ادامه دارد یعنی بزرگ‌تر از سقف است
            if (src.read() < 0) return -1
            throw IllegalStateException("too large")
        }
        override fun close() = src.close()
    }

    /** فایل TGS (gzip) یا Lottie JSON را به‌صورت جریان (با سقف حجمِ بازشده) باز می‌کند. بستن جریان را فراموش نکنید. */
    internal fun openLottie(f: File, gz: Boolean): InputStream {
        val raw = f.inputStream().buffered()
        return try {
            LimitedStream(if (gz) java.util.zip.GZIPInputStream(raw) else raw, MAX_LOTTIE_JSON)
        } catch (e: Exception) {
            raw.close(); throw e
        }
    }

    /**
     * بازکردن آزمایشی TGS/Lottie با خودِ Lottie (همان چیزی که هنگام نمایش به کار می‌رود)؛ null = سالم،
     * وگرنه دلیل ردشدن. فایل خراب، بمب فشرده، یا JSONی که اصلاً انیمیشن نیست (مثلاً صفحهٔ خطای سرور) رد می‌شود.
     */
    private fun lottieProblem(b: ByteArray, gz: Boolean, label: String): String? {
        val tmp = File.createTempFile("lt_", if (gz) ".tgs" else ".json")
        val mb = MAX_LOTTIE_JSON / (1024 * 1024)
        return try {
            tmp.writeBytes(b)
            // Lottie خودش استثناها را در نتیجه می‌پیچد؛ پس نوع استثنا را از نتیجه می‌خوانیم
            val res = openLottie(tmp, gz).use { LottieCompositionFactory.fromJsonInputStreamSync(it, null) }
            val comp = res.value
            val ex = res.exception
            when {
                comp != null && comp.duration > 15_000f -> AppLang.t("انیمیشن بیش از ۱۵ ثانیه است", "The animation is longer than 15 seconds")
                comp != null -> null
                ex is IllegalStateException && ex.message == "too large" ->
                    AppLang.t("فایل پس از بازشدن بیش از $mb مگابایت است", "The file is over $mb MB once unpacked")
                ex is java.io.IOException || ex?.cause is java.io.IOException ->
                    AppLang.t("فایل ناقص یا خراب است (دانلود نیمه‌کاره؟)", "The file is incomplete or damaged (interrupted download?)")
                else -> AppLang.t("Lottie نتوانست $label را بخواند", "Lottie couldn't read the $label") +
                    (ex?.message?.let { " (${it.take(120)})" } ?: "")
            }
        } catch (e: IllegalStateException) {
            AppLang.t("فایل پس از بازشدن بیش از $mb مگابایت است", "The file is over $mb MB once unpacked")
        } catch (e: java.io.IOException) {
            AppLang.t("فایل ناقص یا خراب است (دانلود نیمه‌کاره؟)", "The file is incomplete or damaged (interrupted download?)")
        } catch (e: Throwable) {
            AppLang.t("خطا در خواندن انیمیشن: ", "Error reading the animation: ") + (e.message ?: e.javaClass.simpleName).take(120)
        } finally {
            tmp.delete()
        }
    }

    /** ویدیو (WEBM/MP4) به WebP متحرک تبدیل می‌شود؛ [px] اندازهٔ ضلع (استیکر بزرگ‌تر از ایموجی). */
    private fun saveItem(dir: File, index: Int, bytes: ByteArray, name: String, emoji: String, kindOfPack: String = AnimEmojiStore.KIND_EMOJI): AnimEmojiStore.Item? {
        var kind = kindOf(bytes, name)
        if (kind == null) {
            val head = String(bytes, 0, minOf(bytes.size, 24), Charsets.ISO_8859_1).trimStart()
            return fail(
                when {
                    bytes.size < 12 -> AppLang.t("فایل خالی یا خیلی کوچک است", "The file is empty or too small")
                    head.startsWith("<") -> AppLang.t("به‌جای فایل، صفحهٔ وب (HTML) رسید؛ فیلتر/فیلترشکن یا خطای سرور", "A web page (HTML) arrived instead of the file; a filter/VPN or a server error")
                    else -> AppLang.t("قالب فایل ناشناخته است", "Unknown file format")
                }
            )
        }
        var data = bytes
        var animated = when (kind) {
            "tgs", "lottie", "webm", "mp4", "gif" -> true
            "webp" -> isAnimatedWebp(bytes)
            "png" -> isApng(bytes)
            else -> false
        }
        if (kind == "tgs") lottieProblem(bytes, gz = true, label = "TGS")?.let { return fail(it) }
        if (kind == "lottie") lottieProblem(bytes, gz = false, label = "JSON")?.let { return fail(it) }
        if (kind == "zip") return fail(AppLang.t("فایل ZIP تو در تو پذیرفته نمی‌شود", "A nested ZIP isn't accepted"))
        if (kind == "webm" || kind == "mp4") {
            val px = if (kindOfPack == AnimEmojiStore.KIND_STICKER) 320 else 192
            data = convertVideo(dir, index, bytes, kind, px) ?: return fail(
                AppLang.t("تبدیل ویدیو (WEBM) به WebP متحرک با FFmpeg ناموفق بود", "Converting the video (WEBM) to animated WebP with FFmpeg failed") +
                    (convertNote.get()?.let { " ($it)" } ?: "")
            )
            kind = "webp"
            animated = true
        }
        val fname = "$index.$kind"
        File(dir, fname).writeBytes(data)
        return AnimEmojiStore.Item(index, fname, kind, animated, emoji.ifBlank { "🙂" })
    }

    /** علت دقیق آخرین شکست تبدیل ویدیو (برای نمایش در پیام خطا). */
    private val convertNote = java.util.concurrent.atomic.AtomicReference<String?>(null)

    private fun isWebp(b: ByteArray) =
        b.size > 64 && String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(b, 8, 4, Charsets.ISO_8859_1) == "WEBP"

    /**
     * WEBM/MP4 (دارای آلفا) ← WebP متحرکِ شفاف با FFmpeg. در شکست null (و علت در [convertNote]).
     *
     * چند دستور پشت‌سرهم امتحان می‌شود (از بهترین به سازگارترین)، چون یک دستور ممکن است روی
     * ساخت FFmpegِ همراه برنامه جواب ندهد:
     *  ۱) رمزگشای libvpx-vp9 (برای آلفای شفاف WEBM) + رمزگذار متحرک libwebp_anim/libwebp
     *  ۲) همان ولی بدون گزینه‌های اضافهٔ رمزگذار و با رمزگذار پیش‌فرض (مثل خروجی‌گیری موفق «طراحی آزاد»)
     *  ۳) رمزگشای پیش‌فرض (بدون آلفا، پس‌زمینهٔ شفاف از دست می‌رود) – آخرین چاره تا استیکر اضافه شود
     */
    private fun convertVideo(dir: File, index: Int, bytes: ByteArray, kind: String, px: Int = 192): ByteArray? {
        convertNote.set(null)
        val src = File(dir, "src_$index.$kind")
        val out = File(dir, "conv_$index.webp")
        return try {
            src.writeBytes(bytes)
            val caps = FfmpegSupport.caps()
            if (!caps.ok) {
                convertNote.set(AppLang.t("FFmpeg روی این گوشی بارگذاری نشد: ", "FFmpeg couldn't be loaded on this phone: ") + caps.problem)
                return null
            }
            val inp = "\"${src.absolutePath}\""
            val o = "\"${out.absolutePath}\""
            val base = "fps=30,scale=$px:$px:force_original_aspect_ratio=decrease"
            val alphaDec = if (kind == "webm" && caps.vp9Decoder) "-c:v libvpx-vp9 " else ""
            val animEnc = when {
                caps.webpAnimEncoder -> "-c:v libwebp_anim "
                caps.webpEncoder -> "-c:v libwebp "
                else -> ""
            }
            val attempts = ArrayList<String>()
            attempts.add("-y ${alphaDec}-i $inp -an -vf \"$base,format=yuva420p\" ${animEnc}-lossless 0 -q:v 70 -compression_level 4 -loop 0 $o")
            attempts.add("-y ${alphaDec}-i $inp -an -vf \"$base,format=yuva420p\" -q:v 60 -loop 0 $o")
            attempts.add("-y -i $inp -an -vf \"$base\" -q:v 60 -loop 0 $o")

            var lastLog = ""
            synchronized(FfmpegSupport.lock) {
                for (cmd in attempts) {
                    out.delete()
                    val s = try {
                        FFmpegKit.execute(cmd)
                    } catch (t: Throwable) {
                        lastLog = t.javaClass.simpleName + ": " + (t.message ?: "").take(120)
                        continue
                    }
                    if (ReturnCode.isSuccess(s.returnCode) && out.length() > 64) {
                        val data = out.readBytes()
                        if (isWebp(data)) return data
                        lastLog = AppLang.t("خروجی WebP معتبر نبود", "The output wasn't a valid WebP")
                    } else {
                        lastLog = FfmpegSupport.logTail(s)
                    }
                }
            }
            convertNote.set(caps.summary() + (if (lastLog.isNotBlank()) " — $lastLog" else ""))
            null
        } catch (t: Throwable) {
            convertNote.set(t.javaClass.simpleName + ": " + (t.message ?: "").take(120))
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
            // فایل TGS خودش gzip است؛ فشرده‌سازی خودکار لایهٔ شبکه (و بازکردن نادرست/دوباره‌اش) نباید در کار دخالت کند
            conn.setRequestProperty("Accept-Encoding", "identity")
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
