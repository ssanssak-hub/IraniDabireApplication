package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat

/**
 * آیکون‌های دانلودی روی صفحهٔ اصلی: اندروید آیکون «اصلی» برنامه را فقط از aliasهای مانیفست (ساخته‌شده هنگام بیلد) عوض می‌کند،
 * پس آیکونِ دانلودشده به‌صورت «میانبر برنامه» با همان عکس به لانچر اضافه می‌شود. با بروزرسانی آیکون، میانبر هم بروز می‌شود.
 */
object IconShortcuts {

    private fun sid(id: String) = "dlicon_$id"

    fun isSupported(ctx: Context): Boolean = try {
        ShortcutManagerCompat.isRequestPinShortcutSupported(ctx.applicationContext)
    } catch (_: Throwable) {
        false
    }

    private fun build(ctx: Context, l: IconStore.Local): ShortcutInfoCompat? {
        val app = ctx.applicationContext
        val src = BitmapFactory.decodeFile(IconStore.file(app, l).absolutePath) ?: return null
        val max = try { ShortcutManagerCompat.getIconMaxWidth(app) } catch (_: Throwable) { 192 }.coerceIn(96, 512)
        val bmp = if (src.width > max) Bitmap.createScaledBitmap(src, max, max, true) else src
        // مستقیم به MainActivity؛ نه alias لانچر که با عوض‌کردن آیکون برنامه غیرفعال می‌شود
        val launch = Intent(app, MainActivity::class.java)
        launch.action = Intent.ACTION_MAIN
        val label = try { app.applicationInfo.loadLabel(app.packageManager).toString() } catch (_: Throwable) { "App" }
        return ShortcutInfoCompat.Builder(app, sid(l.id))
            .setShortLabel(label)
            .setLongLabel(label)
            .setIcon(IconCompat.createWithBitmap(bmp))
            .setIntent(launch)
            .build()
    }

    /** درخواست افزودن میانبر (کاربر در پنجرهٔ سیستم تأیید می‌کند). */
    fun requestPin(ctx: Context, l: IconStore.Local): Boolean = try {
        val info = build(ctx, l)
        if (info == null) false else {
            val ok = ShortcutManagerCompat.requestPinShortcut(ctx.applicationContext, info, null)
            // اگر از قبل پین بوده، آیکونش را هم تازه کن
            try { ShortcutManagerCompat.updateShortcuts(ctx.applicationContext, listOf(info)) } catch (_: Throwable) {}
            ok
        }
    } catch (_: Throwable) {
        false
    }

    fun pinnedIds(ctx: Context): Set<String> {
        if (Build.VERSION.SDK_INT < 25) return emptySet()
        return try {
            val sm = ctx.applicationContext.getSystemService(ShortcutManager::class.java)
            sm.pinnedShortcuts.map { it.id }.filter { it.startsWith("dlicon_") }.map { it.removePrefix("dlicon_") }.toSet()
        } catch (_: Throwable) {
            emptySet()
        }
    }

    /** اگر این آیکون پین شده، عکس میانبر را با نسخهٔ تازه عوض می‌کند. */
    fun refresh(ctx: Context, l: IconStore.Local) {
        try {
            if (l.id !in pinnedIds(ctx)) return
            val info = build(ctx, l) ?: return
            ShortcutManagerCompat.updateShortcuts(ctx.applicationContext, listOf(info))
        } catch (_: Throwable) {
        }
    }

    /** میانبرهای پین‌شدهٔ قدیمی را که به alias غیرفعال اشاره می‌کنند درست می‌کند. */
    fun repair(ctx: Context) {
        val pinned = pinnedIds(ctx)
        if (pinned.isEmpty()) return
        IconStore.list(ctx).filter { it.id in pinned }.forEach { refresh(ctx, it) }
    }

    fun disable(ctx: Context, id: String) {
        try {
            ShortcutManagerCompat.disableShortcuts(
                ctx.applicationContext, listOf(sid(id)),
                AppLang.t("این آیکون از برنامه حذف شد", "This icon was removed from the app")
            )
        } catch (_: Throwable) {
        }
    }
}
