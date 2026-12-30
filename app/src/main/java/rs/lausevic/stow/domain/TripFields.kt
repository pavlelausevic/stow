// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

/**
 * Polja putovanja kako ih kucaju čarobnjak i izmena putovanja. Jedino mesto ovih pravila:
 * oba ekrana zovu iste funkcije, pa ne mogu da se raziđu oko toga šta se sme sačuvati.
 */
object TripFields {

    const val MAX_NIGHTS = 365

    /** Broj noći iz polja; prazno ili van 1..[MAX_NIGHTS] je `null`. */
    fun nights(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in 1..MAX_NIGHTS }

    /** Prazno polje znači "bez datuma" i važi; ukucan broj van opsega ne važi. */
    fun nightsValid(text: String): Boolean = text.isBlank() || nights(text) != null

    fun hasName(name: String, destination: String): Boolean = name.isNotBlank() || destination.isNotBlank()

    /** Sačuvati se sme putovanje koje ima ime ili odredište i ispravan broj noći. */
    fun canSave(name: String, destination: String, nightsText: String): Boolean =
        hasName(name, destination) && nightsValid(nightsText)

    /** Bez imena putovanje se zove po odredištu. */
    fun name(name: String, destination: String): String = name.trim().ifEmpty { destination.trim() }

    fun destination(destination: String): String? = destination.trim().ifEmpty { null }
}
