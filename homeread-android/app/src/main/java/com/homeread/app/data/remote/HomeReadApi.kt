package com.homeread.app.data.remote

import retrofit2.http.*

interface HomeReadApi {

    @POST("api/auth/login")
    suspend fun login(@Body request: LoginRequest): ApiResponse<LoginResponseDto>

    @POST("api/auth/refresh")
    suspend fun refresh(@Body request: RefreshTokenRequest): ApiResponse<LoginResponseDto>

    @GET("api/auth/me")
    suspend fun me(): ApiResponse<UserProfileDto>

    @PUT("api/auth/password")
    suspend fun updatePassword(@Body request: UpdatePasswordRequest): ApiResponse<Unit>

    @GET("api/categories")
    suspend fun listCategories(): ApiResponse<List<CategoryDto>>

    @GET("api/books")
    suspend fun listBooks(
        @Query("page") page: Int = 1,
        @Query("size") size: Int = 30,
        @Query("categoryId") categoryId: Long? = null,
        @Query("format") format: String? = null,
        @Query("keyword") keyword: String? = null
    ): ApiResponse<PageResult<BookDto>>

    @GET("api/books/{id}")
    suspend fun getBookDetail(@Path("id") bookId: Long): ApiResponse<BookDetailDto>

    @GET("api/shelf")
    suspend fun getShelf(@Query("status") status: String? = null): ApiResponse<List<ShelfItemDto>>

    @PUT("api/shelf/{bookId}")
    suspend fun upsertShelf(
        @Path("bookId") bookId: Long,
        @Body request: ShelfUpsertRequest
    ): ApiResponse<Any>

    @DELETE("api/shelf/{bookId}")
    suspend fun removeFromShelf(@Path("bookId") bookId: Long): ApiResponse<Unit>

    @POST("api/shelf/sync-check")
    suspend fun syncCheckDeleted(@Body cachedBookIds: List<Long>): ApiResponse<SyncCheckResponse>

    @GET("api/progress/{bookId}")
    suspend fun getProgress(@Path("bookId") bookId: Long): ApiResponse<ReadingProgressDto?>

    @PUT("api/progress/{bookId}")
    suspend fun syncProgress(
        @Path("bookId") bookId: Long,
        @Body request: SyncProgressRequest
    ): ApiResponse<ReadingProgressDto>

    @GET("api/bookmarks")
    suspend fun listBookmarks(@Query("bookId") bookId: Long): ApiResponse<List<BookmarkDto>>

    @POST("api/bookmarks")
    suspend fun createBookmark(@Body request: CreateBookmarkRequest): ApiResponse<BookmarkDto>

    @DELETE("api/bookmarks/{id}")
    suspend fun deleteBookmark(@Path("id") bookmarkId: Long): ApiResponse<Unit>

    @GET("api/preferences")
    suspend fun getPreferences(): ApiResponse<PreferenceDto>

    @PUT("api/preferences")
    suspend fun savePreferences(@Body request: PreferenceDto): ApiResponse<PreferenceDto>

    @GET("api/reading-history")
    suspend fun listReadingHistory(): ApiResponse<List<ReadingHistoryDto>>

    @GET("api/app/latest")
    suspend fun getLatestAppRelease(): ApiResponse<AppReleaseDto?>
}
