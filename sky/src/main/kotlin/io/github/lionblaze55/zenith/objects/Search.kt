/*
 * Finding objects by name. Every object has a few search keys (names, designations, catalog
 * numbers); a search compares what was typed with all of them, ignoring case, accents and Greek
 * letters, and sorts by how well they match.
 */
package io.github.lionblaze55.zenith.objects

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.data.SkyCatalog
import java.text.Normalizer

/** A search result. [rank]: smaller is better. */
data class SearchHit(val obj: SkyObject, val title: String, val subtitle: String, val rank: Int)

class Search(private val catalog: SkyCatalog) {

    /** Objects matching [query], best first. */
    fun find(query: String, limit: Int): List<SearchHit> {
        val typed = plain(query)
        if (typed.isEmpty()) return emptyList()
        return index
            .mapNotNull { e -> match(typed, e)?.let { SearchHit(e.obj, e.title, e.subtitle, it * 10 + e.weight) } }
            .sortedWith(compareBy({ it.rank }, { it.title.length }))
            .take(limit)
    }

    /** How well the best of an entry's keys matches: 0 exactly, 3 barely, null not at all. */
    private fun match(typed: String, entry: Entry): Int? = entry.keys.mapNotNull { key ->
        when {
            key == typed -> 0
            key.startsWith(typed) -> 1
            key.split(' ', '-').any { it.startsWith(typed) } -> 2
            typed.length >= 3 && typed in key -> 3
            else -> null
        }
    }.minOrNull()

    // ---- What can be found ----

    /**
     * One object. [keys] is what it can be found by; [weight] decides between equally good matches:
     * planets (0) before constellations (1) before stars and Messier objects (2) before the rest (3).
     */
    private class Entry(val obj: SkyObject, val title: String, val subtitle: String, keys: List<String>, val weight: Int) {
        val keys = keys.filter { it.isNotEmpty() }.map { plain(it) }
    }

    /** Built on the first search. */
    private val index: List<Entry> by lazy { bodies() + constellations() + stars() + deepSky() }

    private fun bodies() = Body.entries.map { b ->
        val kind = when (b) {
            Body.SUN -> "Star"
            Body.MOON -> "Moon"
            Body.PLUTO -> "Dwarf planet"
            else -> "Planet"
        }
        Entry(SkyObject.Planet(b), b.label, kind, listOf(b.label), 0)
    }

    private fun constellations() = catalog.constellations.map { c ->
        Entry(
            SkyObject.ConstellationObj(c.abbr), c.name, "Constellation · ${c.english}",
            listOf(c.name, c.english, c.abbr, c.genitive), 1,
        )
    }

    /** Stars with a name, and naked-eye stars with a designation like "ζ Orionis". */
    private fun stars() = catalog.starInfo.mapIndexedNotNull { i, s ->
        val brightEnough = catalog.stars.mag[i] <= 6
        if (s.name.isEmpty() && (s.designation.isEmpty() || !brightEnough)) return@mapIndexedNotNull null
        val constellation = catalog.constellation(s.constellation)?.name ?: s.constellation
        val subtitle = when {
            s.name.isNotEmpty() && s.designation.isNotEmpty() -> "Star · ${s.designation}"
            constellation.isNotEmpty() -> "Star in $constellation"
            else -> "Star"
        }
        val catalogNumber = if (s.hip > 0) "HIP ${s.hip}" else ""
        Entry(SkyObject.Star(i), s.name.ifEmpty { s.designation }, subtitle, listOf(s.name, s.designation, catalogNumber), 2)
    }

    /** Everything in Messier's list or with a name, and the brighter of the others. */
    private fun deepSky() = catalog.deepSky.mapIndexedNotNull { i, d ->
        if (!d.isMessier && d.name.isEmpty() && (d.mag ?: 99.0) > 10) return@mapIndexedNotNull null
        val kind = d.type.replaceFirstChar { it.uppercase() }
        val otherNames = listOf(if (d.name.isNotEmpty()) d.id else "", d.altId).filter { it.isNotEmpty() }
        Entry(
            SkyObject.DeepSkyObj(i), d.title, (listOf(kind) + otherNames).joinToString(" · "),
            // "NGC 7000" is also found as "ngc7000".
            listOf(d.id, d.altId, d.name, d.id.replace(" ", "")), if (d.isMessier) 2 else 3,
        )
    }

    private companion object {
        /** Lower-case, accents removed and Greek letters spelled out, so "epsilon ori" finds "ε Orionis". */
        fun plain(s: String): String {
            var t = s.lowercase().trim()
            for ((letter, word) in GREEK) t = t.replace(letter, word)
            t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(ACCENTS, "")
            return t.replace(SPACES, " ")
        }

        val ACCENTS = Regex("\\p{M}+")
        val SPACES = Regex("\\s+")

        val GREEK = listOf(
            "α" to "alpha", "β" to "beta", "γ" to "gamma", "δ" to "delta", "ε" to "epsilon", "ζ" to "zeta",
            "η" to "eta", "θ" to "theta", "ι" to "iota", "κ" to "kappa", "λ" to "lambda", "μ" to "mu",
            "ν" to "nu", "ξ" to "xi", "ο" to "omicron", "π" to "pi", "ρ" to "rho", "σ" to "sigma",
            "τ" to "tau", "υ" to "upsilon", "φ" to "phi", "χ" to "chi", "ψ" to "psi", "ω" to "omega",
            "¹" to "1", "²" to "2", "³" to "3",
        )
    }
}
