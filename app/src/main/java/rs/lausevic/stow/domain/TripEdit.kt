// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.db.ruleColumns
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.QuantityRule.Companion.resolve
import rs.lausevic.stow.data.model.QuantityRuleColumns
import rs.lausevic.stow.data.model.RuleType

/**
 * Pravila za broj komada na postojećem putovanju: izmena datuma i ručna količina.
 *
 * Lista se pri izmeni datuma ne pravi ponovo (to bi pojelo ono što je već spakovano ili
 * ručno dodato); menja se samo broj komada stavki čije pravilo zavisi od noći, i to tek kad
 * korisnik potvrdi. Ručno podešen broj se menja samo uz poseban izbor.
 */
object TripEdit {

    /** Granice ručne količine; nula znači „ne nosi se" ([TripItemEntity.counted]). */
    const val MIN_QUANTITY = 0
    const val MAX_QUANTITY = 99

    /** Stavka bez broja je jedan komad. */
    const val NO_NUMBER = 1

    data class Change(
        val itemId: Long,
        val from: Int?,
        val to: Int?,
        /** Pravilo po kom je [to] izračunat; upisuje se na stavku kad se izmena prihvati. */
        val rule: QuantityRuleColumns,
        val manual: Boolean = false,
    )

    /** Šta od ponuđenog preračuna korisnik prihvata. */
    enum class Recalculation { NONE, AUTOMATIC, ALL }

    /** Predloženi broj za stavku: pravilo zamrznuto na stavci i dužina putovanja. */
    fun suggested(item: TripItemEntity, nights: Int?): Int? =
        if (item.kind == ItemKind.TASK) null else item.ruleColumns().toRule().resolve(nights)

    /**
     * Stavke kojima bi se broj promenio kad se broj noći promeni sa [oldNights] na [nights];
     * ako se ne menja, ništa (preimenovanje nikad ne pita). Staro seed pravilo za veš i
     * čarape se ovde nudi kao novo ([DefaultContent.currentRule]). Ručna stavka je na spisku
     * samo ako se njen PREDLOG menja. [seedKeyOf] je seed ključ neizmenjene stavke kataloga.
     */
    fun recalculate(
        items: List<TripItemEntity>,
        oldNights: Int?,
        nights: Int?,
        seedKeyOf: (TripItemEntity) -> String? = { it.seedKey },
    ): List<Change> {
        if (oldNights == nights) return emptyList()
        return items.mapNotNull { item ->
            if (item.ruleType != RuleType.PER_NIGHTS || item.kind == ItemKind.TASK) return@mapNotNull null
            val columns = DefaultContent.currentRule(item.ruleColumns(), seedKeyOf(item))
            val next = columns.toRule().resolve(nights)
            if (next == item.quantityCount) return@mapNotNull null
            if (item.quantityManual && (next == null || next == columns.toRule().resolve(oldNights))) {
                return@mapNotNull null
            }
            Change(item.id, item.quantityCount, next, columns, item.quantityManual)
        }
    }

    /**
     * Primena prihvaćenih izmena; `ruleArgs` pamti noći po kojima je broj izračunat. Ručna
     * stavka koja ostaje ("moje ostaju") zadržava broj, ali dobija novo pravilo, pa je
     * "Vrati na predloženo" posle toga tačno.
     */
    fun apply(
        items: List<TripItemEntity>,
        changes: List<Change>,
        nights: Int?,
        now: Long,
        choice: Recalculation = Recalculation.AUTOMATIC,
    ): List<TripItemEntity> {
        if (choice == Recalculation.NONE) return emptyList()
        val byId = changes.associateBy { it.itemId }
        return items.mapNotNull { item ->
            val change = byId[item.id] ?: return@mapNotNull null
            val ruled = item.copy(rulePer = change.rule.per, rulePlus = change.rule.plus, ruleCap = change.rule.cap)
            if (change.manual && choice != Recalculation.ALL) {
                return@mapNotNull ruled.takeIf { it != item }?.copy(updatedAt = now)
            }
            ruled.copy(
                quantityCount = change.to,
                quantityManual = false,
                ruleArgs = if (item.ruleId != null) nights?.let { """{"nights":$it}""" } else item.ruleArgs,
                updatedAt = now,
            )
        }
    }

    /**
     * Korak ručne količine (+1 / −1). Stavka bez broja kreće od jedan; minus sa jedan daje nulu. Broj jednak predlogu
     * nije ručni.
     */
    fun step(item: TripItemEntity, delta: Int, suggested: Int?, now: Long): TripItemEntity {
        if (item.kind == ItemKind.TASK) return item
        val current = item.quantityCount ?: NO_NUMBER
        // Predlog preko granice (seed je nema) ne sme da se smanji prvim "+".
        val next = (current + delta).coerceIn(MIN_QUANTITY, maxOf(MAX_QUANTITY, current))
        if (next == current) return item
        return item.copy(quantityCount = next, quantityManual = next != suggested, updatedAt = now)
    }

    /** Nazad na predlog. */
    fun reset(item: TripItemEntity, suggested: Int?, now: Long): TripItemEntity =
        item.copy(quantityCount = suggested, quantityManual = false, updatedAt = now)
}
