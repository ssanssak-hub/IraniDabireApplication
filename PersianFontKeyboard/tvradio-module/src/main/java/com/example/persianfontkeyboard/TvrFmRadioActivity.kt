package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.tvradio.TvRadioModule

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject

/**
 * «رادیو آفلاین»: موج FM با خود گوشی و بدون اینترنت.
 *
 * اندروید به برنامه‌های غیرسیستمی اجازهٔ کار با گیرندهٔ FM را نمی‌دهد (نه تنظیم موج، نه جستجوی ایستگاه)،
 * پس این صفحه برنامهٔ «رادیو FM» سازندهٔ گوشی را باز می‌کند و دفترچهٔ موج‌های کاربر را نگه می‌دارد.
 */
class TvrFmRadioActivity : AppCompatActivity() {

    private class Station(val name: String, val mhz: String)

    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        buildUi()
        refresh()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    private fun num(s: String) = if (AppLang.isEnglish) s else TehranTime.faDigits(s)
    private fun attrColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private fun text(parent: LinearLayout, s: String, size: Float = 13f) = parent.addView(TextView(this).apply {
        text = s
        textSize = size
        setTextColor(attrColor(TvRadioModule.res(this@TvrFmRadioActivity, "attr", "appText"), Color.BLACK))
        setPadding(0, dp(6), 0, dp(6))
    })

    private fun button(parent: LinearLayout, s: String, onClick: () -> Unit) = parent.addView(
        Button(this).apply { text = s; isAllCaps = false; setOnClickListener { onClick() } },
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    )

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(28)) }
        text(root, AppLang.t("📴 رادیو آفلاین (موج FM گوشی)", "📴 Offline radio (the phone's FM)"), 18f)
        text(root, AppLang.t(
            "پخش بدون اینترنت با برنامهٔ «رادیو FM» خود گوشی انجام می‌شود. اندروید به برنامه‌های دیگر اجازه نمی‌دهد موج را تنظیم یا ایستگاه‌ها را جستجو کنند.\n\n" +
                "دربارهٔ هندزفری: در بیشتر گوشی‌ها سیم هندزفری همان آنتن رادیو است و بدون آن موجی دریافت نمی‌شود. فقط گوشی‌هایی که آنتن داخلی دارند بدون هندزفری کار می‌کنند. " +
                "گوشی‌ای که اصلاً گیرندهٔ FM ندارد، با هیچ برنامه‌ای موج نمی‌گیرد؛ در آن صورت از دستهٔ «رادیو» (اینترنتی) استفاده کنید که هندزفری نمی‌خواهد.",
            "Offline playback uses the phone's own FM radio app. Android doesn't let other apps tune or scan.\n\n" +
                "Headphones: on most phones the headphone wire is the FM antenna. Only phones with a built-in antenna work without it. " +
                "A phone with no FM receiver can't get FM with any app; use the online Radio category instead."
        ))
        button(root, AppLang.t("📻 باز کردن رادیوی گوشی (جستجوی موج‌ها)", "📻 Open the phone's radio (scan stations)")) { openFmApp() }
        text(root, AppLang.t("ایستگاه‌های من (برای کپی موج، روی آن بزنید؛ برای حذف، نگه دارید)", "My stations (tap to copy; long-press to delete)"), 15f)
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        button(root, AppLang.t("➕ افزودن ایستگاه", "➕ Add a station")) { addDialog() }
        button(root, AppLang.t("➕ افزودن موج‌های تهران", "➕ Add the Tehran frequencies")) {
            val old = load()
            save(old + TEHRAN.filter { t -> old.none { it.name == t.name } })
            refresh()
            toast(AppLang.t("موج‌ها برای تهران است (منبع: ویکی‌پدیا)؛ در شهرهای دیگر ممکن است فرق کند.", "These are Tehran frequencies (from Wikipedia); other cities may differ."))
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            setBackgroundColor(attrColor(TvRadioModule.res(this@TvrFmRadioActivity, "attr", "appBackground"), Color.WHITE))
            addView(root)
        })
    }

    private fun refresh() {
        listBox.removeAllViews()
        val list = load().sortedBy { it.mhz.toFloatOrNull() ?: 0f }
        if (list.isEmpty()) text(listBox, AppLang.t("هنوز ایستگاهی ذخیره نشده.", "No saved stations yet."))
        for (s in list) {
            val label = num(s.mhz) + " FM — " + s.name
            listBox.addView(Button(this).apply {
                text = label
                isAllCaps = false
                setOnClickListener {
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("fm", s.mhz))
                    toast(AppLang.t("موج ${num(s.mhz)} کپی شد", "${s.mhz} copied"))
                }
                setOnLongClickListener {
                    AlertDialog.Builder(this@TvrFmRadioActivity).setTitle(label)
                        .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                            save(load().filterNot { it.name == s.name && it.mhz == s.mhz })
                            refresh()
                        }
                        .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
                    true
                }
            })
        }
    }

    private fun addDialog() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val name = EditText(this).apply { hint = AppLang.t("نام ایستگاه", "Station name"); setSingleLine(true) }
        val freq = EditText(this).apply {
            hint = AppLang.t("موج (مثلاً 90.0)", "Frequency (e.g. 90.0)")
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }
        box.addView(name)
        box.addView(freq)
        AlertDialog.Builder(this).setTitle(AppLang.t("افزودن ایستگاه", "Add a station")).setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val f = freq.text.toString().trim().toFloatOrNull()
                val n = name.text.toString().trim()
                if (n.isEmpty() || f == null || f < 76f || f > 108f) toast(AppLang.t("نام و موجی بین ۷۶ تا ۱۰۸ وارد کنید", "Enter a name and a frequency from 76 to 108"))
                else { save(load() + Station(n, f.toString())); refresh() }
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
    }

    // ------------------------------------------------------------------ برنامهٔ رادیوی گوشی

    private fun openFmApp() {
        val pm = packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0).filter {
            val p = it.activityInfo.packageName
            p != packageName && FM_PACKAGE.containsMatchIn(p)
        }.distinctBy { it.activityInfo.packageName }
        fun start(pkg: String) {
            try {
                startActivity(pm.getLaunchIntentForPackage(pkg)!!)
            } catch (_: Exception) {
                toast(AppLang.t("باز کردن برنامه ممکن نشد", "Couldn't open the app"))
            }
        }
        when {
            apps.isEmpty() -> AlertDialog.Builder(this)
                .setMessage(AppLang.t(
                    "برنامهٔ رادیو FM روی این گوشی پیدا نشد. احتمالاً گوشی گیرندهٔ FM ندارد یا سازنده آن را غیرفعال کرده است. اگر برنامهٔ رادیو دارید، آن را دستی باز کنید.",
                    "No FM radio app was found. This phone probably has no FM receiver, or the maker disabled it. If you do have one, open it manually."
                ))
                .setPositiveButton(AppLang.t("باشه", "OK"), null).showStyled()
            apps.size == 1 -> start(apps[0].activityInfo.packageName)
            else -> AlertDialog.Builder(this)
                .setItems(apps.map { it.loadLabel(pm).toString() }.toTypedArray()) { _, i -> start(apps[i].activityInfo.packageName) }
                .showStyled()
        }
    }

    // ------------------------------------------------------------------ ذخیره

    private fun prefs() = getSharedPreferences("fm_radio", Context.MODE_PRIVATE)

    private fun load(): List<Station> = try {
        val a = JSONArray(prefs().getString("stations", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Station(o.getString("n"), o.getString("f")) } }
    } catch (_: Exception) {
        emptyList()
    }

    private fun save(list: List<Station>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("n", it.name).put("f", it.mhz)) }
        prefs().edit().putString("stations", a.toString()).apply()
    }

    private companion object {
        /** بستهٔ برنامه‌های رادیو FM سازنده‌ها (com.android.fmradio، com.miui.fm، com.sec.android.app.fm و …) */
        val FM_PACKAGE = Regex("""(?i)fm_?radio|fmplayer|\.fm$|\.fm\.|\.app\.fm""")

        val TEHRAN = listOf(
            "رادیو جوان" to "88.0", "رادیو ایران" to "90.0", "رادیو ورزش" to "92.0", "رادیو آوا" to "93.5",
            "رادیو تهران" to "94.0", "رادیو معارف" to "96.0", "رادیو اقتصاد" to "98.0", "رادیو قرآن" to "100.0",
            "رادیو سلامت" to "102.0", "رادیو گفتگو" to "103.5", "رادیو پیام" to "104.0", "رادیو صبا" to "105.5",
            "رادیو فرهنگ" to "106.0", "رادیو نمایش" to "107.5"
        ).map { Station(it.first, it.second) }
    }
}
