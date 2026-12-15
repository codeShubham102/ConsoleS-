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
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlin.random.Random

private data class LaserShot(var x: Float, var y: Float)
private data class EnemyShip(var x: Float, var y: Float, val speed: Float, val radius: Float, val hp: Int = 1)
private data class Spark(var x: Float, var y: Float, val vx: Float, val vy: Float, var life: Float, val color: Color)

@Composable
fun SpaceRetroShooterScreen(
    soundEngine: ConsoleSoundEngine,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    val palette = LocalConsolePalette.current
    val padState by ControllerInputBus.latestPrimaryState.collectAsState()

    var playerX by remember { mutableFloatStateOf(0.14f) }
    var playerY by remember { mutableFloatStateOf(0.5f) }
    var score by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(3) }
    var wave by remember { mutableIntStateOf(1) }
    var isGameOver by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }

    val shots = remember { mutableStateListOf<LaserShot>() }
    val enemies = remember { mutableStateListOf<EnemyShip>() }
    val sparks = remember { mutableStateListOf<Spark>() }
    val stars = remember {
        List(54) {
            Triple(Random.nextFloat(), Random.nextFloat(), 0.08f + Random.nextFloat() * 0.25f)
        }
    }
    var starShift by remember { mutableFloatStateOf(0f) }

    fun resetGame() {
        playerX = 0.14f
        playerY = 0.5f
        score = 0
        lives = 3
        wave = 1
        isGameOver = false
        isPaused = false
        shots.clear()
        enemies.clear()
        sparks.clear()
    }

    LaunchedEffect(Unit) {
        ControllerInputBus.actions.collect { action ->
            when (action) {
                ConsoleInputAction.Back -> onExit()
                ConsoleInputAction.Pause -> if (!isGameOver) isPaused = !isPaused
                ConsoleInputAction.Confirm -> {
                    if (isGameOver) resetGame()
                    else if (isPaused) isPaused = false
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(isGameOver, isPaused) {
        if (isGameOver || isPaused) return@LaunchedEffect
        var lastNs = 0L
        var fireCooldown = 0f
        var spawnTimer = 0f

        while (true) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNs = now
                starShift = (starShift + dt * 0.18f) % 1f

                // Read S!pad / Hardware / Virtual Gamepad axes & D-pad
                val st = ControllerInputBus.latestPrimaryState.value
                var dx = st.lx
                var dy = st.ly
                if ((st.buttonsMask and SpadButtonBit.DPAD_LEFT) != 0) dx = -1f
                if ((st.buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0) dx = 1f
                if ((st.buttonsMask and SpadButtonBit.DPAD_UP) != 0) dy = -1f
                if ((st.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) dy = 1f

                playerX = (playerX + dx * dt * 0.65f).coerceIn(0.07f, 0.48f)
                playerY = (playerY + dy * dt * 0.85f).coerceIn(0.10f, 0.90f)

                // Auto-fire + manual Cross/R1/R2 rapid boost
                val rapid = (st.buttonsMask and (SpadButtonBit.CROSS or SpadButtonBit.R1 or SpadButtonBit.R2)) != 0 ||
                    st.r2 > 0.35f
                fireCooldown -= dt
                if (fireCooldown <= 0f) {
                    shots.add(LaserShot(playerX + 0.045f, playerY))
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_LASER, isGameplaySfx = true)
                    fireCooldown = if (rapid) 0.13f else 0.22f
                }

                // Spawn enemy waves
                spawnTimer -= dt
                if (spawnTimer <= 0f) {
                    val speed = 0.22f + wave * 0.032f + Random.nextFloat() * 0.12f
                    enemies.add(
                        EnemyShip(
                            x = 1.05f,
                            y = 0.12f + Random.nextFloat() * 0.76f,
                            speed = speed,
                            radius = 0.032f + Random.nextFloat() * 0.015f
                        )
                    )
                    spawnTimer = (0.95f - wave * 0.07f).coerceAtLeast(0.28f)
                }

                // Advance lasers
                val shotIter = shots.listIterator()
                while (shotIter.hasNext()) {
                    val s = shotIter.next()
                    s.x += dt * 1.25f
                    if (s.x > 1.05f) shotIter.remove()
                }

                // Advance enemies & check collisions
                val enemyIter = enemies.listIterator()
                while (enemyIter.hasNext()) {
                    val e = enemyIter.next()
                    e.x -= e.speed * dt
                    if (e.x < -0.06f) {
                        enemyIter.remove()
                        continue
                    }

                    // Hit by laser?
                    var destroyed = false
                    val sIt = shots.listIterator()
                    while (sIt.hasNext()) {
                        val shot = sIt.next()
                        if (abs(shot.x - e.x) < e.radius * 1.15f && abs(shot.y - e.y) < e.radius * 1.45f) {
                            sIt.remove()
                            destroyed = true
                            break
                        }
                    }
                    if (destroyed) {
                        enemyIter.remove()
                        score += 100
                        wave = 1 + (score / 1000)
                        soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                        repeat(8) {
                            sparks.add(
                                Spark(
                                    x = e.x,
                                    y = e.y,
                                    vx = (Random.nextFloat() - 0.5f) * 0.5f,
                                    vy = (Random.nextFloat() - 0.5f) * 0.5f,
                                    life = 0.45f,
                                    color = if (it % 2 == 0) Color(0xFF00E5FF) else Color(0xFFFF4D8D)
                                )
                            )
                        }
                        continue
                    }

                    // Collided with player starfighter?
                    if (abs(e.x - playerX) < 0.045f && abs(e.y - playerY) < 0.065f) {
                        enemyIter.remove()
                        lives -= 1
                        soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                        if (lives <= 0) {
                            isGameOver = true
                        }
                    }
                }

                // Advance explosion sparks
                val sparkIter = sparks.listIterator()
                while (sparkIter.hasNext()) {
                    val sp = sparkIter.next()
                    sp.x += sp.vx * dt
                    sp.y += sp.vy * dt
                    sp.life -= dt
                    if (sp.life <= 0f) sparkIter.remove()
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030510))
            .testTag("space_shooter_screen")
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    playerX = (playerX + dragAmount.x / size.width).coerceIn(0.06f, 0.50f)
                    playerY = (playerY + dragAmount.y / size.height).coerceIn(0.10f, 0.90f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Deep space nebula backdrop
            drawRect(
                Brush.linearGradient(listOf(Color(0xFF02040D), Color(0xFF081433), Color(0xFF040714)))
            )

            // Parallax starfield
            stars.forEach { (sx, sy, sp) ->
                val x = ((sx - starShift * sp * 4f + 10f) % 1f) * w
                drawCircle(
                    color = Color.White.copy(alpha = 0.35f + sp),
                    radius = (1.5f + sp * 4f),
                    center = Offset(x, sy * h)
                )
            }

            // Lasers
            shots.forEach { s ->
                drawLine(
                    color = Color(0xFF38F8FF),
                    start = Offset(s.x * w - 18f, s.y * h),
                    end = Offset(s.x * w + 14f, s.y * h),
                    strokeWidth = 6f
                )
            }

            // Geometric neon enemies
            enemies.forEach { e ->
                val cx = e.x * w
                val cy = e.y * h
                val r = e.radius * minOf(w, h)
                val diamond = Path().apply {
                    moveTo(cx - r, cy)
                    lineTo(cx, cy - r * 0.85f)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r * 0.85f)
                    close()
                }
                drawPath(diamond, Color(0xFFFF2E63).copy(alpha = 0.32f))
                drawPath(diamond, Color(0xFFFF4D8D), style = Stroke(width = 3.5f))
            }

            // Explosion particles
            sparks.forEach { sp ->
                drawCircle(
                    color = sp.color.copy(alpha = (sp.life * 2f).coerceIn(0f, 1f)),
                    radius = 5f,
                    center = Offset(sp.x * w, sp.y * h)
                )
            }

            // Player Starfighter
            val px = playerX * w
            val py = playerY * h
            val ship = Path().apply {
                moveTo(px + 34f, py)
                lineTo(px - 22f, py - 20f)
                lineTo(px - 10f, py)
                lineTo(px - 22f, py + 20f)
                close()
            }
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFF00C2FF).copy(alpha = 0.45f), Color.Transparent)),
                radius = 46f,
                center = Offset(px - 16f, py)
            )
            drawPath(ship, Color(0xFF00A8FF).copy(alpha = 0.55f))
            drawPath(ship, Color(0xFF7CE8FF), style = Stroke(width = 3.5f))
        }

        // Top HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "SPACE RETRO SHOOTER",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color(0xFF66D1FF)
                )
                Text(
                    text = "SCORE $score  •  WAVE $wave  •  SHIELDS $lives",
                    style = MaterialTheme.typography.labelLarge,
                    fontFamily = MonoFontFamily,
                    color = Color.White
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { isPaused = !isPaused }) {
                    Text(if (isPaused) "Resume" else "Pause", color = Color.White)
                }
                OutlinedButton(
                    onClick = onExit,
                    modifier = Modifier.testTag("space_shooter_exit_button")
                ) {
                    Text("Exit to XMB", color = Color.White)
                }
            }
        }

        Text(
            text = "Drag anywhere or use S!pad / Gamepad Stick to fly • Hold ✕ for Rapid Fire (Active Pad: ${if (padState.buttonsMask != 0) "INPUT" else "READY"})",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.55f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 8.dp)
        )

        if (isGameOver) {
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
                    Text("MISSION OVER", style = MaterialTheme.typography.displayMedium, color = Color.White)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Final Score: $score  •  Wave $wave", style = MaterialTheme.typography.titleMedium, color = palette.accent)
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = { resetGame() },
                            colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF021022))
                        ) {
                            Text("Play Again")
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
