package com.chose.unheard.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chose.unheard.data.AppThemeStyle

/**
 * 60fps GPU-accelerated theme motion profiles tailored for modest SoCs (Unisoc T606 / Moto G04s).
 * All interactive feedback modifies RenderNode properties via graphicsLayer without triggering relayouts.
 */
object UnheardMotion {

    fun navEnter(style: AppThemeStyle): EnterTransition = when (style) {
        AppThemeStyle.EXPRESIVO -> {
            scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 380f)
            ) + fadeIn(tween(220))
        }
        AppThemeStyle.SIMPLE -> {
            slideInHorizontally(
                initialOffsetX = { (it * 0.08f).toInt() },
                animationSpec = tween(195, easing = FastOutSlowInEasing)
            ) + fadeIn(tween(180, easing = FastOutSlowInEasing))
        }
        AppThemeStyle.BRUTALISTA -> {
            slideInHorizontally(
                initialOffsetX = { (it * 0.04f).toInt() },
                animationSpec = tween(85, easing = LinearOutSlowInEasing)
            ) + fadeIn(tween(70))
        }
    }

    fun navExit(style: AppThemeStyle): ExitTransition = when (style) {
        AppThemeStyle.EXPRESIVO -> {
            scaleOut(
                targetScale = 0.96f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)
            ) + fadeOut(tween(170))
        }
        AppThemeStyle.SIMPLE -> {
            slideOutHorizontally(
                targetOffsetX = { -(it * 0.06f).toInt() },
                animationSpec = tween(180, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(150))
        }
        AppThemeStyle.BRUTALISTA -> {
            fadeOut(tween(65))
        }
    }

    fun navPopEnter(style: AppThemeStyle): EnterTransition = when (style) {
        AppThemeStyle.EXPRESIVO -> {
            scaleIn(
                initialScale = 0.95f,
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 400f)
            ) + fadeIn(tween(200))
        }
        AppThemeStyle.SIMPLE -> {
            slideInHorizontally(
                initialOffsetX = { -(it * 0.08f).toInt() },
                animationSpec = tween(195, easing = FastOutSlowInEasing)
            ) + fadeIn(tween(180))
        }
        AppThemeStyle.BRUTALISTA -> {
            fadeIn(tween(75))
        }
    }

    fun navPopExit(style: AppThemeStyle): ExitTransition = when (style) {
        AppThemeStyle.EXPRESIVO -> {
            scaleOut(
                targetScale = 0.94f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f)
            ) + fadeOut(tween(160))
        }
        AppThemeStyle.SIMPLE -> {
            slideOutHorizontally(
                targetOffsetX = { (it * 0.08f).toInt() },
                animationSpec = tween(185, easing = FastOutSlowInEasing)
            ) + fadeOut(tween(150))
        }
        AppThemeStyle.BRUTALISTA -> {
            fadeOut(tween(65))
        }
    }
}

/**
 * Pure GPU RenderNode tactile response:
 * - EXPRESIVO: tactile spring bounce scale to 0.96f
 * - SIMPLE: crisp editorial contrast & micro-scale (0.988f, alpha 0.86f)
 * - BRUTALISTA: instant mechanical hard-shadow collapse (translates onto its drop shadow)
 */
fun Modifier.themedInteractivePress(
    style: AppThemeStyle,
    interactionSource: InteractionSource,
    enabled: Boolean = true,
    brutalOffset: Dp = 4.dp,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val active = pressed && enabled

    val progress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = when (style) {
            AppThemeStyle.EXPRESIVO -> spring(
                dampingRatio = 0.58f,
                stiffness = Spring.StiffnessMedium
            )
            AppThemeStyle.SIMPLE -> tween(durationMillis = 120, easing = FastOutSlowInEasing)
            AppThemeStyle.BRUTALISTA -> tween(durationMillis = 55, easing = LinearOutSlowInEasing)
        },
        label = "gpu_press_progress"
    )

    this.graphicsLayer {
        when (style) {
            AppThemeStyle.EXPRESIVO -> {
                val s = 1f - (0.04f * progress) // 1.0 -> 0.96f
                scaleX = s
                scaleY = s
            }
            AppThemeStyle.SIMPLE -> {
                val s = 1f - (0.014f * progress)
                scaleX = s
                scaleY = s
                alpha = 1f - (0.16f * progress)
            }
            AppThemeStyle.BRUTALISTA -> {
                val shift = brutalOffset.toPx() * progress
                translationX = shift
                translationY = shift
            }
        }
    }
}
