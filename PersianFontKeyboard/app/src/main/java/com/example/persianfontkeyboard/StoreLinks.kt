package com.example.persianfontkeyboard

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * تشخیص فروشگاهی که برنامه از آن نصب شده و ساخت پیوند «صفحهٔ برنامه» همان فروشگاه.
 *
 * چرا؟ مایکت، کافه‌بازار و گوگل‌پلی اجازه نمی‌دهند داخل برنامه پیوند «نصب/دانلود مستقیم»
 * (مثل APK در گیت‌هاب یا سایت شخصی) گذاشته شود؛ پیوندِ اشتراک و بروزرسانی باید به
 * صفحهٔ برنامه در خود فروشگاه برود. این کلاس همین کار را به‌صورت خودکار انجام می‌دهد.
 */
object StoreLinks {

    /** شناسهٔ بستهٔ برنامه (همان applicationId). */
    const val PACKAGE_ID = "irani.script.keyboards"

    enum class Store(val installer: String?, val faName: String) {
        MYKET("ir.mservices.market", AppLang.t("مایکت", "Myket")),
        BAZAAR("com.farsitel.bazaar", AppLang.t("کافه‌بازار", "Cafe Bazaar")),
        PLAY("com.android.vending", AppLang.t("گوگل‌پلی", "Google Play")),
        /** نصب دستی (APK)، مرورگر، ابزار توسعه یا هر منبع ناشناس دیگر. */
        OTHER(null, "")
    }

    /** نام بستهٔ برنامه‌ای که این اپ را نصب کرده (یا null). */
    private fun installerPackage(context: Context): String? = try {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 30) {
            pm.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(context.packageName)
        }
    } catch (_: PackageManager.NameNotFoundException) {
        null
    } catch (_: Exception) {
        null
    }

    fun detect(context: Context): Store {
        val installer = installerPackage(context) ?: return Store.OTHER
        return Store.values().firstOrNull { it.installer == installer } ?: Store.OTHER
    }

    /** پیوند صفحهٔ برنامه در فروشگاه؛ برای منبع ناشناس null برمی‌گرداند. */
    fun pageUrl(store: Store): String? = when (store) {
        Store.MYKET -> "https://myket.ir/app/$PACKAGE_ID"
        Store.BAZAAR -> "https://cafebazaar.ir/app/$PACKAGE_ID"
        Store.PLAY -> "https://play.google.com/store/apps/details?id=$PACKAGE_ID"
        Store.OTHER -> null
    }

    fun pageUrl(context: Context): String? = pageUrl(detect(context))
}
