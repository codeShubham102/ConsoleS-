package com.example

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.audio.ConsoleSoundEngine
import com.example.input.ControllerInputBus
import com.example.model.BootStage
import com.example.model.ConsoleScreen
import com.example.system.PotatoModeOptimizer
import com.example.tv.ConsoleTvDisplayManager
import com.example.ui.boot.ConsoleBootFlow
import com.example.ui.components.FlowWaveBackground
import com.example.ui.components.Ps4NotificationToast
import com.example.ui.gamepad.VirtualDualShockOverlay
import com.example.ui.games.NativeGamePlayerScreen
import com.example.ui.games.PlayStationEmulatorScreen
import com.example.ui.games.RetroCartridgeScreen
import com.example.ui.games.TvControllerDeckScreen
import com.example.ui.overlays.SpadPairingDialog
import com.example.ui.overlays.TvMirrorDialog
import com.example.ui.settings.AboutCreatorScreen
import com.example.ui.settings.ConsoleSettingsScreen
import com.example.ui.settings.SpadRequiredModal
import com.example.ui.theme.ConsoleSTheme
import com.example.ui.xmb.XmbHomeScreen
import com.example.viewmodel.ConsoleSViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: ConsoleSViewModel by viewModels()
    private var tvDisplayManager: ConsoleTvDisplayManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveConsoleBars()

        tvDisplayManager = ConsoleTvDisplayManager(
            activityContext = this,
            sceneFlow = viewModel.sceneSnapshot,
            externalFrameProvider = { viewModel.tvBroadcastServer.latestExternalFrame() },
            onDisplayStateChanged = { isActive, displayName ->
                viewModel.onHdmiPresentationChanged(isActive, displayName)
            }
        )

        setContent {
            val settings by viewModel.settings.collectAsState()

            LaunchedEffect(settings.potatoModeEnabled) {
                PotatoModeOptimizer.applyWindowPerformanceLock(this@MainActivity, settings.potatoModeEnabled)
            }

            ConsoleSTheme(
                themeId = settings.themeId,
                darkModeEnabled = settings.darkModeEnabled
            ) {
                ConsoleSAppRoot(
                    activity = this@MainActivity,
                    viewModel = viewModel
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        tvDisplayManager?.start()
    }

    override fun onStop() {
        tvDisplayManager?.stop()
        super.onStop()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (ControllerInputBus.handleHardwareKeyEvent(event)) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (ControllerInputBus.handleHardwareMotionEvent(ev)) {
            return true
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        viewModel.soundEngine.suspendedForPotatoGameplay = false
        viewModel.refreshSpadDetection()
        tvDisplayManager?.refreshExternalDisplay()
    }

    private fun configureImmersiveConsoleBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
    }
}

@Composable
private fun ConsoleSAppRoot(
    activity: Activity,
    viewModel: ConsoleSViewModel
) {
    val settings by viewModel.settings.collectAsState()
    val bootStage by viewModel.bootStage.collectAsState()
    val activeScreen by viewModel.activeScreen.collectAsState()
    val activeSessionTitle by viewModel.activeSessionTitle.collectAsState()
    val activePlayStationSession by viewModel.activePlayStationSession.collectAsState()
    val sceneSnapshot by viewModel.sceneSnapshot.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val bootFocusIdx by viewModel.bootFocusedProfileIdx.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val visibleTiles by viewModel.visibleTiles.collectAsState()
    val cachedRoms by viewModel.cachedRoms.collectAsState()
    val focusedIndex by viewModel.focusedTileIndex.collectAsState()
    val hardwareProfile by viewModel.hardwareProfile.collectAsState()
    val availableRamMb by viewModel.availableRamMb.collectAsState()
    val batteryPercent by viewModel.batteryPercent.collectAsState()
    val clockText by viewModel.clockText.collectAsState()
    val networkStatus by viewModel.networkStatus.collectAsState()
    val connectedPlayers by viewModel.connectedPlayers.collectAsState()
    val tvMirrorState by viewModel.tvMirrorState.collectAsState()
    val notification by viewModel.activeNotification.collectAsState()
    val launchFeedback by viewModel.launchFeedback.collectAsState()
    val showSpadDialog by viewModel.showSpadDialog.collectAsState()
    val showTvMirrorDialog by viewModel.showTvMirrorDialog.collectAsState()
    val showSpadRequiredModal by viewModel.showSpadRequiredModal.collectAsState()
    val externalTvDisplayName by viewModel.externalTvDisplayName.collectAsState()
    val detectedSpadPkg by viewModel.detectedSpadPackage.collectAsState()

    // Single Retro Cartridge (.ch8 / .c8 / .sc8 / .rom) picker
    val singleCartridgePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { docUri ->
        if (docUri != null) {
            runCatching {
                activity.contentResolver.takePersistableUriPermission(
                    docUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.onSingleCartridgePicked(docUri)
        }
    }

    // Local Phone Folder Cartridge Scanner
    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                activity.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.onUsbTreeMounted(treeUri)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (bootStage != BootStage.HOME_READY) {
            ConsoleBootFlow(
                stage = bootStage,
                profiles = viewModel.profiles,
                focusedProfileIndex = bootFocusIdx,
                networkStatus = networkStatus,
                connectedSpadCount = connectedPlayers.size,
                autoLoginEnabled = settings.autoLoginProfileId.isNotBlank(),
                potatoModeEnabled = settings.potatoModeEnabled,
                onSkipToLogin = viewModel::skipBoot,
                onFocusProfile = viewModel::focusBootProfile,
                onSelectProfile = viewModel::selectProfile,
                onOpenSpadPair = viewModel::openSpadDialog,
                onToggleAutoLogin = viewModel::setAutoLoginEnabled
            )
        } else {
            val isFullCanvasScreen = activeScreen == ConsoleScreen.PLAYING_GAME ||
                activeScreen == ConsoleScreen.PLAYING_CARTRIDGE ||
                activeScreen == ConsoleScreen.PLAYING_PLAYSTATION ||
                activeScreen == ConsoleScreen.CONTROLLER_DECK

            if (!isFullCanvasScreen) {
                FlowWaveBackground(potatoModeEnabled = settings.potatoModeEnabled)
            }

            when (activeScreen) {
                ConsoleScreen.HOME_XMB -> XmbHomeScreen(
                    activeProfile = activeProfile,
                    clockText = clockText,
                    batteryPercent = batteryPercent,
                    hardwareProfile = hardwareProfile,
                    availableRamMb = availableRamMb,
                    potatoModeEnabled = settings.potatoModeEnabled,
                    darkModeEnabled = settings.darkModeEnabled,
                    soundEnabled = settings.soundEnabled,
                    virtualPadEnabled = settings.virtualPadLayout.visible,
                    networkStatus = networkStatus,
                    connectedPlayers = connectedPlayers,
                    tvMirrorState = tvMirrorState,
                    usbVolumeLabel = settings.lastUsbVolumeLabel,
                    usbRomCount = cachedRoms.size,
                    selectedFilter = selectedFilter,
                    visibleItems = visibleTiles,
                    focusedIndex = focusedIndex,
                    onSelectFilter = viewModel::selectFilterTab,
                    onFocusItem = viewModel::focusXmbTile,
                    onLaunchItem = { item ->
                        viewModel.launchTile(
                            item = item,
                            onRequestPickCartridge = { singleCartridgePicker.launch(arrayOf("*/*")) }
                        )
                    },
                    onTogglePotatoMode = viewModel::togglePotatoMode,
                    onToggleDarkMode = viewModel::toggleDarkMode,
                    onToggleSound = viewModel::toggleSound,
                    onToggleVirtualPad = viewModel::toggleVirtualPadOverlay,
                    onOpenControllerDeck = viewModel::openControllerDeck,
                    onOpenSpadSheet = viewModel::openSpadDialog,
                    onOpenTvMirrorSheet = viewModel::openTvMirrorDialog,
                    onOpenSettings = viewModel::openSettings,
                    onPickCartridgeFile = { singleCartridgePicker.launch(arrayOf("*/*")) },
                    onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                    onOpenYoutube = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.YOUTUBE_URL, "YouTube") }
                )

                ConsoleScreen.SETTINGS -> ConsoleSettingsScreen(
                    settings = settings,
                    hardwareProfile = hardwareProfile,
                    availableRamMb = availableRamMb,
                    installedEmulators = viewModel.builtInEnginesStatus,
                    detectedSpadPkg = detectedSpadPkg,
                    externalTvDisplayName = externalTvDisplayName,
                    usbRomCount = cachedRoms.size,
                    onTogglePotatoMode = viewModel::togglePotatoMode,
                    onToggleAutoStreamPotato = viewModel::setAutoStreamHeavyInPotato,
                    onExportPotatoConfigs = viewModel::exportAllPotatoConfigs,
                    onSelectTheme = viewModel::selectTheme,
                    onToggleDarkMode = viewModel::setDarkMode,
                    onToggleSound = viewModel::setSoundEnabled,
                    onChangeSoundVolume = viewModel::setSoundVolume,
                    onTestBootChime = { viewModel.soundEngine.play(ConsoleSoundEngine.SoundCue.COLD_BOOT_SYMPHONY) },
                    onToggleAutoLogin = viewModel::setAutoLoginEnabled,
                    onToggleAutoLaunchLocalSpadOnCast = viewModel::setAutoLaunchLocalSpadOnCast,
                    onSaveSpadPackageOverride = viewModel::saveSpadPackageOverride,
                    onRescanSpad = { viewModel.refreshSpadDetection(showFeedback = true) },
                    onToggleSwapCrossCircle = viewModel::setSwappedCrossCircle,
                    onOpenAccessibilitySettings = viewModel::openAccessibilityBridgeSettings,
                    onOpenVirtualGamepadMode = viewModel::openControllerDeck,
                    onMountUsbDrive = { folderPickerLauncher.launch(null) },
                    onClearUsbCache = viewModel::clearUsbCache,
                    onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                    onOpenYoutube = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.YOUTUBE_URL, "YouTube") },
                    onBack = viewModel::navigateHome
                )

                ConsoleScreen.PLAYING_GAME -> NativeGamePlayerScreen(
                    snapshot = sceneSnapshot,
                    tvMirrorState = tvMirrorState,
                    onTouchDrag = viewModel::applyGameTouchDrag,
                    onTogglePause = viewModel::toggleGamePause,
                    onRestart = viewModel::restartActiveGame,
                    onOpenControllerDeck = viewModel::openControllerDeck,
                    onExit = { viewModel.exitActiveGameToXmb(keepControllerDeck = false) }
                )

                ConsoleScreen.PLAYING_CARTRIDGE -> RetroCartridgeScreen(
                    snapshot = sceneSnapshot,
                    tvMirrorState = tvMirrorState,
                    onToggleCrt = viewModel::toggleCartridgeCrt,
                    onSaveState = viewModel::saveCartridgeState,
                    onLoadState = viewModel::loadCartridgeState,
                    onReset = viewModel::resetCartridge,
                    onTogglePause = viewModel::toggleCartridgePause,
                    onOpenControllerDeck = viewModel::openControllerDeck,
                    onExit = { viewModel.exitActiveGameToXmb(keepControllerDeck = false) }
                )

                ConsoleScreen.PLAYING_PLAYSTATION -> {
                    val psSession = activePlayStationSession
                    if (psSession != null) {
                        PlayStationEmulatorScreen(
                            session = psSession,
                            potatoModeEnabled = settings.potatoModeEnabled,
                            tvMirrorState = tvMirrorState,
                            virtualPadLayout = settings.virtualPadLayout,
                            onUpdateVirtualPadLayout = viewModel::updateVirtualPadLayout,
                            onSwitchSystemCore = viewModel::switchPlayStationCore,
                            onPushTvGameFrame = viewModel::pushPlayStationTvFrame,
                            onClearTvGameFrame = viewModel::clearPlayStationTvFrame,
                            onNotify = viewModel::postNotification,
                            onExit = { viewModel.exitActiveGameToXmb(keepControllerDeck = false) }
                        )
                    }
                }

                ConsoleScreen.CONTROLLER_DECK -> TvControllerDeckScreen(
                    layout = settings.virtualPadLayout,
                    tvMirrorState = tvMirrorState,
                    activeSessionTitle = activeSessionTitle,
                    detectedSpadPackage = detectedSpadPkg,
                    onUpdateLayout = viewModel::updateVirtualPadLayout,
                    onSwitchToSpad = viewModel::launchSpadCompanionApp,
                    onReturnToHandheldView = viewModel::returnToHandheldViewport,
                    onNavigateHomeXmb = viewModel::navigateHome
                )

                ConsoleScreen.ABOUT_CREATOR -> AboutCreatorScreen(
                    onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                    onOpenYoutube = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.YOUTUBE_URL, "YouTube") },
                    onBack = viewModel::navigateHome
                )
            }

            // Optional Translucent Virtual DualShock 4 Overlay over XMB or Handheld Games
            if (settings.virtualPadLayout.visible &&
                activeScreen != ConsoleScreen.CONTROLLER_DECK &&
                activeScreen != ConsoleScreen.PLAYING_PLAYSTATION &&
                activeScreen != ConsoleScreen.SETTINGS &&
                activeScreen != ConsoleScreen.ABOUT_CREATOR
            ) {
                VirtualDualShockOverlay(
                    layout = settings.virtualPadLayout,
                    isFullScreenMode = false,
                    onUpdateLayout = viewModel::updateVirtualPadLayout,
                    onClose = viewModel::toggleVirtualPadOverlay
                )
            }
        }

        // Wireless S!pad Pairing QR Dialog
        if (showSpadDialog) {
            SpadPairingDialog(
                networkStatus = networkStatus,
                connectedPlayers = connectedPlayers,
                detectedSpadPackage = detectedSpadPkg,
                onLaunchSpadApp = viewModel::launchSpadCompanionApp,
                onOpenVirtualGamepad = viewModel::openControllerDeck,
                onDismiss = viewModel::closeSpadDialog
            )
        }

        // Wireless ConsoleS-Only TV Output Dialog
        if (showTvMirrorDialog) {
            TvMirrorDialog(
                tvMirrorState = tvMirrorState,
                localIp = networkStatus.localIp,
                potatoModeEnabled = settings.potatoModeEnabled,
                onStartWifiTvBroadcast = viewModel::startTvBroadcast,
                onStopWifiTvBroadcast = viewModel::stopTvBroadcast,
                onOpenControllerDeck = viewModel::openControllerDeck,
                onOpenCastSettings = viewModel::openNativeCastSettings,
                onDismiss = viewModel::closeTvMirrorDialog
            )
        }

        if (showSpadRequiredModal) {
            SpadRequiredModal(
                onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                onDismiss = viewModel::dismissSpadRequiredModal
            )
        }

        launchFeedback?.let { fb ->
            AlertDialog(
                onDismissRequest = viewModel::dismissLaunchFeedback,
                title = { Text(fb.title) },
                text = { Text(fb.message) },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissLaunchFeedback) {
                        Text("OK")
                    }
                }
            )
        }

        Ps4NotificationToast(
            notification = notification,
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(start = 18.dp, top = 56.dp)
        )
    }
}
