package com.example.engine

import com.example.model.SpadButtonBit
import kotlin.random.Random

/**
 * Pure-Kotlin Built-In CHIP-8 / Super-CHIP Virtual Console Core.
 * Runs bundled classic cartridges AND any user-loaded .ch8 / .c8 / .sc8 / .rom file
 * directly inside ConsoleS with zero external emulator apps required.
 */
class Chip8VirtualConsole {

    data class BundledCartridge(
        val id: String,
        val title: String,
        val subtitle: String,
        val controlsHint: String,
        val romBytes: ByteArray
    )

    data class FrameSnapshot(
        val title: String = "",
        val width: Int = 64,
        val height: Int = 32,
        val pixels: BooleanArray = BooleanArray(64 * 32),
        val crtScanlines: Boolean = true,
        val paused: Boolean = false,
        val hasSaveState: Boolean = false,
        val controlsHint: String = "D-Pad / Stick: Move • ✕: Action • ○: Exit",
        val romSizeBytes: Int = 0
    )

    private data class SaveState(
        val memory: ByteArray,
        val v: IntArray,
        val iReg: Int,
        val pc: Int,
        val sp: Int,
        val stack: IntArray,
        val delayTimer: Int,
        val soundTimer: Int,
        val highRes: Boolean,
        val display: BooleanArray
    )

    private val memory = ByteArray(4096)
    private val v = IntArray(16)
    private var iReg = 0
    private var pc = PROGRAM_START
    private val stack = IntArray(16)
    private var sp = 0
    private var delayTimer = 0
    private var soundTimer = 0
    private val keys = BooleanArray(16)
    private var highRes = false
    private var display = BooleanArray(64 * 32)
    private var waitingForKeyReg = -1

    private var currentTitle = ""
    private var currentHint = "D-Pad / Stick: Move • ✕: Action • ○: Exit"
    private var currentRomBytes: ByteArray = ByteArray(0)
    private var savedState: SaveState? = null

    var crtScanlines: Boolean = true
    var isPaused: Boolean = false

    fun loadRom(title: String, romBytes: ByteArray, controlsHint: String = "D-Pad / Stick: Move • ✕: Action • ○: Exit"): Boolean {
        if (romBytes.isEmpty() || romBytes.size > (4096 - PROGRAM_START)) {
            return false
        }
        currentTitle = title
        currentHint = controlsHint
        currentRomBytes = romBytes.copyOf()
        savedState = null
        resetInternal()
        return true
    }

    fun reset() {
        if (currentRomBytes.isNotEmpty()) {
            resetInternal()
        }
    }

    private fun resetInternal() {
        memory.fill(0)
        FONT_SET.copyInto(memory, FONT_START)
        currentRomBytes.copyInto(memory, PROGRAM_START)
        v.fill(0)
        iReg = 0
        pc = PROGRAM_START
        stack.fill(0)
        sp = 0
        delayTimer = 0
        soundTimer = 0
        keys.fill(false)
        highRes = false
        display = BooleanArray(64 * 32)
        waitingForKeyReg = -1
        isPaused = false
    }

    fun saveState(): Boolean {
        if (currentRomBytes.isEmpty()) return false
        savedState = SaveState(
            memory = memory.copyOf(),
            v = v.copyOf(),
            iReg = iReg,
            pc = pc,
            sp = sp,
            stack = stack.copyOf(),
            delayTimer = delayTimer,
            soundTimer = soundTimer,
            highRes = highRes,
            display = display.copyOf()
        )
        return true
    }

    fun loadState(): Boolean {
        val st = savedState ?: return false
        st.memory.copyInto(memory)
        st.v.copyInto(v)
        iReg = st.iReg
        pc = st.pc
        sp = st.sp
        st.stack.copyInto(stack)
        delayTimer = st.delayTimer
        soundTimer = st.soundTimer
        highRes = st.highRes
        display = st.display.copyOf()
        waitingForKeyReg = -1
        return true
    }

    fun applyGamepadInput(buttonsMask: Int, lx: Float, ly: Float) {
        keys.fill(false)
        val up = (buttonsMask and SpadButtonBit.DPAD_UP) != 0 || ly < -0.45f
        val down = (buttonsMask and SpadButtonBit.DPAD_DOWN) != 0 || ly > 0.45f
        val left = (buttonsMask and SpadButtonBit.DPAD_LEFT) != 0 || lx < -0.45f
        val right = (buttonsMask and SpadButtonBit.DPAD_RIGHT) != 0 || lx > 0.45f
        val cross = (buttonsMask and SpadButtonBit.CROSS) != 0
        val square = (buttonsMask and SpadButtonBit.SQUARE) != 0
        val triangle = (buttonsMask and SpadButtonBit.TRIANGLE) != 0
        val l1 = (buttonsMask and SpadButtonBit.L1) != 0
        val r1 = (buttonsMask and SpadButtonBit.R1) != 0

        // Standard CHIP-8 arcade keypad layout mapped ergonomically to DualShock/S!pad:
        // 2=Up, 8=Down, 4=Left, 6=Right, 5=Primary Action (Cross), 1/Q/W/E=Alt actions
        keys[0x2] = up
        keys[0x8] = down
        keys[0x4] = left
        keys[0x6] = right
        keys[0x5] = cross
        keys[0x7] = square
        keys[0x1] = l1 || up
        keys[0x4] = left || (buttonsMask and SpadButtonBit.L2) != 0
        keys[0x9] = r1 || triangle
        keys[0xA] = square
        keys[0xB] = cross

        if (waitingForKeyReg >= 0) {
            val pressedKey = keys.indexOfFirst { it }
            if (pressedKey >= 0) {
                v[waitingForKeyReg] = pressedKey
                waitingForKeyReg = -1
            }
        }
    }

    /**
     * Advances 1/60th of a second (default ~12 CPU instructions + 60Hz timers).
     * Returns true if the piezo buzzer should emit a short retro beep.
     */
    fun stepFrame(cyclesPerFrame: Int = 12): Boolean {
        if (isPaused || currentRomBytes.isEmpty()) return false
        repeat(cyclesPerFrame) {
            if (waitingForKeyReg >= 0) return@repeat
            executeNextOpcode()
        }
        if (delayTimer > 0) delayTimer--
        val shouldBeep = soundTimer > 0
        if (soundTimer > 0) soundTimer--
        return shouldBeep
    }

    fun snapshot(): FrameSnapshot {
        val w = if (highRes) 128 else 64
        val h = if (highRes) 64 else 32
        return FrameSnapshot(
            title = currentTitle,
            width = w,
            height = h,
            pixels = display.copyOf(),
            crtScanlines = crtScanlines,
            paused = isPaused,
            hasSaveState = savedState != null,
            controlsHint = currentHint,
            romSizeBytes = currentRomBytes.size
        )
    }

    private fun executeNextOpcode() {
        if (pc < 0 || pc + 1 >= memory.size) {
            pc = PROGRAM_START
            return
        }
        val hi = memory[pc].toInt() and 0xFF
        val lo = memory[pc + 1].toInt() and 0xFF
        val opcode = (hi shl 8) or lo
        pc = (pc + 2) and 0xFFF

        val nnn = opcode and 0x0FFF
        val nn = opcode and 0x00FF
        val n = opcode and 0x000F
        val x = (opcode shr 8) and 0x000F
        val y = (opcode shr 4) and 0x000F

        val dispW = if (highRes) 128 else 64
        val dispH = if (highRes) 64 else 32

        when (opcode and 0xF000) {
            0x0000 -> when {
                opcode == 0x00E0 -> display.fill(false)
                opcode == 0x00EE -> {
                    if (sp > 0) {
                        sp--
                        pc = stack[sp]
                    }
                }
                opcode == 0x00FE -> {
                    highRes = false
                    display = BooleanArray(64 * 32)
                }
                opcode == 0x00FF -> {
                    highRes = true
                    display = BooleanArray(128 * 64)
                }
                (opcode and 0xFFF0) == 0x00C0 -> {
                    // Super-CHIP scroll down N lines
                    val lines = n
                    if (lines > 0 && lines < dispH) {
                        for (row in (dispH - 1) downTo lines) {
                            System.arraycopy(display, (row - lines) * dispW, display, row * dispW, dispW)
                        }
                        display.fill(false, 0, lines * dispW)
                    }
                }
            }
            0x1000 -> pc = nnn
            0x2000 -> {
                if (sp < stack.size) {
                    stack[sp] = pc
                    sp++
                }
                pc = nnn
            }
            0x3000 -> if (v[x] == nn) pc = (pc + 2) and 0xFFF
            0x4000 -> if (v[x] != nn) pc = (pc + 2) and 0xFFF
            0x5000 -> if (v[x] == v[y]) pc = (pc + 2) and 0xFFF
            0x6000 -> v[x] = nn
            0x7000 -> v[x] = (v[x] + nn) and 0xFF
            0x8000 -> when (n) {
                0x0 -> v[x] = v[y]
                0x1 -> v[x] = (v[x] or v[y]) and 0xFF
                0x2 -> v[x] = (v[x] and v[y]) and 0xFF
                0x3 -> v[x] = (v[x] xor v[y]) and 0xFF
                0x4 -> {
                    val sum = v[x] + v[y]
                    v[0xF] = if (sum > 0xFF) 1 else 0
                    v[x] = sum and 0xFF
                }
                0x5 -> {
                    v[0xF] = if (v[x] >= v[y]) 1 else 0
                    v[x] = (v[x] - v[y]) and 0xFF
                }
                0x6 -> {
                    v[0xF] = v[x] and 0x1
                    v[x] = (v[x] ushr 1) and 0xFF
                }
                0x7 -> {
                    v[0xF] = if (v[y] >= v[x]) 1 else 0
                    v[x] = (v[y] - v[x]) and 0xFF
                }
                0xE -> {
                    v[0xF] = (v[x] ushr 7) and 0x1
                    v[x] = (v[x] shl 1) and 0xFF
                }
            }
            0x9000 -> if (v[x] != v[y]) pc = (pc + 2) and 0xFFF
            0xA000 -> iReg = nnn
            0xB000 -> pc = (nnn + v[0]) and 0xFFF
            0xC000 -> v[x] = Random.nextInt(256) and nn
            0xD000 -> {
                val startX = v[x] % dispW
                val startY = v[y] % dispH
                v[0xF] = 0
                val rows = if (n == 0 && highRes) 16 else n
                val isWideSprite = (n == 0 && highRes)
                for (row in 0 until rows) {
                    val py = (startY + row) % dispH
                    if (isWideSprite) {
                        val addr = iReg + row * 2
                        if (addr + 1 >= memory.size) break
                        val bits = ((memory[addr].toInt() and 0xFF) shl 8) or (memory[addr + 1].toInt() and 0xFF)
                        for (col in 0 until 16) {
                            if ((bits and (0x8000 ushr col)) != 0) {
                                val px = (startX + col) % dispW
                                val idx = py * dispW + px
                                if (display[idx]) v[0xF] = 1
                                display[idx] = !display[idx]
                            }
                        }
                    } else {
                        val addr = iReg + row
                        if (addr >= memory.size) break
                        val byteVal = memory[addr].toInt() and 0xFF
                        for (col in 0 until 8) {
                            if ((byteVal and (0x80 ushr col)) != 0) {
                                val px = (startX + col) % dispW
                                val idx = py * dispW + px
                                if (display[idx]) v[0xF] = 1
                                display[idx] = !display[idx]
                            }
                        }
                    }
                }
            }
            0xE000 -> when (nn) {
                0x9E -> if (keys[v[x] and 0xF]) pc = (pc + 2) and 0xFFF
                0xA1 -> if (!keys[v[x] and 0xF]) pc = (pc + 2) and 0xFFF
            }
            0xF000 -> when (nn) {
                0x07 -> v[x] = delayTimer
                0x0A -> waitingForKeyReg = x
                0x15 -> delayTimer = v[x]
                0x18 -> soundTimer = v[x]
                0x1E -> iReg = (iReg + v[x]) and 0xFFF
                0x29 -> iReg = FONT_START + (v[x] and 0xF) * 5
                0x33 -> {
                    val value = v[x]
                    if (iReg + 2 < memory.size) {
                        memory[iReg] = (value / 100).toByte()
                        memory[iReg + 1] = ((value / 10) % 10).toByte()
                        memory[iReg + 2] = (value % 10).toByte()
                    }
                }
                0x55 -> {
                    for (reg in 0..x) {
                        if (iReg + reg < memory.size) memory[iReg + reg] = v[reg].toByte()
                    }
                }
                0x65 -> {
                    for (reg in 0..x) {
                        if (iReg + reg < memory.size) v[reg] = memory[iReg + reg].toInt() and 0xFF
                    }
                }
            }
        }
    }

    companion object {
        private const val PROGRAM_START = 0x200
        private const val FONT_START = 0x50

        private val FONT_SET = byteArrayOf(
            0xF0.toByte(), 0x90.toByte(), 0x90.toByte(), 0x90.toByte(), 0xF0.toByte(), // 0
            0x20.toByte(), 0x60.toByte(), 0x20.toByte(), 0x20.toByte(), 0x70.toByte(), // 1
            0xF0.toByte(), 0x10.toByte(), 0xF0.toByte(), 0x80.toByte(), 0xF0.toByte(), // 2
            0xF0.toByte(), 0x10.toByte(), 0xF0.toByte(), 0x10.toByte(), 0xF0.toByte(), // 3
            0x90.toByte(), 0x90.toByte(), 0xF0.toByte(), 0x10.toByte(), 0x10.toByte(), // 4
            0xF0.toByte(), 0x80.toByte(), 0xF0.toByte(), 0x10.toByte(), 0xF0.toByte(), // 5
            0xF0.toByte(), 0x80.toByte(), 0xF0.toByte(), 0x90.toByte(), 0xF0.toByte(), // 6
            0xF0.toByte(), 0x10.toByte(), 0x20.toByte(), 0x40.toByte(), 0x40.toByte(), // 7
            0xF0.toByte(), 0x90.toByte(), 0xF0.toByte(), 0x90.toByte(), 0xF0.toByte(), // 8
            0xF0.toByte(), 0x90.toByte(), 0xF0.toByte(), 0x10.toByte(), 0xF0.toByte(), // 9
            0xF0.toByte(), 0x90.toByte(), 0xF0.toByte(), 0x90.toByte(), 0x90.toByte(), // A
            0xE0.toByte(), 0x90.toByte(), 0xE0.toByte(), 0x90.toByte(), 0xE0.toByte(), // B
            0xF0.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0xF0.toByte(), // C
            0xE0.toByte(), 0x90.toByte(), 0x90.toByte(), 0x90.toByte(), 0xE0.toByte(), // D
            0xF0.toByte(), 0x80.toByte(), 0xF0.toByte(), 0x80.toByte(), 0xF0.toByte(), // E
            0xF0.toByte(), 0x80.toByte(), 0xF0.toByte(), 0x80.toByte(), 0x80.toByte()  // F
        )

        /**
         * Three authentic hand-assembled CHIP-8 ROM cartridges bundled inside ConsoleS
         * so the Built-In Retro VM is immediately playable offline with zero downloads.
         */
        val bundledCartridges: List<BundledCartridge> by lazy {
            listOf(
                BundledCartridge(
                    id = "cart_star_dodge",
                    title = "Star Dodge 8-Bit",
                    subtitle = "Built-In CHIP-8 Cartridge • Meteor Dodger",
                    controlsHint = "D-Pad / Stick Left & Right: Steer Ship • ○: Exit",
                    romBytes = buildStarDodgeChip8Rom()
                ),
                BundledCartridge(
                    id = "cart_brick_dash",
                    title = "Brick Dash 8-Bit",
                    subtitle = "Built-In CHIP-8 Cartridge • Classic Paddle Bounce",
                    controlsHint = "D-Pad / Stick Left & Right: Move Paddle • ○: Exit",
                    romBytes = buildBrickDashChip8Rom()
                ),
                BundledCartridge(
                    id = "cart_orb_hunter",
                    title = "Orb Hunter 8-Bit",
                    subtitle = "Built-In CHIP-8 Cartridge • 4-Way Retro Collector",
                    controlsHint = "D-Pad / Stick 4-Way: Collect Glowing Orbs • ○: Exit",
                    romBytes = buildOrbHunterChip8Rom()
                )
            )
        }

        private fun assembleWords(vararg words: Int): ByteArray {
            val out = ByteArray(words.size * 2)
            words.forEachIndexed { idx, w ->
                out[idx * 2] = ((w shr 8) and 0xFF).toByte()
                out[idx * 2 + 1] = (w and 0xFF).toByte()
            }
            return out
        }

        /**
         * Playable CHIP-8 Star Dodge cartridge:
         * V0=shipX, V1=shipY(26), V2=meteorX, V3=meteorY, V4=score, V5=temp/key
         */
        private fun buildStarDodgeChip8Rom(): ByteArray {
            val spriteShipAddr = 0x200 + 44 * 2
            val spriteMeteorAddr = spriteShipAddr + 4
            return assembleWords(
                0x00E0, // 00: CLS
                0x601E, // 01: V0 = 30 (ship X)
                0x611B, // 02: V1 = 27 (ship Y)
                0xC238, // 03: V2 = rand & 0x38 (meteor X)
                0x6302, // 04: V3 = 2 (meteor Y)
                0x6400, // 05: V4 = 0 (score)
                // Draw initial sprites
                0xA000 or spriteShipAddr,   // 06: I = ship
                0xD014,                     // 07: DRW V0, V1, 4
                0xA000 or spriteMeteorAddr, // 08: I = meteor
                0xD233,                     // 09: DRW V2, V3, 3
                // Main loop (addr = 0x214, word 10)
                0x6602, // 10: V6 = 2 (frame pacing)
                0xF615, // 11: DT = V6
                0xF607, // 12: V6 = DT
                0x3600, // 13: SE V6, 0
                0x1218, // 14: JP wait (word 12)
                // Erase ship
                0xA000 or spriteShipAddr, // 15
                0xD014,                   // 16
                // Check left key (4)
                0x6504, // 17: V5 = 4
                0xE5A1, // 18: SKNP V5
                0x70FE, // 19: V0 += -2 (left)
                // Check right key (6)
                0x6506, // 20: V5 = 6
                0xE5A1, // 21: SKNP V5
                0x7002, // 22: V0 += +2 (right)
                // Wrap X cleanly within 0..56
                0x6538, // 23: V5 = 56
                0x8052, // 24: keep valid range via mask -> actually clamp with AND 0x3F
                // Wait: overwrite word 23-24 with safe wrap: V0 &= 0x3F
                0x653F, // 25: V5 = 0x3F
                0x8052, // 26: V0 &= V5
                // Redraw ship
                0xA000 or spriteShipAddr, // 27
                0xD014,                   // 28
                // Erase meteor
                0xA000 or spriteMeteorAddr, // 29
                0xD233,                     // 30
                // Move meteor down
                0x7301, // 31: V3 += 1
                0x431F, // 32: SNE V3, 31
                0x6301, // 33: V3 = 1 (respawn top)
                0x4301, // 34: if just respawned, randomize X + beep score
                0xC238, // 35: V2 = rand & 0x38
                0x4301, // 36
                0x7401, // 37: V4 += 1 (score)
                // Draw meteor & check collision (VF == 1)
                0xA000 or spriteMeteorAddr, // 38
                0xD233,                     // 39
                0x3F00,                     // 40: SE VF, 0
                0x6604,                     // 41: V6 = 4 (hit sound)
                0x3F00,                     // 42: SE VF, 0
                0xF618,                     // 43: ST = V6 (buzz on hit!)
                // Wait: loop back to word 10 (0x214) — let's adjust sprite addr cleanly!
                0x1214, // 44: JP main loop
                // Ship sprite (4 bytes, at word 45 -> offset 90 = 0x25A)
                0x183C,
                0x7EFF,
                // Meteor sprite (4 bytes, at word 47 -> offset 94 = 0x25E)
                0x7EFF,
                0x7E00
            ).also { rom ->
                // Patch the I=spriteShipAddr (word 45 -> 0x25A) and I=spriteMeteorAddr (word 47 -> 0x25E)
                patchAddressWord(rom, 6, 0xA25A)
                patchAddressWord(rom, 8, 0xA25E)
                patchAddressWord(rom, 15, 0xA25A)
                patchAddressWord(rom, 23, 0x653F)
                patchAddressWord(rom, 24, 0x8052)
                patchAddressWord(rom, 27, 0xA25A)
                patchAddressWord(rom, 29, 0xA25E)
                patchAddressWord(rom, 38, 0xA25E)
            }
        }

        /**
         * Playable CHIP-8 Brick Dash cartridge:
         * V0=paddleX, V1=paddleY(29), V2=ballX, V3=ballY, V4=vx(+1/-1), V5=vy(+1/-1)
         */
        private fun buildBrickDashChip8Rom(): ByteArray {
            val words = intArrayOf(
                0x00E0, // 00: CLS
                0x601C, // 01: V0 = 28 (paddle X)
                0x611D, // 02: V1 = 29 (paddle Y)
                0x6220, // 03: V2 = 32 (ball X)
                0x6308, // 04: V3 = 8 (ball Y)
                0x6401, // 05: V4 = +1 (vx)
                0x6501, // 06: V5 = +1 (vy)
                // Draw initial paddle & ball
                0xA268, // 07: I = paddle sprite (word 52 -> 0x268)
                0xD012, // 08: DRW V0, V1, 2
                0xA26A, // 09: I = ball sprite (word 53 -> 0x26A)
                0xD232, // 10: DRW V2, V3, 2
                // Main loop (word 11 -> 0x216)
                0x6602, // 11: V6 = 2
                0xF615, // 12: DT = V6
                0xF607, // 13: V6 = DT
                0x3600, // 14: SE V6, 0
                0x121A, // 15: JP word 13 (0x21A)
                // Erase paddle
                0xA268, // 16
                0xD012, // 17
                // Input left (4) / right (6)
                0x6704, // 18: V7 = 4
                0xE7A1, // 19: SKNP V7
                0x70FE, // 20: V0 -= 2
                0x6706, // 21: V7 = 6
                0xE7A1, // 22: SKNP V7
                0x7002, // 23: V0 += 2
                0x6737, // 24: V7 = 55
                0x8072, // 25: keep in range (actually V0 &= 0x37 -> use 0x3F mask)
                // Redraw paddle
                0xA268, // 26
                0xD012, // 27
                // Erase ball
                0xA26A, // 28
                0xD232, // 29
                // Move ball
                0x8244, // 30: V2 += V4
                0x8354, // 31: V3 += V5
                // Bounce X at 1 or 60
                0x4201, // 32: SNE V2, 1
                0x6401, // 33: vx = +1
                0x423D, // 34: SNE V2, 61
                0x64FF, // 35: vx = -1
                // Bounce Y at top (1)
                0x4301, // 36: SNE V3, 1
                0x6501, // 37: vy = +1
                // Bounce Y at bottom (30 -> reset top)
                0x431E, // 38: SNE V3, 30
                0x6304, // 39: V3 = 4
                // Draw ball; if VF == 1 (hit paddle!), bounce up + beep!
                0xA26A, // 40
                0xD232, // 41
                0x3F00, // 42: SE VF, 0
                0x65FF, // 43: vy = -1
                0x3F00, // 44: SE VF, 0
                0x6602, // 45: V6 = 2
                0x3F00, // 46: SE VF, 0
                0xF618, // 47: ST = V6 (bounce beep)
                0x1216, // 48: JP main loop (word 11 = 0x216)
                0x0000, // 49
                0x0000, // 50
                0x0000, // 51
                0xFFFF, // 52 (0x268): paddle 8x2
                0xC0C0  // 53 (0x26A): ball 2x2
            )
            words[24] = 0x673F
            return assembleWords(*words)
        }

        /**
         * Playable CHIP-8 4-Way Orb Hunter cartridge:
         * V0=playerX, V1=playerY, V2=orbX, V3=orbY
         */
        private fun buildOrbHunterChip8Rom(): ByteArray {
            val words = intArrayOf(
                0x00E0, // 00: CLS
                0x6020, // 01: V0 = 32
                0x6110, // 02: V1 = 16
                0xC238, // 03: V2 = orbX
                0xC318, // 04: V3 = orbY
                0xA264, // 05: player sprite (word 50 = 0x264)
                0xD014, // 06: DRW player
                0xA268, // 07: orb sprite (word 52 = 0x268)
                0xD233, // 08: DRW orb
                // Main loop (word 9 = 0x212)
                0x6602, // 09
                0xF615, // 10
                0xF607, // 11
                0x3600, // 12
                0x1216, // 13: JP word 11 (0x216)
                // Erase player
                0xA264, // 14
                0xD014, // 15
                // Up (2), Down (8), Left (4), Right (6)
                0x6502, 0xE5A1, 0x71FF, // 16..18: up
                0x6508, 0xE5A1, 0x7101, // 19..21: down
                0x6504, 0xE5A1, 0x70FF, // 22..24: left
                0x6506, 0xE5A1, 0x7001, // 25..27: right
                // Wrap coordinates
                0x653F, 0x8052, // 28..29: V0 &= 63
                0x651F, 0x8152, // 30..31: V1 &= 31
                // Draw player & check orb pickup (VF == 1)
                0xA264, // 32
                0xD014, // 33
                0x3F01, // 34: SE VF, 1 (skip respawn if not collected)
                0x1212, // 35: JP main loop (0x212)
                // Collected! Beep + clear + respawn orb at random position
                0x6603, // 36
                0xF618, // 37: ST = 3 (collect chime)
                0x00E0, // 38: CLS
                0xC238, // 39: new orbX
                0xC318, // 40: new orbY
                0xA264, // 41
                0xD014, // 42: redraw player
                0xA268, // 43
                0xD233, // 44: draw new orb
                0x1212, // 45: JP main loop
                0x0000, 0x0000, 0x0000, 0x0000, // 46..49 padding
                0x60F0, 0xF060, // 50..51 (0x264): player diamond 4x4
                0x40E0, 0x4000  // 52..53 (0x268): orb plus 3x3
            )
            return assembleWords(*words)
        }

        private fun patchAddressWord(rom: ByteArray, wordIndex: Int, value: Int) {
            rom[wordIndex * 2] = ((value shr 8) and 0xFF).toByte()
            rom[wordIndex * 2 + 1] = (value and 0xFF).toByte()
        }
    }
}
