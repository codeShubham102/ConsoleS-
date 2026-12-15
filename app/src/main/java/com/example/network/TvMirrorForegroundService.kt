package com.example.network

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import com.example.R
import com.example.model.TvMirrorState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Full-screen MediaProjection foreground service hosting an HTTP/MJPEG live screen mirror on port 8080.
 * Automatically switches between 480p fast-encode (Potato Mode) and 720p standard stream.
 */
class TvMirrorForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null

    private val latestJpegFrame = AtomicReference<ByteArray>()
    private val clientCount = AtomicInteger(0)
    private var potatoMode = false
    private var frameCounter = AtomicInteger(0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMirroring()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_UPDATE_POTATO -> {
                potatoMode = intent.getBooleanExtra(EXTRA_POTATO_MODE, false)
                updateResolutionLabel()
                return START_STICKY
            }
            else -> {
                potatoMode = intent?.getBooleanExtra(EXTRA_POTATO_MODE, false) ?: false
                startForegroundSafe()
                latestJpegFrame.set(renderStandbyFrame(potatoMode))

                val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                    ?: Activity.RESULT_CANCELED
                val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent?.getParcelableExtra(EXTRA_PROJECTION_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent?.getParcelableExtra(EXTRA_PROJECTION_DATA)
                }

                if (resultCode == Activity.RESULT_OK && dataIntent != null) {
                    startMediaProjectionCapture(resultCode, dataIntent)
                }
                startHttpServerIfNeeded()
                return START_STICKY
            }
        }
    }

    private fun startForegroundSafe() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.tv_mirror_channel_name),
                NotificationManager.IMPORTANCE_LOW
            )
            nm.createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setContentTitle(getString(R.string.tv_mirror_notification_title))
            .setContentText(getString(R.string.tv_mirror_notification_text))
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMediaProjectionCapture(resultCode: Int, dataIntent: Intent) {
        runCatching {
            val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mgr.getMediaProjection(resultCode, dataIntent) ?: return
            mediaProjection = projection

            val width = if (potatoMode) 854 else 1280
            val height = if (potatoMode) 480 else 720
            val density = resources.displayMetrics.densityDpi.coerceIn(160, 320)

            val thread = HandlerThread("ConsoleS_TvCapture").apply { start() }
            captureThread = thread
            val handler = Handler(thread.looper)

            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopMirroring()
                    stopSelf()
                }
            }, handler)

            val reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            imageReader = reader
            reader.setOnImageAvailableListener({ r ->
                val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val bmpWidth = width + rowPadding / pixelStride

                    val rawBmp = Bitmap.createBitmap(bmpWidth, height, Bitmap.Config.ARGB_8888)
                    rawBmp.copyPixelsFromBuffer(buffer)
                    val cropped = if (bmpWidth != width) {
                        Bitmap.createBitmap(rawBmp, 0, 0, width, height).also { rawBmp.recycle() }
                    } else {
                        rawBmp
                    }

                    val out = ByteArrayOutputStream()
                    val quality = if (potatoMode) 52 else 74
                    cropped.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    cropped.recycle()
                    latestJpegFrame.set(out.toByteArray())
                    frameCounter.incrementAndGet()
                } catch (_: Throwable) {
                } finally {
                    image.close()
                }
            }, handler)

            virtualDisplay = projection.createVirtualDisplay(
                "ConsoleS_SmartTV",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                handler
            )
            updateState(isRunning = true, isProjectionActive = true)
        }.onFailure { err ->
            Log.w(TAG, "MediaProjection start error: ${err.message}")
            updateState(isRunning = true, isProjectionActive = false)
        }
    }

    private fun startHttpServerIfNeeded() {
        if (serverSocket != null) return

        scope.launch {
            runCatching {
                val server = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(HTTP_PORT))
                }
                serverSocket = server
                updateState(isRunning = true, isProjectionActive = mediaProjection != null)

                while (scope.isActive && !server.isClosed) {
                    val client = server.accept()
                    scope.launch { handleTvClient(client) }
                }
            }.onFailure {
                Log.w(TAG, "TV Mirror HTTP server closed: ${it.message}")
            }
        }

        scope.launch {
            while (scope.isActive) {
                delay(1000L)
                val fps = frameCounter.getAndSet(0)
                val current = _mirrorState.value
                if (current.isRunning) {
                    _mirrorState.value = current.copy(
                        currentFps = if (current.isMediaProjectionActive) fps else 15,
                        activeClients = clientCount.get()
                    )
                }
            }
        }
    }

    private suspend fun handleTvClient(socket: Socket) {
        socket.use { sock ->
            runCatching {
                sock.tcpNoDelay = true
                val firstLine = sock.getInputStream().bufferedReader().readLine() ?: return
                val out = sock.getOutputStream()

                if (firstLine.contains("/stream.mjpg")) {
                    streamMjpegLoop(out)
                } else {
                    serveViewerHtml(out)
                }
            }
        }
    }

    private fun serveViewerHtml(out: OutputStream) {
        val html = """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>ConsoleS Smart TV Mirror</title>
              <style>
                html,body{margin:0;padding:0;background:#020612;color:#e8f2ff;font-family:sans-serif;height:100%;overflow:hidden;display:flex;flex-direction:column;align-items:center;justify-content:center}
                img{width:100vw;height:100vh;object-fit:contain;background:#000}
                .hud{position:fixed;top:14px;left:18px;background:rgba(5,16,38,0.72);border:1px solid rgba(0,168,255,0.45);padding:8px 14px;border-radius:999px;font-size:13px;letter-spacing:.06em}
              </style>
            </head>
            <body>
              <div class="hud">CONSOLES LIVE TV MIRROR • MADE BY CODESHUBHAM102</div>
              <img src="/stream.mjpg" alt="ConsoleS Live Screen" />
            </body>
            </html>
        """.trimIndent()
        val body = html.toByteArray(Charsets.UTF_8)
        val header = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(body)
        out.flush()
    }

    private suspend fun streamMjpegLoop(out: OutputStream) {
        clientCount.incrementAndGet()
        try {
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
                append("Pragma: no-cache\r\n")
                append("Connection: close\r\n")
                append("Content-Type: multipart/x-mixed-replace; boundary=$BOUNDARY\r\n\r\n")
            }
            out.write(header.toByteArray(Charsets.UTF_8))
            out.flush()

            while (scope.isActive) {
                val frame = latestJpegFrame.get() ?: renderStandbyFrame(potatoMode)
                val partHeader = "--$BOUNDARY\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n\r\n"
                out.write(partHeader.toByteArray(Charsets.UTF_8))
                out.write(frame)
                out.write("\r\n".toByteArray(Charsets.UTF_8))
                out.flush()
                delay(if (potatoMode) 55L else 33L)
            }
        } catch (_: Throwable) {
            // Client disconnected
        } finally {
            clientCount.decrementAndGet()
        }
    }

    private fun renderStandbyFrame(isPotato: Boolean): ByteArray {
        val w = if (isPotato) 854 else 1280
        val h = if (isPotato) 480 else 720
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint().apply {
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(Color.rgb(3, 7, 18), Color.rgb(0, 55, 145), Color.rgb(0, 112, 209)),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = h * 0.11f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(160, 220, 255)
            textSize = h * 0.042f
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText("ConsoleS Smart TV", w / 2f, h * 0.46f, titlePaint)
        canvas.drawText(
            if (isPotato) "480p Fast-Encode Potato Stream Ready" else "720p Living-Room Stream Ready",
            w / 2f,
            h * 0.56f,
            subPaint
        )
        canvas.drawText("Made by CodeShubham102", w / 2f, h * 0.65f, subPaint)
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
        bmp.recycle()
        return out.toByteArray()
    }

    private fun updateResolutionLabel() {
        updateState(isRunning = _mirrorState.value.isRunning, isProjectionActive = mediaProjection != null)
    }

    private fun updateState(isRunning: Boolean, isProjectionActive: Boolean) {
        val ip = SpadNetworkServer.resolveLocalIpAddress()
        _mirrorState.value = TvMirrorState(
            isRunning = isRunning,
            streamUrl = "http://$ip:$HTTP_PORT",
            resolutionLabel = if (potatoMode) "480p Fast-Encode (Potato Mode)" else "720p60 Standard MJPEG",
            activeClients = clientCount.get(),
            currentFps = _mirrorState.value.currentFps,
            isMediaProjectionActive = isProjectionActive
        )
    }

    private fun stopMirroring() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        runCatching { captureThread?.quitSafely() }
        captureThread = null
        _mirrorState.value = TvMirrorState(isRunning = false)
    }

    override fun onDestroy() {
        stopMirroring()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TvMirrorService"
        private const val CHANNEL_ID = "consoles_tv_mirror"
        private const val NOTIFICATION_ID = 8080
        private const val BOUNDARY = "consolesframe"
        const val HTTP_PORT = 8080

        const val ACTION_START = "com.example.action.START_TV_MIRROR"
        const val ACTION_STOP = "com.example.action.STOP_TV_MIRROR"
        const val ACTION_UPDATE_POTATO = "com.example.action.UPDATE_TV_POTATO"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_PROJECTION_DATA = "projection_data"
        const val EXTRA_POTATO_MODE = "potato_mode"

        private val _mirrorState = MutableStateFlow(TvMirrorState())
        val mirrorState: StateFlow<TvMirrorState> = _mirrorState.asStateFlow()
    }
}
