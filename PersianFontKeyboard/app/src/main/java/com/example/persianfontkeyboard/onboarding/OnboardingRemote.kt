package com.example.persianfontkeyboard.onboarding

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * دانلود و بررسی نسخهٔ فایل تور از مخزن عمومی (فقط خواندن):
 *   https://github.com/ssanssak-hub/Ancient-Iranian-script-download-/tree/main/onboarding
 */
object OnboardingRemote {

    const val BASE_URL =
        "https://raw.githubusercontent.com/ssanssak-hub/Ancient-Iranian-script-download-/main/onboarding/"

    private const val MAX_BYTES = 512 * 1024

    class FetchException(message: String) : Exception(message)

    enum class Kind { NOT_INSTALLED, NEW_VERSION, CHANGED, UP_TO_DATE }

    /** نتیجهٔ مقایسهٔ فایل مخزن ([remote]) با فایل دانلودشده ([local]). */
    class Outcome(val kind: Kind, val remote: TourFile, val local: TourFile?)

    /** روی نخ پس‌زمینه صدا بزنید. */
    fun fetchRaw(): String {
        var conn: HttpURLConnection? = null
        try {
            val url = URL(BASE_URL + OnboardingStore.FILE_NAME + "?t=" + System.currentTimeMillis())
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
                throw FetchException("فایل تور در مخزن پیدا نشد؛ هنوز منتشر نشده یا نامش عوض شده است.")
            }
            if (code !in 200..299) throw FetchException("پاسخ نامعتبر از سرور (کد $code)")
            val out = ByteArrayOutputStream()
            conn.inputStream.use { input ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BYTES) throw FetchException("فایل تور بیش از حد بزرگ است.")
                }
            }
            return out.toString("UTF-8")
        } catch (e: FetchException) {
            throw e
        } catch (e: Exception) {
            throw FetchException("اتصال به مخزن برقرار نشد. اینترنت خود را بررسی کنید.")
        } finally {
            conn?.disconnect()
        }
    }

    /** فقط مقایسه می‌کند و چیزی نصب نمی‌کند. روی نخ پس‌زمینه صدا بزنید. */
    fun check(ctx: Context): Outcome {
        val raw = fetchRaw()
        val remote = try {
            OnboardingStore.parse(ctx, raw)
        } catch (e: Exception) {
            throw FetchException("فایل تور در مخزن معتبر نیست: ${e.message}")
        }
        val local = OnboardingStore.load(ctx)
        OnboardingSettings.rememberRemote(ctx, remote.version)
        val kind = when {
            local == null -> Kind.NOT_INSTALLED
            remote.version > local.version -> Kind.NEW_VERSION
            remote.raw.trim() != local.raw.trim() -> Kind.CHANGED
            else -> Kind.UP_TO_DATE
        }
        return Outcome(kind, remote, local)
    }

    /**
     * فایل را دانلود و نصب می‌کند. با [force] حتی اگر فایل یکسان باشد دوباره می‌نویسد.
     * روی نخ پس‌زمینه صدا بزنید.
     */
    fun download(ctx: Context, force: Boolean): Outcome {
        val outcome = check(ctx)
        if (force || outcome.kind != Kind.UP_TO_DATE) {
            OnboardingStore.install(ctx, outcome.remote.raw)
        }
        return outcome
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
