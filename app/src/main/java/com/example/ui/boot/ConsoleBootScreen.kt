package com.example.ui.boot

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BootStage
import com.example.model.UserProfile
import com.example.network.SpadNetworkServer
import com.example.ui.components.FlowWaveBackground
import com.example.ui.components.PlayStationSymbolsRow
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ConsoleBootFlow(
    stage: BootStage,
    profiles: List<UserProfile>,
    focusedProfileIndex: Int,
    networkStatus: SpadNetworkServer.HostNetworkStatus,
    connectedSpadCount: Int,
    autoLoginEnabled: Boolean,
    potatoModeEnabled: Boolean,
    onSkipToLogin: () -> Unit,
    onFocusProfile: (Int) -> Unit,
    onSelectProfile: (UserProfile) -> Unit,
    onOpenSpadPair: () -> Unit,
    onToggleAutoLogin: (Boolean) -> Unit
) {
    AnimatedContent(
        targetState = stage,
        transitionSpec = { fadeIn(tween(420)) togetherWith fadeOut(tween(320)) },
        label = "boot_stage_transition"
    ) { currentStage ->
        when (currentStage) {
            BootStage.STAGE_1_COLD_BOOT -> Stage1ColdBootView(onSkip = onSkipToLogin)
            BootStage.STAGE_2_SYSTEM_NOTICE -> Stage2SystemNoticeView(onSkip = onSkipToLogin)
            BootStage.STAGE_3_PROFILE_LOGIN -> Stage3ProfileLoginView(
                profiles = profiles,
                focusedIndex = focusedProfileIndex,
                networkStatus = networkStatus,
                connectedSpadCount = connectedSpadCount,
                autoLoginEnabled = autoLoginEnabled,
                potatoModeEnabled = potatoModeEnabled,
                onFocusProfile = onFocusProfile,
                onSelectProfile = onSelectProfile,
                onOpenSpadPair = onOpenSpadPair,
                onToggleAutoLogin = onToggleAutoLogin
            )
            BootStage.HOME_READY -> Box(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun Stage1ColdBootView(onSkip: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 2150, easing = FastOutSlowInEasing)
        )
    }

    val p = progress.value
    val emblemAlpha = ((p - 0.34f) / 0.42f).coerceIn(0f, 1f)
    val emblemScale = 0.84f + 0.16f * emblemAlpha

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("boot_stage_1")
            .clickable { onSkip() },
        contentAlignment = Alignment.Center
    ) {
        // Rising PlayStation blue horizon glow + orbiting △ ○ ✕ □ morphing toward center
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f
            val cy = h * 0.48f

            // Rising sapphire horizon bloom
            val horizonY = h * (1.05f - 0.52f * p)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0070D1).copy(alpha = 0.55f * p),
                        Color(0xFF003791).copy(alpha = 0.32f * p),
                        Color.Transparent
                    ),
                    center = Offset(cx, horizonY),
                    radius = w * (0.35f + 0.35f * p)
                )
            )

            // Orbiting △ ○ ✕ □ converging into emblem lock
            val orbitRadius = (minOf(w, h) * 0.34f) * (1f - p * 0.88f).coerceAtLeast(0f)
            val baseAngle = p * 2.4f * PI.toFloat()
            val symbolAlpha = (1f - ((p - 0.65f) / 0.35f).coerceIn(0f, 1f)) * 0.95f
            val sSize = 18.dp.toPx()

            if (symbolAlpha > 0.02f) {
                for (i in 0..3) {
                    val ang = baseAngle + i * (PI.toFloat() / 2f)
                    val sx = cx + cos(ang) * orbitRadius
                    val sy = cy + sin(ang) * orbitRadius
                    when (i) {
                        0 -> {
                            val tri = Path().apply {
                                moveTo(sx, sy - sSize)
                                lineTo(sx + sSize, sy + sSize * 0.85f)
                                lineTo(sx - sSize, sy + sSize * 0.85f)
                                close()
                            }
                            drawPath(tri, Color(0xFF34E8B6).copy(alpha = symbolAlpha), style = Stroke(3.dp.toPx()))
                        }
                        1 -> drawCircle(
                            Color(0xFFFF5A79).copy(alpha = symbolAlpha),
                            radius = sSize * 0.88f,
                            center = Offset(sx, sy),
                            style = Stroke(3.dp.toPx())
                        )
                        2 -> {
                            val d = sSize * 0.78f
                            drawLine(Color(0xFF4CC3FF).copy(alpha = symbolAlpha), Offset(sx - d, sy - d), Offset(sx + d, sy + d), 3.dp.toPx(), StrokeCap.Round)
                            drawLine(Color(0xFF4CC3FF).copy(alpha = symbolAlpha), Offset(sx + d, sy - d), Offset(sx - d, sy + d), 3.dp.toPx(), StrokeCap.Round)
                        }
                        3 -> drawRect(
                            Color(0xFFE07BFF).copy(alpha = symbolAlpha),
                            topLeft = Offset(sx - sSize * 0.78f, sy - sSize * 0.78f),
                            size = Size(sSize * 1.56f, sSize * 1.56f),
                            style = Stroke(3.dp.toPx())
                        )
                    }
                }
            }

            // Radiant ring pulse on lock-in
            if (p > 0.55f) {
                val ringP = ((p - 0.55f) / 0.45f).coerceIn(0f, 1f)
                drawCircle(
                    color = Color(0xFF00A8FF).copy(alpha = (1f - ringP) * 0.5f),
                    radius = minOf(w, h) * (0.10f + 0.36f * ringP),
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.5.dp.toPx())
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .alpha(emblemAlpha)
                .scale(emblemScale)
        ) {
            PlayStationSymbolsRow(symbolSize = 18.dp, spacing = 14.dp)
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "ConsoleS",
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = 52.sp,
                    letterSpacing = 4.sp
                ),
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Made by CodeShubham102",
                style = MaterialTheme.typography.titleMedium.copy(
                    letterSpacing = 1.6.sp
                ),
                color = Color(0xFF66D1FF)
            )
        }

        Text(
            text = "Tap or press ✕ to skip",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.42f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(20.dp)
        )
    }
}

@Composable
private fun Stage2SystemNoticeView(onSkip: () -> Unit) {
    val pulse = rememberInfiniteTransition(label = "notice_ring")
    val ringAlpha by pulse.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "ring_alpha"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(listOf(Color(0xFF020612), Color(0xFF05132B), Color(0xFF020612)))
            )
            .testTag("boot_stage_2")
            .clickable { onSkip() }
            .safeDrawingPadding()
            .padding(horizontal = 48.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "IMPORTANT HEALTH & SYSTEM NOTICE",
                style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp),
                color = Color(0xFF7CC8FF)
            )
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "ConsoleS transforms your Android device into a living-room PlayStation-style hub. Take a 15-minute break every hour of play. Keep your device ventilated during high-performance PS2/PS3 emulation or enable Potato Mode for cooler, smoother sessions.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFD6E6FF),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(0.78f)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "USB OTG storage (FAT32 / exFAT / NTFS) & S!pad Wi-Fi auto-discovery active.",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF8FB4E0)
            )
        }

        Row(
            modifier = Modifier.align(Alignment.BottomEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "INITIALIZING CONSOLES OS",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.65f)
            )
            CircularProgressIndicator(
                modifier = Modifier
                    .size(22.dp)
                    .alpha(ringAlpha),
                color = Color(0xFF00A8FF),
                strokeWidth = 2.5.dp
            )
        }
    }
}

@Composable
private fun Stage3ProfileLoginView(
    profiles: List<UserProfile>,
    focusedIndex: Int,
    networkStatus: SpadNetworkServer.HostNetworkStatus,
    connectedSpadCount: Int,
    autoLoginEnabled: Boolean,
    potatoModeEnabled: Boolean,
    onFocusProfile: (Int) -> Unit,
    onSelectProfile: (UserProfile) -> Unit,
    onOpenSpadPair: () -> Unit,
    onToggleAutoLogin: (Boolean) -> Unit
) {
    val palette = LocalConsolePalette.current
    var selectedLocalIndex by remember(focusedIndex) { mutableIntStateOf(focusedIndex) }

    Box(modifier = Modifier.fillMaxSize().testTag("boot_stage_3")) {
        FlowWaveBackground(potatoModeEnabled = potatoModeEnabled)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 28.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: brand & S!pad Pair Quick Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PlayStationSymbolsRow(symbolSize = 14.dp, spacing = 6.dp)
                    Text(
                        text = "ConsoleS",
                        style = MaterialTheme.typography.titleLarge,
                        color = palette.textPrimary
                    )
                    Text(
                        text = "• Made by CodeShubham102",
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.accent
                    )
                }

                // Prominent "Pair S!pad Controller" badge with Host IP
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.glassSurfaceElevated)
                        .border(1.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(999.dp))
                        .testTag("boot_pair_spad_badge")
                        .clickable { onOpenSpadPair() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.QrCode2,
                        contentDescription = "Pair S!pad Controller",
                        tint = palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (connectedSpadCount > 0) {
                            "S!pad Connected ($connectedSpadCount) • ${networkStatus.localIp}"
                        } else {
                            "Pair S!pad Controller • ${networkStatus.localIp}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = palette.textPrimary
                    )
                }
            }

            // Center title + glowing circular profile cards
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Welcome Back to ConsoleS",
                    style = MaterialTheme.typography.displayMedium,
                    color = palette.textPrimary
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Who is using this console?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = palette.textSecondary
                )
                Spacer(modifier = Modifier.height(22.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    profiles.forEachIndexed { idx, profile ->
                        val isFocused = selectedLocalIndex == idx
                        val scale by animateFloatAsState(
                            targetValue = if (isFocused) 1.15f else 1.0f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                            label = "profile_zoom_$idx"
                        )
                        val ringColor = if (isFocused) palette.focusBorder else Color(profile.accentHex).copy(alpha = 0.55f)

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .scale(scale)
                                .clip(RoundedCornerShape(18.dp))
                                .testTag("profile_card_${profile.id}")
                                .clickable {
                                    selectedLocalIndex = idx
                                    onFocusProfile(idx)
                                    onSelectProfile(profile)
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(78.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            colors = listOf(
                                                Color(profile.accentHex).copy(alpha = 0.45f),
                                                palette.glassSurfaceElevated
                                            )
                                        )
                                    )
                                    .border(if (isFocused) 2.5.dp else 1.5.dp, ringColor, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (profile.isGuest) Icons.Default.Person else Icons.Default.SportsEsports,
                                    contentDescription = profile.name,
                                    tint = Color.White,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                            Text(
                                text = profile.roleLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                    }

                    // 3rd quick-start card: Connect S!pad / Wireless Controller
                    val isSpadCardFocused = selectedLocalIndex == profiles.size
                    val spadScale by animateFloatAsState(
                        targetValue = if (isSpadCardFocused) 1.15f else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "spad_card_scale"
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .scale(spadScale)
                            .clip(RoundedCornerShape(18.dp))
                            .testTag("profile_card_spad")
                            .clickable {
                                selectedLocalIndex = profiles.size
                                onFocusProfile(profiles.size)
                                onOpenSpadPair()
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(78.dp)
                                .clip(CircleShape)
                                .background(palette.glassSurfaceElevated)
                                .border(
                                    width = if (isSpadCardFocused) 2.5.dp else 1.5.dp,
                                    color = if (connectedSpadCount > 0) palette.successMint else palette.accent,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Gamepad,
                                contentDescription = "Connect S!pad Wireless Controller",
                                tint = if (connectedSpadCount > 0) palette.successMint else palette.accent,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Connect S!pad",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.textPrimary
                        )
                        Text(
                            text = "Wireless Controller",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.accent
                        )
                    }
                }
            }

            // Bottom bar: Auto-login toggle + Controller Legend
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Switch(
                        checked = autoLoginEnabled,
                        onCheckedChange = onToggleAutoLogin,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = palette.accent
                        ),
                        modifier = Modifier.testTag("auto_login_switch")
                    )
                    Text(
                        text = "Auto-Login to Console Host next boot",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }

                Text(
                    text = "✕ Select Profile  •  ◀▶ Switch  •  NSD _consoles._tcp. Active",
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary
                )
            }
        }
    }
}
