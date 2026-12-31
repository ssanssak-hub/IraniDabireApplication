package com.example.persianfontkeyboard.onboarding

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import com.example.persianfontkeyboard.AppLang

/**
 * دانلود و بررسی نسخهٔ فایل تور از مخزن عمومی (فقط خواندن):
 *   https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/onboarding
 *
 * در مخزن دو فایل هست که workflow «Sync fonts to download repos» با هر تغییر می‌فرستد:
 *  • onboarding.json       : خود فایل تور
 *  • onboarding.meta.json  : فهرست کوچک (شناسهٔ نسخه، شمارهٔ نسخه، SHA-256، حجم)
 *
 * «بررسی نسخه» اول فقط meta (چند صد بایت) را می‌خواند؛ کل فایل فقط وقتی دانلود می‌شود که
 * نسخه فرق کند. اگر meta در مخزن نبود، همان رفتار قدیمی (دانلود کل فایل) انجام می‌شود.
 */
object OnboardingRemote {

    const val BASE_URL =
        "https://raw.githubusercontent.com/ssanssak-hub/Ancient-Iranian-script-download-/main/onboarding/"

    const val META_NAME = "onboarding.meta.json"

    private const val MAX_BYTES = 512 * 1024
    private const val MAX_META_BYTES = 16 * 1024

    class FetchException(message: String) : Exception(message)

    /**
     * NOT_INSTALLED : هیچ فایلی در دسترس نیست (فقط وقتی نسخهٔ داخلی هم خراب باشد)
     * NEW_VERSION   : نسخهٔ مخزن بالاتر است
     * CHANGED       : شمارهٔ نسخه یکی است ولی شناسهٔ نسخه/محتوا فرق دارد
     * UP_TO_DATE    : همان نسخه
     * REMOTE_OLDER  : نسخهٔ فایل فعلی (مثلاً داخلیِ برنامهٔ تازه) از مخزن جدیدتر است
     */
    enum class Kind { NOT_INSTALLED, NEW_VERSION, CHANGED, UP_TO_DATE, REMOTE_OLDER }

    /** نتیجهٔ مقایسهٔ فایل مخزن ([remote]) با فایل فعلی ([local]؛ داخلی یا دانلودشده). */
    class Outcome(val kind: Kind, val remote: TourFile, val local: TourFile?, val installed: Boolean = false) {
        /** نسخهٔ تازه‌تر یا تغییر‌یافته در مخزن هست. */
        val hasNewer: Boolean get() = kind == Kind.NEW_VERSION || kind == Kind.CHANGED
    }

    /** فهرست کوچک فایل تور در مخزن. */
    class Meta(
        val fileId: String,
        val revisionId: String,
        val version: Int,
        val sha256: String,
        val entries: Int
    )

    private fun fetch(name: String, maxBytes: Int): ByteArray {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(BASE_URL + name + "?t=" + System.currentTimeMillis())
            conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 12_000
                readTimeout = 15_000
                requestMethod = "GET"
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "DabirehIrani-Onboarding")
                setRequestProperty("Cache-Control", "no-cache")
            }
            val code = conn.responseCode
            if (code == 404) {
                throw FetchException(AppLang.t("فایل تور در مخزن پیدا نشد؛ هنوز منتشر نشده یا نامش عوض شده است.", "The tour file wasn't found in the repository; it isn't published yet or has been renamed."))
            }
            if (code !in 200..299) throw FetchException(AppLang.t("پاسخ نامعتبر از سرور (کد $code)", "Invalid response from the server (code $code)"))
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > maxBytes) throw FetchException(AppLang.t("فایل دریافتی بیش از حد بزرگ است.", "The received file is too large."))
                }
            }
            return out.toByteArray()
        } catch (e: FetchException) {
            throw e
        } catch (e: Exception) {
            throw FetchException(AppLang.t("اتصال به مخزن برقرار نشد. اینترنت خود را بررسی کنید.", "Couldn't connect to the repository. Check your internet."))
        } finally {
            conn?.disconnect()
        }
    }

    /** روی نخ پس‌زمینه صدا بزنید. */
    fun fetchRaw(): String = fetch(OnboardingStore.FILE_NAME, MAX_BYTES).toString(Charsets.UTF_8)

    /** فهرست کوچک مخزن؛ اگر نبود یا خراب بود null (فهرست اختیاری است). روی نخ پس‌زمینه. */
    fun fetchMeta(): Meta? {
        return try {
            val o = JSONObject(fetch(META_NAME, MAX_META_BYTES).toString(Charsets.UTF_8).removePrefix("\uFEFF"))
            val version = o.optInt("version", 0)
            if (version <= 0) return null
            Meta(
                fileId = o.optString("file_id").trim(),
                revisionId = o.optString("revision_id").trim(),
                version = version,
                sha256 = o.optString("sha256").trim().lowercase(),
                entries = o.optInt("entries", 0)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun kindOf(remote: TourFile, local: TourFile?): Kind = when {
        local == null -> Kind.NOT_INSTALLED
        remote.version > local.version -> Kind.NEW_VERSION
        remote.version < local.version -> Kind.REMOTE_OLDER
        remote.revisionId.isNotEmpty() && local.revisionId.isNotEmpty() ->
            if (remote.revisionId == local.revisionId) Kind.UP_TO_DATE else Kind.CHANGED
        remote.raw.trim() != local.raw.trim() -> Kind.CHANGED
        else -> Kind.UP_TO_DATE
    }

    /**
     * فقط مقایسه می‌کند و چیزی نصب نمی‌کند. روی نخ پس‌زمینه صدا بزنید.
     * با [fast] اگر فهرست کوچک بگوید «همان نسخه» یا «مخزن قدیمی‌تر است»، کل فایل دانلود نمی‌شود.
     */
    fun check(ctx: Context, fast: Boolean = false): Outcome {
        // انگلیسی فقط از فایل داخلی خوانده می‌شود؛ وگرنه فایل فارسی دانلود می‌شد و هرگز دیده نمی‌شد
        if (AppLang.isEnglish) throw FetchException("The English tour comes with the app; it updates with app updates.")
        val local = OnboardingStore.load(ctx)

        var meta: Meta? = null
        if (fast && local != null) {
            meta = fetchMeta()
            if (meta != null) {
                OnboardingSettings.rememberRemote(ctx, meta.version, meta.revisionId)
                val same = meta.revisionId.isNotEmpty() &&
                    meta.revisionId == local.revisionId && meta.version == local.version
                if (same) return Outcome(Kind.UP_TO_DATE, local, local)
                if (meta.version < local.version) return Outcome(Kind.REMOTE_OLDER, local, local)
            }
        }

        val raw = fetchRaw()
        if (meta == null) meta = fetchMeta()
        val remote = try {
            OnboardingStore.parse(ctx, raw, TourSource.DOWNLOADED)
        } catch (e: Exception) {
            throw FetchException(AppLang.t("فایل تور در مخزن معتبر نیست: ${e.message}", "The tour file in the repository is not valid: ${e.message}"))
        }

        // سلامت دانلود: SHA-256 فایل باید با فهرست مخزن بخواند (اگر فهرست بود)
        val m = meta
        if (m != null && m.sha256.isNotEmpty() && m.version == remote.version &&
            m.sha256 != OnboardingStore.sha256Hex(raw)
        ) {
            throw FetchException(AppLang.t("فایل دریافتی با فهرست نسخه هم‌خوان نیست (شاید در حال انتشار است). چند دقیقهٔ دیگر دوباره تلاش کنید.", "The received file doesn't match the version index (it may be being published). Try again in a few minutes."))
        }

        OnboardingSettings.rememberRemote(ctx, remote.version, remote.revisionId)
        return Outcome(kindOf(remote, local), remote, local)
    }

    /**
     * فایل را دانلود و (در صورت لزوم) نصب می‌کند. روی نخ پس‌زمینه صدا بزنید.
     *
     * نسخهٔ جدیدتر یا تغییر‌یافته همیشه نصب می‌شود. نسخهٔ یکسان فقط با [force] و فقط وقتی دوباره
     * نوشته می‌شود که فایل فعلی همان نسخهٔ دانلودی باشد (ترمیم). نسخهٔ قدیمی‌تر از فایل فعلی
     * هرگز نصب نمی‌شود، چون نسخهٔ جدیدترِ داخل برنامه را کنار نمی‌زند.
     * [auto] یعنی بروزرسانی خودکار صدا زده است.
     */
    fun download(ctx: Context, force: Boolean, auto: Boolean = false): Outcome {
        val outcome = check(ctx)
        val repair = force && outcome.kind == Kind.UP_TO_DATE && outcome.local?.source == TourSource.DOWNLOADED
        val install = outcome.kind == Kind.NEW_VERSION || outcome.kind == Kind.CHANGED ||
            outcome.kind == Kind.NOT_INSTALLED || repair
        if (install) {
            OnboardingStore.install(ctx, outcome.remote.raw, auto)
            return Outcome(outcome.kind, outcome.remote, outcome.local, installed = true)
        }
        return outcome
    }

    /**
     * کار بروزرسانی خودکار (هم از کارگر پس‌زمینه و هم از صفحهٔ تور صدا زده می‌شود).
     * طبق حالت انتخابی کاربر: خاموش ← هیچ؛ فقط اطلاع ← بررسی و ثبت «نسخهٔ جدید دارد»؛ نصب خودکار ← نصب هم.
     * روی نخ پس‌زمینه صدا بزنید. اگر هیچ کاری لازم نبود null.
     */
    fun runAuto(ctx: Context): Outcome? {
        val mode = OnboardingSettings.autoMode(ctx)
        if (mode == OnboardingSettings.AUTO_OFF || AppLang.isEnglish) return null
        val o = check(ctx, fast = true)
        if (mode == OnboardingSettings.AUTO_INSTALL && o.hasNewer) {
            OnboardingStore.install(ctx, o.remote.raw, auto = true)
            return Outcome(o.kind, o.remote, o.local, installed = true)
        }
        return o
    }

    /** [work] روی نخ پس‌زمینه اجرا و نتیجه روی نخ اصلی تحویل می‌شود. */
    fun <T> async(work: () -> T, done: (Result<T>) -> Unit) {
        Thread {
            val r = try {
                Result.success(work())
            } catch (e: Exception) {
                Result.failure(e)
            }
            Handler(Looper.getMainLooper()).post { done(r) }
        }.start()
    }
}
