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
 * - S!pad UDP (9090) & WebSocket (8765) network receivers
 * - Physical Bluetooth / USB gamepads (KeyEvent / MotionEvent)
 * - Built-in Virtual DualShock 4 Touch Overlay
 * - Optional ConsoleSInputService (AccessibilityService) external bridge
 */
object ControllerInputBus {

    private val _actions = MutableSharedFlow<ConsoleInputAction>(extraBufferCapacity = 64)
    val actions: SharedFlow<ConsoleInputAction> = _actions.asSharedFlow()

    private val _connectionEvents = MutableSharedFlow<PlayerConnectionEvent>(extraBufferCapacity = 16)
    val connectionEvents: SharedFlow<PlayerConnectionEvent> = _connectionEvents.asSharedFlow()

    private val _players = MutableStateFlow<List<SpadControllerState>>(emptyList())
    val players: StateFlow<List<SpadControllerState>> = _players.asStateFlow()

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
        val updated = current.copy(buttonsMask = nextMask, lastSeenMs = System.currentTimeMillis())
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
            KeyEvent.KEYCODE_BUTTON_START -> SpadButtonBit.OPTIONS
            else -> return false
        }

        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0 || bit in setOf(
                    SpadButtonBit.DPAD_LEFT, SpadButtonBit.DPAD_RIGHT,
                    SpadButtonBit.DPAD_UP, SpadButtonBit.DPAD_DOWN
                )
            ) {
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

        dispatchVirtualStick(lx, ly, isRight = false)
        dispatchVirtualStick(rx, ry, isRight = true)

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

    fun ingestJsonFrame(rawJson: String, remoteAddress: String, transport: String) {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return
        val buttons = obj.optInt("buttons", 0)
        val lx = obj.optDouble("lx", 0.0).toFloat().coerceIn(-1f, 1f)
        val ly = obj.optDouble("ly", 0.0).toFloat().coerceIn(-1f, 1f)
        val rx = obj.optDouble("rx", 0.0).toFloat().coerceIn(-1f, 1f)
        val ry = obj.optDouble("ry", 0.0).toFloat().coerceIn(-1f, 1f)
        val l2 = obj.optDouble("l2", 0.0).toFloat().coerceIn(0f, 1f)
        val r2 = obj.optDouble("r2", 0.0).toFloat().coerceIn(0f, 1f)
        val name = obj.optString("device", obj.optString("name", "S!pad Controller"))

        ingestNormalizedFrame(
            clientKey = "$remoteAddress:$name",
            deviceName = name,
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

    /**
     * Compact binary gamepad packet format:
     * Bytes [0..1]: Optional magic 0x53, 0x50 ("SP") or raw 4-byte little-endian bitmask.
     * Full 10-byte binary frame: [magic 'S','P'][uint16 buttons LE][int8 lx][int8 ly][int8 rx][int8 ry][uint8 l2][uint8 r2]
     */
    fun ingestBinaryFrame(bytes: ByteArray, length: Int, remoteAddress: String, transport: String) {
        if (length < 4) return
        val bb = ByteBuffer.wrap(bytes, 0, length).order(ByteOrder.LITTLE_ENDIAN)

        val buttons: Int
        var lx = 0f
        var ly = 0f
        var rx = 0f
        var ry = 0f
        var l2 = 0f
        var r2 = 0f

        if (length >= 10 && bytes[0] == 0x53.toByte() && bytes[1] == 0x50.toByte()) {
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

        ingestNormalizedFrame(
            clientKey = "$remoteAddress:binary",
            deviceName = "S!pad Binary Pad",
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
        r2: Float
    ) {
        val now = System.currentTimeMillis()
        var isNewConnection = false
        val slot = slotByClientKey.getOrPut(clientKey) {
            isNewConnection = true
            assignNextAvailableSlot()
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
            l2 = l2,
            r2 = r2
        )

        playerStates[slot] = state
        if (slot == SpadPlayerSlot.P1) {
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
        }

        // Stick-based XMB navigation with repeat throttle
        val lastNav = lastNavRepeatMs[slot] ?: 0L
        if (now - lastNav > 210L) {
            when {
                state.lx < -0.68f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavLeft)
                }
                state.lx > 0.68f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavRight)
                }
                state.ly < -0.68f -> {
                    lastNavRepeatMs[slot] = now
                    _actions.tryEmit(ConsoleInputAction.NavUp)
                }
                state.ly > 0.68f -> {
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
        if ((risingMask and (SpadButtonBit.SQUARE or SpadButtonBit.OPTIONS)) != 0) {
            _actions.tryEmit(ConsoleInputAction.OpenQuickMenu)
        }
    }

    private fun deadzone(v: Float): Float = if (abs(v) < 0.14f) 0f else v.coerceIn(-1f, 1f)
}
