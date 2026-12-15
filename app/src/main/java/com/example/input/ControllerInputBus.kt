package com.example.input

import android.view.KeyEvent
import android.view.MotionEvent
import com.example.model.SpadButtonBit
import com.example.model.SpadControllerState
import com.example.model.SpadPlayerSlot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

sealed class ConsoleInputAction {
    data object NavLeft : ConsoleInputAction()
    data object NavRight : ConsoleInputAction()
    data object NavUp : ConsoleInputAction()
    data object NavDown : ConsoleInputAction()
    data object Confirm : ConsoleInputAction()
    data object Back : ConsoleInputAction()
    data object TabPrev : ConsoleInputAction()
    data object TabNext : ConsoleInputAction()
    data object TogglePotato : ConsoleInputAction()
    data object OpenQuickMenu : ConsoleInputAction()
    data object Pause : ConsoleInputAction()
    data object Home : ConsoleInputAction()
    data class LiveAxis(
        val slot: SpadPlayerSlot,
        val lx: Float,
        val ly: Float,
        val rx: Float,
        val ry: Float,
        val buttonsMask: Int
    ) : ConsoleInputAction()
}

data class PlayerConnectionEvent(
    val slot: SpadPlayerSlot,
    val deviceName: String,
    val transport: String,
    val connected: Boolean
)

/**
 * Unified 60Hz controller input router shared across:
 * - S!pad UDP (9090) & WebSocket (8765) network receivers (JSON bitmask, JSON event/map, plain-text, and binary)
 * - Physical Bluetooth / USB gamepads (KeyEvent / MotionEvent)
 * - Built-in Virtual DualShock 4 Touch Overlay
 * - Optional ConsoleSInputService (AccessibilityService) external bridge
 */
object ControllerInputBus {

    private val _actions = MutableSharedFlow<ConsoleInputAction>(extraBufferCapacity = 96)
    val actions: SharedFlow<ConsoleInputAction> = _actions.asSharedFlow()

    private val _connectionEvents = MutableSharedFlow<PlayerConnectionEvent>(extraBufferCapacity = 16)
    val connectionEvents: SharedFlow<PlayerConnectionEvent> = _connectionEvents.asSharedFlow()

    private val _players = MutableStateFlow<List<SpadControllerState>>(emptyList())
    val players: StateFlow<List<SpadControllerState>> = _players.asStateFlow()

    private val _lastPacketSummary = MutableStateFlow("Waiting for S!pad input on UDP :9090 / WS :8765")
    val lastPacketSummary: StateFlow<String> = _lastPacketSummary.asStateFlow()

    private val _latestPrimaryState = MutableStateFlow(
        SpadControllerState(
            slot = SpadPlayerSlot.P1,
            deviceName = "On-Screen / Hardware",
            remoteAddress = "local",
            transport = "LOCAL",
            lastSeenMs = 0L
        )
    )
    val latestPrimaryState: StateFlow<SpadControllerState> = _latestPrimaryState.asStateFlow()

    @Volatile
    var swapCrossCircle: Boolean = false

    private val slotByClientKey = ConcurrentHashMap<String, SpadPlayerSlot>()
    private val playerStates = ConcurrentHashMap<SpadPlayerSlot, SpadControllerState>()
    private val lastButtonsBySlot = ConcurrentHashMap<SpadPlayerSlot, Int>()
    private val lastNavRepeatMs = ConcurrentHashMap<SpadPlayerSlot, Long>()

    fun dispatchVirtualButton(bit: Int, pressed: Boolean) {
        val current = _latestPrimaryState.value
        val nextMask = if (pressed) current.buttonsMask or bit else current.buttonsMask and bit.inv()
        val nextL2 = if (bit == SpadButtonBit.L2) (if (pressed) 1f else 0f) else current.l2
        val nextR2 = if (bit == SpadButtonBit.R2) (if (pressed) 1f else 0f) else current.r2
        val updated = current.copy(
            buttonsMask = nextMask,
            l2 = nextL2,
            r2 = nextR2,
            lastSeenMs = System.currentTimeMillis()
        )
        _latestPrimaryState.value = updated
        if (pressed) {
            emitRisingEdgeActions(SpadPlayerSlot.P1, bit)
        }
        _actions.tryEmit(
            ConsoleInputAction.LiveAxis(
                slot = SpadPlayerSlot.P1,
                lx = updated.lx,
                ly = updated.ly,
                rx = updated.rx,
                ry = updated.ry,
                buttonsMask = updated.buttonsMask
            )
        )
    }

    fun dispatchVirtualStick(lx: Float, ly: Float, isRight: Boolean = false) {
        val current = _latestPrimaryState.value
        val updated = if (isRight) {
            current.copy(rx = lx.coerceIn(-1f, 1f), ry = ly.coerceIn(-1f, 1f))
        } else {
            current.copy(lx = lx.coerceIn(-1f, 1f), ly = ly.coerceIn(-1f, 1f))
        }
        _latestPrimaryState.value = updated
        _actions.tryEmit(
            ConsoleInputAction.LiveAxis(
                slot = SpadPlayerSlot.P1,
                lx = updated.lx,
                ly = updated.ly,
                rx = updated.rx,
                ry = updated.ry,
                buttonsMask = updated.buttonsMask
            )
        )
    }

    fun handleHardwareKeyEvent(event: KeyEvent): Boolean {
        val bit = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> SpadButtonBit.DPAD_LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> SpadButtonBit.DPAD_RIGHT
            KeyEvent.KEYCODE_DPAD_UP -> SpadButtonBit.DPAD_UP
            KeyEvent.KEYCODE_DPAD_DOWN -> SpadButtonBit.DPAD_DOWN
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> SpadButtonBit.CROSS
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_ESCAPE -> SpadButtonBit.CIRCLE
            KeyEvent.KEYCODE_BUTTON_X -> SpadButtonBit.SQUARE
            KeyEvent.KEYCODE_BUTTON_Y -> SpadButtonBit.TRIANGLE
            KeyEvent.KEYCODE_BUTTON_L1 -> SpadButtonBit.L1
            KeyEvent.KEYCODE_BUTTON_R1 -> SpadButtonBit.R1
            KeyEvent.KEYCODE_BUTTON_L2 -> SpadButtonBit.L2
            KeyEvent.KEYCODE_BUTTON_R2 -> SpadButtonBit.R2
            KeyEvent.KEYCODE_BUTTON_THUMBL -> SpadButtonBit.L3
            KeyEvent.KEYCODE_BUTTON_THUMBR -> SpadButtonBit.R3
            KeyEvent.KEYCODE_BUTTON_START -> SpadButtonBit.OPTIONS
            KeyEvent.KEYCODE_BUTTON_SELECT -> SpadButtonBit.SHARE
            KeyEvent.KEYCODE_BUTTON_MODE -> SpadButtonBit.PS_HOME
            else -> return false
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0 || bit in DPAD_BITS) {
                dispatchVirtualButton(bit, true)
            }
            return true
        } else if (event.action == KeyEvent.ACTION_UP) {
            dispatchVirtualButton(bit, false)
            return true
        }
        return false
    }

    fun handleHardwareMotionEvent(event: MotionEvent): Boolean {
        val lx = deadzone(event.getAxisValue(MotionEvent.AXIS_X))
        val ly = deadzone(event.getAxisValue(MotionEvent.AXIS_Y))
        val rx = deadzone(event.getAxisValue(MotionEvent.AXIS_Z))
        val ry = deadzone(event.getAxisValue(MotionEvent.AXIS_RZ))
        val hatX = event.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = event.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val lTrigger = maxOf(
            event.getAxisValue(MotionEvent.AXIS_LTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_BRAKE)
        ).coerceIn(0f, 1f)
        val rTrigger = maxOf(
            event.getAxisValue(MotionEvent.AXIS_RTRIGGER),
            event.getAxisValue(MotionEvent.AXIS_GAS)
        ).coerceIn(0f, 1f)

        val current = _latestPrimaryState.value
        var mask = current.buttonsMask
        mask = setBit(mask, SpadButtonBit.L2, lTrigger > 0.45f)
        mask = setBit(mask, SpadButtonBit.R2, rTrigger > 0.45f)
        _latestPrimaryState.value = current.copy(
            lx = lx,
            ly = ly,
            rx = rx,
            ry = ry,
            l2 = lTrigger,
            r2 = rTrigger,
            buttonsMask = mask
        )

        val now = System.currentTimeMillis()
        val lastNav = lastNavRepeatMs[SpadPlayerSlot.P1] ?: 0L
        if (now - lastNav > 190L) {
            when {
                hatX < -0.5f || lx < -0.65f -> {
                    lastNavRepeatMs[SpadPlayerSlot.P1] = now
                    _actions.tryEmit(ConsoleInputAction.NavLeft)
                }
                hatX > 0.5f || lx > 0.65f -> {
                    lastNavRepeatMs[SpadPlayerSlot.P1] = now
                    _actions.tryEmit(ConsoleInputAction.NavRight)
                }
                hatY < -0.5f || ly < -0.65f -> {
                    lastNavRepeatMs[SpadPlayerSlot.P1] = now
                    _actions.tryEmit(ConsoleInputAction.NavUp)
                }
                hatY > 0.5f || ly > 0.65f -> {
                    lastNavRepeatMs[SpadPlayerSlot.P1] = now
                    _actions.tryEmit(ConsoleInputAction.NavDown)
                }
            }
        }
        return true
    }

    /**
     * Universal S!pad JSON decoder supporting:
     * 1. Full bitmask snapshot: {"buttons": 17, "lx": 0.5, "ly": -0.2, "rx": 0, "ry": 0, "l2": 0, "r2": 0}
     * 2. Button object/map snapshot: {"buttons": {"CROSS": true, "DPAD_LEFT": 1}, "leftX": 0.5, "leftY": 0}
     * 3. Event-based button press/release: {"type": "BUTTON", "button": "CROSS", "pressed": true}
     *    or {"btn": "A", "action": "DOWN"} / {"key": "DPAD_UP", "state": 1}
     * 4. Event-based joystick/trigger frames: {"type": "STICK", "stick": "LEFT", "x": 0.6, "y": -0.3}
     * 5. Flat boolean keys: {"cross": true, "dpad_left": true, "l1": false, ...}
     * 6. Handshake / hello frames: {"type": "HELLO", "device": "S!pad"}
     */
    fun ingestJsonFrame(rawJson: String, remoteAddress: String, transport: String) {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val deviceName = obj.optString("device", obj.optString("name", "S!pad Controller"))
            .ifBlank { "S!pad Controller" }
        val explicitSlot = obj.optInt("slot", obj.optInt("player", 0)).takeIf { it in 1..4 }
        val clientKey = buildStableClientKey(remoteAddress, explicitSlot)
        val existing = existingStateFor(clientKey)

        var buttonsMask = existing?.buttonsMask ?: 0
        var lx = existing?.lx ?: 0f
        var ly = existing?.ly ?: 0f
        var rx = existing?.rx ?: 0f
        var ry = existing?.ry ?: 0f
        var l2 = existing?.l2 ?: 0f
        var r2 = existing?.r2 ?: 0f

        val type = obj.optString("type", obj.optString("event", "")).trim().uppercase()

        // 1. Check bitmask or button map under "buttons" / "mask"
        val buttonsField = when {
            obj.has("buttons") -> obj.opt("buttons")
            obj.has("mask") -> obj.opt("mask")
            obj.has("buttonsMask") -> obj.opt("buttonsMask")
            else -> null
        }
        when (buttonsField) {
            is Number -> {
                buttonsMask = buttonsField.toInt()
            }
            is JSONObject -> {
                var mapMask = 0
                val keys = buttonsField.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val bit = buttonNameToBit(k)
                    if (bit != 0 && parsePressedValue(buttonsField.opt(k))) {
                        mapMask = mapMask or bit
                    }
                }
                buttonsMask = mapMask
            }
        }

        // 2. Check single-button or D-pad event format (preserves other held buttons!)
        val singleButtonName = firstNonBlankString(
            obj,
            "button", "btn", "key", "code", "id", "dpad", "direction", "control", "input"
        )
        if (singleButtonName != null) {
            val bit = buttonNameToBit(singleButtonName)
            if (bit != 0) {
                val pressed = parseEventPressed(obj)
                buttonsMask = setBit(buttonsMask, bit, pressed)
                if (bit == SpadButtonBit.L2) l2 = if (pressed) 1f else 0f
                if (bit == SpadButtonBit.R2) r2 = if (pressed) 1f else 0f
            }
        }

        // 3. Check flat boolean/numeric button keys directly on the root JSON object
        val rootKeys = obj.keys()
        while (rootKeys.hasNext()) {
            val k = rootKeys.next()
            if (k in RESERVED_JSON_KEYS) continue
            val bit = buttonNameToBit(k)
            if (bit != 0) {
                val rawVal = obj.opt(k)
                if (rawVal is Boolean || rawVal is Number) {
                    buttonsMask = setBit(buttonsMask, bit, parsePressedValue(rawVal))
                }
            }
        }

        // 4. Parse joystick axes (supports nested stick events AND flat keys)
        if (type in setOf("STICK", "JOYSTICK", "ANALOG", "AXIS", "LSTICK", "RSTICK", "LEFT_STICK", "RIGHT_STICK")) {
            val stickSide = obj.optString("stick", obj.optString("side", type)).uppercase()
            val sx = readNormalizedAxis(obj, "x", "axisX", "dx")
            val sy = readNormalizedAxis(obj, "y", "axisY", "dy")
            if (stickSide.contains("RIGHT") || stickSide == "R" || stickSide == "RSTICK") {
                if (sx != null) rx = sx
                if (sy != null) ry = sy
            } else {
                if (sx != null) lx = sx
                if (sy != null) ly = sy
            }
        }

        readNormalizedAxis(obj, "lx", "leftX", "left_x", "lStickX", "axisX", "ax")?.let { lx = it }
        readNormalizedAxis(obj, "ly", "leftY", "left_y", "lStickY", "axisY", "ay")?.let { ly = it }
        readNormalizedAxis(obj, "rx", "rightX", "right_x", "rStickX")?.let { rx = it }
        readNormalizedAxis(obj, "ry", "rightY", "right_y", "rStickY")?.let { ry = it }

        // Handle optional nested leftStick / rightStick objects
        obj.optJSONObject("leftStick")?.let { ls ->
            readNormalizedAxis(ls, "x", "lx")?.let { lx = it }
            readNormalizedAxis(ls, "y", "ly")?.let { ly = it }
        }
        obj.optJSONObject("rightStick")?.let { rs ->
            readNormalizedAxis(rs, "x", "rx")?.let { rx = it }
            readNormalizedAxis(rs, "y", "ry")?.let { ry = it }
        }

        // 5. Parse analog triggers L2 / R2
        if (type == "TRIGGER") {
            val trig = obj.optString("trigger", obj.optString("button", "")).uppercase()
            val v = readNormalizedTrigger(obj, "value", "pressure", "amount")
            if (v != null) {
                if (trig.contains("L")) l2 = v else if (trig.contains("R")) r2 = v
            }
        }
        readNormalizedTrigger(obj, "l2", "lt", "leftTrigger", "l2Value")?.let { l2 = it }
        readNormalizedTrigger(obj, "r2", "rt", "rightTrigger", "r2Value")?.let { r2 = it }

        // Keep digital L2/R2 bits and analog triggers synchronized
        if (l2 > 0.45f) buttonsMask = buttonsMask or SpadButtonBit.L2
        else if (obj.has("l2") || obj.has("lt") || obj.has("leftTrigger")) buttonsMask = buttonsMask and SpadButtonBit.L2.inv()
        if (r2 > 0.45f) buttonsMask = buttonsMask or SpadButtonBit.R2
        else if (obj.has("r2") || obj.has("rt") || obj.has("rightTrigger")) buttonsMask = buttonsMask and SpadButtonBit.R2.inv()

        _lastPacketSummary.value = "$transport JSON (${rawJson.take(56)})"

        ingestNormalizedFrame(
            clientKey = clientKey,
            deviceName = deviceName,
            remoteAddress = remoteAddress,
            transport = transport,
            buttonsMask = buttonsMask,
            lx = lx,
            ly = ly,
            rx = rx,
            ry = ry,
            l2 = l2,
            r2 = r2,
            preferredSlot = explicitSlot
        )
    }

    /**
     * Plain-text UDP/WebSocket command decoder for simple S!pad packet formats:
     * Examples:
     * - "CROSS:1", "CROSS:0", "DPAD_LEFT:DOWN", "DPAD_LEFT:UP"
     * - "BTN:A:1", "KEY:TRIANGLE:0"
     * - "LSTICK:0.5,-0.3", "RSTICK:-0.2,0.8", "STICK:L:0.5:-0.2"
     * - "L2:0.9", "R2:1.0"
     */
    fun ingestTextCommand(rawText: String, remoteAddress: String, transport: String): Boolean {
        val text = rawText.trim()
        if (text.isEmpty()) return false

        val clientKey = buildStableClientKey(remoteAddress, null)
        val existing = existingStateFor(clientKey)
        var buttonsMask = existing?.buttonsMask ?: 0
        var lx = existing?.lx ?: 0f
        var ly = existing?.ly ?: 0f
        var rx = existing?.rx ?: 0f
        var ry = existing?.ry ?: 0f
        var l2 = existing?.l2 ?: 0f
        var r2 = existing?.r2 ?: 0f

        val parts = text.split(":", "=", " ", ",").filter { it.isNotBlank() }
        if (parts.isEmpty()) return false

        val head = parts[0].uppercase()
        var handled = false

        when {
            head in setOf("LSTICK", "LEFT_STICK", "LS", "STICK_L", "JOY", "JOYSTICK") && parts.size >= 3 -> {
                val x = normalizeAxisValue(parts[1].toFloatOrNull() ?: return false)
                val y = normalizeAxisValue(parts[2].toFloatOrNull() ?: return false)
                lx = x
                ly = y
                handled = true
            }
            head in setOf("RSTICK", "RIGHT_STICK", "RS", "STICK_R") && parts.size >= 3 -> {
                val x = normalizeAxisValue(parts[1].toFloatOrNull() ?: return false)
                val y = normalizeAxisValue(parts[2].toFloatOrNull() ?: return false)
                rx = x
                ry = y
                handled = true
            }
            head == "STICK" && parts.size >= 4 -> {
                val side = parts[1].uppercase()
                val x = normalizeAxisValue(parts[2].toFloatOrNull() ?: return false)
                val y = normalizeAxisValue(parts[3].toFloatOrNull() ?: return false)
                if (side.startsWith("R")) {
                    rx = x; ry = y
                } else {
                    lx = x; ly = y
                }
                handled = true
            }
            head in setOf("BTN", "BUTTON", "KEY", "DPAD") && parts.size >= 2 -> {
                val bit = buttonNameToBit(parts[1])
                if (bit != 0) {
                    val pressed = if (parts.size >= 3) parsePressedToken(parts[2]) else true
                    buttonsMask = setBit(buttonsMask, bit, pressed)
                    handled = true
                }
            }
            head in setOf("L2", "LT") && parts.size >= 2 -> {
                val num = parts[1].toFloatOrNull()
                if (num != null) {
                    l2 = normalizeTriggerValue(num)
                    buttonsMask = setBit(buttonsMask, SpadButtonBit.L2, l2 > 0.45f)
                } else {
                    val pressed = parsePressedToken(parts[1])
                    l2 = if (pressed) 1f else 0f
                    buttonsMask = setBit(buttonsMask, SpadButtonBit.L2, pressed)
                }
                handled = true
            }
            head in setOf("R2", "RT") && parts.size >= 2 -> {
                val num = parts[1].toFloatOrNull()
                if (num != null) {
                    r2 = normalizeTriggerValue(num)
                    buttonsMask = setBit(buttonsMask, SpadButtonBit.R2, r2 > 0.45f)
                } else {
                    val pressed = parsePressedToken(parts[1])
                    r2 = if (pressed) 1f else 0f
                    buttonsMask = setBit(buttonsMask, SpadButtonBit.R2, pressed)
                }
                handled = true
            }
            else -> {
                val bit = buttonNameToBit(head)
                if (bit != 0) {
                    val pressed = if (parts.size >= 2) parsePressedToken(parts[1]) else true
                    buttonsMask = setBit(buttonsMask, bit, pressed)
                    handled = true
                }
            }
        }

        if (!handled) return false

        _lastPacketSummary.value = "$transport TEXT ($text)"
        ingestNormalizedFrame(
            clientKey = clientKey,
            deviceName = existing?.deviceName ?: "S!pad Controller",
            remoteAddress = remoteAddress,
            transport = transport,
            buttonsMask = buttonsMask,
            lx = lx,
            ly = ly,
            rx = rx,
            ry = ry,
            l2 = l2,
            r2 = r2
        )
        return true
    }

    /**
     * Compact binary gamepad packet format:
     * Full 10-byte binary frame: [magic 'S','P'][uint16 buttons LE][int8 lx][int8 ly][int8 rx][int8 ry][uint8 l2][uint8 r2]
     * Extended 12-byte binary frame: [magic 'S','P'][uint32 buttons LE][int8 lx][int8 ly][int8 rx][int8 ry][uint8 l2][uint8 r2]
     * Fallback 4-byte raw little-endian button bitmask.
     */
    fun ingestBinaryFrame(bytes: ByteArray, length: Int, remoteAddress: String, transport: String) {
        if (length < 4) return
        val bb = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)

        var buttons: Int
        var lx = 0f
        var ly = 0f
        var rx = 0f
        var ry = 0f
        var l2 = 0f
        var r2 = 0f

        if (length >= 12 && bytes[0] == 0x53.toByte() && bytes[1] == 0x50.toByte()) {
            bb.position(2)
            buttons = bb.int
            lx = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            ly = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            rx = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            ry = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            l2 = ((bb.get().toInt() and 0xFF) / 255f).coerceIn(0f, 1f)
            r2 = ((bb.get().toInt() and 0xFF) / 255f).coerceIn(0f, 1f)
        } else if (length >= 10 && bytes[0] == 0x53.toByte() && bytes[1] == 0x50.toByte()) {
            bb.position(2)
            buttons = bb.short.toInt() and 0xFFFF
            lx = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            ly = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            rx = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            ry = (bb.get().toFloat() / 127f).coerceIn(-1f, 1f)
            l2 = ((bb.get().toInt() and 0xFF) / 255f).coerceIn(0f, 1f)
            r2 = ((bb.get().toInt() and 0xFF) / 255f).coerceIn(0f, 1f)
        } else {
            buttons = bb.int
        }

        if (l2 > 0.45f) buttons = buttons or SpadButtonBit.L2
        if (r2 > 0.45f) buttons = buttons or SpadButtonBit.R2

        _lastPacketSummary.value = "$transport BIN (${length}B mask=0x${buttons.toString(16).uppercase()})"

        ingestNormalizedFrame(
            clientKey = buildStableClientKey(remoteAddress, null),
            deviceName = "S!pad Controller",
            remoteAddress = remoteAddress,
            transport = transport,
            buttonsMask = buttons,
            lx = lx,
            ly = ly,
            rx = rx,
            ry = ry,
            l2 = l2,
            r2 = r2
        )
    }

    fun ingestNormalizedFrame(
        clientKey: String,
        deviceName: String,
        remoteAddress: String,
        transport: String,
        buttonsMask: Int,
        lx: Float,
        ly: Float,
        rx: Float,
        ry: Float,
        l2: Float,
        r2: Float,
        preferredSlot: Int? = null
    ) {
        val now = System.currentTimeMillis()
        var isNewConnection = false
        val slot = slotByClientKey.getOrPut(clientKey) {
            isNewConnection = true
            preferredSlot?.let { num -> SpadPlayerSlot.entries.firstOrNull { it.slotNumber == num } }
                ?: assignNextAvailableSlot()
        }

        val state = SpadControllerState(
            slot = slot,
            deviceName = deviceName,
            remoteAddress = remoteAddress,
            transport = transport,
            lastSeenMs = now,
            buttonsMask = buttonsMask,
            lx = deadzone(lx),
            ly = deadzone(ly),
            rx = deadzone(rx),
            ry = deadzone(ry),
            l2 = l2.coerceIn(0f, 1f),
            r2 = r2.coerceIn(0f, 1f)
        )

        playerStates[slot] = state
        if (slot == SpadPlayerSlot.P1 || playerStates.size == 1) {
            _latestPrimaryState.value = state
        }
        _players.value = playerStates.values.sortedBy { it.slot.slotNumber }

        if (isNewConnection) {
            _connectionEvents.tryEmit(
                PlayerConnectionEvent(
                    slot = slot,
                    deviceName = deviceName,
                    transport = transport,
                    connected = true
                )
            )
        }

        val prevMask = lastButtonsBySlot.put(slot, buttonsMask) ?: 0
        val risingEdge = buttonsMask and prevMask.inv()
        if (risingEdge != 0) {
            emitRisingEdgeActions(slot, risingEdge)
            if ((risingEdge and DPAD_MASK) != 0) {
                lastNavRepeatMs[slot] = now
            }
        }

        // Stick AND held-D-Pad XMB navigation with repeat throttle
        val lastNav = lastNavRepeatMs[slot] ?: 0L
        if (now - lastNav > 195L) {
            val heldLeft = (buttonsMask and SpadButtonBit.DPAD_LEFT) != 0 && (risingEdge and SpadButtonBit.DPAD_LEFT) == 0
            val heldRight = (buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0 && (risingEdge and SpadButtonBit.DPAD_RIGHT) == 0
            val heldUp = (buttonsMask and SpadButtonBit.DPAD_UP) != 0 && (risingEdge and SpadButtonBit.DPAD_UP) == 0
            val heldDown = (buttonsMask and SpadButtonBit.DPAD_DOWN) != 0 && (risingEdge and SpadButtonBit.DPAD_DOWN) == 0

            when {
                heldLeft || state.lx < -0.62f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavLeft)
                }
                heldRight || state.lx > 0.62f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavRight)
                }
                heldUp || state.ly < -0.62f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavUp)
                }
                heldDown || state.ly > 0.62f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavDown)
                }
            }
        }

        _actions.tryEmit(
            ConsoleInputAction.LiveAxis(
                slot = slot,
                lx = state.lx,
                ly = state.ly,
                rx = state.rx,
                ry = state.ry,
                buttonsMask = state.buttonsMask
            )
        )
    }

    fun pruneStalePlayers(timeoutMs: Long = 20_000L) {
        val cutoff = System.currentTimeMillis() - timeoutMs
        var changed = false
        val staleKeys = slotByClientKey.entries.filter { (_, slot) ->
            val st = playerStates[slot]
            st != null && st.lastSeenMs < cutoff
        }
        for ((key, slot) in staleKeys) {
            slotByClientKey.remove(key)
            val removed = playerStates.remove(slot)
            lastButtonsBySlot.remove(slot)
            if (removed != null) {
                changed = true
                _connectionEvents.tryEmit(
                    PlayerConnectionEvent(slot, removed.deviceName, removed.transport, connected = false)
                )
            }
        }
        if (changed) {
            _players.value = playerStates.values.sortedBy { it.slot.slotNumber }
        }
    }

    fun buttonNameToBit(rawName: String): Int {
        val key = rawName.trim().uppercase()
            .replace("-", "_")
            .replace(" ", "_")
            .removePrefix("KEYCODE_")
            .removePrefix("BUTTON_")
            .removePrefix("BTN_")
            .removePrefix("KEY_")

        return when (key) {
            "CROSS", "A", "SOUTH", "CONFIRM", "ENTER", "OK", "SELECT_CONFIRM", "✕", "X_CROSS" -> SpadButtonBit.CROSS
            "CIRCLE", "B", "O", "EAST", "BACK", "CANCEL", "○" -> SpadButtonBit.CIRCLE
            "SQUARE", "SQ", "WEST", "X", "□" -> SpadButtonBit.SQUARE
            "TRIANGLE", "TRI", "Y", "NORTH", "△" -> SpadButtonBit.TRIANGLE
            "DPAD_UP", "UP", "D_UP", "PAD_UP" -> SpadButtonBit.DPAD_UP
            "DPAD_DOWN", "DOWN", "D_DOWN", "PAD_DOWN" -> SpadButtonBit.DPAD_DOWN
            "DPAD_LEFT", "LEFT", "D_LEFT", "PAD_LEFT" -> SpadButtonBit.DPAD_LEFT
            "DPAD_RIGHT", "RIGHT", "D_RIGHT", "PAD_RIGHT" -> SpadButtonBit.DPAD_RIGHT
            "L1", "LB", "LEFT_BUMPER", "L_SHOULDER", "SHOULDER_L" -> SpadButtonBit.L1
            "R1", "RB", "RIGHT_BUMPER", "R_SHOULDER", "SHOULDER_R" -> SpadButtonBit.R1
            "L2", "LT", "LEFT_TRIGGER" -> SpadButtonBit.L2
            "R2", "RT", "RIGHT_TRIGGER" -> SpadButtonBit.R2
            "L3", "LS", "THUMBL", "LEFT_THUMB", "LEFT_STICK_CLICK" -> SpadButtonBit.L3
            "R3", "RS", "THUMBR", "RIGHT_THUMB", "RIGHT_STICK_CLICK" -> SpadButtonBit.R3
            "OPTIONS", "START", "MENU", "PAUSE", "PLUS" -> SpadButtonBit.OPTIONS
            "SHARE", "SELECT", "CREATE", "MINUS", "VIEW" -> SpadButtonBit.SHARE
            "PS", "PS_HOME", "HOME", "GUIDE", "MODE" -> SpadButtonBit.PS_HOME
            else -> 0
        }
    }

    fun clearAllForTesting() {
        slotByClientKey.clear()
        playerStates.clear()
        lastButtonsBySlot.clear()
        lastNavRepeatMs.clear()
        _players.value = emptyList()
        _latestPrimaryState.value = SpadControllerState(
            slot = SpadPlayerSlot.P1,
            deviceName = "On-Screen / Hardware",
            remoteAddress = "local",
            transport = "LOCAL",
            lastSeenMs = 0L
        )
    }

    private fun buildStableClientKey(remoteAddress: String, explicitSlot: Int?): String {
        val normalizedIp = when (remoteAddress.trim()) {
            "127.0.0.1", "::1", "0:0:0:0:0:0:0:1", "localhost" -> "local_spad"
            else -> remoteAddress.trim()
        }
        return if (explicitSlot != null) "$normalizedIp:slot$explicitSlot" else normalizedIp
    }

    private fun existingStateFor(clientKey: String): SpadControllerState? {
        val slot = slotByClientKey[clientKey] ?: return null
        return playerStates[slot]
    }

    private fun assignNextAvailableSlot(): SpadPlayerSlot {
        val used = playerStates.keys
        return SpadPlayerSlot.entries.firstOrNull { it !in used } ?: SpadPlayerSlot.P4
    }

    private fun emitRisingEdgeActions(slot: SpadPlayerSlot, risingMask: Int) {
        val confirmBit = if (swapCrossCircle) SpadButtonBit.CIRCLE else SpadButtonBit.CROSS
        val backBit = if (swapCrossCircle) SpadButtonBit.CROSS else SpadButtonBit.CIRCLE

        if ((risingMask and SpadButtonBit.DPAD_LEFT) != 0) _actions.tryEmit(ConsoleInputAction.NavLeft)
        if ((risingMask and SpadButtonBit.DPAD_RIGHT) != 0) _actions.tryEmit(ConsoleInputAction.NavRight)
        if ((risingMask and SpadButtonBit.DPAD_UP) != 0) _actions.tryEmit(ConsoleInputAction.NavUp)
        if ((risingMask and SpadButtonBit.DPAD_DOWN) != 0) _actions.tryEmit(ConsoleInputAction.NavDown)
        if ((risingMask and confirmBit) != 0) _actions.tryEmit(ConsoleInputAction.Confirm)
        if ((risingMask and backBit) != 0) _actions.tryEmit(ConsoleInputAction.Back)
        if ((risingMask and SpadButtonBit.L1) != 0) _actions.tryEmit(ConsoleInputAction.TabPrev)
        if ((risingMask and SpadButtonBit.R1) != 0) _actions.tryEmit(ConsoleInputAction.TabNext)
        if ((risingMask and SpadButtonBit.TRIANGLE) != 0) _actions.tryEmit(ConsoleInputAction.TogglePotato)
        if ((risingMask and SpadButtonBit.OPTIONS) != 0) {
            _actions.tryEmit(ConsoleInputAction.Pause)
            _actions.tryEmit(ConsoleInputAction.OpenQuickMenu)
        } else if ((risingMask and SpadButtonBit.SQUARE) != 0) {
            _actions.tryEmit(ConsoleInputAction.OpenQuickMenu)
        }
        if ((risingMask and SpadButtonBit.PS_HOME) != 0) {
            _actions.tryEmit(ConsoleInputAction.Home)
        }
    }

    private fun parseEventPressed(obj: JSONObject): Boolean {
        if (obj.has("pressed")) return parsePressedValue(obj.opt("pressed"))
        if (obj.has("down")) return parsePressedValue(obj.opt("down"))
        if (obj.has("isPressed")) return parsePressedValue(obj.opt("isPressed"))
        if (obj.has("state")) return parsePressedValue(obj.opt("state"))
        if (obj.has("value")) return parsePressedValue(obj.opt("value"))
        if (obj.has("action")) return parsePressedToken(obj.optString("action", "DOWN"))
        val type = obj.optString("type", "").uppercase()
        if (type.contains("UP") || type.contains("RELEASE")) return false
        return true
    }

    private fun parsePressedValue(raw: Any?): Boolean {
        return when (raw) {
            is Boolean -> raw
            is Number -> raw.toDouble() > 0.0
            is String -> parsePressedToken(raw)
            else -> false
        }
    }

    private fun parsePressedToken(token: String): Boolean {
        val norm = token.trim().uppercase()
        return when (norm) {
            "1", "TRUE", "DOWN", "PRESS", "PRESSED", "ON", "HOLD", "ACTIVE" -> true
            "0", "FALSE", "UP", "RELEASE", "RELEASED", "OFF", "IDLE" -> false
            else -> (norm.toFloatOrNull() ?: 0f) > 0.2f
        }
    }

    private fun firstNonBlankString(obj: JSONObject, vararg keys: String): String? {
        for (k in keys) {
            if (obj.has(k)) {
                val s = obj.optString(k, "").trim()
                if (s.isNotEmpty() && s != "null") return s
            }
        }
        return null
    }

    private fun readNormalizedAxis(obj: JSONObject, vararg keys: String): Float? {
        for (k in keys) {
            if (obj.has(k)) {
                val raw = obj.optDouble(k, Double.NaN)
                if (!raw.isNaN()) return normalizeAxisValue(raw.toFloat())
            }
        }
        return null
    }

    private fun readNormalizedTrigger(obj: JSONObject, vararg keys: String): Float? {
        for (k in keys) {
            if (obj.has(k)) {
                val raw = obj.optDouble(k, Double.NaN)
                if (!raw.isNaN()) return normalizeTriggerValue(raw.toFloat())
            }
        }
        return null
    }

    private fun normalizeAxisValue(v: Float): Float {
        val scaled = when {
            abs(v) > 128f -> v / 32767f
            abs(v) > 1.05f -> v / 127f
            else -> v
        }
        return scaled.coerceIn(-1f, 1f)
    }

    private fun normalizeTriggerValue(v: Float): Float {
        val scaled = when {
            v > 1.05f -> v / 255f
            else -> v
        }
        return scaled.coerceIn(0f, 1f)
    }

    private fun setBit(mask: Int, bit: Int, enabled: Boolean): Int {
        return if (enabled) mask or bit else mask and bit.inv()
    }

    private fun deadzone(v: Float): Float = if (abs(v) < 0.14f) 0f else v.coerceIn(-1f, 1f)

    private val DPAD_BITS = setOf(
        SpadButtonBit.DPAD_LEFT,
        SpadButtonBit.DPAD_RIGHT,
        SpadButtonBit.DPAD_UP,
        SpadButtonBit.DPAD_DOWN
    )

    private const val DPAD_MASK =
        SpadButtonBit.DPAD_LEFT or SpadButtonBit.DPAD_RIGHT or SpadButtonBit.DPAD_UP or SpadButtonBit.DPAD_DOWN

    private val RESERVED_JSON_KEYS = setOf(
        "type", "event", "device", "name", "slot", "player", "buttons", "mask", "buttonsMask",
        "button", "btn", "key", "code", "id", "dpad", "direction", "control", "input",
        "pressed", "down", "isPressed", "state", "value", "action",
        "lx", "ly", "rx", "ry", "leftX", "leftY", "rightX", "rightY", "left_x", "left_y",
        "right_x", "right_y", "x", "y", "axisX", "axisY", "ax", "ay", "l2", "r2", "lt", "rt",
        "leftTrigger", "rightTrigger", "leftStick", "rightStick", "stick", "side", "trigger"
    )
}
