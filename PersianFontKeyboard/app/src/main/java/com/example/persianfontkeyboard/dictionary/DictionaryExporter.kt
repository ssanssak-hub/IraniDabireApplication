package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.google.gson.GsonBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.example.persianfontkeyboard.AppLang

/** آمار صدای یک دیکشنری؛ برای نمایش در دیالوگ و تصمیم‌گیری دربارهٔ نیاز به پرسش. */
data class AudioStats(val wordsWithAudio: Int, val totalBytes: Long, val tooLargeToEmbed: Int)

/** نتیجهٔ یک خروجی. files فقط در exportToCache پر می‌شود (فایل اصلی + صدا‌های مجزا). */
data class ExportResult(
    val wordCount: Int,
    val format: ExportFormat,
    val audioMode: AudioMode,
    val audioEmbedded: Int = 0,
    val audioSeparate: Int = 0,
    val audioSkipped: Int = 0,
    val files: List<File> = emptyList()
) {
    /** پیام آمادهٔ نمایش به کاربر. */
    fun summary(): String = buildString {
        append(AppLang.t("$wordCount واژه در فایل ${format.ext.uppercase()} ذخیره شد", "$wordCount words were saved in the ${format.ext.uppercase()} file"))
        when (audioMode) {
            AudioMode.EMBEDDED -> {
                append(AppLang.t(" · تلفظ $audioEmbedded واژه داخل فایل آمد", " · the pronunciation of $audioEmbedded words was included in the file"))
                if (audioSkipped > 0) append(AppLang.t(" ($audioSkipped صدای بزرگ‌تر از ۱ مگابایت جاسازی نشد)", " ($audioSkipped audio files larger than 1 MB weren't embedded)"))
            }
            AudioMode.SEPARATE -> append(AppLang.t(" · $audioSeparate فایل صوتی مجزا ساخته شد", " · $audioSeparate separate audio files were created"))
            AudioMode.NONE -> Unit
        }
    }
}

/**
 * ساخت فایل خروجی دیکشنری (JSON / SQLite) بر اساس انتخاب کاربر برای صدا:
 *  - EMBEDDED : صدا داخل فایل (JSON: Base64 در audioData ، SQLite: ستون BLOB).
 *  - SEPARATE : فایل بدون صدا + فایل‌های صوتی با نام ASCII ثابت (<prefix>_0001.m4a …)؛
 *               هر واژه در فیلد audioFile به نام فایل صوتی‌اش اشاره می‌کند.
 *  - NONE     : بدون هیچ صدایی (audioUrl هم حذف می‌شود).
 *
 * همهٔ توابع suspend هستند، روی Dispatchers.IO اجرا می‌شوند و لغو (cancel) را رعایت می‌کنند.
 * JSON به‌صورت استریم (واژه‌به‌واژه) نوشته می‌شود تا با صدای زیاد حافظه پر نشود.
 */
object DictionaryExporter {

    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    // ------------------------------------------------------------------ مدل‌های داخلی

    private class SeparateAudio(val source: File, val ext: String, val name: String)

    private class Plan(
        val d: DictionaryEntity,
        val words: List<WordEntity>,
        val format: ExportFormat,
        val mode: AudioMode,
        /** اندیس واژه ← فایل صوتی مجزا (فقط در حالت SEPARATE). */
        val separate: Map<Int, SeparateAudio>,
        /** نام پوشهٔ صوت‌ها کنار فایل اصلی؛ null یعنی فایل‌ها هم‌سطح‌اند (اشتراک‌گذاری). */
        val audioFolder: String?,
        /** شناسهٔ غیرقابل‌تغییر فایل؛ در meta هر خروجی نوشته می‌شود (پارت ۳). */
        val fileId: String
    )

    private class Counters {
        var embedded = 0
        var separate = 0
        var skipped = 0
    }

    // ------------------------------------------------------------------ آمار

    suspend fun audioStats(ctx: Context, words: List<WordEntity>): AudioStats = withContext(Dispatchers.IO) {
        var n = 0
        var bytes = 0L
        var tooBig = 0
        for (w in words) {
            val f = AudioStore.file(ctx, w.audioPath) ?: continue
            n++
            bytes += f.length()
            if (f.length() > AudioStore.EMBED_FILE_BYTES) tooBig++
        }
        AudioStats(n, bytes, tooBig)
    }

    // ------------------------------------------------------------------ ۱) ذخیره در یک فایل (CreateDocument)

    /**
     * برای EMBEDDED و NONE: فایل اصلی را در Uri انتخابی کاربر می‌نویسد.
     * حالت SEPARATE اینجا مجاز نیست (برای آن از exportToTree استفاده کنید).
     */
    suspend fun exportToUri(
        ctx: Context, repo: DictionaryRepository, d: DictionaryEntity,
        format: ExportFormat, requestedMode: AudioMode, uri: Uri
    ): ExportResult = withContext(Dispatchers.IO) {
        requireWritable(format)
        val mode = AudioSupport.resolve(format, requestedMode)
        require(mode != AudioMode.SEPARATE) { AppLang.t("برای فایل‌های صوتی مجزا باید پوشه انتخاب شود.", "A folder must be chosen for separate audio files.") }
        val plan = buildPlan(ctx, d, repo.wordsOf(d.id), format, mode, audioFolder = null)
        val counters = Counters()
        try {
            ctx.contentResolver.openOutputStream(uri, "wt")?.use { out -> writeMain(ctx, plan, out, counters) }
                ?: throw IllegalStateException(AppLang.t("فایل نوشته نشد.", "The file couldn't be written."))
        } catch (t: Throwable) {
            runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, uri) }
            throw t
        }
        resultOf(plan, counters)
    }

    // ------------------------------------------------------------------ ۲) ذخیره در پوشه (حالت SEPARATE)

    /**
     * در پوشهٔ انتخابی کاربر (OpenDocumentTree) می‌سازد:
     *   <base>.json|sqlite        ← فایل بدون صدا (با audioFile و audioFolder)
     *   <base>_audio/<prefix>_0001.m4a …
     * در صورت خطا یا لغو، هرچه ساخته شده پاک می‌شود.
     */
    suspend fun exportToTree(
        ctx: Context, repo: DictionaryRepository, d: DictionaryEntity,
        format: ExportFormat, tree: Uri
    ): ExportResult = withContext(Dispatchers.IO) {
        requireWritable(format)
        require(format.supportsAudio) { AppLang.t("این قالب از صدا پشتیبانی نمی‌کند.", "This format doesn't support audio.") }

        val res = ctx.contentResolver
        val stamp = SimpleDateFormat("HHmmss", Locale.US).format(Date())
        val base = repo.suggestedFileName(d, format.ext).substringBeforeLast('.') + "_" + stamp
        val folder = base + "_audio"

        val plan = buildPlan(ctx, d, repo.wordsOf(d.id), format, AudioMode.SEPARATE, audioFolder = folder)
        val counters = Counters()
        val created = ArrayList<Uri>()

        try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

            // اول صدا‌ها، آخر فایل اصلی؛ تا اگر وسط کار خطا شد فایل ناقصِ بدون صدا باقی نماند.
            if (plan.separate.isNotEmpty()) {
                val dir = DocumentsContract.createDocument(res, parent, DocumentsContract.Document.MIME_TYPE_DIR, folder)
                    ?: throw IllegalStateException(AppLang.t("ساخت پوشهٔ صوت‌ها ممکن نشد.", "Creating the audio folder wasn't possible."))
                created.add(dir)
                for (a in plan.separate.values) {
                    currentCoroutineContext().ensureActive()
                    val doc = DocumentsContract.createDocument(res, dir, mimeOf(a.ext), a.name)
                        ?: throw IllegalStateException(AppLang.t("ساخت فایل صوتی ممکن نشد.", "Creating the audio file wasn't possible."))
                    res.openOutputStream(doc)?.use { out -> a.source.inputStream().use { it.copyTo(out) } }
                        ?: throw IllegalStateException(AppLang.t("فایل صوتی نوشته نشد.", "The audio file couldn't be written."))
                    counters.separate++
                }
            }

            val main = DocumentsContract.createDocument(res, parent, format.mime, "$base.${format.ext}")
                ?: throw IllegalStateException(AppLang.t("ساخت فایل دیکشنری ممکن نشد.", "Creating the dictionary file wasn't possible."))
            created.add(main)
            res.openOutputStream(main, "wt")?.use { out -> writeMain(ctx, plan, out, counters) }
                ?: throw IllegalStateException(AppLang.t("فایل نوشته نشد.", "The file couldn't be written."))
        } catch (t: Throwable) {
            created.asReversed().forEach { runCatching { DocumentsContract.deleteDocument(res, it) } }
            throw t
        }
        resultOf(plan, counters)
    }

    // ------------------------------------------------------------------ ۳) ساخت در کش (برای Share Intent)

    /**
     * فایل‌ها را در outDir می‌سازد و فهرستشان را در ExportResult.files برمی‌گرداند (اول فایل اصلی).
     * در حالت SEPARATE فایل‌های صوتی هم‌سطح فایل اصلی‌اند (audioFolder = null).
     */
    suspend fun exportToCache(
        ctx: Context, repo: DictionaryRepository, d: DictionaryEntity,
        format: ExportFormat, requestedMode: AudioMode, outDir: File,
        audioNamePrefix: String? = null
    ): ExportResult = withContext(Dispatchers.IO) {
        requireWritable(format)
        outDir.mkdirs()
        val mode = AudioSupport.resolve(format, requestedMode)
        val plan = buildPlan(ctx, d, repo.wordsOf(d.id), format, mode, audioFolder = null, audioNamePrefix = audioNamePrefix)
        val counters = Counters()

        // صدا‌های مانده از اشتراک‌گذاری قبلیِ همین دیکشنری را پاک کن.
        val prefix = audioPrefix(d) + "_"
        outDir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }

        val files = ArrayList<File>()
        val main = File(outDir, repo.suggestedFileName(d, format.ext))
        main.outputStream().use { writeMain(ctx, plan, it, counters) }
        files.add(main)

        for (a in plan.separate.values) {
            currentCoroutineContext().ensureActive()
            val dst = File(outDir, a.name)
            a.source.copyTo(dst, overwrite = true)
            files.add(dst)
            counters.separate++
        }
        resultOf(plan, counters).copy(files = files)
    }

    // ------------------------------------------------------------------ پیاده‌سازی

    private fun requireWritable(format: ExportFormat) {
        require(format == ExportFormat.JSON || format == ExportFormat.SQLITE) {
            AppLang.t("قالب ${format.ext} از این مسیر ساخته نمی‌شود.", "The ${format.ext} format can't be made this way.")
        }
    }

    private fun resultOf(plan: Plan, c: Counters) = ExportResult(
        wordCount = plan.words.size, format = plan.format, audioMode = plan.mode,
        audioEmbedded = c.embedded, audioSeparate = c.separate, audioSkipped = c.skipped
    )

    /** پیشوند ASCII نام فایل‌های صوتی مجزا (از شناسهٔ دیکشنری). */
    fun audioPrefix(d: DictionaryEntity): String =
        d.id.replace(Regex("[^A-Za-z0-9]"), "").take(8).ifEmpty { "dict" }

    private fun cleanExt(f: File): String =
        f.extension.lowercase().filter { it.isLetterOrDigit() && it.code < 128 }.take(5).ifEmpty { "m4a" }

    private fun mimeOf(ext: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"

    private fun buildPlan(
        ctx: Context, d: DictionaryEntity, words: List<WordEntity>,
        format: ExportFormat, requested: AudioMode, audioFolder: String?,
        audioNamePrefix: String? = null
    ): Plan {
        val mode = AudioSupport.resolve(format, requested)
        // زبان و خطِ درست دیکشنری از روی واژه‌هایش (برای «چندزبانه/نامشخص» با واژه‌های یک‌زبانه)
        val eff = DictionaryIdentity.effective(d, words)
        val filled = DictionaryIdentity.fillBlanks(words, eff)
        val separate = LinkedHashMap<Int, SeparateAudio>()
        if (mode == AudioMode.SEPARATE) {
            val prefix = audioNamePrefix ?: audioPrefix(d)
            words.forEachIndexed { i, w ->
                val f = AudioStore.file(ctx, w.audioPath) ?: return@forEachIndexed
                val ext = cleanExt(f)
                separate[i] = SeparateAudio(f, ext, "${prefix}_${"%04d".format(i + 1)}.$ext")
            }
        }
        return Plan(
            eff, filled, format, mode, separate, if (separate.isEmpty()) null else audioFolder,
            FileIds.getOrCreate(ctx, d.id)
        )
    }

    private suspend fun writeMain(ctx: Context, plan: Plan, out: OutputStream, c: Counters) {
        when (plan.format) {
            ExportFormat.JSON -> writeJson(ctx, plan, out, c)
            ExportFormat.SQLITE -> {
                val tmp = File(ctx.cacheDir, "export_${System.currentTimeMillis()}.sqlite")
                try {
                    writeSqlite(ctx, plan, tmp, c)
                    tmp.inputStream().use { it.copyTo(out) }
                } finally {
                    tmp.delete()
                }
            }
            else -> throw IllegalArgumentException(AppLang.t("قالب پشتیبانی‌نشده", "Unsupported format"))
        }
    }

    // ---- JSON (استریم؛ ساختار همان {dictionary, words} قبلی است)

    private suspend fun writeJson(ctx: Context, plan: Plan, out: OutputStream, c: Counters) {
        val limit = if (plan.mode == AudioMode.EMBEDDED) AudioStore.EMBED_FILE_BYTES else 0
        val writer = gson.newJsonWriter(out.bufferedWriter(Charsets.UTF_8))
        writer.beginObject()
        writer.name("dictionary")
        gson.toJson(metaOf(plan), DictMeta::class.java, writer)
        writer.name("words")
        writer.beginArray()
        for ((i, w) in plan.words.withIndex()) {
            currentCoroutineContext().ensureActive()
            gson.toJson(wordJsonOf(ctx, plan, i, w, limit, c), WordJson::class.java, writer)
        }
        writer.endArray()
        writer.endObject()
        writer.flush() // بستن خودِ استریم با فراخواننده است
    }

    private fun wordJsonOf(ctx: Context, plan: Plan, i: Int, w: WordEntity, limit: Int, c: Counters): WordJson {
        val j = DictionaryJson.fromWord(w, ctx, limit) // limit = 0 یعنی بدون داده صوتی
        return when (plan.mode) {
            AudioMode.EMBEDDED -> {
                if (j.audioData != null) c.embedded++
                else if (AudioStore.exists(ctx, w.audioPath)) c.skipped++ // بزرگ‌تر از سقف جاسازی
                j
            }
            AudioMode.SEPARATE -> plan.separate[i]
                ?.let { j.copy(audioFile = it.name, audioExt = it.ext) } ?: j
            AudioMode.NONE -> j.copy(audioUrl = null)
        }
    }

    private fun metaOf(plan: Plan): DictMeta {
        val d = plan.d
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        return DictMeta(
            name = d.name, description = d.description,
            language = DictionaryIdentity.label(d.language),
            script = d.script, direction = d.direction, version = d.version,
            createdAt = df.format(Date(d.createdAt)), author = d.authorName, wordCount = plan.words.size,
            defaultFont = d.defaultFont,
            customFields = CustomFieldsJson.parseFields(d.customFields).map { CustomFieldJson(it.name, it.type) },
            audioFolder = plan.audioFolder,
            fileId = plan.fileId
        )
    }

    // ---- SQLite

    private suspend fun writeSqlite(ctx: Context, plan: Plan, target: File, c: Counters) {
        val cc = currentCoroutineContext()
        DictionarySqlite.write(
            target, plan.d, plan.words,
            includeAudioUrl = plan.mode != AudioMode.NONE,
            audioFolder = plan.audioFolder,
            fileId = plan.fileId
        ) { i, w ->
            cc.ensureActive()
            when (plan.mode) {
                AudioMode.EMBEDDED -> {
                    val f = AudioStore.file(ctx, w.audioPath)
                    when {
                        f == null -> null
                        f.length() > AudioStore.EMBED_FILE_BYTES -> { c.skipped++; null }
                        else -> runCatching { SqliteAudio(cleanExt(f), f.readBytes(), null) }
                            .getOrNull()?.also { c.embedded++ }
                    }
                }
                AudioMode.SEPARATE -> plan.separate[i]?.let { SqliteAudio(it.ext, null, it.name) }
                AudioMode.NONE -> null
            }
        }
    }
}
