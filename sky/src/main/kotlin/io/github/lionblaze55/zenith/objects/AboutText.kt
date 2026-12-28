/*
 * The sentences on object cards about the Sun, Moon and planets, and about each type of deep-sky
 * object. (The constellations' stories come from tools/data/constellations_about.json.)
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.Body

internal val BODY_ABOUT: Map<Body, String> = mapOf(
    Body.SUN to "The star at the centre of our solar system, 109 times as wide as the Earth. Never look at it directly or " +
        "through binoculars or a telescope.",
    Body.MOON to "Our only natural satellite, a quarter of the Earth's width. It always turns the same face towards us; " +
        "the dark patches are old lava plains called maria.",
    Body.MERCURY to "The smallest planet and the closest to the Sun. It never strays far from the Sun, so look for it low " +
        "in twilight, just after sunset or before sunrise.",
    Body.VENUS to "The brightest thing in the sky after the Sun and Moon, wrapped in bright clouds. Through binoculars or " +
        "a small telescope it shows phases like the Moon.",
    Body.MARS to "The red planet, half the Earth's width. Its brightness changes a lot: every 26 months it passes close " +
        "to us and outshines almost every star.",
    Body.JUPITER to "The largest planet, eleven times wider than the Earth. Steady binoculars show its four big moons as " +
        "tiny stars lined up beside it.",
    Body.SATURN to "The ringed planet. Any small telescope shows the rings, which tilt towards and away from us over its " +
        "29-year orbit.",
    Body.URANUS to "An ice giant tipped on its side. At its best it's just at the edge of naked-eye visibility from a " +
        "very dark site; binoculars show it as a faint green-blue star.",
    Body.NEPTUNE to "The outermost planet, too faint to see without binoculars or a telescope, which show a small blue star.",
    Body.PLUTO to "A dwarf planet in the Kuiper belt. Far too faint for anything but a large telescope.",
)

/** By [io.github.lionblaze55.zenith.data.DeepSky.type]. */
internal val DSO_ABOUT: Map<String, String> = mapOf(
    "galaxy" to "A galaxy of billions of stars far beyond our own Milky Way.",
    "open cluster" to "A loose group of young stars born together in the same cloud.",
    "globular cluster" to "A tight ball of hundreds of thousands of old stars orbiting our galaxy.",
    "nebula" to "A cloud of gas and dust, lit by the young stars inside it.",
    "planetary nebula" to "The glowing shell of gas a dying Sun-like star has thrown off.",
    "supernova remnant" to "The expanding wreckage of an exploded star.",
    "dark nebula" to "A cloud of dust dark enough to hide the stars behind it.",
)
