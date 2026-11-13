package com.example.persianfontkeyboard.library.reader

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

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getPdf: GetPdfUseCase,
    observeHighlights: ObserveHighlightsUseCase,
    private val addHighlightUseCase: AddHighlightUseCase,
    private val deleteHighlightUseCase: DeleteHighlightUseCase,
    private val saveLastPageUseCase: SaveLastPageUseCase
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

    init {
        viewModelScope.launch {
            val pdf = getPdf(pdfId)
            if (pdf == null) {
                _state.value = ReaderUiState.Error(AppLang.t("این کتاب در کتابخانه پیدا نشد.", "This book wasn't found in the library."))
                return@launch
            }
            try {
                val r = withContext(Dispatchers.IO) { PdfPageRenderer(File(pdf.filePath)) }
                renderer = r
                val shown = if (startPage >= 0) {
                    pdf.copy(lastPage = startPage.coerceIn(0, (pdf.pageCount - 1).coerceAtLeast(0)))
                } else pdf
                currentPage = shown.lastPage
                _state.value = ReaderUiState.Ready(shown, r)
            } catch (e: Exception) {
                _state.value = ReaderUiState.Error(AppLang.t("باز کردن فایل ممکن نشد؛ ممکن است فایل حذف یا خراب شده باشد.", "Opening the file wasn't possible; it may have been deleted or corrupted."))
            }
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

    override fun onCleared() {
        renderer?.close()
        renderer = null
    }
}
