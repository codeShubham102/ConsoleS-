package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.SystemNotification
import com.example.ui.theme.LocalConsolePalette
import com.example.util.QrCodeGenerator

@Composable
fun QrCodeCanvas(
    payload: String,
    modifier: Modifier = Modifier,
    size: Dp = 148.dp
) {
    val matrix = remember(payload) { QrCodeGenerator.encode(payload) }
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(8.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val count = matrix.size
            if (count == 0) return@Canvas
            val cellW = this.size.width / count
            val cellH = this.size.height / count
            for (y in 0 until count) {
                for (x in 0 until count) {
                    if (matrix[y][x]) {
                        drawRect(
                            color = Color(0xFF040914),
                            topLeft = Offset(x * cellW, y * cellH),
                            size = Size(cellW + 0.5f, cellH + 0.5f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlayStationSymbolsRow(
    modifier: Modifier = Modifier,
    symbolSize: Dp = 18.dp,
    spacing: Dp = 10.dp
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Triangle (Mint)
        Canvas(modifier = Modifier.size(symbolSize)) {
            val p = Path().apply {
                moveTo(size.width * 0.5f, size.height * 0.14f)
                lineTo(size.width * 0.88f, size.height * 0.84f)
                lineTo(size.width * 0.12f, size.height * 0.84f)
                close()
            }
            drawPath(p, Color(0xFF34E8B6), style = Stroke(width = 2.4f.dp.toPx(), join = StrokeJoin.Round))
        }
        // Circle (Coral)
        Canvas(modifier = Modifier.size(symbolSize)) {
            drawCircle(
                color = Color(0xFFFF5A79),
                radius = size.minDimension * 0.36f,
                style = Stroke(width = 2.4f.dp.toPx())
            )
        }
        // Cross (Sky Blue)
        Canvas(modifier = Modifier.size(symbolSize)) {
            val inset = size.minDimension * 0.18f
            val stroke = 2.4f.dp.toPx()
            drawLine(Color(0xFF4CC3FF), Offset(inset, inset), Offset(size.width - inset, size.height - inset), stroke, StrokeCap.Round)
            drawLine(Color(0xFF4CC3FF), Offset(size.width - inset, inset), Offset(inset, size.height - inset), stroke, StrokeCap.Round)
        }
        // Square (Orchid)
        Canvas(modifier = Modifier.size(symbolSize)) {
            val inset = size.minDimension * 0.16f
            drawRect(
                color = Color(0xFFE07BFF),
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = Stroke(width = 2.4f.dp.toPx(), join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
fun GitHubVectorIcon(
    tint: Color = Color.White,
    modifier: Modifier = Modifier.size(20.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        // Stylized Octocat/GitHub mark silhouette + terminal node
        drawCircle(
            color = tint,
            radius = w * 0.44f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = w * 0.10f)
        )
        // Left & right ears
        val ears = Path().apply {
            moveTo(w * 0.32f, h * 0.37f)
            lineTo(w * 0.36f, h * 0.22f)
            lineTo(w * 0.46f, h * 0.31f)
            moveTo(w * 0.68f, h * 0.37f)
            lineTo(w * 0.64f, h * 0.22f)
            lineTo(w * 0.54f, h * 0.31f)
        }
        drawPath(ears, tint, style = Stroke(width = w * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        // Head & shoulders arc
        drawCircle(color = tint, radius = w * 0.18f, center = Offset(w * 0.5f, h * 0.48f))
        drawLine(
            color = tint,
            start = Offset(w * 0.36f, h * 0.78f),
            end = Offset(w * 0.64f, h * 0.78f),
            strokeWidth = w * 0.12f,
            cap = StrokeCap.Round
        )
    }
}

@Composable
fun YouTubeVectorIcon(
    tint: Color = Color(0xFFFF3D57),
    playColor: Color = Color.White,
    modifier: Modifier = Modifier.size(22.dp)
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.05f, h * 0.17f),
            size = Size(w * 0.90f, h * 0.66f),
            cornerRadius = CornerRadius(w * 0.20f, w * 0.20f)
        )
        val tri = Path().apply {
            moveTo(w * 0.42f, h * 0.35f)
            lineTo(w * 0.67f, h * 0.50f)
            lineTo(w * 0.42f, h * 0.65f)
            close()
        }
        drawPath(tri, playColor)
    }
}

@Composable
fun Ps4NotificationToast(
    notification: SystemNotification?,
    modifier: Modifier = Modifier
) {
    val palette = LocalConsolePalette.current
    AnimatedVisibility(
        visible = notification != null,
        enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
        exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        notification?.let { note ->
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.glassSurfaceElevated)
                    .border(1.dp, Color(note.accentHex).copy(alpha = 0.75f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(30.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(note.accentHex))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = note.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.textPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = note.subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}
