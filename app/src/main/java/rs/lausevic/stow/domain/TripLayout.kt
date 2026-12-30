// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

/**
 * U koju sekciju putovanja ide stavka kataloga, i kojim redom stoje sekcije.
 *
 * Jedino mesto ovog pravila: čarobnjak ga zove za svaku stavku podrazumevanog sadržaja,
 * pa stavka koju je korisnik sam dodao u katalog sleće tamo gde joj je sekcija, a ne u
 * slučajnu.
 */
object TripLayout {

    /** Seed sekcija: ključ i naslovi na oba jezika. */
    data class SeedSection(val key: String, val titles: Set<String>)

    sealed interface Place {
        data class Seed(val key: String) : Place
        data class Custom(val title: String) : Place
    }

    /** Sekcija za sve što nema svoju. */
    const val OTHER = "other"

    /**
     * Prvo sekcija koju stavka ima u katalogu (korisnik je mogao da je promeni): ako se
     * naslov poklapa sa seed sekcijom na bilo kom jeziku, to je ta sekcija, inače
     * korisnikova sekcija tog naslova. Bez sekcije u katalogu: sekcija iz seed-a, pa "Ostalo".
     */
    fun placeFor(
        catalogSection: String?,
        seedSectionOfItem: String?,
        seedSections: List<SeedSection>,
    ): Place {
        val title = catalogSection?.trim()?.takeIf { it.isNotEmpty() }
        if (title != null) {
            val normalized = TextMatching.normalize(title)
            seedSections.firstOrNull { section ->
                section.titles.any { TextMatching.normalize(it) == normalized }
            }?.let { return Place.Seed(it.key) }
            return Place.Custom(title)
        }
        if (seedSectionOfItem != null && seedSections.any { it.key == seedSectionOfItem }) {
            return Place.Seed(seedSectionOfItem)
        }
        return Place.Seed(OTHER)
    }

    /** Seed sekcije redom iz seed-a, pa korisnikove redom pojavljivanja, pa "Ostalo". */
    fun order(places: List<Place>, seedSections: List<SeedSection>): List<Place> {
        val distinct = places.distinct()
        val seedIndex = seedSections.mapIndexed { index, section -> section.key to index }.toMap()
        val seed = distinct.filterIsInstance<Place.Seed>()
            .filter { it.key != OTHER }
            .sortedBy { seedIndex[it.key] ?: Int.MAX_VALUE }
        val custom = distinct.filterIsInstance<Place.Custom>()
        val other = distinct.filter { it == Place.Seed(OTHER) }
        return seed + custom + other
    }
}
