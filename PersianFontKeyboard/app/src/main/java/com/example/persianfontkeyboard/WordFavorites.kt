package com.example.persianfontkeyboard

import android.content.Context

/**
 * واژه‌های ستاره‌دار (علاقه‌مندی‌ها) در «واژگان کاربردی» و «کارت‌های مرور».
 * کلید هر واژه همان [CommonWord.key] است و برای هر دبیره جدا ذخیره می‌شود.
 *
 * در فایل «converter_prefs» ذخیره می‌شود تا در پشتیبان‌گیری ([BackupManager]) هم بیاید.
 */
object WordFavorites {

    private const val PREFS = "converter_prefs"

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun prefKey(script: AncientScript) = "word_fav_${script.name}"

    /** مجموعهٔ کلید واژه‌های ستاره‌دارِ یک دبیره. */
    fun get(context: Context, script: AncientScript): Set<String> =
        HashSet(prefs(context).getStringSet(prefKey(script), emptySet()) ?: emptySet())

    /**
     * وضعیت ستارهٔ واژه را برعکس می‌کند.
     * @return true اگر اکنون ستاره‌دار است، false اگر حذف شد.
     */
    fun toggle(context: Context, word: CommonWord): Boolean {
        val set = HashSet(get(context, word.script))
        val nowFav = if (set.contains(word.key)) {
            set.remove(word.key)
            false
        } else {
            set.add(word.key)
            true
        }
        prefs(context).edit().putStringSet(prefKey(word.script), set).apply()
        return nowFav
    }
}
