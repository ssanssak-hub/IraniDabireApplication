package com.example.persianfontkeyboard

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils

/**
 * اکشن‌های منوی کناری: درباره، سازندگان و مخلفات، بروزرسانی، اشتراک‌گذاری، بازخورد.
 * دیالوگ‌ها کارت‌محور و هم‌سبک با ChangelogHelper هستند.
 */
object MenuActionsHelper {

    private const val WEBSITE_URL = "https://ssanssak.ir"
    private const val GITHUB_URL = "https://github.com/ssanssak-hub/Ancient-Iranian-script-download-"
    private const val GITHUB_DISPLAY_URL = "github.com/ssanssak-hub/Ancient-Iranian-script-download-"
    private const val FEEDBACK_EMAIL = "support@ssanssak.ir"
    private const val DEVELOPER_NAME = "SanssAK"

    // =========================== رنگ‌ها و ابزارها ===========================

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private fun themeColor(context: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) ContextCompat.getColor(context, tv.resourceId) else tv.data
        } else fallback
    }

    private fun primary(context: Context): Int =
        themeColor(context, androidx.appcompat.R.attr.colorPrimary, 0xFF2E7D32.toInt())

    private fun surface(context: Context): Int =
        themeColor(context, com.google.android.material.R.attr.colorSurface, 0xFFFFFFFF.toInt())

    private fun onSurface(context: Context): Int =
        themeColor(context, com.google.android.material.R.attr.colorOnSurface, 0xFF1B1B1B.toInt())

    private fun accent(context: Context): Int =
        themeColor(context, R.attr.appAccent, primary(context))

    private fun secondary(context: Context): Int =
        themeColor(context, R.attr.appSecondaryText, 0xFF888888.toInt())

    private fun roundedBg(context: Context, fill: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(context, radiusDp).toFloat()
        }

    private fun text(
        context: Context,
        value: String,
        sizeSp: Float,
        bold: Boolean = false,
        color: Int = onSurface(context),
        rtl: Boolean = true
    ): TextView = TextView(context).apply {
        text = value
        textSize = sizeSp
        typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        setTextColor(color)
        if (rtl) {
            textDirection = AppLang.textDirection
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
        }
        setLineSpacing(0f, 1.2f)
    }

    /** ردیف عنوان «برچسب: مقدار» که در کارت‌های اطلاعاتی استفاده می‌شود. */
    private fun infoRow(context: Context, label: String, value: String, ltr: Boolean = false): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 4), 0, dp(context, 4))
            addView(
                text(context, label, 12f, color = secondary(context)),
                LinearLayout.LayoutParams(0, -2, 1f)
            )
            addView(
                text(context, value, 13f, bold = true).apply {
                    if (ltr) textDirection = View.TEXT_DIRECTION_LTR
                },
                LinearLayout.LayoutParams(0, -2, 1.2f).apply { marginStart = dp(context, 8) }
            )
        }

    /** پاراگراف توضیحی چندخطی. */
    private fun paragraph(context: Context, value: String): TextView =
        text(context, value, 12.5f).apply {
            setPadding(0, dp(context, 6), 0, dp(context, 6))
        }

    // =========================== اجزای طراحی جذاب ===========================

    /** عنوان بخش با ایموجی + رنگ اصلی. */
    private fun sectionHeader(context: Context, emoji: String, title: String): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 12), 0, dp(context, 6))
            addView(
                text(context, "$emoji  $title", 13f, bold = true, color = primary(context)),
                LinearLayout.LayoutParams(-2, -2)
            )
        }

    /** کارت رنگی با گوشه‌های گرد برای گروه‌بندی محتوا. */
    private fun cardContainer(context: Context): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 12))
            background = GradientDrawable().apply {
                setColor(ColorUtils.setAlphaComponent(primary(context), 20))
                cornerRadius = dp(context, 16).toFloat()
                setStroke(dp(context, 1), ColorUtils.setAlphaComponent(primary(context), 46))
            }
        }

    /** ردیف ویژگی با چک‌مارک سبز. */
    private fun featureRow(context: Context, value: String): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 5), 0, dp(context, 5))
            addView(
                text(context, "✓", 14f, bold = true, color = primary(context), rtl = false),
                LinearLayout.LayoutParams(dp(context, 22), -2)
            )
            addView(
                text(context, value, 12.5f).apply {
                    textDirection = AppLang.textDirection
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                },
                LinearLayout.LayoutParams(0, -2, 1f)
            )
        }

    /** چیپ کوچک با نام دبیره. */
    private fun scriptChip(context: Context, name: String): TextView =
        text(context, name, 11f, color = onSurface(context)).apply {
            gravity = Gravity.CENTER
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
            background = GradientDrawable().apply {
                setColor(ColorUtils.setAlphaComponent(primary(context), 31))
                cornerRadius = dp(context, 50).toFloat()
            }
        }

    /** ★ کارت لینک کلیک‌پذیر (نشان گرد + عنوان + توضیح + نشانی) — راست‌چین. */
    private fun linkCard(
        context: Context,
        emoji: String,
        title: String,
        url: String,
        description: String,
        onClick: () -> Unit
    ): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = AppLang.layoutDirection
        setPadding(dp(context, 14), dp(context, 14), dp(context, 14), dp(context, 14))
        background = GradientDrawable().apply {
            setColor(ColorUtils.setAlphaComponent(primary(context), 20))
            cornerRadius = dp(context, 18).toFloat()
            setStroke(dp(context, 1), ColorUtils.setAlphaComponent(primary(context), 46))
        }
        isClickable = true
        isFocusable = true
        setOnClickListener { onClick() }

        // نشان گرد با ایموجی (سمت راست)
        addView(
            text(context, emoji, 20f, rtl = false).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(ColorUtils.setAlphaComponent(primary(context), 40))
                }
            },
            LinearLayout.LayoutParams(dp(context, 44), dp(context, 44))
        )

        // ستون متن: عنوان، توضیح، نشانی
        addView(
            LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(context, 12), 0, dp(context, 8), 0)

                addView(text(context, title, 13.5f, bold = true, color = primary(context)))

                if (description.isNotEmpty()) {
                    addView(
                        text(context, description, 11f, color = secondary(context)).apply {
                            setPadding(0, dp(context, 3), 0, 0)
                        }
                    )
                }

                addView(
                    text(context, url, 11f, color = onSurface(context)).apply {
                        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
                        setPadding(0, dp(context, 6), 0, 0)
                        textDirection = View.TEXT_DIRECTION_LTR
                        textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    }
                )
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        // فلش (سمت چپ)
        addView(
            text(context, "↖", 16f, bold = true, color = primary(context), rtl = false).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(-2, -2)
        )
    }

    // =========================== کارت پایه دیالوگ ===========================

    private class Shell(
        val dialog: AlertDialog,
        val body: LinearLayout
    )

    private fun buildShell(
        activity: Activity,
        emoji: String,
        title: String,
        subtitle: String?,
        headerStart: Int = primary(activity),
        headerEnd: Int = accent(activity)
    ): Shell {
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(activity, surface(activity), 24)
        }

        // سربرگ گرادیانی با ایموجی و عنوان
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(activity, 20), dp(activity, 18), dp(activity, 20), dp(activity, 18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(headerStart, headerEnd)
            ).apply {
                cornerRadii = floatArrayOf(
                    dp(activity, 24).toFloat(), dp(activity, 24).toFloat(),
                    dp(activity, 24).toFloat(), dp(activity, 24).toFloat(),
                    0f, 0f, 0f, 0f
                )
            }
        }

        header.addView(
            text(activity, emoji, 24f, color = 0xFFFFFFFF.toInt(), rtl = false).apply {
                tag = MainMenuApply.KEEP_COLOR
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40))
        )

        val titleBox = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 12), 0, 0, 0)
        }
        titleBox.addView(
            text(activity, title, 16f, bold = true, color = 0xFFFFFFFF.toInt()).apply {
                tag = MainMenuApply.KEEP_COLOR
            }
        )
        if (!subtitle.isNullOrEmpty()) {
            titleBox.addView(
                text(activity, subtitle, 11f, color = 0xCCFFFFFF.toInt()).apply {
                    tag = MainMenuApply.KEEP_COLOR
                    setPadding(0, dp(activity, 3), 0, 0)
                }
            )
        }
        header.addView(titleBox, LinearLayout.LayoutParams(0, -2, 1f))

        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        val body = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 18), dp(activity, 14), dp(activity, 18), dp(activity, 12))
        }
        // محتوای بلند باید اسکرول شود تا دکمه‌های پایین کارت از صفحه بیرون نمانند
        root.addView(android.widget.ScrollView(activity).apply { addView(body) }, LinearLayout.LayoutParams(-1, -2))

        val dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.92f).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return Shell(dialog, body)
    }

    /** دکمه‌ی پر (اکشن اصلی). */
    private fun primaryButton(context: Context, label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(0xFFFFFFFF.toInt())
            tag = MainMenuApply.KEEP_COLOR
            minHeight = 0
            minWidth = 0
            backgroundTintList = ColorStateList.valueOf(primary(context))
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
            setOnClickListener { onClick() }
        }

    /** دکمه‌ی خطی (اکشن ثانویه). */
    private fun ghostButton(context: Context, label: String, onClick: () -> Unit): Button =
        Button(context).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            setTextColor(secondary(context))
            minHeight = 0
            minWidth = 0
            backgroundTintList = ColorStateList.valueOf(0x00000000)
            setPadding(dp(context, 14), dp(context, 8), dp(context, 14), dp(context, 8))
            setOnClickListener { onClick() }
        }

    /** ردیف دکمه‌ها در پایین کارت. */
    private fun buttonRow(
        context: Context,
        primaryLabel: String? = null,
        onPrimary: (() -> Unit)? = null,
        secondaryLabel: String? = null,
        onSecondary: (() -> Unit)? = null
    ): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.END
        setPadding(0, dp(context, 10), 0, 0)
        if (secondaryLabel != null && onSecondary != null) {
            addView(ghostButton(context, secondaryLabel, onSecondary))
        }
        if (primaryLabel != null && onPrimary != null) {
            addView(
                primaryButton(context, primaryLabel, onPrimary),
                LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(context, 6) }
            )
        }
    }

    // =========================== اطلاعات سازنده و نرم‌افزار ===========================

    /** سال‌های حق نشر (میلادی / شمسی) — سال نخستین انتشار. */
    private const val COPYRIGHT_YEARS = "۲۰۲۶ / ۱۴۰۵"

    private fun thinDivider(context: Context): View = View(context).apply {
        setBackgroundColor(ColorUtils.setAlphaComponent(onSurface(context), 28))
        layoutParams = LinearLayout.LayoutParams(-1, dp(context, 1)).apply {
            topMargin = dp(context, 8)
            bottomMargin = dp(context, 8)
        }
    }

    fun showAboutDeveloperDialog(activity: Activity) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "👤",
            title = AppLang.t("اطلاعات سازنده و نرم‌افزار", "Developer and software info"),
            subtitle = activity.getString(R.string.app_name)
        )
        // همهٔ محتوای این کارت راست‌چین است
        shell.body.layoutDirection = AppLang.layoutDirection

        // ─── چیپ‌های کوتاه ───
        shell.body.addView(
            LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutDirection = AppLang.layoutDirection
                val gap = dp(activity, 4)
                listOf(
                    AppLang.t("نسخه ${ver(AppInfo.fullVersion)}", "Version ${AppInfo.fullVersion}"),
                    AppLang.t("رایگان", "Free"),
                    AppLang.t("بدون تبلیغ", "No ads")
                ).forEach { label ->
                    addView(
                        scriptChip(activity, label),
                        LinearLayout.LayoutParams(-2, -2).apply { setMargins(gap, 0, gap, 0) }
                    )
                }
            },
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(activity, 6) }
        )

        // ─── کارت ۱: سازنده ───
        shell.body.addView(sectionHeader(activity, "🧑‍💻", AppLang.t("سازنده", "Developer")))
        val creatorCard = cardContainer(activity)
        creatorCard.addView(infoRow(activity, AppLang.t("نام سازنده", "Developer name"), DEVELOPER_NAME))
        creatorCard.addView(thinDivider(activity))
        creatorCard.addView(infoRow(activity, AppLang.t("ایمیل پشتیبانی", "Support email"), FEEDBACK_EMAIL, ltr = true))
        shell.body.addView(creatorCard, LinearLayout.LayoutParams(-1, -2))

        // ─── کارت ۲: نرم‌افزار ───
        shell.body.addView(sectionHeader(activity, "📱", AppLang.t("نرم‌افزار", "Software")))
        val appCard = cardContainer(activity)
        appCard.addView(infoRow(activity, AppLang.t("نام نرم‌افزار", "Software name"), activity.getString(R.string.app_name)))
        appCard.addView(thinDivider(activity))
        appCard.addView(infoRow(activity, AppLang.t("نسخه", "Version"), AppLang.t(ver(AppInfo.fullVersion), AppInfo.fullVersion)))
        appCard.addView(thinDivider(activity))
        appCard.addView(infoRow(activity, AppLang.t("شناسهٔ بسته", "Package ID"), StoreLinks.PACKAGE_ID, ltr = true))
        appCard.addView(thinDivider(activity))
        appCard.addView(infoRow(activity, AppLang.t("پلتفرم", "Platform"), AppLang.t("اندروید ۷ و بالاتر", "Android 7 and above")))
        shell.body.addView(appCard, LinearLayout.LayoutParams(-1, -2))

        // ─── حق نشر ───
        shell.body.addView(
            text(
                activity,
                AppLang.t("این نرم‌افزار توسط $DEVELOPER_NAME ساخته شده و تمامی حقوق مادی و معنوی آن متعلق به مؤلف اثر است. ", "This software was made by $DEVELOPER_NAME and all financial and moral rights belong to the author. ") +
                    AppLang.t("هرگونه کپی‌برداری، بازنشر یا استفادهٔ تجاری بدون اجازهٔ کتبی سازنده ممنوع است.", "Any copying, redistribution or commercial use without the developer's written permission is prohibited."),
                11.5f,
                color = secondary(activity)
            ).apply {
                setLineSpacing(0f, 1.35f)
                setPadding(dp(activity, 2), dp(activity, 14), dp(activity, 2), dp(activity, 4))
            },
            LinearLayout.LayoutParams(-1, -2)
        )
        shell.body.addView(
            text(
                activity,
                "© $COPYRIGHT_YEARS  •  $DEVELOPER_NAME",
                12f,
                bold = true,
                color = primary(activity),
                rtl = false
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 6), 0, dp(activity, 2))
            },
            LinearLayout.LayoutParams(-1, -2)
        )
        shell.body.addView(
            text(activity, AppLang.t("کلیهٔ حقوق محفوظ است.", "All rights reserved."), 11f, color = secondary(activity)).apply {
                gravity = Gravity.CENTER
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        InfoExtras.developer(activity, shell.body, FEEDBACK_EMAIL)
        shell.body.addView(buttonRow(activity, primaryLabel = AppLang.t("باشه", "OK"), onPrimary = { shell.dialog.dismiss() }))

        MainMenuApply.show(shell.dialog, MenuTarget.ABOUT_DEV)
    }

    // =========================== سازندگان و مخلفات ===========================

    fun showWebsiteDialog(activity: Activity) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "🌐",
            title = activity.getString(R.string.menu_creators_title),
            subtitle = activity.getString(R.string.website_dialog_subtitle)
        )
        shell.body.layoutDirection = AppLang.layoutDirection

        // ─────────────── متن معرفی ───────────────
        shell.body.addView(
            text(
                activity,
                activity.getString(R.string.website_dialog_intro),
                12.5f,
                color = secondary(activity)
            ).apply {
                setLineSpacing(0f, 1.3f)
                setPadding(0, dp(activity, 4), 0, dp(activity, 10))
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        // ─────────────── نسخه وب اپلیکیشن ───────────────
        shell.body.addView(
            linkCard(
                context = activity,
                emoji = "🖥",
                title = activity.getString(R.string.website_dialog_website_title),
                url = WEBSITE_URL.removePrefix("https://"),
                description = activity.getString(R.string.website_dialog_website_desc),
                onClick = { openUrl(activity, WEBSITE_URL) }
            ),
            LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(activity, 10) }
        )

        // ─────────────── مخزن اپلیکیشن در گیت‌هاب ───────────────
        shell.body.addView(
            linkCard(
                context = activity,
                emoji = "🐙",
                title = activity.getString(R.string.website_dialog_github_title),
                url = GITHUB_DISPLAY_URL,
                description = activity.getString(R.string.website_dialog_github_desc),
                onClick = { openUrl(activity, GITHUB_URL) }
            ),
            LinearLayout.LayoutParams(-1, -2)
        )

        // ─────────────── پیام پایانی ───────────────
        shell.body.addView(
            text(
                activity,
                activity.getString(R.string.website_dialog_footer),
                11.5f,
                color = secondary(activity)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 14), 0, dp(activity, 4))
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        InfoExtras.creators(activity, shell.body, GITHUB_URL)

        // ─────────────── دکمه بستن ───────────────
        shell.body.addView(
            buttonRow(
                activity,
                primaryLabel = activity.getString(R.string.website_dialog_close),
                onPrimary = { shell.dialog.dismiss() }
            )
        )

        MainMenuApply.show(shell.dialog, MenuTarget.WEBSITE)
    }

    // =========================== درباره اپلیکیشن ===========================

    fun showAboutAppDialog(activity: Activity) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "📜",
            title = activity.getString(R.string.about_app_title),
            subtitle = AppLang.t("نسخه ${ver(AppInfo.fullVersion)}", "Version ${AppInfo.fullVersion}")
        )

        // ─────────────── معرفی ───────────────
        shell.body.addView(
            text(
                activity,
                activity.getString(R.string.about_app_intro),
                12.5f,
                color = secondary(activity)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 4), 0, dp(activity, 12))
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        // ─────────────── ویژگی‌های کلیدی ───────────────
        shell.body.addView(
            sectionHeader(
                activity,
                "✨",
                activity.getString(R.string.about_app_features_header)
            )
        )

        val featuresCard = cardContainer(activity)
        listOf(
            R.string.about_app_feature_1,
            R.string.about_app_feature_2,
            R.string.about_app_feature_3,
            R.string.about_app_feature_4,
            R.string.about_app_feature_5
        ).forEach { resId ->
            featuresCard.addView(featureRow(activity, activity.getString(resId)))
        }
        shell.body.addView(featuresCard, LinearLayout.LayoutParams(-1, -2))

        // ─────────────── راهنمای استفاده ───────────────
        shell.body.addView(
            sectionHeader(
                activity,
                "🎯",
                activity.getString(R.string.about_app_guide_header)
            )
        )

        val guideCard = cardContainer(activity)
        guideCard.addView(
            text(
                activity,
                activity.getString(R.string.about_app_guide_text),
                12.5f
            ).apply {
                setLineSpacing(0f, 1.3f)
            },
            LinearLayout.LayoutParams(-1, -2)
        )
        shell.body.addView(guideCard, LinearLayout.LayoutParams(-1, -2))

        // ─────────────── دبیره‌های پشتیبانی‌شده (چیپ‌ها) ───────────────
        shell.body.addView(
            sectionHeader(
                activity,
                "📚",
                activity.getString(R.string.about_app_scripts_header)
            )
        )

        val scripts = listOf(
            AppLang.t("پارسی باستان", "Old Persian"), AppLang.t("پهلوی کتابی", "Book Pahlavi"), AppLang.t("پهلوی زبوری", "Psalter Pahlavi"),
            AppLang.t("پهلوی سنگ‌نبشته‌ای", "Inscriptional Pahlavi"), AppLang.t("اوستایی", "Avestan"), AppLang.t("مانوی", "Manichaean"),
            AppLang.t("پارتی", "Parthian"), AppLang.t("آرامی", "Aramaic"), AppLang.t("سغدی باستان", "Old Sogdian"), AppLang.t("سغدی", "Sogdian"),
            AppLang.t("خوارزمی", "Khwarezmian"), AppLang.t("الیمایی", "Elymaic"), AppLang.t("عربی", "Arabic")
        )
        val chipFlow = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
        }

        // چیپ‌ها را در ردیف‌های ۳تایی می‌چینیم
        scripts.chunked(3).forEach { rowItems ->
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(activity, 4), 0, dp(activity, 4))
            }
            rowItems.forEach { name ->
                row.addView(
                    scriptChip(activity, name),
                    LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(activity, 6) }
                )
            }
            chipFlow.addView(row)
        }
        shell.body.addView(chipFlow, LinearLayout.LayoutParams(-1, -2))

        // ─────────────── پیام پایانی ───────────────
        shell.body.addView(
            text(
                activity,
                activity.getString(R.string.about_app_made_with_love),
                11.5f,
                color = secondary(activity)
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(activity, 14), 0, dp(activity, 4))
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        InfoExtras.about(activity, shell.body)

        // ─────────────── دکمه ───────────────
        shell.body.addView(
            buttonRow(
                activity,
                primaryLabel = activity.getString(R.string.about_app_ok),
                onPrimary = { shell.dialog.dismiss() }
            )
        )

        MainMenuApply.show(shell.dialog, MenuTarget.ABOUT_APP)
    }

    // =========================== بروزرسانی ===========================

    /** رقم فارسی فقط در رابط فارسی. */
    private fun ver(v: String): String = AppLang.t(TehranTime.faDigits(v), v)


    /**
     * «استعلام نسخهٔ جدید»: دو گزینه دارد — استعلام دستی (همین الان) و استعلام خودکار
     * (اعلان هنگام انتشار نسخهٔ جدید). هیچ‌کدام چیزی دانلود یا نصب نمی‌کنند.
     */
    fun openUpdatePage(activity: Activity) {
        showUpdateModeDialog(activity)
    }

    private fun showUpdateModeDialog(activity: Activity) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "🔄",
            title = AppLang.t("استعلام نسخهٔ جدید", "Check for a new version"),
            subtitle = AppLang.t("نسخهٔ نصب‌شده: ${ver(AppInfo.fullVersion)}", "Installed version: ${ver(AppInfo.fullVersion)}")
        )

        // ─── ۱) استعلام دستی ───
        shell.body.addView(sectionHeader(activity, "🔎", AppLang.t("استعلام دستی وجود نسخهٔ جدید", "Manual check for a new version")))
        shell.body.addView(
            paragraph(
                activity,
                AppLang.t("همین الان بررسی می‌کند نسخهٔ تازه‌تری منتشر شده یا نه، و تاریخ و ساعت (وقت تهران) نسخهٔ جدید و نسخهٔ نصب‌شده را نشان می‌دهد.", "Checks right now whether a newer version has been released, and shows the date and time (Tehran time) of the new version and of the installed version.")
            )
        )
        shell.body.addView(
            primaryButton(activity, AppLang.t("بررسی همین الان", "Check now")) {
                shell.dialog.dismiss()
                showCheckingDialog(activity)
            },
            LinearLayout.LayoutParams(-1, -2)
        )

        // ─── ۲) استعلام خودکار ───
        shell.body.addView(sectionHeader(activity, "🔔", AppLang.t("استعلام خودکار وجود نسخهٔ جدید", "Automatic check for a new version")))
        shell.body.addView(
            paragraph(
                activity,
                AppLang.t("اگر فعال باشد، هر وقت نسخهٔ جدید منتشر شود با اعلان خبرتان می‌کنم و شمارهٔ نسخه، تاریخ هجری شمسی و ساعت انتشار (به وقت تهران) را اعلام می‌کنم.", "If enabled, whenever a new version is released I'll notify you and announce the version number, the Solar Hijri date and the release time (Tehran time).")
            )
        )
        val autoSwitch = androidx.appcompat.widget.SwitchCompat(activity).apply {
            text = AppLang.t("استعلام خودکار فعال باشد", "Automatic check enabled")
            textSize = 13f
            setTextColor(onSurface(activity))
            isChecked = UpdateAutoCheck.isEnabled(activity)
            setOnCheckedChangeListener { _, on ->
                UpdateAutoCheck.setEnabled(activity, on)
                if (on) {
                    requestNotificationPermissionIfNeeded(activity)
                    Toast.makeText(
                        activity,
                        AppLang.t("استعلام خودکار فعال شد؛ با انتشار نسخهٔ جدید اعلان می‌گیرید", "Automatic check enabled; you'll get a notification when a new version is released"),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    Toast.makeText(activity, AppLang.t("استعلام خودکار غیرفعال شد", "Automatic check disabled"), Toast.LENGTH_SHORT).show()
                }
            }
        }
        shell.body.addView(autoSwitch, LinearLayout.LayoutParams(-1, -2))
        UpdateExtras.addTo(activity, shell.body)

        shell.body.addView(buttonRow(activity, primaryLabel = AppLang.t("بستن", "Close"), onPrimary = { shell.dialog.dismiss() }))
        MainMenuApply.show(shell.dialog, MenuTarget.UPDATE)
    }

    /** اندروید ۱۳ به بالا: برای نشان‌دادن اعلان باید اجازه گرفته شود. */
    private fun requestNotificationPermissionIfNeeded(activity: Activity) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        val perm = android.Manifest.permission.POST_NOTIFICATIONS
        if (ContextCompat.checkSelfPermission(activity, perm) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            androidx.core.app.ActivityCompat.requestPermissions(activity, arrayOf(perm), 4711)
        }
    }

    /** دو ردیف «تاریخ نسخهٔ جدید / نسخهٔ نصب‌شده» با تاریخ شمسی و وقت تهران. */
    private fun addVersionDates(
        activity: Activity,
        body: LinearLayout,
        publishedAt: Long,
        installedAt: Long
    ) {
        body.addView(infoRow(activity, AppLang.t("تاریخ انتشار نسخهٔ پایدار", "Stable version release date"), TehranTime.full(publishedAt)))
        body.addView(infoRow(activity, AppLang.t("تاریخ نسخهٔ نصب‌شده", "Installed version date"), TehranTime.full(installedAt)))
    }

    /** کارت «نسخهٔ در حال توسعه» با تاریخ انتشار و هشدار نصب‌نکردن. */
    private fun addDevVersion(activity: Activity, body: LinearLayout, dev: UpdateChecker.DevRelease?) {
        if (dev == null) return
        body.addView(sectionHeader(activity, "🧪", AppLang.t("نسخهٔ در حال توسعه", "Version in development")))
        body.addView(infoRow(activity, AppLang.t("شمارهٔ نسخه", "Version number"), ver(dev.version)))
        if (dev.publishedAt > 0L) {
            body.addView(infoRow(activity, AppLang.t("تاریخ انتشار", "Release date"), TehranTime.full(dev.publishedAt)))
        }
        body.addView(paragraph(activity, AppLang.t(
            "⚠️ این نسخه هنوز آزمایشی است و ممکن است خطا داشته باشد یا به داده‌هایتان آسیب بزند. لطفاً آن را نصب نکنید.",
            "⚠️ This version is still experimental; it may have bugs or damage your data. Please don't install it."
        )))
    }

    private fun Activity.isAlive(): Boolean = !isFinishing && !isDestroyed

    private fun showCheckingDialog(activity: Activity) {
        // دیالوگ لودینگ
        var loadingDialog: AlertDialog? = null
        if (true) {
            val box = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(activity, 26), dp(activity, 28), dp(activity, 26), dp(activity, 28))
                background = roundedBg(activity, surface(activity), 22)
            }
            box.addView(ProgressBar(activity), LinearLayout.LayoutParams(dp(activity, 40), dp(activity, 40)))
            box.addView(
                text(activity, AppLang.t("در حال بررسی آخرین نسخه…", "Checking for the latest version…"), 14f, bold = true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(activity, 14), 0, 0)
                },
                LinearLayout.LayoutParams(-1, -2)
            )
            box.addView(
                text(activity, AppLang.t("اتصال به سرور بروزرسانی", "Connecting to the update server"), 11f, color = secondary(activity)).apply {
                    gravity = Gravity.CENTER
                },
                LinearLayout.LayoutParams(-1, -2)
            )

            loadingDialog = AlertDialog.Builder(activity).setView(box).setCancelable(true).create()
            loadingDialog.setOnShowListener {
                loadingDialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
                loadingDialog.window?.setLayout(
                    (activity.resources.displayMetrics.widthPixels * 0.86f).toInt(),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            MainMenuApply.show(loadingDialog, MenuTarget.UPDATE)
        }

        UpdateChecker.checkForUpdate(activity) { result ->
            try { if (loadingDialog?.isShowing == true) loadingDialog.dismiss() } catch (_: Exception) {}
            UpdateExtras.record(activity.applicationContext, result)
            if (!activity.isAlive()) return@checkForUpdate

            when (result) {
                is UpdateChecker.CheckResult.UpToDate -> showUpToDateDialog(activity, result)
                is UpdateChecker.CheckResult.UpdateAvailable -> showUpdateAvailableDialog(activity, result)
                is UpdateChecker.CheckResult.Error -> showErrorDialog(activity, result.message)
            }
        }
    }

    private fun showUpToDateDialog(activity: Activity, info: UpdateChecker.CheckResult.UpToDate) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = if (info.aheadOfStable) "⚠️" else "✅",
            title = AppLang.t("بروزرسانی", "Update"),
            subtitle = if (info.aheadOfStable) AppLang.t("نسخهٔ پایدار را نصب نکرده‌اید", "You're not on the stable version")
                else AppLang.t("شما به‌روز هستید", "You're up to date"),
            headerStart = if (info.aheadOfStable) 0xFFE65100.toInt() else 0xFF2E7D32.toInt(),
            headerEnd = if (info.aheadOfStable) 0xFFF57C00.toInt() else 0xFF388E3C.toInt()
        )
        shell.body.addView(paragraph(activity, if (info.aheadOfStable) AppLang.t(
            "⚠️ شما نسخهٔ پایدار را نصب نکرده‌اید؛ نسخهٔ نصب‌شده آزمایشی است. لطفاً نسخهٔ پایدار را نصب کنید.\n\nاندروید معمولاً اجازهٔ نصب نسخهٔ قدیمی‌تر روی نسخهٔ جدیدتر را نمی‌دهد. اول از داده‌هایتان پشتیبان بگیرید، بعد برنامه را حذف و نسخهٔ پایدار را نصب کنید.",
            "⚠️ You haven't installed the stable version; your installed version is experimental. Please install the stable version.\n\nAndroid usually won't install an older version over a newer one. Back up your data first, then uninstall the app and install the stable version."
        ) else AppLang.t("شما از آخرین نسخه استفاده می‌کنید.", "You are using the latest version.")))
        shell.body.addView(infoRow(activity, AppLang.t("نسخه فعلی", "Current version"), ver(AppInfo.fullVersion)))
        if (info.latestVersion.isNotEmpty()) {
            shell.body.addView(infoRow(activity, AppLang.t("آخرین نسخهٔ پایدار", "Latest stable version"), ver(info.latestVersion)))
        }
        addVersionDates(activity, shell.body, info.publishedAt, info.installedAt)
        addDevVersion(activity, shell.body, info.dev)
        if (info.aheadOfStable) {
            val storeUrl = StoreLinks.pageUrl(StoreLinks.detect(activity))
            shell.body.addView(buttonRow(
                activity,
                primaryLabel = AppLang.t("دریافت نسخهٔ پایدار", "Get the stable version"),
                onPrimary = {
                    shell.dialog.dismiss()
                    openUrl(activity, storeUrl ?: info.releaseUrl.ifEmpty { WEBSITE_URL })
                },
                secondaryLabel = AppLang.t("بعداً", "Later"),
                onSecondary = { shell.dialog.dismiss() }
            ))
        } else {
            shell.body.addView(buttonRow(activity, primaryLabel = AppLang.t("باشه", "OK"), onPrimary = { shell.dialog.dismiss() }))
        }
        MainMenuApply.show(shell.dialog, MenuTarget.UPDATE)
    }

    private fun showErrorDialog(activity: Activity, message: String) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "⚠️",
            title = AppLang.t("خطا در بررسی بروزرسانی", "Error checking for updates"),
            subtitle = null,
            headerStart = 0xFFC62828.toInt(),
            headerEnd = 0xFFE53935.toInt()
        )
        shell.body.addView(paragraph(activity, message))
        shell.body.addView(primaryButton(activity, AppLang.t("تلاش دوباره", "Try again")) {
            shell.dialog.dismiss()
            showCheckingDialog(activity)
        }, LinearLayout.LayoutParams(-1, -2))
        shell.body.addView(buttonRow(
            activity,
            primaryLabel = AppLang.t("باشه", "OK"),
            onPrimary = { shell.dialog.dismiss() },
            secondaryLabel = AppLang.t("سایت", "Website"),
            onSecondary = { openUrl(activity, WEBSITE_URL) }
        ))
        MainMenuApply.show(shell.dialog, MenuTarget.UPDATE)
    }

    private fun showUpdateAvailableDialog(
        activity: Activity,
        info: UpdateChecker.CheckResult.UpdateAvailable
    ) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "🚀",
            title = AppLang.t("بروزرسانی موجود است", "Update available"),
            subtitle = if (info.fromStore) AppLang.t("نسخهٔ تازه در فروشگاه", "A new version in the store")
                else AppLang.t("نسخه ${ver(info.latestVersion)}", "Version ${info.latestVersion}"),
            headerStart = 0xFF1565C0.toInt(),
            headerEnd = 0xFF1E88E5.toInt()
        )

        shell.body.addView(infoRow(activity, AppLang.t("نسخه فعلی", "Current version"), ver(AppInfo.fullVersion)))
        shell.body.addView(infoRow(
            activity,
            if (info.fromStore) AppLang.t("شمارهٔ ساخت جدید", "New build number") else AppLang.t("نسخه جدید", "New version"),
            ver(info.latestVersion)
        ))
        if (!info.fromStore) addVersionDates(activity, shell.body, info.publishedAt, info.installedAt)
        if (info.fileSize > 0) {
            shell.body.addView(infoRow(activity, AppLang.t("حجم فایل", "File size"), UpdateChecker.formatFileSize(info.fileSize)))
        }
        addDevVersion(activity, shell.body, info.dev)
        val store = StoreLinks.detect(activity)
        val storeUrl = StoreLinks.pageUrl(store)
        shell.body.addView(
            paragraph(
                activity,
                if (storeUrl != null)
                    AppLang.t("نسخهٔ جدیدی منتشر شده است. برنامه خودش چیزی دانلود یا نصب نمی‌کند؛ برای بروزرسانی، صفحهٔ برنامه را در ${store.faName} باز کنید.", "A new version has been released. The app doesn't download or install anything by itself; to update, open the app's page in ${store.faName}.")
                else
                    AppLang.t("نسخهٔ جدیدی منتشر شده است. برنامه خودش چیزی دانلود یا نصب نمی‌کند؛ نسخهٔ جدید را از فروشگاهی که برنامه را از آن گرفته‌اید یا از صفحهٔ دانلود دریافت کنید.", "A new version has been released. The app doesn't download or install anything by itself; get the new version from the store you installed the app from, or from the download page.")
            )
        )

        shell.body.addView(buttonRow(
            activity,
            primaryLabel = if (storeUrl != null) AppLang.t("باز کردن صفحهٔ برنامه در ${store.faName}", "Open the app page in ${store.faName}") else AppLang.t("باز کردن صفحهٔ دانلود", "Open the download page"),
            onPrimary = {
                shell.dialog.dismiss()
                openUrl(activity, storeUrl ?: info.releaseUrl.ifEmpty { WEBSITE_URL })
            },
            secondaryLabel = AppLang.t("بعداً", "Later"),
            onSecondary = { shell.dialog.dismiss() }
        ))
        if (!info.fromStore) {
            shell.body.addView(buttonRow(
                activity,
                primaryLabel = AppLang.t("مشاهده تغییرات", "View changes"),
                onPrimary = {
                    shell.dialog.dismiss()
                    ChangelogHelper.show(activity, "v${info.latestVersion}")
                }
            ))
        }

        UpdateExtras.addAvailable(activity, shell.body, info)

        MainMenuApply.show(shell.dialog, MenuTarget.UPDATE)
    }

    // =========================== اشتراک‌گذاری ===========================

    /**
     * متن اشتراک: اگر برنامه از مایکت / کافه‌بازار / گوگل‌پلی نصب شده باشد، فقط پیوند صفحهٔ
     * برنامه در همان فروشگاه (با نام فروشگاه) فرستاده می‌شود. هیچ پیوند نصب یا دانلود مستقیمی
     * در متن نیست؛ برای نصب‌های دیگر هم فقط «نسخه وب اپلیکیشن» معرفی می‌شود.
     */
    private fun buildShareText(activity: Activity): String {
        val intro = AppLang.t("دبیره ایرانی؛ کیبورد و واژه‌پرداز دبیره‌های باستانی و نوین ایرانی", "Iranian Script; a keyboard and word processor for ancient and modern Iranian scripts")
        val store = StoreLinks.detect(activity)
        val storeUrl = StoreLinks.pageUrl(store)
        return if (storeUrl != null) {
            AppLang.t("$intro\n\nدریافت از ${store.faName}:\n$storeUrl", "$intro\n\nGet it from ${store.faName}:\n$storeUrl")
        } else {
            AppLang.t("$intro\n\nنسخه وب اپلیکیشن:\n$WEBSITE_URL", "$intro\n\nWeb version of the app:\n$WEBSITE_URL")
        }
    }

    fun shareApp(activity: Activity) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, AppLang.t("دبیره ایرانی", "Iranian Script"))
            putExtra(Intent.EXTRA_TEXT, buildShareText(activity))
        }
        try {
            activity.startActivity(Intent.createChooser(intent, AppLang.t("اشتراک‌گذاری برنامه", "Share the app")))
        } catch (e: Exception) {
            Toast.makeText(activity, AppLang.t("اشتراک‌گذاری ممکن نشد", "Sharing wasn't possible"), Toast.LENGTH_SHORT).show()
        }
    }

    // =========================== انتقادات و پیشنهادات ===========================

    fun showFeedbackDialog(activity: Activity) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "✉️",
            title = AppLang.t("انتقادات و پیشنهادات", "Feedback and suggestions"),
            subtitle = AppLang.t("پیام شما مستقیم به سازنده می‌رسد", "Your message goes directly to the developer")
        )

        val view = LayoutInflater.from(activity).inflate(R.layout.dialog_feedback, null)
        val form = FeedbackForm(activity, view)
        shell.body.addView(view, LinearLayout.LayoutParams(-1, -2))

        shell.body.addView(buttonRow(
            activity,
            primaryLabel = AppLang.t("ارسال با ایمیل", "Send by email"),
            onPrimary = { if (form.sendEmail(FEEDBACK_EMAIL)) shell.dialog.dismiss() },
            secondaryLabel = AppLang.t("بستن", "Close"),
            onSecondary = { shell.dialog.dismiss() }
        ))

        MainMenuApply.show(shell.dialog, MenuTarget.FEEDBACK)
    }

    // =========================== نسخه وب ===========================

    fun openWebVersion(activity: Activity) {
        // کارت همیشه نشان داده می‌شود تا گزینه‌های رونوشت، QR و میان‌بر در دسترس باشند
        showWebVersionDialog(activity)
    }

    private fun showWebVersionDialog(activity: Activity) {
        lateinit var shell: Shell
        shell = buildShell(
            activity = activity,
            emoji = "🖥",
            title = AppLang.t("نسخه وب اپلیکیشن", "Web version of the app"),
            subtitle = AppLang.t("بدون نصب، مستقیم در مرورگر", "No install needed, right in the browser")
        )
        shell.body.addView(
            linkCard(
                activity,
                emoji = "🌐",
                title = AppLang.t("باز کردن نسخه وب", "Open the web version"),
                url = WEBSITE_URL,
                description = AppLang.t("با لمس این کارت، نسخه وب در مرورگر گوشی باز می‌شود.", "Tapping this card opens the web version in your phone's browser.")
            ) {
                shell.dialog.dismiss()
                openUrl(activity, WEBSITE_URL)
            }
        )
        InfoExtras.web(activity, shell.body, WEBSITE_URL)
        shell.body.addView(buttonRow(activity, primaryLabel = AppLang.t("بستن", "Close"), onPrimary = { shell.dialog.dismiss() }))
        MainMenuApply.show(shell.dialog, MenuTarget.WEB_VERSION)
    }

    private fun openUrl(activity: Activity, url: String) {
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            Toast.makeText(activity, AppLang.t("امکان باز کردن مرورگر وجود ندارد", "Couldn't open the browser"), Toast.LENGTH_SHORT).show()
        }
    }
}
