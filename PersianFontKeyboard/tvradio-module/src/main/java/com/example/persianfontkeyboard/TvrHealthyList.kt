package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import java.io.File

/**
 * «کانال‌های سالم من»: یک فایل M3U شخصی از علاقه‌مندی‌هایی که الان سالم‌اند؛ بعد از هر به‌روزرسانی (و آزمون سلامت)
 * خودکار دوباره نوشته می‌شود. فایل را می‌شود در پوشه‌ای گذاشت که خودش همگام می‌شود (Google Drive، Dropbox، …)
 * و لینک همان فایل را در VLC/تلویزیون به‌عنوان «اشتراک» داد؛ لینک ثابت می‌ماند و محتوایش تازه می‌شود.
 *
 * ایمنی: کانال‌هایی که لینکشان رمز/توکن دارد (اشتراک Xtream، M3U با نام کاربری، توکن در آدرس) یا رمز اختصاصی دارند
 * هرگز در فایل نمی‌آیند، چون فایل ممکن است با دیگران به اشتراک گذاشته شود.
 */
object TvrHealthyList {

    private val SECRET_WORDS = listOf("username=", "password=", "pass=", "passwd=", "user=", "token=", "auth=", "apikey=", "api_key=", "key=", "sig=", "signature=")

    /** آیا آدرس بدون راز به نظر می‌رسد؟ (خالص؛ با TvrHealthyListTest آزموده می‌شود) */
    fun isUrlSafe(url: String): Boolean {
        val l = url.lowercase()
        if (!l.startsWith("http://") && !l.startsWith("https://")) return false
        val afterScheme = l.substringAfter("://")
        val authority = afterScheme.substringBefore('/').substringBefore('?')
        if (authority.contains('@')) return false // user:pass@host
        if (SECRET_WORDS.any { l.contains("?$it") || l.contains("&$it") || l.contains(";$it") }) return false
        if (l.contains("/live/") && Regex("""/live/[^/]+/[^/]+/[^/]+""").containsMatchIn(l)) return false // مسیر Xtream
        return true
    }

    /**
     * از میان [items] علاقه‌مندی‌های سالم را برمی‌گرداند: برای هر کانال، اولین لینکی که [linkStatus] آن را «سالم» می‌داند
     * (اگر هیچ لینکی قطعاً سالم نبود، اولین لینک نامشخص) و بدون راز است. کانالی که وضعیتش مرده است نمی‌آید.
     */
    fun pick(
        items: List<StreamItem>,
        favorites: Set<String>,
        linkStatus: (StreamChannel) -> Int,
        credentialed: (StreamItem, StreamChannel) -> Boolean
    ): List<TvrShare.Entry> {
        val out = ArrayList<TvrShare.Entry>()
        for (item in items) {
            if (item.key !in favorites) continue
            val usable = item.variants.filter { isUrlSafe(it.url) && !credentialed(item, it) }
            if (usable.isEmpty()) continue
            val statuses = usable.map { linkStatus(it) }
            val idx = statuses.indexOfFirst { it == TvrPick.OK }.let { if (it >= 0) it else statuses.indexOfFirst { s -> s == TvrPick.UNKNOWN } }
            if (idx < 0) continue // همه مرده
            out.addAll(TvrShare.entriesOf(listOf(usable[idx])))
        }
        return out
    }

    // ------------------------------------------------------------------ اندروید

    private const val PREFS = "sat_healthy"

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun file(c: Context): File {
        val dir = (c.applicationContext.getExternalFilesDir("healthy") ?: c.applicationContext.filesDir).apply { mkdirs() }
        return File(dir, "my_healthy_channels.m3u")
    }

    fun syncUri(c: Context): Uri? = prefs(c).getString("uri", null)?.let { Uri.parse(it) }

    fun setSyncUri(c: Context, uri: Uri?) {
        val app = c.applicationContext
        prefs(app).edit().putString("uri", uri?.toString()).apply()
        if (uri != null) {
            try { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Throwable) { }
        }
    }

    private fun credentialed(c: Context, item: StreamItem, ch: StreamChannel): Boolean {
        if (TvrStore.channelCred(c, item.key) != null) return true
        if (!ch.sourceId.startsWith("acc_")) return false
        val acc = TvrStore.accountById(c, ch.sourceId) ?: return true
        return when (acc.kind) {
            "xtream" -> true
            "m3u" -> acc.user.isNotBlank() || acc.pass.isNotBlank() || acc.url.contains("{user}") || acc.url.contains("{pass}")
            else -> false
        }
    }

    /** فایل را از فهرست فعلی می‌نویسد (و در محل همگام هم، اگر تعیین شده). تعداد کانال برمی‌گردد؛ ‎-۱ = خطا. نخ پس‌زمینه. */
    fun rebuild(c: Context, items: List<StreamItem>): Int {
        val app = c.applicationContext
        return try {
            val entries = pick(items, TvrStore.favorites(app), { ch -> TvrHealth.status(app, ch.url) }, { it, ch -> credentialed(app, it, ch) })
            val text = TvrShare.toM3u(entries)
            file(app).writeText(text, Charsets.UTF_8)
            syncUri(app)?.let { u ->
                try {
                    app.contentResolver.openOutputStream(u, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                } catch (_: Throwable) {
                }
            }
            entries.size
        } catch (_: Throwable) {
            -1
        }
    }

    private fun share(act: AppCompatActivity) {
        try {
            val dir = File(act.cacheDir, "live_export").apply { mkdirs() }
            val f = File(dir, "my_healthy_channels.m3u")
            file(act).copyTo(f, overwrite = true)
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "audio/x-mpegurl"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(Intent.createChooser(send, AppLang.t("اشتراک فایل M3U", "Share the M3U file")))
        } catch (e: Exception) {
            android.widget.Toast.makeText(act, AppLang.t("اشتراک‌گذاری ناموفق بود: ", "Sharing failed: ") + (e.message ?: ""), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    /**
     * پنجرهٔ «کانال‌های سالم من». [items] فهرست فعلی کانال‌هاست؛ [pickLocation] انتخاب‌گر محل همگام را باز می‌کند
     * (CreateDocument در صفحه)؛ [done] بعد از هر تغییر صدا زده می‌شود.
     */
    fun showDialog(act: AppCompatActivity, items: List<StreamItem>, pickLocation: () -> Unit, done: () -> Unit = {}) {
        val sync = syncUri(act)
        val labels = arrayOf(
            AppLang.t("🔄 همین حالا بازسازی (بر اساس آخرین آزمون سلامت)", "🔄 Rebuild now (from the latest health test)"),
            AppLang.t("📤 اشتراک‌گذاری فایل M3U", "📤 Share the M3U file"),
            if (sync == null) AppLang.t("☁ انتخاب محل همگام (مثلاً پوشهٔ Drive)…", "☁ Choose a sync location (e.g. a Drive folder)…")
            else AppLang.t("☁ تغییر یا حذف محل همگام", "☁ Change or remove the sync location"),
            if (StreamSmartSettings.healthyAuto(act)) AppLang.t("⏸ خاموش کردن نوشتن خودکار", "⏸ Turn off automatic rewriting")
            else AppLang.t("▶ روشن کردن نوشتن خودکار بعد از هر به‌روزرسانی", "▶ Turn on automatic rewriting after each update")
        )
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🔗 کانال‌های سالم من (M3U شخصی)", "🔗 My healthy channels (personal M3U)"))
            .setMessage(
                AppLang.t(
                    "فقط علاقه‌مندی‌های سالم نوشته می‌شوند. کانال‌هایی که لینکشان رمز یا توکن دارد (اشتراک شخصی) هرگز نمی‌آیند.\nمسیر فایل: ",
                    "Only healthy favorites are written. Channels whose link contains a password or token (personal subscriptions) are never included.\nFile: "
                ) + file(act).absolutePath
            )
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> {
                        val app = act.applicationContext
                        Thread {
                            val n = rebuild(app, items)
                            act.runOnUiThread {
                                android.widget.Toast.makeText(
                                    act,
                                    if (n < 0) AppLang.t("نوشتن فایل ناموفق بود", "Writing the file failed")
                                    else AppLang.t("$n کانال سالم نوشته شد", "$n healthy channels written"),
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                                done()
                            }
                        }.start()
                    }
                    1 -> {
                        if (!file(act).isFile) android.widget.Toast.makeText(act, AppLang.t("اول «بازسازی» را بزنید", "Tap “Rebuild” first"), android.widget.Toast.LENGTH_LONG).show()
                        else share(act)
                    }
                    2 -> if (sync == null) pickLocation() else {
                        setSyncUri(act, null)
                        android.widget.Toast.makeText(act, AppLang.t("محل همگام حذف شد", "Sync location removed"), android.widget.Toast.LENGTH_SHORT).show()
                        done()
                    }
                    3 -> { StreamSmartSettings.setHealthyAuto(act, !StreamSmartSettings.healthyAuto(act)); done() }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
