// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Formati datuma za listu putovanja i PDF. Svaki se pravi za zadati jezik u trenutku
 * upotrebe: formatter napravljen jednom (`val` na vrhu fajla) pamti jezik iz trenutka
 * pravljenja, pa posle promene jezika u aplikaciji datumi ostanu na starom do restarta
 * ("28 dec" umesto "28 Dec").
 */
object DateFormats {
    fun dayMonth(locale: Locale): DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM", locale)

    fun dayMonthYear(locale: Locale): DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM yyyy", locale)
}
