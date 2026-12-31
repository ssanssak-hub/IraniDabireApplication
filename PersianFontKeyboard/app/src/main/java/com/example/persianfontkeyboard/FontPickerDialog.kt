package com.example.persianfontkeyboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import java.util.Locale
import java.util.UUID

/**
 * پنجرهٔ «افزودن و انتخاب فونت». همهٔ دکمه‌های انتخاب فونت در برنامه (منوی اصلی، نوشتن روی عکس،
 * ساخت فیلم و زیرنویس‌گذاری) همین پنجره را باز می‌کنند؛ پس فهرستشان همیشه یکسان است.
 *
 * امکانات: پیش‌نمایش هر فونت با خودش، جستجو، افزودن یک یا چند فونت از گوشی، حذف فونت‌های کاربر،
 * و «فونت‌های گوشی» (پوشهٔ Fonts و فونت‌های سیستم).
 */
object FontPickerDialog {

    fun show(activity: Activity, forApp: Boolean, onFontSelected: (String) -> Unit) {
        if (activity.isFinishing) return
        Picker(activity, forApp, onFontSelected).show()
    }

    /** یک ActivityResult را بدون نیاز به ثبت از پیش (در onCreate) اجرا می‌کند و بعد از نتیجه ثبت را برمی‌دارد. */
    internal fun <I, O> launchOnce(
        activity: ComponentActivity,
        contract: ActivityResultContract<I, O>,
        input: I,
        callback: (O) -> Unit
    ) {
        val key = "font_picker_" + UUID.randomUUID().toString()
        val holder = arrayOfNulls<ActivityResultLauncher<I>>(1)
        holder[0] = activity.activityResultRegistry.register(
            key,
            contract,
            ActivityResultCallback<O> { result ->
                try {
                    callback(result)
                } finally {
                    holder[0]?.unregister()
                }
            }
        )
        holder[0]!!.launch(input)
    }

    // ---------------------------------------------------------------------------------

    private class Picker(
        private val activity: Activity,
        private val forApp: Boolean,
        private val onFontSelected: (String) -> Unit
    ) {
        private val main = Handler(Looper.getMainLooper())
        private val density = activity.resources.displayMetrics.density
        private var dialog: AlertDialog? = null
        private var adapter: FontListAdapter? = null
        private var emptyText: TextView? = null
        private var query = ""
        private var current = selectedNow()

        /** فونتی که باید در فهرست تیک بخورد: در حالت «برنامه» فونت عمومی، وگرنه فونت استودیو. */
        private fun selectedNow(): String =
            (if (forApp) FontManager.getSelectedFontFile(activity) else FontManager.getSelectedDesignFontFile(activity)) ?: ""

        private fun dp(v: Int): Int = (v * density).toInt()

        private fun buildRows(): List<FontRow> {
            val q = query.trim().lowercase(Locale.ROOT)
            fun matches(f: String): Boolean = q.isEmpty() || FontManager.displayName(f).lowercase(Locale.ROOT).contains(q)
            val bundled = FontManager.listBundledFonts(activity).filter { matches(it) }
            val downloaded = FontManager.listDownloadedFonts(activity).filter { matches(it) }
            val custom = FontManager.listCustomFonts(activity).filter { matches(it) }
            val rows = ArrayList<FontRow>()
            val favorites = FontExtras.favorites(activity)
            val favRows = bundled.filter { it in favorites }.map { FontRow.Item(it, false) } +
                downloaded.filter { it in favorites }.map { FontRow.Item(it, false, true) } +
                custom.filter { it in favorites }.map { FontRow.Item(it, true) }
            if (favRows.isNotEmpty()) {
                rows.add(FontRow.Header(AppLang.t("★ محبوب‌ها", "★ Favorites")))
                rows.addAll(favRows)
            }
            if (bundled.isNotEmpty()) {
                rows.add(FontRow.Header(AppLang.t("فونت‌های همراه برنامه", "Fonts bundled with the app")))
                bundled.forEach { rows.add(FontRow.Item(it, false)) }
            }
            if (downloaded.isNotEmpty()) {
                rows.add(FontRow.Header(AppLang.t("فونت‌های دانلودشده 🔒 (رمزنگاری‌شده؛ قابل‌انتخاب به‌عنوان فونت پیش‌فرض)", "Downloaded fonts 🔒 (encrypted; can be chosen as the default font)")))
                downloaded.forEach { rows.add(FontRow.Item(it, false, true)) }
            }
            if (custom.isNotEmpty()) {
                rows.add(FontRow.Header(AppLang.t("فونت‌های من (فقط در نوشتن روی عکس و ساخت فیلم/زیرنویس)", "My fonts (only in Write on Image and making video/subtitles)")))
                custom.forEach { rows.add(FontRow.Item(it, true)) }
            }
            return rows
        }

        private fun refresh() {
            val rows = buildRows()
            adapter?.submit(rows, current)
            emptyText?.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        }

        fun show() {
            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(6), dp(12), 0)
            }
            val info = TextView(activity).apply {
                text = AppLang.t("فونت‌های «من» (از گوشی) فقط در «نوشتن روی عکس» و «ساخت فیلم و زیرنویس‌گذاری» اعمال می‌شوند. فونت‌های همراه برنامه و دانلودشده را می‌توان فونت پیش‌فرض برنامه کرد. با نگه‌داشتن انگشت روی هر فونت، پیش‌نمایش بزرگ و محبوب‌ها باز می‌شود. آیکون ⟳ هر فونت، نسخهٔ جدید را بررسی می‌کند. فونت ایموجی‌ها جداست و فقط برای نمایش ایموجی استفاده می‌شود (دکمهٔ «فونت‌های ایموجی» پایین).", "“My” fonts (from the phone) only apply in “Write on Image” and “Video and subtitle making”. Bundled and downloaded fonts can be made the app's default font. Long-press a font for a large preview and favorites. The ⟳ icon on each font checks for a new version. Emoji fonts are separate and only used to show emoji (see the “Emoji fonts” button below).")
                textSize = 12f
                textDirection = AppLang.textDirection
                setPadding(dp(4), dp(2), dp(4), dp(6))
            }
            val search = EditText(activity).apply {
                hint = AppLang.t("جستجوی فونت…", "Search fonts…")
                setSingleLine(true)
                textDirection = AppLang.textDirection
            }
            val list = ListView(activity)
            list.isNestedScrollingEnabled = true // داخل ScrollView هم اسکرول شود
            val ad = FontListAdapter(activity, buildRows(), current, { file -> confirmDelete(file) }, { file -> checkOne(file) })
            adapter = ad
            list.adapter = ad
            list.divider = null

            val empty = TextView(activity).apply {
                text = AppLang.t("فونتی پیدا نشد.", "No font found.")
                textSize = 13f
                visibility = View.GONE
                setPadding(dp(8), dp(12), dp(8), dp(12))
            }
            emptyText = empty
            empty.visibility = if (ad.count == 0) View.VISIBLE else View.GONE

            val maxHeight = (activity.resources.displayMetrics.heightPixels * 0.34f).toInt().coerceIn(dp(150), dp(360))

            val btnAdd = Button(activity).apply {
                text = AppLang.t("افزودن فونت از گوشی", "Add a font from the phone")
                setOnClickListener { addFromPhone() }
            }
            val btnPhone = Button(activity).apply {
                text = AppLang.t("لیست فونت گوشی", "Phone font list")
                setOnClickListener { showPhoneFonts() }
            }
            val buttons = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(btnAdd, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                addView(btnPhone, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }

            root.addView(info)
            root.addView(search)
            root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxHeight))
            root.addView(empty)
            val btnDownload = Button(activity).apply {
                text = AppLang.t("دانلود و به‌روزرسانی فونت‌ها", "Download and update fonts")
                setOnClickListener { openDownloadScreen() }
            }
            // بخش جدا برای فونت‌های ایموجی (دانلود، به‌روزرسانی، افزودن از گوشی و انتخاب)؛ فقط برای نمایش ایموجی‌هاست
            val btnEmoji = Button(activity).apply {
                text = AppLang.t("😀 فونت‌های ایموجی (دانلود و به‌روزرسانی)", "😀 Emoji fonts (download and update)")
                isAllCaps = false
                setOnClickListener { openEmojiFonts() }
            }
            root.addView(buttons)
            root.addView(btnDownload)
            root.addView(btnEmoji)
            root.addView(Button(activity).apply {
                text = AppLang.t("گلیف‌های خالی", "Empty glyphs")
                isAllCaps = false
                setOnClickListener { GlyphFilter.showDialog(activity) }
            })

            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    refresh()
                }
            })

            list.setOnItemClickListener { _, _, position, _ ->
                val row = ad.getItem(position) as? FontRow.Item ?: return@setOnItemClickListener
                select(row.file)
                dialog?.dismiss()
            }

            list.setOnItemLongClickListener { _, _, position, _ ->
                val row = ad.getItem(position) as? FontRow.Item ?: return@setOnItemLongClickListener false
                FontExtras.showActions(activity, row.file) {
                    refresh()
                    if (current.equals(row.file, ignoreCase = true)) onFontSelected(current)
                }
                true
            }

            dialog = AlertDialog.Builder(activity)
                .setTitle(AppLang.t("افزودن و انتخاب فونت", "Add and choose font"))
                .setView(android.widget.ScrollView(activity).apply { addView(root) }) // در حالت افقی همهٔ دکمه‌ها در دسترس‌اند
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .create()
            dialog?.showStyled(MenuTarget.FONT_MANAGER)
        }

        private fun select(file: String) {
            if (forApp && !FontManager.isCustomFont(activity, file)) {
                FontManager.saveGlobalFontFile(activity, file)
            } else {
                FontManager.saveSelectedFontFile(activity, file)
            }
            current = file
            onFontSelected(file)
        }

        // ---------------- حذف ----------------

        private fun confirmDelete(file: String) {
            val isDownloaded = FontManager.isDownloadedFont(activity, file)
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("حذف فونت", "Delete font"))
                .setMessage(
                    if (isDownloaded) AppLang.t("فونت دانلودشدهٔ «${FontManager.displayName(file)}» حذف شود؟ هر زمان بخواهید می‌توانید دوباره دانلودش کنید.", "Delete the downloaded font “${FontManager.displayName(file)}”? You can download it again any time.")
                    else AppLang.t("فونت «${FontManager.displayName(file)}» از برنامه حذف شود؟ (فایل اصلی روی گوشی شما دست‌نخورده می‌ماند)", "Remove the font “${FontManager.displayName(file)}” from the app? (The original file on your phone stays untouched)")
                )
                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                    val wasSelected = FontManager.getSelectedDesignFontFile(activity) == file ||
                        FontManager.getSelectedFontFile(activity) == file
                    val deleted = if (isDownloaded) FontManager.deleteDownloadedFont(activity, file)
                    else FontManager.deleteCustomFont(activity, file)
                    if (deleted) {
                        Toast.makeText(activity, AppLang.t("فونت حذف شد", "Font deleted"), Toast.LENGTH_SHORT).show()
                        current = selectedNow()
                        refresh()
                        if (wasSelected && current.isNotEmpty()) onFontSelected(current)
                    } else {
                        Toast.makeText(activity, AppLang.t("حذف فونت ناموفق بود", "Deleting the font failed"), Toast.LENGTH_SHORT).show()
                    }
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                .showStyled(MenuTarget.FONT_MANAGER)
        }

        // ---------------- دانلود و به‌روزرسانی از مخزن ----------------

        private fun openEmojiFonts() {
            dialog?.dismiss()
            activity.startActivity(Intent(activity, EmojiFontActivity::class.java))
        }

        private fun openDownloadScreen() {
            val comp = activity as? ComponentActivity
            if (comp == null) {
                Toast.makeText(activity, AppLang.t("این صفحه از دانلود فونت پشتیبانی نمی‌کند", "This page doesn't support downloading fonts"), Toast.LENGTH_LONG).show()
                return
            }
            val before = current
            val intent = Intent(activity, FontDownloadActivity::class.java)
                .putExtra(FontDownloadActivity.EXTRA_FOR_APP, forApp)
            launchOnce(comp, ActivityResultContracts.StartActivityForResult(), intent) { result ->
                if (activity.isFinishing) return@launchOnce
                current = selectedNow()
                refresh()
                val data = result.data
                val selected = data?.getStringExtra(FontDownloadActivity.EXTRA_SELECTED).orEmpty()
                val picked = data?.getBooleanExtra(FontDownloadActivity.EXTRA_PICKED, false) ?: false
                if (result.resultCode == Activity.RESULT_OK && selected.isNotEmpty() && (picked || selected != before)) {
                    onFontSelected(selected)
                }
            }
        }

        /** بررسی نسخهٔ جدیدِ یک فونت (همان نام در مخزن) و پیشنهاد به‌روزرسانی. */
        private fun checkOne(file: String) {
            Toast.makeText(activity, AppLang.t("در حال بررسی نسخهٔ جدید…", "Checking for a new version…"), Toast.LENGTH_SHORT).show()
            val app = activity.applicationContext
            Thread {
                var report: FontUpdateManager.CheckReport? = null
                var error = ""
                try {
                    report = FontUpdateManager.check(app)
                } catch (e: Exception) {
                    error = e.message ?: AppLang.t("بررسی ناموفق بود", "The check failed")
                }
                val rep = report
                main.post {
                    if (activity.isFinishing) return@post
                    if (rep == null) {
                        Toast.makeText(activity, error, Toast.LENGTH_LONG).show()
                        return@post
                    }
                    refresh()
                    val remote = rep.updates.firstOrNull { it.file.equals(file, ignoreCase = true) }
                    when {
                        remote != null -> confirmUpdate(file, remote)
                        rep.catalog.any { it.file.equals(file, ignoreCase = true) } ->
                            Toast.makeText(activity, AppLang.t("این فونت به‌روز است", "This font is up to date"), Toast.LENGTH_SHORT).show()
                        else -> Toast.makeText(activity, AppLang.t("این فونت در مخزن فونت‌ها نیست", "This font isn't in the fonts repository"), Toast.LENGTH_SHORT).show()
                    }
                }
            }.start()
        }

        private fun confirmUpdate(file: String, remote: FontRemote.RemoteFont) {
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("نسخهٔ جدید فونت", "New font version"))
                .setMessage(AppLang.t("برای «${FontManager.displayName(file)}» نسخهٔ ${FontMeta.displayVersion(remote.revisionMilli)} منتشر شده است. دانلود و جایگزین نسخهٔ فعلی شود؟", "Version ${FontMeta.displayVersion(remote.revisionMilli)} has been released for “${FontManager.displayName(file)}”. Download and replace the current version?"))
                .setPositiveButton(AppLang.t("به‌روزرسانی", "Update")) { _, _ -> runUpdate(file, remote) }
                .setNegativeButton(AppLang.t("بعداً", "Later"), null)
                .showStyled(MenuTarget.FONT_MANAGER)
        }

        private fun runUpdate(file: String, remote: FontRemote.RemoteFont) {
            Toast.makeText(activity, AppLang.t("در حال دانلود…", "Downloading…"), Toast.LENGTH_SHORT).show()
            val app = activity.applicationContext
            Thread {
                val res = FontUpdateManager.downloadAndInstall(app, remote) { _, _ -> }
                main.post {
                    if (activity.isFinishing) return@post
                    refresh()
                    when (res) {
                        is FontUpdateManager.InstallResult.Ok -> {
                            Toast.makeText(activity, AppLang.t("فونت به‌روزرسانی شد", "Font updated"), Toast.LENGTH_SHORT).show()
                            // اگر همین فونت در حال استفاده است، با نسخهٔ جدید دوباره اعمال شود
                            if (current.equals(file, ignoreCase = true)) onFontSelected(current)
                        }
                        is FontUpdateManager.InstallResult.Fail ->
                            Toast.makeText(activity, res.message, Toast.LENGTH_LONG).show()
                    }
                }
            }.start()
        }

        // ---------------- افزودن از گوشی ----------------

        private fun addFromPhone() {
            val comp = activity as? ComponentActivity
            if (comp == null) {
                Toast.makeText(activity, AppLang.t("این صفحه از افزودن فونت پشتیبانی نمی‌کند", "This page doesn't support adding fonts"), Toast.LENGTH_LONG).show()
                return
            }
            launchOnce(comp, ActivityResultContracts.OpenMultipleDocuments(), arrayOf("*/*")) { uris ->
                importUris(uris)
            }
        }

        private fun importUris(uris: List<Uri>) {
            if (uris.isEmpty()) return
            val appCtx = activity.applicationContext
            Toast.makeText(activity, AppLang.t("در حال افزودن فونت…", "Adding the font…"), Toast.LENGTH_SHORT).show()
            Thread {
                var last: String? = null
                var added = 0
                var failed = 0
                var firstError = ""
                for (u in uris) {
                    when (val r = FontManager.importFont(appCtx, u)) {
                        is FontManager.ImportResult.Success -> { last = r.fileName; added++ }
                        is FontManager.ImportResult.Failure -> { failed++; if (firstError.isEmpty()) firstError = r.message }
                    }
                }
                main.post { afterImport(last, added, failed, firstError) }
            }.start()
        }

        private fun afterImport(last: String?, added: Int, failed: Int, firstError: String) {
            if (activity.isFinishing) return
            if (last != null) {
                current = selectedNow()
                refresh()
                onFontSelected(last)
            }
            val msg = when {
                added > 0 && failed == 0 -> AppLang.t("$added فونت اضافه شد و انتخاب شد. این فونت‌ها فقط در نوشتن روی عکس و ساخت فیلم/زیرنویس استفاده می‌شوند.", "$added fonts were added and selected. These fonts are only used in Write on Image and making video/subtitles.")
                added > 0 -> AppLang.t("$added فونت اضافه شد؛ $failed فایل معتبر نبود ($firstError)", "$added fonts were added; $failed files weren't valid ($firstError)")
                else -> firstError.ifEmpty { AppLang.t("افزودن فونت ناموفق بود", "Adding the font failed") }
            }
            Toast.makeText(activity, msg, Toast.LENGTH_LONG).show()
        }

        // ---------------- لیست فونت گوشی ----------------

        private fun showPhoneFonts() {
            val comp = activity as? ComponentActivity
            val needsPermission = Build.VERSION.SDK_INT <= 32 &&
                activity.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (needsPermission && comp != null) {
                launchOnce(comp, ActivityResultContracts.RequestPermission(), Manifest.permission.READ_EXTERNAL_STORAGE) {
                    openPhoneFontsDialog()
                }
            } else {
                openPhoneFontsDialog()
            }
        }

        private fun openPhoneFontsDialog() {
            if (activity.isFinishing) return
            val density = this.density
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(6), dp(12), 0)
            }
            val status = TextView(activity).apply {
                text = AppLang.t("در حال جست‌وجوی فونت‌های گوشی…", "Searching for phone fonts…")
                textSize = 12f
                textDirection = AppLang.textDirection
                setPadding(dp(4), dp(2), dp(4), dp(6))
            }
            val search = EditText(activity).apply {
                hint = AppLang.t("جستجو در فونت‌های گوشی…", "Search in phone fonts…")
                setSingleLine(true)
                textDirection = AppLang.textDirection
            }
            val list = ListView(activity)
            val phoneAdapter = PhoneFontAdapter(activity)
            list.adapter = phoneAdapter
            val h = (activity.resources.displayMetrics.heightPixels * 0.45f).toInt().coerceIn((180 * density).toInt(), (400 * density).toInt())
            box.addView(status)
            box.addView(search)
            box.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, h))

            val hasFolder = PhoneFonts.savedTreeUri(activity) != null
            val builder = AlertDialog.Builder(activity)
                .setTitle(AppLang.t("لیست فونت گوشی", "Phone font list"))
                .setView(box)
                .setPositiveButton(AppLang.t("انتخاب پوشهٔ فونت", "Choose the fonts folder")) { _, _ -> chooseFolder() }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
            if (hasFolder) {
                builder.setNeutralButton(AppLang.t("فراموش‌کردن پوشه", "Forget the folder")) { _, _ ->
                    PhoneFonts.saveTreeUri(activity, null)
                    Toast.makeText(activity, AppLang.t("پوشهٔ ذخیره‌شده فراموش شد", "The saved folder was forgotten"), Toast.LENGTH_SHORT).show()
                }
            }
            val phoneDialog = builder.create()
            phoneDialog.showStyled(MenuTarget.FONT_MANAGER)

            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    phoneAdapter.filter(s?.toString().orEmpty())
                }
            })

            list.setOnItemClickListener { _, _, position, _ ->
                val font = phoneAdapter.getItem(position) as? PhoneFont ?: return@setOnItemClickListener
                val appCtx = activity.applicationContext
                status.text = AppLang.t("در حال افزودن «${font.name}»…", "Adding “${font.name}”…")
                Thread {
                    val r = PhoneFonts.importFont(appCtx, font)
                    main.post {
                        if (activity.isFinishing) return@post
                        when (r) {
                            is FontManager.ImportResult.Success -> {
                                phoneDialog.dismiss()
                                current = selectedNow()
                                refresh()
                                onFontSelected(r.fileName)
                                Toast.makeText(activity, AppLang.t("فونت «${FontManager.displayName(r.fileName)}» اضافه و انتخاب شد", "The font “${FontManager.displayName(r.fileName)}” was added and selected"), Toast.LENGTH_LONG).show()
                            }
                            is FontManager.ImportResult.Failure -> {
                                status.text = r.message
                                Toast.makeText(activity, r.message, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }.start()
            }

            Thread {
                val fonts = try { PhoneFonts.scan(activity.applicationContext) } catch (_: Exception) { emptyList() }
                main.post {
                    if (activity.isFinishing || !phoneDialog.isShowing) return@post
                    phoneAdapter.submit(fonts)
                    status.text = if (fonts.isEmpty()) {
                        AppLang.t("فونتی پیدا نشد. روی «انتخاب پوشهٔ فونت» بزنید و پوشهٔ Fonts گوشی خود را انتخاب کنید؛ بعد از آن همهٔ فونت‌های داخلش اینجا دیده می‌شوند.", "No font found. Tap “Choose the fonts folder” and select your phone's Fonts folder; after that all the fonts inside it appear here.")
                    } else {
                        AppLang.t("${fonts.size} فونت پیدا شد. برای استفاده، روی فونت بزنید.", "${fonts.size} fonts found. Tap a font to use it.")
                    }
                }
            }.start()
        }

        private fun chooseFolder() {
            val comp = activity as? ComponentActivity ?: return
            launchOnce(comp, ActivityResultContracts.OpenDocumentTree(), null as Uri?) { uri ->
                if (uri != null) {
                    try {
                        activity.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: Exception) {
                    }
                    PhoneFonts.saveTreeUri(activity, uri)
                    openPhoneFontsDialog()
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------

    /** آداپتور فهرست «فونت‌های گوشی» با عنوان گروه‌ها و پیش‌نمایش فونت‌های قابل‌خواندن. */
    private class PhoneFontAdapter(private val activity: Activity) : BaseAdapter() {
        private var all: List<PhoneFont> = emptyList()
        private var rows: List<Any> = emptyList()
        private var filterText = ""
        private val cache = HashMap<String, Typeface?>()

        fun submit(fonts: List<PhoneFont>) {
            all = fonts
            rebuild()
        }

        fun filter(text: String) {
            filterText = text.trim().lowercase(Locale.ROOT)
            rebuild()
        }

        private fun rebuild() {
            val out = ArrayList<Any>()
            var lastGroup = ""
            for (f in all) {
                if (filterText.isNotEmpty() && !f.name.lowercase(Locale.ROOT).contains(filterText)) continue
                if (f.group != lastGroup) {
                    out.add(f.group)
                    lastGroup = f.group
                }
                out.add(f)
            }
            rows = out
            notifyDataSetChanged()
        }

        override fun getCount(): Int = rows.size
        override fun getItem(position: Int): Any = rows[position]
        override fun getItemId(position: Int): Long = position.toLong()
        override fun getViewTypeCount(): Int = 2
        override fun getItemViewType(position: Int): Int = if (rows[position] is String) 0 else 1
        override fun isEnabled(position: Int): Boolean = rows[position] is PhoneFont

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val d = activity.resources.displayMetrics.density
            val item = rows[position]
            if (item is String) {
                val tv = (convertView as? TextView) ?: TextView(activity).apply {
                    textSize = 12f
                    setTypeface(null, Typeface.BOLD)
                    textDirection = AppLang.textDirection
                    setPadding((8 * d).toInt(), (14 * d).toInt(), (8 * d).toInt(), (4 * d).toInt())
                }
                tv.text = item
                return tv
            }
            val font = item as PhoneFont
            val tv = (convertView as? TextView) ?: TextView(activity).apply {
                textSize = 17f
                textDirection = AppLang.textDirection
                setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            tv.text = font.name
            tv.typeface = previewTypeface(font) ?: Typeface.DEFAULT
            return tv
        }

        private fun previewTypeface(font: PhoneFont): Typeface? {
            val f = font.file ?: return null
            val key = f.absolutePath
            if (cache.containsKey(key)) return cache[key]
            val tf = try {
                if (f.length() > 20L * 1024L * 1024L) null else Typeface.createFromFile(f)
            } catch (_: Exception) {
                null
            }
            cache[key] = tf
            return tf
        }
    }
}
