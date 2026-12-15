package com.example.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.audio.ConsoleSoundEngine
import com.example.input.ConsoleInputAction
import com.example.input.ControllerInputBus
import com.example.model.SpadButtonBit
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily
import kotlin.math.abs

@Composable
fun NeonPongScreen(
    soundEngine: ConsoleSoundEngine,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    val palette = LocalConsolePalette.current
    var leftY by remember { mutableFloatStateOf(0.5f) }
    var rightY by remember { mutableFloatStateOf(0.5f) }
    var ballX by remember { mutableFloatStateOf(0.5f) }
    var ballY by remember { mutableFloatStateOf(0.5f) }
    var ballVx by remember { mutableFloatStateOf(0.54f) }
    var ballVy by remember { mutableFloatStateOf(0.32f) }
    var playerScore by remember { mutableIntStateOf(0) }
    var cpuScore by remember { mutableIntStateOf(0) }
    var winnerText by remember { mutableStateOf<String?>(null) }
    val trail = remember { mutableStateListOf<Offset>() }

    fun resetBall(serveRight: Boolean) {
        ballX = 0.5f
        ballY = 0.5f
        ballVx = if (serveRight) 0.52f else -0.52f
        ballVy = if ((playerScore + cpuScore) % 2 == 0) 0.30f else -0.30f
        trail.clear()
    }

    fun resetMatch() {
        playerScore = 0
        cpuScore = 0
        winnerText = null
        leftY = 0.5f
        rightY = 0.5f
        resetBall(true)
    }

    LaunchedEffect(Unit) {
        ControllerInputBus.actions.collect { action ->
            when (action) {
                ConsoleInputAction.Back -> onExit()
                ConsoleInputAction.Confirm -> if (winnerText != null) resetMatch()
                else -> Unit
            }
        }
    }

    LaunchedEffect(winnerText) {
        if (winnerText != null) return@LaunchedEffect
        var lastNs = 0L
        val paddleHalf = 0.12f

        while (true) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.045f)
                lastNs = now

                val st = ControllerInputBus.latestPrimaryState.value
                var dy = st.ly
                if ((st.buttonsMask and SpadButtonBit.DPAD_UP) != 0) dy = -1f
                if ((st.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) dy = 1f
                leftY = (leftY + dy * dt * 0.95f).coerceIn(0.14f, 0.86f)

                // Responsive CPU opponent (or P2 S!pad if connected!)
                val p2 = ControllerInputBus.players.value.firstOrNull { it.slot.slotNumber == 2 }
                if (p2 != null) {
                    var p2Dy = p2.ly
                    if ((p2.buttonsMask and SpadButtonBit.DPAD_UP) != 0) p2Dy = -1f
                    if ((p2.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) p2Dy = 1f
                    rightY = (rightY + p2Dy * dt * 0.95f).coerceIn(0.14f, 0.86f)
                } else {
                    val diff = ballY - rightY
                    rightY = (rightY + diff.coerceIn(-0.62f, 0.62f) * dt * 1.45f).coerceIn(0.14f, 0.86f)
                }

                ballX += ballVx * dt
                ballY += ballVy * dt
                trail.add(Offset(ballX, ballY))
                if (trail.size > 14) trail.removeAt(0)

                // Top & bottom wall bounces
                if (ballY < 0.06f) {
                    ballY = 0.06f
                    ballVy = abs(ballVy)
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
                } else if (ballY > 0.94f) {
                    ballY = 0.94f
                    ballVy = -abs(ballVy)
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
                }

                // Left paddle collision
                if (ballX <= 0.085f && ballX >= 0.045f && abs(ballY - leftY) <= paddleHalf) {
                    ballX = 0.086f
                    ballVx = (abs(ballVx) * 1.06f).coerceAtMost(1.15f)
                    ballVy = ((ballY - leftY) / paddleHalf) * 0.72f
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
                }

                // Right paddle collision
                if (ballX >= 0.915f && ballX <= 0.955f && abs(ballY - rightY) <= paddleHalf) {
                    ballX = 0.914f
                    ballVx = -(abs(ballVx) * 1.06f).coerceAtMost(1.15f)
                    ballVy = ((ballY - rightY) / paddleHalf) * 0.72f
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
                }

                // Scoring
                if (ballX < 0f) {
                    cpuScore += 1
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_SCORE, isGameplaySfx = true)
                    if (cpuScore >= 7) winnerText = "CPU WINS ($cpuScore - $playerScore)" else resetBall(true)
                } else if (ballX > 1f) {
                    playerScore += 1
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_SCORE, isGameplaySfx = true)
                    if (playerScore >= 7) winnerText = "PLAYER 1 WINS ($playerScore - $cpuScore)" else resetBall(false)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040610))
            .testTag("neon_pong_screen")
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    leftY = (leftY + dragAmount.y / size.height).coerceIn(0.14f, 0.86f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            drawRect(Brush.radialGradient(listOf(Color(0xFF091B3A), Color(0xFF03050D))))

            // Center dashed divider
            drawLine(
                color = Color.White.copy(alpha = 0.18f),
                start = Offset(w * 0.5f, h * 0.08f),
                end = Offset(w * 0.5f, h * 0.92f),
                strokeWidth = 4f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 16f))
            )

            // Plasma ball trail
            trail.forEachIndexed { idx, pos ->
                val frac = (idx + 1).toFloat() / trail.size.coerceAtLeast(1)
                drawCircle(
                    color = Color(0xFF38F8FF).copy(alpha = frac * 0.35f),
                    radius = 12f * frac,
                    center = Offset(pos.x * w, pos.y * h)
                )
            }

            // Left cyan energy paddle
            val paddleW = 16.dp.toPx()
            val paddleH = h * 0.24f
            drawRoundRect(
                color = Color(0xFF00D4FF),
                topLeft = Offset(w * 0.06f, leftY * h - paddleH / 2f),
                size = Size(paddleW, paddleH),
                cornerRadius = CornerRadius(10f, 10f)
            )

            // Right coral energy paddle
            drawRoundRect(
                color = Color(0xFFFF3E6C),
                topLeft = Offset(w * 0.94f - paddleW, rightY * h - paddleH / 2f),
                size = Size(paddleW, paddleH),
                cornerRadius = CornerRadius(10f, 10f)
            )

            // Plasma orb
            drawCircle(
                brush = Brush.radialGradient(listOf(Color.White, Color(0xFFFFC145), Color.Transparent)),
                radius = 22f,
                center = Offset(ballX * w, ballY * h)
            )
            drawCircle(color = Color.White, radius = 9f, center = Offset(ballX * w, ballY * h))
        }

        // HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("NEON PONG • FIRST TO 7", style = MaterialTheme.typography.titleLarge, color = Color(0xFF66D1FF))
            Text(
                text = "P1  $playerScore  :  $cpuScore  CPU/P2",
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = MonoFontFamily,
                color = Color.White
            )
            OutlinedButton(onClick = onExit, modifier = Modifier.testTag("neon_pong_exit_button")) {
                Text("Exit to XMB", color = Color.White)
            }
        }

        Text(
            text = "Drag vertically or use S!pad / Gamepad Stick (P2 S!pad automatically takes right paddle!)",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 8.dp)
        )

        winnerText?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(palette.glassSurfaceElevated)
                        .border(1.5.dp, palette.accent, RoundedCornerShape(20.dp))
                        .padding(28.dp)
                ) {
                    Text(msg, style = MaterialTheme.typography.displayMedium, color = Color.White)
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { resetMatch() },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF021022))
                        ) {
                            Text("Rematch")
                        }
                        OutlinedButton(onClick = onExit) {
                            Text("Return to XMB", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
