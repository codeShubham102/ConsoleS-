package com.example.model

import androidx.compose.ui.graphics.Color

enum class ConsolePlatform(val label: String, val shortCode: String, val folderHint: String) {
    ALL("All Games", "ALL", ""),
    PS4("PS4", "PS4", "PS4"),
    PS3("PS3", "PS3", "PS3"),
    PS2("PS2", "PS2", "PS2"),
    PSP("PSP", "PSP", "PSP"),
    PS1("PS1", "PS1", "PS1"),
    ARCADE("ConsoleS Arcade", "ARC", "ARCADE"),
    STREAM("Wi-Fi Stream", "NET", "STREAM"),
    SYSTEM("System", "SYS", "SYSTEM")
}

enum class ConsoleThemeId(val displayName: String, val subtitle: String) {
    FLOW_BLUE("ConsoleS Flow Blue", "Signature PS4 sapphire silk waves"),
    ANNIVERSARY_GREY("20th Anniversary Grey", "Heritage titanium slate & silver"),
    MIDNIGHT_GOLD("Midnight Gold", "Obsidian lounge with brushed gold"),
    CYBERPUNK_CRIMSON("Cyberpunk Crimson", "Nocturnal crimson neon horizon")
}

enum class HardwareTier(
    val code: String,
    val title: String,
    val summary: String
) {
    TIER_S(
        code = "TIER S",
        title = "Flagship Snapdragon / High-End ARM64",
        summary = "Local PS1, PSP, PS2, PS3 & Lightweight PS4 ready"
    ),
    TIER_A(
        code = "TIER A",
        title = "Mid-High ARM64 Console Class",
        summary = "Full-speed PS1/PSP/PS2 + Potato Mode PS3"
    ),
    TIER_B(
        code = "TIER B",
        title = "Standard Tablet / Phone Class",
        summary = "Full-speed PS1/PSP + Potato Mode / Wi-Fi Stream for PS3/PS4"
    )
}

data class HardwareProfile(
    val socModel: String = "ARM64 SoC",
    val hardwareBoard: String = "Android",
    val cpuCores: Int = 8,
    val totalRamMb: Int = 6144,
    val availableRamMb: Int = 2048,
    val vulkanVersionLabel: String = "Vulkan 1.1",
    val hasVulkan: Boolean = true,
    val tier: HardwareTier = HardwareTier.TIER_A,
    val estimatedPotatoFpsBoost: Int = 18
)

enum class PerformanceAdvice(val badgeText: String, val isWarning: Boolean = false) {
    FPS_60_READY("60fps Ready", false),
    TURN_ON_POTATO("Turn On Potato Mode for Best FPS", true),
    POTATO_BOOSTED("Potato Mode Active • +FPS", false),
    BEST_VIA_STREAM("Best via Wi-Fi Stream", true),
    NATIVE_60FPS("Native 60fps Canvas", false)
}

enum class BootStage {
    STAGE_1_COLD_BOOT,
    STAGE_2_SYSTEM_NOTICE,
    STAGE_3_PROFILE_LOGIN,
    HOME_READY
}

enum class ConsoleScreen {
    HOME_XMB,
    SETTINGS,
    SPACE_SHOOTER,
    NEON_PONG,
    VIRTUAL_GAMEPAD_MODE,
    ABOUT_CREATOR
}

data class UserProfile(
    val id: String,
    val name: String,
    val roleLabel: String,
    val accentHex: Long,
    val isGuest: Boolean = false
)

enum class TileKind {
    MINI_GAME_SPACE_SHOOTER,
    MINI_GAME_NEON_PONG,
    LOCAL_ROM,
    WIFI_STREAM_CHIAKI,
    WIFI_STREAM_REMOTE_PLAY,
    WIFI_STREAM_MOONLIGHT,
    USB_MOUNT_ACTION,
    ABOUT_CREATOR
}

data class GameTileItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val platform: ConsolePlatform,
    val kind: TileKind,
    val uriString: String? = null,
    val fileExtension: String? = null,
    val sizeBytes: Long = 0L,
    val folderName: String? = null,
    val lastPlayedMs: Long = 0L,
    val targetPackage: String? = null
)

enum class SpadPlayerSlot(val slotNumber: Int, val label: String, val lightBarColor: Color) {
    P1(1, "P1", Color(0xFF00A8FF)),
    P2(2, "P2", Color(0xFFFF3B5C)),
    P3(3, "P3", Color(0xFF22E584)),
    P4(4, "P4", Color(0xFFFF5EC4))
}

data class SpadControllerState(
    val slot: SpadPlayerSlot,
    val deviceName: String,
    val remoteAddress: String,
    val transport: String,
    val lastSeenMs: Long,
    val buttonsMask: Int = 0,
    val lx: Float = 0f,
    val ly: Float = 0f,
    val rx: Float = 0f,
    val ry: Float = 0f,
    val l2: Float = 0f,
    val r2: Float = 0f
)

object SpadButtonBit {
    const val CROSS = 1 shl 0
    const val CIRCLE = 1 shl 1
    const val SQUARE = 1 shl 2
    const val TRIANGLE = 1 shl 3
    const val DPAD_UP = 1 shl 4
    const val DPAD_DOWN = 1 shl 5
    const val DPAD_LEFT = 1 shl 6
    const val DPAD_RIGHT = 1 shl 7
    const val L1 = 1 shl 8
    const val R1 = 1 shl 9
    const val OPTIONS = 1 shl 10
    const val SHARE = 1 shl 11
    const val PS_HOME = 1 shl 12
    const val L2 = 1 shl 13
    const val R2 = 1 shl 14
    const val L3 = 1 shl 15
    const val R3 = 1 shl 16
}

data class SpadButtonMapping(
    val crossAction: String = "Confirm / Launch / Fire",
    val circleAction: String = "Back / Cancel / Shield",
    val squareAction: String = "Options / Quick Menu",
    val triangleAction: String = "Toggle Potato Mode",
    val l1Action: String = "Previous Platform Tab",
    val r1Action: String = "Next Platform Tab",
    val swappedCrossCircle: Boolean = false
)

data class VirtualPadLayout(
    val visible: Boolean = false,
    val opacity: Float = 0.72f,
    val scale: Float = 1.0f,
    val dpadOffsetX: Float = 0f,
    val dpadOffsetY: Float = 0f,
    val faceOffsetX: Float = 0f,
    val faceOffsetY: Float = 0f
)

data class ConsoleSettings(
    val potatoModeEnabled: Boolean = false,
    val autoStreamHeavyInPotato: Boolean = true,
    val themeId: ConsoleThemeId = ConsoleThemeId.FLOW_BLUE,
    val darkModeEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val soundVolume: Float = 0.85f,
    val autoLoginProfileId: String = "",
    val spadPackageOverride: String = "",
    val autoLaunchLocalSpadOnCast: Boolean = false,
    val swappedCrossCircle: Boolean = false,
    val virtualPadLayout: VirtualPadLayout = VirtualPadLayout(),
    val mountedUsbUris: List<String> = emptyList(),
    val lastUsbVolumeLabel: String = ""
)

data class SystemNotification(
    val id: Long = System.currentTimeMillis(),
    val title: String,
    val subtitle: String,
    val accentHex: Long = 0xFF00A8FF
)

data class TvMirrorState(
    val isRunning: Boolean = false,
    val streamUrl: String = "",
    val resolutionLabel: String = "720p Standard",
    val activeClients: Int = 0,
    val currentFps: Int = 0,
    val isMediaProjectionActive: Boolean = false
)

data class EmulatorLaunchFeedback(
    val title: String,
    val message: String,
    val suggestedPackage: String? = null,
    val isError: Boolean = false,
    val potatoConfigPath: String? = null
)
