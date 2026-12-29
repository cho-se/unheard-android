package com.chose.unheard.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.LocalUnheardTokens

/**
 * Draws the neo-brutalist hard white offset shadow when active theme is BRUTALISTA.
 */
fun Modifier.brutalistHardShadow(
    enabled: Boolean,
    shadowColor: Color = Color.White,
    offset: Dp = 5.dp,
): Modifier = if (!enabled) {
    this
} else {
    this.drawBehind {
        val px = offset.toPx()
        drawRect(
            color = shadowColor,
            topLeft = Offset(px, px),
            size = Size(size.width, size.height)
        )
    }
}

@Composable
fun ThemedCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val shape = RoundedCornerShape(tokens.cardRadius)
    val bgColor = if (selected) tokens.cardSelectedSurface else tokens.cardSurface
    val borderColor = if (selected) tokens.borderStrong else tokens.borderSubtle
    val borderW = if (selected) tokens.selectedBorderWidth else tokens.borderWidth
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && tokens.style == AppThemeStyle.EXPRESIVO) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "card_spring"
    )

    Box(
        modifier = modifier
            .scale(scale)
            .padding(
                end = if (isBrutal) tokens.hardShadowOffset else 0.dp,
                bottom = if (isBrutal) tokens.hardShadowOffset else 0.dp
            )
            .brutalistHardShadow(
                enabled = isBrutal,
                shadowColor = Color.White,
                offset = tokens.hardShadowOffset
            )
    ) {
        val baseMod = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bgColor, shape)
            .border(BorderStroke(borderW, borderColor), shape)
            .let { mod ->
                if (onClick != null) {
                    mod.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    mod
                }
            }
            .padding(contentPadding)

        Column(modifier = baseMod, content = content)
    }
}

@Composable
fun ThemedPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val shape = RoundedCornerShape(tokens.buttonRadius)

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && tokens.style == AppThemeStyle.EXPRESIVO) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "primary_btn_spring"
    )

    val fill = if (enabled) tokens.primaryFill else tokens.disabledFill
    val textColor = if (enabled) tokens.onPrimaryFill else tokens.onDisabledFill
    val shadowColor = if (enabled) Color.White else Color(0xFF3A3A3E)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .padding(
                end = if (isBrutal) tokens.hardShadowOffset else 0.dp,
                bottom = if (isBrutal) tokens.hardShadowOffset else 0.dp
            )
            .brutalistHardShadow(
                enabled = isBrutal,
                shadowColor = shadowColor,
                offset = tokens.hardShadowOffset
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(shape)
                .background(fill, shape)
                .let { mod ->
                    if (isBrutal) {
                        // Black 2.4dp frame separates white fill from hard white drop shadow (per Neo-brutalista.jpeg)
                        val frameColor = if (enabled) Color.Black else Color(0xFF626268)
                        mod.border(BorderStroke(2.4.dp, frameColor), shape)
                    } else {
                        mod
                    }
                }
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 24.dp)
        ) {
            Text(
                text = tokens.formatHeading(text),
                color = textColor,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (isBrutal) 18.sp else 17.sp,
                letterSpacing = if (isBrutal) 0.8.sp else 0.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun ThemedSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val shape = RoundedCornerShape(tokens.buttonRadius)

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && tokens.style == AppThemeStyle.EXPRESIVO) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "secondary_btn_spring"
    )

    val borderColor = when (tokens.style) {
        AppThemeStyle.EXPRESIVO -> Color(0xFF70707A)
        AppThemeStyle.SIMPLE -> Color.White
        AppThemeStyle.BRUTALISTA -> Color.White
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .scale(scale)
            .padding(
                end = if (isBrutal) tokens.hardShadowOffset else 0.dp,
                bottom = if (isBrutal) tokens.hardShadowOffset else 0.dp
            )
            .brutalistHardShadow(
                enabled = isBrutal,
                shadowColor = Color.White,
                offset = tokens.hardShadowOffset
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .clip(shape)
                .background(
                    if (tokens.style == AppThemeStyle.EXPRESIVO) Color(0xFF0E0E10) else Color.Black,
                    shape
                )
                .border(BorderStroke(if (isBrutal) 2.4.dp else 1.2.dp, borderColor), shape)
                .clickable(
                    enabled = enabled,
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 24.dp)
        ) {
            Text(
                text = tokens.formatHeading(text),
                color = tokens.textPrimary,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (isBrutal) 18.sp else 17.sp,
                letterSpacing = if (isBrutal) 0.8.sp else 0.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun ThemedBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current

    when (tokens.style) {
        AppThemeStyle.EXPRESIVO -> {
            Surface(
                onClick = onClick,
                shape = CircleShape,
                color = Color(0xFF1F1F23),
                modifier = modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ArrowBackVector(color = tokens.textPrimary)
                }
            }
        }

        AppThemeStyle.SIMPLE -> {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClick)
            ) {
                ArrowBackVector(color = Color.White)
            }
        }

        AppThemeStyle.BRUTALISTA -> {
            Box(
                modifier = modifier
                    .padding(end = 5.dp, bottom = 5.dp)
                    .brutalistHardShadow(enabled = true, shadowColor = Color.White, offset = 5.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .background(Color.Black)
                        .border(BorderStroke(2.4.dp, Color.White))
                        .clickable(onClick = onClick)
                ) {
                    ArrowBackVector(color = Color.White)
                }
            }
        }
    }
}

@Composable
fun ThemedSectionBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    when (tokens.style) {
        AppThemeStyle.EXPRESIVO -> {
            Box(
                modifier = modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(tokens.sectionPillFill)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = text,
                    color = tokens.onSectionPillFill,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                )
            }
        }

        AppThemeStyle.SIMPLE -> {
            Text(
                text = text,
                color = Color.White,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                modifier = modifier
            )
        }

        AppThemeStyle.BRUTALISTA -> {
            Box(
                modifier = modifier
                    .background(Color.White)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = text.uppercase(),
                    color = Color.Black,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    letterSpacing = 0.6.sp,
                )
            }
        }
    }
}

@Composable
fun ThemedActionPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showArrowUpRight: Boolean = true,
    enabled: Boolean = true,
) {
    val tokens = LocalUnheardTokens.current
    when (tokens.style) {
        AppThemeStyle.EXPRESIVO -> {
            Surface(
                onClick = onClick,
                enabled = enabled,
                shape = RoundedCornerShape(999.dp),
                color = if (enabled) Color.White else tokens.disabledFill,
                modifier = modifier
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp)
                ) {
                    Text(
                        text = text,
                        color = if (enabled) Color.Black else tokens.onDisabledFill,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    if (showArrowUpRight) {
                        Spacer(Modifier.width(8.dp))
                        ArrowUpRightVector(
                            color = if (enabled) Color.Black else tokens.onDisabledFill,
                            size = 14.dp
                        )
                    }
                }
            }
        }

        AppThemeStyle.SIMPLE -> {
            Surface(
                onClick = onClick,
                enabled = enabled,
                shape = RoundedCornerShape(999.dp),
                color = Color.Black,
                border = BorderStroke(1.3.dp, if (enabled) Color.White else tokens.borderSubtle),
                modifier = modifier
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 11.dp)
                ) {
                    Text(
                        text = text,
                        color = if (enabled) Color.White else tokens.textMuted,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    if (showArrowUpRight) {
                        Spacer(Modifier.width(8.dp))
                        ArrowUpRightVector(
                            color = if (enabled) Color.White else tokens.textMuted,
                            size = 14.dp
                        )
                    }
                }
            }
        }

        AppThemeStyle.BRUTALISTA -> {
            Box(
                modifier = modifier
                    .padding(end = 4.dp, bottom = 4.dp)
                    .brutalistHardShadow(enabled = true, shadowColor = Color.White, offset = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .background(Color.White)
                        .border(BorderStroke(2.dp, Color.Black))
                        .clickable(enabled = enabled, onClick = onClick)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = text.uppercase(),
                        color = Color.Black,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        letterSpacing = 0.6.sp,
                    )
                    if (showArrowUpRight) {
                        Spacer(Modifier.width(8.dp))
                        ArrowUpRightVector(color = Color.Black, size = 14.dp)
                    }
                }
            }
        }
    }
}

@Composable
fun ThemedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    useMonospace: Boolean = true,
    singleLine: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val shape = RoundedCornerShape(tokens.inputRadius)
    val font = if (useMonospace || isBrutal) tokens.monoFont else tokens.bodyFont

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(shape)
            .background(tokens.inputSurface, shape)
            .border(
                BorderStroke(
                    width = if (isBrutal) 2.dp else 1.dp,
                    color = if (isBrutal) Color.White else tokens.borderSubtle
                ),
                shape
            )
            .padding(horizontal = 16.dp)
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = tokens.textMuted,
                    fontFamily = font,
                    fontSize = 16.sp,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                cursorBrush = SolidColor(Color.White),
                textStyle = TextStyle(
                    color = tokens.textPrimary,
                    fontFamily = font,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (trailingContent != null) {
            Spacer(Modifier.width(8.dp))
            trailingContent()
        }
    }
}

@Composable
fun ArrowBackVector(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 2.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        // Horizontal shaft
        drawLine(
            color = color,
            start = Offset(w * 0.85f, h * 0.5f),
            end = Offset(w * 0.16f, h * 0.5f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Upper wing
        drawLine(
            color = color,
            start = Offset(w * 0.46f, h * 0.20f),
            end = Offset(w * 0.15f, h * 0.5f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        // Lower wing
        drawLine(
            color = color,
            start = Offset(w * 0.46f, h * 0.80f),
            end = Offset(w * 0.15f, h * 0.5f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun ArrowUpRightVector(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 1.9.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawLine(
            color = color,
            start = Offset(w * 0.18f, h * 0.82f),
            end = Offset(w * 0.82f, h * 0.18f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.34f, h * 0.18f),
            end = Offset(w * 0.82f, h * 0.18f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(w * 0.82f, h * 0.18f),
            end = Offset(w * 0.82f, h * 0.66f),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun CheckmarkVector(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 2.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.16f, h * 0.54f)
            lineTo(w * 0.41f, h * 0.78f)
            lineTo(w * 0.85f, h * 0.24f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}
