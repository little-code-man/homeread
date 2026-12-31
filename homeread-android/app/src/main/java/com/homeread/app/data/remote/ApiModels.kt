package com.homeread.app.data.remote

data class ApiResponse<T>(
    val code: Int = 0,
    val message: String? = null,
    val data: T? = null,
    val timestamp: Long = 0L
)

data class PageResult<T>(
    val records: List<T> = emptyList(),
    val total: Long = 0L,
    val page: Long = 1L,
    val size: Long = 20L
)

data class LoginRequest(val username: String, val password: String)
data class RefreshTokenRequest(val refreshToken: String)
data class UpdatePasswordRequest(val oldPassword: String, val newPassword: String)

data class UserProfileDto(
    val id: Long,
    val username: String,
    val nickname: String,
    val role: String
)

data class LoginResponseDto(
    val accessToken: String,
    val refreshToken: String,
    val expiresIn: Long,
    val user: UserProfileDto
)

data class CategoryDto(
    val id: Long,
    val name: String,
    val sortOrder: Int = 0
)

data class BookDto(
    val id: Long,
    val bookUuid: String,
    val title: String,
    val author: String? = "",
    val description: String? = "",
    val categoryId: Long? = null,
    val tags: String? = "",
    val originalFormat: String = "EPUB",
    val targetFormat: String = "EPUB",
    val fileSize: Long = 0L,
    val coverPath: String? = null,
    val pageCount: Int = 0,
    val wordCount: Int = 0,
    val visibility: String = "FAMILY",
    val status: String = "READY",
    val createdAt: String? = null
)

data class BookDetailDto(
    val id: Long,
    val bookUuid: String,
    val title: String,
    val author: String? = "",
    val description: String? = "",
    val language: String? = "zh-CN",
    val categoryId: Long? = null,
    val categoryName: String? = null,
    val tags: String? = "",
    val originalFormat: String = "EPUB",
    val targetFormat: String = "EPUB",
    val fileSize: Long = 0L,
    val pageCount: Int = 0,
    val wordCount: Int = 0,
    val visibility: String = "FAMILY",
    val status: String = "READY",
    val coverUrl: String? = null,
    val downloadUrl: String? = null,
    val shelfStatus: String? = null,
    val progressPercent: Double = 0.0,
    val currentChapter: String? = "",
    val createdAt: String? = null
)

data class ShelfItemDto(
    val bookId: Long,
    val bookUuid: String,
    val title: String,
    val author: String? = "",
    val targetFormat: String = "EPUB",
    val fileSize: Long = 0L,
    val coverUrl: String? = null,
    val shelfStatus: String = "READING",
    val pinned: Boolean = false,
    val progressPercent: Double = 0.0,
    val chapterTitle: String? = "",
    val lastReadAt: String? = null
)

data class ShelfUpsertRequest(
    val shelfStatus: String? = null,
    val pinned: Boolean? = null
)

data class SyncCheckResponse(
    val deletedBookIds: List<Long> = emptyList()
)

data class ReadingProgressDto(
    val id: Long? = null,
    val bookId: Long,
    val locatorJson: String,
    val chapterTitle: String? = "",
    val progressPercent: Double = 0.0,
    val pageNumber: Int = 0,
    val deviceName: String? = "",
    val updatedAt: String? = null
)

data class SyncProgressRequest(
    val locatorJson: String,
    val chapterTitle: String,
    val progressPercent: Double,
    val pageNumber: Int,
    val deviceName: String
)

data class BookmarkDto(
    val id: Long,
    val bookId: Long,
    val locatorJson: String,
    val chapterTitle: String? = "",
    val progressPercent: Double = 0.0,
    val note: String? = "",
    val createdAt: String? = null
)

data class CreateBookmarkRequest(
    val bookId: Long,
    val locatorJson: String,
    val chapterTitle: String,
    val progressPercent: Double,
    val note: String
)

data class PreferenceDto(val configJson: String = "{}")

data class ReadingHistoryDto(
    val id: Long,
    val bookTitle: String,
    val bookAuthor: String? = "",
    val finishedAt: String? = null
)

data class AppReleaseDto(
    val id: Long,
    val versionCode: Int,
    val versionName: String,
    val apkSize: Long = 0L,
    val apkSha256: String = "",
    val releaseNotes: String? = "",
    val forceUpdate: Boolean = false,
    val createdAt: String? = null
)
