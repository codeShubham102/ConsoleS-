package com.example.ui.overlays

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.SpadControllerState
import com.example.model.SpadPlayerSlot
import com.example.model.TvMirrorState
import com.example.network.SpadNetworkServer
import com.example.tv.ConsoleTvBroadcastServer
import com.example.ui.components.QrCodeCanvas
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily

@Composable
fun SpadPairingDialog(
    networkStatus: SpadNetworkServer.HostNetworkStatus,
    connectedPlayers: List<SpadControllerState>,
    detectedSpadPackage: String?,
    onLaunchSpadApp: () -> Unit,
    onOpenVirtualGamepad: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalConsolePalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.glassSurfaceElevated)
                .border(1.5.dp, palette.accent.copy(alpha = 0.75f), RoundedCornerShape(22.dp))
                .padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                QrCodeCanvas(payload = networkStatus.qrPairingPayload, size = 152.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Scan in S!pad App",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.accent
                )
                Text(
                    text = "${networkStatus.localIp} • UDP 9090 / WS 8765",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = palette.textSecondary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Pair S!pad Wireless Controller",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.textPrimary
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_spad_dialog")) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textPrimary)
                    }
                }

                Text(
                    text = "100% Wireless & Zero IP Typing: ConsoleS broadcasts via NSD (_consoles._tcp.), SSDP (1900), UDP (9090), and WebSocket (8765).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProtocolBadge("NSD", networkStatus.nsdRegistered)
                    ProtocolBadge("UDP :9090", networkStatus.udpListening)
                    ProtocolBadge("WS :8765", networkStatus.wsListening)
                    ProtocolBadge("SSDP :1900", networkStatus.ssdpListening)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SpadPlayerSlot.entries.forEach { slot ->
                        val player = connectedPlayers.firstOrNull { it.slot == slot }
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.glassSurface)
                                .border(
                                    1.dp,
                                    if (player != null) slot.lightBarColor else palette.glassBorder,
                                    RoundedCornerShape(10.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (player != null) slot.lightBarColor else Color.White.copy(alpha = 0.2f))
                            )
                            Text(
                                text = if (player != null) "${slot.label}: ${player.transport}" else "${slot.label} Open",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (player != null) palette.textPrimary else palette.textSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onLaunchSpadApp,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.accent,
                            contentColor = Color(0xFF031024)
                        ),
                        modifier = Modifier.testTag("launch_spad_app_button")
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (detectedSpadPackage != null) "Open S!pad Controller" else "Check S!pad App",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onOpenVirtualGamepad,
                        modifier = Modifier.testTag("open_fallback_ds4_button")
                    ) {
                        Icon(Icons.Default.Gamepad, contentDescription = null, modifier = Modifier.size(17.dp), tint = palette.textPrimary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Built-In DualShock 4", color = palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
fun TvMirrorDialog(
    tvMirrorState: TvMirrorState,
    localIp: String,
    potatoModeEnabled: Boolean,
    onStartWifiTvBroadcast: () -> Unit,
    onStopWifiTvBroadcast: () -> Unit,
    onOpenControllerDeck: () -> Unit,
    onOpenCastSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalConsolePalette.current
    val tvUrl = tvMirrorState.streamUrl.ifBlank { "http://$localIp:${ConsoleTvBroadcastServer.DEFAULT_PORT}" }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .clip(RoundedCornerShape(22.dp))
                .background(palette.glassSurfaceElevated)
                .border(1.5.dp, palette.accent.copy(alpha = 0.75f), RoundedCornerShape(22.dp))
                .padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                QrCodeCanvas(payload = tvUrl, size = 152.dp)
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = tvUrl,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = MonoFontFamily,
                    color = palette.accent
                )
                Text(
                    text = "Open in Smart TV Browser",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Wireless ConsoleS-Only TV Output",
                        style = MaterialTheme.typography.headlineMedium,
                        color = palette.textPrimary
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_tv_dialog")) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = palette.textPrimary)
                    }
                }

                Text(
                    text = "100% Wireless — No cables needed! Your TV shows ONLY ConsoleS (XMB & active game), never Android notifications, home screen, or controller buttons. Works over Wi-Fi Smart TV Browser (:8080) or Wireless Smart View.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProtocolBadge(
                        label = if (tvMirrorState.isHdmiPresentationActive) {
                            "SMART VIEW TV ACTIVE"
                        } else {
                            "SMART VIEW READY"
                        },
                        active = tvMirrorState.isHdmiPresentationActive
                    )
                    ProtocolBadge(
                        label = if (tvMirrorState.isRunning) "WI-FI TV LIVE :8080" else "WI-FI TV OFF",
                        active = tvMirrorState.isRunning
                    )
                    ProtocolBadge(
                        label = if (potatoModeEnabled) "480p Fast (Potato)" else "720p Wireless",
                        active = true
                    )
                    if (tvMirrorState.isRunning) {
                        ProtocolBadge(
                            label = "${tvMirrorState.activeClients} TV • ${tvMirrorState.currentFps} FPS",
                            active = tvMirrorState.activeClients > 0
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (tvMirrorState.isRunning) {
                        Button(
                            onClick = onStopWifiTvBroadcast,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.dangerCoral),
                            modifier = Modifier.testTag("stop_tv_mirror_button")
                        ) {
                            Icon(Icons.Default.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Stop Wi-Fi TV", style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        Button(
                            onClick = onStartWifiTvBroadcast,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = palette.accent,
                                contentColor = Color(0xFF031024)
                            ),
                            modifier = Modifier.testTag("start_tv_mirror_button")
                        ) {
                            Icon(Icons.Default.Tv, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Start Wi-Fi TV Broadcast", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }

                    Button(
                        onClick = onOpenControllerDeck,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = palette.successMint,
                            contentColor = Color(0xFF02140B)
                        ),
                        modifier = Modifier.testTag("tv_open_controller_deck_button")
                    ) {
                        Icon(Icons.Default.Gamepad, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Phone Controller Deck", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onOpenCastSettings,
                        modifier = Modifier.testTag("native_cast_settings_button")
                    ) {
                        Icon(Icons.Default.Cast, contentDescription = null, modifier = Modifier.size(18.dp), tint = palette.textPrimary)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Wireless Smart View", color = palette.textPrimary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtocolBadge(label: String, active: Boolean) {
    val palette = LocalConsolePalette.current
    val badgeColor = if (active) palette.successMint else palette.textSecondary
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(badgeColor.copy(alpha = 0.16f))
            .border(1.dp, badgeColor.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = MonoFontFamily,
            color = badgeColor
        )
    }
}
