package com.chose.unheard.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.BuildConfig
import com.chose.unheard.data.AccentMode
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.CoverShape
import com.chose.unheard.data.FontChoice
import com.chose.unheard.data.GlassQuality
import com.chose.unheard.data.HomeDensity
import com.chose.unheard.data.LyricsAlign
import com.chose.unheard.data.LyricsMode
import com.chose.unheard.data.LyricsWeight
import com.chose.unheard.data.MotionLevel
import com.chose.unheard.data.RecentsStyle
import com.chose.unheard.data.SliderStyle
import com.chose.unheard.data.StartTab
import com.chose.unheard.data.UiSettings
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSwitchRow
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.components.glassAmbient
import com.chose.unheard.ui.components.glassEdge
import com.chose.unheard.ui.components.scaledCorner
import com.chose.unheard.ui.maxRefreshRate
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

internal enum class SettingsPage { APPEARANCE, THEMES, HOME, PLAYER, LYRICS, AI, MOTION, ACCOUNTS, STORAGE, ABOUT }

/** Circle that grows out of the gear button until it covers the window. */
private class CornerReveal(private val progress: Float, private val from: Offset) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        // Starts as large as the button it comes from.
        val r = lerpFloat(24f * density.density, hypot(size.width, size.height) * 1.05f, progress)
        return Outline.Rounded(RoundRect(Rect(Offset(size.width - from.x, from.y), r), CornerRadius(r)))
    }
}

@Composable
internal fun SettingsScreen(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    palette: ShaderPalette,
    reveal: () -> Float,
    open: Boolean,
    page: SettingsPage?,
    onOpenPage: (SettingsPage?) -> Unit,
    onClose: () -> Unit,
    onRestartOnboarding: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val density = LocalDensity.current
    val corner = Offset(with(density) { 32.dp.toPx() }, WindowInsets.statusBars.getTop(density) + with(density) { 32.dp.toPx() })

    BackHandler(enabled = open) { if (page != null) onOpenPage(null) else onClose() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val t = reveal()
                alpha = segment(t, 0f, 0.12f)
                clip = t < 1f
                if (clip) shape = CornerReveal(t, corner)
            }
            .then(if (tokens.isGlass) Modifier.glassAmbient(tokens, palette) else Modifier.background(tokens.background))
            // Touches between controls must not reach the screen underneath.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .statusBarsPadding()
    ) {
        AnimatedContent(
            targetState = page,
            transitionSpec = { UnheardMotion.directional(tokens.style, forward = targetState != null) },
            label = "settings_page",
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The page drifts in from the corner a little behind the edge that uncovers it.
                    val t = segment(reveal(), 0.15f, 1f)
                    alpha = t
                    translationX = (1f - t) * 36.dp.toPx()
                    translationY = (t - 1f) * 28.dp.toPx()
                }
        ) { shown ->
            Column(Modifier.fillMaxSize().imePadding()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    ThemedBackButton(onClick = { if (shown != null) onOpenPage(null) else onClose() })
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = shown?.title() ?: LocalStrings.current.settingsHeader,
                        style = MaterialTheme.typography.headlineMedium,
                        color = tokens.textPrimary,
                        maxLines = 1,
                    )
                }
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .navigationBarsPadding()
                ) {
                    when (shown) {
                        null -> SettingsIndex(onOpenPage)
                        SettingsPage.APPEARANCE -> AppearancePage(viewModel, prefs, onOpenThemes = { onOpenPage(SettingsPage.THEMES) })
                        SettingsPage.THEMES -> ThemesPage(viewModel, prefs, onOpenAi = { onOpenPage(SettingsPage.AI) })
                        SettingsPage.HOME -> HomePage()
                        SettingsPage.PLAYER -> PlayerPage(viewModel, prefs)
                        SettingsPage.LYRICS -> LyricsPage(hasAi = prefs.aiProvider != null)
                        SettingsPage.AI -> AiPage(viewModel, prefs, onOpenThemes = { onOpenPage(SettingsPage.THEMES) })
                        SettingsPage.MOTION -> MotionPage(viewModel, prefs)
                        SettingsPage.ACCOUNTS -> AccountsPage(viewModel, prefs)
                        SettingsPage.STORAGE -> StoragePage(viewModel)
                        SettingsPage.ABOUT -> AboutPage(viewModel, onRestartOnboarding)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsPage.title(): String = when (this) {
    SettingsPage.APPEARANCE -> tr("Apariencia", "Appearance", "Aparência", "Tampilan", "Внешний вид")
    SettingsPage.THEMES -> tr("Temas", "Themes", "Temas", "Tema", "Темы")
    SettingsPage.HOME -> LocalStrings.current.navHome
    SettingsPage.PLAYER -> tr("Reproductor", "Player", "Player", "Pemutar", "Плеер")
    SettingsPage.LYRICS -> LocalStrings.current.playerTabLyrics
    SettingsPage.AI -> tr("Inteligencia artificial", "Artificial intelligence", "Inteligência artificial", "Kecerdasan buatan", "Искусственный интеллект")
    SettingsPage.MOTION -> tr("Animación", "Motion", "Animação", "Animasi", "Анимация")
    SettingsPage.ACCOUNTS -> tr("Cuentas", "Accounts", "Contas", "Akun", "Аккаунты")
    SettingsPage.STORAGE -> tr("Memoria", "Storage", "Memória", "Penyimpanan", "Память")
    SettingsPage.ABOUT -> tr("Acerca de", "About", "Sobre", "Tentang", "О приложении")
}

@Composable
private fun SettingsPage.summary(): String = when (this) {
    SettingsPage.APPEARANCE -> tr("Estilo, color, letra e idioma", "Style, color, font and language", "Estilo, cor, fonte e idioma", "Gaya, warna, font, dan bahasa", "Стиль, цвет, шрифт и язык")
    SettingsPage.THEMES -> tr("Crea, importa y comparte", "Create, import and share", "Crie, importe e compartilhe", "Buat, impor, dan bagikan", "Создание, импорт и обмен")
    SettingsPage.HOME -> tr("Secciones, tamaño y pestañas", "Shelves, size and tabs", "Seções, tamanho e abas", "Rak, ukuran, dan tab", "Полки, размер и вкладки")
    SettingsPage.PLAYER -> tr("Portada, barra, gestos y temporizador", "Cover, seek bar, gestures and timer", "Capa, barra, gestos e timer", "Sampul, bilah, gestur, dan timer", "Обложка, полоса, жесты и таймер")
    SettingsPage.LYRICS -> tr("Estilo, tamaño, color y sincronía", "Style, size, color and sync", "Estilo, tamanho, cor e sincronia", "Gaya, ukuran, warna, dan sinkronisasi", "Стиль, размер, цвет и синхронность")
    SettingsPage.AI -> tr("Opcional: traduce letras y crea temas", "Optional: translate lyrics, create themes", "Opcional: traduza letras e crie temas", "Opsional: terjemahkan lirik, buat tema", "Необязательно: перевод текстов и темы")
    SettingsPage.MOTION -> tr("Fluidez, velocidad y vibración", "Smoothness, speed and vibration", "Fluidez, velocidade e vibração", "Kelancaran, kecepatan, dan getaran", "Плавность, скорость и вибрация")
    SettingsPage.ACCOUNTS -> "Unheard, YouTube Music"
    SettingsPage.STORAGE -> tr("Caché e historial", "Cache and history", "Cache e histórico", "Cache dan riwayat", "Кэш и история")
    SettingsPage.ABOUT -> "v${BuildConfig.VERSION_NAME}"
}

private fun DrawScope.drawPageGlyph(page: SettingsPage, c: Color) {
    val w = size.width
    val s = Stroke(w * 0.09f, cap = StrokeCap.Round)
    fun at(x: Float, y: Float) = Offset(w * x, w * y)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, at(x1, y1), at(x2, y2), s.width, StrokeCap.Round)
    fun box(x: Float, y: Float, bw: Float, bh: Float, r: Float) =
        drawRoundRect(c, at(x, y), Size(w * bw, w * bh), CornerRadius(w * r), style = s)
    when (page) {
        SettingsPage.APPEARANCE -> {
            drawCircle(c, w * 0.38f, center, style = s)
            drawArc(c, -90f, 180f, true, at(0.12f, 0.12f), Size(w * 0.76f, w * 0.76f))
        }
        SettingsPage.THEMES -> {
            drawCircle(c, w * 0.38f, center, style = s)
            drawCircle(c, w * 0.07f, at(0.33f, 0.40f))
            drawCircle(c, w * 0.07f, at(0.55f, 0.30f))
            drawCircle(c, w * 0.07f, at(0.70f, 0.50f))
            drawCircle(c, w * 0.11f, at(0.45f, 0.67f))
        }
        SettingsPage.HOME -> {
            box(0.12f, 0.12f, 0.32f, 0.32f, 0.08f)
            box(0.56f, 0.12f, 0.32f, 0.32f, 0.08f)
            line(0.12f, 0.64f, 0.88f, 0.64f)
            line(0.12f, 0.86f, 0.66f, 0.86f)
        }
        SettingsPage.PLAYER -> {
            drawCircle(c, w * 0.38f, center, style = s)
            drawCircle(c, w * 0.11f, center)
        }
        SettingsPage.LYRICS -> {
            line(0.14f, 0.22f, 0.72f, 0.22f)
            line(0.14f, 0.50f, 0.88f, 0.50f)
            line(0.14f, 0.78f, 0.52f, 0.78f)
        }
        SettingsPage.AI -> {
            // Four-pointed star, the sign people already know for this.
            fun star(x: Float, y: Float, r: Float) = drawPath(
                Path().apply {
                    moveTo(w * x, w * (y - r))
                    quadraticTo(w * x, w * y, w * (x + r), w * y)
                    quadraticTo(w * x, w * y, w * x, w * (y + r))
                    quadraticTo(w * x, w * y, w * (x - r), w * y)
                    quadraticTo(w * x, w * y, w * x, w * (y - r))
                    close()
                },
                c
            )
            star(0.42f, 0.56f, 0.40f)
            star(0.82f, 0.20f, 0.18f)
        }
        SettingsPage.MOTION -> {
            drawCircle(c, w * 0.20f, at(0.68f, 0.5f), style = s)
            line(0.08f, 0.28f, 0.42f, 0.28f)
            line(0.16f, 0.50f, 0.34f, 0.50f)
            line(0.08f, 0.72f, 0.42f, 0.72f)
        }
        SettingsPage.ACCOUNTS -> {
            drawCircle(c, w * 0.17f, at(0.5f, 0.31f), style = s)
            drawArc(c, 180f, 180f, false, at(0.16f, 0.60f), Size(w * 0.68f, w * 0.60f), style = s)
        }
        SettingsPage.STORAGE -> {
            drawOval(c, at(0.16f, 0.12f), Size(w * 0.68f, w * 0.26f), style = s)
            line(0.16f, 0.25f, 0.16f, 0.75f)
            line(0.84f, 0.25f, 0.84f, 0.75f)
            drawArc(c, 0f, 180f, false, at(0.16f, 0.37f), Size(w * 0.68f, w * 0.26f), style = s)
            drawArc(c, 0f, 180f, false, at(0.16f, 0.62f), Size(w * 0.68f, w * 0.26f), style = s)
        }
        SettingsPage.ABOUT -> {
            drawCircle(c, w * 0.38f, center, style = s)
            drawCircle(c, w * 0.06f, at(0.5f, 0.32f))
            line(0.5f, 0.49f, 0.5f, 0.69f)
        }
    }
}

@Composable
private fun SettingsIndex(onOpenPage: (SettingsPage) -> Unit) {
    val tokens = LocalUnheardTokens.current
    val outer = scaledCorner(if (tokens.isExpressive) 26.dp else 12.dp)
    // Liquid Glass parts the block into separate floating panes.
    val inner = if (tokens.isGlass) outer else scaledCorner(if (tokens.isExpressive) 6.dp else 4.dp)
    SettingsPage.entries.forEachIndexed { index, page ->
        val interaction = remember { MutableInteractionSource() }
        val top = if (index == 0) outer else inner
        val bottom = if (index == SettingsPage.entries.lastIndex) outer else inner
        val shape = RoundedCornerShape(top, top, bottom, bottom)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = if (tokens.isGlass) 9.dp else 3.dp)
                .themedInteractivePress(tokens.style, interaction)
                .background(if (tokens.isExpressive) tokens.cardSurface else tokens.cardSelectedSurface, shape)
                .glassEdge(shape)
                .clickable(interactionSource = interaction, indication = null, role = Role.Button) { onOpenPage(page) }
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = if (tokens.isGlass) {
                    Modifier.size(44.dp).background(tokens.secondaryFill, CircleShape).glassEdge(CircleShape)
                } else {
                    Modifier
                        .size(44.dp)
                        .background(tokens.primaryFill, RoundedCornerShape(scaledCorner(if (tokens.isExpressive) 16.dp else 10.dp)))
                }
            ) {
                Canvas(Modifier.size(20.dp)) { drawPageGlyph(page, if (tokens.isGlass) tokens.textPrimary else tokens.onPrimaryFill) }
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(page.title(), style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                Text(page.summary(), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
}

private fun percent(v: Float): String = "${(v * 100).roundToInt()}%"

@Composable
private fun AppearancePage(viewModel: UnheardViewModel, prefs: UserPreferencesState, onOpenThemes: () -> Unit) {
    val strings = LocalStrings.current
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    var askGlass by remember { mutableStateOf(false) }

    if (askGlass) {
        ConfirmDialog(
            title = glassWarningTitle(),
            text = glassWarningText(),
            confirm = tr("Activar igual", "Turn on anyway", "Ativar mesmo assim", "Tetap aktifkan", "Всё равно включить"),
            onConfirm = { viewModel.setThemeStyle(AppThemeStyle.LIQUID_GLASS) },
            onDismiss = { askGlass = false }
        )
    }

    SettingGroup(strings.settingsThemeLabel) {
        ChoiceSetting(
            title = tr("Estilo", "Style", "Estilo", "Gaya", "Стиль"),
            options = listOf(
                AppThemeStyle.EXPRESIVO to strings.themeExpressiveName,
                AppThemeStyle.SIMPLE to strings.themeSimpleName,
                AppThemeStyle.LIQUID_GLASS to "Liquid Glass",
            ),
            selected = prefs.themeStyle,
            onSelect = {
                if (it == AppThemeStyle.LIQUID_GLASS && prefs.themeStyle != it) askGlass = true else viewModel.setThemeStyle(it)
            }
        )
        prefs.customTheme?.let { theme ->
            Text(
                text = tr("Llevas puesto", "You are wearing", "Você está usando", "Sedang memakai", "Сейчас включена тема") + " “${theme.name}”. " +
                    tr("Elegir un estilo lo quita.", "Choosing a style takes it off.", "Escolher um estilo tira o tema.", "Memilih gaya akan melepasnya.", "Выбор стиля её отключит."),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalUnheardTokens.current.textSecondary
            )
        }
        ThemedActionPillButton(
            text = tr("Más temas", "More themes", "Mais temas", "Tema lainnya", "Другие темы"),
            showArrowUpRight = false,
            onClick = onOpenThemes
        )
        if (prefs.themeStyle == AppThemeStyle.LIQUID_GLASS) {
            Text(
                text = glassWarningText(),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalUnheardTokens.current.textSecondary
            )
            ChoiceSetting(
                title = tr("Calidad del cristal", "Glass quality", "Qualidade do vidro", "Kualitas kaca", "Качество стекла"),
                options = listOf(
                    GlassQuality.FULL to tr("Completa", "Full", "Completa", "Penuh", "Полное"),
                    GlassQuality.LIGHT to tr("Ligera", "Light", "Leve", "Ringan", "Лёгкое"),
                ),
                selected = ui.glassQuality,
                onSelect = { v -> update { it.copy(glassQuality = v) } }
            )
        }
        ThemedSwitchRow(
            title = tr("Negro puro", "Pure black", "Preto puro", "Hitam pekat", "Чистый чёрный"),
            description = tr("Fondo negro total, ideal para pantallas OLED", "Fully black background, best on OLED screens", "Fundo totalmente preto, ideal para telas OLED", "Latar hitam total, cocok untuk layar OLED", "Полностью чёрный фон, лучше всего на OLED"),
            checked = ui.amoledBlack,
            onCheckedChange = { v -> update { it.copy(amoledBlack = v) } }
        )
    }

    SettingGroup(tr("Color de acento", "Accent color", "Cor de destaque", "Warna aksen", "Акцентный цвет")) {
        ChoiceSetting(
            title = tr("Origen", "Source", "Origem", "Sumber", "Источник"),
            options = listOf(
                AccentMode.AUTO to tr("Del tema", "Theme", "Do tema", "Tema", "Тема"),
                AccentMode.SONG to tr("De la canción", "Song", "Da música", "Lagu", "Песня"),
                AccentMode.FIXED to tr("Fijo", "Fixed", "Fixa", "Tetap", "Свой"),
            ),
            selected = ui.accentMode,
            onSelect = { v -> update { it.copy(accentMode = v) } }
        )
        if (ui.accentMode == AccentMode.FIXED) {
            AccentSwatches(selected = ui.accentColor, onSelect = { v -> update { it.copy(accentColor = v) } })
        }
    }

    SettingGroup(tr("Texto y formas", "Text and shapes", "Texto e formas", "Teks dan bentuk", "Текст и формы")) {
        ChoiceSetting(
            title = tr("Tipografía", "Font", "Fonte", "Font", "Шрифт"),
            options = listOf(
                FontChoice.SANS to "Unheard",
                FontChoice.SYSTEM to tr("Sistema", "System", "Sistema", "Sistem", "Системный"),
                FontChoice.SERIF to "Serif",
                FontChoice.MONO to "Mono",
            ),
            selected = ui.font,
            onSelect = { v -> update { it.copy(font = v) } }
        )
        SliderSetting(
            title = tr("Tamaño del texto", "Text size", "Tamanho do texto", "Ukuran teks", "Размер текста"),
            value = ui.textScale, range = 0.85f..1.25f, step = 0.05f, label = ::percent,
            onCommit = { v -> update { it.copy(textScale = v) } }
        )
        SliderSetting(
            title = tr("Redondez de las esquinas", "Corner roundness", "Arredondamento dos cantos", "Kebulatan sudut", "Скругление углов"),
            value = ui.cornerScale, range = 0f..1.4f, step = 0.1f, label = ::percent,
            onCommit = { v -> update { it.copy(cornerScale = v) } }
        )
    }

    SettingGroup {
        ChoiceSetting(
            title = strings.settingsLanguageLabel,
            options = AppLanguage.entries.map { it to it.nativeName },
            selected = prefs.language,
            onSelect = { viewModel.setLanguage(it) }
        )
    }
}

@Composable
internal fun glassWarningTitle(): String = tr(
    "Liquid Glass consume mucho más",
    "Liquid Glass uses far more power",
    "Liquid Glass consome muito mais",
    "Liquid Glass jauh lebih berat",
    "Liquid Glass сильно нагружает телефон"
)

@Composable
internal fun glassWarningText(): String = tr(
    "Desenfoca y refracta la pantalla en tiempo real. Usa bastante más GPU y batería que los otros temas, y en teléfonos de gama baja o media puede dar tirones o calentarlos.",
    "It blurs and bends the screen in real time. It uses much more GPU and battery than the other themes, and low or mid range phones may stutter or get warm.",
    "Desfoca e refrata a tela em tempo real. Usa bem mais GPU e bateria que os outros temas, e celulares de entrada ou intermediários podem travar ou esquentar.",
    "Layar diburamkan dan dibiaskan secara langsung. Tema ini memakai GPU dan baterai jauh lebih banyak, dan ponsel kelas bawah atau menengah bisa tersendat atau panas.",
    "Экран размывается и преломляется в реальном времени. Тема расходует намного больше GPU и батареи, а недорогие телефоны могут тормозить и греться."
)

@Composable
private fun HomePage() {
    val strings = LocalStrings.current
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    SettingGroup(tr("Contenido", "Content", "Conteúdo", "Konten", "Содержимое")) {
        ThemedSwitchRow(
            title = tr("Inicio sin fin", "Endless Home", "Início sem fim", "Beranda tanpa akhir", "Бесконечная лента"),
            description = tr("Al bajar se agregan novedades, listas y música parecida a la tuya", "Scrolling down adds releases, charts and music like yours", "Ao descer, entram novidades, paradas e músicas parecidas com as suas", "Gulir ke bawah untuk rilisan, tangga lagu, dan musik serupa", "При прокрутке добавляются новинки, чарты и похожая музыка"),
            checked = ui.endlessHome,
            onCheckedChange = { v -> update { it.copy(endlessHome = v) } }
        )
        ThemedSwitchRow(
            title = strings.homeRecentlyPlayed,
            description = tr("Muestra tus últimas canciones arriba", "Shows your latest songs at the top", "Mostra suas últimas músicas no topo", "Tampilkan lagu terakhir di atas", "Показывать последние песни сверху"),
            checked = ui.showRecents,
            onCheckedChange = { v -> update { it.copy(showRecents = v) } }
        )
        if (ui.showRecents) {
            ChoiceSetting(
                title = tr("Estilo de recientes", "Recents style", "Estilo dos recentes", "Gaya terbaru", "Вид недавних"),
                options = listOf(
                    RecentsStyle.COVERS to tr("Portadas", "Covers", "Capas", "Sampul", "Обложки"),
                    RecentsStyle.LIST to tr("Lista", "List", "Lista", "Daftar", "Список"),
                ),
                selected = ui.recentsStyle,
                onSelect = { v -> update { it.copy(recentsStyle = v) } }
            )
        }
    }
    SettingGroup(tr("Distribución", "Layout", "Layout", "Tata letak", "Расположение")) {
        ChoiceSetting(
            title = tr("Espaciado", "Spacing", "Espaçamento", "Jarak", "Отступы"),
            options = listOf(
                HomeDensity.COMPACT to tr("Compacto", "Compact", "Compacto", "Rapat", "Плотно"),
                HomeDensity.NORMAL to tr("Normal", "Normal", "Normal", "Normal", "Обычно"),
                HomeDensity.AIRY to tr("Amplio", "Airy", "Amplo", "Lega", "Свободно"),
            ),
            selected = ui.density,
            onSelect = { v -> update { it.copy(density = v) } }
        )
        ChoiceSetting(
            title = tr("Canciones por columna", "Songs per column", "Músicas por coluna", "Lagu per kolom", "Песен в столбце"),
            options = (2..5).map { it to "$it" },
            selected = ui.rowsPerColumn,
            onSelect = { v -> update { it.copy(rowsPerColumn = v) } },
            chips = false
        )
        SliderSetting(
            title = tr("Tamaño de las portadas", "Cover size", "Tamanho das capas", "Ukuran sampul", "Размер обложек"),
            value = ui.cardScale, range = 0.8f..1.4f, step = 0.05f, label = ::percent,
            onCommit = { v -> update { it.copy(cardScale = v) } }
        )
    }
    SettingGroup(tr("Navegación", "Navigation", "Navegação", "Navigasi", "Навигация")) {
        ChoiceSetting(
            title = tr("Pestaña al abrir la app", "Tab on launch", "Aba ao abrir o app", "Tab saat dibuka", "Вкладка при запуске"),
            options = listOf(
                StartTab.HOME to strings.navHome,
                StartTab.SEARCH to strings.navSearch,
                StartTab.LIBRARY to strings.navLibrary,
            ),
            selected = ui.startTab,
            onSelect = { v -> update { it.copy(startTab = v) } }
        )
        ThemedSwitchRow(
            title = tr("Nombres en la barra inferior", "Labels in the bottom bar", "Nomes na barra inferior", "Label di bilah bawah", "Подписи в нижней панели"),
            description = "",
            checked = ui.navLabels,
            onCheckedChange = { v -> update { it.copy(navLabels = v) } }
        )
    }
}

@Composable
private fun PlayerPage(viewModel: UnheardViewModel, prefs: UserPreferencesState) {
    val strings = LocalStrings.current
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    val sleep by viewModel.sleepMinutes.collectAsState()
    val off = tr("No", "Off", "Não", "Mati", "Выкл")
    val minutes = tr("min", "min", "min", "mnt", "мин")

    SettingGroup(tr("Temporizador para dormir", "Sleep timer", "Timer para dormir", "Timer tidur", "Таймер сна")) {
        ChoiceSetting(
            title = tr("Pausar la música en", "Pause the music in", "Pausar a música em", "Jeda musik dalam", "Остановить музыку через"),
            options = listOf(0, 10, 15, 30, 45, 60, 90).map { it to if (it == 0) off else "$it $minutes" },
            selected = sleep,
            onSelect = { viewModel.setSleepTimer(it) }
        )
    }
    SettingGroup(tr("Portada y fondo", "Cover and background", "Capa e fundo", "Sampul dan latar", "Обложка и фон")) {
        ChoiceSetting(
            title = tr("Forma de la portada", "Cover shape", "Formato da capa", "Bentuk sampul", "Форма обложки"),
            options = listOf(
                CoverShape.AUTO to tr("Del tema", "Theme", "Do tema", "Tema", "Тема"),
                CoverShape.ROUNDED to tr("Redondeada", "Rounded", "Arredondada", "Membulat", "Скруглённая"),
                CoverShape.SQUARE to tr("Recta", "Square", "Reta", "Kotak", "Квадратная"),
                CoverShape.VINYL to tr("Vinilo que gira", "Spinning vinyl", "Vinil girando", "Vinil berputar", "Вращающийся винил"),
            ),
            selected = ui.coverShape,
            onSelect = { v -> update { it.copy(coverShape = v) } }
        )
        ThemedSwitchRow(
            title = strings.shaderToggleTitle,
            description = strings.shaderToggleDesc,
            checked = prefs.shaderEnabled,
            onCheckedChange = { viewModel.setShaderEnabled(it) }
        )
        if (prefs.shaderEnabled) {
            SliderSetting(
                title = tr("Intensidad del fondo", "Background strength", "Intensidade do fundo", "Intensitas latar", "Яркость фона"),
                value = ui.shaderStrength, range = 0.2f..1f, step = 0.05f, label = ::percent,
                onCommit = { v -> update { it.copy(shaderStrength = v) } }
            )
        }
    }
    SettingGroup(tr("Barra de progreso", "Seek bar", "Barra de progresso", "Bilah progres", "Полоса прокрутки")) {
        ChoiceSetting(
            title = tr("Estilo", "Style", "Estilo", "Gaya", "Стиль"),
            options = listOf(
                SliderStyle.AUTO to tr("Del tema", "Theme", "Do tema", "Tema", "Тема"),
                SliderStyle.WAVE to tr("Onda", "Wave", "Onda", "Gelombang", "Волна"),
                SliderStyle.LINE to tr("Línea", "Line", "Linha", "Garis", "Линия"),
                SliderStyle.BAR to tr("Barra gruesa", "Thick bar", "Barra grossa", "Bilah tebal", "Толстая"),
            ),
            selected = ui.sliderStyle,
            onSelect = { v -> update { it.copy(sliderStyle = v) } }
        )
        ThemedSwitchRow(
            title = tr("Mostrar tiempo restante", "Show time left", "Mostrar tempo restante", "Tampilkan sisa waktu", "Показывать остаток"),
            description = tr("También cambia al tocar el tiempo en el reproductor", "Tapping the time in the player also switches it", "Também muda ao tocar no tempo no player", "Bisa juga dengan mengetuk waktu di pemutar", "Также переключается касанием времени в плеере"),
            checked = ui.remainingTime,
            onCheckedChange = { v -> update { it.copy(remainingTime = v) } }
        )
    }
    SettingGroup(tr("Gestos y pantalla", "Gestures and screen", "Gestos e tela", "Gestur dan layar", "Жесты и экран")) {
        ThemedSwitchRow(
            title = tr("Doble toque para dar me gusta", "Double tap to like", "Toque duplo para curtir", "Ketuk dua kali untuk suka", "Двойное касание ставит лайк"),
            description = "",
            checked = ui.doubleTapLike,
            onCheckedChange = { v -> update { it.copy(doubleTapLike = v) } }
        )
        ThemedSwitchRow(
            title = tr("Deslizar la portada para cambiar", "Swipe the cover to skip", "Deslizar a capa para trocar", "Geser sampul untuk ganti lagu", "Смахивать обложку для смены"),
            description = "",
            checked = ui.swipeToSkip,
            onCheckedChange = { v -> update { it.copy(swipeToSkip = v) } }
        )
        ThemedSwitchRow(
            title = tr("Me gusta en el mini reproductor", "Like button in the mini player", "Curtir no mini player", "Tombol suka di pemutar mini", "Лайк в мини-плеере"),
            description = "",
            checked = ui.miniLike,
            onCheckedChange = { v -> update { it.copy(miniLike = v) } }
        )
        ThemedSwitchRow(
            title = tr("Mantener la pantalla encendida", "Keep the screen on", "Manter a tela ligada", "Layar tetap menyala", "Не выключать экран"),
            description = tr("Solo con el reproductor abierto y sonando", "Only with the player open and playing", "Só com o player aberto e tocando", "Hanya saat pemutar terbuka dan berbunyi", "Только когда плеер открыт и играет"),
            checked = ui.keepScreenOn,
            onCheckedChange = { v -> update { it.copy(keepScreenOn = v) } }
        )
    }
}

@Composable
private fun LyricsPage(hasAi: Boolean) {
    LyricsPreview()
    Spacer(Modifier.height(14.dp))
    if (hasAi) TranslationSettings()
    LyricsSettingsPanel()
}

/** Everything about lyrics. Settings shows it as a page and the lyrics themselves as a quick panel. */
@Composable
internal fun LyricsSettingsPanel() {
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    SettingGroup(tr("Estilo", "Style", "Estilo", "Gaya", "Стиль")) {
        ChoiceSetting(
            title = tr("Modo", "Mode", "Modo", "Mode", "Режим"),
            options = listOf(
                LyricsMode.FLOW to tr("Cascada", "Flow", "Cascata", "Mengalir", "Поток"),
                LyricsMode.FOCUS to tr("Una a una", "One by one", "Uma a uma", "Satu per satu", "По одной"),
            ),
            selected = ui.lyricsMode,
            onSelect = { v -> update { it.copy(lyricsMode = v) } }
        )
        ChoiceSetting(
            title = tr("Alineación", "Alignment", "Alinhamento", "Perataan", "Выравнивание"),
            options = listOf(
                LyricsAlign.START to tr("Izquierda", "Left", "Esquerda", "Kiri", "Слева"),
                LyricsAlign.CENTER to tr("Centro", "Center", "Centro", "Tengah", "Центр"),
                LyricsAlign.END to tr("Derecha", "Right", "Direita", "Kanan", "Справа"),
            ),
            selected = ui.lyricsAlign,
            onSelect = { v -> update { it.copy(lyricsAlign = v) } }
        )
        ChoiceSetting(
            title = tr("Grosor", "Weight", "Espessura", "Ketebalan", "Толщина"),
            options = listOf(
                LyricsWeight.NORMAL to tr("Fino", "Regular", "Fina", "Biasa", "Тонкий"),
                LyricsWeight.SEMIBOLD to tr("Medio", "Medium", "Média", "Sedang", "Средний"),
                LyricsWeight.BOLD to tr("Grueso", "Bold", "Grossa", "Tebal", "Жирный"),
            ),
            selected = ui.lyricsWeight,
            onSelect = { v -> update { it.copy(lyricsWeight = v) } }
        )
        SliderSetting(
            title = tr("Tamaño", "Size", "Tamanho", "Ukuran", "Размер"),
            value = ui.lyricsSize, range = 18f..46f, step = 1f, label = { "${it.roundToInt()}" },
            onCommit = { v -> update { it.copy(lyricsSize = v) } }
        )
        SliderSetting(
            title = tr("Espacio entre líneas", "Line spacing", "Espaço entre linhas", "Jarak baris", "Интервал между строками"),
            value = ui.lyricsSpacing, range = 0.5f..2f, step = 0.1f, label = ::percent,
            onCommit = { v -> update { it.copy(lyricsSpacing = v) } }
        )
    }
    SettingGroup(tr("Color y efectos", "Color and effects", "Cor e efeitos", "Warna dan efek", "Цвет и эффекты")) {
        ThemedSwitchRow(
            title = tr("Usar el color de acento", "Use the accent color", "Usar a cor de destaque", "Gunakan warna aksen", "Акцентный цвет"),
            description = tr("Pinta lo que ya se cantó", "Paints what has been sung", "Pinta o que já foi cantado", "Mewarnai yang sudah dinyanyikan", "Окрашивает уже спетое"),
            checked = ui.lyricsAccent,
            onCheckedChange = { v -> update { it.copy(lyricsAccent = v) } }
        )
        SliderSetting(
            title = tr("Visibilidad de las otras líneas", "Visibility of other lines", "Visibilidade das outras linhas", "Keterlihatan baris lain", "Видимость других строк"),
            value = ui.lyricsDim, range = 0.1f..0.7f, step = 0.02f, label = ::percent,
            onCommit = { v -> update { it.copy(lyricsDim = v) } }
        )
        SliderSetting(
            title = tr("Oscurecer el fondo", "Darken the background", "Escurecer o fundo", "Gelapkan latar", "Затемнение фона"),
            value = ui.lyricsBackdrop, range = 0f..0.9f, step = 0.05f, label = ::percent,
            onCommit = { v -> update { it.copy(lyricsBackdrop = v) } }
        )
        ThemedSwitchRow(
            title = tr("Movimiento en ola", "Wave motion", "Movimento em onda", "Gerakan gelombang", "Движение волной"),
            description = tr("Las líneas suben una tras otra", "Lines rise one after another", "As linhas sobem uma após a outra", "Baris naik satu per satu", "Строки поднимаются одна за другой"),
            checked = ui.lyricsWave,
            onCheckedChange = { v -> update { it.copy(lyricsWave = v) } }
        )
        ThemedSwitchRow(
            title = tr("Resplandor", "Glow", "Brilho", "Cahaya", "Свечение"),
            description = tr("Usa más GPU", "Uses more GPU", "Usa mais GPU", "Memakai lebih banyak GPU", "Больше нагружает GPU"),
            checked = ui.lyricsGlow,
            onCheckedChange = { v -> update { it.copy(lyricsGlow = v) } }
        )
        ThemedSwitchRow(
            title = tr("Desenfocar líneas lejanas", "Blur distant lines", "Desfocar linhas distantes", "Buramkan baris jauh", "Размывать дальние строки"),
            description = tr("Usa más GPU. Requiere Android 12", "Uses more GPU. Needs Android 12", "Usa mais GPU. Requer Android 12", "Memakai lebih banyak GPU. Butuh Android 12", "Больше нагружает GPU. Нужен Android 12"),
            checked = ui.lyricsBlur,
            onCheckedChange = { v -> update { it.copy(lyricsBlur = v) } }
        )
    }
    SettingGroup(tr("Comportamiento", "Behavior", "Comportamento", "Perilaku", "Поведение")) {
        SliderSetting(
            title = tr("Ajuste de sincronía", "Sync offset", "Ajuste de sincronia", "Geser sinkronisasi", "Сдвиг синхронизации"),
            value = ui.lyricsOffsetMs / 1000f, range = -3f..3f, step = 0.1f,
            label = { String.format(Locale.US, "%+.1f s", it) },
            onCommit = { v -> update { it.copy(lyricsOffsetMs = (v * 1000f).roundToInt()) } }
        )
        SliderSetting(
            title = tr("Altura de la línea activa", "Height of the active line", "Altura da linha ativa", "Posisi baris aktif", "Положение активной строки"),
            value = ui.lyricsFocus, range = 0.15f..0.55f, step = 0.05f, label = ::percent,
            onCommit = { v -> update { it.copy(lyricsFocus = v) } }
        )
        ThemedSwitchRow(
            title = tr("Tocar para saltar", "Tap to seek", "Tocar para pular", "Ketuk untuk lompat", "Переход по касанию"),
            description = tr("Salta a la palabra o línea que toques", "Jumps to the word or line you tap", "Vai para a palavra ou linha tocada", "Lompat ke kata atau baris yang diketuk", "Переходит к слову или строке под пальцем"),
            checked = ui.lyricsTapSeek,
            onCheckedChange = { v -> update { it.copy(lyricsTapSeek = v) } }
        )
        ThemedSwitchRow(
            title = tr("Mostrar fuente y votos", "Show source and votes", "Mostrar fonte e votos", "Tampilkan sumber dan suara", "Показывать источник и голоса"),
            description = "",
            checked = ui.lyricsInfoBar,
            onCheckedChange = { v -> update { it.copy(lyricsInfoBar = v) } }
        )
    }
}

@Composable
private fun MotionPage(viewModel: UnheardViewModel, prefs: UserPreferencesState) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val ui = LocalUiSettings.current
    val update = LocalUpdateUi.current
    SettingGroup(tr("Movimiento", "Motion", "Movimento", "Gerakan", "Движение")) {
        ChoiceSetting(
            title = tr("Animaciones", "Animations", "Animações", "Animasi", "Анимации"),
            options = listOf(
                MotionLevel.FULL to tr("Completas", "Full", "Completas", "Penuh", "Полные"),
                MotionLevel.FAST to tr("Rápidas", "Fast", "Rápidas", "Cepat", "Быстрые"),
                MotionLevel.MINIMAL to tr("Mínimas", "Minimal", "Mínimas", "Minimal", "Минимум"),
            ),
            selected = ui.motion,
            onSelect = { v -> update { it.copy(motion = v) } }
        )
        val topRate = remember(context) { (context as? Activity)?.maxRefreshRate() ?: 60 }
        if (topRate > 60) {
            ThemedSwitchRow(
                title = tr("Máxima fluidez", "Maximum smoothness", "Fluidez máxima", "Kelancaran maksimal", "Максимальная плавность"),
                description = tr(
                    "Usa los $topRate Hz de tu pantalla en todas las animaciones. Gasta más batería",
                    "Uses all $topRate Hz of your screen for every animation. Takes more battery",
                    "Usa os $topRate Hz da sua tela em todas as animações. Gasta mais bateria",
                    "Memakai $topRate Hz layarmu untuk semua animasi. Lebih boros baterai",
                    "Все анимации на $topRate Гц вашего экрана. Расходует больше батареи"
                ),
                checked = ui.highRefresh,
                onCheckedChange = { v -> update { it.copy(highRefresh = v) } }
            )
        } else {
            Text(
                text = tr(
                    "Tu pantalla llega a 60 Hz y las animaciones ya los usan todos.",
                    "Your screen reaches 60 Hz and the animations already use all of them.",
                    "Sua tela chega a 60 Hz e as animações já usam todos.",
                    "Layarmu mencapai 60 Hz dan animasi sudah memakai semuanya.",
                    "Ваш экран работает на 60 Гц, и анимации уже используют их все."
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = LocalUnheardTokens.current.textSecondary
            )
        }
        ThemedSwitchRow(
            title = tr("Efectos de desenfoque", "Blur effects", "Efeitos de desfoque", "Efek blur", "Эффекты размытия"),
            description = tr("Las canciones se enfocan al aparecer", "Songs come into focus as they appear", "As músicas entram em foco ao surgir", "Lagu menjadi fokus saat muncul", "Песни наводятся на резкость при появлении"),
            checked = ui.blur,
            onCheckedChange = { v -> update { it.copy(blur = v) } }
        )
        ThemedSwitchRow(
            title = strings.shaderToggleTitle,
            description = strings.shaderToggleDesc,
            checked = prefs.shaderEnabled,
            onCheckedChange = { viewModel.setShaderEnabled(it) }
        )
        ThemedSwitchRow(
            title = tr("Vibración al tocar", "Touch vibration", "Vibração ao tocar", "Getaran sentuhan", "Виброотклик"),
            description = "",
            checked = ui.haptics,
            onCheckedChange = { v -> update { it.copy(haptics = v) } }
        )
    }
    SettingGroup {
        Text(
            text = tr(
                "¿Va lento? Apaga de una vez lo que más gasta: desenfoques, fondo animado y efectos de las letras.",
                "Running slow? Turn off the heaviest effects at once: blur, animated background and lyrics effects.",
                "Está lento? Desligue de uma vez o que mais pesa: desfoques, fundo animado e efeitos das letras.",
                "Terasa lambat? Matikan sekaligus yang paling berat: blur, latar animasi, dan efek lirik.",
                "Тормозит? Отключите самое тяжёлое сразу: размытие, живой фон и эффекты текста."
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = LocalUnheardTokens.current.textSecondary
        )
        ThemedActionPillButton(
            text = tr("Ahorrar recursos", "Save resources", "Economizar recursos", "Hemat sumber daya", "Экономить ресурсы"),
            showArrowUpRight = false,
            onClick = {
                viewModel.setShaderEnabled(false)
                update {
                    it.copy(
                        blur = false,
                        motion = MotionLevel.FAST,
                        highRefresh = false,
                        glassQuality = GlassQuality.LIGHT,
                        lyricsGlow = false,
                        lyricsBlur = false,
                    )
                }
            }
        )
    }
}

@Composable
private fun AccountsPage(viewModel: UnheardViewModel, prefs: UserPreferencesState) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()
    var showYtmWebView by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    if (showYtmWebView) {
        YtmLoginWebViewDialog(
            onDismiss = { showYtmWebView = false },
            onCookiesCaptured = { cookies ->
                viewModel.saveYoutubeMusicCookies(cookies)
                showYtmWebView = false
            }
        )
    }

    ThemedCard {
        Text("Unheard", style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
        Spacer(Modifier.height(4.dp))
        if (prefs.unheardUsername.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = String.format(strings.loginUnheardConnectedAs, prefs.unheardUsername),
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                    modifier = Modifier.weight(1f)
                )
                ThemedActionPillButton(
                    text = strings.settingsDisconnectBtn,
                    showArrowUpRight = false,
                    onClick = { viewModel.disconnectUnheardAccount() }
                )
            }
        } else {
            Text(
                text = strings.settingsUnheardNotConnected,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemedTextField(
                    value = code,
                    onValueChange = { code = formatUnheardTokenInput(it) },
                    placeholder = strings.loginUnheardCodePlaceholder,
                    modifier = Modifier.weight(1f)
                )
                ThemedActionPillButton(
                    text = strings.settingsConnectBtn,
                    showArrowUpRight = false,
                    enabled = code.length == 13,
                    onClick = {
                        scope.launch {
                            val ok = viewModel.verifyAndSaveUnheardCode(code).isSuccess
                            if (ok) code = ""
                            error = if (ok) null else strings.loginUnheardInvalidCode
                        }
                    }
                )
            }
            error?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Color(0xFFFFB4AB))
            }
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = tokens.borderSubtle)
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("YouTube Music", style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
                Text(
                    text = if (prefs.ytmConnected) strings.settingsYtmConnected else strings.settingsYtmNotConnected,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )
            }
            Spacer(Modifier.width(10.dp))
            ThemedActionPillButton(
                text = if (prefs.ytmConnected) strings.settingsDisconnectBtn else strings.settingsConnectBtn,
                showArrowUpRight = !prefs.ytmConnected,
                onClick = { if (prefs.ytmConnected) viewModel.disconnectYoutubeMusic() else showYtmWebView = true }
            )
        }
    }
}

@Composable
private fun StoragePage(viewModel: UnheardViewModel) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    var cleared by remember { mutableStateOf(false) }
    SettingGroup(strings.settingsStorageSection) {
        Text(strings.settingsClearCacheDesc, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
        ThemedActionPillButton(
            text = strings.settingsClearCacheBtn,
            showArrowUpRight = false,
            onClick = {
                viewModel.clearCacheAndHistory()
                cleared = true
            }
        )
        if (cleared) {
            Text(strings.settingsCacheClearedMsg, style = MaterialTheme.typography.bodyMedium, color = tokens.textPrimary)
        }
    }
}

@Composable
private fun AboutPage(viewModel: UnheardViewModel, onRestartOnboarding: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val update = LocalUpdateUi.current
    var askReset by remember { mutableStateOf(false) }

    if (askReset) {
        ConfirmDialog(
            title = tr("¿Restablecer los ajustes?", "Reset the settings?", "Redefinir os ajustes?", "Atur ulang setelan?", "Сбросить настройки?"),
            text = tr("Vuelven a sus valores de fábrica los ajustes de apariencia, inicio, reproductor, letras y animación. Tu tema, tus cuentas y tu música no cambian.", "Appearance, Home, player, lyrics and motion go back to their defaults. Your theme, accounts and music stay as they are.", "Aparência, início, player, letras e animação voltam ao padrão. Seu tema, suas contas e sua música não mudam.", "Tampilan, beranda, pemutar, lirik, dan animasi kembali ke bawaan. Tema, akun, dan musikmu tidak berubah.", "Внешний вид, главная, плеер, текст и анимация вернутся к исходным. Тема, аккаунты и музыка не изменятся."),
            confirm = tr("Restablecer", "Reset", "Redefinir", "Atur ulang", "Сбросить"),
            onConfirm = { update { UiSettings() } },
            onDismiss = { askReset = false }
        )
    }

    SettingGroup(strings.settingsOnboardingSection) {
        Text(strings.settingsRestartOnboardingDesc, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
        ThemedSecondaryButton(text = strings.settingsRestartOnboardingBtn, onClick = onRestartOnboarding)
        ThemedSecondaryButton(
            text = tr("Restablecer ajustes", "Reset settings", "Redefinir ajustes", "Atur ulang setelan", "Сбросить настройки"),
            onClick = { askReset = true }
        )
    }
    Text(
        text = "Unheard v${BuildConfig.VERSION_NAME}\nunheard-core v${viewModel.coreVersion}",
        color = tokens.textMuted,
        fontFamily = tokens.monoFont,
        fontSize = 12.sp,
        lineHeight = 18.sp,
        modifier = Modifier.padding(4.dp)
    )
}
