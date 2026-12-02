package com.example.persianfontkeyboard.library.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.example.persianfontkeyboard.library.domain.model.Highlight
import com.example.persianfontkeyboard.library.domain.model.NormRect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import com.example.persianfontkeyboard.AppLang

private const val MIN_THICKNESS = 0.025f // کمینهٔ ضخامت هایلایت نسبت به صفحه، تا یک خط متن را بپوشاند

/** بیشترین بزرگ‌نمایی‌ای که صفحه با آن دوباره (شفاف) رندر می‌شود؛ بالاتر از آن تصویر فقط کشیده می‌شود. */
private const val MAX_RENDER_ZOOM = 3f

/** سقف تعداد پیکسل هر صفحهٔ رندرشده تا حافظه پر نشود (حدود ۲۴ مگابایت). */
private const val MAX_RENDER_PIXELS = 6_000_000f

/** اندازهٔ قاب و اندازهٔ صفحه (بدون زوم) برحسب پیکسل؛ برای محاسبهٔ مرزهای جابه‌جایی. */
private data class PageGeometry(val cw: Float, val ch: Float, val w: Float, val h: Float)

/** نگهدارندهٔ آخرین اندازه‌ها برای ژست‌هایی که بیرون از ترکیب (composition) اجرا می‌شوند. */
private class GeometryHolder {
    @Volatile
    var value = PageGeometry(1f, 1f, 1f, 1f)
}

/** جابه‌جایی (پیکسل) را طوری محدود می‌کند که صفحه از قاب بیرون نرود. */
private fun clampPan(t: Offset, zoom: Float, g: PageGeometry): Offset {
    val maxX = max(0f, (g.w * zoom - g.cw) / 2f)
    val maxY = max(0f, (g.h * zoom - g.ch) / 2f)
    return Offset(t.x.coerceIn(-maxX, maxX), t.y.coerceIn(-maxY, maxY))
}

/**
 * یک صفحه: تصویر PDF + لایهٔ هایلایت‌ها.
 * در حالت هایلایت، کشیدن انگشت یک مستطیل (کادر دورِ مسیر انگشت) می‌سازد؛ مختصات
 * به‌صورت نسبی (۰ تا ۱) ذخیره می‌شود، پس با هر اندازهٔ صفحه/چرخش درست نمایش داده می‌شود.
 * بیرون از حالت هایلایت، لمس یک هایلایت درخواست حذف آن را می‌دهد.
 */
@Composable
fun PdfPageView(
    index: Int,
    renderer: PdfPageRenderer,
    highlights: List<Highlight>,
    highlightMode: Boolean,
    color: Int,
    onNewHighlight: (page: Int, rect: NormRect) -> Unit,
    onTapHighlight: (Highlight) -> Unit,
    view: ReaderView = ReaderView(),
    onViewChange: (ReaderView) -> Unit = {},
    /** false در پنجرهٔ کوچک: آنجا لمس به برنامه نمی‌رسد و فقط زوم/جابه‌جایی ذخیره‌شده نمایش داده می‌شود. */
    interactive: Boolean = true,
    /** یک لمس ساده روی صفحه (نه روی هایلایت): نمایش/مخفی‌کردن نوار ابزار. */
    onSingleTap: () -> Unit = {},
    /** نتیجهٔ فعلی جستجو روی این صفحه (مستطیل‌های نسبی). */
    searchActive: List<NormRect> = emptyList(),
    /** بقیهٔ نتیجه‌های جستجو روی همین صفحه. */
    searchOthers: List<NormRect> = emptyList()
) {
    val viewState by rememberUpdatedState(view)
    val onViewChangeState by rememberUpdatedState(onViewChange)
    val highlightModeState by rememberUpdatedState(highlightMode)
    val geoHolder = remember { GeometryHolder() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectPageTransform(
                    geometry = { geoHolder.value },
                    currentView = { viewState },
                    canPanWithOneFinger = { !highlightModeState && viewState.zoom > 1.01f },
                    onChange = { onViewChangeState(it) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val maxW = with(density) { maxWidth.toPx() }
        val maxH = with(density) { maxHeight.toPx() }

        val aspect by produceState(initialValue = 0.707f, index) {
            value = try {
                renderer.aspect(index)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                0.707f
            }
        }

        // بزرگ‌ترین اندازه‌ای که کل صفحه را داخل قاب جا می‌دهد
        var w = maxW
        var h = w / aspect
        if (h > maxH) {
            h = maxH
            w = h * aspect
        }
        val wPx = w.toInt().coerceAtLeast(1)
        val hPx = h.toInt().coerceAtLeast(1)

        val geo = PageGeometry(maxW, maxH, wPx.toFloat(), hPx.toFloat())
        geoHolder.value = geo

        // رندر دوباره‌ی شفاف: بعد از اینکه زوم ~۰٫۲ ثانیه ثابت ماند، صفحه با وضوح بالاتر رندر می‌شود
        var settledZoom by remember { mutableStateOf(view.zoom) }
        LaunchedEffect(view.zoom) {
            delay(220)
            settledZoom = view.zoom
        }
        val renderZoom = run {
            val byPixels = sqrt(MAX_RENDER_PIXELS / (wPx.toFloat() * hPx.toFloat()).coerceAtLeast(1f))
            min(settledZoom.coerceIn(1f, MAX_RENDER_ZOOM), max(1f, byPixels))
        }
        val rW = (wPx * renderZoom).toInt().coerceAtLeast(1)
        val rH = (hPx * renderZoom).toInt().coerceAtLeast(1)

        val bitmap by produceState<ImageBitmap?>(initialValue = null, index, rW, rH) {
            value = try {
                renderer.render(index, rW, rH).asImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

        val wDp: Dp = with(density) { wPx.toDp() }
        val hDp: Dp = with(density) { hPx.toDp() }

        Box(
            Modifier
                .size(wDp, hDp)
                .graphicsLayer {
                    val z = view.zoom
                    val t = clampPan(Offset(view.panX * geo.cw, view.panY * geo.ch), z, geo)
                    scaleX = z
                    scaleY = z
                    translationX = t.x
                    translationY = t.y
                }
        ) {
            val img = bitmap
            if (img != null) {
                Image(bitmap = img, contentDescription = AppLang.t("صفحهٔ ${index + 1}", "Page ${index + 1}"), modifier = Modifier.fillMaxSize())
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }

            val stroke = remember { mutableStateListOf<Offset>() }
            val currentHighlights by rememberUpdatedState(highlights)
            val currentOnNew by rememberUpdatedState(onNewHighlight)
            val currentOnTap by rememberUpdatedState(onTapHighlight)
            val currentOnSingleTap by rememberUpdatedState(onSingleTap)

            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(highlightMode) {
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        if (highlightMode) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    stroke.clear()
                                    stroke.add(start)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    stroke.add(change.position)
                                },
                                onDragEnd = {
                                    strokeToRect(stroke, width, height)?.let { currentOnNew(index, it) }
                                    stroke.clear()
                                },
                                onDragCancel = { stroke.clear() }
                            )
                        } else {
                            detectTapGestures(
                                onDoubleTap = { tap ->
                                    // دوبار لمس: ۱۰۰٪ ⇄ ۲۰۰٪ (روی نقطهٔ لمس‌شده)
                                    val g = geoHolder.value
                                    val v = viewState
                                    val next = if (v.zoom < 0.99f || v.zoom > 1.05f) {
                                        ReaderView()
                                    } else {
                                        val center = Offset(g.cw / 2f, g.ch / 2f)
                                        val topLeft = Offset((g.cw - g.w) / 2f, (g.ch - g.h) / 2f)
                                        val cc = tap + topLeft - center
                                        val t = clampPan(-cc, 2f, g)
                                        ReaderView(2f, t.x / g.cw, t.y / g.ch)
                                    }
                                    onViewChangeState(next)
                                },
                                onTap = { tap ->
                                    val nx = tap.x / width
                                    val ny = tap.y / height
                                    val tapped = currentHighlights.lastOrNull { hl ->
                                        hl.rects.any { r -> nx in r.left..r.right && ny in r.top..r.bottom }
                                    }
                                    if (tapped != null) currentOnTap(tapped) else currentOnSingleTap()
                                }
                            )
                        }
                    }
            ) {
                // هایلایت‌های ذخیره‌شده
                highlights.forEach { hl ->
                    val c = Color(hl.color).copy(alpha = 0.38f)
                    hl.rects.forEach { r ->
                        drawRect(
                            color = c,
                            topLeft = Offset(r.left * size.width, r.top * size.height),
                            size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                        )
                    }
                }
                // نتیجه‌های جستجو: بقیه نارنجی کم‌رنگ، نتیجهٔ فعلی پررنگ‌تر
                searchOthers.forEach { r ->
                    drawRect(
                        color = Color(0xFFFF9800).copy(alpha = 0.30f),
                        topLeft = Offset(r.left * size.width, r.top * size.height),
                        size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                    )
                }
                searchActive.forEach { r ->
                    drawRect(
                        color = Color(0xFFFF5722).copy(alpha = 0.50f),
                        topLeft = Offset(r.left * size.width, r.top * size.height),
                        size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                    )
                }
                // پیش‌نمایش لحظه‌ای در حال کشیدن
                if (stroke.size >= 2) {
                    strokeToRect(stroke, size.width, size.height)?.let { r ->
                        drawRect(
                            color = Color(color).copy(alpha = 0.3f),
                            topLeft = Offset(r.left * size.width, r.top * size.height),
                            size = Size((r.right - r.left) * size.width, (r.bottom - r.top) * size.height)
                        )
                    }
                }
            }
        }
    }
}

/** کادر دور مسیر انگشت → مستطیل نسبی؛ اگر خیلی باریک بود (کشیدن روی یک خط) ضخیم می‌شود. */
private fun strokeToRect(points: List<Offset>, width: Float, height: Float): NormRect? {
    if (points.size < 2 || width <= 0f || height <= 0f) return null
    var l = points.minOf { it.x } / width
    var r = points.maxOf { it.x } / width
    var t = points.minOf { it.y } / height
    var b = points.maxOf { it.y } / height
    if (b - t < MIN_THICKNESS) {
        val mid = (t + b) / 2f
        t = mid - MIN_THICKNESS / 2f
        b = mid + MIN_THICKNESS / 2f
    }
    if (r - l < MIN_THICKNESS) {
        val mid = (l + r) / 2f
        l = mid - MIN_THICKNESS / 2f
        r = mid + MIN_THICKNESS / 2f
    }
    return NormRect(
        left = l.coerceIn(0f, 1f),
        top = t.coerceIn(0f, 1f),
        right = r.coerceIn(0f, 1f),
        bottom = b.coerceIn(0f, 1f)
    )
}


/**
 * ژست‌های زوم و جابه‌جایی:
 *  - دو (یا چند) انگشت: بزرگ‌نمایی (پینچ) حول مرکز انگشت‌ها + جابه‌جایی.
 *  - یک انگشت: جابه‌جایی صفحه، فقط وقتی زوم بیشتر از ۱۰۰٪ است و حالت هایلایت خاموش است.
 *    اگر صفحه به لبهٔ بالا/پایین رسیده باشد و کشیدن به همان سو ادامه یابد، لمس به
 *    VerticalPager داده می‌شود تا صفحهٔ قبل/بعد باز شود.
 * رویدادها در مرحلهٔ Initial بررسی می‌شوند تا پینچ در حالت هایلایت هم کار کند.
 */
private suspend fun androidx.compose.ui.input.pointer.PointerInputScope.detectPageTransform(
    geometry: () -> PageGeometry,
    currentView: () -> ReaderView,
    canPanWithOneFinger: () -> Boolean,
    onChange: (ReaderView) -> Unit
) {
    awaitEachGesture {
        val slop = viewConfiguration.touchSlop
        var cur = currentView()
        var zoomAcc = 1f
        var panAcc = Offset.Zero
        var pastSlop = false
        var passToPager = false

        fun applyTransform(centroid: Offset, pan: Offset, zoomChange: Float) {
            val g = geometry()
            val newZoom = (cur.zoom * zoomChange).coerceIn(MIN_ZOOM, MAX_ZOOM)
            val ratio = newZoom / cur.zoom
            val cc = centroid - Offset(g.cw / 2f, g.ch / 2f)
            val t0 = Offset(cur.panX * g.cw, cur.panY * g.ch)
            val t = clampPan(cc - (cc - t0) * ratio + pan, newZoom, g)
            cur = ReaderView(newZoom, t.x / g.cw, t.y / g.ch)
            onChange(cur)
        }

        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.any { it.isConsumed }) break
            val pressed = event.changes.count { it.pressed }

            if (pressed >= 2) {
                val zoomChange = event.calculateZoom()
                val panChange = event.calculatePan()
                if (!pastSlop) {
                    zoomAcc *= zoomChange
                    panAcc += panChange
                    val centroidSize = event.calculateCentroidSize(useCurrent = false)
                    if (abs(1f - zoomAcc) * centroidSize > slop || panAcc.getDistance() > slop) {
                        pastSlop = true
                    }
                }
                if (pastSlop) {
                    if (zoomChange != 1f || panChange != Offset.Zero) {
                        applyTransform(event.calculateCentroid(useCurrent = false), panChange, zoomChange)
                    }
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } else if (pressed == 1 && !passToPager && canPanWithOneFinger()) {
                val pan = event.calculatePan()
                if (!pastSlop) {
                    panAcc += pan
                    if (panAcc.getDistance() > slop) {
                        pastSlop = true
                        val g = geometry()
                        val maxY = max(0f, (g.h * cur.zoom - g.ch) / 2f)
                        val ty = cur.panY * g.ch
                        val verticalDrag = abs(panAcc.y) > abs(panAcc.x)
                        val atTopPullingDown = panAcc.y > 0f && ty >= maxY - 1f
                        val atBottomPullingUp = panAcc.y < 0f && ty <= -maxY + 1f
                        if (verticalDrag && (atTopPullingDown || atBottomPullingUp)) {
                            passToPager = true
                        } else {
                            applyTransform(event.changes.first { it.pressed }.position, panAcc, 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    }
                } else {
                    applyTransform(event.changes.first { it.pressed }.position, pan, 1f)
                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
