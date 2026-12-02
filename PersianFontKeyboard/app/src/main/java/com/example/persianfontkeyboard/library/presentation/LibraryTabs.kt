package com.example.persianfontkeyboard.library.presentation

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.persianfontkeyboard.library.domain.model.GithubBook
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import com.example.persianfontkeyboard.AppLang

// ───────────────────────── فایل‌های من ─────────────────────────

@Composable
fun MyFilesTab(
    pdfs: List<PdfDocument>,
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onShare: (PdfDocument) -> Unit = {},
    onOpenWith: (PdfDocument) -> Unit = {},
    onSave: (PdfDocument) -> Unit = {}
) {
    var toDelete by remember { mutableStateOf<PdfDocument?>(null) }
    var toRename by remember { mutableStateOf<PdfDocument?>(null) }
    var newName by remember { mutableStateOf("") }

    if (pdfs.isEmpty()) {
        CenterMessage(
            title = AppLang.t("هنوز کتابی اضافه نکرده‌اید", "You haven't added a book yet"),
            body = AppLang.t("از تب‌های بالا، PDF را از گوشی، با لینک یا از مخزن گیت‌هاب اضافه کنید.", "From the tabs above, add a PDF from the phone, by link, or from the GitHub repository.")
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(pdfs, key = { it.id }) { pdf ->
                PdfCard(
                    pdf,
                    onClick = { onOpen(pdf.id) },
                    onDelete = { toDelete = pdf },
                    onRename = { toRename = pdf; newName = pdf.name },
                    onShare = { onShare(pdf) },
                    onOpenWith = { onOpenWith(pdf) },
                    onSave = { onSave(pdf) }
                )
            }
        }
    }

    toDelete?.let { pdf ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(AppLang.t("حذف کتاب", "Delete book")) },
            text = {
                Text(
                    AppLang.t("«${pdf.name}» و هایلایت‌های آن حذف شود؟\n", "Delete “${pdf.name}” and its highlights?\n") +
                        AppLang.t("این فایل از «پی‌دی‌اف‌های ذخیره‌شده» (منوی اصلی) هم حذف می‌شود.", "This file is also removed from “Saved PDFs” (main menu).") +
                        if (pdf.source == com.example.persianfontkeyboard.library.domain.model.PdfSource.LOCAL) ""
                        else AppLang.t("\nبعداً می‌توانید دوباره دانلودش کنید.", "\nYou can download it again later.")
                )
            },
            confirmButton = {
                TextButton(onClick = { onDelete(pdf.id); toDelete = null }) { Text(AppLang.t("حذف", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(AppLang.t("انصراف", "Cancel")) } }
        )
    }

    toRename?.let { pdf ->
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text(AppLang.t("تغییر نام", "Rename")) },
            text = {
                Column {
                    Text(AppLang.t("نام فایل در «پی‌دی‌اف‌های ذخیره‌شده» هم عوض می‌شود.", "The file name in “Saved PDFs” changes too."), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.size(8.dp))
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        singleLine = true,
                        label = { Text(AppLang.t("نام جدید", "New name")) }
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = { onRename(pdf.id, newName); toRename = null }
                ) { Text(AppLang.t("ثبت", "Save")) }
            },
            dismissButton = { TextButton(onClick = { toRename = null }) { Text(AppLang.t("انصراف", "Cancel")) } }
        )
    }
}

@Composable
private fun PdfCard(
    pdf: PdfDocument,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onSave: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (pdf.isBuiltIn) "📘" else "📄", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(pdf.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(
                    if (pdf.pageCount <= 0) AppLang.t("${pdf.source.label()} · ${formatSize(pdf.sizeBytes)} · 🔒 رمزدار", "${pdf.source.label()} · ${formatSize(pdf.sizeBytes)} · 🔒 protected")
                    else AppLang.t("${pdf.source.label()} · ${formatSize(pdf.sizeBytes)} · ${pdf.pageCount} صفحه", "${pdf.source.label()} · ${formatSize(pdf.sizeBytes)} · ${pdf.pageCount} pages"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.size(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LinearProgressIndicator(
                        progress = { pdf.progressPercent / 100f },
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(AppLang.t("${pdf.progressPercent}٪", "${pdf.progressPercent}%"), style = MaterialTheme.typography.labelSmall)
                }
                pdf.lastReadAt?.let {
                    Text(
                        AppLang.t("آخرین مطالعه: ", "Last read: ") + DateUtils.getRelativeTimeSpanString(
                            it, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // اشتراک‌گذاری برای همهٔ کتاب‌ها (حتی کتاب داخلی اپلیکیشن)
            IconButton(onClick = onShare) {
                Icon(Icons.Default.Share, contentDescription = AppLang.t("اشتراک‌گذاری", "Share"))
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = AppLang.t("گزینه‌های بیشتر", "More options"))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(AppLang.t("باز کردن با…", "Open with…")) },
                        onClick = { menuOpen = false; onOpenWith() }
                    )
                    DropdownMenuItem(
                        text = { Text(AppLang.t("ذخیره در گوشی", "Save to phone")) },
                        onClick = { menuOpen = false; onSave() }
                    )
                    if (!pdf.isBuiltIn) {
                        // کتاب داخلی اپلیکیشن: فقط خواندنی؛ نه حذف می‌شود نه تغییر نام
                        DropdownMenuItem(
                            text = { Text(AppLang.t("تغییر نام", "Rename")) },
                            onClick = { menuOpen = false; onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text(AppLang.t("حذف", "Delete")) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

// ───────────────────────── افزودن از گوشی ─────────────────────────

@Composable
fun AddFromPhoneTab(importing: Boolean, onPick: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("📂", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.size(12.dp))
        Text(
            AppLang.t("فایل PDF را از حافظهٔ گوشی انتخاب کنید. یک نسخه در حافظهٔ خصوصی برنامه ذخیره می‌شود تا همیشه در دسترس باشد؛ فایل اصلی تغییر نمی‌کند.", "Choose a PDF file from the phone's storage. A copy is saved in the app's private storage so it's always available; the original file doesn't change."),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.size(20.dp))
        if (importing) {
            CircularProgressIndicator()
        } else {
            Button(onClick = onPick) { Text(AppLang.t("انتخاب PDF از گوشی", "Choose PDF from phone")) }
        }
    }
}

// ───────────────────────── افزودن با لینک ─────────────────────────

@Composable
fun AddByLinkTab(
    transfers: Map<String, Transfer>,
    onDownload: (String) -> Unit,
    onCancel: (String) -> Unit
) {
    var url by rememberSaveable { mutableStateOf("") }
    val transfer = transfers[LibraryViewModel.linkKey(url)]

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            AppLang.t("آدرس مستقیم یک فایل PDF را وارد کنید (مثلاً از یک وب‌سایت آموزشی).", "Enter the direct address of a PDF file (for example from an educational website)."),
            style = MaterialTheme.typography.bodyMedium
        )
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(AppLang.t("آدرس PDF", "PDF address")) },
            placeholder = { Text("https://example.com/book.pdf") },
            // آدرس همیشه چپ‌به‌راست نوشته و نمایش داده شود
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        if (transfer != null) {
            val f = transfer.fraction
            if (f != null) LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                if (f != null) AppLang.t("در حال دانلود… ${(f * 100).toInt()}٪", "Downloading… ${(f * 100).toInt()}%") else AppLang.t("در حال دانلود…", "Downloading…"),
                style = MaterialTheme.typography.bodySmall
            )
            OutlinedButton(onClick = { onCancel(LibraryViewModel.linkKey(url)) }) { Text(AppLang.t("لغو دانلود", "Cancel download")) }
        } else {
            Button(onClick = { onDownload(url) }, enabled = url.isNotBlank()) { Text(AppLang.t("دانلود و افزودن", "Download and add")) }
        }
        Text(
            AppLang.t("پیشنهاد: لینک‌های https. فایل در حافظهٔ خصوصی برنامه ذخیره می‌شود و بعداً می‌توانید حذفش کنید.", "Tip: use https links. The file is saved in the app's private storage and you can delete it later."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ───────────────────────── مخزن گیت‌هاب ─────────────────────────

@Composable
fun GithubTab(
    state: GithubUiState,
    pdfs: List<PdfDocument>,
    transfers: Map<String, Transfer>,
    onRefresh: () -> Unit,
    onDownload: (GithubBook) -> Unit,
    onCancel: (String) -> Unit,
    onOpen: (Long) -> Unit
) {
    when (state) {
        GithubUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is GithubUiState.Error -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.message, textAlign = TextAlign.Center)
            Spacer(Modifier.size(12.dp))
            Button(onClick = onRefresh) { Text(AppLang.t("تلاش دوباره", "Try again")) }
        }
        is GithubUiState.Content -> {
            val downloaded = remember(pdfs) {
                pdfs.filter { it.remoteKey != null }.associateBy { it.remoteKey!! }
            }
            // مسیر پوشهٔ باز نسبت به books/languages؛ خالی = ریشه (فهرست پوشه‌ها)
            var folder by rememberSaveable { mutableStateOf("") }
            BackHandler(enabled = folder.isNotEmpty()) { folder = folder.substringBeforeLast('/', "") }
            val view = remember(state.books, folder) { buildFolderView(state.books, folder) }
            Column(Modifier.fillMaxSize()) {
                state.warning?.let {
                    Text(
                        it + AppLang.t(" (لیست قبلی نمایش داده می‌شود)", " (the previous list is shown)"),
                        modifier = Modifier.fillMaxWidth().padding(12.dp, 8.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        AppLang.t("${state.books.size} کتاب · به‌روزرسانی ", "${state.books.size} books · updated ") + DateUtils.getRelativeTimeSpanString(
                            state.fetchedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                        ),
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.labelMedium
                    )
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = AppLang.t("تازه‌سازی", "Refresh"))
                    }
                }
                if (folder.isNotEmpty()) {
                    FolderHeader(folder = folder, onUp = { folder = folder.substringBeforeLast('/', "") })
                }
                if (state.books.isEmpty()) {
                    CenterMessage(AppLang.t("کتابی پیدا نشد", "No book found"), AppLang.t("در مسیر books/languages هنوز PDF‌ای وجود ندارد.", "There is no PDF in books/languages yet."))
                } else if (view.folders.isEmpty() && view.books.isEmpty()) {
                    CenterMessage(AppLang.t("این پوشه خالی است", "This folder is empty"), AppLang.t("هنوز PDF‌ای در این پوشه نیست.", "There is no PDF in this folder yet."))
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(view.folders, key = { "dir:" + it.path }) { dir ->
                            FolderRow(dir, onClick = { folder = dir.path })
                        }
                        items(view.books, key = { it.path }) { book ->
                            BookRow(
                                book = book,
                                saved = downloaded[book.remoteKey],
                                transfer = transfers[book.remoteKey],
                                onDownload = { onDownload(book) },
                                onCancel = { onCancel(book.remoteKey) },
                                onOpen = onOpen
                            )
                        }
                    }
                }
            }
        }
    }
}

// ───────────────────────── پوشه‌ها ─────────────────────────

/** یک پوشه در سطح فعلی؛ path نسبت به books/languages، count تعداد کل PDFهای زیر آن. */
private data class FolderEntry(val name: String, val path: String, val count: Int)

private data class FolderView(val folders: List<FolderEntry>, val books: List<GithubBook>)

/** پوشه‌های مستقیمِ [current] و PDFهایی که مستقیماً داخل آن هستند. */
private fun buildFolderView(all: List<GithubBook>, current: String): FolderView {
    val prefix = if (current.isEmpty()) "" else "$current/"
    val counts = LinkedHashMap<String, Int>()
    val here = ArrayList<GithubBook>()
    for (b in all) {
        if (b.folder == current) {
            here.add(b)
            continue
        }
        if (!b.folder.startsWith(prefix)) continue
        val next = b.folder.removePrefix(prefix).substringBefore('/')
        if (next.isNotEmpty()) counts[next] = (counts[next] ?: 0) + 1
    }
    val folders = counts.map { (name, n) -> FolderEntry(name, prefix + name, n) }
        .sortedBy { it.name.lowercase() }
    return FolderView(folders, here.sortedBy { it.name.lowercase() })
}

@Composable
private fun FolderHeader(folder: String, onUp: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onUp) { Text(AppLang.t("بازگشت", "Back")) }
        Text(
            "languages / " + folder.replace("/", " / "),
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1
        )
    }
}

@Composable
private fun FolderRow(dir: FolderEntry, onClick: () -> Unit) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("📁", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(dir.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(
                    AppLang.t("${dir.count} فایل PDF", "${dir.count} PDF files"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text("‹", style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun BookRow(
    book: GithubBook,
    saved: PdfDocument?,
    transfer: Transfer?,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onOpen: (Long) -> Unit
) {
    Card(
        onClick = { if (saved != null) onOpen(saved.id) else if (transfer == null) onDownload() },
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("📄", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(book.name, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Text(
                    listOf(book.folder, formatSize(book.sizeBytes)).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(8.dp))
            when {
                saved != null -> Text(AppLang.t("✓ دانلود شده", "✓ Downloaded"), style = MaterialTheme.typography.labelMedium)
                transfer != null -> {
                    val f = transfer.fraction
                    Box(contentAlignment = Alignment.Center) {
                        if (f != null) CircularProgressIndicator(progress = { f }, modifier = Modifier.size(32.dp))
                        else CircularProgressIndicator(modifier = Modifier.size(32.dp))
                    }
                    TextButton(onClick = onCancel) { Text(AppLang.t("لغو", "Cancel")) }
                }
                else -> OutlinedButton(onClick = onDownload) { Text(AppLang.t("دانلود", "Download")) }
            }
        }
    }
}

@Composable
private fun CenterMessage(title: String, body: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.size(8.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
