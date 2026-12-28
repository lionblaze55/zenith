/*
 * The Sun, Moon and planets: the fixed facts about each ([Body]), and where one is and how it
 * looks at a given moment ([BodyState], worked out by Ephemeris.kt).
 */
package io.github.lionblaze55.zenith.astro

/** Kilometres in an astronomical unit. */
const val AU_KM = 149_597_870.7

/** The bodies Zenith tracks, with the facts the renderer and info cards need. */
enum class Body(
    val label: String,
    /** Equatorial radius in km. */
    val radiusKm: Double,
    /** North pole direction, J2000 RA and Dec in degrees (IAU). */
    val poleRa: Double, val poleDec: Double,
    /** Prime meridian angle at J2000 and its daily rate, degrees (IAU). */
    val w0: Double, val wRate: Double,
    /** Name of the surface texture in assets/textures/. */
    val texture: String,
) {
    SUN("Sun", 695_700.0, 286.13, 63.87, 84.176, 14.1844, "sun"),
    MOON("Moon", 1_737.4, 269.99, 66.54, 0.0, 0.0, "moon"),
    MERCURY("Mercury", 2_440.5, 281.01, 61.42, 329.548, 6.1385025, "mercury"),
    VENUS("Venus", 6_051.8, 272.76, 67.16, 160.20, -1.4813688, "venus"),
    MARS("Mars", 3_396.2, 317.681, 52.887, 176.630, 350.89198226, "mars"),
    JUPITER("Jupiter", 71_492.0, 268.057, 64.495, 284.95, 870.536, "jupiter"),
    SATURN("Saturn", 60_268.0, 40.589, 83.537, 38.90, 810.7939024, "saturn"),
    URANUS("Uranus", 25_559.0, 257.311, -15.175, 203.81, -501.1600928, "uranus"),
    NEPTUNE("Neptune", 24_764.0, 299.36, 43.46, 253.18, 536.3128492, "neptune"),
    PLUTO("Pluto", 1_188.3, 132.993, -6.163, 302.695, 56.3625225, "pluto");

    val pole: Vec3 get() = Vec3.fromRaDecDeg(poleRa, poleDec)
    val isPlanet get() = this != SUN && this != MOON
}

/** Where an observer stands. Latitude and east longitude in degrees, elevation in metres. */
data class Observer(val lat: Double, val lon: Double, val elevation: Double = 0.0)

/**
 * A body as seen by an observer at one moment.
 *
 * @property dir direction in the J2000 equatorial frame, as seen from the observer
 * @property distance distance from the observer in AU
 * @property helioDistance distance from the Sun in AU (0 for the Sun)
 * @property magnitude visual magnitude
 * @property radiusDeg apparent radius in degrees
 * @property phaseAngle Sun-body-observer angle in degrees (0 = fully lit)
 * @property illuminated lit fraction of the disc, 0..1
 * @property elongation angle from the Sun in degrees
 * @property primeMeridian direction of the body's prime meridian in J2000 (for drawing its surface)
 * @property ringTilt Saturn's ring opening angle as seen from here, degrees (0 for others)
 */
data class BodyState(
    val body: Body,
    val dir: Vec3,
    val distance: Double,
    val helioDistance: Double,
    val magnitude: Double,
    val radiusDeg: Double,
    val phaseAngle: Double,
    val illuminated: Double,
    val elongation: Double,
    val primeMeridian: Vec3,
    val ringTilt: Double,
)
