// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rs.lausevic.stow.data.SettingsStore
import rs.lausevic.stow.data.db.StowDatabase
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.repo.SeedRepository
import rs.lausevic.stow.data.repo.TripComposer
import rs.lausevic.stow.data.repo.TripRepository
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.DefaultGroup

/**
 * Nasumični test podrazumevanog sadržaja (RULES.md, redovi D1–D7).
 *
 * Proročište je stari `WizardRules`, prepisan ovde: posle seed-a 3 čarobnjak mora da
 * pravi tačno istu listu kao pre, za svaki smeštaj, svaku dužinu i svaki skup starih
 * aktivnosti. Seme je fiksno; pad ispisuje seme i slučaj.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultContentPropertyTest {

    private lateinit var context: Context
    private lateinit var db: StowDatabase
    private lateinit var seed: SeedRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java).allowMainThreadQueries().build()
        seed = SeedRepository(
            context.assets, db.catalogDao(), db.travellerDao(), db.defaultsDao(), db.tripDao(),
            SettingsStore(context), db,
        )
        runBlocking { seed.apply(seed.read()) }
    }

    @After
    fun tearDown() = db.close()

    // --- proročište: stara pravila, doslovno ---

    private val coreSections = listOf(
        "documents", "electronics", "toiletries", "pharmacy",
        "clothing", "footwear", "small_things", "before_leaving", "collect_before_leaving",
    )
    private val oldActivities = linkedMapOf(
        "beach" to listOf("swimsuit", "beach_towel", "flip_flops", "sunscreen"),
        "hiking" to listOf("hiking_boots", "backpack_15l", "water_bottle", "blister_plasters"),
        "business" to listOf("laptop", "laptop_charger", "utp_cable", "nicer_shoes"),
        "driving" to listOf("driving_licence", "car_charger", "sunglasses"),
        "gym" to listOf("trainers", "gym_shorts", "gym_towel"),
        "formal" to listOf("nicer_shoes", "trousers", "shirt"),
    )

    /** (seed ključ stavke → ID pravila) kako ga je pravio stari čarobnjak. */
    private fun oracle(accommodation: Accommodation, nights: Int?, activities: List<String>): Map<String, String> {
        val file = seed.read()
        fun coreOf(sections: List<String>) =
            sections.flatMap { s -> file.items.filter { it.section == s && it.core }.map { it.key } }
        val rules = buildList {
            add("core" to coreOf(coreSections))
            when (accommodation) {
                Accommodation.HOTEL -> add("accommodation.hotel" to coreOf(listOf("hotel_extra")))
                Accommodation.APARTMENT -> add("accommodation.apartment" to coreOf(listOf("kitchen", "upkeep")))
                Accommodation.CAMPING -> add("accommodation.camping" to coreOf(listOf("kitchen")))
                Accommodation.FAMILY -> Unit
            }
            if (nights != null && nights >= 5) add("nights.gte5.rotation" to coreOf(listOf("rotation")))
            if (nights != null && nights >= 14) {
                add(
                    "nights.gte14.laundry" to
                        coreOf(listOf("laundry", "electronics_long", "health_long", "logistics")),
                )
            }
            oldActivities.forEach { (key, items) -> if (key in activities) add("activity.$key" to items) }
        }
        val out = linkedMapOf<String, String>()
        rules.forEach { (id, keys) -> keys.forEach { out.putIfAbsent(it, id) } }
        return out
    }

    private class Lcg(seed: Long) {
        private var state = seed
        fun next(bound: Int): Int {
            state = (state * 6364136223846793005L + 1442695040888963407L)
            return ((state ushr 33) % bound).toInt()
        }
    }

    @Test
    fun `D1-D4 the seeded defaults reproduce the old wizard exactly`() = runBlocking {
        val activities = db.defaultsDao().activities()
        val entries = db.defaultsDao().entries()
        val catalog = db.catalogDao().all()
        val keyOf = catalog.associate { it.id to it.seedKey }
        val usable = TripComposer.usableEntries(entries, catalog.map { it.id }.toSet())
        val activityKey = activities.associate { it.id to it.seedKey }
        val oldKeys = oldActivities.keys.toList()

        // Sve kombinacije: 4 smeštaja × (bez datuma, 1..30 noći) × 64 podskupa.
        var cases = 0
        for (accommodation in Accommodation.entries) {
            for (nights in listOf<Int?>(null) + (1..30)) {
                for (mask in 0 until 64) {
                    val chosen = oldKeys.filterIndexed { i, _ -> mask and (1 shl i) != 0 }
                    val ids = chosen.map { key -> activities.first { it.seedKey == key }.id }
                    val answers = TripComposer.answers(accommodation, nights, ids, activities)
                    val picks = DefaultContent.select(answers, usable)
                    val actual = picks.associate { pick ->
                        keyOf[pick.catalogItemId]!! to DefaultContent.ruleId(pick.group) { activityKey[it] }
                    }
                    val expected = oracle(accommodation, nights, chosen)
                    assertEquals("slučaj $accommodation/$nights/$chosen", expected, actual)
                    cases++
                }
            }
        }
        assertEquals(4 * 31 * 64, cases)
    }

    @Test
    fun `D5-D6 random answers never repeat an item and are deterministic`() = runBlocking {
        val seedValue = 20261228L
        val random = Lcg(seedValue)
        val activities = db.defaultsDao().activities()
        val catalog = db.catalogDao().all()
        val usable = TripComposer.usableEntries(db.defaultsDao().entries(), catalog.map { it.id }.toSet())

        repeat(5_000) { case ->
            val accommodation = Accommodation.entries[random.next(4)]
            val nights = if (random.next(8) == 0) null else 1 + random.next(60)
            val chosen = activities.filter { random.next(3) == 0 }.map { it.id }.shuffled(java.util.Random(case.toLong()))
            val answers = TripComposer.answers(accommodation, nights, chosen, activities)
            val picks = DefaultContent.select(answers, usable)
            val why = "seme $seedValue, slučaj $case: $accommodation/$nights/$chosen"

            assertEquals("$why: stavka dvaput", picks.size, picks.map { it.catalogItemId }.toSet().size)
            assertEquals("$why: isti odgovori, ista lista", picks, DefaultContent.select(answers, usable))
            val groups = DefaultContent.groupsFor(answers)
            assertTrue("$why: stavka iz grupe koja ne važi", picks.all { it.group in groups })
            // Redosled izbora u čipovima ne menja listu: aktivnosti idu redom iz podešavanja.
            val reversed = TripComposer.answers(accommodation, nights, chosen.reversed(), activities)
            assertEquals("$why: redosled dodira menja listu", picks, DefaultContent.select(reversed, usable))
        }
    }

    @Test
    fun `D7 the wizard preview counts exactly what compose creates`() = runBlocking {
        val random = Lcg(7L)
        val trips = TripRepository(db.tripDao(), db.catalogDao(), db.defaultsDao(), db)
        val composer = TripComposer(db.tripDao(), db.catalogDao(), db.defaultsDao(), seed, trips, db)
        val activities = db.defaultsDao().activities()
        // Arhivirana stavka ne ide na novo putovanje, ni u pregled.
        db.catalogDao().setArchived(db.catalogDao().bySeedKey("swimsuit")!!.id, true)

        repeat(40) { case ->
            val accommodation = Accommodation.entries[random.next(4)]
            val nights = if (random.next(5) == 0) null else 1 + random.next(30)
            val chosen = activities.filter { random.next(3) == 0 }.map { it.id }
            val answers = TripComposer.answers(accommodation, nights, chosen, activities)
            val preview = TripComposer.preview(answers, db.defaultsDao().entries(), db.catalogDao().all())

            val start = if (nights == null) null else 20_000L
            val tripId = composer.compose(
                TripComposer.Request("T$case", null, start, start?.plus(nights!!), accommodation, chosen),
            )
            val items = trips.items(tripId)
            assertEquals("slučaj $case", preview.sumOf { it.count }, items.size)
            assertTrue(items.none { it.seedKey == "swimsuit" })
        }
    }

    @Test
    fun `D8 a custom activity adds what the user put in it, after the built-in groups`() = runBlocking {
        val defaults = rs.lausevic.stow.data.repo.DefaultsRepository(db.defaultsDao(), db)
        val diving = defaults.addActivity("Ronjenje")
        val passport = db.catalogDao().bySeedKey("passport")!!.id
        val towel = db.catalogDao().bySeedKey("beach_towel")!!.id
        defaults.setGroupItems(DefaultGroup.Activity(diving), listOf(passport, towel))
        val activities = db.defaultsDao().activities()
        val usable = TripComposer.usableEntries(db.defaultsDao().entries(), db.catalogDao().all().map { it.id }.toSet())

        val picks = DefaultContent.select(
            TripComposer.answers(Accommodation.HOTEL, 3, listOf(diving), activities),
            usable,
        )
        assertEquals("pasoš ostaje u grupi Uvek", DefaultGroup.Always, picks.first { it.catalogItemId == passport }.group)
        assertEquals(DefaultGroup.Activity(diving), picks.first { it.catalogItemId == towel }.group)
    }
}
