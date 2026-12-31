package com.homeread.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.homeread.app.data.local.CachedBookEntity
import com.homeread.app.data.remote.ApiClient
import com.homeread.app.data.remote.BookDetailDto
import com.homeread.app.data.repository.LibraryRepository
import com.homeread.app.ui.theme.formatFileSize
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookDetailScreen(
    bookId: Long,
    serverUrl: String,
    apiClient: ApiClient,
    libraryRepository: LibraryRepository,
    onBack: () -> Unit,
    onOpenReader: (CachedBookEntity) -> Unit
) {
    val scope = rememberCoroutineScope()
    var detail by remember { mutableStateOf<BookDetailDto?>(null) }
    var cached by remember { mutableStateOf<CachedBookEntity?>(null) }
    var loading by remember { mutableStateOf(true) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusTip by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(bookId) {
        loading = true
        cached = libraryRepository.getCachedBook(bookId)
        libraryRepository.getBookDetail(bookId).onSuccess { detail = it }
            .onFailure { statusTip = it.message }
        loading = false
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("书籍详情") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { padding ->
        if (loading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (detail == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text(statusTip ?: "书籍详情加载失败")
            }
        } else {
            val d = detail!!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row {
                    AsyncImage(
                        model = apiClient.buildCoverUrl(serverUrl, d.id),
                        contentDescription = d.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .width(108.dp)
                            .height(152.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                    )
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(d.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        if (!d.author.isNullOrBlank()) {
                            Text("作者：${d.author}", style = MaterialTheme.typography.bodyMedium)
                        }
                        if (!d.categoryName.isNullOrBlank()) {
                            Text("分类：${d.categoryName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${d.targetFormat} · ${formatFileSize(d.fileSize)}" +
                                if (d.pageCount > 0) " · ${d.pageCount}${if (d.targetFormat == "PDF") "页" else "章"}" else "",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (d.progressPercent > 0.0) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "上次阅读进度：${String.format("%.1f", d.progressPercent)}%",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                if (downloading) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Text("断点续传离线缓存中 ${(progress * 100).toInt()}% ...", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                }

                Button(
                    enabled = !downloading,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    onClick = {
                        downloading = true
                        progress = 0f
                        statusTip = null
                        scope.launch {
                            val res = libraryRepository.ensureBookDownloaded(
                                bookId = d.id,
                                bookUuid = d.bookUuid,
                                title = d.title,
                                author = d.author ?: "",
                                targetFormat = d.targetFormat,
                                fileSize = d.fileSize,
                                onProgress = { progress = it }
                            )
                            downloading = false
                            res.onSuccess {
                                cached = it
                                onOpenReader(it)
                            }.onFailure {
                                statusTip = it.message ?: "下载失败"
                            }
                        }
                    }
                ) {
                    val hasLocal = cached?.localFilePath != null && java.io.File(cached!!.localFilePath!!).exists()
                    Text(if (hasLocal) "立即开始阅读（已离线缓存）" else "下载并开始阅读")
                }

                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                libraryRepository.updateShelfStatus(d.id, "WANT")
                                statusTip = "已加入个人书架「想读」"
                            }
                        }
                    ) { Text("加入想读") }

                    if (cached?.localFilePath != null) {
                        OutlinedButton(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                scope.launch {
                                    val freed = libraryRepository.reclaimLocalCache(d.id)
                                    cached = libraryRepository.getCachedBook(d.id)
                                    statusTip = "已清理本地离线文件，释放 ${formatFileSize(freed)}"
                                }
                            }
                        ) { Text("清理本地缓存") }
                    }
                }

                if (statusTip != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(statusTip!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }

                Spacer(Modifier.height(22.dp))
                Text("内容简介", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = d.description?.takeIf { it.isNotBlank() } ?: "暂无简介",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
