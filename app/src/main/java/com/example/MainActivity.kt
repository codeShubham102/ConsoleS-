package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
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
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.audio.ConsoleSoundEngine
import com.example.input.ControllerInputBus
import com.example.model.BootStage
import com.example.model.ConsoleScreen
import com.example.network.TvMirrorForegroundService
import com.example.system.PotatoModeOptimizer
import com.example.ui.boot.ConsoleBootFlow
import com.example.ui.components.FlowWaveBackground
import com.example.ui.components.Ps4NotificationToast
import com.example.ui.gamepad.VirtualDualShockOverlay
import com.example.ui.games.NeonPongScreen
import com.example.ui.games.SpaceRetroShooterScreen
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersiveConsoleBars()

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
    val installedEmulators by viewModel.installedEmulators.collectAsState()

    // SAF USB OTG Drive / ROM Folder Picker
    val usbPickerLauncher = rememberLauncherForActivityResult(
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

    // MediaProjection Launcher for Full-Screen Wi-Fi Smart TV Mirroring (port 8080)
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            val svcIntent = Intent(activity, TvMirrorForegroundService::class.java).apply {
                action = TvMirrorForegroundService.ACTION_START
                putExtra(TvMirrorForegroundService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(TvMirrorForegroundService.EXTRA_PROJECTION_DATA, result.data)
                putExtra(TvMirrorForegroundService.EXTRA_POTATO_MODE, settings.potatoModeEnabled)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activity.startForegroundService(svcIntent)
            } else {
                activity.startService(svcIntent)
            }
            viewModel.soundEngine.play(ConsoleSoundEngine.SoundCue.SYSTEM_NOTIFICATION)
            viewModel.postNotification(
                title = "Smart TV Mirroring LIVE",
                subtitle = "Open http://${networkStatus.localIp}:8080 on your Smart TV browser"
            )
        } else {
            viewModel.postNotification(
                title = "Screen Capture Cancelled",
                subtitle = "Grant capture permission or tap Smart View / Cast",
                accentHex = 0xFFFFB830
            )
        }
    }

    // Android 13+ POST_NOTIFICATIONS permission launcher for Foreground Service notification
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        val mpm = activity.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
    }

    fun startFullScreenTvMirror() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            val mpm = activity.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mpm.createScreenCaptureIntent())
        }
    }

    fun stopTvMirror() {
        val stopIntent = Intent(activity, TvMirrorForegroundService::class.java).apply {
            action = TvMirrorForegroundService.ACTION_STOP
        }
        activity.startService(stopIntent)
        viewModel.postNotification("Smart TV Stream Stopped", "Port 8080 server closed")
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
            // Persistent PS4 Flow Wave background (auto-frozen in Potato Mode)
            if (activeScreen != ConsoleScreen.SPACE_SHOOTER && activeScreen != ConsoleScreen.NEON_PONG) {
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
                        viewModel.launchTile(item, onRequestMountUsb = { usbPickerLauncher.launch(null) })
                    },
                    onTogglePotatoMode = viewModel::togglePotatoMode,
                    onToggleDarkMode = viewModel::toggleDarkMode,
                    onToggleSound = viewModel::toggleSound,
                    onToggleVirtualPad = viewModel::toggleVirtualPadOverlay,
                    onOpenSpadSheet = viewModel::openSpadDialog,
                    onOpenTvMirrorSheet = viewModel::openTvMirrorDialog,
                    onOpenSettings = viewModel::openSettings,
                    onMountUsbDrive = { usbPickerLauncher.launch(null) },
                    onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                    onOpenYoutube = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.YOUTUBE_URL, "YouTube") }
                )

                ConsoleScreen.SETTINGS -> ConsoleSettingsScreen(
                    settings = settings,
                    hardwareProfile = hardwareProfile,
                    availableRamMb = availableRamMb,
                    installedEmulators = installedEmulators,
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
                    onOpenVirtualGamepadMode = viewModel::openFullScreenVirtualGamepad,
                    onMountUsbDrive = { usbPickerLauncher.launch(null) },
                    onClearUsbCache = viewModel::clearUsbCache,
                    onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                    onOpenYoutube = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.YOUTUBE_URL, "YouTube") },
                    onBack = viewModel::navigateHome
                )

                ConsoleScreen.SPACE_SHOOTER -> SpaceRetroShooterScreen(
                    soundEngine = viewModel.soundEngine,
                    onExit = viewModel::navigateHome
                )

                ConsoleScreen.NEON_PONG -> NeonPongScreen(
                    soundEngine = viewModel.soundEngine,
                    onExit = viewModel::navigateHome
                )

                ConsoleScreen.VIRTUAL_GAMEPAD_MODE -> VirtualDualShockOverlay(
                    layout = settings.virtualPadLayout.copy(visible = true),
                    isFullScreenMode = true,
                    onUpdateLayout = viewModel::updateVirtualPadLayout,
                    onClose = viewModel::navigateHome
                )

                ConsoleScreen.ABOUT_CREATOR -> AboutCreatorScreen(
                    onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                    onOpenYoutube = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.YOUTUBE_URL, "YouTube") },
                    onBack = viewModel::navigateHome
                )
            }

            // Optional Translucent Virtual DualShock 4 Overlay over XMB or Mini-Games
            if (settings.virtualPadLayout.visible && activeScreen != ConsoleScreen.VIRTUAL_GAMEPAD_MODE && activeScreen != ConsoleScreen.SETTINGS) {
                VirtualDualShockOverlay(
                    layout = settings.virtualPadLayout,
                    isFullScreenMode = false,
                    onUpdateLayout = viewModel::updateVirtualPadLayout,
                    onClose = viewModel::toggleVirtualPadOverlay
                )
            }
        }

        // S!pad Pairing QR Dialog
        if (showSpadDialog) {
            SpadPairingDialog(
                networkStatus = networkStatus,
                connectedPlayers = connectedPlayers,
                detectedSpadPackage = detectedSpadPkg,
                onLaunchSpadApp = viewModel::launchSpadCompanionApp,
                onOpenVirtualGamepad = viewModel::openFullScreenVirtualGamepad,
                onDismiss = viewModel::closeSpadDialog
            )
        }

        // Wi-Fi Smart TV Mirroring Dialog
        if (showTvMirrorDialog) {
            TvMirrorDialog(
                tvMirrorState = tvMirrorState,
                localIp = networkStatus.localIp,
                potatoModeEnabled = settings.potatoModeEnabled,
                onStartFullScreenMirror = ::startFullScreenTvMirror,
                onStopMirror = ::stopTvMirror,
                onOpenCastSettings = viewModel::openNativeCastSettings,
                onDismiss = viewModel::closeTvMirrorDialog
            )
        }

        // Dark PS4-style S!pad Required Modal when toggling Dual-Screen TV Mode without S!pad installed
        if (showSpadRequiredModal) {
            SpadRequiredModal(
                onOpenGithub = { viewModel.openExternalUrlWithFallback(ConsoleSViewModel.GITHUB_URL, "GitHub") },
                onDismiss = viewModel::dismissSpadRequiredModal
            )
        }

        // Emulator / S!pad Helpful Feedback Dialog (when an external package isn't installed)
        launchFeedback?.let { fb ->
            AlertDialog(
                onDismissRequest = viewModel::dismissLaunchFeedback,
                title = { Text(fb.title) },
                text = {
                    Text(
                        buildString {
                            append(fb.message)
                            if (fb.potatoConfigPath != null) {
                                append("\n\nPotato Mode profile exported to:\n${fb.potatoConfigPath}")
                            }
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissLaunchFeedback) {
                        Text("OK")
                    }
                }
            )
        }

        // Iconic PS4 Slide-In Top-Left System Notification Banner
        Ps4NotificationToast(
            notification = notification,
            modifier = Modifier
                .align(Alignment.TopStart)
                .safeDrawingPadding()
                .padding(start = 18.dp, top = 56.dp)
        )
    }
}
