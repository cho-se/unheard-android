package com.chose.unheard.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.clickable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.data.UiSettings
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.components.SlidingSegmentedControl
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedChip
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlin.math.roundToInt

internal typealias UpdateUi = ((UiSettings) -> UiSettings) -> Unit

/** Saves a change to the user's settings from anywhere below the main shell. */
internal val LocalUpdateUi = staticCompositionLocalOf<UpdateUi> { {} }

@Composable
fun SettingsGlyph(color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val r = this.size.minDimension / 2f
        drawCircle(color, r * 0.58f, style = Stroke(r * 0.19f))
        drawCircle(color, r * 0.20f)
        for (i in 0 until 8) {
            rotate(i * 45f) {
                drawLine(color, center - Offset(0f, r * 0.68f), center - Offset(0f, r * 0.86f), r * 0.25f, StrokeCap.Round)
            }
        }
    }
}

/** Opens Settings from the top corner of every tab. The gear turns under the finger. */
@Composable
internal fun SettingsCornerButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    val label = LocalStrings.current.navSettings
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val turn = animateFloatAsState(if (pressed) 1f else 0f, UnheardMotion.expand(tokens.style), label = "gear_turn")
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(48.dp)
            .themedInteractivePress(tokens.style, interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
    ) {
        SettingsGlyph(
            color = tokens.textPrimary,
            modifier = Modifier.graphicsLayer { rotationZ = turn.value * 90f }
        )
    }
}

@Composable
internal fun SettingGroup(title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ThemedCard(contentPadding = PaddingValues(20.dp)) {
        if (title != null) {
            ThemedSectionBadge(text = title)
            Spacer(Modifier.height(14.dp))
        }
        Column(verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun SettingLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = LocalUnheardTokens.current.textPrimary,
        modifier = Modifier.padding(bottom = 8.dp)
    )
}

/** Up to four short options sit in one segmented control; longer lists become a row of chips. */
@Composable
internal fun <T> ChoiceSetting(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    chips: Boolean = options.size > 3,
) {
    Column {
        SettingLabel(title)
        if (chips) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                options.forEach { (value, label) ->
                    ThemedChip(text = label, selected = value == selected, onClick = { onSelect(value) })
                }
            }
        } else {
            SlidingSegmentedControl(
                labels = options.map { it.second },
                selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0),
                onSelect = { onSelect(options[it].first) },
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Shows the value while it moves and saves it only on release, so a drag is a single write. */
@Composable
internal fun SliderSetting(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    label: (Float) -> String,
    onCommit: (Float) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    var current by remember(value) { mutableFloatStateOf(value) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = label(current),
                color = tokens.textSecondary,
                fontFamily = tokens.monoFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
        }
        Slider(
            value = current,
            onValueChange = { current = ((it / step).roundToInt() * step).coerceIn(range) },
            onValueChangeFinished = { onCommit(current) },
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = tokens.primaryFill,
                activeTrackColor = tokens.primaryFill,
                inactiveTrackColor = tokens.secondaryFill,
            ),
            modifier = Modifier.semantics { contentDescription = title }
        )
    }
}

@Composable
internal fun AccentSwatches(selected: Int, onSelect: (Int) -> Unit) {
    val tokens = LocalUnheardTokens.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState())
    ) {
        UiSettings.AccentColors.forEach { argb ->
            val isSelected = argb == selected
            val mark = animateFloatAsState(
                if (isSelected) 1f else 0f,
                UnheardMotion.micro(tokens.style),
                label = "swatch"
            )
            Canvas(
                Modifier
                    .size(48.dp)
                    .selectable(
                        selected = isSelected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.RadioButton,
                        onClick = { onSelect(argb) }
                    )
            ) {
                val r = size.minDimension / 2f
                drawCircle(Color(argb), r * (0.74f - 0.14f * mark.value))
                if (mark.value > 0f) drawCircle(Color(argb), r * 0.84f, style = Stroke(2.5.dp.toPx() * mark.value.coerceAtMost(1f)))
            }
        }
    }
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (tokens.isExpressive) tokens.navSurface else tokens.cardSelectedSurface,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = { Text(text, style = MaterialTheme.typography.bodyLarge) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm()
            }) { Text(confirm, color = tokens.primaryFill, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancelar", "Cancel", "Cancelar", "Batal", "Отмена"), color = tokens.textSecondary)
            }
        }
    )
}
