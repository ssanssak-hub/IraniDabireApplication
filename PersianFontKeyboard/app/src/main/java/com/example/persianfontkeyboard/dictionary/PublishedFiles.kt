package com.example.persianfontkeyboard.dictionary

import android.content.Context
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import com.example.persianfontkeyboard.AppLang

/** فایلی که مالکش کس دیگری است (یا اجازهٔ نوشتن ندارید). */
class FileOwnershipException(message: String) : IllegalStateException(message)

/** نتیجهٔ بررسی یک fileId در Firestore پیش از آپلود. */
sealed class FileCheck {
    /** سندی با این fileId نیست؛ فایل جدید است. */
    object New : FileCheck()

    /** سند هست و سازنده‌اش کاربر فعلی است. */
    class Mine(val status: String, val rejectReason: String) : FileCheck()

    /** سند هست و مال کس دیگری است. */
    object NotMine : FileCheck()

    /**
     * Firestore اجازهٔ خواندن نداد. قوانین برای سندِ «وجودنداشته» و «سندِ تأییدنشدهٔ دیگری» هر دو همین پاسخ را
     * می‌دهند؛ پس تصمیم نهایی با تلاش برای ساختن سند است (قوانین create/update را جدا می‌سنجند).
     */
    object Unknown : FileCheck()
}

/** یک فایل ثبت‌شدهٔ گیت‌هاب در Firestore. */
class PublishedDoc(
    val id: String,
    val githubPath: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val status: String,
    val authorId: String
)

/**
 * ثبت و مدیریت فایل‌های اشتراکی در Firestore (کالکشن dictionaries؛ نام سند = fileId):
 *  - فقط سازنده (authorId) می‌تواند ویرایش یا حذف کند؛ قوانین Firestore هم همین را اجبار می‌کنند.
 *  - فایل جدید با status = "pending" ساخته می‌شود تا ادمین تأیید کند (ادمین: approved، مثل DictionaryPublisher).
 *  - مرور داخل اپ از روی همین سندها ساخته می‌شود: تأییدنشده‌ها فقط برای سازنده و ادمین دیده می‌شوند.
 */
object PublishedFiles {
    const val COLLECTION = "dictionaries"
    const val SOURCE = "github"
    private const val CACHE_MS = 2 * 60 * 1000L
    val NOT_OWNER_MSG: String get() =
        AppLang.t("این فایل قبلاً توسط کاربر دیگری ثبت شده است؛ فقط سازندهٔ فایل می‌تواند آن را ویرایش یا حذف کند.", "This file was already registered by another user; only the file's creator can edit or delete it.")

    private fun db() = FirebaseFirestore.getInstance()
    private fun col() = db().collection(COLLECTION)

    @Volatile
    private var cache: Pair<Long, List<PublishedDoc>>? = null

    fun invalidateCache() {
        cache = null
    }

    fun invalidate() = invalidateCache()

    suspend fun check(fileId: String): FileCheck {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        return try {
            val snap = col().document(fileId).get().await()
            when {
                !snap.exists() -> FileCheck.New
                snap.getString("authorId") == uid ->
                    FileCheck.Mine(snap.getString("status") ?: "pending", snap.getString("rejectReason") ?: "")
                else -> FileCheck.NotMine
            }
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) FileCheck.Unknown else throw e
        }
    }

    /** حذف سند؛ فقط اگر سازنده باشید. (فایل خام در گیت‌هاب را فقط مدیر مخزن می‌تواند پاک کند.) */
    suspend fun delete(fileId: String) {
        if (check(fileId) !is FileCheck.Mine) throw FileOwnershipException(NOT_OWNER_MSG)
        try {
            col().document(fileId).delete().await()
        } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) throw FileOwnershipException(NOT_OWNER_MSG)
            throw e
        }
        invalidate()
    }

    // ------------------------------------------------------------------ فهرست قابل‌نمایش

    private fun parse(d: DocumentSnapshot): PublishedDoc? {
        val path = d.getString("githubPath") ?: return null
        val url = d.getString("downloadUrl") ?: return null
        if (path.isBlank() || url.isBlank() || !path.startsWith(GithubConfig.ROOT + "/")) return null
        return PublishedDoc(
            d.id, path, url, d.getLong("sizeBytes") ?: 0L,
            d.getString("status") ?: "pending", d.getString("authorId") ?: ""
        )
    }

    /** تأییدشده‌ها + (برای کاربر واردشده) فایل‌های خودش + (برای ادمین) همهٔ تأییدنشده‌ها. */
    private suspend fun visibleDocs(force: Boolean): List<PublishedDoc> {
        val now = System.currentTimeMillis()
        cache?.let { if (!force && now - it.first < CACHE_MS) return it.second }

        val result = LinkedHashMap<String, PublishedDoc>()
        suspend fun run(q: Query) {
            q.limit(500).get().await().documents.mapNotNull { parse(it) }.forEach { result[it.id] = it }
        }
        run(col().whereEqualTo("source", SOURCE).whereEqualTo("status", "approved"))

        val user = AuthRepository.currentUser()
        if (user != null) {
            // نبودنِ دسترسی یا اینترنتِ لحظه‌ای نباید فهرست تأییدشده‌ها را خراب کند.
            try {
                run(col().whereEqualTo("source", SOURCE).whereEqualTo("authorId", user.uid))
                if (AuthRepository.isAdmin()) run(col().whereEqualTo("source", SOURCE).whereEqualTo("status", "pending"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // فقط همان تأییدشده‌ها
            }
        }
        return result.values.toList().also { cache = now to it }
    }

    /** محتوای یک «پوشه» (زبان ← کاربر ← فایل) که از مسیر githubPath سندها ساخته می‌شود. */
    suspend fun listFolder(path: String, force: Boolean = false): List<GhEntry> {
        val prefix = "$path/"
        val uid = AuthRepository.currentUser()?.uid
        val dirs = LinkedHashMap<String, GhEntry>()
        val files = ArrayList<GhEntry>()
        for (doc in visibleDocs(force)) {
            if (!doc.githubPath.startsWith(prefix)) continue
            val rel = doc.githubPath.removePrefix(prefix)
            if (rel.isEmpty()) continue
            val first = rel.substringBefore('/')
            if (rel.contains('/')) {
                dirs.getOrPut(first) { GhEntry(first, prefix + first, true, 0L, null) }
            } else {
                files.add(
                    GhEntry(rel, doc.githubPath, false, doc.sizeBytes, doc.downloadUrl, doc.status, doc.authorId == uid)
                )
            }
        }
        return dirs.values.sortedBy { it.name.lowercase() } + files.sortedBy { it.name.lowercase() }
    }
}

/** نتیجهٔ ثبت: status یکی از pending (منتظر ادمین) یا approved (ادمین) است. */
class PublishResult(
    val fileId: String,
    val status: String,
    val downloadUrl: String,
    val isUpdate: Boolean,
    val upload: UploadResult
)

/**
 * جریان کامل «اشتراک عمومی»: بررسی مالکیت ← ثبت سند ← آپلود در گیت‌هاب ← تکمیل سند.
 * سند اول ساخته می‌شود (مثل یک قفل)؛ اگر آپلود شکست بخورد سندِ تازه‌ساخته پاک می‌شود.
 */
object GithubPublisher {

    suspend fun publish(
        ctx: Context,
        repo: DictionaryRepository,
        d: DictionaryEntity,
        format: ExportFormat,
        audioMode: AudioMode,
        onProgress: (done: Int, total: Int, fileName: String) -> Unit = { _, _, _ -> }
    ): PublishResult {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val words = repo.wordsOf(d.id)
        if (words.isEmpty()) throw IllegalStateException(AppLang.t("دیکشنری خالی است.", "The dictionary is empty."))

        // آیدی اختصاصی پیش از آپلود تضمین می‌شود (نام پوشهٔ گیت‌هاب و فیلد authorHandle)
        val handle = ProfileRepository.currentHandle()

        val fileId = FileIds.getOrCreate(ctx, d.id)
        val state = PublishedFiles.check(fileId)
        if (state is FileCheck.NotMine) throw FileOwnershipException(PublishedFiles.NOT_OWNER_MSG)

        val admin = AuthRepository.isAdmin()
        val status = if (admin) "approved" else "pending"
        val created = state !is FileCheck.Mine
        val ref = FirebaseFirestore.getInstance().collection(PublishedFiles.COLLECTION).document(fileId)

        // زبان و خط از روی واژه‌ها (نه فقط «چندزبانه» پیش‌فرضِ دیکشنری)
        val eff = DictionaryIdentity.effective(d, words)
        val fields = HashMap<String, Any>().apply {
            put("fileId", fileId)
            put("source", PublishedFiles.SOURCE)
            put("name", d.name)
            put("description", d.description)
            put("language", DictionaryIdentity.label(eff.language))
            put("script", eff.script)
            put("direction", d.direction)
            put("authorId", user.uid)
            put("authorName", GithubUploader.publicUserName())
            put("authorHandle", handle)
            put("wordCount", words.size)
            put("version", d.version)
            put("level", "")
            put("customFields", d.customFields)
            put("tags", emptyList<String>())
            put("format", format.ext)
            put("audioMode", AudioSupport.resolve(format, audioMode).name)
        }

        suspend fun rollback() {
            if (created) withContext(NonCancellable) { runCatching { ref.delete().await() } }
        }

        // ۱) سند جدید همین حالا ساخته می‌شود (downloadUrl خالی ⇒ تا پایان آپلود در هیچ فهرستی نیست).
        if (created) {
            try {
                ref.set(
                    HashMap(fields).apply {
                        put("status", status)
                        put("downloadUrl", "")
                        put("sizeBytes", 0L)
                        put("createdAt", FieldValue.serverTimestamp())
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                ).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    throw FileOwnershipException(PublishedFiles.NOT_OWNER_MSG)
                }
                throw e
            }
        } else if (state is FileCheck.Mine && state.status != "pending" && !admin) {
            // ویرایش فایل تأییدشده/ردشده باید دوباره به صف تأیید برگردد؛ پیش از آپلود مطمئن می‌شویم قوانین اجازه می‌دهند.
            try {
                ref.update("status", "pending", "updatedAt", FieldValue.serverTimestamp()).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    throw IllegalStateException(
                        AppLang.t("قوانین فعلی Firestore اجازهٔ ویرایش فایل تأییدشده را نمی‌دهند؛ ", "The current Firestore rules don't allow editing an approved file; ") +
                            AppLang.t("بلوک پیشنهادی قوانین (firestore.rules.suggested.txt) را منتشر کنید.", "publish the suggested rules block (firestore.rules.suggested.txt).")
                    )
                }
                throw e
            }
        }

        // ۲) آپلود در گیت‌هاب
        val up = try {
            GithubUploader.upload(ctx, repo, d, format, audioMode, onProgress)
        } catch (t: Throwable) {
            rollback()
            throw t
        }

        // ۳) تکمیل سند با لینک و مسیر
        val path = "${GithubConfig.ROOT}/${up.language}/${up.user}/${up.files.last().fileName}"
        try {
            ref.update(
                HashMap(fields).apply {
                    put("status", status)
                    put("downloadUrl", up.mainUrl)
                    put("githubPath", path)
                    put("sizeBytes", up.mainSize)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            ).await()
        } catch (t: Throwable) {
            rollback()
            throw t
        }

        FileIds.setPublished(ctx, d.id, true)
        PublishedFiles.invalidate()
        return PublishResult(fileId, status, up.mainUrl, isUpdate = !created, upload = up)
    }
}
