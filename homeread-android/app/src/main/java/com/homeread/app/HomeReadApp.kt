package com.homeread.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.homeread.app.data.local.HomeReadDatabase
import com.homeread.app.data.prefs.AppPreferences
import com.homeread.app.data.remote.ApiClient
import com.homeread.app.data.repository.AuthRepository
import com.homeread.app.data.repository.BookDownloadManager
import com.homeread.app.data.repository.LibraryRepository
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

class HomeReadApp : Application(), ImageLoaderFactory {

    lateinit var prefs: AppPreferences
        private set
    lateinit var apiClient: ApiClient
        private set
    lateinit var database: HomeReadDatabase
        private set
    lateinit var authRepository: AuthRepository
        private set
    lateinit var libraryRepository: LibraryRepository
        private set

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)

        prefs = AppPreferences(this)
        apiClient = ApiClient(prefs)
        database = HomeReadDatabase.build(this)
        val downloader = BookDownloadManager(this, prefs, apiClient)
        authRepository = AuthRepository(prefs, apiClient.api, database.cachedBookDao())
        libraryRepository = LibraryRepository(apiClient.api, database.cachedBookDao(), prefs, downloader)
    }

    /**
     * Coil 共享带 JWT 拦截器的 OkHttpClient + 磁盘缓存，封面图 <30KB 持久化本地，极大节省 ECS 小带宽。
     */
    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(apiClient.okHttpClient)
            .memoryCache {
                MemoryCache.Builder(this).maxSizePercent(0.20).build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("cover_cache"))
                    .maxSizeBytes(40L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
