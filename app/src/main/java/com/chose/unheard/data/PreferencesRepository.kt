package com.chose.unheard.data

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.util.Locale

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "unheard_preferences")

enum class AppThemeStyle(val storageKey: String) {
    EXPRESIVO("expresivo"),
    SIMPLE("simple"),
    LIQUID_GLASS("liquid_glass");

    companion object {
        /** Any unknown value falls back to SIMPLE, including "brutalista" persisted by v0.1.5 and older. */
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

@Immutable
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
    val ui: UiSettings = UiSettings(),
    /** Theme that dresses [themeStyle], or `null` when that style is used as it comes. */
    val customTheme: CustomTheme? = null,
    val savedThemes: List<CustomTheme> = emptyList(),
    val aiProvider: AiProvider? = null,
    val aiModel: String = "",
)

class PreferencesRepository(private val context: Context) {

    private companion object {
        const val MAX_SAVED_THEMES = 60
    }

    private object Keys {
        val ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        val THEME_STYLE = stringPreferencesKey("theme_style")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val SHADER_ENABLED = booleanPreferencesKey("shader_enabled")
        val UNHEARD_USERNAME = stringPreferencesKey("unheard_username")
        val UNHEARD_USER_ID = stringPreferencesKey("unheard_user_id")
        val UNHEARD_AVATAR_URL = stringPreferencesKey("unheard_avatar_url")
        val YTM_CONNECTED = booleanPreferencesKey("ytm_connected")
        val UI_SETTINGS = stringPreferencesKey("ui_settings")
        val ACTIVE_THEME = stringPreferencesKey("active_theme")
        val BEFORE_THEME = stringPreferencesKey("before_theme")
        val SAVED_THEMES = stringPreferencesKey("saved_themes")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val AI_MODEL = stringPreferencesKey("ai_model")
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
            ui = UiSettings.fromJson(prefs[Keys.UI_SETTINGS]),
            customTheme = prefs[Keys.ACTIVE_THEME]?.let(CustomTheme::parse),
            savedThemes = CustomTheme.listFromJson(prefs[Keys.SAVED_THEMES]),
            aiProvider = AiProvider.entries.firstOrNull { it.name == prefs[Keys.AI_PROVIDER] },
            aiModel = prefs[Keys.AI_MODEL] ?: "",
        )
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.dataStore.edit { it[Keys.LANGUAGE_CODE] = language.code }
    }

    suspend fun setThemeStyle(style: AppThemeStyle) {
        context.dataStore.edit {
            it.removeCustomTheme()
            it[Keys.THEME_STYLE] = style.storageKey
        }
    }

    /** Puts a theme on. What it changes is remembered once, so taking it off brings the old look back. */
    suspend fun applyTheme(theme: CustomTheme) {
        context.dataStore.edit {
            val ui = UiSettings.fromJson(it[Keys.UI_SETTINGS])
            if (it[Keys.ACTIVE_THEME] == null) {
                it[Keys.BEFORE_THEME] = JSONObject()
                    .put("style", AppThemeStyle.fromKey(it[Keys.THEME_STYLE]).storageKey)
                    .put("ui", ui.toJson())
                    .toString()
            }
            it[Keys.ACTIVE_THEME] = theme.toJson()
            it[Keys.THEME_STYLE] = theme.base.storageKey
            it[Keys.UI_SETTINGS] = ui.copy(
                accentMode = AccentMode.AUTO,
                amoledBlack = false,
                cornerScale = theme.corners,
                font = theme.font,
                coverShape = theme.cover,
                sliderStyle = theme.slider,
            ).toJson()
        }
    }

    suspend fun clearTheme() {
        context.dataStore.edit { it.removeCustomTheme() }
    }

    private fun MutablePreferences.removeCustomTheme() {
        if (this[Keys.ACTIVE_THEME] == null) return
        val before = this[Keys.BEFORE_THEME]?.let { raw -> runCatching { JSONObject(raw) }.getOrNull() }
        val old = UiSettings.fromJson(before?.optString("ui"))
        this[Keys.UI_SETTINGS] = UiSettings.fromJson(this[Keys.UI_SETTINGS]).copy(
            accentMode = old.accentMode,
            amoledBlack = old.amoledBlack,
            cornerScale = old.cornerScale,
            font = old.font,
            coverShape = old.coverShape,
            sliderStyle = old.sliderStyle,
        ).toJson()
        this[Keys.THEME_STYLE] = AppThemeStyle.fromKey(before?.optString("style")).storageKey
        remove(Keys.ACTIVE_THEME)
        remove(Keys.BEFORE_THEME)
    }

    /** Keeps a theme in the user's list. One with the same name is replaced. */
    suspend fun saveTheme(theme: CustomTheme) {
        context.dataStore.edit {
            val rest = CustomTheme.listFromJson(it[Keys.SAVED_THEMES]).filterNot { old -> old.name == theme.name }
            it[Keys.SAVED_THEMES] = CustomTheme.listToJson((listOf(theme) + rest).take(MAX_SAVED_THEMES))
        }
    }

    suspend fun deleteTheme(theme: CustomTheme) {
        context.dataStore.edit {
            val rest = CustomTheme.listFromJson(it[Keys.SAVED_THEMES]).filterNot { old -> old.name == theme.name }
            it[Keys.SAVED_THEMES] = CustomTheme.listToJson(rest)
        }
    }

    suspend fun setAi(provider: AiProvider?, model: String) {
        context.dataStore.edit {
            if (provider == null) it.remove(Keys.AI_PROVIDER) else it[Keys.AI_PROVIDER] = provider.name
            it[Keys.AI_MODEL] = model
        }
    }

    suspend fun setShaderEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SHADER_ENABLED] = enabled }
    }

    /** Reads and writes inside one transaction, so two quick changes cannot overwrite each other. */
    suspend fun updateUi(transform: (UiSettings) -> UiSettings) {
        context.dataStore.edit {
            it[Keys.UI_SETTINGS] = transform(UiSettings.fromJson(it[Keys.UI_SETTINGS])).toJson()
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_COMPLETED] = completed }
    }

    suspend fun skipOnboardingWithSimpleDefault() {
        context.dataStore.edit {
            it.removeCustomTheme()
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
}
