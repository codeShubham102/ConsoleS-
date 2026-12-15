package com.example.tv

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import com.example.engine.ConsoleCanvasRenderer
import com.example.engine.ConsoleSceneSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Dedicated ConsoleS-Only Wi-Fi Smart TV Broadcast Server (HTTP + MJPEG on port 8080).
 *
 * Unlike MediaProjection screen mirroring, this server renders ONLY the ConsoleSceneSnapshot
 * onto an offscreen Bitmap via ConsoleCanvasRenderer, so the TV ONLY shows ConsoleS
 * (XMB + active game) — never Android notifications, system bars, or the phone's controller deck!
 * Requires ZERO screen-capture permission dialogs.
 */
class ConsoleTvBroadcastServer(
    private val sceneFlow: StateFlow<ConsoleSceneSnapshot>,
    private val port: Int = DEFAULT_PORT
) {
    data class BroadcastStatus(
        val isRunning: Boolean = false,
        val streamUrl: String = "",
        val resolutionLabel: String = "720p Dedicated ConsoleS",
        val activeClients: Int = 0,
        val currentFps: Int = 0
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    private var renderJob: Job? = null

    private val latestJpeg = AtomicReference<ByteArray?>(null)
    private val externalGameFrame = AtomicReference<Bitmap?>(null)
    private val clientCount = AtomicInteger(0)

    private val _status = MutableStateFlow(BroadcastStatus())
    val status: StateFlow<BroadcastStatus> = _status.asStateFlow()

    @Volatile
    private var potatoMode: Boolean = false

    fun pushExternalVideoFrame(source: Bitmap) {
        if (source.isRecycled) return
        val copy = runCatching { source.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull() ?: return
        val prev = externalGameFrame.getAndSet(copy)
        if (prev != null && !prev.isRecycled) {
            runCatching { prev.recycle() }
        }
    }

    fun clearExternalVideoFrame() {
        val prev = externalGameFrame.getAndSet(null)
        if (prev != null && !prev.isRecycled) {
            runCatching { prev.recycle() }
        }
    }

    fun latestExternalFrame(): Bitmap? = externalGameFrame.get()

    fun updatePotatoMode(enabled: Boolean) {
        potatoMode = enabled
        val cur = _status.value
        if (cur.isRunning) {
            _status.value = cur.copy(
                resolutionLabel = if (enabled) "480p Potato Fast TV" else "720p Dedicated ConsoleS"
            )
        }
    }

    fun start(potatoEnabled: Boolean) {
        potatoMode = potatoEnabled
        if (_status.value.isRunning) {
            updatePotatoMode(potatoEnabled)
            return
        }

        val ip = resolveLanIpv4()
        val url = "http://$ip:$port"
        val resLabel = if (potatoEnabled) "480p Potato Fast TV" else "720p Dedicated ConsoleS"

        runCatching {
            serverSocket?.close()
            serverSocket = ServerSocket(port).apply { reuseAddress = true }
        }.onFailure { err ->
            Log.e(TAG, "Unable to start TV Broadcast Server on :$port", err)
            return
        }

        _status.value = BroadcastStatus(
            isRunning = true,
            streamUrl = url,
            resolutionLabel = resLabel,
            activeClients = 0,
            currentFps = 0
        )

        startOffscreenRenderLoop()
        startAcceptLoop()
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        renderJob?.cancel()
        renderJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        clientCount.set(0)
        latestJpeg.set(null)
        clearExternalVideoFrame()
        _status.value = BroadcastStatus()
    }

    private fun startOffscreenRenderLoop() {
        renderJob?.cancel()
        renderJob = scope.launch {
            var bmpWidth = 0
            var bmpHeight = 0
            var bitmap: Bitmap? = null
            var canvas: Canvas? = null
            val baos = ByteArrayOutputStream(65536)
            var frames = 0
            var lastFpsMark = System.currentTimeMillis()

            try {
                while (isActive) {
                    val isPotato = potatoMode
                    val targetW = if (isPotato) 854 else 1280
                    val targetH = if (isPotato) 480 else 720
                    val targetIntervalMs = if (isPotato) 38L else 33L // ~26–30fps crisp TV MJPEG
                    val jpegQuality = if (isPotato) 58 else 74

                    val extFrame = externalGameFrame.get()
                    if (extFrame != null && !extFrame.isRecycled) {
                        baos.reset()
                        runCatching {
                            extFrame.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                            latestJpeg.set(baos.toByteArray())
                            frames++
                        }
                    } else {
                        if (bitmap == null || bmpWidth != targetW || bmpHeight != targetH) {
                            bitmap?.recycle()
                            bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            canvas = Canvas(bitmap)
                            bmpWidth = targetW
                            bmpHeight = targetH
                        }

                        val c = canvas
                        val b = bitmap
                        if (c != null && b != null) {
                            val snapshot = sceneFlow.value
                            ConsoleCanvasRenderer.drawScene(c, targetW.toFloat(), targetH.toFloat(), snapshot)
                            baos.reset()
                            b.compress(Bitmap.CompressFormat.JPEG, jpegQuality, baos)
                            latestJpeg.set(baos.toByteArray())
                            frames++
                        }
                    }

                    val now = System.currentTimeMillis()
                    if (now - lastFpsMark >= 1000L) {
                        val measuredFps = frames
                        frames = 0
                        lastFpsMark = now
                        val cur = _status.value
                        if (cur.isRunning) {
                            _status.value = cur.copy(
                                currentFps = measuredFps,
                                activeClients = clientCount.get(),
                                resolutionLabel = if (isPotato) "480p Potato Fast TV" else "720p Dedicated ConsoleS"
                            )
                        }
                    }

                    delay(targetIntervalMs)
                }
            } finally {
                bitmap?.recycle()
            }
        }
    }

    private fun startAcceptLoop() {
        acceptJob?.cancel()
        acceptJob = scope.launch {
            val server = serverSocket ?: return@launch
            while (isActive && !server.isClosed) {
                val client = runCatching { server.accept() }.getOrNull() ?: break
                launch { handleClient(client) }
            }
        }
    }

    private suspend fun handleClient(socket: Socket) {
        try {
            socket.tcpNoDelay = true
            socket.soTimeout = 12_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            val requestLine = reader.readLine() ?: return
            val path = requestLine.split(" ").getOrNull(1) ?: "/"
            while (true) {
                val header = reader.readLine() ?: break
                if (header.isEmpty()) break
            }

            val out = socket.getOutputStream()
            when {
                path.startsWith("/stream.mjpg") -> {
                    val count = clientCount.incrementAndGet()
                    _status.value = _status.value.copy(activeClients = count)
                    try {
                        val headers = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Cache-Control: no-cache, no-store, must-revalidate\r\n")
                            append("Pragma: no-cache\r\n")
                            append("Connection: close\r\n")
                            append("Content-Type: multipart/x-mixed-replace; boundary=$BOUNDARY\r\n\r\n")
                        }
                        out.write(headers.toByteArray())
                        out.flush()

                        var lastFrameRef: ByteArray? = null
                        while (scope.isActive && !socket.isClosed) {
                            val jpeg = latestJpeg.get()
                            if (jpeg != null && jpeg !== lastFrameRef) {
                                lastFrameRef = jpeg
                                val partHeader = buildString {
                                    append("--$BOUNDARY\r\n")
                                    append("Content-Type: image/jpeg\r\n")
                                    append("Content-Length: ${jpeg.size}\r\n\r\n")
                                }
                                out.write(partHeader.toByteArray())
                                out.write(jpeg)
                                out.write("\r\n".toByteArray())
                                out.flush()
                            } else {
                                delay(16L)
                            }
                        }
                    } finally {
                        val remaining = clientCount.decrementAndGet().coerceAtLeast(0)
                        _status.value = _status.value.copy(activeClients = remaining)
                    }
                }
                path.startsWith("/snapshot.jpg") -> {
                    val jpeg = latestJpeg.get()
                    if (jpeg != null) {
                        val headers = "HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nCache-Control: no-cache\r\nContent-Length: ${jpeg.size}\r\n\r\n"
                        out.write(headers.toByteArray())
                        out.write(jpeg)
                        out.flush()
                    } else {
                        out.write("HTTP/1.1 503 Service Unavailable\r\n\r\n".toByteArray())
                    }
                }
                else -> {
                    val html = SMART_TV_RECEIVER_HTML.toByteArray(Charsets.UTF_8)
                    val headers = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("Content-Type: text/html; charset=utf-8\r\n")
                        append("Cache-Control: no-cache\r\n")
                        append("Content-Length: ${html.size}\r\n\r\n")
                    }
                    out.write(headers.toByteArray())
                    out.write(html)
                    out.flush()
                }
            }
        } catch (_: Exception) {
            // Client disconnected cleanly
        } finally {
            runCatching { socket.close() }
        }
    }

    companion object {
        const val DEFAULT_PORT = 8080
        private const val BOUNDARY = "consoles_frame"
        private const val TAG = "ConsoleTvBroadcast"

        fun resolveLanIpv4(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces != null && interfaces.hasMoreElements()) {
                    val iface = interfaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            return@runCatching addr.hostAddress ?: "127.0.0.1"
                        }
                    }
                }
                "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }

        private const val SMART_TV_RECEIVER_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width,initial-scale=1"/>
<title>ConsoleS • Dedicated TV Output</title>
<style>
  * { box-sizing: border-box; margin: 0; padding: 0; }
  html, body {
    width: 100%; height: 100%; overflow: hidden;
    background: #02050E; color: #FFFFFF;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    display: flex; align-items: center; justify-content: center;
  }
  #tvScreen {
    width: 100vw; height: 100vh;
    object-fit: contain;
    display: block;
    background: #02050E;
  }
  #hud {
    position: fixed; bottom: 18px; right: 22px;
    background: rgba(6, 14, 34, 0.78);
    border: 1px solid rgba(0, 180, 255, 0.55);
    border-radius: 999px;
    padding: 8px 16px; font-size: 13px; letter-spacing: 0.4px;
    display: flex; align-items: center; gap: 10px;
    opacity: 0.88; transition: opacity 0.4s ease;
    cursor: pointer;
  }
  #hud.hidden { opacity: 0; pointer-events: none; }
  .dot {
    width: 9px; height: 9px; border-radius: 50%;
    background: #22E584; box-shadow: 0 0 8px #22E584;
  }
</style>
</head>
<body>
  <img id="tvScreen" src="/stream.mjpg" alt="ConsoleS Dedicated TV Output"/>
  <div id="hud" onclick="goFullscreen()">
    <span class="dot"></span>
    <span>ConsoleS TV Live • Click for Fullscreen</span>
  </div>
  <script>
    function goFullscreen() {
      const el = document.documentElement;
      if (!document.fullscreenElement && el.requestFullscreen) {
        el.requestFullscreen().catch(() => {});
      }
    }
    const hud = document.getElementById('hud');
    setTimeout(() => hud.classList.add('hidden'), 4500);
    document.addEventListener('mousemove', () => {
      hud.classList.remove('hidden');
      clearTimeout(window._hudTimer);
      window._hudTimer = setTimeout(() => hud.classList.add('hidden'), 3200);
    });
    const img = document.getElementById('tvScreen');
    img.onerror = () => setTimeout(() => { img.src = '/stream.mjpg?t=' + Date.now(); }, 1000);
  </script>
</body>
</html>"""
    }
}
