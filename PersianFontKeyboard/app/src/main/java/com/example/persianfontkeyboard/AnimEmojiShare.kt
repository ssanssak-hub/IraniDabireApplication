package com.example.persianfontkeyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.widget.Toast
import androidx.core.content.FileProvider
import com.airbnb.lottie.LottieComposition
import com.airbnb.lottie.LottieDrawable
import java.io.File
import java.util.concurrent.Executors

/**
 * ارسال ایموجی سفارشی (متحرک) به برنامه‌های دیگر.
 *
 * ایموجی سفارشی داخل متن فقط «ایموجی معمولی + نویسه‌های نامرئی» است و فقط خود برنامه آن را متحرک می‌کند؛
 * پس برای برنامهٔ دیگر باید به‌صورت فایل برود:
 *  • GIF / WebP / APNG / PNG / JPG: همان فایل اصلی (با حرکت) فرستاده می‌شود.
 *  • TGS و Lottie: فریم‌به‌فریم به **GIF متحرک شفاف** (حلقهٔ بی‌نهایت) تبدیل می‌شود (قبلاً PNG ثابت می‌شد).
 *    اگر مسنجری شفافیت GIF را سیاه نشان داد، گزینهٔ «پس‌زمینهٔ سفید» را بزنید.
 *
 * سه راه ارسال: منوی انتخاب اندروید، ارسال مستقیم به یک مسنجر نصب‌شده، و کپی در کلیپ‌بورد (چسباندن در چت).
 * ساخت فایل روی نخ پس‌زمینه انجام می‌شود تا رابط کاربری قفل نکند.
 */
object AnimEmojiShare {

    private const val MAX_FRAMES = 90
    private const val MAX_BYTES = 6L * 1024 * 1024
    private val SIZES = intArrayOf(320, 224, 160)
    private val io = Executors.newSingleThreadExecutor()

    class Prepared(val file: File, val mime: String, val animated: Boolean)

    /** مسنجرهایی که برای «ارسال مستقیم» بررسی می‌شوند (فقط نصب‌شده‌ها نشان داده می‌شوند). */
    class Target(val pkg: String, val label: String)

    private fun targets() = listOf(
        Target("org.telegram.messenger", "Telegram"),
        Target("org.telegram.messenger.web", "Telegram"),
        Target("org.thunderdog.challegram", "Telegram X"),
        Target("com.whatsapp", "WhatsApp"),
        Target("com.whatsapp.w4b", "WhatsApp Business"),
        Target("ir.nasim", AppLang.t("بله", "Bale")),
        Target("ir.eitaa.messenger", AppLang.t("ایتا", "Eitaa")),
        Target("app.rbmain.a", AppLang.t("روبیکا", "Rubika")),
        Target("com.instagram.android", "Instagram"),
        Target("org.thoughtcrime.securesms", "Signal")
    )

    fun installedTargets(c: Context): List<Target> = targets().filter { t ->
        try { c.packageManager.getPackageInfo(t.pkg, 0); true } catch (_: Exception) { false }
    }

    // ------------------------------------------------------------------ دکمه‌های عمومی

    /** منوی «ارسال» اندروید. */
    fun share(act: Activity, packId: String, index: Int, white: Boolean = false) = send(act, packId, index, null, white)

    /** ارسال؛ اگر [pkg] داده شود مستقیم به همان برنامه، وگرنه منوی انتخاب. */
    fun send(act: Activity, packId: String, index: Int, pkg: String?, white: Boolean = false) {
        work(act, packId, index, white) { p ->
            val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", p.file)
            val i = Intent(Intent.ACTION_SEND).setType(p.mime)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData = ClipData.newRawUri("emoji", uri)
            try {
                if (pkg != null) {
                    i.setPackage(pkg)
                    act.startActivity(i)
                } else {
                    act.startActivity(Intent.createChooser(i, AppLang.t("ارسال ایموجی", "Send emoji")))
                }
            } catch (_: Exception) {
                Toast.makeText(act, AppLang.t("برنامهٔ مقصد باز نشد", "Couldn't open the target app"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** فایل ایموجی را در کلیپ‌بورد می‌گذارد؛ داخل چت «چسباندن» (Paste) را بزنید. */
    fun copy(act: Activity, packId: String, index: Int, white: Boolean = false) {
        work(act, packId, index, white) { p ->
            try {
                val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", p.file)
                val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newUri(act.contentResolver, "emoji", uri))
                Toast.makeText(
                    act,
                    AppLang.t("کپی شد؛ در چت «چسباندن» را بزنید", "Copied — tap “Paste” in the chat"),
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) {
                Toast.makeText(act, AppLang.t("کپی ممکن نشد", "Couldn't copy"), Toast.LENGTH_SHORT).show()
            }
        }
    }

    /** یک پک را ZIP می‌کند و برای اشتراک‌گذاری می‌فرستد (گیرنده با «افزودن از فایل‌ها» اضافه می‌کند). */
    fun sharePackZip(act: Activity, packId: String) {
        val pack = AnimEmojiStore.pack(act, packId) ?: return
        val dir = File(act.cacheDir, "shared_emoji").apply { mkdirs() }
        val zip = File(dir, "${pack.id}.zip")
        AnimEmojiImporter.exportZip(act, pack, zip)
        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", zip)
        val send = Intent(Intent.ACTION_SEND).setType("application/zip").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        act.startActivity(Intent.createChooser(send, pack.title))
    }

    // ------------------------------------------------------------------ کار پس‌زمینه

    private fun work(act: Activity, packId: String, index: Int, white: Boolean, done: (Prepared) -> Unit) {
        Toast.makeText(act, AppLang.t("در حال آماده‌سازی ایموجی…", "Preparing the emoji…"), Toast.LENGTH_SHORT).show()
        val app = act.applicationContext
        io.execute {
            val p = try { prepare(app, packId, index, white) } catch (_: Throwable) { null }
            AnimEmojiRender.ui {
                if (act.isFinishing || act.isDestroyed) return@ui
                if (p == null) {
                    Toast.makeText(act, AppLang.t("ساخت فایل ایموجی ممکن نشد", "Couldn't build the emoji file"), Toast.LENGTH_SHORT).show()
                } else {
                    done(p)
                }
            }
        }
    }

    /** فایل قابل‌ارسال را می‌سازد (فقط روی نخ پس‌زمینه صدا بزنید). */
    fun prepare(c: Context, packId: String, index: Int, white: Boolean = false): Prepared? {
        val (pack, item) = AnimEmojiStore.find(c, packId, index) ?: return null
        val dir = File(c.cacheDir, "shared_emoji").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 24 * 3600_000L }?.forEach { it.delete() }
        val src = AnimEmojiStore.fileOf(c, pack, item)
        if (item.fmt == "tgs" || item.fmt == "lottie") return lottieToGif(c, pack, item, src, dir, white)
        val out = File(dir, "${pack.id}_$index.${item.fmt}")
        src.copyTo(out, overwrite = true)
        val mime = when (item.fmt) { "webp" -> "image/webp"; "gif" -> "image/gif"; "png" -> "image/png"; else -> "image/jpeg" }
        return Prepared(out, mime, item.animated)
    }

    // ------------------------------------------------------------------ TGS / Lottie ← GIF متحرک

    private fun lottieToGif(c: Context, pack: AnimEmojiStore.Pack, item: AnimEmojiStore.Item, src: File, dir: File, white: Boolean): Prepared? {
        val comp = AnimEmojiRender.composition(c, pack, item) ?: return null
        val totalCs = (comp.duration / 10f).toInt().coerceAtLeast(1)
        var delay = 4                                   // ۲۵ فریم در ثانیه
        while (totalCs / delay > MAX_FRAMES) delay++    // انیمیشن طولانی ← فریم‌ریت کمتر، نه فایل غول‌پیکر
        val n = (totalCs / delay).coerceAtLeast(1)
        val tag = if (white) "_w" else ""

        if (n <= 1) {                                   // انیمیشن بدون حرکت ← PNG
            val bmp = AnimEmojiRender.renderBitmap(c, pack.id, item.index, 512) ?: return null
            val png = File(dir, "${pack.id}_${item.index}$tag.png")
            val flat = if (white) Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888).also {
                val cv = Canvas(it); cv.drawColor(Color.WHITE); cv.drawBitmap(bmp, 0f, 0f, null)
            } else bmp
            png.outputStream().use { flat.compress(Bitmap.CompressFormat.PNG, 100, it) }
            return Prepared(png, "image/png", false)
        }

        val out = File(dir, "${pack.id}_${item.index}$tag.gif")
        if (out.exists() && out.length() > 0 && out.lastModified() >= src.lastModified()) return Prepared(out, "image/gif", true)

        val tmp = File(dir, out.name + ".tmp")
        for ((k, size) in SIZES.withIndex()) {
            try {
                writeGif(comp, size, n, delay, white, tmp)
            } catch (_: OutOfMemoryError) {
                tmp.delete()
                continue
            }
            if (tmp.length() <= MAX_BYTES || k == SIZES.lastIndex) {      // بزرگ بود ← با اندازهٔ کوچک‌تر دوباره
                out.delete()
                if (tmp.renameTo(out)) return Prepared(out, "image/gif", true)
                return null
            }
            tmp.delete()
        }
        return null
    }

    private fun writeGif(comp: LottieComposition, size: Int, n: Int, delayCs: Int, white: Boolean, dest: File) {
        val d = LottieDrawable()
        d.setComposition(comp)
        d.setBounds(0, 0, size, size)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val px = IntArray(size * size)
        fun grab(i: Int) {
            d.setProgress(i.toFloat() / n)
            bmp.eraseColor(if (white) Color.WHITE else Color.TRANSPARENT)
            d.draw(cv)
            bmp.getPixels(px, 0, size, 0, 0, size, size)
        }
        try {
            // گذر اول: پالت رنگ از روی حدود ۱۲ فریم نمونه (کیفیت بهتر از پالت ثابت)
            val hist = AnimEmojiGif.newHistogram()
            val step = maxOf(1, n / 12)
            var i = 0
            while (i < n) { grab(i); AnimEmojiGif.accumulate(hist, px); i += step }
            // گذر دوم: نوشتن فریم‌ها یکی‌یکی (همهٔ فریم‌ها هم‌زمان در حافظه نمی‌مانند)
            dest.outputStream().buffered().use { os ->
                val g = AnimEmojiGif(os, size, size, delayCs, hist)
                for (f in 0 until n) { grab(f); g.addFrame(px) }
                g.finish()
            }
        } finally {
            bmp.recycle()
        }
    }
}
