package com.chose.unheard.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import com.chose.unheard.data.AppThemeStyle
import kotlin.math.cos
import kotlin.math.sin

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private const val AGSL_FLUID_MESH_SRC = """
uniform float2 uResolution;
uniform float uTime;
uniform float uIntensity;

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
    float radial = smoothstep(1.15, 0.05, length(p + warp * 0.5));

    float energy = clamp((waveA * 0.55 + waveB * 0.45) * radial * uIntensity, 0.0, 1.0);

    half3 baseDark = half3(0.03, 0.03, 0.038);
    half3 mistWarm = half3(0.17, 0.175, 0.205);
    half3 mistCool = half3(0.11, 0.12, 0.145);

    half3 mixedMist = mix(mistCool, mistWarm, half(waveA));
    half3 finalCol = mix(baseDark, mixedMist, half(energy));
    return half4(finalCol, 1.0);
}
"""

/**
 * Lightweight GPU-accelerated fluid ambient shader.
 * - Android 13+ (API 33+): native AGSL RuntimeShader
 * - Android 8.0–12L (API 26–32): hardware Canvas radial mesh fallback
 */
@Composable
fun AmbientShaderBackground(
    style: AppThemeStyle,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "ambient_shader_clock")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 62.831852f, // 20 * PI seamless cycle
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 48_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shader_phase"
    )

    val intensity = when (style) {
        AppThemeStyle.EXPRESIVO -> 1.0f
        AppThemeStyle.SIMPLE -> 0.78f
        AppThemeStyle.BRUTALISTA -> 0.65f
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AgslFluidCanvas(
            phase = phase,
            intensity = intensity,
            modifier = modifier,
        )
    } else {
        CanvasFluidFallback(
            phase = phase,
            intensity = intensity,
            modifier = modifier,
        )
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AgslFluidCanvas(
    phase: Float,
    intensity: Float,
    modifier: Modifier = Modifier,
) {
    val runtimeShader = remember { RuntimeShader(AGSL_FLUID_MESH_SRC) }
    val brush = remember(runtimeShader) { ShaderBrush(runtimeShader) }

    Canvas(modifier = modifier) {
        runtimeShader.setFloatUniform("uResolution", size.width, size.height)
        runtimeShader.setFloatUniform("uTime", phase)
        runtimeShader.setFloatUniform("uIntensity", intensity)
        drawRect(brush = brush)
    }
}

@Composable
private fun CanvasFluidFallback(
    phase: Float,
    intensity: Float,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        drawRect(color = Color(0xFF060608))

        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val r = maxOf(w, h) * 0.62f

        val c1 = Offset(
            x = w * (0.5f + 0.30f * cos(phase * 0.45f)),
            y = h * (0.32f + 0.22f * sin(phase * 0.38f))
        )
        val c2 = Offset(
            x = w * (0.5f - 0.32f * sin(phase * 0.33f)),
            y = h * (0.70f + 0.20f * cos(phase * 0.41f))
        )
        val c3 = Offset(
            x = w * (0.48f + 0.24f * sin(phase * 0.52f)),
            y = h * (0.50f - 0.25f * cos(phase * 0.29f))
        )

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF2B2C34).copy(alpha = 0.52f * intensity),
                    Color.Transparent
                ),
                center = c1,
                radius = r
            ),
            radius = r,
            center = c1
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF20222A).copy(alpha = 0.46f * intensity),
                    Color.Transparent
                ),
                center = c2,
                radius = r * 0.9f
            ),
            radius = r * 0.9f,
            center = c2
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF32333D).copy(alpha = 0.32f * intensity),
                    Color.Transparent
                ),
                center = c3,
                radius = r * 0.75f
            ),
            radius = r * 0.75f,
            center = c3
        )
    }
}
