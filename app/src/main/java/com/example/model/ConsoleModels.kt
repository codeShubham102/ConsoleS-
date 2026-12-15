package com.example.model

import androidx.compose.ui.graphics.Color

enum class ConsolePlatform(val label: String, val shortCode: String, val folderHint: String) {
    ALL("All Games", "ALL", ""),
    ARCADE("ConsoleS Originals", "ORIG", "ORIGINALS"),
    CARTRIDGE("Retro Cartridges", "ROM", "ROMS"),
    SYSTEM("Console System", "SYS", "SYSTEM"),
    // Legacy compatibility enum values for existing caches/tests
    PS4("PS4", "PS4", "PS4"),
    PS3("PS3", "PS3", "PS3"),
    PS2("PS2", "PS2", "PS2"),
    PSP("PSP", "PSP", "PSP"),
    PS1("PS1", "PS1", "PS1"),
    STREAM("TV Cast", "TV", "TV")
}

enum class NativeGameId(val title: String, val tagline: String) {
    SPACE_SHOOTER("Space Retro Shooter", "60fps Starfighter Boss Waves • Rapid Fire"),
    NEON_PONG("Neon Pong", "60fps P1 vs CPU or P2 S!pad Multiplayer"),
    CYBER_DRIFT("Cyber Drift GT", "60fps Synthwave Highway Racer • Nitro Boost"),
    NOVA_BREAKER("Nova Breaker", "60fps Multi-Stage Neon Brick Breaker"),
    RETRO_ARENA("Retro Arena Blaster", "60fps Twin-Stick Top-Down Survival Shooter")
}

enum class TvOutputMode(val label: String) {
    HANDHELD("Handheld Mode"),
    HDMI_PRESENTATION("Wireless Smart View TV"),
    WIFI_BROADCAST("Wi-Fi Smart TV :8080"),
    DUAL_TV("Smart View + Wi-Fi TV")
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
        summary = "Full 720p60 Dedicated TV Broadcast + All Native Games & Retro VM"
    ),
    TIER_A(
        code = "TIER A",
        title = "Mid-High ARM64 Console Class",
        summary = "Smooth 60fps Native Console Pack + Dedicated TV Output Ready"
    ),
    TIER_B(
        code = "TIER B",
        title = "Standard Tablet / Phone Class",
        summary = "All Built-In Games 60fps + 480p Potato Mode TV Broadcast"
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
    BEST_VIA_STREAM("480p Fast TV Ready", false),
    NATIVE_60FPS("Built-In 60fps Native", false),
    IN_APP_VM("Built-In Retro VM", false)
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
    PLAYING_GAME,
    PLAYING_CARTRIDGE,
    PLAYING_PLAYSTATION,
    CONTROLLER_DECK,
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
    GAME_SPACE_SHOOTER,
    GAME_NEON_PONG,
    GAME_CYBER_DRIFT,
    GAME_NOVA_BREAKER,
    GAME_RETRO_ARENA,
    BUNDLED_CARTRIDGE,
    LOCAL_CARTRIDGE,
    LOCAL_PLAYSTATION_ROM,
    LOAD_PLAYSTATION_ROM_ACTION,
    LOAD_CARTRIDGE_ACTION,
    TV_OUTPUT_ACTION,
    ABOUT_CREATOR
}

data class GameTileItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val platform: ConsolePlatform,
    val kind: TileKind,
    val nativeGameId: NativeGameId? = null,
    val bundledCartridgeId: String? = null,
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
    val resolutionLabel: String = "720p60 Dedicated ConsoleS",
    val activeClients: Int = 0,
    val currentFps: Int = 0,
    val hdmiDisplayName: String? = null,
    val isHdmiPresentationActive: Boolean = false
) {
    val isAnyTvActive: Boolean
        get() = isRunning || isHdmiPresentationActive

    val mode: TvOutputMode
        get() = when {
            isHdmiPresentationActive && isRunning -> TvOutputMode.DUAL_TV
            isHdmiPresentationActive -> TvOutputMode.HDMI_PRESENTATION
            isRunning -> TvOutputMode.WIFI_BROADCAST
            else -> TvOutputMode.HANDHELD
        }
}

data class EmulatorLaunchFeedback(
    val title: String,
    val message: String,
    val suggestedPackage: String? = null,
    val isError: Boolean = false,
    val potatoConfigPath: String? = null
)
