// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import rs.lausevic.stow.data.db.TRASH_DAYS
import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.model.QuantityRule.Companion.resolve
import rs.lausevic.stow.data.model.QuantityRuleColumns
import rs.lausevic.stow.data.model.RuleType
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.MonthGrid
import rs.lausevic.stow.domain.TripEdit
import rs.lausevic.stow.domain.TripFields
import rs.lausevic.stow.domain.TripLayout
import rs.lausevic.stow.ui.components.JustifiedRows
import rs.lausevic.stow.ui.screens.trashDaysLeft
import java.time.LocalDate
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/**
 * Nasumični testovi čistih pravila putovanja (RULES.md, redovi L, E, K, T).
 * Seme je fiksno; pad ispisuje seme i slučaj.
 */
class TripRulesPropertyTest {

    private class Lcg(seed: Long) {
        private var state = seed
        fun next(bound: Int): Int {
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 33) % bound).toInt()
        }
    }

    private val seedSections = listOf(
        TripLayout.SeedSection("documents", setOf("Dokumenta i novac", "Documents and money")),
        TripLayout.SeedSection("clothing", setOf("Odeća", "Clothing")),
        TripLayout.SeedSection("before_leaving", setOf("Pre polaska", "Before leaving")),
        TripLayout.SeedSection(TripLayout.OTHER, setOf("Ostalo", "Everything else")),
    )

    @Test
    fun `L1-L3 an item lands in its catalogue section and sections keep seed order`() {
        val seedValue = 11L
        val random = Lcg(seedValue)
        val titles = listOf(
            null, "", "  ", "Odeća", "odeca", "CLOTHING", "Documents and money", "Ronjenje", "Za bebu", "Ostalo",
        )
        val keys = listOf(null, "documents", "clothing", "before_leaving", "nepoznato")

        repeat(5_000) { case ->
            val places = List(1 + random.next(12)) {
                TripLayout.placeFor(titles[random.next(titles.size)], keys[random.next(keys.size)], seedSections)
            }
            val why = "seme $seedValue, slučaj $case: $places"
            places.forEach { place ->
                if (place is TripLayout.Place.Custom) {
                    assertTrue("$why: prazan naslov sekcije", place.title.isNotBlank())
                    assertTrue(
                        "$why: naslov seed sekcije postao korisnikova sekcija",
                        seedSections.none { s -> s.titles.any { it.equals(place.title, ignoreCase = true) } },
                    )
                }
            }
            val ordered = TripLayout.order(places, seedSections)
            assertEquals("$why: sekcija dvaput ili izgubljena", places.toSet(), ordered.toSet())
            assertEquals("$why: duplikat", ordered.size, ordered.toSet().size)
            val kinds = ordered.map {
                when {
                    it == TripLayout.Place.Seed(TripLayout.OTHER) -> 2
                    it is TripLayout.Place.Custom -> 1
                    else -> 0
                }
            }
            assertEquals("$why: seed, pa korisnikove, pa Ostalo", kinds.sorted(), kinds)
            val seedIdx = ordered.filterIsInstance<TripLayout.Place.Seed>()
                .map { p -> seedSections.indexOfFirst { it.key == p.key } }
            assertEquals("$why: seed redosled", seedIdx.sorted(), seedIdx)
        }
    }

    @Test
    fun `L4 a title typed in either language finds the same seed section`() {
        assertEquals(
            TripLayout.Place.Seed("clothing"),
            TripLayout.placeFor(" odeca ", "documents", seedSections),
        )
        assertEquals(TripLayout.Place.Seed("documents"), TripLayout.placeFor(null, "documents", seedSections))
        assertEquals(TripLayout.Place.Seed(TripLayout.OTHER), TripLayout.placeFor(null, "nepoznato", seedSections))
    }

    private fun randomItem(random: Lcg, id: Long, nights: Int?): TripItemEntity {
        val type = RuleType.entries[random.next(3)]
        val per = 1 + random.next(4)
        val plus = random.next(3)
        val cap = if (random.next(2) == 0) null else 1 + random.next(10)
        val item = TripItemEntity(
            id = id, tripSectionId = 1, title = "S$id",
            ruleType = type, rulePer = per, rulePlus = plus, ruleCap = cap,
            ruleId = if (random.next(2) == 0) null else "core",
        )
        val count = TripEdit.recalculate(listOf(item.copy(quantityCount = -1)), null, nights).firstOrNull()?.to
        return item.copy(quantityCount = if (type == RuleType.FIXED) per else count)
    }

    @Test
    fun `E1-E3 a date change touches only per-night items and a second pass changes nothing`() {
        val seedValue = 28L
        val random = Lcg(seedValue)
        repeat(5_000) { case ->
            val before = if (random.next(6) == 0) null else 1 + random.next(30)
            val after = if (random.next(6) == 0) null else 1 + random.next(30)
            val items = List(1 + random.next(15)) { randomItem(random, it.toLong(), before) }
            val why = "seme $seedValue, slučaj $case: $before→$after"

            val changes = TripEdit.recalculate(items, before, after)
            val byId = items.associateBy { it.id }
            assertTrue(
                "$why: menja stavku koja ne zavisi od noći",
                changes.all { byId.getValue(it.itemId).ruleType == RuleType.PER_NIGHTS },
            )
            assertTrue("$why: prazna izmena", changes.all { it.from != it.to })
            if (before == after) assertTrue("$why: isti broj noći, a izmena", changes.isEmpty())

            val updated = TripEdit.apply(items, changes, after, now = 99)
            assertEquals(changes.size, updated.size)
            val merged = items.map { item -> updated.firstOrNull { it.id == item.id } ?: item }
            assertTrue("$why: drugi prolaz nešto menja", TripEdit.recalculate(merged, before, after).isEmpty())
            updated.forEach { item ->
                assertEquals(byId.getValue(item.id).copy(quantityCount = item.quantityCount, ruleArgs = item.ruleArgs, updatedAt = 99), item)
            }
        }
    }

    @Test
    fun `Q1-Q5 a hand-set quantity survives everything but an explicit choice`() {
        val seedValue = 29L
        val random = Lcg(seedValue)
        repeat(5_000) { case ->
            var nights = if (random.next(6) == 0) null else 1 + random.next(30)
            val original = randomItem(random, 1, nights)
            var item = original
            repeat(1 + random.next(8)) { turn ->
                val suggested = TripEdit.suggested(item, nights)
                val why = "seme $seedValue, slučaj $case, korak $turn: $item, noći $nights"
                when (random.next(3)) {
                    0 -> {
                        val delta = if (random.next(2) == 0) 1 else -1
                        val next = TripEdit.step(item, delta, suggested, 5)
                        if (next != item) {
                            assertEquals(why, (item.quantityCount ?: 1) + delta, next.quantityCount)
                            assertEquals(why, next.quantityCount != suggested, next.quantityManual)
                        }
                        assertTrue(why, next.quantityCount == null || next.quantityCount!! >= TripEdit.MIN_QUANTITY)
                        item = next
                    }
                    1 -> {
                        item = TripEdit.reset(item, suggested, 5)
                        assertEquals(why, suggested, item.quantityCount)
                        assertTrue(why, !item.quantityManual)
                    }
                    else -> {
                        val after = if (random.next(6) == 0) null else 1 + random.next(30)
                        val changes = TripEdit.recalculate(listOf(item), nights, after)
                        if (after == nights && item.quantityManual) assertTrue("$why: pita bez promene noći", changes.isEmpty())
                        val choice = TripEdit.Recalculation.entries[random.next(3)]
                        val updated = TripEdit.apply(listOf(item), changes, after, 5, choice).singleOrNull()
                        if (item.quantityManual && choice != TripEdit.Recalculation.ALL) {
                            assertTrue(
                                "$why: ručni broj pregažen",
                                updated == null || updated.quantityManual && updated.quantityCount == item.quantityCount,
                            )
                        } else if (updated != null) {
                            assertTrue(why, !updated.quantityManual)
                        }
                        item = updated ?: item
                        nights = after
                    }
                }
            }
        }
    }

    @Test
    fun `D9 E4 untouched underwear and socks are one per day plus one, whatever the old trip had`() {
        val old = QuantityRuleColumns(RuleType.PER_NIGHTS, 1, 1, 10)
        val random = Lcg(30L)
        repeat(3_000) { case ->
            val nights = 1 + random.next(365)
            val key = listOf("socks", "underwear", "tshirts", null)[random.next(4)]
            val rule = QuantityRuleColumns(
                RuleType.PER_NIGHTS, 1, 1 + random.next(2), if (random.next(2) == 0) 10 else null,
            )
            val why = "seme 30, slučaj $case: $key, $rule, $nights noći"
            val current = DefaultContent.currentRule(rule, key)
            if (rule == old && (key == "socks" || key == "underwear")) {
                assertEquals(why, nights + 2, current.toRule().resolve(nights))
            } else {
                assertEquals("$why: tuđe pravilo se ne dira", rule, current)
            }
            assertEquals(why, current, DefaultContent.currentRule(current, key))

            val item = TripItemEntity(
                id = 1, tripSectionId = 1, title = "S", quantityCount = old.toRule().resolve(nights),
                ruleType = old.type, rulePer = old.per, rulePlus = old.plus, ruleCap = old.cap, seedKey = "socks",
            )
            assertTrue("$why: bez promene noći se ne pita", TripEdit.recalculate(listOf(item), nights, nights).isEmpty())
        }
    }

    @Test
    fun `K1-K3 every day of a month appears once under its weekday and a stay marks nights plus one days`() {
        val seedValue = 5L
        val random = Lcg(seedValue)
        repeat(3_000) { case ->
            val month = YearMonth.of(1990 + random.next(80), 1 + random.next(12))
            val weeks = MonthGrid.weeks(month)
            val why = "seme $seedValue, slučaj $case: $month"
            assertTrue("$why: red nije 7", weeks.all { it.size == 7 })
            val days = weeks.flatten().filterNotNull()
            assertEquals("$why: dan fali ili dvaput", (1..month.lengthOfMonth()).toList(), days.map { it.dayOfMonth })
            weeks.forEach { week ->
                week.forEachIndexed { col, day -> if (day != null) assertEquals(why, col + 1, day.dayOfWeek.value) }
            }

            val start = month.atDay(1 + random.next(month.lengthOfMonth()))
            val nights = random.next(40)
            val window = (-5L..50L).map { start.plusDays(it) }
            val marks = window.map { MonthGrid.mark(it, start, nights) }
            val marked = marks.count { it != MonthGrid.Mark.NONE }
            if (nights == 0) {
                assertEquals("$why: bez noći nema boravka", 0, marked)
                assertEquals(null, MonthGrid.dates(start, nights))
            } else {
                assertEquals("$why: $nights noći", nights + 1, marked)
                assertEquals(1, marks.count { it == MonthGrid.Mark.START })
                assertEquals(1, marks.count { it == MonthGrid.Mark.END })
                assertEquals(start.toEpochDay() to start.toEpochDay() + nights, MonthGrid.dates(start, nights))
            }
        }
        assertEquals(MonthGrid.Mark.NONE, MonthGrid.mark(LocalDate.of(2026, 1, 1), null, 3))
    }

    @Test
    fun `T1 the trash counts down from thirty and never shows zero before it empties`() {
        val day = TimeUnit.DAYS.toMillis(1)
        val random = Lcg(30L)
        val deletedAt = 1_700_000_000_000L
        assertEquals(TRASH_DAYS, trashDaysLeft(deletedAt, deletedAt))
        var previous = TRASH_DAYS
        val steps = (0 until 2_000).map { random.next(TRASH_DAYS * 86_400) * 1000L }.sorted()
        steps.forEach { elapsed ->
            val left = trashDaysLeft(deletedAt, deletedAt + elapsed)
            assertTrue("posle $elapsed ms: $left", left in 1..TRASH_DAYS)
            assertTrue("broj dana raste", left <= previous)
            previous = left
        }
        assertEquals(1, trashDaysLeft(deletedAt, deletedAt + (TRASH_DAYS - 1) * day + 1))
    }

    @Test
    fun `K4 a nights value outside one to 365 can never be saved`() {
        val random = Lcg(365L)
        val names = listOf("", " ", "Split", "  Tara ")
        repeat(5_000) { case ->
            val text = when (random.next(5)) {
                0 -> ""
                1 -> " ".repeat(random.next(3))
                2 -> (random.next(800) - 200).toString()
                3 -> " ${1 + random.next(365)} "
                else -> listOf("7a", "1.5", "--", "007", "366", "0")[random.next(6)]
            }
            val name = names[random.next(names.size)]
            val destination = names[random.next(names.size)]
            val why = "slučaj $case: '$text' / '$name' / '$destination'"
            val n = TripFields.nights(text)
            if (n != null) assertTrue(why, n in 1..TripFields.MAX_NIGHTS)
            if (TripFields.canSave(name, destination, text)) {
                assertTrue("$why: neispravne noći prošle", text.isBlank() || n != null)
                assertTrue("$why: putovanje bez imena", TripFields.name(name, destination).isNotEmpty())
            }
            if (text.isNotBlank() && n == null) assertTrue(why, !TripFields.canSave(name, destination, text))
        }
    }

    @Test
    fun `J1 chips keep their natural width, keep their order and touch both margins`() {
        val random = Lcg(6L)
        repeat(5_000) { case ->
            val maxWidth = 200 + random.next(900)
            val spacing = random.next(20)
            val natural = List(random.next(16)) { 20 + random.next(maxWidth + 100) }
            val rows = JustifiedRows.layout(natural, maxWidth, spacing)
            val why = "slučaj $case: $maxWidth/$spacing/$natural"
            assertEquals("$why: redosled ili broj", natural.indices.toList(), rows.flatten().map { it.first })
            rows.forEach { row ->
                assertEquals("$why: red ne dodiruje obe margine", maxWidth, row.sumOf { it.second } + spacing * (row.size - 1))
                row.forEach { (i, w) -> assertTrue("$why: tekst sečen", w >= minOf(natural[i], maxWidth)) }
            }
            // Red se prelama tek kad sledeći čip ne staje.
            rows.zipWithNext().forEach { (row, next) ->
                val used = row.sumOf { minOf(natural[it.first], maxWidth) } + spacing * (row.size - 1)
                assertTrue("$why: prelom pre vremena", used + spacing + minOf(natural[next.first().first], maxWidth) > maxWidth)
            }
        }
    }
}
