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

    /** پنجرهٔ «ضبط ذخیره شد» با چند انتخاب؛ گزینهٔ پیش‌فرضِ تنظیمات علامت می‌خورد. */
    fun showDialog(act: Activity, file: File) {
        if (act.isFinishing) return
        val def = LiveTranslateSettings.recordAfter(act)
        fun mark(mode: Int, text: String) = (if (def == mode) "✓ " else "") + text
        val labels = arrayOf(
            mark(LiveTranslateSettings.REC_NONE, AppLang.t("📁 فقط ذخیره (بعداً در استودیو یا پخش زنده باز می‌شود)", "📁 Just keep it (open later in the studio or live player)")),
            mark(LiveTranslateSettings.REC_SUBTITLE, AppLang.t("💬 ساخت زیرنویس (و ترجمه)", "💬 Make subtitles (and translate)")),
            mark(LiveTranslateSettings.REC_DUB, AppLang.t("🎙 دوبله", "🎙 Dubbing")),
            mark(LiveTranslateSettings.REC_BOTH, AppLang.t("🎬 هر دو: زیرنویس و دوبله", "🎬 Both: subtitles and dubbing"))
        )
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("ضبط ذخیره شد", "Recording saved"))
            .setMessage(file.name + "\n" + MovieFormat.bytes(file.length(), AppLang.isPersian))
            .setItems(labels) { _, which -> run(act, file, which) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    /** [mode] یکی از `LiveTranslateSettings.REC_*`. */
    fun run(ctx: Context, file: File, mode: Int) {
        when (mode) {
            LiveTranslateSettings.REC_SUBTITLE, LiveTranslateSettings.REC_BOTH -> startSubtitleJob(ctx, file.absolutePath, file.name, mode)
            LiveTranslateSettings.REC_DUB -> startDub(ctx, file.absolutePath, file.nameWithoutExtension)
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
    fun openInStudio(ctx: Context, videoPath: String, srtPath: String?) {
        val i = Intent(ctx, SubtitleBurnActivity::class.java)
            .putExtra(SubtitleBurnActivity.EXTRA_VIDEO_PATH, videoPath)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!srtPath.isNullOrBlank()) i.putExtra(SubtitleBurnActivity.EXTRA_AUTO_SRT, srtPath)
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
