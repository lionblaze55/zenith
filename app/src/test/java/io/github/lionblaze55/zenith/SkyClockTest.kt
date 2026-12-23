package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.sky.SkyClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyClockTest {
    private var real = 1_000_000L
    private val clock = SkyClock().apply { source = { real } }

    @Test fun `keeps up with the real time`() {
        real += 5_000
        assertEquals(real, clock.now())
        assertTrue(clock.isLive)
    }

    @Test fun `runs on from a time you pick`() {
        clock.jumpTo(50_000_000)
        real += 5_000
        assertEquals(50_005_000, clock.now())
        assertFalse(clock.isLive)
        clock.shift(-3_600_000)
        assertEquals(46_405_000, clock.now())
        clock.goLive()
        assertEquals(real, clock.now())
        assertTrue(clock.isLive)
    }

    @Test fun `changing speed doesn't jump`() {
        clock.runAt(100.0)
        real += 1_000
        assertEquals(1_100_000, clock.now())
        clock.runAt(0.0)
        real += 1_000
        assertEquals(1_100_000, clock.now())
        clock.runAt(-10.0)
        real += 1_000
        assertEquals(1_090_000, clock.now())
    }
}
