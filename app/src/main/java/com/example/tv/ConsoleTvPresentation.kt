package com.example.tv

import android.app.Presentation
import android.content.Context
import android.graphics.Canvas
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.View
import android.view.WindowManager
import com.example.engine.ConsoleCanvasRenderer
import com.example.engine.ConsoleSceneSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Dedicated Secondary Display Presentation for HDMI / USB-C / Wireless Smart View TVs.
 *
 * When the phone connects to an external TV display, Android routes this Presentation
 * exclusively to the TV screen — rendering ONLY ConsoleS (XMB & active game) full-screen
 * while the phone screen independently shows the DualShock Controller Deck or S!pad!
 */
class ConsoleTvPresentation(
    outerContext: Context,
    display: Display,
    private val sceneFlow: StateFlow<ConsoleSceneSnapshot>
) : Presentation(outerContext, display) {

    private var uiScope: CoroutineScope? = null
    private var canvasView: TvSceneView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val view = TvSceneView(context, sceneFlow.value)
        canvasView = view
        setContentView(view)
    }

    override fun onStart() {
        super.onStart()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        uiScope = scope
        scope.launch {
            sceneFlow.collect { snapshot ->
                canvasView?.updateSnapshot(snapshot)
            }
        }
    }

    override fun onStop() {
        uiScope?.cancel()
        uiScope = null
        super.onStop()
    }

    private class TvSceneView(
        context: Context,
        initialSnapshot: ConsoleSceneSnapshot
    ) : View(context) {
        @Volatile
        private var currentSnapshot: ConsoleSceneSnapshot = initialSnapshot

        fun updateSnapshot(snapshot: ConsoleSceneSnapshot) {
            currentSnapshot = snapshot
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            ConsoleCanvasRenderer.drawScene(
                canvas = canvas,
                width = width.toFloat(),
                height = height.toFloat(),
                snapshot = currentSnapshot
            )
        }
    }
}

/**
 * Lifecycle-safe hot-plug manager that listens to Android DisplayManager for external
 * HDMI / USB-C / Extended Smart View TV displays and binds ConsoleTvPresentation automatically.
 */
class ConsoleTvDisplayManager(
    private val activityContext: Context,
    private val sceneFlow: StateFlow<ConsoleSceneSnapshot>,
    private val onDisplayStateChanged: (isActive: Boolean, displayName: String?) -> Unit
) {
    private val displayManager =
        activityContext.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activePresentation: ConsoleTvPresentation? = null
    private var activeDisplayId: Int = Display.INVALID_DISPLAY
    private var isStarted = false

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = refreshExternalDisplay()
        override fun onDisplayRemoved(displayId: Int) = refreshExternalDisplay()
        override fun onDisplayChanged(displayId: Int) = refreshExternalDisplay()
    }

    fun start() {
        if (isStarted) return
        isStarted = true
        runCatching {
            displayManager.registerDisplayListener(displayListener, mainHandler)
        }
        refreshExternalDisplay()
    }

    fun stop() {
        if (!isStarted) return
        isStarted = false
        runCatching {
            displayManager.unregisterDisplayListener(displayListener)
        }
        dismissPresentation()
    }

    fun refreshExternalDisplay() {
        if (!isStarted) return
        val externalDisplay = findPresentationDisplay()
        if (externalDisplay == null) {
            dismissPresentation()
            return
        }
        if (activeDisplayId == externalDisplay.displayId && activePresentation?.isShowing == true) {
            return
        }
        dismissPresentation()
        runCatching {
            val presentation = ConsoleTvPresentation(activityContext, externalDisplay, sceneFlow)
            presentation.show()
            activePresentation = presentation
            activeDisplayId = externalDisplay.displayId
            onDisplayStateChanged(true, externalDisplay.name ?: "Wireless Smart View TV")
        }.onFailure { err ->
            Log.w(TAG, "Unable to show ConsoleTvPresentation on display ${externalDisplay.displayId}: ${err.message}")
            dismissPresentation()
        }
    }

    private fun findPresentationDisplay(): Display? {
        return runCatching {
            val presentationDisplays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            presentationDisplays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
                ?: displayManager.displays.firstOrNull {
                    it.displayId != Display.DEFAULT_DISPLAY && it.state != Display.STATE_OFF
                }
        }.getOrNull()
    }

    private fun dismissPresentation() {
        runCatching { activePresentation?.dismiss() }
        activePresentation = null
        activeDisplayId = Display.INVALID_DISPLAY
        onDisplayStateChanged(false, null)
    }

    companion object {
        private const val TAG = "ConsoleTvDisplayMgr"
    }
}
