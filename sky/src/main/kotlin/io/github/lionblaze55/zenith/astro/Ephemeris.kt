/*
 * Where the Sun, Moon and planets are and how they look, from where the observer stands. This is
 * the file the rest of the app asks: [Ephemeris.all] and [Ephemeris.of].
 *
 *   Sun      here: Meeus, "Astronomical Algorithms", ch. 25 (low accuracy, about 0.01 degrees)
 *   Moon     Moon.kt
 *   Planets  Planets.kt
 *
 * Those give positions seen from the centre of the Earth. This file moves them to the observer
 * (the Moon shifts by up to a degree between the Earth's centre and a place on its surface) and
 * works out brightness, size, phase and which way the surface is turned.
 *
 * Every result is a direction in the J2000 equatorial frame, like the stars, so the renderer
 * places everything with the same matrix. Distances are in AU unless a name says km.
 */
package io.github.lionblaze55.zenith.astro

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.tan

object Ephemeris {

    /** All bodies as seen by [obs] at [jdUt]. */
    fun all(jdUt: Double, obs: Observer): List<BodyState> {
        val moment = Moment(jdUt, obs)
        return Body.entries.map { state(it, moment) }
    }

    /** One body as seen by [obs] at [jdUt]. */
    fun of(body: Body, jdUt: Double, obs: Observer): BodyState = state(body, Moment(jdUt, obs))

    /** What every body's calculation needs, worked out once. */
    private class Moment(jdUt: Double, obs: Observer) {
        private val jdTt = Time.jdTt(jdUt)
        /** Julian centuries of TT since J2000. */
        val t = Time.centuries(jdTt)
        /** Days of TT since J2000. */
        val days = jdTt - Time.J2000
        /** The observer from the Earth's centre. */
        val observerKm = observerFromEarthCentre(obs, jdUt, t)
        val observerAu = observerKm * (1 / AU_KM)
        /** The Sun from the Earth's centre, and from the observer. */
        val sunFromEarth = sunGeocentric(t)
        val sunFromObserver = sunFromEarth - observerAu
    }

    private fun state(body: Body, now: Moment): BodyState {
        val fromObserver: Vec3
        val fromSun: Vec3
        when (body) {
            Body.SUN -> {
                fromObserver = now.sunFromObserver
                fromSun = Vec3.ZERO
            }
            Body.MOON -> {
                val fromEarthKm = Moon.geocentricKm(now.t)
                fromObserver = (fromEarthKm - now.observerKm) * (1 / AU_KM)
                fromSun = fromEarthKm * (1 / AU_KM) - now.sunFromEarth
            }
            else -> {
                val fromEarth = Planets.geocentric(body, now.t)
                fromObserver = fromEarth - now.observerAu
                fromSun = fromEarth - now.sunFromEarth
            }
        }
        val distance = fromObserver.length()
        val dir = fromObserver * (1 / distance)
        val sunDistance = fromSun.length()
        val isSun = body == Body.SUN
        // Phase angle: at the body, between the directions to the Sun and to the observer.
        val phaseAngle = if (isSun) 0.0 else angleBetween(-fromSun, -fromObserver) * RAD
        // The rings open by the angle between our line of sight and Saturn's equator.
        val ringTilt = if (body == Body.SATURN) asin((-dir dot body.pole).coerceIn(-1.0, 1.0)) * RAD else 0.0
        return BodyState(
            body = body,
            dir = dir,
            distance = distance,
            helioDistance = sunDistance,
            magnitude = magnitude(body, sunDistance, distance, phaseAngle, ringTilt),
            radiusDeg = atan2(body.radiusKm, distance * AU_KM) * RAD,
            phaseAngle = phaseAngle,
            illuminated = (1 + cos(phaseAngle * DEG)) / 2,
            elongation = if (isSun) 0.0 else angleBetween(dir, now.sunFromObserver.normalized()) * RAD,
            primeMeridian = primeMeridian(body, dir, now.days),
            ringTilt = ringTilt,
        )
    }

    // ---- The Sun ----

    /**
     * Ecliptic longitude of the Sun (mean equinox of date), degrees, and its distance in AU.
     * Its latitude is always within 1.2" of zero, so it's left out.
     */
    fun sunEcliptic(t: Double): Pair<Double, Double> {
        // Mean longitude, and mean anomaly: how far round its orbit the Earth is from perihelion.
        val meanLon = 280.46646 + 36000.76983 * t + 0.0003032 * t * t
        val anomaly = (357.52911 + 35999.05029 * t - 0.0001537 * t * t) * DEG
        // The equation of the centre: how far the real Sun runs ahead of or behind the mean one.
        val centre = (1.914602 - 0.004817 * t - 0.000014 * t * t) * sin(anomaly) +
            (0.019993 - 0.000101 * t) * sin(2 * anomaly) + 0.000289 * sin(3 * anomaly)
        val e = 0.016708634 - 0.000042037 * t - 0.0000001267 * t * t
        val distance = 1.000001018 * (1 - e * e) / (1 + e * cos(anomaly + centre * DEG))
        // Annual aberration (-20.5") puts the Sun where it's seen.
        return norm360(meanLon + centre - 0.00569) to distance
    }

    /** Position of the Sun from the Earth's centre: J2000, AU. */
    private fun sunGeocentric(t: Double): Vec3 {
        val (lon, distance) = sunEcliptic(t)
        return Frames.eclipticOfDateToJ2000(lon, 0.0, t) * distance
    }

    // ---- The observer ----

    /** The observer's position from the Earth's centre: J2000, km. Allows for the Earth's flattening (Meeus ch. 11). */
    private fun observerFromEarthCentre(obs: Observer, jdUt: Double, t: Double): Vec3 {
        val equatorKm = 6378.14
        val polarRatio = 0.99664719     // polar radius / equatorial radius
        val lat = obs.lat * DEG
        val u = atan(polarRatio * tan(lat))
        val height = obs.elevation / 1000 / equatorKm
        // Distance from the equator's plane and from the Earth's axis, in equatorial radii.
        val fromPlane = polarRatio * sin(u) + height * sin(lat)
        val fromAxis = cos(u) + height * cos(lat)
        val siderealTime = Time.last(jdUt, obs.lon) * DEG
        val ofDate = Vec3(fromAxis * cos(siderealTime), fromAxis * sin(siderealTime), fromPlane) * equatorKm
        return Frames.j2000ToDate(t).transposed() * ofDate
    }

    // ---- How they look ----

    /**
     * Direction of the body's prime meridian in J2000, used to turn its surface map. For the Moon
     * it's simply the point facing us (the Moon always shows the same face, give or take a wobble).
     */
    private fun primeMeridian(body: Body, dir: Vec3, days: Double): Vec3 {
        val pole = body.pole
        if (body == Body.MOON) {
            val toEarth = -dir
            return (toEarth - pole * (toEarth dot pole)).normalized()
        }
        // The node: where the body's equator crosses the Earth's (J2000) equator. The prime
        // meridian is w degrees round the body's equator from there, and w grows as it spins.
        val node = (Vec3(0.0, 0.0, 1.0) cross pole).normalized()
        val east = pole cross node
        val w = norm360(body.w0 + body.wRate * days) * DEG
        return node * cos(w) + east * sin(w)
    }

    /**
     * Visual magnitude (Meeus ch. 41, the "Astronomical Almanac 1984" formulas).
     *
     * @param sunDistance from the Sun, AU
     * @param distance from us, AU
     * @param i phase angle, degrees
     * @param ringTilt opening angle of Saturn's rings, degrees: they add up to a magnitude of light
     */
    private fun magnitude(body: Body, sunDistance: Double, distance: Double, i: Double, ringTilt: Double): Double {
        // Dimmer with distance, both on the sunlight's way there and on its way to us.
        val far = if (body.isPlanet) 5 * log10(sunDistance * distance) else 0.0
        return when (body) {
            Body.SUN -> -26.74 + 5 * log10(distance)
            // Allen's approximation: -12.7 at full, fading with the phase angle.
            Body.MOON -> -12.73 + 0.026 * i + 4e-9 * i * i * i * i + 5 * log10(distance * AU_KM / 384400.0)
            Body.MERCURY -> -0.42 + far + 0.0380 * i - 0.000273 * i * i + 0.000002 * i * i * i
            Body.VENUS -> -4.40 + far + 0.0009 * i + 0.000239 * i * i - 0.00000065 * i * i * i
            Body.MARS -> -1.52 + far + 0.016 * i
            Body.JUPITER -> -9.40 + far + 0.005 * i
            Body.SATURN -> {
                val tilt = sin(abs(ringTilt) * DEG)
                -8.88 + far - 2.60 * tilt + 1.25 * tilt * tilt
            }
            Body.URANUS -> -7.19 + far
            Body.NEPTUNE -> -6.87 + far
            Body.PLUTO -> -1.00 + far
        }
    }
}
