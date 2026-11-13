package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.MediaExport
import com.example.persianfontkeyboard.showStyled
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import com.example.persianfontkeyboard.AppLang

/**
 * دانلودِ واقعیِ فایل‌های یادگیری روی گوشی، برای هر ردیفی که در «فایل‌های من در مخزن عمومی» و
 * «یادگیری دیگران در مخزن عمومی» نشان داده می‌شود (تکی یا «دانلود همهٔ فهرست»).
 *
 * فایل از گیت‌هاب گرفته می‌شود و پیش از ذخیره، هش SHA-256 آن با هشِ ثبت‌شده در سرور سنجیده می‌شود
 * ([LearningCloud.download])؛ یعنی فایل دستکاری‌شده یا قدیمی ذخیره نمی‌شود. سقف حجم هر فایل ۸ مگابایت است.
 *
 * محل ذخیره:
 *  • اندروید ۱۰ به بالا: پوشهٔ عمومی «Download/DabireIrani» (دانلود همه: «Download/DabireIrani/Learning»)،
 *    بدون نیاز به مجوز،
 *  • اندروید ۹ و پایین‌تر (یا اگر ذخیره در پوشهٔ دانلودها نشد): منوی اشتراک‌گذاری باز می‌شود
 *    تا کاربر فایل را در «فایل‌ها»، درایو یا هر برنامهٔ دیگری ذخیره کند.
 *
 * این کار فقط فایل را روی گوشی می‌گذارد؛ ادغام با یادگیری کاربر جداست
 * (دکمهٔ «دانلود و ادغام»، یا «ادغام از فایل دانلودشده» در صفحهٔ یادگیری دیگران).
 */
object LearningDownloads {

    private const val PREFS = "learning_downloads"

    /** سقف تعداد فایل در یک «دانلود همه»، تا گیت‌هاب و شبکهٔ کاربر زیر فشار نروند. */
    const val MAX_BATCH = 30

    private const val BATCH_FOLDER = "Learning"

    @Volatile
    private var batchRunning = false

    /** نتیجهٔ دانلود تکی: پیام آمادهٔ نمایش + متن JSON (برای ادغام فوری در صورت تمایل کاربر). */
    class Saved(val message: String, val json: String)

    /** نام فایل خوانا، امن و یکتا: dabireh-learning-{دامنه}-{زبان}-{کاربر}-v{نسخه}-{۶ نویسهٔ شناسه}.json */
    fun fileName(f: LearningFile): String {
        fun ascii(s: String) = s.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "x" }
        val owner = GithubConfig.safeSegment(f.ownerHandle, "user").replace(' ', '_')
        return "dabireh-learning-${ascii(f.scope)}-${ascii(f.lang)}-$owner-v${f.version}-${ascii(f.id).take(6)}.json"
    }

    // ───────────────────────── دانلود تکی ─────────────────────────

    /**
     * فایل را دانلود و ذخیره می‌کند.
     * در صورت خطا (نبود اینترنت، هش نامعتبر، ...) استثنا پرتاب می‌شود و [Throwable.message] فارسی است.
     * باید از یک coroutine روی ترد اصلی (مثل lifecycleScope) صدا زده شود.
     */
    suspend fun saveToDevice(act: Activity, f: LearningFile): Saved {
        val json = LearningCloud.download(f)
        val name = fileName(f)
        val keep = persist(act, name, json, null)
        if (keep == null) {
            return Saved(AppLang.t("فایل دانلود شد و در پوشهٔ «Download/DabireIrani» گوشی ذخیره شد:\n$name", "The file was downloaded and saved in the phone's “Download/DabireIrani” folder:\n$name"), json)
        }
        if (!share(act, listOf(keep), AppLang.t("ذخیرهٔ فایل یادگیری", "Save learning file"))) {
            throw IllegalStateException(AppLang.t("ذخیرهٔ فایل روی گوشی انجام نشد.", "Saving the file on the phone failed."))
        }
        return Saved(AppLang.t("فایل آماده شد؛ جای ذخیره‌اش را از منوی باز‌شده انتخاب کنید.", "The file is ready; choose where to save it from the menu that opened."), json)
    }

    // ───────────────────────── دانلود همهٔ فهرست ─────────────────────────

    /**
     * همهٔ فایل‌های [files] (حداکثر [MAX_BATCH] تا) را پشت‌سرهم دانلود می‌کند؛ با پرسش پیش از شروع،
     * نوار پیشرفت و دکمهٔ لغو. فایلی که خطا بدهد رد می‌شود و بقیه ادامه می‌یابند.
     */
    fun downloadAll(act: AppCompatActivity, files: List<LearningFile>) {
        if (files.isEmpty()) {
            android.widget.Toast.makeText(act, AppLang.t("فهرست خالی است؛ فایلی برای دانلود نیست.", "The list is empty; there is no file to download."), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        if (batchRunning) {
            android.widget.Toast.makeText(act, AppLang.t("یک دانلود گروهی در جریان است.", "A batch download is in progress."), android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val list = files.take(MAX_BATCH)
        val mb = list.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
        val cut = if (files.size > list.size) AppLang.t("\n(فقط ${list.size} فایل اول از ${files.size} فایل دانلود می‌شود.)", "\n(Only the first ${list.size} of ${files.size} files will be downloaded.)") else ""
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("دانلود همهٔ فایل‌ها", "Download all files"))
            .setMessage(
                AppLang.t("${list.size} فایل (حدود ${"%.1f".format(mb)} مگابایت) دانلود و در پوشهٔ «Download/DabireIrani/$BATCH_FOLDER» ", "Download ${list.size} files (about ${"%.1f".format(mb)} MB) and save them in the phone's “Download/DabireIrani/$BATCH_FOLDER” ") +
                    AppLang.t("گوشی ذخیره شود؟$cut", "folder?$cut")
            )
            .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> runBatch(act, list) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun runBatch(act: AppCompatActivity, list: List<LearningFile>) {
        batchRunning = true
        var job: Job? = null
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("دانلود فایل‌ها", "Download files"))
            .setMessage(AppLang.t("در حال آماده‌سازی…", "Preparing…"))
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> job?.cancel() }
            .showStyled()
        job = act.lifecycleScope.launch {
            var ok = 0
            var fail = 0
            var lastErr: String? = null
            val toShare = ArrayList<File>()
            try {
                for ((i, f) in list.withIndex()) {
                    ensureActive()
                    dlg.setMessage(AppLang.t("در حال دانلود ${i + 1} از ${list.size}…\n${fileName(f)}", "Downloading ${i + 1} of ${list.size}…\n${fileName(f)}"))
                    try {
                        val json = LearningCloud.download(f)
                        val keep = persist(act, fileName(f), json, BATCH_FOLDER)
                        if (keep != null) toShare.add(keep)
                        ok++
                        LearningDownloads.countOnce(act, f)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        fail++
                        lastErr = e.message
                    }
                }
            } catch (_: CancellationException) {
                // کاربر لغو کرد؛ آنچه تا اینجا ذخیره شده می‌ماند
            } finally {
                withContext(kotlinx.coroutines.NonCancellable) {
                    runCatching { dlg.dismiss() }
                    batchRunning = false
                    val sb = StringBuilder()
                    if (ok > 0) {
                        sb.append(
                            if (toShare.isEmpty()) AppLang.t("$ok فایل دانلود شد و در «Download/DabireIrani/$BATCH_FOLDER» ذخیره شد.", "$ok files were downloaded and saved in “Download/DabireIrani/$BATCH_FOLDER”.")
                            else AppLang.t("$ok فایل آماده شد؛ جای ذخیره‌شان را از منوی باز‌شده انتخاب کنید.", "$ok files are ready; choose where to save them from the menu that opened.")
                        )
                    } else sb.append(AppLang.t("هیچ فایلی دانلود نشد.", "No file was downloaded."))
                    if (fail > 0) sb.append(AppLang.t("\n$fail فایل ناموفق بود", "\n$fail files failed")).append(lastErr?.let { ": $it" } ?: ".")
                    android.widget.Toast.makeText(act, sb.toString(), android.widget.Toast.LENGTH_LONG).show()
                    if (toShare.isNotEmpty() && !share(act, toShare, AppLang.t("ذخیرهٔ فایل‌های یادگیری", "Save learning files"))) {
                        android.widget.Toast.makeText(act, AppLang.t("ذخیرهٔ فایل‌ها روی گوشی انجام نشد.", "Saving the files on the phone failed."), android.widget.Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    // ───────────────────────── ذخیره و اشتراک ─────────────────────────

    /**
     * متن را در پوشهٔ عمومی دانلودها می‌نویسد. اگر ذخیره شد null برمی‌گرداند؛
     * وگرنه فایل موقتِ آمادهٔ اشتراک‌گذاری را (اندروید ۹ و پایین‌تر).
     */
    private suspend fun persist(ctx: Context, name: String, json: String, subFolder: String?): File? {
        val tmp = withContext(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "learning_dl").apply { mkdirs() }
            File(dir, name).also { it.writeText(json, Charsets.UTF_8) }
        }
        val saved = withContext(Dispatchers.IO) {
            try {
                MediaExport.saveToDownloads(ctx, tmp, "application/json", subFolder)
            } catch (_: Throwable) {
                false
            }
        }
        if (saved) {
            withContext(Dispatchers.IO) { tmp.delete() }
            return null
        }
        return tmp
    }

    /** منوی اشتراک‌گذاری برای یک یا چند فایل. */
    private fun share(act: Activity, files: List<File>, title: String): Boolean =
        try {
            val uris = ArrayList(files.map { FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", it) })
            val send = if (uris.size == 1) {
                Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uris[0])
                }
            } else {
                Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = "application/json"
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                }
            }
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            act.startActivity(Intent.createChooser(send, title))
            true
        } catch (_: Throwable) {
            false
        }

    /** شمارندهٔ دانلودِ یکتا (هر کاربر برای هر نسخهٔ هر فایل یک بار)؛ برای فایل خودِ کاربر شمرده نمی‌شود. */
    suspend fun countOnce(ctx: Context, f: LearningFile) {
        val me = AuthRepository.currentUser()?.uid
        if (me == null || f.ownerUid == me) return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = "${f.id}:${f.version}"
        if (prefs.getBoolean(key, false)) return
        LearningCloud.markDownloaded(f)
        prefs.edit().putBoolean(key, true).apply()
    }
}
