package com.example.ui.games

import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.KeyEvent
import android.view.PixelCopy
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Gamepad
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.PlayStationCoreCatalog
import com.example.engine.PlayStationSystem
import com.example.input.ConsoleInputAction
import com.example.input.ControllerInputBus
import com.example.model.SpadButtonBit
import com.example.model.TvMirrorState
import com.example.model.VirtualPadLayout
import com.example.ui.gamepad.VirtualDualShockOverlay
import com.example.ui.theme.LocalConsolePalette
import com.example.ui.theme.MonoFontFamily
import com.swordfish.libretrodroid.GLRetroView
import com.swordfish.libretrodroid.GLRetroViewData
import com.swordfish.libretrodroid.ShaderConfig
import com.swordfish.libretrodroid.VirtualFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File

data class PlayStationSession(
    val gameId: String,
    val title: String,
    val fileName: String,
    val uriString: String,
    val system: PlayStationSystem
)

/**
 * Full-Screen Native OpenGL PlayStation Emulator Screen powered by LibretroDroid (GPLv3).
 *
 * Runs real PSP (PPSSPP / hrydgard/ppsspp), PS1 (PCSX-ReARMed), and PS2 (Play!) games
 * directly INSIDE ConsoleS with:
 * - Zero external app dependencies
 * - Zero-copy large ISO loading via Android ParcelFileDescriptor + VirtualFile
 * - Full DualShock 4 Touch Overlay + Wireless S!pad (P1-P4) + Bluetooth Controller routing
 * - Instant Save States, Load States, Shader switching (Default / Sharp / CRT), and Core switching
 * - Live PixelCopy surface capture feeding ONLY the PlayStation game to Wireless TV (:8080 & Smart View)
 */
@Composable
fun PlayStationEmulatorScreen(
    session: PlayStationSession,
    potatoModeEnabled: Boolean,
    tvMirrorState: TvMirrorState,
    virtualPadLayout: VirtualPadLayout,
    onUpdateVirtualPadLayout: (VirtualPadLayout) -> Unit,
    onSwitchSystemCore: (PlayStationSystem) -> Unit,
    onPushTvGameFrame: (Bitmap) -> Unit,
    onClearTvGameFrame: () -> Unit,
    onNotify: (String, String, Long) -> Unit,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = LocalConsolePalette.current

    val corePath = remember(session.system) {
        PlayStationCoreCatalog.findInstalledCorePath(context, session.system)
    }

    var shaderIndex by remember { mutableIntStateOf(0) } // 0 = Default, 1 = Sharp, 2 = CRT
    var showTouchPad by remember { mutableStateOf(true) }
    var retroErrorText by remember(session.gameId, session.system) { mutableStateOf<String?>(null) }
    var retroViewRef by remember(session.gameId, session.system) { mutableStateOf<GLRetroView?>(null) }
    var openPfd by remember(session.gameId, session.system) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var hasSaveState by remember(session.gameId, session.system) {
        mutableStateOf(PlayStationCoreCatalog.saveStateFileFor(context, session.gameId, session.system).exists())
    }

    // Close ParcelFileDescriptor & clear TV live surface frame on exit or core switch
    DisposableEffect(session.gameId, session.system) {
        onDispose {
            onClearTvGameFrame()
            retroViewRef?.let { view ->
                runCatching {
                    val sram = view.serializeSRAM()
                    if (sram.isNotEmpty()) {
                        PlayStationCoreCatalog.sramFileFor(context, session.gameId, session.system).writeBytes(sram)
                    }
                }
                runCatching { lifecycleOwner.lifecycle.removeObserver(view) }
                runCatching { view.onDestroy() }
            }
            retroViewRef = null
            runCatching { openPfd?.close() }
            openPfd = null
        }
    }

    // Route ALL DualShock 4 Touch Overlay, Wireless S!pad (P1-P4), and Hardware Controller inputs to GLRetroView
    LaunchedEffect(retroViewRef) {
        val view = retroViewRef ?: return@LaunchedEffect
        val prevMaskByPort = IntArray(4)

        ControllerInputBus.actions.collect { action ->
            if (action is ConsoleInputAction.LiveAxis) {
                val port = (action.slot.slotNumber - 1).coerceIn(0, 3)
                val prevMask = prevMaskByPort[port]
                val newMask = action.buttonsMask
                val changed = prevMask xor newMask
                if (changed != 0) {
                    prevMaskByPort[port] = newMask
                    for ((bit, keyCode) in DUALSHOCK_TO_LIBRETRO_KEYS) {
                        if ((changed and bit) != 0) {
                            val pressed = (newMask and bit) != 0
                            val keyAction = if (pressed) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP
                            view.sendKeyEvent(keyAction, keyCode, port)
                        }
                    }
                }
                view.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_LEFT, action.lx, action.ly, port)
                view.sendMotionEvent(GLRetroView.MOTION_SOURCE_ANALOG_RIGHT, action.rx, action.ry, port)
            }
        }
    }

    // Collect native GLRetroView errors for friendly on-screen feedback
    LaunchedEffect(retroViewRef) {
        val view = retroViewRef ?: return@LaunchedEffect
        view.getGLRetroErrors().collect { errorCode ->
            retroErrorText = when (errorCode) {
                GLRetroView.ERROR_LOAD_LIBRARY -> "Unable to load ${session.system.coreDisplayName} native library."
                GLRetroView.ERROR_LOAD_GAME -> "Core could not read ${session.fileName}. Try switching system core (PSP / PS1 / PS2) below."
                GLRetroView.ERROR_GL_NOT_COMPATIBLE -> "OpenGL ES 3.0 graphics context required for ${session.system.shortCode}."
                else -> "PlayStation core reported error #$errorCode."
            }
        }
    }

    // Dedicated Wireless TV-Only Frame Capture via PixelCopy (ZERO MediaProjection permissions, ZERO phone UI on TV!)
    LaunchedEffect(retroViewRef, tvMirrorState.isAnyTvActive, potatoModeEnabled) {
        val view = retroViewRef
        if (view == null || !tvMirrorState.isAnyTvActive || Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            onClearTvGameFrame()
            return@LaunchedEffect
        }
        val copyThread = HandlerThread("ConsoleS-TvPixelCopy").apply { start() }
        val copyHandler = Handler(copyThread.looper)
        val capW = if (potatoModeEnabled) 640 else 960
        val capH = if (potatoModeEnabled) 360 else 540
        var captureBmp: Bitmap? = null

        try {
            while (isActive) {
                if (view.width > 0 && view.height > 0 && view.holder.surface?.isValid == true) {
                    val bmp = captureBmp ?: Bitmap.createBitmap(capW, capH, Bitmap.Config.ARGB_8888).also {
                        captureBmp = it
                    }
                    runCatching {
                        PixelCopy.request(view, bmp, { result ->
                            if (result == PixelCopy.SUCCESS) {
                                onPushTvGameFrame(bmp)
                            }
                        }, copyHandler)
                    }
                }
                delay(if (potatoModeEnabled) 45L else 36L)
            }
        } finally {
            onClearTvGameFrame()
            copyThread.quitSafely()
            captureBmp?.recycle()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("playstation_emulator_screen")
    ) {
        if (corePath == null) {
            MissingCoreCard(
                session = session,
                onSwitchSystemCore = onSwitchSystemCore,
                onExit = onExit
            )
        } else {
            // Real OpenGL PlayStation Surface (PPSSPP / PCSX-ReARMed / Play!)
            AndroidView(
                factory = { ctx ->
                    val systemDir = PlayStationCoreCatalog.ensureSystemDir(ctx)
                    val savesDir = PlayStationCoreCatalog.ensureSavesDir(ctx)
                    val sramFile = PlayStationCoreCatalog.sramFileFor(ctx, session.gameId, session.system)

                    val data = GLRetroViewData(ctx).apply {
                        coreFilePath = corePath
                        systemDirectory = systemDir.absolutePath
                        savesDirectory = savesDir.absolutePath
                        variables = PlayStationCoreCatalog.buildCoreVariables(session.system, potatoModeEnabled)
                        shader = ShaderConfig.Default
                        rumbleEventsEnabled = true
                        preferLowLatencyAudio = true
                        if (sramFile.exists()) {
                            runCatching { saveRAMState = sramFile.readBytes() }
                        }

                        val uri = Uri.parse(session.uriString)
                        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                            gameFilePath = uri.path
                        } else if (File(session.uriString).exists()) {
                            gameFilePath = session.uriString
                        } else {
                            // Zero-copy SAF ParcelFileDescriptor VirtualFile for large PSP / PS1 / PS2 ISOs
                            val pfd = runCatching {
                                ctx.contentResolver.openFileDescriptor(uri, "r")
                            }.onFailure { err ->
                                Log.e(TAG, "Unable to open ROM URI ${session.uriString}: ${err.message}")
                                retroErrorText = "Cannot read ${session.fileName}. Re-select the game file from storage."
                            }.getOrNull()

                            if (pfd != null) {
                                openPfd = pfd
                                gameVirtualFiles = listOf(VirtualFile(session.fileName, pfd))
                            }
                        }
                    }

                    GLRetroView(ctx, data).also { view ->
                        retroViewRef = view
                        lifecycleOwner.lifecycle.addObserver(view)
                        view.onCreate(lifecycleOwner)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // Optional Built-In Translucent DualShock 4 Touch Controls over the PlayStation Viewport
            if (showTouchPad) {
                VirtualDualShockOverlay(
                    layout = virtualPadLayout.copy(visible = true),
                    isFullScreenMode = false,
                    onUpdateLayout = onUpdateVirtualPadLayout,
                    onClose = { showTouchPad = false }
                )
            }

            // Compact Top Header showing active core + wireless TV badge
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .safeDrawingPadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xB8050D22))
                        .border(1.dp, palette.accent.copy(alpha = 0.6f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = session.system.shortCode,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = palette.accent
                    )
                    Text(
                        text = session.title,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White
                    )
                    if (tvMirrorState.isAnyTvActive) {
                        Icon(
                            imageVector = Icons.Default.Tv,
                            contentDescription = "TV Output Live",
                            tint = palette.successMint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "TV ONLY LIVE",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = MonoFontFamily,
                            color = palette.successMint
                        )
                    }
                }

                // Compact quick controls pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xB8050D22))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val view = retroViewRef ?: return@OutlinedButton
                            runCatching {
                                val bytes = view.serializeState()
                                if (bytes.isNotEmpty()) {
                                    PlayStationCoreCatalog.saveStateFileFor(context, session.gameId, session.system)
                                        .writeBytes(bytes)
                                    hasSaveState = true
                                    onNotify("State Saved", "${session.system.shortCode} slot saved for ${session.title}", 0xFF2EE59D)
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_save_state_button")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = "Save State", tint = palette.accent, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Save", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }

                    OutlinedButton(
                        onClick = {
                            val view = retroViewRef ?: return@OutlinedButton
                            val stateFile = PlayStationCoreCatalog.saveStateFileFor(context, session.gameId, session.system)
                            if (stateFile.exists()) {
                                runCatching {
                                    view.unserializeState(stateFile.readBytes())
                                    onNotify("State Loaded", "Resumed ${session.title}", 0xFF00A8FF)
                                }
                            }
                        },
                        enabled = hasSaveState,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_load_state_button")
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = "Load State", tint = palette.successMint, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("Load", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }

                    OutlinedButton(
                        onClick = {
                            shaderIndex = (shaderIndex + 1) % 3
                            retroViewRef?.shader = when (shaderIndex) {
                                1 -> ShaderConfig.Sharp
                                2 -> ShaderConfig.CRT
                                else -> ShaderConfig.Default
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_shader_button")
                    ) {
                        Text(
                            text = when (shaderIndex) {
                                1 -> "Sharp"
                                2 -> "CRT"
                                else -> "Smooth"
                            },
                            color = palette.potatoLime,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    OutlinedButton(
                        onClick = { showTouchPad = !showTouchPad },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_pad_toggle_button")
                    ) {
                        Icon(
                            Icons.Default.Gamepad,
                            contentDescription = "Toggle DualShock Pad",
                            tint = if (showTouchPad) palette.accent else Color.White.copy(alpha = 0.6f),
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            val nextCore = when (session.system) {
                                PlayStationSystem.PSP -> PlayStationSystem.PS1
                                PlayStationSystem.PS1 -> PlayStationSystem.PS2
                                PlayStationSystem.PS2 -> PlayStationSystem.PSP
                            }
                            onSwitchSystemCore(nextCore)
                        },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_core_switch_button")
                    ) {
                        Text("Core: ${session.system.shortCode}", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }

                    OutlinedButton(
                        onClick = { retroViewRef?.reset() },
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_reset_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset Console", tint = Color.White, modifier = Modifier.size(14.dp))
                    }

                    OutlinedButton(
                        onClick = onExit,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.testTag("ps_exit_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Exit to XMB", tint = palette.dangerCoral, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        Text("XMB", color = palette.dangerCoral, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }

            // Runtime core error banner if ROM failed to open
            retroErrorText?.let { err ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xEB08132B))
                        .border(1.5.dp, palette.dangerCoral, RoundedCornerShape(18.dp))
                        .padding(20.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${session.system.coreDisplayName} Error",
                            style = MaterialTheme.typography.titleMedium,
                            color = palette.dangerCoral,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = onExit) {
                                Text("Return to XMB")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingCoreCard(
    session: PlayStationSession,
    onSwitchSystemCore: (PlayStationSystem) -> Unit,
    onExit: () -> Unit
) {
    val palette = LocalConsolePalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF040916))
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(palette.glassSurfaceElevated)
                .border(1.5.dp, palette.accent.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Memory,
                contentDescription = "Native Core Status",
                tint = palette.accent,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "${session.system.coreDisplayName} Not Bundled in Preview Build",
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = "ConsoleS is wired to run ${session.title} (${session.system.shortCode}) natively inside the app using ${session.system.coreLibFileName}. Install the GitHub Releases APK (built by GitHub Actions with PPSSPP, PCSX-ReARMed, and Play! native cores baked inside) to boot ${session.system.shortCode} ISOs directly.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PlayStationSystem.entries.forEach { sys ->
                    OutlinedButton(
                        onClick = { onSwitchSystemCore(sys) },
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text("Try ${sys.shortCode}", color = Color.White)
                    }
                }
                Button(
                    onClick = onExit,
                    colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF021022)),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text("Back to XMB", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private const val TAG = "PlayStationEmulator"

private val DUALSHOCK_TO_LIBRETRO_KEYS: List<Pair<Int, Int>> = listOf(
    SpadButtonBit.CROSS to KeyEvent.KEYCODE_BUTTON_A,
    SpadButtonBit.CIRCLE to KeyEvent.KEYCODE_BUTTON_B,
    SpadButtonBit.SQUARE to KeyEvent.KEYCODE_BUTTON_X,
    SpadButtonBit.TRIANGLE to KeyEvent.KEYCODE_BUTTON_Y,
    SpadButtonBit.DPAD_UP to KeyEvent.KEYCODE_DPAD_UP,
    SpadButtonBit.DPAD_DOWN to KeyEvent.KEYCODE_DPAD_DOWN,
    SpadButtonBit.DPAD_LEFT to KeyEvent.KEYCODE_DPAD_LEFT,
    SpadButtonBit.DPAD_RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
    SpadButtonBit.L1 to KeyEvent.KEYCODE_BUTTON_L1,
    SpadButtonBit.R1 to KeyEvent.KEYCODE_BUTTON_R1,
    SpadButtonBit.L2 to KeyEvent.KEYCODE_BUTTON_L2,
    SpadButtonBit.R2 to KeyEvent.KEYCODE_BUTTON_R2,
    SpadButtonBit.L3 to KeyEvent.KEYCODE_BUTTON_THUMBL,
    SpadButtonBit.R3 to KeyEvent.KEYCODE_BUTTON_THUMBR,
    SpadButtonBit.OPTIONS to KeyEvent.KEYCODE_BUTTON_START,
    SpadButtonBit.SHARE to KeyEvent.KEYCODE_BUTTON_SELECT
)
