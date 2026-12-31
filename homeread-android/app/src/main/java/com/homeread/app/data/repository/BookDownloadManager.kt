package com.homeread.app.data.repository

import android.content.Context
import com.homeread.app.data.prefs.AppPreferences
import com.homeread.app.data.remote.ApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * HTTP 206 Range 断点续传下载器（适配阿里云 3Mbps 小带宽）：
 * - 电子书先写入 .part 临时文件，中途断网再次下载自动从断点续传；
 * - APK 安装包下载完成后自动执行 SHA-256 完整性校验。
 */
class BookDownloadManager(
    private val context: Context,
    private val prefs: AppPreferences,
    private val apiClient: ApiClient
) {

    private val booksDir: File
        get() = File(context.filesDir, "books").apply { mkdirs() }

    private val apksDir: File
        get() = File(context.cacheDir, "apks").apply { mkdirs() }

    suspend fun downloadBook(
        bookId: Long,
        bookUuid: String,
        targetFormat: String,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        val ext = targetFormat.lowercase()
        val finalFile = File(booksDir, "${bookUuid}.$ext")
        if (finalFile.exists() && finalFile.length() > 0L) {
            onProgress(1f)
            return@withContext finalFile
        }

        val session = prefs.getSessionSnapshot()
        val url = apiClient.buildDownloadUrl(session.serverUrl, bookId)
        val partFile = File(booksDir, "${bookUuid}.$ext.part")

        downloadWithResume(url, partFile, finalFile, onProgress)
        finalFile
    }

    suspend fun downloadApk(
        releaseId: Long,
        versionName: String,
        expectedSha256: String,
        onProgress: (Float) -> Unit
    ): File = withContext(Dispatchers.IO) {
        // 清理旧缓存 APK
        apksDir.listFiles()?.forEach { it.delete() }

        val session = prefs.getSessionSnapshot()
        val url = apiClient.buildApkDownloadUrl(session.serverUrl, releaseId)
        val partFile = File(apksDir, "homeread-$versionName.apk.part")
        val finalFile = File(apksDir, "homeread-$versionName.apk")

        downloadWithResume(url, partFile, finalFile, onProgress)

        if (expectedSha256.isNotBlank()) {
            val actual = computeSha256(finalFile)
            if (!actual.equals(expectedSha256, ignoreCase = true)) {
                finalFile.delete()
                throw IllegalStateException("安装包 SHA-256 校验不一致，已拒绝安装以保障安全")
            }
        }
        finalFile
    }

    private fun downloadWithResume(
        url: String,
        partFile: File,
        finalFile: File,
        onProgress: (Float) -> Unit
    ) {
        var existingBytes = if (partFile.exists()) partFile.length() else 0L
        var totalBytes = -1L

        while (true) {
            val reqBuilder = Request.Builder().url(url)
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }
            apiClient.okHttpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 206) {
                    if (resp.code == 416 && partFile.exists()) {
                        partFile.delete()
                        existingBytes = 0L
                        return@use
                    }
                    throw IllegalStateException("下载失败 (HTTP ${resp.code})")
                }
                val body = resp.body ?: throw IllegalStateException("服务端返回空文件流")
                val isPartial = resp.code == 206

                if (isPartial) {
                    val contentRange = resp.header("Content-Range") // bytes start-end/total
                    val parsedTotal = contentRange?.substringAfter('/')?.toLongOrNull()
                    if (parsedTotal != null && parsedTotal > 0L) {
                        totalBytes = parsedTotal
                    }
                } else {
                    existingBytes = 0L
                    totalBytes = body.contentLength()
                }

                FileOutputStream(partFile, isPartial).use { out ->
                    val buffer = ByteArray(16 * 1024)
                    val input = body.byteStream()
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        existingBytes += read
                        if (totalBytes > 0L) {
                            onProgress((existingBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                    out.flush()
                }

                // 若服务端返回完整 200 或已接收满总字节数则完成下载；若为分块 206 则继续拉取下一块
                if (!isPartial || totalBytes <= 0L || existingBytes >= totalBytes) {
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        partFile.copyTo(finalFile, overwrite = true)
                        partFile.delete()
                    }
                    onProgress(1f)
                    return
                }
            }
        }
    }

    private fun computeSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
