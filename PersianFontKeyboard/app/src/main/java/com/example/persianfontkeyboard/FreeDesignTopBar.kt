package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * نوار بالای «طراحی آزاد» با آیکون‌های پویا.
 *
 * - به‌جای اینکه همهٔ آیکون‌ها با اندازهٔ ثابت کنار هم بنشینند (و روی گوشی‌های باریک یا حالت افقی/صفحهٔ تقسیم‌شده
 *   از صفحه بیرون بزنند)، فقط آن‌قدر آیکون نشان داده می‌شود که در پهنای نوار جا شود.
 * - آیکون‌های کم‌اولویت‌تر که جا نمی‌شوند، به منوی «گزینه‌ها» (دکمهٔ ⋯) می‌روند و از همان‌جا قابل استفاده‌اند.
 * - کاربر می‌تواند از «چیدمان نوار بالا» آیکون‌هایی را که نمی‌خواهد در نوار باشند به منو بفرستد.
 *
 * دکمهٔ بازگشت و دکمهٔ ⋯ همیشه در نوار می‌مانند.
 */
class FreeDesignTopBar(
    private val activity: Activity,
    private val bar: LinearLayout,
    private val title: TextView,
    private val prefsName: String
) {
    class Item(
        val id: String,
        val label: String,
        val view: View,
        /** هرچه بزرگ‌تر، دیرتر به منو می‌رود. */
        val priority: Int,
        /** آیا در حالت فعلی صفحه اصلاً معنا دارد (مثلاً «ارسال دست‌خط» فقط در حالت دست‌خط)؟ */
        val available: () -> Boolean = { true }
    )

    private val items = ArrayList<Item>()
    private var overflowCache: List<Item> = emptyList()
    private val density = activity.resources.displayMetrics.density

    private fun dp(v: Int) = (v * density).toInt()

    init {
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        // با هر تغییر پهنا (چرخش، صفحهٔ تقسیم‌شده، تغییر اندازهٔ پنجره) چیدمان دوباره حساب می‌شود
        bar.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            if (r - l != or - ol) bar.post { relayout() }
        }
    }

    fun add(item: Item): FreeDesignTopBar {
        items += item
        return this
    }

    private fun userHidden(): Set<String> =
        activity.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
            .getStringSet(KEY_HIDDEN, emptySet()) ?: emptySet()

    /** آیتم‌هایی که الان در نوار جا ندارند یا کاربر آن‌ها را به منو فرستاده است. */
    fun overflowItems(): List<Item> = overflowCache

    fun refresh() {
        bar.post { relayout() }
    }

    fun relayout() {
        val width = bar.width
        if (width <= 0) return

        val hidden = userHidden()
        val usable = items.filter { it.available() }

        // جای عنوان: به اندازهٔ متن، ولی نه بیشتر از سقف (که با «…» کوتاه می‌شود)
        val titleMax = minOf(dp(130), width / 4)
        val natural = title.paint.measureText(title.text.toString()).toInt() + title.paddingStart + title.paddingEnd
        title.maxWidth = titleMax
        val titleReserve = minOf(natural, titleMax)

        val fixed = dp(40) * 2 // دکمهٔ بازگشت و دکمهٔ ⋯
        val avail = width - bar.paddingStart - bar.paddingEnd - fixed - titleReserve
        val slots = (avail / dp(40)).coerceAtLeast(0)

        val candidates = usable.filter { it.id !in hidden }.sortedByDescending { it.priority }
        val shown = candidates.take(slots).toSet()

        items.forEach { it.view.visibility = if (it in shown) View.VISIBLE else View.GONE }
        overflowCache = usable.filter { it !in shown }
    }

    /** پنجرهٔ انتخاب اینکه کدام آیکون‌ها در نوار بمانند. */
    fun showCustomizeDialog() {
        val list = items.filter { it.available() }
        val hidden = userHidden().toMutableSet()
        val checked = BooleanArray(list.size) { list[it].id !in hidden }
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("چیدمان نوار بالا", "Top bar layout"))
            .setMultiChoiceItems(list.map { it.label }.toTypedArray(), checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val newHidden = HashSet(hidden)
                list.forEachIndexed { i, it ->
                    if (checked[i]) newHidden.remove(it.id) else newHidden.add(it.id)
                }
                activity.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    .edit().putStringSet(KEY_HIDDEN, newHidden).apply()
                relayout()
            }
            .setNeutralButton(AppLang.t("همه در نوار", "All in the bar")) { _, _ ->
                val newHidden = HashSet(hidden)
                list.forEach { newHidden.remove(it.id) }
                activity.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                    .edit().putStringSet(KEY_HIDDEN, newHidden).apply()
                relayout()
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .show()
    }

    companion object {
        private const val KEY_HIDDEN = "top_bar_hidden_items"
    }
}
