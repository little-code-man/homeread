package com.homeread.app.ui.reader

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.homeread.app.data.prefs.ReaderThemeId
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

/**
 * 原生 Android PdfRenderer 高清渲染 + 实时像素扫描自动切白边引擎。
 */
class PdfBitmapController(private val pdfFile: File) {

    private val mutex = Mutex()
    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null

    var pageCount: Int = 0
        private set

    suspend fun open(): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (renderer == null) {
                val fd = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val r = PdfRenderer(fd)
                descriptor = fd
                renderer = r
                pageCount = r.pageCount
            }
            pageCount
        }
    }

    suspend fun renderPage(pageIndex: Int, targetWidthPx: Int, autoCropMargins: Boolean): Bitmap? =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val r = renderer ?: return@withContext null
                if (pageIndex < 0 || pageIndex >= r.pageCount) return@withContext null

                r.openPage(pageIndex).use { page ->
                    val scale = (targetWidthPx.toFloat() / page.width.toFloat()).coerceIn(1.2f, 3.0f)
                    val bmpWidth = (page.width * scale).toInt().coerceAtLeast(1)
                    val bmpHeight = (page.height * scale).toInt().coerceAtLeast(1)

                    val fullBitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(fullBitmap)
                    canvas.drawColor(AndroidColor.WHITE)
                    page.render(fullBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    if (autoCropMargins) {
                        val cropped = cropWhiteMargins(fullBitmap)
                        if (cropped !== fullBitmap) {
                            fullBitmap.recycle()
                        }
                        cropped
                    } else {
                        fullBitmap
                    }
                }
            }
        }

    /**
     * 自动切白边算法：采样扫描四周近白色区域，单边最大安全裁剪上限 25%，避免空白页或封面畸变。
     */
    private fun cropWhiteMargins(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 64 || h < 64) return src

        val step = 4
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        var left = w
        var right = 0
        var top = h
        var bottom = 0

        var y = 0
        while (y < h) {
            val rowOffset = y * w
            var x = 0
            while (x < w) {
                val color = pixels[rowOffset + x]
                val r = (color shr 16) and 0xFF
                val g = (color shr 8) and 0xFF
                val b = color and 0xFF
                if (r < 242 || g < 242 || b < 242) {
                    if (x < left) left = x
                    if (x > right) right = x
                    if (y < top) top = y
                    if (y > bottom) bottom = y
                }
                x += step
            }
            y += step
        }

        if (left >= right || top >= bottom) return src

        val padX = (w * 0.02f).toInt()
        val padY = (h * 0.02f).toInt()
        val maxCropX = (w * 0.25f).toInt()
        val maxCropY = (h * 0.25f).toInt()

        val cropLeft = min(max(0, left - padX), maxCropX)
        val cropTop = min(max(0, top - padY), maxCropY)
        val cropRight = max(w - maxCropX, min(w, right + padX))
        val cropBottom = max(h - maxCropY, min(h, bottom + padY))

        val cropW = cropRight - cropLeft
        val cropH = cropBottom - cropTop
        if (cropW < w / 2 || cropH < h / 2 || (cropLeft == 0 && cropTop == 0 && cropW == w && cropH == h)) {
            return src
        }
        return Bitmap.createBitmap(src, cropLeft, cropTop, cropW, cropH)
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching { renderer?.close() }
            runCatching { descriptor?.close() }
            renderer = null
            descriptor = null
        }
    }
}

/**
 * PDFBox-Android 本地解析 PDF 目录大纲与文字版 PDF 全书搜索。
 */
object PdfMetadataHelper {

    data class PdfSearchResult(
        val hits: List<ReaderSearchHit>,
        val isScannedPdf: Boolean
    )

    suspend fun extractOutline(pdfFile: File): List<ReaderTocItem> = withContext(Dispatchers.IO) {
        val result = mutableListOf<ReaderTocItem>()
        runCatching {
            PDDocument.load(pdfFile).use { doc ->
                val outline = doc.documentCatalog?.documentOutline ?: return@use
                collectOutline(doc, outline.firstChild, 0, result)
            }
        }
        result
    }

    private fun collectOutline(
        doc: PDDocument,
        firstItem: PDOutlineItem?,
        depth: Int,
        out: MutableList<ReaderTocItem>
    ) {
        var current = firstItem
        while (current != null) {
            val title = current.title?.trim().orEmpty()
            val page = runCatching { current.findDestinationPage(doc) }.getOrNull()
            val pageIdx = if (page != null) doc.pages.indexOf(page).coerceAtLeast(0) else 0
            if (title.isNotEmpty()) {
                out.add(ReaderTocItem(title = title, depth = depth, pdfPageIndex = pageIdx))
            }
            if (current.firstChild != null) {
                collectOutline(doc, current.firstChild, depth + 1, out)
            }
            current = current.nextSibling
        }
    }

    suspend fun searchText(pdfFile: File, query: String, maxHits: Int = 80): PdfSearchResult =
        withContext(Dispatchers.IO) {
            val kw = query.trim()
            if (kw.isEmpty()) return@withContext PdfSearchResult(emptyList(), false)

            val hits = mutableListOf<ReaderSearchHit>()
            var totalExtractedChars = 0

            runCatching {
                PDDocument.load(pdfFile).use { doc ->
                    val stripper = PDFTextStripper()
                    val totalPages = doc.numberOfPages
                    for (p in 1..totalPages) {
                        stripper.startPage = p
                        stripper.endPage = p
                        val raw = stripper.getText(doc) ?: ""
                        val clean = raw.replace(Regex("\\s+"), " ").trim()
                        totalExtractedChars += clean.length

                        var startIdx = 0
                        while (hits.size < maxHits) {
                            val matchIdx = clean.indexOf(kw, startIndex = startIdx, ignoreCase = true)
                            if (matchIdx < 0) break
                            val snipStart = max(0, matchIdx - 24)
                            val snipEnd = min(clean.length, matchIdx + kw.length + 36)
                            val snippet = clean.substring(snipStart, snipEnd)
                            hits.add(
                                ReaderSearchHit(
                                    chapterTitle = "第 $p 页",
                                    snippet = snippet,
                                    pdfPageIndex = p - 1
                                )
                            )
                            startIdx = matchIdx + kw.length
                        }
                    }
                }
            }
            PdfSearchResult(hits = hits, isScannedPdf = totalExtractedChars < 30)
        }
}

@Composable
fun PdfReaderCanvas(
    controller: PdfBitmapController,
    currentPage: Int,
    pageCount: Int,
    theme: ReaderThemeId,
    autoCrop: Boolean,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onToggleOverlay: () -> Unit
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var rendering by remember { mutableStateOf(true) }
    var scale by remember(currentPage) { mutableFloatStateOf(1f) }
    var offsetX by remember(currentPage) { mutableFloatStateOf(0f) }
    var offsetY by remember(currentPage) { mutableFloatStateOf(0f) }

    LaunchedEffect(currentPage, autoCrop, pageCount) {
        if (pageCount <= 0) return@LaunchedEffect
        rendering = true
        val prev = bitmap
        bitmap = controller.renderPage(currentPage, targetWidthPx = 1440, autoCropMargins = autoCrop)
        rendering = false
        if (prev != null && prev !== bitmap) {
            // Compose 会在重组后切至新图，保持安全释放
        }
    }

    // 夜间模式使用反色柔和滤镜，保护眼睛
    val nightFilter = remember(theme.isDark) {
        if (!theme.isDark) null
        else ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -0.88f, 0f, 0f, 0f, 230f,
                    0f, -0.88f, 0f, 0f, 230f,
                    0f, 0f, -0.88f, 0f, 230f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(theme.bgHex))
            .pointerInput(currentPage, pageCount) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.2f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2.0f
                        }
                    },
                    onTap = { pos ->
                        val ratio = pos.x / size.width.coerceAtLeast(1)
                        when {
                            ratio < 0.28f -> onPrevPage()
                            ratio > 0.72f -> onNextPage()
                            else -> onToggleOverlay()
                        }
                    }
                )
            }
            .pointerInput(currentPage) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val newScale = (scale * zoom).coerceIn(1f, 4f)
                    scale = newScale
                    if (newScale > 1.02f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val currentBmp = bitmap
        if (currentBmp != null) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = "PDF 第 ${currentPage + 1} 页",
                contentScale = ContentScale.Fit,
                colorFilter = nightFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (autoCrop) 4.dp else 0.dp)
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            )
        } else if (rendering) {
            CircularProgressIndicator(color = Color(theme.textHex))
        } else {
            Text("无法渲染该 PDF 页面", color = Color(theme.textHex))
        }
    }
}
