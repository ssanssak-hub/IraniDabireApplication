package com.example.persianfontkeyboard

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import java.util.Locale

/**
 * منطق «دانلود و به‌روزرسانی فونت»: مقایسهٔ نسخه، نصب رمزنگاری‌شده، و تنظیمات اعلان/دانلود خودکار.
 *
 * معیار «نسخهٔ جدید» (طبق خواستهٔ سازنده):
 *   ۱) نام فونت هم‌سان باشد (مقایسه بدون حساسیت به بزرگی/کوچکی حروف)، و
 *   ۲) نسخهٔ داخلی فونت (fontRevision) در مخزن بزرگ‌تر باشد،
 *      یا نسخه برابر ولی SHA-256 فایل فرق کند (فونت اصلاح شده ولی شمارهٔ نسخه بالا نرفته).
 * فونت‌های همراه برنامه (داخل APK) هم همین‌طور مقایسه می‌شوند؛ نسخهٔ دانلودشده‌شان رمزنگاری و جایگزین می‌شود
 * ولی خود فایل داخل APK هرگز حذف یا ویرایش نمی‌شود.
 */
object FontUpdateManager {

    private const val TAG = "FontUpdate"
    private const val PREFS = "font_update_prefs"

    private const val K_NOTIFY_ALL = "notify_all"
    private const val K_AUTO_ALL = "auto_all"
    private const val K_WIFI_ONLY = "wifi_only"
    private const val K_NOTIFY_SET = "notify_set"
    private const val K_AUTO_SET = "auto_set"
    private const val K_UPDATE_SET = "update_available_set"
    private const val K_CATALOG = "catalog_cache"
    private const val K_LAST_CHECK = "last_check_at"
    private const val K_NOTIFIED_PREFIX = "notified_"

    enum class Status { NOT_INSTALLED, UP_TO_DATE, UPDATE_AVAILABLE }

    /** BUNDLED: همراه برنامه · BUNDLED_UPDATED: همراه برنامه با نسخهٔ دانلودشده · DOWNLOADED: فقط دانلودی */
    enum class Kind { BUNDLED, BUNDLED_UPDATED, DOWNLOADED }

    class LocalInfo(
        val name: String,
        val kind: Kind,
        val family: String,
        val revisionMilli: Long,
        val sha256: String
    )

    class CheckReport(
        val catalog: List<FontRemote.RemoteFont>,
        val updates: List<FontRemote.RemoteFont>
    )

    sealed class InstallResult {
        class Ok(val entry: SecureFontStore.Entry) : InstallResult()
        class Fail(val message: String) : InstallResult()
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun lk(name: String): String = name.lowercase(Locale.ROOT)

    private fun getSet(c: Context, key: String): Set<String> =
        HashSet(prefs(c).getStringSet(key, emptySet()) ?: emptySet<String>())

    private fun putSet(c: Context, key: String, set: Set<String>) {
        prefs(c).edit().putStringSet(key, HashSet(set)).apply()
    }

    // ---------------------------------------------------------------- اطلاعات فونت محلی

    private val bundledMeta = HashMap<String, Triple<String, Long, String>>() // نام کوچک → (خانواده، نسخه، sha)

    private fun bundledInfo(context: Context, bundledName: String): LocalInfo? {
        val k = lk(bundledName)
        val cached = synchronized(bundledMeta) { bundledMeta[k] }
        if (cached != null) return LocalInfo(bundledName, Kind.BUNDLED, cached.first, cached.second, cached.third)
        return try {
            val bytes = context.applicationContext.assets.open("fonts/$bundledName").use { it.readBytes() }
            val info = FontMeta.read(bytes, bundledName)
            val sha = FontMeta.sha256(bytes)
            synchronized(bundledMeta) { bundledMeta[k] = Triple(info.family, info.revisionMilli, sha) }
            LocalInfo(bundledName, Kind.BUNDLED, info.family, info.revisionMilli, sha)
        } catch (_: Exception) {
            null
        }
    }

    /** اطلاعات فونتِ نصب‌شده با این نام (همراه برنامه یا دانلودی)؛ اگر نیست null. روی نخ پس‌زمینه صدا بزنید. */
    fun localInfo(context: Context, name: String): LocalInfo? {
        val app = context.applicationContext
        val entry = SecureFontStore.get(app, name)
        if (entry != null) {
            val bundled = FontManager.bundledNameFor(app, name)
            return LocalInfo(
                entry.name,
                if (bundled != null) Kind.BUNDLED_UPDATED else Kind.DOWNLOADED,
                entry.family,
                entry.revisionMilli,
                entry.sha256
            )
        }
        val b = FontManager.bundledNameFor(app, name) ?: return null
        return bundledInfo(app, b)
    }

    fun statusOf(local: LocalInfo?, remote: FontRemote.RemoteFont): Status {
        if (local == null) return Status.NOT_INSTALLED
        if (!remote.hasVersionInfo) return Status.UP_TO_DATE // فهرست قدیمی؛ نسخه‌ای برای مقایسه نیست
        if (remote.revisionMilli > local.revisionMilli) return Status.UPDATE_AVAILABLE
        if (remote.revisionMilli == local.revisionMilli && !remote.sha256.equals(local.sha256, ignoreCase = true)) {
            return Status.UPDATE_AVAILABLE
        }
        return Status.UP_TO_DATE
    }

    // ---------------------------------------------------------------- بررسی مخزن

    /** فهرست مخزن را می‌گیرد و فونت‌های دارای نسخهٔ جدید را مشخص می‌کند. FetchException می‌اندازد. */
    fun check(context: Context): CheckReport {
        val app = context.applicationContext
        val catalog = FontRemote.fetchCatalog()
        saveCatalog(app, catalog)
        val updates = ArrayList<FontRemote.RemoteFont>()
        for (r in catalog) {
            if (statusOf(localInfo(app, r.file), r) == Status.UPDATE_AVAILABLE) updates.add(r)
        }
        putSet(app, K_UPDATE_SET, updates.map { lk(it.file) }.toSet())
        prefs(app).edit().putLong(K_LAST_CHECK, System.currentTimeMillis()).apply()
        return CheckReport(catalog, updates)
    }

    private fun saveCatalog(c: Context, list: List<FontRemote.RemoteFont>) {
        prefs(c).edit().putString(K_CATALOG, FontRemote.toManifestJson(list)).apply()
    }

    /** آخرین فهرستِ دریافت‌شده (برای نمایش آفلاین)؛ اگر هنوز چیزی نگرفته‌ایم خالی. */
    fun cachedCatalog(c: Context): List<FontRemote.RemoteFont> {
        val text = prefs(c).getString(K_CATALOG, null) ?: return emptyList()
        return FontRemote.parseManifest(text) ?: emptyList()
    }

    fun lastCheckAt(c: Context): Long = prefs(c).getLong(K_LAST_CHECK, 0L)

    /** طبق آخرین بررسی، آیا برای این فونت نسخهٔ جدید هست؟ (بدون شبکه؛ برای نشان‌دادن آیکون) */
    fun hasUpdate(c: Context, name: String): Boolean = getSet(c, K_UPDATE_SET).contains(lk(name))

    private fun clearUpdateFlag(c: Context, name: String) {
        val set = getSet(c, K_UPDATE_SET).toMutableSet()
        if (set.remove(lk(name))) putSet(c, K_UPDATE_SET, set)
        prefs(c).edit().remove(K_NOTIFIED_PREFIX + lk(name)).apply()
    }

    // ---------------------------------------------------------------- دانلود و نصب

    /**
     * دانلود، اعتبارسنجی (SHA-256 و بازشدنِ فونت توسط اندروید) و ذخیرهٔ رمزنگاری‌شده.
     * اگر هر مرحله شکست بخورد، نسخهٔ قبلیِ فونت دست‌نخورده می‌ماند. روی نخ پس‌زمینه صدا بزنید.
     * اگر نام فونت با یکی از فونت‌های همراه برنامه هم‌سان باشد، همان فونت آپدیت می‌شود.
     */
    fun downloadAndInstall(
        context: Context,
        remote: FontRemote.RemoteFont,
        onProgress: (Long, Long) -> Unit
    ): InstallResult {
        val app = context.applicationContext
        val bytes = try {
            FontRemote.download(remote, onProgress)
        } catch (e: Exception) {
            return InstallResult.Fail(e.message ?: AppLang.t("دانلود ناموفق بود", "The download failed"))
        }
        if (!SecureFontStore.canLoad(app, bytes)) {
            return InstallResult.Fail(AppLang.t("اندروید نتوانست این فونت را باز کند", "Android couldn't open this font"))
        }
        val storeName = FontManager.bundledNameFor(app, remote.file) ?: remote.file
        val info = FontMeta.read(bytes, remote.file)
        val entry = try {
            SecureFontStore.install(app, storeName, bytes, info)
        } catch (e: Exception) {
            Log.w(TAG, "install failed", e)
            return InstallResult.Fail(AppLang.t("ذخیرهٔ رمزنگاری‌شدهٔ فونت ناموفق بود", "Saving the encrypted font failed"))
        }
        FontManager.evictTypeface(storeName)
        clearUpdateFlag(app, remote.file)
        return InstallResult.Ok(entry)
    }

    // ---------------------------------------------------------------- تنظیمات اعلان / دانلود خودکار

    fun isNotifyAll(c: Context): Boolean = prefs(c).getBoolean(K_NOTIFY_ALL, false)
    fun isAutoAll(c: Context): Boolean = prefs(c).getBoolean(K_AUTO_ALL, false)
    fun isWifiOnly(c: Context): Boolean = prefs(c).getBoolean(K_WIFI_ONLY, true)

    fun isNotify(c: Context, name: String): Boolean = isNotifyAll(c) || getSet(c, K_NOTIFY_SET).contains(lk(name))
    fun isAuto(c: Context, name: String): Boolean = isAutoAll(c) || getSet(c, K_AUTO_SET).contains(lk(name))

    fun setNotifyAll(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_NOTIFY_ALL, on).apply()
        FontUpdateScheduler.onSettingsChanged(c)
    }

    fun setAutoAll(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_AUTO_ALL, on).apply()
        FontUpdateScheduler.onSettingsChanged(c)
    }

    fun setWifiOnly(c: Context, on: Boolean) {
        prefs(c).edit().putBoolean(K_WIFI_ONLY, on).apply()
    }

    fun setNotify(c: Context, name: String, on: Boolean) {
        val set = getSet(c, K_NOTIFY_SET).toMutableSet()
        if (on) set.add(lk(name)) else set.remove(lk(name))
        putSet(c, K_NOTIFY_SET, set)
        if (on) prefs(c).edit().remove(K_NOTIFIED_PREFIX + lk(name)).apply() // اگر نسخهٔ جدیدی هست همین حالا خبر بده
        FontUpdateScheduler.onSettingsChanged(c)
    }

    fun setAuto(c: Context, name: String, on: Boolean) {
        val set = getSet(c, K_AUTO_SET).toMutableSet()
        if (on) set.add(lk(name)) else set.remove(lk(name))
        putSet(c, K_AUTO_SET, set)
        FontUpdateScheduler.onSettingsChanged(c)
    }

    /** آیا هیچ اعلان یا دانلود خودکاری فعال است؟ (اگر نه، کار پس‌زمینه اصلاً زمان‌بندی نمی‌شود) */
    fun anyBackgroundEnabled(c: Context): Boolean =
        anyFontBackgroundEnabled(c) || EmojiFontManager.anyBackgroundEnabled(c)

    private fun anyFontBackgroundEnabled(c: Context): Boolean =
        isNotifyAll(c) || isAutoAll(c) ||
            getSet(c, K_NOTIFY_SET).isNotEmpty() || getSet(c, K_AUTO_SET).isNotEmpty()

    // ---------------------------------------------------------------- کار پس‌زمینه

    private fun stampOf(r: FontRemote.RemoteFont): String = "${r.revisionMilli}:${r.sha256}"

    private fun wasNotified(c: Context, r: FontRemote.RemoteFont): Boolean =
        prefs(c).getString(K_NOTIFIED_PREFIX + lk(r.file), null) == stampOf(r)

    private fun markNotified(c: Context, r: FontRemote.RemoteFont) {
        prefs(c).edit().putString(K_NOTIFIED_PREFIX + lk(r.file), stampOf(r)).apply()
    }

    private fun isMetered(c: Context): Boolean = try {
        val cm = c.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.isActiveNetworkMetered
    } catch (_: Exception) {
        true
    }

    /**
     * یک دور بررسی در پس‌زمینه: برای فونت‌هایی که «دانلود خودکار» دارند نسخهٔ جدید را می‌گیرد
     * (اگر «فقط وای‌فای» روشن است و شبکه حجمی است، فقط خبر می‌دهد) و برای فونت‌هایی که «اعلان» دارند،
     * برای هر نسخهٔ جدید فقط یک‌بار اعلان می‌فرستد. روی نخ پس‌زمینه صدا بزنید.
     */
    fun runBackgroundCheck(context: Context) {
        val app = context.applicationContext
        // فونت‌های ایموجی (پوشهٔ imoji-fonts) هم در همین دور بررسی می‌شوند
        try {
            EmojiFontManager.runBackgroundCheck(app)
        } catch (e: Exception) {
            Log.w(TAG, "emoji font check failed: ${e.message}")
        }
        if (!anyFontBackgroundEnabled(app)) return
        val report = try {
            check(app)
        } catch (e: Exception) {
            Log.w(TAG, "background check failed: ${e.message}")
            return
        }
        if (report.updates.isEmpty()) {
            FontUpdateNotifications.cancelAvailable(app)
            return
        }

        val canDownload = !isWifiOnly(app) || !isMetered(app)
        val autoDone = ArrayList<String>()
        val toNotify = ArrayList<FontRemote.RemoteFont>()
        for (r in report.updates) {
            if (isAuto(app, r.file) && canDownload) {
                val res = downloadAndInstall(app, r) { _, _ -> }
                if (res is InstallResult.Ok) {
                    autoDone.add(r.family)
                    continue
                }
            }
            // دانلود خودکار برای این فونت خاموش است، یا شبکه حجمی است، یا دانلود شکست خورد
            if (isNotify(app, r.file) && !wasNotified(app, r)) toNotify.add(r)
        }

        if (autoDone.isNotEmpty()) FontUpdateNotifications.showAutoUpdated(app, autoDone)
        if (toNotify.isNotEmpty() && FontUpdateNotifications.showAvailable(app, toNotify)) {
            for (r in toNotify) markNotified(app, r)
        }
        if (report.updates.none { hasUpdate(app, it.file) }) FontUpdateNotifications.cancelAvailable(app)
    }
}
