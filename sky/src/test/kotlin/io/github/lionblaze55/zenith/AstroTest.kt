package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Moon
import io.github.lionblaze55.zenith.astro.MoonPhase
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checks the astronomy against worked examples from Meeus and against PyEphem
 * (src/test/resources/ephem.txt, written by tools/test/make_fixtures.py).
 */
class AstroTest {

    private val fixtures: List<List<String>> by lazy {
        javaClass.classLoader!!.getResource("ephem.txt")!!.readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split(" ") }
    }

    @Test fun moonMatchesMeeusExample47a() {
        // 1992 April 12, 0h TD.
        val t = Time.centuries(2448724.5)
        val m = Moon.ecliptic(t)
        assertEquals(133.162655, m.lon, 0.00002)
        assertEquals(-3.229126, m.lat, 0.00002)
        assertEquals(368409.7, m.distanceKm, 0.2)
    }

    @Test fun siderealTimeMatchesMeeusExample12a() {
        // 1987 April 10, 0h UT: mean sidereal time 13h10m46.3668s.
        assertEquals((13 + 10 / 60.0 + 46.3668 / 3600) * 15, Time.gmst(2446895.5), 0.0001)
    }

    @Test fun precessionMatchesMeeusExample21b() {
        // Theta Persei, already carried to the target date by its proper motion (2h44m12.975s,
        // +49°13'39.90"), precessed from J2000 to 2028 Nov 13.19 TD: 2h46m11.331s, +49°20'54.54".
        val t = Time.centuries(2462088.69)
        val p = Frames.precession(t) * Vec3.fromRaDecDeg(41.0540625, 49.2277500)
        assertEquals(41.5472125, p.lon() * RAD, 0.00005)
        assertEquals(49.3484833, p.lat() * RAD, 0.00005)
    }

    @Test fun positionsMatchPyEphem() {
        // Tolerances in arcseconds: generous where Standish's elements are known to be loose
        // (JPL quotes up to 400" for Jupiter and 600" for Saturn).
        val tol = mapOf(
            Body.SUN to 40.0, Body.MOON to 60.0, Body.MERCURY to 90.0, Body.VENUS to 90.0, Body.MARS to 120.0,
            Body.JUPITER to 600.0, Body.SATURN to 900.0, Body.URANUS to 180.0, Body.NEPTUNE to 120.0, Body.PLUTO to 300.0,
        )
        val worst = mutableMapOf<Body, Double>()
        val magErr = mutableMapOf<Body, Double>()
        for (f in fixtures.filter { it[0] == "pos" }) {
            val jd = f[1].toDouble()
            val obs = Observer(f[2].toDouble(), f[3].toDouble(), f[4].toDouble())
            val body = Body.valueOf(f[5])
            val expected = Vec3.fromRaDecDeg(f[6].toDouble(), f[7].toDouble())
            val s = Ephemeris.of(body, jd, obs)
            val t = Time.centuries(Time.jdTt(jd))
            val ofDate = Frames.j2000ToDate(t) * s.dir
            val err = angleBetween(ofDate, expected) * RAD * 3600
            worst[body] = maxOf(worst[body] ?: 0.0, err)
            // Altitude and azimuth too (no refraction on either side).
            val h = Frames.worldMatrix(jd, obs.lat, obs.lon) * s.dir
            assertEquals("altitude of $body at $jd", f[8].toDouble(), Frames.altitude(h), tol.getValue(body) / 3600 + 0.01)
            magErr[body] = maxOf(magErr[body] ?: 0.0, abs(f[10].toDouble() - s.magnitude))
        }
        println("worst position errors (arcsec): " + worst.entries.joinToString { "${it.key}=${"%.1f".format(it.value)}" })
        println("worst magnitude differences: " + magErr.entries.joinToString { "${it.key}=${"%.2f".format(it.value)}" })
        for ((b, e) in worst) assertTrue("$b off by $e\"", e < tol.getValue(b))
        for ((b, e) in magErr) assertTrue("magnitude of $b off by $e", e < when (b) { Body.MOON -> 0.6; Body.MERCURY -> 0.4; else -> 0.3 })
    }

    @Test fun riseSetMatchesPyEphem() {
        for (f in fixtures.filter { it[0] == "riseset" }) {
            val jd = f[1].toDouble()
            val obs = Observer(f[2].toDouble(), f[3].toDouble(), f[4].toDouble())
            val body = Body.valueOf(f[5])
            val r = Events.riseSet(body, jd, obs)
            // Near the poles things rise at a shallow angle, so a tiny position error moves the time more.
            val tolMin = (if (body == Body.MOON) 3.0 else 2.0) * (if (abs(obs.lat) > 60) 2.5 else 1.0)
            checkTime("rise of $body", f[6].toDouble(), r.rise, jd, tolMin)
            checkTime("set of $body", f[7].toDouble(), r.set, jd, tolMin)
            checkTime("transit of $body", f[8].toDouble(), r.transit, jd, tolMin)
        }
    }

    @Test fun twilightMatchesPyEphem() {
        for (f in fixtures.filter { it[0] == "twilight" }) {
            val jd = f[1].toDouble()
            val obs = Observer(f[2].toDouble(), f[3].toDouble(), f[4].toDouble())
            val h = f[5].toDouble()
            val r = Events.riseSet(jd, obs, h) { Ephemeris.of(Body.SUN, it, obs).dir }
            val tolMin = if (abs(obs.lat) > 60) 5.0 else 2.0
            checkTime("sun at $h going down", f[6].toDouble(), r.set, jd, tolMin)
            checkTime("sun at $h coming up", f[7].toDouble(), r.rise, jd, tolMin)
        }
    }

    @Test fun moonPhasesMatchPyEphem() {
        for (f in fixtures.filter { it[0] == "phases" }) {
            val jd = f[1].toDouble()
            MoonPhase.entries.forEachIndexed { i, p ->
                val got = Events.nextPhase(jd, p)
                assertEquals("$p after $jd", f[2 + i].toDouble(), got, 5.0 / 1440)
            }
        }
    }

    @Test fun refractionAtHorizonIsAboutHalfADegree() {
        assertEquals(0.48, Frames.refraction(0.0), 0.03)
        assertTrue(Frames.refraction(45.0) < 0.02)
    }

    @Test fun equatorialToHorizonPutsTheZenithOverhead() {
        val m = Frames.dateToHorizon(51.5, 100.0)
        val zenith = m * Vec3.fromRaDecDeg(100.0, 51.5)
        assertEquals(90.0, Frames.altitude(zenith), 1e-9)
        val pole = m * Vec3(0.0, 0.0, 1.0)
        assertEquals(51.5, Frames.altitude(pole), 1e-9)
        assertEquals(0.0, Frames.azimuth(pole) % 360, 1e-6)
    }

    /**
     * PyEphem reports the next event after the start; ours looks one day ahead. Events that are
     * missing on one side (0 in the fixture) or fall outside our day are skipped.
     */
    private fun checkTime(what: String, expected: Double, got: Double?, start: Double, tolMin: Double) {
        if (expected == 0.0 || expected > start + 1) return
        requireNotNull(got) { "$what: expected ${expected}, got nothing" }
        assertEquals(what, expected, got, tolMin / 1440)
    }
}
