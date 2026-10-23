package com.example.persianfontkeyboard.library.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

private const val MIN_THICKNESS = 0.025f // کمینهٔ ضخامت هایلایت نسبت به صفحه، تا یک خط متن را بپوشاند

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
    onTapHighlight: (Highlight) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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

        val bitmap by produceState<ImageBitmap?>(initialValue = null, index, wPx, hPx) {
            value = try {
                renderer.render(index, wPx, hPx).asImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }

        val wDp: Dp = with(density) { wPx.toDp() }
        val hDp: Dp = with(density) { hPx.toDp() }

        Box(Modifier.size(wDp, hDp)) {
            val img = bitmap
            if (img != null) {
                Image(bitmap = img, contentDescription = "صفحهٔ ${index + 1}", modifier = Modifier.fillMaxSize())
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center))
            }

            val stroke = remember { mutableStateListOf<Offset>() }
            val currentHighlights by rememberUpdatedState(highlights)
            val currentOnNew by rememberUpdatedState(onNewHighlight)
            val currentOnTap by rememberUpdatedState(onTapHighlight)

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
                            detectTapGestures { tap ->
                                val nx = tap.x / width
                                val ny = tap.y / height
                                currentHighlights.lastOrNull { hl ->
                                    hl.rects.any { r -> nx in r.left..r.right && ny in r.top..r.bottom }
                                }?.let(currentOnTap)
                            }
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
