package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.provider.Settings

/** کمک‌های اندرویدیِ پخش‌کنندهٔ تلویزیون و رادیو: تشخیص VPN، باز کردن تنظیمات، پلیر بیرونی و گزارش خطای بی‌رمز. */
object StreamPlayerAssist {

    /** VPN روی شبکهٔ فعال روشن است؟ */
    fun isVpnActive(ctx: Context): Boolean {
        return try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } catch (_: Throwable) {
            false
        }
    }

    private fun startSettings(act: Activity, action: String): Boolean = try {
        act.startActivity(Intent(action))
        true
    } catch (_: Throwable) {
        false
    }

    fun openDateSettings(act: Activity): Boolean = startSettings(act, Settings.ACTION_DATE_SETTINGS)

    fun openVpnSettings(act: Activity): Boolean =
        startSettings(act, "android.settings.VPN_SETTINGS") || startSettings(act, Settings.ACTION_WIRELESS_SETTINGS)

    /**
     * لینک را در پلیر دیگرِ گوشی (VLC، MX Player، …) باز می‌کند. هدرهای لازم (Referer، User-Agent، …) برای پلیرهایی که
     * پشتیبانی کنند (مثل MX Player) به‌صورت extra «headers» فرستاده می‌شوند. false = پلیری پیدا نشد.
     */
    fun openExternal(act: Activity, url: String, title: String, headers: Map<String, String>): Boolean {
        return try {
            val i = Intent(Intent.ACTION_VIEW)
            val mime = when {
                MovieFormat.isHls(url) -> "application/x-mpegURL"
                MovieFormat.isDash(url) -> "application/dash+xml"
                else -> "video/*"
            }
            i.setDataAndType(Uri.parse(url), mime)
            i.putExtra("title", title)
            if (headers.isNotEmpty()) {
                val arr = ArrayList<String>()
                for ((k, v) in headers) {
                    arr.add(k)
                    arr.add(v)
                }
                i.putExtra("headers", arr.toTypedArray())
            }
            act.startActivity(Intent.createChooser(i, title))
            true
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * گزارش خطای قابل‌ارسال برای پشتیبان: نام کانال، آدرس، کد و نوع درخواست، اختلاف ساعت و وضعیت VPN.
     * همهٔ توکن‌ها، کلیدها و رمزها با [StreamRedact] پنهان می‌شوند.
     */
    fun safeReport(
        channel: String, url: String, variantIdx: Int, variantCount: Int,
        errorText: String, httpCode: Int, failKind: String,
        skewSec: Long, skewKnown: Boolean, vpn: Boolean
    ): String {
        val sb = StringBuilder()
        sb.append("📺 ").append(channel).append('\n')
        sb.append(AppLang.t("لینک", "Link")).append(": ").append(url)
            .append(" (").append(variantIdx + 1).append('/').append(variantCount).append(")\n")
        if (errorText.isNotBlank()) sb.append(AppLang.t("خطا", "Error")).append(": ").append(errorText).append('\n')
        if (httpCode > 0) {
            sb.append(AppLang.t("کد HTTP", "HTTP code")).append(": ").append(httpCode)
            if (failKind.isNotBlank()) sb.append(" (").append(failKind).append(')')
            sb.append('\n')
        }
        sb.append(AppLang.t("اختلاف ساعت با سرور", "Clock offset vs server")).append(": ")
            .append(if (skewKnown) "${skewSec}s" else AppLang.t("نامعلوم", "unknown")).append('\n')
        sb.append("VPN: ").append(if (vpn) AppLang.t("روشن", "on") else AppLang.t("خاموش", "off")).append('\n')
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(") · ").append(Build.MODEL)
        return StreamRedact.redact(sb.toString())
    }
}
