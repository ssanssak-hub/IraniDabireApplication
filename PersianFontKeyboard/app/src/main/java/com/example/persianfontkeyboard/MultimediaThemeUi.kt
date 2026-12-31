package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.physical.showPersian
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.max

/**
 * دیالوگ‌های «تم چندرسانه‌ای»:
 *  ▪ بخش انتخاب رسانه (زیر «نوع تم» در دیالوگ تم اپلیکیشن): انتخاب از گوشی یا از استیکرهای
 *    ساخته‌شدهٔ برنامه، پیش‌نمایش کوچک، حذف.
 *  ▪ دیالوگ تنظیمات: سه گروه — نمایش (از تم متحرک/ثابت)، افکت و رنگ (از زیرنویس فیلم)،
 *    پخش (سرعت، تکرار، برش، محو، صدا).
 *
 * فایل انتخاب‌شده «مرحله‌ای» ذخیره می‌شود و فقط با دکمهٔ «اعمال» دیالوگ تم فعال می‌شود.
 */
object MultimediaThemeUi {

    private val PICK_TYPES = arrayOf("image/gif", "image/webp", "image/png", "image/jpeg", "video/*")

    /** فایلی که الان باید نشان داده شود: اول انتخاب تازه (تأییدنشده)، وگرنه فایل فعال. */
    private fun displayed(activity: Activity): MultimediaThemeManager.MediaInfo? =
        MultimediaThemeManager.stagedMedia(activity) ?: MultimediaThemeManager.activeMedia(activity)

    private fun toast(a: Activity, s: String) = Toast.makeText(a, s, Toast.LENGTH_LONG).show()

    private fun fmtSec(v: Float): String = String.format(Locale.US, "%.1f", v)

    // ------------------------------------------------------------------
    // انتخاب فایل
    // ------------------------------------------------------------------

    /** انتخاب فایل را بدون ثبت از پیش (در onCreate) اجرا می‌کند و بعد از نتیجه ثبت را برمی‌دارد. */
    private fun launchPicker(activity: Activity, onUri: (Uri) -> Unit) {
        val comp = activity as? ComponentActivity
        if (comp == null) {
            toast(activity, AppLang.t("انتخاب فایل در این صفحه ممکن نیست", "Choosing a file isn't possible on this page"))
            return
        }
        val holder = arrayOfNulls<ActivityResultLauncher<Array<String>>>(1)
        holder[0] = comp.activityResultRegistry.register(
            "mm_theme_picker_" + UUID.randomUUID().toString(),
            ActivityResultContracts.OpenDocument(),
            ActivityResultCallback<Uri?> { uri ->
                try {
                    if (uri != null) onUri(uri)
                } finally {
                    holder[0]?.unregister()
                }
            }
        )
        try {
            holder[0]!!.launch(PICK_TYPES)
        } catch (_: Exception) {
            holder[0]?.unregister()
            toast(activity, AppLang.t("برنامهٔ انتخاب فایل پیدا نشد", "No file picker app was found"))
        }
    }

    /** پنجرهٔ «در حال آماده‌سازی» را نشان می‌دهد تا نتیجهٔ کپی فایل برسد. */
    private fun withProgress(
        activity: Activity,
        start: (onDone: (MultimediaThemeManager.ImportResult) -> Unit) -> Unit,
        onOk: () -> Unit
    ) {
        val d = activity.resources.displayMetrics.density
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((20 * d).toInt(), (16 * d).toInt(), (20 * d).toInt(), (16 * d).toInt())
        }
        row.addView(ProgressBar(activity))
        row.addView(TextView(activity).apply {
            text = AppLang.t("در حال آماده‌سازی فایل...", "Preparing the file...")
            setTextColor(ThemeManager.themeColor(activity, R.attr.appText))
            setPadding((16 * d).toInt(), 0, 0, 0)
        })
        val dialog = AlertDialog.Builder(activity).setView(row).setCancelable(false).create()
        dialog.showPersian()
        start { result ->
            runCatching { dialog.dismiss() }
            if (activity.isFinishing || activity.isDestroyed) return@start
            if (result.ok) onOk() else toast(activity, result.message)
        }
    }

    // ------------------------------------------------------------------
    // بخش انتخاب رسانه داخل دیالوگ تم اپلیکیشن
    // ------------------------------------------------------------------

    fun buildPickerSection(activity: Activity): View {
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        val secondary = ThemeManager.themeColor(activity, R.attr.appSecondaryText)
        val primary = ThemeManager.themeColor(activity, R.attr.appPrimary)

        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }

        val thumb = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(0x33888888)
            }
            clipToOutline = true
        }
        val titleView = TextView(activity).apply {
            setTextColor(textColor)
            textSize = 14f
            maxLines = 2
        }
        val subView = TextView(activity).apply {
            setTextColor(secondary)
            textSize = 12f
        }
        val textCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
            addView(titleView)
            addView(subView)
        }
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setStroke(dp(1), secondary)
            }
        }
        row.addView(thumb, LinearLayout.LayoutParams(dp(84), dp(56)))
        row.addView(textCol, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(row)

        fun refresh() {
            val info = displayed(activity)
            if (info == null) {
                titleView.text = AppLang.t("رسانه‌ای انتخاب نشده", "No media selected")
                subView.text = AppLang.t("گیف، استیکر متحرک (WebP) یا فیلم انتخاب کنید", "Choose a GIF, animated sticker (WebP) or video")
                thumb.tag = null
                thumb.setImageDrawable(null)
            } else {
                val pending = MultimediaThemeManager.stagedMedia(activity) != null
                titleView.text = info.name.ifBlank { info.kind.title }
                val dur = if (info.isVideo && info.durationMs > 0) {
                    AppLang.t("  •  ${TehranTime.faDigits(fmtSec(info.durationSec))} ثانیه", "  •  ${TehranTime.faDigits(fmtSec(info.durationSec))} seconds")
                } else ""
                subView.text = info.kind.title + dur + if (pending) AppLang.t("  •  (با «اعمال» فعال می‌شود)", "  •  (becomes active with “Apply”)") else ""
                loadThumbnail(info, thumb)
            }
        }

        fun button(text: String, onClick: () -> Unit) {
            box.addView(Button(activity).apply {
                this.text = text
                setOnClickListener { onClick() }
            }, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) })
        }

        button(AppLang.t("انتخاب از گوشی (گیف، استیکر متحرک، فیلم)", "Choose from the phone (GIF, animated sticker, video)")) {
            launchPicker(activity) { uri ->
                withProgress(
                    activity,
                    { done -> MultimediaThemeManager.stageFromUri(activity, uri, done) },
                    { refresh() }
                )
            }
        }

        button(AppLang.t("انتخاب از استیکرها و عکس‌های ساخته‌شدهٔ برنامه", "Choose from stickers and images made in the app")) {
            val files = MultimediaThemeManager.listAppStickers(activity)
            if (files.isEmpty()) {
                toast(activity, AppLang.t("هنوز استیکر یا عکسی در برنامه نساخته‌اید", "You haven't made any sticker or image in the app yet"))
            } else {
                showStickerChooser(activity, files) { f ->
                    withProgress(
                        activity,
                        { done -> MultimediaThemeManager.stageFromFile(activity, f, done) },
                        { refresh() }
                    )
                }
            }
        }

        button(AppLang.t("تنظیمات تم چندرسانه‌ای", "Multimedia theme settings")) { showSettings(activity) }

        button(AppLang.t("حذف رسانهٔ انتخاب‌شده", "Remove the selected media")) {
            if (displayed(activity) == null) {
                toast(activity, AppLang.t("رسانه‌ای برای حذف وجود ندارد", "There is no media to remove"))
            } else {
                AlertDialog.Builder(activity)
                    .setTitle(AppLang.t("حذف رسانه", "Remove media"))
                    .setMessage(AppLang.t("فایل رسانهٔ تم همین حالا از برنامه حذف و تم چندرسانه‌ای خاموش می‌شود.", "The theme's media file is deleted from the app right now and the multimedia theme is turned off."))
                    .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                        MultimediaThemeManager.discardStaged(activity)
                        MultimediaThemeManager.clearMedia(activity)
                        refresh()
                    }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled(MenuTarget.THEME_PICKER)
            }
        }

        box.addView(TextView(activity).apply {
            text = AppLang.t("رسانه مثل تم ثابت و متحرک روی همهٔ صفحه‌های برنامه نمایش داده می‌شود و در PDF، عکس یا ", "The media is shown on all app screens like the fixed and animated themes, and isn't put in PDF, image or ") +
                AppLang.t("فیلم خروجی قرار نمی‌گیرد. با دکمهٔ «اعمال» پایین فعال می‌شود. تنظیمات رنگ، سرعت، برش و صدا ", "video output. It becomes active with the “Apply” button below. Color, speed, trim and sound settings ") +
                AppLang.t("در «تنظیمات تم چندرسانه‌ای» است. فیلم بدون صدا پخش می‌شود مگر در تنظیمات صدا را روشن کنید.", "are in “Multimedia theme settings”. Videos play without sound unless you turn the sound on in the settings.")
            setTextColor(secondary)
            textSize = 11f
            setPadding(0, dp(6), 0, 0)
        })

        refresh()
        return box
    }

    private fun showStickerChooser(activity: Activity, files: List<File>, onPick: (File) -> Unit) {
        val shown = files.take(60)
        val labels = shown.map { it.name }.toTypedArray()
        AlertDialog.Builder(activity)
            .setTitle(AppLang.t("استیکرها و عکس‌های ساخته‌شده", "Stickers and images you made"))
            .setItems(labels) { _, which -> onPick(shown[which]) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled(MenuTarget.THEME_PICKER)
    }

    /** پیش‌نمایش کوچک (فریم اول فیلم یا خود تصویر) در پس‌زمینه ساخته می‌شود. */
    private fun loadThumbnail(info: MultimediaThemeManager.MediaInfo, target: ImageView) {
        target.tag = info.path
        target.setImageDrawable(null)
        val main = Handler(Looper.getMainLooper())
        Thread {
            var bmp: Bitmap? = null
            try {
                if (info.isVideo) {
                    val r = MediaMetadataRetriever()
                    try {
                        r.setDataSource(info.path)
                        val raw = r.getFrameAtTime(
                            max(0L, info.durationMs / 10) * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        )
                        if (raw != null) {
                            val k = 320f / max(raw.width, raw.height)
                            bmp = if (k < 1f) {
                                Bitmap.createScaledBitmap(
                                    raw, (raw.width * k).toInt().coerceAtLeast(1),
                                    (raw.height * k).toInt().coerceAtLeast(1), true
                                )
                            } else raw
                        }
                    } finally {
                        runCatching { r.release() }
                    }
                } else {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(info.path, bounds)
                    var sample = 1
                    while (max(bounds.outWidth, bounds.outHeight) / sample > 400) sample *= 2
                    bmp = BitmapFactory.decodeFile(
                        info.path,
                        BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                }
            } catch (_: Throwable) {
                // پیش‌نمایش اختیاری است؛ خطا نادیده گرفته می‌شود
            }
            val result = bmp
            main.post {
                if (target.tag == info.path && result != null) target.setImageBitmap(result)
            }
        }.start()
    }

    // ------------------------------------------------------------------
    // دیالوگ تنظیمات
    // ------------------------------------------------------------------

    fun showSettings(activity: Activity, onSaved: () -> Unit = {}) {
        val info = displayed(activity)
        if (info == null) {
            toast(activity, AppLang.t("ابتدا یک گیف، استیکر متحرک یا فیلم انتخاب کنید", "First choose a GIF, animated sticker or video"))
            return
        }
        val d = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val textColor = ThemeManager.themeColor(activity, R.attr.appText)
        val secondary = ThemeManager.themeColor(activity, R.attr.appSecondaryText)
        val primary = ThemeManager.themeColor(activity, R.attr.appPrimary)

        val isVideo = info.isVideo
        val isStatic = info.kind == MultimediaThemeManager.MediaKind.STATIC_IMAGE
        val isGif = info.path.endsWith(".gif", ignoreCase = true)
        val cur = MultimediaThemeManager.settings(activity)

        var intensity = cur.intensity
        var displayMode = cur.displayMode
        var fit = cur.fit
        var zoom = cur.zoomPercent
        var speed = cur.speedPercent
        var loop = cur.loop
        var muted = cur.muted
        var volume = cur.volume
        var fadeEdges = cur.fadeEdges
        var fxId = cur.fxId
        var brightness = cur.brightness
        var contrast = cur.contrast
        var saturation = cur.saturation
        var rotate = cur.rotate
        var flipH = cur.flipH
        var flipV = cur.flipV
        var onEditors = cur.showOnEditors
        var powerSave = cur.pauseInPowerSave

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }

        fun header(title: String) {
            root.addView(TextView(activity).apply {
                text = title
                setTextColor(primary)
                textSize = 14f
                setPadding(0, dp(18), 0, dp(2))
            })
        }

        fun note(text: String) {
            root.addView(TextView(activity).apply {
                this.text = text
                setTextColor(secondary)
                textSize = 11f
                setPadding(0, dp(4), 0, 0)
            })
        }

        fun seek(label: String, lo: Int, hi: Int, value: Int, unit: String, onChange: (Int) -> Unit) {
            val tv = TextView(activity).apply {
                setTextColor(textColor)
                textSize = 13f
                text = "$label: $value$unit"
                setPadding(0, dp(10), 0, 0)
            }
            val bar = SeekBar(activity)
            bar.max = hi - lo
            bar.progress = (value - lo).coerceIn(0, hi - lo)
            bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    val v = p + lo
                    tv.text = "$label: $v$unit"
                    onChange(v)
                }

                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
            root.addView(tv)
            root.addView(bar)
        }

        fun checkRow(text: String, value: Boolean, onChange: (Boolean) -> Unit): CheckBox {
            val cb = CheckBox(activity).apply {
                this.text = text
                setTextColor(textColor)
                textSize = 13f
                isChecked = value
                setOnCheckedChangeListener { _, v -> onChange(v) }
            }
            root.addView(cb)
            return cb
        }

        fun spinner(label: String, items: List<String>, selected: Int, onPick: (Int) -> Unit) {
            root.addView(TextView(activity).apply {
                text = label
                setTextColor(secondary)
                textSize = 12f
                setPadding(0, dp(12), 0, dp(2))
            })
            val sp = Spinner(activity)
            sp.adapter = ArrayAdapter(activity, android.R.layout.simple_spinner_dropdown_item, items)
            sp.setSelection(selected.coerceIn(0, items.size - 1))
            sp.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                    onPick(position)
                }
            }
            root.addView(sp)
        }

        // ---------------- ۱) نمایش (از تم متحرک و تم ثابت) ----------------
        header(AppLang.t("۱) نمایش روی صفحه", "1) On-screen display"))
        seek(AppLang.t("شدت (شفافیت لایه)", "Intensity (layer opacity)"), 5, 100, intensity, AppLang.t("٪", "%")) { intensity = it }
        val fits = MultimediaThemeManager.FitMode.values()
        spinner(AppLang.t("نحوهٔ قرارگرفتن در صفحه", "How it's placed on the screen"), fits.map { it.title }, fits.indexOf(fit)) { fit = fits[it] }
        seek(AppLang.t("بزرگ‌نمایی", "Zoom"), 100, 300, zoom, AppLang.t("٪", "%")) { zoom = it }
        val modes = MultimediaThemeManager.DisplayMode.values()
        spinner(AppLang.t("حالت نمایش (مثل پس‌زمینهٔ تم ثابت)", "Display mode (like the fixed theme's background)"), modes.map { it.title }, modes.indexOf(displayMode)) {
            displayMode = modes[it]
        }
        checkRow(AppLang.t("نمایش روی صفحه‌های ویرایش (طراحی آزاد، نوشتن روی عکس، زیرنویس فیلم)", "Show on editing screens (Free Design, Write on Image, video subtitles)"), onEditors) { onEditors = it }
        checkRow(AppLang.t("توقف خودکار در حالت صرفه‌جویی باتری", "Pause automatically in battery saver mode"), powerSave) { powerSave = it }

        // ---------------- ۲) افکت و رنگ (از زیرنویس فیلم) ----------------
        header(AppLang.t("۲) افکت و رنگ", "2) Effect and color"))
        val fxButton = Button(activity)
        fun refreshFxButton() {
            fxButton.text = AppLang.t("افکت رنگ: ${MultimediaThemeManager.fxTitle(fxId)}", "Color effect: ${MultimediaThemeManager.fxTitle(fxId)}")
        }
        refreshFxButton()
        fxButton.setOnClickListener {
            val all = MultimediaThemeManager.availableFx()
            val idx = all.indexOfFirst { it.id == fxId }.coerceAtLeast(0)
            AlertDialog.Builder(activity)
                .setTitle(AppLang.t("افکت رنگ (${all.size} حالت)", "Color effect (${all.size} modes)"))
                .setSingleChoiceItems(all.map { it.title }.toTypedArray(), idx) { dlg, which ->
                    fxId = all[which].id
                    refreshFxButton()
                    dlg.dismiss()
                }
                .setNegativeButton(AppLang.t("بستن", "Close"), null)
                .showStyled(MenuTarget.THEME_PICKER)
        }
        root.addView(fxButton, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        seek(AppLang.t("روشنایی", "Brightness"), -100, 100, brightness, "") { brightness = it }
        seek(AppLang.t("کنتراست", "Contrast"), 50, 200, contrast, AppLang.t("٪", "%")) { contrast = it }
        seek(AppLang.t("اشباع رنگ", "Saturation"), 0, 300, saturation, AppLang.t("٪", "%")) { saturation = it }
        val rotations = listOf(AppLang.t("بدون چرخش", "No rotation"), AppLang.t("۹۰ درجه ساعت‌گرد", "90° clockwise"), AppLang.t("۱۸۰ درجه", "180°"), AppLang.t("۹۰ درجه پادساعت‌گرد", "90° counterclockwise"))
        spinner(AppLang.t("چرخش", "Rotation"), rotations, when (rotate) { 90 -> 1; 180 -> 2; 270 -> 3; else -> 0 }) {
            rotate = when (it) { 1 -> 90; 2 -> 180; 3 -> 270; else -> 0 }
        }
        checkRow(AppLang.t("آینهٔ افقی", "Horizontal mirror"), flipH) { flipH = it }
        checkRow(AppLang.t("آینهٔ عمودی", "Vertical mirror"), flipV) { flipV = it }
        note(AppLang.t("افکت‌هایی که فقط با پردازش فیلم ساخته می‌شوند (مثل پیکسلی، لبه‌یاب، دانهٔ فیلم و محو) ", "Effects that are only made by video processing (like pixelate, edge detection, film grain and blur) ") +
            AppLang.t("در این فهرست نیستند و فقط در «زیرنویس فیلم» کار می‌کنند.", "aren't in this list and only work in “Video subtitles”."))

        // ---------------- ۳) پخش (از زیرنویس فیلم) ----------------
        var trimStartEdit: EditText? = null
        var trimEndEdit: EditText? = null
        if (!isStatic) {
            header(AppLang.t("۳) پخش", "3) Playback"))
            seek(AppLang.t("سرعت پخش", "Playback speed"), 25, 300, speed, AppLang.t("٪", "%")) { speed = it }
            if (!isVideo && !isGif) {
                note(AppLang.t("سرعت برای استیکرهای WebP اعمال نمی‌شود؛ برای گیف و فیلم کار می‌کند.", "Speed doesn't apply to WebP stickers; it works for GIF and video."))
            } else if (isGif) {
                note(AppLang.t("اگر سرعت گیف روی ۱۰۰٪ نباشد، برای تنظیم سرعت از روش سازگار قدیمی استفاده می‌شود.", "If the GIF speed isn't 100%, the old compatible method is used to set the speed."))
            }
            checkRow(AppLang.t("تکرار بی‌پایان", "Endless loop"), loop) { loop = it }
        }
        if (isVideo) {
            checkRow(AppLang.t("محو شدن نرم ابتدا و انتهای هر دور", "Soft fade at the start and end of each loop"), fadeEdges) { fadeEdges = it }
            root.addView(TextView(activity).apply {
                text = AppLang.t("حذف از ابتدای فیلم (ثانیه یا دقیقه:ثانیه)", "Trim from the start of the video (seconds or minutes:seconds)") +
                    if (info.durationMs > 0) AppLang.t("  —  طول فیلم: ${TehranTime.faDigits(fmtSec(info.durationSec))} ثانیه", "  —  Video length: ${TehranTime.faDigits(fmtSec(info.durationSec))} seconds") else ""
                setTextColor(secondary)
                textSize = 12f
                setPadding(0, dp(12), 0, 0)
            })
            val startEdit = EditText(activity).apply {
                setText(fmtSec(cur.trimStartSec))
                setSingleLine(true)
                inputType = InputType.TYPE_CLASS_TEXT
                setTextColor(textColor)
            }
            trimStartEdit = startEdit
            root.addView(startEdit)
            root.addView(TextView(activity).apply {
                text = AppLang.t("حذف از انتهای فیلم", "Trim from the end of the video")
                setTextColor(secondary)
                textSize = 12f
                setPadding(0, dp(8), 0, 0)
            })
            val endEdit = EditText(activity).apply {
                setText(fmtSec(cur.trimEndSec))
                setSingleLine(true)
                inputType = InputType.TYPE_CLASS_TEXT
                setTextColor(textColor)
            }
            trimEndEdit = endEdit
            root.addView(endEdit)

            header(AppLang.t("۴) صدا", "4) Sound"))
            checkRow(AppLang.t("بی‌صدا (پیشنهادی برای تم)", "Muted (recommended for a theme)"), muted) { muted = it }
            seek(AppLang.t("بلندی صدا", "Volume"), 0, 100, volume, AppLang.t("٪", "%")) { volume = it }
            note(AppLang.t("اگر صدا روشن باشد، با رفتن به صفحهٔ دیگر چند لحظه ممکن است دو صدا هم‌زمان شنیده شود.", "If the sound is on, when you go to another screen two sounds may briefly play at the same time."))
        }

        val dialog = AlertDialog.Builder(activity)
            .setTitle(AppLang.t("تنظیمات تم چندرسانه‌ای", "Multimedia theme settings"))
            .setView(ScrollView(activity).apply { addView(root) })
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNeutralButton(AppLang.t("پیش‌فرض", "Default")) { _, _ ->
                MultimediaThemeManager.resetSettings(activity)
                MultimediaThemeOverlay.applyToActivity(activity)
                onSaved()
                toast(activity, AppLang.t("تنظیمات تم چندرسانه‌ای به حالت پیش‌فرض برگشت", "Multimedia theme settings went back to default"))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .create()
        dialog.showStyled(MenuTarget.THEME_PICKER)

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            var trimStart = 0f
            var trimEnd = 0f
            if (isVideo) {
                val aText = trimStartEdit?.text?.toString()?.trim().orEmpty()
                val bText = trimEndEdit?.text?.toString()?.trim().orEmpty()
                val a = if (aText.isEmpty()) 0.0 else AssSubtitleBuilder.parseTimeInput(aText)
                val b = if (bText.isEmpty()) 0.0 else AssSubtitleBuilder.parseTimeInput(bText)
                if (a == null || b == null) {
                    toast(activity, AppLang.t("زمان برش معتبر نیست؛ مثال: 2.5 یا 0:30", "The trim time isn't valid; example: 2.5 or 0:30"))
                    return@setOnClickListener
                }
                val dur = info.durationSec
                if (dur > 0f && a + b >= dur - 0.5) {
                    toast(activity, AppLang.t("مقدار برش خیلی زیاد است؛ فیلم کوتاه‌تر از آن است", "The trim value is too large; the video is shorter than that"))
                    return@setOnClickListener
                }
                trimStart = a.toFloat()
                trimEnd = b.toFloat()
            }
            MultimediaThemeManager.saveSettings(
                activity,
                MultimediaThemeManager.Settings(
                    intensity = intensity,
                    displayMode = displayMode,
                    fit = fit,
                    zoomPercent = zoom,
                    speedPercent = speed,
                    loop = loop,
                    muted = muted,
                    volume = volume,
                    trimStartSec = trimStart,
                    trimEndSec = trimEnd,
                    fadeEdges = fadeEdges,
                    fxId = fxId,
                    brightness = brightness,
                    contrast = contrast,
                    saturation = saturation,
                    rotate = rotate,
                    flipH = flipH,
                    flipV = flipV,
                    showOnEditors = onEditors,
                    pauseInPowerSave = powerSave
                )
            )
            MultimediaThemeOverlay.applyToActivity(activity)
            onSaved()
            toast(activity, AppLang.t("تنظیمات تم چندرسانه‌ای ذخیره شد", "Multimedia theme settings saved"))
            dialog.dismiss()
        }
    }
}
