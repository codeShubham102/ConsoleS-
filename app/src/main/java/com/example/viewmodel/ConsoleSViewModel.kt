package com.example.viewmodel

import android.app.Application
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
import android.graphics.Bitmap
import com.example.engine.Chip8VirtualConsole
import com.example.engine.ConsoleGameEngine
import com.example.engine.ConsoleSceneSnapshot
import com.example.engine.PlayStationCoreCatalog
import com.example.engine.PlayStationSystem
import com.example.ui.games.PlayStationSession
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
import com.example.model.NativeGameId
import com.example.model.SpadControllerState
import com.example.model.SpadPlayerSlot
import com.example.model.SystemNotification
import com.example.model.TileKind
import com.example.model.TvMirrorState
import com.example.model.UserProfile
import com.example.model.VirtualPadLayout
import com.example.network.SpadNetworkServer
import com.example.system.DualScreenLauncher
import com.example.system.EmulatorLauncher
import com.example.system.HardwareProfiler
import com.example.system.PotatoModeOptimizer
import com.example.system.UsbOtgRomScanner
import com.example.tv.ConsoleTvBroadcastServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ConsoleSViewModel(application: Application) : AndroidViewModel(application) {

    enum class ActiveSessionKind { XMB, NATIVE_GAME, CARTRIDGE, PLAYSTATION }

    private val appContext = application.applicationContext
    private val prefsRepo = ConsolePreferencesRepository(appContext)
    private val romRepo = RomRepository(ConsoleDatabase.getInstance(appContext).romDao())
    val soundEngine = ConsoleSoundEngine()
    val spadServer = SpadNetworkServer(appContext)

    private val gameEngine = ConsoleGameEngine(soundEngine)
    private val chip8Vm = Chip8VirtualConsole()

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

    private val _bootStage = MutableStateFlow(BootStage.STAGE_1_COLD_BOOT)
    val bootStage: StateFlow<BootStage> = _bootStage.asStateFlow()

    private val _activeScreen = MutableStateFlow(ConsoleScreen.HOME_XMB)
    val activeScreen: StateFlow<ConsoleScreen> = _activeScreen.asStateFlow()

    private val _activeSessionKind = MutableStateFlow(ActiveSessionKind.XMB)
    val activeSessionKind: StateFlow<ActiveSessionKind> = _activeSessionKind.asStateFlow()

    private val _activeSessionTitle = MutableStateFlow("ConsoleS XMB")
    val activeSessionTitle: StateFlow<String> = _activeSessionTitle.asStateFlow()

    private val _activePlayStationSession = MutableStateFlow<PlayStationSession?>(null)
    val activePlayStationSession: StateFlow<PlayStationSession?> = _activePlayStationSession.asStateFlow()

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

    private val _hdmiPresentationActive = MutableStateFlow(false)

    private val _detectedSpadPackage = MutableStateFlow<String?>(null)
    val detectedSpadPackage: StateFlow<String?> = _detectedSpadPackage.asStateFlow()

    private val _sceneSnapshot = MutableStateFlow<ConsoleSceneSnapshot>(
        ConsoleSceneSnapshot.XmbDashboard(
            profileName = "Console Host",
            clockText = formatCurrentTime(),
            filterLabel = "All Games",
            tileTitles = emptyList(),
            tileBadges = emptyList(),
            tileSubtitles = emptyList(),
            focusedIndex = 0,
            potatoModeEnabled = false,
            darkModeEnabled = true,
            connectedPlayersCount = 1,
            accentColorArgb = 0xFF00A8FF.toInt(),
            wavePhase = 0f
        )
    )
    val sceneSnapshot: StateFlow<ConsoleSceneSnapshot> = _sceneSnapshot.asStateFlow()

    val tvBroadcastServer = ConsoleTvBroadcastServer(_sceneSnapshot)

    val tvMirrorState: StateFlow<TvMirrorState> = combine(
        tvBroadcastServer.status,
        _hdmiPresentationActive,
        _externalTvDisplayName
    ) { wifi, hdmiActive, hdmiName ->
        TvMirrorState(
            isRunning = wifi.isRunning,
            streamUrl = wifi.streamUrl,
            resolutionLabel = wifi.resolutionLabel,
            activeClients = wifi.activeClients,
            currentFps = wifi.currentFps,
            hdmiDisplayName = hdmiName,
            isHdmiPresentationActive = hdmiActive
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TvMirrorState())

    /**
     * 100% Self-Contained Built-In ConsoleS Engine Summary (Open-Source LibretroDroid + Native Cores!)
     */
    val builtInEnginesStatus: List<Pair<String, Boolean>>
        get() = PlayStationCoreCatalog.inspectBundledCoreStatus(appContext) + listOf(
            "ConsoleS Native 60fps Game Engine (5 Games)" to true,
            "Built-In CHIP-8 / Super-CHIP Retro VM" to true,
            "Dedicated Wi-Fi Smart TV Broadcast (:8080)" to true,
            "Wireless Smart View / Cast TV Output" to true,
            "Built-In Full-Screen DualShock 4 Deck" to true,
            "S!pad Wireless Controller Hub (:9090 / :8765)" to true
        )

    private val baseTiles: List<GameTileItem> = buildList {
        // 5 Built-In ConsoleS Original 60fps Games
        add(
            GameTileItem(
                id = "game_space_shooter",
                title = NativeGameId.SPACE_SHOOTER.title,
                subtitle = NativeGameId.SPACE_SHOOTER.tagline,
                platform = ConsolePlatform.ARCADE,
                kind = TileKind.GAME_SPACE_SHOOTER,
                nativeGameId = NativeGameId.SPACE_SHOOTER
            )
        )
        add(
            GameTileItem(
                id = "game_neon_pong",
                title = NativeGameId.NEON_PONG.title,
                subtitle = NativeGameId.NEON_PONG.tagline,
                platform = ConsolePlatform.ARCADE,
                kind = TileKind.GAME_NEON_PONG,
                nativeGameId = NativeGameId.NEON_PONG
            )
        )
        add(
            GameTileItem(
                id = "game_cyber_drift",
                title = NativeGameId.CYBER_DRIFT.title,
                subtitle = NativeGameId.CYBER_DRIFT.tagline,
                platform = ConsolePlatform.ARCADE,
                kind = TileKind.GAME_CYBER_DRIFT,
                nativeGameId = NativeGameId.CYBER_DRIFT
            )
        )
        add(
            GameTileItem(
                id = "game_nova_breaker",
                title = NativeGameId.NOVA_BREAKER.title,
                subtitle = NativeGameId.NOVA_BREAKER.tagline,
                platform = ConsolePlatform.ARCADE,
                kind = TileKind.GAME_NOVA_BREAKER,
                nativeGameId = NativeGameId.NOVA_BREAKER
            )
        )
        add(
            GameTileItem(
                id = "game_retro_arena",
                title = NativeGameId.RETRO_ARENA.title,
                subtitle = NativeGameId.RETRO_ARENA.tagline,
                platform = ConsolePlatform.ARCADE,
                kind = TileKind.GAME_RETRO_ARENA,
                nativeGameId = NativeGameId.RETRO_ARENA
            )
        )
        // 3 Pre-Bundled Playable Retro Cartridges (Built-In CHIP-8 VM)
        Chip8VirtualConsole.bundledCartridges.forEach { cart ->
            add(
                GameTileItem(
                    id = cart.id,
                    title = cart.title,
                    subtitle = cart.subtitle,
                    platform = ConsolePlatform.CARTRIDGE,
                    kind = TileKind.BUNDLED_CARTRIDGE,
                    bundledCartridgeId = cart.id
                )
            )
        }
        // Self-Contained PlayStation & Wireless System Tiles
        add(
            GameTileItem(
                id = "system_load_ps_rom",
                title = "Load PSP / PS1 / PS2 Game",
                subtitle = "Run .iso, .cso, .chd, .pbp, .bin natively in-app",
                platform = ConsolePlatform.PSP,
                kind = TileKind.LOAD_PLAYSTATION_ROM_ACTION
            )
        )
        add(
            GameTileItem(
                id = "system_load_cartridge",
                title = "Load Retro Cartridge (.ch8)",
                subtitle = "Play local phone CHIP-8 / Super-CHIP ROMs",
                platform = ConsolePlatform.SYSTEM,
                kind = TileKind.LOAD_CARTRIDGE_ACTION
            )
        )
        add(
            GameTileItem(
                id = "system_tv_output",
                title = "Wireless TV Output",
                subtitle = "ConsoleS-Only Wi-Fi :8080 & Smart View Cast",
                platform = ConsolePlatform.SYSTEM,
                kind = TileKind.TV_OUTPUT_ACTION
            )
        )
        add(
            GameTileItem(
                id = "system_about_creator",
                title = "About / Creator",
                subtitle = "Made by CodeShubham102",
                platform = ConsolePlatform.SYSTEM,
                kind = TileKind.ABOUT_CREATOR
            )
        )
    }

    val visibleTiles: StateFlow<List<GameTileItem>> = combine(cachedRoms, _selectedFilter) { roms, filter ->
        val psLoadAction = baseTiles.filter { it.kind == TileKind.LOAD_PLAYSTATION_ROM_ACTION }
        val psRoms = roms.filter { it.kind == TileKind.LOCAL_PLAYSTATION_ROM }
        val cartRoms = roms.filter { it.kind == TileKind.LOCAL_CARTRIDGE }
        val originals = baseTiles.filter { it.platform == ConsolePlatform.ARCADE }
        val bundledCarts = baseTiles.filter { it.kind == TileKind.BUNDLED_CARTRIDGE }
        val systemTiles = baseTiles.filter { it.platform == ConsolePlatform.SYSTEM }
        when (filter) {
            ConsolePlatform.ALL -> psRoms + psLoadAction + originals + bundledCarts + cartRoms + systemTiles
            ConsolePlatform.PSP -> psRoms.filter { it.platform == ConsolePlatform.PSP } + psLoadAction
            ConsolePlatform.PS1 -> psRoms.filter { it.platform == ConsolePlatform.PS1 } + psLoadAction
            ConsolePlatform.PS2 -> psRoms.filter { it.platform == ConsolePlatform.PS2 } + psLoadAction
            ConsolePlatform.ARCADE -> originals
            ConsolePlatform.CARTRIDGE -> bundledCarts + cartRoms + listOfNotNull(systemTiles.firstOrNull())
            ConsolePlatform.SYSTEM -> systemTiles
            else -> psRoms + psLoadAction + originals + bundledCarts + cartRoms + systemTiles
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, baseTiles)

    private var bootSkipped = false
    private var xmbWavePhase = 0f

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
        startUnified60FpsEngineLoop()
        startCinematicBootSequence()
    }

    private fun startUnified60FpsEngineLoop() {
        viewModelScope.launch {
            var lastNs = System.nanoTime()
            var lastCartBeepMs = 0L
            while (true) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.008f, 0.05f)
                lastNs = nowNs

                val s = settings.value
                val primary = ControllerInputBus.latestPrimaryState.value
                val p2 = ControllerInputBus.players.value.firstOrNull { it.slot == SpadPlayerSlot.P2 }

                when (_activeSessionKind.value) {
                    ActiveSessionKind.NATIVE_GAME -> {
                        _sceneSnapshot.value = gameEngine.step(dt, primary, p2)
                    }
                    ActiveSessionKind.CARTRIDGE -> {
                        chip8Vm.applyGamepadInput(primary.buttonsMask, primary.lx, primary.ly)
                        val beep = chip8Vm.stepFrame(cyclesPerFrame = 12)
                        if (beep) {
                            val nowMs = System.currentTimeMillis()
                            if (nowMs - lastCartBeepMs >= 120L) {
                                lastCartBeepMs = nowMs
                                soundEngine.play(ConsoleSoundEngine.SoundCue.ARCADE_PONG_HIT, isGameplaySfx = true)
                            }
                        }
                        _sceneSnapshot.value = ConsoleSceneSnapshot.RetroCartridgeFrame(chip8Vm.snapshot())
                    }
                    ActiveSessionKind.PLAYSTATION -> {
                        // GLRetroView renders live OpenGL frames directly & pushes PixelCopy frames to TV
                    }
                    ActiveSessionKind.XMB -> {
                        if (!s.potatoModeEnabled) {
                            xmbWavePhase = (xmbWavePhase + dt * 1.4f) % 62.83f
                        }
                        val tiles = visibleTiles.value
                        val accentArgb = when (s.themeId) {
                            ConsoleThemeId.FLOW_BLUE -> 0xFF00A8FF.toInt()
                            ConsoleThemeId.ANNIVERSARY_GREY -> 0xFFCBD5E1.toInt()
                            ConsoleThemeId.MIDNIGHT_GOLD -> 0xFFFFB830.toInt()
                            ConsoleThemeId.CYBERPUNK_CRIMSON -> 0xFFFF3B5C.toInt()
                        }
                        _sceneSnapshot.value = ConsoleSceneSnapshot.XmbDashboard(
                            profileName = _activeProfile.value.name,
                            clockText = _clockText.value,
                            filterLabel = _selectedFilter.value.label,
                            tileTitles = tiles.map { it.title },
                            tileBadges = tiles.map { it.platform.shortCode },
                            tileSubtitles = tiles.map { it.subtitle },
                            focusedIndex = _focusedTileIndex.value,
                            potatoModeEnabled = s.potatoModeEnabled,
                            darkModeEnabled = s.darkModeEnabled,
                            connectedPlayersCount = connectedPlayers.value.size.coerceAtLeast(1),
                            accentColorArgb = accentArgb,
                            wavePhase = xmbWavePhase
                        )
                    }
                }

                // 60Hz during active gameplay, 30Hz idle on XMB / PlayStation OpenGL mode
                val delayMs = if (_activeSessionKind.value == ActiveSessionKind.XMB || _activeSessionKind.value == ActiveSessionKind.PLAYSTATION) 33L else 16L
                delay(delayMs)
            }
        }
    }

    private fun observeSettingsSync() {
        viewModelScope.launch {
            settings.collect { s ->
                soundEngine.soundEnabled = s.soundEnabled
                soundEngine.masterVolume = s.soundVolume
                ControllerInputBus.swapCrossCircle = s.swappedCrossCircle
                _detectedSpadPackage.value = EmulatorLauncher.detectInstalledSpadPackage(appContext, s.spadPackageOverride)
                tvBroadcastServer.updatePotatoMode(s.potatoModeEnabled)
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
                if (!_hdmiPresentationActive.value) {
                    val extDisplay = DualScreenLauncher.findExternalTvDisplay(appContext)
                    _externalTvDisplayName.value = extDisplay?.name?.takeIf { it.isNotBlank() }
                        ?: if (extDisplay != null) "External Display #${extDisplay.displayId}" else null
                }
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
                        if (idx < profiles.size) selectProfile(profiles[idx]) else openSpadDialog()
                    }
                    ConsoleInputAction.Back -> if (_showSpadDialog.value) closeSpadDialog()
                    else -> Unit
                }
                return
            }
            BootStage.HOME_READY -> Unit
        }

        // PS Home returns to XMB (keeps TV Controller Deck active if user is in TV Deck mode!)
        if (action == ConsoleInputAction.Home) {
            _showSpadDialog.value = false
            _showTvMirrorDialog.value = false
            _showSpadRequiredModal.value = false
            _launchFeedback.value = null
            if (_activeScreen.value == ConsoleScreen.CONTROLLER_DECK && _activeSessionKind.value != ActiveSessionKind.XMB) {
                exitActiveGameToXmb(keepControllerDeck = true)
            } else {
                navigateHome()
            }
            return
        }

        // Gameplay actions when running a Built-In Native Game (either handheld or from TV Controller Deck!)
        if (_activeSessionKind.value == ActiveSessionKind.NATIVE_GAME) {
            when (action) {
                ConsoleInputAction.OpenQuickMenu -> gameEngine.togglePause()
                ConsoleInputAction.Confirm -> gameEngine.handleConfirmAction()
                ConsoleInputAction.Back -> {
                    exitActiveGameToXmb(keepControllerDeck = _activeScreen.value == ConsoleScreen.CONTROLLER_DECK)
                }
                else -> Unit
            }
            return
        }

        // Gameplay actions when running a Built-In Retro Cartridge
        if (_activeSessionKind.value == ActiveSessionKind.CARTRIDGE) {
            when (action) {
                ConsoleInputAction.OpenQuickMenu -> toggleCartridgePause()
                ConsoleInputAction.Back -> {
                    exitActiveGameToXmb(keepControllerDeck = _activeScreen.value == ConsoleScreen.CONTROLLER_DECK)
                }
                else -> Unit
            }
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

        if (_launchFeedback.value != null && action == ConsoleInputAction.Confirm) {
            dismissLaunchFeedback()
            return
        }

        // Allow navigating XMB on TV directly from either HOME_XMB or CONTROLLER_DECK!
        if (_activeScreen.value != ConsoleScreen.HOME_XMB && _activeScreen.value != ConsoleScreen.CONTROLLER_DECK) return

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
            ConsolePlatform.ALL,
            ConsolePlatform.PSP,
            ConsolePlatform.PS1,
            ConsolePlatform.PS2,
            ConsolePlatform.ARCADE,
            ConsolePlatform.CARTRIDGE,
            ConsolePlatform.SYSTEM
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

    fun launchTile(
        item: GameTileItem,
        onRequestPickCartridge: (() -> Unit)? = null
    ) {
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        triggerHaptic()

        when (item.kind) {
            TileKind.GAME_SPACE_SHOOTER,
            TileKind.GAME_NEON_PONG,
            TileKind.GAME_CYBER_DRIFT,
            TileKind.GAME_NOVA_BREAKER,
            TileKind.GAME_RETRO_ARENA -> {
                val gameId = item.nativeGameId ?: NativeGameId.SPACE_SHOOTER
                startNativeGame(gameId)
            }
            TileKind.BUNDLED_CARTRIDGE -> {
                val cart = Chip8VirtualConsole.bundledCartridges.firstOrNull { it.id == item.bundledCartridgeId }
                    ?: Chip8VirtualConsole.bundledCartridges.first()
                startBundledCartridge(cart)
            }
            TileKind.LOCAL_CARTRIDGE -> {
                val uriStr = item.uriString
                if (uriStr != null) {
                    launchLocalCartridgeFromUri(item.title, Uri.parse(uriStr))
                } else {
                    postNotification("Cartridge Missing", "Reload the .ch8 cartridge file from storage", 0xFFFFB830)
                }
            }
            TileKind.LOCAL_PLAYSTATION_ROM -> {
                val uriStr = item.uriString
                val psSystem = PlayStationCoreCatalog.fromPlatform(item.platform) ?: PlayStationSystem.PSP
                if (uriStr != null) {
                    val fileName = "${item.title}.${item.fileExtension ?: "iso"}"
                    launchPlayStationSession(
                        gameId = item.id,
                        title = item.title,
                        fileName = fileName,
                        uriString = uriStr,
                        system = psSystem
                    )
                } else {
                    postNotification("Game File Missing", "Re-select ${item.title} from storage", 0xFFFFB830)
                }
            }
            TileKind.LOAD_PLAYSTATION_ROM_ACTION,
            TileKind.LOAD_CARTRIDGE_ACTION -> {
                onRequestPickCartridge?.invoke()
            }
            TileKind.TV_OUTPUT_ACTION -> {
                openTvMirrorDialog()
            }
            TileKind.ABOUT_CREATOR -> {
                _activeScreen.value = ConsoleScreen.ABOUT_CREATOR
            }
        }
    }

    private fun launchPlayStationSession(
        gameId: String,
        title: String,
        fileName: String,
        uriString: String,
        system: PlayStationSystem
    ) {
        viewModelScope.launch { romRepo.markPlayed(uriString) }
        soundEngine.suspendedForPotatoGameplay = settings.value.potatoModeEnabled
        _activePlayStationSession.value = PlayStationSession(
            gameId = gameId,
            title = title,
            fileName = fileName,
            uriString = uriString,
            system = system
        )
        _activeSessionKind.value = ActiveSessionKind.PLAYSTATION
        _activeSessionTitle.value = "${system.shortCode} • $title"
        _activeScreen.value = ConsoleScreen.PLAYING_PLAYSTATION
    }

    fun switchPlayStationCore(newSystem: PlayStationSystem) {
        val current = _activePlayStationSession.value ?: return
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        _activePlayStationSession.value = current.copy(system = newSystem)
        _activeSessionTitle.value = "${newSystem.shortCode} • ${current.title}"
        postNotification("Switched Core", "Running ${current.title} on ${newSystem.coreDisplayName}", 0xFF00A8FF)
    }

    fun pushPlayStationTvFrame(bitmap: Bitmap) {
        tvBroadcastServer.pushExternalVideoFrame(bitmap)
    }

    fun clearPlayStationTvFrame() {
        tvBroadcastServer.clearExternalVideoFrame()
    }

    private fun startNativeGame(gameId: NativeGameId) {
        soundEngine.suspendedForPotatoGameplay = settings.value.potatoModeEnabled
        gameEngine.startGame(gameId)
        _activeSessionKind.value = ActiveSessionKind.NATIVE_GAME
        _activeSessionTitle.value = gameId.title

        // When Dedicated TV Output is active, automatically turn the phone into the Controller Deck (or open S!pad if configured)
        if (tvMirrorState.value.isAnyTvActive) {
            _activeScreen.value = ConsoleScreen.CONTROLLER_DECK
            if (settings.value.autoLaunchLocalSpadOnCast && _detectedSpadPackage.value != null) {
                launchSpadCompanionApp()
            }
        } else {
            _activeScreen.value = ConsoleScreen.PLAYING_GAME
        }
    }

    private fun startBundledCartridge(cart: Chip8VirtualConsole.BundledCartridge) {
        soundEngine.suspendedForPotatoGameplay = settings.value.potatoModeEnabled
        chip8Vm.loadRom(cart.title, cart.romBytes, cart.controlsHint)
        _activeSessionKind.value = ActiveSessionKind.CARTRIDGE
        _activeSessionTitle.value = cart.title
        _activeScreen.value = if (tvMirrorState.value.isAnyTvActive) {
            ConsoleScreen.CONTROLLER_DECK
        } else {
            ConsoleScreen.PLAYING_CARTRIDGE
        }
    }

    private fun launchLocalCartridgeFromUri(title: String, uri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            if (bytes == null || bytes.isEmpty()) {
                postNotification("Unable to Read Cartridge", "Re-select $title from storage", 0xFFFF3B5C)
                return@launch
            }
            val loaded = chip8Vm.loadRom(title, bytes)
            if (!loaded) {
                postNotification("Unsupported Cartridge Size", "$title exceeds 3.5 KB CHIP-8/Super-CHIP memory", 0xFFFFB830)
                return@launch
            }
            romRepo.markPlayed(uri.toString())
            soundEngine.suspendedForPotatoGameplay = settings.value.potatoModeEnabled
            _activeSessionKind.value = ActiveSessionKind.CARTRIDGE
            _activeSessionTitle.value = title
            _activeScreen.value = if (tvMirrorState.value.isAnyTvActive) {
                ConsoleScreen.CONTROLLER_DECK
            } else {
                ConsoleScreen.PLAYING_CARTRIDGE
            }
        }
    }

    // Native game controls
    fun applyGameTouchDrag(dxNorm: Float, dyNorm: Float) = gameEngine.applyTouchDrag(dxNorm, dyNorm)
    fun toggleGamePause() = gameEngine.togglePause()
    fun restartActiveGame() = gameEngine.resetActiveGame()

    // Retro Cartridge VM controls
    fun toggleCartridgeCrt() {
        chip8Vm.crtScanlines = !chip8Vm.crtScanlines
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
    }

    fun saveCartridgeState() {
        if (chip8Vm.saveState()) {
            soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
            postNotification("State Saved", "Instant slot saved for ${_activeSessionTitle.value}", 0xFF2EE59D)
        }
    }

    fun loadCartridgeState() {
        if (chip8Vm.loadState()) {
            soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
            postNotification("State Restored", "Resumed saved slot for ${_activeSessionTitle.value}", 0xFF00A8FF)
        }
    }

    fun resetCartridge() {
        chip8Vm.reset()
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
    }

    fun toggleCartridgePause() {
        chip8Vm.isPaused = !chip8Vm.isPaused
    }

    // Dedicated TV Output Controls (Zero MediaProjection permissions!)
    fun startTvBroadcast() {
        tvBroadcastServer.start(settings.value.potatoModeEnabled)
        soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
        val url = tvBroadcastServer.status.value.streamUrl.ifBlank { "http://${networkStatus.value.localIp}:8080" }
        postNotification(
            title = "ConsoleS-Only TV Broadcast LIVE",
            subtitle = "Open $url on your Smart TV browser — TV shows ONLY ConsoleS",
            accentHex = 0xFF2EE59D
        )
    }

    fun stopTvBroadcast() {
        tvBroadcastServer.stop()
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        postNotification("Wi-Fi TV Broadcast Stopped", "Port 8080 closed cleanly")
    }

    fun onHdmiPresentationChanged(isActive: Boolean, displayName: String?) {
        val wasActive = _hdmiPresentationActive.value
        _hdmiPresentationActive.value = isActive
        _externalTvDisplayName.value = displayName
        if (isActive && !wasActive) {
            soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
            postNotification(
                title = "Wireless Smart View TV Active",
                subtitle = "${displayName ?: "Wireless TV"} now displays ONLY ConsoleS",
                accentHex = 0xFF2EE59D
            )
        }
    }

    fun openControllerDeck() {
        _showSpadDialog.value = false
        _showTvMirrorDialog.value = false
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        _activeScreen.value = ConsoleScreen.CONTROLLER_DECK
    }

    fun returnToHandheldViewport() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        _activeScreen.value = when (_activeSessionKind.value) {
            ActiveSessionKind.NATIVE_GAME -> ConsoleScreen.PLAYING_GAME
            ActiveSessionKind.CARTRIDGE -> ConsoleScreen.PLAYING_CARTRIDGE
            ActiveSessionKind.PLAYSTATION -> ConsoleScreen.PLAYING_PLAYSTATION
            ActiveSessionKind.XMB -> ConsoleScreen.HOME_XMB
        }
    }

    fun exitActiveGameToXmb(keepControllerDeck: Boolean = false) {
        soundEngine.suspendedForPotatoGameplay = false
        tvBroadcastServer.clearExternalVideoFrame()
        _activePlayStationSession.value = null
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        _activeSessionKind.value = ActiveSessionKind.XMB
        _activeSessionTitle.value = "ConsoleS XMB"
        _activeScreen.value = if (keepControllerDeck) ConsoleScreen.CONTROLLER_DECK else ConsoleScreen.HOME_XMB
    }

    fun togglePotatoMode() {
        val next = !settings.value.potatoModeEnabled
        viewModelScope.launch {
            prefsRepo.setPotatoMode(next)
            tvBroadcastServer.updatePotatoMode(next)
            if (next) {
                soundEngine.play(ConsoleSoundEngine.SoundCue.POTATO_ENGAGE)
                val freed = PotatoModeOptimizer.purgeUiMemoryForGameplay(appContext)
                _availableRamMb.value = HardwareProfiler.readAvailableRamMb(appContext)
                postNotification(
                    title = "POTATO MODE ENGAGED",
                    subtitle = "Waves paused • 480p Fast TV broadcast • +${freed}MB trimmed",
                    accentHex = 0xFFB8FF3B
                )
            } else {
                soundEngine.play(ConsoleSoundEngine.SoundCue.POTATO_DISENGAGE)
                soundEngine.suspendedForPotatoGameplay = false
                postNotification(
                    title = "Potato Mode Disabled",
                    subtitle = "720p Dedicated TV & full 60fps Flow waves restored",
                    accentHex = 0xFF00A8FF
                )
            }
        }
        triggerHaptic()
    }

    fun setAutoStreamHeavyInPotato(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoStreamHeavyInPotato(enabled) }
    }

    fun exportAllPotatoConfigs() {
        val freed = PotatoModeOptimizer.purgeUiMemoryForGameplay(appContext)
        _availableRamMb.value = HardwareProfiler.readAvailableRamMb(appContext)
        soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
        postNotification(
            title = "ConsoleS Memory Trimmed",
            subtitle = "Optimized RAM (+${freed}MB) & locked 60fps frame pacing",
            accentHex = 0xFFB8FF3B
        )
    }

    fun selectTheme(themeId: ConsoleThemeId) {
        soundEngine.play(ConsoleSoundEngine.SoundCue.NAV_FOCUS_TICK)
        viewModelScope.launch { prefsRepo.setTheme(themeId) }
    }

    fun toggleDarkMode() = setDarkMode(!settings.value.darkModeEnabled)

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
                title = "Auto-S!pad on TV Enabled",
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

    fun onSingleCartridgePicked(documentUri: Uri) {
        viewModelScope.launch {
            val entity = UsbOtgRomScanner.loadSingleCartridge(appContext, documentUri)
            if (entity != null) {
                romRepo.upsertSingle(entity)
                soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
                val platform = runCatching { ConsolePlatform.valueOf(entity.platformCode) }
                    .getOrDefault(ConsolePlatform.CARTRIDGE)
                val psSystem = PlayStationCoreCatalog.fromPlatform(platform)
                if (psSystem != null) {
                    postNotification(
                        title = "${psSystem.shortCode} Game Loaded",
                        subtitle = "Launching ${entity.title} on ${psSystem.coreDisplayName}",
                        accentHex = 0xFF2EE59D
                    )
                    launchPlayStationSession(
                        gameId = "ps_${entity.uriString.hashCode()}",
                        title = entity.title,
                        fileName = "${entity.title}.${entity.fileExtension}",
                        uriString = entity.uriString,
                        system = psSystem
                    )
                } else {
                    postNotification("Cartridge Added", "Launching ${entity.title} in Built-In Retro VM", 0xFF2EE59D)
                    launchLocalCartridgeFromUri(entity.title, documentUri)
                }
            } else {
                postNotification(
                    title = "Unsupported Game File",
                    subtitle = "Pick a PSP (.iso/.cso/.pbp), PS1 (.bin/.cue/.chd), PS2 (.iso/.chd), or .ch8 file",
                    accentHex = 0xFFFFB830
                )
            }
        }
    }

    fun onUsbTreeMounted(treeUri: Uri) {
        viewModelScope.launch {
            postNotification("Scanning PlayStation & Retro ROMs...", "Indexing PSP, PS1, PS2 & 8-Bit game files")
            val result = UsbOtgRomScanner.scanTreeUri(appContext, treeUri)
            romRepo.replaceForTree(treeUri.toString(), result.roms)
            prefsRepo.addMountedUsbUri(treeUri.toString(), result.volumeLabel)
            soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
            postNotification(
                title = "Game Folder Mounted • ${result.volumeLabel}",
                subtitle = "${result.roms.size} PlayStation & Retro games added to XMB",
                accentHex = 0xFF2EE59D
            )
        }
    }

    fun clearUsbCache() {
        viewModelScope.launch {
            romRepo.clearAll()
            prefsRepo.clearMountedUsbUris()
            postNotification("Cartridge Cache Cleared", "Built-in cartridges remain playable offline")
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
            postNotification("Display Settings", "Open Android Settings > Connected Devices > Smart View / Cast")
        }
    }

    fun openAccessibilityBridgeSettings() {
        EmulatorLauncher.openAccessibilitySettings(appContext)
    }

    fun openSettings() {
        soundEngine.play(ConsoleSoundEngine.SoundCue.CONFIRM_BELL)
        refreshSpadDetection()
        _activeScreen.value = ConsoleScreen.SETTINGS
    }

    fun navigateHome() {
        soundEngine.suspendedForPotatoGameplay = false
        soundEngine.play(ConsoleSoundEngine.SoundCue.BACK_CANCEL)
        _activeSessionKind.value = ActiveSessionKind.XMB
        _activeSessionTitle.value = "ConsoleS XMB"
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
        tvBroadcastServer.stop()
        spadServer.stop()
        soundEngine.release()
        super.onCleared()
    }

    companion object {
        const val GITHUB_URL = "https://github.com/codeShubham102"
        const val YOUTUBE_URL = "https://www.youtube.com/@legend_hackeryt"
    }
}
