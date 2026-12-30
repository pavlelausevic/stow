// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow

import rs.lausevic.stow.domain.ReturnList
import rs.lausevic.stow.data.db.TravellerEntity
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rs.lausevic.stow.domain.TripEdit
import rs.lausevic.stow.data.db.CatalogItemEntity
import rs.lausevic.stow.data.db.StowDatabase
import rs.lausevic.stow.data.SettingsStore
import rs.lausevic.stow.data.repo.DefaultsRepository
import rs.lausevic.stow.data.repo.SeedRepository
import rs.lausevic.stow.data.repo.TripComposer
import rs.lausevic.stow.domain.DefaultGroup
import rs.lausevic.stow.data.db.TripItemEntity
import rs.lausevic.stow.data.db.TripSectionEntity
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.Bag
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.data.model.RuleType
import rs.lausevic.stow.data.model.SectionPhase
import rs.lausevic.stow.data.repo.CatalogRepository
import rs.lausevic.stow.data.repo.TripRepository
import rs.lausevic.stow.domain.TextMatching
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DatabaseTest {

    private lateinit var db: StowDatabase
    private lateinit var trips: TripRepository
    private lateinit var catalog: CatalogRepository
    private lateinit var defaults: DefaultsRepository
    private lateinit var composer: TripComposer

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        trips = TripRepository(db.tripDao(), db.catalogDao(), db.defaultsDao(), db)
        catalog = CatalogRepository(db.catalogDao(), db.travellerDao())
        defaults = DefaultsRepository(db.defaultsDao(), db)
        val seed = SeedRepository(
            context.assets, db.catalogDao(), db.travellerDao(), db.defaultsDao(), db.tripDao(),
            SettingsStore(context), db,
        )
        composer = TripComposer(db.tripDao(), db.catalogDao(), db.defaultsDao(), seed, trips, db)
    }

    @After
    fun tearDown() = db.close()

    // --- pomocne ---

    private suspend fun catalogItem(
        name: String,
        bag: Bag = Bag.CHECKED,
        ruleType: RuleType = RuleType.FIXED,
        per: Int? = 1,
        plus: Int? = null,
        cap: Int? = null,
        kind: ItemKind = ItemKind.ITEM,
        section: String = "Odeća",
    ): Long = db.catalogDao().insert(
        CatalogItemEntity(
            name = name,
            normalizedName = TextMatching.normalize(name),
            kind = kind,
            defaultBag = bag,
            ruleType = ruleType,
            rulePer = per,
            rulePlus = plus,
            ruleCap = cap,
            defaultSection = section,
        ),
    )

    /** Grupa "Uvek" tačno sa ovim stavkama kataloga; vraća grupu za [tripWith]. */
    private suspend fun alwaysGroup(vararg catalogIds: Long): DefaultGroup {
        defaults.setGroupItems(DefaultGroup.Always, catalogIds.toList())
        return DefaultGroup.Always
    }

    /** Putovanje iz čarobnjaka: samo grupa "Uvek" ima sadržaj, pa lista je tačno ona. */
    @Suppress("UNUSED_PARAMETER")
    private suspend fun tripWith(group: DefaultGroup, nights: Int?): Long {
        val start = LocalDate.of(2026, 9, 12).toEpochDay()
        return composer.compose(
            TripComposer.Request(
                name = "Split",
                destination = "Split",
                startDate = nights?.let { start },
                endDate = nights?.let { start + it },
                accommodation = Accommodation.APARTMENT,
                activityIds = emptyList(),
            ),
        )
    }

    // --- duboko kopiranje ---

    @Test
    fun `a trip is a snapshot — editing the catalogue afterwards does not touch it`() = runBlocking {
        val socksId = catalogItem("Čarape", ruleType = RuleType.PER_NIGHTS, per = 1, plus = 1, cap = 10)
        val tripId = tripWith(alwaysGroup(socksId), nights = 7)

        assertEquals("Čarape", trips.items(tripId).single().title)

        catalog.update(db.catalogDao().byId(socksId)!!, name = "Vunene čarape")

        assertEquals(
            "izmena kataloga ne sme da promeni postojeće putovanje",
            "Čarape",
            trips.items(tripId).single().title,
        )
    }

    @Test
    fun `quantities are resolved once, at creation`() = runBlocking {
        val socksId = catalogItem("Čarape", ruleType = RuleType.PER_NIGHTS, per = 1, plus = 1, cap = 10)
        val group = alwaysGroup(socksId)

        assertEquals(8, trips.items(tripWith(group, nights = 7)).single().quantityCount)
        assertEquals(10, trips.items(tripWith(group, nights = 14)).single().quantityCount)
        assertNull(
            "bez datuma nema broja",
            trips.items(tripWith(group, nights = null)).single().quantityCount,
        )
    }

    @Test
    fun `the frozen rule travels with the item so its label can be rebuilt in any language`() =
        runBlocking {
            val socksId = catalogItem("Čarape", ruleType = RuleType.PER_NIGHTS, per = 1, plus = 1, cap = 10)
            val item = trips.items(tripWith(alwaysGroup(socksId), nights = 7)).single()
            assertEquals(RuleType.PER_NIGHTS, item.ruleType)
            assertEquals(1, item.rulePer)
            assertEquals(1, item.rulePlus)
            assertEquals(10, item.ruleCap)
        }

    @Test
    fun `tasks arrive without a bag or a quantity`() = runBlocking {
        val taskId = catalogItem("Zaliti biljke", kind = ItemKind.TASK, ruleType = RuleType.FIXED, per = 3)
        val item = trips.items(tripWith(alwaysGroup(taskId), nights = 7)).single()
        assertEquals(ItemKind.TASK, item.kind)
        assertEquals(Bag.UNASSIGNED, item.bag)
        assertNull("zadatak nema količinu", item.quantityCount)
    }

    @Test
    fun `creating a trip records catalogue use`() = runBlocking {
        val id = catalogItem("Pasoš")
        assertEquals(0, db.catalogDao().byId(id)!!.timesUsed)
        tripWith(alwaysGroup(id), nights = 3)
        val used = db.catalogDao().byId(id)!!
        assertEquals(1, used.timesUsed)
        assertNotNull(used.lastUsedAt)
    }

    // --- arhiviranje ---

    @Test
    fun `archiving a catalogue item leaves live trips intact`() = runBlocking {
        val id = catalogItem("Pasoš")
        val tripId = tripWith(alwaysGroup(id), nights = 3)

        catalog.setArchived(id, true)

        val item = trips.items(tripId).single()
        assertEquals("Pasoš", item.title)
        assertEquals("poreklo se čuva", id, item.catalogItemId)
        assertTrue(db.catalogDao().byId(id)!!.isArchived)
    }

    // --- stanja ---

    @Test
    fun `tapping moves between to-pack and packed, and never into to-buy`() = runBlocking {
        val tripId = tripWith(alwaysGroup(catalogItem("Pasoš")), nights = 3)
        var item = trips.items(tripId).single()
        assertEquals(PackStatus.TO_PACK, item.packStatus)

        trips.toggle(item, returning = false)
        item = trips.items(tripId).single()
        assertEquals(PackStatus.PACKED, item.packStatus)

        trips.toggle(item, returning = false)
        assertEquals(PackStatus.TO_PACK, trips.items(tripId).single().packStatus)
    }

    @Test
    fun `tapping a to-buy item means bought, not packed`() = runBlocking {
        val tripId = tripWith(alwaysGroup(catalogItem("Krema")), nights = 3)
        val item = trips.items(tripId).single()
        trips.setStatus(item.id, PackStatus.TO_BUY)

        trips.toggle(trips.items(tripId).single(), returning = false)
        assertEquals(PackStatus.TO_PACK, trips.items(tripId).single().packStatus)
    }

    @Test
    fun `the two axes move independently`() = runBlocking {
        val tripId = tripWith(alwaysGroup(catalogItem("Pasoš")), nights = 3)
        val item = trips.items(tripId).single()

        trips.setStatus(item.id, PackStatus.PACKED)
        trips.setReturned(item.id, true)
        var reloaded = trips.items(tripId).single()
        assertEquals(PackStatus.PACKED, reloaded.packStatus)
        assertTrue(reloaded.isReturned)

        trips.setStatus(item.id, PackStatus.TO_PACK)
        reloaded = trips.items(tripId).single()
        assertTrue("vraćanje ne sme da se poništi promenom pakovanja", reloaded.isReturned)
    }

    @Test
    fun `to-buy items are blocking, not part of the denominator`() = runBlocking {
        val ids = List(3) { catalogItem("Stavka $it") }
        val tripId = tripWith(alwaysGroup(*ids.toLongArray()), nights = 3)
        val items = trips.items(tripId)

        trips.setStatus(items[0].id, PackStatus.PACKED)
        trips.setStatus(items[1].id, PackStatus.TO_BUY)

        val progress = db.tripDao().observeProgress(tripId).first()!!
        assertEquals(1, progress.packed)
        assertEquals("nabavka nije u imeniocu", 2, progress.trackable)
        assertEquals(1, progress.toBuy)
    }

    // --- kraj putovanja ---

    @Test
    fun `finishing a trip counts what was packed but never returned`() = runBlocking {
        val chargerId = catalogItem("Punjač")
        val passportId = catalogItem("Pasoš")
        val tripId = tripWith(alwaysGroup(chargerId, passportId), nights = 3)
        val items = trips.items(tripId)

        items.forEach { trips.setStatus(it.id, PackStatus.PACKED) }
        trips.setReturned(items.first { it.title == "Pasoš" }.id, true)

        val leftBehind = trips.finishTrip(tripId)

        assertEquals(listOf("Punjač"), leftBehind.map { it.title })
        assertEquals(1, db.catalogDao().byId(chargerId)!!.timesLeftBehind)
        assertEquals("vraćeno se ne broji", 0, db.catalogDao().byId(passportId)!!.timesLeftBehind)
        assertNotNull(db.tripDao().byId(tripId)!!.completedAt)
        assertTrue(db.tripDao().byId(tripId)!!.isArchived)
    }

    @Test
    fun `an item that was never packed is not counted as left behind`() = runBlocking {
        val id = catalogItem("Krema")
        val tripId = tripWith(alwaysGroup(id), nights = 3)
        trips.setStatus(trips.items(tripId).single().id, PackStatus.TO_BUY)

        assertTrue(trips.finishTrip(tripId).isEmpty())
        assertEquals(0, db.catalogDao().byId(id)!!.timesLeftBehind)
    }


    @Test
    fun `a packed task is not counted as left behind`() = runBlocking {
        val taskId = catalogItem("Zaliti biljke", kind = ItemKind.TASK)
        val tripId = tripWith(alwaysGroup(taskId), nights = 3)
        trips.setStatus(trips.items(tripId).single().id, PackStatus.PACKED)

        assertTrue("zadatak se ne donosi kući", trips.finishTrip(tripId).isEmpty())
        assertEquals(0, db.catalogDao().byId(taskId)!!.timesLeftBehind)
    }

    @Test
    fun `a finished trip cannot be finished again`() = runBlocking {
        val id = catalogItem("Punjač")
        val tripId = tripWith(alwaysGroup(id), nights = 3)
        trips.setStatus(trips.items(tripId).single().id, PackStatus.PACKED)

        assertEquals(1, trips.finishTrip(tripId).size)
        assertTrue("drugo zatvaranje ne broji ništa", trips.finishTrip(tripId).isEmpty())
        assertEquals(1, db.catalogDao().byId(id)!!.timesLeftBehind)
    }

    @Test
    fun `an item added later lands at the bottom and brings its catalogue defaults`() =
        runBlocking {
            val ids = List(3) { catalogItem("Stavka $it") }
            val tripId = tripWith(alwaysGroup(*ids.toLongArray()), nights = 4)
            val sectionId = trips.sections(tripId).single().id

            val charger = catalogItem(
                name = "Punjač",
                bag = Bag.CARRY_ON,
                ruleType = RuleType.PER_NIGHTS,
                per = 1,
                plus = 1,
            )
            val before = db.catalogDao().byId(charger)!!.timesUsed

            trips.addItem(
                sectionId = sectionId,
                catalogItem = db.catalogDao().byId(charger),
                title = "ignorisano",
                kind = ItemKind.ITEM,
                nights = 4,
            )

            val rows = db.tripDao().itemsInSection(sectionId)
            val added = rows.last()
            assertEquals("nova stavka ide na dno", "Punjač", added.title)
            assertEquals("redni broj se nastavlja", 3, added.sortOrder)
            assertEquals("torba dolazi iz kataloga", Bag.CARRY_ON, added.bag)
            assertEquals("naziv iz kataloga pobeđuje slobodan unos", charger, added.catalogItemId)
            // Pravilo se razrešava sada, prema dužini putovanja, pa se zamrzne: 4 + 1.
            assertEquals("količina je razrešena i zamrznuta", 5, added.quantityCount)
            assertEquals("upotreba se broji", before + 1, db.catalogDao().byId(charger)!!.timesUsed)
        }

    @Test
    fun `a free text item carries no catalogue link and no rule`() = runBlocking {
        val ids = List(2) { catalogItem("Stavka $it") }
        val tripId = tripWith(alwaysGroup(*ids.toLongArray()), nights = 7)
        val sectionId = trips.sections(tripId).single().id

        trips.addItem(
            sectionId = sectionId,
            catalogItem = null,
            title = "  Rezervni ključ  ",
            kind = ItemKind.TASK,
            nights = 7,
        )

        val added = db.tripDao().itemsInSection(sectionId).last()
        assertEquals("Rezervni ključ", added.title)
        assertNull("slobodan unos nema katalošku vezu", added.catalogItemId)
        assertEquals(ItemKind.TASK, added.kind)
        assertNull("zadatak nema količinu", added.quantityCount)
        assertEquals("zadatak nema torbu", Bag.UNASSIGNED, added.bag)
    }
    // --- redosled ---

    @Test
    fun `reordering leaves no gaps in sort order`() = runBlocking {
        val ids = List(4) { catalogItem("Stavka $it") }
        val tripId = tripWith(alwaysGroup(*ids.toLongArray()), nights = 3)
        val sectionId = trips.sections(tripId).single().id
        val items = trips.items(tripId)

        trips.reorderItems(sectionId, items.map { it.id }.reversed())

        val reordered = db.tripDao().itemsInSection(sectionId)
        assertEquals(listOf(0, 1, 2, 3), reordered.map { it.sortOrder })
        assertEquals(items.map { it.id }.reversed(), reordered.map { it.id })
    }

    @Test
    fun `tidy moves packed items to the bottom without losing any`() = runBlocking {
        val ids = List(4) { catalogItem("Stavka $it") }
        val tripId = tripWith(alwaysGroup(*ids.toLongArray()), nights = 3)
        val sectionId = trips.sections(tripId).single().id
        val items = trips.items(tripId)

        trips.setStatus(items[0].id, PackStatus.PACKED)
        trips.setStatus(items[2].id, PackStatus.PACKED)
        trips.tidy(tripId)

        val after = db.tripDao().itemsInSection(sectionId)
        assertEquals(4, after.size)
        assertEquals(
            listOf(PackStatus.TO_PACK, PackStatus.TO_PACK, PackStatus.PACKED, PackStatus.PACKED),
            after.map { it.packStatus },
        )
    }

    // --- integritet ---

    @Test
    fun `deleting a section takes its items with it and nothing else`() = runBlocking {
        val tripId = composer.compose(
            TripComposer.Request("Prazno", null, null, null, Accommodation.HOTEL, emptyList(), empty = true),
        )
        val keepId = db.tripDao().insertSection(TripSectionEntity(tripId = tripId, title = "Ostaje"))
        val dropId = db.tripDao().insertSection(TripSectionEntity(tripId = tripId, title = "Nestaje"))
        db.tripDao().insertItem(TripItemEntity(tripSectionId = keepId, title = "A"))
        db.tripDao().insertItem(TripItemEntity(tripSectionId = dropId, title = "B"))

        trips.deleteSection(dropId)

        assertEquals(listOf("A"), trips.items(tripId).map { it.title })
    }

    @Test
    fun `every row gets a uuid, and they are unique`() = runBlocking {
        val ids = List(5) { catalogItem("Stavka $it") }
        tripWith(alwaysGroup(*ids.toLongArray()), nights = 3)

        val uuids = db.catalogDao().all().map { it.uuid } +
            db.tripDao().allItems().map { it.uuid } +
            db.tripDao().allSections().map { it.uuid }

        assertTrue("nijedan uuid ne sme biti prazan", uuids.none { it.isBlank() })
        assertEquals("uuid-i moraju biti jedinstveni", uuids.size, uuids.toSet().size)
    }

    // --- arhiva, kanta, izmena (RULES.md) ---

    @Test
    fun `T3 archived and trashed trips leave the active list, the shopping list and the widget`() = runBlocking {
        val gel = catalogItem("Gel")
        val first = tripWith(alwaysGroup(gel), nights = 3)
        trips.setStatus(trips.items(first).single().id, PackStatus.TO_BUY)
        val second = tripWith(alwaysGroup(gel), nights = 3)
        trips.setStatus(trips.items(second).single().id, PackStatus.TO_BUY)
        assertEquals(2, trips.observeShoppingList().first().size)

        trips.setArchived(first, true)
        trips.moveToTrash(second)

        assertTrue(trips.observeActive().first().isEmpty())
        assertTrue("nabavka", trips.observeShoppingList().first().isEmpty())
        assertNull("vidžet", trips.current())
        assertEquals(1, trips.observeArchived().first().size)
        assertEquals(1, trips.observeTrash().first().size)

        trips.restoreFromTrash(second)
        assertEquals("Poništi vraća putovanje", listOf(second), trips.observeActive().first().map { it.id })
    }

    @Test
    fun `T2 T5 only a trip in the trash can be deleted forever, and the trash empties itself after thirty days`() =
        runBlocking {
            val live = tripWith(alwaysGroup(catalogItem("A")), nights = 2)
            trips.deleteForever(live)
            assertNotNull("van kante se ne briše", trips.byId(live))

            val day = java.util.concurrent.TimeUnit.DAYS.toMillis(1)
            val now = 1_800_000_000_000L
            val old = tripWith(alwaysGroup(catalogItem("B")), nights = 2)
            trips.moveToTrash(old, now = now - 30 * day - 1)
            trips.moveToTrash(live, now = now - 29 * day)

            assertEquals(1, trips.emptyExpiredTrash(now))
            assertNull(trips.byId(old))
            assertNotNull(trips.byId(live))
            assertTrue("stavke idu sa putovanjem", db.tripDao().allItems().none { it.title == "B" })
            assertEquals(1, db.defaultsDao().tombstones().size)
        }

    @Test
    fun `E1 E2 editing dates changes only per-night counts and only when confirmed`() = runBlocking {
        val socks = catalogItem("Čarape", ruleType = RuleType.PER_NIGHTS, per = 1, plus = 1)
        val passport = catalogItem("Pasoš")
        val tripId = tripWith(alwaysGroup(socks, passport), nights = 3)
        val trip = trips.byId(tripId)!!
        fun count(title: String) = runBlocking { trips.items(tripId).first { it.title == title }.quantityCount }
        assertEquals(4, count("Čarape"))

        val changes = trips.recalculationFor(tripId, trip.startDate, trip.startDate!! + 6)
        assertEquals(listOf(4 to 7), changes.map { it.from to it.to })

        trips.editTrip(tripId, " Split 2 ", "", trip.startDate, trip.startDate!! + 6, recalculate = TripEdit.Recalculation.NONE)
        assertEquals("Zadrži", 4, count("Čarape"))
        assertEquals("Split 2", trips.byId(tripId)!!.name)
        assertNull("prazno odredište je bez odredišta", trips.byId(tripId)!!.destination)

        assertTrue("iste noći: ne pita ponovo", trips.recalculationFor(tripId, trip.startDate, trip.startDate!! + 6).isEmpty())
        trips.editTrip(tripId, "Split 2", null, trip.startDate, trip.startDate!! + 7, recalculate = TripEdit.Recalculation.AUTOMATIC)
        assertEquals("Preračunaj", 8, count("Čarape"))
        assertEquals(1, count("Pasoš"))
        assertEquals("ništa nije dodato ni uklonjeno", 2, trips.items(tripId).size)
    }

    @Test
    fun `A3 a new catalogue name warns about near and containing names, three at most`() = runBlocking {
        listOf("Socks", "Punjač", "Cable", "Cable tie", "Spare cable", "Cable bag").forEach { catalogItem(it) }
        suspend fun names(typed: String) = catalog.alreadyThere(typed).map { it.name }

        assertEquals(listOf("Socks"), names("Sock"))
        assertEquals(listOf("Punjač"), names("punjacc"))
        assertEquals(3, names("cab").size)
        assertEquals("skoro isti naziv ide prvi", "Cable", names("Cable").first())
        assertTrue(names("Umbrella").isEmpty())
        assertEquals(names("cab").size, names("cab").toSet().size)
    }

    @Test
    fun `Q7 zero pieces stays on the list but counts nowhere`() = runBlocking {
        val id = tripWith(alwaysGroup(catalogItem("Pasoš"), catalogItem("Kapa")), nights = 3)
        val (first, second) = db.tripDao().items(id)
        val zero = TripEdit.step(second, -1, suggested = 1, now = 5)
        assertEquals(0, zero.quantityCount)
        assertTrue(zero.quantityManual)
        assertEquals(1, TripEdit.step(zero, 1, suggested = 1, now = 6).quantityCount)

        db.tripDao().updateItem(zero.copy(packStatus = PackStatus.TO_BUY))
        val progress = trips.observeProgress(id).first()!!
        assertEquals(1, progress.total)
        assertEquals(1, progress.trackable)
        assertEquals(0, progress.toBuy)
        assertEquals(1, trips.observeAllProgress().first().single().total)
        assertTrue(trips.observeShoppingList().first().isEmpty())
        val back = ReturnList.build(db.tripDao().items(id)) { SectionPhase.RETURN }
        assertEquals(listOf(first.id), back.included.map { it.id })
        assertEquals(listOf(second.id), back.notTaken.map { it.id })
    }

    @Test
    fun `Q8 a new item belongs to Me, and a copy keeps what was chosen`() = runBlocking {
        val me = db.travellerDao().insert(TravellerEntity(name = "Ja", seedKey = "traveller_1", sortOrder = 0))
        val id = tripWith(alwaysGroup(catalogItem("Pasoš")), nights = 3)
        val item = db.tripDao().items(id).single()
        assertEquals(me, item.assigneeId)

        trips.addItem(item.tripSectionId, null, "Karta", ItemKind.ITEM, 3)
        assertEquals(listOf(me, me), db.tripDao().items(id).map { it.assigneeId })

        trips.assignItem(item.id, null)
        val copy = trips.createFromTrip(id, "Kopija", null, null, null)
        assertEquals(listOf(null, me), db.tripDao().items(copy).map { it.assigneeId })
    }

    @Test
    fun `I1 I2 a removed item comes back as it was, and its bag can be changed`() = runBlocking {
        val id = tripWith(alwaysGroup(catalogItem("Pasoš"), catalogItem("Kapa")), nights = 3)
        val before = db.tripDao().items(id)
        val gone = before.first()
        trips.deleteItem(gone.id)
        assertEquals(1, db.tripDao().items(id).size)
        trips.restoreItem(gone)
        assertEquals(before, db.tripDao().items(id))

        trips.setBag(gone.id, Bag.CARRY_ON)
        assertEquals(Bag.CARRY_ON, db.tripDao().items(id).first().bag)
    }

    @Test
    fun `D10 an empty list creates a trip with no items`() = runBlocking {
        val id = composer.compose(
            TripComposer.Request("Prazno", null, null, null, Accommodation.HOTEL, emptyList(), empty = true),
        )
        assertTrue(trips.items(id).isEmpty())
        assertNotNull(trips.byId(id))
    }

    @Test
    fun `A1 a catalogue item already on the trip is not added a second time`() = runBlocking {
        val mask = catalogItem("Maska")
        val tripId = tripWith(alwaysGroup(mask), nights = 3)
        val sectionId = trips.sections(tripId).first().id
        val entity = db.catalogDao().byId(mask)!!

        assertTrue("slobodan unos istog naziva ide", trips.addItem(sectionId, null, "Maska", ItemKind.ITEM, 3))
        assertTrue("već je tu", !trips.addItem(sectionId, entity, entity.name, ItemKind.ITEM, 3))
        assertEquals(1, trips.items(tripId).count { it.catalogItemId == mask })
    }
}
