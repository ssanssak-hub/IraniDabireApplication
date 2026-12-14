package com.example.persianfontkeyboard.translate

import android.content.Context
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechModels
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * مدل‌های «جداسازی گفتار از محیط» برای دوبلهٔ پیشرفته (فایل ONNX، با همان موتور sherpa-onnx که در برنامه هست).
 * مثل مدل‌های دیگر موتور گفتار: کاربر می‌تواند دانلود کند، فایل را از گوشی وارد کند یا نشانی دلخواه بدهد.
 * مدل‌ها داخل APK نیستند و حذف‌شدنی‌اند.
 */
object DubSepModels {

    class Entry(
        val id: String,
        val titleFa: String,
        val titleEn: String,
        val noteFa: String,
        val noteEn: String,
        val url: String,
        val sizeBytes: Long,
        /** gtcrn یا dpdfnet؛ برای ساخت پیکربندی درست در sherpa-onnx. */
        val kind: String
    ) {
        val title: String get() = AppLang.t(titleFa, titleEn)
        val note: String get() = AppLang.t(noteFa, noteEn)
    }

    /** یک مدل نصب‌شده (از فهرست یا واردشده از گوشی). */
    class Installed(val id: String, val title: String, val file: File, val kind: String)

    private const val BASE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/speech-enhancement-models/"

    val catalog: List<Entry> = listOf(
        Entry(
            "gtcrn_simple", "سبک و سریع (GTCRN)", "Light and fast (GTCRN)",
            "حدود نیم مگابایت؛ روی گوشی‌های ضعیف هم سریع است ولی دقتش کمتر است.",
            "About half a megabyte; fast even on weak phones, but less accurate.",
            BASE + "gtcrn_simple.onnx", 535_638L, "gtcrn"
        ),
        Entry(
            "dpdfnet2", "متعادل (DPDFNet 2)", "Balanced (DPDFNet 2)",
            "حدود ۱۰ مگابایت؛ تعادل خوب میان سرعت و دقت.",
            "About 10 MB; a good balance of speed and accuracy.",
            BASE + "dpdfnet2.onnx", 10_249_356L, "dpdfnet"
        ),
        Entry(
            "dpdfnet8", "دقیق (DPDFNet 8)", "Accurate (DPDFNet 8)",
            "حدود ۱۵ مگابایت؛ گفتار را تمیزتر جدا می‌کند ولی پردازش کندتر است.",
            "About 15 MB; separates speech more cleanly but processes more slowly.",
            BASE + "dpdfnet8.onnx", 14_623_619L, "dpdfnet"
        )
    )

    private fun root(ctx: Context): File = File(SpeechModels.root(ctx), "dub_sep").apply { mkdirs() }

    private fun safe(s: String) = s.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private fun fileOf(ctx: Context, id: String) = File(root(ctx), safe(id) + ".onnx")

    fun kindFromName(name: String): String = if (name.lowercase().contains("gtcrn")) "gtcrn" else "dpdfnet"

    fun isInstalled(ctx: Context, e: Entry): Boolean = fileOf(ctx, e.id).let { it.isFile && it.length() > 100_000L }

    fun installed(ctx: Context): List<Installed> {
        val out = ArrayList<Installed>()
        val files = root(ctx).listFiles() ?: return out
        for (f in files.sortedBy { it.name }) {
            if (!f.isFile || !f.name.endsWith(".onnx") || f.length() < 100_000L) continue
            val id = f.name.removeSuffix(".onnx")
            val e = catalog.firstOrNull { safe(it.id) == id }
            out.add(Installed(id, e?.title ?: AppLang.t("مدل واردشده: ", "Imported model: ") + id.removePrefix("custom_"), f, e?.kind ?: kindFromName(id)))
        }
        return out
    }

    /** مدل انتخاب‌شدهٔ کاربر؛ اگر نبود نخستین مدل نصب‌شده. */
    fun selected(ctx: Context): Installed? {
        val all = installed(ctx)
        val want = LiveTranslateSettings.advModelId(ctx)
        return all.firstOrNull { it.id == want } ?: all.firstOrNull()
    }

    fun delete(ctx: Context, id: String) {
        fileOf(ctx, id).delete()
        File(root(ctx), safe(id) + ".onnx.part").delete()
        if (LiveTranslateSettings.advModelId(ctx) == id) LiveTranslateSettings.setAdvModelId(ctx, "")
    }

    /** دانلود با قابلیت ازسرگیری. خروجی null = موفق، وگرنه پیام خطا. */
    fun download(ctx: Context, e: Entry, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? =
        downloadUrl(ctx, e.id, e.url, onProgress, cancelled)

    /** دانلود از نشانی دلخواه؛ نام فایل برای تشخیص نوع مدل (gtcrn / dpdfnet) به کار می‌رود. */
    fun downloadUrl(ctx: Context, id: String, url: String, onProgress: (Long, Long) -> Unit, cancelled: () -> Boolean): String? {
        val dest = fileOf(ctx, id)
        val part = File(dest.parentFile, dest.name + ".part")
        return try {
            val free = dest.parentFile?.usableSpace ?: Long.MAX_VALUE
            if (free in 1 until 80L * 1_048_576L) {
                return AppLang.t("فضای خالی کافی نیست.", "Not enough free space.")
            }
            SpeechModels.downloadFrom(url, part, onProgress, cancelled)
            if (part.length() < 100_000L) throw IOException("file too small")
            dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
            null
        } catch (ex: Exception) {
            if (cancelled()) AppLang.t("لغو شد", "Canceled")
            else AppLang.t("دانلود ناموفق بود: ${ex.message}", "Download failed: ${ex.message}")
        }
    }

    /** وارد کردن فایل ONNX از گوشی. خروجی null = موفق. */
    fun importStream(ctx: Context, displayName: String, input: InputStream): String? {
        val base = safe(displayName.substringBeforeLast('.').ifBlank { "model" })
        val dest = fileOf(ctx, "custom_$base")
        return try {
            val tmp = File(dest.parentFile, dest.name + ".part")
            tmp.outputStream().use { input.copyTo(it) }
            if (tmp.length() < 100_000L) {
                tmp.delete()
                return AppLang.t("این فایل مدل ONNX معتبر نیست (خیلی کوچک است).", "This isn't a valid ONNX model (too small).")
            }
            dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
            null
        } catch (ex: Exception) {
            AppLang.t("وارد کردن ناموفق بود: ${ex.message}", "Import failed: ${ex.message}")
        }
    }

    fun sizeLabel(b: Long): String =
        if (b >= 1_048_576L) String.format("%.1f MB", b / 1_048_576.0) else String.format("%d KB", (b / 1024L).coerceAtLeast(1L))
}
