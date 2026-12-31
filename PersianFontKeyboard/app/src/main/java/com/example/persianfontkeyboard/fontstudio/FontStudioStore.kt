package com.example.persianfontkeyboard.fontstudio

import android.content.Context
import java.io.File

/**
 * مسیرها و وضعیت نصب «استودیو ساخت و ویرایش فونت».
 *
 *  files/fontstudio/pkg/<versionCode>/   ← فایل‌های بستهٔ نصب‌شده (فقط‌خواندنی برای صفحهٔ استودیو)
 *  files/fontstudio/staging/             ← استخراج موقت (بعد از موفقیت جابه‌جا می‌شود)
 *  files/fontstudio/workspace/           ← فضای کار کاربر (پروژه‌ها، بازیابی خودکار) — با حذف استودیو پاک نمی‌شود
 *  cache/fontstudio_io/                  ← فایل‌های رد و بدل شده بین صفحهٔ استودیو و گوشی (موقت)
 */
object FontStudioStore {

    private const val PREFS = "font_studio_prefs"
    private const val KEY_VERSION_CODE = "installed_version_code"
    private const val KEY_VERSION_NAME = "installed_version_name"
    private const val KEY_SIGNED = "installed_signed"
    private const val KEY_PREV_CODE = "previous_version_code"
    private const val KEY_PREV_NAME = "previous_version_name"
    private const val KEY_PREV_SIGNED = "previous_signed"
    private const val KEY_DIRECT_OPEN = "direct_open"
    private const val KEY_AUTO_CHECK = "auto_check"
    private const val KEY_LAST_REMOTE = "last_remote_version"
    private const val KEY_REMOTE_NAME = "last_remote_name"
    private const val KEY_REMOTE_SIZE = "last_remote_size"
    private const val KEY_REMOTE_DATE = "last_remote_date"
    private const val KEY_REMOTE_NOTES_FA = "last_remote_notes_fa"
    private const val KEY_REMOTE_NOTES_EN = "last_remote_notes_en"
    private const val KEY_CHECKED_AT = "last_checked_at"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun root(c: Context): File = File(c.filesDir, "fontstudio").apply { mkdirs() }
    fun pkgRoot(c: Context): File = File(root(c), "pkg").apply { mkdirs() }
    fun stagingDir(c: Context): File = File(root(c), "staging")
    fun workspace(c: Context): File = File(root(c), "workspace").apply { mkdirs() }
    fun ioDir(c: Context): File = File(c.cacheDir, "fontstudio_io").apply { mkdirs() }

    fun installedVersionCode(c: Context): Int = prefs(c).getInt(KEY_VERSION_CODE, 0)
    fun installedVersionName(c: Context): String = prefs(c).getString(KEY_VERSION_NAME, "") ?: ""
    fun installedSigned(c: Context): Boolean = prefs(c).getBoolean(KEY_SIGNED, false)

    /** پوشهٔ نسخهٔ نصب‌شدهٔ فعلی؛ اگر نصب نیست یا خراب است null. */
    fun currentDir(c: Context): File? {
        val code = installedVersionCode(c)
        if (code <= 0) return null
        val dir = File(pkgRoot(c), code.toString())
        return if (File(dir, FontStudioManifest.FILE_NAME).isFile) dir else null
    }

    fun currentManifest(c: Context): FontStudioManifest? = try {
        currentDir(c)?.let { FontStudioManifest.parse(File(it, FontStudioManifest.FILE_NAME).readText()) }
    } catch (_: Exception) {
        null
    }

    /** آیا استودیو دانلود/نصب شده و آمادهٔ اجراست؟ */
    fun isInstalled(c: Context): Boolean {
        val m = currentManifest(c) ?: return false
        return File(currentDir(c)!!, m.entry).isFile
    }

    fun markInstalled(c: Context, m: FontStudioManifest, signed: Boolean) {
        prefs(c).edit()
            .putInt(KEY_VERSION_CODE, m.versionCode)
            .putString(KEY_VERSION_NAME, m.versionName)
            .putBoolean(KEY_SIGNED, signed)
            .apply()
    }

    /**
     * ثبت نصب تازه و (در صورت نیاز) نسخهٔ قبلی در «یک» نوشتن همزمان (commit)؛
     * اگر برنامه وسط کار بسته شود، یا هر دو ثبت شده‌اند یا هیچ‌کدام، و وضعیت ناسازگار نمی‌ماند.
     */
    fun commitInstall(c: Context, m: FontStudioManifest, signed: Boolean, prevCode: Int, prevName: String, prevSigned: Boolean) {
        val e = prefs(c).edit()
            .putInt(KEY_VERSION_CODE, m.versionCode)
            .putString(KEY_VERSION_NAME, m.versionName)
            .putBoolean(KEY_SIGNED, signed)
        if (prevCode > 0 && prevCode != m.versionCode) {
            e.putInt(KEY_PREV_CODE, prevCode).putString(KEY_PREV_NAME, prevName).putBoolean(KEY_PREV_SIGNED, prevSigned)
        }
        e.commit()
    }

    // ---- نسخهٔ قبلی (برای «بازگشت» اگر نسخهٔ تازه مشکل داشت) ----
    fun previousVersionCode(c: Context): Int = prefs(c).getInt(KEY_PREV_CODE, 0)
    fun previousVersionName(c: Context): String = prefs(c).getString(KEY_PREV_NAME, "") ?: ""

    /** پوشهٔ نسخهٔ قبلی؛ فقط اگر هنوز روی گوشی سالم و غیر از نسخهٔ فعلی باشد. */
    fun previousDir(c: Context): File? {
        val code = previousVersionCode(c)
        if (code <= 0 || code == installedVersionCode(c)) return null
        val dir = File(pkgRoot(c), code.toString())
        return if (File(dir, FontStudioManifest.FILE_NAME).isFile) dir else null
    }

    fun hasPrevious(c: Context): Boolean = previousDir(c) != null

    fun rememberPrevious(c: Context, code: Int, name: String, signed: Boolean) {
        prefs(c).edit().putInt(KEY_PREV_CODE, code).putString(KEY_PREV_NAME, name).putBoolean(KEY_PREV_SIGNED, signed).apply()
    }

    /**
     * به نسخهٔ قبلی برمی‌گردد؛ نسخهٔ فعلی «قبلی» می‌شود تا بشود دوباره جلو رفت.
     * سلامت فایل‌های نسخهٔ قبلی (SHA-256) پیش از جابه‌جایی بررسی می‌شود. روی نخ پس‌زمینه صدا بزنید.
     * با نصب/حذف همزمان نمی‌شود (قفل مشترک با نصب‌کننده).
     */
    fun rollback(c: Context): Boolean = synchronized(FontStudioInstaller) {
        val dir = previousDir(c) ?: return false
        val m = try { FontStudioManifest.parse(File(dir, FontStudioManifest.FILE_NAME).readText()) } catch (_: Exception) { return false }
        if (!File(dir, m.entry).isFile) return false
        if (FontStudioInstaller.verifyDir(dir, m) != null) return false
        val curCode = installedVersionCode(c)
        val curName = installedVersionName(c)
        val curSigned = installedSigned(c)
        val prevSigned = prefs(c).getBoolean(KEY_PREV_SIGNED, false)
        prefs(c).edit()
            .putInt(KEY_VERSION_CODE, m.versionCode).putString(KEY_VERSION_NAME, m.versionName).putBoolean(KEY_SIGNED, prevSigned)
            .putInt(KEY_PREV_CODE, curCode).putString(KEY_PREV_NAME, curName).putBoolean(KEY_PREV_SIGNED, curSigned)
            .commit()
        true
    }

    fun clearInstalled(c: Context) {
        prefs(c).edit().remove(KEY_VERSION_CODE).remove(KEY_VERSION_NAME).remove(KEY_SIGNED).apply()
    }

    /** حذف همهٔ فایل‌های بسته (فضای کار کاربر دست‌نخورده می‌ماند). با نصب همزمان نمی‌شود. */
    fun uninstall(c: Context) {
        synchronized(FontStudioInstaller) {
            clearInstalled(c)
            prefs(c).edit().remove(KEY_PREV_CODE).remove(KEY_PREV_NAME).remove(KEY_PREV_SIGNED).commit()
            pkgRoot(c).deleteRecursively()
            stagingDir(c).deleteRecursively()
            ioDir(c).deleteRecursively()
        }
    }


    fun directOpen(c: Context): Boolean = prefs(c).getBoolean(KEY_DIRECT_OPEN, true)
    fun setDirectOpen(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_DIRECT_OPEN, on).apply()

    fun autoCheck(c: Context): Boolean = prefs(c).getBoolean(KEY_AUTO_CHECK, false)
    fun setAutoCheck(c: Context, on: Boolean) = prefs(c).edit().putBoolean(KEY_AUTO_CHECK, on).apply()

    fun lastRemoteVersion(c: Context): Int = prefs(c).getInt(KEY_LAST_REMOTE, 0)
    fun rememberRemoteVersion(c: Context, v: Int) = prefs(c).edit().putInt(KEY_LAST_REMOTE, v).apply()

    /** اطلاعات آخرین نسخهٔ مخزن (برای نمایش بدون اینترنت). */
    fun rememberRemote(c: Context, m: FontStudioRemote.Meta) {
        prefs(c).edit()
            .putInt(KEY_LAST_REMOTE, m.version).putString(KEY_REMOTE_NAME, m.versionName).putLong(KEY_REMOTE_SIZE, m.size)
            .putString(KEY_REMOTE_DATE, m.releasedAt).putString(KEY_REMOTE_NOTES_FA, m.notesFa).putString(KEY_REMOTE_NOTES_EN, m.notesEn)
            .putLong(KEY_CHECKED_AT, System.currentTimeMillis()).apply()
    }
    fun testChannel(c: Context): Boolean = prefs(c).getBoolean("test_channel", false)
    /** با عوض شدن کانال، اطلاعات نسخهٔ کانال قبلی پاک می‌شود. */
    fun setTestChannel(c: Context, on: Boolean) =
        prefs(c).edit().putBoolean("test_channel", on).remove(KEY_LAST_REMOTE).apply()

    fun remoteName(c: Context): String = prefs(c).getString(KEY_REMOTE_NAME, "") ?: ""
    fun remoteSize(c: Context): Long = prefs(c).getLong(KEY_REMOTE_SIZE, 0L)
    fun remoteDate(c: Context): String = prefs(c).getString(KEY_REMOTE_DATE, "") ?: ""
    fun remoteNotesFa(c: Context): String = prefs(c).getString(KEY_REMOTE_NOTES_FA, "") ?: ""
    fun remoteNotesEn(c: Context): String = prefs(c).getString(KEY_REMOTE_NOTES_EN, "") ?: ""
    fun lastCheckedAt(c: Context): Long = prefs(c).getLong(KEY_CHECKED_AT, 0L)
}
