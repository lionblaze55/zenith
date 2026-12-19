/*
 * The words and numbers under a close-up. Stars and planets get the same layout, so the two
 * kinds of close-up read as one feature: a kind line, three key numbers, a size comparison and
 * where the picture comes from.
 */
package io.github.lionblaze55.zenith.closeup

import io.github.lionblaze55.zenith.astro.Body

data class CloseUpFacts(
    val title: String,
    /** "Red supergiant", "Gas giant", "Our Moon"... */
    val kind: String,
    /** Three label/value pairs. */
    val numbers: List<Pair<String, String>>,
    /** Size compared with [referenceName] (subject radius / reference radius). */
    val sizeRatio: Double,
    /** "the Sun" for stars, "the Earth" for planets and the Moon. */
    val referenceName: String,
    /** Where the surface comes from. */
    val source: String,
)

object CloseUpFactsBuilder {
    private const val EARTH_RADIUS_KM = 6371.0
    private const val SUN_RADIUS_KM = 695_700.0

    fun forStar(name: String, p: StarPhysics, distancePc: Double?): CloseUpFacts {
        val dist = distancePc?.let { "${group(Math.round(it * 3.26156))} ly" } ?: "unknown"
        return CloseUpFacts(
            title = name,
            kind = p.description,
            numbers = listOf(
                "Temperature" to "${group(Math.round(p.temperature / 10.0) * 10)} K",
                "Radius" to "${times(p.radius)} the Sun",
                "Brightness" to "${times(p.luminosity)} the Sun",
            ),
            sizeRatio = p.radius,
            referenceName = "the Sun",
            source = (if (p.measured) "Generated from its measured colour, brightness and $dist distance. " else
                "Generated from its colour and spectral type (its distance isn't known). ") +
                "Mass about ${times(p.mass)} the Sun.",
        )
    }

    fun forBody(body: Body, distanceAu: Double): CloseUpFacts {
        val info = BODIES.getValue(body)
        val distance = if (body == Body.MOON) "${group(Math.round(distanceAu * 149_597_870.7))} km" else "%.2f AU".format(distanceAu)
        val isStar = body == Body.SUN
        return CloseUpFacts(
            title = body.label,
            kind = info.kind,
            numbers = listOf(
                "Radius" to "${group(Math.round(body.radiusKm))} km",
                "Day" to info.day,
                "Distance" to distance,
            ),
            sizeRatio = body.radiusKm / if (isStar) SUN_RADIUS_KM else EARTH_RADIUS_KM,
            referenceName = if (isStar) "the Sun" else "the Earth",
            source = info.source,
        )
    }

    private class BodyInfo(val kind: String, val day: String, val source: String)

    private val BODIES = mapOf(
        Body.SUN to BodyInfo("Yellow main-sequence star", "25 days", "Generated from the Sun's temperature, as Zenith draws every star."),
        Body.MOON to BodyInfo("Our Moon", "29.5 days", "Real map from LROC data, by Ruslan Kabatsayev."),
        Body.MERCURY to BodyInfo("Rocky planet", "176 days", "Real map by Oleg Pluton and Kexitt, with generated fine detail."),
        Body.VENUS to BodyInfo("Rocky planet, cloud-covered", "117 days", "Real cloud map by Oleg Pluton and Kexitt, with generated fine detail."),
        Body.MARS to BodyInfo("Rocky planet", "24.7 hours", "Real map courtesy NASA/JPL-Caltech, with generated fine detail."),
        Body.JUPITER to BodyInfo("Gas giant", "9.9 hours", "Real map from Cassini and Juno data, by Askaniy Anpilogov and Björn Jónsson."),
        Body.SATURN to BodyInfo("Gas giant", "10.7 hours", "Real map from Cassini data, by Askaniy Anpilogov and Björn Jónsson."),
        Body.URANUS to BodyInfo("Ice giant", "17.2 hours", "Real map by Oleg Pluton and Kexitt."),
        Body.NEPTUNE to BodyInfo("Ice giant", "16.1 hours", "Real map from Voyager 2 data, by ItzImcool."),
        Body.PLUTO to BodyInfo("Dwarf planet", "6.4 days", "Real map by Oleg Pluton and Kexitt, with generated fine detail."),
    )

    /** "638×", "1.7×", "0.27×" and "65,400×" style multipliers. */
    fun times(x: Double): String = when {
        x >= 100 -> "${group(Math.round(x))}×"
        x >= 10 -> "${Math.round(x)}×"
        x >= 1 -> "%.1f×".format(x)
        x >= 0.01 -> "%.2f×".format(x)
        else -> "%.3f×".format(x)
    }

    private fun group(n: Long) = "%,d".format(n)
}
