package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.LruCache
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.mediatext.MediaTranscriber
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.Executors

/**
 * ابزارهای رسانهٔ «تالار عمومی آفلاین»: آماده‌کردن فایل برای ارسال (فشرده‌سازی عکس، پیش‌نمایش، مدت)،
 * ضبط وویس، ساخت وویس از متن، تبدیل صدا به متن، باز کردن/ذخیرهٔ فایل دریافتی و دریافت مکان.
 *
 * هر کاری که سنگین است (کپی فایل، فشرده‌سازی، FFmpeg، تشخیص گفتار) باید روی نخ پس‌زمینه صدا زده شود؛
 * [io] برای همین ساخته شده و نتیجه‌ها با [Handler] روی نخ اصلی برمی‌گردند.
 */
object OfflineTalarMedia {

    val io = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())

    fun runOnMain(block: () -> Unit) { main.post { block() } }

    /** فایل آماده برای ارسال: پیوست + فایل داخل ذخیرهٔ تالار (برای نوع‌های بدون فایل، file = null). */
    class Prepared(val att: OfflineAttach, val file: File?)

    class PrepareError(message: String) : Exception(message)

    // ------------------------------------------------------------------ قالب‌بندی

    fun sizeText(bytes: Long): String {
        val fa = !AppLang.isEnglish
        fun d(s: String) = if (fa) com.example.persianfontkeyboard.TehranTime.faDigits(s) else s
        return when {
            bytes < 1024 -> d("$bytes B")
            bytes < 1024 * 1024 -> d(String.format("%.0f KB", bytes / 1024.0))
            else -> d(String.format("%.1f MB", bytes / 1048576.0))
        }
    }

    fun durText(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val s = String.format("%d:%02d", total / 60, total % 60)
        return if (AppLang.isEnglish) s else com.example.persianfontkeyboard.TehranTime.faDigits(s)
    }

    // ------------------------------------------------------------------ تصویر

    private val bitmapCache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    /** تصویر کوچک‌شدهٔ فایل (با کش)؛ جهت EXIF اعمال می‌شود. روی نخ پس‌زمینه صدا بزنید. */
    fun loadBitmap(file: File, maxPx: Int): Bitmap? {
        val key = file.name + "@" + maxPx + "@" + file.lastModified()
        bitmapCache.get(key)?.let { return it }
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxPx || bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
            val bmp = rotateByExif(file, raw)
            bitmapCache.put(key, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    private fun rotateByExif(file: File, bmp: Bitmap): Bitmap {
        return try {
            val deg = when (ExifInterface(file.absolutePath).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            if (deg == 0f) bmp else {
                val m = Matrix().apply { postRotate(deg) }
                Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            }
        } catch (_: Throwable) {
            bmp
        }
    }

    private val thumbCache = LruCache<String, Bitmap>(80)

    /** پیش‌نمایش کوچک داخل خود پیام (base64)؛ null اگر نباشد یا خراب باشد. */
    fun thumbOf(att: OfflineAttach): Bitmap? {
        if (att.thumb.isEmpty()) return null
        thumbCache.get(att.fid)?.let { return it }
        return try {
            val bytes = Base64.decode(att.thumb, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.also { thumbCache.put(att.fid, it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun makeThumb(src: Bitmap): String {
        var edge = 72
        var q = 50
        while (edge >= 32) {
            val scale = edge.toFloat() / maxOf(src.width, src.height)
            val w = maxOf(1, (src.width * scale).toInt())
            val h = maxOf(1, (src.height * scale).toInt())
            val small = Bitmap.createScaledBitmap(src, w, h, true)
            val out = ByteArrayOutputStream()
            small.compress(Bitmap.CompressFormat.JPEG, q, out)
            if (small !== src) small.recycle()
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (b64.length <= OfflineTalarProtocol.MAX_THUMB_CHARS) return b64
            edge -= 12
            q = 40
        }
        return ""
    }

    // ------------------------------------------------------------------ آماده‌سازی فایل برای ارسال

    private fun queryName(ctx: Context, uri: Uri): Pair<String, Long> {
        var name = ""
        var size = -1L
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (ni >= 0 && !c.isNull(ni)) name = c.getString(ni).orEmpty()
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
        } catch (_: Exception) {
        }
        if (name.isEmpty()) name = uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        return name to size
    }

    private fun kindOf(mime: String, name: String, forced: String?): String {
        if (forced != null) return forced
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") && mime != "image/svg+xml" -> AttachKind.IMAGE
            mime.startsWith("video/") -> AttachKind.VIDEO
            mime.startsWith("audio/") -> AttachKind.AUDIO
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic") -> AttachKind.IMAGE
            ext in setOf("mp4", "mkv", "3gp", "webm", "mov") -> AttachKind.VIDEO
            ext in setOf("mp3", "m4a", "ogg", "opus", "wav", "flac", "aac") -> AttachKind.AUDIO
            else -> AttachKind.FILE
        }
    }

    /**
     * فایلی که کاربر برگزیده را در ذخیرهٔ تالار می‌برد و پیوستش را می‌سازد. روی نخ پس‌زمینه صدا بزنید.
     * @param forcedKind  مثلاً [AttachKind.FILE] تا عکس هم «به‌صورت فایل» (بدون فشرده‌سازی) برود
     * @param keepOriginal عکس با کیفیت اصلی (بدون فشرده‌سازی)
     */
    @Throws(PrepareError::class)
    fun prepare(ctx: Context, uri: Uri, forcedKind: String? = null, keepOriginal: Boolean = false): Prepared {
        val app = ctx.applicationContext
        val (rawName, declared) = queryName(app, uri)
        if (declared > OfflineTalarProtocol.MAX_FILE_BYTES) {
            throw PrepareError(
                AppLang.t(
                    "حجم فایل از ${sizeText(OfflineTalarProtocol.MAX_FILE_BYTES)} بیشتر است.",
                    "The file is larger than ${sizeText(OfflineTalarProtocol.MAX_FILE_BYTES)}."
                )
            )
        }
        val mime = (app.contentResolver.getType(uri) ?: "").lowercase().ifEmpty { "application/octet-stream" }
        val name = OfflineTalarProtocol.cleanFileName(rawName.ifEmpty { "file" })
        val fid = OfflineTalarProtocol.newFileId()
        val dst = OfflineTalarFiles.fileFor(app, fid) ?: throw PrepareError("id")
        try {
            val input = app.contentResolver.openInputStream(uri) ?: throw PrepareError(AppLang.t("فایل خوانده نشد.", "Couldn't read the file."))
            val copied = OfflineTalarFiles.copyIn(app, fid, input, OfflineTalarProtocol.MAX_FILE_BYTES)
            if (copied == null) {
                throw PrepareError(AppLang.t("کپی فایل ناموفق بود یا حجم آن بیش از حد است.", "Copying the file failed or it is too large."))
            }
        } catch (e: PrepareError) {
            dst.delete()
            throw e
        } catch (e: Exception) {
            dst.delete()
            throw PrepareError(AppLang.t("خواندن فایل ناموفق بود.", "Reading the file failed.") + " " + (e.message ?: ""))
        }
        if (!dst.isFile || dst.length() == 0L) {
            dst.delete()
            throw PrepareError(AppLang.t("فایل خالی است.", "The file is empty."))
        }
        if (dst.length() > OfflineTalarProtocol.MAX_FILE_BYTES) {
            dst.delete()
            throw PrepareError(AppLang.t("حجم فایل بیش از حد است.", "The file is too large."))
        }
        return describe(app, dst, fid, name, mime, kindOf(mime, name, forcedKind), keepOriginal)
    }

    /** پیوستی برای فایلی که از قبل در ذخیرهٔ تالار با شناسهٔ [fid] هست. */
    fun describe(app: Context, file: File, fid: String, name: String, mime: String, kind: String, keepOriginal: Boolean): Prepared {
        var f = file
        var outMime = mime
        var outName = name
        var w = 0
        var h = 0
        var dur = 0L
        var thumb = ""
        var body = ""
        when (kind) {
            AttachKind.IMAGE -> {
                try {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(f.absolutePath, bounds)
                    w = bounds.outWidth
                    h = bounds.outHeight
                    val compressible = !keepOriginal && (mime == "image/jpeg" || mime == "image/jpg" || mime == "image/heic" || mime == "image/heif" ||
                        (mime == "image/png" && f.length() > 1_500_000L))
                    if (compressible && w > 0 && h > 0) {
                        val bmp = loadBitmap(f, 1600)
                        if (bmp != null) {
                            val tmp = File(f.parentFile, f.name + ".jpg.tmp")
                            tmp.outputStream().use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, 82, out) }
                            if (tmp.length() in 1 until f.length()) {
                                f.delete()
                                tmp.renameTo(f)
                                w = bmp.width
                                h = bmp.height
                                outMime = "image/jpeg"
                                outName = outName.substringBeforeLast('.', outName) + ".jpg"
                            } else {
                                tmp.delete()
                            }
                        }
                    }
                    loadBitmap(f, 160)?.let { thumb = makeThumb(it) }
                } catch (_: Throwable) {
                }
            }
            AttachKind.VIDEO -> {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(f.absolutePath)
                    dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    r.getFrameAtTime(0L)?.let { thumb = makeThumb(it) }
                } catch (_: Throwable) {
                } finally {
                    try { r.release() } catch (_: Throwable) { }
                }
            }
            AttachKind.AUDIO, AttachKind.VOICE -> {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(f.absolutePath)
                    dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (kind == AttachKind.AUDIO) {
                        val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
                        val artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
                        body = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" — ")
                    }
                } catch (_: Throwable) {
                } finally {
                    try { r.release() } catch (_: Throwable) { }
                }
            }
        }
        val att = OfflineAttach(
            kind = kind, fid = fid, name = outName, mime = outMime, size = f.length(), dur = dur,
            w = w, h = h, thumb = thumb, body = body
        )
        val clean = OfflineTalarProtocol.cleanAttach(att)
        if (clean == null) {
            f.delete()
            throw PrepareError(AppLang.t("این فایل قابل ارسال نیست.", "This file can't be sent."))
        }
        return Prepared(clean, f)
    }

    // ------------------------------------------------------------------ ضبط وویس

    /** ضبط‌کنندهٔ وویس (AAC تک‌کاناله، حداکثر ۵ دقیقه) در یک فایل موقت. */
    class VoiceRec(private val ctx: Context) {
        private var rec: MediaRecorder? = null
        private var file: File? = null
        private var startedAt = 0L
        var onAutoStop: (() -> Unit)? = null

        val isRecording: Boolean get() = rec != null
        fun elapsedMs(): Long = if (rec == null) 0L else SystemClock.elapsedRealtime() - startedAt
        fun level(): Int = try { rec?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }

        @Suppress("DEPRECATION")
        fun start() {
            cancel()
            val f = File(ctx.cacheDir, "talar_voice_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            try {
                r.setAudioSource(MediaRecorder.AudioSource.MIC)
                r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                r.setAudioChannels(1)
                r.setAudioSamplingRate(22050)
                r.setAudioEncodingBitRate(32000)
                r.setMaxDuration(OfflineTalarProtocol.MAX_VOICE_MS.toInt())
                r.setOutputFile(f.absolutePath)
                r.setOnInfoListener { _, what, _ ->
                    if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onAutoStop?.invoke()
                }
                r.prepare()
                r.start()
            } catch (e: Exception) {
                try { r.release() } catch (_: Exception) { }
                f.delete()
                throw e
            }
            rec = r
            file = f
            startedAt = SystemClock.elapsedRealtime()
        }

        /** پایان ضبط؛ فایل را برمی‌گرداند (خیلی کوتاه یا خراب = null). */
        fun stop(): File? {
            val r = rec ?: return null
            rec = null
            val f = file
            file = null
            val tooShort = SystemClock.elapsedRealtime() - startedAt < 500
            try {
                r.stop()
            } catch (_: RuntimeException) {
                try { r.release() } catch (_: Exception) { }
                f?.delete()
                return null
            }
            try { r.release() } catch (_: Exception) { }
            if (tooShort) {
                f?.delete()
                return null
            }
            return f
        }

        fun cancel() {
            val r = rec ?: return
            rec = null
            try { r.stop() } catch (_: Exception) { }
            try { r.release() } catch (_: Exception) { }
            file?.delete()
            file = null
        }
    }

    /** وویس ضبط‌شده (فایل موقت) را برای ارسال آماده می‌کند. روی نخ پس‌زمینه. */
    fun prepareVoice(ctx: Context, recorded: File): Prepared {
        val app = ctx.applicationContext
        val fid = OfflineTalarProtocol.newFileId()
        val dst = OfflineTalarFiles.adopt(app, fid, recorded) ?: throw PrepareError(AppLang.t("ذخیرهٔ وویس ناموفق بود.", "Saving the voice message failed."))
        return describe(app, dst, fid, "voice.m4a", "audio/mp4", AttachKind.VOICE, true)
    }

    // ------------------------------------------------------------------ متن ← وویس

    /**
     * متن را با «موتور گفتار» برنامه به وویس تبدیل می‌کند (WAV ← AAC فشرده با FFmpeg).
     * [onDone] روی نخ اصلی صدا زده می‌شود: (نتیجه، پیام خطا).
     */
    fun textToVoice(ctx: Context, text: String, onDone: (Prepared?, String?) -> Unit) {
        val app = ctx.applicationContext
        val plan = SpeechQuick.planFor(app, SpeechQuick.chatSafe(text))
        if (plan == null) {
            onDone(null, AppLang.t("متنی برای تبدیل به صدا نیست.", "There's no text to convert to speech."))
            return
        }
        val helper = AudioHelper(app)
        val wav = File(app.cacheDir, "talar_tts_${System.nanoTime()}.wav")
        helper.synthesizeToFile(plan, wav, false) { ok, err ->
            try { helper.release() } catch (_: Throwable) { }
            if (!ok) {
                wav.delete()
                onDone(null, err ?: AppLang.t("ساخت صدا ناموفق بود.", "Creating the audio failed."))
                return@synthesizeToFile
            }
            io.execute {
                var result: Prepared? = null
                var error: String? = null
                try {
                    val fid = OfflineTalarProtocol.newFileId()
                    val m4a = File(app.cacheDir, "talar_tts_${System.nanoTime()}.m4a")
                    val session = FFmpegKit.execute("-y -i \"${wav.absolutePath}\" -ac 1 -ar 22050 -c:a aac -b:a 32k \"${m4a.absolutePath}\"")
                    if (ReturnCode.isSuccess(session.returnCode) && m4a.length() > 0) {
                        val dst = OfflineTalarFiles.adopt(app, fid, m4a)
                        if (dst != null) result = describe(app, dst, fid, "voice.m4a", "audio/mp4", AttachKind.VOICE, true)
                    } else {
                        m4a.delete()
                    }
                    if (result == null) error = AppLang.t("فشرده‌سازی صدا ناموفق بود.", "Compressing the audio failed.")
                } catch (t: Throwable) {
                    error = t.message ?: t.javaClass.simpleName
                } finally {
                    wav.delete()
                }
                main.post { onDone(result, error) }
            }
        }
    }

    // ------------------------------------------------------------------ صدا ← متن

    class SttCancel { @Volatile var cancelled = false }

    /**
     * فایل صوتی را با «موتور تبدیل صدا به متن» فرهنگ واژگان (همان مدل و زبان انتخاب‌شده) به متن تبدیل می‌کند.
     * روی نخ پس‌زمینه صدا بزنید؛ اگر ناموفق بود [MediaTranscriber.Failure] پرتاب می‌شود.
     */
    @Throws(Exception::class)
    fun transcribe(ctx: Context, file: File, cancel: SttCancel, onProgress: (Int, String) -> Unit): String {
        val app = ctx.applicationContext
        val code = try {
            SttLanguages.byId(SttSettings.language(app)).recog
        } catch (_: Throwable) {
            "auto"
        }
        val result = MediaTranscriber.transcribe(app, file.absolutePath, code, true, 120, onProgress) { cancel.cancelled }
        return result.lines.joinToString(" ") { it.text.trim() }.replace(Regex("\\s+"), " ").trim()
    }

    // ------------------------------------------------------------------ باز کردن و ذخیره

    private fun authority(ctx: Context) = ctx.packageName + ".fileprovider"

    /** فایل را با برنامهٔ دیگری باز می‌کند. فایل‌های نصبی/اجرایی هرگز باز نمی‌شوند. */
    fun open(ctx: Context, file: File, att: OfflineAttach): Boolean {
        if (OfflineTalarProtocol.isRiskyFile(att.name, att.mime)) return false
        return try {
            val uri = FileProvider.getUriForFile(ctx, authority(ctx), file)
            val i = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, att.mime.ifEmpty { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (ctx !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(i)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** برگهٔ اشتراک‌گذاری سیستم برای فایل (به برنامه‌های دیگر). */
    fun share(ctx: Context, file: File, att: OfflineAttach): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(ctx, authority(ctx), file)
            val i = Intent(Intent.ACTION_SEND).apply {
                type = att.mime.ifEmpty { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(i, null)
            if (ctx !is android.app.Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** نسخه‌ای از فایل در پوشهٔ «Download» گوشی (اندروید ۱۰ به بالا) یا پوشهٔ برنامه (قدیمی‌تر). */
    fun saveToDevice(ctx: Context, file: File, att: OfflineAttach): String? {
        val app = ctx.applicationContext
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                val v = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, att.name)
                    put(MediaStore.Downloads.MIME_TYPE, att.mime.ifEmpty { "application/octet-stream" })
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/TalarOffline")
                }
                val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
                app.contentResolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: return null
                "Download/TalarOffline/" + att.name
            } else {
                val dir = File(app.getExternalFilesDir(null) ?: app.filesDir, "talar_received").apply { mkdirs() }
                var out = File(dir, att.name)
                var n = 1
                while (out.exists()) out = File(dir, "${n++}_" + att.name)
                file.copyTo(out)
                out.absolutePath
            }
        } catch (_: Throwable) {
            null
        }
    }

    // ------------------------------------------------------------------ مکان

    fun hasLocationPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /**
     * مکان فعلی (یا آخرین مکان شناخته‌شده). [onResult] روی نخ اصلی: (مکان یا null).
     * اگر تا ۱۵ ثانیه چیزی نرسید، آخرین مکان شناخته‌شده (در صورت وجود) برگردانده می‌شود.
     */
    @Suppress("MissingPermission", "DEPRECATION")
    fun currentLocation(ctx: Context, onResult: (Location?) -> Unit) {
        val lm = ctx.applicationContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (lm == null || !hasLocationPermission(ctx)) {
            onResult(null)
            return
        }
        var best: Location? = null
        for (p in lm.getProviders(true)) {
            try {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (best == null || l.time > best.time) best = l
            } catch (_: Throwable) {
            }
        }
        var finished = false
        val listeners = ArrayList<LocationListener>()
        fun finish(l: Location?) {
            if (finished) return
            finished = true
            listeners.forEach { try { lm.removeUpdates(it) } catch (_: Throwable) { } }
            onResult(l ?: best)
        }
        val fresh = best != null && System.currentTimeMillis() - best.time < 2 * 60 * 1000L
        if (fresh) {
            finish(best)
            return
        }
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (!lm.isProviderEnabled(p)) continue
                val li = object : LocationListener {
                    override fun onLocationChanged(location: Location) { finish(location) }
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {}
                }
                listeners.add(li)
                lm.requestLocationUpdates(p, 0L, 0f, li, Looper.getMainLooper())
            } catch (_: Throwable) {
            }
        }
        if (listeners.isEmpty()) {
            finish(best)
            return
        }
        main.postDelayed({ finish(null) }, 15_000L)
    }
}
