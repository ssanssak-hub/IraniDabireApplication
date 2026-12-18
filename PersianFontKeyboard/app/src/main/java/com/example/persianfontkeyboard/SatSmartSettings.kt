package com.example.persianfontkeyboard

import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * کلیدهای روشن/خاموش امکانات هوشمند «تماشای آنلاین شبکه‌های ماهواره‌ای».
 * همه به‌جز «فهرست سالم» پیش‌فرض روشن‌اند؛ «فهرست سالم» با تنظیم اولیه‌اش (SatHealthyList) روشن می‌شود.
 */
object SatSmartSettings {
    private const val PREFS = "sat_smart"

    private fun p(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** بعد از هر به‌روزرسانی فهرست، لینک‌های علاقه‌مندی‌ها بی‌صدا آزموده می‌شوند و کانال خراب نشان ⚠ می‌گیرد. */
    fun autoFavCheck(c: Context): Boolean = p(c).getBoolean("auto_fav_check", true)
    fun setAutoFavCheck(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_fav_check", v).apply()

    /** هنگام باز کردن کانالِ چندلینکی، سالم‌ترین و سریع‌ترین لینک اول پخش شود. */
    fun bestLink(c: Context): Boolean = p(c).getBoolean("best_link", true)
    fun setBestLink(c: Context, v: Boolean) = p(c).edit().putBoolean("best_link", v).apply()

    /** حالت «شبیه تلویزیون»: شماره‌گیری، کشیدن بالا/پایین برای صدا و روشنایی، دوبار ضربه برای ±۱۰ ثانیه. */
    fun tvMode(c: Context): Boolean = p(c).getBoolean("tv_mode", true)
    fun setTvMode(c: Context, v: Boolean) = p(c).edit().putBoolean("tv_mode", v).apply()

    /** زیرنویس زندهٔ ساخته‌شده هنگام ضبط، کنار فیلم ضبط‌شده ذخیره شود. */
    fun saveLiveSubs(c: Context): Boolean = p(c).getBoolean("save_live_subs", true)
    fun setSaveLiveSubs(c: Context, v: Boolean) = p(c).edit().putBoolean("save_live_subs", v).apply()

    /** پس از هر به‌روزرسانی، فایل M3U «کانال‌های سالم من» دوباره نوشته شود. */
    fun healthyAuto(c: Context): Boolean = p(c).getBoolean("healthy_auto", false)
    fun setHealthyAuto(c: Context, v: Boolean) = p(c).edit().putBoolean("healthy_auto", v).apply()

    /** هنگام «به‌روزرسانی لینک کانال‌ها»، تازه‌ترین لینک‌ها از مخزن‌های به‌روز گیت‌هاب و هاگینگ‌فیس هم جمع شوند. */
    fun autoDiscover(c: Context): Boolean = p(c).getBoolean("auto_discover", true)
    fun setAutoDiscover(c: Context, v: Boolean) = p(c).edit().putBoolean("auto_discover", v).apply()

    /**
     * کانالی که هم لینک HLS دارد و هم لینک دیگر (مثل DASH)، اول با HLS امتحان شود؛ ترجمه و دوبلهٔ زنده فقط روی HLS کار می‌کند.
     * هم هنگام شروع پخش و هم در «لینک بعدی» اعمال می‌شود؛ انتخاب دستیِ کاربر از «لینک دیگر» همیشه محترم است.
     */
    fun preferHls(c: Context): Boolean = p(c).getBoolean("prefer_hls", true)
    fun setPreferHls(c: Context, v: Boolean) = p(c).edit().putBoolean("prefer_hls", v).apply()

    /** پیش‌فرض زمان یادآور برنامه: چند دقیقه پیش از شروع. */
    fun reminderLeadMin(c: Context): Int = p(c).getInt("reminder_lead", 5).coerceIn(0, 120)
    fun setReminderLeadMin(c: Context, v: Int) = p(c).edit().putInt("reminder_lead", v.coerceIn(0, 120)).apply()

    /** پنجرهٔ تنظیمات هوشمند. [onChanged] پس از ذخیره صدا زده می‌شود. */
    fun showDialog(act: AppCompatActivity, onChanged: () -> Unit = {}) {
        val labels = arrayOf(
            AppLang.t("🩺 بررسی بی‌صدای سلامت علاقه‌مندی‌ها بعد از هر به‌روزرسانی (نشان ⚠ برای کانال خراب)", "🩺 Silently test favorites after each update (⚠ mark for broken channels)"),
            AppLang.t("⚡ پخش خودکار از بهترین لینک هنگام باز کردن کانال", "⚡ Auto-play from the best link when opening a channel"),
            AppLang.t("📺 حالت شبیه تلویزیون (شماره‌گیری، صدا/روشنایی با کشیدن، ±۱۰ ثانیه با دوبار ضربه)", "📺 TV-like mode (number entry, volume/brightness swipes, ±10 s double-tap)"),
            AppLang.t("💬 ذخیرهٔ خودکار زیرنویس زنده هنگام ضبط", "💬 Auto-save live subtitles while recording"),
            AppLang.t("🔗 نوشتن خودکار فایل «کانال‌های سالم من» بعد از هر به‌روزرسانی", "🔗 Rewrite the “My healthy channels” file after each update"),
            AppLang.t("🌍 جمع‌آوری خودکار تازه‌ترین لینک‌ها از گیت‌هاب و هاگینگ‌فیس هنگام به‌روزرسانی", "🌍 Auto-collect the newest links from GitHub and Hugging Face when updating"),
            AppLang.t("🌐 اگر کانال لینک HLS هم دارد، اول آن امتحان شود (ترجمه و دوبلهٔ زنده فقط روی HLS کار می‌کند)", "🌐 Try the HLS link first when a channel has one (live translation & dubbing only work on HLS)")
        )
        val checked = booleanArrayOf(autoFavCheck(act), bestLink(act), tvMode(act), saveLiveSubs(act), healthyAuto(act), autoDiscover(act), preferHls(act))
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("⚙ امکانات هوشمند ماهواره‌ای", "⚙ Smart satellite features"))
            .setMultiChoiceItems(labels, checked) { _, i, on -> checked[i] = on }
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                setAutoFavCheck(act, checked[0])
                setBestLink(act, checked[1])
                setTvMode(act, checked[2])
                setSaveLiveSubs(act, checked[3])
                setHealthyAuto(act, checked[4])
                setAutoDiscover(act, checked[5])
                setPreferHls(act, checked[6])
                onChanged()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }
}
