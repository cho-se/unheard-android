package com.chose.unheard.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.stringsForLanguage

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
) {
    val isExpressive: Boolean get() = style == AppThemeStyle.EXPRESIVO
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
    }
}

/** Rebuilds the tonal ladder of Expresivo around the accent of the song that is playing. */
fun UnheardDesignTokens.tintedBy(accent: Color): UnheardDesignTokens {
    fun tone(amount: Float) = lerp(Color(0xFF0B0B0B), accent, amount)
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
        onPrimaryFill = lerp(Color.Black, accent, 0.14f),
        borderStrong = accent,
        textPrimary = lerp(Color.White, accent, 0.08f),
        textSecondary = lerp(Color(0xFFCBCBCB), accent, 0.20f),
        textMuted = lerp(Color(0xFFA0A0A0), accent, 0.14f),
    )
}

val LocalUnheardTokens = staticCompositionLocalOf {
    tokensForStyle(AppThemeStyle.SIMPLE, AppLanguage.ES)
}

@Composable
fun UnheardTheme(
    style: AppThemeStyle,
    language: AppLanguage,
    content: @Composable () -> Unit,
) {
    val tokens = tokensForStyle(style, language)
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
    val titleWeight = if (expressive) FontWeight.Bold else FontWeight.SemiBold
    val typography = Typography(
        displayMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = titleWeight,
            fontSize = if (expressive) 46.sp else 38.sp,
            lineHeight = if (expressive) 50.sp else 43.sp,
            letterSpacing = (-1.2).sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = titleWeight,
            fontSize = if (expressive) 32.sp else 26.sp,
            lineHeight = if (expressive) 37.sp else 31.sp,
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

    CompositionLocalProvider(
        LocalUnheardTokens provides tokens,
        LocalStrings provides strings,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}
