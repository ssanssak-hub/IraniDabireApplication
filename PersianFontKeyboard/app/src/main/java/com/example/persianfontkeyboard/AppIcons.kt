package com.example.persianfontkeyboard

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Process
import android.util.LruCache
import androidx.core.graphics.drawable.toBitmap
import org.json.JSONObject
import kotlin.math.max

/**
 * فهرست «آیکون اپلیکیشن» (مثل تلگرام): آیکون واقعی برنامه در لانچر عوض می‌شود.
 *
 * ساز و کار: برای هر عکسِ پوشهٔ `app/app_icons/` در زمان بیلد یک `activity-alias` ساخته می‌شود
 * (tools/IconGenerator.java از راه Gradle). با فعال‌کردن یک alias و غیرفعال‌کردن بقیه، آیکون لانچر عوض می‌شود.
 * اطلاعات آیکون‌ها (نام، دسته، توضیح …) در `assets/app_icons.json` که همان بیلد می‌سازد خوانده می‌شود.
 * alias پیش‌فرض `.LauncherDefault` با آیکون اصلی برنامه است.
 */
object AppIcons {

    private const val INDEX = "app_icons.json"
    private const val PKG = "com.example.persianfontkeyboard"
    private const val DEFAULT_ALIAS = "$PKG.LauncherDefault"

    class Entry(
        val id: String,
        /** نام منبع mipmap (مثل `appicon_gold`). */
        val res: String,
        /** نام کلاس alias بدون پکیج (مثل `AppIconAlias_gold`). */
        val alias: String,
        val titleFa: String,
        val titleEn: String,
        val categoryFa: String,
        val categoryEn: String,
        val descFa: String,
        val descEn: String,
        val author: String,
        val order: Int
    ) {
        val component: String get() = "$PKG.$alias"
        fun title(): String = AppLang.t(titleFa.ifBlank { id }, titleEn.ifBlank { titleFa.ifBlank { id } })
        fun category(): String = AppLang.t(categoryFa, categoryEn.ifBlank { categoryFa })
        fun description(): String = AppLang.t(descFa, descEn.ifBlank { descFa })
    }

    @Volatile private var cache: List<Entry>? = null

    private val thumbs = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 12).toInt().coerceAtLeast(2 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    // ---------------------------------------------------------------- فهرست

    fun load(context: Context, force: Boolean = false): List<Entry> {
        if (!force) cache?.let { return it }
        val list = ArrayList<Entry>()
        try {
            val text = context.applicationContext.assets.open(INDEX).bufferedReader(Charsets.UTF_8).use { it.readText() }
            val arr = JSONObject(text).optJSONArray("icons")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val res = o.optString("res")
                    val alias = o.optString("alias")
                    if (res.isEmpty() || alias.isEmpty()) continue
                    list += Entry(
                        id = o.optString("id").ifEmpty { res },
                        res = res, alias = alias,
                        titleFa = o.optString("title"), titleEn = o.optString("title_en"),
                        categoryFa = o.optString("category"), categoryEn = o.optString("category_en"),
                        descFa = o.optString("description"), descEn = o.optString("description_en"),
                        author = o.optString("author"), order = o.optInt("order", 1000 + i)
                    )
                }
            }
        } catch (_: Exception) {
            // فهرست نبود: هیچ آیکون اضافه‌ای وجود ندارد
        }
        val sorted = list.sortedWith(compareBy<Entry>({ it.order }, { it.res }))
        cache = sorted
        return sorted
    }

    // ---------------------------------------------------------------- تصویر

    fun cachedThumb(entry: Entry?, px: Int): Bitmap? = thumbs.get(key(entry, px))

    /** بیت‌مپ کوچک‌شده (روی ترد پس‌زمینه صدا بزنید). entry=null یعنی آیکون پیش‌فرض برنامه. */
    fun thumb(context: Context, entry: Entry?, px: Int): Bitmap? {
        val k = key(entry, px)
        thumbs.get(k)?.let { return it }
        val bmp = try {
            if (entry == null) {
                context.packageManager.getApplicationIcon(context.packageName).toBitmap(px, px, Bitmap.Config.ARGB_8888)
            } else {
                decode(context, entry, px)
            }
        } catch (_: Throwable) {
            null
        } ?: return null
        thumbs.put(k, bmp)
        return bmp
    }

    private fun key(entry: Entry?, px: Int) = "${entry?.res ?: "__default"}@$px"

    private fun decode(context: Context, entry: Entry, maxPx: Int): Bitmap? {
        val res = context.resources
        val id = res.getIdentifier(entry.res, "mipmap", context.packageName)
        if (id == 0) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(res, id, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        return BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    // ---------------------------------------------------------------- تغییر آیکون لانچر

    private fun isEnabled(pm: PackageManager, cn: ComponentName, manifestDefault: Boolean): Boolean =
        when (pm.getComponentEnabledSetting(cn)) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> manifestDefault
        }

    /** شناسهٔ آیکون فعلی؛ null یعنی آیکون پیش‌فرض. */
    /**
     * اگر آیکون انتخابی کاربر در نسخهٔ تازه حذف یا تغییر نام داده شده باشد، هیچ ورودی لانچری روشن نمی‌ماند
     * و برنامه از صفحهٔ گوشی ناپدید می‌شود؛ در این حالت آیکون اصلی دوباره روشن می‌شود.
     */
    fun ensureLauncher(context: Context) {
        try {
            val app = context.applicationContext
            val pm = app.packageManager
            val launcher = Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .setPackage(app.packageName)
            if (pm.queryIntentActivities(launcher, 0).isEmpty()) {
                pm.setComponentEnabledSetting(
                    ComponentName(app.packageName, DEFAULT_ALIAS),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
                )
            }
        } catch (_: Throwable) {
        }
    }

    fun currentId(context: Context): String? {
        val app = context.applicationContext
        val pm = app.packageManager
        return load(app).firstOrNull { isEnabled(pm, ComponentName(app.packageName, it.component), false) }?.id
    }

    /**
     * آیکون لانچر را عوض می‌کند (entry=null → پیش‌فرض). ابتدا مقصد فعال و بعد بقیه غیرفعال می‌شوند
     * تا هیچ لحظه‌ای برنامه بدون آیکون نماند.
     */
    fun apply(context: Context, entry: Entry?): Boolean {
        val app = context.applicationContext
        val all = listOf(DEFAULT_ALIAS) + load(app).map { it.component }
        return applyComponents(app, if (entry == null) DEFAULT_ALIAS else entry.component, all)
    }

    /** فعال‌کردن alias مقصد و غیرفعال‌کردن بقیه (از LanguageRestartActivity هم صدا زده می‌شود). */
    fun applyComponents(context: Context, target: String, all: List<String>): Boolean {
        val app = context.applicationContext
        val pm = app.packageManager
        return try {
            pm.setComponentEnabledSetting(
                ComponentName(app.packageName, target),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
            )
            for (name in all) {
                if (name == target) continue
                pm.setComponentEnabledSetting(
                    ComponentName(app.packageName, name),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
                )
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * تغییر آیکون + «بسته‌شدن و بازشدن خودکار برنامه».
     * با غیرفعال‌شدن alias قبلی، اندروید تسک برنامه را می‌بندد و دیگر چیزی آن را باز نمی‌کرد. اینجا تغییر alias
     * در فرایند جداگانهٔ [LanguageRestartActivity] انجام می‌شود (همان الگوی ری‌استارت زبان)؛ بعد برنامه از alias جدید دوباره باز می‌شود.
     */
    fun applyAndRestart(activity: Activity, entry: Entry?): Boolean {
        val app = activity.applicationContext
        val all = ArrayList<String>()
        all += DEFAULT_ALIAS
        load(app).forEach { all += it.component }
        val target = if (entry == null) DEFAULT_ALIAS else entry.component
        return try {
            val next = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = ComponentName(app.packageName, target)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val trampoline = Intent(activity, LanguageRestartActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(LanguageRestartActivity.EXTRA_NEXT, next)
                putExtra(LanguageRestartActivity.EXTRA_PID, Process.myPid())
                putExtra(LanguageRestartActivity.EXTRA_ICON_TARGET, target)
                putStringArrayListExtra(LanguageRestartActivity.EXTRA_ICON_ALL, all)
            }
            activity.startActivity(trampoline)
            activity.finishAffinity()
            activity.overridePendingTransition(0, 0)
            true
        } catch (_: Throwable) {
            apply(activity, entry)
        }
    }
}
