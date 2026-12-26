package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import com.example.persianfontkeyboard.mediatext.MediaToTextActivity
import com.example.persianfontkeyboard.translate.LiveTranslateSettings
import com.example.persianfontkeyboard.translate.TranslateSettings
import java.io.File

/**
 * کارهای بعد از ضبط یک شبکه (یا هر فیلمِ روی گوشی):
 *  • ساخت زیرنویس خودکار (و ترجمهٔ آن) با «تبدیل چندرسانه به متن»
 *  • ساختن فیلم با زیرنویس در «استودیوی فیلم، زیرنویس و دوبله»
 *  • دوبله با پلیر زنده (موتور ترجمه + موتور گفتار) و گرفتن خروجی دوبله
 *
 * همهٔ مسیرها از همان موتورهای موجود برنامه استفاده می‌کنند؛ این شیء فقط آن‌ها را به‌هم وصل می‌کند.
 */
object RecordFollowUp {

    /**
     * پنجرهٔ «ضبط ذخیره شد» با چند انتخاب؛ گزینهٔ پیش‌فرضِ تنظیمات علامت می‌خورد.
     * [title] برای وقتی است که فیلم ضبط‌شده نیست (مثلاً فیلمی که در پخش زنده فیلم باز است).
     */
    fun showDialog(act: Activity, file: File, title: String = AppLang.t("ضبط ذخیره شد", "Recording saved")) {
        if (act.isFinishing) return
        val def = LiveTranslateSettings.recordAfter(act)
        fun mark(mode: Int, text: String) = (if (def == mode) "✓ " else "") + text
        val items = ArrayList<Pair<String, () -> Unit>>()
        // زیرنویس زنده‌ای که هنگام ضبط ذخیره شده: مستقیم به فیلم در استودیو وصل می‌شود
        val live = StreamLiveSubs.srtFor(file)
        if (live != null) {
            items.add(AppLang.t("💬 ساخت فیلم با زیرنویس زندهٔ ذخیره‌شده در استودیو", "💬 Make a video with the saved live subtitles in the studio") to
                { openInStudio(act, file.absolutePath, live.absolutePath) })
            items.add(AppLang.t("⏱ هم‌تراز کردن زمان زیرنویس زنده…", "⏱ Align the live subtitle timing…") to { showShiftDialog(act, file, live) })
        }
        items.add(mark(LiveTranslateSettings.REC_ONECLICK, AppLang.t("⚡ یک‌کلیکی: زیرنویس + ترجمه + سوزاندن روی فیلم (با آخرین تنظیمات استودیو)", "⚡ One click: subtitles + translation + burn into the video (last studio settings)")) to
            { confirmOneClick(act, file, live != null) })
        items.add(mark(LiveTranslateSettings.REC_NONE, AppLang.t("📁 فقط ذخیره (بعداً در استودیو یا پخش زنده باز می‌شود)", "📁 Just keep it (open later in the studio or live player)")) to { })
        items.add(mark(LiveTranslateSettings.REC_SUBTITLE, AppLang.t("💬 ساخت زیرنویس (و ترجمه)", "💬 Make subtitles (and translate)")) to { run(act, file, LiveTranslateSettings.REC_SUBTITLE) })
        items.add(mark(LiveTranslateSettings.REC_DUB, AppLang.t("🎙 دوبله", "🎙 Dubbing")) to { run(act, file, LiveTranslateSettings.REC_DUB) })
        items.add(mark(LiveTranslateSettings.REC_BOTH, AppLang.t("🎬 هر دو: زیرنویس و دوبله", "🎬 Both: subtitles and dubbing")) to { run(act, file, LiveTranslateSettings.REC_BOTH) })
        AlertDialog.Builder(act)
            .setTitle(title)
            .setMessage(file.name + "\n" + MovieFormat.bytes(file.length(), AppLang.isPersian))
            .setItems(items.map { it.first }.toTypedArray()) { _, which -> items[which].second() }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** صف یک‌کلیکی: مراحل را نشان می‌دهد و با تأیید همه را پشت‌سرهم اجرا می‌کند. */
    private fun confirmOneClick(act: Activity, file: File, hasLive: Boolean) {
        val steps = ArrayList<String>()
        if (hasLive) steps.add(AppLang.t("زیرنویس زندهٔ ذخیره‌شده (بدون تشخیص دوبارهٔ صدا)", "the saved live subtitles (no second speech recognition)"))
        else {
            steps.add(AppLang.t("ساخت زیرنویس از صدای فیلم", "make subtitles from the video's audio"))
            if (LiveTranslateSettings.recordTranslate(act) && !LiveTranslateSettings.anyLanguage(act)) steps.add(AppLang.t("ترجمه به زبان مقصد", "translate to the target language"))
        }
        steps.add(AppLang.t("سوزاندن روی فیلم در استودیو با آخرین استایل زیرنویس (پردازش در پس‌زمینه)", "burn into the video in the studio with the last subtitle style (background processing)"))
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⚡ صف یک‌کلیکی", "⚡ One-click queue"))
            .setMessage(steps.mapIndexed { i, t -> "${i + 1}) $t" }.joinToString("\n"))
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ -> oneClick(act, file) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    /** شروع بی‌درنگ صف یک‌کلیکی برای [file]. */
    fun oneClick(ctx: Context, file: File) {
        val live = StreamLiveSubs.srtFor(file)
        if (live != null) openInStudio(ctx, file.absolutePath, live.absolutePath, autoBurn = true)
        else startSubtitleJob(ctx, file.absolutePath, file.name, LiveTranslateSettings.REC_ONECLICK)
    }

    /** زیرنویس زنده را چند ثانیه جلو/عقب می‌برد (هم‌ترازی زمان زیرنویس با فیلم ضبط‌شده). */
    private fun showShiftDialog(act: Activity, video: File, srt: File) {
        val deltas = doubleArrayOf(-5.0, -2.0, -0.5, 0.5, 2.0, 5.0)
        val labels = deltas.map {
            val sec = Math.abs(it).toString().removeSuffix(".0")
            if (it < 0) AppLang.t("⏪ $sec ثانیه زودتر", "⏪ $sec s earlier") else AppLang.t("⏩ $sec ثانیه دیرتر", "⏩ $sec s later")
        }.toTypedArray()
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("هم‌تراز کردن زمان زیرنویس", "Align subtitle timing"))
            .setItems(labels) { _, i ->
                val ok = shiftSrt(srt, deltas[i])
                android.widget.Toast.makeText(
                    act,
                    if (ok) AppLang.t("زمان زیرنویس جابه‌جا شد؛ دوباره بررسی کنید", "Timing shifted; check again") else AppLang.t("جابه‌جایی ناموفق بود", "Shifting failed"),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                if (ok) showDialog(act, video)
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun shiftSrt(srt: File, deltaSec: Double): Boolean = try {
        val lines = SrtSubtitleParser.parse(SrtSubtitleParser.decode(srt.readBytes()))
        val moved = lines.mapNotNull { l ->
            val s = l.startSeconds + deltaSec
            val e = l.endSeconds + deltaSec
            if (e <= 0.0) null else SubtitleLine(l.text, Math.max(0.0, s), Math.max(e, Math.max(0.0, s) + 0.4))
        }
        if (moved.isEmpty()) false else { srt.writeText("\uFEFF" + AssSubtitleBuilder.toSrt(moved), Charsets.UTF_8); true }
    } catch (_: Exception) {
        false
    }

    /** [mode] یکی از `LiveTranslateSettings.REC_*`. */
    fun run(ctx: Context, file: File, mode: Int) {
        when (mode) {
            LiveTranslateSettings.REC_SUBTITLE, LiveTranslateSettings.REC_BOTH -> startSubtitleJob(ctx, file.absolutePath, file.name, mode)
            LiveTranslateSettings.REC_DUB -> startDub(ctx, file.absolutePath, file.nameWithoutExtension)
            LiveTranslateSettings.REC_ONECLICK -> oneClick(ctx, file)
            else -> { /* فقط ذخیره */ }
        }
    }

    /** «تبدیل چندرسانه به متن» را با این فایل باز می‌کند و بی‌درنگ شروع می‌کند. */
    fun startSubtitleJob(ctx: Context, path: String, name: String, followMode: Int) {
        val i = Intent(ctx, MediaToTextActivity::class.java)
            .putExtra(MediaToTextActivity.EXTRA_PATH, path)
            .putExtra(MediaToTextActivity.EXTRA_NAME, name)
            .putExtra(MediaToTextActivity.EXTRA_AUTO_START, true)
            .putExtra(MediaToTextActivity.EXTRA_AUTO_TRANSLATE, LiveTranslateSettings.recordTranslate(ctx) && !LiveTranslateSettings.anyLanguage(ctx))
            .putExtra(MediaToTextActivity.EXTRA_FOLLOW, followMode)
        if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /** فیلم (با زیرنویس اختیاری) را در استودیوی فیلم، زیرنویس و دوبله باز می‌کند. */
    fun openInStudio(ctx: Context, videoPath: String, srtPath: String?, autoBurn: Boolean = false) {
        val i = Intent(ctx, SubtitleBurnActivity::class.java)
            .putExtra(SubtitleBurnActivity.EXTRA_VIDEO_PATH, videoPath)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!srtPath.isNullOrBlank()) i.putExtra(SubtitleBurnActivity.EXTRA_AUTO_SRT, srtPath)
        // صف یک‌کلیکی: استودیو بعد از بارگذاری فیلم و زیرنویس، با آخرین استایل خودش سوزاندن را در پس‌زمینه شروع می‌کند
        if (autoBurn && videoPath.isNotBlank() && !srtPath.isNullOrBlank()) i.putExtra(SubtitleBurnActivity.EXTRA_AUTO_BURN, true)
        if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }

    /**
     * فیلم را در پلیر زنده باز می‌کند با ترجمه و دوبلهٔ روشن (پردازش جلوتر از پخش)؛
     * از آن‌جا می‌شود «دوبلهٔ ساخته‌شده ← خروجی» را گرفت.
     */
    fun startDub(ctx: Context, path: String, title: String) {
        // فقط حداقل لازم روشن می‌شود؛ بقیهٔ تنظیمات کاربر دست‌نخورده می‌ماند
        TranslateSettings.setPlaceEnabled(ctx, LiveTranslateSettings.PLACE, true)
        LiveTranslateSettings.setAudioEnabled(ctx, true)
        LiveTranslateSettings.setDubEnabled(ctx, true)
        LiveTranslateSettings.setAnyLanguage(ctx, false)
        val i = Intent(ctx, LiveMoviePlayerActivity::class.java)
            .putExtra(LiveMoviePlayerActivity.EXTRA_MODE, LiveMoviePlayerActivity.MODE_FILE)
            .putExtra(LiveMoviePlayerActivity.EXTRA_FILE, path)
            .putExtra(LiveMoviePlayerActivity.EXTRA_TITLE, title)
        if (ctx !is Activity) i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
    }
}
