/*
 * The facts on an object's card. Numbers stay numbers here; the app formats times and units
 * for the phone's locale.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.AU_KM
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RiseSet
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.render.SkyObject

/** What a card shows. [facts] are label/value pairs already in words. */
data class ObjectInfo(
    val obj: SkyObject,
    val title: String,
    /** A line under the title, like "Red supergiant in Orion". */
    val subtitle: String,
    val facts: List<Pair<String, String>>,
    val about: String,
    /** Rising, highest point and setting within 12 hours either side of the time shown. */
    val riseSet: RiseSet?,
    val dir: Vec3?,
    /** For the Moon: lit fraction and elongation, to draw its phase. */
    val moonPhase: Pair<Double, Double>? = null,
    /** For stars (and the Sun): surface temperature, for the card's picture. */
    val kelvin: Double? = null,
)

class Describer(private val objects: SkyObjects) {
    private val catalog = objects.catalog

    fun describe(obj: SkyObject, epochMs: Long, obs: Observer, bodies: List<BodyState>): ObjectInfo {
        val jd = Time.jdUt(epochMs)
        val window = jd - 0.5
        return when (obj) {
            is SkyObject.Planet -> describeBody(obj, bodies.first { it.body == obj.body }, jd, obs, window)
            is SkyObject.Star -> describeStar(obj, obs, window)
            is SkyObject.DeepSkyObj -> describeDeepSky(obj, obs, window)
            is SkyObject.ConstellationObj -> describeConstellation(obj, obs, window)
        }
    }

    private fun describeBody(obj: SkyObject.Planet, b: BodyState, jd: Double, obs: Observer, window: Double): ObjectInfo {
        val facts = ArrayList<Pair<String, String>>()
        val con = objects.constellationAt(b.dir)?.let { catalog.constellation(it)?.name }
        var subtitle = when (b.body) {
            Body.SUN -> "Our star"
            Body.MOON -> Events.phaseName(Events.moonElongation(jd))
            Body.PLUTO -> "Dwarf planet"
            else -> "Planet"
        }
        if (con != null && b.body != Body.MOON) subtitle += " in $con"
        facts += "Brightness" to "mag ${fmt(b.magnitude, 1)}"
        facts += "Distance" to when (b.body) {
            Body.MOON -> "${group((b.distance * AU_KM).toLong())} km"
            Body.SUN -> "${fmt(b.distance, 3)} AU"
            else -> "${fmt(b.distance, 2)} AU · ${lightTime(b.distance)}"
        }
        facts += "Apparent size" to angle(b.radiusDeg * 2)
        var phase: Pair<Double, Double>? = null
        if (b.body == Body.MOON) {
            val el = Events.moonElongation(jd)
            facts += "Lit" to "${(b.illuminated * 100).toInt()}%"
            facts += "Age" to "${fmt(Events.moonAge(jd), 1)} days"
            phase = b.illuminated to el
        } else if (b.body != Body.SUN) {
            facts += "Lit" to "${(b.illuminated * 100).toInt()}%"
            facts += "From the Sun" to "${fmt(b.helioDistance, 2)} AU"
            facts += "Elongation" to "${b.elongation.toInt()}° ${if (isEast(b, jd, obs)) "east (evening)" else "west (morning)"}"
        }
        if (b.body == Body.SATURN) facts += "Ring tilt" to "${fmt(kotlin.math.abs(b.ringTilt), 1)}°"
        facts += "Position" to "RA ${SkyObjects.raText(b.dir)} · Dec ${SkyObjects.decText(b.dir)}"
        val rs = Events.riseSet(b.body, window, obs)
        return ObjectInfo(obj, b.body.label, subtitle, facts, BODY_ABOUT.getValue(b.body), rs, b.dir, phase,
            kelvin = if (b.body == Body.SUN) StarPhysics.SUN_TEMPERATURE else null)
    }

    private fun isEast(b: BodyState, jd: Double, obs: Observer): Boolean {
        val sun = Ephemeris.of(Body.SUN, jd, obs).dir
        // East of the Sun if the body's right ascension is ahead of the Sun's.
        val d = (b.dir.lon() - sun.lon() + 2 * Math.PI) % (2 * Math.PI)
        return d < Math.PI
    }

    private fun describeStar(obj: SkyObject.Star, obs: Observer, window: Double): ObjectInfo {
        val i = obj.index
        val s = catalog.starInfo[i]
        val dir = catalog.stars.dir(i)
        val con = catalog.constellation(s.constellation)
        val phys = objects.starPhysics(i)
        val kind = phys.description
        val subtitle = if (con != null) "$kind in ${con.name}" else kind
        val facts = ArrayList<Pair<String, String>>()
        facts += "Brightness" to "mag ${fmt(catalog.stars.mag[i].toDouble(), 2)}"
        s.distancePc?.let { pc -> facts += "Distance" to "${group(Math.round(pc * 3.26156))} light years" }
        facts += "Temperature" to "${group(Math.round(phys.temperature / 10.0) * 10)} K"
        facts += "Size" to "${times(phys.radius)} the Sun"
        if (s.spectral.isNotEmpty()) facts += "Spectral type" to s.spectral
        if (s.name.isNotEmpty() && s.designation.isNotEmpty()) facts += "Designation" to s.designation
        if (s.hip > 0) facts += "Catalog" to "HIP ${s.hip}"
        facts += "Position" to "RA ${SkyObjects.raText(dir)} · Dec ${SkyObjects.decText(dir)}"
        val rs = Events.riseSet(window, obs) { dir }
        val about = s.distancePc?.let { pc ->
            val ly = pc * 3.26156
            "The light you see left this star about ${group(Math.round(ly))} years ago."
        } ?: ""
        return ObjectInfo(obj, objects.starName(i), subtitle, facts, about, rs, dir, kelvin = phys.temperature)
    }

    private fun describeDeepSky(obj: SkyObject.DeepSkyObj, obs: Observer, window: Double): ObjectInfo {
        val d = catalog.deepSky[obj.index]
        val con = objects.constellationAt(d.dir)?.let { catalog.constellation(it)?.name }
        val kind = d.type.replaceFirstChar { it.uppercase() }
        val facts = ArrayList<Pair<String, String>>()
        d.mag?.let { facts += "Brightness" to "mag ${fmt(it, 1)}" }
        if (d.sizeArcmin > 0) facts += "Size" to angle(d.sizeArcmin / 60)
        val ids = listOf(if (d.name.isNotEmpty()) d.id else "", d.altId).filter { it.isNotEmpty() }
        if (ids.isNotEmpty()) facts += "Catalog" to ids.joinToString(" · ")
        facts += "Position" to "RA ${SkyObjects.raText(d.dir)} · Dec ${SkyObjects.decText(d.dir)}"
        val seeing = when {
            (d.mag ?: 99.0) <= 5.0 -> "Bright enough to see without optics from a dark site."
            (d.mag ?: 99.0) <= 8.5 -> "A good sight in binoculars from a dark site."
            else -> "Needs a telescope."
        }
        val rs = Events.riseSet(window, obs) { d.dir }
        return ObjectInfo(obj, d.title, if (con != null) "$kind in $con" else kind, facts, "${DSO_ABOUT[d.type] ?: ""} $seeing".trim(), rs, d.dir)
    }

    private fun describeConstellation(obj: SkyObject.ConstellationObj, obs: Observer, window: Double): ObjectInfo {
        val c = catalog.constellation(obj.abbr)!!
        val facts = ArrayList<Pair<String, String>>()
        facts += "Meaning" to c.english
        facts += "Genitive" to c.genitive
        facts += "Abbreviation" to c.abbr
        val brightest = catalog.starInfo.withIndex().filter { it.value.constellation == c.abbr }.take(3)
            .joinToString { objects.starName(it.index) }
        if (brightest.isNotEmpty()) facts += "Brightest stars" to brightest
        val rs = Events.riseSet(window, obs) { c.label }
        val subtitle = if (c.english != c.name) "Constellation · ${c.english}" else "Constellation"
        return ObjectInfo(obj, c.name, subtitle, facts, c.about, rs, c.label)
    }

    companion object {
        fun fmt(x: Double, digits: Int) = "%.${digits}f".format(x)

        fun group(n: Long): String = "%,d".format(n)

        /** "638×", "1.7×", "0.27×" style multipliers. */
        fun times(x: Double): String = when {
            x >= 100 -> "${group(Math.round(x))}×"
            x >= 10 -> "${Math.round(x)}×"
            x >= 1 -> "%.1f×".format(x)
            x >= 0.01 -> "%.2f×".format(x)
            else -> "%.3f×".format(x)
        }

        /** An angle in degrees as °, ′ or ″, whichever reads best. */
        fun angle(deg: Double): String = when {
            deg >= 1 -> "${fmt(deg, 1)}°"
            deg * 60 >= 1 -> "${fmt(deg * 60, 1)}′"
            else -> "${fmt(deg * 3600, 1)}″"
        }

        fun lightTime(au: Double): String {
            val min = au * 8.3167
            return if (min < 60) "${min.toInt()} light minutes" else "${fmt(min / 60, 1)} light hours"
        }

        /** "Red supergiant", "Yellow main-sequence star", ... from a spectral type like "M2Ib". */
        fun starKind(spectral: String): String {
            val sp = spectral.trim()
            if (sp.isEmpty()) return "Star"
            if (sp.startsWith("D")) return "White dwarf"
            val colour = when (sp[0]) {
                'O', 'B' -> "Blue-white"
                'A' -> "White"
                'F' -> "Yellow-white"
                'G' -> "Yellow"
                'K' -> "Orange"
                'M', 'C', 'S', 'N', 'R' -> "Red"
                else -> return "Star"
            }
            val rest = sp.drop(1).dropWhile { it.isDigit() || it == '.' || it == ' ' }
            val cls = when {
                rest.startsWith("Ia") || rest.startsWith("Ib") || rest.startsWith("I") && !rest.startsWith("II") && !rest.startsWith("IV") -> "supergiant"
                rest.startsWith("III") -> "giant"
                rest.startsWith("II") -> "bright giant"
                rest.startsWith("IV") -> "subgiant"
                rest.startsWith("V") -> "main-sequence star"
                else -> "star"
            }
            return "$colour $cls"
        }

        val BODY_ABOUT: Map<Body, String> = mapOf(
            Body.SUN to "The star at the centre of our solar system, 109 times as wide as the Earth. Never look at it directly or through binoculars or a telescope.",
            Body.MOON to "Our only natural satellite, a quarter of the Earth's width. It always turns the same face towards us; the dark patches are old lava plains called maria.",
            Body.MERCURY to "The smallest planet and the closest to the Sun. It never strays far from the Sun, so look for it low in twilight, just after sunset or before sunrise.",
            Body.VENUS to "The brightest thing in the sky after the Sun and Moon, wrapped in bright clouds. Through binoculars or a small telescope it shows phases like the Moon.",
            Body.MARS to "The red planet, half the Earth's width. Its brightness changes a lot: every 26 months it passes close to us and outshines almost every star.",
            Body.JUPITER to "The largest planet, eleven times wider than the Earth. Steady binoculars show its four big moons as tiny stars lined up beside it.",
            Body.SATURN to "The ringed planet. Any small telescope shows the rings, which tilt towards and away from us over its 29-year orbit.",
            Body.URANUS to "An ice giant tipped on its side. At its best it's just at the edge of naked-eye visibility from a very dark site; binoculars show it as a faint green-blue star.",
            Body.NEPTUNE to "The outermost planet, too faint to see without binoculars or a telescope, which show a small blue star.",
            Body.PLUTO to "A dwarf planet in the Kuiper belt. Far too faint for anything but a large telescope.",
        )

        val DSO_ABOUT: Map<String, String> = mapOf(
            "galaxy" to "A galaxy of billions of stars far beyond our own Milky Way.",
            "open cluster" to "A loose group of young stars born together in the same cloud.",
            "globular cluster" to "A tight ball of hundreds of thousands of old stars orbiting our galaxy.",
            "nebula" to "A cloud of gas and dust, lit by the young stars inside it.",
            "planetary nebula" to "The glowing shell of gas a dying Sun-like star has thrown off.",
            "supernova remnant" to "The expanding wreckage of an exploded star.",
            "dark nebula" to "A cloud of dust dark enough to hide the stars behind it.",
        )
    }
}
