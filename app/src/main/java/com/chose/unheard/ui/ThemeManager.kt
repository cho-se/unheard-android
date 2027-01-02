package com.chose.unheard.ui

import androidx.compose.runtime.Immutable
import com.chose.unheard.data.CustomTheme
import com.chose.unheard.data.HttpStatusException
import com.chose.unheard.data.PreferencesRepository
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.SharedTheme
import com.chose.unheard.data.ThemesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shows a short notice in the language of the app. */
typealias Say = (es: String, en: String, pt: String, id: String, ru: String) -> Unit

@Immutable
data class SharedThemesState(
    val isLoading: Boolean = false,
    val failed: Boolean = false,
    val community: List<SharedTheme> = emptyList(),
    val mine: List<SharedTheme> = emptyList(),
    /** Waiting for approval. Only filled for accounts that review themes. */
    val toReview: List<SharedTheme> = emptyList(),
    val isReviewer: Boolean = false,
)

/** Everything about custom themes: the ones on this phone and the ones shared through Unheard. */
class ThemeManager(
    private val scope: CoroutineScope,
    private val prefs: PreferencesRepository,
    private val vault: SecureVault,
    private val say: Say,
) {
    private val _shared = MutableStateFlow(SharedThemesState())
    val shared: StateFlow<SharedThemesState> = _shared.asStateFlow()
    private var loadJob: Job? = null

    fun apply(theme: CustomTheme) {
        scope.launch { prefs.applyTheme(theme) }
    }

    fun clear() {
        scope.launch { prefs.clearTheme() }
    }

    fun saveAndApply(theme: CustomTheme) {
        scope.launch {
            prefs.saveTheme(theme)
            prefs.applyTheme(theme)
            say("Tema guardado", "Theme saved", "Tema salvo", "Tema disimpan", "Тема сохранена")
        }
    }

    fun delete(theme: CustomTheme) {
        scope.launch { prefs.deleteTheme(theme) }
    }

    /** Reads a theme from pasted text or a file. Returns whether there was one. */
    fun import(text: String): Boolean {
        val theme = CustomTheme.parse(text)
        if (theme == null) {
            say(
                "Ahí no hay ningún tema de Unheard", "There is no Unheard theme in there", "Não há nenhum tema do Unheard aí",
                "Tidak ada tema Unheard di situ", "Там нет темы Unheard"
            )
            return false
        }
        saveAndApply(theme)
        return true
    }

    fun refreshShared() {
        loadJob?.cancel()
        loadJob = scope.launch {
            _shared.update { it.copy(isLoading = true, failed = false) }
            val token = vault.unheardToken
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val reviewer = token != null && runCatching { ThemesApi.isReviewer(token) }.getOrDefault(false)
                    SharedThemesState(
                        community = ThemesApi.approved(),
                        mine = if (token == null) emptyList() else ThemesApi.mine(token),
                        toReview = if (reviewer && token != null) ThemesApi.pending(token) else emptyList(),
                        isReviewer = reviewer,
                    )
                }.getOrNull()
            }
            _shared.update { loaded ?: it.copy(isLoading = false, failed = true) }
        }
    }

    fun submit(theme: CustomTheme) = withToken({ token -> ThemesApi.submit(token, theme) }) {
        say(
            "Enviado. Se publicará cuando lo aprueben", "Sent. It will be public once approved",
            "Enviado. Será publicado quando for aprovado", "Terkirim. Akan tampil setelah disetujui",
            "Отправлено. Появится после одобрения"
        )
    }

    fun review(shared: SharedTheme, approve: Boolean) = withToken({ token -> ThemesApi.review(token, shared.id, approve) }) {
        if (approve) {
            say("Tema publicado", "Theme published", "Tema publicado", "Tema diterbitkan", "Тема опубликована")
        } else {
            say("Tema rechazado", "Theme rejected", "Tema recusado", "Tema ditolak", "Тема отклонена")
        }
    }

    /** Takes a theme off the server: the author's own, or any of them for a reviewer. */
    fun withdraw(shared: SharedTheme) = withToken({ token -> ThemesApi.delete(token, shared.id) }) {
        say("Quitado de la comunidad", "Removed from the community", "Removido da comunidade", "Dihapus dari komunitas", "Удалено из сообщества")
    }

    private fun withToken(action: (String) -> Unit, done: () -> Unit) {
        scope.launch {
            val token = vault.unheardToken
            if (token == null) {
                say(
                    "Conecta tu cuenta Unheard en Ajustes, Cuentas", "Connect your Unheard account in Settings, Accounts",
                    "Conecte sua conta Unheard em Ajustes, Contas", "Hubungkan akun Unheard di Setelan, Akun",
                    "Подключите аккаунт Unheard в настройках"
                )
                return@launch
            }
            val error = withContext(Dispatchers.IO) { runCatching { action(token) }.exceptionOrNull() }
            when {
                error == null -> {
                    done()
                    refreshShared()
                }
                (error as? HttpStatusException)?.code == 429 -> say(
                    "Ya tienes varios temas en espera. Prueba cuando los revisen", "You already have several themes waiting. Try again once they are reviewed",
                    "Você já tem vários temas em espera. Tente depois da revisão", "Beberapa temamu masih menunggu. Coba lagi setelah ditinjau",
                    "Несколько ваших тем ещё ждут проверки. Попробуйте позже"
                )
                else -> say(
                    "No se pudo. Revisa tu conexión", "That did not work. Check your connection", "Não deu certo. Verifique sua conexão",
                    "Gagal. Periksa koneksimu", "Не получилось. Проверьте соединение"
                )
            }
        }
    }
}
