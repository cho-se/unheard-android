package com.chose.unheard.ui

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chose.unheard.core.CoreException
import com.chose.unheard.core.RegisterResponse
import com.chose.unheard.core.UnheardProfile
import com.chose.unheard.core.exchangeOpenrouterPkceCode
import com.chose.unheard.core.registerUnheardAccount
import com.chose.unheard.core.unheardCoreVersion
import com.chose.unheard.core.validateGeminiKey
import com.chose.unheard.core.validateOpenrouterKey
import com.chose.unheard.core.verifyUnheardToken
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.PkceHelper
import com.chose.unheard.data.PreferencesRepository
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.UserPreferencesState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class UnheardViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = PreferencesRepository(application.applicationContext)
    private val vault = SecureVault(application.applicationContext)

    val uiPrefs: StateFlow<UserPreferencesState> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferencesState(isLoaded = false)
    )

    private val _pkceResultEvents = MutableSharedFlow<Result<String>>(extraBufferCapacity = 1)
    val pkceResultEvents: SharedFlow<Result<String>> = _pkceResultEvents.asSharedFlow()

    val coreVersion: String by lazy {
        runCatching { unheardCoreVersion() }.getOrDefault("0.1.0")
    }

    fun getSavedUnheardToken(): String = vault.unheardToken.orEmpty()
    fun getSavedGeminiKey(): String = vault.geminiApiKey.orEmpty()
    fun getSavedOpenRouterKey(): String = vault.openRouterApiKey.orEmpty()

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun setThemeStyle(style: AppThemeStyle) {
        viewModelScope.launch { prefsRepo.setThemeStyle(style) }
    }

    fun setShaderEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShaderEnabled(enabled) }
    }

    fun skipOnboardingWithSimple(onDone: () -> Unit) {
        viewModelScope.launch {
            prefsRepo.skipOnboardingWithSimpleDefault()
            onDone()
        }
    }

    fun completeOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(true)
            onDone()
        }
    }

    fun restartOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(false)
            onDone()
        }
    }

    suspend fun verifyAndSaveUnheardCode(rawCode: String): Result<UnheardProfile> =
        withContext(Dispatchers.IO) {
            try {
                val cleaned = rawCode.trim().uppercase()
                val profile = verifyUnheardToken(cleaned)
                vault.unheardToken = cleaned
                prefsRepo.saveUnheardAccount(
                    userId = profile.id,
                    username = profile.username,
                    avatarUrl = profile.avatarUrl
                )
                Result.success(profile)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    suspend fun createQuickUnheardAccount(
        username: String,
        avatarPreset: String,
    ): Result<RegisterResponse> = withContext(Dispatchers.IO) {
        try {
            val res = registerUnheardAccount(
                username = username.trim(),
                avatarPreset = avatarPreset.ifBlank { null }
            )
            vault.unheardToken = res.token
            prefsRepo.saveUnheardAccount(
                userId = res.profile.id,
                username = res.profile.username,
                avatarUrl = res.profile.avatarUrl
            )
            Result.success(res)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun disconnectUnheardAccount() {
        viewModelScope.launch(Dispatchers.IO) {
            vault.unheardToken = null
            prefsRepo.clearUnheardAccount()
        }
    }

    fun saveYoutubeMusicCookies(cookies: String) {
        if (cookies.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            vault.ytmCookies = cookies
            prefsRepo.setYtmConnected(true)
        }
    }

    fun disconnectYoutubeMusic() {
        viewModelScope.launch(Dispatchers.IO) {
            vault.ytmCookies = null
            prefsRepo.setYtmConnected(false)
            withContext(Dispatchers.Main) {
                runCatching {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
        }
    }

    suspend fun validateAndSaveGeminiKey(rawKey: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val trimmed = rawKey.trim()
                val isValid = validateGeminiKey(trimmed)
                if (isValid) {
                    vault.geminiApiKey = trimmed
                    prefsRepo.setGeminiConfigured(true)
                }
                Result.success(isValid)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    fun clearGeminiKey() {
        viewModelScope.launch(Dispatchers.IO) {
            vault.geminiApiKey = null
            prefsRepo.setGeminiConfigured(false)
        }
    }

    suspend fun validateAndSaveOpenRouterKey(rawKey: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            try {
                val trimmed = rawKey.trim()
                val isValid = validateOpenrouterKey(trimmed)
                if (isValid) {
                    vault.openRouterApiKey = trimmed
                    prefsRepo.setOpenRouterConfigured(true)
                }
                Result.success(isValid)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    fun clearOpenRouterKey() {
        viewModelScope.launch(Dispatchers.IO) {
            vault.openRouterApiKey = null
            prefsRepo.setOpenRouterConfigured(false)
        }
    }

    fun startOpenRouterPkceSession(): PkceHelper.PkceSession {
        val session = PkceHelper.createOpenRouterSession()
        vault.pendingPkceVerifier = session.codeVerifier
        return session
    }

    fun handleOpenRouterPkceCode(code: String) {
        val verifier = vault.pendingPkceVerifier
        if (code.isBlank() || verifier.isNullOrBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val apiKey = exchangeOpenrouterPkceCode(code.trim(), verifier)
                vault.openRouterApiKey = apiKey
                vault.pendingPkceVerifier = null
                prefsRepo.setOpenRouterConfigured(true)
                _pkceResultEvents.tryEmit(Result.success(apiKey))
            } catch (e: Throwable) {
                _pkceResultEvents.tryEmit(Result.failure(e))
            }
        }
    }

    companion object {
        fun isConflictError(t: Throwable?): Boolean = t is CoreException.Conflict
        fun isInvalidOrUnauthorized(t: Throwable?): Boolean =
            t is CoreException.InvalidInput || t is CoreException.Unauthorized
    }
}
