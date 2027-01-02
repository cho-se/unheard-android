package com.chose.unheard.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.CustomTheme
import com.chose.unheard.data.SharedTheme
import com.chose.unheard.data.ThemeStatus
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.theme.LocalUnheardTokens

private const val MAX_THEME_FILE_BYTES = 64 * 1024

private fun readThemeFile(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { input ->
        // One byte more than allowed is enough to know that the file is too long to be a theme.
        val buffer = ByteArray(MAX_THEME_FILE_BYTES + 1)
        var size = 0
        while (size < buffer.size) {
            val n = input.read(buffer, size, buffer.size - size)
            if (n < 0) break
            size += n
        }
        if (size > MAX_THEME_FILE_BYTES) null else String(buffer, 0, size)
    }
}.getOrNull()

@Composable
private fun AppThemeStyle.label(): String = when (this) {
    AppThemeStyle.EXPRESIVO -> LocalStrings.current.themeExpressiveName
    AppThemeStyle.SIMPLE -> LocalStrings.current.themeSimpleName
    AppThemeStyle.LIQUID_GLASS -> "Liquid Glass"
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalUnheardTokens.current.textSecondary)
}

@Composable
internal fun ThemesPage(viewModel: UnheardViewModel, prefs: UserPreferencesState, onOpenAi: () -> Unit) {
    val themes = viewModel.themes
    val shared by themes.shared.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var options by remember { mutableStateOf<CustomTheme?>(null) }
    var toSubmit by remember { mutableStateOf<CustomTheme?>(null) }
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(prefs.unheardUserId) { themes.refreshShared() }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) themes.import(readThemeFile(context, uri).orEmpty())
    }

    SettingGroup(tr("Mis temas", "My themes", "Meus temas", "Tema saya", "Мои темы")) {
        val active = prefs.customTheme
        if (active != null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Note(tr("Puesto ahora", "On right now", "Em uso agora", "Sedang dipakai", "Сейчас включена") + ": " + active.name)
                ThemedSecondaryButton(
                    text = tr("Volver al tema de antes", "Back to the previous theme", "Voltar ao tema anterior", "Kembali ke tema sebelumnya", "Вернуть прежнюю тему"),
                    onClick = { themes.clear() }
                )
            }
        }
        if (prefs.savedThemes.isEmpty()) {
            Note(
                tr(
                    "Aquí quedan los temas que crees, importes o tomes de la comunidad.",
                    "Themes you create, import or take from the community stay here.",
                    "Aqui ficam os temas que você criar, importar ou pegar da comunidade.",
                    "Tema yang kamu buat, impor, atau ambil dari komunitas tersimpan di sini.",
                    "Здесь хранятся темы, которые вы создали, импортировали или взяли из сообщества."
                )
            )
        }
        prefs.savedThemes.forEach { theme ->
            ThemeRow(
                theme = theme,
                detail = theme.base.label(),
                isActive = theme == active,
                onClick = { themes.apply(theme) },
                onMore = { options = theme }
            )
        }
    }

    SettingGroup(tr("Crear con IA", "Create with AI", "Criar com IA", "Buat dengan AI", "Создать с ИИ")) {
        if (prefs.aiProvider != null) {
            ThemeCreator(viewModel)
        } else {
            Note(
                tr(
                    "Conecta tu propia IA y describe el tema que imaginas. Es opcional.",
                    "Connect your own AI and describe the theme you have in mind. It is optional.",
                    "Conecte sua própria IA e descreva o tema que imagina. É opcional.",
                    "Hubungkan AI milikmu dan jelaskan tema yang kamu bayangkan. Ini opsional.",
                    "Подключите свой ИИ и опишите тему, которую представляете. Это необязательно."
                )
            )
            ThemedActionPillButton(
                text = tr("Conectar una IA", "Connect an AI", "Conectar uma IA", "Hubungkan AI", "Подключить ИИ"),
                showArrowUpRight = false,
                onClick = onOpenAi
            )
        }
    }

    SettingGroup(tr("Importar", "Import", "Importar", "Impor", "Импорт")) {
        Note(
            tr(
                "Un tema es un texto corto. Cópialo y pégalo aquí, o ábrelo desde un archivo.",
                "A theme is a short text. Copy it and paste it here, or open it from a file.",
                "Um tema é um texto curto. Copie e cole aqui, ou abra de um arquivo.",
                "Tema adalah teks pendek. Salin dan tempel di sini, atau buka dari berkas.",
                "Тема это короткий текст. Скопируйте и вставьте его сюда или откройте из файла."
            )
        )
        ThemedPrimaryButton(
            text = tr("Pegar tema", "Paste theme", "Colar tema", "Tempel tema", "Вставить тему"),
            onClick = { themes.import(clipboard.getText()?.text.orEmpty()) }
        )
        ThemedSecondaryButton(
            text = tr("Abrir archivo", "Open file", "Abrir arquivo", "Buka berkas", "Открыть файл"),
            onClick = { openFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }
        )
        Note(
            tr(
                "¿Usas otra IA, como ChatGPT, Claude o Gemini? Copia la plantilla, pégala en su chat y completa tu idea. Luego pega aquí su respuesta.",
                "Using another AI, such as ChatGPT, Claude or Gemini? Copy the prompt, paste it in its chat and fill in your idea. Then paste the answer here.",
                "Usa outra IA, como ChatGPT, Claude ou Gemini? Copie o modelo, cole no chat dela e complete sua ideia. Depois cole a resposta aqui.",
                "Memakai AI lain seperti ChatGPT, Claude, atau Gemini? Salin templat, tempel di obrolannya, dan isi idemu. Lalu tempel jawabannya di sini.",
                "Пользуетесь другим ИИ, например ChatGPT, Claude или Gemini? Скопируйте шаблон, вставьте в его чат и допишите идею. Затем вставьте ответ сюда."
            )
        )
        val wish = tr(
            "Mi idea para el tema: [escribe aquí colores, ambiente, un disco, un lugar…]",
            "My idea for the theme: [write here colours, a mood, an album, a place…]",
            "Minha ideia para o tema: [escreva aqui cores, clima, um disco, um lugar…]",
            "Ideku untuk tema ini: [tulis warna, suasana, album, tempat…]",
            "Моя идея темы: [напишите цвета, настроение, альбом, место…]"
        )
        ThemedSecondaryButton(
            text = if (copied) {
                tr("Plantilla copiada", "Prompt copied", "Modelo copiado", "Templat disalin", "Шаблон скопирован")
            } else {
                tr("Copiar plantilla para otra IA", "Copy prompt for another AI", "Copiar modelo para outra IA", "Salin templat untuk AI lain", "Скопировать шаблон для ИИ")
            },
            onClick = {
                clipboard.setText(AnnotatedString("$wish\n\n${CustomTheme.FORMAT_GUIDE}"))
                copied = true
            }
        )
    }

    if (shared.toReview.isNotEmpty()) {
        SettingGroup(tr("Por aprobar", "To review", "Para aprovar", "Perlu ditinjau", "На проверке") + " (${shared.toReview.size})") {
            Note(
                tr(
                    "Toca un tema para probarlo. Solo tú ves esta lista.",
                    "Tap a theme to try it on. Only you can see this list.",
                    "Toque em um tema para testar. Só você vê esta lista.",
                    "Ketuk tema untuk mencobanya. Hanya kamu yang melihat daftar ini.",
                    "Коснитесь темы, чтобы примерить. Этот список видите только вы."
                )
            )
            shared.toReview.forEach { item ->
                Column {
                    ThemeRow(item.theme, "@${item.author}", item.theme == prefs.customTheme, onClick = { themes.apply(item.theme) })
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        ThemedActionPillButton(
                            text = tr("Aprobar", "Approve", "Aprovar", "Setujui", "Одобрить"),
                            showArrowUpRight = false,
                            onClick = { themes.review(item, approve = true) }
                        )
                        ThemedActionPillButton(
                            text = tr("Rechazar", "Reject", "Recusar", "Tolak", "Отклонить"),
                            showArrowUpRight = false,
                            onClick = { themes.review(item, approve = false) }
                        )
                    }
                }
            }
        }
    }

    SettingGroup(tr("Comunidad", "Community", "Comunidade", "Komunitas", "Сообщество")) {
        when {
            shared.failed -> {
                Note(tr("No se pudieron cargar los temas.", "The themes could not be loaded.", "Não foi possível carregar os temas.", "Tema gagal dimuat.", "Не удалось загрузить темы."))
                ThemedActionPillButton(
                    text = tr("Reintentar", "Try again", "Tentar de novo", "Coba lagi", "Повторить"),
                    showArrowUpRight = false,
                    onClick = { themes.refreshShared() }
                )
            }
            shared.community.isEmpty() && shared.isLoading ->
                Note(tr("Cargando…", "Loading…", "Carregando…", "Memuat…", "Загрузка…"))
            shared.community.isEmpty() -> Note(
                tr(
                    "Todavía no hay temas publicados. El tuyo puede ser el primero.",
                    "No themes published yet. Yours could be the first.",
                    "Ainda não há temas publicados. O seu pode ser o primeiro.",
                    "Belum ada tema yang diterbitkan. Temamu bisa jadi yang pertama.",
                    "Пока нет опубликованных тем. Ваша может стать первой."
                )
            )
            else -> shared.community.forEach { item ->
                ThemeRow(
                    theme = item.theme,
                    detail = "${item.theme.base.label()}, @${item.author}",
                    isActive = item.theme == prefs.customTheme,
                    onClick = { themes.saveAndApply(item.theme) },
                    onRemove = if (shared.isReviewer) ({ themes.withdraw(item) }) else null
                )
            }
        }
        shared.mine.filter { it.status != ThemeStatus.APPROVED }.takeIf { it.isNotEmpty() }?.let { waiting ->
            Note(tr("Tus envíos", "Your submissions", "Seus envios", "Kirimanmu", "Ваши отправки"))
            waiting.forEach { MineRow(it, onRemove = { themes.withdraw(it) }) }
        }
        Note(
            tr(
                "Para subir un tema tuyo, toca los tres puntos en Mis temas. Se publica cuando lo aprueben.",
                "To upload a theme of yours, tap the three dots in My themes. It goes public once approved.",
                "Para enviar um tema seu, toque nos três pontos em Meus temas. Ele é publicado quando for aprovado.",
                "Untuk mengunggah temamu, ketuk tiga titik di Tema saya. Tema tampil setelah disetujui.",
                "Чтобы отправить свою тему, нажмите три точки в разделе Мои темы. Она появится после одобрения."
            )
        )
    }

    options?.let { theme ->
        ThemedSheet(onDismiss = { options = null }) { close ->
            Text(
                text = theme.name,
                style = MaterialTheme.typography.titleLarge,
                color = LocalUnheardTokens.current.textPrimary,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp)
            )
            SheetAction(tr("Usar tema", "Use theme", "Usar tema", "Pakai tema", "Использовать")) { close { themes.apply(theme) } }
            SheetAction(tr("Compartir", "Share", "Compartilhar", "Bagikan", "Поделиться")) {
                close {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, theme.toJson())
                    context.startActivity(Intent.createChooser(send, null))
                }
            }
            SheetAction(tr("Copiar como texto", "Copy as text", "Copiar como texto", "Salin sebagai teks", "Скопировать как текст")) {
                close { clipboard.setText(AnnotatedString(theme.toJson())) }
            }
            SheetAction(tr("Subir a la comunidad", "Upload to the community", "Enviar à comunidade", "Unggah ke komunitas", "Отправить в сообщество")) {
                close { toSubmit = theme }
            }
            SheetAction(tr("Borrar", "Delete", "Apagar", "Hapus", "Удалить")) { close { themes.delete(theme) } }
        }
    }

    toSubmit?.let { theme ->
        ConfirmDialog(
            title = tr("¿Subir este tema?", "Upload this theme?", "Enviar este tema?", "Unggah tema ini?", "Отправить тему?"),
            text = tr(
                "“${theme.name}” se enviará a revisión con tu usuario de Unheard. Si lo aprueban, cualquiera podrá verlo y usarlo.",
                "“${theme.name}” will be sent for review with your Unheard username. Once approved, anyone can see it and use it.",
                "“${theme.name}” será enviado para revisão com seu usuário do Unheard. Se for aprovado, qualquer pessoa poderá ver e usar.",
                "“${theme.name}” akan dikirim untuk ditinjau dengan nama pengguna Unheard-mu. Setelah disetujui, siapa pun bisa melihat dan memakainya.",
                "«${theme.name}» отправится на проверку с вашим именем Unheard. После одобрения её увидят и смогут использовать все."
            ),
            confirm = tr("Enviar", "Send", "Enviar", "Kirim", "Отправить"),
            onConfirm = { themes.submit(theme) },
            onDismiss = { toSubmit = null }
        )
    }
}

/** Field and button that turn an idea into a theme. */
@Composable
internal fun ThemeCreator(viewModel: UnheardViewModel) {
    val ai by viewModel.ai.state.collectAsState()
    var idea by rememberSaveable { mutableStateOf("") }
    ThemedTextField(
        value = idea,
        onValueChange = { idea = it.take(600) },
        placeholder = tr("Lluvia de neón en Tokio…", "Neon rain in Tokyo…", "Chuva de neon em Tóquio…", "Hujan neon di Tokyo…", "Неоновый дождь в Токио…"),
        useMonospace = false,
        singleLine = false
    )
    ThemedPrimaryButton(
        text = if (ai.isCreatingTheme) {
            tr("Creando…", "Creating…", "Criando…", "Membuat…", "Создаю…")
        } else {
            tr("Crear tema", "Create theme", "Criar tema", "Buat tema", "Создать тему")
        },
        enabled = idea.isNotBlank() && !ai.isCreatingTheme,
        onClick = { viewModel.ai.createTheme(idea) }
    )
    ai.problem?.let { AiProblemText(it) }
}

/** A small drawing of the app wearing the theme. */
@Composable
private fun ThemeSwatch(theme: CustomTheme) {
    Canvas(Modifier.size(width = 68.dp, height = 52.dp)) {
        val round = if (theme.base == AppThemeStyle.SIMPLE) 5.dp else 11.dp
        val r = (round * theme.corners).toPx()
        drawRoundRect(Color(theme.background), cornerRadius = CornerRadius(r))
        drawRoundRect(Color(theme.border), cornerRadius = CornerRadius(r), style = Stroke(1.dp.toPx()))
        val pad = 7.dp.toPx()
        drawRoundRect(Color(theme.surfaceHigh), Offset(pad, pad), Size(size.height - pad * 2f, size.height - pad * 2f), CornerRadius(r * 0.6f))
        val x = size.height
        val w = size.width - x - pad
        drawRoundRect(Color(theme.text), Offset(x, pad + 2.dp.toPx()), Size(w, 4.dp.toPx()), CornerRadius(4f))
        drawRoundRect(Color(theme.textSecondary), Offset(x, pad + 10.dp.toPx()), Size(w * 0.7f, 3.dp.toPx()), CornerRadius(4f))
        drawCircle(Color(theme.accent), 7.dp.toPx(), Offset(size.width - pad - 7.dp.toPx(), size.height - pad - 7.dp.toPx()))
    }
}

@Composable
private fun ThemeRow(
    theme: CustomTheme,
    detail: String,
    isActive: Boolean,
    onClick: () -> Unit,
    onMore: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
) {
    val tokens = LocalUnheardTokens.current
    val moreLabel = tr("Opciones", "Options", "Opções", "Opsi", "Действия")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.thumbRadius))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 2.dp)
    ) {
        ThemeSwatch(theme)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = theme.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (isActive) tokens.primaryFill else tokens.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onMore != null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clickable(role = Role.Button, onClick = onMore)
                    .semantics { contentDescription = moreLabel }
            ) {
                Canvas(Modifier.size(20.dp)) {
                    for (i in 0..2) drawCircle(tokens.textSecondary, 1.9.dp.toPx(), Offset(center.x, size.height * (0.2f + 0.3f * i)))
                }
            }
        }
        if (onRemove != null) {
            ThemedActionPillButton(
                text = tr("Quitar", "Remove", "Remover", "Hapus", "Убрать"),
                showArrowUpRight = false,
                onClick = onRemove
            )
        }
    }
}

@Composable
private fun MineRow(item: SharedTheme, onRemove: () -> Unit) {
    val status = if (item.status == ThemeStatus.REJECTED) {
        tr("No aprobado", "Not approved", "Não aprovado", "Tidak disetujui", "Не одобрено")
    } else {
        tr("En revisión", "Under review", "Em revisão", "Sedang ditinjau", "На проверке")
    }
    ThemeRow(theme = item.theme, detail = status, isActive = false, onClick = {}, onRemove = onRemove)
}
