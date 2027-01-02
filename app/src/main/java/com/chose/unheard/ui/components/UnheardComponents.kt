package com.chose.unheard.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress

/**
 * Fill, border and corner radius animated purely in the draw phase, so surfaces morph between
 * selection states and between themes without relayout. Radii above half the height become pills.
 */
@Composable
fun Modifier.themedSurface(
    fill: Color,
    radius: Dp,
    border: Color = Color.Transparent,
    borderWidth: Dp = 0.dp,
): Modifier {
    val style = LocalUnheardTokens.current.style
    val glass = LocalUnheardTokens.current.isGlass
    val fillState = animateColorAsState(fill, UnheardMotion.fade(), label = "surface_fill")
    val borderState = animateColorAsState(border, UnheardMotion.fade(), label = "surface_border")
    val radiusState = animateDpAsState(
        radius,
        UnheardMotion.micro(style, Dp.VisibilityThreshold),
        label = "surface_radius"
    )
    return drawBehind {
        val r = radiusState.value.toPx().coerceIn(0f, size.minDimension / 2f)
        drawRoundRect(fillState.value, cornerRadius = CornerRadius(r))
        val w = borderWidth.toPx()
        if (w > 0f && borderState.value.alpha > 0f) {
            drawRoundRect(
                brush = if (glass) glassRim(borderState.value, size.height) else SolidColor(borderState.value),
                topLeft = Offset(w / 2f, w / 2f),
                size = Size(size.width - w, size.height - w),
                cornerRadius = CornerRadius((r - w / 2f).coerceAtLeast(0f)),
                style = Stroke(w)
            )
        }
    }
}

/** Light falls from above: the rim of a glass sheet is bright at the top and almost gone at the bottom. */
fun glassRim(color: Color, height: Float): Brush = Brush.verticalGradient(
    0f to color.copy(alpha = (color.alpha * 1.7f).coerceAtMost(1f)),
    0.45f to color.copy(alpha = color.alpha * 0.45f),
    1f to color.copy(alpha = color.alpha * 0.8f),
    startY = 0f,
    endY = height
)

/** Corner radius of a shape that is not in the theme tokens, scaled by the user's own preference. */
@Composable
@ReadOnlyComposable
fun scaledCorner(radius: Dp): Dp = radius * LocalUiSettings.current.cornerScale

/** Fades content out at its top and bottom edges. One offscreen buffer for the whole container. */
fun Modifier.verticalEdgeFade(top: Dp, bottom: Dp): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithCache {
        val topPx = top.toPx()
        val bottomPx = bottom.toPx()
        val topBrush = Brush.verticalGradient(
            listOf(Color.Transparent, Color.Black), startY = 0f, endY = topPx
        )
        val bottomBrush = Brush.verticalGradient(
            listOf(Color.Black, Color.Transparent), startY = size.height - bottomPx, endY = size.height
        )
        onDrawWithContent {
            drawContent()
            drawRect(topBrush, size = Size(size.width, topPx), blendMode = BlendMode.DstIn)
            drawRect(
                bottomBrush,
                topLeft = Offset(0f, size.height - bottomPx),
                size = Size(size.width, bottomPx),
                blendMode = BlendMode.DstIn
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
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .themedInteractivePress(tokens.style, interactionSource)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            role = Role.Button,
                            onClick = onClick
                        )
                } else {
                    Modifier
                }
            )
            .themedSurface(
                fill = if (selected) tokens.cardSelectedSurface else tokens.cardSurface,
                radius = tokens.cardRadius,
                border = if (selected) tokens.borderStrong else tokens.borderSubtle,
                borderWidth = if (selected) tokens.selectedBorderWidth else tokens.borderWidth
            )
            .padding(contentPadding),
        content = content
    )
}

@Composable
private fun ThemedButtonBase(
    text: String,
    fill: Color,
    textColor: Color,
    border: Color,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
) {
    val tokens = LocalUnheardTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .themedInteractivePress(tokens.style, interactionSource, enabled)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .themedSurface(
                fill = fill,
                // Expresivo squares off under the finger and springs back into a pill.
                radius = if (pressed && enabled && tokens.isMaterial) minOf(16.dp, tokens.buttonRadius) else tokens.buttonRadius,
                border = border,
                borderWidth = 1.dp
            )
            .padding(horizontal = 24.dp)
    ) {
        Text(
            text = text,
            color = textColor,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
    ThemedButtonBase(
        text = text,
        fill = if (enabled) tokens.primaryFill else tokens.disabledFill,
        textColor = if (enabled) tokens.onPrimaryFill else tokens.onDisabledFill,
        border = if (tokens.isGlass) Color.White.copy(alpha = 0.55f) else Color.Transparent,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
fun ThemedSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val tokens = LocalUnheardTokens.current
    ThemedButtonBase(
        text = text,
        fill = if (tokens.isExpressive) tokens.secondaryFill else Color.Transparent,
        textColor = tokens.textPrimary,
        border = if (tokens.isMaterial) Color.Transparent else tokens.borderSubtle,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
fun ThemedBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .themedInteractivePress(tokens.style, interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = strings.backContentDesc,
                role = Role.Button,
                onClick = onClick
            )
            .themedSurface(
                fill = if (tokens.isExpressive) tokens.secondaryFill else Color.Transparent,
                radius = if (tokens.isExpressive) 24.dp else tokens.buttonRadius,
                border = if (tokens.isMaterial) Color.Transparent else tokens.borderSubtle,
                borderWidth = 0.75.dp
            )
    ) {
        ArrowBackVector(color = tokens.textPrimary)
    }
}

@Composable
fun ThemedSectionBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        color = LocalUnheardTokens.current.textPrimary,
        style = MaterialTheme.typography.titleLarge,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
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
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val contentColor = when {
        !enabled -> tokens.onDisabledFill
        tokens.isMaterial -> tokens.onPrimaryFill
        else -> tokens.textPrimary
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(44.dp)
            .themedInteractivePress(tokens.style, interactionSource, enabled)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .themedSurface(
                fill = when {
                    !tokens.isExpressive -> Color.Transparent
                    tokens.isGlass -> tokens.secondaryFill
                    enabled -> tokens.primaryFill
                    else -> tokens.disabledFill
                },
                radius = if (tokens.isMaterial && pressed) 12.dp else if (tokens.isExpressive) 22.dp else 12.dp,
                border = when {
                    tokens.isMaterial -> Color.Transparent
                    tokens.isGlass -> tokens.borderSubtle
                    enabled -> tokens.borderStrong
                    else -> tokens.borderSubtle
                },
                borderWidth = 1.dp
            )
            .padding(horizontal = 18.dp)
    ) {
        Text(
            text = text,
            color = contentColor,
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 1,
        )
        if (showArrowUpRight) {
            Spacer(Modifier.width(8.dp))
            ArrowUpRightVector(color = contentColor, size = 13.dp)
        }
    }
}

/** Filter or option chip whose fill animates between selected and idle. */
@Composable
fun ThemedChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(40.dp)
            .themedInteractivePress(tokens.style, interactionSource)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick
            )
            .themedSurface(
                fill = when {
                    selected && tokens.isGlass -> Color.White.copy(alpha = 0.30f)
                    selected -> tokens.primaryFill
                    tokens.isExpressive -> tokens.cardSurface
                    else -> Color.Transparent
                },
                // Selected chips tighten into a squircle in Expresivo, the M3 Expressive toggle cue.
                radius = if (!tokens.isExpressive) 10.dp else if (selected && tokens.isMaterial) 12.dp else 20.dp,
                border = when {
                    tokens.isGlass -> if (selected) Color.White.copy(alpha = 0.50f) else tokens.borderSubtle
                    selected || tokens.isExpressive -> Color.Transparent
                    else -> tokens.borderSubtle
                },
                borderWidth = 0.75.dp
            )
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = text,
            color = when {
                !selected -> tokens.textSecondary
                tokens.isGlass -> tokens.textPrimary
                else -> tokens.onPrimaryFill
            },
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            maxLines = 1,
        )
    }
}

/** Equal-width tabs with one indicator that slides on the GPU. */
@Composable
fun SlidingSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
    fontSize: Int = 13,
    container: Color = LocalUnheardTokens.current.inputSurface,
    indicator: (() -> Color)? = null,
) {
    val tokens = LocalUnheardTokens.current
    val position = animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "segment_position"
    )
    val outer = if (tokens.isExpressive) height / 2 else 12.dp

    Box(
        modifier = modifier
            .height(height)
            .themedSurface(
                fill = container,
                radius = outer,
                border = if (tokens.isGlass) tokens.borderSubtle else Color.Transparent,
                borderWidth = if (tokens.isGlass) 0.75.dp else 0.dp
            )
            .padding(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(1f / labels.size)
                .fillMaxHeight()
                .graphicsLayer { translationX = position.value * size.width }
                .drawBehind {
                    val r = CornerRadius((outer - 3.dp).toPx())
                    if (tokens.isGlass) {
                        drawRoundRect(Color.White.copy(alpha = 0.28f), cornerRadius = r)
                        drawRoundRect(glassRim(Color.White.copy(alpha = 0.40f), size.height), cornerRadius = r, style = Stroke(1.dp.toPx()))
                    } else {
                        drawRoundRect(color = indicator?.invoke() ?: tokens.primaryFill, cornerRadius = r)
                    }
                }
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = selected,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab
                        ) { onSelect(index) }
                ) {
                    Text(
                        text = label,
                        color = when {
                            !selected -> tokens.textSecondary
                            tokens.isGlass -> tokens.textPrimary
                            else -> tokens.onPrimaryFill
                        },
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = fontSize.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
fun ThemedSwitchRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary)
            if (description.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(text = description, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary)
            }
        }
        Spacer(Modifier.width(14.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = tokens.onPrimaryFill,
                checkedTrackColor = tokens.primaryFill,
                uncheckedThumbColor = tokens.textMuted,
                uncheckedTrackColor = tokens.inputSurface,
                uncheckedBorderColor = tokens.textMuted,
            )
        )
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
    leadingContent: (@Composable () -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val tokens = LocalUnheardTokens.current
    val font = if (useMonospace) tokens.monoFont else tokens.bodyFont

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .themedSurface(
                fill = tokens.inputSurface,
                radius = tokens.inputRadius,
                border = tokens.borderSubtle,
                borderWidth = tokens.borderWidth
            )
            .padding(horizontal = 18.dp)
    ) {
        if (leadingContent != null) {
            leadingContent()
            Spacer(Modifier.width(12.dp))
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    color = tokens.textMuted,
                    fontFamily = font,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                cursorBrush = SolidColor(tokens.primaryFill),
                textStyle = TextStyle(
                    color = tokens.textPrimary,
                    fontFamily = font,
                    fontSize = 15.sp,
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

/**
 * Arrow that turns into a filled check when [checked] flips, with one expanding ring.
 * The state it is first composed with is shown at rest, so returning to a screen does not replay it.
 */
@Composable
fun AnimatedCheckBadge(checked: Boolean, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val tokens = LocalUnheardTokens.current
    val progress = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "check_badge"
    )
    val ring = rememberActivationRing(checked)

    Canvas(modifier = modifier.size(size)) {
        val p = progress.value
        val r = this.size.minDimension / 2f
        drawActivationRing(ring.value, tokens.primaryFill, r)
        drawCircle(
            color = lerp(tokens.secondaryFill, tokens.primaryFill, p.coerceIn(0f, 1f)),
            radius = r * lerpFloat(0.86f, 1f, p)
        )
        val stroke = 2.2.dp.toPx()
        val w = this.size.width
        val idle = (1f - p * 2f).coerceIn(0f, 1f)
        if (idle > 0f) {
            val c = tokens.textPrimary.copy(alpha = idle)
            drawLine(c, Offset(w * 0.37f, w * 0.63f), Offset(w * 0.63f, w * 0.37f), stroke, StrokeCap.Round)
            drawLine(c, Offset(w * 0.43f, w * 0.37f), Offset(w * 0.63f, w * 0.37f), stroke, StrokeCap.Round)
            drawLine(c, Offset(w * 0.63f, w * 0.37f), Offset(w * 0.63f, w * 0.57f), stroke, StrokeCap.Round)
        }
        drawCheck(segment(p, 0.35f, 1f), tokens.onPrimaryFill, stroke, inset = 0.28f)
    }
}

/** `0..1` once each time [active] turns on, `1` at rest. */
@Composable
fun rememberActivationRing(active: Boolean): Animatable<Float, AnimationVector1D> {
    val ring = remember { Animatable(1f) }
    val previous = remember { booleanArrayOf(active) }
    LaunchedEffect(active) {
        if (active && !previous[0]) {
            previous[0] = true
            ring.snapTo(0f)
            ring.animateTo(1f, tween(460, easing = LinearEasing))
        } else {
            previous[0] = active
            ring.snapTo(1f)
        }
    }
    return ring
}

fun DrawScope.drawActivationRing(t: Float, color: Color, radius: Float) {
    if (t >= 1f) return
    val eased = UnheardMotion.Editorial.transform(t)
    drawCircle(
        color = color.copy(alpha = (1f - t) * 0.8f),
        radius = radius * lerpFloat(0.7f, 1.45f, eased),
        style = Stroke(width = (1f - t) * 2.5.dp.toPx())
    )
}

private fun DrawScope.drawCheck(progress: Float, color: Color, stroke: Float, inset: Float) {
    if (progress <= 0f) return
    val w = size.width
    val span = 1f - inset * 2f
    fun at(x: Float, y: Float) = Offset(w * (inset + x * span), w * (inset + y * span))
    val a = at(0.06f, 0.54f)
    val b = at(0.38f, 0.84f)
    val c = at(0.96f, 0.18f)
    val first = segment(progress, 0f, 0.4f)
    drawLine(color, a, a + (b - a) * first, stroke, StrokeCap.Round)
    val second = segment(progress, 0.4f, 1f)
    if (second > 0f) drawLine(color, b, b + (c - b) * second, stroke, StrokeCap.Round)
}

@Composable
fun ArrowBackVector(color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 2.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(w * 0.85f, h * 0.5f), Offset(w * 0.16f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.46f, h * 0.20f), Offset(w * 0.15f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.46f, h * 0.80f), Offset(w * 0.15f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun ArrowUpRightVector(color: Color, size: Dp = 15.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val stroke = 1.9.dp.toPx()
        val w = this.size.width
        val h = this.size.height
        drawLine(color, Offset(w * 0.18f, h * 0.82f), Offset(w * 0.82f, h * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.18f), Offset(w * 0.82f, h * 0.18f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.82f, h * 0.18f), Offset(w * 0.82f, h * 0.66f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
fun CheckmarkVector(color: Color, size: Dp = 14.dp) {
    Canvas(modifier = Modifier.size(size)) {
        drawCheck(1f, color, 2.dp.toPx(), inset = 0.08f)
    }
}
