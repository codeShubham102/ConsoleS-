package com.example.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import android.util.Log
import com.example.input.ControllerInputBus
import com.example.tv.ConsoleTvBroadcastServer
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
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.MulticastSocket
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest

/**
 * Zero-config S!pad Host Discovery & 60Hz Input Receiver:
 * 1. Android NSD (_consoles._tcp.)
 * 2. SSDP / UPnP multicast responder (239.255.255.250:1900)
 * 3. UDP discovery beacon & 60Hz JSON/binary gamepad receiver (port 9090)
 * 4. Pure-Kotlin RFC 6455 WebSocket server for S!pad clients (port 8765)
 */
class SpadNetworkServer(private val context: Context) {

    data class HostNetworkStatus(
        val localIp: String = "127.0.0.1",
        val nsdRegistered: Boolean = false,
        val udpListening: Boolean = false,
        val wsListening: Boolean = false,
        val ssdpListening: Boolean = false
    ) {
        val qrPairingPayload: String
            get() = "consoles://$localIp:$WS_PORT?udp=$UDP_PORT&host=ConsoleS"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _status = MutableStateFlow(HostNetworkStatus(localIp = resolveLocalIpAddress()))
    val status: StateFlow<HostNetworkStatus> = _status.asStateFlow()

    private var multicastLock: WifiManager.MulticastLock? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var udpSocket: DatagramSocket? = null
    private var ssdpSocket: MulticastSocket? = null
    private var wsServerSocket: ServerSocket? = null

    @Volatile
    private var started = false

    fun start() {
        if (started) return
        started = true

        refreshLocalIp()
        acquireMulticastLock()
        registerNsdService()

        scope.launch { runUdpReceiverAndDiscovery() }
        scope.launch { runUdpBeaconBroadcaster() }
        scope.launch { runSsdpResponder() }
        scope.launch { runWebSocketServer() }
        scope.launch { runConnectionHousekeeping() }
    }

    fun refreshLocalIp(): String {
        val ip = resolveLocalIpAddress()
        _status.value = _status.value.copy(localIp = ip)
        return ip
    }

    fun stop() {
        started = false
        runCatching {
            nsdListener?.let { nsdManager?.unregisterService(it) }
        }
        runCatching { udpSocket?.close() }
        runCatching { ssdpSocket?.close() }
        runCatching { wsServerSocket?.close() }
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        scope.cancel()
    }

    private fun acquireMulticastLock() {
        runCatching {
            val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            multicastLock = wifi?.createMulticastLock("ConsoleS_Spad_Discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun registerNsdService() {
        runCatching {
            val manager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            nsdManager = manager
            val info = NsdServiceInfo().apply {
                serviceName = "ConsoleS Host"
                serviceType = "_consoles._tcp."
                port = WS_PORT
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    setAttribute("udp", UDP_PORT.toString())
                    setAttribute("ws", WS_PORT.toString())
                    setAttribute("tv", ConsoleTvBroadcastServer.DEFAULT_PORT.toString())
                    setAttribute("creator", "CodeShubham102")
                }
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {
                    _status.value = _status.value.copy(nsdRegistered = true)
                }

                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    _status.value = _status.value.copy(nsdRegistered = false)
                }

                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {
                    _status.value = _status.value.copy(nsdRegistered = false)
                }

                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            nsdListener = listener
            manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            Log.w(TAG, "NSD registration skipped: ${it.message}")
        }
    }

    private fun buildHostAnnouncementJson(): String {
        val ip = _status.value.localIp
        return JSONObject().apply {
            put("type", "CONSOLES_HOST")
            put("name", "ConsoleS Host")
            put("ip", ip)
            put("udpPort", UDP_PORT)
            put("wsPort", WS_PORT)
            put("tvPort", ConsoleTvBroadcastServer.DEFAULT_PORT)
            put("creator", "CodeShubham102")
        }.toString()
    }

    private suspend fun runUdpReceiverAndDiscovery() {
        runCatching {
            val socket = DatagramSocket(null).apply {
                reuseAddress = true
                broadcast = true
                bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), UDP_PORT))
            }
            udpSocket = socket
            _status.value = _status.value.copy(udpListening = true)

            val buffer = ByteArray(2048)
            while (scope.isActive && started) {
                val packet = DatagramPacket(buffer, buffer.size)
                socket.receive(packet)
                val remoteIp = packet.address?.hostAddress ?: "unknown"
                val isLoopback = packet.address?.isLoopbackAddress == true || remoteIp == "127.0.0.1"
                val transportTag = if (isLoopback) "UDP-LOCAL" else "UDP"
                val len = packet.length
                if (len <= 0) continue

                val firstByte = buffer[0].toInt()
                if (firstByte == '{'.code) {
                    val text = String(buffer, 0, len, Charsets.UTF_8).trim()
                    val jsonType = runCatching {
                        JSONObject(text).optString("type", "").trim().uppercase()
                    }.getOrDefault("")
                    val isDiscoveryOrPing = jsonType in setOf("DISCOVER", "DISCOVER_CONSOLES", "SPAD_DISCOVER", "PING", "SPAD_PING") ||
                        (jsonType.isEmpty() && (text.contains("DISCOVER", ignoreCase = true) || text.contains("\"ping\"", ignoreCase = true)))

                    if (isDiscoveryOrPing) {
                        val reply = buildHostAnnouncementJson().toByteArray(Charsets.UTF_8)
                        runCatching {
                            socket.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                        }
                    } else {
                        if (jsonType in setOf("HELLO", "CONNECT", "HANDSHAKE")) {
                            val reply = buildHostAnnouncementJson().toByteArray(Charsets.UTF_8)
                            runCatching {
                                socket.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                            }
                        }
                        ControllerInputBus.ingestJsonFrame(text, remoteIp, transportTag)
                    }
                } else {
                    val isBinaryMagic = len >= 10 && buffer[0] == 0x53.toByte() && buffer[1] == 0x50.toByte()
                    if (isBinaryMagic) {
                        val binTag = if (isLoopback) "UDP-LOCAL" else "UDP-BIN"
                        ControllerInputBus.ingestBinaryFrame(buffer, len, remoteIp, binTag)
                    } else {
                        val probeText = String(buffer, 0, minOf(len, 128), Charsets.UTF_8).trim()
                        if (probeText.startsWith("DISCOVER_CONSOLES", ignoreCase = true) ||
                            probeText.startsWith("SPAD_DISCOVER", ignoreCase = true) ||
                            probeText.startsWith("SPAD_PING", ignoreCase = true) ||
                            probeText.equals("PING", ignoreCase = true)
                        ) {
                            val reply = buildHostAnnouncementJson().toByteArray(Charsets.UTF_8)
                            runCatching {
                                socket.send(DatagramPacket(reply, reply.size, packet.address, packet.port))
                            }
                        } else if (!ControllerInputBus.ingestTextCommand(probeText, remoteIp, transportTag)) {
                            val binTag = if (isLoopback) "UDP-LOCAL" else "UDP-BIN"
                            ControllerInputBus.ingestBinaryFrame(buffer, len, remoteIp, binTag)
                        }
                    }
                }
            }
        }.onFailure {
            if (started) Log.w(TAG, "UDP receiver stopped: ${it.message}")
        }
        _status.value = _status.value.copy(udpListening = false)
    }

    private suspend fun runUdpBeaconBroadcaster() {
        while (scope.isActive && started) {
            runCatching {
                val ip = resolveLocalIpAddress()
                if (ip != _status.value.localIp) {
                    _status.value = _status.value.copy(localIp = ip)
                }
                val payload = buildHostAnnouncementJson().toByteArray(Charsets.UTF_8)
                val sock = udpSocket
                if (sock != null && !sock.isClosed && ip != "127.0.0.1") {
                    val targets = linkedSetOf(InetAddress.getByName("255.255.255.255"))
                    resolveSubnetBroadcastAddresses().forEach { targets.add(it) }
                    for (addr in targets) {
                        runCatching {
                            sock.send(DatagramPacket(payload, payload.size, addr, UDP_PORT))
                        }
                    }
                }
            }
            delay(3500L)
        }
    }

    private suspend fun runSsdpResponder() {
        runCatching {
            val group = InetAddress.getByName("239.255.255.250")
            val socket = MulticastSocket(SSDP_PORT).apply {
                reuseAddress = true
                joinGroup(group)
            }
            ssdpSocket = socket
            _status.value = _status.value.copy(ssdpListening = true)

            val buf = ByteArray(2048)
            while (scope.isActive && started) {
                val packet = DatagramPacket(buf, buf.size)
                socket.receive(packet)
                val msg = String(buf, 0, packet.length, Charsets.UTF_8)
                if (msg.startsWith("M-SEARCH", ignoreCase = true)) {
                    val ip = _status.value.localIp
                    val response = buildString {
                        append("HTTP/1.1 200 OK\r\n")
                        append("CACHE-CONTROL: max-age=1800\r\n")
                        append("EXT:\r\n")
                        append("LOCATION: http://$ip:${ConsoleTvBroadcastServer.DEFAULT_PORT}/\r\n")
                        append("SERVER: Android/ConsoleS UPnP/1.1 S!padHost/1.0\r\n")
                        append("ST: urn:consoles:host:1\r\n")
                        append("USN: uuid:consoles-host-$ip::urn:consoles:host:1\r\n")
                        append("X-CONSOLES-UDP: $UDP_PORT\r\n")
                        append("X-CONSOLES-WS: $WS_PORT\r\n")
                        append("\r\n")
                    }.toByteArray(Charsets.UTF_8)
                    runCatching {
                        socket.send(DatagramPacket(response, response.size, packet.address, packet.port))
                    }
                }
            }
        }.onFailure {
            if (started) Log.w(TAG, "SSDP responder unavailable: ${it.message}")
        }
        _status.value = _status.value.copy(ssdpListening = false)
    }

    private suspend fun runWebSocketServer() {
        runCatching {
            val server = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName("0.0.0.0"), WS_PORT))
            }
            wsServerSocket = server
            _status.value = _status.value.copy(wsListening = true)

            while (scope.isActive && started) {
                val client = server.accept()
                scope.launch { handleWebSocketClient(client) }
            }
        }.onFailure {
            if (started) Log.w(TAG, "WebSocket server stopped: ${it.message}")
        }
        _status.value = _status.value.copy(wsListening = false)
    }

    private fun handleWebSocketClient(socket: Socket) {
        val remoteIp = socket.inetAddress?.hostAddress ?: "ws-client"
        socket.use { sock ->
            runCatching {
                sock.tcpNoDelay = true
                val input = BufferedInputStream(sock.getInputStream())
                val output = sock.getOutputStream()

                val headers = readHttpHeaders(input) ?: return
                val wsKey = headers["sec-websocket-key"]
                if (wsKey == null) {
                    // Plain HTTP discovery fallback on port 8765
                    val body = buildHostAnnouncementJson()
                    val httpResp = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                    output.write(httpResp.toByteArray(Charsets.UTF_8))
                    output.flush()
                    return
                }

                // RFC 6455 WebSocket handshake
                val acceptSource = wsKey.trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
                val sha1 = MessageDigest.getInstance("SHA-1").digest(acceptSource.toByteArray(Charsets.UTF_8))
                val acceptKey = Base64.encodeToString(sha1, Base64.NO_WRAP)

                val handshake = buildString {
                    append("HTTP/1.1 101 Switching Protocols\r\n")
                    append("Upgrade: websocket\r\n")
                    append("Connection: Upgrade\r\n")
                    append("Sec-WebSocket-Accept: $acceptKey\r\n\r\n")
                }
                output.write(handshake.toByteArray(Charsets.UTF_8))
                output.flush()

                // Send host welcome packet
                sendWsTextFrame(output, buildHostAnnouncementJson())

                while (started && !sock.isClosed) {
                    val b0 = input.read()
                    if (b0 == -1) break
                    val b1 = input.read()
                    if (b1 == -1) break

                    val opcode = b0 and 0x0F
                    if (opcode == 0x8) break // Close

                    val masked = (b1 and 0x80) != 0
                    var payloadLen = (b1 and 0x7F).toLong()
                    if (payloadLen == 126L) {
                        val hi = input.read()
                        val lo = input.read()
                        if (hi == -1 || lo == -1) break
                        payloadLen = ((hi shl 8) or lo).toLong()
                    } else if (payloadLen == 127L) {
                        var v = 0L
                        for (i in 0 until 8) {
                            val r = input.read()
                            if (r == -1) return
                            v = (v shl 8) or (r.toLong() and 0xFF)
                        }
                        payloadLen = v
                    }
                    if (payloadLen < 0 || payloadLen > 65536) break

                    val maskKey = ByteArray(4)
                    if (masked) {
                        if (!readFully(input, maskKey)) break
                    }

                    val payload = ByteArray(payloadLen.toInt())
                    if (!readFully(input, payload)) break
                    if (masked) {
                        for (i in payload.indices) {
                            payload[i] = (payload[i].toInt() xor maskKey[i % 4].toInt()).toByte()
                        }
                    }

                    when (opcode) {
                        0x1 -> {
                            val text = String(payload, Charsets.UTF_8).trim()
                            if (text.startsWith("{")) {
                                ControllerInputBus.ingestJsonFrame(text, remoteIp, "WS")
                            } else {
                                ControllerInputBus.ingestTextCommand(text, remoteIp, "WS")
                            }
                        }
                        0x2 -> {
                            ControllerInputBus.ingestBinaryFrame(payload, payload.size, remoteIp, "WS-BIN")
                        }
                        0x9 -> {
                            // Ping -> Pong
                            output.write(byteArrayOf(0x8A.toByte(), 0x00))
                            output.flush()
                        }
                    }
                }
            }
        }
    }

    private fun sendWsTextFrame(output: OutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream()
        out.write(0x81)
        if (bytes.size <= 125) {
            out.write(bytes.size)
        } else {
            out.write(126)
            out.write((bytes.size shr 8) and 0xFF)
            out.write(bytes.size and 0xFF)
        }
        out.write(bytes)
        output.write(out.toByteArray())
        output.flush()
    }

    private fun readHttpHeaders(input: InputStream): Map<String, String>? {
        val sb = StringBuilder()
        var lastFour = 0
        var count = 0
        while (count < 4096) {
            val ch = input.read()
            if (ch == -1) return null
            sb.append(ch.toChar())
            lastFour = ((lastFour shl 8) or (ch and 0xFF))
            if (lastFour == 0x0D0A0D0A) break
            count++
        }
        val map = mutableMapOf<String, String>()
        sb.toString().lines().drop(1).forEach { line ->
            val idx = line.indexOf(':')
            if (idx > 0) {
                map[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
            }
        }
        return map
    }

    private fun readFully(input: InputStream, target: ByteArray): Boolean {
        var offset = 0
        while (offset < target.size) {
            val read = input.read(target, offset, target.size - offset)
            if (read == -1) return false
            offset += read
        }
        return true
    }

    private suspend fun runConnectionHousekeeping() {
        while (scope.isActive && started) {
            delay(4000L)
            ControllerInputBus.pruneStalePlayers()
        }
    }

    companion object {
        private const val TAG = "SpadNetworkServer"
        const val UDP_PORT = 9090
        const val WS_PORT = 8765
        const val SSDP_PORT = 1900

        fun resolveLocalIpAddress(): String {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>()
                for (ni in interfaces) {
                    if (!ni.isUp || ni.isLoopback) continue
                    for (addr in ni.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress ?: continue
                            val priority = when {
                                ni.name.startsWith("wlan", ignoreCase = true) -> 0
                                ni.name.startsWith("eth", ignoreCase = true) -> 1
                                ip.startsWith("192.168.") -> 2
                                ip.startsWith("10.") -> 3
                                else -> 4
                            }
                            candidates.add(priority to ip)
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second ?: "127.0.0.1"
            }.getOrDefault("127.0.0.1")
        }

        fun resolveSubnetBroadcastAddresses(): List<InetAddress> {
            return runCatching {
                val out = mutableListOf<InetAddress>()
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                for (ni in interfaces) {
                    if (!ni.isUp || ni.isLoopback) continue
                    for (ifaceAddr in ni.interfaceAddresses) {
                        val bcast = ifaceAddr.broadcast
                        if (bcast is Inet4Address && !bcast.isLoopbackAddress) {
                            out.add(bcast)
                        }
                    }
                }
                out
            }.getOrDefault(emptyList())
        }
    }
}
