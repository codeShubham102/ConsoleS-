package com.example.input

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.example.system.EmulatorLauncher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Optional Android AccessibilityService Input Bridge enabling S!pad wireless controllers
 * to send navigation & touch-tap gestures to external emulators launched from ConsoleS.
 * Automatically ignores ConsoleS itself AND S!pad so Dual-Screen TV Mode never triggers
 * accidental feedback taps onto S!pad's own controller UI.
 */
class ConsoleSInputService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var foregroundPackage: String = ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        _isConnected.value = true
        scope.launch {
            ControllerInputBus.actions.collect { action ->
                if (shouldForwardToForeground()) {
                    forwardActionToExternalApp(action)
                }
            }
        }
        Log.i(TAG, "ConsoleS S!pad Accessibility Input Bridge connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString()
        if (!pkg.isNullOrBlank()) {
            foregroundPackage = pkg
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _isConnected.value = false
        scope.cancel()
        super.onDestroy()
    }

    private fun shouldForwardToForeground(): Boolean {
        if (foregroundPackage.isBlank()) return false
        if (foregroundPackage == packageName) return false
        if (EmulatorLauncher.isLikelySpadPackage(foregroundPackage)) return false
        return true
    }

    private fun forwardActionToExternalApp(action: ConsoleInputAction) {
        val metrics = resources.displayMetrics
        val w = metrics.widthPixels.toFloat()
        val h = metrics.heightPixels.toFloat()

        when (action) {
            ConsoleInputAction.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
            ConsoleInputAction.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
            ConsoleInputAction.Pause -> dispatchQuickTap(w * 0.56f, h * 0.16f)
            ConsoleInputAction.Confirm -> dispatchQuickTap(w * 0.84f, h * 0.78f) // Cross / A
            ConsoleInputAction.TogglePotato -> dispatchQuickTap(w * 0.84f, h * 0.54f) // Triangle / Y
            ConsoleInputAction.OpenQuickMenu -> dispatchQuickTap(w * 0.76f, h * 0.66f) // Square / X
            ConsoleInputAction.TabPrev -> dispatchQuickTap(w * 0.14f, h * 0.18f) // L1
            ConsoleInputAction.TabNext -> dispatchQuickTap(w * 0.86f, h * 0.18f) // R1
            ConsoleInputAction.NavLeft -> dispatchQuickTap(w * 0.10f, h * 0.68f)
            ConsoleInputAction.NavRight -> dispatchQuickTap(w * 0.24f, h * 0.68f)
            ConsoleInputAction.NavUp -> dispatchQuickTap(w * 0.17f, h * 0.56f)
            ConsoleInputAction.NavDown -> dispatchQuickTap(w * 0.17f, h * 0.80f)
            else -> Unit
        }
    }

    private fun dispatchQuickTap(x: Float, y: Float) {
        runCatching {
            val path = Path().apply { moveTo(x, y) }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }
    }

    companion object {
        private const val TAG = "ConsoleSInputService"
        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()
    }
}
