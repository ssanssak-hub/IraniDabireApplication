package com.example.persianfontkeyboard

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * «دانلود و به‌روزرسانی فونت»: فهرست فونت‌های مخزن، دانلود یک/چند/همهٔ آن‌ها، بررسی و نصب نسخهٔ جدید،
 * انتخاب به‌عنوان فونت پیش‌فرض، حذف فونت دانلودشده، و تنظیم اعلان / دانلود خودکار برای هر فونت یا همه.
 *
 * فونت‌های دانلودشده رمزنگاری ذخیره می‌شوند (SecureFontStore)؛ فونت‌های همراه برنامه قابل حذف نیستند.
 */
class FontDownloadActivity : AppCompatActivity() {

    companion object {
        /** true: انتخاب «فونت پیش‌فرض برنامه»؛ false: فقط فونت استودیوهای عکس/فیلم. */
        const val EXTRA_FOR_APP = "for_app"
        /** در نتیجهٔ Activity: نام فونتی که اکنون انتخاب است (بعد از هر تغییر). */
        const val EXTRA_SELECTED = "selected_font"
        /** true وقتی کاربر خودش یک فونت را به‌عنوان پیش‌فرض انتخاب کرده است. */
        const val EXTRA_PICKED = "picked"
        private const val REQ_NOTIF = 9031
        private val GREEN = Color.parseColor("#2E7D32")
        private val ORANGE = Color.parseColor("#EF6C00")
        private val GRAY = Color.parseColor("#757575")
    }

    private class Row(
        val name: String,
        val remote: FontRemote.RemoteFont?,
        val local: FontUpdateManager.LocalInfo?,
        val status: FontUpdateManager.Status
    )

    private var forApp = true
    private var rows: List<Row> = emptyList()
    private var catalog: List<FontRemote.RemoteFont> = emptyList()
    private val checked = HashSet<String>()
    private var busy = false

    private lateinit var adapter: RowAdapter
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var lastCheckText: TextView
    private lateinit var btnSelected: Button
    private lateinit var btnAll: Button
    private lateinit var btnCheckAll: Button
    private lateinit var btnUpdateAll: Button

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(attr: Int): Int = ThemeManager.themeColor(this, attr)
    private fun key(n: String): String = n.lowercase(Locale.ROOT)
    private fun ui(block: () -> Unit) {
        runOnUiThread { if (!isFinishing && !isDestroyed) block() }
    }

    // ------------------------------------------------------------------ ساخت صفحه

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        forApp = intent.getBooleanExtra(EXTRA_FOR_APP, true)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(color(R.attr.appBackground))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(color(R.attr.appToolbar))
        }
        bar.addView(
            ImageButton(this).apply {
                setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
                setBackgroundResource(android.R.color.transparent)
                contentDescription = "بستن"
                setOnClickListener { finish() }
            },
            LinearLayout.LayoutParams(dp(34), dp(34))
        )
        bar.addView(
            TextView(this).apply {
                text = "دانلود و به‌روزرسانی فونت"
                setTextColor(color(R.attr.appToolbarText))
                textSize = 14f
                setTypeface(Typeface.DEFAULT_BOLD)
                setPadding(dp(8), 0, dp(8), 0)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        root.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val list = ListView(this)
        list.divider = null
        list.addHeaderView(buildHeader(), null, false)
        adapter = RowAdapter()
        list.adapter = adapter
        list.setOnItemClickListener { parent, _, position, _ ->
            val row = parent.getItemAtPosition(position) as? Row ?: return@setOnItemClickListener
            if (row.remote != null && !busy) {
                if (!checked.remove(key(row.name))) checked.add(key(row.name))
                adapter.notifyDataSetChanged()
                refreshButtons()
            }
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        MainMenuApply.attach(this, MenuTarget.FONT_MANAGER)

        loadRows(FontUpdateManager.cachedCatalog(this))
        refreshCatalog(null)
    }

    private fun buildHeader(): View {
        val h = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(6))
        }
        val textColor = color(R.attr.appText)
        val secondary = color(R.attr.appSecondaryText)

        h.addView(TextView(this).apply {
            text = "فونت‌های دانلودشده رمزنگاری می‌شوند؛ قابل ویرایش یا استخراج نیستند و فقط می‌توان از آن‌ها استفاده کرد یا حذفشان کرد. " +
                "فونت‌های همراه برنامه حذف یا ویرایش نمی‌شوند؛ نسخهٔ جدیدشان فقط جایگزین می‌شود و هر زمان می‌توانید به نسخهٔ داخلی برگردید."
            textSize = 12f
            setTextColor(secondary)
            textDirection = View.TEXT_DIRECTION_RTL
        })
        statusText = TextView(this).apply {
            textSize = 13f
            setTextColor(textColor)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(0, dp(8), 0, dp(2))
        }
        h.addView(statusText)
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        h.addView(progressBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(8)))
        lastCheckText = TextView(this).apply {
            textSize = 11f
            setTextColor(secondary)
            textDirection = View.TEXT_DIRECTION_RTL
        }
        h.addView(lastCheckText)

        fun switchRow(label: String, initial: Boolean, onChange: (Boolean) -> Unit): SwitchCompat {
            val sw = SwitchCompat(this).apply {
                text = label
                textSize = 13f
                setTextColor(textColor)
                isChecked = initial
                setOnCheckedChangeListener { btn, on ->
                    if (btn.isPressed) {
                        onChange(on)
                        adapter.notifyDataSetChanged()
                    }
                }
            }
            h.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return sw
        }
        switchRow("اعلان نسخهٔ جدید برای همهٔ فونت‌ها", FontUpdateManager.isNotifyAll(this)) {
            FontUpdateManager.setNotifyAll(this, it)
            if (it) askNotificationPermission()
        }
        switchRow("دانلود خودکار نسخهٔ جدید برای همهٔ فونت‌ها", FontUpdateManager.isAutoAll(this)) {
            FontUpdateManager.setAutoAll(this, it)
            if (it) askNotificationPermission()
        }
        switchRow("دانلود خودکار فقط با وای‌فای", FontUpdateManager.isWifiOnly(this)) {
            FontUpdateManager.setWifiOnly(this, it)
        }
        h.addView(TextView(this).apply {
            text = "برای هر فونت هم می‌توانید جداگانه اعلان یا دانلود خودکار را با آیکون‌های زیر هر ردیف روشن کنید."
            textSize = 11f
            setTextColor(secondary)
            textDirection = View.TEXT_DIRECTION_RTL
            setPadding(0, dp(2), 0, dp(6))
        })

        fun button(label: String, onClick: () -> Unit): Button = Button(this).apply {
            text = label
            textSize = 12f
            isAllCaps = false
            setOnClickListener { if (!busy) onClick() }
        }
        btnSelected = button("دانلود انتخاب‌شده‌ها") { installChecked() }
        btnAll = button("دانلود همه") { installAllMissing() }
        btnCheckAll = button("بررسی نسخهٔ جدید") { refreshCatalog(null, announce = true) }
        btnUpdateAll = button("به‌روزرسانی همه") { updateAll() }
        val r1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r1.addView(btnSelected, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r1.addView(btnAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val r2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        r2.addView(btnCheckAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        r2.addView(btnUpdateAll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        h.addView(r1)
        h.addView(r2)
        return h
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val perm = Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(perm), REQ_NOTIF)
        }
    }

    // ------------------------------------------------------------------ داده

    /** ردیف‌ها را روی نخ پس‌زمینه می‌سازد (خواندن نسخهٔ فونت‌ها و آماده‌کردن Typeface) و بعد نمایش می‌دهد. */
    private fun loadRows(list: List<FontRemote.RemoteFont>) {
        catalog = list
        val app = applicationContext
        Thread {
            val out = ArrayList<Row>()
            for (r in list) {
                val local = FontUpdateManager.localInfo(app, r.file)
                out.add(Row(local?.name ?: r.file, r, local, FontUpdateManager.statusOf(local, r)))
            }
            // فونت‌های دانلودشده‌ای که دیگر در مخزن نیستند (فقط برای حذف)
            for (n in FontManager.listDownloadedFonts(app)) {
                if (list.none { it.file.equals(n, ignoreCase = true) }) {
                    out.add(Row(n, null, FontUpdateManager.localInfo(app, n), FontUpdateManager.Status.UP_TO_DATE))
                }
            }
            for (row in out) {
                if (row.local != null) FontManager.createTypefaceOrNull(app, row.local.name)
            }
            ui {
                rows = out
                checked.retainAll(out.filter { it.remote != null }.map { key(it.name) }.toSet())
                adapter.notifyDataSetChanged()
                refreshButtons()
                val updates = out.count { it.status == FontUpdateManager.Status.UPDATE_AVAILABLE }
                val last = FontUpdateManager.lastCheckAt(this)
                lastCheckText.text = if (last > 0L) "آخرین بررسی: ${TehranTime.full(last)}" else "هنوز بررسی نشده"
                if (!busy) {
                    statusText.text = when {
                        out.isEmpty() -> "فهرستی برای نمایش نیست."
                        updates > 0 -> "${TehranTime.faDigits(updates.toString())} فونت نسخهٔ جدید دارد."
                        else -> "فونت‌های نصب‌شده به‌روز هستند."
                    }
                }
            }
        }.start()
    }

    private fun refreshButtons() {
        val enabled = !busy
        btnSelected.isEnabled = enabled && checked.isNotEmpty()
        btnAll.isEnabled = enabled && rows.any { it.remote != null && it.status == FontUpdateManager.Status.NOT_INSTALLED }
        btnCheckAll.isEnabled = enabled
        btnUpdateAll.isEnabled = enabled && rows.any { it.status == FontUpdateManager.Status.UPDATE_AVAILABLE }
    }

    /** فهرست مخزن را از شبکه می‌گیرد. */
    private fun refreshCatalog(focus: String?, announce: Boolean = false) {
        if (busy) return
        busy = true
        statusText.text = "در حال بررسی مخزن فونت‌ها…"
        refreshButtons()
        val app = applicationContext
        Thread {
            try {
                val report = FontUpdateManager.check(app)
                ui {
                    busy = false
                    loadRows(report.catalog)
                    if (announce || focus != null) {
                        val msg = if (focus != null) {
                            if (report.updates.any { it.file.equals(focus, ignoreCase = true) }) "برای این فونت نسخهٔ جدید هست."
                            else "این فونت به‌روز است."
                        } else if (report.updates.isEmpty()) "همهٔ فونت‌ها به‌روزند."
                        else "${TehranTime.faDigits(report.updates.size.toString())} فونت نسخهٔ جدید دارد."
                        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                ui {
                    busy = false
                    statusText.text = e.message ?: "بررسی ناموفق بود"
                    refreshButtons()
                }
            }
        }.start()
    }

    // ------------------------------------------------------------------ دانلود / نصب

    private fun installChecked() {
        val list = rows.filter { it.remote != null && checked.contains(key(it.name)) }.mapNotNull { it.remote }
        install(list, null)
    }

    private fun installAllMissing() {
        install(rows.filter { it.status == FontUpdateManager.Status.NOT_INSTALLED }.mapNotNull { it.remote }, null)
    }

    private fun updateAll() {
        install(rows.filter { it.status == FontUpdateManager.Status.UPDATE_AVAILABLE }.mapNotNull { it.remote }, null)
    }

    /** @param thenDefault اگر نام فونتی داده شود، بعد از نصب موفق همان فونت پیش‌فرض می‌شود. */
    private fun install(list: List<FontRemote.RemoteFont>, thenDefault: String?) {
        if (busy || list.isEmpty()) return
        busy = true
        refreshButtons()
        progressBar.progress = 0
        progressBar.visibility = View.VISIBLE
        val app = applicationContext
        Thread {
            var ok = 0
            var failed = 0
            var firstError = ""
            var installedName: String? = null
            for ((i, r) in list.withIndex()) {
                val head = "دانلود ${TehranTime.faDigits((i + 1).toString())} از ${TehranTime.faDigits(list.size.toString())}: ${r.family}"
                ui { statusText.text = head; progressBar.progress = 0 }
                var lastPct = -1
                val res = FontUpdateManager.downloadAndInstall(app, r) { done, total ->
                    if (total > 0L) {
                        val pct = (done * 100L / total).toInt()
                        if (pct != lastPct) {
                            lastPct = pct
                            ui { progressBar.progress = pct }
                        }
                    }
                }
                when (res) {
                    is FontUpdateManager.InstallResult.Ok -> { ok++; installedName = res.entry.name }
                    is FontUpdateManager.InstallResult.Fail -> { failed++; if (firstError.isEmpty()) firstError = res.message }
                }
            }
            ui {
                busy = false
                progressBar.visibility = View.GONE
                if (ok > 0) {
                    FontUpdateNotifications.cancelAvailable(this)
                    if (thenDefault != null && installedName != null) setDefaultFont(installedName!!) else reportChanged()
                }
                val msg = when {
                    failed == 0 -> "${TehranTime.faDigits(ok.toString())} فونت نصب شد (رمزنگاری‌شده)."
                    ok == 0 -> firstError.ifEmpty { "دانلود ناموفق بود" }
                    else -> "${TehranTime.faDigits(ok.toString())} فونت نصب شد، ${TehranTime.faDigits(failed.toString())} ناموفق: $firstError"
                }
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                loadRows(catalog)
            }
        }.start()
    }

    // ------------------------------------------------------------------ پیش‌فرض / حذف

    private fun currentSelected(): String? =
        if (forApp) FontManager.getSelectedFontFile(this) else FontManager.getSelectedDesignFontFile(this)

    /** نتیجه را برای صفحهٔ فراخوان ثبت می‌کند تا فونت انتخابی را دوباره اعمال کند. */
    private fun reportChanged() {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_SELECTED, currentSelected() ?: ""))
    }

    private fun setDefaultFont(name: String) {
        if (forApp) FontManager.saveGlobalFontFile(this, name) else FontManager.saveSelectedFontFile(this, name)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_SELECTED, name).putExtra(EXTRA_PICKED, true))
        adapter.notifyDataSetChanged()
        Toast.makeText(
            this,
            "«${FontManager.displayName(name)}» " + if (forApp) "فونت پیش‌فرض برنامه شد." else "برای این بخش انتخاب شد.",
            Toast.LENGTH_SHORT
        ).show()
    }

    private fun onDefaultClick(row: Row) {
        if (busy) return
        val local = row.local
        if (local != null) {
            setDefaultFont(local.name)
            return
        }
        val remote = row.remote ?: return
        AlertDialog.Builder(this)
            .setTitle("دانلود و انتخاب")
            .setMessage("فونت «${FontManager.displayName(row.name)}» دانلود و به‌عنوان فونت پیش‌فرض انتخاب شود؟")
            .setPositiveButton("دانلود و انتخاب") { _, _ -> install(listOf(remote), remote.file) }
            .setNegativeButton("انصراف", null)
            .showStyled()
    }

    private fun onRemoveClick(row: Row) {
        val local = row.local ?: return
        when (local.kind) {
            FontUpdateManager.Kind.BUNDLED -> Toast.makeText(
                this, "این فونت جزو برنامه است و قابل حذف یا ویرایش نیست.", Toast.LENGTH_SHORT
            ).show()
            FontUpdateManager.Kind.BUNDLED_UPDATED -> AlertDialog.Builder(this)
                .setTitle("بازگشت به نسخهٔ داخلی")
                .setMessage("نسخهٔ دانلودشدهٔ «${FontManager.displayName(row.name)}» کنار گذاشته شود و نسخهٔ همراه برنامه استفاده شود؟ (خود فونت همراه برنامه حذف نمی‌شود)")
                .setPositiveButton("بازگشت") { _, _ ->
                    FontManager.revertToBundledVersion(this, local.name)
                    reportChanged()
                    loadRows(catalog)
                }
                .setNegativeButton("انصراف", null)
                .showStyled()
            FontUpdateManager.Kind.DOWNLOADED -> AlertDialog.Builder(this)
                .setTitle("حذف فونت")
                .setMessage("فونت دانلودشدهٔ «${FontManager.displayName(row.name)}» از گوشی حذف شود؟ هر زمان بخواهید می‌توانید دوباره دانلودش کنید.")
                .setPositiveButton("حذف") { _, _ ->
                    if (FontManager.deleteDownloadedFont(this, local.name)) {
                        reportChanged()
                        Toast.makeText(this, "فونت حذف شد", Toast.LENGTH_SHORT).show()
                    }
                    loadRows(catalog)
                }
                .setNegativeButton("انصراف", null)
                .showStyled()
        }
    }

    // ------------------------------------------------------------------ آداپتور

    private inner class RowAdapter : BaseAdapter() {
        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val row = rows[position]
            val v = convertView ?: LayoutInflater.from(this@FontDownloadActivity)
                .inflate(R.layout.item_font_remote, parent, false)
            val ctx = this@FontDownloadActivity
            val secondary = color(R.attr.appSecondaryText)
            val accent = color(R.attr.appAccent)
            val local = row.local
            val remote = row.remote

            val name = v.findViewById<TextView>(R.id.remoteName)
            val sample = v.findViewById<TextView>(R.id.remoteSample)
            val meta = v.findViewById<TextView>(R.id.remoteMeta)
            val status = v.findViewById<TextView>(R.id.remoteStatus)
            val check = v.findViewById<CheckBox>(R.id.remoteCheck)
            val bCheck = v.findViewById<ImageButton>(R.id.btnCheck)
            val bGet = v.findViewById<ImageButton>(R.id.btnGet)
            val bDef = v.findViewById<ImageButton>(R.id.btnDefault)
            val bNotify = v.findViewById<ImageButton>(R.id.btnNotify)
            val bAuto = v.findViewById<ImageButton>(R.id.btnAuto)
            val bRemove = v.findViewById<ImageButton>(R.id.btnRemove)

            val tf = if (local != null) FontManager.createTypeface(ctx, local.name) else Typeface.DEFAULT
            name.text = FontManager.displayName(row.name)
            name.typeface = tf
            sample.text = "نمونه متن ۱۲۳ — Sample Abc"
            sample.typeface = tf

            val installedV = if (local != null) FontMeta.displayVersion(local.revisionMilli) else "—"
            val remoteV = if (remote != null && remote.revisionMilli > 0L) FontMeta.displayVersion(remote.revisionMilli) else "—"
            val sizeTxt = if (remote != null && remote.size > 0L) " • " + UpdateChecker.formatFileSize(remote.size) else ""
            val kindText = when (local?.kind) {
                FontUpdateManager.Kind.BUNDLED -> "همراه برنامه • نسخه $installedV"
                FontUpdateManager.Kind.BUNDLED_UPDATED -> "همراه برنامه (به‌روز شده) • نسخه $installedV"
                FontUpdateManager.Kind.DOWNLOADED -> "دانلودشده 🔒 • نسخه $installedV"
                null -> "نصب‌نشده"
            }
            val repoText = if (remote != null) " • مخزن: $remoteV" else " • در مخزن نیست"
            meta.text = kindText + repoText + sizeTxt

            val isDefault = local != null && currentSelected().equals(local.name, ignoreCase = true)
            when {
                row.status == FontUpdateManager.Status.UPDATE_AVAILABLE -> { status.text = "نسخهٔ جدید"; status.setTextColor(ORANGE) }
                local == null -> { status.text = "نصب‌نشده"; status.setTextColor(GRAY) }
                isDefault -> { status.text = "پیش‌فرض"; status.setTextColor(accent) }
                else -> { status.text = "به‌روز"; status.setTextColor(GREEN) }
            }

            check.visibility = if (remote != null) View.VISIBLE else View.INVISIBLE
            check.isChecked = checked.contains(key(row.name))

            // بررسی نسخهٔ جدید (فهرست مخزن یک‌جا گرفته می‌شود؛ نتیجه برای همین فونت اعلام می‌شود)
            bCheck.setImageResource(R.drawable.ic_font_refresh)
            bCheck.setColorFilter(secondary)
            bCheck.visibility = if (remote != null) View.VISIBLE else View.INVISIBLE
            bCheck.setOnClickListener { if (!busy) refreshCatalog(row.name) }

            // دانلود / به‌روزرسانی
            bGet.visibility = if (remote != null) View.VISIBLE else View.INVISIBLE
            when (row.status) {
                FontUpdateManager.Status.UPDATE_AVAILABLE -> { bGet.setImageResource(R.drawable.ic_font_upgrade); bGet.setColorFilter(ORANGE) }
                FontUpdateManager.Status.NOT_INSTALLED -> { bGet.setImageResource(R.drawable.ic_font_download); bGet.setColorFilter(accent) }
                else -> { bGet.setImageResource(R.drawable.ic_font_download); bGet.setColorFilter(secondary) }
            }
            bGet.alpha = if (row.status == FontUpdateManager.Status.UP_TO_DATE) 0.4f else 1f
            bGet.setOnClickListener {
                if (busy || remote == null) return@setOnClickListener
                if (row.status == FontUpdateManager.Status.UP_TO_DATE) {
                    Toast.makeText(ctx, "این فونت به‌روز است.", Toast.LENGTH_SHORT).show()
                } else install(listOf(remote), null)
            }

            // انتخاب به‌عنوان فونت پیش‌فرض
            bDef.setImageResource(R.drawable.ic_font_check)
            bDef.setColorFilter(if (isDefault) accent else secondary)
            bDef.alpha = if (isDefault) 1f else 0.6f
            bDef.setOnClickListener { onDefaultClick(row) }

            // اعلان و دانلود خودکار (برای هر فونت)
            val notifyOn = FontUpdateManager.isNotify(ctx, row.name)
            val autoOn = FontUpdateManager.isAuto(ctx, row.name)
            bNotify.setImageResource(if (notifyOn) R.drawable.ic_font_bell else R.drawable.ic_font_bell_off)
            bNotify.setColorFilter(if (notifyOn) accent else secondary)
            bNotify.alpha = if (notifyOn) 1f else 0.5f
            bNotify.visibility = if (remote != null) View.VISIBLE else View.INVISIBLE
            bNotify.setOnClickListener {
                if (FontUpdateManager.isNotifyAll(ctx)) {
                    Toast.makeText(ctx, "اعلان برای همهٔ فونت‌ها روشن است؛ از کلید بالای صفحه تغییر دهید.", Toast.LENGTH_SHORT).show()
                } else {
                    FontUpdateManager.setNotify(ctx, row.name, !notifyOn)
                    if (!notifyOn) askNotificationPermission()
                    notifyDataSetChanged()
                }
            }
            bAuto.setImageResource(R.drawable.ic_font_sync)
            bAuto.setColorFilter(if (autoOn) accent else secondary)
            bAuto.alpha = if (autoOn) 1f else 0.5f
            bAuto.visibility = if (remote != null) View.VISIBLE else View.INVISIBLE
            bAuto.setOnClickListener {
                if (FontUpdateManager.isAutoAll(ctx)) {
                    Toast.makeText(ctx, "دانلود خودکار برای همهٔ فونت‌ها روشن است؛ از کلید بالای صفحه تغییر دهید.", Toast.LENGTH_SHORT).show()
                } else {
                    FontUpdateManager.setAuto(ctx, row.name, !autoOn)
                    if (!autoOn) askNotificationPermission()
                    notifyDataSetChanged()
                }
            }

            // حذف / بازگشت به نسخهٔ داخلی / قفل (فونت داخلی)
            bRemove.visibility = if (local != null) View.VISIBLE else View.INVISIBLE
            bRemove.setImageResource(
                if (local?.kind == FontUpdateManager.Kind.BUNDLED) R.drawable.ic_font_lock else R.drawable.ic_font_delete
            )
            bRemove.setColorFilter(secondary)
            bRemove.setOnClickListener { onRemoveClick(row) }
            return v
        }
    }
}
