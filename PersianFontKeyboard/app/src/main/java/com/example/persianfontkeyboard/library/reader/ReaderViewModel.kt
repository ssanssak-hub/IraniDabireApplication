package com.example.persianfontkeyboard.library.reader

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.model.NormRect
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.library.domain.usecase.AddHighlightUseCase
import com.example.persianfontkeyboard.library.domain.usecase.DeleteHighlightUseCase
import com.example.persianfontkeyboard.library.domain.usecase.GetPdfUseCase
import com.example.persianfontkeyboard.library.domain.usecase.ObserveHighlightsUseCase
import com.example.persianfontkeyboard.library.domain.usecase.SaveLastPageUseCase
import com.example.persianfontkeyboard.library.domain.usecase.UpdatePageCountUseCase
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.update
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import com.example.persianfontkeyboard.AppLang

sealed interface ReaderUiState {
    data object Loading : ReaderUiState
    data class Error(val message: String) : ReaderUiState
    /** PDF رمزدار: تا وارد کردن رمز درست، صفحه‌ای نشان داده نمی‌شود. wrong=true یعنی رمز قبلی اشتباه بود. */
    data class NeedPassword(val pdf: PdfDocument, val wrong: Boolean, val busy: Boolean = false) : ReaderUiState
    data class Ready(val pdf: PdfDocument, val renderer: PdfPageRenderer) : ReaderUiState
}

/**
 * وضعیت زوم و جابه‌جایی صفحه. زوم ۱٫۰ یعنی «کل صفحه داخل قاب» (همان ۱۰۰٪).
 * جابه‌جایی به‌صورت کسری از عرض/ارتفاع قاب ذخیره می‌شود تا بین صفحهٔ کامل و پنجرهٔ کوچک (که اندازه‌شان فرق دارد) یکسان بماند.
 */
data class ReaderView(val zoom: Float = 1f, val panX: Float = 0f, val panY: Float = 0f)

const val MIN_ZOOM = 0.25f
const val MAX_ZOOM = 5f

/** گزینه‌های آمادهٔ زوم در منو. */
val ZOOM_PRESETS: List<Float> = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f)

/** پله‌های دکمه‌های «+» و «−» (و دکمه‌های پنجرهٔ کوچک). */
private val ZOOM_STEPS: List<Float> = ZOOM_PRESETS + listOf(2f, 3f, 4f, 5f)

/** رنگ‌های هایلایت (ARGB کدر؛ شفافیت هنگام رسم اعمال می‌شود). */
val HIGHLIGHT_COLORS: List<Int> = listOf(
    0xFFFFEB3B.toInt(), // زرد
    0xFF66BB6A.toInt(), // سبز
    0xFFF06292.toInt(), // صورتی
    0xFF4FC3F7.toInt()  // آبی
)

/** وضعیت فهرست مطالب (TOC). */
sealed interface TocState {
    data object Loading : TocState
    data object Empty : TocState
    data object Failed : TocState
    data class Ready(val items: List<TocItem>) : TocState
}

/** وضعیت جستجوی متن داخل PDF. */
data class SearchState(
    val query: String = "",
    val running: Boolean = false,
    val progress: Float = 0f,
    val hits: List<SearchHit> = emptyList(),
    /** شمارهٔ نتیجهٔ فعلی در hits؛ -۱ یعنی هنوز انتخاب نشده. */
    val current: Int = -1,
    /** true: جستجو تمام شد (برای نمایش «نتیجه‌ای نبود»). */
    val finished: Boolean = false,
    /** true: PDF متن قابل‌جستجو ندارد (مثلاً اسکن). */
    val noText: Boolean = false,
    val capped: Boolean = false
)

/** مستطیل‌های نتیجه‌های جستجو روی یک صفحه: active = نتیجهٔ فعلی، others = بقیهٔ نتیجه‌های همان صفحه. */
data class SearchOverlay(val page: Int, val active: List<NormRect>, val others: List<NormRect>)

private const val MAX_SEARCH_HITS = 1000

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getPdf: GetPdfUseCase,
    observeHighlights: ObserveHighlightsUseCase,
    private val addHighlightUseCase: AddHighlightUseCase,
    private val deleteHighlightUseCase: DeleteHighlightUseCase,
    private val saveLastPageUseCase: SaveLastPageUseCase,
    private val updatePageCountUseCase: UpdatePageCountUseCase,
    private val prefs: ReaderPrefs,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    // شناسهٔ PDF از extra اینتنت (PdfReaderActivity.EXTRA_PDF_ID)
    private val pdfId: Long = savedStateHandle.get<Long>(PdfReaderActivity.EXTRA_PDF_ID) ?: -1L

    // صفحهٔ شروع اختیاری از extra اینتنت (PdfReaderActivity.EXTRA_START_PAGE)
    private val startPage: Int = savedStateHandle.get<Int>(PdfReaderActivity.EXTRA_START_PAGE) ?: -1

    private val _state = MutableStateFlow<ReaderUiState>(ReaderUiState.Loading)
    val state: StateFlow<ReaderUiState> = _state.asStateFlow()

    val highlights: StateFlow<List<Highlight>> =
        observeHighlights(pdfId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _highlightMode = MutableStateFlow(false)
    val highlightMode: StateFlow<Boolean> = _highlightMode.asStateFlow()

    private val _color = MutableStateFlow(HIGHLIGHT_COLORS.first())
    val color: StateFlow<Int> = _color.asStateFlow()

    /** صفحهٔ فعلی (هنگام اسکرول هم به‌روز می‌شود تا در onPause ذخیره شود). */
    @Volatile
    private var currentPage: Int = -1

    private var renderer: PdfPageRenderer? = null

    // ---------- زوم ----------
    private val _view = MutableStateFlow(ReaderView())
    val view: StateFlow<ReaderView> = _view.asStateFlow()

    /** از ژست‌های لمسی صدا زده می‌شود (مقدار نهایی از قبل محدود شده است). */
    fun setView(v: ReaderView) {
        _view.value = v.copy(zoom = v.zoom.coerceIn(MIN_ZOOM, MAX_ZOOM))
    }

    /** زوم دقیق (مثلاً از منوی ۲۵٪ تا ۱۵۰٪)؛ نقطهٔ وسط قاب ثابت می‌ماند. */
    fun setZoom(zoom: Float) {
        val old = _view.value
        val z = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
        _view.value = if (z <= 1f || old.zoom <= 0f) {
            ReaderView(z, 0f, 0f)
        } else {
            val k = z / old.zoom
            ReaderView(z, old.panX * k, old.panY * k)
        }
    }

    /** یک پله بزرگ‌تر (+۱) یا کوچک‌تر (−۱). */
    fun zoomStep(direction: Int) {
        val cur = _view.value.zoom
        val next = if (direction > 0) {
            ZOOM_STEPS.firstOrNull { it > cur + 0.01f } ?: MAX_ZOOM
        } else {
            ZOOM_STEPS.lastOrNull { it < cur - 0.01f } ?: MIN_ZOOM
        }
        setZoom(next)
    }

    fun resetZoom() {
        _view.value = ReaderView()
    }

    // ---------- پنجرهٔ کوچک (مینیمایز) ----------
    // دستور ورق‌زدن از دکمه‌های پنجرهٔ شناور (قبلی/بعدی): -۱ یا +۱
    private val _pageCommands = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val pageCommands: SharedFlow<Int> = _pageCommands.asSharedFlow()

    fun requestPageDelta(delta: Int) {
        _pageCommands.tryEmit(delta)
    }

    /** نسبت عرض به ارتفاع صفحهٔ فعلی؛ پنجرهٔ شناور با همین نسبت ساخته می‌شود. */
    @Volatile
    var currentAspect: Float = 0.707f

    /** وقتی PDF در پنجرهٔ کوچک است true می‌شود (برای مخفی‌کردن نوار و دکمه‌ها). */
    private val _mini = MutableStateFlow(false)
    val mini: StateFlow<Boolean> = _mini.asStateFlow()
    fun setMini(value: Boolean) { _mini.value = value }

    // ---------- فایل و رمز ----------
    /** فایل اصلی در کتابخانه (اگر رمزدار باشد همان‌طور رمزدار می‌ماند؛ اشتراک‌گذاری و ذخیره از همین است). */
    @Volatile
    var sourceFile: File? = null
        private set

    /** فایلی که PdfRenderer نشان می‌دهد: همان اصلی، یا نسخهٔ موقتِ بدون رمز در cache. */
    private var viewFile: File? = null
    private var unlockedCopy: File? = null
    private var loadedPdf: PdfDocument? = null

    private fun unlockedDir(): File = File(appContext.cacheDir, "pdf_unlocked").apply { mkdirs() }

    private suspend fun openWithFile(pdf: PdfDocument, file: File, passwordForText: String?) {
        try {
            val r = withContext(Dispatchers.IO) { PdfPageRenderer(file) }
            renderer = r
            viewFile = file
            textPassword = passwordForText
            val shown = if (startPage >= 0) {
                pdf.copy(lastPage = startPage.coerceIn(0, (pdf.pageCount - 1).coerceAtLeast(0)))
            } else pdf
            currentPage = shown.lastPage
            _state.value = ReaderUiState.Ready(shown, r)
        } catch (e: SecurityException) {
            _state.value = ReaderUiState.NeedPassword(pdf, wrong = false)
        } catch (e: Exception) {
            _state.value = ReaderUiState.Error(AppLang.t("باز کردن فایل ممکن نشد؛ ممکن است فایل حذف یا خراب شده باشد.", "Opening the file wasn't possible; it may have been deleted or corrupted."))
        }
    }

    @Volatile
    private var textPassword: String? = null

    /** رمز واردشده توسط کاربر؛ با PdfBox یک نسخهٔ موقت بدون رمز برای نمایش ساخته می‌شود. */
    fun submitPassword(password: String) {
        val pdf = loadedPdf ?: return
        val src = sourceFile ?: return
        val cur = _state.value
        if (cur is ReaderUiState.NeedPassword && cur.busy) return
        _state.value = ReaderUiState.NeedPassword(pdf, wrong = false, busy = true)
        viewModelScope.launch {
            try {
                val dest = File(unlockedDir(), "$pdfId.pdf")
                val pages = withContext(Dispatchers.IO) {
                    dest.delete()
                    PdfBoxTools.decryptTo(appContext, src, password, dest)
                }
                unlockedCopy = dest
                updatePageCountUseCase(pdfId, pages)
                val withPages = pdf.copy(pageCount = pages, lastPage = pdf.lastPage.coerceIn(0, (pages - 1).coerceAtLeast(0)))
                loadedPdf = withPages
                openWithFile(withPages, dest, passwordForText = null)
            } catch (e: PdfPasswordException) {
                _state.value = ReaderUiState.NeedPassword(pdf, wrong = true)
            } catch (e: Exception) {
                _state.value = ReaderUiState.Error(AppLang.t("باز کردن این PDF رمزدار ممکن نشد.", "Opening this protected PDF wasn't possible."))
            }
        }
    }

    // ---------- نوار ابزار خودکار و تمام‌صفحه ----------
    private val _barsVisible = MutableStateFlow(true)
    val barsVisible: StateFlow<Boolean> = _barsVisible.asStateFlow()

    /** با هر تعامل کاربر زیاد می‌شود تا شمارندهٔ مخفی‌شدن خودکار از نو شروع شود. */
    private val _barsTick = MutableStateFlow(0)
    val barsTick: StateFlow<Int> = _barsTick.asStateFlow()

    private val _autoHide = MutableStateFlow(prefs.autoHide)
    val autoHide: StateFlow<Boolean> = _autoHide.asStateFlow()

    private val _fullScreen = MutableStateFlow(prefs.fullScreen)
    val fullScreen: StateFlow<Boolean> = _fullScreen.asStateFlow()

    fun toggleBars() {
        _barsVisible.update { !it }
        _barsTick.update { it + 1 }
    }

    fun setBarsVisible(v: Boolean) {
        _barsVisible.value = v
        _barsTick.update { it + 1 }
    }

    /** کاربر با نوار کار کرد؛ مهلت مخفی‌شدن خودکار تمدید شود. */
    fun touchBars() {
        _barsTick.update { it + 1 }
    }

    fun setAutoHide(v: Boolean) {
        prefs.autoHide = v
        _autoHide.value = v
        _barsTick.update { it + 1 }
    }

    fun setFullScreen(v: Boolean) {
        prefs.fullScreen = v
        _fullScreen.value = v
    }

    // ---------- پرش به صفحه (فهرست مطالب، بندانگشتی، جستجو) ----------
    private val _pageJumps = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val pageJumps: SharedFlow<Int> = _pageJumps.asSharedFlow()

    fun jumpToPage(page: Int) {
        _pageJumps.tryEmit(page)
    }

    // ---------- موتور متن: فهرست مطالب و جستجو ----------
    private var engine: PdfTextEngine? = null

    /** متن یک صفحه (برای «ترجمهٔ متن این صفحه» با موتور ترجمه). */
    suspend fun pageText(page: Int): String = withContext(Dispatchers.IO) {
        try { ensureEngine()?.text(page).orEmpty() } catch (e: Exception) { "" }
    }

    private fun ensureEngine(): PdfTextEngine? {
        engine?.let { return it }
        val f = viewFile ?: return null
        return PdfTextEngine(appContext, f, textPassword).also { engine = it }
    }

    private val _toc = MutableStateFlow<TocState>(TocState.Loading)
    val toc: StateFlow<TocState> = _toc.asStateFlow()
    private var tocRequested = false

    fun loadToc() {
        if (tocRequested) return
        tocRequested = true
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                try {
                    ensureEngine()?.toc
                } catch (e: Exception) {
                    null
                }
            }
            _toc.value = when {
                items == null -> TocState.Failed
                items.isEmpty() -> TocState.Empty
                else -> TocState.Ready(items)
            }
        }
    }

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private val _overlay = MutableStateFlow<SearchOverlay?>(null)
    val searchOverlay: StateFlow<SearchOverlay?> = _overlay.asStateFlow()

    private var searchJob: Job? = null

    fun search(query: String) {
        searchJob?.cancel()
        val q = query.trim()
        _overlay.value = null
        if (q.isEmpty()) {
            _search.value = SearchState()
            return
        }
        val total = (_state.value as? ReaderUiState.Ready)?.pdf?.pageCount ?: return
        _search.value = SearchState(query = q, running = true)
        searchJob = viewModelScope.launch {
            val eng = ensureEngine() ?: run {
                _search.value = SearchState(query = q, finished = true)
                return@launch
            }
            val all = ArrayList<SearchHit>()
            var chars = 0L
            var capped = false
            var autoJumped = false
            try {
                withContext(Dispatchers.IO) {
                    for (page in 0 until total) {
                        ensureActive()
                        val text = try { eng.text(page) } catch (e: Exception) { "" }
                        chars += text.length
                        val found = PdfTextEngine.findAll(page, text, q, MAX_SEARCH_HITS - all.size)
                        if (found.isNotEmpty()) all.addAll(found)
                        val snapshot = all.toList()
                        val progress = (page + 1f) / total
                        _search.update { st ->
                            var cur = st.current
                            if (cur < 0 && snapshot.isNotEmpty()) {
                                val idx = snapshot.indexOfFirst { it.page >= currentPage.coerceAtLeast(0) }
                                if (idx >= 0) cur = idx
                            }
                            st.copy(hits = snapshot, progress = progress, current = cur)
                        }
                        if (!autoJumped && _search.value.current >= 0) {
                            autoJumped = true
                            selectHit(_search.value.current, jump = true)
                        }
                        if (all.size >= MAX_SEARCH_HITS) { capped = true; break }
                    }
                }
                _search.update { st ->
                    val cur = if (st.current < 0 && st.hits.isNotEmpty()) 0 else st.current
                    st.copy(running = false, finished = true, progress = 1f, current = cur, capped = capped, noText = chars == 0L)
                }
                val st = _search.value
                if (!autoJumped && st.current >= 0) selectHit(st.current, jump = true)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _search.update { it.copy(running = false, finished = true) }
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        _search.value = SearchState()
        _overlay.value = null
    }

    fun nextHit() = stepHit(+1)
    fun prevHit() = stepHit(-1)

    private fun stepHit(d: Int) {
        val st = _search.value
        if (st.hits.isEmpty()) return
        val n = st.hits.size
        val next = ((if (st.current < 0) 0 else st.current) + d + n) % n
        selectHit(next, jump = true)
    }

    /** نتیجهٔ i‌ام را فعال می‌کند: به صفحه‌اش می‌رود و روی صفحه هایلایت می‌کند. */
    fun selectHit(index: Int, jump: Boolean) {
        val st = _search.value
        val hit = st.hits.getOrNull(index) ?: return
        _search.update { it.copy(current = index) }
        if (jump) jumpToPage(hit.page)
        val eng = engine ?: return
        viewModelScope.launch {
            val overlay = withContext(Dispatchers.IO) {
                try {
                    val active = eng.rectsFor(hit)
                    val others = st.hits.filter { it.page == hit.page && it !== hit }.flatMap { eng.rectsFor(it) }
                    SearchOverlay(hit.page, active, others)
                } catch (e: Exception) {
                    null
                }
            }
            if (_search.value.current == index) _overlay.value = overlay
        }
    }

    fun onCurrentPage(page: Int) {
        currentPage = page
    }

    /** وقتی ورق‌زدن تمام شد صفحه در دیتابیس ذخیره می‌شود. */
    fun onPageSettled(page: Int) {
        currentPage = page
        // با رفتن به صفحهٔ دیگر، جابه‌جایی صفحه به وسط برمی‌گردد؛ سطح زوم می‌ماند
        val v = _view.value
        if (v.panX != 0f || v.panY != 0f) _view.value = v.copy(panX = 0f, panY = 0f)
        saveLastPageUseCase(pdfId, page)
    }

    /** از onPause صدا زده می‌شود (بستن یا رفتن به پس‌زمینه). */
    fun saveNow() {
        val page = currentPage
        if (page >= 0) saveLastPageUseCase(pdfId, page)
    }

    fun toggleHighlightMode() {
        _highlightMode.value = !_highlightMode.value
    }

    fun setColor(color: Int) {
        _color.value = color
    }

    fun addHighlight(page: Int, rect: NormRect) {
        viewModelScope.launch {
            addHighlightUseCase(
                Highlight(pdfId = pdfId, page = page, rects = listOf(rect), color = _color.value)
            )
        }
    }

    fun deleteHighlight(highlight: Highlight) {
        viewModelScope.launch { deleteHighlightUseCase(highlight.id) }
    }

    // آخرین بلوک init تا همهٔ فیلدهای بالا مقداردهی شده باشند
    init {
        // نسخه‌های رمزگشایی‌شدهٔ باقی‌مانده از اجرای قبلی (مثلاً بسته شدن ناگهانی) پاک شوند
        runCatching {
            val old = System.currentTimeMillis() - 12L * 3600_000L
            unlockedDir().listFiles()?.forEach { if (it.lastModified() < old) it.delete() }
        }
        viewModelScope.launch {
            val pdf = getPdf(pdfId)
            if (pdf == null) {
                _state.value = ReaderUiState.Error(AppLang.t("این کتاب در کتابخانه پیدا نشد.", "This book wasn't found in the library."))
                return@launch
            }
            loadedPdf = pdf
            sourceFile = File(pdf.filePath)
            openWithFile(pdf, File(pdf.filePath), passwordForText = null)
        }
    }

    override fun onCleared() {
        searchJob?.cancel()
        engine?.close()
        engine = null
        renderer?.close()
        renderer = null
        // نسخهٔ موقت بدون رمز پاک می‌شود؛ فایل اصلی رمزدار می‌ماند
        unlockedCopy?.let { runCatching { it.delete() } }
        unlockedCopy = null
    }
}
