package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.RiseSet
import io.github.lionblaze55.zenith.ui.moonUp
import org.junit.Assert.assertEquals
import org.junit.Test

/** The line on the Tonight page that shows when the Moon is up. The night here runs from 10 to 20. */
class TonightPageTest {
    private fun up(rise: Double?, set: Double?, alwaysUp: Boolean? = null) =
        moonUp(RiseSet(rise, transit = null, set, transitAlt = null, alwaysUp), start = 10.0, end = 20.0)

    @Test fun `it shows only the hours of the night when the Moon is up`() {
        assertEquals("rises and sets", listOf(12.0 to 18.0), up(rise = 12.0, set = 18.0))
        assertEquals("already up at sunset", listOf(10.0 to 15.0), up(rise = null, set = 15.0))
        assertEquals("still up at sunrise", listOf(15.0 to 20.0), up(rise = 15.0, set = 25.0))
        assertEquals("sets, then rises again", listOf(10.0 to 11.0, 19.0 to 20.0), up(rise = 19.0, set = 11.0))
        assertEquals("sets before sunset", listOf(19.0 to 20.0), up(rise = 19.0, set = 9.0))
    }

    @Test fun `it shows nothing when the Moon is down all night`() {
        assertEquals("sets before sunset, rises after sunrise", emptyList<Any>(), up(rise = 21.0, set = 9.0))
        assertEquals("sets before sunset and doesn't rise", emptyList<Any>(), up(rise = null, set = 9.0))
        assertEquals("never rises", emptyList<Any>(), up(rise = null, set = null, alwaysUp = false))
        assertEquals("never sets", listOf(10.0 to 20.0), up(rise = null, set = null, alwaysUp = true))
    }
}
