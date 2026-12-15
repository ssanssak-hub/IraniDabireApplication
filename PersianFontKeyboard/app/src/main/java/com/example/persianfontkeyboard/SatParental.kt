package com.example.persianfontkeyboard

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.example.persianfontkeyboard.security.PinDialogs
import com.example.persianfontkeyboard.security.PinStore

/**
 * قفل والدین برای «تماشای آنلاین شبکه‌های ماهواره‌ای».
 *
 * دسته‌هایی که کاربر انتخاب می‌کند (مثلاً «کودک» یا «اخبار») فقط با «رمز برنامه» (همان رمز بخش امنیت) باز می‌شوند.
 * بعد از وارد کردن رمز درست، ۱۰ دقیقه برای همهٔ دسته‌های قفل‌شده باز می‌ماند.
 * رمز و محدودیت‌های اشتباه‌زدن را همان [PinStore] مدیریت می‌کند؛ این‌جا رمز جداگانه‌ای ذخیره نمی‌شود.
 */
object SatParental {

    private const val PREFS = "sat_parental"
    private const val SESSION_MS = 10L * 60_000L

    @Volatile private var unlockedAt = 0L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun lockedCategories(ctx: Context): Set<String> = prefs(ctx).getStringSet("cats", emptySet())!!.toSet()

    private fun setLocked(ctx: Context, ids: Set<String>) = prefs(ctx).edit().putStringSet("cats", ids).apply()

    private fun sessionOpen() = System.currentTimeMillis() - unlockedAt < SESSION_MS

    /** آیا این کانال الان پشت قفل است؟ */
    fun isLocked(ctx: Context, item: SatItem): Boolean =
        item.info.category.id in lockedCategories(ctx) && !sessionOpen()

    /** رمز را می‌پرسد و در صورت درست‌بودن [onOk] را اجرا می‌کند. اگر رمز برنامه ساخته نشده، اول ساخته می‌شود. */
    fun unlock(act: AppCompatActivity, onOk: () -> Unit) {
        if (!PinStore.hasPin(act)) {
            Toast.makeText(
                act,
                AppLang.t("برای قفل والدین اول یک رمز برنامه بسازید.", "Create an app PIN first for the parental lock."),
                Toast.LENGTH_LONG
            ).show()
            PinDialogs.setNewPin(act) { if (PinStore.hasPin(act)) { unlockedAt = System.currentTimeMillis(); onOk() } }
            return
        }
        PinDialogs.askCurrentPin(act) {
            unlockedAt = System.currentTimeMillis()
            onOk()
        }
    }

    /** پنجرهٔ انتخاب دسته‌های قفل‌شده؛ تغییر وقتی قفلی فعال است رمز می‌خواهد. */
    fun showSettings(act: AppCompatActivity, onChanged: () -> Unit) {
        val cats = SatCategory.values().filter { it != SatCategory.OTHER }
        val before = lockedCategories(act)
        val checked = BooleanArray(cats.size) { cats[it].id in before }
        val show = {
            AlertDialog.Builder(act)
                .setTitle(AppLang.t("🔒 قفل والدین", "🔒 Parental lock"))
                .setMultiChoiceItems(
                    cats.map { it.icon + " " + it.title(AppLang.isEnglish) }.toTypedArray(), checked
                ) { _, i, v -> checked[i] = v }
                .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                    val ids = cats.filterIndexed { i, _ -> checked[i] }.map { it.id }.toSet()
                    if (ids.isNotEmpty() && !PinStore.hasPin(act)) {
                        unlock(act) { setLocked(act, ids); onChanged() }
                    } else {
                        setLocked(act, ids)
                        onChanged()
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled()
        }
        // وقتی از قبل قفلی هست، تغییرش با رمز است (تا کودک نتواند قفل را بردارد)
        if (before.isNotEmpty() && !sessionOpen()) unlock(act) { show() } else show()
    }
}
