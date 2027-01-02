package com.chose.unheard.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat

private const val ONBOARDING_STEPS = 5

/**
 * Shared frame of onboarding steps 2 to 5: progress on top, scrolling content, actions pinned to the
 * bottom so the next step is always reachable. [backdrop] is empty everywhere except the theme step.
 */
@Composable
internal fun OnboardingScaffold(
    step: Int,
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    backdrop: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background)
    ) {
        backdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                ThemedBackButton(onClick = onBack)
                Spacer(Modifier.weight(1f))
                OnboardingProgress(step = step)
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.displayMedium,
                    color = tokens.textPrimary,
                )
                if (subtitle != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyLarge,
                        color = tokens.textSecondary,
                    )
                }
                Spacer(Modifier.height(24.dp))
                content()
                Spacer(Modifier.height(16.dp))
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp),
                content = actions
            )
        }
    }
}

/** The current segment grows from its neighbour when the step appears. */
@Composable
private fun OnboardingProgress(step: Int) {
    val tokens = LocalUnheardTokens.current
    val position = remember { Animatable((step - 1).toFloat()) }
    LaunchedEffect(step) { position.animateTo(step.toFloat(), UnheardMotion.expand(tokens.style)) }

    Canvas(
        modifier = Modifier
            .width(96.dp)
            .height(if (tokens.isExpressive) 8.dp else 3.dp)
    ) {
        val gap = 5.dp.toPx()
        val unit = (size.width - gap * (ONBOARDING_STEPS - 1)) / (ONBOARDING_STEPS + 2)
        val radius = CornerRadius(if (tokens.isExpressive) size.height / 2f else 0f)
        var x = 0f
        for (i in 1..ONBOARDING_STEPS) {
            val near = (1f - kotlin.math.abs(position.value - i)).coerceIn(0f, 1f)
            val w = unit * lerpFloat(1f, 3f, near)
            val done = position.value >= i - 0.5f
            drawRoundRect(
                color = if (done) tokens.primaryFill else Color.White.copy(alpha = 0.22f),
                topLeft = Offset(x, 0f),
                size = Size(w, size.height),
                cornerRadius = radius
            )
            x += w + gap
        }
    }
}
