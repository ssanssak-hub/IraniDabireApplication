package com.example.persianfontkeyboard

import android.content.Context
import android.os.Build
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipFile

/**
 * موتور Vosk به‌صورت «ماژول جداشدنی».
 *
 * کلاس‌های جاوای Vosk (org.vosk.*، چند ده کیلوبایت) همراه برنامه می‌مانند، ولی کتابخانهٔ بومی سنگین آن (libvosk.so) دیگر
 * داخل APK نیست (build.gradle: voskBundled=false). کاربر آن را یک‌بار از «موتورهای پشتیبانی‌شده ← Vosk ← دانلود موتور» می‌گیرد:
 * بستهٔ رسمی vosk-android-[VERSION].aar از Maven Central دانلود می‌شود و فقط libvosk.so همان معماری گوشی از آن بیرون کشیده
 * و در حافظهٔ خصوصی برنامه نگه داشته می‌شود (بقیهٔ بسته پاک می‌شود).
 *
 * ایمنی (برای جلوگیری از کرش):
 *  • هیچ کلاسی از org.vosk پیش از [ensureReady] لمس نمی‌شود. اگر LibVosk بدون فایل بومی بارگذاری شود، تا پایان عمر فرایند
 *    خراب می‌ماند؛ پس همهٔ مسیرها (VoskEngine، VoskLiveRecognizer) اول [ensureReady] را صدا می‌زنند.
 *  • نبودن موتور خطای روشن [NotInstalledException] می‌دهد (نه کرش)؛ جاهایی که Vosk را صدا می‌زنند همه Throwable را می‌گیرند.
 *  • اگر برنامه با voskBundled=true ساخته شود، libvosk.so در پوشهٔ کتابخانه‌های برنامه است و همان استفاده می‌شود.
 */
object VoskRuntime {

    /** باید دقیقاً با نسخهٔ 'com.alphacephei:vosk-android' در build.gradle یکی باشد (کلاس‌ها و کتابخانهٔ بومی هم‌نسخه باشند). */
    const val VERSION = "0.3.47"
    private const val LIB = "libvosk.so"
    private const val MIN_LIB_BYTES = 500_000L

    /** آینه‌های بستهٔ AAR؛ اگر یکی در دسترس نبود بعدی امتحان می‌شود. */
    private val URLS = listOf(
        "https://repo1.maven.org/maven2/com/alphacephei/vosk-android/$VERSION/vosk-android-$VERSION.aar",
        "https://repo.maven.apache.org/maven2/com/alphacephei/vosk-android/$VERSION/vosk-android-$VERSION.aar",
        "https://maven-central.storage-download.googleapis.com/maven2/com/alphacephei/vosk-android/$VERSION/vosk-android-$VERSION.aar",
        "https://maven.aliyun.com/repository/central/com/alphacephei/vosk-android/$VERSION/vosk-android-$VERSION.aar"
    )

    /** موتور Vosk نصب نیست. پیام برای نمایش مستقیم به کاربر آماده است. */
    class NotInstalledException(message: String) : IllegalStateException(message)

    @Volatile private var app: Context? = null
    @Volatile private var prepared = false

    /** از StudioApp.onCreate صدا زده می‌شود. */
    fun attach(ctx: Context) {
        app = ctx.applicationContext
    }

    private fun root(c: Context) = File(c.filesDir, "engines/vosk")
    private fun versionDir(c: Context) = File(root(c), VERSION)

    private fun bundledDir(c: Context): File? =
        try {
            File(c.applicationInfo.nativeLibraryDir).takeIf { File(it, LIB).isFile }
        } catch (_: Throwable) {
            null
        }

    private fun installedDir(c: Context): File? {
        for (abi in Build.SUPPORTED_ABIS) {
            val d = File(versionDir(c), abi)
            val f = File(d, LIB)
            if (f.isFile && f.length() > MIN_LIB_BYTES) return d
        }
        return null
    }

    private fun libDir(c: Context): File? = bundledDir(c) ?: installedDir(c)

    /** آیا موتور Vosk روی این گوشی آماده است؟ */
    fun isAvailable(ctx: Context? = null): Boolean {
        val c = ctx ?: app ?: return false
        return libDir(c) != null
    }

    /** true = نسخهٔ دانلودی که می‌شود حذفش کرد (نه نسخهٔ همراه برنامه). */
    fun canRemove(ctx: Context? = null): Boolean {
        val c = ctx ?: app ?: return false
        return installedDir(c) != null
    }

    /** حجم فایل نصب‌شده (بایت)، یا ۰. */
    fun installedBytes(ctx: Context? = null): Long {
        val c = ctx ?: app ?: return 0L
        return installedDir(c)?.let { File(it, LIB).length() } ?: 0L
    }

    private fun missingMessage(): String = AppLang.t(
        "موتور Vosk نصب نیست. از «موتور تبدیل صدا به متن ← 🧰 موتورهای پشتیبانی‌شده ← Vosk ← دانلود موتور Vosk» نصبش کنید " +
            "(یا مدل Whisper را به‌جای آن انتخاب کنید).",
        "The Vosk engine isn't installed. Install it from “Speech-to-text engine → 🧰 Supported engines → Vosk → Download the Vosk engine” " +
            "(or pick a Whisper model instead)."
    )

    /** خطای بارگذاری کتابخانهٔ بومی (فایل خراب یا ناسازگار). */
    fun broken(e: Throwable): IllegalStateException = IllegalStateException(
        AppLang.t(
            "موتور Vosk بارگذاری نشد (${e.javaClass.simpleName}). موتور را از «موتورهای پشتیبانی‌شده» دوباره نصب کنید و برنامه را یک‌بار ببندید و باز کنید.",
            "The Vosk engine could not be loaded (${e.javaClass.simpleName}). Reinstall it from “Supported engines”, then close and reopen the app."
        ),
        e
    )

    /**
     * پیش از هر استفاده از org.vosk صدا بزنید. اگر موتور نیست [NotInstalledException] می‌دهد؛
     * وگرنه مسیر فایل بومی را به JNA می‌دهد (فقط یک‌بار در هر فرایند).
     */
    fun ensureReady(ctx: Context? = null) {
        val c = ctx ?: app ?: throw NotInstalledException(missingMessage())
        val dir = libDir(c) ?: throw NotInstalledException(missingMessage())
        if (prepared) return
        synchronized(this) {
            if (prepared) return
            val path = dir.absolutePath
            val old = System.getProperty("jna.library.path")
            System.setProperty("jna.library.path", if (old.isNullOrBlank()) path else "$path:$old")
            try {
                com.sun.jna.NativeLibrary.addSearchPath("vosk", path)
            } catch (_: Throwable) {
            }
            prepared = true
        }
    }

    /** اجرای بلوک‌هایی که org.vosk را لمس می‌کنند؛ نبودن/خرابی کتابخانهٔ بومی به خطای خوانا تبدیل می‌شود. */
    inline fun <T> guard(block: () -> T): T {
        ensureReady()
        try {
            return block()
        } catch (e: LinkageError) {
            throw broken(e)
        }
    }

    // ───────────────────────────── نصب و حذف ─────────────────────────────

    /**
     * موتور را دانلود و نصب می‌کند (روی نخ پس‌زمینه صدا بزنید). خروجی: null = موفق، وگرنه پیام خطا.
     * با لغو، بخش دانلودشده می‌ماند و دفعهٔ بعد ادامه می‌یابد.
     */
    fun install(ctx: Context, onProgress: (done: Long, total: Long) -> Unit, cancelled: () -> Boolean): String? {
        val c = ctx.applicationContext
        if (isAvailable(c)) return null
        val base = root(c).apply { mkdirs() }
        val free = base.usableSpace
        if (free in 1..(120L * 1_048_576L)) {
            return AppLang.t(
                "فضای خالی کافی نیست؛ حدود ۱۲۰ مگابایت لازم است.",
                "Not enough free space; about 120 MB is needed."
            )
        }
        val part = File(base, "vosk-android-$VERSION.aar.part")
        var lastError = AppLang.t("دانلود ناموفق بود", "Download failed")
        for (url in URLS) {
            if (cancelled()) return AppLang.t("لغو شد", "Canceled")
            try {
                SpeechModels.downloadFrom(url, part, onProgress, cancelled)
                val err = extract(c, part)
                part.delete()
                return err
            } catch (e: IOException) {
                lastError = e.message ?: lastError
                if (cancelled()) return AppLang.t("لغو شد", "Canceled")
                part.delete()   // آینهٔ بعدی از اول
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                part.delete()
            }
        }
        return AppLang.t(
            "$lastError\nاگر اینترنت شما به این سرورها دسترسی ندارد، با VPN یا شبکهٔ دیگر دوباره امتحان کنید.",
            "$lastError\nIf your network can't reach these servers, try a VPN or another network."
        )
    }

    /** از بستهٔ AAR فقط libvosk.so معماری این گوشی را بیرون می‌کشد و اعتبارسنجی می‌کند. */
    private fun extract(c: Context, aar: File): String? {
        return try {
            ZipFile(aar).use { zip ->
                for (abi in Build.SUPPORTED_ABIS) {
                    val entry = zip.getEntry("jni/$abi/$LIB") ?: continue
                    val dir = File(versionDir(c), abi).apply { mkdirs() }
                    val tmp = File(dir, "$LIB.tmp")
                    zip.getInputStream(entry).use { input ->
                        FileOutputStream(tmp).use { out -> input.copyTo(out) }
                    }
                    val head = ByteArray(4)
                    tmp.inputStream().use { it.read(head) }
                    val elf = head[0] == 0x7F.toByte() && head[1] == 'E'.code.toByte() &&
                        head[2] == 'L'.code.toByte() && head[3] == 'F'.code.toByte()
                    if (!elf || tmp.length() < MIN_LIB_BYTES || !matchesOfficialHash(tmp, abi)) {
                        tmp.delete()
                        return AppLang.t("فایل موتور دانلودشده خراب است", "The downloaded engine file is corrupt")
                    }
                    val dest = File(dir, LIB)
                    dest.delete()
                    if (!tmp.renameTo(dest)) {
                        tmp.copyTo(dest, overwrite = true)
                        tmp.delete()
                    }
                    // اندروید ۱۴+: کد بارگذاری‌شده از حافظهٔ برنامه باید فقط‌خواندنی باشد
                    dest.setReadOnly()
                    // نسخه‌های قدیمی‌تر موتور را پاک کن
                    root(c).listFiles()?.filter { it.isDirectory && it.name != VERSION }?.forEach { it.deleteRecursively() }
                    return null
                }
                AppLang.t(
                    "این بسته برای معماری این گوشی (${Build.SUPPORTED_ABIS.joinToString()}) موتور Vosk ندارد",
                    "This package has no Vosk engine for this phone's architecture (${Build.SUPPORTED_ABIS.joinToString()})"
                )
            }
        } catch (e: Exception) {
            AppLang.t("نصب موتور ناموفق بود: ${e.message}", "Installing the engine failed: ${e.message}")
        }
    }

    /** فایل باید دقیقاً همان libvosk.so بستهٔ رسمی باشد. */
    private fun matchesOfficialHash(file: File, abi: String): Boolean {
        val expected = BuildConfig.VOSK_SHA256.split(';')
            .firstOrNull { it.substringBefore(':') == abi }?.substringAfter(':') ?: return false
        val md = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) } == expected
    }

    /** حذف موتور دانلودی برای آزاد شدن فضا (مدل‌ها دست‌نخورده می‌مانند). */
    fun remove(ctx: Context) {
        root(ctx.applicationContext).deleteRecursively()
    }

    // ───────────────────────────── رابط کاربری ─────────────────────────────

    /** پرسش و سپس دانلود موتور Vosk با نوار پیشرفت. [onDone] پس از پایان (موفق یا نه) روی نخ اصلی صدا زده می‌شود. */
    fun confirmInstall(act: AppCompatActivity, onDone: () -> Unit = {}) {
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⬇ دانلود موتور Vosk", "⬇ Download the Vosk engine"))
            .setMessage(
                AppLang.t(
                    "موتور Vosk برای کار کردن مدل‌های Vosk لازم است و همراه برنامه نیست تا حجم برنامه کم بماند. " +
                        "بستهٔ رسمی (چند ده مگابایت) دانلود می‌شود و فقط بخش مربوط به گوشی شما نگه داشته می‌شود. ادامه می‌دهید؟",
                    "The Vosk engine is needed for Vosk models and isn't bundled to keep the app small. " +
                        "The official package (a few tens of MB) is downloaded and only the part for your phone is kept. Continue?"
                )
            )
            .setPositiveButton(AppLang.t("دانلود", "Download")) { _, _ -> showInstallDialog(act, onDone) }
            .setNegativeButton(AppLang.t("بعداً", "Later"), null)
            .showStyled()
    }

    fun confirmRemove(act: AppCompatActivity, onDone: () -> Unit = {}) {
        val mb = installedBytes(act) / 1_048_576L
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🗑 حذف موتور Vosk", "🗑 Remove the Vosk engine"))
            .setMessage(
                AppLang.t(
                    "موتور Vosk (حدود $mb مگابایت) حذف شود؟ مدل‌های دانلودشده می‌مانند و هر وقت خواستید موتور را دوباره می‌گیرید. " +
                        "اگر الان از Vosk استفاده شده، برنامه را یک‌بار ببندید و باز کنید.",
                    "Remove the Vosk engine (about $mb MB)? Downloaded models stay and you can get the engine again any time. " +
                        "If Vosk was just used, close and reopen the app once."
                )
            )
            .setPositiveButton(AppLang.t("حذف", "Remove")) { _, _ ->
                remove(act)
                Toast.makeText(act, AppLang.t("موتور Vosk حذف شد", "Vosk engine removed"), Toast.LENGTH_SHORT).show()
                onDone()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showInstallDialog(act: AppCompatActivity, onDone: () -> Unit) {
        val density = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val status = TextView(act).apply {
            text = AppLang.t("در حال اتصال…", "Connecting…")
            textSize = 13f
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            max = 1000
        }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(8))
            addView(status, LinearLayout.LayoutParams(-1, -2))
            addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        }
        val cancel = java.util.concurrent.atomic.AtomicBoolean(false)
        val dlg = AlertDialog.Builder(act)
            .setTitle(AppLang.t("⬇ دانلود موتور Vosk", "⬇ Downloading the Vosk engine"))
            .setView(box)
            .setCancelable(false)
            .setNegativeButton(AppLang.t("لغو", "Cancel")) { _, _ -> cancel.set(true) }
            .showStyled()

        Thread {
            val err = try {
                install(act.applicationContext, { done, total ->
                    act.runOnUiThread {
                        if (total > 0) {
                            bar.isIndeterminate = false
                            bar.progress = (done * 1000 / total).toInt()
                            status.text = AppLang.t(
                                "${done / 1_048_576} از ${total / 1_048_576} مگابایت",
                                "${done / 1_048_576} of ${total / 1_048_576} MB"
                            )
                        } else {
                            status.text = AppLang.t("${done / 1_048_576} مگابایت…", "${done / 1_048_576} MB…")
                        }
                    }
                }, { cancel.get() })
            } catch (t: Throwable) {
                t.message ?: t.javaClass.simpleName
            }
            act.runOnUiThread {
                try {
                    dlg.dismiss()
                } catch (_: Throwable) {
                }
                Toast.makeText(
                    act,
                    err ?: AppLang.t("موتور Vosk نصب شد ✓", "Vosk engine installed ✓"),
                    if (err == null) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
                ).show()
                onDone()
            }
        }.start()
    }
}
