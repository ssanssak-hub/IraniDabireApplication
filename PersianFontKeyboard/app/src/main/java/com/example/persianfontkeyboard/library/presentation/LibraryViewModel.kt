package com.example.persianfontkeyboard.library.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.persianfontkeyboard.library.domain.model.GithubBook
import com.example.persianfontkeyboard.library.domain.model.ImportProgress
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.library.domain.usecase.DeletePdfUseCase
import com.example.persianfontkeyboard.library.domain.usecase.DownloadGithubBookUseCase
import com.example.persianfontkeyboard.library.domain.usecase.DownloadPdfFromLinkUseCase
import com.example.persianfontkeyboard.library.domain.usecase.GetGithubBooksUseCase
import com.example.persianfontkeyboard.library.domain.usecase.ImportPdfFromUriUseCase
import com.example.persianfontkeyboard.library.domain.usecase.ObservePdfsUseCase
import com.example.persianfontkeyboard.library.domain.usecase.RenamePdfUseCase
import com.example.persianfontkeyboard.library.sync.PdfSync
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** وضعیت لیست مخزن گیت‌هاب. */
sealed interface GithubUiState {
    data object Loading : GithubUiState
    data class Error(val message: String) : GithubUiState
    data class Content(
        val books: List<GithubBook>,
        val fetchedAt: Long,
        val warning: String?
    ) : GithubUiState
}

/** یک انتقال در حال انجام (ایمپورت یا دانلود). fraction=null یعنی حجم نامشخص. */
data class Transfer(val fraction: Float?)

/** رویداد یک‌باره برای Snackbar؛ اگر openPdfId داشته باشد دکمهٔ «باز کردن» هم نشان داده می‌شود. */
data class LibraryEvent(val message: String, val openPdfId: Long? = null)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    observePdfs: ObservePdfsUseCase,
    private val importPdf: ImportPdfFromUriUseCase,
    private val downloadLink: DownloadPdfFromLinkUseCase,
    private val downloadBookUseCase: DownloadGithubBookUseCase,
    private val getBooks: GetGithubBooksUseCase,
    private val deletePdf: DeletePdfUseCase,
    private val renamePdf: RenamePdfUseCase
) : ViewModel() {

    init {
        // هر بار کتابخانه باز می‌شود، با «پی‌دی‌اف‌های ذخیره‌شده» تطبیق داده می‌شود
        PdfSync.requestSync(delayMs = 0)
    }

    val pdfs: StateFlow<List<PdfDocument>> =
        observePdfs().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _github = MutableStateFlow<GithubUiState>(GithubUiState.Loading)
    val github: StateFlow<GithubUiState> = _github.asStateFlow()

    /** کلید انتقال → پیشرفت. کلیدها: LOCAL_KEY، linkKey(url)، book.remoteKey */
    private val _transfers = MutableStateFlow<Map<String, Transfer>>(emptyMap())
    val transfers: StateFlow<Map<String, Transfer>> = _transfers.asStateFlow()

    private val _events = Channel<LibraryEvent>(Channel.BUFFERED)
    val events: Flow<LibraryEvent> = _events.receiveAsFlow()

    private val jobs = mutableMapOf<String, Job>()
    private var booksRequested = false

    // ───────── گیت‌هاب ─────────

    /** فقط وقتی تب گیت‌هاب برای اولین بار باز شد لیست گرفته می‌شود (صرفه‌جویی در سهمیهٔ API). */
    fun ensureBooksLoaded() {
        if (booksRequested) return
        booksRequested = true
        loadBooks(force = false)
    }

    fun refreshBooks() = loadBooks(force = true)

    private fun loadBooks(force: Boolean) {
        // اگر لیست قبلی داریم، هنگام تازه‌سازی همان را نگه می‌داریم تا صفحه پرش نکند
        if (_github.value !is GithubUiState.Content) _github.value = GithubUiState.Loading
        viewModelScope.launch {
            getBooks(force).fold(
                onSuccess = {
                    _github.value = GithubUiState.Content(it.books, it.fetchedAt, it.warning)
                },
                onFailure = {
                    val old = _github.value
                    if (old is GithubUiState.Content) {
                        _github.value = old.copy(warning = it.message)
                    } else {
                        _github.value = GithubUiState.Error(it.message ?: "دریافت لیست ناموفق بود.")
                    }
                }
            )
        }
    }

    // ───────── افزودن ─────────

    fun importFromUri(uri: String) {
        if (LOCAL_KEY in _transfers.value) return
        setTransfer(LOCAL_KEY, Transfer(null))
        viewModelScope.launch {
            importPdf(uri).fold(
                onSuccess = { send("«${it.name}» به فایل‌های من اضافه شد.", it.id) },
                onFailure = { send(it.message ?: "ایمپورت ناموفق بود.") }
            )
            clearTransfer(LOCAL_KEY)
        }
    }

    fun downloadFromLink(url: String) = runDownload(linkKey(url)) { downloadLink(url) }

    fun downloadBook(book: GithubBook) = runDownload(book.remoteKey) { downloadBookUseCase(book) }

    fun cancel(key: String) {
        jobs.remove(key)?.cancel()
        clearTransfer(key)
    }

    private fun runDownload(key: String, flowProvider: () -> Flow<ImportProgress>) {
        if (key in _transfers.value) return
        setTransfer(key, Transfer(null))
        jobs[key] = viewModelScope.launch {
            try {
                flowProvider().collect { p ->
                    when (p) {
                        is ImportProgress.Downloading -> setTransfer(key, Transfer(p.fraction))
                        is ImportProgress.Done -> send(
                            if (p.alreadyExisted) "«${p.pdf.name}» قبلاً دانلود شده بود."
                            else "«${p.pdf.name}» به فایل‌های من اضافه شد.",
                            p.pdf.id
                        )
                        is ImportProgress.Failed -> send(p.message)
                    }
                }
            } finally {
                jobs.remove(key)
                clearTransfer(key)
            }
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            deletePdf(id)
            send("کتاب حذف شد (از «پی‌دی‌اف‌های ذخیره‌شده» هم برداشته شد).")
        }
    }

    fun rename(id: Long, newName: String) {
        viewModelScope.launch {
            renamePdf(id, newName).fold(
                onSuccess = { send("نام تغییر کرد (در «پی‌دی‌اف‌های ذخیره‌شده» هم).") },
                onFailure = { send(it.message ?: "تغییر نام ناموفق بود.") }
            )
        }
    }

    private fun setTransfer(key: String, t: Transfer) = _transfers.update { it + (key to t) }
    private fun clearTransfer(key: String) = _transfers.update { it - key }
    private fun send(message: String, openId: Long? = null) {
        _events.trySend(LibraryEvent(message, openId))
    }

    companion object {
        const val LOCAL_KEY = "local"
        fun linkKey(url: String) = "url:${url.trim()}"
    }
}
