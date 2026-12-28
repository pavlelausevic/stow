// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.db.ruleColumns
import rs.lausevic.stow.data.model.RuleType

/**
 * Izmena datuma postojećeg putovanja. Lista se ne pravi ponovo (to bi pojelo ono što je
 * već spakovano ili ručno dodato); menja se samo broj komada stavki čije pravilo zavisi
 * od noći, i to tek kad korisnik potvrdi.
 */
object TripEdit {

    data class Change(val itemId: Long, val from: Int?, val to: Int?)

    /**
     * Stavke kojima se broj menja za novi broj noći. Ništa drugo se ne dira. [seedKeyOf]
     * je seed ključ stavke kataloga (pravilo 14 noći ga traži i kad je stavka izmenjena).
     */
    fun recalculate(
        items: List<TripItemEntity>,
        nights: Int?,
        seedKeyOf: (TripItemEntity) -> String? = { it.seedKey },
    ): List<Change> =
        items.mapNotNull { item ->
            if (item.ruleType != RuleType.PER_NIGHTS) return@mapNotNull null
            val next = DefaultContent.quantity(item.ruleColumns().toRule(), seedKeyOf(item), nights)
            if (next == item.quantityCount) null else Change(item.id, item.quantityCount, next)
        }

    /** Primena izmena na stavke; `ruleArgs` pamti noći po kojima je broj izračunat. */
    fun apply(items: List<TripItemEntity>, changes: List<Change>, nights: Int?, now: Long): List<TripItemEntity> {
        val byId = changes.associateBy { it.itemId }
        return items.mapNotNull { item ->
            val change = byId[item.id] ?: return@mapNotNull null
            item.copy(
                quantityCount = change.to,
                ruleArgs = if (item.ruleId != null) nights?.let { """{"nights":$it}""" } else item.ruleArgs,
                updatedAt = now,
            )
        }
    }
}
