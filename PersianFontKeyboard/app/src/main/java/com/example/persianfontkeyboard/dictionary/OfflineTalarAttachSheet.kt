package com.example.persianfontkeyboard.dictionary

import com.example.persianfontkeyboard.physical.showPersian
import android.Manifest
import android.app.Dialog
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.persianfontkeyboard.AppLang
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * صفحهٔ پایین‌آیندهٔ 📎 «تالار عمومی آفلاین» مثل تلگرام. هر تب صفحهٔ خودش را داخل همین صفحه باز می‌کند:
 *
 * - گالری: شبکهٔ عکس و ویدیوهای اخیر با منوی آلبوم‌ها؛ خانهٔ اول دوربین (عکس یا فیلم). روی هر مورد بزنید تا انتخاب شود.
 * - فایل: «حافظهٔ داخلی»، «گالری»، «موسیقی» و فهرست فایل‌های اخیر و پوشهٔ برنامه (چندانتخابی).
 * - مکان: پیش‌نمایش نقشه (اگر اینترنت باشد)، «ارسال موقعیت فعلی من» و نوشتن دستی مختصات.
 * - مخاطب: فهرست مخاطبین با جستجو؛ با زدن روی یک مخاطب، پنجرهٔ تأیید و ارسال باز می‌شود.
 * - موسیقی: فهرست آهنگ‌های گوشی، چندتایی.
 * - مقاله، چک‌لیست، نظرسنجی و وویس صفحه را می‌بندند و کارِ خودشان را شروع می‌کنند.
 * وقتی چیزی انتخاب شده باشد، نوار تب‌ها جایش را به نوار «ارسال» می‌دهد.
 *
 * @param askPerms  درخواست مجوزها؛ پس از پاسخ کاربر [Runnable] مانند صدا زده می‌شود (هر مجوز را خودِ صفحه دوباره بررسی می‌کند)
 * @param takeMedia دوربین را باز می‌کند؛ پارامتر اول: true = فیلم، false = عکس؛ نتیجه Uri یا null
 */
internal class OfflineTalarAttachSheet(
    private val act: AppCompatActivity,
    private val tabs: List<Tab>,
    private val askPerms: (Array<String>, () -> Unit) -> Unit,
    private val takeMedia: (Boolean, (Uri?) -> Unit) -> Unit,
    private val onPicked: (List<Uri>) -> Unit,
    private val onPickedMusic: (List<Uri>) -> Unit,
    private val openShapedCamera: () -> Unit,
    private val host: Host
) {
    /** کارهایی که فقط خودِ منوی پیوست می‌تواند انجام دهد (پنجره‌های تأیید، ارسال و …). */
    interface Host {
        fun pickGallery()
        fun pickInternal()
        fun sendFiles(uris: List<Uri>)
        fun findLocation(cb: (Location?) -> Unit)
        fun sendLocation(lat: Double, lon: Double)
        fun editLocation(lat: Double?, lon: Double?)
        fun sendContact(name: String, phone: String)
        fun pickSystemContact()
    }

    /** [page] = صفحه‌ای که با این تب داخل همین صفحه باز می‌شود؛ وگرنه [action] اجرا می‌شود. */
    class Tab(val emoji: String, val fa: String, val en: String, val page: Int = NO_PAGE, val action: () -> Unit = {})

    private class Media(val id: Long, val video: Boolean, val uri: Uri, val bucket: String) {
        val key: String = (if (video) "v" else "i") + id
    }

    private class Song(val uri: Uri, val title: String, val artist: String, val durationMs: Long, val size: Long)

    private class FileEntry(val uri: Uri, val name: String, val size: Long)

    private class Person(val name: String, val phone: String)

    /** یک ردیف در فهرست‌های «فایل»، «مخاطب» و «مکان». */
    private class Row(
        val lead: String,
        val title: String,
        val sub: String = "",
        val kind: Int = K_ACTION,
        val tag: Any? = null,
        val onClick: (() -> Unit)? = null
    )

    companion object {
        const val NO_PAGE = -1
        const val PAGE_GALLERY = 0
        const val PAGE_MUSIC = 1
        const val PAGE_FILE = 2
        const val PAGE_LOCATION = 3
        const val PAGE_CONTACT = 4
        private const val K_ACTION = 0
        private const val K_HEADER = 1
        private const val K_FILE = 2
        private const val K_CONTACT = 3
        private const val MAX_CONTACTS = 3000
        private const val MAX_RECENT_FILES = 80
        const val MAX_PICK = 10
        private const val MAX_LOAD = 400
        private const val MAX_SONGS = 300

        /** مجوزهایی که یک‌جا خواسته می‌شوند (عکس، ویدیو، موسیقی). */
        fun mediaPermissions(): Array<String> = when {
            Build.VERSION.SDK_INT >= 34 -> arrayOf(
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_AUDIO",
                "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"
            )
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                "android.permission.READ_MEDIA_IMAGES",
                "android.permission.READ_MEDIA_VIDEO",
                "android.permission.READ_MEDIA_AUDIO"
            )
            else -> arrayOf("android.permission.READ_EXTERNAL_STORAGE")
        }

        private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

        /** دیدن عکس‌ها و ویدیوها. */
        fun hasMediaPermission(ctx: Context): Boolean = when {
            Build.VERSION.SDK_INT >= 33 ->
                granted(ctx, "android.permission.READ_MEDIA_IMAGES") || granted(ctx, "android.permission.READ_MEDIA_VIDEO") ||
                    (Build.VERSION.SDK_INT >= 34 && granted(ctx, "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"))
            else -> granted(ctx, "android.permission.READ_EXTERNAL_STORAGE")
        }

        val contactsPermissions = arrayOf("android.permission.READ_CONTACTS")
        val locationPermissions = arrayOf("android.permission.ACCESS_FINE_LOCATION", "android.permission.ACCESS_COARSE_LOCATION")

        fun hasContactsPermission(ctx: Context): Boolean = granted(ctx, "android.permission.READ_CONTACTS")
        fun hasLocationPermission(ctx: Context): Boolean =
            granted(ctx, "android.permission.ACCESS_FINE_LOCATION") || granted(ctx, "android.permission.ACCESS_COARSE_LOCATION")

        /** دیدن آهنگ‌ها. */
        fun hasAudioPermission(ctx: Context): Boolean =
            if (Build.VERSION.SDK_INT >= 33) granted(ctx, "android.permission.READ_MEDIA_AUDIO")
            else granted(ctx, "android.permission.READ_EXTERNAL_STORAGE")
    }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newFixedThreadPool(3)
    private val cache = LruCache<String, Bitmap>(100)

    private val allItems = ArrayList<Media>()
    private val items = ArrayList<Media>()
    private val selected = ArrayList<Media>()
    private var album: String? = null          // null = همهٔ رسانه‌ها

    private val songs = ArrayList<Song>()
    private val selectedSongs = ArrayList<Song>()

    private val selectedFiles = ArrayList<FileEntry>()
    private val recentDocs = ArrayList<FileEntry>()
    private var docsLoaded = false
    private var fileDir: File? = null          // null = صفحهٔ اصلی «فایل»؛ وگرنه داخل یک پوشهٔ برنامه
    private val people = ArrayList<Person>()
    private var peopleLoaded = false
    private var locToken = 0

    private var currentPage = PAGE_GALLERY
    private var dialog: Dialog? = null
    private lateinit var content: FrameLayout
    private lateinit var tabBar: HorizontalScrollView
    private lateinit var tabRow: LinearLayout
    private lateinit var sendBar: LinearLayout
    private lateinit var sendCount: TextView
    private var mediaAdapter: MediaAdapter? = null

    // پیش‌نمایش زندهٔ دوربین در خانهٔ اول گالری (فقط وقتی مجوز دوربین داده شده)
    private var liveProvider: ProcessCameraProvider? = null
    private var livePreview: Preview? = null
    private var liveToken = 0
    private var songAdapter: SongAdapter? = null
    private var rowAdapter: RowAdapter? = null
    private var albumTitle: TextView? = null

    private fun dp(v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
    private fun fg(): Int = TextColorManager.getColor(act)
    private fun sec(): Int = ThemeManager.themeColor(act, R.attr.appSecondaryText)
    private fun accent(): Int = ThemeManager.themeColor(act, R.attr.appAccent)
    private fun onAccent(): Int = ThemeManager.themeColor(act, R.attr.appOnAccent)

    private fun text(s: String, sp: Float, color: Int = fg(), bold: Boolean = false): TextView = TextView(act).apply {
        this.text = s
        textSize = sp
        setTextColor(color)
        textDirection = AppLang.textDirection
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()

    // ------------------------------------------------------------------ ساخت صفحه

    fun show() {
        val d = Dialog(act)
        dialog = d
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val r = dp(18).toFloat()
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(ThemeManager.themeColor(act, R.attr.appSurface))
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }

        root.addView(View(act).apply {
            background = GradientDrawable().apply { setColor(Color.argb(90, 128, 128, 128)); cornerRadius = dp(2).toFloat() }
        }, LinearLayout.LayoutParams(dp(38), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8); bottomMargin = dp(8) })

        content = FrameLayout(act)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(View(act).apply { setBackgroundColor(Color.argb(40, 128, 128, 128)) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))

        val bottom = FrameLayout(act)
        buildTabBar()
        bottom.addView(tabBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sendBar = buildSendBar(d)
        sendBar.visibility = View.GONE
        bottom.addView(sendBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(bottom, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        d.setContentView(root)
        d.setOnDismissListener {
            stopLiveCamera()
            try { io.shutdownNow() } catch (_: Throwable) { }
        }
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.BOTTOM)
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }

        showPage()
        d.show()
        d.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, (act.resources.displayMetrics.heightPixels * 0.66f).toInt())
    }

    private fun buildTabBar() {
        tabRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(6), dp(6), dp(6), dp(8))
        }
        tabBar = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabRow)
        }
        renderTabs()
    }

    private fun renderTabs() {
        val w = (act.resources.displayMetrics.widthPixels / 5.4f).toInt().coerceAtLeast(dp(64))
        tabRow.removeAllViews()
        for (t in tabs) {
            val sel = t.page != NO_PAGE && t.page == currentPage
            val cell = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(8), dp(2), dp(6))
                if (sel) background = GradientDrawable().apply {
                    setColor(Color.argb(45, Color.red(accent()), Color.green(accent()), Color.blue(accent())))
                    cornerRadius = dp(16).toFloat()
                }
                addView(text(t.emoji, 22f).apply { gravity = Gravity.CENTER })
                addView(
                    text(AppLang.t(t.fa, t.en), 11.5f, if (sel) accent() else fg(), bold = sel).apply {
                        gravity = Gravity.CENTER
                        maxLines = 1
                    }
                )
                setOnClickListener {
                    if (t.page != NO_PAGE) {
                        if (t.page != currentPage) switchPage(t.page)
                    } else {
                        dialog?.dismiss()
                        main.post { t.action() }
                    }
                }
            }
            tabRow.addView(cell, LinearLayout.LayoutParams(w, ViewGroup.LayoutParams.WRAP_CONTENT).apply { setMargins(dp(2), 0, dp(2), 0) })
        }
    }

    private fun switchPage(p: Int) {
        currentPage = p
        renderTabs()
        showPage()
    }

    private fun showPage() {
        stopLiveCamera()   // با رفتن به صفحهٔ دیگر دوربین آزاد می‌شود؛ بازگشت به گالری دوباره آن را زنده می‌کند
        when (currentPage) {
            PAGE_MUSIC -> if (hasAudioPermission(act)) showMusic() else showPermissionPrompt()
            PAGE_FILE -> showFiles()
            PAGE_LOCATION -> showLocation()
            PAGE_CONTACT -> if (hasContactsPermission(act)) showContacts() else showPermissionPrompt()
            else -> if (hasMediaPermission(act)) showGrid() else showPermissionPrompt()
        }
    }

    private fun buildSendBar(d: Dialog): LinearLayout {
        sendCount = text("", 14f, bold = true)
        val btn = text("➤ " + AppLang.t("ارسال", "Send"), 15f, onAccent(), bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(accent()); cornerRadius = dp(22).toFloat() }
            setPadding(dp(22), dp(10), dp(22), dp(10))
            setOnClickListener {
                val media = selected.map { it.uri }
                val music = selectedSongs.map { it.uri }
                val files = selectedFiles.map { it.uri }
                if (media.isEmpty() && music.isEmpty() && files.isEmpty()) return@setOnClickListener
                d.dismiss()
                main.post {
                    if (media.isNotEmpty()) onPicked(media)
                    if (music.isNotEmpty()) onPickedMusic(music)
                    if (files.isNotEmpty()) host.sendFiles(files)
                }
            }
        }
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
            addView(sendCount, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(btn)
        }
    }

    private fun updateBars() {
        val n = selected.size + selectedSongs.size + selectedFiles.size
        tabBar.visibility = if (n > 0) View.GONE else View.VISIBLE
        sendBar.visibility = if (n > 0) View.VISIBLE else View.GONE
        sendCount.text = AppLang.t("$n مورد انتخاب شد", "$n selected")
    }

    // ------------------------------------------------------------------ بدون مجوز

    private fun showPermissionPrompt() {
        content.removeAllViews()
        val music = currentPage == PAGE_MUSIC
        val contact = currentPage == PAGE_CONTACT
        val col = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), dp(10), dp(24), dp(10))
        }
        col.addView(text(if (contact) "👤" else if (music) "🎵" else "🖼", 44f).apply { gravity = Gravity.CENTER })
        col.addView(
            text(
                if (contact) AppLang.t(
                    "برای نشان دادن مخاطبین و جستجو در آن‌ها، اجازهٔ دسترسی به مخاطبین لازم است. مخاطبین فقط روی گوشی شما خوانده می‌شوند و جایی فرستاده نمی‌شوند؛ فقط مخاطبی که انتخاب کنید برای تالار می‌رود.",
                    "To list and search your contacts, contacts access is needed. Contacts are only read on your phone; only the contact you pick is sent to the hall."
                ) else if (music) AppLang.t(
                    "برای نشان دادن آهنگ‌های گوشی، اجازهٔ دسترسی به موسیقی لازم است.",
                    "To show the music on your phone, music access is needed."
                ) else AppLang.t(
                    "برای نشان دادن عکس‌ها و ویدیوهای اخیر، اجازهٔ دسترسی به گالری لازم است. بدون آن هم می‌توانید از نوار پایین ادامه دهید.",
                    "To show your recent photos and videos, gallery access is needed. You can still use the bar below without it."
                ), 13f, sec()
            ).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) }
        )
        col.addView(
            text(AppLang.t("اجازهٔ دسترسی", "Allow access"), 14f, onAccent(), bold = true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(accent()); cornerRadius = dp(22).toFloat() }
                setPadding(dp(22), dp(10), dp(22), dp(10))
                setOnClickListener {
                    val perms = if (contact) contactsPermissions else mediaPermissions()
                    askPerms(perms) {
                        if (dialog?.isShowing != true) return@askPerms
                        val ok = when (currentPage) {
                            PAGE_MUSIC -> hasAudioPermission(act)
                            PAGE_CONTACT -> hasContactsPermission(act)
                            else -> hasMediaPermission(act)
                        }
                        if (ok) showPage() else toast(AppLang.t("اجازه داده نشد.", "Permission denied."))
                    }
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(14); gravity = Gravity.CENTER_HORIZONTAL
            }
        )
        if (contact) {
            col.addView(text("📇 " + AppLang.t("انتخابگر مخاطبین سیستم", "System contact picker"), 13.5f, accent(), bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(12), dp(14), dp(4))
                setOnClickListener { dialog?.dismiss(); main.post { host.pickSystemContact() } }
            })
            col.addView(text("✍ " + AppLang.t("نوشتن دستی نام و شماره", "Enter name and number by hand"), 13.5f, accent(), bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(4))
                setOnClickListener { dialog?.dismiss(); main.post { host.sendContact("", "") } }
            })
        } else if (!music) {
            val camRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            camRow.addView(text("📷 " + AppLang.t("عکس", "Photo"), 13.5f, accent(), bold = true).apply {
                setPadding(dp(14), dp(10), dp(14), dp(6))
                setOnClickListener { openCamera(false) }
            })
            camRow.addView(text("🔷 " + AppLang.t("فیلم با شکل", "Shaped video"), 13.5f, accent(), bold = true).apply {
                setPadding(dp(14), dp(10), dp(14), dp(6))
                setOnClickListener { openShaped() }
            })
            camRow.addView(text("🎥 " + AppLang.t("فیلم ساده", "Plain video"), 13.5f, accent(), bold = true).apply {
                setPadding(dp(14), dp(10), dp(14), dp(6))
                setOnClickListener { openCamera(true) }
            })
            col.addView(camRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
        }
        content.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    // ------------------------------------------------------------------ دوربین

    private fun cameraGranted(): Boolean =
        ContextCompat.checkSelfPermission(act, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /**
     * دوربین را در همان خانهٔ اول گالری زنده نشان می‌دهد (مثل تلگرام). بدون مجوز دوربین یا اگر دوربین باز نشد،
     * همان آیکون 📷 می‌ماند و ضربه زدن مجوز را می‌خواهد. هر خطایی بلعیده می‌شود تا گالری هرگز خراب نشود.
     */
    private fun startLiveCamera(pv: PreviewView, icon: TextView) {
        if (!cameraGranted() || dialog?.isShowing != true) return
        val token = ++liveToken
        pv.visibility = View.VISIBLE   // سطح پیش‌نمایش باید پیش از اتصال اندازه داشته باشد
        try {
            val future = ProcessCameraProvider.getInstance(act)
            future.addListener({
                try {
                    if (token != liveToken || dialog?.isShowing != true || !pv.isAttachedToWindow) return@addListener
                    val p = future.get()
                    liveProvider = p
                    livePreview?.let { try { p.unbind(it) } catch (_: Throwable) { } }
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                    p.bindToLifecycle(act, CameraSelector.DEFAULT_BACK_CAMERA, preview)
                    livePreview = preview
                    icon.textSize = 18f
                    icon.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                    icon.setPadding(0, 0, 0, dp(6))
                } catch (_: Throwable) {
                    // دستگاه دوربین پشتی ندارد یا دوربین دست برنامهٔ دیگری است: همان آیکون
                    pv.visibility = View.GONE
                }
            }, ContextCompat.getMainExecutor(act))
        } catch (_: Throwable) {
            pv.visibility = View.GONE
        }
    }

    /** دوربین را آزاد می‌کند؛ پیش از باز شدن دوربین اصلی و هنگام بستن برگه صدا زده می‌شود. */
    private fun stopLiveCamera() {
        liveToken++
        try {
            livePreview?.let { liveProvider?.unbind(it) }
        } catch (_: Throwable) {
        }
        livePreview = null
        liveProvider = null
    }

    private fun openCamera(video: Boolean) {
        stopLiveCamera()
        dialog?.dismiss()
        main.post {
            takeMedia(video) { uri -> if (uri != null) onPicked(listOf(uri)) }
        }
    }

    private fun openShaped() {
        stopLiveCamera()
        dialog?.dismiss()
        main.post { openShapedCamera() }
    }

    private fun chooseCamera(anchor: View) {
        val pm = PopupMenu(act, anchor)
        pm.menu.add(0, 1, 0, "📷 " + AppLang.t("عکس", "Photo"))
        pm.menu.add(0, 3, 1, "🔷 " + AppLang.t("فیلم با شکل (دایره، ستاره، قلب …)", "Shaped video (circle, star, heart …)"))
        pm.menu.add(0, 2, 2, "🎥 " + AppLang.t("فیلم ساده (دوربین دستگاه)", "Plain video (device camera)"))
        pm.setOnMenuItemClickListener {
            when (it.itemId) {
                3 -> openShaped()
                else -> openCamera(it.itemId == 2)
            }
            true
        }
        pm.show()
    }

    // ------------------------------------------------------------------ گالری

    private fun showGrid() {
        content.removeAllViews()
        val page = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        val title = text("", 15f, bold = true).apply {
            setPadding(dp(16), dp(4), dp(16), dp(8))
            setOnClickListener { chooseAlbum() }
        }
        albumTitle = title
        updateAlbumTitle()
        page.addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val rv = RecyclerView(act).apply {
            layoutManager = GridLayoutManager(act, 3)
            clipToPadding = false
            setPadding(dp(2), 0, dp(2), dp(4))
            itemAnimator = null
        }
        val a = MediaAdapter()
        mediaAdapter = a
        rv.adapter = a
        page.addView(rv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(page, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        if (allItems.isNotEmpty()) {
            applyAlbum()
            return
        }
        try {
            io.execute {
                val list = queryMedia()
                main.post {
                    if (dialog?.isShowing != true) return@post
                    allItems.clear()
                    allItems.addAll(list)
                    applyAlbum()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun updateAlbumTitle() {
        albumTitle?.text = (album ?: AppLang.t("همهٔ رسانه‌ها", "All media")) + "  ▾"
    }

    private fun applyAlbum() {
        items.clear()
        items.addAll(if (album == null) allItems else allItems.filter { it.bucket == album })
        updateAlbumTitle()
        mediaAdapter?.notifyDataSetChanged()
    }

    private fun chooseAlbum() {
        val counts = LinkedHashMap<String, Int>()
        for (m in allItems) if (m.bucket.isNotEmpty()) counts[m.bucket] = (counts[m.bucket] ?: 0) + 1
        val names = ArrayList<String?>()
        val labels = ArrayList<String>()
        names.add(null)
        labels.add(AppLang.t("همهٔ رسانه‌ها", "All media") + "  (${allItems.size})")
        for ((k, v) in counts) {
            names.add(k)
            labels.add("$k  ($v)")
        }
        AlertDialog.Builder(act)
            .setTitle(AppLang.t("آلبوم", "Album"))
            .setItems(labels.toTypedArray()) { _, i ->
                album = names[i]
                applyAlbum()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showPersian()
    }

    private fun queryMedia(): List<Media> {
        val files = MediaStore.Files.getContentUri("external")
        val typeCol = MediaStore.Files.FileColumns.MEDIA_TYPE
        val image = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
        val video = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
        fun run(withBucket: Boolean): List<Media> {
            val out = ArrayList<Media>()
            val proj = if (withBucket) arrayOf(MediaStore.Files.FileColumns._ID, typeCol, "bucket_display_name")
            else arrayOf(MediaStore.Files.FileColumns._ID, typeCol)
            act.contentResolver.query(
                files, proj,
                "$typeCol=? OR $typeCol=?",
                arrayOf(image.toString(), video.toString()),
                MediaStore.Files.FileColumns.DATE_ADDED + " DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < MAX_LOAD) {
                    val id = c.getLong(0)
                    val isVideo = c.getInt(1) == video
                    val bucket = if (withBucket) c.getString(2).orEmpty() else ""
                    val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    out.add(Media(id, isVideo, ContentUris.withAppendedId(base, id), bucket))
                }
            }
            return out
        }
        return try {
            run(true)
        } catch (_: Throwable) {
            try { run(false) } catch (_: Throwable) { emptyList() }
        }
    }

    @Suppress("DEPRECATION")
    private fun loadThumb(m: Media): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= 29) {
            act.contentResolver.loadThumbnail(m.uri, Size(300, 300), null)
        } else if (m.video) {
            MediaStore.Video.Thumbnails.getThumbnail(act.contentResolver, m.id, MediaStore.Video.Thumbnails.MINI_KIND, null)
        } else {
            MediaStore.Images.Thumbnails.getThumbnail(act.contentResolver, m.id, MediaStore.Images.Thumbnails.MINI_KIND, null)
        }
    } catch (_: Throwable) {
        null
    }

    private fun toggle(m: Media) {
        if (selected.contains(m)) {
            selected.remove(m)
        } else {
            if (selected.size >= MAX_PICK) {
                toast(AppLang.t("حداکثر $MAX_PICK مورد.", "Up to $MAX_PICK items."))
                return
            }
            selected.add(m)
        }
        mediaAdapter?.notifyDataSetChanged()
        updateBars()
    }

    private class Square(ctx: Context) : FrameLayout(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, widthMeasureSpec)
        }
    }

    private class VH(
        val root: Square,
        val img: ImageView,
        val cam: TextView,
        val video: TextView,
        val badge: TextView,
        val live: PreviewView? = null
    ) : RecyclerView.ViewHolder(root)

    private inner class MediaAdapter : RecyclerView.Adapter<VH>() {
        override fun getItemCount(): Int = items.size + 1

        // نوع ۰ = خانهٔ دوربین (با پیش‌نمایش زنده)، نوع ۱ = عکس و ویدیو
        override fun getItemViewType(position: Int): Int = if (position == 0) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val root = Square(act).apply {
                setPadding(dp(1), dp(1), dp(1), dp(1))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val img = ImageView(act).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.argb(40, 128, 128, 128))
            }
            root.addView(img, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            var live: PreviewView? = null
            if (viewType == 0) {
                // TextureView (COMPATIBLE) تا داخل RecyclerView درست بریده و جابه‌جا شود
                live = PreviewView(act).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    visibility = View.GONE
                }
                root.addView(live, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }
            val cam = text("📷", 34f).apply { gravity = Gravity.CENTER }
            root.addView(cam, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            val video = text("▶", 11f, Color.WHITE, bold = true).apply {
                background = GradientDrawable().apply { setColor(Color.argb(150, 0, 0, 0)); cornerRadius = dp(8).toFloat() }
                setPadding(dp(6), dp(2), dp(6), dp(2))
            }
            root.addView(video, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                setMargins(dp(6), 0, 0, dp(6))
            })
            val badge = text("", 12f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER }
            root.addView(badge, FrameLayout.LayoutParams(dp(24), dp(24)).apply {
                gravity = Gravity.TOP or Gravity.END
                setMargins(0, dp(6), dp(6), 0)
            })
            return VH(root, img, cam, video, badge, live)
        }

        override fun onViewAttachedToWindow(h: VH) {
            h.live?.let { pv -> if (cameraGranted()) startLiveCamera(pv, h.cam) }
        }

        override fun onViewDetachedFromWindow(h: VH) {
            // خانهٔ دوربین از صفحه بیرون رفت (اسکرول): دوربین آزاد می‌شود تا باتری و دوربین هدر نرود
            if (h.live != null) stopLiveCamera()
        }

        override fun onBindViewHolder(h: VH, position: Int) {
            if (position == 0) {
                h.img.tag = null
                h.img.setImageDrawable(null)
                h.img.clearColorFilter()
                h.cam.visibility = View.VISIBLE
                h.video.visibility = View.GONE
                h.badge.visibility = View.GONE
                if (livePreview == null) {
                    h.cam.textSize = 34f
                    h.cam.gravity = Gravity.CENTER
                    h.cam.setPadding(0, 0, 0, 0)
                }
                h.root.setOnClickListener {
                    if (cameraGranted()) {
                        chooseCamera(h.root)
                    } else {
                        // اجازهٔ دوربین را می‌خواهیم تا همین‌جا زنده شود؛ اگر ندهد، منوی عکس/فیلم باز می‌شود
                        askPerms(arrayOf(Manifest.permission.CAMERA)) {
                            if (dialog?.isShowing != true) return@askPerms
                            if (cameraGranted()) notifyItemChanged(0) else chooseCamera(h.root)
                        }
                    }
                }
                h.live?.let { pv ->
                    if (cameraGranted() && pv.isAttachedToWindow) startLiveCamera(pv, h.cam)
                }
                return
            }
            val m = items[position - 1]
            h.cam.visibility = View.GONE
            h.video.visibility = if (m.video) View.VISIBLE else View.GONE
            h.badge.visibility = View.VISIBLE

            val idx = selected.indexOf(m)
            if (idx >= 0) {
                h.badge.text = (idx + 1).toString()
                h.badge.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(accent())
                    setStroke(dp(2), Color.WHITE)
                }
                h.badge.setTextColor(onAccent())
                h.img.setColorFilter(Color.argb(70, 0, 0, 0))
            } else {
                h.badge.text = ""
                h.badge.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.argb(60, 0, 0, 0))
                    setStroke(dp(2), Color.WHITE)
                }
                h.img.clearColorFilter()
            }

            h.img.tag = m.key
            val cached = cache.get(m.key)
            if (cached != null) {
                h.img.setImageBitmap(cached)
            } else {
                h.img.setImageDrawable(null)
                try {
                    io.execute {
                        val b = loadThumb(m)
                        if (b != null) {
                            cache.put(m.key, b)
                            main.post { if (h.img.tag == m.key) h.img.setImageBitmap(b) }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            h.root.setOnClickListener { toggle(m) }
        }
    }

    // ------------------------------------------------------------------ موسیقی

    private fun showMusic() {
        content.removeAllViews()
        val rv = RecyclerView(act).apply {
            layoutManager = LinearLayoutManager(act)
            clipToPadding = false
            setPadding(0, 0, 0, dp(4))
            itemAnimator = null
        }
        val a = SongAdapter()
        songAdapter = a
        rv.adapter = a
        content.addView(rv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (songs.isNotEmpty()) return
        try {
            io.execute {
                val list = querySongs()
                main.post {
                    if (dialog?.isShowing != true) return@post
                    songs.clear()
                    songs.addAll(list)
                    if (list.isEmpty()) toast(AppLang.t("آهنگی پیدا نشد.", "No music found."))
                    a.notifyDataSetChanged()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun querySongs(): List<Song> {
        val out = ArrayList<Song>()
        try {
            val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            act.contentResolver.query(
                base,
                arrayOf(
                    MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
                    MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.SIZE
                ),
                "${MediaStore.Audio.Media.IS_MUSIC}!=0 AND ${MediaStore.Audio.Media.DURATION}>0",
                null,
                MediaStore.Audio.Media.DATE_ADDED + " DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < MAX_SONGS) {
                    val artist = c.getString(2).orEmpty().let { if (it == "<unknown>") "" else it }
                    out.add(Song(ContentUris.withAppendedId(base, c.getLong(0)), c.getString(1).orEmpty(), artist, c.getLong(3), c.getLong(4)))
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun toggleSong(s: Song) {
        if (selectedSongs.contains(s)) {
            selectedSongs.remove(s)
        } else {
            if (selectedSongs.size >= MAX_PICK) {
                toast(AppLang.t("حداکثر $MAX_PICK مورد.", "Up to $MAX_PICK items."))
                return
            }
            selectedSongs.add(s)
        }
        songAdapter?.notifyDataSetChanged()
        updateBars()
    }

    private class SongVH(val root: LinearLayout, val badge: TextView, val title: TextView, val sub: TextView) : RecyclerView.ViewHolder(root)

    private inner class SongAdapter : RecyclerView.Adapter<SongVH>() {
        override fun getItemCount(): Int = songs.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SongVH {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(8))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val badge = text("", 12f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER }
            row.addView(badge, LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginEnd = dp(14) })
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val title = text("", 14.5f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            val sub = text("", 12f, sec()).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            col.addView(title)
            col.addView(sub)
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            return SongVH(row, badge, title, sub)
        }

        override fun onBindViewHolder(h: SongVH, position: Int) {
            val s = songs[position]
            h.title.text = s.title.ifBlank { "—" }
            val parts = ArrayList<String>()
            if (s.artist.isNotBlank()) parts.add(s.artist)
            parts.add(OfflineTalarMedia.durText(s.durationMs))
            parts.add(OfflineTalarMedia.sizeText(s.size))
            h.sub.text = parts.joinToString("  ·  ")
            val idx = selectedSongs.indexOf(s)
            if (idx >= 0) {
                h.badge.text = (idx + 1).toString()
                h.badge.setTextColor(onAccent())
                h.badge.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(accent()) }
            } else {
                h.badge.text = ""
                h.badge.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(dp(2), sec()) }
            }
            h.root.setOnClickListener { toggleSong(s) }
        }
    }

    // ------------------------------------------------------------------ ردیف‌های عمومی (فایل، مخاطب، مکان)

    private class RowVH(val root: LinearLayout, val lead: TextView, val title: TextView, val sub: TextView) : RecyclerView.ViewHolder(root)

    private inner class RowAdapter(var rows: List<Row>) : RecyclerView.Adapter<RowVH>() {
        override fun getItemCount(): Int = rows.size
        override fun getItemViewType(position: Int): Int = rows[position].kind

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RowVH {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val lead = text("", 20f, fg(), bold = true).apply { gravity = Gravity.CENTER }
            row.addView(lead, LinearLayout.LayoutParams(dp(42), dp(42)).apply { marginEnd = dp(14) })
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val title = text("", 14.5f, bold = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            val sub = text("", 12f, sec()).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
            col.addView(title)
            col.addView(sub)
            row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            return RowVH(row, lead, title, sub)
        }

        override fun onBindViewHolder(h: RowVH, position: Int) {
            val r = rows[position]
            if (r.kind == K_HEADER) {
                h.root.setPadding(dp(16), dp(14), dp(16), dp(4))
                h.lead.visibility = View.GONE
                h.sub.visibility = View.GONE
                h.title.text = r.title
                h.title.setTextColor(accent())
                h.title.textSize = 13f
                h.root.setOnClickListener(null)
                h.root.isClickable = false
                return
            }
            h.root.setPadding(dp(16), dp(7), dp(16), dp(7))
            h.lead.visibility = View.VISIBLE
            h.title.setTextColor(fg())
            h.title.textSize = 14.5f
            h.title.text = r.title
            h.sub.visibility = if (r.sub.isBlank()) View.GONE else View.VISIBLE
            h.sub.text = r.sub

            var lead = r.lead
            var filled = false
            if (r.kind == K_FILE) {
                val fe = r.tag as FileEntry
                val idx = selectedFiles.indexOfFirst { it.uri == fe.uri }
                if (idx >= 0) { lead = (idx + 1).toString(); filled = true }
            }
            h.lead.text = lead
            h.lead.textSize = if (filled || r.kind == K_CONTACT) 15f else 20f
            h.lead.setTextColor(if (filled) onAccent() else fg())
            h.lead.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (filled) accent() else Color.argb(45, Color.red(accent()), Color.green(accent()), Color.blue(accent())))
            }
            h.root.alpha = if (r.onClick == null) 0.55f else 1f
            val click = r.onClick
            if (click != null) h.root.setOnClickListener { click() } else { h.root.setOnClickListener(null); h.root.isClickable = false }
        }
    }

    private fun newList(): RecyclerView = RecyclerView(act).apply {
        layoutManager = LinearLayoutManager(act)
        clipToPadding = false
        setPadding(0, 0, 0, dp(4))
        itemAnimator = null
    }

    // ------------------------------------------------------------------ فایل

    private fun showFiles() {
        content.removeAllViews()
        val rv = newList()
        val a = RowAdapter(emptyList())
        rowAdapter = a
        rv.adapter = a
        content.addView(rv, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        renderFileRows()
        if (!docsLoaded && hasMediaPermission(act)) {
            docsLoaded = true
            try {
                io.execute {
                    val list = queryRecentDocs()
                    main.post {
                        if (dialog?.isShowing != true) return@post
                        recentDocs.clear()
                        recentDocs.addAll(list)
                        if (currentPage == PAGE_FILE && fileDir == null) renderFileRows()
                    }
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun isVideoName(n: String): Boolean = n.substringAfterLast('.', "").lowercase() in setOf("mp4", "mkv", "3gp", "webm", "mov")

    private fun appRoot(): File = act.getExternalFilesDir(null) ?: act.filesDir

    private fun toggleFile(fe: FileEntry) {
        val i = selectedFiles.indexOfFirst { it.uri == fe.uri }
        if (i >= 0) {
            selectedFiles.removeAt(i)
        } else {
            if (selectedFiles.size >= MAX_PICK) {
                toast(AppLang.t("حداکثر $MAX_PICK مورد.", "Up to $MAX_PICK items."))
                return
            }
            selectedFiles.add(fe)
        }
        rowAdapter?.notifyDataSetChanged()
        updateBars()
    }

    private fun openAppSubDir(name: String) {
        val d = File(appRoot(), name)
        if (d.isDirectory) {
            fileDir = d
            renderFileRows()
        } else {
            toast(AppLang.t("هنوز چیزی در این پوشه نیست.", "Nothing in this folder yet."))
        }
    }

    private fun fileRow(fe: FileEntry): Row =
        Row(if (isVideoName(fe.name)) "🎬" else "📄", fe.name, OfflineTalarMedia.sizeText(fe.size), K_FILE, fe) { toggleFile(fe) }

    private fun renderFileRows() {
        val rows = ArrayList<Row>()
        val dir = fileDir
        if (dir == null) {
            rows.add(Row("💾", AppLang.t("حافظهٔ داخلی", "Internal storage"), AppLang.t("مرور همهٔ فایل‌های گوشی", "Browse all files on the phone")) {
                dialog?.dismiss(); main.post { host.pickInternal() }
            })
            rows.add(Row("🖼", AppLang.t("گالری", "Gallery"), AppLang.t("عکس و ویدیو", "Photos and videos")) { switchPage(PAGE_GALLERY) })
            rows.add(Row("🎵", AppLang.t("موسیقی", "Music"), AppLang.t("آهنگ‌های گوشی", "Music on the phone")) { switchPage(PAGE_MUSIC) })
            rows.add(Row("📁", AppLang.t("پوشهٔ برنامه", "App folder"), AppLang.t("فایل‌های ساخته‌شده و خروجی‌های برنامه", "Files the app created and exported")) {
                fileDir = appRoot(); renderFileRows()
            })
            rows.add(Row("🎬", AppLang.t("فیلم‌های استودیو", "Studio videos"), AppLang.t("فیلم‌های زیرنویس‌دار و دوبله‌شده‌ای که ساخته‌اید", "Subtitled and dubbed videos you made")) {
                openAppSubDir("subtitled_videos")
            })
            rows.add(Row("⬇", AppLang.t("فیلم‌های دانلودشده", "Downloaded movies"), AppLang.t("از «پخش زنده فیلم»", "From Live Movie")) {
                openAppSubDir("downloaded_movies")
            })
            if (recentDocs.isNotEmpty()) {
                rows.add(Row("", AppLang.t("فایل‌های اخیر", "Recent files"), kind = K_HEADER))
                for (fe in recentDocs) rows.add(fileRow(fe))
            }
        } else {
            val root = appRoot()
            val rel = try { "…/" + dir.relativeTo(root.parentFile ?: root).path } catch (_: Throwable) { dir.name }
            rows.add(Row("⬆", AppLang.t("بالا", "Up"), rel) {
                fileDir = if (dir == root) null else dir.parentFile
                renderFileRows()
            })
            val kids = (dir.listFiles() ?: emptyArray())
                .filter { !it.name.startsWith(".") && it.name != "talar_files" }
                .sortedWith(compareBy<File>({ !it.isDirectory }, { -it.lastModified() }))
            if (kids.isEmpty()) rows.add(Row("", AppLang.t("این پوشه خالی است.", "This folder is empty."), kind = K_HEADER))
            for (f in kids) {
                if (f.isDirectory) rows.add(Row("📂", f.name) { fileDir = f; renderFileRows() })
                else rows.add(fileRow(FileEntry(Uri.fromFile(f), f.name, f.length())))
            }
        }
        rowAdapter?.rows = rows
        rowAdapter?.notifyDataSetChanged()
    }

    /** فایل‌های غیررسانه‌ای اخیر (PDF، zip، …). روی اندروید جدید فقط فایل‌های قابل‌دیدن برای برنامه برمی‌گردند. */
    private fun queryRecentDocs(): List<FileEntry> {
        val out = ArrayList<FileEntry>()
        try {
            val files = MediaStore.Files.getContentUri("external")
            val idCol = MediaStore.Files.FileColumns._ID
            val nameCol = MediaStore.Files.FileColumns.DISPLAY_NAME
            val sizeCol = MediaStore.Files.FileColumns.SIZE
            val mimeCol = MediaStore.Files.FileColumns.MIME_TYPE
            val typeCol = MediaStore.Files.FileColumns.MEDIA_TYPE
            act.contentResolver.query(
                files,
                arrayOf(idCol, nameCol, sizeCol, mimeCol),
                "$typeCol=? AND $sizeCol>0 AND $sizeCol<=?",
                arrayOf(MediaStore.Files.FileColumns.MEDIA_TYPE_NONE.toString(), OfflineTalarProtocol.MAX_FILE_BYTES.toString()),
                MediaStore.Files.FileColumns.DATE_ADDED + " DESC"
            )?.use { c ->
                while (c.moveToNext() && out.size < MAX_RECENT_FILES) {
                    val name = c.getString(1).orEmpty()
                    val mime = c.getString(3).orEmpty()
                    if (name.isBlank() || name.startsWith(".") || mime == "vnd.android.document/directory") continue
                    if (OfflineTalarProtocol.isRiskyFile(name, mime)) continue
                    out.add(FileEntry(ContentUris.withAppendedId(files, c.getLong(0)), name, c.getLong(2)))
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    // ------------------------------------------------------------------ مخاطب

    private fun showContacts() {
        content.removeAllViews()
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val search = EditText(act).apply {
            hint = AppLang.t("🔎 جستجوی نام یا شماره…", "🔎 Search name or number…")
            setHintTextColor(sec())
            setTextColor(fg())
            textSize = 14f
            textDirection = AppLang.textDirection
            setSingleLine(true)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply { setColor(Color.argb(35, 128, 128, 128)); cornerRadius = dp(22).toFloat() }
        }
        col.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(12), dp(2), dp(12), dp(6))
        })
        val rv = newList()
        val a = RowAdapter(emptyList())
        rowAdapter = a
        rv.adapter = a
        col.addView(rv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        fun rebuild() {
            val q = search.text.toString().trim().lowercase()
            val rows = ArrayList<Row>()
            if (q.isEmpty()) rows.add(Row("✍", AppLang.t("نوشتن دستی نام و شماره", "Enter name and number by hand")) {
                dialog?.dismiss(); main.post { host.sendContact("", "") }
            })
            val digits = q.filter { it.isDigit() }
            for (p in people) {
                val ok = q.isEmpty() || p.name.lowercase().contains(q) || (digits.isNotEmpty() && p.phone.filter { it.isDigit() }.contains(digits))
                if (!ok) continue
                rows.add(Row(p.name.trim().take(1).ifEmpty { "?" }, p.name.ifBlank { p.phone }, p.phone, K_CONTACT, p) {
                    dialog?.dismiss(); main.post { host.sendContact(p.name, p.phone) }
                })
            }
            a.rows = rows
            a.notifyDataSetChanged()
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, af: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: android.text.Editable?) { rebuild() }
        })
        rebuild()
        if (peopleLoaded) return
        peopleLoaded = true
        try {
            io.execute {
                val list = queryPeople()
                main.post {
                    if (dialog?.isShowing != true) return@post
                    people.clear()
                    people.addAll(list)
                    if (currentPage == PAGE_CONTACT) rebuild()
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun queryPeople(): List<Person> {
        val out = ArrayList<Person>()
        val seen = HashSet<String>()
        try {
            val nameCol = ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
            val numCol = ContactsContract.CommonDataKinds.Phone.NUMBER
            act.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(nameCol, numCol),
                null, null,
                "$nameCol COLLATE LOCALIZED ASC"
            )?.use { c ->
                while (c.moveToNext() && out.size < MAX_CONTACTS) {
                    val name = c.getString(0).orEmpty().trim()
                    val num = c.getString(1).orEmpty().trim()
                    if (num.isEmpty()) continue
                    if (seen.add(name + "|" + num.filter { it.isDigit() })) out.add(Person(name, num))
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    // ------------------------------------------------------------------ مکان

    private fun showLocation() {
        content.removeAllViews()
        val token = ++locToken
        val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }

        val mapBox = FrameLayout(act).apply { setBackgroundColor(Color.argb(40, 128, 128, 128)) }
        val mapImg = ImageView(act).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        mapBox.addView(mapImg, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val pin = text("📍", 34f).apply { gravity = Gravity.CENTER; translationY = -dp(16).toFloat() }
        mapBox.addView(pin, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val status = text(AppLang.t("در حال پیدا کردن مکان شما…", "Finding your location…"), 12.5f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(Color.argb(150, 0, 0, 0)); cornerRadius = dp(14).toFloat() }
            setPadding(dp(12), dp(5), dp(12), dp(5))
        }
        mapBox.addView(status, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(10)
        })
        col.addView(mapBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(200)))

        val rv = newList()
        val a = RowAdapter(emptyList())
        rowAdapter = a
        rv.adapter = a
        col.addView(rv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(6) })
        content.addView(col, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        fun manualRow(lat: Double?, lon: Double?) = Row("✍", AppLang.t("نوشتن مختصات یا نام مکان", "Enter coordinates or a place name")) {
            dialog?.dismiss(); main.post { host.editLocation(lat, lon) }
        }
        a.rows = listOf(
            Row("📍", AppLang.t("در حال پیدا کردن مکان شما…", "Finding your location…"), AppLang.t("چند ثانیه صبر کنید", "Please wait a few seconds")),
            manualRow(null, null)
        )
        a.notifyDataSetChanged()

        fun found(loc: Location?) {
            if (token != locToken || dialog?.isShowing != true || currentPage != PAGE_LOCATION) return
            if (loc == null) {
                status.text = AppLang.t("مکان پیدا نشد", "Location not found")
                a.rows = listOf(
                    Row("🔄", AppLang.t("دوباره تلاش کن", "Try again"), AppLang.t("GPS را روشن کنید و بیرون از ساختمان امتحان کنید", "Turn GPS on and try outdoors")) { showLocation() },
                    manualRow(null, null)
                )
                a.notifyDataSetChanged()
                return
            }
            val lat = loc.latitude
            val lon = loc.longitude
            val acc = if (loc.hasAccuracy()) AppLang.t("دقت ±${loc.accuracy.toInt()} متر", "Accuracy ±${loc.accuracy.toInt()} m") else ""
            status.text = String.format(Locale.US, "%.5f, %.5f", lat, lon)
            a.rows = listOf(
                Row("📍", AppLang.t("ارسال موقعیت فعلی من", "Send my current location"), acc) {
                    dialog?.dismiss(); main.post { host.sendLocation(lat, lon) }
                },
                manualRow(lat, lon)
            )
            a.notifyDataSetChanged()
            loadMap(lat, lon, mapImg, token)
        }

        fun begin() {
            try { host.findLocation { loc -> main.post { found(loc) } } } catch (_: Throwable) { found(null) }
        }
        if (hasLocationPermission(act)) begin()
        else askPerms(locationPermissions) {
            if (token != locToken || dialog?.isShowing != true) return@askPerms
            if (hasLocationPermission(act)) begin() else {
                status.text = AppLang.t("بدون مجوز مکان", "No location permission")
                a.rows = listOf(manualRow(null, null))
                a.notifyDataSetChanged()
            }
        }
    }

    /** پیش‌نمایش نقشه از کاشی‌های OpenStreetMap؛ فقط اگر اینترنت باشد. بدون اینترنت همان زمینهٔ ساده می‌ماند. */
    private fun loadMap(lat: Double, lon: Double, into: ImageView, token: Int) {
        try {
            io.execute {
                val bmp = fetchMap(lat, lon)
                if (bmp != null) main.post {
                    if (dialog?.isShowing == true && currentPage == PAGE_LOCATION && token == locToken) into.setImageBitmap(bmp)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun fetchMap(lat: Double, lon: Double): Bitmap? = try {
        val z = 16
        val n = 1 shl z
        val rad = Math.toRadians(lat.coerceIn(-85.0, 85.0))
        val x = (lon + 180.0) / 360.0 * n
        val y = (1.0 - Math.log(Math.tan(rad) + 1.0 / Math.cos(rad)) / Math.PI) / 2.0 * n
        val tx = x.toInt()
        val ty = y.toInt()
        val sheet = Bitmap.createBitmap(768, 768, Bitmap.Config.ARGB_8888)
        val cv = Canvas(sheet)
        var any = false
        for (dx in -1..1) for (dy in -1..1) {
            val t = fetchTile(z, tx + dx, ty + dy) ?: continue
            cv.drawBitmap(t, ((dx + 1) * 256).toFloat(), ((dy + 1) * 256).toFloat(), null)
            any = true
        }
        if (!any) null else {
            val px = ((x - (tx - 1)) * 256).toInt()
            val py = ((y - (ty - 1)) * 256).toInt()
            val w = 512
            val h = 320
            Bitmap.createBitmap(sheet, (px - w / 2).coerceIn(0, 768 - w), (py - h / 2).coerceIn(0, 768 - h), w, h)
        }
    } catch (_: Throwable) {
        null
    }

    private fun fetchTile(z: Int, x: Int, y: Int): Bitmap? {
        val max = 1 shl z
        if (x < 0 || y < 0 || x >= max || y >= max) return null
        var conn: HttpURLConnection? = null
        return try {
            val c = URL("https://tile.openstreetmap.org/$z/$x/$y.png").openConnection() as HttpURLConnection
            conn = c
            c.connectTimeout = 4000
            c.readTimeout = 4000
            c.setRequestProperty("User-Agent", "PersianFontKeyboard-OfflineHall/1.0 (Android)")
            if (c.responseCode != 200) null else c.inputStream.use { BitmapFactory.decodeStream(it) }
        } catch (_: Throwable) {
            null
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) { }
        }
    }
}
