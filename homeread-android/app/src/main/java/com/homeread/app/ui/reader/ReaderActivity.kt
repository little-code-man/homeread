package com.homeread.app.ui.reader

import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.lifecycleScope
import com.homeread.app.HomeReadApp
import com.homeread.app.data.prefs.ReaderSettings
import com.homeread.app.data.remote.BookmarkDto
import com.homeread.app.ui.theme.HomeReadTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.positions
import org.readium.r2.shared.publication.services.search.SearchService
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/**
 * 沉浸式多格式阅读器 Activity：
 * - EPUB 3：托管 Readium Kotlin Toolkit 3.1.2 EpubNavigatorFragment，支持完整排版、精确 Locator、书内全文搜索；
 * - PDF：托管原生 PdfRenderer（自动切白边 + 夜间护眼反色）与 PDFBox-Android 目录/全文搜索；
 * - 通用增强：Android 音量键翻页、独立亮度、防息屏、静默防抖云同步进度与书签。
 */
class ReaderActivity : FragmentActivity() {

    companion object {
        const val EXTRA_BOOK_ID = "extra_book_id"
        const val EXTRA_BOOK_TITLE = "extra_book_title"
        const val EXTRA_TARGET_FORMAT = "extra_target_format"
        const val EXTRA_LOCAL_FILE_PATH = "extra_local_file_path"
        private const val EPUB_FRAGMENT_TAG = "homeread_epub_navigator"
    }

    private lateinit var app: HomeReadApp
    private var bookId: Long = 0L
    private var bookTitle: String = ""
    private var isPdf: Boolean = false
    private lateinit var bookFile: File

    // Readium EPUB 对象
    private var epubPublication: Publication? = null
    private var epubNavigator: EpubNavigatorFragment? = null
    private var currentEpubLocator: Locator? = null

    // PDF 渲染器
    private var pdfController: PdfBitmapController? = null

    // 响应式 UI 状态
    private val showChromeState = mutableStateOf(false)
    private val activePanelState = mutableStateOf(ActiveReaderPanel.NONE)
    private val settingsState = mutableStateOf(ReaderSettings())
    private val chapterTitleState = mutableStateOf("")
    private val progressPercentState = mutableDoubleStateOf(0.0)
    private val pdfCurrentPageState = mutableIntStateOf(0)
    private val pdfTotalPagesState = mutableIntStateOf(0)
    private val tocItemsState = mutableStateOf<List<ReaderTocItem>>(emptyList())
    private val bookmarksState = mutableStateOf<List<BookmarkDto>>(emptyList())
    private val searchQueryState = mutableStateOf("")
    private val searchingState = mutableStateOf(false)
    private val searchHitsState = mutableStateOf<List<ReaderSearchHit>>(emptyList())
    private val searchTipState = mutableStateOf<String?>(null)
    private val batteryState = mutableIntStateOf(100)

    private var syncDebounceJob: Job? = null
    private val epubContainerId = View.generateViewId()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as HomeReadApp

        bookId = intent.getLongExtra(EXTRA_BOOK_ID, 0L)
        bookTitle = intent.getStringExtra(EXTRA_BOOK_TITLE).orEmpty()
        isPdf = intent.getStringExtra(EXTRA_TARGET_FORMAT).equals("PDF", ignoreCase = true)
        val localPath = intent.getStringExtra(EXTRA_LOCAL_FILE_PATH)

        if (bookId <= 0L || localPath.isNullOrBlank() || !File(localPath).exists()) {
            Toast.makeText(this, "本地电子书文件不存在，请重新缓存", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        bookFile = File(localPath)
        batteryState.intValue = readBatteryLevel()

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setImmersiveBars(hidden = true)

        // 构建根容器：底层 FragmentContainerView（供 Readium EPUB 渲染）+ 顶层 ComposeView（PDF 画布 + 通用阅读浮层）
        val rootLayout = FrameLayout(this)
        if (!isPdf) {
            val fragmentContainer = FragmentContainerView(this).apply {
                id = epubContainerId
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            rootLayout.addView(fragmentContainer)
        }

        val composeOverlay = ComposeView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                val settings by settingsState
                val systemDark = isSystemInDarkMode()
                val theme = settings.resolvedTheme(systemDark)
                val showChrome by showChromeState

                LaunchedEffect(showChrome) {
                    setImmersiveBars(hidden = !showChrome)
                }

                HomeReadTheme(darkTheme = theme.isDark) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // PDF 模式下由 Compose 承载高清切白边画布
                        if (isPdf && pdfController != null) {
                            PdfReaderCanvas(
                                controller = pdfController!!,
                                currentPage = pdfCurrentPageState.intValue,
                                pageCount = pdfTotalPagesState.intValue,
                                theme = theme,
                                autoCrop = settings.pdfAutoCrop,
                                onPrevPage = { turnPdfPage(-1) },
                                onNextPage = { turnPdfPage(+1) },
                                onToggleOverlay = { showChromeState.value = !showChromeState.value }
                            )
                        }

                        // 沉浸式精简底栏（章节 + 进度 + 时间 + 电量）
                        if (!showChrome) {
                            ImmersiveStatusFooter(
                                chapterTitle = chapterTitleState.value.ifBlank { bookTitle },
                                progressPercent = progressPercentState.doubleValue,
                                batteryPercent = batteryState.intValue,
                                theme = theme,
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )
                        }

                        // 顶部/底部工具栏 & 目录/书签/全文搜索/排版设置抽屉
                        ReaderChromeOverlays(
                            bookTitle = bookTitle,
                            isPdf = isPdf,
                            showChrome = showChrome,
                            activePanel = activePanelState.value,
                            chapterTitle = chapterTitleState.value,
                            progressPercent = progressPercentState.doubleValue,
                            pdfCurrentPage = pdfCurrentPageState.intValue,
                            pdfTotalPages = pdfTotalPagesState.intValue,
                            settings = settings,
                            tocItems = tocItemsState.value,
                            bookmarks = bookmarksState.value,
                            searchQuery = searchQueryState.value,
                            searching = searchingState.value,
                            searchResults = searchHitsState.value,
                            searchTip = searchTipState.value,
                            onCloseChrome = { showChromeState.value = false },
                            onBack = { finish() },
                            onOpenPanel = { panel -> activePanelState.value = panel },
                            onAddBookmark = { note -> saveCurrentBookmark(note) },
                            onDeleteBookmark = { id -> removeBookmark(id) },
                            onJumpBookmark = { bm -> jumpToBookmark(bm) },
                            onJumpToc = { toc -> jumpToToc(toc) },
                            onRunSearch = { q -> performInBookSearch(q) },
                            onJumpSearchHit = { hit -> jumpToSearchHit(hit) },
                            onSeekPercent = { pct -> seekEpubPercent(pct) },
                            onSeekPdfPage = { pageIdx -> setPdfPage(pageIdx) },
                            onUpdateSettings = { updated -> applyAndPersistSettings(updated) },
                            onMarkFinished = {
                                lifecycleScope.launch {
                                    app.libraryRepository.updateShelfStatus(bookId, "FINISHED")
                                    Toast.makeText(this@ReaderActivity, "已标记为「已读完」", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }
        }
        rootLayout.addView(composeOverlay)
        setContentView(rootLayout)

        lifecycleScope.launch {
            val loadedSettings = app.prefs.getReaderSettingsSnapshot()
            settingsState.value = loadedSettings
            applyWindowHardwareSettings(loadedSettings)
            bookmarksState.value = app.libraryRepository.listBookmarks(bookId)

            val savedProgress = app.libraryRepository.fetchLatestProgress(bookId)
            if (isPdf) {
                initPdfReader(savedProgress?.pageNumber ?: 0)
            } else {
                initEpubReader(savedProgress?.locatorJson, loadedSettings)
            }
        }
    }

    private suspend fun initEpubReader(savedLocatorJson: String?, settings: ReaderSettings) {
        val httpClient = DefaultHttpClient()
        val assetRetriever = AssetRetriever(contentResolver, httpClient)
        val opener = PublicationOpener(
            publicationParser = DefaultPublicationParser(
                context = applicationContext,
                httpClient = httpClient,
                assetRetriever = assetRetriever,
                pdfFactory = null
            )
        )

        val asset = when (val assetResult = assetRetriever.retrieve(bookFile)) {
            is Try.Success -> assetResult.value
            is Try.Failure -> {
                Toast.makeText(this, "无法读取 EPUB 文件，请重新下载", Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }
        val publication = when (val openResult = opener.open(asset, allowUserInteraction = false)) {
            is Try.Success -> openResult.value
            is Try.Failure -> {
                Toast.makeText(this, "EPUB 解析失败", Toast.LENGTH_LONG).show()
                finish()
                return
            }
        }
        epubPublication = publication

        // 提取多级目录树
        val flatToc = mutableListOf<ReaderTocItem>()
        flattenLinks(publication.tableOfContents, 0, flatToc)
        tocItemsState.value = flatToc

        // 恢复云端/本地精确 Locator
        val initialLocator = savedLocatorJson
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Locator.fromJSON(JSONObject(it)) }.getOrNull() }

        val factory = EpubNavigatorFactory(publication)
        supportFragmentManager.fragmentFactory = factory.createFragmentFactory(
            initialLocator = initialLocator,
            initialPreferences = toReadiumPreferences(settings)
        )

        supportFragmentManager.commitNow {
            replace(epubContainerId, EpubNavigatorFragment::class.java, null, EPUB_FRAGMENT_TAG)
        }

        val navigator = supportFragmentManager.findFragmentByTag(EPUB_FRAGMENT_TAG) as? EpubNavigatorFragment
        epubNavigator = navigator
        if (navigator != null) {
            // 左右 25% 边缘轻点翻页，中间 50% 轻点唤出/隐藏阅读菜单
            navigator.addInputListener(object : InputListener {
                override fun onTap(event: TapEvent): Boolean {
                    val width = (navigator.view?.width ?: resources.displayMetrics.widthPixels).coerceAtLeast(1)
                    val ratio = event.point.x / width.toFloat()
                    when {
                        !showChromeState.value && ratio < 0.25f -> navigator.goBackward(animated = true)
                        !showChromeState.value && ratio > 0.75f -> navigator.goForward(animated = true)
                        else -> showChromeState.value = !showChromeState.value
                    }
                    return true
                }
            })

            lifecycleScope.launch {
                navigator.currentLocator.collectLatest { locator ->
                    currentEpubLocator = locator
                    chapterTitleState.value = locator.title ?: bookTitle
                    val pct = (locator.locations.totalProgression ?: locator.locations.progression ?: 0.0) * 100.0
                    progressPercentState.doubleValue = pct
                    batteryState.intValue = readBatteryLevel()
                    scheduleDebouncedSync()
                }
            }
        }
    }

    private suspend fun initPdfReader(initialPage: Int) {
        val controller = PdfBitmapController(bookFile)
        pdfController = controller
        val total = controller.open()
        pdfTotalPagesState.intValue = total
        val clamped = initialPage.coerceIn(0, (total - 1).coerceAtLeast(0))
        setPdfPage(clamped)
        tocItemsState.value = PdfMetadataHelper.extractOutline(bookFile)
    }

    private fun flattenLinks(links: List<Link>, depth: Int, out: MutableList<ReaderTocItem>) {
        for (link in links) {
            val title = link.title?.trim().takeIf { !it.isNullOrBlank() } ?: link.href.toString()
            out.add(ReaderTocItem(title = title, depth = depth, epubLink = link))
            if (link.children.isNotEmpty()) {
                flattenLinks(link.children, depth + 1, out)
            }
        }
    }

    private fun toReadiumPreferences(settings: ReaderSettings): EpubPreferences {
        val theme = settings.resolvedTheme(isSystemInDarkMode())
        val fontFamily = when (settings.fontFamily) {
            "SERIF" -> FontFamily.SERIF
            "SANS_SERIF" -> FontFamily.SANS_SERIF
            "CURSIVE" -> FontFamily("cursive")
            else -> null
        }
        val textAlign = if (settings.textAlign == "JUSTIFY") TextAlign.JUSTIFY else TextAlign.START

        return EpubPreferences(
            backgroundColor = Color(theme.bgHex.toInt()),
            textColor = Color(theme.textHex.toInt()),
            fontFamily = fontFamily,
            fontSize = settings.fontSize,
            lineHeight = settings.lineHeight,
            pageMargins = settings.pageMargins,
            paragraphSpacing = settings.paragraphSpacing,
            textAlign = textAlign,
            scroll = settings.scrollMode,
            publisherStyles = false
        )
    }

    private fun applyAndPersistSettings(updated: ReaderSettings) {
        settingsState.value = updated
        applyWindowHardwareSettings(updated)
        epubNavigator?.submitPreferences(toReadiumPreferences(updated))
        lifecycleScope.launch {
            app.libraryRepository.saveAndSyncReaderSettings(updated)
        }
    }

    private fun applyWindowHardwareSettings(settings: ReaderSettings) {
        val lp = window.attributes
        lp.screenBrightness = if (settings.brightness < 0f) {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        } else {
            settings.brightness.coerceIn(0.05f, 1.0f)
        }
        window.attributes = lp

        if (settings.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /**
     * 拦截 Android 物理音量键实现单手躺读翻页（EPUB 与 PDF 均生效）。
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (settingsState.value.volumeKeyPaging && activePanelState.value == ActiveReaderPanel.NONE) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    if (isPdf) turnPdfPage(+1) else epubNavigator?.goForward(animated = true)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    if (isPdf) turnPdfPage(-1) else epubNavigator?.goBackward(animated = true)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun turnPdfPage(delta: Int) {
        val total = pdfTotalPagesState.intValue
        if (total <= 0) return
        val next = (pdfCurrentPageState.intValue + delta).coerceIn(0, total - 1)
        if (next != pdfCurrentPageState.intValue) {
            setPdfPage(next)
        }
    }

    private fun setPdfPage(pageIndex: Int) {
        val total = pdfTotalPagesState.intValue
        if (total <= 0) return
        val clamped = pageIndex.coerceIn(0, total - 1)
        pdfCurrentPageState.intValue = clamped
        chapterTitleState.value = "第 ${clamped + 1} / $total 页"
        progressPercentState.doubleValue = ((clamped + 1).toDouble() / total.toDouble()) * 100.0
        batteryState.intValue = readBatteryLevel()
        scheduleDebouncedSync()
    }

    private fun seekEpubPercent(percent: Float) {
        val pub = epubPublication ?: return
        val nav = epubNavigator ?: return
        val target = (percent / 100.0).coerceIn(0.0, 0.999)
        lifecycleScope.launch {
            val positions = pub.positions()
            if (positions.isNotEmpty()) {
                val idx = (target * (positions.size - 1)).toInt().coerceIn(0, positions.size - 1)
                nav.go(positions[idx], animated = false)
            }
        }
    }

    private fun jumpToToc(item: ReaderTocItem) {
        if (isPdf) {
            setPdfPage(item.pdfPageIndex)
        } else {
            item.epubLink?.let { link ->
                epubNavigator?.go(link, animated = true)
            }
        }
    }

    private fun performInBookSearch(query: String) {
        searchQueryState.value = query
        searchingState.value = true
        searchHitsState.value = emptyList()
        searchTipState.value = null

        lifecycleScope.launch {
            if (isPdf) {
                val result = PdfMetadataHelper.searchText(bookFile, query)
                searchingState.value = false
                if (result.isScannedPdf) {
                    searchTipState.value = "检测到本书为纯扫描图片版 PDF，暂不支持文字搜索"
                } else if (result.hits.isEmpty()) {
                    searchTipState.value = "未在书中检索到「$query」"
                } else {
                    searchHitsState.value = result.hits
                }
            } else {
                val pub = epubPublication
                val service = pub?.findService(SearchService::class)
                if (service == null) {
                    searchingState.value = false
                    searchTipState.value = "本书暂不支持全文检索"
                    return@launch
                }
                val hits = mutableListOf<ReaderSearchHit>()
                val iterator = service.search(query)
                try {
                    while (hits.size < 100) {
                        val pageResult = iterator.next()
                        val page = when (pageResult) {
                            is Try.Success -> pageResult.value
                            is Try.Failure -> null
                        } ?: break
                        for (loc in page.locators) {
                            if (hits.size >= 100) break
                            val snippet = listOfNotNull(
                                loc.text.before?.takeLast(24),
                                loc.text.highlight,
                                loc.text.after?.take(36)
                            ).joinToString("")
                            hits.add(
                                ReaderSearchHit(
                                    chapterTitle = loc.title ?: "正文章节",
                                    snippet = snippet.ifBlank { query },
                                    epubLocator = loc
                                )
                            )
                        }
                    }
                } finally {
                    iterator.close()
                }
                searchingState.value = false
                if (hits.isEmpty()) {
                    searchTipState.value = "未在书中检索到「$query」"
                } else {
                    searchHitsState.value = hits
                }
            }
        }
    }

    private fun jumpToSearchHit(hit: ReaderSearchHit) {
        if (isPdf) {
            setPdfPage(hit.pdfPageIndex)
        } else {
            hit.epubLocator?.let { loc ->
                epubNavigator?.go(loc, animated = true)
            }
        }
    }

    private fun saveCurrentBookmark(note: String) {
        val locatorJson = buildCurrentLocatorJson() ?: return
        lifecycleScope.launch {
            app.libraryRepository.addBookmark(
                bookId = bookId,
                locatorJson = locatorJson,
                chapterTitle = chapterTitleState.value.ifBlank { bookTitle },
                progressPercent = progressPercentState.doubleValue,
                note = note
            ).onSuccess {
                bookmarksState.value = app.libraryRepository.listBookmarks(bookId)
                Toast.makeText(this@ReaderActivity, "书签已保存并同步", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(this@ReaderActivity, it.message ?: "书签保存失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun removeBookmark(bookmarkId: Long) {
        lifecycleScope.launch {
            app.libraryRepository.deleteBookmark(bookmarkId)
            bookmarksState.value = bookmarksState.value.filterNot { it.id == bookmarkId }
        }
    }

    private fun jumpToBookmark(bm: BookmarkDto) {
        if (isPdf) {
            val page = runCatching { JSONObject(bm.locatorJson).optInt("page", 0) }.getOrDefault(0)
            setPdfPage(page)
        } else {
            val loc = runCatching { Locator.fromJSON(JSONObject(bm.locatorJson)) }.getOrNull()
            if (loc != null) {
                epubNavigator?.go(loc, animated = true)
            }
        }
    }

    private fun buildCurrentLocatorJson(): String? {
        return if (isPdf) {
            JSONObject().put("page", pdfCurrentPageState.intValue).toString()
        } else {
            currentEpubLocator?.toJSON()?.toString()
        }
    }

    private fun scheduleDebouncedSync() {
        syncDebounceJob?.cancel()
        syncDebounceJob = lifecycleScope.launch {
            delay(2500)
            syncNow()
        }
    }

    private suspend fun syncNow() {
        val locatorJson = buildCurrentLocatorJson() ?: return
        app.libraryRepository.saveProgress(
            bookId = bookId,
            locatorJson = locatorJson,
            chapterTitle = chapterTitleState.value.ifBlank { bookTitle },
            progressPercent = progressPercentState.doubleValue,
            pageNumber = if (isPdf) pdfCurrentPageState.intValue else 0
        )
    }

    override fun onPause() {
        super.onPause()
        syncDebounceJob?.cancel()
        lifecycleScope.launch { syncNow() }
    }

    override fun onDestroy() {
        val controllerToClose = pdfController
        pdfController = null
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            controllerToClose?.close()
        }
        epubPublication?.close()
        super.onDestroy()
    }

    private fun isSystemInDarkMode(): Boolean {
        val mode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mode == Configuration.UI_MODE_NIGHT_YES
    }

    private fun setImmersiveBars(hidden: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hidden) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun readBatteryLevel(): Int {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) (level * 100) / scale else 100
    }
}
