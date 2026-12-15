package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.ui.theme.LocalConsolePalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class BokehSpec(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val speed: Float,
    val phase: Float,
    val alpha: Float
)

/**
 * 60fps Animated PS4 "Flow" Wave Background with silk Bezier ribbons and bokeh particles.
 * Automatically freezes into a static ultra-low-overhead backdrop when Potato Mode is active.
 */
@Composable
fun FlowWaveBackground(
    potatoModeEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalConsolePalette.current
    val particles = remember {
        List(22) { idx ->
            BokehSpec(
                xFrac = ((idx * 37) % 100) / 100f,
                yFrac = ((idx * 59 + 11) % 100) / 100f,
                radiusDp = 6f + (idx % 5) * 6f,
                speed = 0.25f + (idx % 4) * 0.14f,
                phase = idx * 0.7f,
                alpha = 0.08f + (idx % 3) * 0.05f
            )
        }
    }

    val phase = if (potatoModeEnabled) {
        0.35f
    } else {
        val transition = rememberInfiniteTransition(label = "ps4_flow_wave")
        val animated by transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave_phase"
        )
        animated
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // Deep OLED -> cobalt diagonal atmosphere
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(palette.bgDeep, palette.bgMid, palette.bgDeep),
                start = Offset(0f, 0f),
                end = Offset(w, h)
            )
        )

        if (potatoModeEnabled) {
            // Static ultra-lightweight horizon glow to free GPU/RAM in Potato Mode
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(palette.wavePrimary.copy(alpha = 0.36f), Color.Transparent),
                    center = Offset(w * 0.5f, h * 0.35f),
                    radius = w * 0.7f
                )
            )
            return@Canvas
        }

        // Ambient soft horizon bloom
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(palette.waveSecondary.copy(alpha = 0.38f), Color.Transparent),
                center = Offset(w * (0.48f + 0.08f * sin(phase)), h * 0.42f),
                radius = w * 0.58f
            ),
            radius = w * 0.58f,
            center = Offset(w * (0.48f + 0.08f * sin(phase)), h * 0.42f)
        )

        // Three layered translucent PS4 silk ribbons
        val ribbonConfigs = listOf(
            Triple(0.42f, 0.11f, palette.wavePrimary.copy(alpha = 0.48f)),
            Triple(0.55f, 0.09f, palette.waveSecondary.copy(alpha = 0.36f)),
            Triple(0.68f, 0.07f, palette.waveGlow.copy(alpha = 0.22f))
        )

        ribbonConfigs.forEachIndexed { idx, (yBaseFrac, ampFrac, ribbonColor) ->
            val path = Path()
            val yBase = h * yBaseFrac
            val amp = h * ampFrac
            val pShift = phase * (1f + idx * 0.25f) + idx * 1.4f

            path.moveTo(0f, h)
            val steps = 28
            for (s in 0..steps) {
                val frac = s.toFloat() / steps
                val x = w * frac
                val waveY = yBase +
                    sin(frac * 4.4f + pShift) * amp +
                    cos(frac * 2.6f - pShift * 0.7f) * (amp * 0.48f)
                path.lineTo(x, waveY)
            }
            path.lineTo(w, h)
            path.close()

            drawPath(
                path = path,
                brush = Brush.verticalGradient(
                    colors = listOf(ribbonColor, Color.Transparent),
                    startY = yBase - amp,
                    endY = h
                )
            )

            // Crisp luminous silk crest line
            val crest = Path()
            for (s in 0..steps) {
                val frac = s.toFloat() / steps
                val x = w * frac
                val waveY = yBase +
                    sin(frac * 4.4f + pShift) * amp +
                    cos(frac * 2.6f - pShift * 0.7f) * (amp * 0.48f)
                if (s == 0) crest.moveTo(x, waveY) else crest.lineTo(x, waveY)
            }
            drawPath(
                path = crest,
                color = palette.waveGlow.copy(alpha = 0.28f - idx * 0.06f),
                style = Stroke(width = 2.2f)
            )
        }

        // Floating bokeh particles
        for (p in particles) {
            val px = ((p.xFrac + 0.03f * sin(phase * p.speed + p.phase)) * w).coerceIn(0f, w)
            val py = ((p.yFrac + 0.04f * cos(phase * p.speed + p.phase)) * h).coerceIn(0f, h)
            val radiusPx = p.radiusDp * density
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.waveGlow.copy(alpha = p.alpha), Color.Transparent),
                    center = Offset(px, py),
                    radius = radiusPx
                ),
                radius = radiusPx,
                center = Offset(px, py)
            )
        }
    }
}
