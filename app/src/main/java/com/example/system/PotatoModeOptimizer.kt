package com.example.system

import android.app.Activity
import android.app.GameManager
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.model.ConsolePlatform
import java.io.File

/**
 * Coordinates Potato Mode performance optimization:
 * 1. Exports ultra-low-resolution & shader-stripped emulator configs (aPS3e/RPCSX, NetherSX2, PPSSPP)
 * 2. Applies Android Sustained Performance Mode & GameManager performance telemetry
 * 3. Releases cached memory and nudges GC to free contiguous RAM before launching heavy games
 */
object PotatoModeOptimizer {

    data class OptimizationReport(
        val configFilePath: String?,
        val gameModeLabel: String,
        val freedRamHintMb: Int
    )

    fun applyWindowPerformanceLock(activity: Activity?, enabled: Boolean): String {
        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            runCatching {
                activity.window?.setSustainedPerformanceMode(enabled)
            }.onFailure {
                Log.w(TAG, "SustainedPerformanceMode not supported on this device: ${it.message}")
            }
        }

        if (activity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val gm = activity.getSystemService(GameManager::class.java)
            val mode = runCatching { gm?.gameMode }.getOrNull()
            return when (mode) {
                GameManager.GAME_MODE_PERFORMANCE -> "GameMode: PERFORMANCE"
                GameManager.GAME_MODE_BATTERY -> "GameMode: BATTERY"
                GameManager.GAME_MODE_STANDARD -> if (enabled) "Sustained Perf Lock ON" else "GameMode: STANDARD"
                else -> if (enabled) "Sustained Perf Lock ON" else "Standard Mode"
            }
        }
        return if (enabled) "Sustained Perf Lock ON" else "Standard Mode"
    }

    fun purgeUiMemoryForGameplay(context: Context): Int {
        val before = HardwareProfiler.readAvailableRamMb(context)
        Runtime.getRuntime().gc()
        System.gc()
        val after = HardwareProfiler.readAvailableRamMb(context)
        return (after - before).coerceAtLeast(0)
    }

    fun exportUltraLowConfig(context: Context, platform: ConsolePlatform): File? {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "potato_profiles")
        if (!dir.exists()) dir.mkdirs()

        return runCatching {
            when (platform) {
                ConsolePlatform.PS3 -> {
                    val file = File(dir, "consoles_ps3_potato_profile.yml")
                    file.writeText(
                        """
                        # ConsoleS Potato Mode — Ultra-Low-End PS3 Profile (aPS3e / RPCSX)
                        Video:
                          Renderer: Vulkan
                          Resolution Scale: 50
                          Resolution: 640x360
                          Anisotropic Filter Override: 0
                          Anti-Aliasing: Disabled
                          VSync: false
                          Async Shader Compiler: true
                          Disable Vertex Cache: false
                          Frame limit: 30
                          Shader Mode: Async Shader Recompiler
                          Strict Rendering Mode: false
                        Core:
                          SPU Loop Detection: true
                          SPU Block Size: Safe
                          Preferred SPU Threads: 2
                          Lower SPU thread priority: true
                        """.trimIndent()
                    )
                    file
                }

                ConsolePlatform.PS2 -> {
                    val file = File(dir, "consoles_ps2_potato_profile.ini")
                    file.writeText(
                        """
                        # ConsoleS Potato Mode — Ultra-Low-End PS2 Profile (NetherSX2 / AetherSX2)
                        [EmuCore/GS]
                        upscale_multiplier = 0.5
                        Renderer = 14
                        vsync = false
                        MaxAnisotropy = 0
                        fxaa = false
                        ShadeBoost = false
                        SkipDuplicateFrames = true
                        HardwareDownloadMode = 3
                        [EmuCore/Speedhacks]
                        EECycleRate = -1
                        EECycleSkip = 1
                        vuThread = true
                        """.trimIndent()
                    )
                    file
                }

                ConsolePlatform.PSP -> {
                    val file = File(dir, "consoles_psp_potato_profile.ini")
                    file.writeText(
                        """
                        # ConsoleS Potato Mode — PSP Fast Profile (PPSSPP)
                        [Graphics]
                        InternalResolution = 1
                        FrameSkip = 1
                        FrameSkipType = 0
                        AutoFrameSkip = True
                        DisableSlowFramebufEffects = True
                        AnisotropyLevel = 0
                        TextureFiltering = 1
                        VSyncInterval = False
                        """.trimIndent()
                    )
                    file
                }

                else -> null
            }
        }.getOrNull()
    }

    private const val TAG = "PotatoModeOptimizer"
}
