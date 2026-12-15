package com.example

import androidx.compose.ui.graphics.Color
import com.example.data.RomRepository
import com.example.input.ControllerInputBus
import com.example.model.ConsoleSettings
import com.example.model.ConsoleThemeId
import com.example.model.SpadButtonBit
import com.example.ui.theme.paletteForTheme
import com.example.util.QrCodeGenerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ConsoleSCoreUnitTest {

    @Test
    fun `qr code generator builds valid square matrix with finder patterns`() {
        val spadMatrix = QrCodeGenerator.encode("consoles://192.168.1.42:8765?udp=9090&host=ConsoleS")
        val tvMatrix = QrCodeGenerator.encode("http://192.168.1.42:8080")

        assertTrue(spadMatrix.size >= 21)
        assertEquals(spadMatrix.size, spadMatrix[0].size)
        assertTrue(tvMatrix.size >= 21)
        assertEquals(tvMatrix.size, tvMatrix[0].size)

        // Verify top-left 7x7 finder pattern outer border & center dot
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
        assertEquals(SpadButtonBit.CROSS or SpadButtonBit.R1, p1!!.buttonsMask)
        assertEquals("UDP-LOCAL", p1.transport)
        assertTrue(p1.lx > 0.9f)
        assertTrue(p1.ly < -0.9f)
        assertTrue(p1.r2 > 0.95f)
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
        assertEquals("USB OTG", RomRepository.formatFileSize(0L))
        assertEquals("512 MB", RomRepository.formatFileSize(512L * 1024L * 1024L))
        assertEquals("2.00 GB", RomRepository.formatFileSize(2L * 1024L * 1024L * 1024L))
    }
}
