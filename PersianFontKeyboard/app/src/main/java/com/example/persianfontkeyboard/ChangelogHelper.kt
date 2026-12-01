package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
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

    /** «کنترل تغییرات نسخه»: تغییرات نسخه‌های پیشین، از فایل RELEASED_NOTES.md (ریشهٔ مخزن؛ هنگام بیلد داخل APK می‌رود). */
    private const val HISTORY_ASSET = "RELEASED_NOTES.md"
    private const val HISTORY_REMOTE_URL =
        "https://raw.githubusercontent.com/$REPO/main/RELEASED_NOTES.md"

    private data class Release(val tag: String, val body: String, val url: String)
    private data class Section(val title: String, val icon: String, val items: List<String>)
    private data class VersionBlock(val version: String, val sections: List<Section>)

    private val noOpListener = DialogInterface.OnClickListener { _, _ -> }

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
    //  کنترل تغییرات نسخه (نسخه‌های پیشین) ← RELEASED_NOTES.md
    // ───────────────────────────────────────────────────────────────

    /**
     * تغییرات نسخه‌های پیشین را (هم‌سبک «تغییرات نسخه») نشان می‌دهد.
     * منبع: فایل RELEASED_NOTES.md همراه برنامه (بدون اینترنت)؛ اگر نبود، از مخزن دانلود گرفته می‌شود.
     * هر نسخه با تیتر «### تغییرات در نسخه X اپلیکیشن» (فارسی) یا «- Changes in X version» (English) شروع می‌شود.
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
            var blocks = readBundledHistory(activity)
            if (blocks.isEmpty()) blocks = try { parseHistory(fetchText(HISTORY_REMOTE_URL)) } catch (_: Exception) { emptyList() }

            Handler(Looper.getMainLooper()).post {
                try { if (loadingDialog.isShowing) loadingDialog.dismiss() } catch (_: Exception) {}
                if (activity.isFinishing || activity.isDestroyed) return@post
                if (blocks.isEmpty()) showErrorDialog(activity) else showHistoryDialog(activity, blocks)
            }
        }.start()
    }

    private fun showHistoryDialog(activity: Activity, blocks: List<VersionBlock>) {
        val dialog = AlertDialog.Builder(activity)
            .setView(buildHistoryView(activity, blocks))
            .setPositiveButton(AppLang.t("صفحه Release", "Release page"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), noOpListener)
            .create()

        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (activity.resources.displayMetrics.heightPixels * 0.88f).toInt()
            )
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                openUrl(activity, "https://github.com/$REPO/releases")
            }
        }
        MainMenuApply.show(dialog, MenuTarget.CHANGELOG_HISTORY)
    }

    private fun buildHistoryView(context: Context, blocks: List<VersionBlock>): View {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(
                context,
                color(context, com.google.android.material.R.attr.colorSurface),
                24
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 22), dp(context, 20), dp(context, 22), dp(context, 18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    color(context, com.google.android.material.R.attr.colorPrimary),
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

        val eyebrow = text(context, "📜  VERSION HISTORY", 11f, true)
        eyebrow.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        eyebrow.tag = MainMenuApply.KEEP_COLOR
        header.addView(eyebrow)

        val title = text(context, AppLang.t("کنترل تغییرات نسخه", "Version change control"), 22f, true)
        title.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        title.tag = MainMenuApply.KEEP_COLOR
        title.setPadding(0, dp(context, 5), 0, 0)
        header.addView(title)

        val subtitle = text(
            context,
            AppLang.t("تغییراتی که در نسخه‌های پیشین اپلیکیشن انجام شده است", "Changes made in the previous versions of the app"),
            11f,
            false
        )
        subtitle.setTextColor(0xCCFFFFFF.toInt())
        subtitle.tag = MainMenuApply.KEEP_COLOR
        subtitle.setPadding(0, dp(context, 5), 0, 0)
        header.addView(subtitle)

        val total = blocks.sumOf { b -> b.sections.sumOf { it.items.size } }
        val badge = text(
            context,
            AppLang.t("✓  ${blocks.size} نسخه  ·  $total تغییر ثبت‌شده", "✓  ${blocks.size} versions  ·  $total changes recorded"),
            11f,
            true
        )
        badge.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        badge.tag = MainMenuApply.KEEP_COLOR
        badge.gravity = Gravity.CENTER
        badge.setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
        badge.background = roundedBackground(context, 0x33FFFFFF, 50)
        val badgeLp = LinearLayout.LayoutParams(-2, -2)
        badgeLp.gravity = Gravity.START
        badgeLp.topMargin = dp(context, 12)
        header.addView(badge, badgeLp)

        outer.addView(header, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
        }
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        blocks.forEachIndexed { bi, block ->
            val label = if (block.version.isBlank()) {
                AppLang.t("نسخه‌های پیشین", "Previous versions")
            } else {
                AppLang.t("نسخه ${block.version}", "Version ${block.version}")
            }
            val pill = text(context, "🏷️  $label", 13f, true)
            pill.setTextColor(ContextCompat.getColor(context, android.R.color.white))
            MainMenuApply.keepColor(pill)
            pill.gravity = Gravity.CENTER
            pill.setPadding(dp(context, 14), dp(context, 7), dp(context, 14), dp(context, 7))
            pill.background = roundedBackground(context, primaryColor(context), 50)
            val pillLp = LinearLayout.LayoutParams(-2, -2)
            pillLp.gravity = Gravity.START
            pillLp.topMargin = dp(context, if (bi == 0) 6 else 14)
            pillLp.bottomMargin = dp(context, 8)
            content.addView(pill, pillLp)

            if (block.sections.isEmpty()) {
                val empty = text(context, AppLang.t("موردی ثبت نشده است.", "No items recorded."), 13f, false)
                empty.setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 6))
                content.addView(empty)
            } else {
                block.sections.forEachIndexed { si, section ->
                    content.addView(buildSectionCard(context, section))
                    if (si != block.sections.lastIndex) {
                        content.addView(Space(context), LinearLayout.LayoutParams(1, dp(context, 8)))
                    }
                }
            }
        }

        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        return outer
    }

    private fun readBundledHistory(context: Context): List<VersionBlock> = try {
        val raw = context.assets.open(HISTORY_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        parseHistory(raw)
    } catch (_: Exception) {
        emptyList()
    }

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

    private val faVersionHead = Regex("^###\\s*تغییرات\\s+در\\s+نسخه\\s*v?([0-9][0-9A-Za-z.\\-]*)")
    private val enVersionHead = Regex("(?i)^[-*\\s]*changes\\s+in\\s+(?:app\\s+)?(?:version\\s+)?v?([0-9][0-9A-Za-z.\\-]*)")

    /**
     * RELEASED_NOTES.md ← فهرست نسخه‌ها (هر کدام با بخش‌های ✨/🐛/🔧). کامنت‌های `<!-- -->` و `---` نادیده گرفته می‌شوند؛
     * بخش فارسی (بالا) و English (بعد از «## 🇬🇧 English») مثل RELEASE_NOTES.md جدا می‌شوند.
     */
    private fun parseHistory(raw: String): List<VersionBlock> {
        if (raw.isBlank()) return emptyList()
        var text = raw.replace("\r\n", "\n").lines()
            .filterNot { val t = it.trim(); (t.startsWith("<!--") && t.endsWith("-->")) || t == "---" }
            .joinToString("\n")

        val marker = "## 🇬🇧 English"
        val idx = text.indexOf(marker)
        if (idx >= 0) {
            text = if (AppLang.isEnglish) text.substring(idx + marker.length) else text.substring(0, idx)
        }

        val versions = mutableListOf<String>()
        val bodies = mutableListOf<StringBuilder>()
        var preface = StringBuilder()
        text.lines().forEach { line ->
            val t = line.trim()
            val m = faVersionHead.find(t) ?: enVersionHead.find(t)
            if (m != null) {
                versions += m.groupValues[1].trimEnd('.', '-')
                bodies += StringBuilder()
            } else if (bodies.isEmpty()) {
                preface.appendLine(line)
            } else {
                bodies.last().appendLine(line)
            }
        }

        val result = mutableListOf<VersionBlock>()
        if (versions.isEmpty()) {
            val sections = parseSections(preface.toString())
            if (sections.isNotEmpty()) result += VersionBlock("", sections)
        } else {
            versions.forEachIndexed { i, v ->
                val sections = parseSections(bodies[i].toString())
                if (sections.isNotEmpty()) result += VersionBlock(v, sections)
            }
        }
        return result
    }

    private fun showErrorDialog(activity: Activity) {
        val dialog = AlertDialog.Builder(activity)
            .setView(buildErrorView(activity))
            .setNegativeButton(AppLang.t("بستن", "Close"), noOpListener)
            .create()

        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        MainMenuApply.show(dialog, MenuTarget.CHANGELOG)
    }

    private fun showContentDialog(activity: Activity, release: Release) {
        val dialog = AlertDialog.Builder(activity)
            .setView(buildContentView(activity, release))
            .setPositiveButton(AppLang.t("صفحه Release", "Release page"), null)
            .setNegativeButton(AppLang.t("بستن", "Close"), noOpListener)
            .create()

        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.94f).toInt(),
                (activity.resources.displayMetrics.heightPixels * 0.88f).toInt()
            )

            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
                openUrl(activity, release.url)
            }
        }

        MainMenuApply.show(dialog, MenuTarget.CHANGELOG)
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

    private fun buildErrorView(context: Context): View {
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

        val title = text(context, AppLang.t("تغییرات در دسترس نیست", "Changes are not available"), 17f, true)
        title.gravity = Gravity.CENTER
        box.addView(title, LinearLayout.LayoutParams(-1, -2))

        val hint = text(
            context,
            AppLang.t("اتصال اینترنت برقرار نشد و برای این نسخه اطلاعات ذخیره‌شده‌ای وجود ندارد.", "No internet connection, and there is no saved information for this version."),
            12f,
            false
        )
        hint.gravity = Gravity.CENTER
        hint.setTextColor(secondaryColor(context))
        hint.setPadding(0, dp(context, 10), 0, 0)
        box.addView(hint, LinearLayout.LayoutParams(-1, -2))

        return box
    }

    private fun buildContentView(context: Context, release: Release): View {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(
                context,
                color(context, com.google.android.material.R.attr.colorSurface),
                24
            )
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 22), dp(context, 20), dp(context, 22), dp(context, 18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(
                    color(context, com.google.android.material.R.attr.colorPrimary),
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

        val eyebrow = text(context, "📝  CHANGE LOG", 11f, true)
        eyebrow.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        eyebrow.tag = MainMenuApply.KEEP_COLOR
        header.addView(eyebrow)

        val title = text(context, AppLang.t("تغییرات نسخه ${release.tag.removePrefix("v")}", "Version ${release.tag.removePrefix("v")} changes"), 22f, true)
        title.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        title.tag = MainMenuApply.KEEP_COLOR
        title.setPadding(0, dp(context, 5), 0, 0)
        header.addView(title)

        val subtitle = text(
            context,
            AppLang.t("همان محتوایی که در Release این نسخه منتشر شده است", "The same content published in this version's Release"),
            11f,
            false
        )
        subtitle.setTextColor(0xCCFFFFFF.toInt())
        subtitle.tag = MainMenuApply.KEEP_COLOR
        subtitle.setPadding(0, dp(context, 5), 0, 0)
        header.addView(subtitle)

        val sections = parseSections(extractChangelog(release.body))
        val total = sections.sumOf { it.items.size }

        val badge = text(context, AppLang.t("✓  $total تغییر ثبت‌شده", "✓  $total changes recorded"), 11f, true)
        badge.setTextColor(ContextCompat.getColor(context, android.R.color.white))
        badge.tag = MainMenuApply.KEEP_COLOR
        badge.gravity = Gravity.CENTER
        badge.setPadding(dp(context, 12), dp(context, 7), dp(context, 12), dp(context, 7))
        badge.background = roundedBackground(context, 0x33FFFFFF, 50)
        val badgeLp = LinearLayout.LayoutParams(-2, -2)
        badgeLp.gravity = Gravity.START
        badgeLp.topMargin = dp(context, 12)
        header.addView(badge, badgeLp)

        outer.addView(header, LinearLayout.LayoutParams(-1, -2))

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (sections.isEmpty()) {
            val empty = text(
                context,
                AppLang.t("برای این Release، مورد قابل نمایشی در بخش تغییرات پیدا نشد.", "No displayable item was found in this Release's changes section."),
                14f,
                false
            )
            empty.setPadding(dp(context, 12), dp(context, 18), dp(context, 12), dp(context, 18))
            content.addView(empty)
        } else {
            sections.forEachIndexed { index, section ->
                content.addView(buildSectionCard(context, section))
                if (index != sections.lastIndex) {
                    content.addView(Space(context), LinearLayout.LayoutParams(1, dp(context, 8)))
                }
            }
        }

        scroll.addView(content, ViewGroup.LayoutParams(-1, -2))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        return outer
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
                callback(finalResult)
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
     * محتوای RELEASE_NOTES.md که هنگام بیلد داخل APK گذاشته شده؛ مثل workflow، خط‌های کامنت `<!-- -->` و
     * جداکنندهٔ `---` حذف می‌شوند. اگر فایل نباشد یا هیچ موردی («- ») نداشته باشد null.
     */
    private fun readBundledNotes(context: Context): String? = try {
        val raw = context.assets.open("RELEASE_NOTES.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
        val cleaned = raw.replace("\r\n", "\n").lines()
            .filterNot { val t = it.trim(); (t.startsWith("<!--") && t.endsWith("-->")) || t == "---" }
            .joinToString("\n")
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
        val start = normalized.indexOf("### ✨ ویژگی‌های جدید")
            .takeIf { it >= 0 }
            ?: normalized.indexOf("### 🐛 رفع باگ")
                .takeIf { it >= 0 }
            ?: normalized.indexOf("### 📚 مستندات")
                .takeIf { it >= 0 }
            ?: normalized.indexOf("### 🔧 بهبودها")
                .takeIf { it >= 0 }
            ?: normalized.indexOf("### 📌 سایر تغییرات")
                .takeIf { it >= 0 }

        if (start == null) return normalized.trim()

        val tail = normalized.substring(start)
        val end = tail.indexOf("\n---")
        return if (end >= 0) tail.substring(0, end).trim() else tail.trim()
    }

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

        lines.forEach { raw ->
            val line = raw.trim()
            if (line.startsWith("### ")) {
                flush()
                val heading = line.removePrefix("### ").trim()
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

    private fun cleanBullet(text: String): String =
        text.replace(Regex("\\[([^]]+)]\\([^)]*\\)"), "$1")
            .replace("`", "")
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
        color(context, com.google.android.material.R.attr.colorPrimary)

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
