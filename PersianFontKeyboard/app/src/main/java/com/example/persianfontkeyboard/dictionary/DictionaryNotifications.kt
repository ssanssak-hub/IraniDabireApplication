package com.example.persianfontkeyboard.dictionary

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import com.example.persianfontkeyboard.AppLang

/** اعلان‌های فرهنگ واژگان: نتیجهٔ بررسی واژه/دیکشنری شما، دیکشنری جدید و نسخهٔ تازهٔ دیکشنری‌های دانلودشده. */
object DictionaryNotifications {
    private const val WORK = "dictionary_updates"
    private const val CHANNEL = "dictionary_updates"
    private const val PREFS = "dictionary_notify"

    fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun isEnabled(c: Context) = prefs(c).getBoolean("enabled", false)

    fun setEnabled(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean("enabled", on).apply()
        val wm = WorkManager.getInstance(c.applicationContext)
        if (on) {
            val req = PeriodicWorkRequestBuilder<DictionaryNotifyWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        } else {
            wm.cancelUniqueWork(WORK)
        }
    }

    /** ساخت کانال اعلان (چندبار صدا زدنش بی‌ضرر است). FCM هم از همین کانال (default_notification_channel_id) استفاده می‌کند. */
    fun ensureChannel(c: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            c.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, AppLang.t("فرهنگ واژگان", "Dictionary"), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    fun notify(c: Context, id: Int, title: String, text: String) {
        val mgr = NotificationManagerCompat.from(c)
        if (!mgr.areNotificationsEnabled()) return
        ensureChannel(c)
        val open = PendingIntent.getActivity(
            c, id,
            Intent(c, DictionaryHubActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            mgr.notify(id, n)
        } catch (_: SecurityException) {
        }
    }
}

class DictionaryNotifyWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {

    override fun doWork(): Result =
        try {
            runBlocking { check() }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }

    private suspend fun check() {
        val c = applicationContext
        val p = DictionaryNotifications.prefs(c)

        // ۱) دیکشنری جدید و نسخهٔ تازه
        val dicts = RemoteDictionaries.list()
        val seen = p.getStringSet("seen_dicts", null)
        val first = seen == null
        val seenNow = (seen ?: emptySet()).toMutableSet()
        val fresh = ArrayList<RemoteDictionary>()
        val updated = ArrayList<RemoteDictionary>()
        for (d in dicts) {
            if (seenNow.add(d.id) && !first) fresh.add(d)
            val installed = DownloadRegistry.version(c, d.id)
            if (installed != null && installed < d.version && p.getInt("notified_v_${d.id}", 0) < d.version) {
                updated.add(d)
                p.edit().putInt("notified_v_${d.id}", d.version).apply()
            }
        }
        p.edit().putStringSet("seen_dicts", seenNow).apply()
        if (fresh.isNotEmpty()) {
            DictionaryNotifications.notify(
                c, 7101, AppLang.t("دیکشنری جدید در فرهنگ واژگان", "A new dictionary in the Dictionary"),
                fresh.joinToString("، ") { it.name }
            )
        }
        if (updated.isNotEmpty()) {
            DictionaryNotifications.notify(
                c, 7102, AppLang.t("به‌روزرسانی دیکشنری", "Dictionary update"),
                AppLang.t("نسخهٔ تازه برای: ", "New version for: ") + updated.joinToString("، ") { it.name }
            )
        }

        val user = AuthRepository.currentUser() ?: return
        val db = FirebaseFirestore.getInstance()

        // ۲) نتیجهٔ بررسی واژه‌های من
        val key = "word_status_${user.uid}"
        val old = p.getString(key, null)?.split(';')?.filter { it.contains('=') }
            ?.associate { it.substringBefore('=') to it.substringAfter('=') }
        val snap = db.collection("words").whereEqualTo("contributorId", user.uid).limit(300).get().await()
        val now = snap.documents.associate { it.id to (it.getString("status") ?: "") }
        if (old != null) {
            val approved = now.count { (id, s) -> s == "approved" && old[id] == "pending" }
            val rejected = now.count { (id, s) -> s == "rejected" && old[id] == "pending" }
            if (approved > 0) DictionaryNotifications.notify(c, 7103, AppLang.t("واژهٔ شما تأیید شد", "Your word was approved"), AppLang.t("$approved واژه از ارسال‌های شما تأیید شد.", "$approved words of your submissions were approved."))
            if (rejected > 0) DictionaryNotifications.notify(c, 7104, AppLang.t("واژهٔ شما رد شد", "Your word was rejected"), AppLang.t("$rejected واژه رد شد؛ دلیل را در «ارسال‌های من» ببینید.", "$rejected words were rejected; see the reason in “My submissions”."))
        }
        p.edit().putString(key, now.entries.joinToString(";") { "${it.key}=${it.value}" }).apply()

        // ۳) نتیجهٔ بررسی دیکشنری‌های منتشرشدهٔ من
        for ((localId, rid) in DictionaryPublisher.allRemoteIds(c)) {
            val st = runCatching { DictionaryPublisher.remoteStatus(c, localId) }.getOrNull() ?: continue
            val k = "dict_status_$rid"
            val prev = p.getString(k, null)
            if (prev == "pending" && st.first != "pending") {
                DictionaryNotifications.notify(
                    c, 7105 + (rid.hashCode() and 0xFF),
                    if (st.first == "approved") AppLang.t("دیکشنری شما منتشر شد", "Your dictionary was published") else AppLang.t("دیکشنری شما رد شد", "Your dictionary was rejected"),
                    if (st.first == "approved") AppLang.t("دیکشنری شما اکنون برای همه قابل دانلود است.", "Your dictionary can now be downloaded by everyone.") else st.second.ifBlank { AppLang.t("دلیلی ثبت نشده است.", "No reason was recorded.") }
                )
            }
            p.edit().putString(k, st.first).apply()
        }
    }
}
