package com.example.persianfontkeyboard

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** مخزن‌های آماده: کاربر روی هرکدام بزند آزمایش و به «مخزن‌های من» اضافه می‌شود. */
object TvrReadyRepos {

    class Ready(val fa: String, val en: String, val url: String)

    private const val GH = "https://github.com/"

    val all: List<Ready> = listOf(
        Ready("📺 همهٔ شبکه‌های فارسی (iptv-iran)", "📺 All Persian channels (iptv-iran)", GH + "shayanline/iptv-iran/blob/main/playlists/fa/iran.m3u"),
        Ready("📺 ایران (iptv-org)", "📺 Iran (iptv-org)", GH + "iptv-org/iptv/blob/master/streams/ir.m3u"),
        Ready("📺 افغانستان (iptv-org)", "📺 Afghanistan (iptv-org)", GH + "iptv-org/iptv/blob/master/streams/af.m3u"),
        Ready("📺 تاجیکستان (iptv-org)", "📺 Tajikistan (iptv-org)", GH + "iptv-org/iptv/blob/master/streams/tj.m3u"),
        Ready("📺 ایران (Free-TV)", "📺 Iran (Free-TV)", GH + "Free-TV/IPTV/blob/master/playlists/playlist_iran.m3u8"),
        Ready("🌍 جهان (Free-TV)", "🌍 World (Free-TV)", GH + "Free-TV/IPTV/blob/master/playlist.m3u8"),
        Ready("📰 خبر انگلیسی (Free-TV)", "📰 English news (Free-TV)", GH + "Free-TV/IPTV/blob/master/playlists/playlist_zz_news_en.m3u8"),
        Ready("📰 خبر جهان (Streamline)", "📰 World news (Streamline)", GH + "streamline-iptv/iptv-playlists/blob/dist/categories/news.m3u"),
        Ready("📻 رادیوهای فارسی (junguler)", "📻 Persian radios (junguler)", GH + "junguler/m3u-radio-music-playlists/blob/main/+checked+/p/persian.m3u")
    )

    private fun toast(act: AppCompatActivity, s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    /** فهرست راه دور؛ با ویرایش این فایل، مخزن تازه بدون ساخت دوبارهٔ ماژول می‌رسد. */
    private const val REMOTE = "https://raw.githubusercontent.com/ssanssak-hub/Ancient-Iranian-script-download-/main/tvradio-repos.json"

    fun parseRemote(json: String): List<Ready> = try {
        val a = JSONArray(json)
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Ready(o.optString("fa"), o.optString("en"), o.optString("url"))
        }.filter { it.fa.isNotBlank() && TvrRepoSpecLogic.parse(it.url) != null }
    } catch (_: Exception) {
        emptyList()
    }

    /** فهرست داخلی هیچ‌وقت حذف نمی‌شود؛ موارد راه دور فقط اضافه می‌شوند. */
    fun show(act: AppCompatActivity, changed: () -> Unit) {
        val prefs = act.getSharedPreferences("tvr_more", Context.MODE_PRIVATE)
        Thread {
            try {
                val c = URL(REMOTE).openConnection() as HttpURLConnection
                c.connectTimeout = 6000
                c.readTimeout = 6000
                val text = c.inputStream.bufferedReader().use { it.readText() }
                if (parseRemote(text).isNotEmpty()) prefs.edit().putString("remote_repos", text).apply()
            } catch (_: Exception) {
            }
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                val remote = parseRemote(prefs.getString("remote_repos", "").orEmpty())
                showList(act, (all + remote).distinctBy { TvrRepoSpecLogic.parse(it.url)?.key }, changed)
            }
        }.start()
    }

    private fun showList(act: AppCompatActivity, all: List<Ready>, changed: () -> Unit) {
        val english = AppLang.isEnglish
        val have = TvrCustomRepos.all(act).map { it.spec.key }
        val labels = all.map { r ->
            val added = TvrRepoSpecLogic.parse(r.url)?.key in have
            (if (added) "✅ " else "➕ ") + (if (english && r.en.isNotBlank()) r.en else r.fa)
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("📦 مخزن‌های آماده", "📦 Ready repositories"))
            .setItems(labels.toTypedArray()) { _, i -> fetch(act, all[i], changed) }
            .setNeutralButton(AppLang.t("آدرس دلخواه / هاگینگ‌فیس", "Custom / Hugging Face")) { _, _ -> TvrUpdateUi.showAddRepo(act, changed) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun fetch(act: AppCompatActivity, r: Ready, changed: () -> Unit) {
        val spec = TvrRepoSpecLogic.parse(r.url) ?: return
        if (TvrCustomRepos.all(act).any { it.spec.key == spec.key }) {
            // قبلاً اضافه شده: فقط لینک‌ها دوباره دریافت می‌شوند
            changed()
            return
        }
        val english = AppLang.isEnglish
        val title = if (english) r.en else r.fa
        toast(act, AppLang.t("در حال دریافت لینک‌ها…", "Fetching links…"))
        val app = act.applicationContext
        Thread {
            val probe = TvrCustomRepo("repo_test", spec, title, true, 0L)
            val res = try { TvrCustomRepoFetcher.fetch(app, probe, true) } catch (_: Throwable) { null }
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                if (res == null || res.channels.isEmpty()) {
                    toast(act, AppLang.t("دریافت نشد؛ اینترنت یا VPN را بررسی کنید ", "Couldn't fetch; check your internet or VPN ") + (res?.error ?: ""))
                    return@runOnUiThread
                }
                TvrCustomRepos.add(app, spec, title)
                toast(act, AppLang.t("${res.channels.size} لینک اضافه شد", "${res.channels.size} links added"))
                changed()
            }
        }.start()
    }
}
