package com.example.persianfontkeyboard.library.reader

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.mutableIntStateOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.print.PrintHelper
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.model.PdfDocument
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.persianfontkeyboard.AppLang

@Composable
fun ReaderScreen(vm: ReaderViewModel, onBack: () -> Unit, onMinimize: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    when (val s = state) {
        ReaderUiState.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is ReaderUiState.Error -> Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(s.message, textAlign = TextAlign.Center)
            Spacer(Modifier.size(12.dp))
            Button(onClick = onBack) { Text(AppLang.t("بازگشت", "Back")) }
        }
        is ReaderUiState.NeedPassword -> PasswordPrompt(
            name = s.pdf.name,
            wrong = s.wrong,
            busy = s.busy,
            onSubmit = vm::submitPassword,
            onBack = onBack
        )
        is ReaderUiState.Ready -> ReaderContent(vm, s.pdf, s.renderer, onBack, onMinimize)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
private fun ReaderContent(
    vm: ReaderViewModel,
    pdf: PdfDocument,
    renderer: PdfPageRenderer,
    onBack: () -> Unit,
    onMinimize: () -> Unit
) {
    val mini by vm.mini.collectAsStateWithLifecycle()
    val highlights by vm.highlights.collectAsStateWithLifecycle()
    val highlightMode by vm.highlightMode.collectAsStateWithLifecycle()
    val color by vm.color.collectAsStateWithLifecycle()
    val view by vm.view.collectAsStateWithLifecycle()
    val barsVisible by vm.barsVisible.collectAsStateWithLifecycle()
    val barsTick by vm.barsTick.collectAsStateWithLifecycle()
    val autoHide by vm.autoHide.collectAsStateWithLifecycle()
    val fullScreen by vm.fullScreen.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    val overlay by vm.searchOverlay.collectAsStateWithLifecycle()
    val toc by vm.toc.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val localCtx = LocalContext.current
    val lastPageIndex = (pdf.pageCount - 1).coerceAtLeast(0)

    // باز کردن مجدد: همان صفحه‌ای که آخرین بار بسته شده (rememberPagerState هنگام چرخش صفحه هم حفظش می‌کند)
    val pagerState = rememberPagerState(
        initialPage = pdf.lastPage.coerceIn(0, lastPageIndex)
    ) { pdf.pageCount }

    LaunchedEffect(pagerState) {
        launch { snapshotFlow { pagerState.currentPage }.collect { vm.onCurrentPage(it) } }
        launch { snapshotFlow { pagerState.settledPage }.collect { vm.onPageSettled(it) } }
    }

    // نسبت صفحهٔ فعلی برای ساخت پنجرهٔ کوچک با همان قد و قواره
    LaunchedEffect(pagerState, renderer) {
        snapshotFlow { pagerState.currentPage }.collect { p ->
            vm.currentAspect = try { renderer.aspect(p) } catch (e: Exception) { 0.707f }
        }
    }

    // دستورهای دکمه‌های پنجرهٔ کوچک (صفحهٔ قبل / بعد)
    LaunchedEffect(pagerState) {
        vm.pageCommands.collect { delta ->
            val target = (pagerState.currentPage + delta).coerceIn(0, lastPageIndex)
            pagerState.animateScrollToPage(target)
        }
    }

    // پرش به صفحه از فهرست مطالب، بندانگشتی‌ها و نتیجه‌های جستجو
    LaunchedEffect(pagerState) {
        vm.pageJumps.collect { page ->
            pagerState.scrollToPage(page.coerceIn(0, lastPageIndex))
        }
    }

    /** null: برگه بسته است؛ وگرنه شمارهٔ تب باز (بندانگشتی / فهرست مطالب / جستجو). */
    var sheetTab by remember { mutableStateOf<Int?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Highlight?>(null) }

    // فایل اصلی (اگر رمزدار است همان‌طور رمزدار می‌ماند) برای اشتراک‌گذاری / باز کردن با / ذخیره
    val sourceFile = vm.sourceFile ?: java.io.File(pdf.filePath)

    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { PdfShare.copyTo(localCtx, sourceFile, uri) }
                android.widget.Toast.makeText(
                    localCtx,
                    if (ok) AppLang.t("PDF در گوشی ذخیره شد.", "The PDF was saved on the phone.")
                    else AppLang.t("ذخیره ناموفق بود.", "Saving failed."),
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    // مخفی‌شدن خودکار نوار ابزار: چند ثانیه بعد از آخرین تعامل (وقتی چیزی باز نیست)
    val anythingOpen = sheetTab != null || menuOpen || highlightMode || toDelete != null
    LaunchedEffect(barsVisible, autoHide, barsTick, anythingOpen, pagerState.currentPage) {
        if (barsVisible && autoHide && !anythingOpen) {
            delay(AUTO_HIDE_MS)
            vm.setBarsVisible(false)
        }
    }

    if (mini) {
        // حالت پنجرهٔ کوچک: فقط خود صفحه، بدون نوار و دکمه (لمس و ورق‌زدن با دکمه‌های پنجرهٔ شناور)
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false,
            beyondViewportPageCount = 0,
            key = { it }
        ) { page ->
            val pageHighlights = remember(highlights, page) { highlights.filter { it.page == page } }
            PdfPageView(
                index = page,
                renderer = renderer,
                highlights = pageHighlights,
                highlightMode = false,
                color = color,
                onNewHighlight = { _, _ -> },
                onTapHighlight = { },
                // پنجرهٔ کوچک همان زوم و جای صفحه‌ای را نشان می‌دهد که در صفحهٔ کامل تنظیم شده
                view = view,
                interactive = false
            )
        }
        return
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // خود صفحه‌ها همیشه کل صفحه را پر می‌کنند؛ نوارها روی آن شناورند و با لمس/خودکار محو می‌شوند
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            // در حالت هایلایت کشیدن انگشت برای هایلایت است، نه ورق زدن
            userScrollEnabled = !highlightMode,
            // وقتی بزرگ‌نمایی شده، صفحه‌های کناری رندر نمی‌شوند تا حافظه کم نیاید
            beyondViewportPageCount = if (view.zoom > 1.01f) 0 else 1,
            key = { it }
        ) { page ->
            val pageHighlights = remember(highlights, page) { highlights.filter { it.page == page } }
            val ov = overlay?.takeIf { it.page == page }
            PdfPageView(
                index = page,
                renderer = renderer,
                highlights = pageHighlights,
                highlightMode = highlightMode,
                color = color,
                onNewHighlight = vm::addHighlight,
                onTapHighlight = { toDelete = it },
                view = view,
                onViewChange = vm::setView,
                onSingleTap = vm::toggleBars,
                searchActive = ov?.active ?: emptyList(),
                searchOthers = ov?.others ?: emptyList()
            )
        }

        // ───── نوار بالا ─────
        AnimatedVisibility(
            visible = barsVisible,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it }
        ) {
            Column {
                TopAppBar(
                    title = { Text(pdf.name, maxLines = 1) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = AppLang.t("بازگشت", "Back"))
                        }
                    },
                    actions = {
                        IconButton(onClick = { vm.touchBars(); sheetTab = SHEET_TAB_SEARCH }) {
                            Icon(Icons.Default.Search, contentDescription = AppLang.t("جستجو در متن", "Search text"))
                        }
                        IconButton(onClick = { vm.touchBars(); sheetTab = SHEET_TAB_THUMBS }) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = AppLang.t("صفحه‌ها و فهرست مطالب", "Pages and contents"))
                        }
                        IconButton(
                            onClick = vm::toggleHighlightMode,
                            colors = if (highlightMode) IconButtonDefaults.iconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ) else IconButtonDefaults.iconButtonColors()
                        ) {
                            Icon(Icons.Default.Create, contentDescription = AppLang.t("هایلایت", "Highlight"))
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = AppLang.t("گزینه‌های بیشتر", "More options"))
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text(AppLang.t("فهرست مطالب", "Table of contents")) },
                                    onClick = { menuOpen = false; sheetTab = SHEET_TAB_TOC }
                                )
                                DropdownMenuItem(
                                    text = { Text(AppLang.t("اشتراک‌گذاری…", "Share…")) },
                                    onClick = { menuOpen = false; PdfShare.share(localCtx, sourceFile, pdf.name) }
                                )
                                DropdownMenuItem(
                                    text = { Text(AppLang.t("باز کردن با…", "Open with…")) },
                                    onClick = { menuOpen = false; PdfShare.openWith(localCtx, sourceFile, pdf.name) }
                                )
                                DropdownMenuItem(
                                    text = { Text(AppLang.t("ذخیره در گوشی", "Save to phone")) },
                                    onClick = { menuOpen = false; saveLauncher.launch(PdfShare.suggestedFileName(pdf.name)) }
                                )
                                DropdownMenuItem(
                                    text = { Text(AppLang.t("چاپ", "Print")) },
                                    onClick = {
                                        menuOpen = false
                                        val act = findHostActivity(localCtx)
                                        if (act != null) PrintHelper.onPrintFileClicked(act, java.io.File(pdf.filePath), pdf.name)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(AppLang.t("پنجرهٔ کوچک (شناور)", "Small floating window")) },
                                    onClick = { menuOpen = false; onMinimize() }
                                )
                                DropdownMenuItem(
                                    text = { Text("🌐 " + AppLang.t("ترجمهٔ متن این صفحه (موتور ترجمه)", "Translate this page's text (translation engine)")) },
                                    onClick = {
                                        menuOpen = false
                                        scope.launch {
                                            val t = vm.pageText(pagerState.currentPage)
                                            if (t.isBlank()) {
                                                android.widget.Toast.makeText(
                                                    localCtx,
                                                    AppLang.t("این صفحه متن قابل‌خواندن ندارد (شاید اسکن یا تصویر است).", "This page has no readable text (maybe a scan or an image)."),
                                                    android.widget.Toast.LENGTH_LONG
                                                ).show()
                                            } else {
                                                com.example.persianfontkeyboard.translate.TranslateQuick.translateText(localCtx, t.take(4000), "library")
                                            }
                                        }
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text((if (fullScreen) "✓ " else "") + AppLang.t("حالت تمام‌صفحه", "Full-screen mode")) },
                                    onClick = { vm.setFullScreen(!fullScreen) }
                                )
                                DropdownMenuItem(
                                    text = { Text((if (autoHide) "✓ " else "") + AppLang.t("مخفی‌شدن خودکار نوار ابزار", "Auto-hide toolbar")) },
                                    onClick = { vm.setAutoHide(!autoHide) }
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        navigationIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        actionIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                if (highlightMode) {
                    ColorBar(selected = color, onSelect = vm::setColor)
                }
            }
        }

        // ───── نوار پایین ─────
        AnimatedVisibility(
            visible = barsVisible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it }
        ) {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    if (search.query.isNotEmpty()) {
                        SearchNavigator(
                            search = search,
                            onPrev = { vm.touchBars(); vm.prevHit() },
                            onNext = { vm.touchBars(); vm.nextHit() },
                            onOpenList = { sheetTab = SHEET_TAB_SEARCH },
                            onClose = vm::clearSearch
                        )
                    }
                    ZoomBar(
                        zoom = view.zoom,
                        onSetZoom = { vm.touchBars(); vm.setZoom(it) },
                        onStep = { vm.touchBars(); vm.zoomStep(it) },
                        onPrevPage = {
                            vm.touchBars()
                            scope.launch {
                                pagerState.animateScrollToPage((pagerState.currentPage - 1).coerceAtLeast(0))
                            }
                        },
                        onNextPage = {
                            vm.touchBars()
                            scope.launch {
                                pagerState.animateScrollToPage((pagerState.currentPage + 1).coerceAtMost(lastPageIndex))
                            }
                        },
                        canPrev = pagerState.currentPage > 0,
                        canNext = pagerState.currentPage < pdf.pageCount - 1
                    )
                    Text(
                        AppLang.t("صفحهٔ ${pagerState.currentPage + 1} از ${pdf.pageCount}", "Page ${pagerState.currentPage + 1} of ${pdf.pageCount}"),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Spacer(Modifier.size(4.dp))
                    LinearProgressIndicator(
                        progress = { (pagerState.currentPage + 1f) / pdf.pageCount.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.size(2.dp))
                }
            }
        }
    }

    sheetTab?.let { tab ->
        val pagesWithHighlights = remember(highlights) { highlights.map { it.page }.toSet() }
        ReaderSheet(
            initialTab = tab,
            pageCount = pdf.pageCount,
            currentPage = pagerState.currentPage,
            renderer = renderer,
            pagesWithHighlights = pagesWithHighlights,
            toc = toc,
            search = search,
            onLoadToc = vm::loadToc,
            onGoToPage = { page -> sheetTab = null; vm.jumpToPage(page) },
            onSearch = vm::search,
            onClearSearch = vm::clearSearch,
            onSelectHit = { i -> sheetTab = null; vm.selectHit(i, jump = true) },
            onDismiss = { sheetTab = null }
        )
    }

    toDelete?.let { hl ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(AppLang.t("حذف هایلایت", "Delete highlight")) },
            text = { Text(AppLang.t("این هایلایت حذف شود؟ فایل PDF تغییری نمی‌کند.", "Delete this highlight? The PDF file doesn't change.")) },
            confirmButton = {
                TextButton(onClick = { vm.deleteHighlight(hl); toDelete = null }) { Text(AppLang.t("حذف", "Delete")) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(AppLang.t("انصراف", "Cancel")) } }
        )
    }
}

/** مهلت مخفی‌شدن خودکار نوار ابزار (میلی‌ثانیه). */
private const val AUTO_HIDE_MS = 4000L

/** نوار زوم: صفحهٔ قبل، کوچک‌تر، درصد (منوی ۲۵٪ تا ۱۵۰٪)، بزرگ‌تر، صفحهٔ بعد. */
@Composable
private fun ZoomBar(
    zoom: Float,
    onSetZoom: (Float) -> Unit,
    onStep: (Int) -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    canPrev: Boolean,
    canNext: Boolean
) {
    var menuOpen by remember { mutableStateOf(false) }
    val percent = (zoom * 100f).roundToInt()
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        IconButton(onClick = onPrevPage, enabled = canPrev) {
            Icon(Icons.Default.KeyboardArrowUp, contentDescription = AppLang.t("صفحهٔ قبل", "Previous page"))
        }
        IconButton(onClick = { onStep(-1) }, enabled = zoom > MIN_ZOOM + 0.01f) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Box {
            TextButton(onClick = { menuOpen = true }) {
                Text("$percent%")
                Icon(Icons.Default.ArrowDropDown, contentDescription = AppLang.t("انتخاب اندازهٔ زوم", "Choose zoom level"))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                ZOOM_PRESETS.forEach { z ->
                    val p = (z * 100f).roundToInt()
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (percent == p) "$p% ✓" else "$p%",
                                color = if (percent == p) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface
                            )
                        },
                        onClick = {
                            menuOpen = false
                            onSetZoom(z)
                        }
                    )
                }
            }
        }
        IconButton(onClick = { onStep(+1) }, enabled = zoom < MAX_ZOOM - 0.01f) {
            Icon(Icons.Default.Add, contentDescription = AppLang.t("بزرگ‌نمایی", "Zoom"))
        }
        IconButton(onClick = onNextPage, enabled = canNext) {
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = AppLang.t("صفحهٔ بعد", "Next page"))
        }
    }
}

@Composable
private fun ColorBar(selected: Int, onSelect: (Int) -> Unit) {
    Surface(tonalElevation = 2.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HIGHLIGHT_COLORS.forEach { c ->
                Box(
                    Modifier
                        .size(32.dp)
                        .background(Color(c), CircleShape)
                        .border(
                            BorderStroke(if (c == selected) 3.dp else 1.dp, MaterialTheme.colorScheme.onSurface),
                            CircleShape
                        )
                        .clickable { onSelect(c) }
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                AppLang.t("با انگشت روی متن بکشید", "Drag a finger over the text"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}


/** آیکن «پنجرهٔ کوچک»: یک قاب بزرگ با یک پنجرهٔ کوچک در گوشهٔ پایین (بدون نیاز به icons-extended). */
@Composable
private fun MiniWindowIcon(tint: Color) {
    androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
        val r = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx())
        drawRoundRect(
            color = tint, topLeft = androidx.compose.ui.geometry.Offset(2.dp.toPx(), 4.dp.toPx()),
            size = androidx.compose.ui.geometry.Size(20.dp.toPx(), 16.dp.toPx()),
            cornerRadius = r, style = stroke
        )
        drawRoundRect(
            color = tint, topLeft = androidx.compose.ui.geometry.Offset(11.dp.toPx(), 11.dp.toPx()),
            size = androidx.compose.ui.geometry.Size(9.dp.toPx(), 7.dp.toPx()),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5.dp.toPx())
        )
    }
}


private fun findHostActivity(ctx: android.content.Context): android.app.Activity? {
    var c: android.content.Context? = ctx
    while (c is android.content.ContextWrapper) {
        if (c is android.app.Activity) return c
        c = c.baseContext
    }
    return null
}
