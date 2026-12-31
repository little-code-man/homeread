package com.homeread.app.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.homeread.app.data.prefs.ReaderSettings
import com.homeread.app.data.prefs.ReaderThemeId
import com.homeread.app.data.remote.BookmarkDto
import org.readium.r2.shared.publication.Link
import org.readium.r2.shared.publication.Locator
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ReaderTocItem(
    val title: String,
    val depth: Int = 0,
    val epubLink: Link? = null,
    val pdfPageIndex: Int = 0
)

data class ReaderSearchHit(
    val chapterTitle: String,
    val snippet: String,
    val epubLocator: Locator? = null,
    val pdfPageIndex: Int = 0
)

enum class ActiveReaderPanel {
    NONE, TOC, BOOKMARKS, SEARCH, SETTINGS
}

/**
 * 沉浸式阅读页眉/页脚精简状态栏（不遮挡正文视线，显示章节、进度、时间、电量）。
 */
@Composable
fun ImmersiveStatusFooter(
    chapterTitle: String,
    progressPercent: Double,
    batteryPercent: Int,
    theme: ReaderThemeId,
    modifier: Modifier = Modifier
) {
    val timeText = remember(progressPercent, batteryPercent) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }
    val textColor = Color(theme.textHex).copy(alpha = 0.55f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = chapterTitle,
            color = textColor,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = "${String.format("%.1f", progressPercent)}% · $timeText · ${batteryPercent}%",
            color = textColor,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderChromeOverlays(
    bookTitle: String,
    isPdf: Boolean,
    showChrome: Boolean,
    activePanel: ActiveReaderPanel,
    chapterTitle: String,
    progressPercent: Double,
    pdfCurrentPage: Int,
    pdfTotalPages: Int,
    settings: ReaderSettings,
    tocItems: List<ReaderTocItem>,
    bookmarks: List<BookmarkDto>,
    searchQuery: String,
    searching: Boolean,
    searchResults: List<ReaderSearchHit>,
    searchTip: String?,
    onCloseChrome: () -> Unit,
    onBack: () -> Unit,
    onOpenPanel: (ActiveReaderPanel) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onJumpBookmark: (BookmarkDto) -> Unit,
    onJumpToc: (ReaderTocItem) -> Unit,
    onRunSearch: (String) -> Unit,
    onJumpSearchHit: (ReaderSearchHit) -> Unit,
    onSeekPercent: (Float) -> Unit,
    onSeekPdfPage: (Int) -> Unit,
    onUpdateSettings: (ReaderSettings) -> Unit,
    onMarkFinished: () -> Unit
) {
    var showAddBookmarkDialog by remember { mutableStateOf(false) }

    // 顶部与底部工具栏
    if (showChrome) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 顶部栏
            TopAppBar(
                title = {
                    Text(bookTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { onOpenPanel(ActiveReaderPanel.SEARCH) }) {
                        Icon(Icons.Default.Search, contentDescription = "书内全文搜索")
                    }
                    IconButton(onClick = { showAddBookmarkDialog = true }) {
                        Icon(Icons.Default.BookmarkAdd, contentDescription = "添加书签")
                    }
                    IconButton(onClick = onMarkFinished) {
                        Icon(Icons.Default.CheckCircleOutline, contentDescription = "标记已读完")
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // 底部控制栏
            Surface(
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = if (isPdf && pdfTotalPages > 0)
                            "第 ${pdfCurrentPage + 1} / $pdfTotalPages 页 (${String.format("%.1f", progressPercent)}%)"
                        else
                            "${chapterTitle.ifBlank { bookTitle }} · ${String.format("%.1f", progressPercent)}%",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (isPdf && pdfTotalPages > 1) {
                        var sliderPage by remember(pdfCurrentPage) { mutableFloatStateOf(pdfCurrentPage.toFloat()) }
                        Slider(
                            value = sliderPage,
                            onValueChange = { sliderPage = it },
                            valueRange = 0f..(pdfTotalPages - 1).toFloat(),
                            onValueChangeFinished = { onSeekPdfPage(sliderPage.toInt()) }
                        )
                    } else {
                        var sliderPct by remember(progressPercent) { mutableFloatStateOf(progressPercent.toFloat()) }
                        Slider(
                            value = sliderPct,
                            onValueChange = { sliderPct = it },
                            valueRange = 0f..100f,
                            onValueChangeFinished = { onSeekPercent(sliderPct) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround
                    ) {
                        ChromeActionBtn(Icons.Default.FormatListBulleted, "目录") { onOpenPanel(ActiveReaderPanel.TOC) }
                        ChromeActionBtn(Icons.Default.Bookmarks, "书签") { onOpenPanel(ActiveReaderPanel.BOOKMARKS) }
                        ChromeActionBtn(Icons.Default.Search, "搜书") { onOpenPanel(ActiveReaderPanel.SEARCH) }
                        ChromeActionBtn(Icons.Default.Tune, "排版") { onOpenPanel(ActiveReaderPanel.SETTINGS) }
                    }
                }
            }
        }
    }

    // 弹出面板（目录 / 书签 / 全文搜索 / 排版设置）
    if (activePanel != ActiveReaderPanel.NONE) {
        ModalBottomSheet(
            onDismissRequest = { onOpenPanel(ActiveReaderPanel.NONE) }
        ) {
            when (activePanel) {
                ActiveReaderPanel.TOC -> TocPanel(
                    items = tocItems,
                    onSelect = {
                        onOpenPanel(ActiveReaderPanel.NONE)
                        onCloseChrome()
                        onJumpToc(it)
                    }
                )
                ActiveReaderPanel.BOOKMARKS -> BookmarksPanel(
                    bookmarks = bookmarks,
                    onJump = {
                        onOpenPanel(ActiveReaderPanel.NONE)
                        onCloseChrome()
                        onJumpBookmark(it)
                    },
                    onDelete = onDeleteBookmark
                )
                ActiveReaderPanel.SEARCH -> FullTextSearchPanel(
                    initialQuery = searchQuery,
                    searching = searching,
                    hits = searchResults,
                    tip = searchTip,
                    onSearch = onRunSearch,
                    onSelectHit = {
                        onOpenPanel(ActiveReaderPanel.NONE)
                        onCloseChrome()
                        onJumpSearchHit(it)
                    }
                )
                ActiveReaderPanel.SETTINGS -> TypographySettingsPanel(
                    isPdf = isPdf,
                    settings = settings,
                    onChange = onUpdateSettings
                )
                ActiveReaderPanel.NONE -> Unit
            }
        }
    }

    // 添加书签备注弹窗
    if (showAddBookmarkDialog) {
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddBookmarkDialog = false },
            title = { Text("添加书签") },
            text = {
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("书签备注（可选）") },
                    placeholder = { Text(chapterTitle.ifBlank { "当前阅读位置" }) },
                    singleLine = false,
                    maxLines = 3
                )
            },
            confirmButton = {
                Button(onClick = {
                    showAddBookmarkDialog = false
                    onAddBookmark(note.trim())
                }) { Text("保存书签") }
            },
            dismissButton = {
                TextButton(onClick = { showAddBookmarkDialog = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun ChromeActionBtn(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TocPanel(
    items: List<ReaderTocItem>,
    onSelect: (ReaderTocItem) -> Unit
) {
    var reversed by remember { mutableStateOf(false) }
    val display = remember(items, reversed) { if (reversed) items.reversed() else items }

    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp).padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("目录 (${items.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            TextButton(onClick = { reversed = !reversed }) {
                Text(if (reversed) "切换正序" else "切换倒序")
            }
        }
        HorizontalDivider()
        if (display.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("本书暂无目录大纲", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(display) { item ->
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(item) }
                            .padding(
                                start = (8 + item.depth * 16).dp,
                                end = 8.dp,
                                top = 12.dp,
                                bottom = 12.dp
                            )
                    )
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun BookmarksPanel(
    bookmarks: List<BookmarkDto>,
    onJump: (BookmarkDto) -> Unit,
    onDelete: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp).padding(horizontal = 16.dp)) {
        Text("我的书签 (${bookmarks.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        HorizontalDivider()
        if (bookmarks.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                Text("还没有添加书签，点击右上角书签图标即可标记", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                items(bookmarks, key = { it.id }) { bm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJump(bm) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = bm.chapterTitle?.ifBlank { "书签位置" } ?: "书签位置",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (!bm.note.isNullOrBlank()) {
                                Text(bm.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "进度 ${String.format("%.1f", bm.progressPercent)}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(onClick = { onDelete(bm.id) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "删除书签")
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}

@Composable
private fun FullTextSearchPanel(
    initialQuery: String,
    searching: Boolean,
    hits: List<ReaderSearchHit>,
    tip: String?,
    onSearch: (String) -> Unit,
    onSelectHit: (ReaderSearchHit) -> Unit
) {
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }

    Column(modifier = Modifier.fillMaxWidth().heightIn(max = 540.dp).padding(horizontal = 16.dp)) {
        Text("书内全文搜索", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("输入关键词检索整本书") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(enabled = !searching && query.isNotBlank(), onClick = { onSearch(query) }) {
                Text("搜索")
            }
        }
        Spacer(Modifier.height(10.dp))
        if (searching) {
            Box(Modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (tip != null) {
            Text(tip, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
        } else if (hits.isNotEmpty()) {
            Text("找到 ${hits.size} 处匹配", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(hits) { hit ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectHit(hit) }
                            .padding(vertical = 10.dp)
                    ) {
                        Text(hit.chapterTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text(hit.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun TypographySettingsPanel(
    isPdf: Boolean,
    settings: ReaderSettings,
    onChange: (ReaderSettings) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("阅读主题与排版设置", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

        // 5 套精选护眼主题
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            ReaderThemeId.entries.forEach { theme ->
                val selected = settings.themeId == theme.name
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(theme.bgHex))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Gray,
                                shape = CircleShape
                            )
                            .clickable { onChange(settings.copy(themeId = theme.name)) }
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(theme.displayName, style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // 亮度调节
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("亮度", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(48.dp))
            Slider(
                value = if (settings.brightness < 0f) 0.5f else settings.brightness,
                onValueChange = { onChange(settings.copy(brightness = it)) },
                valueRange = 0.05f..1.0f,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onChange(settings.copy(brightness = -1f)) }) {
                Text(if (settings.brightness < 0f) "已跟随" else "跟随系统", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (!isPdf) {
            // EPUB 精细排版控制
            LabeledSlider("字号", "${(settings.fontSize * 100).toInt()}%", settings.fontSize.toFloat(), 0.8f..2.0f) {
                onChange(settings.copy(fontSize = it.toDouble()))
            }
            LabeledSlider("行距", String.format("%.2f", settings.lineHeight), settings.lineHeight.toFloat(), 1.2f..2.2f) {
                onChange(settings.copy(lineHeight = it.toDouble()))
            }
            LabeledSlider("边距", String.format("%.1f", settings.pageMargins), settings.pageMargins.toFloat(), 0.5f..2.0f) {
                onChange(settings.copy(pageMargins = it.toDouble()))
            }

            // 字体选择
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("DEFAULT" to "默认", "SERIF" to "宋体", "SANS_SERIF" to "黑体", "CURSIVE" to "楷体")
                    .forEach { (id, label) ->
                        FilterChip(
                            selected = settings.fontFamily == id,
                            onClick = { onChange(settings.copy(fontFamily = id)) },
                            label = { Text(label) }
                        )
                    }
            }

            // 翻页方式 & 对齐
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = !settings.scrollMode,
                    onClick = { onChange(settings.copy(scrollMode = false)) },
                    label = { Text("左右分页翻页") }
                )
                FilterChip(
                    selected = settings.scrollMode,
                    onClick = { onChange(settings.copy(scrollMode = true)) },
                    label = { Text("上下连续滚动") }
                )
                FilterChip(
                    selected = settings.textAlign == "JUSTIFY",
                    onClick = {
                        onChange(settings.copy(textAlign = if (settings.textAlign == "JUSTIFY") "START" else "JUSTIFY"))
                    },
                    label = { Text(if (settings.textAlign == "JUSTIFY") "两端对齐" else "左对齐") }
                )
            }
        } else {
            // PDF 专属：自动切白边开关
            SettingSwitchRow("自动切白边（放大手机正文显示）", settings.pdfAutoCrop) {
                onChange(settings.copy(pdfAutoCrop = it))
            }
        }

        // Android 硬件阅读增强开关
        SettingSwitchRow("音量键翻页（单手躺读）", settings.volumeKeyPaging) {
            onChange(settings.copy(volumeKeyPaging = it))
        }
        SettingSwitchRow("阅读时保持屏幕常亮", settings.keepScreenOn) {
            onChange(settings.copy(keepScreenOn = it))
        }
        SettingSwitchRow("夜间跟随系统深色模式", settings.followSystemDark) {
            onChange(settings.copy(followSystemDark = it))
        }

        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(44.dp))
        Slider(value = value, onValueChange = onChange, valueRange = range, modifier = Modifier.weight(1f))
        Text(valueText, style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(44.dp))
    }
}

@Composable
private fun SettingSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
