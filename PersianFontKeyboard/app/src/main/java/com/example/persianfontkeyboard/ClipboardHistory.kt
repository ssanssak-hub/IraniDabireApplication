package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject

/**
 * تاریخچهٔ کلیپ‌بورد برای کیبورد داخل برنامه.
 *
 * - متن‌هایی که با کپی/برش/چسباندن داخل برنامه (یا هنگام باز کردن تاریخچه) در کلیپ‌بورد سیستم
 *   هستند ذخیره می‌شوند. اندروید اجازهٔ شنود کلیپ‌بورد در پس‌زمینه را نمی‌دهد.
 * - هر مورد را می‌شود سنجاق کرد (با پاک‌کردن «همه» پاک نمی‌شود و جا نمی‌بَرَد از سقف تعداد).
 * - عمداً در پشتیبان‌گیری نیست، چون ممکن است رمز یا اطلاعات خصوصی در کلیپ‌بورد بوده باشد.
 */
object ClipboardHistory {

    private const val PREFS = "clipboard_history_prefs"
    private const val KEY = "items"
    const val MAX_UNPINNED = 30
    private const val MAX_LENGTH = 20000

    class Item(val text: String, val pinned: Boolean, val time: Long)

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun load(c: Context): MutableList<Item> {
        val raw = prefs(c).getString(KEY, null) ?: return mutableListOf()
        val list = mutableListOf<Item>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val t = o.optString("t")
                if (t.isNotEmpty()) list.add(Item(t, o.optBoolean("p"), o.optLong("d")))
            }
        } catch (_: Exception) {
        }
        return list
    }

    private fun save(c: Context, list: List<Item>) {
        val arr = JSONArray()
        for (i in list) arr.put(JSONObject().put("t", i.text).put("p", i.pinned).put("d", i.time))
        prefs(c).edit().putString(KEY, arr.toString()).apply()
    }

    /** مورد سنجاق‌شده‌ها اول، بعد تازه‌ترین‌ها. */
    fun sorted(c: Context): List<Item> =
        load(c).sortedWith(compareByDescending<Item> { it.pinned }.thenByDescending { it.time })

    /** متن را ثبت می‌کند؛ اگر قبلاً بوده بالا می‌آید و وضعیت سنجاقش حفظ می‌شود. */
    @Synchronized
    fun record(c: Context, text: String?) {
        val t = text?.takeIf { it.isNotBlank() }?.take(MAX_LENGTH) ?: return
        val list = load(c)
        val old = list.firstOrNull { it.text == t }
        list.removeAll { it.text == t }
        list.add(Item(t, old?.pinned ?: false, System.currentTimeMillis()))
        val unpinned = list.filter { !it.pinned }.sortedByDescending { it.time }
        if (unpinned.size > MAX_UNPINNED) {
            val drop = unpinned.drop(MAX_UNPINNED).toSet()
            list.removeAll { it in drop }
        }
        save(c, list)
    }

    /** متن فعلی کلیپ‌بورد سیستم را (اگر متنی است) در تاریخچه می‌گذارد. */
    fun recordCurrent(c: Context) {
        try {
            record(c, EditActions.clipboardText(c))
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun togglePin(c: Context, text: String) {
        val list = load(c)
        val i = list.indexOfFirst { it.text == text }
        if (i < 0) return
        list[i] = Item(list[i].text, !list[i].pinned, list[i].time)
        save(c, list)
    }

    @Synchronized
    fun remove(c: Context, text: String) {
        val list = load(c)
        list.removeAll { it.text == text }
        save(c, list)
    }

    /** همه را پاک می‌کند، جز سنجاق‌شده‌ها. */
    @Synchronized
    fun clearUnpinned(c: Context) {
        val list = load(c)
        list.removeAll { !it.pinned }
        save(c, list)
    }

    /**
     * پنجرهٔ تاریخچه. با لمس یک مورد، [onPick] با همان متن صدا زده می‌شود
     * (درج در کادر متن کار صدازننده است).
     */
    fun showDialog(context: Context, onPick: (String) -> Unit) {
        recordCurrent(context)

        val dp = { v: Int -> (v * context.resources.displayMetrics.density).toInt() }
        val textColor = TextColorManager.getColor(context)
        val surface = ThemeManager.themeColor(context, R.attr.appSurface)

        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val scroll = ScrollView(context).apply { addView(list) }
        var dialog: AlertDialog? = null

        fun rebuild() {
            list.removeAllViews()
            val items = sorted(context)
            if (items.isEmpty()) {
                list.addView(TextView(context).apply {
                    text = AppLang.t("تاریخچه خالی است. هر متنی را که در برنامه کپی یا برش کنید اینجا می‌آید.", "The history is empty. Any text you copy or cut in the app appears here.")
                    setTextColor(textColor)
                    textSize = 13f
                    gravity = Gravity.CENTER
                    textDirection = AppLang.textDirection
                    setPadding(dp(12), dp(24), dp(12), dp(24))
                })
                return
            }
            for (item in items) {
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setBackgroundColor(surface)
                    setPadding(dp(10), dp(8), dp(4), dp(8))
                }
                row.addView(
                    TextView(context).apply {
                        text = item.text
                        setTextColor(textColor)
                        textSize = 13.5f
                        maxLines = 3
                        ellipsize = android.text.TextUtils.TruncateAt.END
                        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
                        setOnClickListener {
                            dialog?.dismiss()
                            onPick(item.text)
                        }
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                row.addView(
                    TextView(context).apply {
                        text = if (item.pinned) "📌" else "📍"
                        alpha = if (item.pinned) 1f else 0.45f
                        textSize = 17f
                        gravity = Gravity.CENTER
                        contentDescription = if (item.pinned) AppLang.t("برداشتن سنجاق", "Unpin") else AppLang.t("سنجاق کردن", "Pin")
                        setOnClickListener { togglePin(context, item.text); rebuild() }
                    },
                    LinearLayout.LayoutParams(dp(40), dp(40))
                )
                row.addView(
                    TextView(context).apply {
                        text = "✕"
                        setTextColor(textColor)
                        alpha = 0.7f
                        textSize = 16f
                        setTypeface(Typeface.DEFAULT_BOLD)
                        gravity = Gravity.CENTER
                        contentDescription = AppLang.t("حذف", "Delete")
                        setOnClickListener { remove(context, item.text); rebuild() }
                    },
                    LinearLayout.LayoutParams(dp(40), dp(40))
                )
                list.addView(
                    row,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6) }
                )
            }
        }
        rebuild()

        dialog = AlertDialog.Builder(context)
            .setTitle(AppLang.t("تاریخچهٔ کلیپ‌بورد", "Clipboard history"))
            .setView(scroll)
            .setPositiveButton(AppLang.t("بستن", "Close"), null)
            .setNeutralButton(AppLang.t("پاک کردن همه", "Clear all")) { _, _ ->
                clearUnpinned(context)
                Toast.makeText(context, AppLang.t("پاک شد (سنجاق‌شده‌ها می‌مانند)", "Cleared (pinned items stay)"), Toast.LENGTH_SHORT).show()
            }
            .showPersian()
    }

    /** برای وقتی که فقط می‌خواهیم متنی را در یک EditText بگذاریم. */
    fun insertInto(e: EditText, text: String) = EditActions.insert(e, text)
}
