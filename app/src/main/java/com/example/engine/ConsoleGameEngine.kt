package com.example.engine

import com.example.audio.ConsoleSoundEngine
import com.example.model.NativeGameId
import com.example.model.SpadButtonBit
import com.example.model.SpadControllerState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Immutable 60Hz scene snapshot consumed simultaneously by:
 * 1. Phone handheld Canvas
 * 2. HDMI / Smart View Presentation secondary TV display
 * 3. Dedicated Wi-Fi Smart TV Broadcast offscreen renderer (port 8080)
 */
sealed class ConsoleSceneSnapshot {
    data class XmbDashboard(
        val profileName: String,
        val clockText: String,
        val filterLabel: String,
        val tileTitles: List<String>,
        val tileBadges: List<String>,
        val tileSubtitles: List<String>,
        val focusedIndex: Int,
        val potatoModeEnabled: Boolean,
        val darkModeEnabled: Boolean,
        val connectedPlayersCount: Int,
        val accentColorArgb: Int,
        val wavePhase: Float
    ) : ConsoleSceneSnapshot()

    data class SpaceShooterFrame(
        val playerX: Float,
        val playerY: Float,
        val score: Int,
        val lives: Int,
        val wave: Int,
        val starShift: Float,
        val shots: List<Pair<Float, Float>>,
        val enemies: List<EnemyDot>,
        val sparks: List<SparkDot>,
        val isPaused: Boolean,
        val isGameOver: Boolean
    ) : ConsoleSceneSnapshot()

    data class NeonPongFrame(
        val leftY: Float,
        val rightY: Float,
        val ballX: Float,
        val ballY: Float,
        val trail: List<Pair<Float, Float>>,
        val p1Score: Int,
        val p2Score: Int,
        val p2HumanActive: Boolean,
        val winnerText: String?
    ) : ConsoleSceneSnapshot()

    data class CyberDriftFrame(
        val carX: Float, // -1..+1 lane position
        val speedKmh: Int,
        val nitroActive: Boolean,
        val nitroEnergy: Float, // 0..1
        val roadPhase: Float,
        val curveOffset: Float,
        val score: Int,
        val shields: Int,
        val traffic: List<TrafficCar>,
        val isPaused: Boolean,
        val isGameOver: Boolean
    ) : ConsoleSceneSnapshot()

    data class NovaBreakerFrame(
        val paddleX: Float,
        val paddleWidth: Float,
        val balls: List<Pair<Float, Float>>,
        val bricks: List<BrickBlock>,
        val score: Int,
        val level: Int,
        val lives: Int,
        val isPaused: Boolean,
        val isGameOver: Boolean
    ) : ConsoleSceneSnapshot()

    data class RetroArenaFrame(
        val playerX: Float,
        val playerY: Float,
        val aimAngle: Float,
        val bullets: List<Pair<Float, Float>>,
        val enemies: List<EnemyDot>,
        val sparks: List<SparkDot>,
        val score: Int,
        val wave: Int,
        val health: Int,
        val dashCooldown: Float,
        val isPaused: Boolean,
        val isGameOver: Boolean
    ) : ConsoleSceneSnapshot()

    data class RetroCartridgeFrame(
        val frame: Chip8VirtualConsole.FrameSnapshot
    ) : ConsoleSceneSnapshot()
}

data class EnemyDot(val x: Float, val y: Float, val radius: Float, val isBoss: Boolean = false)
data class SparkDot(val x: Float, val y: Float, val life: Float, val colorArgb: Int)
data class TrafficCar(val laneX: Float, val zDepth: Float, val colorArgb: Int) // zDepth: 0=horizon, 1=player
data class BrickBlock(val x: Float, val y: Float, val w: Float, val h: Float, val hp: Int, val colorArgb: Int)

/**
 * Pure-Kotlin 60fps Game Engine driving all 5 built-in ConsoleS Original games
 * from a single source of truth so Phone, HDMI TV, and Wi-Fi TV stay 100% in sync.
 */
class ConsoleGameEngine(private val soundEngine: ConsoleSoundEngine) {

    var activeGame: NativeGameId = NativeGameId.SPACE_SHOOTER
        private set

    // Shared mutable state for active simulation
    private var isPaused = false
    private var isGameOver = false

    // 1. Space Shooter state
    private var ssPlayerX = 0.14f
    private var ssPlayerY = 0.50f
    private var ssScore = 0
    private var ssLives = 3
    private var ssWave = 1
    private var ssStarShift = 0f
    private var ssFireCd = 0f
    private var ssSpawnCd = 0f
    private val ssShots = mutableListOf<FloatArray>() // [x, y]
    private val ssEnemies = mutableListOf<FloatArray>() // [x, y, speed, radius, hp, isBoss]
    private val ssSparks = mutableListOf<FloatArray>() // [x, y, vx, vy, life, colorInt]

    // 2. Neon Pong state
    private var npLeftY = 0.5f
    private var npRightY = 0.5f
    private var npBallX = 0.5f
    private var npBallY = 0.5f
    private var npBallVx = 0.54f
    private var npBallVy = 0.30f
    private var npP1Score = 0
    private var npP2Score = 0
    private var npWinner: String? = null
    private val npTrail = mutableListOf<Pair<Float, Float>>()

    // 3. Cyber Drift GT state
    private var cdCarX = 0f
    private var cdSpeed = 160f
    private var cdNitro = 1f
    private var cdRoadPhase = 0f
    private var cdCurve = 0f
    private var cdScore = 0f
    private var cdShields = 3
    private var cdSpawnCd = 0.6f
    private var cdInvulnCd = 0f
    private val cdTraffic = mutableListOf<TrafficCar>()

    // 4. Nova Breaker state
    private var nbPaddleX = 0.5f
    private var nbPaddleW = 0.18f
    private val nbBalls = mutableListOf<FloatArray>() // [x, y, vx, vy]
    private val nbBricks = mutableListOf<BrickBlock>()
    private var nbScore = 0
    private var nbLevel = 1
    private var nbLives = 3

    // 5. Retro Arena Blaster state
    private var raX = 0.5f
    private var raY = 0.5f
    private var raAim = 0f
    private var raFireCd = 0f
    private var raSpawnCd = 0f
    private var raDashCd = 0f
    private var raScore = 0
    private var raWave = 1
    private var raHealth = 5
    private var raHitCd = 0f
    private val raBullets = mutableListOf<FloatArray>() // [x, y, vx, vy]
    private val raEnemies = mutableListOf<FloatArray>() // [x, y, speed, radius]
    private val raSparks = mutableListOf<FloatArray>()

    fun startGame(gameId: NativeGameId) {
        activeGame = gameId
        resetActiveGame()
    }

    fun togglePause() {
        if (!isGameOver && npWinner == null) {
            isPaused = !isPaused
        }
    }

    fun handleConfirmAction() {
        if (isGameOver || npWinner != null) {
            resetActiveGame()
        } else if (isPaused) {
            isPaused = false
        }
    }

    fun applyTouchDrag(dxNorm: Float, dyNorm: Float) {
        if (isPaused || isGameOver) return
        when (activeGame) {
            NativeGameId.SPACE_SHOOTER -> {
                ssPlayerX = (ssPlayerX + dxNorm).coerceIn(0.07f, 0.52f)
                ssPlayerY = (ssPlayerY + dyNorm).coerceIn(0.10f, 0.90f)
            }
            NativeGameId.NEON_PONG -> {
                npLeftY = (npLeftY + dyNorm).coerceIn(0.14f, 0.86f)
            }
            NativeGameId.CYBER_DRIFT -> {
                cdCarX = (cdCarX + dxNorm * 2.2f).coerceIn(-0.88f, 0.88f)
            }
            NativeGameId.NOVA_BREAKER -> {
                nbPaddleX = (nbPaddleX + dxNorm).coerceIn(nbPaddleW / 2f + 0.02f, 1f - nbPaddleW / 2f - 0.02f)
            }
            NativeGameId.RETRO_ARENA -> {
                raX = (raX + dxNorm).coerceIn(0.06f, 0.94f)
                raY = (raY + dyNorm).coerceIn(0.10f, 0.90f)
            }
        }
    }

    fun resetActiveGame() {
        isPaused = false
        isGameOver = false
        when (activeGame) {
            NativeGameId.SPACE_SHOOTER -> {
                ssPlayerX = 0.14f; ssPlayerY = 0.5f; ssScore = 0; ssLives = 3; ssWave = 1
                ssFireCd = 0f; ssSpawnCd = 0.2f
                ssShots.clear(); ssEnemies.clear(); ssSparks.clear()
            }
            NativeGameId.NEON_PONG -> {
                npLeftY = 0.5f; npRightY = 0.5f; npP1Score = 0; npP2Score = 0; npWinner = null
                resetPongBall(true)
            }
            NativeGameId.CYBER_DRIFT -> {
                cdCarX = 0f; cdSpeed = 165f; cdNitro = 1f; cdRoadPhase = 0f; cdCurve = 0f
                cdScore = 0f; cdShields = 3; cdSpawnCd = 0.55f; cdInvulnCd = 0f
                cdTraffic.clear()
            }
            NativeGameId.NOVA_BREAKER -> {
                nbPaddleX = 0.5f; nbPaddleW = 0.19f; nbScore = 0; nbLevel = 1; nbLives = 3
                nbBalls.clear()
                nbBalls.add(floatArrayOf(0.5f, 0.72f, 0.36f, -0.56f))
                buildBrickStage(1)
            }
            NativeGameId.RETRO_ARENA -> {
                raX = 0.5f; raY = 0.5f; raAim = 0f; raFireCd = 0f; raSpawnCd = 0.4f
                raDashCd = 0f; raScore = 0; raWave = 1; raHealth = 5; raHitCd = 0f
                raBullets.clear(); raEnemies.clear(); raSparks.clear()
            }
        }
    }

    fun step(
        dtRaw: Float,
        primary: SpadControllerState,
        p2: SpadControllerState?
    ): ConsoleSceneSnapshot {
        val dt = dtRaw.coerceIn(0.001f, 0.05f)
        return when (activeGame) {
            NativeGameId.SPACE_SHOOTER -> stepSpaceShooter(dt, primary)
            NativeGameId.NEON_PONG -> stepNeonPong(dt, primary, p2)
            NativeGameId.CYBER_DRIFT -> stepCyberDrift(dt, primary)
            NativeGameId.NOVA_BREAKER -> stepNovaBreaker(dt, primary)
            NativeGameId.RETRO_ARENA -> stepRetroArena(dt, primary)
        }
    }

    private fun stepSpaceShooter(dt: Float, st: SpadControllerState): ConsoleSceneSnapshot.SpaceShooterFrame {
        if (!isPaused && !isGameOver) {
            ssStarShift = (ssStarShift + dt * 0.22f) % 1f
            var dx = st.lx
            var dy = st.ly
            if ((st.buttonsMask and SpadButtonBit.DPAD_LEFT) != 0) dx = -1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0) dx = 1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_UP) != 0) dy = -1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) dy = 1f

            ssPlayerX = (ssPlayerX + dx * dt * 0.68f).coerceIn(0.07f, 0.50f)
            ssPlayerY = (ssPlayerY + dy * dt * 0.88f).coerceIn(0.10f, 0.90f)

            val rapid = (st.buttonsMask and (SpadButtonBit.CROSS or SpadButtonBit.R1 or SpadButtonBit.R2)) != 0 || st.r2 > 0.35f
            ssFireCd -= dt
            if (ssFireCd <= 0f) {
                ssShots.add(floatArrayOf(ssPlayerX + 0.045f, ssPlayerY))
                if (rapid && ssWave >= 2) {
                    ssShots.add(floatArrayOf(ssPlayerX + 0.03f, (ssPlayerY - 0.035f).coerceAtLeast(0.06f)))
                    ssShots.add(floatArrayOf(ssPlayerX + 0.03f, (ssPlayerY + 0.035f).coerceAtMost(0.94f)))
                }
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_LASER, isGameplaySfx = true)
                ssFireCd = if (rapid) 0.13f else 0.23f
            }

            ssSpawnCd -= dt
            if (ssSpawnCd <= 0f) {
                val spawnBoss = ssScore > 0 && ssScore % 1000 == 0 && ssEnemies.none { it[5] > 0.5f }
                val speed = if (spawnBoss) 0.11f else 0.23f + ssWave * 0.03f + Random.nextFloat() * 0.12f
                val rad = if (spawnBoss) 0.068f else 0.030f + Random.nextFloat() * 0.015f
                val hp = if (spawnBoss) 5f else 1f
                ssEnemies.add(floatArrayOf(1.06f, 0.14f + Random.nextFloat() * 0.72f, speed, rad, hp, if (spawnBoss) 1f else 0f))
                ssSpawnCd = (0.92f - ssWave * 0.065f).coerceAtLeast(0.26f)
            }

            val sIter = ssShots.listIterator()
            while (sIter.hasNext()) {
                val s = sIter.next()
                s[0] += dt * 1.28f
                if (s[0] > 1.06f) sIter.remove()
            }

            val eIter = ssEnemies.listIterator()
            while (eIter.hasNext()) {
                val e = eIter.next()
                e[0] -= e[2] * dt
                if (e[0] < -0.07f) {
                    eIter.remove()
                    continue
                }
                var destroyed = false
                val shIt = ssShots.listIterator()
                while (shIt.hasNext()) {
                    val shot = shIt.next()
                    if (abs(shot[0] - e[0]) < e[3] * 1.15f && abs(shot[1] - e[1]) < e[3] * 1.45f) {
                        shIt.remove()
                        e[4] -= 1f
                        if (e[4] <= 0f) {
                            destroyed = true
                            break
                        }
                    }
                }
                if (destroyed) {
                    eIter.remove()
                    ssScore += if (e[5] > 0.5f) 400 else 100
                    ssWave = 1 + (ssScore / 1000)
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                    spawnSparks(ssSparks, e[0], e[1], if (e[5] > 0.5f) 14 else 7)
                    continue
                }
                if (abs(e[0] - ssPlayerX) < e[3] + 0.025f && abs(e[1] - ssPlayerY) < e[3] + 0.035f) {
                    eIter.remove()
                    ssLives -= 1
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                    spawnSparks(ssSparks, ssPlayerX, ssPlayerY, 10)
                    if (ssLives <= 0) isGameOver = true
                }
            }
            stepSparks(ssSparks, dt)
        }

        return ConsoleSceneSnapshot.SpaceShooterFrame(
            playerX = ssPlayerX,
            playerY = ssPlayerY,
            score = ssScore,
            lives = ssLives,
            wave = ssWave,
            starShift = ssStarShift,
            shots = ssShots.map { it[0] to it[1] },
            enemies = ssEnemies.map { EnemyDot(it[0], it[1], it[3], it[5] > 0.5f) },
            sparks = ssSparks.map { SparkDot(it[0], it[1], it[4], it[5].toInt()) },
            isPaused = isPaused,
            isGameOver = isGameOver
        )
    }

    private fun stepNeonPong(dt: Float, p1: SpadControllerState, p2: SpadControllerState?): ConsoleSceneSnapshot.NeonPongFrame {
        if (!isPaused && npWinner == null) {
            val paddleHalf = 0.12f
            var dy1 = p1.ly
            if ((p1.buttonsMask and SpadButtonBit.DPAD_UP) != 0) dy1 = -1f
            if ((p1.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) dy1 = 1f
            npLeftY = (npLeftY + dy1 * dt * 0.98f).coerceIn(0.14f, 0.86f)

            if (p2 != null) {
                var dy2 = p2.ly
                if ((p2.buttonsMask and SpadButtonBit.DPAD_UP) != 0) dy2 = -1f
                if ((p2.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) dy2 = 1f
                npRightY = (npRightY + dy2 * dt * 0.98f).coerceIn(0.14f, 0.86f)
            } else {
                val diff = npBallY - npRightY
                npRightY = (npRightY + diff.coerceIn(-0.62f, 0.62f) * dt * 1.45f).coerceIn(0.14f, 0.86f)
            }

            npBallX += npBallVx * dt
            npBallY += npBallVy * dt
            npTrail.add(npBallX to npBallY)
            if (npTrail.size > 14) npTrail.removeAt(0)

            if (npBallY < 0.06f) {
                npBallY = 0.06f; npBallVy = abs(npBallVy)
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
            } else if (npBallY > 0.94f) {
                npBallY = 0.94f; npBallVy = -abs(npBallVy)
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
            }

            if (npBallX <= 0.085f && npBallX >= 0.045f && abs(npBallY - npLeftY) <= paddleHalf) {
                npBallX = 0.086f
                npBallVx = (abs(npBallVx) * 1.06f).coerceAtMost(1.18f)
                npBallVy = ((npBallY - npLeftY) / paddleHalf) * 0.72f
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
            }
            if (npBallX >= 0.915f && npBallX <= 0.955f && abs(npBallY - npRightY) <= paddleHalf) {
                npBallX = 0.914f
                npBallVx = -(abs(npBallVx) * 1.06f).coerceAtMost(1.18f)
                npBallVy = ((npBallY - npRightY) / paddleHalf) * 0.72f
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
            }

            if (npBallX < 0f) {
                npP2Score += 1
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_SCORE, isGameplaySfx = true)
                if (npP2Score >= 7) {
                    npWinner = if (p2 != null) "PLAYER 2 WINS ($npP2Score - $npP1Score)" else "CPU WINS ($npP2Score - $npP1Score)"
                } else resetPongBall(true)
            } else if (npBallX > 1f) {
                npP1Score += 1
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_SCORE, isGameplaySfx = true)
                if (npP1Score >= 7) npWinner = "PLAYER 1 WINS ($npP1Score - $npP2Score)" else resetPongBall(false)
            }
        }
        return ConsoleSceneSnapshot.NeonPongFrame(
            leftY = npLeftY,
            rightY = npRightY,
            ballX = npBallX,
            ballY = npBallY,
            trail = npTrail.toList(),
            p1Score = npP1Score,
            p2Score = npP2Score,
            p2HumanActive = p2 != null,
            winnerText = npWinner
        )
    }

    private fun resetPongBall(serveRight: Boolean) {
        npBallX = 0.5f; npBallY = 0.5f
        npBallVx = if (serveRight) 0.52f else -0.52f
        npBallVy = if ((npP1Score + npP2Score) % 2 == 0) 0.30f else -0.30f
        npTrail.clear()
    }

    private fun stepCyberDrift(dt: Float, st: SpadControllerState): ConsoleSceneSnapshot.CyberDriftFrame {
        val nitroBtn = (st.buttonsMask and (SpadButtonBit.CROSS or SpadButtonBit.R2 or SpadButtonBit.R1)) != 0 || st.r2 > 0.35f
        val brakeBtn = (st.buttonsMask and (SpadButtonBit.CIRCLE or SpadButtonBit.L2)) != 0 || st.l2 > 0.35f
        val nitroActive = nitroBtn && cdNitro > 0.08f && !isPaused && !isGameOver

        if (!isPaused && !isGameOver) {
            var steer = st.lx
            if ((st.buttonsMask and SpadButtonBit.DPAD_LEFT) != 0) steer = -1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0) steer = 1f

            cdCarX = (cdCarX + steer * dt * 1.65f).coerceIn(-0.88f, 0.88f)
            val targetSpeed = when {
                nitroActive -> 335f
                brakeBtn -> 115f
                else -> 215f + (cdScore / 400f).coerceAtMost(65f)
            }
            cdSpeed += (targetSpeed - cdSpeed) * dt * 3.5f
            cdNitro = if (nitroActive) (cdNitro - dt * 0.42f).coerceAtLeast(0f) else (cdNitro + dt * 0.18f).coerceAtMost(1f)
            cdRoadPhase = (cdRoadPhase + dt * (cdSpeed / 85f)) % 1f
            cdCurve = sin(cdScore * 0.008f) * 0.38f
            cdScore += dt * (cdSpeed * 0.45f)
            if (cdInvulnCd > 0f) cdInvulnCd -= dt

            cdSpawnCd -= dt
            if (cdSpawnCd <= 0f) {
                val lanes = floatArrayOf(-0.62f, 0f, 0.62f)
                val colors = intArrayOf(0xFFFF3B5C.toInt(), 0xFFFFB830.toInt(), 0xFF9D4EDD.toInt(), 0xFF00E5FF.toInt())
                cdTraffic.add(TrafficCar(lanes.random(), 0.02f, colors.random()))
                cdSpawnCd = (0.95f - (cdSpeed / 550f)).coerceAtLeast(0.32f)
            }

            val iter = cdTraffic.listIterator()
            while (iter.hasNext()) {
                val car = iter.next()
                val nextZ = car.zDepth + dt * (cdSpeed / 245f) * (0.45f + car.zDepth * 1.4f)
                if (nextZ >= 1.08f) {
                    iter.remove()
                    cdScore += 50f
                } else {
                    iter.set(car.copy(zDepth = nextZ))
                    if (nextZ in 0.84f..0.98f && abs(car.laneX - cdCarX) < 0.34f && cdInvulnCd <= 0f) {
                        iter.remove()
                        cdShields -= 1
                        cdInvulnCd = 1.2f
                        cdSpeed = 120f
                        soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                        if (cdShields <= 0) isGameOver = true
                    }
                }
            }
        }

        return ConsoleSceneSnapshot.CyberDriftFrame(
            carX = cdCarX,
            speedKmh = cdSpeed.toInt(),
            nitroActive = nitroActive,
            nitroEnergy = cdNitro,
            roadPhase = cdRoadPhase,
            curveOffset = cdCurve,
            score = cdScore.toInt(),
            shields = cdShields,
            traffic = cdTraffic.toList(),
            isPaused = isPaused,
            isGameOver = isGameOver
        )
    }

    private fun buildBrickStage(stage: Int) {
        nbBricks.clear()
        val cols = 9
        val rows = (4 + stage).coerceAtMost(6)
        val palette = intArrayOf(
            0xFFFF3B5C.toInt(), 0xFFFF9F1C.toInt(), 0xFFB8FF3B.toInt(),
            0xFF00D4FF.toInt(), 0xFF7C3AED.toInt(), 0xFFFF5EC4.toInt()
        )
        val gap = 0.012f
        val bw = (0.88f - gap * (cols - 1)) / cols
        val bh = 0.048f
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val x = 0.06f + c * (bw + gap)
                val y = 0.14f + r * (bh + gap)
                val hp = if (r == 0 && stage >= 2) 2 else 1
                nbBricks.add(BrickBlock(x, y, bw, bh, hp, palette[r % palette.size]))
            }
        }
    }

    private fun stepNovaBreaker(dt: Float, st: SpadControllerState): ConsoleSceneSnapshot.NovaBreakerFrame {
        if (!isPaused && !isGameOver) {
            var move = st.lx
            if ((st.buttonsMask and SpadButtonBit.DPAD_LEFT) != 0) move = -1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0) move = 1f
            nbPaddleX = (nbPaddleX + move * dt * 1.05f).coerceIn(nbPaddleW / 2f + 0.02f, 1f - nbPaddleW / 2f - 0.02f)

            val bIter = nbBalls.listIterator()
            while (bIter.hasNext()) {
                val b = bIter.next()
                b[0] += b[2] * dt
                b[1] += b[3] * dt

                if (b[0] < 0.02f) { b[0] = 0.02f; b[2] = abs(b[2]); soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true) }
                if (b[0] > 0.98f) { b[0] = 0.98f; b[2] = -abs(b[2]); soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true) }
                if (b[1] < 0.08f) { b[1] = 0.08f; b[3] = abs(b[3]); soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true) }

                // Paddle bounce
                if (b[1] >= 0.86f && b[1] <= 0.91f && b[3] > 0f && abs(b[0] - nbPaddleX) <= nbPaddleW / 2f + 0.02f) {
                    val rel = ((b[0] - nbPaddleX) / (nbPaddleW / 2f)).coerceIn(-1f, 1f)
                    b[1] = 0.858f
                    b[2] = rel * 0.75f
                    b[3] = -(abs(b[3]) * 1.02f).coerceAtMost(0.95f)
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
                }

                // Brick collision
                var hitIdx = -1
                for (i in nbBricks.indices) {
                    val br = nbBricks[i]
                    if (b[0] >= br.x - 0.015f && b[0] <= br.x + br.w + 0.015f &&
                        b[1] >= br.y - 0.015f && b[1] <= br.y + br.h + 0.015f
                    ) {
                        hitIdx = i
                        break
                    }
                }
                if (hitIdx >= 0) {
                    val br = nbBricks[hitIdx]
                    b[3] = -b[3]
                    if (br.hp <= 1) {
                        nbBricks.removeAt(hitIdx)
                        nbScore += 50
                        // Multi-ball bonus every 500 points
                        if (nbScore % 500 == 0 && nbBalls.size < 3) {
                            bIter.add(floatArrayOf(b[0], b[1], -b[2], -abs(b[3])))
                        }
                    } else {
                        nbBricks[hitIdx] = br.copy(hp = br.hp - 1, colorArgb = 0xFFFFFFFF.toInt())
                        nbScore += 25
                    }
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_SCORE, isGameplaySfx = true)
                }

                if (b[1] > 1.03f) {
                    bIter.remove()
                }
            }

            if (nbBalls.isEmpty()) {
                nbLives -= 1
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                if (nbLives <= 0) {
                    isGameOver = true
                } else {
                    nbBalls.add(floatArrayOf(nbPaddleX, 0.74f, 0.35f, -0.58f))
                }
            }

            if (nbBricks.isEmpty()) {
                nbLevel += 1
                nbPaddleW = (nbPaddleW - 0.01f).coerceAtLeast(0.13f)
                buildBrickStage(nbLevel)
                nbBalls.clear()
                nbBalls.add(floatArrayOf(nbPaddleX, 0.74f, 0.40f, -0.62f))
                soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL, isGameplaySfx = true)
            }
        }

        return ConsoleSceneSnapshot.NovaBreakerFrame(
            paddleX = nbPaddleX,
            paddleWidth = nbPaddleW,
            balls = nbBalls.map { it[0] to it[1] },
            bricks = nbBricks.toList(),
            score = nbScore,
            level = nbLevel,
            lives = nbLives,
            isPaused = isPaused,
            isGameOver = isGameOver
        )
    }

    private fun stepRetroArena(dt: Float, st: SpadControllerState): ConsoleSceneSnapshot.RetroArenaFrame {
        if (!isPaused && !isGameOver) {
            var mx = st.lx
            var my = st.ly
            if ((st.buttonsMask and SpadButtonBit.DPAD_LEFT) != 0) mx = -1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0) mx = 1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_UP) != 0) my = -1f
            if ((st.buttonsMask and SpadButtonBit.DPAD_DOWN) != 0) my = 1f

            if (raDashCd > 0f) raDashCd = (raDashCd - dt).coerceAtLeast(0f)
            if (raHitCd > 0f) raHitCd = (raHitCd - dt).coerceAtLeast(0f)

            val dashPressed = (st.buttonsMask and (SpadButtonBit.L1 or SpadButtonBit.SQUARE)) != 0
            val moveSpeed = if (dashPressed && raDashCd <= 0f) {
                raDashCd = 1.4f
                1.65f
            } else {
                0.48f
            }
            raX = (raX + mx * dt * moveSpeed).coerceIn(0.06f, 0.94f)
            raY = (raY + my * dt * moveSpeed * 1.2f).coerceIn(0.10f, 0.90f)

            // Aim with Right Stick, or auto-aim at nearest arena enemy
            if (hypot(st.rx.toDouble(), st.ry.toDouble()) > 0.25) {
                raAim = kotlin.math.atan2(st.ry.toDouble(), st.rx.toDouble()).toFloat()
            } else {
                val nearest = raEnemies.minByOrNull { hypot((it[0] - raX).toDouble(), (it[1] - raY).toDouble()) }
                if (nearest != null) {
                    raAim = kotlin.math.atan2((nearest[1] - raY).toDouble(), (nearest[0] - raX).toDouble()).toFloat()
                }
            }

            val turbo = (st.buttonsMask and (SpadButtonBit.CROSS or SpadButtonBit.R1 or SpadButtonBit.R2)) != 0 || st.r2 > 0.35f
            raFireCd -= dt
            if (raFireCd <= 0f && (raEnemies.isNotEmpty() || turbo || hypot(st.rx.toDouble(), st.ry.toDouble()) > 0.25)) {
                val speed = 1.05f
                raBullets.add(floatArrayOf(raX, raY, cos(raAim) * speed, sin(raAim) * speed))
                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_LASER, isGameplaySfx = true)
                raFireCd = if (turbo) 0.13f else 0.24f
            }

            raSpawnCd -= dt
            if (raSpawnCd <= 0f) {
                val edge = Random.nextInt(4)
                val sx = when (edge) { 0 -> 0.02f; 1 -> 0.98f; else -> Random.nextFloat() }
                val sy = when (edge) { 2 -> 0.08f; 3 -> 0.96f; else -> 0.10f + Random.nextFloat() * 0.80f }
                raEnemies.add(floatArrayOf(sx, sy, 0.15f + raWave * 0.022f, 0.026f))
                raSpawnCd = (0.95f - raWave * 0.07f).coerceAtLeast(0.28f)
            }

            val bIt = raBullets.listIterator()
            while (bIt.hasNext()) {
                val b = bIt.next()
                b[0] += b[2] * dt
                b[1] += b[3] * dt
                if (b[0] < -0.04f || b[0] > 1.04f || b[1] < -0.04f || b[1] > 1.04f) bIt.remove()
            }

            val eIt = raEnemies.listIterator()
            while (eIt.hasNext()) {
                val e = eIt.next()
                val dist = hypot((raX - e[0]).toDouble(), (raY - e[1]).toDouble()).toFloat().coerceAtLeast(0.001f)
                e[0] += ((raX - e[0]) / dist) * e[2] * dt
                e[1] += ((raY - e[1]) / dist) * e[2] * dt

                var hit = false
                val shIt = raBullets.listIterator()
                while (shIt.hasNext()) {
                    val b = shIt.next()
                    if (abs(b[0] - e[0]) < 0.036f && abs(b[1] - e[1]) < 0.048f) {
                        shIt.remove()
                        hit = true
                        break
                    }
                }
                if (hit) {
                    eIt.remove()
                    raScore += 100
                    raWave = 1 + raScore / 1200
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                    spawnSparks(raSparks, e[0], e[1], 7)
                    continue
                }
                if (dist < 0.052f && raHitCd <= 0f) {
                    eIt.remove()
                    raHealth -= 1
                    raHitCd = 0.8f
                    soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_EXPLOSION, isGameplaySfx = true)
                    spawnSparks(raSparks, raX, raY, 10)
                    if (raHealth <= 0) isGameOver = true
                }
            }
            stepSparks(raSparks, dt)
        }

        return ConsoleSceneSnapshot.RetroArenaFrame(
            playerX = raX,
            playerY = raY,
            aimAngle = raAim,
            bullets = raBullets.map { it[0] to it[1] },
            enemies = raEnemies.map { EnemyDot(it[0], it[1], it[3]) },
            sparks = raSparks.map { SparkDot(it[0], it[1], it[4], it[5].toInt()) },
            score = raScore,
            wave = raWave,
            health = raHealth,
            dashCooldown = raDashCd,
            isPaused = isPaused,
            isGameOver = isGameOver
        )
    }

    private fun spawnSparks(target: MutableList<FloatArray>, x: Float, y: Float, count: Int) {
        repeat(count) { idx ->
            val col = if (idx % 2 == 0) 0xFF00E5FF.toInt() else 0xFFFF4D8D.toInt()
            target.add(floatArrayOf(x, y, (Random.nextFloat() - 0.5f) * 0.55f, (Random.nextFloat() - 0.5f) * 0.55f, 0.42f, col.toFloat()))
        }
    }

    private fun stepSparks(target: MutableList<FloatArray>, dt: Float) {
        val it = target.listIterator()
        while (it.hasNext()) {
            val sp = it.next()
            sp[0] += sp[2] * dt
            sp[1] += sp[3] * dt
            sp[4] -= dt
            if (sp[4] <= 0f) it.remove()
        }
    }
}
