package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.closeup.StarClass
import io.github.lionblaze55.zenith.closeup.StarPhysics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The star physics against well-known stars (published values in the comments). */
class StarPhysicsTest {
    @Test fun bolometricCorrectionOfTheSunIsSmall() {
        assertEquals(-0.07, StarPhysics.bolometricCorrection(5772.0), 0.06)
    }

    @Test fun theSunFromTenParsecs() {
        // The Sun seen from 10 pc: magnitude 4.83, B-V 0.65.
        val s = StarPhysics.fromCatalog(4.83, 0.65, 10.0, "G2V", 1)
        assertEquals(1.0, s.luminosity, 0.15)
        assertEquals(1.0, s.radius, 0.15)
        assertEquals(StarClass.MAIN_SEQUENCE, s.starClass)
    }

    @Test fun betelgeuseIsAHugeRedSupergiant() {
        // HYG: mag 0.45, B-V 1.85, 152.7 pc, M1-M2Ia-Iab. Published radius roughly 700-1000 R☉.
        val s = StarPhysics.fromCatalog(0.45, 1.85, 152.7, "M2Ib", 2)
        assertTrue("radius ${s.radius}", s.radius in 400.0..1400.0)
        assertTrue("temperature ${s.temperature}", s.temperature in 3000.0..3800.0)
        assertEquals("Red supergiant", s.description)
    }

    @Test fun siriusIsAHotDwarf() {
        // Sirius A: mag -1.44, B-V 0.01, 2.64 pc, A1V. Published: 9940 K, 25 L☉, 1.71 R☉.
        val s = StarPhysics.fromCatalog(-1.44, 0.01, 2.64, "A0m...", 3)
        assertEquals(25.0, s.luminosity, 8.0)
        assertEquals(1.7, s.radius, 0.5)
    }

    @Test fun arcturusIsAnOrangeGiant() {
        // Arcturus: mag -0.05, B-V 1.23, 11.26 pc, K1.5III. Published: 4290 K, 170 L☉, 25 R☉.
        val s = StarPhysics.fromCatalog(-0.05, 1.23, 11.26, "K1.5IIIFe-0.5", 4)
        assertEquals(170.0, s.luminosity, 60.0)
        assertEquals(25.0, s.radius, 8.0)
        assertEquals(StarClass.GIANT, s.starClass)
    }
}
