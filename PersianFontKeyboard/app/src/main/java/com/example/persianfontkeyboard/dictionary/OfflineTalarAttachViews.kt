package com.example.persianfontkeyboard.dictionary

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.media.MediaPlayer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.SpeechQuick
import com.example.persianfontkeyboard.TehranTime
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.translate.TranslateEngine
import com.example.persianfontkeyboard.translate.TranslateQuick
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.TranslateSettings
import com.example.persianfontkeyboard.translate.WordHighlight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

/** پخش‌کنندهٔ مشترک وویس و موسیقی تالار (هر بار فقط یک صدا پخش می‌شود). */
object TalarAudio {
    private val h = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    var fid: String = ""
        private set
    var playing: Boolean = false
        private set

    /** هر ۲۵۰ میلی‌ثانیه که چیزی پخش می‌شود صدا زده می‌شود. */
    var onTick: (() -> Unit)? = null

    private val tick = object : Runnable {
        override fun run() {
            onTick?.invoke()
            if (playing) h.postDelayed(this, 250L)
        }
    }

    fun position(): Int = try { mp?.currentPosition ?: 0 } catch (_: Exception) { 0 }
    fun duration(): Int = try { mp?.duration ?: 0 } catch (_: Exception) { 0 }

    fun toggle(file: File, id: String, onEnd: () -> Unit) {
        if (id == fid && mp != null) {
            val p = mp ?: return
            try {
                if (p.isPlaying) {
                    p.pause()
                    playing = false
                } else {
                    p.start()
                    playing = true
                    h.removeCallbacks(tick)
                    h.post(tick)
                }
            } catch (_: Exception) {
                stop()
            }
            onTick?.invoke()
            return
        }
        stop()
        try {
            val p = MediaPlayer()
            p.setDataSource(file.absolutePath)
            p.setOnCompletionListener {
                stop()
                onEnd()
            }
            p.setOnErrorListener { _, _, _ ->
                stop()
                onEnd()
                true
            }
            p.prepare()
            p.start()
            mp = p
            fid = id
            playing = true
            h.removeCallbacks(tick)
            h.post(tick)
        } catch (_: Exception) {
            stop()
            onEnd()
        }
        onTick?.invoke()
    }

    fun seek(ms: Int) {
        try { mp?.seekTo(ms) } catch (_: Exception) { }
    }

    fun stop() {
        h.removeCallbacks(tick)
        try { mp?.release() } catch (_: Exception) { }
        mp = null
        playing = false
        fid = ""
    }
}

/**
 * ساخت نمای پیوست‌های پیام در حباب‌های «تالار عمومی آفلاین»: عکس، فیلم، فایل، موسیقی، وویس،
 * مکان، مخاطب، مقاله، چک‌لیست و نظرسنجی. دکمه‌های «تبدیل صدا به متن» و «ترجمه» روی وویس و موسیقی
 * به موتور تبدیل صدا به متن و موتور ترجمهٔ فرهنگ واژگان وصل‌اند.
 *
 * @param refresh   فهرست پیام‌ها را دوباره می‌کشد
 * @param nickOf    شناسهٔ دستگاه ← نام نمایشی
 */
class OfflineTalarAttachViews(
    private val act: AppCompatActivity,
    private val refresh: () -> Unit,
    private val nickOf: (String) -> String
) {
    private val place = "talar_offline"

    /** پیوست‌های محلیِ تالار آنلاین: رأی و چک‌لیست برای دیگران فرستاده نمی‌شود. */
    var localOnly = false

    private fun blockedLocal(): Boolean {
        if (localOnly) toast(TalarLocalOutbox.notice())
        return localOnly
    }
    private val progress = HashMap<String, Pair<Long, Long>>()
    private val busy = HashMap<String, String>()
    private val cancels = HashMap<String, OfflineTalarMedia.SttCancel>()
    private val statusViews = HashMap<String, TextView>()

    /** تغییرهای موقت (فقط تا بسته‌شدن صفحه): نمایش/پنهان‌کردن متن اصلی، متن تبدیل‌شده و ترجمه. */
    private val captionToggled = HashSet<String>()
    private val hideTranscript = HashSet<String>()
    private val hideTranslation = HashSet<String>()

    /** متن زندهٔ وویس/موسیقیِ در حال پخش ([OfflineTalarAudioLive])، به‌ازای شناسهٔ پیام. */
    private val liveCaps = HashMap<String, OfflineTalarAudioLive>()
    private val captionViews = HashMap<String, TextView>()
    private val captionFg = HashMap<String, Int>()

    private class PlayerUi(val btn: TextView, val seek: SeekBar, val time: TextView, val dur: Long)
    private val players = HashMap<String, PlayerUi>()

    init {
        TalarAudio.onTick = { updatePlayers() }
    }

    // ------------------------------------------------------------------ ابزار

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(act, attr)
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()
    private fun num(s: String): String = if (AppLang.isEnglish) s else TehranTime.faDigits(s)
    private fun soft(): Int = Color.argb(38, 128, 128, 128)

    private fun bg(fill: Int, stroke: Int = 0, radius: Int = 10) = android.graphics.drawable.GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun text(s: CharSequence, sp: Float, fg: Int, bold: Boolean = false): TextView = TextView(act).apply {
        text = s
        textSize = sp
        setTextColor(fg)
        textDirection = AppLang.textDirection
        setLineSpacing(0f, 1.15f)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun chip(s: String, fg: Int, onClick: () -> Unit): TextView = text(s, 12f, fg, true).apply {
        background = bg(soft(), 0, 12)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        setOnClickListener { onClick() }
    }

    private fun row(vararg views: View): LinearLayout = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        for ((i, v) in views.withIndex()) {
            addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                if (i > 0) marginStart = dp(6)
            })
        }
    }

    private fun topGap(top: Int = 4) = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun icon(res: Int, desc: String, tint: Int, size: Int = 34, onClick: () -> Unit, onLong: (() -> Unit)? = null): ImageView =
        ImageView(act).apply {
            setImageResource(res)
            imageTintList = ColorStateList.valueOf(tint)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(7)
            setPadding(pad, pad, pad, pad)
            contentDescription = desc
            layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
            setOnClickListener { onClick() }
            if (onLong != null) setOnLongClickListener { onLong(); true }
        }

    private fun copy(s: String) {
        val cm = act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("talar", s))
        toast(AppLang.t("کپی شد.", "Copied."))
    }

    // ------------------------------------------------------------------ رویدادهای فایل (از صفحه می‌رسد)

    fun onProgress(fid: String, done: Long, total: Long) { progress[fid] = done to total }
    fun onFileEnd(fid: String) { progress.remove(fid) }

    fun release() {
        TalarAudio.stop()
        players.clear()
        statusViews.clear()
        cancels.values.forEach { it.cancelled = true }
        liveCaps.values.forEach { try { it.cancel() } catch (_: Throwable) { } }
        liveCaps.clear()
        captionViews.clear()
    }

    // ------------------------------------------------------------------ متن اصلی وویس (اختیاری)

    /** آیا متن پیام (کپشن) دیده شود؟ برای وویس: طبق گزینهٔ «نمایش متن اصلی» و لمس کاربر؛ بقیه همیشه. */
    fun captionVisible(m: OfflineMsg): Boolean {
        val a = m.att
        if (a == null || a.kind != AttachKind.VOICE || m.text.isEmpty()) return true
        return OfflineTalarStore.showOriginal() != (m.id in captionToggled)
    }

    // ------------------------------------------------------------------ نقطهٔ ورود

    fun bind(bubble: LinearLayout, m: OfflineMsg, fg: Int, maxW: Int, menu: () -> Unit) {
        val a = m.att ?: return
        when (a.kind) {
            AttachKind.IMAGE -> bindImage(bubble, a, maxW, menu, false)
            AttachKind.VIDEO -> bindImage(bubble, a, maxW, menu, true)
            AttachKind.FILE -> bindFile(bubble, a, fg, menu)
            AttachKind.AUDIO, AttachKind.VOICE -> bindAudio(bubble, m, a, fg, maxW, menu)
            AttachKind.LOCATION -> bindLocation(bubble, a, fg, menu)
            AttachKind.CONTACT -> bindContact(bubble, a, fg, menu)
            AttachKind.ARTICLE -> bindArticle(bubble, a, fg, maxW, menu)
            AttachKind.CHECKLIST -> bindChecklist(bubble, m, a, fg, menu)
            AttachKind.POLL -> bindPoll(bubble, m, a, fg, menu)
        }
    }

    // ------------------------------------------------------------------ وضعیت دریافت

    private fun downloadText(a: OfflineAttach): String {
        val p = progress[a.fid]
        if (p != null && p.second > 0) {
            val pct = (p.first * 100 / p.second).toInt().coerceIn(0, 100)
            return "⏳ " + num("$pct%")
        }
        if (OfflineTalarEngine.isReceiving(a.fid)) return "⏳ " + AppLang.t("در انتظار فرستنده…", "Waiting for the sender…")
        return "⬇ " + AppLang.t("دریافت", "Download") + " · " + OfflineTalarMedia.sizeText(a.size)
    }

    private fun startDownload(a: OfflineAttach) {
        if (OfflineTalarEngine.requestFile(a.fid)) {
            toast(AppLang.t("درخواست دریافت فرستاده شد؛ فایل از گوشی‌های اطراف می‌آید.", "Download requested; the file comes from nearby phones."))
            refresh()
        } else {
            toast(AppLang.t("هیچ گوشی‌ای وصل نیست یا به تالار نپیوسته‌اید.", "No phone is connected, or you haven't joined the hall."))
        }
    }

    // ------------------------------------------------------------------ عکس و فیلم

    /** فیلمِ شکل‌دار (دایره، ستاره، …): مربع کوچک که بندانگشتی در شکل بریده می‌شود؛ با لمس در پخش‌کنندهٔ شکل‌دار باز می‌شود. */
    private fun bindShapedVideo(bubble: LinearLayout, a: OfflineAttach, maxW: Int, menu: () -> Unit, file: File?, shape: Int) {
        val side = minOf(maxW, dp(230))
        val frame = OfflineTalarShapes.ClipFrame(act).apply {
            this.shape = shape
            outlineColor = color(com.example.persianfontkeyboard.R.attr.appAccent)
        }
        val iv = ImageView(act).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(Color.argb(60, 128, 128, 128))
        }
        OfflineTalarMedia.thumbOf(a)?.let { iv.setImageBitmap(it) }
        frame.addView(iv, FrameLayout.LayoutParams(side, side))
        if (file != null) {
            frame.addView(text("▶", 30f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = bg(Color.argb(120, 0, 0, 0), 0, 30)
            }, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
            if (a.dur > 0) {
                frame.addView(text(OfflineTalarMedia.durText(a.dur), 11f, Color.WHITE).apply {
                    background = bg(Color.argb(140, 0, 0, 0), 0, 8)
                    setPadding(dp(6), dp(1), dp(6), dp(1))
                }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { setMargins(0, 0, 0, dp(10)) })
            }
        } else {
            frame.addView(text(downloadText(a), 12.5f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = bg(Color.argb(150, 0, 0, 0), 0, 16)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        frame.setOnClickListener {
            if (file == null) startDownload(a) else OfflineTalarVideoHub.playShaped(act, file, a)
        }
        frame.setOnLongClickListener { menu(); true }
        bubble.addView(frame, topGap(2))
        if (file != null) {
            bubble.addView(
                chip("🎬 " + AppLang.t("استودیو فیلم (زیرنویس و دوبله)", "Video studio (subtitles and dubbing)"), color(com.example.persianfontkeyboard.R.attr.appAccent)) {
                    OfflineTalarVideoHub.showHub(act, file, a)
                }, topGap(4)
            )
        }
    }

    private fun bindImage(bubble: LinearLayout, a: OfflineAttach, maxW: Int, menu: () -> Unit, video: Boolean) {
        val file = OfflineTalarFiles.get(act, a.fid)
        if (video) {
            val shape = OfflineTalarShapes.shapeOf(a.flags)
            if (shape > 0) {
                bindShapedVideo(bubble, a, maxW, menu, file, shape)
                return
            }
        }
        val w = minOf(maxW, dp(250))
        val ratio = if (a.w > 0 && a.h > 0) (a.h.toFloat() / a.w).coerceIn(0.5f, 1.5f) else 0.75f
        val frame = FrameLayout(act)
        val tag = a.fid + "#" + (file != null)
        val iv = ImageView(act).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = bg(Color.argb(60, 128, 128, 128), 0, 10)
            clipToOutline = true
            this.tag = tag
        }
        OfflineTalarMedia.thumbOf(a)?.let { iv.setImageBitmap(it) }
        frame.addView(iv, FrameLayout.LayoutParams(w, (w * ratio).toInt()))
        val gif = a.mime == "image/gif"
        if (file != null && gif) GifStore.show(iv, file)
        if (file != null && !video && !gif) {
            OfflineTalarMedia.io.execute {
                val b = OfflineTalarMedia.loadBitmap(file, 720)
                if (b != null) act.runOnUiThread { if (iv.tag == tag) iv.setImageBitmap(b) }
            }
        }
        if (file != null && video) {
            frame.addView(text("▶", 30f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = bg(Color.argb(120, 0, 0, 0), 0, 30)
            }, FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        }
        if (video && a.dur > 0) {
            frame.addView(text(OfflineTalarMedia.durText(a.dur), 11f, Color.WHITE).apply {
                background = bg(Color.argb(140, 0, 0, 0), 0, 8)
                setPadding(dp(6), dp(1), dp(6), dp(1))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply { setMargins(dp(6), 0, 0, dp(6)) })
        }
        if (file == null) {
            frame.addView(text(downloadText(a), 12.5f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                background = bg(Color.argb(150, 0, 0, 0), 0, 16)
                setPadding(dp(12), dp(6), dp(12), dp(6))
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        frame.setOnClickListener {
            if (file == null) startDownload(a)
            else if (video) {
                // پخش‌کنندهٔ پیشرفتهٔ «پخش زنده فیلم» (ترجمه و دوبلهٔ زنده، زیرنویس، …)
                OfflineTalarVideoHub.openPlayer(act, file, a)
            } else showImage(file, a)
        }
        frame.setOnLongClickListener { menu(); true }
        bubble.addView(frame, topGap(2))
        if (gif && file != null) {
            bubble.addView(
                chip("💾 " + AppLang.t("ذخیره در گیف‌ها", "Save to my GIFs"), color(com.example.persianfontkeyboard.R.attr.appAccent)) {
                    toast(if (GifStore.save(act, file)) AppLang.t("ذخیره شد.", "Saved.") else AppLang.t("ذخیره ناموفق بود.", "Saving failed."))
                }, topGap(4)
            )
        }
        if (video && file != null) {
            bubble.addView(
                chip("🎬 " + AppLang.t("استودیو فیلم (زیرنویس و دوبله)", "Video studio (subtitles and dubbing)"), color(com.example.persianfontkeyboard.R.attr.appAccent)) {
                    OfflineTalarVideoHub.showHub(act, file, a)
                }, topGap(4)
            )
        }
    }

    private fun showImage(file: File, a: OfflineAttach) {
        val d = Dialog(act, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val root = FrameLayout(act).apply { setBackgroundColor(Color.BLACK) }
        val iv = ImageView(act).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        root.addView(iv, FrameLayout.LayoutParams(-1, -1))
        OfflineTalarMedia.io.execute {
            val b = OfflineTalarMedia.loadBitmap(file, 2048)
            act.runOnUiThread { if (b != null) iv.setImageBitmap(b) }
        }
        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.argb(150, 0, 0, 0))
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        fun btn(s: String, onClick: () -> Unit) = text(s, 14f, Color.WHITE, true).apply {
            setPadding(dp(14), dp(8), dp(14), dp(8))
            setOnClickListener { onClick() }
        }
        bar.addView(btn("✕ " + AppLang.t("بستن", "Close")) { d.dismiss() })
        bar.addView(btn("💾 " + AppLang.t("ذخیره", "Save")) { saveCopy(file, a) })
        bar.addView(btn("↗ " + AppLang.t("اشتراک", "Share")) { OfflineTalarMedia.share(act, file, a) })
        root.addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        d.setContentView(root)
        d.show()
    }

    private fun saveCopy(file: File, a: OfflineAttach) {
        val where = OfflineTalarMedia.saveToDevice(act, file, a)
        if (where != null) toast(AppLang.t("ذخیره شد: ", "Saved: ") + where)
        else toast(AppLang.t("ذخیره ناموفق بود.", "Saving failed."))
    }

    // ------------------------------------------------------------------ فایل

    private fun bindFile(bubble: LinearLayout, a: OfflineAttach, fg: Int, menu: () -> Unit) {
        val file = OfflineTalarFiles.get(act, a.fid)
        val risky = OfflineTalarProtocol.isRiskyFile(a.name, a.mime)
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnLongClickListener { menu(); true }
        }
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(text(if (risky) "⚠️" else "📄", 26f, fg))
        val info = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        info.addView(text(a.name, 13.5f, fg, true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
        info.addView(text(OfflineTalarMedia.sizeText(a.size) + (if (a.mime.isNotEmpty()) " · " + a.mime.substringAfter('/') else ""), 11f, fg).apply { alpha = 0.75f })
        head.addView(info, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(8) })
        card.addView(head)
        if (risky) card.addView(text(AppLang.t("⚠️ فایل اجرایی/نصبی؛ فقط ذخیره می‌شود و برنامه آن را باز نمی‌کند.", "⚠️ Executable/installer file; it can only be saved and the app won't open it."), 11f, fg).apply { alpha = 0.85f }, topGap(4))
        val actions = WrapLayout(act).apply { hSpacing = dp(6); vSpacing = dp(4) }
        if (file == null) {
            actions.addView(chip(downloadText(a), fg) { startDownload(a) })
        } else {
            if (!risky) actions.addView(chip("📂 " + AppLang.t("باز کردن", "Open"), fg) {
                if (!OfflineTalarMedia.open(act, file, a)) toast(AppLang.t("برنامه‌ای برای باز کردن این فایل پیدا نشد.", "No app found to open this file."))
            })
            actions.addView(chip("💾 " + AppLang.t("ذخیره", "Save"), fg) { saveCopy(file, a) })
            if (!risky) actions.addView(chip("↗ " + AppLang.t("اشتراک", "Share"), fg) { OfflineTalarMedia.share(act, file, a) })
        }
        card.addView(actions, topGap(6))
        bubble.addView(card, topGap(2))
    }

    // ------------------------------------------------------------------ وویس و موسیقی

    private fun bindAudio(bubble: LinearLayout, m: OfflineMsg, a: OfflineAttach, fg: Int, maxW: Int, menu: () -> Unit) {
        val file = OfflineTalarFiles.get(act, a.fid)
        val voice = a.kind == AttachKind.VOICE
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 12)
            setPadding(dp(8), dp(6), dp(8), dp(6))
            setOnLongClickListener { menu(); true }
        }
        if (!voice) {
            val title = a.body.ifEmpty { a.name }
            card.addView(text("🎵 $title", 13f, fg, true).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END })
            if (a.body.isNotEmpty()) card.addView(text(a.name, 10.5f, fg).apply { alpha = 0.7f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE })
        }

        val play = text(if (file == null) "⬇" else if (TalarAudio.fid == a.fid && TalarAudio.playing) "⏸" else "▶", 22f, fg, true).apply {
            gravity = Gravity.CENTER
            background = bg(soft(), 0, 20)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        }
        val seek = SeekBar(act).apply {
            max = 1000
            isEnabled = file != null
        }
        val time = text(OfflineTalarMedia.durText(a.dur), 10.5f, fg).apply { alpha = 0.8f }
        val mid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        if (file == null) {
            mid.addView(text(downloadText(a), 12f, fg, true))
        } else {
            mid.addView(seek, LinearLayout.LayoutParams(-1, -2))
            mid.addView(time)
        }
        val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        line.addView(play)
        line.addView(mid, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6); marginEnd = dp(4) })

        // آیکون‌های موتورها: تبدیل صدا به متن (میکروفون) و ترجمه، همان آیکون‌های فرهنگ واژگان
        val hasCaption = voice && m.text.isNotEmpty()
        line.addView(icon(R.drawable.ic_btn_mic, AppLang.t("تبدیل صدا به متن", "Speech to text"), fg, 34, {
            onSttClicked(m, a, file, hasCaption)
        }))
        line.addView(icon(R.drawable.ic_btn_translate, AppLang.t("ترجمه", "Translate"), fg, 34, {
            onTranslateClicked(m, a, file)
        }, {
            val src = sourceText(m, a)
            if (src.isBlank()) toast(AppLang.t("ابتدا صدا را به متن تبدیل کنید.", "Convert the audio to text first."))
            else TranslateQuick.openSheet(act, src, place)
        }))
        card.addView(line, topGap(2))

        if (file != null) {
            val ui = PlayerUi(play, seek, time, a.dur)
            players[a.fid] = ui
            updateOne(a.fid, ui)
            play.setOnClickListener { TalarAudio.toggle(file, a.fid) { updatePlayers(); } }
            seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser && TalarAudio.fid == a.fid) {
                        val total = TalarAudio.duration()
                        if (total > 0) TalarAudio.seek((total.toLong() * p / 1000).toInt())
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        } else {
            play.setOnClickListener { startDownload(a) }
        }

        // وضعیت کار (تبدیل در حال انجام) و نتیجه‌ها
        val status = text(busy[m.id].orEmpty(), 11f, fg).apply {
            alpha = 0.85f
            visibility = if (busy.containsKey(m.id)) View.VISIBLE else View.GONE
        }
        statusViews[m.id] = status
        card.addView(status, topGap(3))

        val d = OfflineTalarStore.derived(m.id)
        // کپشن زنده: همین حالا هم‌زمان با پخش نوشته می‌شود (آیکون میکروفون در حال پخش زده شده)
        if (liveCaps.containsKey(m.id)) {
            captionFg[m.id] = fg
            val tv = text("📝 ", 13f, fg).apply { DictFontPrefs.apply(this, 13f, 14.5f) }
            captionViews[m.id] = tv
            card.addView(tv, topGap(4))
            renderLive(m.id)
        } else if (!hasCaption && d.transcript.isNotEmpty() && m.id !in hideTranscript) {
            card.addView(text("📝 " + d.transcript, 13f, fg).apply {
                setTextIsSelectable(false)
                DictFontPrefs.apply(this, 13f, 14.5f)
            }, topGap(4))
        }
        if (d.translation.isNotEmpty() && OfflineTalarStore.showTranslation() && m.id !in hideTranslation) {
            card.addView(text("🌐 " + d.translation, 12.5f, fg).apply {
                alpha = 0.9f
                DictFontPrefs.apply(this, 12.5f, 14f)
            }, topGap(3))
        }
        bubble.addView(card, LinearLayout.LayoutParams(minOf(maxW, dp(300)), ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
    }

    private fun updatePlayers() {
        for ((fid, ui) in players) updateOne(fid, ui)
    }

    private fun updateOne(fid: String, ui: PlayerUi) {
        val active = TalarAudio.fid == fid
        ui.btn.text = if (active && TalarAudio.playing) "⏸" else "▶"
        if (active) {
            val total = TalarAudio.duration().coerceAtLeast(1)
            val pos = TalarAudio.position()
            if (!ui.seek.isPressed) ui.seek.progress = (pos.toLong() * 1000 / total).toInt()
            ui.time.text = OfflineTalarMedia.durText(pos.toLong()) + " / " + OfflineTalarMedia.durText(total.toLong())
        } else {
            ui.seek.progress = 0
            ui.time.text = OfflineTalarMedia.durText(ui.dur)
        }
    }

    /** متنی که ترجمه از آن ساخته می‌شود: کپشن وویسِ ساخته‌شده از متن، وگرنه نتیجهٔ «تبدیل صدا به متن». */
    private fun sourceText(m: OfflineMsg, a: OfflineAttach): String =
        if (a.kind == AttachKind.VOICE && m.text.isNotBlank()) m.text else OfflineTalarStore.derived(m.id).transcript

    private fun onSttClicked(m: OfflineMsg, a: OfflineAttach, file: File?, hasCaption: Boolean) {
        // لمس دوباره وسط کپشن زنده = توقف (آنچه نوشته شده کنار گذاشته می‌شود، مثل لغو تبدیل)
        liveCaps.remove(m.id)?.let {
            it.cancel()
            captionViews.remove(m.id)
            refresh()
            return
        }
        if (hasCaption) {
            // این وویس از متن ساخته شده: متن اصلی را داریم؛ لمس، نمایش/پنهان‌کردنش است
            if (!captionToggled.add(m.id)) captionToggled.remove(m.id)
            refresh()
            return
        }
        val d = OfflineTalarStore.derived(m.id)
        if (busy.containsKey(m.id)) {
            cancels[m.id]?.cancelled = true
            return
        }
        if (d.transcript.isNotEmpty()) {
            if (!hideTranscript.add(m.id)) hideTranscript.remove(m.id)
            refresh()
            return
        }
        if (file == null) {
            startDownload(a)
            return
        }
        // همین حالا این صدا پخش می‌شود: متن زنده و هم‌زمان با پخش (با هایلایت)؛ اگر نشد، مثل همیشه از روی فایل
        if (TalarAudio.fid == a.fid && TalarAudio.playing && startLive(m, a, file)) return
        runStt(m, file, thenTranslate = OfflineTalarStore.autoTranslateAfterStt())
    }

    private fun speechCode(): String =
        try { com.example.persianfontkeyboard.dictionary.SttLanguages.byId(SttSettings.language(act)).recog } catch (_: Throwable) { "auto" }

    /** کپشن زنده را راه می‌اندازد؛ false = موتور زنده‌ای نیست (صدا زننده از روش فایل استفاده می‌کند). */
    private fun startLive(m: OfflineMsg, a: OfflineAttach, file: File): Boolean {
        val id = m.id
        val live = OfflineTalarAudioLive(
            act, file, a.fid, speechCode(),
            onChange = { renderLive(id) },
            onFinished = { text ->
                liveCaps.remove(id)
                captionViews.remove(id)
                if (text.isBlank()) {
                    toast(AppLang.t("گفتاری شناخته نشد.", "No speech was recognized."))
                } else {
                    val old = OfflineTalarStore.derived(id)
                    OfflineTalarStore.setDerived(id, old.copy(transcript = text, translation = "", hidden = false))
                    hideTranscript.remove(id)
                    if (OfflineTalarStore.autoTranslateAfterStt()) runTranslate(m, text)
                }
                refresh()
            },
            onFail = { msg ->
                liveCaps.remove(id)
                captionViews.remove(id)
                toast(msg)
                refresh()
            }
        )
        if (!live.start()) return false
        liveCaps[id] = live
        refresh()
        return true
    }

    /** متن زنده را در نمای کپشن می‌گذارد: نیمه‌کاره کم‌رنگ و کلمهٔ در حال گفته‌شدن هایلایت (اگر در تنظیمات دوبله و ترجمه روشن است). */
    private fun renderLive(id: String) {
        val tv = captionViews[id] ?: return
        val buf = liveCaps[id]?.buffer ?: return
        val fg = captionFg[id] ?: tv.currentTextColor
        val prefix = "📝 "
        val txt = buf.text()
        val sb = android.text.SpannableStringBuilder(prefix + txt)
        buf.partialRange()?.let {
            sb.setSpan(
                android.text.style.ForegroundColorSpan(Color.argb(150, Color.red(fg), Color.green(fg), Color.blue(fg))),
                prefix.length + it[0], prefix.length + it[1].coerceAtMost(txt.length), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        if (LiveTranslateSettings.highlightEnabled(act) && WordHighlight.applies(LiveTranslateSettings.highlightMode(act), true)) {
            buf.currentWordRange()?.let {
                val ac = color(R.attr.appAccent)
                val s0 = prefix.length + it[0]
                val e0 = prefix.length + it[1].coerceAtMost(txt.length)
                sb.setSpan(android.text.style.BackgroundColorSpan(Color.argb(95, Color.red(ac), Color.green(ac), Color.blue(ac))), s0, e0, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                sb.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), s0, e0, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
        tv.text = sb
    }

    private fun runStt(m: OfflineMsg, file: File, thenTranslate: Boolean) {
        val cancel = OfflineTalarMedia.SttCancel()
        cancels[m.id] = cancel
        busy[m.id] = AppLang.t("در حال تبدیل صدا به متن… (لمس دوباره = لغو)", "Converting speech to text… (tap again to cancel)")
        refresh()
        OfflineTalarMedia.io.execute {
            try {
                val text = OfflineTalarMedia.transcribe(act, file, cancel) { p, msg ->
                    act.runOnUiThread {
                        statusViews[m.id]?.let {
                            it.text = msg + " " + num("$p%")
                            it.visibility = View.VISIBLE
                        }
                    }
                }
                act.runOnUiThread {
                    busy.remove(m.id)
                    cancels.remove(m.id)
                    if (text.isBlank()) {
                        toast(AppLang.t("گفتاری شناخته نشد.", "No speech was recognized."))
                    } else {
                        val old = OfflineTalarStore.derived(m.id)
                        OfflineTalarStore.setDerived(m.id, old.copy(transcript = text, translation = "", hidden = false))
                        hideTranscript.remove(m.id)
                        if (thenTranslate) runTranslate(m, text)
                    }
                    refresh()
                }
            } catch (_: com.example.persianfontkeyboard.mediatext.MediaTranscriber.Cancelled) {
                act.runOnUiThread { busy.remove(m.id); cancels.remove(m.id); refresh() }
            } catch (t: Throwable) {
                act.runOnUiThread {
                    busy.remove(m.id)
                    cancels.remove(m.id)
                    toast(t.message ?: t.javaClass.simpleName)
                    refresh()
                }
            }
        }
    }

    private fun onTranslateClicked(m: OfflineMsg, a: OfflineAttach, file: File?) {
        val d = OfflineTalarStore.derived(m.id)
        if (d.translation.isNotEmpty()) {
            if (!hideTranslation.add(m.id)) hideTranslation.remove(m.id)
            // اگر ترجمه در تنظیمات «نمایش» خاموش بود و کاربر صریحاً می‌خواهد، همین یک بار دیده شود
            if (!OfflineTalarStore.showTranslation() && m.id !in hideTranslation) OfflineTalarStore.setShowTranslation(true)
            refresh()
            return
        }
        val src = sourceText(m, a)
        if (src.isNotBlank()) {
            runTranslate(m, src)
        } else if (file != null) {
            runStt(m, file, thenTranslate = true)
        } else {
            startDownload(a)
        }
    }

    /** ترجمه با موتور ترجمهٔ فرهنگ واژگان (همان تنظیمات «موتور ترجمه» برای تالار آفلاین). */
    private fun runTranslate(m: OfflineMsg, src: String) {
        busy[m.id] = AppLang.t("در حال ترجمه…", "Translating…")
        refresh()
        act.lifecycleScope.launch {
            try {
                val r = TranslateEngine.translate(act, src, TranslateSettings.from(act), TranslateSettings.toFor(act, place))
                val old = OfflineTalarStore.derived(m.id)
                OfflineTalarStore.setDerived(m.id, old.copy(translation = r.text, toLang = r.to, hidden = false))
                hideTranslation.remove(m.id)
            } catch (ce: CancellationException) {
                throw ce
            } catch (f: TranslateEngine.Failure) {
                toast((f.message ?: "") + (f.details.firstOrNull()?.let { "\n$it" } ?: ""))
            } catch (t: Throwable) {
                toast(t.message ?: t.javaClass.simpleName)
            } finally {
                busy.remove(m.id)
                refresh()
            }
        }
    }

    // ------------------------------------------------------------------ مکان

    private fun bindLocation(bubble: LinearLayout, a: OfflineAttach, fg: Int, menu: () -> Unit) {
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnLongClickListener { menu(); true }
        }
        card.addView(text("📍 " + a.name.ifEmpty { AppLang.t("مکان", "Location") }, 14f, fg, true))
        val coords = String.format(java.util.Locale.US, "%.5f, %.5f", a.lat, a.lon)
        card.addView(text(num(coords), 12f, fg).apply { textDirection = View.TEXT_DIRECTION_LTR }, topGap(2))
        if (a.body.isNotEmpty()) card.addView(text(a.body, 12f, fg).apply { alpha = 0.85f }, topGap(2))
        val actions = WrapLayout(act).apply { hSpacing = dp(6); vSpacing = dp(4) }
        actions.addView(chip("🗺 " + AppLang.t("باز کردن در نقشه", "Open in maps"), fg) {
            val uri = Uri.parse("geo:${a.lat},${a.lon}?q=${a.lat},${a.lon}(" + Uri.encode(a.name.ifEmpty { "📍" }) + ")")
            try { act.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Throwable) {
                toast(AppLang.t("برنامهٔ نقشه‌ای پیدا نشد.", "No maps app found."))
            }
        })
        actions.addView(chip("📋 " + AppLang.t("کپی مختصات", "Copy coordinates"), fg) { copy(coords) })
        card.addView(actions, topGap(6))
        bubble.addView(card, topGap(2))
    }

    // ------------------------------------------------------------------ مخاطب

    private fun bindContact(bubble: LinearLayout, a: OfflineAttach, fg: Int, menu: () -> Unit) {
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnLongClickListener { menu(); true }
        }
        card.addView(text("👤 " + a.name.ifEmpty { AppLang.t("مخاطب", "Contact") }, 14f, fg, true))
        if (a.body.isNotEmpty()) card.addView(text("📞 " + num(a.body), 13f, fg).apply { textDirection = View.TEXT_DIRECTION_LTR }, topGap(2))
        val actions = WrapLayout(act).apply { hSpacing = dp(6); vSpacing = dp(4) }
        actions.addView(chip("➕ " + AppLang.t("افزودن به مخاطبین", "Add to contacts"), fg) {
            val i = Intent(ContactsContract.Intents.Insert.ACTION).apply {
                type = ContactsContract.RawContacts.CONTENT_TYPE
                putExtra(ContactsContract.Intents.Insert.NAME, a.name)
                putExtra(ContactsContract.Intents.Insert.PHONE, a.body)
            }
            try { act.startActivity(i) } catch (_: Throwable) { toast(AppLang.t("برنامهٔ مخاطبین پیدا نشد.", "No contacts app found.")) }
        })
        if (a.body.isNotEmpty()) {
            actions.addView(chip("📞 " + AppLang.t("شماره‌گیری", "Dial"), fg) {
                try { act.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(a.body)))) } catch (_: Throwable) { }
            })
            actions.addView(chip("📋 " + AppLang.t("کپی شماره", "Copy number"), fg) { copy(a.body) })
        }
        card.addView(actions, topGap(6))
        bubble.addView(card, topGap(2))
    }

    // ------------------------------------------------------------------ مقاله

    private fun bindArticle(bubble: LinearLayout, a: OfflineAttach, fg: Int, maxW: Int, menu: () -> Unit) {
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { showArticle(a) }
            setOnLongClickListener { menu(); true }
        }
        card.addView(text("📰 " + a.name.ifEmpty { AppLang.t("مقاله", "Article") }, 15f, fg, true).apply { maxWidth = maxW })
        card.addView(text(a.body, 13f, fg).apply {
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            maxWidth = maxW
            DictFontPrefs.apply(this, 13f, 14.5f)
        }, topGap(3))
        card.addView(text("📖 " + AppLang.t("خواندن کامل مقاله", "Read the full article") + " · " + num("${a.body.length}") + " " + AppLang.t("نویسه", "chars"), 11.5f, fg, true).apply { alpha = 0.85f }, topGap(4))
        bubble.addView(card, topGap(2))
    }

    private fun showArticle(a: OfflineAttach) {
        val fg = TextColorManager.getColor(act)
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(4)) }
        if (a.name.isNotEmpty()) box.addView(text(a.name, 18f, fg, true).apply { DictFontPrefs.apply(this, 18f, 20f) })
        box.addView(text(a.body, 15f, fg).apply {
            setTextIsSelectable(true)
            DictFontPrefs.apply(this, 15f, 17f)
        }, topGap(8))
        val scroll = ScrollView(act).apply { addView(box) }
        AlertDialog.Builder(act)
            .setView(scroll)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton("🌐 " + AppLang.t("ترجمه", "Translate")) { _, _ -> TranslateQuick.translateText(act, a.body, place) }
            .setNegativeButton("🔊 " + AppLang.t("خواندن", "Read aloud")) { _, _ -> SpeechQuick.speak(act, a.name + ". " + a.body) }
            .showStyled()
    }

    // ------------------------------------------------------------------ چک‌لیست

    private fun bindChecklist(bubble: LinearLayout, m: OfflineMsg, a: OfflineAttach, fg: Int, menu: () -> Unit) {
        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnLongClickListener { menu(); true }
        }
        val done = a.items.indices.count { OfflineTalarStore.checkState(m.id, it) != null }
        card.addView(text("✅ " + a.name.ifEmpty { AppLang.t("چک‌لیست", "Checklist") }, 14.5f, fg, true))
        card.addView(text(AppLang.t("${num("$done")} از ${num("${a.items.size}")} انجام شده", "$done of ${a.items.size} done"), 11f, fg).apply { alpha = 0.75f }, topGap(1))
        for ((i, item) in a.items.withIndex()) {
            val st = OfflineTalarStore.checkState(m.id, i)
            val checked = st != null
            val r = text((if (checked) "☑ " else "☐ ") + item, 13.5f, fg).apply {
                setPadding(0, dp(5), 0, dp(5))
                if (checked) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                DictFontPrefs.apply(this, 13.5f, 15f)
                setOnClickListener {
                    if (!blockedLocal()) when (OfflineTalarEngine.setCheck(m.id, i, !checked)) {
                        OfflineTalarEngine.SendResult.NOT_RUNNING -> toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
                        OfflineTalarEngine.SendResult.TOO_FAST -> toast(AppLang.t("کمی آهسته‌تر.", "A bit slower."))
                        else -> refresh()
                    }
                }
            }
            card.addView(r, LinearLayout.LayoutParams(-1, -2))
            if (checked && st.by != OfflineTalarStore.deviceId()) {
                card.addView(text("   ↳ " + nickOf(st.by), 10f, fg).apply { alpha = 0.6f })
            }
        }
        bubble.addView(card, topGap(2))
    }

    // ------------------------------------------------------------------ نظرسنجی

    /** انتخاب‌های هنوز ارسال‌نشدهٔ چندگزینه‌ای (تا زدن «رأی دادن»)، به‌ازای شناسهٔ پیام. */
    private val pollDraft = HashMap<String, MutableSet<Int>>()

    private fun bindPoll(bubble: LinearLayout, m: OfflineMsg, a: OfflineAttach, fg: Int, menu: () -> Unit) {
        val now = System.currentTimeMillis()
        val myId = OfflineTalarStore.deviceId()
        val isAuthor = m.senderId == myId
        val closedAt = OfflineTalarStore.pollClosedAt(m)
        val closed = OfflinePollLogic.isClosed(a, closedAt, now)
        val tally = OfflinePollLogic.tally(a, OfflineTalarStore.pollVoteStates(m.id), OfflinePollLogic.cutoff(a, closedAt))
        val mine = OfflinePollLogic.sanitizeChoice(a, OfflineTalarStore.myVote(m.id))
        val voted = mine.isNotEmpty()
        val canChange = OfflinePollLogic.canChangeVote(a, voted)
        val showRes = OfflinePollLogic.showResults(a, voted, closed, isAuthor)
        val correct = OfflinePollLogic.correctSet(a)
        val revealQuiz = a.isQuiz && (voted || closed)
        val draft = pollDraft.getOrPut(m.id) { mine.toMutableSet() }

        val card = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = bg(soft(), 0, 10)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnLongClickListener { menu(); true }
        }
        card.addView(text((if (a.isQuiz) "🧠 " else "📊 ") + a.name, 14.5f, fg, true).apply { DictFontPrefs.apply(this, 14.5f, 16f) })

        // سطر نوع نظرسنجی مثل تلگرام: «نظرسنجی ناشناس» / «آزمون» ...
        val tags = ArrayList<String>()
        tags.add(
            (if (a.isQuiz) AppLang.t("آزمون", "Quiz") else AppLang.t("نظرسنجی", "Poll")) + " " +
                (if (a.anonymous) AppLang.t("ناشناس", "anonymous") else AppLang.t("عمومی", "public"))
        )
        if (a.multiChoice) {
            tags.add(
                if (a.maxChoices > 0) AppLang.t("حداکثر ${num("${a.maxChoices}")} پاسخ", "up to ${a.maxChoices} answers")
                else AppLang.t("چندپاسخی", "multiple answers")
            )
        }
        if (closed) tags.add("🔒 " + AppLang.t("بسته شد", "closed"))
        else if (a.deadline > 0) {
            val (n, u) = OfflinePollLogic.remaining(a.deadline - now)
            val unit = when (u) { 'm' -> AppLang.t("دقیقه", "min"); 'h' -> AppLang.t("ساعت", "h"); else -> AppLang.t("روز", "d") }
            tags.add("⏳ " + AppLang.t("${num("$n")} $unit مانده", "$n $unit left"))
        }
        if (a.voteLocked && !a.isQuiz) tags.add(AppLang.t("رأی قطعی", "final vote"))
        card.addView(text(tags.joinToString(" · "), 10.5f, fg).apply { alpha = 0.7f }, topGap(1))

        val multiVoting = a.multiChoice && !closed && canChange
        for (i in OfflinePollLogic.displayOrder(a, m.id, myId)) {
            val opt = a.items[i]
            val n = tally.counts[i]
            val pct = OfflinePollLogic.percent(n, tally.voters)
            val chosen = i in mine
            val marked = if (multiVoting) i in draft else chosen
            val mark = when {
                revealQuiz && i in correct -> "✅ "
                revealQuiz && chosen -> "❌ "
                a.multiChoice -> if (marked) "☑ " else "☐ "
                else -> if (marked) "◉ " else "○ "
            }
            val head = text(mark + opt, 13.5f, fg, marked || (revealQuiz && i in correct)).apply { DictFontPrefs.apply(this, 13.5f, 15f) }
            val line = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            line.addView(head, LinearLayout.LayoutParams(0, -2, 1f))
            val opt1 = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(5), 0, dp(3))
                addView(line)
                setOnClickListener { onPollOption(m, a, i, mine, closed, canChange, draft) }
                setOnLongClickListener {
                    if (a.anonymous || !showRes) menu()
                    else showVoters(opt, tally.byVoter.filterValues { i in it }.keys.toList())
                    true
                }
            }
            if (showRes) {
                line.addView(text(num("$n") + " · " + num("$pct%"), 11.5f, fg).apply { alpha = 0.8f })
                val bar = ProgressBar(act, null, android.R.attr.progressBarStyleHorizontal).apply {
                    max = 100
                    progress = pct
                    progressTintList = ColorStateList.valueOf(if (revealQuiz && i in correct) Color.rgb(46, 160, 67) else fg)
                    alpha = 0.7f
                }
                opt1.addView(bar, LinearLayout.LayoutParams(-1, dp(6)))
            }
            card.addView(opt1, LinearLayout.LayoutParams(-1, -2))
        }

        // چندپاسخی مثل تلگرام: انتخاب‌ها ثبت نمی‌شوند تا «رأی دادن» را بزنند
        if (multiVoting) {
            val changed = draft.toSet() != mine.toSet()
            val label = if (voted) AppLang.t("تغییر رأی", "Change vote") else AppLang.t("رأی دادن", "Vote")
            card.addView(chip("🗳 $label", fg) {
                val pick = OfflinePollLogic.sanitizeChoice(a, draft.toList())
                if (pick.isEmpty()) toast(AppLang.t("دست‌کم یک گزینه را انتخاب کنید.", "Pick at least one option."))
                else if (!changed) toast(AppLang.t("رأی شما همین است.", "That's already your vote."))
                else {
                    pollDraft.remove(m.id)
                    if (!blockedLocal()) castResult(OfflineTalarEngine.vote(m.id, pick))
                }
            }.apply { alpha = if (draft.isEmpty() || !changed) 0.55f else 1f }, topGap(6))
        }

        // نتیجهٔ آزمون برای خودم
        if (a.isQuiz && voted) {
            val ok = OfflinePollLogic.isCorrectAnswer(a, mine)
            card.addView(
                text(if (ok) "✅ " + AppLang.t("درست جواب دادید!", "You got it right!") else "❌ " + AppLang.t("پاسخ نادرست بود.", "Not quite."), 12.5f, fg, true),
                topGap(6)
            )
        }
        if (revealQuiz && a.explanation.isNotEmpty()) {
            card.addView(text("💡 " + a.explanation, 12f, fg).apply {
                background = bg(soft(), 0, 8)
                setPadding(dp(8), dp(6), dp(8), dp(6))
                DictFontPrefs.apply(this, 12f, 14f)
            }, topGap(6))
        }

        // پاورقی: شمار رأی‌ها
        val footer = StringBuilder()
        if (showRes) {
            footer.append(AppLang.t("${num("${tally.voters}")} رأی", "${tally.voters} vote(s)"))
            if (a.isQuiz && tally.voters > 0) {
                val good = OfflinePollLogic.correctVoters(a, tally)
                footer.append(" · ").append(AppLang.t("${num("$good")} پاسخ درست", "$good correct"))
            }
            if (!a.anonymous) footer.append(" · ").append(AppLang.t("نگه‌داشتن گزینه = دیدن رأی‌دهندگان", "hold an option to see voters"))
        } else {
            footer.append(AppLang.t("🙈 نتیجه پس از رأی‌دادن نمایش داده می‌شود.", "🙈 Results show after you vote."))
        }
        card.addView(text(footer.toString(), 10.5f, fg).apply { alpha = 0.7f }, topGap(2))

        val actions = ArrayList<View>()
        if (voted && canChange && !closed) {
            actions.add(chip("↩ " + AppLang.t("پس‌گرفتن رأی", "Retract vote"), fg) {
                pollDraft.remove(m.id)
                if (!blockedLocal()) castResult(OfflineTalarEngine.vote(m.id, emptyList()))
            })
        }
        if (isAuthor && !closed) {
            actions.add(chip("⛔ " + AppLang.t("پایان نظرسنجی", "Stop poll"), fg) {
                AlertDialog.Builder(act)
                    .setTitle(AppLang.t("نظرسنجی بسته شود؟", "Stop this poll?"))
                    .setMessage(AppLang.t("پس از آن کسی نمی‌تواند رأی بدهد یا رأی خود را عوض کند.", "Nobody will be able to vote or change a vote afterwards."))
                    .setPositiveButton(AppLang.t("بستن", "Stop")) { _, _ -> if (!blockedLocal()) castResult(OfflineTalarEngine.setPollClosed(m.id, true)) }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            })
        } else if (isAuthor && closedAt != null && (a.deadline == 0L || now < a.deadline)) {
            actions.add(chip("🔓 " + AppLang.t("بازکردن دوباره", "Reopen"), fg) { if (!blockedLocal()) castResult(OfflineTalarEngine.setPollClosed(m.id, false)) })
        }
        if (actions.isNotEmpty()) card.addView(row(*actions.toTypedArray()), topGap(6))
        bubble.addView(card, topGap(2))
    }

    private fun onPollOption(m: OfflineMsg, a: OfflineAttach, index: Int, mine: List<Int>, closed: Boolean, canChange: Boolean, draft: MutableSet<Int>) {
        if (closed) { toast(AppLang.t("این نظرسنجی بسته شده است.", "This poll is closed.")); return }
        if (!canChange) { toast(AppLang.t("رأی شما قطعی است و عوض نمی‌شود.", "Your vote is final and can't be changed.")); return }
        if (a.multiChoice) {
            if (index in draft) draft.remove(index)
            else if (a.maxChoices > 0 && draft.size >= a.maxChoices) {
                toast(AppLang.t("حداکثر ${num("${a.maxChoices}")} پاسخ.", "At most ${a.maxChoices} answers."))
                return
            } else draft.add(index)
            refresh()
        } else {
            pollDraft.remove(m.id)
            val next = if (mine == listOf(index)) emptyList() else listOf(index)
            if (!blockedLocal()) castResult(OfflineTalarEngine.vote(m.id, next))
        }
    }

    private fun castResult(r: OfflineTalarEngine.SendResult) {
        when (r) {
            OfflineTalarEngine.SendResult.NOT_RUNNING -> toast(AppLang.t("اول به تالار بپیوندید.", "Join the hall first."))
            OfflineTalarEngine.SendResult.TOO_FAST -> toast(AppLang.t("کمی آهسته‌تر.", "A bit slower."))
            else -> refresh()
        }
    }

    private fun showVoters(option: String, ids: List<String>) {
        val names = ids.map { nickOf(it) }
        AlertDialog.Builder(act)
            .setTitle(option)
            .setMessage(if (names.isEmpty()) AppLang.t("هنوز رأیی نیست.", "No votes yet.") else names.joinToString("\n"))
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }
}
