// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.domain

import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.QuantityRuleColumns
import rs.lausevic.stow.data.model.RuleType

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

    /** Seed ključ podrazumevanog putnika ("Ja"). */
    const val DEFAULT_TRAVELLER = "traveller_1"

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
     * Seed veš i čarape su do seed verzije 4 bili "po noći, +1, najviše 10"; sada je broj
     * dana puta + 1, bez granice. Stavka sa tačno starim seed pravilom dobija novo; svako
     * drugo pravilo je korisnikovo i ostaje. [seedKey] je `null` za izmenjenu stavku.
     * Jedino mesto ovog pravila: seed, uvoz, kopija i preračun ga zovu.
     */
    fun currentRule(rule: QuantityRuleColumns, seedKey: String?): QuantityRuleColumns =
        if (seedKey in ONE_PER_DAY && rule == OLD_PER_DAY_RULE) PER_DAY_RULE else rule

    private val ONE_PER_DAY = setOf("underwear", "socks")
    private val OLD_PER_DAY_RULE = QuantityRuleColumns(RuleType.PER_NIGHTS, per = 1, plus = 1, cap = 10)
    private val PER_DAY_RULE = QuantityRuleColumns(RuleType.PER_NIGHTS, per = 1, plus = 2, cap = null)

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
