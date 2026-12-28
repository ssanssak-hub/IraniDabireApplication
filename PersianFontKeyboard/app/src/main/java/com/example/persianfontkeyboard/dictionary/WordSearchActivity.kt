package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch
import com.example.persianfontkeyboard.showStyled
import com.example.persianfontkeyboard.AppLang

/** جستجوی واژگان: ساده + فیلتر زبان و نوع واژه + جستجوی آنلاین. */
class WordSearchActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_DICT_ID = "dict_id"
        const val EXTRA_LANGUAGE = "language"
        const val EXTRA_QUERY = "query"
        const val EXTRA_FAV_ONLY = "fav_only"
        const val EXTRA_VOICE_ONLY = "voice_only"
        /** حالت «ارسال نظر»: با لمس هر واژه، گفتگوی نظرهای آن باز می‌شود. */
        const val EXTRA_COMMENT_MODE = "comment_mode"
        private const val PREFS = "dictionary_prefs"
    }

    private val vm: SearchViewModel by viewModels()
    private lateinit var adapter: WordAdapter
    private lateinit var searchBox: EditText
    private lateinit var langSpinner: Spinner
    private lateinit var posSpinner: Spinner
    private lateinit var countLabel: TextView
    private lateinit var emptyLabel: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var dictTitle: String? = null
    private lateinit var chipRow: LinearLayout
    private lateinit var scriptSpinner: Spinner
    private lateinit var sortSpinner: Spinner
    private lateinit var viewSpinner: Spinner
    private lateinit var tableHeader: LinearLayout
    private var scriptNames: List<String> = listOf("")
    private val repo by lazy { DictionaryRepository.get(this) }
    private val audioHelper by lazy { AudioHelper(this) }
    private val stt = SttDialog(this)
    private lateinit var playAllBtn: Button
    private var pendingStart: (() -> Unit)? = null

    /** اجازهٔ اعلان (اندروید ۱۳+) برای کنترل پخش پشت‌سرهم؛ با رد اجازه هم پخش شروع می‌شود. */
    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            pendingStart?.invoke()
            pendingStart = null
        }

    override fun screenTitle(): String =
        if (intent.getBooleanExtra(EXTRA_COMMENT_MODE, false)) AppLang.t("ارسال نظر برای واژگان", "Send a comment on words") else AppLang.t("جستجوی واژگان", "Word search")

    private val commentMode: Boolean get() = intent.getBooleanExtra(EXTRA_COMMENT_MODE, false)

    private fun openComments(w: WordEntity) {
        startActivity(WordCommentsActivity.intentForWord(this, w.id))
    }

    private var progressLabel: android.widget.TextView? = null
    private var progressBar: android.widget.ProgressBar? = null

    /** چند درصد واژه‌های این فرهنگ (یا همهٔ فرهنگ‌ها) دست‌خط دارند. */
    private fun loadProgress() {
        lifecycleScope.launch {
            runSafely {
                val ids = if (vm.dictId.isNotBlank()) listOf(vm.dictId)
                else repo.allDictionaries().map { it.dictionary.id }
                val handwriting = com.example.persianfontkeyboard.handwriting.HandwritingRepository.get(this@WordSearchActivity)
                var total = 0
                var done = 0
                for (id in ids) {
                    val words = repo.wordsOf(id)
                    total += words.size
                    done += handwriting.shapesForWords(words).size
                }
                if (total > 0) progressBar?.progress = done * 100 / total
                if (total > 0) progressLabel?.text = AppLang.t(
                    "✍ پیشرفت دست‌خط: ${done * 100 / total}٪ ($done از $total)",
                    "✍ Handwriting progress: ${done * 100 / total}% ($done of $total)"
                )
            }
        }
    }

    /** دست‌خط واژه‌های نمایش‌داده‌شده را یکجا می‌گیرد تا کنار آیکون بلندگو نشان داده شود. */
    private fun loadHandwritings(list: List<WordEntity>) {
        lifecycleScope.launch {
            val m = runSafely {
                com.example.persianfontkeyboard.handwriting.HandwritingRepository.get(this@WordSearchActivity)
                    .shapesForWords(list)
            }.getOrNull() ?: return@launch
            adapter.setShapes(m)
            // فهرستِ فیلترشده ممکن است آن‌قدر کوتاه باشد که اسکرول، صفحهٔ بعد را نیاورد
            if (adapter.onlyMissing && adapter.itemCount < 10) vm.loadMore()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        addBarAction(AppLang.t("موتور گفتار", "Speech engine")) { startActivity(Intent(this, SpeechEngineActivity::class.java)) }
        addBarAction(AppLang.t("صدا به متن", "Speech to text")) { startActivity(Intent(this, SttEngineActivity::class.java)) }
        addBarAction(AppLang.t("ترجمه AR", "AR translation")) { startActivity(Intent(this, ArTranslateActivity::class.java)) }
        addBarAction(AppLang.t("عکس کتیبه", "Inscription photo")) {
            startActivity(
                Intent(this, InscriptionSearchActivity::class.java)
                    .putExtra(InscriptionSearchActivity.EXTRA_MODE, ScanFeature.INSCRIPTION_PHOTO.key)
            )
        }

        if (savedInstanceState == null) {
            vm.dictId = intent.getStringExtra(EXTRA_DICT_ID).orEmpty()
            vm.language = intent.getStringExtra(EXTRA_LANGUAGE).orEmpty()
            vm.query = intent.getStringExtra(EXTRA_QUERY).orEmpty()
            vm.favOnly = intent.getBooleanExtra(EXTRA_FAV_ONLY, false)
            vm.voiceOnly = intent.getBooleanExtra(EXTRA_VOICE_ONLY, false)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(6))
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        // پیشرفت دست‌خط در بالای فرهنگ
        progressLabel = label("", 12f, bold = true)
        content.addView(progressLabel, lp(0))
        progressBar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        content.addView(progressBar, lp(0))

        // --- نوار جستجو
        searchBox = input(AppLang.t("جستجو: خط باستانی، فارسی، انگلیسی یا آوانگاری", "Search: script, Persian, English or sound")).apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText(vm.query)
        }
        // دکمهٔ میکروفون: واژه را بگویید تا متنش در کادر جستجو نوشته شود (موتور تبدیل صدا به متن)
        val micBtn = button("🎤", filled = false) {
            // واژهٔ شناخته‌شده با خط و زبان خودش در کادر جستجو نوشته می‌شود (کادر با فونت اپلیکیشن است)
            stt.show(languageId = vm.language.ifBlank { null }, scriptKey = SttScripts.AUTO, dictId = vm.dictId.ifBlank { null }, ownScript = true) { pick ->
                searchBox.setText(if (pick.ownScript) pick.text else pick.searchText)
                searchBox.setSelection(searchBox.text.length)
            }
        }
        val searchRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        // دکمهٔ ✍: با دست‌خط بنویسید؛ متن تشخیص‌داده‌شده یا واژهٔ پیشنهادی (تطبیق دست‌خط با فرهنگ‌های آفلاین و آنلاین) در کادر جستجو درج می‌شود
        val handBtn = button("✍", filled = false) {
            com.example.persianfontkeyboard.handwriting.HandwritingPad.show(
                this,
                com.example.persianfontkeyboard.handwriting.HandwritingPad.Target(
                    source = com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_SEARCH,
                    insert = { piece ->
                        val e = searchBox.text
                        val lo = minOf(searchBox.selectionStart, searchBox.selectionEnd).coerceAtLeast(0).coerceAtMost(e.length)
                        val hi = maxOf(searchBox.selectionStart, searchBox.selectionEnd).coerceAtLeast(lo).coerceAtMost(e.length)
                        e.replace(lo, hi, piece)
                        searchBox.setSelection((lo + piece.length).coerceAtMost(searchBox.length()))
                    },
                    currentText = { searchBox.text.toString().trim() },
                    fields = { listOf(searchBox) }
                )
            )
        }
        com.example.persianfontkeyboard.handwriting.ScreenInkFab.attach(this, handBtn, com.example.persianfontkeyboard.handwriting.HandwritingQuick.SRC_SEARCH)
        handBtn.contentDescription = AppLang.t("نوشتن با دست‌خط", "Write by handwriting")
        searchRow.addView(searchBox, LinearLayout.LayoutParams(0, -2, 1f))
        searchRow.addView(handBtn, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        searchRow.addView(micBtn, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
        content.addView(searchRow, lp())
        val chipScroll = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipScroll.addView(chipRow)
        content.addView(chipScroll, lp(6))

        // --- فیلترها
        val langNames = listOf(AppLang.t("همهٔ زبان‌ها", "All languages")) + languageNames()
        val posNames = listOf(AppLang.t("همهٔ انواع", "All types")) + PartsOfSpeech.labels
        langSpinner = spinner(langNames)
        posSpinner = spinner(posNames)
        val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        filters.addView(langSpinner, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        filters.addView(posSpinner, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(filters, lp(8))
        langSpinner.setSelection(LanguageCatalog.all.indexOfFirst { it.id == vm.language } + 1)
        posSpinner.setSelection(PartsOfSpeech.all.indexOf(vm.pos) + 1)

        // --- فیلتر دبیره، مرتب‌سازی و حالت نمایش
        scriptSpinner = spinner(listOf(AppLang.t("همهٔ دبیره‌ها", "All scripts")))
        sortSpinner = spinner(listOf(AppLang.t("ترتیب: آوانگاری", "Sort: sound"), AppLang.t("ترتیب: الفبایی (فارسی)", "Sort: A–Z (Persian)"), AppLang.t("ترتیب: تازه‌ترین", "Sort: newest"), AppLang.t("ترتیب: قدیمی‌ترین", "Sort: oldest"), AppLang.t("ترتیب: مرتبط‌ترین (یادگیرنده)", "Sort: relevance")))
        viewSpinner = spinner(listOf(AppLang.t("نمایش: کارتی", "View: cards"), AppLang.t("نمایش: لیستی", "View: list"), AppLang.t("نمایش: جدولی", "View: table")))
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(scriptSpinner, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row2.addView(sortSpinner, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        row2.addView(viewSpinner, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(row2, lp(6))
        if (savedInstanceState == null) vm.sort = prefs.getInt("sort_mode", 0)
        sortSpinner.setSelection(vm.sort)
        viewSpinner.setSelection(prefs.getInt("view_mode", 0))
        sortSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                if (position != vm.sort) {
                    vm.sort = position
                    prefs.edit().putInt("sort_mode", position).apply()
                    vm.reload()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        viewSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                if (position != adapter.mode) {
                    adapter.mode = position
                    prefs.edit().putInt("view_mode", position).apply()
                    tableHeader.visibility = if (position == WordAdapter.MODE_TABLE) View.VISIBLE else View.GONE
                    adapter.submit(vm.items.value ?: emptyList())
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        lifecycleScope.launch {
            val titles = com.example.persianfontkeyboard.AncientScript.values().map { it.title }
            scriptNames = listOf("") + (titles + repo.scripts()).distinct()
            // مقدارهای فیلتر همان کلیدهای ذخیره‌شده‌اند؛ فقط متن نمایشی به زبان برنامه برمی‌گردد
            scriptSpinner.adapter = ThemedSpinnerAdapter(
                this@WordSearchActivity,
                listOf(AppLang.t("همهٔ دبیره‌ها", "All scripts")) + scriptNames.drop(1).map { com.example.persianfontkeyboard.ScriptNames.label(it) },
                textColor(), color(com.example.persianfontkeyboard.R.attr.appSurface)
            )
            scriptSpinner.setSelection(scriptNames.indexOf(vm.script).coerceAtLeast(0))
            scriptSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                    val s = scriptNames.getOrElse(position) { "" }
                    if (s != vm.script) {
                        vm.script = s
                        vm.reload()
                    }
                }
                override fun onNothingSelected(p: AdapterView<*>?) = Unit
            }
        }

        // --- گزینه‌های نمایش
        val showEn = prefs.getBoolean("show_english", true)
        val showPh = prefs.getBoolean("show_phonetic", true)
        val toggles = flowRow()
        fun check(title: String, on: Boolean, key: String, onChange: (Boolean) -> Unit) =
            CheckBox(this).apply {
                text = title
                isChecked = on
                textSize = 12f
                setTextColor(textColor())
                setOnCheckedChangeListener { _, v ->
                    prefs.edit().putBoolean(key, v).apply()
                    onChange(v)
                }
            }
        adapter = WordAdapter(glyphTypeface) { w ->
            RecentSearches.add(this, vm.query)
            val shown = vm.items.value ?: emptyList()
            val idx = shown.indexOfFirst { it.id == w.id }
            lifecycleScope.launch {
                SearchRanker.get(this@WordSearchActivity).learn(vm.query, shown, idx, repo.favoriteIds())
            }
            if (commentMode) {
                openComments(w)
            } else {
                startActivity(Intent(this, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
            }
        }
        adapter.onComment = { w -> openComments(w) }
        adapter.showEnglish = showEn
        adapter.showPhonetic = showPh
        adapter.mode = prefs.getInt("view_mode", 0)
        adapter.audio = audioHelper
        adapter.onAudioError = { toast(it) }
        adapter.showIranian = prefs.getBoolean("show_iranian", true)
        adapter.showSpeaker = prefs.getBoolean("show_speaker", true)
        adapter.showHandwriting = prefs.getBoolean("show_handwriting", true)
        toggles.addView(check(AppLang.t("انگلیسی", "English"), showEn, "show_english") { adapter.showEnglish = it; adapter.submit(vm.items.value ?: emptyList()) })
        toggles.addView(check(AppLang.t("آوانگاری", "Transcription"), showPh, "show_phonetic") { adapter.showPhonetic = it; adapter.submit(vm.items.value ?: emptyList()) })
        toggles.addView(
            CheckBox(this).apply {
                text = AppLang.t("★ علاقه‌مندی‌ها", "★ Favorites")
                isChecked = vm.favOnly
                textSize = 12f
                setTextColor(textColor())
                setOnCheckedChangeListener { _, v ->
                    vm.favOnly = v
                    vm.reload()
                }
            }
        )
        toggles.addView(
            button(AppLang.t("جستجوی آنلاین", "Online search"), filled = false) { vm.searchOnline() },
            android.view.ViewGroup.MarginLayoutParams(-2, -2)
        )
        content.addView(toggles, lp(2))
        val toggles2 = flowRow()
        toggles2.addView(check(AppLang.t("دبیرهٔ ایرانی", "Iranian script"), adapter.showIranian, "show_iranian") {
            adapter.showIranian = it
            adapter.submit(vm.items.value ?: emptyList())
        })
        toggles2.addView(check(AppLang.t("🔊 نماد صدا", "🔊 Audio icon"), adapter.showSpeaker, "show_speaker") {
            adapter.showSpeaker = it
            adapter.submit(vm.items.value ?: emptyList())
        })
        toggles2.addView(check(AppLang.t("✍ دست‌خط", "✍ Handwriting"), adapter.showHandwriting, "show_handwriting") {
            adapter.showHandwriting = it
            adapter.submit(vm.items.value ?: emptyList())
        })
        toggles2.addView(CheckBox(this).apply {
            text = AppLang.t("➕ بدون دست‌خط", "➕ No handwriting")
            textSize = 12f
            setTextColor(textColor())
            setOnCheckedChangeListener { _, v ->
                adapter.onlyMissing = v
                loadHandwritings(vm.items.value ?: emptyList())
            }
        })
        content.addView(toggles2, lp(0))

        // --- فقط واژه‌های دارای صدا + پخش پشت‌سرهم همهٔ نتایج
        val voiceRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL }
        voiceRow.addView(
            CheckBox(this).apply {
                text = AppLang.t("🔊 فقط واژه‌های دارای صدا", "🔊 Only words with audio")
                isChecked = vm.voiceOnly
                textSize = 12f
                setTextColor(textColor())
                setOnCheckedChangeListener { _, v ->
                    vm.voiceOnly = v
                    vm.reload(autoOnline = false)
                }
            },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        playAllBtn = button(AppLang.t("▶ پخش همهٔ نتایج", "▶ Play all results"), filled = false) { onPlayAllClicked() }
        voiceRow.addView(playAllBtn, LinearLayout.LayoutParams(-2, -2))
        content.addView(voiceRow, lp(0))

        countLabel = label("", 11f, secondary = true)
        content.addView(countLabel, lp(2))

        val rv = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@WordSearchActivity)
            adapter = this@WordSearchActivity.adapter
            clipToPadding = false
            setPadding(0, dp(4), 0, dp(70))
        }
        emptyLabel = label("", 13f, center = true, secondary = true)
        content.addView(emptyLabel, lp(24))
        tableHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(color(com.example.persianfontkeyboard.R.attr.appSurface))
            setPadding(0, dp(6), 0, dp(6))
            visibility = if (prefs.getInt("view_mode", 0) == WordAdapter.MODE_TABLE) View.VISIBLE else View.GONE
        }
        // ستون بلندگو (هم‌عرض ستون نماد در حالت جدولی)
        tableHeader.addView(View(this), LinearLayout.LayoutParams(dp(36), 1))
        listOf(AppLang.t("واژه", "Word") to 1.2f, AppLang.t("آوانگاری", "Transcription") to 1f, AppLang.t("ترجمهٔ فارسی", "Persian translation") to 1.6f, AppLang.t("انگلیسی", "English") to 1.2f).forEach { (t, w) ->
            tableHeader.addView(label(t, 11.5f, bold = true, center = true), LinearLayout.LayoutParams(0, -2, w))
        }
        // ستون آیکون نظر
        tableHeader.addView(View(this), LinearLayout.LayoutParams(dp(36), 1))
        content.addView(tableHeader, lp(4))
        content.addView(rv, LinearLayout.LayoutParams(-1, 0, 1f))

        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as LinearLayoutManager
                if (dy > 0 && lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) vm.loadMore()
            }
        })

        root.addView(
            button(AppLang.t("＋ افزودن واژه", "＋ Add word")) {
                startActivity(
                    Intent(this, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_DICT_ID, vm.dictId)
                )
            },
            lp(0).apply { setMargins(dp(12), dp(4), dp(12), dp(8)) }
        )

        val appKeyboard = AppKeyboardAttach(this, root, listOf(searchBox))
        // دو گزینهٔ «کیبورد اپلیکیشن» و «کیبورد گوشی»؛ اطلاعات خط بالای کیبورد اپلیکیشن نشان داده می‌شود
        content.addView(appKeyboard.selector(), 1, lp(4))

        // متن کادر جستجو: پیش‌فرض با فونت پیش‌فرض اپلیکیشن؛ با چک‌باکس می‌شود فونت گوشی را خواست
        val normalSearchSize = searchBox.textSize / resources.displayMetrics.scaledDensity
        fun applySearchFont() = DictFontPrefs.apply(searchBox, phoneSp = normalSearchSize, appSp = 20f)
        content.addView(DictFontPrefs.checkBox(this) { applySearchFont() }, 2, lp(0))
        applySearchFont()

        // --- مخفی / آشکار کردن گزینه‌ها (اخیر، فیلترها، جستجوی آنلاین، نمایش، پخش همهٔ نتایج و …) تا نتایج بیشتری دیده شوند
        val collapsible = listOf<View>(chipScroll, filters, row2, toggles, toggles2, voiceRow)
        var optionsHidden = prefs.getBoolean("options_hidden", false)
        lateinit var optionsToggle: Button
        fun applyOptionsVisibility() {
            for (v in collapsible) v.visibility = if (optionsHidden) View.GONE else View.VISIBLE
            optionsToggle.text = if (optionsHidden) AppLang.t("▾ آشکار کردن گزینه‌ها", "▾ Show options")
            else AppLang.t("▴ مخفی کردن گزینه‌ها", "▴ Hide options")
        }
        optionsToggle = button("", filled = false) {
            optionsHidden = !optionsHidden
            prefs.edit().putBoolean("options_hidden", optionsHidden).apply()
            applyOptionsVisibility()
        }
        content.addView(optionsToggle, content.indexOfChild(chipScroll), lp(2))
        applyOptionsVisibility()

        // --- رویدادها
        searchBox.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) = Unit
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                pending?.let { handler.removeCallbacks(it) }
                val r = Runnable {
                    vm.query = s?.toString().orEmpty()
                    refreshChips(vm.query)
                    vm.reload()
                }
                pending = r
                handler.postDelayed(r, 300)
            }
        })
        searchBox.setOnEditorActionListener { _, id, _ ->
            if (id == EditorInfo.IME_ACTION_SEARCH) {
                vm.query = searchBox.text.toString()
                RecentSearches.add(this, vm.query)
                vm.reload()
                true
            } else false
        }
        val filterListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, position: Int, id: Long) {
                val lang = if (langSpinner.selectedItemPosition == 0) "" else LanguageCatalog.all[langSpinner.selectedItemPosition - 1].id
                val pos = if (posSpinner.selectedItemPosition == 0) "" else PartsOfSpeech.all[posSpinner.selectedItemPosition - 1]
                if (lang != vm.language || pos != vm.pos) {
                    vm.language = lang
                    vm.pos = pos
                    vm.reload()
                }
            }
            override fun onNothingSelected(p: AdapterView<*>?) = Unit
        }
        langSpinner.onItemSelectedListener = filterListener
        posSpinner.onItemSelectedListener = filterListener

        vm.items.observe(this) { list ->
            adapter.submit(list)
            loadHandwritings(list)
            updateLabels()
            if (list.isEmpty() && vm.loading.value != true && vm.query.trim().length >= 3) {
                lifecycleScope.launch {
                    val f = repo.fuzzy(vm.query)
                    if (f.isNotEmpty()) renderChips(f, AppLang.t("منظورتان این بود؟", "Did you mean?"))
                }
            }
        }
        refreshChips(vm.query)
        lifecycleScope.launch {
            adapter.dictFonts = repo.dictionaryFonts()
            adapter.submit(vm.items.value ?: emptyList())
        }
        vm.loading.observe(this) { updateLabels() }
        vm.message.observe(this) { m ->
            if (!m.isNullOrBlank()) {
                toast(m)
                vm.consumeMessage()
            }
        }

        if (vm.dictId.isNotEmpty()) {
            lifecycleScope.launch {
                dictTitle = DictionaryRepository.get(this@WordSearchActivity).dictionary(vm.dictId)?.name
                updateLabels()
            }
        }
        if (savedInstanceState == null) vm.reload()
    }

    private fun refreshChips(q: String) {
        lifecycleScope.launch {
            if (q.isBlank()) renderChips(RecentSearches.list(this@WordSearchActivity), AppLang.t("اخیر:", "Recent:"))
            else renderChips(repo.suggest(q), AppLang.t("پیشنهاد:", "Suggestion:"))
        }
    }

    private fun renderChips(items: List<String>, lead: String) {
        chipRow.removeAllViews()
        if (items.isEmpty()) return
        chipRow.addView(label(lead, 11f, secondary = true).apply { setPadding(0, 0, dp(8), 0) })
        for (s in items) {
            chipRow.addView(
                android.widget.TextView(this).apply {
                    text = s
                    textSize = 13f
                    setTextColor(textColor())
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    background = roundBg(color(com.example.persianfontkeyboard.R.attr.appSurface), 0, 16)
                    setOnClickListener {
                        searchBox.setText(s)
                        searchBox.setSelection(s.length)
                    }
                },
                LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) }
            )
        }
    }

    private fun updateLabels() {
        val n = vm.items.value?.size ?: 0
        val loading = vm.loading.value == true
        val scope = dictTitle?.let { AppLang.t("در «$it»  ·  ", "In “$it”  ·  ") } ?: ""
        val voiceNote = if (vm.voiceOnly) AppLang.t("  ·  فقط دارای صدا", "  ·  only with audio") else ""
        countLabel.text = if (loading) AppLang.t("در حال جستجو…", "Searching…") else AppLang.t("$scope$n نتیجه$voiceNote", "$scope$n results$voiceNote")
        emptyLabel.text = when {
            loading || n > 0 -> ""
            vm.voiceOnly -> AppLang.t("واژه‌ای با صدا پیدا نشد.\nبرای افزودن صدا، واژه را باز کنید و ضبط بزنید، یا از «ضبط گروهی صدا» در فرهنگ واژگان استفاده کنید.", "No word with audio was found.\nTo add audio, open a word and tap record, or use “Batch audio recording” in the dictionary.")
            else -> AppLang.t("نتیجه‌ای پیدا نشد.\nمی‌توانید «جستجوی آنلاین» را بزنید یا واژه را اضافه کنید.", "No result was found.\nYou can tap “Online search” or add the word.")
        }
        emptyLabel.visibility = if (emptyLabel.text.isEmpty()) View.GONE else View.VISIBLE
    }

    // ------------------------------------------------------------------ پخش پشت‌سرهم

    private fun refreshPlayButton() {
        if (!::playAllBtn.isInitialized) return
        playAllBtn.text = when {
            !WordPlaylistService.running -> AppLang.t("▶ پخش همهٔ نتایج", "▶ Play all results")
            WordPlaylistService.paused -> AppLang.t("⏹ توقف (مکث)", "⏹ Stop (pause)")
            else -> AppLang.t("⏹ توقف پخش", "⏹ Stop playback")
        }
    }

    private fun onPlayAllClicked() {
        if (WordPlaylistService.running) {
            WordPlaylistService.stop(this)
            return
        }
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        // ویجت‌های این پنجره عمداً رنگ دستی ندارند تا با تم پنجره هماهنگ بمانند
        val gapTitles = listOf(AppLang.t("مکث ۱ ثانیه بین واژه‌ها", "Pause 1 second between words"), AppLang.t("مکث ۲ ثانیه بین واژه‌ها", "Pause 2 seconds between words"), AppLang.t("مکث ۴ ثانیه بین واژه‌ها", "Pause 4 seconds between words"))
        val group = RadioGroup(this)
        gapTitles.forEachIndexed { i, t ->
            group.addView(RadioButton(this).apply { text = t; id = 1000 + i })
        }
        group.check(1000 + prefs.getInt("pl_gap", 1).coerceIn(0, 2))
        val meaningCb = CheckBox(this).apply {
            text = AppLang.t("بعد از هر واژه، معنی هم خوانده شود", "After each word, read the meaning too")
            isChecked = prefs.getBoolean("pl_meaning", false)
        }
        val loopCb = CheckBox(this).apply {
            text = AppLang.t("پس از پایان، دوباره از اول", "Start over again when finished")
            isChecked = prefs.getBoolean("pl_loop", false)
        }
        val realCb = CheckBox(this).apply {
            text = AppLang.t("فقط واژه‌های دارای صدای واقعی (ضبط یا لینک)", "Only words with real audio (recorded or link)")
            isChecked = vm.voiceOnly
        }
        box.addView(group)
        box.addView(meaningCb)
        box.addView(loopCb)
        box.addView(realCb)
        box.addView(
            TextView(this).apply {
                text = AppLang.t("پخش در پس‌زمینه ادامه می‌یابد و از اعلان (قبلی، مکث، بعدی، توقف) قابل‌کنترل است؛ مناسب رانندگی یا پیاده‌روی.", "Playback continues in the background and can be controlled from the notification (previous, pause, next, stop); good for driving or walking.")
                textSize = 11f
                alpha = 0.75f
                textDirection = View.TEXT_DIRECTION_FIRST_STRONG_RTL
            },
            lp(8)
        )
        AlertDialog.Builder(this)
            .setTitle(AppLang.t("پخش پشت‌سرهم نتایج", "Continuous playback of results"))
            .setView(box)
            .setPositiveButton(AppLang.t("شروع", "Start")) { _, _ ->
                val gapIdx = (group.checkedRadioButtonId - 1000).coerceIn(0, 2)
                prefs.edit()
                    .putInt("pl_gap", gapIdx)
                    .putBoolean("pl_meaning", meaningCb.isChecked)
                    .putBoolean("pl_loop", loopCb.isChecked)
                    .apply()
                startPlaylist(longArrayOf(1000, 2000, 4000)[gapIdx], meaningCb.isChecked, loopCb.isChecked, realCb.isChecked)
            }
            .setNegativeButton(AppLang.t("انصراف", "Cancel"), null)
            .showStyled()
    }

    private fun startPlaylist(gapMs: Long, meaning: Boolean, loop: Boolean, realOnly: Boolean) {
        lifecycleScope.launch {
            // کل نتایج (نه فقط صفحهٔ اولِ نمایش‌داده‌شده)
            val list = repo.search(
                vm.query, vm.language, vm.pos, vm.dictId, WordPlaylistService.MAX_WORDS, 0,
                vm.sort, vm.script, vm.favOnly, realOnly || vm.voiceOnly
            )
            val playable = list.filter {
                audioHelper.hasVoice(it) || (!realOnly && (it.phonetic.isNotBlank() || it.farsi.isNotBlank()))
            }
            if (playable.isEmpty()) {
                toast(
                    if (realOnly) AppLang.t("در این نتایج واژه‌ای با صدای واقعی نیست.", "There is no word with real audio in these results.")
                    else AppLang.t("واژهٔ قابل‌پخشی (دارای صدا، آوانگاری یا ترجمه) نیست.", "There is no playable word (with audio, transcription or translation).")
                )
                return@launch
            }
            val title = dictTitle ?: if (vm.favOnly) AppLang.t("علاقه‌مندی‌ها", "Favorites") else AppLang.t("نتایج جستجو", "Search results")
            val go = {
                WordPlaylistService.start(
                    this@WordSearchActivity, playable.map { it.id }, title, gapMs, meaning, loop
                )
                toast(AppLang.t("پخش ${playable.size} واژه شروع شد؛ از اعلان می‌توانید آن را کنترل کنید.", "Playback of ${playable.size} words started; you can control it from the notification."))
            }
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this@WordSearchActivity, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                pendingStart = go
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                go()
            }
        }
    }

    override fun onDestroy() {
        audioHelper.release()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // بعد از افزودن/ویرایش/حذف واژه، فهرست تازه شود.
        if (vm.items.value != null) vm.reload(autoOnline = false)
        loadProgress()
        WordPlaylistService.onStateChanged = { refreshPlayButton() }
        refreshPlayButton()
    }

    override fun onPause() {
        WordPlaylistService.onStateChanged = null
        super.onPause()
    }
}
