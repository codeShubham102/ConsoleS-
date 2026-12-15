package com.example

import androidx.compose.ui.graphics.Color
import com.example.audio.ConsoleSoundEngine
import com.example.data.RomRepository
import com.example.engine.Chip8VirtualConsole
import com.example.engine.ConsoleGameEngine
import com.example.engine.ConsoleSceneSnapshot
import com.example.engine.PlayStationCoreCatalog
import com.example.engine.PlayStationSystem
import com.example.input.ControllerInputBus
import com.example.model.ConsoleSettings
import com.example.model.ConsoleThemeId
import com.example.model.NativeGameId
import com.example.model.SpadButtonBit
import com.example.model.SpadControllerState
import com.example.model.SpadPlayerSlot
import com.example.system.EmulatorLauncher
import com.example.ui.theme.paletteForTheme
import com.example.util.QrCodeGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ConsoleSCoreUnitTest {

    @Before
    fun resetInputBus() {
        ControllerInputBus.clearAllForTesting()
    }

    @Test
    fun `qr code generator builds valid square matrix with finder patterns`() {
        val spadMatrix = QrCodeGenerator.encode("consoles://192.168.1.42:8765?udp=9090&host=ConsoleS")
        val tvMatrix = QrCodeGenerator.encode("http://192.168.1.42:8080")

        assertTrue(spadMatrix.size >= 21)
        assertEquals(spadMatrix.size, spadMatrix[0].size)
        assertTrue(tvMatrix.size >= 21)
        assertEquals(tvMatrix.size, tvMatrix[0].size)

        assertTrue(tvMatrix[0][0])
        assertTrue(tvMatrix[3][3])
        assertFalse(tvMatrix[1][1])
    }

    @Test
    fun `controller input bus decodes compact binary 10-byte S!pad packet`() {
        val packet = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(0x53.toByte()) // 'S'
            put(0x50.toByte()) // 'P'
            putShort((SpadButtonBit.CROSS or SpadButtonBit.R1).toShort())
            put(127.toByte())   // lx ~ +1.0
            put((-127).toByte()) // ly ~ -1.0
            put(0.toByte())     // rx
            put(0.toByte())     // ry
            put(0.toByte())     // l2
            put(255.toByte())   // r2 = 1.0
        }.array()

        ControllerInputBus.ingestBinaryFrame(packet, packet.size, "127.0.0.1", "UDP-LOCAL")
        val p1 = ControllerInputBus.players.value.firstOrNull { it.remoteAddress == "127.0.0.1" }
        assertTrue(p1 != null)
        assertEquals(SpadButtonBit.CROSS or SpadButtonBit.R1 or SpadButtonBit.R2, p1!!.buttonsMask)
        assertEquals("UDP-LOCAL", p1.transport)
        assertTrue(p1.lx > 0.9f)
        assertTrue(p1.ly < -0.9f)
        assertTrue(p1.r2 > 0.95f)
    }

    @Test
    fun `controller input bus decodes text commands and preserves held state on same IP`() {
        assertTrue(ControllerInputBus.ingestTextCommand("DPAD_RIGHT:1", "192.168.1.50", "UDP"))
        assertTrue(ControllerInputBus.ingestTextCommand("CROSS:DOWN", "192.168.1.50", "UDP"))
        assertTrue(ControllerInputBus.ingestTextCommand("LSTICK:0.75,-0.5", "192.168.1.50", "UDP"))
        assertTrue(ControllerInputBus.ingestTextCommand("R2:0.9", "192.168.1.50", "UDP"))

        assertEquals(1, ControllerInputBus.players.value.size)
        val p1 = ControllerInputBus.players.value.first()
        assertEquals(
            SpadButtonBit.DPAD_RIGHT or SpadButtonBit.CROSS or SpadButtonBit.R2,
            p1.buttonsMask
        )
        assertEquals(0.75f, p1.lx, 0.02f)
        assertEquals(-0.5f, p1.ly, 0.02f)
        assertEquals(0.9f, p1.r2, 0.02f)

        assertTrue(ControllerInputBus.ingestTextCommand("DPAD_RIGHT:0", "192.168.1.50", "UDP"))
        val updated = ControllerInputBus.players.value.first()
        assertEquals(SpadButtonBit.CROSS or SpadButtonBit.R2, updated.buttonsMask)
    }

    @Test
    fun `button name mapping supports PlayStation, Xbox, and Android key aliases`() {
        assertEquals(SpadButtonBit.CROSS, ControllerInputBus.buttonNameToBit("CROSS"))
        assertEquals(SpadButtonBit.CROSS, ControllerInputBus.buttonNameToBit("BUTTON_A"))
        assertEquals(SpadButtonBit.CIRCLE, ControllerInputBus.buttonNameToBit("B"))
        assertEquals(SpadButtonBit.TRIANGLE, ControllerInputBus.buttonNameToBit("BTN_Y"))
        assertEquals(SpadButtonBit.SQUARE, ControllerInputBus.buttonNameToBit("X"))
        assertEquals(SpadButtonBit.L2, ControllerInputBus.buttonNameToBit("LT"))
        assertEquals(SpadButtonBit.R2, ControllerInputBus.buttonNameToBit("RIGHT_TRIGGER"))
        assertEquals(SpadButtonBit.PS_HOME, ControllerInputBus.buttonNameToBit("HOME"))
    }

    @Test
    fun `spad package heuristic matches common package and label variants`() {
        assertTrue(EmulatorLauncher.isLikelySpadPackage("com.shubhamkumar.spad"))
        assertTrue(EmulatorLauncher.isLikelySpadPackage("com.aistudio.spad.ab12cd"))
        assertTrue(EmulatorLauncher.isLikelySpadPackage("com.example.controller", "S!pad Gamepad"))
        assertTrue(EmulatorLauncher.isLikelySpadPackage("com.example.controller", "S-Pad"))
        assertFalse(EmulatorLauncher.isLikelySpadPackage("com.aistudio.consoles.vxqpmr", "ConsoleS"))
    }

    @Test
    fun `oled dark mode is default and applies pure black background`() {
        val defaults = ConsoleSettings()
        assertTrue(defaults.darkModeEnabled)
        assertFalse(defaults.autoLaunchLocalSpadOnCast)

        val darkPalette = paletteForTheme(ConsoleThemeId.FLOW_BLUE, darkModeEnabled = true)
        val standardPalette = paletteForTheme(ConsoleThemeId.FLOW_BLUE, darkModeEnabled = false)
        assertEquals(Color(0xFF000000), darkPalette.bgDeep)
        assertEquals(Color(0xFF030712), standardPalette.bgDeep)
    }

    @Test
    fun `rom repository formats sizes cleanly`() {
        assertEquals("Local ROM", RomRepository.formatFileSize(0L))
        assertEquals("4 KB", RomRepository.formatFileSize(4L * 1024L))
        assertEquals("512 MB", RomRepository.formatFileSize(512L * 1024L * 1024L))
        assertEquals("2.00 GB", RomRepository.formatFileSize(2L * 1024L * 1024L * 1024L))
    }

    @Test
    fun `built-in chip8 virtual console runs all 3 bundled cartridges and supports save load state`() {
        val vm = Chip8VirtualConsole()
        assertEquals(3, Chip8VirtualConsole.bundledCartridges.size)

        Chip8VirtualConsole.bundledCartridges.forEach { cart ->
            assertTrue(vm.loadRom(cart.title, cart.romBytes, cart.controlsHint))
            repeat(15) {
                vm.applyGamepadInput(SpadButtonBit.DPAD_RIGHT, 1f, 0f)
                vm.stepFrame(cyclesPerFrame = 12)
            }
            val snap = vm.snapshot()
            assertEquals(cart.title, snap.title)
            assertTrue("Expected visible pixels for ${cart.title}", snap.pixels.any { it })
            assertTrue(vm.saveState())
            assertTrue(vm.loadState())
        }
    }

    @Test
    fun `built-in console game engine simulates all 5 native games cleanly`() {
        val sound = ConsoleSoundEngine().apply { soundEnabled = false }
        val engine = ConsoleGameEngine(sound)
        val pad = SpadControllerState(
            slot = SpadPlayerSlot.P1,
            deviceName = "TestPad",
            remoteAddress = "127.0.0.1",
            transport = "TEST",
            lastSeenMs = 1L,
            buttonsMask = SpadButtonBit.DPAD_RIGHT or SpadButtonBit.CROSS,
            lx = 0.8f,
            ly = -0.2f
        )

        NativeGameId.entries.forEach { gameId ->
            engine.startGame(gameId)
            var frame: ConsoleSceneSnapshot? = null
            repeat(20) {
                frame = engine.step(0.016f, pad, null)
            }
            when (gameId) {
                NativeGameId.SPACE_SHOOTER -> assertTrue(frame is ConsoleSceneSnapshot.SpaceShooterFrame)
                NativeGameId.NEON_PONG -> assertTrue(frame is ConsoleSceneSnapshot.NeonPongFrame)
                NativeGameId.CYBER_DRIFT -> assertTrue(frame is ConsoleSceneSnapshot.CyberDriftFrame)
                NativeGameId.NOVA_BREAKER -> assertTrue(frame is ConsoleSceneSnapshot.NovaBreakerFrame)
                NativeGameId.RETRO_ARENA -> assertTrue(frame is ConsoleSceneSnapshot.RetroArenaFrame)
            }
        }
    }

    @Test
    fun `playstation core catalog detects PSP, PS1, and PS2 games and builds Potato Mode variables`() {
        assertEquals(
            PlayStationSystem.PSP,
            PlayStationCoreCatalog.detectSystemForFile("God_of_War_Chains.cso", "Games", 850L * 1024L * 1024L)
        )
        assertEquals(
            PlayStationSystem.PSP,
            PlayStationCoreCatalog.detectSystemForFile("GTA_Vice_City.iso", "PSP", 1200L * 1024L * 1024L)
        )
        assertEquals(
            PlayStationSystem.PS1,
            PlayStationCoreCatalog.detectSystemForFile("Tekken_3.chd", "Games", 420L * 1024L * 1024L)
        )
        assertEquals(
            PlayStationSystem.PS1,
            PlayStationCoreCatalog.detectSystemForFile("Crash_Bandicoot.bin", "Downloads", 500L * 1024L * 1024L)
        )
        assertEquals(
            PlayStationSystem.PS2,
            PlayStationCoreCatalog.detectSystemForFile("San_Andreas.iso", "PS2", 3400L * 1024L * 1024L)
        )
        assertEquals(
            PlayStationSystem.PS2,
            PlayStationCoreCatalog.detectSystemForFile("Final_Fantasy_X.iso", "Games", 2600L * 1024L * 1024L)
        )

        val pspPotato = PlayStationCoreCatalog.buildCoreVariables(PlayStationSystem.PSP, potatoModeEnabled = true)
        val pspStandard = PlayStationCoreCatalog.buildCoreVariables(PlayStationSystem.PSP, potatoModeEnabled = false)
        assertEquals("480x272", pspPotato.first { it.key == "ppsspp_internal_resolution" }.value)
        assertEquals("960x544", pspStandard.first { it.key == "ppsspp_internal_resolution" }.value)
        assertEquals("enabled", pspPotato.first { it.key == "ppsspp_auto_frameskip" }.value)
    }
}
