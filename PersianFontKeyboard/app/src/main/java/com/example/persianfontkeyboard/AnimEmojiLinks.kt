package com.example.persianfontkeyboard

import android.content.Context
import android.net.Uri
import com.example.persianfontkeyboard.dictionary.DictionaryLink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * اشتراک‌گذاری پک بین کاربران برنامه:
 *  • لینک: dabireemoji://pack/<شناسه> (برای پک‌های مخزن/تلگرام) یا همان لینک t.me/addemoji/… ؛ با QR هم قابل اسکن است.
 *  • ZIP: برای پک‌های محلی (فایل‌ساز) که جای دیگری ندارند؛ گیرنده با «افزودن از فایل‌ها» اضافه می‌کند.
 *  • پشتیبان‌گیری کامل همهٔ پک‌ها و علاقه‌مندی‌ها در یک ZIP و بازیابی آن.
 */
object AnimEmojiLinks {

    const val SCHEME = "dabireemoji"

    /** لینک قابل‌اشتراک یک پک؛ null برای پک محلی (برایش ZIP بفرستید). */
    fun linkFor(p: AnimEmojiStore.Pack): String? = when (p.source) {
        "telegram", "server" -> "https://t.me/" + (if (p.kind == AnimEmojiStore.KIND_STICKER) "addstickers" else "addemoji") + "/${p.id}"
        "repo" -> "$SCHEME://pack/${p.id}"
        else -> null
    }

    /** از لینک dabireemoji، لینک تلگرام یا نام ساده، شناسهٔ پک را درمی‌آورد. */
    fun parseId(text: String): String? {
        val s = text.trim()
        Regex("$SCHEME://pack/([A-Za-z0-9_]{1,64})").find(s)?.let { return AnimEmojiStore.normalizeId(it.groupValues[1]) }
        return AnimEmojiImporter.parseSetName(s)?.let { AnimEmojiStore.normalizeId(it) }
    }

    fun qr(text: String) = DictionaryLink.qrBitmap(text, 720)

    /** نصب از روی لینک/QR: اول مخزن (بدون توکن)، بعد تلگرام (با توکن). */
    fun installFromLink(c: Context, text: String, kind: String = AnimEmojiStore.KIND_EMOJI, progress: (Int, Int) -> Unit): AnimEmojiImporter.Result {
        val app = c.applicationContext
        // آدرس گیت‌هاب (ZIP): دانلود و بازکردن خودکار
        if (AnimEmojiRepo.isGithubUrl(text)) return AnimEmojiRepo.installFromZipUrl(app, text, progress, kind)
        val id = parseId(text)
            ?: return AnimEmojiImporter.Result.Fail(AppLang.t("لینک پک شناخته نشد", "The pack link wasn't recognized"))
        // مخزن فقط ایموجی دارد؛ استیکرها مستقیم از ربات مرکزی می‌آیند
        if (kind == AnimEmojiStore.KIND_EMOJI) {
            val remote = try { AnimEmojiRepo.cachedCatalog().ifEmpty { AnimEmojiRepo.fetchCatalog(app) } } catch (_: Exception) { emptyList() }
            remote.firstOrNull { it.id.equals(id, true) }?.let { return AnimEmojiRepo.install(app, it, progress) }
        }
        var serverError: String? = null
        if (AnimEmojiServer.enabled(app)) {
            when (val r = AnimEmojiServer.install(app, id, kind, progress)) {
                is AnimEmojiImporter.Result.Ok -> return r
                is AnimEmojiImporter.Result.Fail -> serverError = r.message
            }
        }
        if (AnimEmojiStore.canFetchFromTelegram(app)) return AnimEmojiImporter.importTelegram(app, id, kind, progress)
        return AnimEmojiImporter.Result.Fail(serverError ?: AppLang.t(
            "این پک در مخزن نیست. برای گرفتن از تلگرام، آدرس ربات مرکزی یا توکن ربات خودتان را در تنظیمات «سامانه شکلک‌ها» وارد کنید.",
            "This pack isn't in the repository. To fetch it from Telegram, set the central bot address or your own bot token in the “Emoji system” settings."))
    }

    // ------------------------------------------------------------------ پشتیبان‌گیری

    /** همهٔ پک‌ها (پوشه‌هایشان) + علاقه‌مندی‌ها در یک ZIP. توکن ربات عمداً ذخیره نمی‌شود. */
    fun backup(c: Context, out: Uri): Int {
        val app = c.applicationContext
        var n = 0
        app.contentResolver.openOutputStream(out)?.use { os ->
            ZipOutputStream(os.buffered()).use { z ->
                for (p in AnimEmojiStore.packs(app)) {
                    val dir = AnimEmojiStore.packDir(app, p.id)
                    dir.listFiles()?.filter { it.isFile }?.forEach { f ->
                        z.putNextEntry(ZipEntry("packs/${p.id}/${f.name}")); z.write(f.readBytes()); z.closeEntry()
                    }
                    n++
                }
                z.putNextEntry(ZipEntry("favorites.json"))
                z.write(JSONArray(AnimEmojiStore.favorites(app)).toString().toByteArray(Charsets.UTF_8))
                z.closeEntry()
            }
        }
        return n
    }

    /** پک‌های یک ZIP پشتیبان را برمی‌گرداند (پک هم‌نام جایگزین می‌شود). تعداد پک‌های بازیابی‌شده. */
    fun restore(c: Context, input: Uri): Int {
        val app = c.applicationContext
        val tmpRoot = File(app.cacheDir, "emoji_restore_${System.nanoTime()}").apply { mkdirs() }
        var favorites: List<String> = emptyList()
        try {
            app.contentResolver.openInputStream(input)?.use { ins ->
                ZipInputStream(ins.buffered()).use { z ->
                    var e = z.nextEntry
                    while (e != null) {
                        val name = e.name
                        if (!e.isDirectory && !name.contains("..")) {
                            val data = AnimEmojiImporter.readLimited(z, 40L * 1024 * 1024)
                            if (name == "favorites.json") {
                                favorites = runCatching { JSONArray(String(data, Charsets.UTF_8)).let { a -> (0 until a.length()).map { a.getString(it) } } }.getOrDefault(emptyList())
                            } else if (name.startsWith("packs/")) {
                                val rel = name.removePrefix("packs/")
                                val f = File(tmpRoot, rel)
                                f.parentFile?.mkdirs(); f.writeBytes(data)
                            }
                        }
                        e = z.nextEntry
                    }
                }
            }
            var n = 0
            for (d in tmpRoot.listFiles()?.filter { it.isDirectory } ?: emptyList()) {
                val meta = File(d, "pack.json")
                if (!meta.isFile) continue
                val o = runCatching { JSONObject(meta.readText(Charsets.UTF_8)) }.getOrNull() ?: continue
                val id = AnimEmojiStore.normalizeId(o.optString("id", d.name))
                if (id.isBlank()) continue
                val items = o.optJSONArray("items") ?: continue
                val list = (0 until items.length()).map {
                    val i = items.getJSONObject(it)
                    AnimEmojiStore.Item(i.getInt("i"), i.getString("file"), i.optString("fmt"), i.optBoolean("anim"), i.optString("emoji", "🙂"))
                }.filter { File(d, it.file).isFile && !it.file.contains("/") }
                if (list.isEmpty()) continue
                val pack = AnimEmojiStore.Pack(id, o.optString("title", id), o.optString("source", "local"), list, o.optLong("added", System.currentTimeMillis()), o.optBoolean("enabled", true), o.optString("tag", ""), o.optString("kind", AnimEmojiStore.KIND_EMOJI))
                val staging = File(AnimEmojiStore.root(app), ".tmp_${System.nanoTime()}")
                d.copyRecursively(staging, overwrite = true)
                AnimEmojiStore.commit(app, staging, pack)
                n++
            }
            if (favorites.isNotEmpty()) AnimEmojiStore.setFavorites(app, (AnimEmojiStore.favorites(app) + favorites).distinct())
            return n
        } finally {
            tmpRoot.deleteRecursively()
        }
    }
}
