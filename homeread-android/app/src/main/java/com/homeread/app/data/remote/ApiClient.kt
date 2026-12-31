package com.homeread.app.data.remote

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.homeread.app.data.prefs.AppPreferences
import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 动态服务器地址 + JWT 自动注入 + 401 自动无感续期（RefreshToken）。
 * 修改 ECS IP 或未来切换 HTTPS 域名后即时生效，无需重启 App。
 */
class ApiClient(private val prefs: AppPreferences) {

    private val gson = Gson()
    private val refreshLock = Any()

    private val bareClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val session = runBlocking { prefs.getSessionSnapshot() }
            val original = chain.request()
            val targetBase = session.serverUrl.toHttpUrlOrNull()

            val newUrl = if (targetBase != null && original.url.host == "placeholder.homeread.local") {
                original.url.newBuilder()
                    .scheme(targetBase.scheme)
                    .host(targetBase.host)
                    .port(targetBase.port)
                    .build()
            } else {
                original.url
            }

            val reqBuilder = original.newBuilder().url(newUrl)
            val isAuthPublic = newUrl.encodedPath.endsWith("/api/auth/login") ||
                newUrl.encodedPath.endsWith("/api/auth/refresh")
            if (!isAuthPublic && !session.accessToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${session.accessToken}")
            }
            chain.proceed(reqBuilder.build())
        }
        .authenticator { _, response ->
            if (responseCount(response) >= 2) return@authenticator null
            val path = response.request.url.encodedPath
            if (path.endsWith("/api/auth/login") || path.endsWith("/api/auth/refresh")) {
                return@authenticator null
            }

            synchronized(refreshLock) {
                val session = runBlocking { prefs.getSessionSnapshot() }
                val usedAuth = response.request.header("Authorization")
                val latestAuth = session.accessToken?.let { "Bearer $it" }
                if (!latestAuth.isNullOrBlank() && latestAuth != usedAuth) {
                    return@authenticator response.request.newBuilder()
                        .header("Authorization", latestAuth)
                        .build()
                }
                val refreshToken = session.refreshToken ?: return@authenticator null
                val refreshed = performSyncRefresh(session.serverUrl, refreshToken)
                if (refreshed != null) {
                    runBlocking { prefs.updateTokens(refreshed.accessToken, refreshed.refreshToken) }
                    response.request.newBuilder()
                        .header("Authorization", "Bearer ${refreshed.accessToken}")
                        .build()
                } else {
                    runBlocking { prefs.clearAuth() }
                    null
                }
            }
        }
        .build()

    val api: HomeReadApi = retrofit2.Retrofit.Builder()
        .baseUrl("http://placeholder.homeread.local/")
        .client(okHttpClient)
        .addConverterFactory(retrofit2.converter.gson.GsonConverterFactory.create(gson))
        .build()
        .create(HomeReadApi::class.java)

    fun buildCoverUrl(serverUrl: String, bookId: Long): String =
        "${serverUrl.trimEnd('/')}/api/books/$bookId/cover"

    fun buildDownloadUrl(serverUrl: String, bookId: Long): String =
        "${serverUrl.trimEnd('/')}/api/books/$bookId/download"

    fun buildApkDownloadUrl(serverUrl: String, releaseId: Long): String =
        "${serverUrl.trimEnd('/')}/api/app/releases/$releaseId/download"

    private fun performSyncRefresh(serverUrl: String, refreshToken: String): LoginResponseDto? {
        return try {
            val bodyJson = gson.toJson(RefreshTokenRequest(refreshToken))
            val req = Request.Builder()
                .url("${serverUrl.trimEnd('/')}/api/auth/refresh")
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            bareClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string() ?: return null
                val type = object : TypeToken<ApiResponse<LoginResponseDto>>() {}.type
                val parsed: ApiResponse<LoginResponseDto> = gson.fromJson(raw, type)
                if (parsed.code == 0) parsed.data else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun responseCount(response: Response): Int {
        var count = 1
        var prior = response.priorResponse
        while (prior != null) {
            count++
            prior = prior.priorResponse
        }
        return count
    }
}
