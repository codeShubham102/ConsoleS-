package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.ConsolePlatform
import com.example.model.GameTileItem
import com.example.model.HardwareProfile
import com.example.model.HardwareTier
import com.example.model.NativeGameId
import com.example.model.PerformanceAdvice
import com.example.model.TileKind
import com.example.system.DualScreenLauncher
import com.example.system.HardwareProfiler
import com.example.system.PotatoModeOptimizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name string resource is ConsoleS`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("ConsoleS", appName)
    }

    @Test
    fun `hardware profiler inspects device and computes self-contained console advice`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = HardwareProfiler.inspect(context)
        assertTrue(profile.cpuCores >= 2)
        assertTrue(profile.totalRamMb >= 1024)

        val nativeGame = GameTileItem(
            id = "game_cyber_drift",
            title = "Cyber Drift GT",
            subtitle = "60fps Racer",
            platform = ConsolePlatform.ARCADE,
            kind = TileKind.GAME_CYBER_DRIFT,
            nativeGameId = NativeGameId.CYBER_DRIFT
        )
        val cartridge = GameTileItem(
            id = "cart_star_dodge",
            title = "Star Dodge 8-Bit",
            subtitle = "CHIP-8",
            platform = ConsolePlatform.CARTRIDGE,
            kind = TileKind.BUNDLED_CARTRIDGE,
            bundledCartridgeId = "cart_star_dodge"
        )
        val tierA = HardwareProfile(tier = HardwareTier.TIER_A)

        assertEquals(
            PerformanceAdvice.NATIVE_60FPS,
            HardwareProfiler.adviceFor(nativeGame, tierA, potatoModeEnabled = false)
        )
        assertEquals(
            PerformanceAdvice.POTATO_BOOSTED,
            HardwareProfiler.adviceFor(nativeGame, tierA, potatoModeEnabled = true)
        )
        assertEquals(
            PerformanceAdvice.IN_APP_VM,
            HardwareProfiler.adviceFor(cartridge, tierA, potatoModeEnabled = false)
        )
    }

    @Test
    fun `potato mode exports ultra-low profiles cleanly`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ps3File = PotatoModeOptimizer.exportUltraLowConfig(context, ConsolePlatform.PS3)
        val ps2File = PotatoModeOptimizer.exportUltraLowConfig(context, ConsolePlatform.PS2)
        val pspFile = PotatoModeOptimizer.exportUltraLowConfig(context, ConsolePlatform.PSP)

        assertNotNull(ps3File)
        assertNotNull(ps2File)
        assertNotNull(pspFile)
        assertTrue(ps3File!!.readText().contains("Resolution Scale: 50"))
        assertTrue(ps2File!!.readText().contains("upscale_multiplier = 0.5"))
        assertTrue(pspFile!!.readText().contains("FrameSkip = 1"))
    }

    @Test
    fun `dual screen launcher detects missing S!pad and absent external display`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(DualScreenLauncher.isSpadInstalled(context))
        assertNull(DualScreenLauncher.findExternalTvDisplay(context))
    }

    @Test
    fun `controller input bus decodes JSON event stick and button-map S!pad frames`() {
        com.example.input.ControllerInputBus.clearAllForTesting()

        com.example.input.ControllerInputBus.ingestJsonFrame(
            """{"type":"BUTTON","button":"CROSS","pressed":true,"device":"S!pad"}""",
            "127.0.0.1",
            "UDP-LOCAL"
        )
        com.example.input.ControllerInputBus.ingestJsonFrame(
            """{"type":"STICK","stick":"LEFT","x":0.8,"y":-0.4}""",
            "127.0.0.1",
            "UDP-LOCAL"
        )
        assertEquals(1, com.example.input.ControllerInputBus.players.value.size)
        val p1 = com.example.input.ControllerInputBus.players.value.first()
        assertEquals(com.example.model.SpadButtonBit.CROSS, p1.buttonsMask)
        assertEquals(0.8f, p1.lx, 0.02f)
        assertEquals(-0.4f, p1.ly, 0.02f)

        com.example.input.ControllerInputBus.ingestJsonFrame(
            """{"buttons":{"DPAD_UP":true,"L1":1},"r2":0.85}""",
            "127.0.0.1",
            "WS"
        )
        val p1Map = com.example.input.ControllerInputBus.players.value.first()
        assertEquals(
            com.example.model.SpadButtonBit.DPAD_UP or com.example.model.SpadButtonBit.L1 or com.example.model.SpadButtonBit.R2,
            p1Map.buttonsMask
        )
        assertEquals(0.85f, p1Map.r2, 0.02f)
    }
}
