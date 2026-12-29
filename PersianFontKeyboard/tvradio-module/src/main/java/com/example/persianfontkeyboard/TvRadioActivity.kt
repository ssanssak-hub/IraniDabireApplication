package com.example.persianfontkeyboard

import com.example.persianfontkeyboard.tvradio.TvRadioModule

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

/**
 * «پخش زنده شبکه‌های تلویزیونی و رادیویی» — صفحهٔ فهرست کانال‌ها (زیرمجموعهٔ «استودیو فیلم، زیرنویس و دوبله»).
 *
 * برنامه خود سیگنال پخش هوایی دریافت نمی‌کند؛ یک پخش‌کنندهٔ IPTV است که پلی‌لیست‌های عمومی (iptv-org) و
 * اشتراک‌ها/لینک‌های شخصی خود کاربر (M3U، Xtream Codes، فایل گوشی) را می‌خواند، کانال‌ها را خودکار
 * دسته‌بندی می‌کند (ایرانی/خارجی، موضوع، کشور) و در [TvRadioPlayerActivity] پخش می‌کند.
 */
class TvRadioActivity : AppCompatActivity() {

    companion object {
        /** «fav» یا «recent»: صفحه روی علاقه‌مندی‌ها یا آخرین دیده‌شده‌ها باز شود */
        const val EXTRA_FILTER = "filter"

        /** کلید کانالی که باید پس از بارگذاری فهرست مستقیم باز شود (لمس اعلان یادآور برنامه). */
        const val EXTRA_OPEN_KEY = "open_key"
    }

    private var pendingOpenKey: String? = null

    /** محل همگام فایل «کانال‌های سالم من» (CreateDocument)؛ نتیجه ذخیره و فایل بلافاصله نوشته می‌شود. */
    private val pickHealthyLocation = registerForActivityResult(ActivityResultContracts.CreateDocument("audio/x-mpegurl")) { uri ->
        if (uri != null) {
            TvrHealthyList.setSyncUri(this, uri)
            StreamSmartSettings.setHealthyAuto(this, true)
            val app = applicationContext
            val items = all
            Thread {
                val cnt = TvrHealthyList.rebuild(app, items)
                runOnUiThread { toast(if (cnt < 0) AppLang.t("نوشتن فایل ناموفق بود", "Writing the file failed") else AppLang.t("محل همگام تنظیم شد؛ ${n(cnt)} کانال سالم نوشته شد", "Sync location set; ${n(cnt)} healthy channels written")) }
            }.start()
        }
    }

    private enum class Scope { ALL, FAV, ADULT_FAV, RECENT, RADIO, IRANIAN, AFGHAN, FOREIGN }

    private var all: List<StreamItem> = emptyList()
    private var errors: List<String> = emptyList()
    private var scope = Scope.ALL
    private var category: StreamCategory? = null
    private var country: String? = null
    private var query = ""

    private lateinit var scopeRow: LinearLayout
    private lateinit var catRow: LinearLayout
    private lateinit var countryBtn: Button
    private lateinit var statusText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var adapter: ChannelAdapter

    private val pickM3u = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importLocal(uri)
    }

    /** تکه‌های QR فهرست شخصی که تا الان اسکن شده. */
    private var qrAssembler = TvrShare.Assembler()

    private val scanQr = registerForActivityResult(com.journeyapps.barcodescanner.ScanContract()) { r ->
        val text = r?.contents ?: return@registerForActivityResult
        handleScanned(text)
    }

    private fun startQrScan() {
        scanQr.launch(com.journeyapps.barcodescanner.ScanOptions().apply {
            setDesiredBarcodeFormats(com.journeyapps.barcodescanner.ScanOptions.QR_CODE)
            setPrompt(AppLang.t("QR فهرست شخصی را داخل کادر بگیرید", "Place the personal-list QR inside the frame"))
            setBeepEnabled(false)
            setOrientationLocked(false)
        })
    }

    private fun handleScanned(text: String) {
        val t = text.trim()
        when {
            TvrShare.isChunk(t) -> {
                if (!qrAssembler.add(t)) { toast(AppLang.t("این QR معتبر نیست", "This QR isn't valid")); return }
                if (!qrAssembler.complete) {
                    toast(AppLang.t("${n(qrAssembler.have)} از ${n(qrAssembler.need)} QR اسکن شد؛ بعدی را اسکن کنید", "${qrAssembler.have} of ${qrAssembler.need} QRs scanned; scan the next one"))
                    startQrScan()
                    return
                }
                val entries = try { qrAssembler.entries() } catch (_: Exception) { emptyList() }
                qrAssembler = TvrShare.Assembler()
                val cnt = TvrShareUi.saveEntries(this, AppLang.t("فهرست شخصی (QR)", "Personal list (QR)"), entries)
                if (cnt == 0) toast(AppLang.t("کانالی در QR نبود", "No channel in the QR"))
                else { toast(AppLang.t("${n(cnt)} کانال اضافه شد", "$cnt channels added")); load(false) }
            }
            t.startsWith("http://", true) || t.startsWith("https://", true) -> {
                // QR یک لینک M3U
                val acc = TvrAccount(TvrAccount.newId(), AppLang.t("فهرست شخصی (لینک QR)", "Personal list (QR link)"), "m3u", t)
                AlertDialog.Builder(this)
                    .setTitle(AppLang.t("افزودن این فهرست؟", "Add this list?"))
                    .setMessage(t)
                    .setPositiveButton(AppLang.t("افزودن", "Add")) { _, _ -> TvrStore.saveAccount(this, acc); load(false) }
                    .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
                    .showStyled()
            }
            else -> toast(AppLang.t("این QR فهرست کانال نیست", "This QR isn't a channel list"))
        }
    }

    private fun shareFavoritesQr() {
        val favs = TvrStore.favorites(this)
        val sep = TvrAdultTools.separateFavs(this)
        // با «علاقه‌مندی‌های ۱۸+ جدا» کانال‌های ۱۸+ هرگز در QR اشتراک فهرست عادی نمی‌آیند
        val list = favs.mapNotNull { TvrRepo.find(it) }.filter { !(sep && it.info.adult) }.map { it.best }
        if (list.isEmpty()) { toast(AppLang.t("هنوز کانالی را علاقه‌مندی نکرده‌ای؛ روی ☆ بزنید", "No favorites yet; tap ☆")); return }
        TvrShareUi.showQr(this, AppLang.t("QR فهرست شخصی (علاقه‌مندی‌ها)", "Personal list QR (favorites)"), list)
    }

    // ------------------------------------------------------------------ چرخهٔ حیات

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeManager.apply(this)
        super.onCreate(savedInstanceState)
        buildUi()
        MainMenuApply.attach(this, MenuTarget.SUBTITLE_CREATE)
        pendingOpenKey = intent.getStringExtra(EXTRA_OPEN_KEY)
        when (intent.getStringExtra(EXTRA_FILTER)) {
            "fav" -> scope = Scope.FAV
            "recent" -> scope = Scope.RECENT
        }
        val start: () -> Unit = {
            // لینک‌ها بعضی وقت‌ها منقضی می‌شوند: اگر آخرین به‌روزرسانی بیش از ۶ ساعت پیش بوده، خودکار تازه می‌شود
            val stale = System.currentTimeMillis() - TvrStore.lastUpdate(this) > 6L * 3600_000L
            if (TvrRepo.current.isNotEmpty()) {
                all = TvrRepo.current
                refreshUi()
                openPendingKey()
                if (stale) load(true, true)
            } else load(stale)
        }
        if (TvrStore.noticeAccepted(this)) start() else showNotice(start)
        // به‌روزرسانی روزانهٔ پس‌زمینه (اگر کاربر خاموش نکرده)
        TvrUpdateScheduler.ensureScheduled(this)
    }

    override fun onStart() {
        super.onStart()
        TvrAdultPrivacy.onStart()
    }

    override fun onStop() {
        TvrAdultPrivacy.onStop(this)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // بعد از برگشت از پخش‌کننده: علاقه‌مندی‌ها و آخرین دیده‌شده‌ها ممکن است عوض شده باشند
        if (all.isNotEmpty() && ::adapter.isInitialized) refreshUi()
        TvrAdultPrivacy.applySecure(this, TvrAdultTools.secureScreen(this) && TvrParental.adultVisible(this))
        // گزارش به‌روزرسانی خودکارِ پس‌زمینه که هنوز دیده نشده (یک بار)
        if (TvrStore.noticeAccepted(this)) TvrUpdateUi.showUnseenIfAny(this)
    }

    // ------------------------------------------------------------------ ابزارهای ظاهر

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun attrColor(attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        return if (theme.resolveAttribute(attr, tv, true)) tv.data else fallback
    }

    private fun textColorAttr() = attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appText"), Color.BLACK)
    private fun secondaryAttr() = attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appSecondaryText"), Color.GRAY)
    private fun en() = AppLang.isEnglish
    private fun n(i: Int): String = if (en()) i.toString() else TehranTime.faDigits(i.toString())
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun chip(text: String, selected: Boolean, onClick: () -> Unit): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setPadding(dp(12), dp(6), dp(12), dp(6))
        setTextColor(if (selected) attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appToolbarText"), Color.WHITE) else textColorAttr())
        background = GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(if (selected) attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appToolbar"), Color.DKGRAY) else attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appSurface"), Color.LTGRAY))
        }
        setOnClickListener { onClick() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(4), dp(2), dp(4), dp(2))
        }
    }

    private fun chipScroller(row: LinearLayout): HorizontalScrollView = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        setPadding(dp(6), 0, dp(6), 0)
        addView(row)
    }

    private fun buildUi() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            fitsSystemWindows = true
            setBackgroundColor(attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appBackground"), Color.WHITE))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setBackgroundColor(attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appToolbar"), Color.DKGRAY))
        }
        bar.addView(ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            setBackgroundColor(Color.TRANSPARENT)
            contentDescription = AppLang.t("بازگشت", "Back")
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        bar.addView(TextView(this).apply {
            text = AppLang.t("پخش زنده شبکه‌های تلویزیونی و رادیویی", "Live TV and radio channels")
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appToolbarText"), Color.WHITE))
            setPadding(dp(8), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        bar.addView(Button(this).apply {
            text = "🌐"
            textSize = 14f
            minWidth = 0
            minimumWidth = 0
            contentDescription = AppLang.t("تنظیمات ترجمه و دوبله", "Translation and dubbing settings")
            setOnClickListener { startActivity(Intent(this@TvRadioActivity, com.example.persianfontkeyboard.translate.TranslateDubSettingsActivity::class.java)) }
        })
        bar.addView(Button(this).apply {
            text = "⟳"
            textSize = 14f
            minWidth = 0
            minimumWidth = 0
            contentDescription = AppLang.t("به‌روزرسانی فهرست", "Refresh list")
            setOnClickListener { load(true) }
        })
        bar.addView(Button(this).apply {
            text = "⋮"
            textSize = 14f
            minWidth = 0
            minimumWidth = 0
            contentDescription = AppLang.t("منو", "Menu")
            setOnClickListener { showMenu() }
        })
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val search = EditText(this).apply {
            hint = AppLang.t("🔎 جستجوی نام کانال…", "🔎 Search channel name…")
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT
            textSize = 14f
            setPadding(dp(14), dp(8), dp(14), dp(8))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {
                    query = s?.toString().orEmpty()
                    if (all.isNotEmpty()) refreshList()
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })
        }
        outer.addView(search, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(10), dp(6), dp(10), 0)
        })

        scopeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        outer.addView(chipScroller(scopeRow), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        catRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        outer.addView(chipScroller(catRow), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        countryBtn = Button(this).apply {
            textSize = 12f
            setOnClickListener { showCountryDialog() }
        }
        outer.addView(countryBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            setMargins(dp(10), 0, dp(10), 0)
        })

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { isIndeterminate = true; visibility = View.GONE }
        outer.addView(progress, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(4)))
        statusText = TextView(this).apply {
            textSize = 12f
            setTextColor(secondaryAttr())
            setPadding(dp(14), dp(4), dp(14), dp(4))
        }
        outer.addView(statusText)

        adapter = ChannelAdapter()
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@TvRadioActivity)
            this.adapter = this@TvRadioActivity.adapter
            setHasFixedSize(false)
        }
        outer.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(outer)
    }

    // ------------------------------------------------------------------ بارگذاری و فیلتر

    /**
     * [force] = دانلود دوبارهٔ همهٔ منبع‌ها (به‌روزرسانی لینک‌ها)؛ [auto] = به‌روزرسانی خودکار هنگام ورود (بدون پیام مزاحم).
     * بعد از به‌روزرسانی دستی، تعداد لینک‌های تازه و لینک‌های منقضی‌شده گزارش می‌شود.
     */
    private fun load(force: Boolean, auto: Boolean = false) {
        progress.visibility = View.VISIBLE
        statusText.text = if (force) AppLang.t("در حال به‌روزرسانی لینک کانال‌ها…", "Updating channel links…")
        else AppLang.t("در حال دریافت فهرست کانال‌ها… (بار اول چند ثانیه طول می‌کشد)", "Downloading the channel list… (the first time takes a few seconds)")
        val app = applicationContext
        if (force) {
            // به‌روزرسانی کامل: دریافت منبع‌ها + آزمون لینک‌ها + گزارش
            Thread {
                val rep = try {
                    TvrUpdater.run(
                        app, auto, false, if (auto) TvrUpdater.FOREGROUND_AUTO else TvrUpdater.MANUAL,
                        cancelled = { isFinishing || isDestroyed },
                        onLoaded = { items ->
                            runOnUiThread {
                                if (isFinishing || isDestroyed) return@runOnUiThread
                                all = items
                                refreshUi()
                                openPendingKey()
                            }
                        },
                        onStatus = { t -> runOnUiThread { if (!isFinishing && !isDestroyed) statusText.text = t } }
                    )
                } catch (_: Throwable) { null }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    progress.visibility = View.GONE
                    if (rep == null) {
                        statusText.text = AppLang.t("خطا در دریافت فهرست", "Error loading the list")
                        return@runOnUiThread
                    }
                    all = TvrRepo.current
                    errors = rep.sources.filter { it.error != null }.map { it.title + ": " + it.error }
                    refreshUi()
                    if (!auto) TvrUpdateUi.showReport(this, rep)
                }
            }.start()
            return
        }
        Thread {
            val r = try { TvrRepo.load(app, force) } catch (_: Throwable) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                progress.visibility = View.GONE
                if (r == null) {
                    statusText.text = AppLang.t("خطا در دریافت فهرست", "Error loading the list")
                    return@runOnUiThread
                }
                all = r.items
                errors = r.errors
                refreshUi()
                openPendingKey()
                if (force && r.fromNetwork) afterNetworkUpdate()
                if (force && !auto) {
                    toast(
                        if (r.fromNetwork) AppLang.t(
                            "لینک‌ها به‌روز شد: ${n(r.added)} لینک تازه، ${n(r.removed)} لینک منقضی/حذف‌شده" +
                                (if (r.discovered > 0) " (${n(r.discovered)} لینک از گیت‌هاب/هاگینگ‌فیس جمع شد)" else ""),
                            "Links updated: ${n(r.added)} new, ${n(r.removed)} expired or removed" +
                                (if (r.discovered > 0) " (${n(r.discovered)} links collected from GitHub/Hugging Face)" else "")
                        ) else AppLang.t(
                            "اینترنت یا سرور فهرست‌ها در دسترس نبود (اگر VPN دارید روشن/عوض کنید)؛ فهرست ذخیره‌شده نمایش داده شد",
                            "The list servers weren't reachable (try turning a VPN on or switching it); showing the saved list"
                        )
                    )
                }
            }
        }.start()
    }

    /** اگر از اعلان یادآور آمده‌ایم، کانال همان برنامه را باز می‌کند (یک بار). */
    private fun openPendingKey() {
        val k = pendingOpenKey ?: return
        val item = TvrRepo.find(k) ?: return
        pendingOpenKey = null
        open(item)
    }

    /**
     * بعد از هر به‌روزرسانی موفق فهرست از اینترنت: لینک‌های علاقه‌مندی‌ها بی‌صدا آزموده می‌شوند (کانال خراب نشان ⚠ می‌گیرد)
     * و در صورت روشن بودن، فایل «کانال‌های سالم من» دوباره نوشته می‌شود.
     */
    private fun afterNetworkUpdate() {
        val app = applicationContext
        val doCheck = StreamSmartSettings.autoFavCheck(app)
        val doList = StreamSmartSettings.healthyAuto(app)
        if (!doCheck && !doList) return
        val items = all
        Thread {
            if (doCheck) {
                val favs = TvrStore.favorites(app)
                val favItems = items.filter { it.key in favs }
                if (favItems.isNotEmpty()) try { TvrHealth.checkQuiet(app, favItems) { isFinishing || isDestroyed } } catch (_: Throwable) { }
            }
            if (doList) TvrHealthyList.rebuild(app, items)
            runOnUiThread { if (!isFinishing && !isDestroyed && ::adapter.isInitialized) adapter.notifyDataSetChanged() }
        }.start()
    }

    private fun baseList(): List<StreamItem> {
        val favs = TvrStore.favorites(this)
        var l: List<StreamItem> = when (scope) {
            Scope.ALL -> all
            // «علاقه‌مندی‌های ۱۸+ جدا» (اختیاری): ۱۸+ ها از ⭐ عادی بیرون می‌روند و در 🔞⭐ جدا می‌آیند
            Scope.FAV -> all.filter { it.key in favs && !(TvrAdultTools.separateFavs(this) && it.info.adult) }
            Scope.ADULT_FAV -> all.filter { it.key in favs && it.info.adult }
            Scope.RECENT -> TvrStore.recents(this).mapNotNull { TvrRepo.find(it) }
                .filter { !(TvrAdultTools.noHistory(this) && it.info.adult) }
            Scope.RADIO -> all.filter { it.info.category == StreamCategory.RADIO || it.info.category == StreamCategory.RADIO_VISUAL }
            Scope.IRANIAN -> all.filter { it.info.origin == StreamOrigin.IRANIAN }
            Scope.AFGHAN -> all.filter { it.info.origin == StreamOrigin.AFGHAN }
            Scope.FOREIGN -> all.filter { it.info.origin == StreamOrigin.FOREIGN }
        }
        // کانال‌های ۱۸+ فقط تا ۱۰ دقیقه بعد از وارد کردن رمز برنامه دیده می‌شوند
        if (!TvrParental.adultVisible(this)) l = l.filter { !it.info.adult }
        // پنهان‌کردن اختیاریِ کانال‌های مردهٔ ۱۸+ (پس از «تست» در ابزارهای ۱۸+)
        if (TvrAdultTools.hideDeadAdult(this)) l = l.filter { !TvrAdultTools.shouldHideDead(this, it) }
        country?.let { c -> l = l.filter { it.info.country == c } }
        if (query.isNotBlank()) {
            val q = StreamClassifier.norm(query)
            l = l.filter { StreamClassifier.norm(it.name).contains(q) }
        }
        return l
    }

    private fun shown(): List<StreamItem> {
        val base = TvrMore.filter(this, baseList())
        val c = category ?: return base
        return base.filter { it.info.category == c }
    }

    private fun refreshUi() {
        buildScopeChips()
        refreshList()
    }

    private fun buildScopeChips() {
        scopeRow.removeAllViews()
        if (TvrMore.kids(this)) {
            scope = Scope.ALL
            country = null
            category = null
            scopeRow.addView(chip("🔒 " + AppLang.t("خروج از حالت کودک", "Exit kids mode"), false) { TvrMore.exitKids(this) { refreshUi() } })
            return
        }
        fun add(label: String, s: Scope) = scopeRow.addView(chip(label, scope == s) {
            scope = s
            country = null
            category = null
            refreshUi()
        })
        add(AppLang.t("همه", "All"), Scope.ALL)
        add("⭐ " + AppLang.t("علاقه‌مندی", "Favorites"), Scope.FAV)
        if (TvrAdultTools.separateFavs(this) && TvrParental.adultVisible(this)) add("🔞⭐ " + AppLang.t("علاقه‌مندی ۱۸+", "18+ favorites"), Scope.ADULT_FAV)
        add("🕘 " + AppLang.t("آخرین دیده‌شده", "Recent"), Scope.RECENT)
        add("📻 " + AppLang.t("رادیو", "Radio"), Scope.RADIO)
        scopeRow.addView(chip("🎛 " + AppLang.t("رادیو پلاس", "Radio plus"), false) {
            startActivity(Intent(this, TvrRadioHubActivity::class.java))
        })
        scopeRow.addView(chip("📴 " + AppLang.t("رادیو آفلاین (FM)", "Offline radio (FM)"), false) {
            startActivity(Intent(this, TvrFmRadioActivity::class.java))
        })
        add(StreamOrigin.IRANIAN.icon + " " + StreamOrigin.IRANIAN.title(en()), Scope.IRANIAN)
        add(StreamOrigin.AFGHAN.icon + " " + StreamOrigin.AFGHAN.title(en()), Scope.AFGHAN)
        add(StreamOrigin.FOREIGN.icon + " " + StreamOrigin.FOREIGN.title(en()), Scope.FOREIGN)
    }

    private fun refreshList() {
        TvrAdultPrivacy.applySecure(this, TvrAdultTools.secureScreen(this) && TvrParental.adultVisible(this))
        val base = TvrMore.filter(this, baseList())
        // چیپ‌های دسته‌بندی فقط شامل دسته‌هایی است که در این نما کانال دارند
        val counts = LinkedHashMap<StreamCategory, Int>()
        for (c in StreamCategory.values()) {
            val k = base.count { it.info.category == c }
            if (k > 0) counts[c] = k
        }
        if (category != null && category !in counts) category = null
        catRow.removeAllViews()
        catRow.addView(chip(AppLang.t("همهٔ دسته‌ها", "All categories") + " (" + n(base.size) + ")", category == null) { category = null; refreshList() })
        for ((c, k) in counts) {
            catRow.addView(chip(c.icon + " " + c.title(en()) + " (" + n(k) + ")", category == c) { category = c; refreshList() })
        }
        // کشور: فقط وقتی چند کشور در فهرست هست
        val countries = baseCountries()
        countryBtn.visibility = if (countries.size > 1 && (scope == Scope.ALL || scope == Scope.FOREIGN || scope == Scope.RADIO)) View.VISIBLE else View.GONE
        countryBtn.text = "🌍 " + AppLang.t("کشور: ", "Country: ") + (country?.let { StreamClassifier.countryName(it, en()) } ?: AppLang.t("همه", "All"))

        val list = shown()
        adapter.data = list
        adapter.notifyDataSetChanged()
        statusText.text = if (list.isEmpty()) {
            when {
                all.isEmpty() -> (errors.firstOrNull()?.let { AppLang.t("فهرست دریافت نشد: ", "Couldn't load the list: ") + it } ?: AppLang.t("هنوز فهرستی بارگذاری نشده", "No list loaded yet"))
                scope == Scope.FAV || scope == Scope.ADULT_FAV -> AppLang.t("هنوز کانالی را علاقه‌مندی نکرده‌ای؛ روی ☆ بزنید", "No favorites yet; tap ☆")
                else -> AppLang.t("کانالی پیدا نشد", "No channels found")
            }
        } else {
            AppLang.t("${n(list.size)} کانال", "${n(list.size)} channels") +
                (if (errors.isNotEmpty()) AppLang.t(" • … بعضی منبع‌ها دریافت نشدند (منو ← منبع‌ها)", " • some sources failed (menu → sources)") else "")
        }
    }

    private fun baseCountries(): List<String> {
        val saved = country
        country = null
        val l = baseList()
        country = saved
        return l.map { it.info.country }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    }

    private fun showCountryDialog() {
        val saved = country
        country = null
        val l = baseList()
        country = saved
        val counts = l.map { it.info.country }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
        val labels = listOf(AppLang.t("همهٔ کشورها", "All countries")) + counts.map { StreamClassifier.countryName(it.key, en()) + " (" + n(it.value) + ")" }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کشور", "Country"))
            .setItems(labels.toTypedArray()) { _, which ->
                country = if (which == 0) null else counts[which - 1].key
                category = null
                refreshList()
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ فهرست

    private inner class ChannelAdapter : RecyclerView.Adapter<ChannelAdapter.VH>() {
        var data: List<StreamItem> = emptyList()

        inner class VH(val box: LinearLayout, val logo: ImageView, val title: TextView, val sub: TextView, val star: TextView) : RecyclerView.ViewHolder(box)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val box = LinearLayout(this@TvRadioActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(8), dp(8), dp(8))
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val logo = ImageView(this@TvRadioActivity).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(attrColor(TvRadioModule.res(this@TvRadioActivity, "attr", "appSurface"), Color.LTGRAY)) }
                setPadding(dp(3), dp(3), dp(3), dp(3))
            }
            box.addView(logo, LinearLayout.LayoutParams(dp(52), dp(52)))
            val col = LinearLayout(this@TvRadioActivity).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, dp(8), 0) }
            val title = TextView(this@TvRadioActivity).apply {
                textSize = 15f
                setTypeface(null, Typeface.BOLD)
                setTextColor(textColorAttr())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG
            }
            val sub = TextView(this@TvRadioActivity).apply {
                textSize = 12f
                setTextColor(secondaryAttr())
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            col.addView(title)
            col.addView(sub)
            box.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val star = TextView(this@TvRadioActivity).apply {
                textSize = 22f
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(6), dp(10), dp(6))
            }
            box.addView(star, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            return VH(box, logo, title, sub, star)
        }

        override fun getItemCount(): Int = data.size

        override fun onBindViewHolder(h: VH, position: Int) {
            val item = data[position]
            val favNow = TvrStore.favorites(this@TvRadioActivity).contains(item.key)
            val broken = favNow && TvrHealth.itemState(this@TvRadioActivity, item) == TvrHealth.DEAD
            val hasPreset = TvrChannelPresets.get(this@TvRadioActivity, item.key) != null
            h.title.text = (if (broken) "⚠ " else "") + (if (hasPreset) "🎛 " else "") + item.name
            val parts = ArrayList<String>()
            // علت آخرین شکست این کانال (ترجمهٔ زنده/پخش)، مثل «⚠ از این کانال صدایی نرسید»؛ با اولین موفقیت پاک می‌شود
            StreamFailLog.badge(this@TvRadioActivity, item)?.let { parts.add(it) }
            parts.add(item.info.category.icon + " " + item.info.category.title(en()))
            if (item.info.country.isNotBlank()) parts.add(StreamClassifier.countryName(item.info.country, en()))
            val best = item.best.height
            if (best > 0) parts.add(n(best) + "p")
            if (item.variants.size > 1) parts.add(AppLang.t("${n(item.variants.size)} لینک", "${n(item.variants.size)} links"))
            h.sub.text = parts.joinToString(" • ")
            TvrLogos.load(item.logo, h.logo)
            val fav = TvrStore.favorites(this@TvRadioActivity).contains(item.key)
            h.star.text = if (fav) "★" else "☆"
            h.star.setTextColor(if (fav) Color.rgb(255, 193, 7) else secondaryAttr())
            h.star.setOnClickListener {
                val now = TvrStore.toggleFavorite(this@TvRadioActivity, item.key)
                h.star.text = if (now) "★" else "☆"
                h.star.setTextColor(if (now) Color.rgb(255, 193, 7) else secondaryAttr())
                if ((scope == Scope.FAV || scope == Scope.ADULT_FAV) && !now) refreshList()
            }
            h.box.setOnClickListener { open(item) }
            h.box.setOnLongClickListener { showChannelMenu(item); true }
        }
    }

    /** تست سلامت لینک‌های کانال‌های همین فهرست؛ نتیجه برای مرتب‌کردن/پنهان‌کردن مرده‌ها نگه داشته می‌شود. */
    private fun startHealthCheck() {
        val items = all
        if (items.isEmpty()) { toast(AppLang.t("فهرست خالی است", "The list is empty")); return }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("🩺 بررسی سلامت لینک‌ها", "🩺 Check link health"))
            .setMessage(
                AppLang.t(
                    "از هر کانال دو لینک اول با یک درخواست کوچک (چند کیلوبایت) سنجیده می‌شود؛ برای فهرست بزرگ چند دقیقه طول می‌کشد و کمی اینترنت مصرف می‌شود. لینک‌های مرده ته فهرست می‌روند (یا اگر «پنهان‌کردن مرده‌ها» را بزنید دیده نمی‌شوند). لینک‌هایی که ورود یا مجوز لازم دارند «نامشخص» می‌مانند.",
                    "The first two links of each channel are probed with one tiny request (a few KB); a big list takes a few minutes and uses a little data. Dead links move to the bottom (or are hidden if you choose “Hide dead channels”). Links that need a login stay “unknown”."
                )
            )
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ -> runHealthCheck(items) }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    @Volatile private var healthCancel = false

    private fun runHealthCheck(items: List<StreamItem>) {
        healthCancel = false
        progress.visibility = View.VISIBLE
        val app = applicationContext
        Thread {
            val r = try {
                TvrHealth.check(
                    app, items, false,
                    cancelled = { healthCancel || isFinishing },
                    onProgress = { d, t ->
                        runOnUiThread {
                            if (!isFinishing) statusText.text = AppLang.t("در حال بررسی لینک‌ها… ${n(d)} از ${n(t)}", "Checking links… ${n(d)} of ${n(t)}")
                        }
                    }
                )
            } catch (_: Throwable) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                progress.visibility = View.GONE
                if (r == null) { toast(AppLang.t("بررسی ناموفق بود", "The check failed")); return@runOnUiThread }
                toast(
                    AppLang.t(
                        "تمام شد: ${n(r.ok)} سالم، ${n(r.dead)} مرده، ${n(r.unknown)} نامشخص",
                        "Done: ${n(r.ok)} working, ${n(r.dead)} dead, ${n(r.unknown)} unknown"
                    )
                )
                load(false)
            }
        }.start()
    }

    private fun open(item: StreamItem) {
        if (TvrParental.isLocked(this, item)) {
            TvrParental.unlock(this) { open(item) }
            return
        }
        TvrSession.queue = adapter.data.map { it.key }
        startActivity(Intent(this, TvRadioPlayerActivity::class.java).putExtra(TvRadioPlayerActivity.EXTRA_KEY, item.key))
    }

    private fun showChannelMenu(item: StreamItem) {
        if (TvrMore.kids(this)) return
        val fav = TvrStore.favorites(this).contains(item.key)
        val labels = arrayOf(
            if (fav) AppLang.t("حذف از علاقه‌مندی‌ها", "Remove from favorites") else AppLang.t("⭐ افزودن به علاقه‌مندی‌ها", "⭐ Add to favorites"),
            AppLang.t("🔐 نام کاربری و رمز این کانال…", "🔐 Username and password for this channel…"),
            AppLang.t("📋 کپی لینک پخش", "📋 Copy stream link"),
            AppLang.t("ℹ لینک‌ها و جزئیات", "ℹ Links and details"),
            AppLang.t("🎛 پیش‌تنظیم ترجمه و دوبله…", "🎛 Translation & dubbing preset…"),
            AppLang.t("🩺 بررسی این کانال", "🩺 Check this channel"),
            AppLang.t("🚩 این لینک خراب است (یافتن جایگزین)", "🚩 This link is broken (find a replacement)"),
            AppLang.t("📂 افزودن به پوشه…", "📂 Add to folder…"),
            AppLang.t("📝 یادداشت", "📝 Note"),
            AppLang.t("🙈 پنهان‌کردن این کانال", "🙈 Hide this channel"),
            AppLang.t("↗ باز کردن با پخش‌کنندهٔ دیگر", "↗ Open with another player")
        )
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> { TvrStore.toggleFavorite(this, item.key); refreshList() }
                    1 -> showChannelCredDialog(item)
                    2 -> {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("link", item.best.url))
                        toast(AppLang.t("لینک کپی شد", "Link copied"))
                    }
                    3 -> showDetails(item)
                    4 -> TvrChannelPresets.showDialog(this, item) { refreshList() }
                    5 -> {
                        val ch = item.best
                        StreamDiagnose.show(this, item.name, ch.url, TvrRepo.headersFor(this, item, ch))
                    }
                    7 -> TvrMore.setFolder(this, item) { refreshList() }
                    8 -> TvrMore.note(this, item)
                    9 -> TvrMore.hide(this, item) { refreshList() }
                    10 -> TvrPlus.openExternal(this, item)
                    6 -> TvrUpdateUi.flagFromList(this, item) { all = TvrRepo.current; refreshUi() }
                }
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showDetails(item: StreamItem) {
        val sb = StringBuilder()
        sb.append(item.info.origin.icon).append(' ').append(item.info.origin.title(en())).append(" • ")
            .append(item.info.category.title(en())).append('\n').append('\n')
        item.variants.forEachIndexed { i, v ->
            sb.append(n(i + 1)).append(") ")
            if (v.height > 0) sb.append(n(v.height)).append("p ")
            if (v.geoBlocked) sb.append(AppLang.t("[محدود به منطقه] ", "[geo-blocked] "))
            if (v.not247) sb.append(AppLang.t("[نه شبانه‌روزی] ", "[not 24/7] "))
            sb.append('\n').append(v.url.substringBefore('?')).append('\n').append('\n')
        }
        AlertDialog.Builder(this).setTitle(item.name).setMessage(sb.toString().trim())
            .setPositiveButton(AppLang.t("بستن", "Close"), null).showStyled()
    }

    /** نام کاربری و رمز اختصاصی یک کانال (برای کانال‌هایی که اشتراک خصوصی دارند)؛ رمزنگاری‌شده ذخیره می‌شود. */
    fun showChannelCredDialog(item: StreamItem) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        val cur = TvrStore.channelCred(this, item.key)
        box.addView(TextView(this).apply {
            text = AppLang.t("اگر این کانال نام کاربری و رمز می‌خواهد (اشتراک خودتان)، این‌جا بنویسید. فقط روی همین گوشی و به‌صورت رمزنگاری‌شده نگه داشته می‌شود. خالی بگذارید تا پاک شود.", "If this channel needs a username and password (your own subscription), enter them here. They are kept encrypted on this phone only. Leave empty to clear.")
            textSize = 12f
            setTextColor(secondaryAttr())
        })
        val u = EditText(this).apply { hint = AppLang.t("نام کاربری", "Username"); setSingleLine(true); setText(cur?.first.orEmpty()); textDirection = View.TEXT_DIRECTION_LTR }
        val p = EditText(this).apply {
            hint = AppLang.t("رمز عبور", "Password"); setSingleLine(true); setText(cur?.second.orEmpty()); textDirection = View.TEXT_DIRECTION_LTR
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        box.addView(u)
        box.addView(p)
        AlertDialog.Builder(this).setTitle(item.name).setView(box)
            .setPositiveButton(AppLang.t("ذخیره", "Save")) { _, _ ->
                val ok = TvrStore.setChannelCred(this, item.key, u.text.toString(), p.text.toString())
                toast(if (ok) AppLang.t("ذخیره شد", "Saved") else AppLang.t("ذخیرهٔ امن روی این گوشی در دسترس نیست؛ رمز ذخیره نشد", "Secure storage isn't available on this phone; the password wasn't saved"))
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ منو

    private fun showMenu() {
        if (TvrMore.kids(this)) {
            TvrMore.exitKids(this) { refreshUi() }
            return
        }
        val labels = arrayOf(
            AppLang.t("📡 منبع‌های فهرست کانال‌ها", "📡 Channel list sources"),
            AppLang.t("🔑 اشتراک‌ها و رمزهای من", "🔑 My subscriptions and passwords"),
            AppLang.t("➕ افزودن فهرست شخصی (لینک M3U یا Xtream)", "➕ Add a personal list (M3U link or Xtream)"),
            AppLang.t("📂 وارد کردن فایل M3U از گوشی", "📂 Import an M3U file from the phone"),
            AppLang.t("🎞 کیفیت پیش‌فرض پخش", "🎞 Default playback quality"),
            AppLang.t("🌐 تنظیمات ترجمه و دوبله", "🌐 Translation and dubbing settings"),
            AppLang.t("🩺 بررسی سلامت لینک‌ها", "🩺 Check link health"),
            if (TvrHealth.hideDead(this)) AppLang.t("👁 نمایش دوبارهٔ کانال‌های مرده", "👁 Show dead channels again")
            else AppLang.t("🙈 پنهان‌کردن کانال‌های مرده", "🙈 Hide dead channels"),
            AppLang.t("🔒 قفل والدین (دسته‌های رمزدار)", "🔒 Parental lock (PIN-protected categories)"),
            AppLang.t("ℹ درباره‌ی این بخش", "ℹ About this section"),
            AppLang.t("📤 اشتراک فهرست علاقه‌مندی‌ها با QR", "📤 Share my favorites list with QR"),
            AppLang.t("📷 افزودن فهرست شخصی با اسکن QR", "📷 Add a personal list by scanning a QR"),
            AppLang.t("🔄 به‌روزرسانی لینک کانال‌ها (لینک‌های منقضی)", "🔄 Update channel links (expired ones)"),
            AppLang.t("⚙ امکانات هوشمند (بهترین لینک، حالت تلویزیون، …)", "⚙ Smart features (best link, TV mode, …)"),
            AppLang.t("🔔 یادآورهای برنامه‌ها", "🔔 Programme reminders"),
            AppLang.t("🔗 کانال‌های سالم من (M3U شخصی)", "🔗 My healthy channels (personal M3U)"),
            AppLang.t("🩺 آزمون سلامت علاقه‌مندی‌ها (همین حالا)", "🩺 Test my favorites now"),
            AppLang.t("🔞 کانال‌های ۱۸+ (فقط بزرگسالان)", "🔞 18+ channels (adults only)"),
            AppLang.t("⚙ به‌روزرسانی خودکار و لینک‌های مرده", "⚙ Auto-update and dead links"),
            AppLang.t("🗂 مخزن‌های من (گیت‌هاب / هاگینگ‌فیس)", "🗂 My repositories (GitHub / Hugging Face)"),
            AppLang.t("📊 گزارش آخرین به‌روزرسانی", "📊 Last update report"),
            AppLang.t("🧰 ابزارهای ۱۸+ (اختیاری)", "🧰 18+ tools (optional)"),
            AppLang.t("📶 وضعیت منبع‌ها (سالم / منقضی)", "📶 Source status (working / expired)"),
            AppLang.t("💾 پشتیبان علاقه‌مندی‌ها (کپی)", "💾 Back up favorites (copy)"),
            AppLang.t("♻ بازیابی علاقه‌مندی‌ها از کلیپ‌بورد", "♻ Restore favorites from clipboard"),
            AppLang.t("🎲 کانال شانسی از علاقه‌مندی‌ها", "🎲 Random favorite channel"),
            AppLang.t("📦 مخزن‌های آماده (دریافت لینک تازه)", "📦 Ready repositories (get new links)"),
            AppLang.t("▶ ادامهٔ آخرین کانال", "▶ Resume last channel"),
            AppLang.t("📊 آمار فهرست", "📊 List statistics"),
            AppLang.t("✨ ابزارهای تازه (پوشه، کودک، مصرف، …)", "✨ More tools (folders, kids, usage, …)"),
            AppLang.t("🔥 پربیننده‌های من", "🔥 My most watched")
        )
        TvrPlus.showMenu(this, labels) { which ->
                when (which) {
                    0 -> showSourcesDialog()
                    1 -> showAccountsDialog()
                    2 -> showAccountEditor(null)
                    3 -> pickM3u.launch(arrayOf("*/*"))
                    4 -> showQualityDialog()
                    5 -> startActivity(Intent(this, com.example.persianfontkeyboard.translate.TranslateDubSettingsActivity::class.java))
                    6 -> startHealthCheck()
                    7 -> {
                        TvrHealth.setHideDead(this, !TvrHealth.hideDead(this))
                        load(false)
                    }
                    8 -> TvrParental.showSettings(this) { refreshList() }
                    9 -> showNotice(null)
                    10 -> shareFavoritesQr()
                    11 -> startQrScan()
                    12 -> load(true)
                    13 -> StreamSmartSettings.showDialog(this) { refreshList() }
                    14 -> TvrReminders.showListDialog(this) { key -> TvrRepo.find(key)?.let { open(it) } }
                    15 -> TvrHealthyList.showDialog(this, all, { pickHealthyLocation.launch("my_healthy_channels.m3u") }) { refreshList() }
                    17 -> TvrParental.showAdultSettings(this) { load(false) }
                    18 -> TvrUpdateUi.showSettings(this, { load(true) }) { refreshList() }
                    19 -> TvrUpdateUi.showRepos(this) { load(true, true) }
                    20 -> TvrUpdateUi.showLast(this)
                    21 -> TvrAdultTools.showDialog(this, { load(false) }, { refreshUi() })
                    22 -> TvrExtraTools.checkSources(this)
                    23 -> TvrExtraTools.backupFavorites(this)
                    24 -> TvrExtraTools.restoreFavorites(this) { refreshUi() }
                    25 -> {
                        val pick = TvrExtraTools.randomFavorite(this, all)
                        if (pick != null) open(pick)
                        else toast(AppLang.t("کانال علاقه‌مندیِ قابل پخشی نیست", "No playable favorite channel"))
                    }
                    26 -> TvrReadyRepos.show(this) { load(true, true) }
                    27 -> {
                        val last = TvrExtraTools.lastWatched(this, all)
                        if (last != null) open(last)
                        else toast(AppLang.t("هنوز کانالی ندیده‌اید", "You haven't watched a channel yet"))
                    }
                    28 -> TvrExtraTools.showStats(this, all)
                    29 -> TvrMore.menu(this, all) { refreshUi() }
                    30 -> TvrPlus.mostWatched(this, all) { open(it) }
                    16 -> {
                        val favs = TvrStore.favorites(this)
                        val favItems = all.filter { it.key in favs }
                        if (favItems.isEmpty()) toast(AppLang.t("هنوز کانالی را علاقه‌مندی نکرده‌ای؛ روی ☆ بزنید", "No favorites yet; tap ☆"))
                        else {
                            toast(AppLang.t("در حال آزمون ${n(favItems.size)} کانال…", "Testing ${favItems.size} channels…"))
                            val app = applicationContext
                            Thread {
                                val r = try { TvrHealth.checkQuiet(app, favItems) { isFinishing || isDestroyed } } catch (_: Throwable) { null }
                                if (StreamSmartSettings.healthyAuto(app)) TvrHealthyList.rebuild(app, all)
                                runOnUiThread {
                                    if (isFinishing || isDestroyed) return@runOnUiThread
                                    if (r != null) toast(AppLang.t("تمام شد: ${n(r.ok)} لینک سالم، ${n(r.dead)} مرده", "Done: ${n(r.ok)} working links, ${n(r.dead)} dead"))
                                    adapter.notifyDataSetChanged()
                                }
                            }.start()
                        }
                    }
                }
            }
    }

    private fun showNotice(then: (() -> Unit)?) {
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پخش زنده شبکه‌های تلویزیونی و رادیویی", "Live TV and radio channels"))
            .setMessage(AppLang.t(
                "• این بخش فقط یک پخش‌کننده است؛ خود برنامه سیگنال پخش هوایی دریافت نمی‌کند و چیزی بازپخش نمی‌کند.\n" +
                    "• کانال‌های آماده از پروژهٔ متن‌باز iptv-org (لینک‌های عمومیِ منتشرشده توسط خود شبکه‌ها) می‌آیند؛ بعضی ممکن است قطع یا محدود به یک منطقه باشند.\n" +
                    "• با «به‌روزرسانی لینک کانال‌ها» برنامه می‌تواند تازه‌ترین لینک‌ها را از مخزن‌های عمومی و به‌روز گیت‌هاب و هاگینگ‌فیس هم جمع کند (در «امکانات هوشمند» قابل خاموش‌کردن است)؛ این لینک‌ها نامطمئن‌اند و فقط سالم‌هایشان جلو می‌آید.\n" +
                    "• اگر اشتراک قانونی خودتان را دارید (لینک M3U یا Xtream Codes)، از «اشتراک‌ها و رمزهای من» اضافه‌ش کنید؛ رمزها رمزنگاری‌شده روی همین گوشی نگه داشته می‌شوند.\n" +
                    "• مسئولیت محتوای فهرست‌های شخصی با خود کاربر است. کانال‌های ۱۸+ پیش‌فرض پنهان‌اند و فقط بزرگسال با رمز برنامه می‌تواند روشنشان کند.\n" +
                    "• در صفحهٔ پخش، زیرنویس زنده، ترجمه و دوبلهٔ زنده (با موتور ترجمهٔ برنامه) هم هست.",
                "• This section is only a player: the app receives no broadcast signal and rebroadcasts nothing.\n" +
                    "• Ready-made channels come from the open-source iptv-org project (public links published by the channels themselves); some may be down or region-limited.\n" +
                    "• When you tap “Update channel links”, the app can also collect the newest links from public, recently updated GitHub and Hugging Face repositories (can be turned off in Smart features); those links are untrusted and only the working ones are moved to the front.\n" +
                    "• If you have your own legal subscription (M3U link or Xtream Codes), add it under “My subscriptions and passwords”; passwords are kept encrypted on this phone.\n" +
                    "• The user is responsible for the content of personal lists. 18+ channels are hidden by default; only an adult can turn them on, with the app PIN.\n" +
                    "• The player also offers live subtitles, translation and dubbing (with the app's translation engine)."
            ))
            .setCancelable(then == null)
            .setPositiveButton(AppLang.t("متوجه شدم", "Got it")) { _, _ ->
                TvrStore.setNoticeAccepted(this)
                then?.invoke()
            }
            .showStyled()
    }

    private fun showSourcesDialog() {
        val presets = TvrPresets.all.filter { !TvrPresets.isAdult(it.id) }
        val accounts = TvrStore.accounts(this)
        val ids = presets.map { it.id } + accounts.map { it.id }
        val labels = presets.map { it.title(en()) } + accounts.map { "🔑 " + it.title }
        val enabled = TvrStore.enabledIds(this)
        val checked = BooleanArray(ids.size) { ids[it] in enabled }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("منبع‌های فهرست کانال‌ها", "Channel list sources"))
            .setMultiChoiceItems(labels.toTypedArray(), checked) { _, i, on -> checked[i] = on }
            .setPositiveButton(AppLang.t("اعمال و به‌روزرسانی", "Apply and refresh")) { _, _ ->
                TvrStore.setEnabledIds(this, ids.filterIndexed { i, _ -> checked[i] }.toSet())
                load(false)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun showQualityDialog() {
        val values = intArrayOf(0, 1080, 720, 480, 360, -1)
        val labels = arrayOf(
            AppLang.t("خودکار (بهترین کیفیتِ ممکن)", "Auto (best possible)"), "۱۰۸۰p".let { if (en()) "1080p max" else "حداکثر ۱۰۸۰p" },
            if (en()) "720p max" else "حداکثر ۷۲۰p", if (en()) "480p max" else "حداکثر ۴۸۰p", if (en()) "360p max" else "حداکثر ۳۶۰p",
            AppLang.t("💾 صرفه‌جویی در داده (کم‌حجم‌ترین)", "💾 Data saver (smallest)")
        )
        val cur = values.indexOf(TvrStore.maxHeight(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("کیفیت پیش‌فرض پخش", "Default playback quality"))
            .setSingleChoiceItems(labels, cur) { d, which ->
                TvrStore.setMaxHeight(this, values[which])
                d.dismiss()
                toast(AppLang.t("اعمال شد؛ از پخش بعدی انجام می‌شود", "Applied; used from the next playback"))
            }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    // ------------------------------------------------------------------ اشتراک‌ها

    private fun showAccountsDialog() {
        val accounts = TvrStore.accounts(this)
        if (accounts.isEmpty()) {
            showAccountEditor(null)
            return
        }
        val labels = accounts.map {
            val k = when (it.kind) { "xtream" -> "Xtream"; "file" -> AppLang.t("فایل", "File"); else -> "M3U" }
            "🔑 ${it.title}  ($k)"
        }
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("اشتراک‌ها و رمزهای من", "My subscriptions and passwords"))
            .setItems(labels.toTypedArray()) { _, which -> showAccountEditor(accounts[which]) }
            .setNeutralButton(AppLang.t("➕ افزودن", "➕ Add")) { _, _ -> showAccountEditor(null) }
            .setNegativeButton(AppLang.t("بستن", "Close"), null)
            .showStyled()
    }

    private fun showAccountEditor(existing: TvrAccount?) {
        if (existing?.kind == "file") {
            AlertDialog.Builder(this).setTitle(existing.title)
                .setMessage(AppLang.t("این فهرست از فایل گوشی آمده است. حذف شود؟", "This list came from a file on the phone. Delete it?"))
                .setPositiveButton(AppLang.t("حذف", "Delete")) { _, _ ->
                    try { java.io.File(existing.url).delete() } catch (_: Exception) {}
                    TvrStore.deleteAccount(this, existing.id)
                    load(false)
                }
                .setNegativeButton(AppLang.t("انصراف", "Cancel"), null).showStyled()
            return
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        fun label(t: String) = box.addView(TextView(this).apply { text = t; textSize = 12f; setTextColor(secondaryAttr()); setPadding(0, dp(8), 0, 0) })
        fun field(hint: String, value: String, password: Boolean = false): EditText {
            val e = EditText(this).apply {
                this.hint = hint
                setSingleLine(true)
                setText(value)
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                textSize = 13f
                inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_CLASS_TEXT
            }
            box.addView(e)
            return e
        }
        label(AppLang.t("نوع اشتراک", "Subscription type"))
        val kinds = listOf("m3u", "xtream")
        val kindSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@TvRadioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(AppLang.t("لینک پلی‌لیست M3U", "M3U playlist link"), "Xtream Codes"))
            setSelection(if (existing?.kind == "xtream") 1 else 0)
        }
        box.addView(kindSpinner)
        val title = field(AppLang.t("عنوان (مثلاً «اشتراک من»)", "Title (e.g. “My subscription”)"), existing?.title.orEmpty())
        val url = field(AppLang.t("آدرس لینک M3U یا آدرس سرور (http://host:port)", "M3U link or server address (http://host:port)"), existing?.url.orEmpty())
        val user = field(AppLang.t("نام کاربری (اختیاری برای M3U)", "Username (optional for M3U)"), existing?.user.orEmpty())
        val pass = field(AppLang.t("رمز عبور (اختیاری برای M3U)", "Password (optional for M3U)"), existing?.pass.orEmpty(), password = true)
        val ua = field(AppLang.t("User-Agent (اختیاری، برای سرویس‌هایی که می‌خواهند)", "User-Agent (optional, for services that require it)"), existing?.userAgent.orEmpty())
        label(AppLang.t("قالب پخش (فقط Xtream)", "Stream format (Xtream only)"))
        val outSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@TvRadioActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(AppLang.t("m3u8 (HLS، پیشنهادی)", "m3u8 (HLS, recommended)"), "ts"))
            setSelection(if (existing?.output == "ts") 1 else 0)
        }
        box.addView(outSpinner)

        fun collect(): TvrAccount = TvrAccount(
            id = existing?.id ?: TvrAccount.newId(),
            title = title.text.toString().trim().ifBlank { AppLang.t("اشتراک من", "My subscription") },
            kind = kinds[kindSpinner.selectedItemPosition],
            url = url.text.toString().trim(),
            user = user.text.toString().trim(),
            pass = pass.text.toString(),
            userAgent = ua.text.toString().trim(),
            output = if (outSpinner.selectedItemPosition == 1) "ts" else "m3u8"
        )
        box.addView(Button(this).apply {
            text = AppLang.t("🔌 آزمایش اتصال", "🔌 Test connection")
            setOnClickListener {
                val acc = collect()
                if (acc.url.isBlank()) { toast(AppLang.t("آدرس را بنویسید", "Enter the address")); return@setOnClickListener }
                toast(AppLang.t("در حال آزمایش…", "Testing…"))
                val app = applicationContext
                Thread {
                    val msg = TvrRepo.testAccount(app, acc)
                    runOnUiThread {
                        if (!isFinishing && !isDestroyed) AlertDialog.Builder(this@TvRadioActivity).setMessage(msg)
                            .setPositiveButton(AppLang.t("باشه", "OK"), null).showStyled()
                    }
                }.start()
            }
        })

        val builder = AlertDialog.Builder(this)
            .setTitle(if (existing == null) AppLang.t("افزودن اشتراک", "Add subscription") else existing.title)
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(AppLang.t("ذخیره", "Save"), null)
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
        if (existing != null) builder.setNeutralButton(AppLang.t("حذف", "Delete")) { _, _ ->
            TvrStore.deleteAccount(this, existing.id)
            load(false)
        }
        val dlg = builder.showStyled()
        // با ورودی نامعتبر پنجره باز می‌ماند تا متنی که نوشته‌اید از بین نرود
        dlg.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            val acc = collect()
            when {
                acc.url.isBlank() -> toast(AppLang.t("آدرس را بنویسید", "Enter the address"))
                acc.kind == "xtream" && (acc.user.isBlank() || acc.pass.isBlank()) -> toast(AppLang.t("برای Xtream نام کاربری و رمز لازم است", "Xtream needs a username and password"))
                else -> {
                    val ok = TvrStore.saveAccount(this, acc)
                    if (!ok && acc.pass.isNotEmpty()) toast(AppLang.t("ذخیرهٔ امن روی این گوشی در دسترس نیست؛ رمز ذخیره نشد", "Secure storage isn't available on this phone; the password wasn't saved"))
                    dlg.dismiss()
                    load(true)
                }
            }
        }
    }

    // ------------------------------------------------------------------ وارد کردن فایل

    private fun displayNameOf(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst() && !it.isNull(0)) return it.getString(0)
            }
        } catch (_: Exception) {
        }
        return uri.lastPathSegment ?: "playlist.m3u"
    }

    private fun importLocal(uri: Uri) {
        val app = applicationContext
        val name = displayNameOf(uri)
        Thread {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                if (bytes.isEmpty() || bytes.size > 40 * 1024 * 1024) throw java.io.IOException("size")
                val text = String(bytes, Charsets.UTF_8)
                val parsed = StreamM3u.parse(text)
                if (parsed.channels.isEmpty()) {
                    runOnUiThread { toast(AppLang.t("در این فایل کانال قابل‌پخشی پیدا نشد (فایل M3U معتبر لازم است)", "No playable channel was found (a valid M3U file is needed)")) }
                    return@Thread
                }
                val id = TvrAccount.newId()
                val path = TvrRepo.saveLocalPlaylist(app, id, text)
                TvrStore.saveAccount(app, TvrAccount(id, name, "file", path))
                runOnUiThread {
                    toast(AppLang.t("${n(parsed.channels.size)} کانال اضافه شد", "${n(parsed.channels.size)} channels added"))
                    load(false)
                }
            } catch (_: Exception) {
                runOnUiThread { toast(AppLang.t("خواندن فایل ناموفق بود", "Reading the file failed")) }
            }
        }.start()
    }
}
