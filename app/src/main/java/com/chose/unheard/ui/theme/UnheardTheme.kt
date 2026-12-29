package com.chose.unheard.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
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
import java.util.Locale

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

val OswaldDisplayFamily = FontFamily(
    Font(R.font.oswald_semibold, FontWeight.SemiBold),
    Font(R.font.oswald_bold, FontWeight.Bold),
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
    val primaryFill: Color,
    val onPrimaryFill: Color,
    val disabledFill: Color,
    val onDisabledFill: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val borderSubtle: Color,
    val borderStrong: Color,
    val badgeFill: Color,
    val onBadgeFill: Color,
    val sectionPillFill: Color,
    val onSectionPillFill: Color,
    val cardRadius: Dp,
    val buttonRadius: Dp,
    val inputRadius: Dp,
    val borderWidth: Dp,
    val selectedBorderWidth: Dp,
    val hardShadowOffset: Dp,
    val uppercaseTitles: Boolean,
    val headingFont: FontFamily,
    val bodyFont: FontFamily,
    val monoFont: FontFamily,
) {
    fun formatHeading(raw: String): String =
        if (uppercaseTitles) raw.uppercase(Locale.getDefault()) else raw
}

fun tokensForStyle(style: AppThemeStyle, lang: AppLanguage): UnheardDesignTokens {
    val sans = sansFamilyForLanguage(lang)
    return when (style) {
        AppThemeStyle.EXPRESIVO -> UnheardDesignTokens(
            style = AppThemeStyle.EXPRESIVO,
            background = Color(0xFF0E0E10),
            cardSurface = Color(0xFF1B1B1E),
            cardSelectedSurface = Color(0xFF252529),
            inputSurface = Color(0xFF151518),
            primaryFill = Color(0xFFF5F5F7),
            onPrimaryFill = Color(0xFF0E0E10),
            disabledFill = Color(0xFF212125),
            onDisabledFill = Color(0xFF606068),
            textPrimary = Color(0xFFF5F5F7),
            textSecondary = Color(0xFFC4C4CC),
            textMuted = Color(0xFF7D7D87),
            borderSubtle = Color(0xFF303036),
            borderStrong = Color(0xFFDCDCE2),
            badgeFill = Color(0xFFE6E6EC),
            onBadgeFill = Color(0xFF101013),
            sectionPillFill = Color(0xFF2E2E34),
            onSectionPillFill = Color(0xFFE6E6EC),
            cardRadius = 24.dp,
            buttonRadius = 999.dp,
            inputRadius = 14.dp,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.8.dp,
            hardShadowOffset = 0.dp,
            uppercaseTitles = false,
            headingFont = sans,
            bodyFont = sans,
            monoFont = JetBrainsMonoFamily,
        )

        AppThemeStyle.SIMPLE -> UnheardDesignTokens(
            style = AppThemeStyle.SIMPLE,
            background = Color(0xFF000000),
            cardSurface = Color(0xFF000000),
            cardSelectedSurface = Color(0xFF050505),
            inputSurface = Color(0xFF000000),
            primaryFill = Color(0xFFFFFFFF),
            onPrimaryFill = Color(0xFF000000),
            disabledFill = Color(0xFF1C1C1E),
            onDisabledFill = Color(0xFF636366),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFD1D1D6),
            textMuted = Color(0xFF8E8E93),
            borderSubtle = Color(0xFF38383A),
            borderStrong = Color(0xFFFFFFFF),
            badgeFill = Color(0xFFFFFFFF),
            onBadgeFill = Color(0xFF000000),
            sectionPillFill = Color.Transparent,
            onSectionPillFill = Color(0xFFFFFFFF),
            cardRadius = 24.dp,
            buttonRadius = 999.dp,
            inputRadius = 14.dp,
            borderWidth = 1.dp,
            selectedBorderWidth = 1.8.dp,
            hardShadowOffset = 0.dp,
            uppercaseTitles = false,
            headingFont = sans,
            bodyFont = sans,
            monoFont = JetBrainsMonoFamily,
        )

        AppThemeStyle.BRUTALISTA -> UnheardDesignTokens(
            style = AppThemeStyle.BRUTALISTA,
            background = Color(0xFF000000),
            cardSurface = Color(0xFF000000),
            cardSelectedSurface = Color(0xFF000000),
            inputSurface = Color(0xFF000000),
            primaryFill = Color(0xFFFFFFFF),
            onPrimaryFill = Color(0xFF000000),
            disabledFill = Color(0xFF2B2B2E),
            onDisabledFill = Color(0xFF6E6E74),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFE5E5EA),
            textMuted = Color(0xFF8E8E95),
            borderSubtle = Color(0xFFFFFFFF),
            borderStrong = Color(0xFFFFFFFF),
            badgeFill = Color(0xFFFFFFFF),
            onBadgeFill = Color(0xFF000000),
            sectionPillFill = Color(0xFFFFFFFF),
            onSectionPillFill = Color(0xFF000000),
            cardRadius = 0.dp,
            buttonRadius = 0.dp,
            inputRadius = 0.dp,
            borderWidth = 2.4.dp,
            selectedBorderWidth = 2.4.dp,
            hardShadowOffset = 5.dp,
            uppercaseTitles = true,
            headingFont = OswaldDisplayFamily,
            bodyFont = JetBrainsMonoFamily,
            monoFont = JetBrainsMonoFamily,
        )
    }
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

    val typography = Typography(
        displayMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (style == AppThemeStyle.BRUTALISTA) 44.sp else 40.sp,
            lineHeight = if (style == AppThemeStyle.BRUTALISTA) 48.sp else 46.sp,
            letterSpacing = if (style == AppThemeStyle.BRUTALISTA) 0.6.sp else (-0.8).sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 34.sp,
        ),
        titleLarge = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (style == AppThemeStyle.BRUTALISTA) 21.sp else 20.sp,
            lineHeight = 26.sp,
            letterSpacing = if (style == AppThemeStyle.BRUTALISTA) 0.4.sp else (-0.2).sp,
        ),
        titleMedium = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 17.sp,
            lineHeight = 22.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = tokens.bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = if (style == AppThemeStyle.BRUTALISTA) 15.sp else 16.sp,
            lineHeight = 23.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = tokens.bodyFont,
            fontWeight = FontWeight.Normal,
            fontSize = if (style == AppThemeStyle.BRUTALISTA) 13.sp else 14.sp,
            lineHeight = 20.sp,
        ),
        labelLarge = TextStyle(
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (style == AppThemeStyle.BRUTALISTA) 18.sp else 17.sp,
            letterSpacing = if (style == AppThemeStyle.BRUTALISTA) 0.8.sp else 0.sp,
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
