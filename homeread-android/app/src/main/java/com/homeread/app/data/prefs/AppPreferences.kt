package com.homeread.app.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "homeread_prefs")

enum class ReaderThemeId(
    val displayName: String,
    val bgHex: Long,
    val textHex: Long,
    val isDark: Boolean
) {
    CLASSIC_WHITE("经典白", 0xFFFFFFFF, 0xFF1F2328, false),
    WARM_SEPIA("羊皮纸", 0xFFF5EFE0, 0xFF3A3125, false),
    EYE_GREEN("护眼绿", 0xFFE6F0E4, 0xFF233326, false),
    SOFT_GRAY("柔光灰", 0xFF2C2E33, 0xFFD0D4DC, true),
    OLED_BLACK("纯黑夜", 0xFF000000, 0xFFB8BDC7, true)
}

data class ReaderSettings(
    val themeId: String = ReaderThemeId.WARM_SEPIA.name,
    val followSystemDark: Boolean = false,
    val fontSize: Double = 1.15,
    val lineHeight: Double = 1.65,
    val pageMargins: Double = 1.0,
    val paragraphSpacing: Double = 0.5,
    val fontFamily: String = "DEFAULT", // DEFAULT / SERIF / SANS_SERIF / CURSIVE
    val textAlign: String = "JUSTIFY",  // JUSTIFY / START
    val scrollMode: Boolean = false,    // false=分页翻页, true=上下滚动
    val volumeKeyPaging: Boolean = true,
    val keepScreenOn: Boolean = true,
    val brightness: Float = -1f,        // <0 使用系统亮度, 0.05..1.0 阅读页独立亮度
    val pdfAutoCrop: Boolean = true     // PDF 自动切白边
) {
    fun resolvedTheme(systemInDark: Boolean): ReaderThemeId {
        if (followSystemDark && systemInDark) return ReaderThemeId.OLED_BLACK
        return runCatching { ReaderThemeId.valueOf(themeId) }.getOrDefault(ReaderThemeId.WARM_SEPIA)
    }
}

data class AuthSession(
    val serverUrl: String,
    val accessToken: String?,
    val refreshToken: String?,
    val userId: Long,
    val username: String,
    val nickname: String,
    val role: String
) {
    val isLoggedIn: Boolean get() = !accessToken.isNullOrBlank()
}

class AppPreferences(private val context: Context) {

    private val gson = Gson()

    companion object {
        const val DEFAULT_SERVER_URL = "http://118.31.237.218:8080"

        private val KEY_SERVER_URL = stringPreferencesKey("server_url")
        private val KEY_ACCESS_TOKEN = stringPreferencesKey("access_token")
        private val KEY_REFRESH_TOKEN = stringPreferencesKey("refresh_token")
        private val KEY_USER_ID = longPreferencesKey("user_id")
        private val KEY_USERNAME = stringPreferencesKey("username")
        private val KEY_NICKNAME = stringPreferencesKey("nickname")
        private val KEY_ROLE = stringPreferencesKey("role")
        private val KEY_READER_SETTINGS = stringPreferencesKey("reader_settings_json")
        private val KEY_AUTO_CLEAN_FINISHED = booleanPreferencesKey("auto_clean_finished")
    }

    val sessionFlow: Flow<AuthSession> = context.dataStore.data.map { p ->
        AuthSession(
            serverUrl = normalizeUrl(p[KEY_SERVER_URL] ?: DEFAULT_SERVER_URL),
            accessToken = p[KEY_ACCESS_TOKEN],
            refreshToken = p[KEY_REFRESH_TOKEN],
            userId = p[KEY_USER_ID] ?: 0L,
            username = p[KEY_USERNAME] ?: "",
            nickname = p[KEY_NICKNAME] ?: "",
            role = p[KEY_ROLE] ?: "MEMBER"
        )
    }

    val readerSettingsFlow: Flow<ReaderSettings> = context.dataStore.data.map { p ->
        val raw = p[KEY_READER_SETTINGS]
        if (raw.isNullOrBlank()) ReaderSettings()
        else runCatching { gson.fromJson(raw, ReaderSettings::class.java) ?: ReaderSettings() }
            .getOrDefault(ReaderSettings())
    }

    val autoCleanFinishedFlow: Flow<Boolean> = context.dataStore.data.map { p ->
        p[KEY_AUTO_CLEAN_FINISHED] ?: false
    }

    suspend fun getSessionSnapshot(): AuthSession = sessionFlow.first()

    suspend fun getReaderSettingsSnapshot(): ReaderSettings = readerSettingsFlow.first()

    suspend fun saveServerUrl(url: String) {
        context.dataStore.edit { it[KEY_SERVER_URL] = normalizeUrl(url) }
    }

    suspend fun saveLogin(
        serverUrl: String,
        accessToken: String,
        refreshToken: String,
        userId: Long,
        username: String,
        nickname: String,
        role: String
    ) {
        context.dataStore.edit {
            it[KEY_SERVER_URL] = normalizeUrl(serverUrl)
            it[KEY_ACCESS_TOKEN] = accessToken
            it[KEY_REFRESH_TOKEN] = refreshToken
            it[KEY_USER_ID] = userId
            it[KEY_USERNAME] = username
            it[KEY_NICKNAME] = nickname
            it[KEY_ROLE] = role
        }
    }

    suspend fun updateTokens(accessToken: String, refreshToken: String) {
        context.dataStore.edit {
            it[KEY_ACCESS_TOKEN] = accessToken
            it[KEY_REFRESH_TOKEN] = refreshToken
        }
    }

    suspend fun updateNickname(nickname: String) {
        context.dataStore.edit { it[KEY_NICKNAME] = nickname }
    }

    suspend fun clearAuth() {
        context.dataStore.edit {
            it.remove(KEY_ACCESS_TOKEN)
            it.remove(KEY_REFRESH_TOKEN)
            it.remove(KEY_USER_ID)
            it.remove(KEY_USERNAME)
            it.remove(KEY_NICKNAME)
            it.remove(KEY_ROLE)
        }
    }

    suspend fun saveReaderSettings(settings: ReaderSettings) {
        context.dataStore.edit { it[KEY_READER_SETTINGS] = gson.toJson(settings) }
    }

    suspend fun saveReaderSettingsJson(json: String) {
        val parsed = runCatching { gson.fromJson(json, ReaderSettings::class.java) }.getOrNull()
        if (parsed != null) {
            saveReaderSettings(parsed)
        }
    }

    suspend fun setAutoCleanFinished(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_CLEAN_FINISHED] = enabled }
    }

    fun toJson(settings: ReaderSettings): String = gson.toJson(settings)

    private fun normalizeUrl(raw: String): String {
        var trimmed = raw.trim()
        if (trimmed.isEmpty()) return DEFAULT_SERVER_URL
        if (!trimmed.startsWith("http://") && !trimmed.startsWith("https://")) {
            trimmed = "http://$trimmed"
        }
        return trimmed.trimEnd('/')
    }
}
