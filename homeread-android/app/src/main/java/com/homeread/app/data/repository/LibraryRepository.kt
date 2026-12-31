package com.homeread.app.data.repository

import android.os.Build
import com.homeread.app.data.local.CachedBookDao
import com.homeread.app.data.local.CachedBookEntity
import com.homeread.app.data.prefs.AppPreferences
import com.homeread.app.data.prefs.ReaderSettings
import com.homeread.app.data.remote.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import java.io.File

class LibraryRepository(
    private val api: HomeReadApi,
    private val dao: CachedBookDao,
    private val prefs: AppPreferences,
    private val downloadManager: BookDownloadManager
) {
    val shelfFlow: Flow<List<CachedBookEntity>> = dao.observeAll()
    val downloadedFlow: Flow<List<CachedBookEntity>> = dao.observeDownloaded()

    /**
     * 刷新云端个人书架 + 调用 /api/shelf/sync-check 感知管理员在 ECS 删书并标记本地缓存。
     */
    suspend fun refreshShelfAndDetectCloudDeletes(): Result<Unit> = runCatching {
        val shelfResp = api.getShelf()
        if (shelfResp.code == 0 && shelfResp.data != null) {
            val now = System.currentTimeMillis()
            val merged = shelfResp.data.map { item ->
                val existing = dao.getById(item.bookId)
                CachedBookEntity(
                    bookId = item.bookId,
                    bookUuid = item.bookUuid,
                    title = item.title,
                    author = item.author ?: "",
                    targetFormat = item.targetFormat,
                    fileSize = item.fileSize,
                    localFilePath = existing?.localFilePath?.takeIf { File(it).exists() },
                    localFileBytes = existing?.localFilePath?.let { File(it).takeIf { f -> f.exists() }?.length() } ?: 0L,
                    shelfStatus = item.shelfStatus,
                    pinned = item.pinned,
                    progressPercent = item.progressPercent,
                    chapterTitle = item.chapterTitle ?: "",
                    locatorJson = existing?.locatorJson ?: "",
                    pageNumber = existing?.pageNumber ?: 0,
                    cloudDeleted = false,
                    lastReadEpochMs = existing?.lastReadEpochMs ?: now,
                    updatedAtEpochMs = now
                )
            }
            if (merged.isNotEmpty()) {
                dao.upsertAll(merged)
            }
        }

        // 检测手机本地离线缓存中是否有已在 ECS 端删除的书，温和标记 cloudDeleted=true
        val downloadedIds = dao.getDownloadedBookIds()
        if (downloadedIds.isNotEmpty()) {
            val checkResp = api.syncCheckDeleted(downloadedIds)
            val deleted = checkResp.data?.deletedBookIds.orEmpty()
            if (deleted.isNotEmpty()) {
                dao.markCloudDeleted(deleted)
            }
        }
    }

    suspend fun listCategories(): List<CategoryDto> =
        runCatching { api.listCategories().data.orEmpty() }.getOrDefault(emptyList())

    suspend fun searchLibraryBooks(
        page: Int = 1,
        categoryId: Long? = null,
        format: String? = null,
        keyword: String? = null
    ): Result<PageResult<BookDto>> = runCatching {
        val resp = api.listBooks(page = page, size = 30, categoryId = categoryId, format = format, keyword = keyword)
        if (resp.code != 0 || resp.data == null) throw IllegalStateException(resp.message ?: "加载书库失败")
        resp.data
    }

    suspend fun getBookDetail(bookId: Long): Result<BookDetailDto> = runCatching {
        val resp = api.getBookDetail(bookId)
        if (resp.code != 0 || resp.data == null) throw IllegalStateException(resp.message ?: "加载书籍详情失败")
        resp.data
    }

    suspend fun ensureBookDownloaded(
        bookId: Long,
        bookUuid: String,
        title: String,
        author: String,
        targetFormat: String,
        fileSize: Long,
        onProgress: (Float) -> Unit
    ): Result<CachedBookEntity> = runCatching {
        val file = downloadManager.downloadBook(bookId, bookUuid, targetFormat, onProgress)
        val existing = dao.getById(bookId)
        val entity = (existing ?: CachedBookEntity(
            bookId = bookId,
            bookUuid = bookUuid,
            title = title,
            author = author,
            targetFormat = targetFormat,
            fileSize = fileSize,
            localFilePath = file.absolutePath,
            localFileBytes = file.length()
        )).copy(
            title = title,
            author = author,
            targetFormat = targetFormat,
            fileSize = fileSize,
            localFilePath = file.absolutePath,
            localFileBytes = file.length(),
            updatedAtEpochMs = System.currentTimeMillis()
        )
        dao.upsert(entity)
        runCatching { api.upsertShelf(bookId, ShelfUpsertRequest(shelfStatus = entity.shelfStatus)) }
        entity
    }

    suspend fun updateShelfStatus(bookId: Long, status: String, pinned: Boolean? = null) {
        val existing = dao.getById(bookId)
        if (existing != null) {
            dao.upsert(existing.copy(shelfStatus = status, pinned = pinned ?: existing.pinned))
        }
        runCatching { api.upsertShelf(bookId, ShelfUpsertRequest(shelfStatus = status, pinned = pinned)) }

        // 若开启「读完自动清理本地缓存」，自动释放手机空间
        if (status == "FINISHED" && prefs.autoCleanFinishedFlow.first()) {
            reclaimLocalCache(bookId)
        }
    }

    suspend fun removeFromShelf(bookId: Long, deleteLocalFile: Boolean = true) {
        if (deleteLocalFile) {
            reclaimLocalCache(bookId)
        }
        dao.deleteById(bookId)
        runCatching { api.removeFromShelf(bookId) }
    }

    /**
     * 清理单本电子书的手机本地离线缓存，释放手机存储空间。
     */
    suspend fun reclaimLocalCache(bookId: Long): Long {
        val existing = dao.getById(bookId) ?: return 0L
        var freed = 0L
        existing.localFilePath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                freed = file.length()
                file.delete()
            }
        }
        if (existing.cloudDeleted) {
            dao.deleteById(bookId)
        } else {
            dao.clearLocalFile(bookId)
        }
        return freed
    }

    /**
     * 一键清理全部「已读完」和「云端已下架」书籍的本地缓存。
     */
    suspend fun reclaimFinishedAndDeletedCaches(): Long {
        var totalFreed = 0L
        val finished = dao.getDownloadedFinishedBooks()
        for (book in finished) {
            totalFreed += reclaimLocalCache(book.bookId)
        }
        val all = dao.observeAll().first()
        for (book in all.filter { it.cloudDeleted && it.localFilePath != null }) {
            totalFreed += reclaimLocalCache(book.bookId)
        }
        return totalFreed
    }

    suspend fun reclaimAllLocalCaches(): Long {
        var totalFreed = 0L
        val all = dao.observeDownloaded().first()
        for (book in all) {
            totalFreed += reclaimLocalCache(book.bookId)
        }
        return totalFreed
    }

    suspend fun fetchLatestProgress(bookId: Long): ReadingProgressDto? {
        val remote = runCatching { api.getProgress(bookId).data }.getOrNull()
        if (remote != null) {
            dao.updateLocalProgress(
                bookId = bookId,
                percent = remote.progressPercent,
                chapter = remote.chapterTitle ?: "",
                locatorJson = remote.locatorJson,
                pageNumber = remote.pageNumber,
                nowMs = System.currentTimeMillis()
            )
            return remote
        }
        val local = dao.getById(bookId) ?: return null
        if (local.locatorJson.isBlank() && local.pageNumber <= 0) return null
        return ReadingProgressDto(
            bookId = bookId,
            locatorJson = local.locatorJson,
            chapterTitle = local.chapterTitle,
            progressPercent = local.progressPercent,
            pageNumber = local.pageNumber
        )
    }

    suspend fun saveProgress(
        bookId: Long,
        locatorJson: String,
        chapterTitle: String,
        progressPercent: Double,
        pageNumber: Int
    ) {
        dao.updateLocalProgress(bookId, progressPercent, chapterTitle, locatorJson, pageNumber, System.currentTimeMillis())
        val deviceName = "${Build.BRAND} ${Build.MODEL}".trim()
        runCatching {
            api.syncProgress(
                bookId,
                SyncProgressRequest(
                    locatorJson = locatorJson,
                    chapterTitle = chapterTitle,
                    progressPercent = progressPercent.coerceIn(0.0, 100.0),
                    pageNumber = pageNumber,
                    deviceName = deviceName
                )
            )
        }
    }

    suspend fun listBookmarks(bookId: Long): List<BookmarkDto> =
        runCatching { api.listBookmarks(bookId).data.orEmpty() }.getOrDefault(emptyList())

    suspend fun addBookmark(
        bookId: Long,
        locatorJson: String,
        chapterTitle: String,
        progressPercent: Double,
        note: String
    ): Result<BookmarkDto> = runCatching {
        val resp = api.createBookmark(
            CreateBookmarkRequest(bookId, locatorJson, chapterTitle, progressPercent, note)
        )
        if (resp.code != 0 || resp.data == null) throw IllegalStateException(resp.message ?: "添加书签失败")
        resp.data
    }

    suspend fun deleteBookmark(bookmarkId: Long) {
        runCatching { api.deleteBookmark(bookmarkId) }
    }

    suspend fun saveAndSyncReaderSettings(settings: ReaderSettings) {
        prefs.saveReaderSettings(settings)
        runCatching { api.savePreferences(PreferenceDto(prefs.toJson(settings))) }
    }

    suspend fun listReadingHistory(): List<ReadingHistoryDto> =
        runCatching { api.listReadingHistory().data.orEmpty() }.getOrDefault(emptyList())

    suspend fun checkLatestAppRelease(): AppReleaseDto? =
        runCatching { api.getLatestAppRelease().data }.getOrNull()

    suspend fun downloadUpdateApk(release: AppReleaseDto, onProgress: (Float) -> Unit): Result<File> = runCatching {
        downloadManager.downloadApk(release.id, release.versionName, release.apkSha256, onProgress)
    }

    suspend fun getCachedBook(bookId: Long): CachedBookEntity? = dao.getById(bookId)
}
