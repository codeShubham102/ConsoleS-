package com.example.system

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.widget.Toast
import com.example.network.SpadNetworkServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Single-Phone TV Console Mode (Dual-Screen Gamepad) Launch Engine.
 * Detects an active external TV / presentation display via DisplayManager, launches the game
 * full-screen on the TV display, and after a 350ms focus delay automatically launches S!pad
 * on the phone/tablet primary display connected over localhost loopback (127.0.0.1:9090).
 */
object DualScreenLauncher {

    const val SPAD_PACKAGE_NAME = "com.shubhamkumar.spad"
    const val EXTRA_AUTO_CONNECT_IP = "AUTO_CONNECT_IP"
    const val EXTRA_AUTO_CONNECT_PORT = "AUTO_CONNECT_PORT"
    const val EXTRA_AUTO_MODE = "AUTO_MODE"

    data class LaunchOutcome(
        val dualScreenActivated: Boolean,
        val tvDisplayName: String? = null,
        val warningToastShown: Boolean = false
    )

    fun resolveInstalledSpadPackage(context: Context, packageOverride: String = ""): String? {
        return EmulatorLauncher.detectInstalledSpadPackage(context, packageOverride)
    }

    fun isSpadInstalled(context: Context, packageOverride: String = ""): Boolean {
        return resolveInstalledSpadPackage(context, packageOverride) != null
    }

    fun findExternalTvDisplay(context: Context): Display? {
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            ?: return null

        val presentationDisplays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        presentationDisplays.firstOrNull {
            it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF
        }?.let { return it }

        return displayManager.displays.firstOrNull {
            it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF
        }
    }

    /**
     * Launches [gameIntent] onto the external TV display and opens S!pad on the phone screen
     * when [autoLaunchLocalSpadOnCast] is enabled, S!pad is installed, and a TV display is active.
     * Falls back cleanly to a normal launch with a non-blocking Toast if no TV display is connected.
     */
    fun startGameIntent(
        context: Context,
        gameIntent: Intent,
        autoLaunchLocalSpadOnCast: Boolean,
        scope: CoroutineScope,
        spadPackageOverride: String = ""
    ): LaunchOutcome {
        gameIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (!autoLaunchLocalSpadOnCast) {
            context.startActivity(gameIntent)
            return LaunchOutcome(dualScreenActivated = false)
        }

        val tvDisplay = findExternalTvDisplay(context)
        if (tvDisplay == null) {
            showToastOnMain(
                context,
                "Connect Wireless Smart View TV first to use Dual-Screen S!pad Mode"
            )
            context.startActivity(gameIntent)
            return LaunchOutcome(dualScreenActivated = false, warningToastShown = true)
        }

        val spadPackage = resolveInstalledSpadPackage(context, spadPackageOverride)
        if (spadPackage == null) {
            context.startActivity(gameIntent)
            return LaunchOutcome(dualScreenActivated = false)
        }

        // 1. Launch the game directly onto the external TV display
        val tvOptions = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setLaunchDisplayId(tvDisplay.displayId)
            }
        }.toBundle()

        context.startActivity(gameIntent, tvOptions)

        // 2. After 350ms so the TV game gains focus first, launch S!pad on primary phone screen
        scope.launch(Dispatchers.Main) {
            delay(350L)
            launchLocalSpadOnPhoneScreen(context, spadPackage)
        }

        return LaunchOutcome(
            dualScreenActivated = true,
            tvDisplayName = tvDisplay.name?.takeIf { it.isNotBlank() } ?: "External TV Display"
        )
    }

    fun buildLocalSpadLaunchIntent(context: Context, spadPackage: String): Intent? {
        val spadIntent = context.packageManager.getLaunchIntentForPackage(spadPackage) ?: return null
        return spadIntent.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_AUTO_CONNECT_IP, "127.0.0.1")
            putExtra(EXTRA_AUTO_CONNECT_PORT, SpadNetworkServer.UDP_PORT)
            putExtra(EXTRA_AUTO_MODE, "CONSOLES")
        }
    }

    private fun launchLocalSpadOnPhoneScreen(context: Context, spadPackage: String) {
        val spadIntent = buildLocalSpadLaunchIntent(context, spadPackage) ?: run {
            Log.w(TAG, "Unable to resolve launch intent for $spadPackage")
            return
        }

        val phoneOptions = ActivityOptions.makeBasic().apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setLaunchDisplayId(Display.DEFAULT_DISPLAY)
            }
        }.toBundle()

        runCatching {
            context.startActivity(spadIntent, phoneOptions)
        }.onFailure { err ->
            Log.w(TAG, "Primary display S!pad launch failed, retrying default: ${err.message}")
            runCatching { context.startActivity(spadIntent) }
        }
    }

    private fun showToastOnMain(context: Context, message: String) {
        Handler(Looper.getMainLooper()).post {
            Toast.makeText(context.applicationContext, message, Toast.LENGTH_LONG).show()
        }
    }

    private const val TAG = "DualScreenLauncher"
}
