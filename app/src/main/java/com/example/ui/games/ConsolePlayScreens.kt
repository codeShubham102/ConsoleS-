package com.example.ui.games

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.ConsoleCanvasRenderer
import com.example.engine.ConsoleSceneSnapshot
import com.example.model.TvMirrorState
import com.example.model.VirtualPadLayout
import com.example.ui.gamepad.VirtualDualShockOverlay
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily

/**
 * Unified 60fps Viewport for all 5 Built-In ConsoleS Original Native Games.
 * Draws the exact same ConsoleSceneSnapshot rendered on HDMI / Wi-Fi TVs.
 */
@Composable
fun NativeGamePlayerScreen(
    snapshot: ConsoleSceneSnapshot,
    tvMirrorState: TvMirrorState,
    onTouchDrag: (Float, Float) -> Unit,
    onTogglePause: () -> Unit,
    onRestart: () -> Unit,
    onOpenControllerDeck: () -> Unit,
    onExit: () -> Unit
) {
    BackHandler { onExit() }
    val palette = LocalConsolePalette.current

    val isPaused = when (snapshot) {
        is ConsoleSceneSnapshot.SpaceShooterFrame -> snapshot.isPaused
        is ConsoleSceneSnapshot.CyberDriftFrame -> snapshot.isPaused
        is ConsoleSceneSnapshot.NovaBreakerFrame -> snapshot.isPaused
        is ConsoleSceneSnapshot.RetroArenaFrame -> snapshot.isPaused
        else -> false
    }
    val isFinished = when (snapshot) {
        is ConsoleSceneSnapshot.SpaceShooterFrame -> snapshot.isGameOver
        is ConsoleSceneSnapshot.NeonPongFrame -> snapshot.winnerText != null
        is ConsoleSceneSnapshot.CyberDriftFrame -> snapshot.isGameOver
        is ConsoleSceneSnapshot.NovaBreakerFrame -> snapshot.isGameOver
        is ConsoleSceneSnapshot.RetroArenaFrame -> snapshot.isGameOver
        else -> false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF02050E))
            .testTag("native_game_player_screen")
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val w = size.width.coerceAtLeast(1).toFloat()
                        val h = size.height.coerceAtLeast(1).toFloat()
                        onTouchDrag(dragAmount.x / w, dragAmount.y / h)
                    }
                }
        ) {
            drawIntoCanvas { canvas ->
                ConsoleCanvasRenderer.drawScene(canvas.nativeCanvas, size.width, size.height, snapshot)
            }
        }

        // Compact floating bottom-right control bar (touch-friendly, minimum 48dp height)
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (tvMirrorState.isAnyTvActive) {
                Button(
                    onClick = onOpenControllerDeck,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color(0xFF031024)
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("game_switch_controller_deck_button")
                ) {
                    Icon(Icons.Default.Gamepad, contentDescription = "Switch to Controller Deck", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Phone Controller Deck", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }

            if (isFinished) {
                Button(
                    onClick = onRestart,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.successMint,
                        contentColor = Color(0xFF03140A)
                    ),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("game_restart_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Play Again", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Play Again", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            } else {
                OutlinedButton(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("game_pause_button")
                ) {
                    Icon(
                        imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                        contentDescription = if (isPaused) "Resume" else "Pause",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (isPaused) "Resume" else "Pause", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }

            OutlinedButton(
                onClick = onExit,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("game_exit_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit to XMB", tint = Color.White, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("XMB", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/**
 * Built-In ConsoleS CHIP-8 / Super-CHIP Retro Cartridge Player Screen.
 * Supports CRT scanlines, Save State, Load State, Reset, Pause, and seamless TV Deck switching.
 */
@Composable
fun RetroCartridgeScreen(
    snapshot: ConsoleSceneSnapshot,
    tvMirrorState: TvMirrorState,
    onToggleCrt: () -> Unit,
    onSaveState: () -> Unit,
    onLoadState: () -> Unit,
    onReset: () -> Unit,
    onTogglePause: () -> Unit,
    onOpenControllerDeck: () -> Unit,
    onExit: () -> Unit
) {
    BackHandler { onExit() }
    val palette = LocalConsolePalette.current
    val cartFrame = (snapshot as? ConsoleSceneSnapshot.RetroCartridgeFrame)?.frame

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040710))
            .testTag("retro_cartridge_screen")
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                ConsoleCanvasRenderer.drawScene(canvas.nativeCanvas, size.width, size.height, snapshot)
            }
        }

        // Bottom control strip for Retro VM tools
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 10.dp, start = 12.dp, end = 12.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xCC061024))
                .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onSaveState,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("cart_save_state_button")
            ) {
                Icon(Icons.Default.Save, contentDescription = "Save State", tint = palette.accent, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Save", color = Color.White, style = MaterialTheme.typography.labelSmall)
            }

            OutlinedButton(
                onClick = onLoadState,
                enabled = cartFrame?.hasSaveState == true,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("cart_load_state_button")
            ) {
                Icon(Icons.Default.Restore, contentDescription = "Load State", tint = palette.successMint, modifier = Modifier.size(15.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Load", color = Color.White, style = MaterialTheme.typography.labelSmall)
            }

            OutlinedButton(
                onClick = onToggleCrt,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("cart_crt_toggle_button")
            ) {
                Text(
                    text = if (cartFrame?.crtScanlines != false) "CRT: ON" else "CRT: OFF",
                    color = palette.potatoLime,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            OutlinedButton(
                onClick = onTogglePause,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("cart_pause_button")
            ) {
                Text(
                    text = if (cartFrame?.paused == true) "Resume" else "Pause",
                    color = Color.White,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            OutlinedButton(
                onClick = onReset,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("cart_reset_button")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Reset Cartridge", tint = Color.White, modifier = Modifier.size(15.dp))
            }

            if (tvMirrorState.isAnyTvActive) {
                Button(
                    onClick = onOpenControllerDeck,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF031024)),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("cart_controller_deck_button")
                ) {
                    Icon(Icons.Default.Gamepad, contentDescription = "Controller Deck", modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Deck", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }

            OutlinedButton(
                onClick = onExit,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.testTag("cart_exit_button")
            ) {
                Text("Exit", color = palette.dangerCoral, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/**
 * Dedicated Full-Screen DualShock 4 Phone Controller Deck while TV Output shows ONLY ConsoleS.
 * Includes a compact live TV status bar + 1-tap Switch to S!pad + 1-tap View Game on Phone.
 */
@Composable
fun TvControllerDeckScreen(
    layout: VirtualPadLayout,
    tvMirrorState: TvMirrorState,
    activeSessionTitle: String,
    detectedSpadPackage: String?,
    onUpdateLayout: (VirtualPadLayout) -> Unit,
    onSwitchToSpad: () -> Unit,
    onReturnToHandheldView: () -> Unit,
    onNavigateHomeXmb: () -> Unit
) {
    BackHandler { onReturnToHandheldView() }
    val palette = LocalConsolePalette.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF030712))
            .testTag("tv_controller_deck_screen")
    ) {
        // Full-Screen Built-In DualShock 4 Controller Deck
        VirtualDualShockOverlay(
            layout = layout.copy(visible = true),
            isFullScreenMode = true,
            onUpdateLayout = onUpdateLayout,
            onClose = onReturnToHandheldView
        )

        // Compact Top Living-Room TV Deck Status Bar (sits cleanly above controls)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xDC08132B))
                .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tv,
                    contentDescription = "TV Output Status",
                    tint = if (tvMirrorState.isAnyTvActive) palette.successMint else palette.accent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = when {
                        tvMirrorState.isHdmiPresentationActive && tvMirrorState.isRunning ->
                            "SMART VIEW + WI-FI TV LIVE • $activeSessionTitle"
                        tvMirrorState.isHdmiPresentationActive ->
                            "WIRELESS TV ONLY • ${tvMirrorState.hdmiDisplayName ?: "Smart View"} • $activeSessionTitle"
                        tvMirrorState.isRunning ->
                            "WI-FI TV ONLY • ${tvMirrorState.streamUrl} • $activeSessionTitle"
                        else ->
                            "DUALSHOCK 4 DECK • $activeSessionTitle"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = if (tvMirrorState.isAnyTvActive) palette.successMint else palette.textPrimary
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSwitchToSpad,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("deck_switch_spad_button")
                ) {
                    Icon(Icons.Default.OpenInNew, contentDescription = "Open S!pad", tint = palette.accent, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (detectedSpadPackage != null) "Use S!pad" else "S!pad Mode",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                OutlinedButton(
                    onClick = onReturnToHandheldView,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("deck_handheld_view_button")
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = "View Screen", tint = Color.White, modifier = Modifier.size(14.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("View Screen", color = Color.White, style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = onNavigateHomeXmb,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("deck_home_xmb_button")
                ) {
                    Icon(Icons.Default.Home, contentDescription = "Home XMB", tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
