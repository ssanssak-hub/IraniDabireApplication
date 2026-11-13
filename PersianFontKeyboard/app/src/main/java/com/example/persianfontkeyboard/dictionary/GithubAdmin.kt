package com.example.persianfontkeyboard.dictionary

import android.util.Base64
import android.util.Base64OutputStream
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import com.example.persianfontkeyboard.AppLang

/** خطایی که Worker (یا گیت‌هاب از طریق Worker) صریحاً اعلام کرده است. */
class WorkerException(message: String, val httpCode: Int) : IOException(message)

/** یک ردیف از درخت فایل‌های books/languages؛ rel مسیر نسبت به books/languages است. */
data class BookNode(val rel: String, val isDir: Boolean, val size: Long) {
    val name: String get() = rel.substringAfterLast('/')
    val parent: String get() = rel.substringBeforeLast('/', "")
}

/**
 * عملیات «نوشتنی» روی مخزن گیت‌هاب (حذف، ساخت پوشه، آپلود PDF).
 * توکن گیت‌هاب فقط روی Cloudflare Worker است؛ اپ «توکن ورود Firebase» کاربر را می‌فرستد و Worker
 * خودش مالکیت یا ادمین بودن را بررسی می‌کند (cloudflare-worker/worker.js).
 */
object GithubAdminApi {
    const val BOOKS_ROOT = "books/languages"

    /** سقف حجم PDF برای آپلود ادمین (بایت). */
    const val MAX_PDF_BYTES = 25L * 1024 * 1024

    private val WORKER_HINT: String get() =
        AppLang.t("\n(اگر Worker را هنوز به‌روز نکرده‌اید، فایل cloudflare-worker/worker.js را در Cloudflare منتشر کنید.)", "\n(If you haven't updated the Worker yet, publish the file cloudflare-worker/worker.js on Cloudflare.)")

    private suspend fun idToken(): String {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        return user.getIdToken(false).await().token
            ?: throw IllegalStateException(AppLang.t("توکن ورود دریافت نشد؛ دوباره وارد حساب شوید.", "The sign-in token wasn't received; sign in again."))
    }

    // ───────────────────────── درخواست به Worker ─────────────────────────

    /** درخواست POST با بدنهٔ استریمی. روی نخ IO صدا زده شود. */
    private fun request(writeBody: (OutputStream) -> Unit): JsonObject {
        val conn = URL(GithubConfig.WORKER_URL).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 20000
            conn.readTimeout = 180000
            conn.setChunkedStreamingMode(0)
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { writeBody(it) }

            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JsonParser.parseString(text).asJsonObject }.getOrNull()
            if (json != null && code in 200..299 && json.get("success")?.asBoolean == true) return json

            val msg = json?.get("message")?.takeIf { !it.isJsonNull }?.asString
                ?: json?.get("error")?.takeIf { !it.isJsonNull }?.asString
            val outdated = json == null || msg == null ||
                msg.contains("languageName") || msg.contains(AppLang.t("نام زبان", "Language name")) || msg.contains(AppLang.t("عملیات ناشناخته", "Unknown operation"))
            throw WorkerException(
                (msg ?: AppLang.t("پاسخ سرور: $code", "Server response: $code")) + if (outdated) WORKER_HINT else "",
                code
            )
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun call(action: String, fill: JsonObject.() -> Unit): JsonObject {
        val token = idToken()
        return withContext(Dispatchers.IO) {
            val bytes = JsonObject().apply {
                addProperty("action", action)
                addProperty("idToken", token)
                fill()
            }.toString().toByteArray(Charsets.UTF_8)
            request { it.write(bytes) }
        }
    }

    private fun JsonObject.intOr0(name: String): Int =
        get(name)?.takeIf { !it.isJsonNull }?.asInt ?: 0

    /** حذف فایل‌های یک دیکشنریِ منتشرشده (فایل اصلی + نسخه‌های قدیمی + صوت‌های مجزا). تعداد فایل‌های حذف‌شده را می‌دهد. */
    suspend fun deleteDictionaryFiles(fileId: String, path: String): Int =
        call("delete-dictionary") {
            addProperty("fileId", fileId)
            addProperty("path", path)
        }.intOr0("deleted")

    /** ساخت پوشه زیر books/languages (parent خالی = مستقیم زیر languages). */
    suspend fun mkdir(parent: String, folder: String) {
        call("admin-mkdir") {
            addProperty("parent", parent)
            addProperty("folder", folder)
        }
    }

    /** حذف یک فایل، یا با recursive کل یک پوشه. مسیر کامل از ریشهٔ مخزن (مثلاً books/languages/pahlavi). */
    suspend fun delete(path: String, recursive: Boolean): Int =
        call("admin-delete") {
            addProperty("path", path)
            addProperty("recursive", recursive)
        }.intOr0("deleted")

    /**
     * آپلود PDF؛ محتوا بدون بارگذاری کامل در حافظه، تکه‌تکه Base64 می‌شود.
     * [open] باید هر بار یک InputStream تازه بدهد.
     */
    suspend fun uploadPdf(folder: String, fileName: String, open: () -> InputStream) {
        val token = idToken()
        withContext(Dispatchers.IO) {
            val head = "{\"action\":\"admin-upload-pdf\"," +
                "\"idToken\":${JsonPrimitive(token)}," +
                "\"folder\":${JsonPrimitive(folder)}," +
                "\"fileName\":${JsonPrimitive(fileName)}," +
                "\"fileContentBase64\":\""
            request { out ->
                out.write(head.toByteArray(Charsets.UTF_8))
                Base64OutputStream(out, Base64.NO_WRAP or Base64.NO_CLOSE).use { b64 ->
                    open().use { it.copyTo(b64) }
                }
                out.write("\"}".toByteArray(Charsets.UTF_8))
            }
        }
    }

    // ───────────────────────── فهرست زندهٔ books/languages ─────────────────────────

    private fun httpGet(url: String): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "DabirehIrani-App")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("Cache-Control", "no-cache")
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if ((code == 403 || code == 429) && conn.getHeaderField("X-RateLimit-Remaining") == "0") {
                throw IOException(AppLang.t("محدودیت تعداد درخواست گیت‌هاب پر شده است؛ کمی بعد دوباره امتحان کنید.", "The GitHub request rate limit is reached; try again a little later."))
            }
            return code to text
        } finally {
            conn.disconnect()
        }
    }

    /** همهٔ پوشه‌ها و فایل‌های زیر books/languages (به‌صورت تازه، بدون کش). */
    suspend fun listBooks(): List<BookNode> = withContext(Dispatchers.IO) {
        val base = "https://api.github.com/repos/${GithubConfig.OWNER}/${GithubConfig.REPO}"
        var (code, text) = httpGet("$base/git/trees/main?recursive=1")
        if (code == 404) {
            val (rc, rt) = httpGet(base)
            val branch = if (rc in 200..299) {
                runCatching { JsonParser.parseString(rt).asJsonObject.get("default_branch").asString }.getOrNull()
            } else null
            if (!branch.isNullOrBlank() && branch != "main") {
                val again = httpGet("$base/git/trees/$branch?recursive=1")
                code = again.first
                text = again.second
            }
        }
        if (code !in 200..299) throw IOException(AppLang.t("دریافت فهرست مخزن ناموفق بود (کد $code).", "Getting the repository list failed (code $code)."))

        val prefix = "$BOOKS_ROOT/"
        val tree = JsonParser.parseString(text).asJsonObject.getAsJsonArray("tree")
        val out = ArrayList<BookNode>()
        for (el in tree) {
            val o = el.asJsonObject
            val path = o.get("path")?.asString ?: continue
            if (!path.startsWith(prefix)) continue
            val type = o.get("type")?.asString ?: continue
            if (type != "blob" && type != "tree") continue
            out.add(
                BookNode(
                    rel = path.removePrefix(prefix),
                    isDir = type == "tree",
                    size = o.get("size")?.takeIf { !it.isJsonNull }?.asLong ?: 0L
                )
            )
        }
        out
    }
}

/**
 * حذف دیکشنری از مخزن گیت‌هاب بدون پاک‌کردن اطلاعات Firestore.
 *
 * ترتیب کار (برای اینکه هیچ‌وقت سند با لینک مرده در فهرست نماند):
 *  ۱) وضعیت سند → withdrawn (از فهرست‌ها و صفحهٔ دانلود خارج می‌شود؛ githubPath فعلاً می‌ماند چون Worker با آن مالکیت را می‌سنجد)
 *  ۲) Worker فایل‌ها را از گیت‌هاب پاک می‌کند
 *  ۳) downloadUrl/githubPath خالی می‌شود؛ باقی اطلاعات سند (نام، توضیح، تعداد واژه، سازنده…) در Firestore می‌ماند
 * دیکشنری محلی و پشتیبان ابری کاربر دست‌نخورده‌اند و کاربر هر وقت خواست دوباره می‌تواند منتشرش کند.
 */
object GithubRemoval {
    val RULES_MSG: String get() =
        AppLang.t("قوانین Firestore به‌روز نیستند؛ فایل firebase/firestore.rules را در کنسول Firebase منتشر (Publish) کنید.", "The Firestore rules aren't up to date; publish the file firebase/firestore.rules in the Firebase console.")

    private fun isDenied(e: Exception) =
        e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED

    /**
     * @param deleteDocToo فقط برای ادمین: بعد از حذف فایل‌ها، خودِ سند Firestore هم پاک شود.
     */
    suspend fun remove(fileId: String, deleteDocToo: Boolean = false) {
        val ref = FirebaseFirestore.getInstance().collection(PublishedFiles.COLLECTION).document(fileId)
        val snap = try {
            ref.get().await()
        } catch (e: FirebaseFirestoreException) {
            if (isDenied(e)) throw FileOwnershipException(PublishedFiles.NOT_OWNER_MSG)
            throw e
        }
        if (!snap.exists()) throw IllegalStateException(AppLang.t("این فایل در فضای عمومی ثبت نشده است.", "This file isn't registered in the public space."))

        val path = snap.getString("githubPath").orEmpty()
        val prevStatus = snap.getString("status") ?: "pending"
        val admin = AuthRepository.isAdmin()

        // ۱) خروج از فهرست‌ها
        if (!deleteDocToo && prevStatus != "withdrawn") {
            try {
                ref.update("status", "withdrawn", "updatedAt", FieldValue.serverTimestamp()).await()
            } catch (e: FirebaseFirestoreException) {
                if (isDenied(e)) throw IllegalStateException(RULES_MSG)
                throw e
            }
        }

        // ۲) حذف فایل‌ها از گیت‌هاب
        if (path.isNotBlank()) {
            try {
                GithubAdminApi.deleteDictionaryFiles(fileId, path)
            } catch (t: Throwable) {
                // ادمین می‌تواند وضعیت قبلی را برگرداند؛ سازنده نه (قانون Firestore فقط pending/withdrawn را می‌پذیرد).
                if (admin && !deleteDocToo && prevStatus != "withdrawn") {
                    withContext(NonCancellable) { runCatching { ref.update("status", prevStatus).await() } }
                }
                throw t
            }
        }

        // ۳) پاک‌سازی لینک (یا حذف کامل سند)
        try {
            if (deleteDocToo) {
                ref.delete().await()
            } else {
                ref.update(
                    "downloadUrl", "",
                    "githubPath", "",
                    "sizeBytes", 0L,
                    "removedAt", FieldValue.serverTimestamp(),
                    "updatedAt", FieldValue.serverTimestamp()
                ).await()
            }
        } catch (e: FirebaseFirestoreException) {
            if (isDenied(e)) throw IllegalStateException(RULES_MSG)
            throw e
        }

        PublishedFiles.invalidate()
        GithubApi.invalidate()
    }
}
