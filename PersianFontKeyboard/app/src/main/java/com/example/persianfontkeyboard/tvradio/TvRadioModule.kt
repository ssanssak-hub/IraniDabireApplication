package com.example.persianfontkeyboard.tvradio

import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.work.WorkManager
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.BuildConfig
import dalvik.system.BaseDexClassLoader
import dalvik.system.DexClassLoader
import java.io.File
import java.io.InputStream

/** نصب، بارگذاری و حذف ماژول دانلودی «پخش زنده شبکه‌های تلویزیونی و رادیویی». */
object TvRadioModule {
    /** اگر رابط برنامه با ماژول ناسازگار شد، این عدد بالا می‌رود (و ماژول نیازمند APK جدید می‌شود). */
    const val HOST_API = 1
    private const val PKG = "com.example.persianfontkeyboard"
    private const val PREFS = "tvradio_module"

    private val COMPONENTS = listOf(
        "TvRadioActivity", "TvRadioPlayerActivity", "TvrRadioHubActivity", "TvrLanRadioActivity",
        "TvrRadioArchiveActivity", "TvrRadioGalaxyActivity", "TvrSunriseActivity", "TvrFmRadioActivity",
        "TvrRadioService", "RadioAlarmReceiver", "RadioWidget"
    )

    @Volatile var loader: ClassLoader? = null
        private set
    @Volatile var plugin: TvRadioPlugin? = null
        private set
    /** نسخه‌ای که همین الان در حافظه است. */
    @Volatile var loadedVersion = 0L
        private set
    var lastError: String? = null
        private set

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun root(c: Context) = File(c.filesDir, "tvradio")
    private fun dirOf(c: Context, version: Long) = File(root(c), "v$version")

    fun installedVersion(c: Context): Long = prefs(c).getLong("current", 0L)
    fun installedName(c: Context): String = prefs(c).getString("name_${installedVersion(c)}", "").orEmpty()
    fun previousVersion(c: Context): Long = prefs(c).getLong("previous", 0L).takeIf { it > 0 && dirOf(c, it).isDirectory } ?: 0L
    fun isInstalled(c: Context): Boolean = installedVersion(c).let { it > 0 && dirOf(c, it).isDirectory }
    fun isReady(): Boolean = plugin != null
    /** نسخهٔ تازه نصب شده ولی تا اجرای دوبارهٔ برنامه همان قبلی در حافظه است. */
    fun needsRestart(c: Context): Boolean = loadedVersion != 0L && loadedVersion != installedVersion(c)

    /** از Application.attachBaseContext؛ پیش از ساخته‌شدن هر Activity/Receiver ماژول. */
    fun init(app: Context) {
        try {
            if (!isInstalled(app)) return
            if (load(app, installedVersion(app))) return
            val previous = previousVersion(app)
            if (previous > 0 && load(app, previous)) {
                prefs(app).edit().putLong("current", previous).putLong("previous", 0L).commit()
                return
            }
            // با این نسخهٔ برنامه سازگار نیست: اجزا خاموش می‌شوند تا کرش نکند
            setComponents(app, false)
        } catch (e: Throwable) {
            lastError = e.message
        }
    }

    /** از رشتهٔ پس‌زمینهٔ شروع برنامه. */
    fun onAppStart(app: Context) {
        try {
            val p = plugin
            if (p != null) p.onStart(app)
            else {
                // کارهای زمان‌بندی‌شدهٔ نسخه‌های قبل (وقتی این بخش داخل برنامه بود)
                WorkManager.getInstance(app).cancelUniqueWork("sat_auto_update_daily")
            }
            TvRadioUpdates.schedule(app)
        } catch (e: Throwable) {
            lastError = e.message
        }
    }

    private fun load(app: Context, version: Long): Boolean {
        return try {
            val dir = dirOf(app, version)
            val dex = dir.listFiles { f -> f.name.endsWith(".dex") }.orEmpty().sortedBy { it.name }
            require(dex.isNotEmpty()) { "no dex" }
            require(prefs(app).getInt("api_$version", 0) <= HOST_API) { "needs a newer app" }
            dex.forEach { it.setReadOnly() } // الزام اندروید ۱۴ برای کد بارگذاری‌شده
            val child = DexClassLoader(dex.joinToString(File.pathSeparator) { it.absolutePath }, app.codeCacheDir.absolutePath, null, app.classLoader)
            val used: ClassLoader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) child else {
                // اندروید ۷ و ۸: AppComponentFactory نیست؛ dex به بارگذار خود برنامه افزوده می‌شود
                appendDex(app.classLoader as BaseDexClassLoader, child)
                app.classLoader
            }
            val entry = used.loadClass("$PKG.TvrEntry").getDeclaredConstructor().newInstance() as TvRadioPlugin
            loader = used
            plugin = entry
            loadedVersion = version
            true
        } catch (e: Throwable) {
            lastError = e.message ?: e.javaClass.simpleName
            false
        }
    }

    private fun appendDex(target: BaseDexClassLoader, extra: BaseDexClassLoader) {
        val listField = BaseDexClassLoader::class.java.getDeclaredField("pathList").apply { isAccessible = true }
        val targetList = listField.get(target)!!
        val elements = targetList.javaClass.getDeclaredField("dexElements").apply { isAccessible = true }
        val a = elements.get(targetList) as Array<*>
        val b = elements.get(listField.get(extra)!!) as Array<*>
        val merged = java.lang.reflect.Array.newInstance(a.javaClass.componentType!!, a.size + b.size)
        System.arraycopy(a, 0, merged, 0, a.size)
        System.arraycopy(b, 0, merged, a.size, b.size)
        elements.set(targetList, merged)
    }

    private fun masterKey(): ByteArray {
        val masked = Base64.decode(BuildConfig.TVR_KEY, Base64.DEFAULT)
        return ByteArray(masked.size) { (masked[it].toInt() xor (0x5A + it * 31)).toByte() }
    }

    fun canVerify(): Boolean = BuildConfig.TVR_KEY.isNotEmpty() && BuildConfig.TVR_PUB.isNotEmpty()

    private fun open(c: Context, file: File): TvRadioPackage.Opened {
        check(canVerify()) { AppLang.t("این نسخهٔ برنامه کلید ماژول ندارد.", "This build of the app has no module key.") }
        return TvRadioPackage.open(file, masterKey(), Base64.decode(BuildConfig.TVR_PUB, Base64.DEFAULT), c.packageName)
    }

    /** شمارهٔ نسخهٔ یک فایل (پس از بررسی امضا)؛ برای پرسیدن از کاربر پیش از نصب نسخهٔ قدیمی‌تر. */
    fun versionOf(c: Context, file: File): Long = open(c, file).number("versionCode")

    /** بررسی، رمزگشایی و نصب. خطا را پرتاب می‌کند و نصب قبلی دست نمی‌خورد. در رشتهٔ پس‌زمینه صدا بزنید. */
    @Synchronized
    fun install(c: Context, file: File) {
        val app = c.applicationContext
        val opened = open(app, file)
        val version = opened.number("versionCode")
        require(version > 0) { "bad version" }
        require(opened.number("hostApi") <= HOST_API && opened.number("minAppBuild") <= (BuildConfig.BUILD_NUMBER.toLongOrNull() ?: 0L)) {
            AppLang.t("این ماژول به نسخهٔ جدیدتر برنامه نیاز دارد.", "This module needs a newer version of the app.")
        }
        val old = installedVersion(app)
        val target = dirOf(app, version)
        if (version != loadedVersion) {
            val tmp = File(root(app), "tmp").apply { deleteRecursively(); mkdirs() }
            TvRadioPackage.extract(opened.payload, tmp)
            target.deleteRecursively()
            check(tmp.renameTo(target)) { "cannot move module" }
        }
        prefs(app).edit()
            .putInt("api_$version", opened.number("hostApi").toInt())
            .putString("name_$version", opened.meta["versionName"].orEmpty())
            .putLong("current", version)
            .putLong("previous", if (old != version) old else prefs(app).getLong("previous", 0L))
            .commit()
        // فقط نسخهٔ فعلی، قبلی و نسخهٔ در حال اجرا نگه داشته می‌شوند
        val keep = setOf(version, prefs(app).getLong("previous", 0L), loadedVersion)
        root(app).listFiles()?.filter { d -> keep.none { d.name == "v$it" } }?.forEach { it.deleteRecursively() }
        if (loadedVersion == 0L) {
            if (!load(app, version)) {
                uninstall(app)
                error(AppLang.t("ماژول بارگذاری نشد: ", "The module could not be loaded: ") + lastError)
            }
        }
        setComponents(app, true)
        plugin?.onStart(app)
    }

    fun rollback(c: Context): Boolean {
        val app = c.applicationContext
        val previous = previousVersion(app)
        if (previous <= 0) return false
        prefs(app).edit().putLong("current", previous).putLong("previous", installedVersion(app)).commit()
        return true
    }

    /** حذف ماژول. داده‌های کاربر (علاقه‌مندی‌ها و تنظیمات) باقی می‌مانند. */
    @Synchronized
    fun uninstall(c: Context) {
        val app = c.applicationContext
        try { plugin?.onRemove(app) } catch (_: Throwable) { }
        setComponents(app, false)
        root(app).deleteRecursively()
        prefs(app).edit().clear().commit()
        // کدی که بارگذاری شده تا پایان این اجرا در حافظه می‌ماند، ولی دیگر از آن استفاده نمی‌شود
        plugin = null
        loader = null
        loadedVersion = 0L
    }

    private fun setComponents(app: Context, enabled: Boolean) {
        val state = if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        for (name in COMPONENTS) try {
            app.packageManager.setComponentEnabledSetting(ComponentName(app.packageName, "$PKG.$name"), state, PackageManager.DONT_KILL_APP)
        } catch (_: Throwable) { }
    }

    /** فایل همراه ماژول (جایگزین assets برنامه). */
    fun openAsset(c: Context, name: String): InputStream =
        File(File(dirOf(c, if (loadedVersion > 0) loadedVersion else installedVersion(c)), "assets"), File(name).name).inputStream()

    /** منبع رابط برنامه با نام (ماژول جدا ساخته می‌شود و نباید به شمارهٔ R تکیه کند). */
    fun res(c: Context, type: String, name: String): Int = c.resources.getIdentifier(name, type, c.packageName)

    /** باز کردن یک صفحهٔ ماژول؛ اگر نصب نباشد صفحهٔ دانلود باز می‌شود. */
    fun open(c: Context, screen: String = "TvRadioActivity") {
        val target = if (isReady() && isInstalled(c)) Intent().setClassName(c, "$PKG.$screen")
        else Intent(c, TvRadioManagerActivity::class.java)
        if (c !is android.app.Activity) target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            c.startActivity(target)
        } catch (e: Throwable) {
            lastError = e.message
            try { c.startActivity(Intent(c, TvRadioManagerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Throwable) { }
        }
    }

    /** برای دستیار صوتی که صفحه‌ها را با نام باز می‌کند. true = خودمان رسیدگی کردیم. */
    fun handles(c: Context, screen: String): Boolean {
        if (screen !in COMPONENTS) return false
        open(c, screen)
        return true
    }

    fun confirmRestart(activity: android.app.Activity) {
        AlertDialog.Builder(activity)
            .setMessage(AppLang.t("نسخهٔ جدید ماژول پس از اجرای دوبارهٔ برنامه فعال می‌شود.", "The new module version becomes active after the app restarts."))
            .setPositiveButton(AppLang.t("اجرای دوباره", "Restart now")) { _, _ ->
                val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
                if (launch?.component != null) {
                    activity.startActivity(Intent.makeRestartActivityTask(launch.component))
                    Runtime.getRuntime().exit(0)
                }
            }
            .setNegativeButton(AppLang.t("بعداً", "Later"), null)
            .show()
    }
}
