package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chose.unheard.R
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.components.AmbientShaderBackground
import com.chose.unheard.ui.components.CheckmarkVector
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.brutalistHardShadow
import com.chose.unheard.ui.theme.AlbertSansFamily
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Screen 2 — Tema (based faithfully on Tema/{Material, Simple, Neo-brutalista}.jpeg).
 * - Driven by a single 60fps lifecycle-aware clock read only inside Canvas / graphicsLayer (zero recompositions!).
 * - STRICT ONBOARDING RULE: AmbientShaderBackground is rendered ONLY on this screen during onboarding.
 */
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
    val lifecycleOwner = LocalLifecycleOwner.current

    var clockSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { now ->
                    if (lastNanos != 0L) {
                        val dt = ((now - lastNanos).coerceAtMost(64_000_000L)) / 1_000_000_000f
                        clockSec = (clockSec + dt) % 3600f
                    }
                    lastNanos = now
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background)
    ) {
        AnimatedVisibility(
            visible = shaderEnabled,
            enter = fadeIn(tween(380)),
            exit = fadeOut(tween(280)),
            modifier = Modifier.fillMaxSize()
        ) {
            AmbientShaderBackground(
                style = selectedStyle,
                modifier = Modifier.fillMaxSize()
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 16.dp)
        ) {
            ThemedBackButton(onClick = onBack)

            Spacer(Modifier.height(22.dp))

            Text(
                text = tokens.formatHeading(strings.themeTitle),
                style = MaterialTheme.typography.displayMedium,
                color = tokens.textPrimary,
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = strings.themeSubtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.textSecondary,
            )

            Spacer(Modifier.height(24.dp))

            ThemeOptionCard(
                title = strings.themeExpressiveName,
                description = strings.themeExpressiveDesc,
                badgeText = strings.badgeSelected,
                isSelected = selectedStyle == AppThemeStyle.EXPRESIVO,
                onClick = { onSelectStyle(AppThemeStyle.EXPRESIVO) },
                miniPlayer = {
                    ExpressiveMiniPlayerPreview(
                        animate = selectedStyle == AppThemeStyle.EXPRESIVO,
                        clockProvider = { clockSec },
                    )
                }
            )

            Spacer(Modifier.height(14.dp))

            ThemeOptionCard(
                title = strings.themeSimpleName,
                description = strings.themeSimpleDesc,
                badgeText = strings.badgeSelected,
                isSelected = selectedStyle == AppThemeStyle.SIMPLE,
                onClick = { onSelectStyle(AppThemeStyle.SIMPLE) },
                miniPlayer = {
                    SimpleMiniPlayerPreview(
                        animate = selectedStyle == AppThemeStyle.SIMPLE,
                        clockProvider = { clockSec },
                    )
                }
            )

            Spacer(Modifier.height(14.dp))

            ThemeOptionCard(
                title = strings.themeBrutalistName,
                description = strings.themeBrutalistDesc,
                badgeText = strings.badgeSelected,
                isSelected = selectedStyle == AppThemeStyle.BRUTALISTA,
                onClick = { onSelectStyle(AppThemeStyle.BRUTALISTA) },
                miniPlayer = {
                    BrutalistMiniPlayerPreview(
                        animate = selectedStyle == AppThemeStyle.BRUTALISTA,
                        clockProvider = { clockSec },
                    )
                }
            )

            Spacer(Modifier.height(16.dp))

            ThemedCard(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tokens.formatHeading(strings.shaderToggleTitle),
                            style = MaterialTheme.typography.titleMedium,
                            color = tokens.textPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = strings.shaderToggleDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = shaderEnabled,
                        onCheckedChange = onToggleShader,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = Color.White,
                            uncheckedThumbColor = Color(0xFF9E9EA6),
                            uncheckedTrackColor = Color(0xFF232327),
                            uncheckedBorderColor = tokens.borderSubtle,
                        )
                    )
                }
            }

            Spacer(Modifier.height(22.dp))

            ThemedPrimaryButton(
                text = strings.btnChooseTheme,
                onClick = onConfirmTheme
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ThemeOptionCard(
    title: String,
    description: String,
    badgeText: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    miniPlayer: @Composable () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA

    ThemedCard(
        selected = isSelected,
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 10.dp)
            ) {
                if (isSelected) {
                    SelectedPillBadge(text = badgeText, isBrutal = isBrutal)
                    Spacer(Modifier.height(10.dp))
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemeRadioCircle(selected = isSelected)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tokens.formatHeading(title),
                            style = MaterialTheme.typography.titleLarge,
                            color = tokens.textPrimary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }

            miniPlayer()
        }
    }
}

@Composable
private fun SelectedPillBadge(text: String, isBrutal: Boolean) {
    val tokens = LocalUnheardTokens.current
    if (isBrutal) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .background(Color.White)
                .padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color.Black)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = text.uppercase(),
                color = Color.Black,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                letterSpacing = 0.5.sp,
            )
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(tokens.badgeFill)
                .padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            CheckmarkVector(color = tokens.onBadgeFill, size = 12.dp)
            Spacer(Modifier.width(5.dp))
            Text(
                text = text,
                color = tokens.onBadgeFill,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun ThemeRadioCircle(selected: Boolean) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .border(
                BorderStroke(
                    width = if (selected) 2.dp else 1.5.dp,
                    color = if (selected) Color.White else Color(0xFF7C7C84)
                ),
                CircleShape
            )
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun ExpressiveMiniPlayerPreview(
    animate: Boolean,
    clockProvider: () -> Float,
) {
    Column(
        modifier = Modifier
            .width(138.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF2D2D33))
            .border(BorderStroke(1.dp, Color(0xFF45454E)), RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xFF17171A))
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_unheard_material),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(Color.White),
                    modifier = Modifier.size(15.dp)
                )
            }
            Spacer(Modifier.width(7.dp))
            Column {
                Text(
                    text = "Unheard",
                    color = Color.White,
                    fontFamily = AlbertSansFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                )
                Text(
                    text = "Unheard",
                    color = Color(0xFFB5B5BE),
                    fontFamily = AlbertSansFamily,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
        ) {
            val tSec = if (animate) clockProvider() else 0.4f
            val path = Path()
            val midY = size.height / 2f
            val amp = size.height * 0.34f
            val phase = tSec * 3.1f
            val steps = 32
            for (i in 0..steps) {
                val u = i.toFloat() / steps
                val x = u * size.width
                val y = midY + sin(u * 3.0f * PI.toFloat() * 2f - phase) * amp
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = Color(0xFFDADAE2),
                style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        Spacer(Modifier.height(7.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth()
        ) {
            MiniSkipGlyph(isNext = false, color = Color(0xFFD8D8E0))
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        val s = if (animate) 1f + 0.06f * sin(clockProvider() * 3.6f) else 1f
                        scaleX = s
                        scaleY = s
                    }
                    .clip(CircleShape)
                    .background(Color(0xFFEAEAF0))
            ) {
                MiniPauseGlyph(color = Color(0xFF151518))
            }
            MiniSkipGlyph(isNext = true, color = Color(0xFFD8D8E0))
        }
    }
}

@Composable
private fun SimpleMiniPlayerPreview(
    animate: Boolean,
    clockProvider: () -> Float,
) {
    Column(
        modifier = Modifier
            .width(138.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0A0A0C))
            .border(BorderStroke(1.dp, Color(0xFF3E3E44)), RoundedCornerShape(14.dp))
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(BorderStroke(1.dp, Color(0xFF787880)), RoundedCornerShape(6.dp))
            )
            Spacer(Modifier.width(7.dp))
            Column {
                Text(
                    text = "Unheard",
                    color = Color.White,
                    fontFamily = AlbertSansFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                )
                Text(
                    text = "Unheard",
                    color = Color(0xFF9E9EA6),
                    fontFamily = AlbertSansFamily,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        ) {
            val activeProgress = if (animate) {
                0.5f + 0.30f * sin(clockProvider() * 1.6f)
            } else {
                0.38f
            }
            val y = size.height / 2f
            val dotX = size.width * activeProgress
            drawLine(
                color = Color(0xFF3A3A40),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White,
                start = Offset(0f, y),
                end = Offset(dotX, y),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = Color.White,
                radius = 3.dp.toPx(),
                center = Offset(dotX, y)
            )
        }

        Spacer(Modifier.height(8.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly,
            modifier = Modifier.fillMaxWidth()
        ) {
            MiniSkipGlyph(isNext = false, color = Color.White)
            MiniPauseGlyph(color = Color.White)
            MiniSkipGlyph(isNext = true, color = Color.White)
        }
    }
}

@Composable
private fun BrutalistMiniPlayerPreview(
    animate: Boolean,
    clockProvider: () -> Float,
) {
    Box(
        modifier = Modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .brutalistHardShadow(enabled = true, shadowColor = Color.White, offset = 4.dp)
    ) {
        Column(
            modifier = Modifier
                .width(136.dp)
                .background(Color.Black)
                .border(BorderStroke(1.8.dp, Color.White))
                .padding(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .border(BorderStroke(1.5.dp, Color.White))
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(13.dp)
                            .graphicsLayer {
                                if (animate) {
                                    // Stepped mechanical tick rotation for Neo-brutalist feel
                                    val step = (clockProvider() * 2.5f).toInt()
                                    rotationZ = (step % 8) * 22.5f
                                }
                            }
                    ) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val r = size.minDimension * 0.46f
                        for (k in 0 until 4) {
                            val angle = (k * PI / 4.0).toFloat()
                            val dx = cos(angle) * r
                            val dy = sin(angle) * r
                            drawLine(
                                color = Color.White,
                                start = Offset(cx - dx, cy - dy),
                                end = Offset(cx + dx, cy + dy),
                                strokeWidth = 1.3.dp.toPx()
                            )
                        }
                    }
                }
                Spacer(Modifier.width(7.dp))
                Column {
                    Text(
                        text = "Unheard",
                        color = Color.White,
                        fontFamily = AlbertSansFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                    )
                    Text(
                        text = "Unheard",
                        color = Color(0xFFB5B5BC),
                        fontFamily = AlbertSansFamily,
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                    )
                }
            }

            Spacer(Modifier.height(9.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                val activeProgress = if (animate) {
                    val stepped = ((clockProvider() * 2.0f).toInt() % 6)
                    0.22f + stepped * 0.11f
                } else {
                    0.42f
                }
                val y = size.height / 2f
                val dotX = size.width * activeProgress
                drawLine(
                    color = Color(0xFF45454B),
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 2.4.dp.toPx()
                )
                drawLine(
                    color = Color.White,
                    start = Offset(0f, y),
                    end = Offset(dotX, y),
                    strokeWidth = 2.4.dp.toPx()
                )
                drawCircle(
                    color = Color.White,
                    radius = 3.8.dp.toPx(),
                    center = Offset(dotX, y)
                )
            }

            Spacer(Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth()
            ) {
                MiniSkipGlyph(isNext = false, color = Color.White)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                ) {
                    MiniPlayTriangleGlyph(color = Color.Black)
                }
                MiniSkipGlyph(isNext = true, color = Color.White)
            }
        }
    }
}

@Composable
private fun MiniPauseGlyph(color: Color) {
    Canvas(modifier = Modifier.size(10.dp)) {
        val w = size.width
        val h = size.height
        val bar = 2.dp.toPx()
        drawLine(color, Offset(w * 0.30f, h * 0.16f), Offset(w * 0.30f, h * 0.84f), strokeWidth = bar, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.70f, h * 0.16f), Offset(w * 0.70f, h * 0.84f), strokeWidth = bar, cap = StrokeCap.Round)
    }
}

@Composable
private fun MiniPlayTriangleGlyph(color: Color) {
    Canvas(modifier = Modifier.size(9.dp)) {
        val p = Path().apply {
            moveTo(size.width * 0.25f, size.height * 0.15f)
            lineTo(size.width * 0.85f, size.height * 0.50f)
            lineTo(size.width * 0.25f, size.height * 0.85f)
            close()
        }
        drawPath(p, color)
    }
}

@Composable
private fun MiniSkipGlyph(isNext: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(10.dp)) {
        val w = size.width
        val h = size.height
        val bar = 1.6.dp.toPx()
        if (isNext) {
            val p = Path().apply {
                moveTo(w * 0.15f, h * 0.18f)
                lineTo(w * 0.72f, h * 0.50f)
                lineTo(w * 0.15f, h * 0.82f)
                close()
            }
            drawPath(p, color)
            drawLine(color, Offset(w * 0.82f, h * 0.18f), Offset(w * 0.82f, h * 0.82f), strokeWidth = bar)
        } else {
            drawLine(color, Offset(w * 0.18f, h * 0.18f), Offset(w * 0.18f, h * 0.82f), strokeWidth = bar)
            val p = Path().apply {
                moveTo(w * 0.85f, h * 0.18f)
                lineTo(w * 0.28f, h * 0.50f)
                lineTo(w * 0.85f, h * 0.82f)
                close()
            }
            drawPath(p, color)
        }
    }
}
