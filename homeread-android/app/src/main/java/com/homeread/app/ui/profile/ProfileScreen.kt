package com.homeread.app.ui.profile

import android.content.Intent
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.homeread.app.BuildConfig
import com.homeread.app.data.prefs.AppPreferences
import com.homeread.app.data.prefs.AuthSession
import com.homeread.app.data.remote.AppReleaseDto
import com.homeread.app.data.remote.ReadingHistoryDto
import com.homeread.app.data.repository.AuthRepository
import com.homeread.app.data.repository.LibraryRepository
import com.homeread.app.ui.theme.formatFileSize
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    session: AuthSession,
    prefs: AppPreferences,
    authRepository: AuthRepository,
    libraryRepository: LibraryRepository
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloadedBooks by libraryRepository.downloadedFlow.collectAsState(initial = emptyList())
    val autoCleanFinished by prefs.autoCleanFinishedFlow.collectAsState(initial = false)
    val totalCachedBytes = remember(downloadedBooks) { downloadedBooks.sumOf { it.localFileBytes } }

    var tipMsg by remember { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var historyList by remember { mutableStateOf<List<ReadingHistoryDto>>(emptyList()) }
    var latestRelease by remember { mutableStateOf<AppReleaseDto?>(null) }
    var updatingApk by remember { mutableStateOf(false) }
    var apkProgress by remember { mutableFloatStateOf(0f) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("我的", fontWeight = FontWeight.Bold) }) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (tipMsg != null) {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(tipMsg!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = { tipMsg = null }) { Text("关闭") }
                        }
                    }
                }
            }

            // 账号卡片
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(session.nickname.ifBlank { session.username }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("账号：${session.username} · ${if (session.role == "ADMIN") "管理员" else "家庭成员"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("书库地址：${session.serverUrl}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { showPasswordDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("修改密码")
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        historyList = libraryRepository.listReadingHistory()
                                        showHistoryDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("已读足迹")
                            }
                        }
                    }
                }
            }

            // 手机本地空间管理卡片（全链路空间回收的手机端闭环）
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("本地离线存储管理", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "已缓存 ${downloadedBooks.size} 本电子书，共占手机空间 ${formatFileSize(totalCachedBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("标记「已读完」时自动清理手机本地缓存", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            Switch(
                                checked = autoCleanFinished,
                                onCheckedChange = { enabled ->
                                    scope.launch { prefs.setAutoCleanFinished(enabled) }
                                }
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val freed = libraryRepository.reclaimFinishedAndDeletedCaches()
                                        tipMsg = "已清理已读完与云下架缓存，释放 ${formatFileSize(freed)}"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("清已读/下架") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val freed = libraryRepository.reclaimAllLocalCaches()
                                        tipMsg = "已清空全部本地缓存，释放 ${formatFileSize(freed)}"
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("清空全部") }
                        }
                    }
                }
            }

            // 已缓存单本书籍列表
            if (downloadedBooks.isNotEmpty()) {
                items(downloadedBooks, key = { it.bookId }) { cached ->
                    Card(shape = RoundedCornerShape(10.dp)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cached.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                                Text(
                                    "${cached.targetFormat} · ${formatFileSize(cached.localFileBytes)}${if (cached.cloudDeleted) " · 云端已下架" else ""}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = {
                                scope.launch {
                                    val freed = libraryRepository.reclaimLocalCache(cached.bookId)
                                    tipMsg = "已清理《${cached.title}》，释放 ${formatFileSize(freed)}"
                                }
                            }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "清理缓存")
                            }
                        }
                    }
                }
            }

            // 应用内版本更新检查（家庭 APK 一键升级）
            item {
                Card(shape = RoundedCornerShape(14.dp)) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("家阅 App 版本与升级", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "当前版本：v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (updatingApk) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { apkProgress }, modifier = Modifier.fillMaxWidth())
                            Text("正在下载并校验安装包 ${(apkProgress * 100).toInt()}%...", style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            enabled = !updatingApk,
                            onClick = {
                                scope.launch {
                                    val rel = libraryRepository.checkLatestAppRelease()
                                    if (rel == null || rel.versionCode <= BuildConfig.VERSION_CODE) {
                                        tipMsg = "当前已是最新版本"
                                    } else {
                                        latestRelease = rel
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("检查家庭后台新版 APK") }
                    }
                }
            }

            // 退出登录
            item {
                OutlinedButton(
                    onClick = {
                        scope.launch { authRepository.logout(clearOfflineFiles = false) }
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("退出当前账号") }
            }
        }
    }

    // 修改密码弹窗
    if (showPasswordDialog) {
        var oldPw by remember { mutableStateOf("") }
        var newPw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasswordDialog = false },
            title = { Text("修改登录密码") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = oldPw,
                        onValueChange = { oldPw = it },
                        label = { Text("原密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = newPw,
                        onValueChange = { newPw = it },
                        label = { Text("新密码（至少 6 位）") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        authRepository.changePassword(oldPw, newPw)
                            .onSuccess {
                                showPasswordDialog = false
                                tipMsg = "密码修改成功"
                            }
                            .onFailure { tipMsg = it.message ?: "修改失败" }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordDialog = false }) { Text("取消") }
            }
        )
    }

    // 已读足迹弹窗
    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("我的已读足迹 (${historyList.size})") },
            text = {
                if (historyList.isEmpty()) {
                    Text("还没有已读足迹记录")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        historyList.take(20).forEach { h ->
                            Text("《${h.bookTitle}》${if (!h.bookAuthor.isNullOrBlank()) " · ${h.bookAuthor}" else ""}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showHistoryDialog = false }) { Text("关闭") } }
        )
    }

    // 发现新版 APK 升级弹窗
    latestRelease?.let { rel ->
        AlertDialog(
            onDismissRequest = { if (!rel.forceUpdate) latestRelease = null },
            title = { Text("发现新版家阅 v${rel.versionName}") },
            text = {
                Text("体积：${formatFileSize(rel.apkSize)}\n更新说明：${rel.releaseNotes?.ifBlank { "常规优化与体验提升" } ?: "体验优化"}")
            },
            confirmButton = {
                Button(onClick = {
                    latestRelease = null
                    updatingApk = true
                    apkProgress = 0f
                    scope.launch {
                        libraryRepository.downloadUpdateApk(rel) { apkProgress = it }
                            .onSuccess { apkFile ->
                                updatingApk = false
                                launchApkInstaller(context, apkFile)
                            }
                            .onFailure {
                                updatingApk = false
                                tipMsg = it.message ?: "下载安装包失败"
                            }
                    }
                }) { Text("立即下载安装") }
            },
            dismissButton = {
                if (!rel.forceUpdate) {
                    TextButton(onClick = { latestRelease = null }) { Text("稍后") }
                }
            }
        )
    }
}

private fun launchApkInstaller(context: android.content.Context, apkFile: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(intent)
}
