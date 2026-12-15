package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.model.ConsolePlatform
import com.example.model.GameTileItem
import com.example.model.HardwareProfile
import com.example.model.HardwareTier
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
    fun `hardware profiler inspects device and computes potato advice`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = HardwareProfiler.inspect(context)
        assertTrue(profile.cpuCores >= 2)
        assertTrue(profile.totalRamMb >= 1024)

        val ps3Rom = GameTileItem(
            id = "test_ps3",
            title = "Test PS3 Title",
            subtitle = "PS3",
            platform = ConsolePlatform.PS3,
            kind = TileKind.LOCAL_ROM,
            uriString = "content://test/ps3.iso"
        )
        val tierA = HardwareProfile(tier = HardwareTier.TIER_A)
        assertEquals(
            PerformanceAdvice.TURN_ON_POTATO,
            HardwareProfiler.adviceFor(ps3Rom, tierA, potatoModeEnabled = false)
        )
        assertEquals(
            PerformanceAdvice.POTATO_BOOSTED,
            HardwareProfiler.adviceFor(ps3Rom, tierA, potatoModeEnabled = true)
        )
    }

    @Test
    fun `potato mode exports ultra-low PS3 PS2 and PSP profiles`() {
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
}
