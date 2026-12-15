package com.example.system

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.FeatureInfo
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import com.example.model.ConsolePlatform
import com.example.model.GameTileItem
import com.example.model.HardwareProfile
import com.example.model.HardwareTier
import com.example.model.PerformanceAdvice
import com.example.model.TileKind

object HardwareProfiler {

    fun inspect(context: Context): HardwareProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1024)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(256)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.takeIf { it.isNotBlank() && it != Build.UNKNOWN } ?: Build.HARDWARE
        } else {
            Build.HARDWARE
        }
        val board = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

        val vulkanInfo = detectVulkanInfo(context.packageManager)
        val tier = classifyTier(socModel, totalRamMb, cpuCores, vulkanInfo.first)
        val estimatedBoost = when (tier) {
            HardwareTier.TIER_S -> 14
            HardwareTier.TIER_A -> 22
            HardwareTier.TIER_B -> 28
        }

        return HardwareProfile(
            socModel = socModel,
            hardwareBoard = board,
            cpuCores = cpuCores,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            vulkanVersionLabel = vulkanInfo.second,
            hasVulkan = vulkanInfo.first,
            tier = tier,
            estimatedPotatoFpsBoost = estimatedBoost
        )
    }

    fun readAvailableRamMb(context: Context): Int {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(128)
    }

    fun readBatteryPercent(context: Context): Int {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        return if (level >= 0 && scale > 0) ((level * 100) / scale).coerceIn(0, 100) else 100
    }

    fun adviceFor(
        item: GameTileItem,
        profile: HardwareProfile,
        potatoModeEnabled: Boolean
    ): PerformanceAdvice {
        return when (item.kind) {
            TileKind.MINI_GAME_SPACE_SHOOTER, TileKind.MINI_GAME_NEON_PONG -> PerformanceAdvice.NATIVE_60FPS
            TileKind.WIFI_STREAM_CHIAKI, TileKind.WIFI_STREAM_REMOTE_PLAY, TileKind.WIFI_STREAM_MOONLIGHT ->
                PerformanceAdvice.FPS_60_READY
            TileKind.USB_MOUNT_ACTION, TileKind.ABOUT_CREATOR -> PerformanceAdvice.FPS_60_READY
            TileKind.LOCAL_ROM -> when (item.platform) {
                ConsolePlatform.PS1, ConsolePlatform.PSP -> PerformanceAdvice.FPS_60_READY
                ConsolePlatform.PS2 -> when (profile.tier) {
                    HardwareTier.TIER_S -> PerformanceAdvice.FPS_60_READY
                    HardwareTier.TIER_A -> if (potatoModeEnabled) PerformanceAdvice.POTATO_BOOSTED else PerformanceAdvice.FPS_60_READY
                    HardwareTier.TIER_B -> if (potatoModeEnabled) PerformanceAdvice.POTATO_BOOSTED else PerformanceAdvice.TURN_ON_POTATO
                }
                ConsolePlatform.PS3 -> when (profile.tier) {
                    HardwareTier.TIER_S -> if (potatoModeEnabled) PerformanceAdvice.POTATO_BOOSTED else PerformanceAdvice.FPS_60_READY
                    HardwareTier.TIER_A -> if (potatoModeEnabled) PerformanceAdvice.POTATO_BOOSTED else PerformanceAdvice.TURN_ON_POTATO
                    HardwareTier.TIER_B -> PerformanceAdvice.BEST_VIA_STREAM
                }
                ConsolePlatform.PS4 -> when (profile.tier) {
                    HardwareTier.TIER_S -> if (potatoModeEnabled) PerformanceAdvice.POTATO_BOOSTED else PerformanceAdvice.TURN_ON_POTATO
                    else -> PerformanceAdvice.BEST_VIA_STREAM
                }
                else -> PerformanceAdvice.FPS_60_READY
            }
        }
    }

    private fun detectVulkanInfo(pm: PackageManager): Pair<Boolean, String> {
        val features = runCatching { pm.systemAvailableFeatures }.getOrNull().orEmpty()
        val vulkanFeature = features.firstOrNull {
            it.name == PackageManager.FEATURE_VULKAN_HARDWARE_VERSION
        } ?: return Pair(false, "OpenGL ES 3.x (No Vulkan)")

        val version = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) vulkanFeature.version else 0
        if (version <= 0) {
            return Pair(true, "Vulkan 1.0+")
        }
        val major = (version shr 22) and 0x3FF
        val minor = (version shr 12) and 0x3FF
        val patch = version and 0xFFF
        return Pair(true, "Vulkan $major.$minor.$patch")
    }

    private fun classifyTier(
        socModel: String,
        totalRamMb: Int,
        cpuCores: Int,
        hasVulkan: Boolean
    ): HardwareTier {
        val upper = socModel.uppercase()
        val isFlagshipChip = listOf(
            "SM8650", "SM8550", "SM8475", "SM8450", "SM8350", "SM8250", "SM8750",
            "QCOM", "SNAPDRAGON 8", "KALAMA", "PINEAPPLE", "TARO", "LAHAINA",
            "MT6989", "MT6985", "MT6983", "TENSOR G3", "TENSOR G4", "EXYNOS 2400"
        ).any { upper.contains(it) }

        return when {
            (isFlagshipChip && totalRamMb >= 7000 && hasVulkan) ||
                (totalRamMb >= 10000 && cpuCores >= 8 && hasVulkan) -> HardwareTier.TIER_S
            totalRamMb >= 5200 && cpuCores >= 6 && hasVulkan -> HardwareTier.TIER_A
            else -> HardwareTier.TIER_B
        }
    }
}
