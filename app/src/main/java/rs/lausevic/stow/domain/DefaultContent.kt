// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.QuantityRule
import rs.lausevic.stow.data.model.QuantityRule.Companion.resolve

/**
 * Grupa podrazumevanog sadržaja. U bazi je `groupKey` (+ `activityId` za aktivnost).
 *
 * Svaka grupa ima i `ruleId` koji stavka putovanja pamti, pa "zašto je ovo ovde?" ima
 * šta da pokaže. Za uvek, smeštaj i dužinu ID je isti kao pre podrazumevanog sadržaja,
 * pa stara putovanja i dalje dobijaju objašnjenje.
 */
sealed interface DefaultGroup {
    val key: String

    data object Always : DefaultGroup {
        override val key = "always"
    }

    data class Stay(val accommodation: Accommodation) : DefaultGroup {
        override val key = "stay." + accommodation.name
    }

    data class Nights(val min: Int) : DefaultGroup {
        override val key = "nights.$min"
    }

    data class Activity(val activityId: Long) : DefaultGroup {
        override val key = ACTIVITY_KEY
    }

    companion object {
        const val ACTIVITY_KEY = "activity"

        /** Obrnuto od [key]; nepoznat ključ (iz novije verzije) vraća `null`. */
        fun of(groupKey: String, activityId: Long?): DefaultGroup? = when {
            groupKey == Always.key -> Always
            groupKey == ACTIVITY_KEY -> activityId?.let(::Activity)
            groupKey.startsWith("stay.") ->
                Accommodation.entries.firstOrNull { it.name == groupKey.removePrefix("stay.") }?.let(::Stay)
            groupKey.startsWith("nights.") ->
                groupKey.removePrefix("nights.").toIntOrNull()?.takeIf { it in DefaultContent.NIGHT_STEPS }?.let(::Nights)
            else -> null
        }
    }
}

/**
 * Šta čarobnjak stavlja na novo putovanje. Jedini izvor tog pravila: čarobnjakov pregled
 * i samo pravljenje putovanja zovu iste funkcije, pa pregled ne može da laže.
 *
 * Bez modela i bez verovatnoća: lista je ishod odgovora koje korisnik vidi, a sadržaj
 * svake grupe sam bira u Podešavanjima.
 */
object DefaultContent {

    /** Pragovi dužine: od 5 noći rotacija odeće, od 14 pranje umesto pakovanja. */
    val NIGHT_STEPS = listOf(5, 14)

    data class Answers(
        val accommodation: Accommodation,
        val nights: Int?,
        /** Izabrane aktivnosti, redom kojim stoje u podešavanjima. */
        val activityIds: List<Long>,
    )

    data class Entry(val group: DefaultGroup, val catalogItemId: Long, val sortOrder: Int)

    data class Pick(val catalogItemId: Long, val group: DefaultGroup)

    /** Grupe koje važe za odgovore, redom primene. */
    fun groupsFor(answers: Answers): List<DefaultGroup> = buildList {
        add(DefaultGroup.Always)
        add(DefaultGroup.Stay(answers.accommodation))
        NIGHT_STEPS.forEach { min ->
            if (answers.nights != null && answers.nights >= min) add(DefaultGroup.Nights(min))
        }
        answers.activityIds.distinct().forEach { add(DefaultGroup.Activity(it)) }
    }

    /**
     * Stavke za putovanje. Svaka stavka kataloga najviše jednom; pripada PRVOJ grupi koja
     * ju je navela (redom [groupsFor], pa redom stavki u grupi).
     */
    fun select(answers: Answers, entries: List<Entry>): List<Pick> {
        val byGroup = entries.groupBy { it.group }
        val seen = mutableSetOf<Long>()
        return groupsFor(answers).flatMap { group ->
            byGroup[group].orEmpty()
                .sortedBy { it.sortOrder }
                .filter { seen.add(it.catalogItemId) }
                .map { Pick(it.catalogItemId, group) }
        }
    }

    /**
     * Broj komada na putovanju. Jedino mesto ovog pravila: pravljenje putovanja i izmena
     * datuma ga oba zovu, pa se čarape vrate na pravilo po noći kad putovanje skrati.
     */
    fun quantity(rule: QuantityRule, seedKey: String?, nights: Int?): Int? =
        (quantityOverride(seedKey, nights) ?: rule).resolve(nights)

    /**
     * Količina koju dužina menja bez obzira na katalog: preko dve nedelje se pere, pa
     * pravilo po noći ne sme da traži petnaest pari čarapa. Ključ je seed ključ stavke.
     */
    fun quantityOverride(seedKey: String?, nights: Int?): QuantityRule? =
        if (nights != null && nights >= NIGHT_STEPS.last() && seedKey in WASHED_NOT_PACKED) {
            QuantityRule.Fixed(10)
        } else {
            null
        }

    private val WASHED_NOT_PACKED = setOf("underwear", "socks")

    // --- ID pravila koje stavka putovanja pamti ---

    const val RULE_CORE = "core"
    const val RULE_NIGHTS_GTE5 = "nights.gte5.rotation"
    const val RULE_NIGHTS_GTE14 = "nights.gte14.laundry"
    const val RULE_ACTIVITY_PREFIX = "activity."

    /** Za aktivnost: seed ključ ako ga ima (ID se ne menja pri preimenovanju), inače UUID. */
    fun ruleId(group: DefaultGroup, activityKey: (Long) -> String?): String = when (group) {
        DefaultGroup.Always -> RULE_CORE
        is DefaultGroup.Stay -> "accommodation." + group.accommodation.name.lowercase()
        is DefaultGroup.Nights -> if (group.min >= NIGHT_STEPS.last()) RULE_NIGHTS_GTE14 else RULE_NIGHTS_GTE5
        is DefaultGroup.Activity -> RULE_ACTIVITY_PREFIX + (activityKey(group.activityId) ?: group.activityId)
    }
}
