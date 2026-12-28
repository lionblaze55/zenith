/*
 * What an object's card says: its title, the line under it, the list of facts and the paragraph
 * about it. Rise and set times stay as numbers here; the app writes them in the phone's style.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.AU_KM
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.RiseSet
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.norm180
import kotlin.math.abs
import kotlin.math.roundToLong

/** What a card shows. [facts] are label/value pairs already in words. */
data class ObjectInfo(
    val obj: SkyObject,
    val title: String,
    /** A line under the title, like "Red supergiant in Orion". */
    val subtitle: String,
    val facts: List<Pair<String, String>>,
    /** A sentence or two, or "". */
    val about: String,
    /** Rising, highest point and setting within 12 hours either side of the time shown. */
    val riseSet: RiseSet?,
    /** Where it is on the sky (J2000). */
    val dir: Vec3?,
    /** For the Moon: lit fraction and elongation, to draw its phase. */
    val moonPhase: Pair<Double, Double>? = null,
    /** For stars (and the Sun): surface temperature, for the card's picture. */
    val kelvin: Double? = null,
)

/**
 * Writes the cards. One function per kind of object; to add a fact to a card, add a `facts +=` line
 * where you want it to appear.
 */
class Describer(private val objects: SkyObjects) {
    private val catalog = objects.catalog

    /**
     * The card for [obj] at [epochMs]. [bodies]: the planets' positions then. Rise and set are
     * searched for from 12 hours before to 12 hours after.
     */
    fun describe(obj: SkyObject, epochMs: Long, obs: Observer, bodies: List<BodyState>): ObjectInfo {
        val jd = Time.jdUt(epochMs)
        val searchFrom = jd - 0.5
        return when (obj) {
            is SkyObject.Planet -> describeBody(obj, bodies.first { it.body == obj.body }, jd, obs, searchFrom)
            is SkyObject.Star -> describeStar(obj, obs, searchFrom)
            is SkyObject.DeepSkyObj -> describeDeepSky(obj, obs, searchFrom)
            is SkyObject.ConstellationObj -> describeConstellation(obj, obs, searchFrom)
        }
    }

    private fun describeBody(obj: SkyObject.Planet, b: BodyState, jd: Double, obs: Observer, searchFrom: Double): ObjectInfo {
        val isMoon = b.body == Body.MOON
        val isSun = b.body == Body.SUN
        val moonElongation = Events.moonElongation(jd)
        val kind = when (b.body) {
            Body.SUN -> "Our star"
            Body.MOON -> Events.phaseName(moonElongation)
            Body.PLUTO -> "Dwarf planet"
            else -> "Planet"
        }
        val constellation = constellationName(b.dir)

        val facts = ArrayList<Pair<String, String>>()
        facts += "Brightness" to "mag ${FactText.decimals(b.magnitude, 1)}"
        facts += "Distance" to when {
            isMoon -> "${FactText.whole((b.distance * AU_KM).toLong())} km"
            isSun -> "${FactText.decimals(b.distance, 3)} AU"
            else -> "${FactText.decimals(b.distance, 2)} AU · ${FactText.lightTime(b.distance)}"
        }
        facts += "Apparent size" to FactText.angle(b.radiusDeg * 2)
        if (!isSun) facts += "Lit" to "${(b.illuminated * 100).toInt()}%"
        if (isMoon) facts += "Age" to "${FactText.decimals(Events.moonAge(jd), 1)} days"
        if (b.body.isPlanet) {
            facts += "From the Sun" to "${FactText.decimals(b.helioDistance, 2)} AU"
            val side = if (isEastOfSun(b, Ephemeris.of(Body.SUN, jd, obs))) "east (evening)" else "west (morning)"
            facts += "Elongation" to "${b.elongation.toInt()}° $side"
        }
        if (b.body == Body.SATURN) facts += "Ring tilt" to "${FactText.decimals(abs(b.ringTilt), 1)}°"
        facts += position(b.dir)

        return ObjectInfo(
            obj = obj,
            title = b.body.label,
            subtitle = if (constellation != null && !isMoon) "$kind in $constellation" else kind,
            facts = facts,
            about = BODY_ABOUT.getValue(b.body),
            riseSet = Events.riseSet(b.body, searchFrom, obs),
            dir = b.dir,
            moonPhase = if (isMoon) b.illuminated to moonElongation else null,
            kelvin = if (isSun) StarPhysics.SUN_TEMPERATURE else null,
        )
    }

    /** East of the Sun (by right ascension) means it sets after the Sun: an evening object. */
    private fun isEastOfSun(b: BodyState, sun: BodyState): Boolean = norm180((b.dir.lon() - sun.dir.lon()) * RAD) > 0

    private fun describeStar(obj: SkyObject.Star, obs: Observer, searchFrom: Double): ObjectInfo {
        val s = catalog.starInfo[obj.index]
        val dir = catalog.stars.dir(obj.index)
        val physics = objects.starPhysics(obj.index)
        val constellation = catalog.constellation(s.constellation)?.name
        val lightYears = s.distancePc?.let { FactText.whole(FactText.lightYears(it)) }

        val facts = ArrayList<Pair<String, String>>()
        facts += "Brightness" to "mag ${FactText.decimals(catalog.stars.mag[obj.index].toDouble(), 2)}"
        if (lightYears != null) facts += "Distance" to "$lightYears light years"
        facts += "Temperature" to "${FactText.whole((physics.temperature / 10).roundToLong() * 10)} K"
        facts += "Size" to "${FactText.times(physics.radius)} the Sun"
        if (s.spectral.isNotEmpty()) facts += "Spectral type" to s.spectral
        if (s.name.isNotEmpty() && s.designation.isNotEmpty()) facts += "Designation" to s.designation
        if (s.hip > 0) facts += "Catalog" to "HIP ${s.hip}"
        facts += position(dir)

        return ObjectInfo(
            obj = obj,
            title = objects.starName(obj.index),
            subtitle = if (constellation != null) "${physics.description} in $constellation" else physics.description,
            facts = facts,
            about = if (lightYears != null) "The light you see left this star about $lightYears years ago." else "",
            riseSet = Events.riseSet(searchFrom, obs) { dir },
            dir = dir,
            kelvin = physics.temperature,
        )
    }

    private fun describeDeepSky(obj: SkyObject.DeepSkyObj, obs: Observer, searchFrom: Double): ObjectInfo {
        val d = catalog.deepSky[obj.index]
        val constellation = constellationName(d.dir)
        val kind = d.type.replaceFirstChar { it.uppercase() }
        val designations = listOf(if (d.name.isNotEmpty()) d.id else "", d.altId).filter { it.isNotEmpty() }
        val mag = d.mag ?: 99.0
        val howToSeeIt = when {
            mag <= 5.0 -> "Bright enough to see without optics from a dark site."
            mag <= 8.5 -> "A good sight in binoculars from a dark site."
            else -> "Needs a telescope."
        }

        val facts = ArrayList<Pair<String, String>>()
        if (d.mag != null) facts += "Brightness" to "mag ${FactText.decimals(d.mag, 1)}"
        if (d.sizeArcmin > 0) facts += "Size" to FactText.angle(d.sizeArcmin / 60)
        if (designations.isNotEmpty()) facts += "Catalog" to designations.joinToString(" · ")
        facts += position(d.dir)

        return ObjectInfo(
            obj = obj,
            title = d.title,
            subtitle = if (constellation != null) "$kind in $constellation" else kind,
            facts = facts,
            about = "${DSO_ABOUT[d.type].orEmpty()} $howToSeeIt".trim(),
            riseSet = Events.riseSet(searchFrom, obs) { d.dir },
            dir = d.dir,
        )
    }

    private fun describeConstellation(obj: SkyObject.ConstellationObj, obs: Observer, searchFrom: Double): ObjectInfo {
        val c = catalog.constellation(obj.abbr)!!
        // The catalog is sorted brightest first.
        val brightest = catalog.starInfo.indices.asSequence().filter { catalog.starInfo[it].constellation == c.abbr }
            .take(3).joinToString { objects.starName(it) }

        val facts = ArrayList<Pair<String, String>>()
        facts += "Meaning" to c.english
        facts += "Genitive" to c.genitive
        facts += "Abbreviation" to c.abbr
        if (brightest.isNotEmpty()) facts += "Brightest stars" to brightest

        return ObjectInfo(
            obj = obj,
            title = c.name,
            subtitle = if (c.english != c.name) "Constellation · ${c.english}" else "Constellation",
            facts = facts,
            about = c.about,
            riseSet = Events.riseSet(searchFrom, obs) { c.label },
            dir = c.label,
        )
    }

    private fun constellationName(dir: Vec3): String? = objects.constellationAt(dir)?.let { catalog.constellation(it)?.name }

    private fun position(dir: Vec3) = "Position" to "RA ${FactText.rightAscension(dir)} · Dec ${FactText.declination(dir)}"
}
