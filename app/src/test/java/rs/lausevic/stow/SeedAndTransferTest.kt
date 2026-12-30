// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import rs.lausevic.stow.data.model.RuleType
import rs.lausevic.stow.data.db.CatalogItemEntity
import rs.lausevic.stow.domain.TripEdit
import rs.lausevic.stow.data.SettingsStore
import rs.lausevic.stow.data.db.StowDatabase
import rs.lausevic.stow.data.model.Accommodation
import rs.lausevic.stow.data.model.PackStatus
import rs.lausevic.stow.data.model.ItemKind
import rs.lausevic.stow.data.repo.CatalogDto
import rs.lausevic.stow.data.repo.toEntity
import rs.lausevic.stow.data.repo.SeedRepository
import rs.lausevic.stow.data.repo.TransferRepository
import rs.lausevic.stow.data.repo.TripComposer
import rs.lausevic.stow.data.repo.TripRepository
import rs.lausevic.stow.domain.DefaultContent
import rs.lausevic.stow.domain.DefaultGroup
import java.time.LocalDate
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeedAndTransferTest {

    private lateinit var context: Context
    private lateinit var db: StowDatabase
    private lateinit var seed: SeedRepository
    private lateinit var transfer: TransferRepository
    private lateinit var trips: TripRepository
    private lateinit var composer: TripComposer

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        seed = SeedRepository(
            assets = context.assets,
            catalogDao = db.catalogDao(),
            travellerDao = db.travellerDao(),
            defaultsDao = db.defaultsDao(),
            tripDao = db.tripDao(),
            settings = SettingsStore(context),
            database = db,
        )
        transfer = TransferRepository(
            db.catalogDao(), db.travellerDao(), db.defaultsDao(), db.tripDao(), db,
        )
        trips = TripRepository(db.tripDao(), db.catalogDao(), db.defaultsDao(), db)
        composer = TripComposer(db.tripDao(), db.catalogDao(), db.defaultsDao(), seed, trips, db)
    }

    @After
    fun tearDown() = db.close()

    // `applyIfNeeded` cita seedVersion iz DataStore-a, koji je procesno globalan, pa bi
    // drugi test krenuo od vec primenjenog seed-a. Zato se primenjuje direktno.
    private suspend fun applySeed(from: Int = 0) = seed.apply(seed.read(), from)

    private suspend fun activities(vararg keys: String): List<Long> =
        keys.map { db.defaultsDao().activityBySeedKey(it)!!.id }

    // --- seed ---

    @Test
    fun `the seed file parses and every default group points at something real`() {
        // Grupa koja pokazuje na nepostojeci kljuc tiho ne uradi nista, pa bi
        // "plaza" prosla bez kupaceg i niko ne bi primetio dok ne bude kasno.
        val file = seed.read()
        assertTrue("seed mora imati stavke", file.items.size > 100)
        val sectionKeys = file.sections.map { it.key }.toSet()
        val itemKeys = file.items.map { it.key }.toSet()
        val activityKeys = file.activities.map { it.key }.toSet()
        assertEquals("12 aktivnosti", 12, activityKeys.size)

        file.items.forEach { item ->
            assertTrue("stavka ${item.key} je u nepostojećoj sekciji ${item.section}", item.section in sectionKeys)
        }
        file.defaults.forEach { group ->
            group.sections.forEach { assertTrue("${group.group} traži sekciju $it", it in sectionKeys) }
            group.items.forEach { assertTrue("${group.group} traži stavku $it", it in itemKeys) }
            group.activity?.let { assertTrue("${group.group} traži aktivnost $it", it in activityKeys) }
        }
        activityKeys.forEach { key ->
            assertTrue("aktivnost $key nema podrazumevani sadržaj", file.defaults.any { it.activity == key })
        }
    }

    @Test
    fun `seeding is idempotent — running it twice changes nothing`() = runBlocking {
        applySeed()
        val afterFirst = db.catalogDao().count()
        val activitiesAfterFirst = db.defaultsDao().activities().size
        val entriesAfterFirst = db.defaultsDao().entries().size
        assertTrue(afterFirst > 100)
        assertTrue(entriesAfterFirst > 50)

        applySeed()

        assertEquals("drugi prolaz ne sme da duplira katalog", afterFirst, db.catalogDao().count())
        assertEquals(activitiesAfterFirst, db.defaultsDao().activities().size)
        assertEquals(entriesAfterFirst, db.defaultsDao().entries().size)
        assertEquals(2, db.travellerDao().count())
    }

    @Test
    fun `a default group the user emptied is not filled again by the next seed`() = runBlocking {
        applySeed()
        val defaults = rs.lausevic.stow.data.repo.DefaultsRepository(db.defaultsDao(), db)
        defaults.setGroupItems(DefaultGroup.Stay(Accommodation.APARTMENT), emptyList())
        assertEquals(0, db.defaultsDao().countInGroup("stay.APARTMENT", null))

        seed.apply(seed.read(), fromVersion = 3)

        assertEquals("ispražnjena grupa ostaje prazna", 0, db.defaultsDao().countInGroup("stay.APARTMENT", null))
    }

    @Test
    fun `only core items are always packed, so a swimsuit does not join a December business trip`() =
        runBlocking {
            applySeed()
            val catalog = db.catalogDao()
            val always = db.defaultsDao().entries().filter { it.groupKey == DefaultGroup.Always.key }
            val keys = always.mapNotNull { catalog.byId(it.catalogItemId)?.seedKey }.toSet()
            assertTrue(keys.isNotEmpty())
            assertTrue("kupaći kostim nije uvek", "swimsuit" !in keys)
            assertTrue("pasoš jeste", "passport" in keys)
        }

    @Test
    fun `a trip follows the language, except for what the user typed himself`() = runBlocking {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sr"))
            applySeed()

            val start = LocalDate.of(2026, 9, 12).toEpochDay()
            val tripId = composer.compose(
                TripComposer.Request(
                    name = "Split",
                    destination = "Split",
                    startDate = start,
                    endDate = start + 7,
                    accommodation = Accommodation.APARTMENT,
                    activityIds = emptyList(),
                ),
            )
            val sectionId = trips.sections(tripId).first().id
            trips.addItem(
                sectionId = sectionId,
                catalogItem = null,
                title = "Rezervni ključ",
                kind = ItemKind.ITEM,
                nights = 7,
            )

            suspend fun seeded() = trips.items(tripId).first { it.seedKey == "passport" }
            assertEquals("Pasoš / lična karta", seeded().title)

            Locale.setDefault(Locale.ENGLISH)
            seed.relocalise()

            assertEquals(
                "pre-setovana stavka prati jezik aplikacije",
                "Passport or ID card",
                seeded().title,
            )
            assertTrue(
                "sekcija prati jezik zajedno sa stavkama",
                trips.sections(tripId).any { it.title == "Documents and money" },
            )
            assertEquals(
                "ono što je korisnik ukucao se ne prevodi — prevodioca nema, postoje dva spiska",
                "Rezervni ključ",
                trips.items(tripId).first { it.seedKey == null }.title,
            )
        } finally {
            Locale.setDefault(previous)
        }
    }
    // --- carobnjak nad seed-om ---

    @Test
    fun `the wizard places an item once, however many rules asked for it`() = runBlocking {
        applySeed()
        val start = LocalDate.of(2026, 9, 12).toEpochDay()
        val tripId = composer.compose(
            TripComposer.Request(
                name = "Split",
                destination = "Split",
                startDate = start,
                endDate = start + 14,
                accommodation = Accommodation.APARTMENT,
                // Obe aktivnosti traze "nicer_shoes".
                activityIds = activities("business", "formal", "beach"),
            ),
        )

        // Naslovi se SMEJU ponoviti: "Kupaći kostim" je i stvar koju pakuješ i podsetnik
        // da ga pokupiš sa terase. Ono što se ne sme ponoviti je ista stavka kataloga.
        val items = trips.items(tripId)
        val catalogIds = items.mapNotNull { it.catalogItemId }
        assertEquals(
            "ista stavka kataloga se ne sme pojaviti dvaput",
            catalogIds.size,
            catalogIds.toSet().size,
        )

        val sections = trips.sections(tripId).map { it.title }
        assertEquals("nijedna sekcija se ne sme pojaviti dvaput", sections.size, sections.toSet().size)
    }

    @Test
    fun `a fifteen day trip takes sixteen pairs of socks and records the rule`() = runBlocking {
        applySeed()
        val start = LocalDate.of(2026, 9, 12).toEpochDay()
        val tripId = composer.compose(
            TripComposer.Request("Dugo", null, start, start + 14, Accommodation.APARTMENT, emptyList()),
        )

        val socks = trips.items(tripId).first { it.catalogItemId == db.catalogDao().bySeedKey("socks")!!.id }
        assertEquals("dana puta + 1", 16, socks.quantityCount)

        val rotation = trips.items(tripId).firstOrNull {
            it.ruleId == DefaultContent.RULE_NIGHTS_GTE5
        }
        assertNotNull("stavke iz pravila moraju da nose svoj ruleId", rotation)
    }

    @Test
    fun `D9 E4 socks follow the number of days, and an old catalogue and trip move only when asked`() = runBlocking {
        applySeed()
        val socksId = db.catalogDao().bySeedKey("socks")!!.id
        suspend fun catalogSocks() = db.catalogDao().byId(socksId)!!
        fun CatalogItemEntity.asSeed3() = copy(rulePer = 1, rulePlus = 1, ruleCap = 10)
        db.catalogDao().update(catalogSocks().asSeed3())
        val underwear = db.catalogDao().bySeedKey("underwear")!!
        db.catalogDao().update(underwear.asSeed3().copy(userEdited = true))

        val start = LocalDate.of(2026, 9, 12).toEpochDay()
        val tripId = composer.compose(
            TripComposer.Request("Staro", null, start, start + 14, Accommodation.APARTMENT, emptyList()),
        )
        suspend fun socks(trip: Long = tripId) = trips.items(trip).first { it.catalogItemId == socksId }.quantityCount
        assertEquals(10, socks())
        val oldBackup = transfer.export()

        applySeed(from = 3)
        assertEquals("neizmenjena stavka prati novo pravilo", 2 to null, catalogSocks().let { it.rulePlus to it.ruleCap })
        assertEquals("izmenjena ostaje", 10, db.catalogDao().byId(underwear.id)!!.ruleCap)
        assertEquals("postojeće putovanje se ne dira", 10, socks())
        transfer.import(oldBackup)
        assertEquals("stara kopija ne vraća granicu", null, catalogSocks().ruleCap)

        trips.editTrip(tripId, "Staro 2", null, start, start + 14, TripEdit.Recalculation.AUTOMATIC)
        assertEquals(10, socks())
        val copy = trips.createFromTrip(tripId, "Kopija", null, start, start + 14)
        assertEquals("kopija je novo putovanje", 16, socks(copy))
        trips.editTrip(tripId, "Staro", null, start, start + 15, TripEdit.Recalculation.NONE)
        assertEquals(10, socks())
        trips.editTrip(tripId, "Staro", null, start, start + 20, TripEdit.Recalculation.AUTOMATIC)
        assertEquals(22, socks())

        // "Preračunaj, moje ostaju": ručni broj ostaje, a predlog je po novom pravilu.
        val oldTrip = composer.compose(
            TripComposer.Request("Ručno", null, start, start + 3, Accommodation.APARTMENT, emptyList()),
        )
        val row = trips.items(oldTrip).first { it.catalogItemId == socksId }
        db.tripDao().updateItem(row.copy(rulePlus = 1, ruleCap = 10, quantityCount = 12, quantityManual = true))
        trips.editTrip(oldTrip, "Ručno", null, start, start + 14, TripEdit.Recalculation.AUTOMATIC)
        assertEquals(12, socks(oldTrip))
        assertEquals(16, trips.suggestedQuantity(row.id))
    }

    @Test
    fun `Q1-Q6 sixteen socks can become eighteen, and only an explicit choice takes them back`() = runBlocking {
        applySeed()
        val start = LocalDate.of(2026, 9, 12).toEpochDay()
        val tripId = composer.compose(
            TripComposer.Request("Dugo", null, start, start + 14, Accommodation.APARTMENT, emptyList()),
        )
        val socksId = db.catalogDao().bySeedKey("socks")!!.id
        suspend fun socks(trip: Long = tripId) = trips.items(trip).first { it.catalogItemId == socksId }
        val row = socks().id

        repeat(2) { trips.stepQuantity(row, 1) }
        assertEquals(18 to true, socks().let { it.quantityCount to it.quantityManual })
        assertEquals(16, trips.suggestedQuantity(row))

        val copy = trips.createFromTrip(tripId, "Kopija", null, start, start + 3)
        assertEquals(18 to true, socks(copy).let { it.quantityCount to it.quantityManual })

        trips.editTrip(tripId, "Dugo 2", null, start, start + 14, TripEdit.Recalculation.AUTOMATIC)
        assertTrue("isti broj noći ne pita", trips.recalculationFor(tripId, start, start + 14).isEmpty())
        assertTrue(trips.recalculationFor(tripId, start, start + 3).single { it.itemId == row }.manual)
        trips.editTrip(tripId, "Dugo", null, start, start + 3, TripEdit.Recalculation.AUTOMATIC)
        assertEquals(18 to true, socks().let { it.quantityCount to it.quantityManual })

        val backup = transfer.export()
        val fresh = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java).allowMainThreadQueries().build()
        TransferRepository(fresh.catalogDao(), fresh.travellerDao(), fresh.defaultsDao(), fresh.tripDao(), fresh)
            .import(backup)
        val restored = fresh.tripDao().allItems().first { it.uuid == socks().uuid }
        assertEquals("ručna količina putuje u izvozu", 18 to true, restored.quantityCount to restored.quantityManual)
        fresh.close()
        trips.resetQuantity(row)
        assertEquals(5 to false, socks().let { it.quantityCount to it.quantityManual })
        trips.stepQuantity(row, -1)

        trips.editTrip(tripId, "Dugo", null, start, start + 6, TripEdit.Recalculation.ALL)
        assertEquals(8 to false, socks().let { it.quantityCount to it.quantityManual })
    }

    @Test
    fun `an equally old backup does not undo a rule the migration restored`() = runBlocking {
        applySeed()
        val tripId = composer.compose(
            TripComposer.Request("Staro", null, null, null, Accommodation.HOTEL, emptyList()),
        )
        val item = trips.items(tripId).first { it.ruleType == RuleType.PER_NIGHTS }
        db.tripDao().updateItem(item.copy(ruleType = RuleType.FIXED, rulePer = 10, rulePlus = null, ruleCap = null))
        val backup = transfer.export()
        db.tripDao().updateItem(item)

        transfer.import(backup)
        assertEquals(RuleType.PER_NIGHTS, db.tripDao().itemById(item.id)!!.ruleType)
    }

    @Test
    fun `every generated item can say which rule put it there`() = runBlocking {
        applySeed()
        val tripId = composer.compose(
            TripComposer.Request("Bez datuma", null, null, null, Accommodation.HOTEL, emptyList()),
        )
        val items = trips.items(tripId)
        assertTrue(items.isNotEmpty())
        assertTrue("svaka generisana stavka nosi ruleId", items.all { !it.ruleId.isNullOrBlank() })
        assertTrue(
            "ruleId je mašinski identifikator, ne rečenica",
            items.all { ' ' !in it.ruleId!! },
        )
    }

    // --- izvoz i uvoz ---

    @Test
    fun `export and import round trip losslessly`() = runBlocking {
        applySeed()
        val start = LocalDate.of(2026, 9, 12).toEpochDay()
        val tripId = composer.compose(
            TripComposer.Request("Split", "Split", start, start + 7, Accommodation.APARTMENT, activities("beach")),
        )
        val items = trips.items(tripId)
        trips.setStatus(items[0].id, PackStatus.PACKED)
        trips.setStatus(items[1].id, PackStatus.TO_BUY)
        trips.setReturned(items[2].id, true)

        val first = transfer.export()
        val result = transfer.import(first)

        assertEquals("uvoz u istu bazu ne sme da doda ništa", 0, result.added)
        assertEquals("ista kopija nije izmena: poruka ne sme da javi stotine izmenjenih", 0, result.updated)

        val second = transfer.export()
        assertEquals(
            "izvoz posle uvoza mora biti identičan",
            first.lines().filterNot { it.contains("exportedAt") },
            second.lines().filterNot { it.contains("exportedAt") },
        )
    }

    @Test
    fun `import into an empty database restores everything`() = runBlocking {
        applySeed()
        val tripId = composer.compose(
            TripComposer.Request("Split", "Split", null, null, Accommodation.APARTMENT, emptyList()),
        )
        val expectedItems = trips.items(tripId).size
        val backup = transfer.export()

        val fresh = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java)
            .allowMainThreadQueries().build()
        val freshTransfer = TransferRepository(
            fresh.catalogDao(), fresh.travellerDao(), fresh.defaultsDao(), fresh.tripDao(), fresh,
        )

        freshTransfer.import(backup)

        assertEquals(db.catalogDao().count(), fresh.catalogDao().count())
        assertEquals(db.travellerDao().count(), fresh.travellerDao().count())
        assertEquals(1, fresh.tripDao().all().size)
        assertEquals(expectedItems, fresh.tripDao().allItems().size)
        assertEquals(
            "stanja stavki moraju da prežive",
            db.tripDao().allItems().map { it.uuid to it.packStatus }.toSet(),
            fresh.tripDao().allItems().map { it.uuid to it.packStatus }.toSet(),
        )
        fresh.close()
    }

    @Test
    fun `a row matched by natural key adopts the uuid from the backup`() = runBlocking {
        // Ista stavka nastala nezavisno na dva uredjaja: isti naziv, razliciti uuid.
        // Posle uvoza to je jedan red zauvek, ne dva bliska duplikata.
        applySeed()
        val backup = transfer.export()

        val fresh = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java)
            .allowMainThreadQueries().build()
        val freshSeed = SeedRepository(
            context.assets, fresh.catalogDao(), fresh.travellerDao(), fresh.defaultsDao(),
            fresh.tripDao(), SettingsStore(context), fresh,
        )
        val freshTransfer = TransferRepository(
            fresh.catalogDao(), fresh.travellerDao(), fresh.defaultsDao(), fresh.tripDao(), fresh,
        )
        freshSeed.apply(freshSeed.read())

        val before = fresh.catalogDao().count()
        val localUuid = fresh.catalogDao().bySeedKey("passport")!!.uuid
        val backupUuid = db.catalogDao().bySeedKey("passport")!!.uuid
        assertNotEquals("uuid-i moraju biti različiti da bi test nešto značio", localUuid, backupUuid)

        freshTransfer.import(backup)

        assertEquals("uvoz ne sme da napravi duplikat", before, fresh.catalogDao().count())
        assertEquals(
            "lokalni red preuzima uuid iz kopije",
            backupUuid,
            fresh.catalogDao().bySeedKey("passport")!!.uuid,
        )
        fresh.close()
    }

    private fun freshDb() = Room.inMemoryDatabaseBuilder(context, StowDatabase::class.java)
        .allowMainThreadQueries().build()

    private fun seedFor(target: StowDatabase) = SeedRepository(
        context.assets, target.catalogDao(), target.travellerDao(), target.defaultsDao(),
        target.tripDao(), SettingsStore(context), target,
    )

    private fun transferFor(target: StowDatabase) = TransferRepository(
        target.catalogDao(), target.travellerDao(), target.defaultsDao(), target.tripDao(), target,
    )

    @Test
    fun `restoring onto a freshly seeded phone keeps counters and archived items`() = runBlocking {
        applySeed()
        val passport = db.catalogDao().bySeedKey("passport")!!
        db.catalogDao().recordUse(passport.id)
        db.catalogDao().recordLeftBehind(passport.id)
        val towel = db.catalogDao().bySeedKey("swimsuit")!!
        db.catalogDao().setArchived(towel.id, true)
        val backup = transfer.export()

        // Novi telefon: seed se upisuje POSLE pravljenja kopije.
        Thread.sleep(5)
        val fresh = freshDb()
        seedFor(fresh).apply(seedFor(fresh).read())
        transferFor(fresh).import(backup)

        val restored = fresh.catalogDao().bySeedKey("passport")!!
        assertEquals(1, restored.timesUsed)
        assertEquals(1, restored.timesLeftBehind)
        assertTrue("arhivirana stavka ostaje arhivirana", fresh.catalogDao().bySeedKey("swimsuit")!!.isArchived)
        fresh.close()
    }

    @Test
    fun `restoring a backup from a phone in another language duplicates nothing`() = runBlocking {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sr"))
            applySeed()
            val backup = transfer.export()

            Locale.setDefault(Locale.ENGLISH)
            val fresh = freshDb()
            seedFor(fresh).apply(seedFor(fresh).read())
            val catalogBefore = fresh.catalogDao().count()
            val travellersBefore = fresh.travellerDao().count()
            val activitiesBefore = fresh.defaultsDao().activities().size
            val entriesBefore = fresh.defaultsDao().entries().size

            transferFor(fresh).import(backup)
            transferFor(fresh).import(backup)

            assertEquals("katalog", catalogBefore, fresh.catalogDao().count())
            assertEquals("putnici", travellersBefore, fresh.travellerDao().count())
            assertEquals("aktivnosti", activitiesBefore, fresh.defaultsDao().activities().size)
            assertEquals("podrazumevani sadržaj", entriesBefore, fresh.defaultsDao().entries().size)
            fresh.close()
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `importing the same backup twice duplicates no activity or default entry`() = runBlocking {
        applySeed()
        val defaults = rs.lausevic.stow.data.repo.DefaultsRepository(db.defaultsDao(), db)
        val custom = defaults.addActivity("Ronjenje")
        val towel = db.catalogDao().bySeedKey("beach_towel")!!.id
        defaults.setGroupItems(DefaultGroup.Activity(custom), listOf(towel))
        val backup = transfer.export()
        val fresh = freshDb()
        seedFor(fresh).apply(seedFor(fresh).read())

        transferFor(fresh).import(backup)
        val activities = fresh.defaultsDao().activities().size
        val entries = fresh.defaultsDao().entries().size
        transferFor(fresh).import(backup)
        transferFor(fresh).import(transferFor(fresh).export())

        assertEquals(db.defaultsDao().activities().size, activities)
        assertEquals(activities, fresh.defaultsDao().activities().size)
        assertEquals(entries, fresh.defaultsDao().entries().size)
        val diving = fresh.defaultsDao().activities().first { it.name == "Ronjenje" }
        assertEquals(
            "vlastita aktivnost nosi svoje stavke",
            1,
            fresh.defaultsDao().countInGroup("activity", diving.id),
        )
        fresh.close()
    }

    @Test
    fun `trash and tombstones travel with the backup and a deleted trip is never revived`() = runBlocking {
        applySeed()
        val kept = composer.compose(
            TripComposer.Request("U kanti", null, null, null, Accommodation.HOTEL, emptyList()),
        )
        val gone = composer.compose(
            TripComposer.Request("Obrisano", null, null, null, Accommodation.HOTEL, emptyList()),
        )
        val goneUuid = db.tripDao().byId(gone)!!.uuid
        val early = transfer.export()
        val fresh = freshDb()
        transferFor(fresh).import(early)
        assertEquals(2, fresh.tripDao().all().size)

        trips.moveToTrash(kept)
        trips.moveToTrash(gone)
        trips.deleteForever(gone)
        val backup = transfer.export()

        transferFor(fresh).import(backup)
        // Uvoz nikad ne brise: trajno obrisano na drugom telefonu ide u kantu, odakle
        // ga korisnik brise sam ili ga kanta isprazni posle 30 dana.
        val restored = fresh.tripDao().all()
        assertEquals(2, restored.size)
        assertTrue("kanta i nadgrobni zapis putuju sa kopijom", restored.all { it.deletedAt != null })
        assertEquals(1, fresh.defaultsDao().tombstones().size)

        // Uvoz stare kopije u kojoj je obrisano putovanje jos zivo ne sme da ga vrati.
        transfer.import(early)
        assertTrue(db.tripDao().all().none { it.uuid == goneUuid })

        // T7: vraćeno iz kante posle uvoza gubi trag, pa ga sledeći uvoz ne preskače.
        val goneThere = fresh.tripDao().byUuid(goneUuid)!!
        TripRepository(fresh.tripDao(), fresh.catalogDao(), fresh.defaultsDao(), fresh).restoreFromTrash(goneThere.id)
        assertNull(fresh.defaultsDao().tombstone(goneUuid))
        val third = freshDb()
        transferFor(third).import(transferFor(fresh).export())
        assertNotNull("vraćeno putovanje putuje dalje", third.tripDao().byUuid(goneUuid))
        third.close()
        fresh.close()
    }

    @Test
    fun `an edited seed item is not seeded again and keeps its name across languages`() = runBlocking {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sr"))
            applySeed()
            val catalog = rs.lausevic.stow.data.repo.CatalogRepository(db.catalogDao(), db.travellerDao())
            val passport = db.catalogDao().bySeedKey("passport")!!
            catalog.update(passport, name = "Moj pasoš")
            val count = db.catalogDao().count()

            applySeed()
            assertEquals("izmenjena stavka se ne vraća kao duplikat", count, db.catalogDao().count())

            Locale.setDefault(Locale.ENGLISH)
            seed.relocalise()
            applySeed()
            assertEquals("Moj pasoš", db.catalogDao().bySeedKey("passport")!!.name)
            assertEquals("putnici se ne dupliraju posle promene jezika", 2, db.travellerDao().count())
            assertEquals(count, db.catalogDao().count())

            val tripId = composer.compose(
                TripComposer.Request("Split", null, null, null, Accommodation.HOTEL, emptyList()),
            )
            val item = trips.items(tripId).first { it.catalogItemId == passport.id }
            assertEquals("Moj pasoš", item.title)
            assertNull("putovanje ne nosi ključ izmenjene stavke", item.seedKey)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `an item edited before schema 3 gets its key back instead of a duplicate`() = runBlocking {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("sr"))
            applySeed()
            val passport = db.catalogDao().bySeedKey("passport")!!
            // Stara verzija je pri izmeni brisala ključ.
            db.catalogDao().update(passport.copy(seedKey = null, note = "u fioci"))
            val count = db.catalogDao().count()

            applySeed()

            assertEquals(count, db.catalogDao().count())
            val adopted = db.catalogDao().bySeedKey("passport")!!
            assertEquals(passport.id, adopted.id)
            assertTrue(adopted.userEdited)
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `a backup from a newer schema is refused rather than half-applied`() = runBlocking {
        val text = transfer.export().replace(Regex("\"schema\": \\d+"), "\"schema\": 99")
        try {
            transfer.import(text)
            throw AssertionError("uvoz je trebalo da odbije noviju šemu")
        } catch (e: TransferRepository.TooNew) {
            assertEquals(99, e.schema)
        }
    }

    @Test
    fun `something that is not a stow backup is refused`() = runBlocking {
        try {
            transfer.import("""{"hello":"world"}""")
            throw AssertionError("uvoz je trebalo da odbije tuđi fajl")
        } catch (e: TransferRepository.BadFormat) {
            assertNotNull(e.message)
        }
    }

    @Test
    fun `a photo path from a backup cannot point outside the photo folder`() {
        val dto = CatalogDto(
            uuid = "u", name = "x", normalizedName = "x", kind = "ITEM", defaultBag = "CHECKED",
            ruleType = "FIXED", updatedAt = 1,
        )
        assertEquals("photos/ab-12.jpg", dto.copy(photoPath = "photos/ab-12.jpg").toEntity().photoPath)
        assertNull(dto.copy(photoPath = "../databases/stow.db").toEntity().photoPath)
        assertNull(dto.copy(photoPath = "photos/../databases/stow.db").toEntity().photoPath)
    }
}
