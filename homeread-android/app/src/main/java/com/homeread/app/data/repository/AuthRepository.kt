package com.homeread.app.data.repository

import com.homeread.app.data.local.CachedBookDao
import com.homeread.app.data.prefs.AppPreferences
import com.homeread.app.data.remote.*
import java.io.File

class AuthRepository(
    private val prefs: AppPreferences,
    private val api: HomeReadApi,
    private val cachedBookDao: CachedBookDao
) {
    val sessionFlow = prefs.sessionFlow

    suspend fun login(serverUrl: String, username: String, password: String): Result<UserProfileDto> = runCatching {
        prefs.saveServerUrl(serverUrl)
        val resp = api.login(LoginRequest(username.trim(), password))
        if (resp.code != 0 || resp.data == null) {
            throw IllegalStateException(resp.message ?: "登录失败")
        }
        val data = resp.data
        prefs.saveLogin(
            serverUrl = serverUrl,
            accessToken = data.accessToken,
            refreshToken = data.refreshToken,
            userId = data.user.id,
            username = data.user.username,
            nickname = data.user.nickname,
            role = data.user.role
        )
        // 同步云端阅读器排版偏好到本地
        runCatching {
            val prefResp = api.getPreferences()
            val json = prefResp.data?.configJson
            if (!json.isNullOrBlank() && json != "{}") {
                prefs.saveReaderSettingsJson(json)
            }
        }
        data.user
    }

    suspend fun changePassword(oldPassword: String, newPassword: String): Result<Unit> = runCatching {
        val resp = api.updatePassword(UpdatePasswordRequest(oldPassword, newPassword))
        if (resp.code != 0) throw IllegalStateException(resp.message ?: "修改密码失败")
    }

    suspend fun logout(clearOfflineFiles: Boolean = false) {
        if (clearOfflineFiles) {
            cachedBookDao.getDownloadedBookIds().forEach { id ->
                cachedBookDao.getById(id)?.localFilePath?.let { File(it).delete() }
            }
            cachedBookDao.clearAll()
        }
        prefs.clearAuth()
    }
}
