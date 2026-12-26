package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.tvradio.TvRadioModule

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.AutoSubtitleActivity
import com.example.persianfontkeyboard.LiveMoviePlayerActivity
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.RecordFollowUp
import com.example.persianfontkeyboard.SubtitleBurnActivity
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.showStyled
import java.io.File

/**
 * پل بین فیلم‌های «تالار عمومی آفلاین» و «استودیو فیلم، زیرنویس و دوبله»:
 *  • پخش با پخش‌کنندهٔ پیشرفتهٔ «پخش زنده فیلم» (ترجمه و دوبلهٔ زنده، زیرنویس، سرعت، تصویر در تصویر، پخش روی تلویزیون)
 *  • زیرنویس و دوبله (همان پنجرهٔ «کارهای بعد از ضبط»: زیرنویس خودکار، ترجمه، دوبله، یک‌کلیکی)
 *  • باز کردن در استودیوی فیلم و زیرنویس خودکار
 *  • رفتن به «پخش زنده شبکه‌های تلویزیونی و رادیویی»
 * و پخش‌کنندهٔ فیلم‌های شکل‌دار (دایره، ستاره، قلب، …).
 */
object OfflineTalarVideoHub {

    // ------------------------------------------------------------------ فایل قابل‌پخش

    /**
     * فایل‌های ذخیرهٔ تالار پسوند ندارند؛ برای پخش‌کننده و ساخت زیرنویس یک پیوند نمادین با پسوند درست می‌سازیم
     * (کپی نمی‌شود). اگر پیوند نمادین ممکن نبود، فایل خودش برگردانده می‌شود.
     */
    fun playable(ctx: Context, file: File, att: OfflineAttach?): File {
        return try {
            var ext = att?.name.orEmpty().substringAfterLast('.', "").lowercase()
            if (ext.length !in 2..4) ext = "mp4"
            val dir = File(ctx.cacheDir, "talar_play").apply { mkdirs() }
            val key = att?.fid?.takeIf { it.isNotEmpty() } ?: file.name
            val link = File(dir, "$key.$ext")
            if (link.exists() && link.length() == file.length()) return link
            link.delete()
            try {
                android.system.Os.symlink(file.absolutePath, link.absolutePath)
            } catch (_: Throwable) {
                if (file.length() <= OfflineTalarProtocol.MAX_FILE_BYTES) file.copyTo(link, overwrite = true)
            }
            if (link.exists() && link.length() > 0L) link else file
        } catch (_: Throwable) {
            file
        }
    }

    private fun titleOf(file: File, att: OfflineAttach?): String =
        att?.name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension

    // ------------------------------------------------------------------ پخش و استودیو

    /** پخش با «پخش زنده فیلم»؛ اگر ممکن نشد، برنامهٔ دیگری که فیلم را باز کند. */
    fun openPlayer(act: Activity, file: File, att: OfflineAttach) {
        try {
            val f = playable(act, file, att)
            act.startActivity(
                Intent(act, LiveMoviePlayerActivity::class.java)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_FILE)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_FILE, f.absolutePath)
                    .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, titleOf(file, att))
            )
        } catch (_: Throwable) {
            if (!OfflineTalarMedia.open(act, file, att)) {
                Toast.makeText(act, AppLang.t("برنامه‌ای برای پخش فیلم پیدا نشد.", "No app found to play the video."), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openStudio(act: Activity, file: File, att: OfflineAttach?) {
        try {
            val f = playable(act, file, att)
            act.startActivity(Intent(act, SubtitleBurnActivity::class.java).putExtra(SubtitleBurnActivity.EXTRA_VIDEO_PATH, f.absolutePath))
            Toast.makeText(
                act,
                AppLang.t(
                    "خروجی استودیو در «فیلم‌های ساخته‌شده» می‌ماند؛ برای فرستادن: 📎 › فایل › فیلم‌های استودیو.",
                    "Studio output is kept in “Made videos”. To send it: 📎 › File › Studio videos."
                ),
                Toast.LENGTH_LONG
            ).show()
        } catch (t: Throwable) {
            Toast.makeText(act, t.message ?: "—", Toast.LENGTH_LONG).show()
        }
    }

    private fun openAutoSubtitle(act: Activity, file: File, att: OfflineAttach?) {
        try {
            val f = playable(act, file, att)
            act.startActivity(Intent(act, AutoSubtitleActivity::class.java).putExtra(AutoSubtitleActivity.EXTRA_VIDEO, f.absolutePath))
        } catch (t: Throwable) {
            Toast.makeText(act, t.message ?: "—", Toast.LENGTH_LONG).show()
        }
    }

    /** منوی «استودیو فیلم» برای یک فیلم؛ [att] برای فیلم‌های دریافتی/ارسالی تالار است و برای فایل‌های دیگر null. */
    fun showHub(act: Activity, file: File, att: OfflineAttach?) {
        if (act.isFinishing) return
        val items = ArrayList<Pair<String, () -> Unit>>()
        if (att != null && OfflineTalarShapes.shapeOf(att.flags) == 0) {
            items.add(AppLang.t("▶ پخش پیشرفته (پخش زنده فیلم: ترجمه و دوبلهٔ زنده، زیرنویس، سرعت، تصویر در تصویر)", "▶ Advanced player (Live Movie: live translation and dubbing, subtitles, speed, picture-in-picture)") to
                { openPlayer(act, file, att) })
        }
        items.add(AppLang.t("💬🎙 زیرنویس و دوبله برای این فیلم…", "💬🎙 Subtitles and dubbing for this video…") to
            { RecordFollowUp.showDialog(act, playable(act, file, att), AppLang.t("زیرنویس / دوبله برای این فیلم", "Subtitles / dubbing for this video")) })
        items.add(AppLang.t("🎬 باز کردن در استودیو فیلم (زیرنویس، افکت، موسیقی)", "🎬 Open in the video studio (subtitles, effects, music)") to { openStudio(act, file, att) })
        items.add(AppLang.t("📝 زیرنویس خودکار از صدای فیلم", "📝 Auto subtitles from the video's audio") to { openAutoSubtitle(act, file, att) })
        val tvLock = if (TvRadioModule.isReady()) "" else "🔒 "
        items.add(tvLock + AppLang.t("📺 شبکه‌های تلویزیونی و رادیویی (پخش آنلاین)", "📺 TV and radio channels (live)") to {
            TvRadioModule.open(act)
        })
        if (att != null) {
            items.add(AppLang.t("↗ پخش با برنامهٔ دیگر", "↗ Play with another app") to {
                if (!OfflineTalarMedia.open(act, file, att)) {
                    Toast.makeText(act, AppLang.t("برنامه‌ای برای پخش فیلم پیدا نشد.", "No app found to play the video."), Toast.LENGTH_LONG).show()
                }
            })
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("🎬 استودیو فیلم، زیرنویس و دوبله", "🎬 Video, Subtitle and Dubbing Studio"))
            .setItems(items.map { it.first }.toTypedArray()) { _, i -> items[i].second() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** فیلمی که هنوز نفرستاده‌اید (از گالری/فایل): به پوشهٔ موقت کپی می‌شود و منوی استودیو باز می‌شود. */
    fun showHubForUri(act: Activity, uri: Uri) {
        Toast.makeText(act, AppLang.t("در حال آماده‌سازی فیلم برای استودیو…", "Preparing the video for the studio…"), Toast.LENGTH_SHORT).show()
        OfflineTalarMedia.io.execute {
            val f = try { copyToCache(act, uri) } catch (_: Throwable) { null }
            act.runOnUiThread {
                if (f == null) Toast.makeText(act, AppLang.t("فیلم خوانده نشد.", "Couldn't read the video."), Toast.LENGTH_LONG).show()
                else showHub(act, f, null)
            }
        }
    }

    private fun copyToCache(ctx: Context, uri: Uri): File? {
        var name = "video.mp4"
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
            }
        } catch (_: Throwable) {
        }
        if (uri.scheme == "file") return uri.path?.let { File(it) }?.takeIf { it.isFile }
        val dir = File(ctx.cacheDir, "talar_studio").apply { mkdirs() }
        val dst = File(dir, System.currentTimeMillis().toString() + "_" + name.replace(Regex("[^A-Za-z0-9._-]"), "_"))
        ctx.contentResolver.openInputStream(uri)?.use { input -> dst.outputStream().use { input.copyTo(it) } } ?: return null
        return dst.takeIf { it.length() > 0L }
    }

    // ------------------------------------------------------------------ پخش‌کنندهٔ فیلم شکل‌دار

    /** ماتریسی که فیلم را در یک کادر (برش مرکزی) پر می‌کند. */
    fun fillCrop(tv: TextureView, w: Int, h: Int, vw: Int, vh: Int) {
        if (w <= 0 || h <= 0 || vw <= 0 || vh <= 0) return
        val content = vw.toFloat() / vh
        val view = w.toFloat() / h
        val m = Matrix()
        if (content > view) m.setScale(content / view, 1f, w / 2f, h / 2f)
        else m.setScale(1f, view / content, w / 2f, h / 2f)
        tv.setTransform(m)
    }

    fun playShaped(act: Activity, file: File, att: OfflineAttach) {
        val shape = OfflineTalarShapes.shapeOf(att.flags)
        val dm = act.resources.displayMetrics
        val side = (minOf(dm.widthPixels, dm.heightPixels) * 0.92f).toInt()
        val d = Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = FrameLayout(act).apply { setBackgroundColor(Color.BLACK) }
        val stage = FrameLayout(act)
        val tv = TextureView(act)
        stage.addView(tv, FrameLayout.LayoutParams(-1, -1))
        val mask = OfflineTalarShapes.MaskView(act).apply {
            this.shape = shape
            maskColor = Color.BLACK
            outlineColor = ThemeManager.themeColor(act, R.attr.appAccent)
        }
        stage.addView(mask, FrameLayout.LayoutParams(-1, -1))
        root.addView(stage, FrameLayout.LayoutParams(side, side, Gravity.CENTER))

        var mp: MediaPlayer? = null
        var surface: Surface? = null
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                try {
                    val s = Surface(st)
                    surface = s
                    mp = MediaPlayer().apply {
                        setDataSource(file.absolutePath)
                        setSurface(s)
                        isLooping = true
                        setOnVideoSizeChangedListener { _, vw, vh -> fillCrop(tv, side, side, vw, vh) }
                        setOnPreparedListener { it.start() }
                        prepareAsync()
                    }
                } catch (_: Throwable) {
                    Toast.makeText(act, AppLang.t("فیلم پخش نشد.", "Couldn't play the video."), Toast.LENGTH_LONG).show()
                }
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                try { mp?.release() } catch (_: Throwable) { }
                mp = null
                try { surface?.release() } catch (_: Throwable) { }
                surface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        stage.setOnClickListener {
            try { mp?.let { if (it.isPlaying) it.pause() else it.start() } } catch (_: Throwable) { }
        }

        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            setPadding(16, 16, 16, 16)
        }
        fun btn(s: String, onClick: () -> Unit): TextView = TextView(act).apply {
            text = s
            textSize = 14f
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(28, 16, 28, 16)
            setOnClickListener { onClick() }
        }
        bar.addView(btn("✕ " + AppLang.t("بستن", "Close")) { d.dismiss() })
        bar.addView(btn("🎬 " + AppLang.t("استودیو", "Studio")) { showHub(act, file, att) })
        bar.addView(btn("💾 " + AppLang.t("ذخیره", "Save")) {
            val where = OfflineTalarMedia.saveToDevice(act, file, att)
            Toast.makeText(act, if (where != null) AppLang.t("ذخیره شد: ", "Saved: ") + where else AppLang.t("ذخیره ناموفق بود.", "Saving failed."), Toast.LENGTH_LONG).show()
        })
        bar.addView(btn("↗ " + AppLang.t("اشتراک", "Share")) { OfflineTalarMedia.share(act, file, att) })
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))

        d.setContentView(root)
        d.setOnDismissListener {
            try { mp?.release() } catch (_: Throwable) { }
            mp = null
        }
        d.show()
    }
}
