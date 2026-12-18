package com.nuvio.tv.core.player.thumbnail

import org.junit.Assert.assertEquals
import org.junit.Test

class ThumbContainersTest {
    private fun packets(size: Int, syncAt: Int, count: Int = 20) =
        ByteArray(size * count).also { b -> for (i in 0 until count) b[i * size + syncAt] = 0x47 }

    @Test
    fun namesABluRayStreamAndPlainTransportStream() {
        assertEquals("m2ts", ThumbContainers.describe(packets(192, 4)))
        assertEquals("MPEG-TS", ThumbContainers.describe(packets(188, 0)))
        assertEquals("this container", ThumbContainers.describe(ByteArray(4096)))
    }
}

class PausedLightDecodeTest {
    private val swapRefused = GovernorVerdict(false, "SwapFree 20 MB < 64", 20L)

    @Test
    fun aPausedFilmsFullSwapDoesNotHoldALightDecodeWithRoom() {
        val mem = MemoryGovernor.Meminfo(419, 800, 20)
        org.junit.Assert.assertTrue(MemoryGovernor.pausedLightDecode(swapRefused, mem, DecodeTier.SW_UP_TO_1080P, 100).allowed)
    }

    @Test
    fun notFor4KNotWithoutRoomAndNotForOtherRefusals() {
        val mem = MemoryGovernor.Meminfo(419, 800, 20)
        org.junit.Assert.assertFalse(MemoryGovernor.pausedLightDecode(swapRefused, mem, DecodeTier.SW_4K, 100).allowed)
        org.junit.Assert.assertFalse(MemoryGovernor.pausedLightDecode(swapRefused, MemoryGovernor.Meminfo(300, 800, 20),
            DecodeTier.SW_UP_TO_1080P, 100).allowed)
        val floor = GovernorVerdict(false, "MemAvailable 200 MB - 100 < floor 300")
        org.junit.Assert.assertFalse(MemoryGovernor.pausedLightDecode(floor, mem, DecodeTier.SW_UP_TO_1080P, 0).allowed)
    }
}
