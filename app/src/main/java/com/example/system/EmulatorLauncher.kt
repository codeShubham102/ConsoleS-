package com.example.system

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.model.ConsolePlatform
import com.example.model.EmulatorLaunchFeedback
import com.example.model.GameTileItem
import com.example.model.HardwareProfile
import com.example.model.HardwareTier
import com.example.model.TileKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Verified Daijisho / ES-DE style Android emulator & Wi-Fi streamer Intent router.
 */
object EmulatorLauncher {

    data class EmulatorTarget(
        val packageName: String,
        val activityClass: String?,
        val displayName: String,
        val passBootPathExtra: Boolean = false,
        val useMainAction: Boolean = false
    )

    private val platformTargets: Map<ConsolePlatform, List<EmulatorTarget>> = mapOf(
        ConsolePlatform.PSP to listOf(
            EmulatorTarget("org.ppsspp.ppssppgold", "org.ppsspp.ppsspp.PpssppActivity", "PPSSPP Gold"),
            EmulatorTarget("org.ppsspp.ppsspp", "org.ppsspp.ppsspp.PpssppActivity", "PPSSPP")
        ),
        ConsolePlatform.PS1 to listOf(
            EmulatorTarget(
                packageName = "com.github.stenzek.duckstation",
                activityClass = "com.github.stenzek.duckstation.EmulationActivity",
                displayName = "DuckStation",
                passBootPathExtra = true
            )
        ),
        ConsolePlatform.PS2 to listOf(
            EmulatorTarget(
                packageName = "xyz.aethersx2.android",
                activityClass = "xyz.aethersx2.android.MainActivity",
                displayName = "NetherSX2 / AetherSX2",
                passBootPathExtra = true,
                useMainAction = true
            )
        ),
        ConsolePlatform.PS3 to listOf(
            EmulatorTarget("aenu.aps3e", null, "aPS3e", passBootPathExtra = true),
            EmulatorTarget("org.rpcsx.android", null, "RPCSX", passBootPathExtra = true)
        ),
        ConsolePlatform.PS4 to listOf(
            EmulatorTarget("org.onrps4.android", null, "onRPS4", passBootPathExtra = true),
            EmulatorTarget("com.winlator", null, "Winlator", passBootPathExtra = false)
        )
    )

    val streamApps: List<Pair<String, String>> = listOf(
        "com.limelight" to "Moonlight",
        "re.chiaki.android" to "Chiaki",
        "com.playstation.remoteplay" to "PS Remote Play"
    )

    fun isPackageInstalled(context: Context, packageName: String): Boolean {
        val trimmed = packageName.trim()
        if (trimmed.isEmpty()) return false
        val pm = context.packageManager
        val foundInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(trimmed, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(trimmed, 0)
            }
            true
        }.getOrDefault(false)
        if (foundInfo) return true
        return runCatching { pm.getLaunchIntentForPackage(trimmed) != null }.getOrDefault(false)
    }

    fun isLikelySpadPackage(packageName: String, appLabel: String = ""): Boolean {
        val pkg = packageName.lowercase()
        val label = appLabel.lowercase().replace(" ", "")
        return pkg.contains("spad") ||
            pkg.contains("s_pad") ||
            label.contains("s!pad") ||
            label.contains("s-pad") ||
            label.contains("spad")
    }

    fun detectInstalledSpadPackage(context: Context, userOverride: String = ""): String? {
        val cleanedOverride = userOverride.trim()
        if (cleanedOverride.isNotEmpty() && isPackageInstalled(context, cleanedOverride)) {
            return cleanedOverride
        }
        val knownCandidates = listOf(
            DualScreenLauncher.SPAD_PACKAGE_NAME,
            "com.shubhamkumar.spad.debug",
            "com.codeshubham102.spad",
            "com.consoles.spad",
            "com.spad.controller",
            "com.spad.app",
            "com.example.spad"
        )
        knownCandidates.firstOrNull { isPackageInstalled(context, it) }?.let { return it }

        val pm = context.packageManager

        // Query explicit controller action if S!pad exposes it
        val controllerActionIntent = Intent("com.shubhamkumar.spad.ACTION_CONTROLLER")
        val controllerMatches = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    controllerActionIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(controllerActionIntent, PackageManager.MATCH_ALL)
            }
        }.getOrNull().orEmpty()
        controllerMatches.firstOrNull {
            it.activityInfo.packageName != context.packageName
        }?.activityInfo?.packageName?.let { return it }

        // Scan all installed launcher activities (permitted via <queries> MAIN/LAUNCHER in AndroidManifest)
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    mainIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, PackageManager.MATCH_ALL)
            }
        }.getOrNull().orEmpty()

        return activities.firstOrNull { info ->
            val pkg = info.activityInfo.packageName
            if (pkg.equals(context.packageName, ignoreCase = true)) return@firstOrNull false
            val label = runCatching { info.loadLabel(pm).toString() }.getOrDefault("")
            isLikelySpadPackage(pkg, label)
        }?.activityInfo?.packageName
    }

    fun launchSpadApp(context: Context, userOverride: String): EmulatorLaunchFeedback {
        val pkg = detectInstalledSpadPackage(context, userOverride)
        if (pkg == null) {
            return EmulatorLaunchFeedback(
                title = "S!pad Not Detected on This Device",
                message = "Install S!pad on this phone (or a second phone over Wi-Fi), or enter its exact package ID in Settings → TV & Controller.",
                isError = true
            )
        }
        val launchIntent = DualScreenLauncher.buildLocalSpadLaunchIntent(context, pkg)
            ?: return EmulatorLaunchFeedback(
                title = "Unable to Launch S!pad",
                message = "Package $pkg does not expose a launcher activity.",
                suggestedPackage = pkg,
                isError = true
            )
        return runCatching {
            context.startActivity(launchIntent)
            EmulatorLaunchFeedback(
                title = "Opening S!pad Controller",
                message = "Launched companion app ($pkg) with localhost 127.0.0.1:9090."
            )
        }.getOrElse {
            EmulatorLaunchFeedback(
                title = "S!pad Launch Failed",
                message = it.message ?: "Unable to start $pkg",
                isError = true
            )
        }
    }

    fun launchStreamApp(
        context: Context,
        packageName: String,
        displayName: String,
        autoLaunchLocalSpadOnCast: Boolean = false,
        spadPackageOverride: String = "",
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    ): EmulatorLaunchFeedback {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
        if (launchIntent == null) {
            return EmulatorLaunchFeedback(
                title = "$displayName Not Installed",
                message = "Install $displayName ($packageName) to stream 720p60 PS3/PS4 games over local Wi-Fi.",
                suggestedPackage = packageName,
                isError = true
            )
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching {
            val outcome = DualScreenLauncher.startGameIntent(
                context = context,
                gameIntent = launchIntent,
                autoLaunchLocalSpadOnCast = autoLaunchLocalSpadOnCast,
                scope = scope,
                spadPackageOverride = spadPackageOverride
            )
            EmulatorLaunchFeedback(
                title = if (outcome.dualScreenActivated) "Dual-Screen TV → $displayName" else "Launching $displayName",
                message = if (outcome.dualScreenActivated) {
                    "Opened on ${outcome.tvDisplayName} • S!pad launching on this screen (127.0.0.1:9090)."
                } else {
                    "Connected to Wi-Fi game streaming client."
                }
            )
        }.getOrElse {
            EmulatorLaunchFeedback(
                title = "Stream Launch Error",
                message = it.message ?: "Could not open $displayName",
                suggestedPackage = packageName,
                isError = true
            )
        }
    }

    fun launchRom(
        context: Context,
        item: GameTileItem,
        potatoModeEnabled: Boolean,
        autoStreamHeavyInPotato: Boolean,
        hardwareProfile: HardwareProfile,
        autoLaunchLocalSpadOnCast: Boolean = false,
        spadPackageOverride: String = "",
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    ): EmulatorLaunchFeedback {
        val uriString = item.uriString ?: return EmulatorLaunchFeedback(
            title = "Missing ROM Path",
            message = "Re-mount your USB OTG drive to refresh permissions for ${item.title}.",
            isError = true
        )

        val potatoConfig = if (potatoModeEnabled) {
            PotatoModeOptimizer.purgeUiMemoryForGameplay(context)
            PotatoModeOptimizer.exportUltraLowConfig(context, item.platform)
        } else {
            null
        }

        // Smart Wi-Fi Stream Auto-Switch for heavy PS3/PS4 titles in Potato Mode on Tier B
        val isHeavyGen = item.platform == ConsolePlatform.PS3 || item.platform == ConsolePlatform.PS4
        if (potatoModeEnabled && autoStreamHeavyInPotato && isHeavyGen && hardwareProfile.tier == HardwareTier.TIER_B) {
            val installedStreamer = streamApps.firstOrNull { isPackageInstalled(context, it.first) }
            if (installedStreamer != null) {
                return launchStreamApp(
                    context = context,
                    packageName = installedStreamer.first,
                    displayName = installedStreamer.second,
                    autoLaunchLocalSpadOnCast = autoLaunchLocalSpadOnCast,
                    spadPackageOverride = spadPackageOverride,
                    scope = scope
                ).copy(
                    title = "Potato Mode Auto-Stream → ${installedStreamer.second}",
                    message = "Routed heavy ${item.platform.label} title to 720p60 low-bitrate Wi-Fi streaming for lag-free play.",
                    potatoConfigPath = potatoConfig?.absolutePath
                )
            }
        }

        val candidates = platformTargets[item.platform].orEmpty()
        val installedTarget = candidates.firstOrNull { isPackageInstalled(context, it.packageName) }
        if (installedTarget == null) {
            val names = candidates.joinToString(" / ") { "${it.displayName} (${it.packageName})" }
            return EmulatorLaunchFeedback(
                title = "${item.platform.label} Emulator Required",
                message = "Install $names to launch ${item.title} directly from ConsoleS.",
                suggestedPackage = candidates.firstOrNull()?.packageName,
                isError = true,
                potatoConfigPath = potatoConfig?.absolutePath
            )
        }

        val romUri = Uri.parse(uriString)
        val explicitIntent = buildVerifiedEmulatorIntent(installedTarget, romUri, potatoModeEnabled, potatoConfig?.absolutePath)

        return runCatching {
            val outcome = DualScreenLauncher.startGameIntent(
                context = context,
                gameIntent = explicitIntent,
                autoLaunchLocalSpadOnCast = autoLaunchLocalSpadOnCast,
                scope = scope,
                spadPackageOverride = spadPackageOverride
            )
            EmulatorLaunchFeedback(
                title = if (outcome.dualScreenActivated) "Dual-Screen TV → ${item.title}" else "Launching ${item.title}",
                message = buildString {
                    if (outcome.dualScreenActivated) {
                        append("TV: ${installedTarget.displayName} on ${outcome.tvDisplayName} • Phone: S!pad (127.0.0.1:9090)")
                    } else {
                        append("Routed to ${installedTarget.displayName}")
                    }
                    if (potatoModeEnabled) append(" • Potato Mode applied")
                },
                potatoConfigPath = potatoConfig?.absolutePath
            )
        }.recoverCatching {
            // Fallback to package launcher with data URI if activity name differs on custom forks
            val fallback = context.packageManager.getLaunchIntentForPackage(installedTarget.packageName)
                ?: throw it
            fallback.data = romUri
            fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (installedTarget.passBootPathExtra) {
                fallback.putExtra("bootPath", uriString)
            }
            val outcome = DualScreenLauncher.startGameIntent(
                context = context,
                gameIntent = fallback,
                autoLaunchLocalSpadOnCast = autoLaunchLocalSpadOnCast,
                scope = scope,
                spadPackageOverride = spadPackageOverride
            )
            EmulatorLaunchFeedback(
                title = if (outcome.dualScreenActivated) "Dual-Screen TV → ${item.title}" else "Launching ${item.title}",
                message = if (outcome.dualScreenActivated) {
                    "Opened on ${outcome.tvDisplayName} • S!pad launching on this screen."
                } else {
                    "Opened in ${installedTarget.displayName} (fallback launcher)."
                },
                potatoConfigPath = potatoConfig?.absolutePath
            )
        }.getOrElse { err ->
            EmulatorLaunchFeedback(
                title = "Launch Failed",
                message = err.message ?: "Unable to launch ${installedTarget.displayName}.",
                suggestedPackage = installedTarget.packageName,
                isError = true,
                potatoConfigPath = potatoConfig?.absolutePath
            )
        }
    }

    private fun buildVerifiedEmulatorIntent(
        target: EmulatorTarget,
        romUri: Uri,
        potatoMode: Boolean,
        potatoConfigPath: String?
    ): Intent {
        val action = if (target.useMainAction) Intent.ACTION_MAIN else Intent.ACTION_VIEW
        val intent = Intent(action).apply {
            if (target.activityClass != null) {
                component = ComponentName(target.packageName, target.activityClass)
            } else {
                setPackage(target.packageName)
            }
            data = romUri
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (target.passBootPathExtra) {
                putExtra("bootPath", romUri.toString())
            }
            if (potatoMode) {
                putExtra("consoles_potato_mode", true)
                putExtra("resolution_scale", 0.5f)
                putExtra("frame_skip", 1)
                if (potatoConfigPath != null) {
                    putExtra("consoles_potato_profile", potatoConfigPath)
                }
            }
        }
        return intent
    }

    fun openExternalUrl(context: Context, url: String): Boolean {
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openCastSettings(context: Context): Boolean {
        val intents = listOf(
            Intent(Settings.ACTION_CAST_SETTINGS),
            Intent("android.settings.WIFI_DISPLAY_SETTINGS"),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val ok = runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        return runCatching {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun getInstalledEmulatorSummary(context: Context): List<Pair<String, Boolean>> {
        val all = listOf(
            "PPSSPP (PSP)" to "org.ppsspp.ppsspp",
            "PPSSPP Gold (PSP)" to "org.ppsspp.ppssppgold",
            "DuckStation (PS1)" to "com.github.stenzek.duckstation",
            "NetherSX2 / AetherSX2 (PS2)" to "xyz.aethersx2.android",
            "aPS3e (PS3)" to "aenu.aps3e",
            "RPCSX (PS3)" to "org.rpcsx.android",
            "Winlator / onRPS4 (PS4)" to "com.winlator",
            "Moonlight (Wi-Fi Stream)" to "com.limelight",
            "Chiaki (PS Remote)" to "re.chiaki.android",
            "PS Remote Play" to "com.playstation.remoteplay"
        )
        return all.map { (name, pkg) -> name to isPackageInstalled(context, pkg) }
    }
}
