package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.Describer
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.objects.Tonight
import io.github.lionblaze55.zenith.render.SkyObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Search, descriptions and the Tonight report, against the real catalog. */
class ObjectsTest {
    private val assets = File(System.getProperty("zenith.assets") ?: "../app/src/main/assets")
    private val catalog by lazy { SkyCatalog.load { File(assets, it).inputStream() } }
    private val objects by lazy { SkyObjects(catalog) }

    @Test fun catalogLoads() {
        assertTrue(catalog.stars.count > 90_000)
        assertEquals(88, catalog.constellations.size)
        assertEquals("Sirius", catalog.starInfo[0].name)
        assertTrue(catalog.stars.mag[0] < catalog.stars.mag[100])
    }

    @Test fun searchFindsByNameDesignationAndCatalogNumber() {
        assertEquals("Betelgeuse", objects.search("betel").first().title)
        assertEquals("Andromeda Galaxy", objects.search("M31").first().title)
        assertEquals(SkyObject.ConstellationObj("UMa"), objects.search("great bear").first().obj)
        assertTrue(objects.search("alpha ori").any { it.title == "Betelgeuse" })
        assertEquals(SkyObject.Planet(io.github.lionblaze55.zenith.astro.Body.SATURN), objects.search("saturn").first().obj)
    }

    @Test fun starKinds() {
        assertEquals("Red supergiant", Describer.starKind("M2Ib"))
        assertEquals("White main-sequence star", Describer.starKind("A0V"))
        assertEquals("Orange giant", Describer.starKind("K2III"))
    }

    @Test fun constellationOfAStar() {
        val betelgeuse = catalog.starInfo.indexOfFirst { it.name == "Betelgeuse" }
        assertEquals("Ori", objects.constellationAt(catalog.stars.dir(betelgeuse)))
    }

    @Test fun tonightReportHasTheBasics() {
        val r = Tonight(objects).report(LocalDate.of(2026, 1, 15), ZoneId.of("America/New_York"), Observer(40.7, -74.0))
        assertTrue(r.twilight.sunset != null && r.twilight.astroDusk != null)
        assertEquals(7, r.planets.size)
        assertTrue("Jupiter is up on a January 2026 evening", r.planets.first { it.body.name == "JUPITER" }.visible != null)
        assertEquals(4, r.nextPhases.size)
        println(r.planets.joinToString("\n") { "${it.body} ${it.visible} mag ${it.magnitude} in ${it.constellation}" })
    }

    /** Pointing mode corrects its heading this way (magnetic declination and lining up by hand). */
    @Test fun turningTheWorldAddsToTheHeading() {
        val view = io.github.lionblaze55.zenith.render.Camera.lookAt(100.0, 20.0)
        val turned = view * io.github.lionblaze55.zenith.astro.Mat3.rotZ(10 * io.github.lionblaze55.zenith.astro.DEG)
        org.junit.Assert.assertEquals(110.0, io.github.lionblaze55.zenith.render.Camera.azimuth(turned), 1e-6)
    }
}
