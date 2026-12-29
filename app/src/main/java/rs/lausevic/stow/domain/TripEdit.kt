// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.db.ruleColumns
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.RuleType

/**
 * Pravila za broj komada na postojećem putovanju: izmena datuma i ručna količina.
 *
 * Lista se pri izmeni datuma ne pravi ponovo (to bi pojelo ono što je već spakovano ili
 * ručno dodato); menja se samo broj komada stavki čije pravilo zavisi od noći, i to tek kad
 * korisnik potvrdi. Ručno podešen broj se menja samo uz poseban izbor.
 */
object TripEdit {

    /** Granice ručne količine. */
    const val MIN_QUANTITY = 1
    const val MAX_QUANTITY = 99

    data class Change(val itemId: Long, val from: Int?, val to: Int?, val manual: Boolean = false)

    /** Šta od ponuđenog preračuna korisnik prihvata. */
    enum class Recalculation { NONE, AUTOMATIC, ALL }

    /** Predloženi broj za stavku: pravilo zamrznuto na stavci i dužina putovanja. */
    fun suggested(item: TripItemEntity, seedKey: String?, nights: Int?): Int? =
        if (item.kind == ItemKind.TASK) null else DefaultContent.quantity(item.ruleColumns().toRule(), seedKey, nights)

    /**
     * Stavke kojima bi se broj promenio kad se broj noći promeni sa [oldNights] na [nights].
     * Ručna stavka je na spisku samo ako se njen PREDLOG menja, pa preimenovanje putovanja
     * ne pita za nju. [seedKeyOf] je seed ključ stavke kataloga (pravilo 14 noći ga traži i
     * kad je stavka izmenjena).
     */
    fun recalculate(
        items: List<TripItemEntity>,
        oldNights: Int?,
        nights: Int?,
        seedKeyOf: (TripItemEntity) -> String? = { it.seedKey },
    ): List<Change> =
        items.mapNotNull { item ->
            if (item.ruleType != RuleType.PER_NIGHTS) return@mapNotNull null
            val next = suggested(item, seedKeyOf(item), nights)
            if (next == item.quantityCount) return@mapNotNull null
            if (item.quantityManual && (next == null || next == suggested(item, seedKeyOf(item), oldNights))) {
                return@mapNotNull null
            }
            Change(item.id, item.quantityCount, next, item.quantityManual)
        }

    /** Primena prihvaćenih izmena; `ruleArgs` pamti noći po kojima je broj izračunat. */
    fun apply(
        items: List<TripItemEntity>,
        changes: List<Change>,
        nights: Int?,
        now: Long,
        choice: Recalculation = Recalculation.AUTOMATIC,
    ): List<TripItemEntity> {
        val accepted = when (choice) {
            Recalculation.NONE -> emptyList()
            Recalculation.AUTOMATIC -> changes.filterNot { it.manual }
            Recalculation.ALL -> changes
        }.associateBy { it.itemId }
        return items.mapNotNull { item ->
            val change = accepted[item.id] ?: return@mapNotNull null
            item.copy(
                quantityCount = change.to,
                quantityManual = false,
                ruleArgs = if (item.ruleId != null) nights?.let { """{"nights":$it}""" } else item.ruleArgs,
                updatedAt = now,
            )
        }
    }

    /**
     * Korak ručne količine (+1 / −1). Stavka bez broja kreće od jedan. Broj jednak predlogu
     * nije ručni.
     */
    fun step(item: TripItemEntity, delta: Int, suggested: Int?, now: Long): TripItemEntity {
        if (item.kind == ItemKind.TASK) return item
        val current = item.quantityCount ?: MIN_QUANTITY
        // Predlog preko granice (seed je nema) ne sme da se smanji prvim "+".
        val next = (current + delta).coerceIn(MIN_QUANTITY, maxOf(MAX_QUANTITY, current))
        if (next == current) return item
        return item.copy(quantityCount = next, quantityManual = next != suggested, updatedAt = now)
    }

    /** Nazad na predlog. */
    fun reset(item: TripItemEntity, suggested: Int?, now: Long): TripItemEntity =
        item.copy(quantityCount = suggested, quantityManual = false, updatedAt = now)
}
