// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

/**
 * Šta "Nazad" radi na ekranu putovanja. Otvoreno polje za pretragu ili preuređivanje je
 * privremeno stanje ekrana: prvi "Nazad" ga zatvara, tek sledeći napušta ekran.
 */
object TripBack {

    data class State(val searching: Boolean, val reordering: Boolean, val query: String)

    /** Novo stanje posle "Nazad", ili `null` kad nema šta da se zatvori i ekran se napušta. */
    fun close(state: State): State? =
        if (state.searching || state.reordering) State(searching = false, reordering = false, query = "")
        else null
}
