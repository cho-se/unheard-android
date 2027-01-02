package com.chose.unheard.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.chose.unheard.data.AiProblem
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSwitchRow
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens

private const val GOOGLE_KEY_PAGE = "https://aistudio.google.com/apikey"

private fun openInBrowser(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

@Composable
internal fun AiProblem.message(): String = when (this) {
    AiProblem.BAD_KEY -> tr("La clave no funciona. Revísala o crea otra.", "The key does not work. Check it or create a new one.", "A chave não funciona. Confira ou crie outra.", "Kunci tidak berfungsi. Periksa atau buat yang baru.", "Ключ не работает. Проверьте его или создайте новый.")
    AiProblem.NO_CREDIT -> tr("Tu cuenta no tiene crédito para ese modelo.", "Your account has no credit for that model.", "Sua conta não tem crédito para esse modelo.", "Akunmu tidak punya kredit untuk model itu.", "На счёте нет средств для этой модели.")
    AiProblem.TOO_MANY_REQUESTS -> tr("Llegaste al límite de uso. Prueba más tarde.", "You reached the usage limit. Try again later.", "Você atingiu o limite de uso. Tente mais tarde.", "Batas pemakaian tercapai. Coba lagi nanti.", "Достигнут лимит запросов. Попробуйте позже.")
    AiProblem.UNKNOWN_MODEL -> tr("Ese modelo no existe. Cambia el nombre o déjalo vacío.", "That model does not exist. Change the name or leave it empty.", "Esse modelo não existe. Mude o nome ou deixe vazio.", "Model itu tidak ada. Ganti namanya atau kosongkan.", "Такой модели нет. Измените имя или оставьте пустым.")
    AiProblem.OFFLINE -> tr("No hubo respuesta. Revisa tu conexión.", "There was no answer. Check your connection.", "Não houve resposta. Verifique sua conexão.", "Tidak ada jawaban. Periksa koneksimu.", "Нет ответа. Проверьте соединение.")
    AiProblem.BAD_ANSWER -> tr("La IA respondió algo que no sirve. Prueba otra vez.", "The AI answered with something unusable. Try again.", "A IA respondeu algo que não serve. Tente de novo.", "Jawaban AI tidak bisa dipakai. Coba lagi.", "ИИ ответил не то, что нужно. Попробуйте ещё раз.")
}

@Composable
internal fun AiProblemText(problem: AiProblem) {
    Text(problem.message(), style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFB4AB))
}

@Composable
private fun Body(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalUnheardTokens.current.textSecondary)
}

@Composable
private fun whatItDoes(): String = tr(
    "Traduce las letras a cualquier idioma y crea temas a partir de una idea.",
    "Translates lyrics into any language and creates themes from an idea.",
    "Traduz as letras para qualquer idioma e cria temas a partir de uma ideia.",
    "Menerjemahkan lirik ke bahasa apa pun dan membuat tema dari sebuah ide.",
    "Переводит тексты песен на любой язык и создаёт темы по идее."
)

@Composable
private fun privacyNote(): String = tr(
    "Tu clave se guarda cifrada en este teléfono. Solo se envían la letra que traduces o la idea que escribes, y van directo a la IA que elijas.",
    "Your key is stored encrypted on this phone. Only the lyrics you translate or the idea you write are sent, straight to the AI you choose.",
    "Sua chave fica criptografada neste celular. Só são enviadas a letra que você traduz ou a ideia que escreve, direto para a IA escolhida.",
    "Kuncimu disimpan terenkripsi di ponsel ini. Hanya lirik yang kamu terjemahkan atau ide yang kamu tulis yang dikirim, langsung ke AI pilihanmu.",
    "Ключ хранится на телефоне в зашифрованном виде. Отправляются только текст для перевода или ваша идея, прямо в выбранный ИИ."
)

/** The two ways to connect an AI. Shared by Settings and the first setup. */
@Composable
private fun ColumnScope.AiConnection(viewModel: UnheardViewModel, prefs: UserPreferencesState) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val ai by viewModel.ai.state.collectAsState()
    val provider = prefs.aiProvider

    if (provider != null) {
        SettingGroup(tr("Conectada", "Connected", "Conectada", "Terhubung", "Подключено")) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(provider.displayName, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary, modifier = Modifier.weight(1f))
                ThemedActionPillButton(
                    text = strings.settingsDisconnectBtn,
                    showArrowUpRight = false,
                    onClick = { viewModel.ai.disconnect() }
                )
            }
            Body(privacyNote())
        }
        return
    }

    var key by remember { mutableStateOf("") }
    SettingGroup("Google AI Studio") {
        Body(
            tr(
                "Gratis con una cuenta de Google. Crea una clave, cópiala y pégala aquí.",
                "Free with a Google account. Create a key, copy it and paste it here.",
                "Grátis com uma conta do Google. Crie uma chave, copie e cole aqui.",
                "Gratis dengan akun Google. Buat kunci, salin, lalu tempel di sini.",
                "Бесплатно с аккаунтом Google. Создайте ключ, скопируйте и вставьте сюда."
            )
        )
        ThemedSecondaryButton(
            text = tr("Crear clave en Google", "Create a key at Google", "Criar chave no Google", "Buat kunci di Google", "Создать ключ в Google"),
            onClick = { openInBrowser(context, GOOGLE_KEY_PAGE) }
        )
        ThemedTextField(
            value = key,
            onValueChange = { key = it.trim().take(300) },
            placeholder = tr("Pega tu clave", "Paste your key", "Cole sua chave", "Tempel kuncimu", "Вставьте ключ"),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
        ThemedPrimaryButton(
            text = if (ai.isConnecting) tr("Comprobando…", "Checking…", "Verificando…", "Memeriksa…", "Проверяю…") else strings.settingsConnectBtn,
            enabled = key.length >= 20 && !ai.isConnecting,
            onClick = { viewModel.ai.connectWithKey(key) }
        )
    }
    SettingGroup("OpenRouter") {
        Body(
            tr(
                "Inicia sesión y elige entre cientos de modelos. Los gratuitos no piden crédito.",
                "Sign in and choose from hundreds of models. The free ones need no credit.",
                "Entre e escolha entre centenas de modelos. Os gratuitos não pedem crédito.",
                "Masuk dan pilih dari ratusan model. Yang gratis tidak butuh kredit.",
                "Войдите и выбирайте из сотен моделей. Бесплатным не нужны средства."
            )
        )
        ThemedPrimaryButton(
            text = tr("Entrar con OpenRouter", "Sign in with OpenRouter", "Entrar com OpenRouter", "Masuk dengan OpenRouter", "Войти через OpenRouter"),
            enabled = !ai.isConnecting,
            onClick = { openInBrowser(context, viewModel.ai.startOpenRouterLogin()) }
        )
    }
    ai.problem?.let {
        AiProblemText(it)
        Spacer(Modifier.height(14.dp))
    }
    Body(privacyNote())
    Spacer(Modifier.height(14.dp))
}

/** Switch and language of the lyrics translation. Also shown in the panel over the lyrics. */
@Composable
internal fun TranslationSettings() {
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    val own = tr("Español", "English", "Português", "Bahasa Indonesia", "Русский")
    SettingGroup(tr("Traducción de letras", "Lyrics translation", "Tradução das letras", "Terjemahan lirik", "Перевод текстов")) {
        ThemedSwitchRow(
            title = tr("Traducir las letras", "Translate lyrics", "Traduzir as letras", "Terjemahkan lirik", "Переводить тексты"),
            description = tr("Al abrir la letra de una canción, debajo de cada línea", "When you open the lyrics of a song, under each line", "Ao abrir a letra de uma música, embaixo de cada linha", "Saat kamu membuka lirik lagu, di bawah setiap baris", "Когда вы открываете текст песни, под каждой строкой"),
            checked = ui.lyricsTranslate,
            onCheckedChange = { v -> update { it.copy(lyricsTranslate = v) } }
        )
        if (ui.lyricsTranslate) {
            ChoiceSetting(
                title = tr("Idioma", "Language", "Idioma", "Bahasa", "Язык"),
                options = (listOf("" to own) + CommonLanguages.filter { it != own }.map { it to it }).let { known ->
                    val typed = ui.lyricsTranslateTo
                    if (known.any { it.first == typed }) known else known + (typed to typed)
                },
                selected = ui.lyricsTranslateTo,
                onSelect = { v -> update { it.copy(lyricsTranslateTo = v) } },
                chips = true
            )
            var other by remember { mutableStateOf("") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                ThemedTextField(
                    value = other,
                    onValueChange = { other = it.take(40) },
                    placeholder = tr("Otro idioma", "Another language", "Outro idioma", "Bahasa lain", "Другой язык"),
                    useMonospace = false,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                ThemedActionPillButton(
                    text = tr("Usar", "Use", "Usar", "Pakai", "Выбрать"),
                    showArrowUpRight = false,
                    enabled = other.isNotBlank(),
                    onClick = {
                        val typed = other.trim()
                        update { it.copy(lyricsTranslateTo = typed) }
                        other = ""
                    }
                )
            }
        }
    }
}

private val CommonLanguages = listOf(
    "Español", "English", "Português", "Français", "Italiano", "Deutsch", "Bahasa Indonesia", "Русский", "日本語", "한국어", "中文", "العربية", "हिन्दी",
)

@Composable
internal fun ColumnScope.AiPage(viewModel: UnheardViewModel, prefs: UserPreferencesState, onOpenThemes: () -> Unit) {
    if (prefs.aiProvider == null) {
        Body(
            tr("Opcional. Unheard funciona igual sin IA.", "Optional. Unheard works just the same without AI.", "Opcional. O Unheard funciona igual sem IA.", "Opsional. Unheard tetap berfungsi tanpa AI.", "Необязательно. Unheard работает и без ИИ.") +
                " " + whatItDoes()
        )
        Spacer(Modifier.height(14.dp))
    }
    AiConnection(viewModel, prefs)
    val provider = prefs.aiProvider ?: return
    TranslationSettings()
    SettingGroup(tr("Temas", "Themes", "Temas", "Tema", "Темы")) {
        ThemeCreator(viewModel)
        ThemedActionPillButton(
            text = tr("Ver mis temas", "See my themes", "Ver meus temas", "Lihat tema saya", "Мои темы"),
            showArrowUpRight = false,
            onClick = onOpenThemes
        )
    }
    SettingGroup(tr("Modelo", "Model", "Modelo", "Model", "Модель")) {
        var model by remember(prefs.aiModel) { mutableStateOf(prefs.aiModel) }
        Body(
            tr("Déjalo vacío para usar", "Leave it empty to use", "Deixe vazio para usar", "Kosongkan untuk memakai", "Оставьте пустым, чтобы использовать") +
                " ${provider.defaultModel}."
        )
        ThemedTextField(
            value = model,
            onValueChange = { model = it.trim().take(100) },
            placeholder = provider.defaultModel
        )
        if (model != prefs.aiModel) {
            ThemedActionPillButton(
                text = tr("Guardar", "Save", "Salvar", "Simpan", "Сохранить"),
                showArrowUpRight = false,
                onClick = { viewModel.ai.setModel(model) }
            )
        }
    }
}

/** Step 5, the last one. Nothing depends on it, so leaving it out is as easy as going on. */
@Composable
fun AiOnboardingScreen(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onBack: () -> Unit,
    onContinue: () -> Unit,
) {
    val strings = LocalStrings.current
    val connected = prefs.aiProvider != null
    OnboardingScaffold(
        step = 5,
        title = tr("¿Quieres IA?", "Want AI?", "Quer IA?", "Mau pakai AI?", "Нужен ИИ?"),
        subtitle = whatItDoes() + " " + tr(
            "Es opcional y puedes conectarla después en Ajustes.", "It is optional and you can connect it later in Settings.",
            "É opcional e você pode conectar depois em Ajustes.", "Ini opsional dan bisa dihubungkan nanti di Setelan.",
            "Это необязательно, подключить можно и позже в настройках."
        ),
        onBack = onBack,
        actions = {
            if (connected) {
                ThemedPrimaryButton(text = strings.btnContinue, onClick = onContinue)
            } else {
                ThemedSecondaryButton(
                    text = tr("Seguir sin IA", "Continue without AI", "Continuar sem IA", "Lanjut tanpa AI", "Продолжить без ИИ"),
                    onClick = onContinue
                )
            }
        }
    ) {
        Column(Modifier.fillMaxWidth()) { AiConnection(viewModel, prefs) }
    }
}
