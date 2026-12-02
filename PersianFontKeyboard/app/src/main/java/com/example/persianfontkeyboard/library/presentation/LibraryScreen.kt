package com.example.persianfontkeyboard.library.presentation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.library.reader.PdfShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.persianfontkeyboard.AppLang

const val TAB_MY_FILES = 0
const val TAB_PHONE = 1
const val TAB_LINK = 2
const val TAB_GITHUB = 3

private val tabTitles = listOf(AppLang.t("فایل‌های من", "My files"), AppLang.t("افزودن از گوشی", "Add from phone"), AppLang.t("افزودن با لینک", "Add by link"), AppLang.t("از مخزن گیت‌هاب", "From the GitHub repository"))

/** صفحهٔ «کتابخانه»: چهار تب. نمایش خواننده در پارت ۳ می‌آید؛ اینجا فقط onOpen صدا زده می‌شود. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    vm: LibraryViewModel,
    startTab: Int,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onPickPdf: () -> Unit
) {
    val pdfs by vm.pdfs.collectAsStateWithLifecycle()
    val github by vm.github.collectAsStateWithLifecycle()
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var tab by rememberSaveable { mutableIntStateOf(startTab.coerceIn(0, tabTitles.lastIndex)) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    // «ذخیره در گوشی»: کاربر مقصد را با انتخابگر سیستم (SAF) مشخص می‌کند؛ مجوز اضافه لازم نیست
    var pendingSave by remember { mutableStateOf<PdfDocument?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val pdf = pendingSave
        pendingSave = null
        if (uri != null && pdf != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { PdfShare.copyTo(ctx, File(pdf.filePath), uri) }
                snackbar.showSnackbar(
                    if (ok) AppLang.t("«${pdf.name}» در گوشی ذخیره شد.", "“${pdf.name}” was saved on the phone.")
                    else AppLang.t("ذخیره ناموفق بود.", "Saving failed.")
                )
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            val result = snackbar.showSnackbar(
                message = e.message,
                actionLabel = if (e.openPdfId != null) AppLang.t("باز کردن", "Open") else null,
                duration = SnackbarDuration.Short
            )
            if (result == SnackbarResult.ActionPerformed && e.openPdfId != null) onOpen(e.openPdfId)
        }
    }
    LaunchedEffect(tab) { if (tab == TAB_GITHUB) vm.ensureBooksLoaded() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(AppLang.t("کتابخانه اپلیکیشن", "App library")) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = AppLang.t("بازگشت", "Back"))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(Modifier.padding(padding)) {
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                tabTitles.forEachIndexed { i, title ->
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(title) })
                }
            }
            when (tab) {
                TAB_MY_FILES -> MyFilesTab(
                    pdfs, onOpen,
                    onDelete = vm::delete,
                    onRename = vm::rename,
                    onShare = { PdfShare.share(ctx, File(it.filePath), it.name) },
                    onOpenWith = { PdfShare.openWith(ctx, File(it.filePath), it.name) },
                    onSave = { pendingSave = it; saveLauncher.launch(PdfShare.suggestedFileName(it.name)) }
                )
                TAB_PHONE -> AddFromPhoneTab(
                    importing = LibraryViewModel.LOCAL_KEY in transfers,
                    onPick = onPickPdf
                )
                TAB_LINK -> AddByLinkTab(transfers, onDownload = vm::downloadFromLink, onCancel = vm::cancel)
                else -> GithubTab(
                    state = github,
                    pdfs = pdfs,
                    transfers = transfers,
                    onRefresh = vm::refreshBooks,
                    onDownload = vm::downloadBook,
                    onCancel = vm::cancel,
                    onOpen = onOpen
                )
            }
        }
    }
}
