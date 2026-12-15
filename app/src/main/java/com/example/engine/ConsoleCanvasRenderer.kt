package com.example.engine

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Shared 60fps pure-Android Canvas renderer used identically by:
 * 1. Phone handheld viewport
 * 2. HDMI / USB-C / Extended Smart View Presentation TV Display
 * 3. Dedicated ConsoleS-Only Wi-Fi Smart TV Broadcast (port 8080 MJPEG stream)
 *
 * Because all three targets render from the same immutable ConsoleSceneSnapshot,
 * the TV ONLY shows ConsoleS — never Android notifications, system bars, or phone overlays.
 */
object ConsoleCanvasRenderer {

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    private val subTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(210, 210, 228, 255)
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }

    fun drawScene(canvas: Canvas, width: Float, height: Float, snapshot: ConsoleSceneSnapshot) {
        if (width <= 1f || height <= 1f) return
        when (snapshot) {
            is ConsoleSceneSnapshot.XmbDashboard -> drawXmbTvDashboard(canvas, width, height, snapshot)
            is ConsoleSceneSnapshot.SpaceShooterFrame -> drawSpaceShooter(canvas, width, height, snapshot)
            is ConsoleSceneSnapshot.NeonPongFrame -> drawNeonPong(canvas, width, height, snapshot)
            is ConsoleSceneSnapshot.CyberDriftFrame -> drawCyberDrift(canvas, width, height, snapshot)
            is ConsoleSceneSnapshot.NovaBreakerFrame -> drawNovaBreaker(canvas, width, height, snapshot)
            is ConsoleSceneSnapshot.RetroArenaFrame -> drawRetroArena(canvas, width, height, snapshot)
            is ConsoleSceneSnapshot.RetroCartridgeFrame -> drawRetroCartridge(canvas, width, height, snapshot.frame)
        }
    }

    private fun drawXmbTvDashboard(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: ConsoleSceneSnapshot.XmbDashboard
    ) {
        val topColor = if (s.darkModeEnabled) Color.rgb(3, 7, 18) else Color.rgb(16, 42, 92)
        val bottomColor = if (s.darkModeEnabled) Color.rgb(7, 17, 40) else Color.rgb(10, 24, 62)
        bgPaint.shader = LinearGradient(0f, 0f, w, h, topColor, bottomColor, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Signature animated PS4/ConsoleS silk wave ribbons
        val accent = s.accentColorArgb
        for (ribbon in 0..2) {
            val path = Path()
            val baseY = h * (0.48f + ribbon * 0.11f)
            val amp = h * (0.045f + ribbon * 0.015f)
            path.moveTo(0f, baseY)
            var x = 0f
            val step = w / 28f
            while (x <= w + step) {
                val t = (x / w) * 6.28f + s.wavePhase + ribbon * 1.4f
                val y = baseY + sin(t) * amp + cos(t * 0.5f) * (amp * 0.35f)
                path.lineTo(x, y)
                x += step
            }
            strokePaint.color = Color.argb(65 - ribbon * 16, Color.red(accent), Color.green(accent), Color.blue(accent))
            strokePaint.strokeWidth = h * (0.012f - ribbon * 0.002f)
            canvas.drawPath(path, strokePaint)
        }

        // Top living-room console status bar
        val pad = w * 0.045f
        textPaint.color = Color.WHITE
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = h * 0.052f
        canvas.drawText("ConsoleS", pad, h * 0.095f, textPaint)

        // Accent pill next to ConsoleS logo
        subTextPaint.color = Color.argb(230, Color.red(accent), Color.green(accent), Color.blue(accent))
        subTextPaint.textAlign = Paint.Align.LEFT
        subTextPaint.textSize = h * 0.028f
        canvas.drawText("DEDICATED TV CONSOLE • ${s.filterLabel.uppercase()}", pad + w * 0.19f, h * 0.092f, subTextPaint)

        // Right-side status info (Profile • Players • Clock)
        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.textSize = h * 0.036f
        textPaint.color = Color.WHITE
        canvas.drawText("${s.profileName}  •  ${s.clockText}", w - pad, h * 0.092f, textPaint)

        subTextPaint.textAlign = Paint.Align.RIGHT
        subTextPaint.textSize = h * 0.024f
        val modeTag = buildString {
            append("${s.connectedPlayersCount}P READY")
            if (s.potatoModeEnabled) append(" • POTATO 480P BOOST")
        }
        subTextPaint.color = Color.argb(210, 170, 215, 255)
        canvas.drawText(modeTag, w - pad, h * 0.135f, subTextPaint)

        // Horizontal XMB tile rail centered around focusedIndex
        val count = s.tileTitles.size
        if (count > 0) {
            val focused = s.focusedIndex.coerceIn(0, count - 1)
            val cardW = w * 0.21f
            val cardH = h * 0.36f
            val focusedW = w * 0.27f
            val focusedH = h * 0.44f
            val gap = w * 0.025f
            val centerY = h * 0.50f
            val centerX = w * 0.50f

            for (offset in -2..2) {
                val idx = focused + offset
                if (idx !in 0 until count) continue
                val isFocused = offset == 0
                val cw = if (isFocused) focusedW else cardW
                val ch = if (isFocused) focusedH else cardH
                val cx = centerX + offset * (cardW + gap) + (if (offset > 0) (focusedW - cardW) * 0.45f else if (offset < 0) -(focusedW - cardW) * 0.45f else 0f)
                val rect = RectF(cx - cw / 2f, centerY - ch / 2f, cx + cw / 2f, centerY + ch / 2f)

                // Card surface
                fillPaint.color = if (isFocused) Color.argb(235, 16, 30, 62) else Color.argb(185, 10, 20, 42)
                canvas.drawRoundRect(rect, h * 0.028f, h * 0.028f, fillPaint)

                // Card top accent banner
                val bannerRect = RectF(rect.left, rect.top, rect.right, rect.top + ch * 0.46f)
                val bannerStart = if (isFocused) accent else Color.argb(130, 50, 100, 180)
                val bannerEnd = Color.argb(210, 14, 24, 54)
                bgPaint.shader = LinearGradient(bannerRect.left, bannerRect.top, bannerRect.right, bannerRect.bottom, bannerStart, bannerEnd, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(bannerRect, h * 0.028f, h * 0.028f, bgPaint)
                bgPaint.shader = null

                // Glowing border on focused tile
                strokePaint.color = if (isFocused) accent else Color.argb(75, 255, 255, 255)
                strokePaint.strokeWidth = if (isFocused) h * 0.008f else h * 0.003f
                canvas.drawRoundRect(rect, h * 0.028f, h * 0.028f, strokePaint)

                // Badge label inside top banner
                textPaint.textAlign = Paint.Align.LEFT
                textPaint.textSize = h * (if (isFocused) 0.026f else 0.022f)
                textPaint.color = Color.WHITE
                val badge = s.tileBadges.getOrElse(idx) { "GAME" }
                canvas.drawText(badge, rect.left + cw * 0.08f, rect.top + ch * 0.18f, textPaint)

                // Tile title
                textPaint.textSize = h * (if (isFocused) 0.038f else 0.028f)
                textPaint.color = Color.WHITE
                val title = ellipsize(s.tileTitles[idx], if (isFocused) 20 else 16)
                canvas.drawText(title, rect.left + cw * 0.08f, rect.top + ch * 0.68f, textPaint)

                // Subtitle on focused card
                if (isFocused) {
                    subTextPaint.textAlign = Paint.Align.LEFT
                    subTextPaint.textSize = h * 0.024f
                    subTextPaint.color = Color.argb(220, 195, 222, 255)
                    val sub = ellipsize(s.tileSubtitles.getOrElse(idx) { "" }, 34)
                    canvas.drawText(sub, rect.left + cw * 0.08f, rect.top + ch * 0.84f, subTextPaint)
                }
            }

            // Focused action prompt bar at bottom
            val focusedTitle = s.tileTitles[focused]
            fillPaint.color = Color.argb(175, 8, 16, 36)
            val footerRect = RectF(pad, h * 0.83f, w - pad, h * 0.94f)
            canvas.drawRoundRect(footerRect, h * 0.024f, h * 0.024f, fillPaint)
            strokePaint.color = Color.argb(110, Color.red(accent), Color.green(accent), Color.blue(accent))
            strokePaint.strokeWidth = h * 0.003f
            canvas.drawRoundRect(footerRect, h * 0.024f, h * 0.024f, strokePaint)

            textPaint.textAlign = Paint.Align.LEFT
            textPaint.textSize = h * 0.032f
            textPaint.color = Color.WHITE
            canvas.drawText("✕ PLAY  $focusedTitle", footerRect.left + w * 0.025f, h * 0.90f, textPaint)

            subTextPaint.textAlign = Paint.Align.RIGHT
            subTextPaint.textSize = h * 0.025f
            subTextPaint.color = Color.argb(215, 190, 215, 255)
            canvas.drawText("D-PAD / STICK: BROWSE  •  L1/R1: FILTER  •  USE PHONE DECK OR S!PAD", footerRect.right - w * 0.025f, h * 0.898f, subTextPaint)
        }
    }

    private fun drawSpaceShooter(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: ConsoleSceneSnapshot.SpaceShooterFrame
    ) {
        bgPaint.shader = LinearGradient(0f, 0f, w, h, Color.rgb(4, 7, 22), Color.rgb(10, 18, 46), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Parallax starfield
        fillPaint.color = Color.argb(165, 215, 238, 255)
        for (i in 0 until 44) {
            val sx = (((i * 0.173f) - s.starShift * (1f + (i % 3) * 0.55f)) % 1f + 1f) % 1f
            val sy = ((i * 0.291f) % 1f)
            canvas.drawCircle(sx * w, sy * h, if (i % 4 == 0) h * 0.0055f else h * 0.003f, fillPaint)
        }

        // Laser bolts
        fillPaint.color = Color.rgb(0, 240, 255)
        for ((x, y) in s.shots) {
            canvas.drawRoundRect(
                x * w - w * 0.015f, y * h - h * 0.006f,
                x * w + w * 0.022f, y * h + h * 0.006f,
                h * 0.005f, h * 0.005f, fillPaint
            )
        }

        // Enemy fighters & bosses
        for (e in s.enemies) {
            val r = e.radius * min(w, h)
            val cx = e.x * w
            val cy = e.y * h
            fillPaint.color = if (e.isBoss) Color.rgb(255, 184, 48) else Color.rgb(255, 59, 92)
            canvas.drawCircle(cx, cy, r, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = h * 0.004f
            canvas.drawCircle(cx, cy, r * 0.55f, strokePaint)
        }

        // Sparks
        for (sp in s.sparks) {
            val alpha = (sp.life * 2.3f).coerceIn(0f, 1f)
            fillPaint.color = Color.argb((alpha * 255).toInt(), Color.red(sp.colorArgb), Color.green(sp.colorArgb), Color.blue(sp.colorArgb))
            canvas.drawCircle(sp.x * w, sp.y * h, h * 0.009f * alpha, fillPaint)
        }

        // Player starfighter
        val px = s.playerX * w
        val py = s.playerY * h
        val shipPath = Path().apply {
            moveTo(px + w * 0.036f, py)
            lineTo(px - w * 0.024f, py - h * 0.034f)
            lineTo(px - w * 0.012f, py)
            lineTo(px - w * 0.024f, py + h * 0.034f)
            close()
        }
        fillPaint.color = Color.rgb(0, 180, 255)
        canvas.drawPath(shipPath, fillPaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = h * 0.004f
        canvas.drawPath(shipPath, strokePaint)

        // HUD
        drawGameHud(
            canvas, w, h,
            left = "SPACE RETRO SHOOTER • WAVE ${s.wave}",
            center = "SCORE ${s.score}",
            right = "LIVES ${"♥".repeat(s.lives.coerceAtLeast(0))}"
        )

        if (s.isPaused) drawCenterBanner(canvas, w, h, "PAUSED", "Press OPTIONS or ✕ to Resume • ○ Exit")
        if (s.isGameOver) drawCenterBanner(canvas, w, h, "MISSION OVER • SCORE ${s.score}", "Press ✕ to Play Again • ○ Return to XMB")
    }

    private fun drawNeonPong(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: ConsoleSceneSnapshot.NeonPongFrame
    ) {
        bgPaint.shader = LinearGradient(0f, 0f, w, h, Color.rgb(5, 9, 24), Color.rgb(10, 16, 40), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Center neon net
        fillPaint.color = Color.argb(95, 255, 255, 255)
        for (i in 0 until 16) {
            val y = (i + 0.25f) * (h / 16f)
            canvas.drawRect(w * 0.497f, y, w * 0.503f, y + h / 26f, fillPaint)
        }

        // Ball trail
        s.trail.forEachIndexed { idx, (tx, ty) ->
            val ratio = (idx + 1f) / s.trail.size.coerceAtLeast(1)
            fillPaint.color = Color.argb((ratio * 150).toInt(), 0, 224, 255)
            canvas.drawCircle(tx * w, ty * h, h * 0.022f * ratio, fillPaint)
        }

        // Left P1 paddle (Cyan) & Right P2/CPU paddle (Crimson)
        val padH = h * 0.24f
        val padW = w * 0.022f
        fillPaint.color = Color.rgb(0, 195, 255)
        canvas.drawRoundRect(w * 0.055f, s.leftY * h - padH / 2f, w * 0.055f + padW, s.leftY * h + padH / 2f, padW / 2f, padW / 2f, fillPaint)

        fillPaint.color = Color.rgb(255, 59, 92)
        canvas.drawRoundRect(w * 0.945f - padW, s.rightY * h - padH / 2f, w * 0.945f, s.rightY * h + padH / 2f, padW / 2f, padW / 2f, fillPaint)

        // Glowing neon ball
        fillPaint.color = Color.WHITE
        canvas.drawCircle(s.ballX * w, s.ballY * h, h * 0.024f, fillPaint)

        // Big Arcade Scoreboard
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = h * 0.11f
        textPaint.color = Color.argb(235, 0, 210, 255)
        canvas.drawText(s.p1Score.toString(), w * 0.36f, h * 0.16f, textPaint)
        textPaint.color = Color.argb(235, 255, 75, 110)
        canvas.drawText(s.p2Score.toString(), w * 0.64f, h * 0.16f, textPaint)

        drawGameHud(
            canvas, w, h,
            left = "NEON PONG • FIRST TO 7",
            center = if (s.p2HumanActive) "P1 VS P2 (S!PAD)" else "P1 VS CPU",
            right = "○ EXIT"
        )

        if (s.winnerText != null) {
            drawCenterBanner(canvas, w, h, s.winnerText, "Press ✕ for Rematch • ○ Return to XMB")
        }
    }

    private fun drawCyberDrift(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: ConsoleSceneSnapshot.CyberDriftFrame
    ) {
        val horizonY = h * 0.42f
        // Synthwave sky gradient
        bgPaint.shader = LinearGradient(0f, 0f, 0f, horizonY, Color.rgb(14, 6, 36), Color.rgb(88, 22, 110), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, horizonY, bgPaint)
        bgPaint.shader = null

        // Retro glowing sunset sun
        fillPaint.color = Color.rgb(255, 128, 64)
        canvas.drawCircle(w * 0.5f + s.curveOffset * w * 0.18f, horizonY - h * 0.04f, h * 0.15f, fillPaint)
        fillPaint.color = Color.rgb(255, 59, 130)
        canvas.drawRect(0f, horizonY - h * 0.02f, w, horizonY, fillPaint)

        // Ground grid plane
        bgPaint.shader = LinearGradient(0f, horizonY, 0f, h, Color.rgb(12, 8, 30), Color.rgb(4, 10, 24), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, horizonY, w, h, bgPaint)
        bgPaint.shader = null

        // Perspective Highway Trapezoid
        val topCenterX = w * 0.5f + s.curveOffset * w * 0.20f
        val topHalfW = w * 0.06f
        val botHalfW = w * 0.42f
        val roadPath = Path().apply {
            moveTo(topCenterX - topHalfW, horizonY)
            lineTo(topCenterX + topHalfW, horizonY)
            lineTo(w * 0.5f + botHalfW, h)
            lineTo(w * 0.5f - botHalfW, h)
            close()
        }
        fillPaint.color = Color.rgb(20, 24, 44)
        canvas.drawPath(roadPath, fillPaint)

        // Neon Highway Edge Lines
        strokePaint.color = if (s.nitroActive) Color.rgb(0, 255, 240) else Color.rgb(255, 64, 180)
        strokePaint.strokeWidth = h * 0.008f
        canvas.drawLine(topCenterX - topHalfW, horizonY, w * 0.5f - botHalfW, h, strokePaint)
        canvas.drawLine(topCenterX + topHalfW, horizonY, w * 0.5f + botHalfW, h, strokePaint)

        // Animated road lane dashes
        for (i in 0..8) {
            val z = ((i / 9f) + s.roadPhase * (1f / 9f)) % 1f
            val persp = z * z
            val y1 = horizonY + persp * (h - horizonY)
            val y2 = horizonY + ((z + 0.05f).coerceAtMost(1f)).let { it * it } * (h - horizonY)
            val cx = topCenterX + (w * 0.5f - topCenterX) * persp
            val halfW = topHalfW + (botHalfW - topHalfW) * persp
            strokePaint.color = Color.argb(180, 0, 224, 255)
            strokePaint.strokeWidth = (h * 0.003f + persp * h * 0.009f)
            canvas.drawLine(cx - halfW * 0.34f, y1, cx - halfW * 0.34f, y2, strokePaint)
            canvas.drawLine(cx + halfW * 0.34f, y1, cx + halfW * 0.34f, y2, strokePaint)
        }

        // Traffic cars sorted far-to-near
        for (car in s.traffic.sortedBy { it.zDepth }) {
            val z = car.zDepth.coerceIn(0.02f, 1.05f)
            val persp = z * z
            val cy = horizonY + persp * (h - horizonY)
            val cx = topCenterX + (w * 0.5f - topCenterX) * persp
            val halfW = topHalfW + (botHalfW - topHalfW) * persp
            val carScreenX = cx + car.laneX * halfW * 0.72f
            val carW = (w * 0.03f + persp * w * 0.13f)
            val carH = (h * 0.02f + persp * h * 0.095f)
            fillPaint.color = car.colorArgb
            canvas.drawRoundRect(
                carScreenX - carW / 2f, cy - carH,
                carScreenX + carW / 2f, cy,
                carH * 0.25f, carH * 0.25f, fillPaint
            )
            // Tail lights
            fillPaint.color = Color.rgb(255, 240, 240)
            canvas.drawRect(carScreenX - carW * 0.38f, cy - carH * 0.34f, carScreenX - carW * 0.16f, cy - carH * 0.18f, fillPaint)
            canvas.drawRect(carScreenX + carW * 0.16f, cy - carH * 0.34f, carScreenX + carW * 0.38f, cy - carH * 0.18f, fillPaint)
        }

        // Player Cyber GT Supercar at bottom
        val playerX = w * 0.5f + s.carX * botHalfW * 0.72f
        val playerY = h * 0.89f
        val pw = w * 0.14f
        val ph = h * 0.11f
        fillPaint.color = Color.rgb(0, 195, 255)
        canvas.drawRoundRect(playerX - pw / 2f, playerY - ph, playerX + pw / 2f, playerY, ph * 0.24f, ph * 0.24f, fillPaint)
        // Rear spoiler & nitro flames
        fillPaint.color = Color.rgb(15, 25, 55)
        canvas.drawRect(playerX - pw * 0.42f, playerY - ph * 0.85f, playerX + pw * 0.42f, playerY - ph * 0.58f, fillPaint)
        fillPaint.color = if (s.nitroActive) Color.rgb(0, 255, 245) else Color.rgb(255, 59, 92)
        canvas.drawRect(playerX - pw * 0.36f, playerY - ph * 0.32f, playerX - pw * 0.14f, playerY - ph * 0.14f, fillPaint)
        canvas.drawRect(playerX + pw * 0.14f, playerY - ph * 0.32f, playerX + pw * 0.36f, playerY - ph * 0.14f, fillPaint)

        // Nitro gauge bar
        val barRect = RectF(w * 0.04f, h * 0.88f, w * 0.24f, h * 0.92f)
        fillPaint.color = Color.argb(140, 10, 20, 44)
        canvas.drawRoundRect(barRect, h * 0.01f, h * 0.01f, fillPaint)
        fillPaint.color = if (s.nitroActive) Color.rgb(0, 255, 235) else Color.rgb(0, 175, 255)
        canvas.drawRoundRect(barRect.left, barRect.top, barRect.left + barRect.width() * s.nitroEnergy, barRect.bottom, h * 0.01f, h * 0.01f, fillPaint)

        drawGameHud(
            canvas, w, h,
            left = "CYBER DRIFT GT • ${s.speedKmh} KM/H",
            center = "DIST ${s.score}M",
            right = "SHIELD ${"◆".repeat(s.shields.coerceAtLeast(0))}"
        )

        if (s.isPaused) drawCenterBanner(canvas, w, h, "PAUSED", "Press OPTIONS or ✕ to Resume • ○ Exit")
        if (s.isGameOver) drawCenterBanner(canvas, w, h, "CRASHED • ${s.score}M", "Press ✕ to Race Again • ○ Return to XMB")
    }

    private fun drawNovaBreaker(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: ConsoleSceneSnapshot.NovaBreakerFrame
    ) {
        bgPaint.shader = LinearGradient(0f, 0f, w, h, Color.rgb(7, 8, 26), Color.rgb(18, 12, 46), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Neon Bricks
        for (br in s.bricks) {
            fillPaint.color = br.colorArgb
            canvas.drawRoundRect(
                br.x * w, br.y * h,
                (br.x + br.w) * w, (br.y + br.h) * h,
                h * 0.012f, h * 0.012f, fillPaint
            )
            if (br.hp > 1) {
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = h * 0.004f
                canvas.drawRoundRect(
                    br.x * w, br.y * h,
                    (br.x + br.w) * w, (br.y + br.h) * h,
                    h * 0.012f, h * 0.012f, strokePaint
                )
            }
        }

        // Paddle
        val pw = s.paddleWidth * w
        val px = s.paddleX * w
        val py = h * 0.88f
        fillPaint.color = Color.rgb(0, 210, 255)
        canvas.drawRoundRect(px - pw / 2f, py - h * 0.018f, px + pw / 2f, py + h * 0.018f, h * 0.018f, h * 0.018f, fillPaint)

        // Energy Balls
        for ((bx, by) in s.balls) {
            fillPaint.color = Color.argb(90, 0, 235, 255)
            canvas.drawCircle(bx * w, by * h, h * 0.032f, fillPaint)
            fillPaint.color = Color.WHITE
            canvas.drawCircle(bx * w, by * h, h * 0.018f, fillPaint)
        }

        drawGameHud(
            canvas, w, h,
            left = "NOVA BREAKER • STAGE ${s.level}",
            center = "SCORE ${s.score}",
            right = "BALLS ${"●".repeat(s.lives.coerceAtLeast(0))}"
        )

        if (s.isPaused) drawCenterBanner(canvas, w, h, "PAUSED", "Press OPTIONS or ✕ to Resume • ○ Exit")
        if (s.isGameOver) drawCenterBanner(canvas, w, h, "STAGE OVER • SCORE ${s.score}", "Press ✕ to Retry • ○ Return to XMB")
    }

    private fun drawRetroArena(
        canvas: Canvas,
        w: Float,
        h: Float,
        s: ConsoleSceneSnapshot.RetroArenaFrame
    ) {
        bgPaint.shader = LinearGradient(0f, 0f, w, h, Color.rgb(6, 14, 24), Color.rgb(12, 22, 38), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Tactical arena grid
        strokePaint.color = Color.argb(38, 0, 210, 255)
        strokePaint.strokeWidth = 2f
        val cols = 12
        val rows = 7
        for (c in 1 until cols) canvas.drawLine(w * c / cols, 0f, w * c / cols, h, strokePaint)
        for (r in 1 until rows) canvas.drawLine(0f, h * r / rows, w, h * r / rows, strokePaint)

        // Arena bullets
        fillPaint.color = Color.rgb(255, 230, 64)
        for ((bx, by) in s.bullets) {
            canvas.drawCircle(bx * w, by * h, h * 0.011f, fillPaint)
        }

        // Enemies
        for (e in s.enemies) {
            val r = e.radius * min(w, h)
            fillPaint.color = Color.rgb(255, 62, 108)
            canvas.drawCircle(e.x * w, e.y * h, r, fillPaint)
            strokePaint.color = Color.rgb(255, 200, 215)
            strokePaint.strokeWidth = h * 0.004f
            canvas.drawCircle(e.x * w, e.y * h, r * 0.55f, strokePaint)
        }

        // Sparks
        for (sp in s.sparks) {
            val a = (sp.life * 2.3f).coerceIn(0f, 1f)
            fillPaint.color = Color.argb((a * 255).toInt(), Color.red(sp.colorArgb), Color.green(sp.colorArgb), Color.blue(sp.colorArgb))
            canvas.drawCircle(sp.x * w, sp.y * h, h * 0.009f * a, fillPaint)
        }

        // Player mech + aim turret
        val px = s.playerX * w
        val py = s.playerY * h
        val pr = h * 0.034f
        fillPaint.color = Color.rgb(34, 229, 132)
        canvas.drawCircle(px, py, pr, fillPaint)
        strokePaint.color = Color.WHITE
        strokePaint.strokeWidth = h * 0.009f
        canvas.drawLine(px, py, px + cos(s.aimAngle) * pr * 1.45f, py + sin(s.aimAngle) * pr * 1.45f, strokePaint)

        drawGameHud(
            canvas, w, h,
            left = "RETRO ARENA • WAVE ${s.wave}",
            center = "SCORE ${s.score}",
            right = "HP ${"█".repeat(s.health.coerceAtLeast(0))}"
        )

        if (s.isPaused) drawCenterBanner(canvas, w, h, "PAUSED", "Press OPTIONS or ✕ to Resume • ○ Exit")
        if (s.isGameOver) drawCenterBanner(canvas, w, h, "ARENA FALLEN • SCORE ${s.score}", "Press ✕ to Play Again • ○ Return to XMB")
    }

    private fun drawRetroCartridge(
        canvas: Canvas,
        w: Float,
        h: Float,
        f: Chip8VirtualConsole.FrameSnapshot
    ) {
        // Dark console CRT bezel
        canvas.drawColor(Color.rgb(5, 8, 16))

        // Compute centered 2:1 CRT viewport inside 16:9 TV frame
        val marginTop = h * 0.11f
        val marginBottom = h * 0.09f
        val availW = w * 0.92f
        val availH = h - marginTop - marginBottom
        val aspect = f.width.toFloat() / f.height.coerceAtLeast(1).toFloat()
        val vpW: Float
        val vpH: Float
        if (availW / availH > aspect) {
            vpH = availH
            vpW = vpH * aspect
        } else {
            vpW = availW
            vpH = vpW / aspect
        }
        val left = (w - vpW) / 2f
        val top = marginTop + (availH - vpH) / 2f
        val screenRect = RectF(left, top, left + vpW, top + vpH)

        // Phosphor dark green/indigo CRT background
        fillPaint.color = Color.rgb(8, 22, 18)
        canvas.drawRoundRect(screenRect, h * 0.02f, h * 0.02f, fillPaint)

        val cellW = vpW / f.width.coerceAtLeast(1)
        val cellH = vpH / f.height.coerceAtLeast(1)
        fillPaint.color = Color.rgb(90, 255, 190)

        val pixels = f.pixels
        for (py in 0 until f.height) {
            val rowOffset = py * f.width
            for (px in 0 until f.width) {
                val idx = rowOffset + px
                if (idx < pixels.size && pixels[idx]) {
                    val rx = left + px * cellW
                    val ry = top + py * cellH
                    canvas.drawRect(rx + 0.5f, ry + 0.5f, rx + cellW - 0.5f, ry + cellH - 0.5f, fillPaint)
                }
            }
        }

        // Optional CRT scanline overlay
        if (f.crtScanlines) {
            fillPaint.color = Color.argb(46, 0, 0, 0)
            var sy = top
            val step = (h * 0.008f).coerceAtLeast(3f)
            while (sy < top + vpH) {
                canvas.drawRect(left, sy, left + vpW, sy + step * 0.45f, fillPaint)
                sy += step
            }
        }

        // CRT Bezel outline
        strokePaint.color = Color.argb(180, 0, 210, 255)
        strokePaint.strokeWidth = h * 0.005f
        canvas.drawRoundRect(screenRect, h * 0.02f, h * 0.02f, strokePaint)

        drawGameHud(
            canvas, w, h,
            left = "CONSOLES RETRO VM • ${f.title.uppercase()}",
            center = "${f.width}x${f.height} CHIP-8",
            right = if (f.crtScanlines) "CRT ON" else "SHARP"
        )

        subTextPaint.textAlign = Paint.Align.CENTER
        subTextPaint.textSize = h * 0.024f
        subTextPaint.color = Color.argb(200, 175, 220, 240)
        canvas.drawText(f.controlsHint, w * 0.5f, h * 0.965f, subTextPaint)

        if (f.paused) drawCenterBanner(canvas, w, h, "CARTRIDGE PAUSED", "Resume or Load/Save State from Phone Deck")
    }

    private fun drawGameHud(canvas: Canvas, w: Float, h: Float, left: String, center: String, right: String) {
        fillPaint.color = Color.argb(145, 5, 10, 22)
        canvas.drawRect(0f, 0f, w, h * 0.085f, fillPaint)

        val textY = h * 0.056f
        textPaint.textSize = h * 0.032f
        textPaint.color = Color.WHITE
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(left, w * 0.03f, textY, textPaint)

        textPaint.color = Color.rgb(0, 224, 255)
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(center, w * 0.5f, textY, textPaint)

        textPaint.color = Color.rgb(255, 212, 96)
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText(right, w * 0.97f, textY, textPaint)
    }

    private fun drawCenterBanner(canvas: Canvas, w: Float, h: Float, title: String, subtitle: String) {
        val box = RectF(w * 0.22f, h * 0.36f, w * 0.78f, h * 0.64f)
        fillPaint.color = Color.argb(228, 8, 16, 36)
        canvas.drawRoundRect(box, h * 0.03f, h * 0.03f, fillPaint)
        strokePaint.color = Color.rgb(0, 180, 255)
        strokePaint.strokeWidth = h * 0.006f
        canvas.drawRoundRect(box, h * 0.03f, h * 0.03f, strokePaint)

        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.WHITE
        textPaint.textSize = h * 0.052f
        canvas.drawText(title, w * 0.5f, h * 0.485f, textPaint)

        subTextPaint.textAlign = Paint.Align.CENTER
        subTextPaint.color = Color.argb(230, 195, 224, 255)
        subTextPaint.textSize = h * 0.028f
        canvas.drawText(subtitle, w * 0.5f, h * 0.565f, subTextPaint)
    }

    private fun ellipsize(text: String, maxChars: Int): String {
        return if (text.length <= maxChars) text else text.take((maxChars - 1).coerceAtLeast(1)) + "…"
    }
}
