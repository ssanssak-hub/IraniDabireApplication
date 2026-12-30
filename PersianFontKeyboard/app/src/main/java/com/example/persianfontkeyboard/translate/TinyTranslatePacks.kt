package com.example.persianfontkeyboard.translate

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.CatalogHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * فایل‌های tinytranslate: فهرست زندهٔ پوشهٔ models مخزن، دانلود (با ادامه و بررسی درستی) و حذف.
 * هر جفت زبان پنج فایل دارد: core (مشترک)، X و X_in (مبدأ)، Y و Y_out (مقصد).
 */
object TinyTranslatePacks {
    const val REPO_URL = "https://github.com/dkaraush/tinytranslate/tree/main/models"
    private const val API = "https://api.github.com/repos/dkaraush/tinytranslate/contents/models?ref=main"
    private const val RAW = "https://raw.githubusercontent.com/dkaraush/tinytranslate/main/models/"
    private const val SUFFIX = ".ttpack.gz"
    private const val PREFS = "tinytranslate_files"
    const val CORE = "core"

    /** [sha] شناسهٔ blob گیت است؛ خالی = فهرست داخلی (بدون بررسی). */
    class Remote(val name: String, val size: Long, val sha: String, val url: String)

    class Catalog(val files: Map<String, Remote>, val error: String?) {
        val languages: List<String>
            get() = files.keys.filter { it != CORE && '_' !in it && "${it}_in" in files && "${it}_out" in files }.sorted()
    }

    private val FALLBACK_LANGS = ("af am ar as az ba be bg bn bs ca cs cy da de el en es et fa fi fr gl gu he hi hr hu hy id is it " +
        "ja jv ka kk km kn ko ku ky lo lt lv mk ml mn mr ms mt my ne nl no or pa pl ps pt ro ru si sk sl so sq sr sv ta te " +
        "tg th tk tl tr tt uk ur uz vi yue zh").split(' ')

    private fun fallback(): Map<String, Remote> =
        (listOf(CORE) + FALLBACK_LANGS.flatMap { listOf(it, "${it}_in", "${it}_out") })
            .associateWith { Remote(it, 0L, "", RAW + it + SUFFIX) }

    /** روی نخ پس‌زمینه صدا بزنید. هیچ‌وقت استثنا نمی‌اندازد. */
    fun catalog(ctx: Context, force: Boolean = false): Catalog = try {
        val arr = JSONArray(CatalogHttp.getJson(ctx, "tinytranslate_models", API, force))
        val out = LinkedHashMap<String, Remote>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val file = o.optString("name")
            if (!file.endsWith(SUFFIX)) continue
            val name = file.removeSuffix(SUFFIX)
            val url = o.optString("download_url").takeIf { it.startsWith("https://") } ?: (RAW + file)
            out[name] = Remote(name, o.optLong("size"), o.optString("sha"), url)
        }
        if (CORE !in out) Catalog(fallback(), AppLang.t("فهرست مخزن خالی بود.", "The repository list was empty."))
        else Catalog(out, null)
    } catch (e: Exception) {
        Catalog(fallback(), e.message ?: e.javaClass.simpleName)
    }

    // ───────── فایل‌های نصب‌شده ─────────
    private fun dir(c: Context) = File(c.filesDir, "tinytranslate").apply { mkdirs() }
    fun file(c: Context, name: String) = File(dir(c), "$name.ttpack")
    fun has(c: Context, name: String) = file(c, name).isFile
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun canSource(c: Context, lang: String) = has(c, lang) && has(c, "${lang}_in")
    fun canTarget(c: Context, lang: String) = has(c, lang) && has(c, "${lang}_out")
    fun ready(c: Context, from: String, to: String) = has(c, CORE) && canSource(c, from) && canTarget(c, to)

    fun installedLanguages(c: Context): List<String> =
        dir(c).listFiles().orEmpty().map { it.name.removeSuffix(".ttpack") }
            .filter { it != CORE && '.' !in it && '_' !in it && (canSource(c, it) || canTarget(c, it)) }.sorted()

    fun sizeOnDisk(c: Context): Long = dir(c).listFiles().orEmpty().sumOf { it.length() }

    fun updateAvailable(c: Context, r: Remote): Boolean {
        val old = prefs(c).getString(r.name, "") ?: ""
        return has(c, r.name) && r.sha.isNotEmpty() && old.isNotEmpty() && old != r.sha
    }

    /** حذف فایل‌های یک زبان؛ اگر زبانی نماند، core هم پاک می‌شود. پیش از آن [TinyTranslateEngine.release]. */
    fun delete(c: Context, lang: String) {
        listOf(lang, "${lang}_in", "${lang}_out").forEach { file(c, it).delete() }
        if (installedLanguages(c).isEmpty()) file(c, CORE).delete()
        // تکه‌های نیمه‌کارهٔ دانلود
        dir(c).listFiles().orEmpty().filter { it.name.startsWith("$lang.") || it.name.startsWith("${lang}_") }.forEach { it.delete() }
    }

    // ───────── وارد کردن از حافظهٔ گوشی ─────────
    private val IMPORT_NAME = Regex("""(core|[a-z]{2,3}(?:_in|_out)?)\.ttpack(?:\.gz)?(?: ?\(\d+\))?(?:\.gz)?""")

    /** روی نخ پس‌زمینه؛ فایل .ttpack یا .ttpack.gz. نام بستهٔ نصب‌شده را برمی‌گرداند یا استثنا می‌اندازد. */
    suspend fun importPack(c: Context, display: String, open: () -> InputStream): String {
        val name = IMPORT_NAME.matchEntire(display)?.groupValues?.get(1) ?: throw IOException(
            AppLang.t("$display: نام فایل باید مثل fa_in.ttpack.gz باشد.", "$display: the file name must look like fa_in.ttpack.gz.")
        )
        val tmp = File(dir(c), "$name.import")
        try {
            BufferedInputStream(open()).use { input ->
                input.mark(2)
                val gz = input.read() == 0x1f && input.read() == 0x8b
                input.reset()
                tmp.outputStream().use { out -> (if (gz) GZIPInputStream(input) else input).copyTo(out) }
            }
            val magic = ByteArray(8)
            val read = tmp.inputStream().use { it.read(magic) }
            if (read != 8 || String(magic, Charsets.US_ASCII) != "TTPACK03") {
                throw IOException(AppLang.t("$display بستهٔ tinytranslate نیست.", "$display is not a tinytranslate pack."))
            }
            if (has(c, name)) TinyTranslateEngine.release()
            if (!tmp.renameTo(file(c, name))) throw IOException("rename failed: $name")
            prefs(c).edit().remove(name).apply()
            return name
        } finally {
            tmp.delete()
        }
    }

    // ───────── دانلود ─────────
    class Progress(val name: String, val index: Int, val count: Int, val done: Long, val total: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())
    private var job: Job? = null

    @Volatile var progress: Progress? = null
        private set
    @Volatile var lastError: String? = null
        private set
    /** صفحهٔ باز؛ روی نخ اصلی صدا زده می‌شود. */
    var listener: (() -> Unit)? = null
    /** سرویس پیش‌زمینه (اعلان پیشرفت). */
    var serviceListener: (() -> Unit)? = null

    val busy: Boolean get() = job?.isActive == true

    private fun notifyUi() {
        main.post { listener?.invoke(); serviceListener?.invoke() }
    }

    fun cancel() {
        job?.cancel()
    }

    /** دانلود پشت سر هم؛ با بستن صفحه ادامه می‌یابد. false = دانلود دیگری در جریان است. روی نخ اصلی صدا بزنید. */
    fun download(ctx: Context, list: List<Remote>): Boolean {
        if (busy) return false
        val app = ctx.applicationContext
        lastError = null
        job = scope.launch {
            try {
                val need = list.sumOf { it.size } * 3 + 50_000_000L
                if (StatFs(dir(app).path).availableBytes < need) {
                    throw IOException(AppLang.t("فضای خالی گوشی کافی نیست.", "There isn't enough free space on the phone."))
                }
                list.forEachIndexed { i, r -> fetch(app, r, i + 1, list.size) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            } finally {
                progress = null
            }
        }
        job?.invokeOnCompletion { notifyUi() }
        TinyTranslateDownloadService.start(app)
        notifyUi()
        return true
    }

    private suspend fun CoroutineScope.fetch(c: Context, r: Remote, index: Int, count: Int) {
        val part = File(dir(c), "${r.name}.${r.sha.take(8)}.part")
        if (r.size > 0 && part.length() > r.size) part.delete()
        if (r.size <= 0) part.delete()
        var have = part.length()
        if (r.size <= 0 || have < r.size) {
            val conn = URL(r.url).openConnection() as HttpURLConnection
            try {
                conn.connectTimeout = 15_000
                conn.readTimeout = 30_000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) DabireIrani")
                conn.setRequestProperty("Accept-Encoding", "identity")
                if (have > 0) conn.setRequestProperty("Range", "bytes=$have-")
                val code = conn.responseCode
                if (code != 200 && code != 206) throw IOException(AppLang.t("پاسخ سرور $code", "Server response $code"))
                if (code == 200) have = 0
                val total = if (r.size > 0) r.size else have + conn.contentLengthLong.coerceAtLeast(0)
                var shown = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(part, have > 0).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            have += n
                            val now = System.currentTimeMillis()
                            if (now - shown > 300) {
                                shown = now
                                progress = Progress(r.name, index, count, have, total)
                                notifyUi()
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        if (r.size > 0 && part.length() != r.size) {
            throw IOException(AppLang.t("دانلود ناقص ماند؛ دوباره بزنید تا ادامه یابد.", "The download is incomplete; tap again to resume."))
        }
        if (r.sha.isNotEmpty() && gitSha(part) != r.sha) {
            part.delete()
            throw IOException(AppLang.t("فایل دانلودشده خراب بود؛ دوباره امتحان کنید.", "The downloaded file was corrupt; try again."))
        }
        val tmp = File(dir(c), "${r.name}.tmp")
        try {
            GZIPInputStream(part.inputStream()).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        } catch (e: IOException) {
            tmp.delete()
            part.delete()
            throw e
        }
        // آزاد کردن مدل بارگذاری‌شده پیش از جایگزینی (به‌روزرسانی)
        if (has(c, r.name)) TinyTranslateEngine.release()
        if (!tmp.renameTo(file(c, r.name))) throw IOException("rename failed: ${r.name}")
        part.delete()
        prefs(c).edit().putString(r.name, r.sha).apply()
    }

    /** همان SHA-1 که گیت برای blob می‌سازد. */
    private fun gitSha(f: File): String {
        val md = MessageDigest.getInstance("SHA-1")
        md.update("blob ${f.length()}\u0000".toByteArray())
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
