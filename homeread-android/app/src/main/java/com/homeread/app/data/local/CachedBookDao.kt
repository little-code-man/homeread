package com.homeread.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CachedBookDao {

    @Query("SELECT * FROM cached_books ORDER BY pinned DESC, lastReadEpochMs DESC, updatedAtEpochMs DESC")
    fun observeAll(): Flow<List<CachedBookEntity>>

    @Query("SELECT * FROM cached_books WHERE localFilePath IS NOT NULL ORDER BY localFileBytes DESC")
    fun observeDownloaded(): Flow<List<CachedBookEntity>>

    @Query("SELECT * FROM cached_books WHERE bookId = :bookId LIMIT 1")
    suspend fun getById(bookId: Long): CachedBookEntity?

    @Query("SELECT bookId FROM cached_books WHERE localFilePath IS NOT NULL")
    suspend fun getDownloadedBookIds(): List<Long>

    @Query("SELECT * FROM cached_books WHERE localFilePath IS NOT NULL AND shelfStatus = 'FINISHED'")
    suspend fun getDownloadedFinishedBooks(): List<CachedBookEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: CachedBookEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<CachedBookEntity>)

    @Query("UPDATE cached_books SET localFilePath = NULL, localFileBytes = 0 WHERE bookId = :bookId")
    suspend fun clearLocalFile(bookId: Long)

    @Query("UPDATE cached_books SET cloudDeleted = 1 WHERE bookId IN (:bookIds)")
    suspend fun markCloudDeleted(bookIds: List<Long>)

    @Query("UPDATE cached_books SET progressPercent = :percent, chapterTitle = :chapter, locatorJson = :locatorJson, pageNumber = :pageNumber, lastReadEpochMs = :nowMs, updatedAtEpochMs = :nowMs WHERE bookId = :bookId")
    suspend fun updateLocalProgress(
        bookId: Long,
        percent: Double,
        chapter: String,
        locatorJson: String,
        pageNumber: Int,
        nowMs: Long
    )

    @Query("DELETE FROM cached_books WHERE bookId = :bookId")
    suspend fun deleteById(bookId: Long)

    @Query("DELETE FROM cached_books")
    suspend fun clearAll()
}
