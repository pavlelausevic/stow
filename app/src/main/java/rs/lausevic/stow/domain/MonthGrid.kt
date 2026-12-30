// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Mreža meseca za kalendar ispod broja noći, nedelja počinje ponedeljkom.
 *
 * Dodir na dan postavlja polazak; boji se polazak, svaki dan do povratka i povratak
 * (`noći + 1` dana). Jedino mesto tog pravila: prikaz i datumi putovanja ga oba zovu.
 */
object MonthGrid {

    /** Redovi od po 7 ćelija; `null` je prazna ćelija pre prvog ili posle poslednjeg dana. */
    fun weeks(month: YearMonth): List<List<LocalDate?>> {
        val leading = month.atDay(1).dayOfWeek.value - DayOfWeek.MONDAY.value
        val cells = List(leading) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        val padded = cells + List((7 - cells.size % 7) % 7) { null }
        return padded.chunked(7)
    }

    enum class Mark { NONE, START, BETWEEN, END }

    /** Gde je dan u odnosu na izabrani boravak. Bez polaska ili bez noći nema boravka. */
    fun mark(day: LocalDate, start: LocalDate?, nights: Int?): Mark {
        if (start == null || nights == null || nights < 1) return Mark.NONE
        val end = start.plusDays(nights.toLong())
        return when {
            day == start -> Mark.START
            day == end -> Mark.END
            day.isAfter(start) && day.isBefore(end) -> Mark.BETWEEN
            else -> Mark.NONE
        }
    }

    /** Epoch dani polaska i povratka; bez noći putovanje nema datume. */
    fun dates(start: LocalDate?, nights: Int?): Pair<Long, Long>? {
        if (start == null || nights == null || nights < 1) return null
        return start.toEpochDay() to start.plusDays(nights.toLong()).toEpochDay()
    }
}
