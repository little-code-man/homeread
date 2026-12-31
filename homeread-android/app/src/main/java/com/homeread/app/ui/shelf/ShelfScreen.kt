package com.homeread.app.ui.shelf

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.homeread.app.data.local.CachedBookEntity
import com.homeread.app.data.remote.ApiClient
import com.homeread.app.data.repository.LibraryRepository
import com.homeread.app.ui.theme.formatFileSize
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShelfScreen(
    serverUrl: String,
    apiClient: ApiClient,
    libraryRepository: LibraryRepository,
    onOpenReader: (CachedBookEntity) -> Unit,
    onOpenDetail: (Long) -> Unit,
    onGoLibrary: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val allBooks by libraryRepository.shelfFlow.collectAsState(initial = emptyList())
    var selectedFilter by remember { mutableStateOf("ALL") }
    var refreshing by remember { mutableStateOf(false) }
    var downloadingBookId by remember { mutableStateOf<Long?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var snackbarMessage by remember { mutableStateOf<String?>(null) }
    var menuBook by remember { mutableStateOf<CachedBookEntity?>(null) }

    LaunchedEffect(Unit) {
        refreshing = true
        libraryRepository.refreshShelfAndDetectCloudDeletes()
        refreshing = false
    }

    val cloudDeletedCached = remember(allBooks) {
        allBooks.filter { it.cloudDeleted && it.localFilePath != null }
    }
    val recentBook = remember(allBooks) {
        allBooks.firstOrNull { it.shelfStatus == "READING" } ?: allBooks.firstOrNull()
    }
    val filteredBooks = remember(allBooks, selectedFilter) {
        if (selectedFilter == "ALL") allBooks else allBooks.filter { it.shelfStatus == selectedFilter }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的书架", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(
                        enabled = !refreshing,
                        onClick = {
                            scope.launch {
                                refreshing = true
                                libraryRepository.refreshShelfAndDetectCloudDeletes()
                                refreshing = false
                            }
                        }
                    ) {
                        if (refreshing) {
                            CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "同步书架")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (snackbarMessage != null) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = snackbarMessage!!,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { snackbarMessage = null }) { Text("知道了") }
                    }
                }
            }

            if (allBooks.isEmpty() && !refreshing) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Icons.Default.AutoStories,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("书架空空如也", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "去家庭书库挑一本好书开始阅读吧",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Button(onClick = onGoLibrary) { Text("逛逛家庭书库") }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 云端已下架温和清理提示（空间回收联动）
                    if (cloudDeletedCached.isNotEmpty()) {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.CleaningServices, contentDescription = null)
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "管理员已在云端下架 ${cloudDeletedCached.size} 本已缓存书籍，本地副本仍可读完再清",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = {
                                        scope.launch {
                                            val freed = libraryRepository.reclaimFinishedAndDeletedCaches()
                                            snackbarMessage = "已清理本地缓存，释放 ${formatFileSize(freed)}"
                                        }
                                    }) {
                                        Text("立即清理")
                                    }
                                }
                            }
                        }
                    }

                    // 置顶「继续阅读」快捷卡片
                    if (recentBook != null) {
                        item {
                            ContinueReadingCard(
                                book = recentBook,
                                coverUrl = apiClient.buildCoverUrl(serverUrl, recentBook.bookId),
                                isDownloading = downloadingBookId == recentBook.bookId,
                                progress = downloadProgress,
                                onClick = {
                                    openOrDownloadBook(
                                        book = recentBook,
                                        scope = scope,
                                        libraryRepository = libraryRepository,
                                        onStart = { downloadingBookId = it; downloadProgress = 0f },
                                        onProgress = { downloadProgress = it },
                                        onDone = { downloadingBookId = null; onOpenReader(it) },
                                        onError = { downloadingBookId = null; snackbarMessage = it }
                                    )
                                }
                            )
                        }
                    }

                    // 状态筛选栏
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("ALL" to "全部", "READING" to "在读", "WANT" to "想读", "FINISHED" to "已读完")
                                .forEach { (code, label) ->
                                    FilterChip(
                                        selected = selectedFilter == code,
                                        onClick = { selectedFilter = code },
                                        label = { Text(label) }
                                    )
                                }
                        }
                    }

                    items(filteredBooks, key = { it.bookId }) { book ->
                        ShelfBookRow(
                            book = book,
                            coverUrl = apiClient.buildCoverUrl(serverUrl, book.bookId),
                            isDownloading = downloadingBookId == book.bookId,
                            downloadProgress = downloadProgress,
                            onReadClick = {
                                openOrDownloadBook(
                                    book = book,
                                    scope = scope,
                                    libraryRepository = libraryRepository,
                                    onStart = { downloadingBookId = it; downloadProgress = 0f },
                                    onProgress = { downloadProgress = it },
                                    onDone = { downloadingBookId = null; onOpenReader(it) },
                                    onError = { downloadingBookId = null; snackbarMessage = it }
                                )
                            },
                            onMoreClick = { menuBook = book }
                        )
                    }
                }
            }
        }
    }

    // 书架项快捷操作弹窗
    menuBook?.let { target ->
        AlertDialog(
            onDismissRequest = { menuBook = null },
            title = { Text(target.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (!target.cloudDeleted) {
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                menuBook = null
                                onOpenDetail(target.bookId)
                            }
                        ) { Text("查看书籍详情") }
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            menuBook = null
                            scope.launch {
                                libraryRepository.updateShelfStatus(target.bookId, target.shelfStatus, !target.pinned)
                            }
                        }
                    ) { Text(if (target.pinned) "取消置顶" else "置顶到书架") }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            menuBook = null
                            scope.launch {
                                libraryRepository.updateShelfStatus(target.bookId, "FINISHED")
                                snackbarMessage = "已标记为「已读完」"
                            }
                        }
                    ) { Text("标记为已读完") }
                    if (target.localFilePath != null) {
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                menuBook = null
                                scope.launch {
                                    val freed = libraryRepository.reclaimLocalCache(target.bookId)
                                    snackbarMessage = "已清理本地离线文件，释放 ${formatFileSize(freed)}"
                                }
                            }
                        ) { Text("清理本书本地缓存 (${formatFileSize(target.localFileBytes)})") }
                    }
                    TextButton(
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            menuBook = null
                            scope.launch {
                                libraryRepository.removeFromShelf(target.bookId, deleteLocalFile = true)
                                snackbarMessage = "已移出书架并释放本地缓存"
                            }
                        }
                    ) { Text("移出书架并删除本地缓存") }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuBook = null }) { Text("关闭") }
            }
        )
    }
}

private fun openOrDownloadBook(
    book: CachedBookEntity,
    scope: kotlinx.coroutines.CoroutineScope,
    libraryRepository: LibraryRepository,
    onStart: (Long) -> Unit,
    onProgress: (Float) -> Unit,
    onDone: (CachedBookEntity) -> Unit,
    onError: (String) -> Unit
) {
    if (!book.localFilePath.isNullOrBlank() && java.io.File(book.localFilePath).exists()) {
        onDone(book)
        return
    }
    if (book.cloudDeleted) {
        onError("该书已从云端下架且本地无缓存")
        return
    }
    onStart(book.bookId)
    scope.launch {
        val res = libraryRepository.ensureBookDownloaded(
            bookId = book.bookId,
            bookUuid = book.bookUuid,
            title = book.title,
            author = book.author,
            targetFormat = book.targetFormat,
            fileSize = book.fileSize,
            onProgress = onProgress
        )
        res.onSuccess(onDone)
            .onFailure { onError(it.message ?: "下载电子书失败") }
    }
}

@Composable
private fun ContinueReadingCard(
    book: CachedBookEntity,
    coverUrl: String,
    isDownloading: Boolean,
    progress: Float,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = coverUrl,
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(64.dp)
                    .height(90.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "继续阅读",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (book.chapterTitle.isNotBlank()) {
                    Text(
                        text = book.chapterTitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (isDownloading) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Text("离线缓存中 ${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                } else {
                    LinearProgressIndicator(
                        progress = { (book.progressPercent / 100.0).toFloat().coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "已读 ${String.format("%.1f", book.progressPercent)}% · ${if (book.localFilePath != null) "已离线秒开" else "点击下载阅读"}",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun ShelfBookRow(
    book: CachedBookEntity,
    coverUrl: String,
    isDownloading: Boolean,
    downloadProgress: Float,
    onReadClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onReadClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AsyncImage(
                model = coverUrl,
                contentDescription = book.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .width(52.dp)
                    .height(72.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (book.pinned) {
                        Icon(
                            Icons.Default.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (book.author.isNotBlank()) {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(
                        onClick = onReadClick,
                        label = { Text(book.targetFormat, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier.height(24.dp)
                    )
                    if (book.localFilePath != null) {
                        Text(
                            text = "已离线 · ${formatFileSize(book.localFileBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (book.cloudDeleted) {
                        Text(
                            text = "云端已下架",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (isDownloading) {
                    Spacer(Modifier.height(4.dp))
                    LinearProgressIndicator(progress = { downloadProgress }, modifier = Modifier.fillMaxWidth())
                }
            }
            IconButton(onClick = onMoreClick) {
                Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
            }
        }
    }
}
