package com.example.persianfontkeyboard

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/** منوی دسته‌بندی‌شده، کانال‌های مشابه، پربیننده‌ها و باز کردن با پخش‌کنندهٔ دیگر. */
object TvrPlus {
    private fun t(fa: String, en: String) = AppLang.t(fa, en)
    private fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_LONG).show()
    private fun p(c: Context) = c.applicationContext.getSharedPreferences("tvr_plus", Context.MODE_PRIVATE)

    /** شماره‌ها همان شمارهٔ گزینه‌ها در منوی TvRadioActivity هستند. */
    val menuGroups: List<IntArray> = listOf(
        intArrayOf(27, 25, 30, 14, 4, 5),
        intArrayOf(0, 1, 2, 3, 11, 12, 26, 19, 22, 6, 7, 18, 20, 15),
        intArrayOf(16, 10, 23, 24, 29, 28),
        intArrayOf(13, 8, 17, 21, 9)
    )

    fun showMenu(act: AppCompatActivity, labels: Array<String>, run: (Int) -> Unit) {
        val titles = arrayOf(
            t("▶ پخش", "▶ Playback"),
            t("📡 منبع‌ها و لینک‌ها", "📡 Sources and links"),
            t("⭐ علاقه‌مندی‌ها و ابزارها", "⭐ Favorites and tools"),
            t("⚙ تنظیمات و والدین", "⚙ Settings and parental")
        )
        AlertDialog.Builder(act).setTitle(t("منو", "Menu"))
            .setItems(titles) { _, g ->
                val ids = menuGroups[g]
                AlertDialog.Builder(act).setTitle(titles[g])
                    .setItems(Array(ids.size) { labels[ids[it]] }) { _, i -> run(ids[i]) }
                    .setNegativeButton(t("بازگشت", "Back")) { _, _ -> showMenu(act, labels, run) }
                    .showStyled()
            }
            .setNegativeButton(t("بستن", "Close"), null)
            .showStyled()
    }

    private fun visible(c: Context, list: List<StreamItem>): List<StreamItem> =
        TvrMore.filter(c, list).filter { !it.info.adult && !TvrParental.isLocked(c, it) }

    private fun pick(act: AppCompatActivity, title: String, list: List<StreamItem>, empty: String, open: (StreamItem) -> Unit) {
        if (list.isEmpty()) {
            toast(act, empty)
            return
        }
        AlertDialog.Builder(act).setTitle(title)
            .setItems(Array(list.size) { list[it].name }) { _, i -> open(list[i]) }
            .setNegativeButton(t("بستن", "Close"), null)
            .showStyled()
    }

    /** هم‌دسته‌ها؛ اول هم‌کشورها و لینک‌هایی که مرده علامت نخورده‌اند. */
    fun similar(act: AppCompatActivity, item: StreamItem, open: (StreamItem) -> Unit) {
        val list = visible(act, TvrRepo.current)
            .filter { it.key != item.key && it.info.category == item.info.category && TvrHealth.status(act, it.best.url) != TvrHealth.DEAD }
            .sortedByDescending { it.info.country == item.info.country }
            .take(20)
        pick(act, t("📺 کانال‌های مشابه", "📺 Similar channels"), list, t("کانال مشابهی پیدا نشد", "No similar channel found"), open)
    }

    private fun countAdult(c: Context) = p(c).getBoolean("count_adult", false)

    /** کانال‌های ۱۸+ جدا شمرده می‌شوند و فقط اگر کاربر روشن کرده باشد. */
    fun countPlay(c: Context, item: StreamItem) {
        if (item.info.adult && !countAdult(c)) return
        val key = (if (item.info.adult) "a:" else "n:") + item.key
        p(c).edit().putInt(key, p(c).getInt(key, 0) + 1).apply()
    }

    private fun plays(c: Context, item: StreamItem) = p(c).getInt((if (item.info.adult) "a:" else "n:") + item.key, 0)

    private fun setCountAdult(c: Context, on: Boolean) {
        val e = p(c).edit().putBoolean("count_adult", on)
        // خاموش‌کردن، سابقهٔ ۱۸+ را هم پاک می‌کند
        if (!on) for (k in p(c).all.keys) if (k.startsWith("a:")) e.remove(k)
        e.apply()
    }

    fun mostWatched(act: AppCompatActivity, all: List<StreamItem>, open: (StreamItem) -> Unit) {
        val adultAllowed = !TvrMore.kids(act) && TvrParental.adultEnabled(act)
        val counted = TvrMore.filter(act, all).filter { plays(act, it) > 0 && (!it.info.adult || (adultAllowed && countAdult(act))) }
        val list = counted.filter { !TvrParental.isLocked(act, it) }.sortedByDescending { plays(act, it) }.take(20)
        val b = AlertDialog.Builder(act)
            .setTitle(t("🔥 پربیننده‌های من", "🔥 My most watched"))
            .setNegativeButton(t("بستن", "Close"), null)
        if (list.isEmpty()) b.setMessage(t("هنوز آماری نیست", "Nothing yet"))
        else b.setItems(Array(list.size) { list[it].name }) { _, i -> open(list[i]) }
        if (adultAllowed) {
            val on = countAdult(act)
            b.setNeutralButton(if (on) t("شمارش ۱۸+: روشن", "Count 18+: on") else t("شمارش ۱۸+: خاموش", "Count 18+: off")) { _, _ ->
                if (on) {
                    setCountAdult(act, false)
                    mostWatched(act, all, open)
                } else TvrParental.unlock(act) {
                    setCountAdult(act, true)
                    mostWatched(act, all, open)
                }
            }
            if (on && counted.any { TvrParental.isLocked(act, it) }) {
                b.setPositiveButton(t("🔓 نمایش ۱۸+", "🔓 Show 18+")) { _, _ ->
                    TvrParental.unlock(act) { mostWatched(act, all, open) }
                }
            }
        }
        b.showStyled()
    }

    fun openExternal(act: AppCompatActivity, item: StreamItem) {
        if (TvrParental.isLocked(act, item)) {
            TvrParental.unlock(act) { openExternal(act, item) }
            return
        }
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(item.best.url), "video/*")
        try {
            act.startActivity(Intent.createChooser(i, t("باز کردن با", "Open with")))
        } catch (_: Exception) {
            toast(act, t("پخش‌کنندهٔ دیگری پیدا نشد", "No other player found"))
        }
    }
}
