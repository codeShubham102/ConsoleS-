package com.example.engine

import android.content.Context
import android.util.Log
import com.example.model.ConsolePlatform
import com.swordfish.libretrodroid.Variable
import java.io.File

/**
 * Open-Source PlayStation Core Catalog powered by LibretroDroid (GPLv3).
 *
 * Bundles official open-source native C++ cores at build time into jniLibs/<abi>/:
 * - PSP: libppsspp_libretro_android.so (compiled from https://github.com/hrydgard/ppsspp)
 * - PS1: libpcsx_rearmed_libretro_android.so (open-source PCSX-ReARMed with built-in HLE BIOS)
 * - PS2: libplay_libretro_android.so (open-source Play! PS2 with built-in HLE BIOS)
 */
enum class PlayStationSystem(
    val label: String,
    val shortCode: String,
    val coreLibFileName: String,
    val coreDisplayName: String,
    val upstreamRepo: String,
    val supportedExtensions: Set<String>,
    val platform: ConsolePlatform
) {
    PSP(
        label = "PlayStation Portable",
        shortCode = "PSP",
        coreLibFileName = "libppsspp_libretro_android.so",
        coreDisplayName = "PPSSPP (hrydgard/ppsspp)",
        upstreamRepo = "https://github.com/hrydgard/ppsspp",
        supportedExtensions = setOf("iso", "cso", "pbp", "elf", "prx"),
        platform = ConsolePlatform.PSP
    ),
    PS1(
        label = "PlayStation 1",
        shortCode = "PS1",
        coreLibFileName = "libpcsx_rearmed_libretro_android.so",
        coreDisplayName = "PCSX-ReARMed (Open Source)",
        upstreamRepo = "https://github.com/libretro/pcsx_rearmed",
        supportedExtensions = setOf("bin", "cue", "chd", "img", "mdf", "m3u", "pbp"),
        platform = ConsolePlatform.PS1
    ),
    PS2(
        label = "PlayStation 2",
        shortCode = "PS2",
        coreLibFileName = "libplay_libretro_android.so",
        coreDisplayName = "Play! PS2 (Open Source)",
        upstreamRepo = "https://github.com/jpd002/Play-",
        supportedExtensions = setOf("iso", "chd", "cso", "isz", "elf"),
        platform = ConsolePlatform.PS2
    )
}

object PlayStationCoreCatalog {

    private const val TAG = "PlayStationCores"

    val allPlayStationExtensions: Set<String> = setOf(
        "iso", "cso", "pbp", "chd", "bin", "cue", "img", "mdf", "m3u", "isz", "elf", "prx"
    )

    fun detectSystemForFile(
        fileName: String,
        folderName: String = "",
        sizeBytes: Long = 0L
    ): PlayStationSystem? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext !in allPlayStationExtensions) return null

        val folderUpper = folderName.uppercase()
        val nameUpper = fileName.uppercase()

        // Explicit folder or filename hints take top priority
        if (folderUpper.contains("PS2") || nameUpper.contains("[PS2]") || nameUpper.contains("(PS2)")) {
            return PlayStationSystem.PS2
        }
        if (folderUpper.contains("PS1") || folderUpper.contains("PSX") || nameUpper.contains("[PS1]") || nameUpper.contains("(PSX)")) {
            return PlayStationSystem.PS1
        }
        if (folderUpper.contains("PSP") || nameUpper.contains("[PSP]") || nameUpper.contains("(PSP)")) {
            return PlayStationSystem.PSP
        }

        return when (ext) {
            "bin", "cue", "img", "mdf", "m3u" -> PlayStationSystem.PS1
            "isz" -> PlayStationSystem.PS2
            "cso", "pbp", "prx" -> PlayStationSystem.PSP
            "chd" -> if (sizeBytes > 900L * 1024L * 1024L) PlayStationSystem.PS2 else PlayStationSystem.PS1
            "iso" -> if (sizeBytes > 1_900L * 1024L * 1024L) PlayStationSystem.PS2 else PlayStationSystem.PSP
            "elf" -> PlayStationSystem.PSP
            else -> null
        }
    }

    fun fromPlatform(platform: ConsolePlatform): PlayStationSystem? = when (platform) {
        ConsolePlatform.PSP -> PlayStationSystem.PSP
        ConsolePlatform.PS1 -> PlayStationSystem.PS1
        ConsolePlatform.PS2 -> PlayStationSystem.PS2
        else -> null
    }

    /**
     * Locates the native bundled .so core inside the APK's extracted nativeLibraryDir.
     * Never downloads executable binaries at runtime (100% Play-Policy compliant).
     */
    fun findInstalledCorePath(context: Context, system: PlayStationSystem): String? {
        val nativeDir = context.applicationInfo?.nativeLibraryDir ?: return null
        val coreFile = File(nativeDir, system.coreLibFileName)
        return if (coreFile.exists() && coreFile.canRead()) coreFile.absolutePath else null
    }

    fun isCoreBundled(context: Context, system: PlayStationSystem): Boolean {
        return findInstalledCorePath(context, system) != null
    }

    fun inspectBundledCoreStatus(context: Context): List<Pair<String, Boolean>> {
        return listOf(
            "PSP Core • ${PlayStationSystem.PSP.coreDisplayName}" to isCoreBundled(context, PlayStationSystem.PSP),
            "PS1 Core • ${PlayStationSystem.PS1.coreDisplayName}" to isCoreBundled(context, PlayStationSystem.PS1),
            "PS2 Core • ${PlayStationSystem.PS2.coreDisplayName}" to isCoreBundled(context, PlayStationSystem.PS2)
        )
    }

    fun ensureSystemDir(context: Context): File {
        val systemDir = File(context.filesDir, "libretro_system").apply { mkdirs() }
        extractBundledAssetFolderIfPresent(context, "PPSSPP", File(systemDir, "PPSSPP"))
        return systemDir
    }

    fun ensureSavesDir(context: Context): File {
        return File(context.filesDir, "libretro_saves").apply { mkdirs() }
    }

    fun saveStateFileFor(context: Context, gameId: String, system: PlayStationSystem): File {
        val safeHash = "${system.shortCode}_${gameId.hashCode()}"
        return File(ensureSavesDir(context), "$safeHash.state")
    }

    fun sramFileFor(context: Context, gameId: String, system: PlayStationSystem): File {
        val safeHash = "${system.shortCode}_${gameId.hashCode()}"
        return File(ensureSavesDir(context), "$safeHash.srm")
    }

    fun buildCoreVariables(system: PlayStationSystem, potatoModeEnabled: Boolean): Array<Variable> {
        return when (system) {
            PlayStationSystem.PSP -> arrayOf(
                Variable("ppsspp_cpu_core", "jit"),
                Variable("ppsspp_fast_memory", "enabled"),
                Variable("ppsspp_rendering_mode", "buffered"),
                Variable("ppsspp_internal_resolution", if (potatoModeEnabled) "480x272" else "960x544"),
                Variable("ppsspp_auto_frameskip", if (potatoModeEnabled) "enabled" else "disabled"),
                Variable("ppsspp_frameskip", if (potatoModeEnabled) "1" else "0"),
                Variable("ppsspp_gpu_hardware_transform", "enabled"),
                Variable("ppsspp_vertex_cache", "enabled"),
                Variable("ppsspp_texture_scaling_level", if (potatoModeEnabled) "1" else "2"),
                Variable("ppsspp_cheats", "disabled")
            )
            PlayStationSystem.PS1 -> arrayOf(
                Variable("pcsx_rearmed_drc", "enabled"),
                Variable("pcsx_rearmed_bios", "auto"),
                Variable("pcsx_rearmed_neon_interlace_enable", "disabled"),
                Variable("pcsx_rearmed_neon_enhancement_enable", if (potatoModeEnabled) "disabled" else "enabled"),
                Variable("pcsx_rearmed_neon_enhancement_no_main", "disabled"),
                Variable("pcsx_rearmed_frameskip_type", if (potatoModeEnabled) "auto" else "disabled"),
                Variable("pcsx_rearmed_pad1type", "analog")
            )
            PlayStationSystem.PS2 -> arrayOf(
                Variable("play_res_factor", if (potatoModeEnabled) "1" else "2"),
                Variable("play_widescreen", "enabled")
            )
        }
    }

    private fun extractBundledAssetFolderIfPresent(context: Context, assetPath: String, targetDir: File) {
        runCatching {
            val assetList = context.assets.list(assetPath) ?: return
            if (assetList.isEmpty()) return
            targetDir.mkdirs()
            for (child in assetList) {
                val childAssetPath = "$assetPath/$child"
                val childTarget = File(targetDir, child)
                val nested = context.assets.list(childAssetPath)
                if (!nested.isNullOrEmpty()) {
                    extractBundledAssetFolderIfPresent(context, childAssetPath, childTarget)
                } else if (!childTarget.exists() || childTarget.length() == 0L) {
                    context.assets.open(childAssetPath).use { input ->
                        childTarget.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }.onFailure { err ->
            Log.w(TAG, "Optional asset folder $assetPath skipped: ${err.message}")
        }
    }
}
