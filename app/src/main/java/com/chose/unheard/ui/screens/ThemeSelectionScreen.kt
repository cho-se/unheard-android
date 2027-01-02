package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.components.AmbientShaderBackground
import com.chose.unheard.ui.components.EqualizerGlyph
import com.chose.unheard.ui.components.MorphingPlayButton
import com.chose.unheard.ui.components.SkipTrackGlyph
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSwitchRow
import com.chose.unheard.ui.components.themedSurface
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberFrameClock
import com.chose.unheard.ui.theme.tokensForStyle
import kotlin.math.PI
import kotlin.math.sin

/** Step 2, the only onboarding step that shows the ambient shader. */
@Composable
fun ThemeSelectionScreen(
    selectedStyle: AppThemeStyle,
    shaderEnabled: Boolean,
    onSelectStyle: (AppThemeStyle) -> Unit,
    onToggleShader: (Boolean) -> Unit,
    onBack: () -> Unit,
    onConfirmTheme: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val backdrop = animateColorAsState(tokens.background, UnheardMotion.fade(420), label = "theme_backdrop")

    OnboardingScaffold(
        step = 2,
        title = strings.themeTitle,
        subtitle = strings.themeSubtitle,
        onBack = onBack,
        backdrop = {
            Box(Modifier.fillMaxSize().drawBehind { drawRect(backdrop.value) })
            AnimatedVisibility(
                visible = shaderEnabled,
                enter = fadeIn(UnheardMotion.fade(380)),
                exit = fadeOut(UnheardMotion.fade(280)),
                modifier = Modifier.fillMaxSize()
            ) {
                AmbientShaderBackground(style = selectedStyle, modifier = Modifier.fillMaxSize())
            }
        },
        actions = { ThemedPrimaryButton(text = strings.btnChooseTheme, onClick = onConfirmTheme) }
    ) {
        ThemeOption(
            style = AppThemeStyle.EXPRESIVO,
            title = strings.themeExpressiveName,
            description = strings.themeExpressiveDesc,
            selected = selectedStyle == AppThemeStyle.EXPRESIVO,
            onSelect = { onSelectStyle(AppThemeStyle.EXPRESIVO) }
        )
        Spacer(Modifier.height(12.dp))
        ThemeOption(
            style = AppThemeStyle.SIMPLE,
            title = strings.themeSimpleName,
            description = strings.themeSimpleDesc,
            selected = selectedStyle == AppThemeStyle.SIMPLE,
            onSelect = { onSelectStyle(AppThemeStyle.SIMPLE) }
        )
        Spacer(Modifier.height(12.dp))
        ThemeOption(
            style = AppThemeStyle.LIQUID_GLASS,
            title = "Liquid Glass",
            description = tr(
                "Cristal que curva lo que hay detrás",
                "Glass that bends what is behind it",
                "Vidro que curva o que está atrás",
                "Kaca yang membiaskan isi di baliknya",
                "Стекло, преломляющее всё за собой"
            ),
            warning = glassWarningText(),
            selected = selectedStyle == AppThemeStyle.LIQUID_GLASS,
            onSelect = { onSelectStyle(AppThemeStyle.LIQUID_GLASS) }
        )
        Spacer(Modifier.height(12.dp))
        ThemedCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp)) {
            ThemedSwitchRow(
                title = strings.shaderToggleTitle,
                description = strings.shaderToggleDesc,
                checked = shaderEnabled,
                onCheckedChange = onToggleShader
            )
        }
    }
}

/**
 * Each option is drawn with the tokens of the theme it stands for, whichever one is active, and opens
 * a live player while selected.
 */
@Composable
private fun ThemeOption(
    style: AppThemeStyle,
    title: String,
    description: String,
    selected: Boolean,
    onSelect: () -> Unit,
    warning: String? = null,
) {
    val lang = LocalStrings.current.lang
    val own = remember(style, lang) { tokensForStyle(style, lang) }
    val interaction = remember { MutableInteractionSource() }

    CompositionLocalProvider(LocalUnheardTokens provides own) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    interactionSource = interaction,
                    indication = null,
                    role = Role.RadioButton,
                    onClick = onSelect
                )
                .themedSurface(
                    fill = if (own.isExpressive) own.cardSurface else own.background,
                    radius = if (own.isExpressive && !selected) 24.dp else own.cardRadius,
                    border = if (selected) own.borderStrong else own.borderSubtle,
                    borderWidth = if (selected) 1.5.dp else 0.75.dp
                )
                .padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = own.textPrimary,
                        fontFamily = own.headingFont,
                        fontWeight = if (own.isExpressive) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = if (own.isExpressive) 26.sp else 20.sp,
                        letterSpacing = (-0.5).sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = description,
                        color = own.textSecondary,
                        fontFamily = own.bodyFont,
                        fontSize = 14.sp,
                    )
                }
                Spacer(Modifier.width(12.dp))
                SelectionMark(selected)
            }
            AnimatedVisibility(
                visible = selected,
                enter = expandVertically(UnheardMotion.expand(style, IntSize.VisibilityThreshold)) +
                    fadeIn(UnheardMotion.fade()),
                exit = shrinkVertically(UnheardMotion.expand(style, IntSize.VisibilityThreshold)) +
                    fadeOut(UnheardMotion.fade(140))
            ) {
                Column {
                    LivePlayerPreview(modifier = Modifier.padding(top = 18.dp))
                    if (warning != null) {
                        Text(
                            text = "${glassWarningTitle()}. $warning",
                            color = own.textPrimary,
                            fontFamily = own.bodyFont,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectionMark(selected: Boolean) {
    val tokens = LocalUnheardTokens.current
    val t = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "radio"
    )
    Canvas(Modifier.size(24.dp)) {
        val w = 2.dp.toPx()
        drawCircle(
            color = if (t.value > 0.5f) tokens.primaryFill else tokens.textMuted,
            radius = size.minDimension / 2f - w / 2f,
            style = Stroke(w)
        )
        if (t.value > 0f) drawCircle(tokens.primaryFill, radius = 6.dp.toPx() * t.value)
    }
}

/** Working miniature of the real player: same play button, same equalizer, same motion tokens. */
@Composable
private fun LivePlayerPreview(modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    var playing by remember { mutableStateOf(true) }
    val isPlaying = remember { { playing } }
    val clock = rememberFrameClock(running = isPlaying)
    val coverScale = animateFloatAsState(
        targetValue = if (playing) 1f else 0.92f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "preview_cover"
    )
    val amplitude = animateFloatAsState(
        targetValue = if (playing) 1f else 0f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "preview_wave"
    )
    val wave = remember { Path() }

    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(76.dp)
                    .graphicsLayer {
                        scaleX = coverScale.value
                        scaleY = coverScale.value
                    }
                    .themedSurface(
                        fill = if (tokens.isExpressive) tokens.primaryFill else tokens.cardSelectedSurface,
                        radius = if (tokens.isExpressive) 26.dp else 6.dp
                    )
            ) {
                Image(
                    painter = painterResource(
                        if (tokens.isExpressive) R.drawable.ic_unheard_material else R.drawable.ic_unheard_guitar
                    ),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(
                        if (tokens.isExpressive) tokens.onPrimaryFill else tokens.textPrimary
                    ),
                    modifier = Modifier
                        .size(46.dp)
                        // 0.2 turns on the shared clock keeps the wrap seamless.
                        .graphicsLayer { if (tokens.isExpressive) rotationZ = clock.floatValue * 0.2f * 57.29578f }
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Unheard",
                    color = tokens.textPrimary,
                    fontFamily = tokens.headingFont,
                    fontWeight = if (tokens.isExpressive) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = if (tokens.isExpressive) 22.sp else 18.sp,
                    letterSpacing = (-0.4).sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(8.dp))
                EqualizerGlyph(color = tokens.primaryFill, size = 20.dp, playing = isPlaying)
            }
        }

        Spacer(Modifier.height(16.dp))

        Canvas(Modifier.fillMaxWidth().height(16.dp)) {
            // Loops over the same 200π clock, so the head never jumps except at the track's end.
            val x = size.width * (0.18f + (clock.floatValue * 0.02f) % 0.74f)
            val y = size.height / 2f
            if (tokens.isExpressive) {
                val amp = 4.dp.toPx() * amplitude.value
                val step = 4.dp.toPx()
                val k = (2.0 * PI).toFloat() / 26.dp.toPx()
                wave.rewind()
                var px = 0f
                wave.moveTo(0f, y + amp * sin(-clock.floatValue * 4f))
                while (px < x - 8.dp.toPx()) {
                    px += step
                    wave.lineTo(px, y + amp * sin(px * k - clock.floatValue * 4f))
                }
                drawPath(wave, tokens.primaryFill, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
                drawLine(
                    tokens.secondaryFill,
                    Offset(x + 8.dp.toPx(), y),
                    Offset(size.width - 2.dp.toPx(), y),
                    4.dp.toPx(),
                    StrokeCap.Round
                )
                drawRoundRect(
                    tokens.primaryFill,
                    Offset(x - 2.dp.toPx(), 0f),
                    Size(4.dp.toPx(), size.height),
                    CornerRadius(2.dp.toPx())
                )
            } else {
                val line = 2.dp.toPx()
                drawLine(tokens.borderSubtle, Offset(0f, y), Offset(size.width, y), line)
                drawLine(tokens.primaryFill, Offset(0f, y), Offset(x, y), line)
                drawCircle(tokens.primaryFill, lerpFloat(3.dp.toPx(), 4.dp.toPx(), amplitude.value), Offset(x, y))
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            SkipTrackGlyph(isNext = false, color = tokens.textPrimary, size = 22.dp)
            MorphingPlayButton(
                isPlaying = playing,
                isBuffering = false,
                onClick = { playing = !playing },
                size = if (tokens.isExpressive) 64.dp else 52.dp
            )
            SkipTrackGlyph(isNext = true, color = tokens.textPrimary, size = 22.dp)
        }
    }
}
