package com.chose.unheard.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Locale

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "unheard_preferences")

enum class AppThemeStyle(val storageKey: String) {
    EXPRESIVO("expresivo"),
    SIMPLE("simple"),
    BRUTALISTA("brutalista");

    companion object {
        fun fromKey(key: String?): AppThemeStyle =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: SIMPLE
    }
}

enum class AppLanguage(val code: String, val badge: String, val nativeName: String) {
    ES("es", "ES", "Español"),
    EN("en", "EN", "English"),
    PT("pt", "PT", "Português"),
    ID("id", "ID", "Indonesia"),
    RU("ru", "RU", "Русский");

    companion object {
        fun fromCode(code: String?): AppLanguage {
            val normalized = code?.trim()?.lowercase(Locale.ROOT) ?: return detectSystemDefault()
            return when {
                normalized.startsWith("es") -> ES
                normalized.startsWith("en") -> EN
                normalized.startsWith("pt") -> PT
                normalized.startsWith("id") || normalized.startsWith("in") -> ID
                normalized.startsWith("ru") -> RU
                else -> ES
            }
        }

        fun detectSystemDefault(): AppLanguage {
            val sys = Locale.getDefault().language.lowercase(Locale.ROOT)
            return when {
                sys.startsWith("en") -> EN
                sys.startsWith("pt") -> PT
                sys.startsWith("id") || sys.startsWith("in") -> ID
                sys.startsWith("ru") -> RU
                else -> ES
            }
        }
    }
}

data class UserPreferencesState(
    val isLoaded: Boolean = false,
    val onboardingCompleted: Boolean = false,
    val themeStyle: AppThemeStyle = AppThemeStyle.SIMPLE,
    val language: AppLanguage = AppLanguage.detectSystemDefault(),
    val shaderEnabled: Boolean = true,
    val unheardUsername: String = "",
    val unheardUserId: String = "",
    val unheardAvatarUrl: String = "",
    val ytmConnected: Boolean = false,
    val geminiConfigured: Boolean = false,
    val openRouterConfigured: Boolean = false,
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val SHADER_ENABLED = booleanPreferencesKey("shader_enabled")
        val UNHEARD_USERNAME = stringPreferencesKey("unheard_username")
        val UNHEARD_USER_ID = stringPreferencesKey("unheard_user_id")
        val UNHEARD_AVATAR_URL = stringPreferencesKey("unheard_avatar_url")
        val YTM_CONNECTED = booleanPreferencesKey("ytm_connected")
        val GEMINI_CONFIGURED = booleanPreferencesKey("gemini_configured")
        val OPENROUTER_CONFIGURED = booleanPreferencesKey("openrouter_configured")
    }

    val preferencesFlow: Flow<UserPreferencesState> = context.dataStore.data.map { prefs ->
        UserPreferencesState(
            isLoaded = true,
            onboardingCompleted = prefs[Keys.ONBOARDING_COMPLETED] ?: false,
            themeStyle = AppThemeStyle.fromKey(prefs[Keys.THEME_STYLE]),
            language = AppLanguage.fromCode(prefs[Keys.LANGUAGE_CODE]),
            shaderEnabled = prefs[Keys.SHADER_ENABLED] ?: true,
            unheardUsername = prefs[Keys.UNHEARD_USERNAME] ?: "",
            unheardUserId = prefs[Keys.UNHEARD_USER_ID] ?: "",
            unheardAvatarUrl = prefs[Keys.UNHEARD_AVATAR_URL] ?: "",
            ytmConnected = prefs[Keys.YTM_CONNECTED] ?: false,
            geminiConfigured = prefs[Keys.GEMINI_CONFIGURED] ?: false,
            openRouterConfigured = prefs[Keys.OPENROUTER_CONFIGURED] ?: false,
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun setThemeStyle(style: AppThemeStyle) {
        context.dataStore.edit { it[Keys.THEME_STYLE] = style.storageKey }
    }

    suspend fun setShaderEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHADER_ENABLED] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun skipOnboardingWithSimpleDefault() {
        context.dataStore.edit {
            it[Keys.THEME_STYLE] = AppThemeStyle.SIMPLE.storageKey
            it[Keys.ONBOARDING_COMPLETED] = true
        }
    }

    suspend fun saveUnheardAccount(userId: String, username: String, avatarUrl: String?) {
        context.dataStore.edit {
            it[Keys.UNHEARD_USER_ID] = userId
            it[Keys.UNHEARD_USERNAME] = username
            it[Keys.UNHEARD_AVATAR_URL] = avatarUrl ?: ""
        }
    }

    suspend fun clearUnheardAccount() {
        context.dataStore.edit {
            it[Keys.UNHEARD_USER_ID] = ""
            it[Keys.UNHEARD_USERNAME] = ""
            it[Keys.UNHEARD_AVATAR_URL] = ""
        }
    }

    suspend fun setYtmConnected(connected: Boolean) {
        context.dataStore.edit { it[Keys.YTM_CONNECTED] = connected }
    }

    suspend fun setGeminiConfigured(configured: Boolean) {
        context.dataStore.edit { it[Keys.GEMINI_CONFIGURED] = configured }
    }

    suspend fun setOpenRouterConfigured(configured: Boolean) {
        context.dataStore.edit { it[Keys.OPENROUTER_CONFIGURED] = configured }
    }
}
