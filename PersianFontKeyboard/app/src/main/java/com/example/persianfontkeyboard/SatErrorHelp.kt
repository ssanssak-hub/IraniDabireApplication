package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.provider.Settings
import java.util.Locale

/**
 * Turns a raw playback error (HTTP code + which file failed + VPN state) into a plain-language hint
 * with an optional one-tap action (open date settings, VPN settings, refresh links).
 */
object SatErrorHelp {
    enum class Action { NONE, DATE_SETTINGS, VPN_SETTINGS, REFRESH_LINKS }

    class Hint(val message: String, val action: Action, val button: String)

    /** True when the active network is a VPN. */
    fun isVpnOn(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork
        val caps = if (net != null) cm.getNetworkCapabilities(net) else null
        caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
    } catch (_: Throwable) {
        false
    }

    /** True if [uri] looks like a manifest/playlist rather than a media segment. */
    fun isManifestUri(uri: String): Boolean {
        val p = uri.lowercase(Locale.ROOT).substringBefore('?')
        return p.endsWith(".mpd") || p.endsWith(".m3u8") || p.endsWith(".m3u")
    }

    /** A hint for the final error screen, or null when the generic message is enough. */
    fun forHttp(code: Int, manifest: Boolean, vpnOn: Boolean): Hint? = when {
        (code == 401 || code == 403) && vpnOn -> Hint(
            AppLang.t(
                "VPN روشن است و سرور درخواست را رد کرد. IP سرورهای VPN معمولاً مسدود می‌شود؛ کشور یا سرور VPN را عوض کنید.",
                "A VPN is on and the server refused the request. VPN server IPs are often blocked; switch the VPN country or server."
            ),
            Action.VPN_SETTINGS,
            AppLang.t("🔐 تنظیمات VPN", "🔐 VPN settings")
        )
        (code == 404 || code == 410) && !manifest -> Hint(
            AppLang.t(
                "فایل پیدا نشد. در پخش زنده DASH اگر ساعت گوشی دقیق نباشد قطعه‌ها ۴۰۴ می‌دهند؛ تاریخ و ساعت را روی «خودکار» بگذارید.",
                "A media file wasn't found. In live DASH a wrong phone clock gives 404 on segments; set date & time to automatic."
            ),
            Action.DATE_SETTINGS,
            AppLang.t("⏰ تنظیمات تاریخ و ساعت", "⏰ Date & time settings")
        )
        (code == 404 || code == 410) && manifest -> Hint(
            AppLang.t(
                "فهرست پخش دیگر وجود ندارد؛ لینک منقضی شده است.",
                "The playlist no longer exists; the link has expired."
            ),
            Action.REFRESH_LINKS,
            AppLang.t("🔄 گرفتن لینک تازه", "🔄 Get fresh links")
        )
        else -> null
    }

    /** Opens a system settings screen for [a]; false if it can't be opened. */
    fun open(ctx: Context, a: Action): Boolean {
        val act = when (a) {
            Action.DATE_SETTINGS -> Settings.ACTION_DATE_SETTINGS
            Action.VPN_SETTINGS ->
                if (Build.VERSION.SDK_INT >= 24) Settings.ACTION_VPN_SETTINGS else Settings.ACTION_WIRELESS_SETTINGS
            else -> return false
        }
        return try {
            ctx.startActivity(Intent(act))
            true
        } catch (_: Throwable) {
            false
        }
    }
}
