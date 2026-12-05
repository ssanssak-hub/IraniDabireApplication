package com.example.persianfontkeyboard.library.reader

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.persianfontkeyboard.AppLang
import kotlinx.coroutines.CancellationException

const val SHEET_TAB_THUMBS = 0
const val SHEET_TAB_TOC = 1
const val SHEET_TAB_SEARCH = 2

/** صفحهٔ وارد کردن رمز برای PDF رمزدار. */
@Composable
fun PasswordPrompt(
    name: String,
    wrong: Boolean,
    busy: Boolean,
    onSubmit: (String) -> Unit,
    onBack: () -> Unit
) {
    var pw by rememberSaveable { mutableStateOf("") }
    var show by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(12.dp))
        Text(name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(
            AppLang.t("این PDF رمزدار است. برای باز کردن، رمز آن را وارد کنید.", "This PDF is password-protected. Enter its password to open it."),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = pw,
            onValueChange = { pw = it },
            singleLine = true,
            enabled = !busy,
            isError = wrong,
            label = { Text(AppLang.t("رمز PDF", "PDF password")) },
            visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
            textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (pw.isNotEmpty()) onSubmit(pw) }),
            trailingIcon = {
                TextButton(onClick = { show = !show }) { Text(if (show) AppLang.t("پنهان", "Hide") else AppLang.t("نمایش", "Show")) }
            },
            modifier = Modifier.fillMaxWidth()
        )
        if (wrong) {
            Spacer(Modifier.height(4.dp))
            Text(
                AppLang.t("رمز اشتباه است؛ دوباره تلاش کنید.", "Wrong password; try again."),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.height(16.dp))
        if (busy) {
            CircularProgressIndicator()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onBack) { Text(AppLang.t("بازگشت", "Back")) }
                Button(onClick = { onSubmit(pw) }, enabled = pw.isNotEmpty()) { Text(AppLang.t("باز کردن", "Open")) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            AppLang.t("رمز ذخیره نمی‌شود و فایل اصلی رمزدار می‌ماند.", "The password isn't saved and the original file stays protected."),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** برگهٔ پایین با سه تب: بندانگشتی صفحه‌ها، فهرست مطالب، جستجو. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderSheet(
    initialTab: Int,
    pageCount: Int,
    currentPage: Int,
    renderer: PdfPageRenderer,
    pagesWithHighlights: Set<Int>,
    toc: TocState,
    search: SearchState,
    onLoadToc: () -> Unit,
    onGoToPage: (Int) -> Unit,
    onSearch: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectHit: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, 2)) }
    LaunchedEffect(tab) { if (tab == SHEET_TAB_TOC) onLoadToc() }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(Modifier.fillMaxWidth().height(520.dp)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(AppLang.t("صفحه‌ها", "Pages")) })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(AppLang.t("فهرست مطالب", "Contents")) })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text(AppLang.t("جستجو", "Search")) })
            }
            when (tab) {
                SHEET_TAB_THUMBS -> ThumbnailsTab(pageCount, currentPage, renderer, pagesWithHighlights, onGoToPage)
                SHEET_TAB_TOC -> TocTab(toc, pageCount, onGoToPage)
                else -> SearchTab(search, onSearch, onClearSearch, onSelectHit)
            }
        }
    }
}

// ───────────────────────── بندانگشتی ─────────────────────────

@Composable
private fun ThumbnailsTab(
    pageCount: Int,
    currentPage: Int,
    renderer: PdfPageRenderer,
    pagesWithHighlights: Set<Int>,
    onGoToPage: (Int) -> Unit
) {
    val state = rememberLazyGridState(initialFirstVisibleItemIndex = (currentPage - 2).coerceIn(0, (pageCount - 1).coerceAtLeast(0)))
    Text(
        AppLang.t("روی هر صفحه بزنید تا به آن بروید (● یعنی هایلایت دارد)", "Tap a page to go to it (● means it has a highlight)"),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(96.dp),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        items((0 until pageCount).toList(), key = { it }) { i ->
            PageThumb(i, renderer, i == currentPage, i in pagesWithHighlights) { onGoToPage(i) }
        }
    }
}

@Composable
private fun PageThumb(index: Int, renderer: PdfPageRenderer, isCurrent: Boolean, hasHighlight: Boolean, onClick: () -> Unit) {
    val aspect by produceState(0.707f, index) {
        value = try {
            renderer.aspect(index)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            0.707f
        }
    }
    val bmp by produceState<ImageBitmap?>(null, index, aspect) {
        value = try {
            val w = 180
            renderer.render(index, w, (w / aspect).toInt().coerceAtLeast(1)).asImageBitmap()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    val borderColor = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect.coerceIn(0.3f, 3f))
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White)
                .border(if (isCurrent) 3.dp else 1.dp, borderColor, RoundedCornerShape(6.dp))
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            val img = bmp
            if (img != null) {
                Image(bitmap = img, contentDescription = AppLang.t("صفحهٔ ${index + 1}", "Page ${index + 1}"), contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            } else {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            (index + 1).toString() + if (hasHighlight) " ●" else "",
            style = MaterialTheme.typography.labelMedium,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// ───────────────────────── فهرست مطالب ─────────────────────────

@Composable
private fun TocTab(toc: TocState, pageCount: Int, onGoToPage: (Int) -> Unit) {
    when (toc) {
        TocState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        TocState.Empty -> CenterNote(AppLang.t("این PDF فهرست مطالب (بوک‌مارک) ندارد. از تب «صفحه‌ها» یا «جستجو» استفاده کنید.", "This PDF has no table of contents (bookmarks). Use the “Pages” or “Search” tab."))
        TocState.Failed -> CenterNote(AppLang.t("خواندن فهرست مطالب ممکن نشد.", "Reading the table of contents failed."))
        is TocState.Ready -> LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(toc.items) { _, item ->
                val enabled = item.page in 0 until pageCount
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) { onGoToPage(item.page) }
                        .padding(start = (16 + item.level * 18).dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.title,
                        modifier = Modifier.weight(1f),
                        style = if (item.level == 0) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium,
                        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (enabled) {
                        Spacer(Modifier.width(8.dp))
                        Text((item.page + 1).toString(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            }
        }
    }
}

// ───────────────────────── جستجو ─────────────────────────

@Composable
private fun SearchTab(
    search: SearchState,
    onSearch: (String) -> Unit,
    onClear: () -> Unit,
    onSelectHit: (Int) -> Unit
) {
    var text by rememberSaveable { mutableStateOf(search.query) }
    val focus = LocalFocusManager.current
    val tCtx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(AppLang.t("جستجو در متن PDF", "Search inside the PDF")) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); onSearch(text) }),
            trailingIcon = {
                Row {
                    // موتور ترجمه: ترجمهٔ عبارت جستجو (مثلاً برای پیدا کردن معادلش در متن)
                    if (text.isNotEmpty()) {
                        TextButton(onClick = { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(tCtx, text, "library") }) { Text("🌐") }
                        IconButton(onClick = { text = ""; onClear() }) {
                            Icon(Icons.Default.Close, contentDescription = AppLang.t("پاک‌کردن", "Clear"))
                        }
                    }
                }
            }
        )
        Spacer(Modifier.height(6.dp))
        if (search.running) {
            LinearProgressIndicator(progress = { search.progress }, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
        }
        val status = when {
            search.query.isEmpty() -> AppLang.t("کلمه‌ای بنویسید و جستجو را بزنید.", "Type a word and press search.")
            search.running -> AppLang.t("در حال جستجو… ${search.hits.size} نتیجه تا اینجا", "Searching… ${search.hits.size} results so far")
            search.hits.isEmpty() && search.noText -> AppLang.t("این PDF متن قابل‌جستجو ندارد (احتمالاً اسکن یا تصویر است).", "This PDF has no searchable text (probably a scan or images).")
            search.hits.isEmpty() -> AppLang.t("نتیجه‌ای پیدا نشد.", "No results found.")
            search.capped -> AppLang.t("${search.hits.size} نتیجهٔ اول نشان داده شد.", "Showing the first ${search.hits.size} results.")
            else -> AppLang.t("${search.hits.size} نتیجه", "${search.hits.size} results")
        }
        Text(status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(search.hits) { i, hit ->
                val selected = i == search.current
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                        .clickable { onSelectHit(i) }
                        .padding(vertical = 8.dp, horizontal = 4.dp)
                ) {
                    Text(
                        AppLang.t("صفحهٔ ${hit.page + 1}", "Page ${hit.page + 1}"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(snippetText(hit), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { com.example.persianfontkeyboard.translate.TranslateQuick.translateText(tCtx, hit.snippet, "library") }) {
                        Text("🌐 " + AppLang.t("ترجمه", "Translate"))
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
            }
        }
    }
}

private fun snippetText(h: SearchHit): AnnotatedString = buildAnnotatedString {
    val s = h.snippet
    val a = h.snippetOffset.coerceIn(0, s.length)
    val b = (a + h.length).coerceIn(a, s.length)
    append(s.substring(0, a))
    withStyle(SpanStyle(background = Color(0xFFFFEB3B).copy(alpha = 0.6f), color = Color.Black)) { append(s.substring(a, b)) }
    append(s.substring(b))
}

@Composable
private fun CenterNote(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** نوار کوچک «نتیجهٔ قبلی / بعدی» که وقتی جستجو فعال است و برگه بسته است پایین صفحه می‌آید. */
@Composable
fun SearchNavigator(search: SearchState, onPrev: () -> Unit, onNext: () -> Unit, onOpenList: () -> Unit, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onOpenList, modifier = Modifier.weight(1f)) {
            Text(
                if (search.hits.isEmpty()) {
                    if (search.running) AppLang.t("در حال جستجو…", "Searching…") else AppLang.t("نتیجه‌ای نیست", "No results")
                } else AppLang.t("«${search.query}» — ${search.current + 1} از ${search.hits.size}", "“${search.query}” — ${search.current + 1} of ${search.hits.size}"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        TextButton(onClick = onPrev, enabled = search.hits.isNotEmpty()) { Text(AppLang.t("قبلی", "Prev")) }
        TextButton(onClick = onNext, enabled = search.hits.isNotEmpty()) { Text(AppLang.t("بعدی", "Next")) }
        IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = AppLang.t("بستن جستجو", "Close search")) }
    }
}
