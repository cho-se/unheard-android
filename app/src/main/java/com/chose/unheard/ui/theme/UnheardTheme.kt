package com.chose.unheard.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AccentMode
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.CustomTheme
import com.chose.unheard.data.FontChoice
import com.chose.unheard.data.MotionLevel
import com.chose.unheard.data.UiSettings
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.stringsForLanguage
import kotlinx.coroutines.delay

val AlbertSansFamily = FontFamily(
    Font(R.font.albert_sans_regular, FontWeight.Normal),
    Font(R.font.albert_sans_semibold, FontWeight.SemiBold),
    Font(R.font.albert_sans_bold, FontWeight.Bold),
)

val NotoSansFamily = FontFamily(
    Font(R.font.noto_sans_regular, FontWeight.Normal),
    Font(R.font.noto_sans_semibold, FontWeight.SemiBold),
    Font(R.font.noto_sans_bold, FontWeight.Bold),
)

val JetBrainsMonoFamily = FontFamily(
    Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
    Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

fun sansFamilyForLanguage(lang: AppLanguage): FontFamily =
    if (lang == AppLanguage.RU) NotoSansFamily else AlbertSansFamily

fun sansFamilyForText(text: String, activeLang: AppLanguage): FontFamily {
    val hasCyrillic = text.any { it in '\u0400'..'\u04FF' }
    return if (hasCyrillic || activeLang == AppLanguage.RU) NotoSansFamily else AlbertSansFamily
}

@Immutable
data class UnheardDesignTokens(
    val style: AppThemeStyle,
    val background: Color,
    val cardSurface: Color,
    val cardSelectedSurface: Color,
    val inputSurface: Color,
    val navSurface: Color,
    val primaryFill: Color,
    val onPrimaryFill: Color,
    val secondaryFill: Color,
    val disabledFill: Color,
    val onDisabledFill: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val cardRadius: Dp,
    val buttonRadius: Dp,
    val inputRadius: Dp,
    val thumbRadius: Dp,
    val coverRadius: Dp,
    val borderWidth: Dp,
    val selectedBorderWidth: Dp,
    val headingFont: FontFamily,
    val bodyFont: FontFamily,
    val monoFont: FontFamily,
    /** Dressed by a [CustomTheme]: its colours stay, and a song can only change the accent. */
    val isCustom: Boolean = false,
    /** The accent comes from the song unless the user chose otherwise. */
    val followsSong: Boolean = style != AppThemeStyle.SIMPLE,
) {
    /** Round shapes and springs, which Expresivo and Liquid Glass have in common. */
    val isExpressive: Boolean get() = style != AppThemeStyle.SIMPLE

    /** Solid tonal blocks that change shape under the finger. Only Expresivo is made of them. */
    val isMaterial: Boolean get() = style == AppThemeStyle.EXPRESIVO
    val isGlass: Boolean get() = style == AppThemeStyle.LIQUID_GLASS
}

fun tokensForStyle(style: AppThemeStyle, lang: AppLanguage): UnheardDesignTokens {
    val sans = sansFamilyForLanguage(lang)
    return when (style) {
        // Warm wood tones taken from the guitar mark: depth comes from tonal steps, not from borders.
        AppThemeStyle.EXPRESIVO -> UnheardDesignTokens(
            style = AppThemeStyle.EXPRESIVO,
            background = Color(0xFF12100E),
            cardSurface = Color(0xFF1F1B18),
            cardSelectedSurface = Color(0xFF332B24),
            inputSurface = Color(0xFF2A2521),
            navSurface = Color(0xFF1A1714),
            primaryFill = Color(0xFFFFDDB8),
            onPrimaryFill = Color(0xFF2B1B08),
            secondaryFill = Color(0xFF40352B),
            disabledFill = Color(0xFF2A2521),
            onDisabledFill = Color(0xFF8A7F75),
            textPrimary = Color(0xFFF7EFE7),
            textSecondary = Color(0xFFD3C6BA),
            textMuted = Color(0xFFA3978C),
            borderSubtle = Color(0xFF3A332D),
            borderStrong = Color(0xFFFFDDB8),
            cardRadius = 28.dp,
            buttonRadius = 29.dp,
            inputRadius = 26.dp,
            thumbRadius = 14.dp,
            coverRadius = 36.dp,
            borderWidth = 0.dp,
            selectedBorderWidth = 0.dp,
            headingFont = sans,
            bodyFont = sans,
            monoFont = JetBrainsMonoFamily,
        )

        AppThemeStyle.SIMPLE -> UnheardDesignTokens(
            style = AppThemeStyle.SIMPLE,
            background = Color(0xFF000000),
            cardSurface = Color(0xFF000000),
            cardSelectedSurface = Color(0xFF141414),
            inputSurface = Color(0xFF141414),
            navSurface = Color(0xFF000000),
            primaryFill = Color(0xFFFFFFFF),
            onPrimaryFill = Color(0xFF000000),
            secondaryFill = Color(0xFF1F1F1F),
            disabledFill = Color(0xFF1F1F1F),
            onDisabledFill = Color(0xFF7C7C85),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFA1A1AA),
            textMuted = Color(0xFF85858E),
            borderSubtle = Color(0xFF2A2A2A),
            borderStrong = Color(0xFFFFFFFF),
            cardRadius = 16.dp,
            buttonRadius = 14.dp,
            inputRadius = 14.dp,
            thumbRadius = 6.dp,
            coverRadius = 10.dp,
            borderWidth = 0.75.dp,
            selectedBorderWidth = 1.dp,
            headingFont = sans,
            bodyFont = sans,
            monoFont = JetBrainsMonoFamily,
        )

        // Cards are plain translucent sheets with a lit rim. Only the floating bars sample what is behind.
        AppThemeStyle.LIQUID_GLASS -> UnheardDesignTokens(
            style = AppThemeStyle.LIQUID_GLASS,
            background = Color(0xFF070A12),
            cardSurface = Color(0x14FFFFFF),
            cardSelectedSurface = Color(0x2BFFFFFF),
            inputSurface = Color(0x1CFFFFFF),
            navSurface = Color(0xFF131824),
            primaryFill = Color(0xFFBFDCFF),
            onPrimaryFill = Color(0xFF08192B),
            secondaryFill = Color(0x26FFFFFF),
            disabledFill = Color(0x14FFFFFF),
            onDisabledFill = Color(0xFF8C95A6),
            textPrimary = Color(0xFFF6F9FF),
            textSecondary = Color(0xFFCAD3E2),
            textMuted = Color(0xFF9CA7BA),
            borderSubtle = Color(0x2EFFFFFF),
            borderStrong = Color(0xFFBFDCFF),
            cardRadius = 30.dp,
            buttonRadius = 29.dp,
            inputRadius = 26.dp,
            thumbRadius = 14.dp,
            coverRadius = 38.dp,
            borderWidth = 0.75.dp,
            selectedBorderWidth = 1.25.dp,
            headingFont = sans,
            bodyFont = sans,
            monoFont = JetBrainsMonoFamily,
        )
    }
}

/** Colours of a custom theme over the shapes of the style it is based on. */
internal fun UnheardDesignTokens.dressed(theme: CustomTheme): UnheardDesignTokens {
    val page = Color(theme.background)
    val low = Color(theme.surface)
    val high = Color(theme.surfaceHigh)
    val strong = Color(theme.accent)
    val words = Color(theme.text)
    val quiet = Color(theme.textSecondary)
    // Panels of Liquid Glass let the background through.
    fun panel(color: Color, alpha: Float) = if (isGlass) color.copy(alpha = alpha) else color
    return copy(
        background = page,
        cardSurface = panel(low, 0.50f),
        cardSelectedSurface = panel(high, 0.72f),
        inputSurface = panel(lerp(low, high, 0.5f), 0.55f),
        navSurface = lerp(page, low, 0.6f),
        primaryFill = strong,
        onPrimaryFill = Color(theme.onAccent),
        secondaryFill = panel(lerp(high, words, 0.07f), 0.70f),
        disabledFill = panel(lerp(low, high, 0.5f), 0.45f),
        onDisabledFill = lerp(quiet, page, 0.35f),
        textPrimary = words,
        textSecondary = quiet,
        textMuted = lerp(quiet, page, 0.18f),
        borderSubtle = panel(Color(theme.border), 0.70f),
        borderStrong = strong,
        isCustom = true,
        followsSong = theme.accentFromSong,
    )
}

/** Applies the user's own choices on top of a theme. */
private fun UnheardDesignTokens.personalised(ui: UiSettings): UnheardDesignTokens {
    val family = when (ui.font) {
        FontChoice.SANS -> headingFont
        FontChoice.SYSTEM -> FontFamily.Default
        FontChoice.SERIF -> FontFamily.Serif
        FontChoice.MONO -> JetBrainsMonoFamily
    }
    return copy(
        cardRadius = cardRadius * ui.cornerScale,
        buttonRadius = buttonRadius * ui.cornerScale,
        inputRadius = inputRadius * ui.cornerScale,
        thumbRadius = thumbRadius * ui.cornerScale,
        coverRadius = coverRadius * ui.cornerScale,
        headingFont = family,
        bodyFont = family,
    ).blackened(ui)
}

private fun UnheardDesignTokens.blackened(ui: UiSettings): UnheardDesignTokens =
    if (ui.amoledBlack) copy(background = Color.Black, navSurface = Color.Black) else this

/** Accent picked by the user, or the one of the song when the theme or the user asks for it. */
fun UnheardDesignTokens.accented(ui: UiSettings, songAccent: Color?): UnheardDesignTokens {
    val accent = when (ui.accentMode) {
        AccentMode.AUTO -> songAccent.takeIf { followsSong }
        AccentMode.SONG -> songAccent
        AccentMode.FIXED -> Color(ui.accentColor)
    } ?: return this
    return tintedBy(accent).blackened(ui)
}

/** Rebuilds the colours of a theme around one accent. Simple keeps its pure black surfaces. */
private fun UnheardDesignTokens.tintedBy(accent: Color): UnheardDesignTokens {
    fun tone(amount: Float) = lerp(Color(0xFF0B0B0B), accent, amount)
    val onAccent = lerp(Color.Black, accent, 0.14f)
    if (!isExpressive || isCustom) return copy(primaryFill = accent, onPrimaryFill = onAccent, borderStrong = accent)
    if (isGlass) {
        fun sheet(alpha: Float) = lerp(Color.White, accent, 0.40f).copy(alpha = alpha)
        return copy(
            background = tone(0.04f),
            navSurface = tone(0.10f),
            cardSurface = sheet(0.08f),
            inputSurface = sheet(0.11f),
            disabledFill = sheet(0.08f),
            cardSelectedSurface = sheet(0.18f),
            borderSubtle = sheet(0.20f),
            secondaryFill = sheet(0.16f),
            primaryFill = accent,
            onPrimaryFill = onAccent,
            borderStrong = accent,
            textPrimary = lerp(Color.White, accent, 0.06f),
            textSecondary = lerp(Color(0xFFD2D2D2), accent, 0.18f),
            textMuted = lerp(Color(0xFFA8A8A8), accent, 0.16f),
        )
    }
    return copy(
        background = tone(0.03f),
        navSurface = tone(0.07f),
        cardSurface = tone(0.09f),
        inputSurface = tone(0.14f),
        disabledFill = tone(0.14f),
        cardSelectedSurface = tone(0.18f),
        borderSubtle = tone(0.20f),
        secondaryFill = tone(0.24f),
        primaryFill = accent,
        onPrimaryFill = onAccent,
        borderStrong = accent,
        textPrimary = lerp(Color.White, accent, 0.08f),
        textSecondary = lerp(Color(0xFFCBCBCB), accent, 0.20f),
        textMuted = lerp(Color(0xFFA0A0A0), accent, 0.14f),
    )
}

private fun lerp(from: UnheardDesignTokens, to: UnheardDesignTokens, t: Float): UnheardDesignTokens = to.copy(
    background = lerp(from.background, to.background, t),
    cardSurface = lerp(from.cardSurface, to.cardSurface, t),
    cardSelectedSurface = lerp(from.cardSelectedSurface, to.cardSelectedSurface, t),
    inputSurface = lerp(from.inputSurface, to.inputSurface, t),
    navSurface = lerp(from.navSurface, to.navSurface, t),
    primaryFill = lerp(from.primaryFill, to.primaryFill, t),
    onPrimaryFill = lerp(from.onPrimaryFill, to.onPrimaryFill, t),
    secondaryFill = lerp(from.secondaryFill, to.secondaryFill, t),
    disabledFill = lerp(from.disabledFill, to.disabledFill, t),
    onDisabledFill = lerp(from.onDisabledFill, to.onDisabledFill, t),
    textPrimary = lerp(from.textPrimary, to.textPrimary, t),
    textSecondary = lerp(from.textSecondary, to.textSecondary, t),
    textMuted = lerp(from.textMuted, to.textMuted, t),
    borderSubtle = lerp(from.borderSubtle, to.borderSubtle, t),
    borderStrong = lerp(from.borderStrong, to.borderStrong, t),
)

private const val TINT_STEPS = 12
private const val TINT_STEP_MS = 75L

/**
 * Glides from one set of colours to the next. Every step recomposes whatever reads a colour, so there are
 * a dozen of them over 900 ms instead of one per frame: cheap enough for a slow phone, and close enough
 * together to be seen as one movement.
 */
@Composable
internal fun rememberSmoothTokens(target: UnheardDesignTokens): UnheardDesignTokens {
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        val from = shown
        if (from.style == target.style && from != target && UnheardMotion.level != MotionLevel.MINIMAL) {
            for (step in 1 until TINT_STEPS) {
                val t = step / TINT_STEPS.toFloat()
                shown = lerp(from, target, t * t * (3f - 2f * t))
                delay(TINT_STEP_MS)
            }
        }
        shown = target
    }
    // Another style changes the shapes too, and half of each would look broken.
    return if (shown.style == target.style) shown else target
}

val LocalUnheardTokens = staticCompositionLocalOf {
    tokensForStyle(AppThemeStyle.SIMPLE, AppLanguage.ES)
}

val LocalUiSettings = staticCompositionLocalOf { UiSettings() }

private object NoHaptics : HapticFeedback {
    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
}

@Composable
fun UnheardTheme(
    style: AppThemeStyle,
    language: AppLanguage,
    ui: UiSettings,
    custom: CustomTheme? = null,
    content: @Composable () -> Unit,
) {
    // Set before anything below asks for an animation spec.
    UnheardMotion.level = ui.motion
    val tokens = remember(style, language, ui, custom) {
        val base = tokensForStyle(style, language)
        (if (custom != null) base.dressed(custom) else base).personalised(ui)
    }
    val strings = stringsForLanguage(language)

    val colorScheme = darkColorScheme(
        primary = tokens.primaryFill,
        onPrimary = tokens.onPrimaryFill,
        background = tokens.background,
        onBackground = tokens.textPrimary,
        surface = tokens.cardSurface,
        onSurface = tokens.textPrimary,
        surfaceVariant = tokens.cardSelectedSurface,
        onSurfaceVariant = tokens.textSecondary,
        outline = tokens.borderSubtle,
    )

    // Expresivo leans on size and weight contrast, Simple on tighter and quieter steps.
    val expressive = tokens.isExpressive
    val titleWeight = if (tokens.isMaterial) FontWeight.Bold else FontWeight.SemiBold
    val typography = Typography(
        displayMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = titleWeight,
            fontSize = if (tokens.isMaterial) 46.sp else if (expressive) 42.sp else 38.sp,
            lineHeight = if (tokens.isMaterial) 50.sp else if (expressive) 46.sp else 43.sp,
            letterSpacing = (-1.2).sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = titleWeight,
            fontSize = if (tokens.isMaterial) 32.sp else if (expressive) 29.sp else 26.sp,
            lineHeight = if (tokens.isMaterial) 37.sp else if (expressive) 34.sp else 31.sp,
            letterSpacing = (-0.7).sp,
        ),
        titleLarge = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = titleWeight,
            fontSize = if (expressive) 22.sp else 18.sp,
            lineHeight = if (expressive) 27.sp else 24.sp,
            letterSpacing = (-0.3).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 21.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = tokens.bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 16.sp,
            lineHeight = 23.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = tokens.bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 20.sp,
        ),
        labelLarge = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = titleWeight,
            fontSize = if (expressive) 17.sp else 16.sp,
        ),
    )

    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalUnheardTokens provides tokens,
        LocalUiSettings provides ui,
        LocalStrings provides strings,
        LocalHapticFeedback provides if (ui.haptics) LocalHapticFeedback.current else NoHaptics,
        LocalDensity provides remember(density, ui.textScale) {
            if (ui.textScale == 1f) density else Density(density.density, density.fontScale * ui.textScale)
        },
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
