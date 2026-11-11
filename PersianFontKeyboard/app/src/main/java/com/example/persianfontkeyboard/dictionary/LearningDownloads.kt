package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.persianfontkeyboard.MediaExport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * دانلودِ واقعیِ فایل‌های یادگیری روی گوشی، برای هر ردیفی که در «فایل‌های من در مخزن عمومی» و
 * «یادگیری دیگران در مخزن عمومی» نشان داده می‌شود.
 *
 * فایل از گیت‌هاب گرفته می‌شود و پیش از ذخیره، هش SHA-256 آن با هشِ ثبت‌شده در سرور سنجیده می‌شود
 * ([LearningCloud.download])؛ یعنی فایل دستکاری‌شده یا قدیمی ذخیره نمی‌شود.
 *
 * محل ذخیره:
 *  • اندروید ۱۰ به بالا: پوشهٔ عمومی «Download/DabireIrani» (بدون نیاز به مجوز)،
 *  • اندروید ۹ و پایین‌تر (یا اگر ذخیره در پوشهٔ دانلودها نشد): منوی اشتراک‌گذاری باز می‌شود
 *    تا کاربر فایل را در «فایل‌ها»، درایو یا هر برنامهٔ دیگری ذخیره کند.
 *
 * این کار فقط فایل را روی گوشی می‌گذارد و چیزی را با یادگیری کاربر ادغام نمی‌کند؛
 * برای ادغام همچنان دکمهٔ «دانلود و ادغام» هست.
 */
object LearningDownloads {

    private const val PREFS = "learning_downloads"

    /** نام فایل خوانا و امن برای ذخیره: dabireh-learning-{دامنه}-{زبان}-{کاربر}-v{نسخه}.json */
    fun fileName(f: LearningFile): String {
        fun ascii(s: String) = s.replace(Regex("[^A-Za-z0-9_-]+"), "_").trim('_').ifEmpty { "x" }
        val owner = GithubConfig.safeSegment(f.ownerHandle, "user").replace(' ', '_')
        return "dabireh-learning-${ascii(f.scope)}-${ascii(f.lang)}-$owner-v${f.version}.json"
    }

    /**
     * فایل را دانلود و ذخیره می‌کند و پیام آمادهٔ نمایش به کاربر را برمی‌گرداند.
     * در صورت خطا (نبود اینترنت، هش نامعتبر، ...) استثنا پرتاب می‌شود و [Throwable.message] فارسی است.
     * باید از یک coroutine روی ترد اصلی (مثل lifecycleScope) صدا زده شود.
     */
    suspend fun saveToDevice(act: Activity, f: LearningFile): String {
        val json = LearningCloud.download(f)
        val name = fileName(f)
        val tmp = withContext(Dispatchers.IO) {
            File(act.cacheDir, name).also { it.writeText(json, Charsets.UTF_8) }
        }
        val saved = withContext(Dispatchers.IO) {
            try {
                MediaExport.saveToDownloads(act, tmp, "application/json")
            } catch (_: Throwable) {
                false
            }
        }
        if (saved) {
            withContext(Dispatchers.IO) { tmp.delete() }
            return "فایل دانلود شد و در پوشهٔ «Download/DabireIrani» گوشی ذخیره شد:\n$name"
        }
        // اندروید ۹ و پایین‌تر: از راه منوی اشتراک‌گذاری
        return try {
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", tmp)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, name)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            act.startActivity(Intent.createChooser(send, "ذخیرهٔ فایل یادگیری"))
            "فایل آماده شد؛ جای ذخیره‌اش را از منوی باز‌شده انتخاب کنید."
        } catch (_: Throwable) {
            throw IllegalStateException("ذخیرهٔ فایل روی گوشی انجام نشد.")
        }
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
