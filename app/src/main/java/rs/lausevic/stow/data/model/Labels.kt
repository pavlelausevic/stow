// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.data.model

import androidx.annotation.StringRes
import rs.lausevic.stow.R

/**
 * Tekstovi koji se sastavljaju iz stanja, na jednom mestu. Ekran ih razrešava sa
 * `stringResource`, PDF sa `context.getString` — oba dobijaju isti resurs i iste argumente,
 * pa "1 na 2 noći, +1, do 5" ne može da glasi drugačije na listi i u PDF-u.
 */
object Labels {

    @StringRes
    fun bag(bag: Bag): Int = when (bag) {
        Bag.CHECKED -> R.string.bag_checked
        Bag.CARRY_ON -> R.string.bag_carry_on
        Bag.PERSONAL -> R.string.bag_personal
        Bag.UNASSIGNED -> R.string.bag_unassigned
    }

    /** Resurs i argument jednog dela teksta. */
    data class Part(@StringRes val res: Int, val arg: Int)

    /**
     * Pravilo količine kao delovi teksta; prazno kad nema šta da se kaže (zadatak, fiksna
     * količina, bez pravila). Sastavlja se pri prikazu, nikad se ne upisuje u bazu.
     */
    fun quantityRule(kind: ItemKind, type: RuleType, per: Int?, plus: Int?, cap: Int?): List<Part> {
        if (kind == ItemKind.TASK || type != RuleType.PER_NIGHTS) return emptyList()
        val every = per ?: 1
        return buildList {
            // "Po noći, +1" je isto što i "po danu" (dana je jedan više nego noći).
            val perDay = every == 1 && (plus ?: 0) >= 1
            add(
                when {
                    perDay -> Part(R.string.quantity_per_day, 1)
                    every == 1 -> Part(R.string.quantity_per_nights, 1)
                    else -> Part(R.string.quantity_per_nights_n, every)
                },
            )
            val spare = (plus ?: 0) - if (perDay) 1 else 0
            if (spare > 0) add(Part(R.string.quantity_plus, spare))
            cap?.let { add(Part(R.string.quantity_cap, it)) }
        }
    }
}
