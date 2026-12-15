package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ConsoleSoundEngine
import com.example.data.ConsoleDatabase
import com.example.data.ConsolePreferencesRepository
import com.example.data.RomRepository
import com.example.input.ConsoleInputAction
import com.example.input.ControllerInputBus
import com.example.model.BootStage
import com.example.model.ConsolePlatform
import com.example.model.ConsoleScreen
import com.example.model.ConsoleSettings
import com.example.model.ConsoleThemeId
import com.example.model.EmulatorLaunchFeedback
import com.example.model.GameTileItem
import com.example.model.HardwareProfile
import com.example.model.SpadControllerState
import com.example.model.SystemNotification
import com.example.model.TileKind
import com.example.model.TvMirrorState
import com.example.model.UserProfile
import com.example.model.VirtualPadLayout
import com.example.network.SpadNetworkServer
import com.example.network.TvMirrorForegroundService
import com.example.system.DualScreenLauncher
import com.example.system.EmulatorLauncher
import com.example.system.HardwareProfiler
import com.example.system.PotatoModeOptimizer
import com.example.system.UsbOtgRomScanner
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ConsoleSViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefsRepo = ConsolePreferencesRepository(appContext)
    private val romRepo = RomRepository(ConsoleDatabase.getInstance(appContext).romDao())
    val soundEngine = ConsoleSoundEngine()
    val spadServer = SpadNetworkServer(appContext)

    val profiles: List<UserProfile> = listOf(
        UserProfile(id = "host", name = "Console Host", roleLabel = "Primary Living-Room User", accentHex = 0xFF00A8FF),
        UserProfile(id = "guest", name = "Guest", roleLabel = "Quick Living-Room Session", accentHex = 0xFF7C3AED, isGuest = true)
    )

    val settings: StateFlow<ConsoleSettings> = prefsRepo.settingsFlow.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        ConsoleSettings()
    )

    val cachedRoms: StateFlow<List<GameTileItem>> = romRepo.cachedRoms.stateIn(
        viewModelScope,
        SharingStarted.Eagerly,
        emptyList()
    )

    val networkStatus: StateFlow<SpadNetworkServer.HostNetworkStatus> = spadServer.status
    val connectedPlayers: StateFlow<List<SpadControllerState>> = ControllerInputBus.players
    val tvMirrorState: StateFlow<TvMirrorState> = TvMirrorForegroundService.mirrorState

    private val _bootStage = MutableStateFlow(BootStage.STAGE_1_COLD_BOOT)
    val bootStage: StateFlow<BootStage> = _bootStage.asStateFlow()

    private val _activeScreen = MutableStateFlow(ConsoleScreen.HOME_XMB)
    val activeScreen: StateFlow<ConsoleScreen> = _activeScreen.asStateFlow()

    private val _activeProfile = MutableStateFlow(profiles.first())
    val activeProfile: StateFlow<UserProfile> = _activeProfile.asStateFlow()

    private val _bootFocusedProfileIdx = MutableStateFlow(0)
    val bootFocusedProfileIdx: StateFlow<Int> = _bootFocusedProfileIdx.asStateFlow()

    private val _selectedFilter = MutableStateFlow(ConsolePlatform.ALL)
    val selectedFilter: StateFlow<ConsolePlatform> = _selectedFilter.asStateFlow()

    private val _focusedTileIndex = MutableStateFlow(0)
    val focusedTileIndex: StateFlow<Int> = _focusedTileIndex.asStateFlow()

    private val _hardwareProfile = MutableStateFlow(HardwareProfiler.inspect(appContext))
    val hardwareProfile: StateFlow<HardwareProfile> = _hardwareProfile.asStateFlow()

    private val _availableRamMb = MutableStateFlow(_hardwareProfile.value.availableRamMb)
    val availableRamMb: StateFlow<Int> = _availableRamMb.asStateFlow()

    private val _batteryPercent = MutableStateFlow(HardwareProfiler.readBatteryPercent(appContext))
    val batteryPercent: StateFlow<Int> = _batteryPercent.asStateFlow()

    private val _clockText = MutableStateFlow(formatCurrentTime())
    val clockText: StateFlow<String> = _clockText.asStateFlow()

    private val _activeNotification = MutableStateFlow<SystemNotification?>(null)
    val activeNotification: StateFlow<SystemNotification?> = _activeNotification.asStateFlow()

    private val _launchFeedback = MutableStateFlow<EmulatorLaunchFeedback?>(null)
    val launchFeedback: StateFlow<EmulatorLaunchFeedback?> = _launchFeedback.asStateFlow()

    private val _showSpadDialog = MutableStateFlow(false)
    val showSpadDialog: StateFlow<Boolean> = _showSpadDialog.asStateFlow()

    private val _showTvMirrorDialog = MutableStateFlow(false)
    val showTvMirrorDialog: StateFlow<Boolean> = _showTvMirrorDialog.asStateFlow()

    private val _showSpadRequiredModal = MutableStateFlow(false)
    val showSpadRequiredModal: StateFlow<Boolean> = _showSpadRequiredModal.asStateFlow()

    private val _externalTvDisplayName = MutableStateFlow<String?>(null)
    val externalTvDisplayName: StateFlow<String?> = _externalTvDisplayName.asStateFlow()

    private val _detectedSpadPackage = MutableStateFlow<String?>(null)
    val detectedSpadPackage: StateFlow<String?> = _detectedSpadPackage.asStateFlow()

    private val _installedEmulators = MutableStateFlow(EmulatorLauncher.getInstalledEmulatorSummary(appContext))
    val installedEmulators: StateFlow<List<Pair<String, Boolean>>> = _installedEmulators.asStateFlow()

    private val baseTiles: List<GameTileItem> = listOf(
        GameTileItem(
            id = "arcade_space_shooter",
            title = "Space Retro Shooter",
            subtitle = "Built-in 60fps Canvas Arcade",
            platform = ConsolePlatform.ARCADE,
            kind = TileKind.MINI_GAME_SPACE_SHOOTER
        ),
        GameTileItem(
            id = "arcade_neon_pong",
            title = "Neon Pong",
            subtitle = "Built-in 60fps P1 vs CPU / P2 S!pad",
            platform = ConsolePlatform.ARCADE,
            kind = TileKind.MINI_GAME_NEON_PONG
        ),
        GameTileItem(
            id = "stream_chiaki",
            title = "Chiaki Remote Play",
            subtitle = "720p60 PS4 / PS5 Local Wi-Fi Stream",
            platform = ConsolePlatform.PS4,
            kind = TileKind.WIFI_STREAM_CHIAKI,
            targetPackage = "re.chiaki.android"
        ),
        GameTileItem(
            id = "stream_ps_remote",
            title = "PS Remote Play",
            subtitle = "Official PlayStation Wi-Fi Stream",
            platform = ConsolePlatform.PS4,
            kind = TileKind.WIFI_STREAM_REMOTE_PLAY,
            targetPackage = "com.playstation.remoteplay"
        ),
        GameTileItem(
            id = "stream_moonlight",
            title = "Moonlight 60fps",
            subtitle = "Low-Latency PC / RPCS3 / PS4 Stream",
            platform = ConsolePlatform.PS3,
            kind = TileKind.WIFI_STREAM_MOONLIGHT,
            targetPackage = "com.limelight"
        ),
        GameTileItem(
            id = "system_usb_mount",
            title = "Mount USB OTG Drive",
            subtitle = "Scan FAT32 / exFAT / NTFS ROMs",
            platform = ConsolePlatform.SYSTEM,
            kind = TileKind.USB_MOUNT_ACTION
        ),
        GameTileItem(
            id = "system_about_creator",
            title = "About / Creator",
            subtitle = "Made by CodeShubham102",
            platform = ConsolePlatform.SYSTEM,
            kind = TileKind.ABOUT_CREATOR
        )
    )

    val visibleTiles: StateFlow<List<GameTileItem>> = combine(cachedRoms, _selectedFilter) { roms, filter ->
        val merged = buildList {
            // Built-in mini-games always lead "All Games"
            if (filter == ConsolePlatform.ALL) {
                add(baseTiles[0])
                add(baseTiles[1])
            }
            // Scanned USB OTG ROMs filtered by generation
            val matchingRoms = if (filter == ConsolePlatform.ALL) roms else roms.filter { it.platform == filter }
            addAll(matchingRoms)

            // Wi-Fi Streamers for PS4/PS3 or All
            if (filter == ConsolePlatform.ALL || filter == ConsolePlatform.PS4) {
                add(baseTiles[2])
                add(baseTiles[3])
            }
            if (filter == ConsolePlatform.ALL || filter == ConsolePlatform.PS3) {
                add(baseTiles[4])
            }

            // USB Mount & Creator Hub tiles always reachable
            add(baseTiles[5])
            if (filter == ConsolePlatform.ALL) {
                add(baseTiles[6])
            }
        }
        merged
    }.stateIn(viewModelScope, SharingStarted.Eagerly, baseTiles)

    private var bootSkipped = false

    init {
        soundEngine.warmUpAsync {
            if (_bootStage.value == BootStage.STAGE_1_COLD_BOOT) {
                soundEngine.play(ConsoleSoundEngine.SoundCue.COLD_BOOT_SYMPHONY)
            }
        }
        spadServer.start()
        observeSettingsSync()
        observeControllerEvents()
        startTelemetryClockLoop()
        startCinematicBootSequence()
    }

    private fun observeSettingsSync() {
        viewModelScope.launch {
            settings.collect { s ->
                soundEngine.soundEnabled = s.soundEnabled
                soundEngine.masterVolume = s.soundVolume
                ControllerInputBus.swapCrossCircle = s.swappedCrossCircle
                _detectedSpadPackage.value = EmulatorLauncher.detectInstalledSpadPackage(appContext, s.spadPackageOverride)
            }
        }
    }

    private fun startCinematicBootSequence() {
        viewModelScope.launch {
            val initialSettings = prefsRepo.settingsFlow.first()
            soundEngine.soundEnabled = initialSettings.soundEnabled
            soundEngine.masterVolume = initialSettings.soundVolume

            delay(2200L)
            if (!bootSkipped && _bootStage.value == BootStage.STAGE_1_COLD_BOOT) {
                _bootStage.value = BootStage.STAGE_2_SYSTEM_NOTICE
            }
            delay(1200L)
            if (!bootSkipped && _bootStage.value == BootStage.STAGE_2_SYSTEM_NOTICE) {
                advanceFromBootNotice()
            }
        }
    }

    private fun advanceFromBootNotice() {
        val autoId = settings.value.autoLoginProfileId
        val matchedProfile = profiles.firstOrNull { it.id == autoId }
        if (matchedProfile != null) {
            selectProfile(matchedProfile)
        } else {
            _bootStage.value = BootStage.STAGE_3_PROFILE_LOGIN
        }
    }

    fun skipBoot() {
        bootSkipped = true
        if (_bootStage.value == BootStage.STAGE_1_COLD_BOOT || _bootStage.value == BootStage.STAGE_2_SYSTEM_NOTICE) {
            soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
            advanceFromBootNotice()
        }
    }

    fun focusBootProfile(index: Int) {
        val clamped = index.coerceIn(0, profiles.size)
        if (_bootFocusedProfileIdx.value != clamped) {
            _bootFocusedProfileIdx.value = clamped
            soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        }
    }

    fun selectProfile(profile: UserProfile) {
        _activeProfile.value = profile
        _bootStage.value = BootStage.HOME_READY
        soundEngine.play(ConsoleSoundEngine.SoundCue.PROFILE_LOGIN_CHIME)
        triggerHaptic()
    }

    private fun startTelemetryClockLoop() {
        viewModelScope.launch {
            while (true) {
                _clockText.value = formatCurrentTime()
                _availableRamMb.value = HardwareProfiler.readAvailableRamMb(appContext)
                _batteryPercent.value = HardwareProfiler.readBatteryPercent(appContext)
                val extDisplay = DualScreenLauncher.findExternalTvDisplay(appContext)
                _externalTvDisplayName.value = extDisplay?.name?.takeIf { it.isNotBlank() }
                    ?: if (extDisplay != null) "External Display #${extDisplay.displayId}" else null
                delay(5000L)
            }
        }
    }

    private fun observeControllerEvents() {
        viewModelScope.launch {
            ControllerInputBus.connectionEvents.collect { evt ->
                if (evt.connected) {
                    soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
                    postNotification(
                        title = "${evt.slot.label} S!pad Connected (${evt.transport})",
                        subtitle = "${evt.deviceName} paired automatically",
                        accentHex = 0xFF00A8FF
                    )
                    if (_bootStage.value == BootStage.STAGE_3_PROFILE_LOGIN) {
                        soundEngine.play(ConsoleSoundEngine.SoundCue.PROFILE_LOGIN_CHIME)
                    }
                } else {
                    postNotification(
                        title = "${evt.slot.label} Controller Disconnected",
                        subtitle = evt.deviceName,
                        accentHex = 0xFFFFB830
                    )
                }
            }
        }

        viewModelScope.launch {
            ControllerInputBus.actions.collect { action ->
                handleControllerAction(action)
            }
        }
    }

    private fun handleControllerAction(action: ConsoleInputAction) {
        if (action is ConsoleInputAction.LiveAxis) return

        // Boot screens controller navigation
        when (_bootStage.value) {
            BootStage.STAGE_1_COLD_BOOT, BootStage.STAGE_2_SYSTEM_NOTICE -> {
                if (action == ConsoleInputAction.Confirm || action == ConsoleInputAction.Home) skipBoot()
                return
            }
            BootStage.STAGE_3_PROFILE_LOGIN -> {
                when (action) {
                    ConsoleInputAction.NavLeft, ConsoleInputAction.NavUp -> focusBootProfile(_bootFocusedProfileIdx.value - 1)
                    ConsoleInputAction.NavRight, ConsoleInputAction.NavDown -> focusBootProfile(_bootFocusedProfileIdx.value + 1)
                    ConsoleInputAction.Confirm -> {
                        val idx = _bootFocusedProfileIdx.value
                        if (idx < profiles.size) {
                            selectProfile(profiles[idx])
                        } else {
                            openSpadDialog()
                        }
                    }
                    ConsoleInputAction.Back -> if (_showSpadDialog.value) closeSpadDialog()
                    else -> Unit
                }
                return
            }
            BootStage.HOME_READY -> Unit
        }

        // PS Home button returns cleanly to XMB from any screen, mini-game, or dialog
        if (action == ConsoleInputAction.Home) {
            _showSpadDialog.value = false
            _showTvMirrorDialog.value = false
            _showSpadRequiredModal.value = false
            _launchFeedback.value = null
            if (_activeScreen.value != ConsoleScreen.HOME_XMB) {
                navigateHome()
            }
            return
        }

        // Inside built-in mini-games, let the game screen handle Pause/Confirm/Back itself
        if (_activeScreen.value == ConsoleScreen.SPACE_SHOOTER || _activeScreen.value == ConsoleScreen.NEON_PONG) {
            return
        }

        // Close open dialogs or return home on Back
        if (action == ConsoleInputAction.Back) {
            when {
                _showSpadRequiredModal.value -> dismissSpadRequiredModal()
                _showSpadDialog.value -> closeSpadDialog()
                _showTvMirrorDialog.value -> closeTvMirrorDialog()
                _launchFeedback.value != null -> dismissLaunchFeedback()
                _activeScreen.value != ConsoleScreen.HOME_XMB -> navigateHome()
            }
            return
        }

        // Dismiss feedback modal on Confirm as well
        if (_launchFeedback.value != null && action == ConsoleInputAction.Confirm) {
            dismissLaunchFeedback()
            return
        }

        if (_activeScreen.value != ConsoleScreen.HOME_XMB) return

        when (action) {
            ConsoleInputAction.NavLeft -> focusXmbTile(_focusedTileIndex.value - 1)
            ConsoleInputAction.NavRight -> focusXmbTile(_focusedTileIndex.value + 1)
            ConsoleInputAction.NavUp, ConsoleInputAction.TabPrev -> cycleFilterTab(-1)
            ConsoleInputAction.NavDown, ConsoleInputAction.TabNext -> cycleFilterTab(+1)
            ConsoleInputAction.TogglePotato -> togglePotatoMode()
            ConsoleInputAction.OpenQuickMenu -> openSettings()
            ConsoleInputAction.Confirm -> {
                val list = visibleTiles.value
                val item = list.getOrNull(_focusedTileIndex.value.coerceIn(0, (list.size - 1).coerceAtLeast(0)))
                if (item != null) launchTile(item)
            }
            else -> Unit
        }
    }

    fun selectFilterTab(platform: ConsolePlatform) {
        if (_selectedFilter.value != platform) {
            _selectedFilter.value = platform
            _focusedTileIndex.value = 0
            soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        }
    }

    private fun cycleFilterTab(delta: Int) {
        val tabs = listOf(
            ConsolePlatform.ALL, ConsolePlatform.PS4, ConsolePlatform.PS3,
            ConsolePlatform.PS2, ConsolePlatform.PSP, ConsolePlatform.PS1
        )
        val cur = tabs.indexOf(_selectedFilter.value).coerceAtLeast(0)
        val next = (cur + delta + tabs.size) % tabs.size
        selectFilterTab(tabs[next])
    }

    fun focusXmbTile(index: Int) {
        val max = (visibleTiles.value.size - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, max)
        if (clamped != _focusedTileIndex.value) {
            _focusedTileIndex.value = clamped
            soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        }
    }

    fun launchTile(item: GameTileItem, onRequestMountUsb: (() -> Unit)? = null) {
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        triggerHaptic()

        when (item.kind) {
            TileKind.MINI_GAME_SPACE_SHOOTER -> {
                soundEngine.suspendedForPotatoGameplay = settings.value.potatoModeEnabled
                _activeScreen.value = ConsoleScreen.SPACE_SHOOTER
            }
            TileKind.MINI_GAME_NEON_PONG -> {
                soundEngine.suspendedForPotatoGameplay = settings.value.potatoModeEnabled
                _activeScreen.value = ConsoleScreen.NEON_PONG
            }
            TileKind.ABOUT_CREATOR -> {
                _activeScreen.value = ConsoleScreen.ABOUT_CREATOR
            }
            TileKind.USB_MOUNT_ACTION -> {
                onRequestMountUsb?.invoke()
            }
            TileKind.WIFI_STREAM_CHIAKI -> {
                val fb = EmulatorLauncher.launchStreamApp(
                    context = appContext,
                    packageName = "re.chiaki.android",
                    displayName = "Chiaki",
                    autoLaunchLocalSpadOnCast = settings.value.autoLaunchLocalSpadOnCast,
                    spadPackageOverride = settings.value.spadPackageOverride,
                    scope = viewModelScope
                )
                if (fb.isError) _launchFeedback.value = fb else postNotification(fb.title, fb.message)
            }
            TileKind.WIFI_STREAM_REMOTE_PLAY -> {
                val fb = EmulatorLauncher.launchStreamApp(
                    context = appContext,
                    packageName = "com.playstation.remoteplay",
                    displayName = "PS Remote Play",
                    autoLaunchLocalSpadOnCast = settings.value.autoLaunchLocalSpadOnCast,
                    spadPackageOverride = settings.value.spadPackageOverride,
                    scope = viewModelScope
                )
                if (fb.isError) _launchFeedback.value = fb else postNotification(fb.title, fb.message)
            }
            TileKind.WIFI_STREAM_MOONLIGHT -> {
                val fb = EmulatorLauncher.launchStreamApp(
                    context = appContext,
                    packageName = "com.limelight",
                    displayName = "Moonlight",
                    autoLaunchLocalSpadOnCast = settings.value.autoLaunchLocalSpadOnCast,
                    spadPackageOverride = settings.value.spadPackageOverride,
                    scope = viewModelScope
                )
                if (fb.isError) _launchFeedback.value = fb else postNotification(fb.title, fb.message)
            }
            TileKind.LOCAL_ROM -> {
                val s = settings.value
                soundEngine.suspendedForPotatoGameplay = s.potatoModeEnabled
                val fb = EmulatorLauncher.launchRom(
                    context = appContext,
                    item = item,
                    potatoModeEnabled = s.potatoModeEnabled,
                    autoStreamHeavyInPotato = s.autoStreamHeavyInPotato,
                    hardwareProfile = _hardwareProfile.value,
                    autoLaunchLocalSpadOnCast = s.autoLaunchLocalSpadOnCast,
                    spadPackageOverride = s.spadPackageOverride,
                    scope = viewModelScope
                )
                item.uriString?.let { uri ->
                    viewModelScope.launch { romRepo.markPlayed(uri) }
                }
                if (fb.isError) {
                    soundEngine.suspendedForPotatoGameplay = false
                    _launchFeedback.value = fb
                } else {
                    postNotification(fb.title, fb.message, if (s.potatoModeEnabled) 0xFFB8FF3B else 0xFF00A8FF)
                }
            }
        }
    }

    fun togglePotatoMode() {
        val next = !settings.value.potatoModeEnabled
        viewModelScope.launch {
            prefsRepo.setPotatoMode(next)
            if (next) {
                soundEngine.play(ConsoleSoundEngine.SoundCue.POTATO_ENGAGE)
                val freed = PotatoModeOptimizer.purgeUiMemoryForGameplay(appContext)
                PotatoModeOptimizer.exportUltraLowConfig(appContext, ConsolePlatform.PS3)
                PotatoModeOptimizer.exportUltraLowConfig(appContext, ConsolePlatform.PS2)
                _availableRamMb.value = HardwareProfiler.readAvailableRamMb(appContext)
                postNotification(
                    title = "POTATO MODE ENGAGED",
                    subtitle = "Waves paused • 50% res profiles exported • +${freed}MB trimmed",
                    accentHex = 0xFFB8FF3B
                )
            } else {
                soundEngine.play(ConsoleSoundEngine.SoundCue.POTATO_DISENGAGE)
                soundEngine.suspendedForPotatoGameplay = false
                postNotification(
                    title = "Potato Mode Disabled",
                    subtitle = "60fps PS4 Flow waves & full visual quality restored",
                    accentHex = 0xFF00A8FF
                )
            }
            // Notify TV mirror service if running so stream swaps 480p/720p live
            if (tvMirrorState.value.isRunning) {
                val updateIntent = Intent(appContext, TvMirrorForegroundService::class.java).apply {
                    action = TvMirrorForegroundService.ACTION_UPDATE_POTATO
                    putExtra(TvMirrorForegroundService.EXTRA_POTATO_MODE, next)
                }
                runCatching { appContext.startService(updateIntent) }
            }
        }
        triggerHaptic()
    }

    fun setAutoStreamHeavyInPotato(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoStreamHeavyInPotato(enabled) }
    }

    fun exportAllPotatoConfigs() {
        val ps3 = PotatoModeOptimizer.exportUltraLowConfig(appContext, ConsolePlatform.PS3)
        PotatoModeOptimizer.exportUltraLowConfig(appContext, ConsolePlatform.PS2)
        PotatoModeOptimizer.exportUltraLowConfig(appContext, ConsolePlatform.PSP)
        soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
        postNotification(
            title = "Potato Mode Profiles Exported",
            subtitle = ps3?.parent ?: "Saved ultra-low configs for PS3/PS2/PSP",
            accentHex = 0xFFB8FF3B
        )
    }

    fun selectTheme(themeId: ConsoleThemeId) {
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        viewModelScope.launch { prefsRepo.setTheme(themeId) }
    }

    fun toggleDarkMode() {
        setDarkMode(!settings.value.darkModeEnabled)
    }

    fun setDarkMode(enabled: Boolean) {
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        viewModelScope.launch { prefsRepo.setDarkMode(enabled) }
        postNotification(
            title = if (enabled) "OLED Dark Mode ON" else "Standard Console Lighting",
            subtitle = if (enabled) "Pure #000000 backdrop & obsidian glass active" else "Full luminous Flow theme restored"
        )
    }

    fun toggleSound() {
        val next = !settings.value.soundEnabled
        viewModelScope.launch {
            prefsRepo.setSoundEnabled(next)
            soundEngine.soundEnabled = next
            if (next) soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setSoundEnabled(enabled)
            soundEngine.soundEnabled = enabled
        }
    }

    fun setSoundVolume(vol: Float) {
        soundEngine.masterVolume = vol
        viewModelScope.launch { prefsRepo.setSoundVolume(vol) }
    }

    fun setAutoLoginEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setAutoLoginProfile(if (enabled) profiles.first().id else "")
        }
    }

    fun refreshSpadDetection(showFeedback: Boolean = false) {
        val detected = EmulatorLauncher.detectInstalledSpadPackage(appContext, settings.value.spadPackageOverride)
        _detectedSpadPackage.value = detected
        if (showFeedback) {
            if (detected != null) {
                soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
                postNotification("S!pad Detected", "Found package: $detected", 0xFF2EE59D)
            } else {
                soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
                postNotification("S!pad Not Found", "Install S!pad or enter its exact package ID", 0xFFFFB830)
            }
        }
    }

    fun saveSpadPackageOverride(pkg: String) {
        val trimmed = pkg.trim()
        viewModelScope.launch {
            prefsRepo.setSpadPackageOverride(trimmed)
            val detected = EmulatorLauncher.detectInstalledSpadPackage(appContext, trimmed)
            _detectedSpadPackage.value = detected
            postNotification(
                title = if (detected != null) "S!pad Detected" else "S!pad Package Saved",
                subtitle = detected ?: trimmed.ifBlank { "Auto-detection enabled" },
                accentHex = if (detected != null) 0xFF2EE59D else 0xFF00A8FF
            )
        }
    }

    fun setAutoLaunchLocalSpadOnCast(enabled: Boolean) {
        if (enabled) {
            val detected = DualScreenLauncher.resolveInstalledSpadPackage(appContext, settings.value.spadPackageOverride)
            _detectedSpadPackage.value = detected
            if (detected == null) {
                soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
                viewModelScope.launch { prefsRepo.setAutoLaunchLocalSpadOnCast(false) }
                _showSpadRequiredModal.value = true
                return
            }
            soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
            viewModelScope.launch { prefsRepo.setAutoLaunchLocalSpadOnCast(true) }
            postNotification(
                title = "Dual-Screen TV Mode Ready",
                subtitle = "Using $detected on 127.0.0.1:9090",
                accentHex = 0xFF2EE59D
            )
        } else {
            soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
            viewModelScope.launch { prefsRepo.setAutoLaunchLocalSpadOnCast(false) }
        }
    }

    fun dismissSpadRequiredModal() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        _showSpadRequiredModal.value = false
    }

    fun setSwappedCrossCircle(swapped: Boolean) {
        viewModelScope.launch { prefsRepo.setSwappedCrossCircle(swapped) }
    }

    fun toggleVirtualPadOverlay() {
        val cur = settings.value.virtualPadLayout
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        viewModelScope.launch {
            prefsRepo.saveVirtualPadLayout(cur.copy(visible = !cur.visible))
        }
    }

    fun updateVirtualPadLayout(layout: VirtualPadLayout) {
        viewModelScope.launch { prefsRepo.saveVirtualPadLayout(layout) }
    }

    fun onUsbTreeMounted(treeUri: Uri) {
        viewModelScope.launch {
            postNotification("Scanning USB OTG Drive...", "Indexing /PS1, /PS2, /PSP, /PS3, /PS4 folders")
            val result = UsbOtgRomScanner.scanTreeUri(appContext, treeUri)
            romRepo.replaceForTree(treeUri.toString(), result.roms)
            prefsRepo.addMountedUsbUri(treeUri.toString(), result.volumeLabel)
            soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
            postNotification(
                title = "USB OTG Mounted • ${result.volumeLabel}",
                subtitle = "${result.roms.size} PlayStation ROMs added to unified XMB library",
                accentHex = 0xFF2EE59D
            )
        }
    }

    fun clearUsbCache() {
        viewModelScope.launch {
            romRepo.clearAll()
            prefsRepo.clearMountedUsbUris()
            postNotification("ROM Cache Cleared", "Mount a USB OTG drive anytime to re-index")
        }
    }

    fun launchSpadCompanionApp() {
        val fb = EmulatorLauncher.launchSpadApp(appContext, settings.value.spadPackageOverride)
        if (fb.isError) {
            _launchFeedback.value = fb
        } else {
            postNotification(fb.title, fb.message)
        }
    }

    fun openExternalUrlWithFallback(url: String, label: String) {
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        val opened = EmulatorLauncher.openExternalUrl(appContext, url)
        if (!opened) {
            postNotification("Browser Unavailable", "Visit $label at $url", 0xFFFFB830)
        }
    }

    fun openNativeCastSettings() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        val ok = EmulatorLauncher.openCastSettings(appContext)
        if (!ok) {
            postNotification("Cast Settings", "Open Android Settings > Connected Devices > Cast")
        }
    }

    fun openAccessibilityBridgeSettings() {
        EmulatorLauncher.openAccessibilitySettings(appContext)
    }

    fun openSettings() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        _installedEmulators.value = EmulatorLauncher.getInstalledEmulatorSummary(appContext)
        refreshSpadDetection()
        _activeScreen.value = ConsoleScreen.SETTINGS
    }

    fun openFullScreenVirtualGamepad() {
        _showSpadDialog.value = false
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        _activeScreen.value = ConsoleScreen.VIRTUAL_GAMEPAD_MODE
    }

    fun navigateHome() {
        soundEngine.suspendedForPotatoGameplay = false
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        _activeScreen.value = ConsoleScreen.HOME_XMB
    }

    fun openSpadDialog() {
        spadServer.refreshLocalIp()
        refreshSpadDetection()
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        _showSpadDialog.value = true
    }

    fun closeSpadDialog() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        _showSpadDialog.value = false
    }

    fun openTvMirrorDialog() {
        spadServer.refreshLocalIp()
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        _showTvMirrorDialog.value = true
    }

    fun closeTvMirrorDialog() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        _showTvMirrorDialog.value = false
    }

    fun dismissLaunchFeedback() {
        _launchFeedback.value = null
    }

    fun postNotification(title: String, subtitle: String, accentHex: Long = 0xFF00A8FF) {
        val note = SystemNotification(
            id = System.currentTimeMillis(),
            title = title,
            subtitle = subtitle,
            accentHex = accentHex
        )
        _activeNotification.value = note
        viewModelScope.launch {
            delay(3600L)
            if (_activeNotification.value?.id == note.id) {
                _activeNotification.value = null
            }
        }
    }

    private fun triggerHaptic() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(VibratorManager::class.java)
                vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(22L, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                val vib = appContext.getSystemService(Vibrator::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vib?.vibrate(VibrationEffect.createOneShot(22L, VibrationEffect.DEFAULT_AMPLITUDE))
                }
            }
        }
    }

    private fun formatCurrentTime(): String {
        return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }

    override fun onCleared() {
        spadServer.stop()
        soundEngine.release()
        super.onCleared()
    }

    companion object {
        const val GITHUB_URL = "https://github.com/codeShubham102"
        const val YOUTUBE_URL = "https://www.youtube.com/@legend_hackeryt"
    }
}
