package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ChangelogHelper {

    private const val REPO = "ssanssak-hub/Ancient-Iranian-script-download-"
    private const val API_BASE = "https://api.github.com/repos/$REPO/releases"
    private const val PREFS = "changelog_cache"
    private const val BODY_KEY = "body"
    private const val TAG_KEY = "tag"
    private const val URL_KEY = "url"

    /**
     * پوشهٔ release-notes (ریشهٔ مخزن؛ هنگام بیلد داخل APK می‌رود):
     *  • RELEASE_NOTES.md           ← «تغییرات نسخه» (نسخهٔ جاری)
     *  • RELEASED_NOTES_<نسخه>.md   ← «کنترل تغییرات نسخه» (هر نسخه یک فایل؛ بدون شمارهٔ بیلد)
     */
    private const val NOTES_DIR = "release-notes"
    private const val NOTES_ASSET = "$NOTES_DIR/RELEASE_NOTES.md"
    private const val HISTORY_PREFIX = "RELEASED_NOTES_"
    private const val HISTORY_SUFFIX = ".md"
    /** پوشهٔ مخزن دانلود که فایل‌های RELEASED_NOTES_<نسخه>.md در آن قرار می‌گیرند (فقط برای حالت بدون فایل داخلی). */
    private const val REMOTE_HISTORY_DIR = "releasednotes-perviousversions"
    private const val RAW_BASE = "https://raw.githubusercontent.com/$REPO/main/$REMOTE_HISTORY_DIR"
    private const val CONTENTS_API = "https://api.github.com/repos/$REPO/contents/$REMOTE_HISTORY_DIR"

    private data class Release(val tag: String, val body: String, val url: String, val substitute: Boolean = false)
    private data class Section(val title: String, val icon: String, val items: List<String>)
    private data class VersionEntry(
        val version: String,
        val sections: List<Section>,
        /** خط اول فایل: «تغییرات در نسخه … نسبت به نسخه‌های … اپلیکیشن». */
        val intro: String,
        /** نام نمایشی؛ مثلاً «2.3.45 و 2.6.0». */
        val label: String
    )

    private const val DETAILS_PREFIX = "RELEASED_NOTES_DETAILS_"

    /**
     * @param tag تگ Release مورد نظر (مثلاً "v1.5.0.98"). اگر null باشد،
     * تگ نسخهٔ نصب‌شدهٔ فعلی استفاده می‌شود. اگر پیدا نشد، آخرین Release نمایش داده می‌شود.
     */
    fun show(activity: Activity, tag: String? = null) {
        // ✅ مرحله ۱: دیالوگ loading رو بساز و نشون بده
        val loadingDialog = AlertDialog.Builder(activity)
            .setView(buildLoadingView(activity))
            .setCancelable(false)
            .create()

        loadingDialog.setOnShowListener {
            loadingDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            loadingDialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        MainMenuApply.show(loadingDialog, MenuTarget.CHANGELOG)

        // ✅ مرحله ۲: در پس‌زمینه داده رو بگیر
        loadRelease(activity, tag) { release ->
            // بستن دیالوگ loading
            try {
                if (loadingDialog.isShowing) loadingDialog.dismiss()
            } catch (_: Exception) {}

            if (activity.isFinishing || activity.isDestroyed) return@loadRelease

            // ✅ مرحله ۳: دیالوگ جدید با محتوا یا خطا بساز
            if (release == null) {
                showErrorDialog(activity)
            } else {
                showContentDialog(activity, release)
            }
        }
    }

    // ───────────────────────────────────────────────────────────────
    //  کنترل تغییرات نسخه ← release-notes/RELEASED_NOTES_<نسخه>.md
    // ───────────────────────────────────────────────────────────────

    /**
     * فهرست نسخه‌های پیشین را نشان می‌دهد؛ با لمس هر نسخه، متن همان نسخه (فایل RELEASED_NOTES_<نسخه>.md) باز می‌شود.
     * منبع: پوشهٔ release-notes همراه برنامه (بدون اینترنت)؛ اگر نبود، از مخزن دانلود گرفته می‌شود.
     * فایل هر نسخه هنگام بیلد خودکار از RELEASE_NOTES.md ساخته می‌شود (بدون شمارهٔ بیلد در نام فایل).
     */
    fun showHistory(activity: Activity) {
        val loadingDialog = AlertDialog.Builder(activity)
            .setView(buildLoadingView(activity))
            .setCancelable(false)
            .create()

        loadingDialog.setOnShowListener {
            loadingDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            loadingDialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        MainMenuApply.show(loadingDialog, MenuTarget.CHANGELOG_HISTORY)

        Thread {
            val entries = loadHistory(activity)

            Handler(Looper.getMainLooper()).post {
                try { if (loadingDialog.isShowing) loadingDialog.dismiss() } catch (_: Exception) {}
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (entries.isEmpty()) {
                    showErrorDialog(activity, MenuTarget.CHANGELOG_HISTORY)
                } else {
                    showHistoryDialog(activity, entries)
                }
            }
        }.start()
    }

    /** پنجرهٔ فهرست نسخه‌ها. */
    private fun showHistoryDialog(activity: Activity, entries: List<VersionEntry>) {
        showCardDialog(activity, MenuTarget.CHANGELOG_HISTORY) { close ->
            buildHistoryView(
                activity,
                entries,
                onOpen = { entry ->
                    close()
                    showVersionDialog(activity, entries, entry)
                },
                onRelease = { openUrl(activity, "https://github.com/$REPO/releases") },
                onClose = close,
                onSince = { showSince(activity, entries) },
                onRefresh = { refreshHistory(activity, entries, close) }
            )
        }
    }

    /** پنجرهٔ متن یک نسخه (با دکمهٔ بازگشت به فهرست). */
    private fun showVersionDialog(activity: Activity, entries: List<VersionEntry>, entry: VersionEntry) {
        showCardDialog(activity, MenuTarget.CHANGELOG_HISTORY) { close ->
            val v = entry.label
            val isCurrent = entry.version == AppInfo.shortVersion
            buildNotesView(
                activity,
                eyebrow = "🏷️  VERSION $v",
                title = AppLang.t("تغییرات نسخه $v", "Version $v changes"),
                subtitle = if (isCurrent) {
                    AppLang.t("نسخهٔ نصب‌شدهٔ فعلی", "Currently installed version")
                } else {
                    AppLang.t("تغییراتی که در این نسخه انجام شده است", "Changes made in this version")
                },
                sections = entry.sections,
                emptyText = AppLang.t("موردی ثبت نشده است.", "No items recorded."),
                intro = entry.intro,
                onDetails = { showDetails(activity, entry.version, entry.label, entry.intro) },
                actions = buildActionBar(
                    activity,
                    listOf(
                        Action(AppLang.t("بازگشت", "Back"), false) {
                            close()
                            showHistoryDialog(activity, entries)
                        },
                        Action(AppLang.t("صفحه Release", "Release page"), true) {
                            openUrl(activity, "https://github.com/$REPO/releases")
                        },
                        Action(AppLang.t("بستن", "Close"), false, close)
                    )
                )
            )
        }
    }

    private fun buildHistoryView(
        context: Context,
        entries: List<VersionEntry>,
        onOpen: (VersionEntry) -> Unit,
        onRelease: () -> Unit,
        onClose: () -> Unit,
        onSince: () -> Unit,
        onRefresh: () -> Unit
    ): View {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(
                context,
                color(context, com.google.android.material.R.attr.colorSurface),
                24
            )
        }

        val total = entries.sumOf { e -> e.sections.sumOf { it.items.size } }
        outer.addView(
            buildHeader(
                context,
                eyebrow = "📜  VERSION HISTORY",
                title = AppLang.t("کنترل تغییرات نسخه", "Version change control"),
                subtitle = AppLang.t(
                    "برای دیدن متن تغییرات، روی هر نسخه بزنید",
                    "Tap a version to read its changes"
                ),
                badgeText = AppLang.t(
                    "✓  ${entries.size} نسخه  ·  $total تغییر ثبت‌شده",
                    "✓  ${entries.size} versions  ·  $total changes recorded"
                )
            ),
            LinearLayout.LayoutParams(-1, -2)
        )

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 8))
        }
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        // فهرست را بر اساس عبارت جستجو (شمارهٔ نسخه یا متن تغییرات) دوباره می‌سازد
        fun render(rawQuery: String) {
            val q = normalizeForSearch(rawQuery)
            content.removeAllViews()
            var shown = 0
            entries.forEach { entry ->
                val matched = matchedItems(entry, q)
                if (matched == 0) return@forEach
                val note = if (q.isNotEmpty() && matched > 0) matched else null
                val row = buildVersionRow(context, entry, entry.version == AppInfo.shortVersion, note) { onOpen(entry) }
                val lp = LinearLayout.LayoutParams(-1, -2)
                if (shown > 0) lp.topMargin = dp(context, 8)
                content.addView(row, lp)
                shown++
            }
            if (shown == 0) {
                val empty = text(context, AppLang.t("نتیجه‌ای پیدا نشد.", "No results found."), 13f, false)
                empty.gravity = Gravity.CENTER
                empty.setTextColor(secondaryColor(context))
                empty.setPadding(dp(context, 12), dp(context, 24), dp(context, 12), dp(context, 24))
                content.addView(empty, LinearLayout.LayoutParams(-1, -2))
            }
        }
        render("")

        (context as? Activity)?.let { act ->
            outer.addView(buildActionBar(act, listOf(Action(ReadmeIntro.buttonLabel(act), true) { ReadmeIntro.show(act) })))
        }

        val searchLp = LinearLayout.LayoutParams(-1, -2)
        searchLp.setMargins(dp(context, 14), dp(context, 12), dp(context, 14), 0)
        outer.addView(buildSearchField(context) { render(it) }, searchLp)

        outer.addView(
            buildActionBar(
                context,
                listOf(
                    Action(AppLang.t("🧾 تغییرات از نسخه…", "🧾 Changes since…"), false, onSince),
                    Action(AppLang.t("🌐 تازه‌سازی", "🌐 Refresh"), false, onRefresh)
                )
            )
        )

        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        outer.addView(
            buildActionBar(
                context,
                listOf(
                    Action(AppLang.t("صفحه Release", "Release page"), true, onRelease),
                    Action(AppLang.t("بستن", "Close"), false, onClose)
                )
            ),
            LinearLayout.LayoutParams(-1, -2)
        )
        return outer
    }

    /** یک ردیف از فهرست: نسخه، تعداد تغییرات و فلش؛ با لمس متن همان نسخه باز می‌شود. */
    private fun buildVersionRow(
        context: Context,
        entry: VersionEntry,
        isCurrent: Boolean,
        matchedItems: Int? = null,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 14))
            background = RippleDrawable(
                ColorStateList.valueOf(0x33808080),
                roundedBackground(context, color(context, android.R.attr.colorBackground), 18),
                roundedBackground(context, Color.WHITE, 18)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }

        val icon = text(context, "🏷️", 18f, false)
        icon.gravity = Gravity.CENTER
        row.addView(icon, LinearLayout.LayoutParams(dp(context, 34), dp(context, 34)))

        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 10), 0, dp(context, 10), 0)
        }
        val title = text(context, AppLang.t("نسخه ${entry.label}", "Version ${entry.label}"), 15f, true)
        title.setTextColor(primaryColor(context))
        column.addView(title)

        val count = entry.sections.sumOf { it.items.size }
        val sub = text(
            context,
            if (matchedItems != null) {
                AppLang.t("$matchedItems مورد مطابق جستجو", "$matchedItems matching items")
            } else {
                AppLang.t(
                    "$count تغییر در ${entry.sections.size} بخش",
                    "$count changes in ${entry.sections.size} sections"
                )
            },
            11f,
            false
        )
        sub.setTextColor(secondaryColor(context))
        column.addView(sub)
        row.addView(column, LinearLayout.LayoutParams(0, -2, 1f))

        if (isCurrent) {
            val onPrimary = onColor(primaryColor(context))
            val badge = text(context, AppLang.t("نسخهٔ فعلی", "Current"), 10f, true)
            badge.setTextColor(onPrimary)
            MainMenuApply.keepColor(badge)
            badge.gravity = Gravity.CENTER
            badge.setPadding(dp(context, 10), dp(context, 4), dp(context, 10), dp(context, 4))
            badge.background = roundedBackground(context, primaryColor(context), 50)
            val badgeLp = LinearLayout.LayoutParams(-2, -2)
            badgeLp.marginEnd = dp(context, 8)
            row.addView(badge, badgeLp)
        }

        val chevron = text(context, AppLang.t("◀", "▶"), 13f, true)
        chevron.setTextColor(secondaryColor(context))
        row.addView(chevron)
        return row
    }

    // ───────────────────────────────────────────────────────────────
    //  جستجو در فهرست نسخه‌ها
    // ───────────────────────────────────────────────────────────────

    /** کادر جستجو؛ رنگ‌ها صریح‌اند تا در تم روشن و تیره خوانا باشد. */
    private fun buildSearchField(context: Context, onChange: (String) -> Unit): EditText {
        val onSurface = textColor(context)
        val shape = GradientDrawable().apply {
            cornerRadius = dp(context, 14).toFloat()
            setColor(color(context, android.R.attr.colorBackground))
            setStroke(dp(context, 1), ColorUtils.setAlphaComponent(onSurface, 0x44))
        }
        return EditText(context).apply {
            hint = AppLang.t("🔍  جستجو در نسخه‌ها و تغییرات…", "🔍  Search versions and changes…")
            textSize = 13f
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            textDirection = AppLang.textDirection
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setTextColor(onSurface)
            setHintTextColor(ColorUtils.setAlphaComponent(onSurface, 0x88))
            MainMenuApply.keepColor(this)
            background = shape
            setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 10))
            setOnEditorActionListener { v, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.hideSoftInputFromWindow(v.windowToken, 0)
                    true
                } else {
                    false
                }
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    onChange(s?.toString().orEmpty())
                }
            })
        }
    }

    /** حروف عربی را فارسی و نیم‌فاصله را فاصله می‌کند تا جستجو دقیق‌تر شود. */
    private fun normalizeForSearch(value: String): String =
        value.lowercase()
            .replace('ي', 'ی')
            .replace('ك', 'ک')
            .replace("\u200C", " ")
            .replace("\u0640", "")
            .trim()

    /**
     * تعداد مورد‌های مطابق در یک نسخه. -1 یعنی کل نسخه مطابق است (جستجوی خالی یا مطابق با شمارهٔ نسخه)،
     * 0 یعنی نسخه مطابق نیست.
     */
    private fun matchedItems(entry: VersionEntry, query: String): Int {
        if (query.isEmpty() || normalizeForSearch(entry.label).contains(query)) return -1
        return entry.sections.sumOf { section ->
            section.items.count { normalizeForSearch(cleanBullet(it)).contains(query) }
        }
    }

    // ───────────────────────────────────────────────────────────────
    //  خواندن فایل‌های نسخه‌ها
    // ───────────────────────────────────────────────────────────────

    private fun loadHistory(context: Context): List<VersionEntry> {
        val local = readBundledHistory(context)
        val history = if (local.isNotEmpty()) local else readRemoteHistory()
        // نسخهٔ جاری همیشه همان متن «تغییرات نسخه» است
        val current = readBundledNotes(context)?.let { toEntry(AppInfo.shortVersion, it) } ?: return history
        return (listOf(current) + history).distinctBy { it.version }
            .sortedWith { a, b -> compareVersions(b.version, a.version) }
    }

    /** فایل‌های RELEASED_NOTES_<نسخه>.md داخل پوشهٔ release-notes در assets. */
    private fun readBundledHistory(context: Context): List<VersionEntry> = try {
        val names = context.assets.list(NOTES_DIR)?.filter { isHistoryFile(it) } ?: emptyList()
        names.mapNotNull { name ->
            val raw = context.assets.open("$NOTES_DIR/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
            toEntry(versionOf(name), raw)
        }.sortedWith { a, b -> compareVersions(b.version, a.version) }
    } catch (_: Exception) {
        emptyList()
    }

    /** اگر فایل‌ها داخل برنامه نبود: فهرست پوشهٔ release-notes مخزن را از GitHub می‌گیرد. */
    private fun readRemoteHistory(): List<VersionEntry> = try {
        val array = JSONArray(fetchText(CONTENTS_API))
        val names = (0 until array.length())
            .map { array.getJSONObject(it).optString("name") }
            .filter { isHistoryFile(it) }
        names.mapNotNull { name -> toEntry(versionOf(name), fetchText("$RAW_BASE/$name")) }
            .sortedWith { a, b -> compareVersions(b.version, a.version) }
    } catch (_: Exception) {
        emptyList()
    }

    private fun isHistoryFile(name: String): Boolean =
        name.startsWith(HISTORY_PREFIX) && name.endsWith(HISTORY_SUFFIX) &&
            name.length > HISTORY_PREFIX.length + HISTORY_SUFFIX.length &&
            !name.startsWith(DETAILS_PREFIX)

    /** RELEASED_NOTES_2.6.5.md ← 2.6.5 */
    private fun versionOf(fileName: String): String =
        fileName.removePrefix(HISTORY_PREFIX).removeSuffix(HISTORY_SUFFIX)

    private fun toEntry(version: String, raw: String): VersionEntry? {
        val cleaned = cleanNotes(raw)
        val sections = parseSections(extractChangelog(cleaned))
        if (sections.isEmpty()) return null
        return VersionEntry(version, sections, introLine(cleaned, version), versionLabel(cleaned, version))
    }

    /** خط اول هر فایل (فارسی یا English)؛ اگر نبود، خطی با همان قالب ساخته می‌شود. */
    private fun introLine(markdown: String, version: String): String {
        val prefix = if (AppLang.isEnglish) "Changes in " else "تغییرات در نسخه"
        return markdown.lines()
            .map { it.trim().trimStart('#', '-', '*', ' ') }
            .firstOrNull { it.startsWith(prefix) }
            ?: AppLang.t("تغییرات در نسخه $version اپلیکیشن", "Changes in version $version of the application")
    }

    /** از «تغییرات در نسخه 2.3.45 و 2.6.0 نسبت به …» بخش «2.3.45 و 2.6.0» را برمی‌دارد. */
    private fun versionLabel(markdown: String, version: String): String {
        val found = Regex("تغییرات در نسخه\\s+(\\d[0-9.]*(?:\\s*(?:و|،)\\s*\\d[0-9.]*)*)\\s+نسبت")
            .find(markdown)?.groupValues?.get(1) ?: return version
        return if (AppLang.isEnglish) found.replace(" و ", " and ").replace("،", ",") else found
    }

    // ───────────────────────────────────────────────────────────────
    //  جزئیات نسخه ← release-notes/RELEASED_NOTES_DETAILS_<نسخه>.md
    // ───────────────────────────────────────────────────────────────

    /** نسخهٔ تازهٔ مخزن دانلود (پیشنهادهای جدید) و اگر اینترنت نبود فایل همراه برنامه. */
    private fun showDetails(activity: Activity, version: String, label: String, intro: String) {
        Toast.makeText(activity, AppLang.t("در حال دریافت جزئیات نسخه…", "Fetching version details…"), Toast.LENGTH_SHORT).show()
        Thread {
            val name = "$DETAILS_PREFIX$version$HISTORY_SUFFIX"
            val raw = runCatching { fetchText("$RAW_BASE/$name") }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: runCatching {
                    activity.assets.open("$NOTES_DIR/$name").bufferedReader(Charsets.UTF_8).use { it.readText() }
                }.getOrDefault("")
            val sections = parseSections(extractChangelog(cleanNotes(raw)))
            Handler(Looper.getMainLooper()).post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                showCardDialog(activity, MenuTarget.CHANGELOG_HISTORY) { close ->
                    buildNotesView(
                        activity,
                        eyebrow = "📋  VERSION DETAILS",
                        title = AppLang.t("جزئیات نسخه $label", "Version $label details"),
                        subtitle = AppLang.t("اطلاعات، پیشنهادها و برنامهٔ نسخهٔ آینده", "Information, suggestions and next version plan"),
                        sections = sections,
                        emptyText = AppLang.t("جزئیاتی برای این نسخه منتشر نشده است.", "No details have been published for this version."),
                        intro = intro,
                        actions = buildActionBar(
                            activity,
                            listOf(
                                Action(AppLang.t("ارسال پیشنهاد", "Send a suggestion"), true) {
                                    close()
                                    MenuActionsHelper.showFeedbackDialog(activity)
                                },
                                Action(AppLang.t("بستن", "Close"), false, close)
                            )
                        )
                    )
                }
            }
        }.start()
    }

    private fun compareVersions(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** کامنت‌های راهنمای `<!-- -->` و جداکنندهٔ `---` را حذف می‌کند. */
    private fun cleanNotes(raw: String): String =
        raw.replace("\r\n", "\n").lines()
            .filterNot { val t = it.trim(); (t.startsWith("<!--") && t.endsWith("-->")) || t == "---" }
            .joinToString("\n")

    /** متن ساده را از آدرس می‌گیرد (برای حالتی که فایل داخل برنامه نباشد). */
    private fun fetchText(endpoint: String): String {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.setRequestProperty("User-Agent", "DabireIrani-App")
        return try {
            if (connection.responseCode !in 200..299) "" else connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            try { connection.disconnect() } catch (_: Exception) {}
        }
    }

    // ───────────────────────────────────────────────────────────────
    //  پنجره‌ها و دکمه‌های داخل کارت (خوانا در هر دو تم)
    // ───────────────────────────────────────────────────────────────

    /**
     * پنجرهٔ کارتی. دکمه‌ها داخل خود کارت ساخته می‌شوند (نه دکمه‌های پیش‌فرض AlertDialog)؛
     * چون پس‌زمینهٔ پنجره شفاف است و دکمه‌های پیش‌فرض روی صفحهٔ پشت پنجره می‌افتادند و در تم روشن دیده نمی‌شدند.
     */
    private fun showCardDialog(
        activity: Activity,
        target: MenuTarget,
        tall: Boolean = true,
        build: (close: () -> Unit) -> View
    ) {
        var ref: AlertDialog? = null
        val close: () -> Unit = {
            try { ref?.dismiss() } catch (_: Exception) {}
        }
        val dialog = AlertDialog.Builder(activity)
            .setView(build(close))
            .create()
        ref = dialog

        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            // برای کادر جستجو: صفحه‌کلید باز شود و پنجره کوچک شود، نه اینکه روی لیست بیفتد
            dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                if (tall) (activity.resources.displayMetrics.heightPixels * 0.88f).toInt()
                else ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        MainMenuApply.show(dialog, target)
    }

    private class Action(val label: String, val filled: Boolean, val onClick: () -> Unit)

    private fun buildActionBar(context: Context, actions: List<Action>): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(context, 14), dp(context, 10), dp(context, 14), dp(context, 14))
        }
        actions.forEachIndexed { index, action ->
            val lp = LinearLayout.LayoutParams(0, dp(context, 46), 1f)
            if (index > 0) lp.marginStart = dp(context, 8)
            bar.addView(actionButton(context, action), lp)
        }
        return bar
    }

    /**
     * دکمهٔ پر: پس‌زمینهٔ رنگ اصلی + متن با رنگِ متضاد؛ دکمهٔ حاشیه‌دار: روی رنگ سطح کارت با متن رنگ «روی سطح».
     * رنگ منو روی این دکمه‌ها اعمال نمی‌شود تا خوانایی در تم روشن و تیره حفظ شود.
     */
    private fun actionButton(context: Context, action: Action): TextView {
        val primary = primaryColor(context)
        val onSurface = textColor(context)
        val surface = color(context, com.google.android.material.R.attr.colorSurface)

        val shape = GradientDrawable().apply {
            cornerRadius = dp(context, 14).toFloat()
            if (action.filled) {
                setColor(primary)
            } else {
                setColor(surface)
                setStroke(dp(context, 1), ColorUtils.setAlphaComponent(onSurface, 0x66))
            }
        }

        return TextView(context).apply {
            text = action.label
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            textDirection = AppLang.textDirection
            setPadding(dp(context, 8), 0, dp(context, 8), 0)
            setTextColor(if (action.filled) onColor(primary) else onSurface)
            MainMenuApply.keepColor(this)
            background = RippleDrawable(
                ColorStateList.valueOf(0x33808080),
                shape,
                roundedBackground(context, Color.WHITE, 14)
            )
            isClickable = true
            isFocusable = true
            setOnClickListener { action.onClick() }
        }
    }

    /** رنگ خوانا (سیاه یا سفید) روی پس‌زمینهٔ داده‌شده. */
    private fun onColor(background: Int): Int =
        if (ColorUtils.calculateLuminance(background) > 0.55) Color.BLACK else Color.WHITE

    /** سربرگ رنگی کارت (همان ظاهر قبلی). */
    private fun buildHeader(
        context: Context,
        eyebrow: String,
        title: String,
        subtitle: String,
        badgeText: String
    ): View {
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 22), dp(context, 20), dp(context, 22), dp(context, 18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    color(context, androidx.appcompat.R.attr.colorPrimary),
                    color(context, com.example.persianfontkeyboard.R.attr.appAccent)
                )
            ).apply {
                cornerRadii = floatArrayOf(
                    dp(context, 24).toFloat(), dp(context, 24).toFloat(),
                    dp(context, 24).toFloat(), dp(context, 24).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
        }

        val eyebrowView = text(context, eyebrow, 11f, true)
        eyebrowView.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        eyebrowView.tag = MainMenuApply.KEEP_COLOR
        header.addView(eyebrowView)

        val titleView = text(context, title, 22f, true)
        titleView.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        titleView.tag = MainMenuApply.KEEP_COLOR
        titleView.setPadding(0, dp(context, 5), 0, 0)
        header.addView(titleView)

        val subtitleView = text(context, subtitle, 11f, false)
        subtitleView.setTextColor(0xCCFFFFFF.toInt())
        subtitleView.tag = MainMenuApply.KEEP_COLOR
        subtitleView.setPadding(0, dp(context, 5), 0, 0)
        header.addView(subtitleView)

        val badge = text(context, badgeText, 11f, true)
        badge.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        badge.tag = MainMenuApply.KEEP_COLOR
        badge.gravity = Gravity.CENTER
        badge.setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
        badge.background = roundedBackground(context, 0x33FFFFFF, 50)
        val badgeLp = LinearLayout.LayoutParams(-2, -2)
        badgeLp.gravity = Gravity.START
        badgeLp.topMargin = dp(context, 12)
        header.addView(badge, badgeLp)

        return header
    }

    private fun showErrorDialog(activity: Activity, target: MenuTarget = MenuTarget.CHANGELOG) {
        showCardDialog(activity, target, tall = false) { close ->
            buildErrorView(activity, close)
        }
    }

    private fun showContentDialog(activity: Activity, release: Release) {
        showCardDialog(activity, MenuTarget.CHANGELOG) { close ->
            buildContentView(activity, release, close)
        }
    }

    private fun buildLoadingView(context: Context): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 28), dp(context, 30), dp(context, 28), dp(context, 30))
            background = roundedBackground(
                context,
                color(context, com.google.android.material.R.attr.colorSurface),
                24
            )
        }

        val progress = ProgressBar(context)
        box.addView(progress, LinearLayout.LayoutParams(dp(context, 44), dp(context, 44)))

        val title = text(context, AppLang.t("در حال دریافت تغییرات نسخه…", "Fetching version changes…"), 16f, true)
        title.gravity = Gravity.CENTER
        title.setPadding(0, dp(context, 16), 0, 0)
        box.addView(title, LinearLayout.LayoutParams(-1, -2))

        val hint = text(context, AppLang.t("در حال همگام‌سازی با Release منتشرشده", "Syncing with the published Release"), 12f, false)
        hint.gravity = Gravity.CENTER
        hint.setTextColor(secondaryColor(context))
        box.addView(hint, LinearLayout.LayoutParams(-1, -2))

        return box
    }

    private fun buildErrorView(context: Context, onClose: () -> Unit): View {
        val box = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(
                context,
                color(context, com.google.android.material.R.attr.colorSurface),
                24
            )
        }

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(context, 28), dp(context, 30), dp(context, 28), dp(context, 8))
        }

        val title = text(context, AppLang.t("تغییرات در دسترس نیست", "Changes are not available"), 17f, true)
        title.gravity = Gravity.CENTER
        body.addView(title, LinearLayout.LayoutParams(-1, -2))

        val hint = text(
            context,
            AppLang.t("اتصال اینترنت برقرار نشد و برای این نسخه اطلاعات ذخیره‌شده‌ای وجود ندارد.", "No internet connection, and there is no saved information for this version."),
            12f,
            false
        )
        hint.gravity = Gravity.CENTER
        hint.setTextColor(secondaryColor(context))
        hint.setPadding(0, dp(context, 10), 0, 0)
        body.addView(hint, LinearLayout.LayoutParams(-1, -2))

        box.addView(body, LinearLayout.LayoutParams(-1, -2))
        box.addView(
            buildActionBar(context, listOf(Action(AppLang.t("بستن", "Close"), false, onClose))),
            LinearLayout.LayoutParams(-1, -2)
        )
        return box
    }

    private fun buildContentView(context: Activity, release: Release, onClose: () -> Unit): View {
        val version = release.tag.removePrefix("v")
        val shortVersion = version.split('.').take(3).joinToString(".")
        val cleaned = cleanNotes(release.body)
        val intro = introLine(cleaned, shortVersion)
        return buildNotesView(
            context,
            eyebrow = "📝  CHANGE LOG",
            title = AppLang.t("تغییرات نسخه $version", "Version $version changes"),
            subtitle = if (release.substitute) AppLang.t("نسخهٔ خواسته‌شده در دسترس نبود؛ این تغییرات نسخهٔ دیگری است", "The requested version wasn't available; these are another version's changes")
                else AppLang.t("همان محتوایی که در Release این نسخه منتشر شده است", "The same content published in this version's Release"),
            sections = parseSections(extractChangelog(release.body)),
            intro = intro,
            onDetails = { showDetails(context, shortVersion, versionLabel(cleaned, shortVersion), intro) },
            emptyText = AppLang.t("برای این Release، مورد قابل نمایشی در بخش تغییرات پیدا نشد.", "No displayable item was found in this Release's changes section."),
            actions = buildActionBar(
                context,
                listOf(
                    Action(AppLang.t("صفحه Release", "Release page"), true) { openUrl(context, release.url) },
                    Action(AppLang.t("بستن", "Close"), false, onClose)
                )
            )
        )
    }

    /** کارت کامل تغییرات: سربرگ + بخش‌ها (قابل اسکرول) + نوار دکمه‌ها (داخل خود کارت). */
    private fun buildNotesView(
        context: Context,
        eyebrow: String,
        title: String,
        subtitle: String,
        sections: List<Section>,
        emptyText: String,
        actions: View,
        intro: String = "",
        /** اگر داده شود دکمهٔ «جزئیات نسخه» نشان داده می‌شود. */
        onDetails: (() -> Unit)? = null
    ): View {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(
                context,
                color(context, com.google.android.material.R.attr.colorSurface),
                24
            )
        }

        val total = sections.sumOf { it.items.size }
        outer.addView(
            buildHeader(
                context,
                eyebrow,
                title,
                subtitle,
                if (onDetails == null && eyebrow.endsWith("DETAILS")) AppLang.t("✓  $total مورد", "✓  $total items")
                else AppLang.t("✓  $total تغییر ثبت‌شده", "✓  $total changes recorded")
            ),
            LinearLayout.LayoutParams(-1, -2)
        )

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (intro.isNotBlank()) {
            val line = text(context, intro, 13f, true)
            line.setPadding(dp(context, 6), dp(context, 4), dp(context, 6), dp(context, 10))
            content.addView(line)
        }
        if (onDetails != null) {
            (context as? Activity)?.let { act ->
                val chef = actionButton(act, Action(ReadmeIntro.buttonLabel(act), true) { ReadmeIntro.show(act) })
                content.addView(chef, LinearLayout.LayoutParams(-1, dp(act, 46)).apply { bottomMargin = dp(act, 8) })
            }
            val button = actionButton(context, Action(AppLang.t("📋 جزئیات نسخه", "📋 Version details"), false, onDetails))
            val lp = LinearLayout.LayoutParams(-1, dp(context, 44))
            lp.bottomMargin = dp(context, 10)
            content.addView(button, lp)
        }

        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        fun render(rawQuery: String) {
            val q = normalizeForSearch(rawQuery)
            list.removeAllViews()
            val found = if (q.isEmpty()) sections else sections.mapNotNull { section ->
                val hits = section.items.filter { normalizeForSearch(cleanBullet(it)).contains(q) }
                if (hits.isEmpty()) null else section.copy(items = hits)
            }
            if (found.isEmpty()) {
                val empty = text(context, if (q.isEmpty()) emptyText else AppLang.t("نتیجه‌ای پیدا نشد.", "No results found."), 14f, false)
                empty.setPadding(dp(context, 12), dp(context, 18), dp(context, 12), dp(context, 18))
                list.addView(empty)
            }
            found.forEachIndexed { index, section ->
                list.addView(buildSectionCard(context, section))
                if (index != found.lastIndex) list.addView(Space(context), LinearLayout.LayoutParams(1, dp(context, 8)))
            }
        }
        render("")
        content.addView(list)

        if (sections.isNotEmpty()) {
            val plain = plainText(title, sections)
            val searchLp = LinearLayout.LayoutParams(-1, -2)
            searchLp.setMargins(dp(context, 14), dp(context, 10), dp(context, 14), 0)
            outer.addView(buildSearchField(context) { render(it) }, searchLp)
            outer.addView(
                buildActionBar(
                    context,
                    listOf(
                        Action(AppLang.t("📋 رونوشت", "📋 Copy"), false) { copyText(context, plain) },
                        Action(AppLang.t("📤 اشتراک", "📤 Share"), false) { shareText(context, plain) },
                        Action(AppLang.t("🔊 شنیدن", "🔊 Listen"), false) { SpeechQuick.speak(context, plain) },
                        Action(AppLang.t("⏹ توقف", "⏹ Stop"), false) { SpeechQuick.stop() }
                    )
                )
            )
        }

        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        outer.addView(actions, LinearLayout.LayoutParams(-1, -2))

        return outer
    }

    private fun plainText(title: String, sections: List<Section>): String = buildString {
        append(title).append('\n')
        sections.forEach { section ->
            append('\n').append(section.title).append('\n')
            section.items.forEach { append("• ").append(cleanBullet(it)).append('\n') }
        }
    }

    private fun copyText(context: Context, value: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
            .setPrimaryClip(android.content.ClipData.newPlainText("changelog", value))
        Toast.makeText(context, AppLang.t("رونوشت شد", "Copied"), Toast.LENGTH_SHORT).show()
    }

    private fun shareText(context: Context, value: String) {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, value)
        runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
    }

    /** همهٔ تغییرات نسخه‌های تازه‌تر از نسخهٔ انتخابی، دسته‌بندی‌شده بر اساس بخش. */
    private fun showSince(activity: Activity, entries: List<VersionEntry>) {
        val labels = entries.drop(1).map { it.label }.toTypedArray()
        if (labels.isEmpty()) {
            Toast.makeText(activity, AppLang.t("فقط یک نسخه ثبت شده است", "Only one version is recorded"), Toast.LENGTH_SHORT).show()
            return
        }
        android.app.AlertDialog.Builder(activity)
            .setTitle(AppLang.t("از کدام نسخه به بعد؟", "Since which version?"))
            .setItems(labels) { _, i ->
                val merged = entries.take(i + 1).flatMap { it.sections }.groupBy { it.title }
                    .map { (title, group) -> Section(title, group.first().icon, group.flatMap { it.items }.distinct()) }
                showCardDialog(activity, MenuTarget.CHANGELOG_HISTORY) { close ->
                    buildNotesView(
                        activity,
                        eyebrow = "🧾  SUMMARY",
                        title = AppLang.t("تغییرات پس از نسخه ${labels[i]}", "Changes after version ${labels[i]}"),
                        subtitle = AppLang.t("جمع‌بندی ${i + 1} نسخه", "Summary of ${i + 1} versions"),
                        sections = merged,
                        emptyText = AppLang.t("موردی ثبت نشده است.", "No items recorded."),
                        actions = buildActionBar(activity, listOf(Action(AppLang.t("بستن", "Close"), false, close)))
                    )
                }
            }.showPersian()
    }

    /** نسخه‌های مخزن را می‌گیرد و با نسخه‌های همراه برنامه یکی می‌کند. */
    private fun refreshHistory(activity: Activity, current: List<VersionEntry>, close: () -> Unit) {
        Toast.makeText(activity, AppLang.t("در حال دریافت از اینترنت…", "Fetching from the internet…"), Toast.LENGTH_SHORT).show()
        Thread {
            val remote = readRemoteHistory()
            Handler(Looper.getMainLooper()).post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (remote.isEmpty()) {
                    Toast.makeText(activity, AppLang.t("دریافت ممکن نشد", "Couldn't fetch"), Toast.LENGTH_SHORT).show()
                    return@post
                }
                val installed = current.filter { it.version == AppInfo.shortVersion }
                val all = (installed + remote + current).distinctBy { it.version }
                    .sortedWith { a, b -> compareVersions(b.version, a.version) }
                close()
                showHistoryDialog(activity, all)
            }
        }.start()
    }

    private fun buildSectionCard(context: Context, section: Section): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 12))
            background = roundedBackground(
                context,
                color(context, android.R.attr.colorBackground),
                18
            )
        }

        val heading = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val icon = text(context, section.icon, 18f, false)
        icon.gravity = Gravity.CENTER
        heading.addView(icon, LinearLayout.LayoutParams(dp(context, 38), dp(context, 38)))

        val title = text(context, section.title, 15f, true)
        title.setTextColor(primaryColor(context))
        title.setPadding(dp(context, 10), 0, 0, 0)
        heading.addView(title, LinearLayout.LayoutParams(0, -2, 1f))

        val count = text(context, "${section.items.size}", 11f, true)
        count.gravity = Gravity.CENTER
        MainMenuApply.keepColor(count)
        count.background = roundedBackground(context, primaryColor(context), 50)
        count.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        heading.addView(count, LinearLayout.LayoutParams(dp(context, 32), dp(context, 28)))

        card.addView(heading)

        section.items.forEach { item ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.TOP
                setPadding(0, dp(context, 8), 0, 0)
            }

            val dot = text(context, "•", 16f, true)
            dot.setTextColor(primaryColor(context))
            row.addView(dot, LinearLayout.LayoutParams(dp(context, 18), -2))

            val body = text(context, cleanBullet(item), 13f, false)
            body.setTextColor(textColor(context))
            body.setLineSpacing(0f, 1.18f)
            row.addView(body, LinearLayout.LayoutParams(0, -2, 1f))

            card.addView(row)
        }

        return card
    }

    private fun loadRelease(activity: Activity, tag: String?, callback: (Release?) -> Unit) {
        val installedTag = "v${AppInfo.fullVersion}"
        val wantedTag = tag ?: installedTag
        // نسخهٔ نصب‌شده: مستقیم از فایل RELEASE_NOTES.md همراه برنامه (بدون اینترنت)
        if (wantedTag == installedTag) {
            val bundled = readBundledNotes(activity)
            if (bundled != null) {
                callback(Release(installedTag, bundled, "https://github.com/$REPO/releases/tag/$installedTag"))
                return
            }
        }
        // نسخهٔ دیگر (مثلاً نسخهٔ جدیدِ به‌روزرسانی) یا نبودن فایل: از GitHub Release
        Thread {
            val result = try {
                val exact = fetch("$API_BASE/tags/$wantedTag")
                if (exact != null) exact else fetch("$API_BASE/latest")
            } catch (_: Exception) {
                null
            }

            val finalResult = result ?: readCache(activity)

            Handler(Looper.getMainLooper()).post {
                if (finalResult != null) saveCache(activity, finalResult)
                callback(finalResult?.copy(substitute = finalResult.tag != wantedTag))
            }
        }.start()
    }

    private fun fetch(endpoint: String): Release? {
        val connection = URL(endpoint).openConnection() as HttpURLConnection
        connection.requestMethod = "GET"
        connection.connectTimeout = 10000
        connection.readTimeout = 10000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "DabireIrani-App")

        return try {
            if (connection.responseCode !in 200..299) return null

            val json = connection.inputStream.bufferedReader().use { it.readText() }
            val obj = JSONObject(json)

            val tag = obj.optString("tag_name", "").ifBlank { return null }
            val body = obj.optString("body", "")
            val url = obj.optString("html_url", "https://github.com/$REPO/releases")
            Release(tag, body, url)
        } finally {
            try { connection.disconnect() } catch (_: Exception) {}
        }
    }

    /**
     * محتوای release-notes/RELEASE_NOTES.md که هنگام بیلد داخل APK گذاشته شده؛ مثل workflow، خط‌های کامنت `<!-- -->` و
     * جداکنندهٔ `---` حذف می‌شوند. اگر فایل نباشد یا هیچ موردی («- ») نداشته باشد null.
     */
    private fun readBundledNotes(context: Context): String? = try {
        val raw = context.assets.open(NOTES_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val cleaned = cleanNotes(raw)
        if (cleaned.lines().any { it.trimStart().startsWith("- ") }) cleaned else null
    } catch (_: Exception) {
        null
    }

    private fun extractChangelog(body: String): String {
        if (body.isBlank()) return ""

        var normalized = body.replace("\r\n", "\n")

        // RELEASE_NOTES دو بخش دارد: فارسی (بالا) و English (بعد از «## 🇬🇧 English»)
        val marker = normalized.indexOf("## 🇬🇧 English")
        if (marker >= 0) {
            normalized = if (AppLang.isEnglish) {
                normalized.substring(marker + "## 🇬🇧 English".length).trim()
            } else {
                normalized.substring(0, marker).trim()
            }
            if (AppLang.isEnglish) return normalized
        }
        // زودترین تیتر شناخته‌شده؛ تا اگر نسخه‌ای ✨ نداشت یا ترتیب فرق کرد، بخشی جا نیفتد
        val start = listOf(
            "### ✨ ویژگی‌های جدید",
            "### 🐛 رفع باگ",
            "### 📚 مستندات",
            "### 🔧 بهبودها",
            "### 📌 سایر تغییرات"
        ).map { normalized.indexOf(it) }.filter { it >= 0 }.minOrNull()

        if (start == null) return normalized.trim()

        val tail = normalized.substring(start)
        val end = tail.indexOf("\n---")
        return if (end >= 0) tail.substring(0, end).trim() else tail.trim()
    }

    /** خط عنوانِ نسخه در بخش English (مثل «- Changes in 2.3.45 version») که آیتم تغییر حساب نمی‌شود. */
    private val englishVersionLine =
        Regex("(?i)^[-*\\s]*changes\\s+in\\s+(?:app\\s+)?(?:version\\s+)?v?\\d[0-9A-Za-z.\\-]*(?:\\s+version)?\\s*$")

    private fun parseSections(markdown: String): List<Section> {
        if (markdown.isBlank()) return emptyList()

        val lines = markdown.lines()
        val result = mutableListOf<Section>()
        var currentTitle: String? = null
        var currentIcon = "•"
        val items = mutableListOf<String>()

        fun flush() {
            val title = currentTitle ?: return
            if (items.isNotEmpty()) {
                result += Section(title, currentIcon, items.toList())
            }
            items.clear()
        }

        fun startSection(heading: String) {
            flush()
            // ✅ با code point کار می‌کنیم، نه Char: ایموجی‌ها surrogate pair هستند
            val cp = if (heading.isNotEmpty()) heading.codePointAt(0) else 0
            if (cp >= 0x2100) {
                val emoji = String(Character.toChars(cp))
                currentIcon = emoji
                currentTitle = heading.substring(emoji.length)
                    .trimStart('\uFE0F', ' ')
                    .ifEmpty { heading }
            } else {
                currentIcon = "•"
                currentTitle = heading
            }
        }

        lines.forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("### ")) {
                startSection(line.removePrefix("### ").trim())
            } else if (isEmojiHeading(line)) {
                // بخش English با تیتر بدون ### مثل «✨ New Features»
                startSection(line)
            } else if (line.startsWith("- ") && englishVersionLine.matches(line)) {
                // «- Changes in 2.3.45 version» فقط عنوان نسخه است، نه یک تغییر
            } else if (line.startsWith("- ")) {
                if (currentTitle == null) {
                    currentTitle = AppLang.t("سایر تغییرات", "Other changes")
                    currentIcon = "📌"
                }
                items += line.removePrefix("- ").trim()
            }
        }

        flush()
        return result
    }

    /** خط کوتاهی که با ایموجی بخش‌ها (✨ 🐛 🔧 📚 📌) شروع می‌شود و آیتم («- ») نیست. */
    private fun isEmojiHeading(line: String): Boolean {
        if (line.isEmpty() || line.length > 60 || line.startsWith("-") || line.startsWith("#")) return false
        return when (line.codePointAt(0)) {
            0x2728, 0x1F41B, 0x1F527, 0x1F4DA, 0x1F4CC -> true
            else -> false
        }
    }

    private fun cleanBullet(text: String): String =
        text.replace(Regex("\\[([^]]+)]\\([^)]*\\)"), "$1")
            .replace("`", "")
            .replace("**", "")
            .trim()

    private fun saveCache(context: Context, release: Release) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(TAG_KEY, release.tag)
            .putString(BODY_KEY, release.body)
            .putString(URL_KEY, release.url)
            .apply()
    }

    private fun readCache(context: Context): Release? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val tag = prefs.getString(TAG_KEY, null) ?: return null
        val body = prefs.getString(BODY_KEY, null) ?: return null
        val url = prefs.getString(URL_KEY, "https://github.com/$REPO/releases")
            ?: "https://github.com/$REPO/releases"
        return Release(tag, body, url)
    }

    private fun text(
        context: Context,
        value: String,
        sizeSp: Float,
        bold: Boolean
    ): TextView =
        TextView(context).apply {
            text = value
            textSize = sizeSp
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
            setTextColor(textColor(context))
            textDirection = AppLang.textDirection
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }

    private fun color(context: Context, attr: Int): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(attr, value, true)
        return if (value.resourceId != 0) {
            ContextCompat.getColor(context, value.resourceId)
        } else {
            value.data
        }
    }

    private fun primaryColor(context: Context): Int =
        color(context, androidx.appcompat.R.attr.colorPrimary)

    private fun textColor(context: Context): Int =
        color(context, com.google.android.material.R.attr.colorOnSurface)

    private fun secondaryColor(context: Context): Int {
        val value = TypedValue()
        context.theme.resolveAttribute(
            com.example.persianfontkeyboard.R.attr.appSecondaryText,
            value,
            true
        )
        return if (value.resourceId != 0)
            ContextCompat.getColor(context, value.resourceId)
        else value.data
    }

    private fun roundedBackground(context: Context, fill: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun openUrl(context: Context, url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(context, AppLang.t("باز کردن صفحه Release ممکن نشد", "Couldn't open the Release page"), Toast.LENGTH_SHORT).show()
        }
    }

    private class Space(context: Context) : View(context)
}
