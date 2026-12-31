package com.homeread.app.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 本地离线书架与文件缓存索引表：
 * - 离线无网时仍可直接打开已缓存书籍；
 * - 记录 cloudDeleted 标志，感知管理员在 ECS 删书后温和提示用户清理手机空间。
 */
@Entity(tableName = "cached_books")
data class CachedBookEntity(
    @PrimaryKey val bookId: Long,
    val bookUuid: String,
    val title: String,
    val author: String,
    val targetFormat: String,         // EPUB / PDF
    val fileSize: Long,
    val localFilePath: String?,       // 非空表示已离线缓存到手机本地
    val localFileBytes: Long = 0L,
    val shelfStatus: String = "READING", // READING / WANT / FINISHED
    val pinned: Boolean = false,
    val progressPercent: Double = 0.0,
    val chapterTitle: String = "",
    val locatorJson: String = "",
    val pageNumber: Int = 0,
    val cloudDeleted: Boolean = false,
    val lastReadEpochMs: Long = 0L,
    val updatedAtEpochMs: Long = System.currentTimeMillis()
)
