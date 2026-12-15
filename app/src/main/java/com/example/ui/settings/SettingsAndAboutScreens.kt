package com.example.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.input.ConsoleInputAction
import com.example.input.ConsoleSInputService
import com.example.input.ControllerInputBus
import com.example.model.ConsoleSettings
import com.example.model.ConsoleThemeId
import com.example.model.HardwareProfile
import com.example.ui.components.GitHubVectorIcon
import com.example.ui.components.PlayStationSymbolsRow
import com.example.ui.components.YouTubeVectorIcon
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

private enum class SettingsTab(val title: String, val icon: ImageVector) {
    POTATO("Potato Mode", Icons.Default.Bolt),
    HARDWARE("Hardware Tier", Icons.Default.Memory),
    THEMES_AUDIO("Themes & Audio", Icons.Default.Palette),
    SPAD_INPUT("TV & Controller", Icons.Default.Gamepad),
    USB_STORAGE("USB OTG Storage", Icons.Default.Usb),
    ABOUT("About ConsoleS", Icons.Default.Code)
}

@Composable
fun ConsoleSettingsScreen(
    settings: ConsoleSettings,
    hardwareProfile: HardwareProfile,
    availableRamMb: Int,
    installedEmulators: List<Pair<String, Boolean>>,
    detectedSpadPkg: String?,
    externalTvDisplayName: String?,
    usbRomCount: Int,
    onTogglePotatoMode: () -> Unit,
    onToggleAutoStreamPotato: (Boolean) -> Unit,
    onExportPotatoConfigs: () -> Unit,
    onSelectTheme: (ConsoleThemeId) -> Unit,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleSound: (Boolean) -> Unit,
    onChangeSoundVolume: (Float) -> Unit,
    onTestBootChime: () -> Unit,
    onToggleAutoLogin: (Boolean) -> Unit,
    onToggleAutoLaunchLocalSpadOnCast: (Boolean) -> Unit,
    onSaveSpadPackageOverride: (String) -> Unit,
    onRescanSpad: () -> Unit,
    onToggleSwapCrossCircle: (Boolean) -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenVirtualGamepadMode: () -> Unit,
    onMountUsbDrive: () -> Unit,
    onClearUsbCache: () -> Unit,
    onOpenGithub: () -> Unit,
    onOpenYoutube: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val palette = LocalConsolePalette.current
    var activeTab by remember { mutableStateOf(SettingsTab.POTATO) }
    var spadPkgInput by remember(settings.spadPackageOverride) { mutableStateOf(settings.spadPackageOverride) }
    val bridgeConnected by ConsoleSInputService.isConnected.collectAsState()
    val livePad by ControllerInputBus.latestPrimaryState.collectAsState()
    val lastPacket by ControllerInputBus.lastPacketSummary.collectAsState()

    // Allow navigating Settings categories directly with S!pad / Hardware controller
    LaunchedEffect(Unit) {
        ControllerInputBus.actions.collect { action ->
            val tabs = SettingsTab.entries
            val cur = tabs.indexOf(activeTab).coerceAtLeast(0)
            when (action) {
                ConsoleInputAction.NavUp, ConsoleInputAction.TabPrev -> {
                    activeTab = tabs[(cur - 1 + tabs.size) % tabs.size]
                }
                ConsoleInputAction.NavDown, ConsoleInputAction.TabNext -> {
                    activeTab = tabs[(cur + 1) % tabs.size]
                }
                else -> Unit
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 18.dp, vertical = 12.dp)
            .testTag("settings_screen")
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to XMB", tint = palette.textPrimary)
                }
                Text("ConsoleS Settings", style = MaterialTheme.typography.headlineMedium, color = palette.textPrimary)
            }
            Text(
                text = "Made by CodeShubham102",
                style = MaterialTheme.typography.labelMedium,
                color = palette.accent
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Left Category Rail
            Column(
                modifier = Modifier
                    .width(208.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.glassSurface)
                    .border(1.dp, palette.glassBorder, RoundedCornerShape(16.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SettingsTab.entries.forEach { tab ->
                    val selected = activeTab == tab
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) palette.accent else Color.Transparent)
                            .testTag("settings_tab_${tab.name.lowercase()}")
                            .clickable { activeTab = tab }
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title,
                            tint = if (selected) Color(0xFF021022) else palette.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color(0xFF021022) else palette.textPrimary
                        )
                    }
                }
            }

            // Right Detail Pane
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.glassSurfaceElevated)
                    .border(1.dp, palette.glassBorder, RoundedCornerShape(16.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                when (activeTab) {
                    SettingsTab.POTATO -> {
                        Text("Potato Mode — Low-End PS3 & PS2 Booster", style = MaterialTheme.typography.titleLarge, color = palette.potatoLime)
                        Text(
                            "Drops internal resolution to 50% (360p–480p), disables AA/AF/V-Sync, enables async shader compilation & SPU loop detection, freezes ConsoleS wave animations/SFX during play, requests Sustained Performance Mode, and trims RAM.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        SettingsToggleRow(
                            title = "Enable Potato Mode",
                            subtitle = "Free RAM: ${availableRamMb} MB • Est. +${hardwareProfile.estimatedPotatoFpsBoost} FPS boost",
                            checked = settings.potatoModeEnabled,
                            onCheckedChange = { onTogglePotatoMode() }
                        )
                        SettingsToggleRow(
                            title = "Auto-Stream PS3/PS4 in Potato Mode",
                            subtitle = "Routes heavy PS3/PS4 titles to 720p60 Moonlight / Chiaki on Tier B hardware",
                            checked = settings.autoStreamHeavyInPotato,
                            onCheckedChange = onToggleAutoStreamPotato
                        )
                        Button(
                            onClick = onExportPotatoConfigs,
                            colors = ButtonDefaults.buttonColors(containerColor = palette.potatoLime, contentColor = Color(0xFF0A1400))
                        ) {
                            Text("Export Ultra-Low PS3 / PS2 / PSP Config Profiles Now", fontWeight = FontWeight.Bold)
                        }
                    }

                    SettingsTab.HARDWARE -> {
                        Text("Android PS3 & PS4 Hardware Auto-Profiler", style = MaterialTheme.typography.titleLarge, color = palette.accent)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(palette.glassSurface)
                                .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                                .padding(14.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    "${hardwareProfile.tier.code} — ${hardwareProfile.tier.title}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = palette.accent
                                )
                                Text(hardwareProfile.tier.summary, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "SoC: ${hardwareProfile.socModel}  |  Device: ${hardwareProfile.hardwareBoard}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = palette.textSecondary
                                )
                                Text(
                                    "CPU: ${hardwareProfile.cpuCores} Cores  |  RAM: ${availableRamMb} MB free / ${hardwareProfile.totalRamMb} MB total  |  ${hardwareProfile.vulkanVersionLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = palette.textSecondary
                                )
                            }
                        }

                        Text("Detected PlayStation Emulators & Streamers", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                        installedEmulators.chunked(2).forEach { pair ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                pair.forEach { (name, installed) ->
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(palette.glassSurface)
                                            .border(
                                                1.dp,
                                                if (installed) palette.successMint.copy(alpha = 0.65f) else palette.glassBorder,
                                                RoundedCornerShape(10.dp)
                                            )
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(name, style = MaterialTheme.typography.bodyMedium, color = palette.textPrimary)
                                        Text(
                                            if (installed) "READY" else "NOT INSTALLED",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (installed) palette.successMint else palette.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingsTab.THEMES_AUDIO -> {
                        Text("Dynamic Console Themes & Dark Mode", style = MaterialTheme.typography.titleLarge, color = palette.accent)
                        SettingsToggleRow(
                            title = "OLED Dark Mode",
                            subtitle = "Pure #000000 pitch-black backdrop and smoked obsidian glass for dark rooms",
                            checked = settings.darkModeEnabled,
                            onCheckedChange = onToggleDarkMode
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ConsoleThemeId.entries.forEach { theme ->
                                val selected = settings.themeId == theme
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (selected) palette.accent.copy(alpha = 0.24f) else palette.glassSurface)
                                        .border(if (selected) 2.dp else 1.dp, if (selected) palette.accent else palette.glassBorder, RoundedCornerShape(12.dp))
                                        .clickable { onSelectTheme(theme) }
                                        .padding(10.dp)
                                ) {
                                    Text(theme.displayName, style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
                                    Text(theme.subtitle, style = MaterialTheme.typography.labelSmall, color = palette.textSecondary)
                                }
                            }
                        }

                        Text("ConsoleSoundEngine — Procedural PCM Audio", style = MaterialTheme.typography.titleLarge, color = palette.accent)
                        SettingsToggleRow(
                            title = "UI Sound Effects & Boot Chime",
                            subtitle = "Zero-asset 16-bit AudioTrack synthesizer (auto-muted in gameplay during Potato Mode)",
                            checked = settings.soundEnabled,
                            onCheckedChange = onToggleSound
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("Volume ${(settings.soundVolume * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = palette.textPrimary, modifier = Modifier.width(96.dp))
                            Slider(
                                value = settings.soundVolume,
                                onValueChange = onChangeSoundVolume,
                                valueRange = 0f..1f,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            OutlinedButton(onClick = onTestBootChime) {
                                Text("Preview Symphony", color = palette.textPrimary)
                            }
                        }
                        SettingsToggleRow(
                            title = "Auto-Login Profile on Startup",
                            subtitle = "Skips Stage 3 login directly into Console Host XMB",
                            checked = settings.autoLoginProfileId.isNotBlank(),
                            onCheckedChange = onToggleAutoLogin
                        )
                    }

                    SettingsTab.SPAD_INPUT -> {
                        Text("TV & Controller — Dual-Screen & S!pad Hub", style = MaterialTheme.typography.titleLarge, color = palette.accent)

                        // Dual-Screen TV Mode (Auto-Launch S!pad) Toggle
                        SettingsToggleRow(
                            title = "Dual-Screen TV Mode (Auto-Launch S!pad)",
                            subtitle = "Opens the game on your TV display and automatically launches S!pad on this screen as your controller.",
                            checked = settings.autoLaunchLocalSpadOnCast,
                            onCheckedChange = onToggleAutoLaunchLocalSpadOnCast,
                            testTagName = "settings_dual_screen_spad_switch"
                        )

                        // External TV Display & Localhost Loopback Telemetry Pill
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.glassSurface)
                                .border(
                                    1.dp,
                                    if (externalTvDisplayName != null) palette.successMint.copy(alpha = 0.7f) else palette.glassBorder,
                                    RoundedCornerShape(12.dp)
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = if (externalTvDisplayName != null) {
                                    "TV Display Active: $externalTvDisplayName  •  Loopback UDP 127.0.0.1:9090 Ready"
                                } else {
                                    "No external TV / HDMI display detected yet  •  Loopback UDP 0.0.0.0:9090 listening"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily,
                                color = if (externalTvDisplayName != null) palette.successMint else palette.textSecondary
                            )
                        }

                        Text(
                            text = if (detectedSpadPkg != null) {
                                "Detected S!pad package: $detectedSpadPkg"
                            } else {
                                "S!pad not detected yet. Install S!pad or enter its exact package ID below and tap Save ID."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (detectedSpadPkg != null) palette.successMint else palette.textSecondary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = spadPkgInput,
                                onValueChange = { spadPkgInput = it },
                                label = { Text("Custom S!pad Package ID (Optional)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { onSaveSpadPackageOverride(spadPkgInput) }) {
                                Text("Save ID")
                            }
                            OutlinedButton(
                                onClick = onRescanSpad,
                                modifier = Modifier.testTag("settings_rescan_spad_button")
                            ) {
                                Text("Re-Scan", color = palette.textPrimary)
                            }
                        }

                        SettingsToggleRow(
                            title = "Swap Cross (✕) / Circle (○) Confirm Mapping",
                            subtitle = "Asian / Japanese PlayStation confirm layout for S!pad & hardware controllers",
                            checked = settings.swappedCrossCircle,
                            onCheckedChange = onToggleSwapCrossCircle
                        )

                        // Live Button Mapper Telemetry Box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.glassSurface)
                                .border(1.dp, palette.glassBorder, RoundedCornerShape(12.dp))
                                .padding(12.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "Live Input Telemetry • Mask: 0x${livePad.buttonsMask.toString(16).uppercase()} • L(${"%.2f".format(livePad.lx)}, ${"%.2f".format(livePad.ly)}) • R(${"%.2f".format(livePad.rx)}, ${"%.2f".format(livePad.ry)}) • L2:${"%.1f".format(livePad.l2)} R2:${"%.1f".format(livePad.r2)}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = palette.accent
                                )
                                Text(
                                    text = "Last Packet: $lastPacket",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = MonoFontFamily,
                                    color = palette.textSecondary
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onOpenAccessibilitySettings,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (bridgeConnected) palette.successMint else palette.accent,
                                    contentColor = Color(0xFF021022)
                                )
                            ) {
                                Text(
                                    if (bridgeConnected) "S!pad Accessibility Bridge ACTIVE" else "Enable S!pad Emulator Input Bridge",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            OutlinedButton(onClick = onOpenVirtualGamepadMode) {
                                Text("Launch Full-Screen DualShock 4 Mode", color = palette.textPrimary)
                            }
                        }
                    }

                    SettingsTab.USB_STORAGE -> {
                        Text("USB OTG Storage Manager (FAT32 / exFAT / NTFS)", style = MaterialTheme.typography.titleLarge, color = palette.accent)
                        Text(
                            text = "Indexed ROMs cached in Room: $usbRomCount • Last Volume: ${settings.lastUsbVolumeLabel.ifBlank { "None Mounted" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onMountUsbDrive,
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF021022))
                            ) {
                                Text("Mount USB OTG / Add ROM Folder", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(onClick = onClearUsbCache) {
                                Text("Clear ROM Cache", color = palette.dangerCoral)
                            }
                        }
                        if (settings.mountedUsbUris.isNotEmpty()) {
                            Text("Persisted SAF Folders:", style = MaterialTheme.typography.labelLarge, color = palette.textPrimary)
                            settings.mountedUsbUris.forEach { uri ->
                                Text(uri, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily, color = palette.textSecondary)
                            }
                        }
                    }

                    SettingsTab.ABOUT -> {
                        AboutCreatorCardContent(
                            onOpenGithub = onOpenGithub,
                            onOpenYoutube = onOpenYoutube
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AboutCreatorScreen(
    onOpenGithub: () -> Unit,
    onOpenYoutube: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    val palette = LocalConsolePalette.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp)
            .testTag("about_creator_screen")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("creator_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to XMB", tint = palette.textPrimary)
            }
            Text("Creator & Community", style = MaterialTheme.typography.headlineMedium, color = palette.textPrimary)
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(22.dp))
                .background(palette.glassSurfaceElevated)
                .border(1.5.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            AboutCreatorCardContent(
                onOpenGithub = onOpenGithub,
                onOpenYoutube = onOpenYoutube
            )
        }
    }
}

@Composable
private fun AboutCreatorCardContent(
    onOpenGithub: () -> Unit,
    onOpenYoutube: () -> Unit
) {
    val palette = LocalConsolePalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        PlayStationSymbolsRow(symbolSize = 20.dp, spacing = 14.dp)

        // Glowing PlayStation-blue Developer Badge
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF003791), Color(0xFF0070D1))))
                .border(1.5.dp, Color(0xFF66D1FF), RoundedCornerShape(999.dp))
                .padding(horizontal = 22.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Made by CodeShubham102",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
        }

        Text(
            text = "ConsoleS Living-Room Hub • Companion Ecosystem for S!pad Wireless Controller",
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary
        )
        Text(
            text = "Built natively in Kotlin & Jetpack Compose with zero-asset procedural PCM console acoustics, USB OTG multi-generation PlayStation library management, Potato Mode performance tuning, and full-screen Smart TV mirroring.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary
        )

        Spacer(modifier = Modifier.height(6.dp))

        // Interactive Glowing PlayStation-style Social Action Pills
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onOpenGithub,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0B234A),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .border(1.5.dp, Color(0xFF00A8FF), RoundedCornerShape(999.dp))
                    .height(48.dp)
                    .testTag("creator_github_pill")
            ) {
                GitHubVectorIcon(tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Follow on GitHub (@codeShubham102)",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Button(
                onClick = onOpenYoutube,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF3A0C1B),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .border(1.5.dp, Color(0xFFFF3D57), RoundedCornerShape(999.dp))
                    .height(48.dp)
                    .testTag("creator_youtube_pill")
            ) {
                YouTubeVectorIcon(modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Subscribe on YouTube (@legend_hackeryt)",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
fun SpadRequiredModal(
    onOpenGithub: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalConsolePalette.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth(0.66f)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2050812))
                .border(1.5.dp, palette.accent.copy(alpha = 0.85f), RoundedCornerShape(22.dp))
                .padding(24.dp)
                .testTag("spad_required_modal")
        ) {
            PlayStationSymbolsRow(symbolSize = 16.dp, spacing = 12.dp)
            Text(
                text = "S!pad Companion App Required",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Dual-Screen TV Mode automatically opens S!pad (com.shubhamkumar.spad) on this phone as your wireless controller while your game runs full-screen on the TV. Install S!pad on this device first to enable this mode.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        onOpenGithub()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF0B234A),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .border(1.5.dp, Color(0xFF00A8FF), RoundedCornerShape(999.dp))
                        .height(48.dp)
                        .testTag("spad_required_github_button")
                ) {
                    GitHubVectorIcon(tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Get S!pad on GitHub (@codeShubham102)", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("spad_required_dismiss_button")
                ) {
                    Text("Not Now", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTagName: String? = null
) {
    val palette = LocalConsolePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(palette.glassSurface)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = palette.accent),
            modifier = if (testTagName != null) Modifier.testTag(testTagName) else Modifier
        )
    }
}
