package com.example.ui.xmb

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ConsolePlatform
import com.example.model.GameTileItem
import com.example.model.HardwareProfile
import com.example.model.PerformanceAdvice
import com.example.model.SpadControllerState
import com.example.model.SpadPlayerSlot
import com.example.model.TileKind
import com.example.model.TvMirrorState
import com.example.model.UserProfile
import com.example.network.SpadNetworkServer
import com.example.system.HardwareProfiler
import com.example.ui.components.GitHubVectorIcon
import com.example.ui.components.YouTubeVectorIcon
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily

@Composable
fun XmbHomeScreen(
    activeProfile: UserProfile,
    clockText: String,
    batteryPercent: Int,
    hardwareProfile: HardwareProfile,
    availableRamMb: Int,
    potatoModeEnabled: Boolean,
    darkModeEnabled: Boolean,
    soundEnabled: Boolean,
    virtualPadEnabled: Boolean,
    networkStatus: SpadNetworkServer.HostNetworkStatus,
    connectedPlayers: List<SpadControllerState>,
    tvMirrorState: TvMirrorState,
    usbVolumeLabel: String,
    usbRomCount: Int,
    selectedFilter: ConsolePlatform,
    visibleItems: List<GameTileItem>,
    focusedIndex: Int,
    onSelectFilter: (ConsolePlatform) -> Unit,
    onFocusItem: (Int) -> Unit,
    onLaunchItem: (GameTileItem) -> Unit,
    onTogglePotatoMode: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleVirtualPad: () -> Unit,
    onOpenControllerDeck: () -> Unit,
    onOpenSpadSheet: () -> Unit,
    onOpenTvMirrorSheet: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickCartridgeFile: () -> Unit,
    onOpenGithub: () -> Unit,
    onOpenYoutube: () -> Unit
) {
    val palette = LocalConsolePalette.current
    val listState = rememberLazyListState()
    val safeIndex = focusedIndex.coerceIn(0, (visibleItems.size - 1).coerceAtLeast(0))
    val focusedItem = visibleItems.getOrNull(safeIndex)

    LaunchedEffect(safeIndex, visibleItems.size) {
        if (visibleItems.isNotEmpty()) {
            listState.animateScrollToItem((safeIndex - 1).coerceAtLeast(0))
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        val isTabletWide = maxWidth >= 840.dp
        val tileWidth = if (isTabletWide) 174.dp else 148.dp
        val tileHeight = if (isTabletWide) 144.dp else 120.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            XmbTopStatusBar(
                activeProfile = activeProfile,
                clockText = clockText,
                batteryPercent = batteryPercent,
                availableRamMb = availableRamMb,
                estimatedFpsBoost = hardwareProfile.estimatedPotatoFpsBoost,
                potatoModeEnabled = potatoModeEnabled,
                darkModeEnabled = darkModeEnabled,
                soundEnabled = soundEnabled,
                virtualPadEnabled = virtualPadEnabled,
                localIp = networkStatus.localIp,
                connectedPlayers = connectedPlayers,
                tvMirrorState = tvMirrorState,
                usbRomCount = usbRomCount,
                onTogglePotatoMode = onTogglePotatoMode,
                onToggleDarkMode = onToggleDarkMode,
                onToggleSound = onToggleSound,
                onToggleVirtualPad = onToggleVirtualPad,
                onOpenControllerDeck = onOpenControllerDeck,
                onOpenSpadSheet = onOpenSpadSheet,
                onOpenTvMirrorSheet = onOpenTvMirrorSheet,
                onPickCartridgeFile = onPickCartridgeFile,
                onOpenSettings = onOpenSettings
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val filterTabs = listOf(
                    ConsolePlatform.ALL,
                    ConsolePlatform.PSP,
                    ConsolePlatform.PS1,
                    ConsolePlatform.PS2,
                    ConsolePlatform.ARCADE,
                    ConsolePlatform.CARTRIDGE,
                    ConsolePlatform.SYSTEM
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    itemsIndexed(filterTabs) { _, tab ->
                        val active = selectedFilter == tab
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (active) palette.accent else palette.glassSurface)
                                .border(
                                    width = 1.dp,
                                    color = if (active) Color.White.copy(alpha = 0.7f) else palette.glassBorder,
                                    shape = RoundedCornerShape(999.dp)
                                )
                                .testTag("filter_tab_${tab.shortCode.lowercase()}")
                                .clickable { onSelectFilter(tab) }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (active) Color(0xFF031024) else palette.textPrimary
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.glassSurface)
                        .border(1.dp, palette.glassBorder, RoundedCornerShape(999.dp))
                        .clickable { onOpenSettings() }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = "Hardware Tier",
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "${hardwareProfile.tier.code} • 100% Wireless",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                }
            }

            LazyRow(
                state = listState,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("xmb_tile_ribbon")
            ) {
                itemsIndexed(visibleItems, key = { _, item -> item.id }) { idx, item ->
                    val isFocused = idx == safeIndex
                    XmbConsoleTile(
                        item = item,
                        isFocused = isFocused,
                        width = tileWidth,
                        height = tileHeight,
                        onClick = {
                            if (isFocused) onLaunchItem(item) else onFocusItem(idx)
                        }
                    )
                }
            }

            AnimatedContent(
                targetState = focusedItem,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "livearea_drawer",
                modifier = Modifier.fillMaxWidth()
            ) { item ->
                if (item != null) {
                    val advice = HardwareProfiler.adviceFor(item, hardwareProfile, potatoModeEnabled)
                    LiveAreaDrawer(
                        item = item,
                        advice = advice,
                        potatoModeEnabled = potatoModeEnabled,
                        tvMirrorState = tvMirrorState,
                        usbRomCount = usbRomCount,
                        usbVolumeLabel = usbVolumeLabel,
                        onLaunch = { onLaunchItem(item) },
                        onTogglePotatoMode = onTogglePotatoMode,
                        onOpenGithub = onOpenGithub,
                        onOpenYoutube = onOpenYoutube
                    )
                }
            }
        }
    }
}

@Composable
private fun XmbTopStatusBar(
    activeProfile: UserProfile,
    clockText: String,
    batteryPercent: Int,
    availableRamMb: Int,
    estimatedFpsBoost: Int,
    potatoModeEnabled: Boolean,
    darkModeEnabled: Boolean,
    soundEnabled: Boolean,
    virtualPadEnabled: Boolean,
    localIp: String,
    connectedPlayers: List<SpadControllerState>,
    tvMirrorState: TvMirrorState,
    usbRomCount: Int,
    onTogglePotatoMode: () -> Unit,
    onToggleDarkMode: () -> Unit,
    onToggleSound: () -> Unit,
    onToggleVirtualPad: () -> Unit,
    onOpenControllerDeck: () -> Unit,
    onOpenSpadSheet: () -> Unit,
    onOpenTvMirrorSheet: () -> Unit,
    onPickCartridgeFile: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalConsolePalette.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.glassSurface)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(activeProfile.accentHex).copy(alpha = 0.35f))
                        .border(1.5.dp, Color(activeProfile.accentHex), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SportsEsports,
                        contentDescription = activeProfile.name,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = activeProfile.name,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.glassSurfaceElevated)
                    .border(1.dp, palette.accent.copy(alpha = 0.55f), RoundedCornerShape(999.dp))
                    .testTag("top_spad_pair_pill")
                    .clickable { onOpenSpadSheet() }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(Icons.Default.Wifi, contentDescription = "S!pad Wi-Fi", tint = palette.accent, modifier = Modifier.size(13.dp))
                Text(
                    text = localIp,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = palette.textPrimary
                )
                SpadPlayerSlot.entries.forEach { slot ->
                    val online = connectedPlayers.any { it.slot == slot }
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (online) slot.lightBarColor else Color.White.copy(alpha = 0.16f))
                    )
                }
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.glassSurfaceElevated)
                    .border(
                        1.dp,
                        if (usbRomCount > 0) palette.successMint.copy(alpha = 0.7f) else palette.glassBorder,
                        RoundedCornerShape(999.dp)
                    )
                    .testTag("top_usb_badge")
                    .clickable { onPickCartridgeFile() }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Default.FolderOpen,
                    contentDescription = "Load Retro Cartridge",
                    tint = if (usbRomCount > 0) palette.successMint else palette.textSecondary,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = if (usbRomCount > 0) "+$usbRomCount ROMs" else "Load ROM",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textPrimary,
                    maxLines = 1
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (potatoModeEnabled) {
                            Brush.horizontalGradient(listOf(Color(0xFF423600), Color(0xFF224200)))
                        } else {
                            Brush.horizontalGradient(listOf(palette.glassSurfaceElevated, palette.glassSurfaceElevated))
                        }
                    )
                    .border(
                        width = if (potatoModeEnabled) 1.5.dp else 1.dp,
                        color = if (potatoModeEnabled) palette.potatoLime else palette.glassBorder,
                        shape = RoundedCornerShape(999.dp)
                    )
                    .testTag("top_potato_mode_pill")
                    .clickable { onTogglePotatoMode() }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Bolt,
                    contentDescription = "Toggle Potato Mode",
                    tint = if (potatoModeEnabled) palette.potatoLime else palette.potatoAmber,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = if (potatoModeEnabled) "POTATO ON • +${estimatedFpsBoost}FPS" else "POTATO • ${availableRamMb}MB",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = if (potatoModeEnabled) palette.potatoLime else palette.textPrimary
                )
            }

            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (tvMirrorState.isAnyTvActive) palette.successMint.copy(alpha = 0.22f) else palette.glassSurfaceElevated)
                    .border(
                        1.dp,
                        if (tvMirrorState.isAnyTvActive) palette.successMint else palette.glassBorder,
                        RoundedCornerShape(999.dp)
                    )
                    .testTag("top_tv_mirror_pill")
                    .clickable { onOpenTvMirrorSheet() }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    Icons.Default.Tv,
                    contentDescription = "Wireless ConsoleS TV Output",
                    tint = if (tvMirrorState.isAnyTvActive) palette.successMint else palette.textPrimary,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when {
                        tvMirrorState.isHdmiPresentationActive && tvMirrorState.isRunning -> "SMART+WIFI"
                        tvMirrorState.isHdmiPresentationActive -> "SMART VIEW"
                        tvMirrorState.isRunning -> "TV LIVE"
                        else -> "WI-FI TV"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (tvMirrorState.isAnyTvActive) palette.successMint else palette.textPrimary
                )
            }

            if (tvMirrorState.isAnyTvActive) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.accent.copy(alpha = 0.26f))
                        .border(1.dp, palette.accent, RoundedCornerShape(999.dp))
                        .testTag("top_controller_deck_pill")
                        .clickable { onOpenControllerDeck() }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        Icons.Default.Gamepad,
                        contentDescription = "Open Phone Controller Deck",
                        tint = palette.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "DECK",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.textPrimary
                    )
                }
            } else {
                IconButton(
                    onClick = onToggleVirtualPad,
                    modifier = Modifier
                        .size(34.dp)
                        .testTag("top_virtual_pad_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Gamepad,
                        contentDescription = "Toggle Virtual DualShock 4",
                        tint = if (virtualPadEnabled) palette.accent else palette.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = onToggleDarkMode,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("top_dark_mode_button")
            ) {
                Icon(
                    imageVector = if (darkModeEnabled) Icons.Default.DarkMode else Icons.Default.LightMode,
                    contentDescription = if (darkModeEnabled) "Disable OLED Dark Mode" else "Enable OLED Dark Mode",
                    tint = if (darkModeEnabled) palette.accent else palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onToggleSound,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("top_audio_mute_button")
            ) {
                Icon(
                    imageVector = if (soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = "Toggle Console Sound",
                    tint = if (soundEnabled) palette.textPrimary else palette.dangerCoral,
                    modifier = Modifier.size(18.dp)
                )
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("top_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Console Settings",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    Icons.Default.BatteryChargingFull,
                    contentDescription = "Battery Level",
                    tint = palette.successMint,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "$batteryPercent%",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = MonoFontFamily,
                    color = palette.textSecondary
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = clockText,
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = MonoFontFamily,
                    color = palette.textPrimary
                )
            }
        }
    }
}

@Composable
private fun XmbConsoleTile(
    item: GameTileItem,
    isFocused: Boolean,
    width: Dp,
    height: Dp,
    onClick: () -> Unit
) {
    val palette = LocalConsolePalette.current
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.14f else 1.0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "xmb_tile_scale_${item.id}"
    )

    val drawableRes = when (item.kind) {
        TileKind.GAME_SPACE_SHOOTER -> R.drawable.img_space_shooter_1796823642343
        TileKind.GAME_NEON_PONG -> R.drawable.img_neon_pong_1796823642827
        TileKind.GAME_CYBER_DRIFT -> R.drawable.img_cyber_drift_gt_1797331863472
        TileKind.BUNDLED_CARTRIDGE,
        TileKind.LOCAL_CARTRIDGE,
        TileKind.LOAD_CARTRIDGE_ACTION -> R.drawable.img_retro_cartridge_vault_1797331863549
        TileKind.TV_OUTPUT_ACTION -> R.drawable.img_wifi_stream_1796823643469
        else -> null
    }

    val platformColor = when (item.kind) {
        TileKind.LOCAL_PLAYSTATION_ROM -> when (item.platform) {
            ConsolePlatform.PSP -> Color(0xFF0070D1)
            ConsolePlatform.PS1 -> Color(0xFF64748B)
            ConsolePlatform.PS2 -> Color(0xFF4F46E5)
            else -> Color(0xFF0070D1)
        }
        TileKind.LOAD_PLAYSTATION_ROM_ACTION -> Color(0xFF0070D1)
        TileKind.GAME_NOVA_BREAKER -> Color(0xFF8B5CF6)
        TileKind.GAME_RETRO_ARENA -> Color(0xFF10B981)
        TileKind.TV_OUTPUT_ACTION -> Color(0xFF06B6D4)
        TileKind.BUNDLED_CARTRIDGE, TileKind.LOCAL_CARTRIDGE -> Color(0xFFF59E0B)
        TileKind.LOAD_CARTRIDGE_ACTION -> Color(0xFF22C55E)
        TileKind.ABOUT_CREATOR -> Color(0xFF3B82F6)
        else -> Color(0xFF00B8FF)
    }

    Box(
        modifier = Modifier
            .scale(scale)
            .width(width)
            .height(height)
            .clip(RoundedCornerShape(16.dp))
            .background(palette.glassSurfaceElevated)
            .border(
                width = if (isFocused) 2.5.dp else 1.dp,
                color = if (isFocused) palette.focusBorder else palette.glassBorder,
                shape = RoundedCornerShape(16.dp)
            )
            .testTag("xmb_tile_${item.id}")
            .clickable { onClick() }
    ) {
        if (drawableRes != null) {
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Black.copy(alpha = 0.14f), Color.Black.copy(alpha = 0.84f))
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                platformColor.copy(alpha = 0.55f),
                                palette.glassSurfaceElevated,
                                Color(0xFF050B18)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when (item.kind) {
                        TileKind.GAME_NOVA_BREAKER -> Icons.Default.GridView
                        TileKind.GAME_RETRO_ARENA -> Icons.Default.MyLocation
                        TileKind.ABOUT_CREATOR -> Icons.Default.Code
                        else -> Icons.Default.SportsEsports
                    },
                    contentDescription = item.title,
                    tint = Color.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(46.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(platformColor.copy(alpha = 0.90f))
                .padding(horizontal = 7.dp, vertical = 2.dp)
        ) {
            Text(
                text = when (item.kind) {
                    TileKind.LOCAL_PLAYSTATION_ROM -> item.platform.shortCode
                    TileKind.LOAD_PLAYSTATION_ROM_ACTION -> "PSP•PS1•PS2"
                    TileKind.BUNDLED_CARTRIDGE -> "8-BIT"
                    TileKind.LOCAL_CARTRIDGE -> "ROM"
                    TileKind.TV_OUTPUT_ACTION -> "WI-FI TV"
                    else -> item.platform.shortCode
                },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(10.dp)
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 13.sp),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = item.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.80f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LiveAreaDrawer(
    item: GameTileItem,
    advice: PerformanceAdvice,
    potatoModeEnabled: Boolean,
    tvMirrorState: TvMirrorState,
    usbRomCount: Int,
    usbVolumeLabel: String,
    onLaunch: () -> Unit,
    onTogglePotatoMode: () -> Unit,
    onOpenGithub: () -> Unit,
    onOpenYoutube: () -> Unit
) {
    val palette = LocalConsolePalette.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.glassSurfaceElevated)
            .border(1.dp, palette.glassBorder, RoundedCornerShape(18.dp))
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1.35f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.accent.copy(alpha = 0.22f))
                        .border(1.dp, palette.accent, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = item.platform.label.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accent
                    )
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (advice.isWarning) palette.potatoAmber.copy(alpha = 0.20f)
                            else palette.successMint.copy(alpha = 0.18f)
                        )
                        .border(
                            1.dp,
                            if (advice.isWarning) palette.potatoAmber else palette.successMint,
                            RoundedCornerShape(6.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = advice.badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (advice.isWarning) palette.potatoAmber else palette.successMint
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = item.title,
                style = MaterialTheme.typography.headlineMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = when (item.kind) {
                    TileKind.ABOUT_CREATOR -> "Made by CodeShubham102 • Open-Source Living-Room Console (PPSSPP + PS1 + PS2)"
                    TileKind.LOAD_PLAYSTATION_ROM_ACTION -> "Pick any PSP (.iso/.cso/.pbp), PS1 (.bin/.cue/.chd), or PS2 (.iso/.chd) game — runs natively inside ConsoleS via PPSSPP, PCSX-ReARMed & Play!"
                    TileKind.LOCAL_PLAYSTATION_ROM -> "${item.subtitle} • Built-in Open-Source Core • Wireless TV Ready"
                    TileKind.LOAD_CARTRIDGE_ACTION -> if (usbRomCount > 0) {
                        "$usbRomCount local games indexed ($usbVolumeLabel) • Pick any PSP, PS1, PS2, or .ch8 file"
                    } else {
                        "Load any CHIP-8 / Super-CHIP (.ch8, .c8, .sc8, .rom) file from phone storage into the built-in Retro VM"
                    }
                    TileKind.TV_OUTPUT_ACTION -> if (tvMirrorState.isAnyTvActive) {
                        "Wireless TV Active (${tvMirrorState.mode.label}) • TV shows ONLY ConsoleS, never your phone screen"
                    } else {
                        "Wirelessly stream ONLY ConsoleS to any Smart TV browser (:8080) or Wireless Smart View while phone becomes DualShock 4"
                    }
                    else -> "${item.subtitle} • 100% Wireless & Built-In"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        if (item.kind == TileKind.ABOUT_CREATOR) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onOpenGithub,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("livearea_github_button")
                ) {
                    GitHubVectorIcon(tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("GitHub @codeShubham102", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onOpenYoutube,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("livearea_youtube_button")
                ) {
                    YouTubeVectorIcon(modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("YouTube @legend_hackeryt", color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.glassSurface)
                        .border(
                            1.dp,
                            if (potatoModeEnabled) palette.potatoLime.copy(alpha = 0.7f) else palette.glassBorder,
                            RoundedCornerShape(12.dp)
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column {
                        Text(
                            text = "Potato Mode",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (potatoModeEnabled) palette.potatoLime else palette.textPrimary
                        )
                        Text(
                            text = if (potatoModeEnabled) "480p Fast Wi-Fi TV" else "720p60 Full Quality",
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textSecondary
                        )
                    }
                    Switch(
                        checked = potatoModeEnabled,
                        onCheckedChange = { onTogglePotatoMode() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color(0xFF0A1400),
                            checkedTrackColor = palette.potatoLime
                        ),
                        modifier = Modifier.testTag("livearea_potato_switch")
                    )
                }

                Button(
                    onClick = onLaunch,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = Color(0xFF021022)
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("livearea_launch_button")
                ) {
                    Icon(
                        imageVector = when (item.kind) {
                            TileKind.LOAD_PLAYSTATION_ROM_ACTION,
                            TileKind.LOAD_CARTRIDGE_ACTION -> Icons.Default.FolderOpen
                            TileKind.TV_OUTPUT_ACTION -> Icons.Default.Cast
                            else -> Icons.Default.PlayArrow
                        },
                        contentDescription = "Launch",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (item.kind) {
                            TileKind.LOAD_PLAYSTATION_ROM_ACTION -> "Load Game"
                            TileKind.LOAD_CARTRIDGE_ACTION -> "Load Cartridge"
                            TileKind.TV_OUTPUT_ACTION -> "Wireless TV"
                            else -> "Play Now"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                    )
                }
            }
        }
    }
}
