package com.example.persianfontkeyboard.dictionary

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import com.example.persianfontkeyboard.AppLang

/** واژه‌ای که ارسال عمومی‌اش به‌خاطر نبود اینترنت در صف مانده است. failed خالی = هنوز در صف. */
data class QueuedWord(
    val word: WordEntity,
    val uid: String,
    val queuedAt: Long,
    val failed: String = "",
    /** مقصدهای هنوز ارسال‌نشده: "" = استخر مشترک، غیر از آن شناسهٔ دیکشنری عمومی */
    val targets: List<String>? = null
)

/** صف ارسال آفلاین؛ با WorkManager هر وقت اینترنت آمد خودکار ارسال می‌شود. */
object SyncQueue {
    private const val PREFS = "dictionary_syncqueue"
    private const val KEY = "items"
    private val gson = Gson()
    private val type = object : TypeToken<List<QueuedWord>>() {}.type

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun list(c: Context): List<QueuedWord> {
        val s = prefs(c).getString(KEY, null) ?: return emptyList()
        return try { gson.fromJson<List<QueuedWord>>(s, type) ?: emptyList() } catch (e: Exception) { emptyList() }
    }

    @Synchronized
    private fun save(c: Context, items: List<QueuedWord>) {
        prefs(c).edit().putString(KEY, gson.toJson(items)).apply()
    }

    @Synchronized
    fun add(c: Context, w: WordEntity, uid: String, targets: List<String> = listOf("")) {
        save(c, list(c).filter { it.word.id != w.id } + QueuedWord(w, uid, System.currentTimeMillis(), "", targets))
    }

    @Synchronized
    fun setTargets(c: Context, wordId: String, targets: List<String>) {
        save(c, list(c).map { if (it.word.id == wordId) it.copy(targets = targets) else it })
    }

    @Synchronized
    fun remove(c: Context, wordId: String) {
        save(c, list(c).filter { it.word.id != wordId })
    }

    @Synchronized
    fun markFailed(c: Context, wordId: String, reason: String) {
        save(c, list(c).map { if (it.word.id == wordId) it.copy(failed = reason.ifBlank { AppLang.t("نامشخص", "Unknown") }) else it })
    }

    @Synchronized
    fun retry(c: Context, wordId: String) {
        save(c, list(c).map { if (it.word.id == wordId) it.copy(failed = "") else it })
    }

    fun pendingCount(c: Context): Int = list(c).count { it.failed.isEmpty() }

    fun schedule(c: Context) {
        val req = OneTimeWorkRequestBuilder<DictionarySyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(c.applicationContext)
            .enqueueUniqueWork("dictionary_sync", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
}

class DictionarySyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result {
        val c = applicationContext
        val user = AuthRepository.currentUser() ?: return Result.success()
        val items = SyncQueue.list(c).filter { it.uid == user.uid && it.failed.isEmpty() }
        if (items.isEmpty()) return Result.success()

        var sent = 0
        var retry = false
        runBlocking {
            val admin = AuthRepository.isAdmin()
            for (q in items) {
                val remaining = ArrayList(q.targets ?: listOf(""))
                var failedReason: Throwable? = null
                for (t in q.targets ?: listOf("")) {
                    val r = runSafely {
                        // اگر ارسال قبلی (مثلاً نوشتن در صف داخلی Firestore) رسیده باشد، دوباره نمی‌نویسیم.
                        val exists = try {
                            FirebaseFirestore.getInstance().collection("words")
                                .document(DictionaryRemote.docIdFor(q.word.id, t)).get().await().exists()
                        } catch (e: FirebaseFirestoreException) {
                            false
                        }
                        if (!exists) DictionaryRemote.submitWord(q.word, admin, t)
                    }
                    if (r.isSuccess) {
                        remaining.remove(t)
                        SyncQueue.setTargets(c, q.word.id, ArrayList(remaining))
                    } else {
                        failedReason = r.exceptionOrNull()
                        break
                    }
                }
                val err = failedReason
                if (err == null) {
                    SyncQueue.remove(c, q.word.id)
                    sent++
                } else if (DictionaryRemote.isOffline(err)) {
                    retry = true
                } else {
                    SyncQueue.markFailed(c, q.word.id, friendlyError(err))
                }
            }
        }
        if (sent > 0 && DictionaryNotifications.isEnabled(c)) {
            DictionaryNotifications.notify(c, 7110, AppLang.t("ارسال واژه‌ها انجام شد", "Sending words finished"), AppLang.t("$sent واژه از صف ارسال، برای بررسی فرستاده شد.", "$sent words from the sending queue were sent for review."))
        }
        return if (retry) Result.retry() else Result.success()
    }
}
