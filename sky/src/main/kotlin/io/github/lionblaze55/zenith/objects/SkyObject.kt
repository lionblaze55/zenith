/*
 * The things on the sky you can tap, search for, follow and read about.
 *
 * Adding a kind of object starts here. The compiler then points at most of the places that need
 * to know about it, because every `when (obj)` has to cover all kinds; docs/How-to-change-things.md
 * goes through the rest.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.Body

/**
 * One object, as little more than a reference: the facts are looked up when they're needed, in the
 * catalog or from [Body]. Two references to the same thing are equal, so `selection == obj` works.
 */
sealed interface SkyObject {
    /** Star number [index] in the catalog (0 is Sirius, the brightest). */
    data class Star(val index: Int) : SkyObject
    /** The Sun, the Moon or a planet. */
    data class Planet(val body: Body) : SkyObject
    /** Deep-sky object number [index] in the catalog: a galaxy, cluster or nebula. */
    data class DeepSkyObj(val index: Int) : SkyObject
    /** A constellation, by its three-letter abbreviation, like "Ori". */
    data class ConstellationObj(val abbr: String) : SkyObject
}
