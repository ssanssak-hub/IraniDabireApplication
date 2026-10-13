package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.AdapterView
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.launch

/** جستجوی واژگان: ساده + فیلتر زبان و نوع واژه + جستجوی آنلاین. */
class WordSearchActivity : BaseDictActivity() {

    companion object {
        const val EXTRA_DICT_ID = "dict_id"
        const val EXTRA_LANGUAGE = "language"
        const val EXTRA_QUERY = "query"
        const val EXTRA_FAV_ONLY = "fav_only"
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

    override fun screenTitle(): String = "جستجوی واژگان"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        addBarAction("موتور گفتار") { startActivity(Intent(this, SpeechEngineActivity::class.java)) }

        if (savedInstanceState == null) {
            vm.dictId = intent.getStringExtra(EXTRA_DICT_ID).orEmpty()
            vm.language = intent.getStringExtra(EXTRA_LANGUAGE).orEmpty()
            vm.query = intent.getStringExtra(EXTRA_QUERY).orEmpty()
            vm.favOnly = intent.getBooleanExtra(EXTRA_FAV_ONLY, false)
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(6))
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))

        // --- نوار جستجو
        searchBox = input("جستجو: خط باستانی، فارسی، انگلیسی یا آوانگاری").apply {
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            setText(vm.query)
        }
        content.addView(searchBox, lp())
        val chipScroll = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipScroll.addView(chipRow)
        content.addView(chipScroll, lp(6))

        // --- فیلترها
        val langNames = listOf("همهٔ زبان‌ها") + LanguageCatalog.all.map { it.fa }
        val posNames = listOf("همهٔ انواع") + PartsOfSpeech.all
        langSpinner = spinner(langNames)
        posSpinner = spinner(posNames)
        val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        filters.addView(langSpinner, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        filters.addView(posSpinner, LinearLayout.LayoutParams(0, -2, 1f))
        content.addView(filters, lp(8))
        langSpinner.setSelection(LanguageCatalog.all.indexOfFirst { it.id == vm.language } + 1)
        posSpinner.setSelection(PartsOfSpeech.all.indexOf(vm.pos) + 1)

        // --- فیلتر دبیره، مرتب‌سازی و حالت نمایش
        scriptSpinner = spinner(listOf("همهٔ دبیره‌ها"))
        sortSpinner = spinner(listOf("ترتیب: آوانگاری", "ترتیب: الفبایی (فارسی)", "ترتیب: تازه‌ترین", "ترتیب: قدیمی‌ترین", "ترتیب: مرتبط‌ترین (یادگیرنده)"))
        viewSpinner = spinner(listOf("نمایش: کارتی", "نمایش: لیستی", "نمایش: جدولی"))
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
            scriptSpinner.adapter = ThemedSpinnerAdapter(
                this@WordSearchActivity,
                listOf("همهٔ دبیره‌ها") + scriptNames.drop(1),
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
        val toggles = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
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
            startActivity(Intent(this, WordDetailActivity::class.java).putExtra(WordDetailActivity.EXTRA_WORD_ID, w.id))
        }
        adapter.showEnglish = showEn
        adapter.showPhonetic = showPh
        adapter.mode = prefs.getInt("view_mode", 0)
        adapter.audio = audioHelper
        adapter.onAudioError = { toast(it) }
        adapter.showIranian = prefs.getBoolean("show_iranian", true)
        adapter.showSpeaker = prefs.getBoolean("show_speaker", true)
        toggles.addView(check("انگلیسی", showEn, "show_english") { adapter.showEnglish = it; adapter.submit(vm.items.value ?: emptyList()) })
        toggles.addView(check("آوانگاری", showPh, "show_phonetic") { adapter.showPhonetic = it; adapter.submit(vm.items.value ?: emptyList()) })
        toggles.addView(
            CheckBox(this).apply {
                text = "★ علاقه‌مندی‌ها"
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
            button("جستجوی آنلاین", filled = false) { vm.searchOnline() },
            LinearLayout.LayoutParams(0, -2, 1f)
        )
        content.addView(toggles, lp(2))
        val toggles2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toggles2.addView(check("دبیرهٔ ایرانی", adapter.showIranian, "show_iranian") {
            adapter.showIranian = it
            adapter.submit(vm.items.value ?: emptyList())
        })
        toggles2.addView(check("🔊 نماد صدا", adapter.showSpeaker, "show_speaker") {
            adapter.showSpeaker = it
            adapter.submit(vm.items.value ?: emptyList())
        })
        content.addView(toggles2, lp(0))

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
        listOf("واژه" to 1.2f, "آوانگاری" to 1f, "ترجمهٔ فارسی" to 1.6f, "انگلیسی" to 1.2f).forEach { (t, w) ->
            tableHeader.addView(label(t, 11.5f, bold = true, center = true), LinearLayout.LayoutParams(0, -2, w))
        }
        content.addView(tableHeader, lp(4))
        content.addView(rv, LinearLayout.LayoutParams(-1, 0, 1f))

        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                val lm = rv.layoutManager as LinearLayoutManager
                if (dy > 0 && lm.findLastVisibleItemPosition() >= adapter.itemCount - 6) vm.loadMore()
            }
        })

        root.addView(
            button("＋ افزودن واژه") {
                startActivity(
                    Intent(this, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_DICT_ID, vm.dictId)
                )
            },
            lp(0).apply { setMargins(dp(12), dp(4), dp(12), dp(8)) }
        )

        val appKeyboard = AppKeyboardAttach(this, root, listOf(searchBox))
        content.addView(appKeyboard.toggleButton(), 1, lp(4))

        // نمایش متن تایپ‌شده در کادر جستجو با فونت پیش‌فرض برنامه
        val normalSearchFace = searchBox.typeface
        val normalSearchSize = searchBox.textSize / resources.displayMetrics.scaledDensity
        fun applySearchFont(on: Boolean) {
            val sel = searchBox.selectionStart
            searchBox.typeface = if (on) glyphTypeface else normalSearchFace
            searchBox.textSize = if (on) 20f else normalSearchSize
            if (sel in 0..searchBox.length()) searchBox.setSelection(sel)
        }
        val fontCheck = CheckBox(this).apply {
            text = "نمایش با فونت پیش‌فرض"
            textSize = 12f
            setTextColor(textColor())
            isChecked = prefs.getBoolean("search_default_font", false)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean("search_default_font", on).apply()
                applySearchFont(on)
            }
        }
        content.addView(fontCheck, 2, lp(0))
        if (fontCheck.isChecked) applySearchFont(true)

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
            updateLabels()
            if (list.isEmpty() && vm.loading.value != true && vm.query.trim().length >= 3) {
                lifecycleScope.launch {
                    val f = repo.fuzzy(vm.query)
                    if (f.isNotEmpty()) renderChips(f, "منظورتان این بود؟")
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
            if (q.isBlank()) renderChips(RecentSearches.list(this@WordSearchActivity), "اخیر:")
            else renderChips(repo.suggest(q), "پیشنهاد:")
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
        val scope = dictTitle?.let { "در «$it»  ·  " } ?: ""
        countLabel.text = if (loading) "در حال جستجو…" else "$scope$n نتیجه"
        emptyLabel.text = if (!loading && n == 0) "نتیجه‌ای پیدا نشد.\nمی‌توانید «جستجوی آنلاین» را بزنید یا واژه را اضافه کنید." else ""
        emptyLabel.visibility = if (emptyLabel.text.isEmpty()) View.GONE else View.VISIBLE
    }

    override fun onDestroy() {
        audioHelper.release()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        // بعد از افزودن/ویرایش/حذف واژه، فهرست تازه شود.
        if (vm.items.value != null) vm.reload(autoOnline = false)
    }
}
