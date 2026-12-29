package com.example.persianfontkeyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.net.HttpURLConnection
import java.net.URL

/** ابزارهای تازهٔ ماژول: وضعیت منبع‌ها، پشتیبان علاقه‌مندی‌ها و کانال شانسی. فقط با به‌روزرسانی ماژول می‌رسند. */
object TvrExtraTools {

    private const val HEADER = "TVRFAV1"

    fun encodeFavorites(keys: Collection<String>): String =
        (listOf(HEADER) + keys.filter { it.isNotBlank() && !it.contains('\n') }.sorted()).joinToString("\n")

    /** null = متن، پشتیبان علاقه‌مندی‌ها نیست. */
    fun decodeFavorites(text: String): List<String>? {
        val lines = text.split('\n').map { it.trim('\r') }
        if (lines.firstOrNull()?.trim() != HEADER) return null
        return lines.drop(1).filter { it.isNotBlank() }
    }

    private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()

    fun backupFavorites(act: AppCompatActivity) {
        val favs = TvrStore.favorites(act)
        if (favs.isEmpty()) {
            toast(act, AppLang.t("علاقه‌مندی‌ای برای پشتیبان‌گیری نیست", "No favorites to back up"))
            return
        }
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("favorites", encodeFavorites(favs)))
        toast(act, AppLang.t("پشتیبان کپی شد؛ آن را در جای امنی بچسبانید", "Backup copied; paste it somewhere safe"))
    }

    /** بازیابی فقط اضافه می‌کند و هیچ علاقه‌مندی‌ای را حذف نمی‌کند. */
    fun restoreFavorites(act: AppCompatActivity, done: () -> Unit) {
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text?.toString().orEmpty() else ""
        val keys = decodeFavorites(text)
        if (keys == null) {
            toast(act, AppLang.t("اول متن پشتیبان را کپی کنید، بعد دوباره بزنید", "Copy the backup text first, then try again"))
            return
        }
        var added = 0
        val have = TvrStore.favorites(act)
        for (k in keys) if (k !in have) {
            TvrStore.toggleFavorite(act, k)
            added++
        }
        toast(act, AppLang.t("$added کانال به علاقه‌مندی‌ها اضافه شد", "$added channels added to favorites"))
        done()
    }

    /** فقط ابتدای پاسخ خوانده می‌شود تا فهرست‌های حجیم دانلود کامل نشوند. */
    private fun alive(url: String): Boolean = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("User-Agent", "PersianFontKeyboard/1.0")
        try {
            if (c.responseCode !in 200..299) false
            else {
                val buf = ByteArray(4096)
                var n = 0
                c.inputStream.use { s ->
                    while (n < buf.size) {
                        val r = s.read(buf, n, buf.size - n)
                        if (r < 0) break
                        n += r
                    }
                }
                val head = String(buf, 0, n, Charsets.UTF_8)
                head.contains("#EXTM3U") || head.contains("#EXTINF")
            }
        } finally {
            c.disconnect()
        }
    } catch (_: Exception) {
        false
    }

    /** منبع‌های روشن (به‌جز ۱۸+) را با آینه‌هایشان آزمایش می‌کند؛ چیزی حذف یا خاموش نمی‌شود. */
    fun checkSources(act: AppCompatActivity) {
        val ids = TvrStore.enabledIds(act)
        val list = TvrPresets.all.filter {
            it.id in ids && !TvrPresets.isAdult(it.id) &&
                !it.url.startsWith(TvrPresets.ASSET_PREFIX) && it.url != StreamRadio.IRANSEDA_URL
        }
        toast(act, AppLang.t("در حال بررسی ${list.size} منبع…", "Checking ${list.size} sources…"))
        Thread {
            val english = AppLang.t("fa", "en") == "en"
            val lines = ArrayList<String>()
            for (p in list) {
                if (act.isFinishing || act.isDestroyed) return@Thread
                val mark = if (alive(p.url)) "✅"
                else if (TvrRepo.mirrorsOf(p).any { alive(it) }) "🪞"
                else "❌"
                lines.add("$mark ${p.title(english)}")
            }
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                val legend = AppLang.t(
                    "✅ سالم   🪞 فقط از آینه   ❌ در دسترس نیست (شاید اینترنت یا فیلتر)",
                    "✅ OK   🪞 mirror only   ❌ unreachable (maybe network or filtering)"
                )
                AlertDialog.Builder(act)
                    .setTitle(AppLang.t("وضعیت منبع‌ها", "Source status"))
                    .setMessage(legend + "\n\n" + lines.joinToString("\n"))
                    .setPositiveButton(AppLang.t("بستن", "Close"), null)
                    .showStyled()
            }
        }.start()
    }

    /** آخرین کانالی که دیده شده و هنوز در فهرست است. */
    fun lastWatched(c: Context, all: List<StreamItem>): StreamItem? {
        for (key in TvrStore.recents(c)) {
            val item = all.firstOrNull { it.key == key }
            if (item != null) return item
        }
        return null
    }

    /** تعداد کانال‌ها و لینک‌ها به تفکیک مبدأ. */
    fun showStats(act: AppCompatActivity, all: List<StreamItem>) {
        val english = AppLang.isEnglish
        val counts = LinkedHashMap<String, Int>()
        var links = 0
        for (item in all) {
            val name = item.info.origin.icon + " " + item.info.origin.title(english)
            counts[name] = (counts[name] ?: 0) + 1
            links += item.variants.size
        }
        val head = AppLang.t("کانال‌ها: ${all.size}   لینک‌ها: $links", "Channels: ${all.size}   Links: $links")
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("آمار فهرست", "List statistics"))
            .setMessage(head + "\n\n" + counts.entries.joinToString("\n") { it.key + ": " + it.value })
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** یک کانال شانسی از علاقه‌مندی‌ها (لینک مرده‌نشده)؛ null اگر نباشد. */
    fun randomFavorite(c: Context, all: List<StreamItem>): StreamItem? {
        val favs = TvrStore.favorites(c)
        val pool = all.filter { it.key in favs && TvrHealth.status(c, it.best.url) != TvrHealth.DEAD }
        return if (pool.isEmpty()) null else pool[(System.nanoTime() % pool.size).toInt().let { if (it < 0) -it else it }]
    }
}
