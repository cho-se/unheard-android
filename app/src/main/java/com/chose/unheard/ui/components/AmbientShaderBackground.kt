package com.chose.unheard.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chose.unheard.data.AppThemeStyle
import kotlin.math.cos
import kotlin.math.sin

private const val SHADER_DOWNSCALE_FACTOR = 5f

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private const val AGSL_FLUID_MESH_SRC = """
uniform float2 uResolution;
uniform float uTime;
uniform float uIntensity;
uniform float3 uBaseColor;
uniform float3 uColorA;
uniform float3 uColorB;

float2 rot2d(float2 p, float a) {
    float c = cos(a);
    float s = sin(a);
    return float2(p.x * c - p.y * s, p.x * s + p.y * c);
}

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0));
    float2 p = uv - 0.5;
    p.x *= uResolution.x / max(uResolution.y, 1.0);
    float t = uTime;

    float2 warp = float2(
        sin(p.y * 3.1 + t * 0.85) + cos(p.x * 2.5 - t * 0.65),
        cos(p.x * 2.9 + t * 0.72) + sin(p.y * 2.6 + t * 0.90)
    ) * 0.22;

    float2 q1 = rot2d(p + warp, t * 0.35);
    float2 q2 = rot2d(p - warp * 0.85, -t * 0.42);

    float waveA = 0.5 + 0.5 * sin(q1.x * 3.4 + q1.y * 2.3 + t * 0.8);
    float waveB = 0.5 + 0.5 * cos(q2.y * 3.0 - q2.x * 2.1 - t * 0.6);
    float radial = smoothstep(1.22, 0.04, length(p + warp * 0.5));

    float energy = clamp((waveA * 0.56 + waveB * 0.44) * radial * uIntensity, 0.0, 1.0);

    half3 mixedMist = mix(half3(uColorB), half3(uColorA), half(waveA));
    half3 finalCol = mix(half3(uBaseColor), mixedMist, half(energy));
    return half4(finalCol, 1.0);
}
"""

/**
 * Low-end-friendly GPU fluid ambient shader:
 * 1. Reads `phaseProvider()` strictly inside the `Canvas` draw scope (0 recompositions per frame!).
 * 2. Renders the AGSL fragment shader into a `1/5` downscaled offscreen GPU buffer (`25x` fewer fragment
 *    shader pixels on Mali-G57 / Unisoc T606!) bilinearly upscaled via `graphicsLayer`.
 * 3. Pauses animation drift when `paused == true` (during active sheet drag gestures) or backgrounded.
 */
@Composable
fun AmbientShaderBackground(
    style: AppThemeStyle,
    modifier: Modifier = Modifier,
    palette: ShaderPalette = ShaderPalette.DefaultMonochrome,
    paused: Boolean = false,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val phaseState = remember { mutableFloatStateOf(0f) }
    val isPaused by rememberUpdatedState(paused)

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { now ->
                    if (lastNanos != 0L && !isPaused) {
                        val dtSec = ((now - lastNanos).coerceAtMost(64_000_000L)) / 1_000_000_000f
                        phaseState.floatValue = (phaseState.floatValue + dtSec * 1.15f) % 628.31854f
                    }
                    lastNanos = now
                }
            }
        }
    }

    val colorA by animateColorAsState(palette.primary, tween(700), label = "shader_col_a")
    val colorB by animateColorAsState(palette.secondary, tween(700), label = "shader_col_b")
    val baseColor by animateColorAsState(palette.deepBase, tween(700), label = "shader_col_base")

    val intensity = when (style) {
        AppThemeStyle.EXPRESIVO -> 1.0f
        AppThemeStyle.SIMPLE -> 0.82f
        AppThemeStyle.BRUTALISTA -> 0.72f
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        BoxWithConstraints(
            contentAlignment = Alignment.TopStart,
            modifier = modifier
        ) {
            val downW = (maxWidth / SHADER_DOWNSCALE_FACTOR).coerceAtLeast(16.dp)
            val downH = (maxHeight / SHADER_DOWNSCALE_FACTOR).coerceAtLeast(16.dp)
            AgslFluidCanvas(
                phaseProvider = { phaseState.floatValue },
                intensity = intensity,
                baseColor = baseColor,
                colorA = colorA,
                colorB = colorB,
                modifier = Modifier
                    .requiredSize(downW, downH)
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = SHADER_DOWNSCALE_FACTOR
                        scaleY = SHADER_DOWNSCALE_FACTOR
                    },
            )
        }
    } else {
        CanvasFluidFallback(
            phaseProvider = { phaseState.floatValue },
            intensity = intensity,
            baseColor = baseColor,
            colorA = colorA,
            colorB = colorB,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslFluidCanvas(
    phaseProvider: () -> Float,
    intensity: Float,
    baseColor: Color,
    colorA: Color,
    colorB: Color,
    modifier: Modifier = Modifier,
) {
    val runtimeShader = remember { RuntimeShader(AGSL_FLUID_MESH_SRC) }
    val brush = remember(runtimeShader) { ShaderBrush(runtimeShader) }

    Canvas(modifier = modifier.fillMaxSize()) {
        val currentPhase = phaseProvider()
        runtimeShader.setFloatUniform("uResolution", size.width, size.height)
        runtimeShader.setFloatUniform("uTime", currentPhase)
        runtimeShader.setFloatUniform("uIntensity", intensity)
        runtimeShader.setFloatUniform("uBaseColor", baseColor.red, baseColor.green, baseColor.blue)
        runtimeShader.setFloatUniform("uColorA", colorA.red, colorA.green, colorA.blue)
        runtimeShader.setFloatUniform("uColorB", colorB.red, colorB.green, colorB.blue)
        drawRect(brush = brush)
    }
}

@Composable
private fun CanvasFluidFallback(
    phaseProvider: () -> Float,
    intensity: Float,
    baseColor: Color,
    colorA: Color,
    colorB: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val currentPhase = phaseProvider()
        drawRect(color = baseColor)

        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val r = maxOf(w, h) * 0.65f

        val c1 = Offset(
            x = w * (0.5f + 0.30f * cos(currentPhase * 0.45f)),
            y = h * (0.34f + 0.22f * sin(currentPhase * 0.52f)),
        )
        val c2 = Offset(
            x = w * (0.5f - 0.32f * sin(currentPhase * 0.38f)),
            y = h * (0.68f + 0.20f * cos(currentPhase * 0.48f)),
        )

        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(colorA.copy(alpha = 0.72f * intensity), Color.Transparent),
                center = c1,
                radius = r,
            )
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(colorB.copy(alpha = 0.64f * intensity), Color.Transparent),
                center = c2,
                radius = r * 0.92f,
            )
        )
    }
}
